import { resolveSecrets, sha256HexBytes, signStorageToken, verifyStorageToken } from '../crypto.ts';
import { HttpApiError, jsonResponse, readJsonBody, requireAuth } from '../router.ts';
import type { WorkerEnv } from '../types.ts';

const ALLOWED_MEDIA_MIMES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'application/json',
  'application/octet-stream',
]);

function safeObjectKey(ownerUserId: string, category: 'media' | 'backups', fileName: string): string {
  const cleanUser = ownerUserId.replace(/[^a-zA-Z0-9_-]/g, '_');
  const rawExt = fileName.includes('.') ? `.${fileName.split('.').pop() ?? 'bin'}` : '.bin';
  const ext = rawExt.replace(/[^a-zA-Z0-9.]/g, '').slice(0, 12) || '.bin';
  return `${category}/${cleanUser}/${crypto.randomUUID()}${ext}`;
}

function bytesToBase64(bytes: ArrayBuffer): string {
  const arr = new Uint8Array(bytes);
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < arr.length; i += chunk) {
    binary += String.fromCharCode(...arr.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function base64ToBytes(b64: string): ArrayBuffer {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function putStoredBlob(
  env: WorkerEnv,
  objectKey: string,
  bytes: ArrayBuffer,
  contentType: string,
  customMetadata?: Record<string, string>,
): Promise<void> {
  if (env.STORAGE) {
    await env.STORAGE.put(objectKey, bytes, {
      httpMetadata: { contentType },
      customMetadata,
    });
    return;
  }
  const maxD1BlobBytes = 1_048_576;
  if (bytes.byteLength > maxD1BlobBytes) {
    throw new HttpApiError(413, 'D1_BLOB_LIMIT_EXCEEDED', `Upload exceeds ${maxD1BlobBytes} byte D1 fallback limit.`);
  }
  await env.DB.prepare(
    `INSERT OR REPLACE INTO blob_objects (object_key, content_type, data_base64, size_bytes, created_at)
     VALUES (?, ?, ?, ?, ?)`,
  )
    .bind(objectKey, contentType, bytesToBase64(bytes), bytes.byteLength, Date.now())
    .run();
}

async function getStoredBlob(env: WorkerEnv, objectKey: string): Promise<ArrayBuffer | null> {
  if (env.STORAGE) {
    const obj = await env.STORAGE.get(objectKey);
    return obj ? obj.arrayBuffer() : null;
  }
  const row = await env.DB.prepare(`SELECT data_base64 FROM blob_objects WHERE object_key = ?`)
    .bind(objectKey)
    .first<{ data_base64: string }>();
  return row ? base64ToBytes(row.data_base64) : null;
}

export async function handleBackupAndMediaRoutes(
  method: string,
  subPath: string,
  url: URL,
  request: Request,
  env: WorkerEnv,
): Promise<Response | null> {
  if (!subPath.startsWith('/api/v1/backups') && !subPath.startsWith('/api/v1/media')) {
    return null;
  }
  const maxBytes = Number(env.MAX_UPLOAD_BYTES ?? 10 * 1024 * 1024) || 10 * 1024 * 1024;
  const secrets = resolveSecrets(env);

  // ---- Backups ----
  if (method === 'POST' && subPath === '/api/v1/backups/upload-target') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{
      fileName?: string;
      schemaVersion?: number;
      checksumSha256?: string;
      isEncrypted?: boolean;
      recordCounts?: Record<string, number>;
    }>(request);

    if (!body.fileName || !body.checksumSha256) {
      throw new HttpApiError(400, 'INVALID_BACKUP_REQUEST', 'fileName and checksumSha256 are required.');
    }

    const backupId = `bkp_${crypto.randomUUID().slice(0, 12)}`;
    const objectKey = safeObjectKey(user.userId, 'backups', body.fileName);
    const now = Date.now();

    await env.DB.prepare(
      `INSERT INTO cloud_backups (
        backup_id, owner_user_id, file_name, object_key, schema_version,
        checksum_sha256, is_encrypted, record_counts_json, size_bytes, is_verified, created_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?)`,
    )
      .bind(
        backupId,
        user.userId,
        body.fileName,
        objectKey,
        body.schemaVersion ?? 1,
        body.checksumSha256,
        body.isEncrypted === false ? 0 : 1,
        JSON.stringify(body.recordCounts ?? {}),
        now,
      )
      .run();

    const signed = await signStorageToken(objectKey, 'PUT', secrets.storageSigningSecret, 900);
    return jsonResponse({
      backupId,
      uploadUrl: `v1/backups/upload/${backupId}?sig=${encodeURIComponent(signed.token)}`,
      storageObjectKey: objectKey,
      expiresAtMillis: signed.expiresAtMillis,
    });
  }

  const backupUploadMatch = subPath.match(/^\/api\/v1\/backups\/upload\/([^/]+)$/);
  if (method === 'PUT' && backupUploadMatch) {
    const backupId = decodeURIComponent(backupUploadMatch[1]);
    const sig = url.searchParams.get('sig') ?? '';
    const rec = await env.DB.prepare(`SELECT * FROM cloud_backups WHERE backup_id = ?`)
      .bind(backupId)
      .first<Record<string, unknown>>();
    if (!rec) throw new HttpApiError(404, 'BACKUP_NOT_FOUND', 'Backup record not found.');
    if (rec.is_verified === 1) {
      throw new HttpApiError(409, 'BACKUP_ALREADY_FINALIZED', 'Backup snapshot is already verified and immutable.');
    }

    const objectKey = String(rec.object_key);
    const validSig = await verifyStorageToken(objectKey, 'PUT', sig, secrets.storageSigningSecret);
    if (!validSig) {
      throw new HttpApiError(401, 'INVALID_UPLOAD_SIGNATURE', 'Signed upload URL expired or invalid.');
    }

    const bytes = await request.arrayBuffer();
    if (bytes.byteLength === 0 || bytes.byteLength > maxBytes) {
      throw new HttpApiError(400, 'INVALID_UPLOAD_SIZE', `Upload must be between 1 and ${maxBytes} bytes.`);
    }

    const sha256 = await sha256HexBytes(bytes);
    const expectedSha = (request.headers.get('x-checksum-sha256') || String(rec.checksum_sha256)).toLowerCase();
    if (expectedSha && expectedSha !== sha256) {
      throw new HttpApiError(400, 'CHECKSUM_MISMATCH', 'SHA-256 checksum verification failed.');
    }

    await putStoredBlob(env, objectKey, bytes, 'application/octet-stream', { backupId, sha256 });

    await env.DB.prepare(`UPDATE cloud_backups SET is_verified = 1, checksum_sha256 = ?, size_bytes = ? WHERE backup_id = ?`)
      .bind(sha256, bytes.byteLength, backupId)
      .run();

    return jsonResponse({
      backupId,
      fileName: rec.file_name,
      uriOrPath: objectKey,
      schemaVersion: rec.schema_version,
      createdAtMillis: rec.created_at,
      recordCounts: JSON.parse(String(rec.record_counts_json || '{}')),
      checksumSha256: sha256,
      isEncrypted: rec.is_encrypted === 1,
      backupLocationType: env.STORAGE ? 'Cloudflare R2' : 'Cloudflare D1',
      isVerified: true,
    });
  }

  if (method === 'GET' && subPath === '/api/v1/backups') {
    const user = await requireAuth(request, env);
    const rows = await env.DB.prepare(`SELECT * FROM cloud_backups WHERE owner_user_id = ? ORDER BY created_at DESC`)
      .bind(user.userId)
      .all<Record<string, unknown>>();
    return jsonResponse(
      rows.results.map((r) => ({
        backupId: r.backup_id,
        fileName: r.file_name,
        uriOrPath: r.object_key,
        schemaVersion: r.schema_version,
        createdAtMillis: r.created_at,
        recordCounts: JSON.parse(String(r.record_counts_json || '{}')),
        checksumSha256: r.checksum_sha256,
        isEncrypted: r.is_encrypted === 1,
        backupLocationType: env.STORAGE ? 'Cloudflare R2' : 'Cloudflare D1',
        isVerified: r.is_verified === 1,
      })),
    );
  }

  if (method === 'GET' && subPath === '/api/v1/backups/export') {
    const user = await requireAuth(request, env);
    const profile = await env.DB.prepare(
      `SELECT id, email, display_name, preferred_name, email_verified, created_at FROM users WHERE id = ?`,
    )
      .bind(user.userId)
      .first<Record<string, unknown>>();
    const backups = await env.DB.prepare(
      `SELECT backup_id, file_name, schema_version, checksum_sha256, created_at FROM cloud_backups WHERE owner_user_id = ?`,
    )
      .bind(user.userId)
      .all();
    const syncItems = await env.DB.prepare(
      `SELECT domain, entity_id, entity_version, payload_json FROM sync_change_log WHERE user_id = ?`,
    )
      .bind(user.userId)
      .all();

    return jsonResponse(
      {
        schemaVersion: 1,
        exportedAtIso: new Date().toISOString(),
        credentialsExcluded: true,
        profile,
        backups: backups.results,
        syncedRecords: syncItems.results,
      },
      200,
      { 'Cache-Control': 'no-store' },
    );
  }

  const backupDownloadMatch = subPath.match(/^\/api\/v1\/backups\/([^/]+)\/download$/);
  if (method === 'GET' && backupDownloadMatch) {
    const user = await requireAuth(request, env);
    const backupId = decodeURIComponent(backupDownloadMatch[1]);
    const rec = await env.DB.prepare(`SELECT * FROM cloud_backups WHERE backup_id = ?`)
      .bind(backupId)
      .first<Record<string, unknown>>();
    if (!rec) throw new HttpApiError(404, 'BACKUP_NOT_FOUND', 'Backup not found.');
    if (rec.owner_user_id !== user.userId) {
      throw new HttpApiError(403, 'FORBIDDEN', 'Access denied.');
    }
    const bytes = await getStoredBlob(env, String(rec.object_key));
    if (!bytes) throw new HttpApiError(404, 'OBJECT_NOT_FOUND', 'Backup blob not found in storage.');
    return new Response(bytes, {
      status: 200,
      headers: {
        'Content-Type': 'application/octet-stream',
        'X-Checksum-Sha256': String(rec.checksum_sha256),
      },
    });
  }

  // ---- Media & Visual Catalog ----
  if (method === 'POST' && subPath === '/api/v1/media/upload-target') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{
      fileName?: string;
      mimeType?: string;
      sizeBytes?: number;
      checksumSha256?: string;
      householdId?: string;
    }>(request);

    const mime = (body.mimeType ?? '').trim().toLowerCase();
    if (!ALLOWED_MEDIA_MIMES.has(mime)) {
      throw new HttpApiError(400, 'UNSUPPORTED_MIME_TYPE', `Unsupported content type: ${mime}`);
    }
    const size = Number(body.sizeBytes ?? 0);
    if (!Number.isFinite(size) || size <= 0 || size > maxBytes) {
      throw new HttpApiError(400, 'PAYLOAD_TOO_LARGE', `Upload must be between 1 and ${maxBytes} bytes.`);
    }

    const assetId = `med_${crypto.randomUUID().slice(0, 12)}`;
    const objectKey = safeObjectKey(user.userId, 'media', body.fileName ?? 'asset.bin');
    await env.DB.prepare(
      `INSERT INTO media_assets (id, owner_user_id, household_id, object_key, mime_type, size_bytes, checksum_sha256, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
    )
      .bind(assetId, user.userId, body.householdId ?? null, objectKey, mime, size, body.checksumSha256 ?? '', Date.now())
      .run();

    const signed = await signStorageToken(objectKey, 'PUT', secrets.storageSigningSecret, 600);
    return jsonResponse({
      assetId,
      objectKey,
      uploadUrl: `v1/media/upload/${assetId}?sig=${encodeURIComponent(signed.token)}`,
      expiresAtMillis: signed.expiresAtMillis,
    });
  }

  const mediaUploadMatch = subPath.match(/^\/api\/v1\/media\/upload\/([^/]+)$/);
  if (method === 'PUT' && mediaUploadMatch) {
    const assetId = decodeURIComponent(mediaUploadMatch[1]);
    const sig = url.searchParams.get('sig') ?? '';
    const asset = await env.DB.prepare(`SELECT * FROM media_assets WHERE id = ? AND deleted_at IS NULL`)
      .bind(assetId)
      .first<Record<string, unknown>>();
    if (!asset) throw new HttpApiError(404, 'MEDIA_NOT_FOUND', 'Media asset not found.');
    const objectKey = String(asset.object_key);
    const valid = await verifyStorageToken(objectKey, 'PUT', sig, secrets.storageSigningSecret);
    if (!valid) throw new HttpApiError(401, 'INVALID_SIGNATURE', 'Upload signature invalid or expired.');

    const bytes = await request.arrayBuffer();
    if (bytes.byteLength === 0 || bytes.byteLength > maxBytes) {
      throw new HttpApiError(400, 'INVALID_UPLOAD_SIZE', 'Upload size exceeds limit.');
    }
    const sha256 = await sha256HexBytes(bytes);
    const expected = (request.headers.get('x-checksum-sha256') || String(asset.checksum_sha256)).toLowerCase();
    if (expected && expected !== sha256) {
      throw new HttpApiError(400, 'CHECKSUM_MISMATCH', 'SHA-256 mismatch.');
    }

    await putStoredBlob(env, objectKey, bytes, String(asset.mime_type));
    return jsonResponse({ assetId, sha256, sizeBytes: bytes.byteLength });
  }

  const mediaDownloadMatch = subPath.match(/^\/api\/v1\/media\/([^/]+)\/download$/);
  if (method === 'GET' && mediaDownloadMatch) {
    const user = await requireAuth(request, env);
    const assetId = decodeURIComponent(mediaDownloadMatch[1]);
    const asset = await env.DB.prepare(`SELECT * FROM media_assets WHERE id = ? AND deleted_at IS NULL`)
      .bind(assetId)
      .first<Record<string, unknown>>();
    if (!asset) throw new HttpApiError(404, 'MEDIA_NOT_FOUND', 'Media asset not found.');
    if (asset.owner_user_id !== user.userId) {
      if (!asset.household_id) throw new HttpApiError(403, 'FORBIDDEN', 'Access denied.');
      const member = await env.DB.prepare(
        `SELECT membership_status FROM household_members WHERE household_id = ? AND user_id = ?`,
      )
        .bind(asset.household_id, user.userId)
        .first<{ membership_status: string }>();
      if (!member || member.membership_status !== 'ACTIVE') {
        throw new HttpApiError(403, 'FORBIDDEN', 'Access denied.');
      }
    }
    const bytes = await getStoredBlob(env, String(asset.object_key));
    if (!bytes) throw new HttpApiError(404, 'OBJECT_NOT_FOUND', 'Media file not found in storage.');
    return new Response(bytes, {
      status: 200,
      headers: {
        'Content-Type': String(asset.mime_type),
        'Cache-Control': 'private, max-age=300',
      },
    });
  }

  if (method === 'GET' && subPath === '/api/v1/media/visual-catalog') {
    const cdnBase = (env.MEDIA_CDN_BASE_URL ?? '').trim() || null;
    const prefix = cdnBase ? `${cdnBase.replace(/\/$/, '')}/models` : 'remote://media/models';
    return jsonResponse(
      {
        catalogVersion: 1,
        updatedAtMillis: Date.now(),
        cdnBaseUrl: cdnBase,
        entries: [
          {
            assetId: 'dish_glb_herb_salmon_v1',
            displayName: 'Herb-Crusted Roasted Salmon Fillet',
            category: 'SEAFOOD',
            format: 'GLB',
            version: 1,
            assetUri: `${prefix}/herb_salmon_v1.glb`,
            previewImageUrl: null,
            supportedKeywords: ['salmon', 'trout', 'cod', 'fish', 'seafood', 'fillet'],
            excludedKeywords: ['pizza', 'burger', 'cake', 'galette', 'ramen'],
            associatedRecipeIds: ['rec_herb_salmon'],
            fileSizeBytes: 2450000,
            sha256: '',
            vertexCount: 18400,
            textureResolutionPx: 1024,
            hasValidUvAndScaleMetadata: true,
            attributionLicense: 'Zestory Visual Catalog',
            provenance: 'Cloudflare R2 Catalog',
          },
          {
            assetId: 'dish_glb_harvest_bowl_v1',
            displayName: 'Roasted Chickpea & Grain Harvest Bowl',
            category: 'RICE_DISHES',
            format: 'GLB',
            version: 1,
            assetUri: `${prefix}/harvest_bowl_v1.glb`,
            previewImageUrl: null,
            supportedKeywords: ['bowl', 'quinoa', 'rice', 'chickpea', 'harvest', 'grain'],
            excludedKeywords: ['galette', 'cake', 'tart', 'pizza', 'burger'],
            associatedRecipeIds: ['rec_harvest_bowl'],
            fileSizeBytes: 2180000,
            sha256: '',
            vertexCount: 16200,
            textureResolutionPx: 1024,
            hasValidUvAndScaleMetadata: true,
            attributionLicense: 'Zestory Visual Catalog',
            provenance: 'Cloudflare R2 Catalog',
          },
          {
            assetId: 'dish_glb_berry_galette_v1',
            displayName: 'Rustic Baked Berry Galette',
            category: 'DESSERTS',
            format: 'GLB',
            version: 1,
            assetUri: `${prefix}/berry_galette_v1.glb`,
            previewImageUrl: null,
            supportedKeywords: ['galette', 'tart', 'pie', 'berry', 'berries', 'pastry', 'dessert'],
            excludedKeywords: ['salmon', 'chicken', 'beef', 'burger', 'pasta', 'salad', 'ramen', 'soup'],
            associatedRecipeIds: ['rec_berry_galette'],
            fileSizeBytes: 1950000,
            sha256: '',
            vertexCount: 14800,
            textureResolutionPx: 1024,
            hasValidUvAndScaleMetadata: true,
            attributionLicense: 'Zestory Visual Catalog',
            provenance: 'Cloudflare R2 Catalog',
          },
        ],
      },
      200,
      { 'Cache-Control': 'public, max-age=3600' },
    );
  }

  return null;
}
