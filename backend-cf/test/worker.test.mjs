import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { fileURLToPath } from 'node:url';

import { handleWorkerRequest } from '../src/index.ts';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const INIT_SQL = fs.readFileSync(path.join(__dirname, '..', 'migrations', '0001_init.sql'), 'utf8');

function normalizeBindArgs(values) {
  return values.map((v) => {
    if (v === undefined) return null;
    if (typeof v === 'boolean') return v ? 1 : 0;
    return v;
  });
}

function createD1Shim(db) {
  const makeStmt = (query, boundArgs = []) => {
    const cleanArgs = normalizeBindArgs(boundArgs);
    return {
      _query: query,
      _args: cleanArgs,
      bind(...values) {
        return makeStmt(query, values);
      },
      async first(columnName) {
        const stmt = db.prepare(query);
        const row = stmt.get(...cleanArgs) ?? null;
        if (!row) return null;
        if (columnName) return row[columnName] ?? null;
        return row;
      },
      async all() {
        const stmt = db.prepare(query);
        const results = stmt.all(...cleanArgs);
        return { success: true, results, meta: {} };
      },
      async run() {
        const stmt = db.prepare(query);
        const info = stmt.run(...cleanArgs);
        return {
          success: true,
          results: [],
          meta: {
            changes: Number(info.changes ?? 0),
            last_row_id: Number(info.lastInsertRowid ?? 0),
          },
        };
      },
    };
  };

  return {
    prepare(query) {
      return makeStmt(query, []);
    },
    async batch(statements) {
      const outputs = [];
      db.exec('BEGIN IMMEDIATE');
      try {
        for (const st of statements) {
          outputs.push(await st.run());
        }
        db.exec('COMMIT');
        return outputs;
      } catch (err) {
        db.exec('ROLLBACK');
        throw err;
      }
    },
  };
}

function createR2Shim() {
  const objects = new Map();
  return {
    _objects: objects,
    async put(key, value, options) {
      let buf;
      if (typeof value === 'string') {
        buf = Buffer.from(value, 'utf8');
      } else if (value instanceof ArrayBuffer) {
        buf = Buffer.from(value);
      } else if (ArrayBuffer.isView(value)) {
        buf = Buffer.from(value.buffer, value.byteOffset, value.byteLength);
      } else if (value == null) {
        buf = Buffer.alloc(0);
      } else {
        buf = Buffer.from(await new Response(value).arrayBuffer());
      }
      objects.set(key, {
        bytes: buf,
        httpMetadata: options?.httpMetadata,
        customMetadata: options?.customMetadata,
      });
      return { key, size: buf.byteLength };
    },
    async get(key) {
      const entry = objects.get(key);
      if (!entry) return null;
      return {
        size: entry.bytes.byteLength,
        httpMetadata: entry.httpMetadata,
        async arrayBuffer() {
          return entry.bytes.buffer.slice(
            entry.bytes.byteOffset,
            entry.bytes.byteOffset + entry.bytes.byteLength,
          );
        },
      };
    },
    async delete(keys) {
      const list = Array.isArray(keys) ? keys : [keys];
      for (const k of list) objects.delete(k);
    },
  };
}

function createTestHarness(extraEnv = {}) {
  const sqlite = new DatabaseSync(':memory:');
  sqlite.exec(INIT_SQL);
  const DB = createD1Shim(sqlite);
  const STORAGE = createR2Shim();

  const env = {
    DB,
    STORAGE,
    NODE_ENV: 'test',
    JWT_ACCESS_SECRET: 'test-access-secret-value-at-least-32-chars',
    JWT_REFRESH_SECRET: 'test-refresh-secret-value-at-least-32-chars',
    STORAGE_SIGNING_SECRET: 'test-storage-secret-value-at-least-32-chars',
    GOOGLE_OAUTH_CLIENT_IDS: 'test-android-client-id.apps.googleusercontent.com',
    OPENROUTER_VISION_MODEL: 'nvidia/nemotron-nano-12b-v2-vl:free',
    OPENROUTER_RECIPE_MODEL: 'baidu/ernie-4.5-300b-a47b',
    ADMOB_ADS_ENABLED: 'true',
    ADMOB_NATIVE_DISCOVER_ID: 'ca-app-pub-1234567890123456/1234567890',
    ...extraEnv,
  };

  async function req(method, urlPath, { token, body, rawBody, headers = {} } = {}, overrides) {
    const initHeaders = new Headers(headers);
    if (token) initHeaders.set('Authorization', `Bearer ${token}`);
    let payload = rawBody;
    if (body !== undefined) {
      initHeaders.set('Content-Type', 'application/json');
      payload = JSON.stringify(body);
    }
    const request = new Request(`https://zestory-test.workers.dev${urlPath}`, {
      method,
      headers: initHeaders,
      body: payload,
    });
    const res = await handleWorkerRequest(request, env, overrides);
    const contentType = res.headers.get('Content-Type') ?? '';
    const data = contentType.includes('application/json') ? await res.json() : await res.text();
    return { status: res.status, headers: res.headers, data, rawResponse: res };
  }

  return { sqlite, env, STORAGE, req };
}

test('health, readiness, AdMob remote config, and fail-closed production secret check', async () => {
  const { req } = createTestHarness();

  const health = await req('GET', '/api/v1/health');
  assert.equal(health.status, 200);
  assert.equal(health.data.status, 'ok');
  assert.equal(health.data.runtime, 'cloudflare-workers');

  const ready = await req('GET', '/api/v1/health/ready');
  assert.equal(ready.status, 200);
  assert.equal(ready.data.status, 'ready');
  assert.equal(ready.data.checks.d1, 'UP');
  assert.equal(ready.data.checks.r2Storage, 'BOUND');
  assert.equal(ready.data.checks.openRouterAi, 'NOT_CONFIGURED');

  const config = await req('GET', '/api/v1/config/monetization');
  assert.equal(config.status, 200);
  assert.equal(config.data.adsEnabled, true);
  assert.equal(config.data.placementUnitIds.discover_feed, 'ca-app-pub-1234567890123456/1234567890');

  // Production must fail closed if JWT secrets are missing on auth routes
  const prodHarness = createTestHarness({
    NODE_ENV: 'production',
    JWT_ACCESS_SECRET: '',
    JWT_REFRESH_SECRET: '',
    STORAGE_SIGNING_SECRET: '',
  });
  const blockedSignup = await prodHarness.req('POST', '/api/v1/auth/signup', {
    body: { email: 'prod@example.com', passwordPlaintext: 'StrongPass123!' },
  });
  assert.equal(blockedSignup.status, 500);
  assert.equal(blockedSignup.data.code, 'INTERNAL_SERVER_ERROR');
  assert.match(blockedSignup.data.message, /JWT_ACCESS_SECRET/);
});

test('auth signup, login, refresh rotation + reuse detection, Google Sign-In, sessions, and deletion guard', async () => {
  const { req } = createTestHarness();

  // Signup
  const signup = await req('POST', '/api/v1/auth/signup', {
    body: {
      email: 'Chef.Ali@Example.com',
      passwordPlaintext: 'SuperSecurePass99',
      displayName: 'Chef Ali',
      deviceId: 'pixel-9',
      deviceName: 'Pixel 9 Pro',
    },
  });
  assert.equal(signup.status, 201);
  assert.ok(signup.data.accessToken);
  assert.ok(signup.data.refreshToken);
  assert.equal(signup.data.email, 'chef.ali@example.com');

  // Invalid password rejected
  const badLogin = await req('POST', '/api/v1/auth/login', {
    body: { email: 'chef.ali@example.com', passwordPlaintext: 'WrongPass123' },
  });
  assert.equal(badLogin.status, 401);
  assert.equal(badLogin.data.code, 'INVALID_CREDENTIALS');

  // Valid login
  const login = await req('POST', '/api/v1/auth/login', {
    body: {
      email: 'chef.ali@example.com',
      passwordPlaintext: 'SuperSecurePass99',
      deviceId: 'tablet-1',
      deviceName: 'Pixel Tablet',
    },
  });
  assert.equal(login.status, 200);
  const oldRefresh = login.data.refreshToken;

  // Refresh rotation
  const refreshed = await req('POST', '/api/v1/auth/refresh', {
    body: { refreshToken: oldRefresh, deviceId: 'tablet-1' },
  });
  assert.equal(refreshed.status, 200);
  assert.notEqual(refreshed.data.refreshToken, oldRefresh);

  // Replay old refresh token triggers family revocation
  const replay = await req('POST', '/api/v1/auth/refresh', {
    body: { refreshToken: oldRefresh, deviceId: 'tablet-1' },
  });
  assert.equal(replay.status, 401);
  assert.equal(replay.data.code, 'REFRESH_REUSE_DETECTED');

  // Even the newly rotated token in that same family is now revoked
  const afterFamilyRevoke = await req('POST', '/api/v1/auth/refresh', {
    body: { refreshToken: refreshed.data.refreshToken, deviceId: 'tablet-1' },
  });
  assert.equal(afterFamilyRevoke.status, 401);
  assert.equal(afterFamilyRevoke.data.code, 'REFRESH_REUSE_DETECTED');

  // Google Sign-In linking existing email via verified claims override
  const googleLogin = await req(
    'POST',
    '/api/v1/auth/google',
    { body: { googleIdToken: 'mock.google.id.token', deviceId: 'pixel-9', deviceName: 'Pixel 9 Pro' } },
    {
      googleVerifier: async () => ({
        sub: 'google-sub-12345',
        email: 'chef.ali@example.com',
        emailVerified: true,
        name: 'Chef Ali',
      }),
    },
  );
  assert.equal(googleLogin.status, 200);
  assert.equal(googleLogin.data.userId, signup.data.userId);
  assert.equal(googleLogin.data.emailVerified, true);

  // Session listing & logout
  const sessions = await req('GET', '/api/v1/auth/sessions', { token: googleLogin.data.accessToken });
  assert.equal(sessions.status, 200);
  assert.equal(sessions.data.length, 2); // signup session + google session (tablet session was family-revoked)

  const revokeSignupSess = await req(
    'DELETE',
    `/api/v1/auth/sessions/${signup.data.sessionInfo.sessionId}`,
    { token: googleLogin.data.accessToken },
  );
  assert.equal(revokeSignupSess.status, 200);

  // Create a second user and a shared household to verify account deletion conflict guard
  const secondUser = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'sara@example.com', passwordPlaintext: 'SaraPass1234', displayName: 'Sara' },
  });
  assert.equal(secondUser.status, 201);

  const hh = await req('POST', '/api/v1/households', {
    token: googleLogin.data.accessToken,
    body: { name: 'Ali & Sara Kitchen' },
  });
  assert.equal(hh.status, 201);

  const inv = await req('POST', `/api/v1/households/${hh.data.id}/invitations`, {
    token: googleLogin.data.accessToken,
    body: { assignedRole: 'MEMBER' },
  });
  await req('POST', '/api/v1/households/invitations/accept', {
    token: secondUser.data.accessToken,
    body: { inviteCode: inv.data.inviteCode },
  });

  // Owner cannot delete account while household has active members
  const delBlocked = await req('DELETE', '/api/v1/account', {
    token: googleLogin.data.accessToken,
    body: { reauthVerificationToken: 'reauth-ok-token' },
  });
  assert.equal(delBlocked.status, 409);
  assert.equal(delBlocked.data.code, 'HOUSEHOLD_OWNERSHIP_TRANSFER_REQUIRED');

  // Second user (non-owner) CAN delete account
  const delSara = await req('DELETE', '/api/v1/account', {
    token: secondUser.data.accessToken,
    body: { reauthVerificationToken: 'reauth-ok-token' },
  });
  assert.equal(delSara.status, 200);
  assert.equal(delSara.data.status, 'PENDING_DELETION');
});

test('cloud sync push, idempotency, conflict creation + resolution, tombstones, and cursor pull', async () => {
  const { req } = createTestHarness();
  const user = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'sync@example.com', passwordPlaintext: 'SyncPass1234', displayName: 'Sync User' },
  });
  const token = user.data.accessToken;

  const push1 = await req('POST', '/api/v1/sync/push', {
    token,
    body: {
      deviceId: 'dev-a',
      changes: [
        {
          operationId: 'op-1',
          domain: 'SAVED_RECIPES',
          entityId: 'rec_pasta',
          operationType: 'UPSERT',
          version: 2,
          updatedAtMillis: Date.now(),
          deviceId: 'dev-a',
          payloadDigest: 'digest-v2',
        },
      ],
      tombstones: [
        {
          tombstoneId: 'tomb-1',
          domain: 'SAVED_RECIPES',
          entityId: 'rec_old',
          deletedByUserId: user.data.userId,
          deletedAtMillis: Date.now(),
          retentionUntilMillis: Date.now() + 86400_000,
        },
      ],
    },
  });
  assert.equal(push1.status, 200);
  assert.deepEqual(push1.data.acceptedOperationIds, ['op-1']);
  assert.deepEqual(push1.data.acceptedTombstoneIds, ['tomb-1']);
  assert.equal(push1.data.conflicts.length, 0);

  // Idempotent replay of op-1 does not duplicate or conflict
  const replayPush = await req('POST', '/api/v1/sync/push', {
    token,
    body: {
      deviceId: 'dev-a',
      changes: [
        {
          operationId: 'op-1',
          domain: 'SAVED_RECIPES',
          entityId: 'rec_pasta',
          operationType: 'UPSERT',
          version: 2,
          updatedAtMillis: Date.now(),
          deviceId: 'dev-a',
          payloadDigest: 'digest-v2',
        },
      ],
    },
  });
  assert.equal(replayPush.status, 200);
  assert.equal(replayPush.data.conflicts.length, 0);

  // Different device pushes stale/same version v2 with divergent digest -> conflict
  const pushConflict = await req('POST', '/api/v1/sync/push', {
    token,
    body: {
      deviceId: 'dev-b',
      changes: [
        {
          operationId: 'op-2',
          domain: 'SAVED_RECIPES',
          entityId: 'rec_pasta',
          operationType: 'UPSERT',
          version: 2,
          updatedAtMillis: Date.now(),
          deviceId: 'dev-b',
          payloadDigest: 'digest-different',
        },
      ],
    },
  });
  assert.equal(pushConflict.status, 200);
  assert.equal(pushConflict.data.conflicts.length, 1);
  const conflictId = pushConflict.data.conflicts[0].id;

  // Pull returns entity, tombstone, and open conflict
  const pulled = await req('GET', '/api/v1/sync/pull?domain=SAVED_RECIPES&cursor=0', { token });
  assert.equal(pulled.status, 200);
  assert.equal(pulled.data.changedEntitiesJson.length, 1);
  assert.equal(pulled.data.tombstones.length, 1);
  assert.equal(pulled.data.conflicts.length, 1);

  // Resolve conflict
  const resolved = await req('POST', `/api/v1/sync/conflicts/${conflictId}/resolve`, {
    token,
    body: { policy: 'KEEP_REMOTE' },
  });
  assert.equal(resolved.status, 200);

  // Cursor pull after seq returns 0 new changes and 0 unresolved conflicts
  const pulledAfter = await req(
    'GET',
    `/api/v1/sync/pull?domain=SAVED_RECIPES&cursor=${pulled.data.nextCursorToken}`,
    { token },
  );
  assert.equal(pulledAfter.data.changedEntitiesJson.length, 0);
  assert.equal(pulledAfter.data.conflicts.length, 0);
});

test('R2 signed backup upload, SHA-256 verification, access isolation, and GDPR export', async () => {
  const { req, STORAGE } = createTestHarness();
  const owner = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'bkp@example.com', passwordPlaintext: 'BackupPass123', displayName: 'Backup Owner' },
  });
  const other = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'other@example.com', passwordPlaintext: 'OtherPass1234', displayName: 'Other User' },
  });

  const payload = Buffer.from(JSON.stringify({ recipes: ['biryani', 'pasta'] }), 'utf8');
  const sha = crypto.createHash('sha256').update(payload).digest('hex');

  const target = await req('POST', '/api/v1/backups/upload-target', {
    token: owner.data.accessToken,
    body: {
      fileName: 'zestory_snapshot.zbk',
      schemaVersion: 3,
      checksumSha256: sha,
      isEncrypted: true,
      recordCounts: { recipes: 2 },
    },
  });
  assert.equal(target.status, 200);
  assert.match(target.data.uploadUrl, /^v1\/backups\/upload\/bkp_/);

  // Mismatched checksum is rejected
  const badUpload = await req('PUT', `/api/${target.data.uploadUrl}`, {
    rawBody: Buffer.from('tampered-bytes', 'utf8'),
  });
  assert.equal(badUpload.status, 400);
  assert.equal(badUpload.data.code, 'CHECKSUM_MISMATCH');

  // Valid signed PUT stores blob in R2 and marks backup verified
  const goodUpload = await req('PUT', `/api/${target.data.uploadUrl}`, {
    rawBody: payload,
    headers: { 'x-checksum-sha256': sha },
  });
  assert.equal(goodUpload.status, 200);
  assert.equal(goodUpload.data.isVerified, true);
  assert.equal(STORAGE._objects.has(target.data.storageObjectKey), true);

  // List & authorized download
  const listed = await req('GET', '/api/v1/backups', { token: owner.data.accessToken });
  assert.equal(listed.status, 200);
  assert.equal(listed.data.length, 1);

  const downloadOwner = await req('GET', `/api/v1/backups/${target.data.backupId}/download`, {
    token: owner.data.accessToken,
  });
  assert.equal(downloadOwner.status, 200);
  assert.equal(downloadOwner.data, payload.toString('utf8'));

  // Other user cannot download owner's backup
  const downloadOther = await req('GET', `/api/v1/backups/${target.data.backupId}/download`, {
    token: other.data.accessToken,
  });
  assert.equal(downloadOther.status, 403);

  // GDPR export excludes credentials
  const gdpr = await req('GET', '/api/v1/backups/export', { token: owner.data.accessToken });
  assert.equal(gdpr.status, 200);
  assert.equal(gdpr.data.credentialsExcluded, true);
  assert.equal(gdpr.data.backups.length, 1);

  // Visual catalog serves GLB definitions
  const catalog = await req('GET', '/api/v1/media/visual-catalog');
  assert.equal(catalog.status, 200);
  assert.ok(catalog.data.entries.length >= 3);
});

test('households RBAC, invitations, permission enforcement, and idempotent sync', async () => {
  const { req } = createTestHarness();
  const owner = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'hhowner@example.com', passwordPlaintext: 'OwnerPass123', displayName: 'Owner' },
  });
  const guest = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'hhguest@example.com', passwordPlaintext: 'GuestPass123', displayName: 'Limited Guest' },
  });

  const hh = await req('POST', '/api/v1/households', {
    token: owner.data.accessToken,
    body: { name: 'Family Kitchen', defaultServings: 6 },
  });
  assert.equal(hh.status, 201);

  const invite = await req('POST', `/api/v1/households/${hh.data.id}/invitations`, {
    token: owner.data.accessToken,
    body: { assignedRole: 'LIMITED' },
  });
  assert.equal(invite.status, 200);
  assert.equal(invite.data.inviteCode.length, 8);

  const accept = await req('POST', '/api/v1/households/invitations/accept', {
    token: guest.data.accessToken,
    body: { inviteCode: invite.data.inviteCode },
  });
  assert.equal(accept.status, 200);
  assert.equal(accept.data.role, 'LIMITED');

  // LIMITED member cannot invite/manage members (MEMBERS_MANAGE)
  const deniedInvite = await req('POST', `/api/v1/households/${hh.data.id}/invitations`, {
    token: guest.data.accessToken,
    body: { assignedRole: 'MEMBER' },
  });
  assert.equal(deniedInvite.status, 403);
  assert.equal(deniedInvite.data.code, 'HOUSEHOLD_PERMISSION_DENIED');

  // Idempotent household sync + activity feed
  const opPayload = {
    operations: [
      {
        operationKey: 'add-milk-v1',
        resourceType: 'PANTRY_ITEM',
        resourceId: 'item_milk',
        summary: 'Added 2L whole milk',
      },
    ],
  };
  const sync1 = await req('POST', `/api/v1/households/${hh.data.id}/sync`, {
    token: guest.data.accessToken,
    body: opPayload,
  });
  assert.equal(sync1.status, 200);
  assert.match(sync1.data.message, /1 new household operation/);

  const syncReplay = await req('POST', `/api/v1/households/${hh.data.id}/sync`, {
    token: guest.data.accessToken,
    body: opPayload,
  });
  assert.equal(syncReplay.status, 200);
  assert.match(syncReplay.data.message, /0 new household operation.*1 idempotent replay/);

  const activities = await req('GET', `/api/v1/households/${hh.data.id}/activities`, {
    token: owner.data.accessToken,
  });
  assert.equal(activities.status, 200);
  assert.equal(activities.data.length, 3); // created + member joined + 1 deduplicated sync
});

test('OpenRouter AI Gateway status, vision boundingBox stripping, recipe generation, safety gate, and usage log', async () => {
  // 1. Unconfigured OpenRouter reports NOT_CONFIGURED honestly
  const unconfigured = createTestHarness({ OPENROUTER_API_KEY: '' });
  const unconfUser = await unconfigured.req('POST', '/api/v1/auth/signup', {
    body: { email: 'ai1@example.com', passwordPlaintext: 'AiUserPass123', displayName: 'AI User' },
  });
  const unconfStatus = await unconfigured.req('GET', '/api/v1/ai-gateway/status');
  assert.equal(unconfStatus.data.providers[0].status, 'NOT_CONFIGURED');

  const unconfVision = await unconfigured.req('POST', '/api/v1/ai-gateway/vision/recognize', {
    token: unconfUser.data.accessToken,
    body: { imageBase64: 'ZmFrZQ==', mimeType: 'image/jpeg' },
  });
  assert.equal(unconfVision.status, 200);
  assert.equal(unconfVision.data.status, 'NOT_CONFIGURED');

  // 2. Configured OpenRouter with mocked upstream responses
  const { req } = createTestHarness({ OPENROUTER_API_KEY: 'sk-or-v1-test-key' });
  const user = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'ai2@example.com', passwordPlaintext: 'AiUserPass123', displayName: 'Chef AI' },
  });
  const token = user.data.accessToken;

  // Vision response attempts to sneak in a boundingBox -> server strips it cleanly
  const visionMockFetch = async () =>
    new Response(
      JSON.stringify({
        choices: [
          {
            message: {
              content: JSON.stringify({
                detections: [
                  {
                    detectionId: 'det_tomato',
                    candidateFoodNames: ['Roma Tomato', 'Tomato'],
                    normalizedIdentity: 'tomato',
                    confidenceClassification: 'HIGH',
                    explanation: 'Ripe red tomato visible on counter',
                    confirmationRequired: false,
                    boundingBox: { left: 0.1, top: 0.2, right: 0.5, bottom: 0.6 },
                  },
                ],
              }),
            },
          },
        ],
        usage: { prompt_tokens: 120, completion_tokens: 45 },
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );

  const visionRes = await req(
    'POST',
    '/api/v1/ai-gateway/vision/recognize',
    { token, body: { imageBase64: 'ZmFrZQ==', mimeType: 'image/jpeg', localeCode: 'en-US' } },
    { fetchImpl: visionMockFetch },
  );
  assert.equal(visionRes.status, 200);
  assert.equal(visionRes.data.status, 'OK');
  assert.equal(visionRes.data.detections.length, 1);
  assert.equal(visionRes.data.detections[0].normalizedIdentity, 'tomato');
  assert.equal('boundingBox' in visionRes.data.detections[0], false);

  // Recipe generation with peanut allergy blocks recipe containing peanut butter
  const unsafeRecipeFetch = async () =>
    new Response(
      JSON.stringify({
        choices: [
          {
            message: {
              content: JSON.stringify({
                title: 'Thai Peanut Noodles',
                description: 'Rich noodle bowl',
                cuisine: 'Thai',
                mealType: 'DINNER',
                difficulty: 'EASY',
                prepMinutes: 10,
                cookMinutes: 15,
                servingCount: 2,
                ingredients: [{ name: 'Creamy Peanut Butter', quantity: 2, unit: 'tbsp' }],
                steps: [{ stepNumber: 1, title: 'Mix', instruction: 'Whisk sauce', durationMinutes: 3 }],
                nutrition: { caloriesPerServing: 450, proteinGrams: 16, carbsGrams: 50, fatGrams: 18 },
              }),
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );

  const blockedRecipe = await req(
    'POST',
    '/api/v1/ai-gateway/recipes/generate',
    { token, body: { ingredients: ['noodles'], allergies: ['PEANUTS'] } },
    { fetchImpl: unsafeRecipeFetch },
  );
  assert.equal(blockedRecipe.status, 422);
  assert.equal(blockedRecipe.data.code, 'SAFETY_BLOCKED');

  // Safe vegan recipe passes safety gate and records usage telemetry
  const safeRecipeFetch = async () =>
    new Response(
      JSON.stringify({
        choices: [
          {
            message: {
              content:
                '```json\n' +
                JSON.stringify({
                  title: 'Roasted Tomato Herb Pasta',
                  description: 'Fresh blistered tomatoes with basil',
                  cuisine: 'Italian',
                  mealType: 'DINNER',
                  difficulty: 'EASY',
                  prepMinutes: 10,
                  cookMinutes: 20,
                  servingCount: 2,
                  ingredients: [
                    { name: 'Roma Tomato', quantity: 4, unit: 'pcs', preparationNote: 'halved' },
                    { name: 'Spaghetti', quantity: 200, unit: 'g' },
                  ],
                  steps: [
                    { stepNumber: 1, title: 'Roast', instruction: 'Roast tomatoes at 200C', durationMinutes: 15 },
                  ],
                  nutrition: { caloriesPerServing: 380, proteinGrams: 12, carbsGrams: 68, fatGrams: 6 },
                }) +
                '\n```',
            },
          },
        ],
        usage: { prompt_tokens: 210, completion_tokens: 180 },
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );

  const okRecipe = await req(
    'POST',
    '/api/v1/ai-gateway/recipes/generate',
    { token, body: { ingredients: ['Roma Tomato', 'Spaghetti'], allergies: ['PEANUTS'], strictDietaryTags: ['VEGAN'] } },
    { fetchImpl: safeRecipeFetch },
  );
  assert.equal(okRecipe.status, 200);
  assert.equal(okRecipe.data.title, 'Roasted Tomato Herb Pasta');
  assert.equal(okRecipe.data.safetyReport.approved, true);

  const usage = await req('GET', '/api/v1/ai-gateway/usage', { token });
  assert.equal(usage.status, 200);
  assert.equal(usage.data.recentCalls.length, 3); // 1 vision + 1 failed safety recipe + 1 ok recipe
});

test('D1 blob fallback works seamlessly for backups and readiness when R2 STORAGE is omitted', async () => {
  const { req } = createTestHarness({ STORAGE: undefined });

  const ready = await req('GET', '/api/v1/health/ready');
  assert.equal(ready.status, 200);
  assert.equal(ready.data.status, 'ready');
  assert.equal(ready.data.checks.r2Storage, 'D1_BLOB_FALLBACK');

  const user = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'nor2@example.com', passwordPlaintext: 'NoR2Pass1234', displayName: 'D1 Only User' },
  });
  const payload = Buffer.from(JSON.stringify({ pantry: ['tomato', 'basil'] }), 'utf8');
  const sha = crypto.createHash('sha256').update(payload).digest('hex');

  const target = await req('POST', '/api/v1/backups/upload-target', {
    token: user.data.accessToken,
    body: { fileName: 'd1_backup.zbk', schemaVersion: 1, checksumSha256: sha },
  });
  assert.equal(target.status, 200);

  const uploaded = await req('PUT', `/api/${target.data.uploadUrl}`, {
    rawBody: payload,
    headers: { 'x-checksum-sha256': sha },
  });
  assert.equal(uploaded.status, 200);
  assert.equal(uploaded.data.isVerified, true);
  assert.equal(uploaded.data.backupLocationType, 'Cloudflare D1');

  const downloaded = await req('GET', `/api/v1/backups/${target.data.backupId}/download`, {
    token: user.data.accessToken,
  });
  assert.equal(downloaded.status, 200);
  assert.equal(downloaded.data, payload.toString('utf8'));
});

test('OpenRouter multi-model race picks fastest valid model response and aborts slower models', async () => {
  const { req } = createTestHarness({
    OPENROUTER_API_KEY: 'sk-or-v1-race-key',
    OPENROUTER_RECIPE_MODELS: 'baidu/ernie-4.5-300b-a47b,google/gemini-2.0-flash-exp:free,qwen/qwen3-235b-a22b:free',
  });
  const user = await req('POST', '/api/v1/auth/signup', {
    body: { email: 'racer@example.com', passwordPlaintext: 'RacePass1234', displayName: 'Speed Chef' },
  });
  const token = user.data.accessToken;

  const abortedModels = [];
  const calledModels = [];

  const racingFetch = async (_url, init) => {
    const parsedBody = JSON.parse(init.body);
    const model = parsedBody.model;
    calledModels.push(model);

    if (model === 'baidu/ernie-4.5-300b-a47b') {
      // Simulate slow primary model aborted when faster model wins
      await new Promise((resolve, reject) => {
        const t = setTimeout(resolve, 400);
        init.signal?.addEventListener('abort', () => {
          clearTimeout(t);
          abortedModels.push(model);
          reject(new DOMException('Aborted', 'AbortError'));
        });
      });
    }

    if (model === 'qwen/qwen3-235b-a22b:free') {
      // Simulate upstream 502 error ignored while valid branch wins
      return new Response('Upstream error', { status: 502 });
    }

    // Fastest valid responder (google/gemini-2.0-flash-exp:free)
    return new Response(
      JSON.stringify({
        model: 'google/gemini-2.0-flash-exp:free',
        choices: [
          {
            message: {
              content: JSON.stringify({
                title: 'Crispy Herb Garlic Salmon',
                description: 'Fast pan-seared fillet with lemon',
                cuisine: 'Mediterranean',
                mealType: 'DINNER',
                difficulty: 'EASY',
                prepMinutes: 8,
                cookMinutes: 14,
                servingCount: 2,
                ingredients: [
                  { name: 'Salmon Fillet', quantity: 2, unit: 'pcs' },
                  { name: 'Lemon', quantity: 1, unit: 'whole' },
                ],
                steps: [{ stepNumber: 1, title: 'Sear', instruction: 'Sear salmon skin-side down for 5 min.', durationMinutes: 5 }],
                nutrition: { caloriesPerServing: 420, proteinGrams: 34, carbsGrams: 4, fatGrams: 28 },
              }),
            },
          },
        ],
        usage: { prompt_tokens: 90, completion_tokens: 110 },
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );
  };

  const res = await req(
    'POST',
    '/api/v1/ai-gateway/recipes/generate',
    { token, body: { ingredients: ['Salmon Fillet', 'Lemon'] } },
    { fetchImpl: racingFetch },
  );

  assert.equal(res.status, 200);
  assert.equal(res.data.winningModel, 'google/gemini-2.0-flash-exp:free');
  assert.equal(res.data.modelProvider, 'OpenRouter (google/gemini-2.0-flash-exp:free)');
  assert.equal(res.data.title, 'Crispy Herb Garlic Salmon');
  assert.ok(calledModels.length >= 3);
  assert.equal(abortedModels.includes('baidu/ernie-4.5-300b-a47b'), true);
});

test('Guest mode can run AI vision scanner without login token and normalizes shorthand vision detections', async () => {
  const { req } = createTestHarness({ OPENROUTER_API_KEY: 'sk-or-v1-guest-key' });
  const guestVisionFetch = async () =>
    new Response(
      JSON.stringify({
        model: 'nvidia/nemotron-3.5-super-vl:free',
        choices: [
          {
            message: {
              content: JSON.stringify({
                detections: [
                  {
                    name: 'Red Onion',
                    confidenceClassification: 'HIGH',
                    boundingBox: { left: 0.2, top: 0.2, right: 0.6, bottom: 0.6 },
                  },
                ],
              }),
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );

  const res = await req(
    'POST',
    '/api/v1/ai-gateway/vision/recognize',
    { body: { imageBase64: 'ZmFrZQ==', mimeType: 'image/jpeg', localeCode: 'en-US' } },
    { fetchImpl: guestVisionFetch },
  );

  assert.equal(res.status, 200);
  assert.equal(res.data.status, 'OK');
  assert.equal(res.data.winningModel, 'nvidia/nemotron-3.5-super-vl:free');
  assert.equal(res.data.detections.length, 1);
  assert.deepEqual(res.data.detections[0].candidateFoodNames, ['Red Onion']);
  assert.equal(res.data.detections[0].normalizedIdentity, 'red onion');
  assert.equal('boundingBox' in res.data.detections[0], false);
});

test('OpenRouter vision strips <think> blocks, accepts ingredients alias + numeric confidence, and recovers from 404 retired slugs via live /models catalog', async () => {
  const { req } = createTestHarness({
    OPENROUTER_API_KEY: 'sk-or-v1-recovery-key',
    OPENROUTER_VISION_MODEL: 'retired/dead-vision-model:free',
    OPENROUTER_VISION_MODELS: 'retired/dead-vision-model:free',
  });

  const recoveryFetch = async (url, init) => {
    const urlStr = String(url);
    if (urlStr.endsWith('/api/v1/models')) {
      return new Response(
        JSON.stringify({
          data: [
            {
              id: 'live/fresh-vision-model:free',
              architecture: { input_modalities: ['text', 'image'], modality: 'text+image->text' },
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    }

    const body = JSON.parse(init.body);
    if (body.model !== 'live/fresh-vision-model:free') {
      return new Response(JSON.stringify({ error: { message: `${body.model} is not a valid model ID` } }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      });
    }

    return new Response(
      JSON.stringify({
        model: 'live/fresh-vision-model:free',
        choices: [
          {
            message: {
              content:
                '<think>Scanning image carefully...</think>\n```json\n' +
                JSON.stringify({
                  ingredients: [
                    { name: 'Garlic Cloves', confidence: 0.88 },
                    { displayName: 'Fresh Spinach', confidence: 0.62 },
                  ],
                }) +
                '\n```',
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );
  };

  const res = await req(
    'POST',
    '/api/v1/ai-gateway/vision/recognize',
    { body: { imageBase64: 'ZmFrZQ==', mimeType: 'image/jpeg', localeCode: 'en-US' } },
    { fetchImpl: recoveryFetch },
  );

  assert.equal(res.status, 200);
  assert.equal(res.data.winningModel, 'live/fresh-vision-model:free');
  assert.equal(res.data.detections.length, 2);
  assert.deepEqual(res.data.detections[0].candidateFoodNames, ['Garlic Cloves']);
  assert.equal(res.data.detections[0].confidenceClassification, 'HIGH');
  assert.equal(res.data.detections[0].confirmationRequired, false);
  assert.deepEqual(res.data.detections[1].candidateFoodNames, ['Fresh Spinach']);
  assert.equal(res.data.detections[1].confidenceClassification, 'NEEDS_CONFIRMATION');
  assert.equal(res.data.detections[1].confirmationRequired, true);
});

test('OpenRouter recipe race ignores extra noise around JSON, normalizes string steps, and falls back to openrouter/free on 400 system rejection', async () => {
  const { req } = createTestHarness({
    OPENROUTER_API_KEY: 'sk-or-v1-recipe-recovery',
    OPENROUTER_RECIPE_MODEL: 'strict/gemma-no-system:free',
    OPENROUTER_RECIPE_MODELS: 'strict/gemma-no-system:free,noisy/prefixed-json:free',
  });

  const seenCalls = [];
  const recoveryFetch = async (url, init) => {
    const urlStr = String(url);
    if (urlStr.endsWith('/api/v1/models')) {
      return new Response(JSON.stringify({ data: [] }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }

    const body = JSON.parse(init.body);
    seenCalls.push({ model: body.model, roles: body.messages.map((m) => m.role) });

    if (body.model === 'strict/gemma-no-system:free') {
      return new Response(JSON.stringify({ error: { message: 'Developer instruction is not enabled for this model' } }), {
        status: 400,
        headers: { 'Content-Type': 'application/json' },
      });
    }

    if (body.model === 'noisy/prefixed-json:free') {
      return new Response(
        JSON.stringify({
          choices: [{ message: { content: '[Note] Sorry I cannot help with {that} right now.' } }],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    }

    // Fallback to openrouter/free folds system role into user message and returns noisy prose + balanced JSON
    assert.deepEqual(
      body.messages.map((m) => m.role),
      ['user'],
    );
    return new Response(
      JSON.stringify({
        model: 'openrouter/free',
        choices: [
          {
            message: {
              content:
                'Here is a [quick] idea: {"tiny": true}\n' +
                JSON.stringify({
                  recipe: {
                    name: 'Masala Egg Bhurji Toast',
                    cuisine: 'Indian',
                    prepMinutes: '5 mins',
                    cookMinutes: '10',
                    servings: 2,
                    ingredients: ['2 Eggs', { name: 'Red Onion', quantity: 1, unit: 'small' }],
                    steps: ['Whisk eggs with spices.', 'Scramble with onions and serve on toast.'],
                  },
                }) +
                '\nEnjoy your meal! {bon_appetit}',
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );
  };

  const res = await req(
    'POST',
    '/api/v1/ai-gateway/recipes/generate',
    { body: { requestedDishName: 'hi', availableIngredients: ['Eggs', 'Onion'] } },
    { fetchImpl: recoveryFetch },
  );

  assert.equal(res.status, 200);
  assert.equal(res.data.winningModel, 'openrouter/free');
  assert.equal(res.data.title, 'Masala Egg Bhurji Toast');
  assert.equal(res.data.steps.length, 2);
  assert.equal(res.data.steps[0].stepNumber, 1);
  assert.equal(res.data.ingredients.length, 2);
  assert.ok(seenCalls.some((c) => c.model === 'openrouter/free'));
});

test('OpenRouter vision caps max_tokens, suppresses reasoning, and retries without reasoning on 400 rejection', async () => {
  const { req } = createTestHarness({
    OPENROUTER_API_KEY: 'sk-or-v1-fast-vision',
    OPENROUTER_VISION_MODEL: 'strict/no-reasoning-flag:free',
    OPENROUTER_VISION_MODELS: 'strict/no-reasoning-flag:free',
  });

  const capturedPayloads = [];
  const fastVisionFetch = async (url, init) => {
    const urlStr = String(url);
    if (urlStr.endsWith('/api/v1/models')) {
      return new Response(
        JSON.stringify({
          data: [
            {
              id: 'fast/vision-fallback:free',
              architecture: { input_modalities: ['text', 'image'], modality: 'text+image->text' },
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    }

    const body = JSON.parse(init.body);
    capturedPayloads.push(body);

    if (body.reasoning) {
      return new Response(JSON.stringify({ error: { message: 'Unknown parameter: reasoning' } }), {
        status: 400,
        headers: { 'Content-Type': 'application/json' },
      });
    }

    return new Response(
      JSON.stringify({
        model: 'fast/vision-fallback:free',
        choices: [
          {
            message: {
              content: JSON.stringify({
                detections: [
                  {
                    detectionId: 'det_onion',
                    candidateFoodNames: ['Red Onion'],
                    normalizedIdentity: 'onion',
                    confidenceClassification: 'HIGH',
                    explanation: 'Whole red onion',
                    confirmationRequired: false,
                  },
                ],
              }),
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );
  };

  const res = await req(
    'POST',
    '/api/v1/ai-gateway/vision/recognize',
    { body: { imageBase64: 'ZmFrZQ==', mimeType: 'image/jpeg', localeCode: 'en-US' } },
    { fetchImpl: fastVisionFetch },
  );

  assert.equal(res.status, 200);
  assert.equal(res.data.winningModel, 'fast/vision-fallback:free');
  assert.equal(capturedPayloads[0].max_tokens, 700);
  assert.deepEqual(capturedPayloads[0].reasoning, { effort: 'none', exclude: true });
  const fallbackPayload = capturedPayloads.find((p) => p.model === 'fast/vision-fallback:free');
  assert.ok(fallbackPayload);
  assert.equal(fallbackPayload.reasoning, undefined);
  assert.equal(fallbackPayload.max_tokens, 700);
});


