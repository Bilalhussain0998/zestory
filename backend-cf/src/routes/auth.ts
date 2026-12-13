import {
  hashPasswordPbkdf2,
  resolveSecrets,
  sha256HexString,
  signJwtHs256,
  verifyGoogleIdToken,
  verifyJwtHs256,
  verifyPasswordPbkdf2,
  type VerifiedGoogleClaims,
} from '../crypto.ts';
import { HttpApiError, jsonResponse, readJsonBody, recordAudit, requireAuth } from '../router.ts';
import type { RequestMeta, WorkerEnv } from '../types.ts';

interface UserRow {
  id: string;
  email: string | null;
  display_name: string;
  preferred_name: string;
  email_verified: number;
  deleted_at: number | null;
}

interface SessionRow {
  session_id: string;
  user_id: string;
  device_id: string;
  device_name: string;
  auth_method: string;
  email: string | null;
  refresh_token_hash: string;
  token_family_id: string;
  is_revoked: number;
  expires_at: number;
  created_at: number;
  last_active_at: number;
}

async function issueSessionTokens(
  env: WorkerEnv,
  user: UserRow,
  authMethod: 'EMAIL_PASSWORD' | 'GOOGLE' | 'NONE_GUEST',
  deviceId: string,
  deviceName: string,
  existingSessionId?: string,
  existingFamilyId?: string,
) {
  const secrets = resolveSecrets(env);
  const accessTtlSec = Number(env.JWT_ACCESS_TTL_SECONDS ?? 900) || 900;
  const refreshTtlDays = Number(env.JWT_REFRESH_TTL_DAYS ?? 30) || 30;
  const now = Date.now();
  const expiresAt = now + refreshTtlDays * 24 * 3600 * 1000;
  const sessionId = existingSessionId || `sess_${crypto.randomUUID().slice(0, 12)}`;
  const familyId = existingFamilyId || `fam_${crypto.randomUUID().slice(0, 10)}`;

  const refreshToken = await signJwtHs256(
    { sub: user.id, sid: sessionId, fam: familyId, type: 'refresh' },
    secrets.jwtRefreshSecret,
    refreshTtlDays * 24 * 3600,
  );
  const accessToken = await signJwtHs256(
    { sub: user.id, sid: sessionId, email: user.email, type: 'access' },
    secrets.jwtAccessSecret,
    accessTtlSec,
  );
  const refreshHash = await sha256HexString(refreshToken);

  if (existingSessionId) {
    await env.DB.prepare(
      `UPDATE account_sessions
       SET refresh_token_hash = ?, last_active_at = ?, expires_at = ?
       WHERE session_id = ?`,
    )
      .bind(refreshHash, now, expiresAt, sessionId)
      .run();
  } else {
    await env.DB.prepare(
      `INSERT INTO account_sessions (
        session_id, user_id, device_id, device_name, auth_method, email,
        refresh_token_hash, token_family_id, is_revoked, expires_at, created_at, last_active_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?)`,
    )
      .bind(
        sessionId,
        user.id,
        deviceId || 'unknown_device',
        deviceName || 'Android Device',
        authMethod,
        user.email,
        refreshHash,
        familyId,
        expiresAt,
        now,
        now,
      )
      .run();
  }

  return {
    userId: user.id,
    email: user.email,
    displayName: user.display_name,
    authMethod,
    emailVerified: user.email_verified === 1,
    sessionInfo: {
      sessionId,
      userId: user.id,
      deviceId: deviceId || 'unknown_device',
      deviceName: deviceName || 'Android Device',
      authMethod,
      email: user.email,
      emailVerified: user.email_verified === 1,
      isCurrentDevice: true,
      createdAtMillis: now,
      lastActiveAtMillis: now,
      expiresAtMillis: expiresAt,
      isRevoked: false,
    },
    accessToken,
    refreshToken,
  };
}

export async function handleAuthRoutes(
  method: string,
  subPath: string,
  request: Request,
  env: WorkerEnv,
  meta: RequestMeta,
  customGoogleVerifier?: (token: string, audiences: string[]) => Promise<VerifiedGoogleClaims>,
): Promise<Response | null> {
  if (method === 'POST' && subPath === '/api/v1/auth/signup') {
    const body = await readJsonBody<{
      email?: string;
      passwordPlaintext?: string;
      displayName?: string;
      deviceId?: string;
      deviceName?: string;
    }>(request);
    const email = (body.email ?? '').trim().toLowerCase();
    const password = body.passwordPlaintext ?? '';
    if (!email || !email.includes('@') || password.length < 8) {
      throw new HttpApiError(400, 'INVALID_SIGNUP_INPUT', 'Valid email and password (min 8 chars) required.');
    }

    const existing = await env.DB.prepare(`SELECT id, deleted_at FROM users WHERE email = ?`)
      .bind(email)
      .first<{ id: string; deleted_at: number | null }>();
    if (existing) {
      if (existing.deleted_at) {
        throw new HttpApiError(409, 'ACCOUNT_DELETION_PENDING', 'Account pending deletion cannot re-register yet.');
      }
      throw new HttpApiError(409, 'EMAIL_EXISTS', 'An account with this email already exists.');
    }

    const now = Date.now();
    const userId = `usr_${crypto.randomUUID().slice(0, 12)}`;
    const displayName = (body.displayName ?? '').trim() || 'Chef';
    const passwordHash = await hashPasswordPbkdf2(password);

    await env.DB.batch([
      env.DB.prepare(
        `INSERT INTO users (id, email, display_name, preferred_name, email_verified, created_at, updated_at)
         VALUES (?, ?, ?, ?, 0, ?, ?)`,
      ).bind(userId, email, displayName, displayName, now, now),
      env.DB.prepare(
        `INSERT INTO auth_identities (id, user_id, provider_type, provider_sub, password_hash, created_at)
         VALUES (?, ?, 'EMAIL_PASSWORD', ?, ?, ?)`,
      ).bind(`id_${crypto.randomUUID().slice(0, 12)}`, userId, email, passwordHash, now),
    ]);

    await recordAudit(env, userId, 'AUTH_SIGNUP', 'INFO', 'User', 'SUCCESS', 'Account registered', meta.correlationId);
    const session = await issueSessionTokens(
      env,
      { id: userId, email, display_name: displayName, preferred_name: displayName, email_verified: 0, deleted_at: null },
      'EMAIL_PASSWORD',
      body.deviceId ?? 'device',
      body.deviceName ?? 'Android',
    );
    return jsonResponse(session, 201);
  }

  if (method === 'POST' && subPath === '/api/v1/auth/login') {
    const body = await readJsonBody<{
      email?: string;
      passwordPlaintext?: string;
      deviceId?: string;
      deviceName?: string;
    }>(request);
    const email = (body.email ?? '').trim().toLowerCase();
    const password = body.passwordPlaintext ?? '';

    const user = await env.DB.prepare(
      `SELECT u.id, u.email, u.display_name, u.preferred_name, u.email_verified, u.deleted_at, i.password_hash
       FROM users u
       LEFT JOIN auth_identities i ON i.user_id = u.id AND i.provider_type = 'EMAIL_PASSWORD'
       WHERE u.email = ?`,
    )
      .bind(email)
      .first<UserRow & { password_hash: string | null }>();

    const ok = user && !user.deleted_at && user.password_hash && (await verifyPasswordPbkdf2(password, user.password_hash));
    if (!ok || !user) {
      await recordAudit(env, null, 'AUTH_FAILURE', 'WARNING', 'AccountSession', 'REJECTED', 'Invalid credentials', meta.correlationId);
      throw new HttpApiError(401, 'INVALID_CREDENTIALS', 'Invalid email or password.');
    }

    await recordAudit(env, user.id, 'AUTH_LOGIN', 'INFO', 'AccountSession', 'SUCCESS', 'Email login succeeded', meta.correlationId);
    const session = await issueSessionTokens(
      env,
      user,
      'EMAIL_PASSWORD',
      body.deviceId ?? 'device',
      body.deviceName ?? 'Android',
    );
    return jsonResponse(session);
  }

  if (method === 'POST' && subPath === '/api/v1/auth/google') {
    const clientIds = (env.GOOGLE_OAUTH_CLIENT_IDS ?? '')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    if (clientIds.length === 0) {
      throw new HttpApiError(400, 'GOOGLE_AUTH_UNCONFIGURED', 'GOOGLE_OAUTH_CLIENT_IDS is not configured on Worker.');
    }

    const body = await readJsonBody<{ googleIdToken?: string; deviceId?: string; deviceName?: string }>(request);
    if (!body.googleIdToken) {
      throw new HttpApiError(400, 'GOOGLE_TOKEN_REQUIRED', 'googleIdToken is required.');
    }

    let claims: VerifiedGoogleClaims;
    try {
      claims = await verifyGoogleIdToken(body.googleIdToken, clientIds, customGoogleVerifier);
    } catch {
      await recordAudit(env, null, 'AUTH_FAILURE', 'WARNING', 'GoogleSignIn', 'REJECTED', 'Invalid Google ID token', meta.correlationId);
      throw new HttpApiError(401, 'INVALID_GOOGLE_TOKEN', 'Google ID token verification failed.');
    }

    let user = await env.DB.prepare(
      `SELECT u.id, u.email, u.display_name, u.preferred_name, u.email_verified, u.deleted_at
       FROM users u
       JOIN auth_identities i ON i.user_id = u.id
       WHERE i.provider_type = 'GOOGLE_ID_TOKEN' AND i.provider_sub = ?`,
    )
      .bind(claims.sub)
      .first<UserRow>();

    const now = Date.now();
    if (!user) {
      const existingByEmail = await env.DB.prepare(
        `SELECT id, email, display_name, preferred_name, email_verified, deleted_at FROM users WHERE email = ?`,
      )
        .bind(claims.email)
        .first<UserRow>();

      if (existingByEmail) {
        if (existingByEmail.deleted_at) {
          throw new HttpApiError(409, 'ACCOUNT_DELETION_PENDING', 'Account is pending deletion.');
        }
        await env.DB.batch([
          env.DB.prepare(
            `INSERT INTO auth_identities (id, user_id, provider_type, provider_sub, created_at)
             VALUES (?, ?, 'GOOGLE_ID_TOKEN', ?, ?)`,
          ).bind(`id_${crypto.randomUUID().slice(0, 12)}`, existingByEmail.id, claims.sub, now),
          env.DB.prepare(`UPDATE users SET email_verified = ?, updated_at = ? WHERE id = ?`).bind(
            claims.emailVerified ? 1 : existingByEmail.email_verified,
            now,
            existingByEmail.id,
          ),
        ]);
        user = {
          ...existingByEmail,
          email_verified: claims.emailVerified ? 1 : existingByEmail.email_verified,
        };
      } else {
        const userId = `usr_${crypto.randomUUID().slice(0, 12)}`;
        await env.DB.batch([
          env.DB.prepare(
            `INSERT INTO users (id, email, display_name, preferred_name, email_verified, created_at, updated_at)
             VALUES (?, ?, ?, ?, ?, ?, ?)`,
          ).bind(userId, claims.email, claims.name, claims.name, claims.emailVerified ? 1 : 0, now, now),
          env.DB.prepare(
            `INSERT INTO auth_identities (id, user_id, provider_type, provider_sub, created_at)
             VALUES (?, ?, 'GOOGLE_ID_TOKEN', ?, ?)`,
          ).bind(`id_${crypto.randomUUID().slice(0, 12)}`, userId, claims.sub, now),
        ]);
        user = {
          id: userId,
          email: claims.email,
          display_name: claims.name,
          preferred_name: claims.name,
          email_verified: claims.emailVerified ? 1 : 0,
          deleted_at: null,
        };
      }
    }

    if (user.deleted_at) {
      throw new HttpApiError(409, 'ACCOUNT_DELETION_PENDING', 'Account is pending deletion.');
    }

    await recordAudit(env, user.id, 'AUTH_GOOGLE_LOGIN', 'INFO', 'AccountSession', 'SUCCESS', 'Google login succeeded', meta.correlationId);
    const session = await issueSessionTokens(
      env,
      user,
      'GOOGLE',
      body.deviceId ?? 'device',
      body.deviceName ?? 'Android',
    );
    return jsonResponse(session);
  }

  if (method === 'POST' && subPath === '/api/v1/auth/refresh') {
    const secrets = resolveSecrets(env);
    const body = await readJsonBody<{ refreshToken?: string; deviceId?: string }>(request);
    const decoded = body.refreshToken
      ? await verifyJwtHs256<{ sub?: string; sid?: string; fam?: string; type?: string }>(
          body.refreshToken,
          secrets.jwtRefreshSecret,
        )
      : null;

    if (!decoded?.sub || !decoded.sid || !decoded.fam || decoded.type !== 'refresh') {
      throw new HttpApiError(401, 'INVALID_REFRESH_TOKEN', 'Refresh token invalid or expired.');
    }

    const session = await env.DB.prepare(`SELECT * FROM account_sessions WHERE session_id = ?`)
      .bind(decoded.sid)
      .first<SessionRow>();

    if (!session || session.user_id !== decoded.sub) {
      throw new HttpApiError(401, 'SESSION_NOT_FOUND', 'Session does not exist.');
    }

    const presentedHash = await sha256HexString(body.refreshToken!);
    if (session.is_revoked === 1 || session.refresh_token_hash !== presentedHash || session.expires_at < Date.now()) {
      await env.DB.prepare(`UPDATE account_sessions SET is_revoked = 1 WHERE token_family_id = ?`)
        .bind(session.token_family_id)
        .run();
      await recordAudit(
        env,
        decoded.sub,
        'REFRESH_REUSE_DETECTED',
        'CRITICAL',
        'AccountSession',
        'REVOKED_FAMILY',
        'Refresh token reuse invalidated token family',
        meta.correlationId,
      );
      throw new HttpApiError(401, 'REFRESH_REUSE_DETECTED', 'Refresh token already rotated or revoked.');
    }

    const user = await env.DB.prepare(
      `SELECT id, email, display_name, preferred_name, email_verified, deleted_at FROM users WHERE id = ?`,
    )
      .bind(decoded.sub)
      .first<UserRow>();
    if (!user || user.deleted_at) {
      throw new HttpApiError(401, 'ACCOUNT_UNAVAILABLE', 'Account unavailable.');
    }

    const rotated = await issueSessionTokens(
      env,
      user,
      (session.auth_method as 'EMAIL_PASSWORD' | 'GOOGLE' | 'NONE_GUEST') || 'EMAIL_PASSWORD',
      body.deviceId || session.device_id,
      session.device_name,
      session.session_id,
      session.token_family_id,
    );
    return jsonResponse(rotated);
  }

  if (method === 'POST' && subPath === '/api/v1/auth/verify-email') {
    const body = await readJsonBody<{ email?: string }>(request);
    const email = (body.email ?? '').trim().toLowerCase();
    const user = email
      ? await env.DB.prepare(`SELECT id, deleted_at FROM users WHERE email = ?`).bind(email).first<{ id: string; deleted_at: number | null }>()
      : null;
    if (user && !user.deleted_at) {
      const tokenHash = await sha256HexString(crypto.randomUUID());
      const now = Date.now();
      await env.DB.prepare(
        `INSERT INTO verification_tokens (id, user_id, purpose, token_hash, expires_at, created_at)
         VALUES (?, ?, 'EMAIL_VERIFY', ?, ?, ?)`,
      )
        .bind(`vt_${crypto.randomUUID().slice(0, 12)}`, user.id, tokenHash, now + 24 * 3600 * 1000, now)
        .run();
    }
    return jsonResponse(true);
  }

  if (method === 'POST' && subPath === '/api/v1/auth/password-reset') {
    const body = await readJsonBody<{ email?: string }>(request);
    const email = (body.email ?? '').trim().toLowerCase();
    const user = email
      ? await env.DB.prepare(`SELECT id, deleted_at FROM users WHERE email = ?`).bind(email).first<{ id: string; deleted_at: number | null }>()
      : null;
    if (user && !user.deleted_at) {
      const tokenHash = await sha256HexString(crypto.randomUUID());
      const now = Date.now();
      await env.DB.prepare(
        `INSERT INTO verification_tokens (id, user_id, purpose, token_hash, expires_at, created_at)
         VALUES (?, ?, 'PASSWORD_RESET', ?, ?, ?)`,
      )
        .bind(`vt_${crypto.randomUUID().slice(0, 12)}`, user.id, tokenHash, now + 3600 * 1000, now)
        .run();
    }
    return jsonResponse(true);
  }

  if (method === 'GET' && subPath === '/api/v1/auth/sessions') {
    const user = await requireAuth(request, env);
    const rows = await env.DB.prepare(
      `SELECT * FROM account_sessions WHERE user_id = ? AND is_revoked = 0 ORDER BY last_active_at DESC`,
    )
      .bind(user.userId)
      .all<SessionRow>();
    const dbUser = await env.DB.prepare(`SELECT email_verified FROM users WHERE id = ?`)
      .bind(user.userId)
      .first<{ email_verified: number }>();

    return jsonResponse(
      rows.results.map((s) => ({
        sessionId: s.session_id,
        userId: s.user_id,
        deviceId: s.device_id,
        deviceName: s.device_name,
        authMethod: s.auth_method,
        email: s.email,
        emailVerified: dbUser?.email_verified === 1,
        isCurrentDevice: s.session_id === user.sessionId,
        createdAtMillis: s.created_at,
        lastActiveAtMillis: s.last_active_at,
        expiresAtMillis: s.expires_at,
        isRevoked: s.is_revoked === 1,
      })),
    );
  }

  if (method === 'DELETE' && subPath.startsWith('/api/v1/auth/sessions/')) {
    const user = await requireAuth(request, env);
    const sessionId = subPath.slice('/api/v1/auth/sessions/'.length).trim();
    const target = await env.DB.prepare(`SELECT session_id, user_id FROM account_sessions WHERE session_id = ?`)
      .bind(sessionId)
      .first<{ session_id: string; user_id: string }>();
    if (!target || target.user_id !== user.userId) {
      throw new HttpApiError(404, 'SESSION_NOT_FOUND', 'Session not found.');
    }
    await env.DB.prepare(`UPDATE account_sessions SET is_revoked = 1 WHERE session_id = ?`).bind(sessionId).run();
    return jsonResponse(true);
  }

  if (method === 'POST' && subPath === '/api/v1/auth/logout') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{ sessionId?: string }>(request);
    const targetId = body.sessionId || user.sessionId;
    await env.DB.prepare(`UPDATE account_sessions SET is_revoked = 1 WHERE session_id = ? AND user_id = ?`)
      .bind(targetId, user.userId)
      .run();
    return jsonResponse(true);
  }

  if (method === 'DELETE' && subPath === '/api/v1/account') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{ reauthVerificationToken?: string }>(request);
    if (!body.reauthVerificationToken || body.reauthVerificationToken.trim().length < 6) {
      throw new HttpApiError(400, 'REAUTH_REQUIRED', 'Recent reauthentication token is required to delete account.');
    }

    const ownedHousehold = await env.DB.prepare(
      `SELECT id FROM households WHERE owner_user_id = ? AND deleted_at IS NULL LIMIT 1`,
    )
      .bind(user.userId)
      .first<{ id: string }>();
    if (ownedHousehold) {
      const otherMembers = await env.DB.prepare(
        `SELECT count(*) as cnt FROM household_members WHERE household_id = ? AND user_id != ? AND membership_status = 'ACTIVE'`,
      )
        .bind(ownedHousehold.id, user.userId)
        .first<{ cnt: number }>();
      if ((otherMembers?.cnt ?? 0) > 0) {
        throw new HttpApiError(
          409,
          'HOUSEHOLD_OWNERSHIP_TRANSFER_REQUIRED',
          'Transfer ownership of households with active members before deleting account.',
        );
      }
    }

    const now = Date.now();
    await env.DB.batch([
      env.DB.prepare(`UPDATE users SET deleted_at = ?, updated_at = ? WHERE id = ?`).bind(now, now, user.userId),
      env.DB.prepare(`UPDATE account_sessions SET is_revoked = 1 WHERE user_id = ?`).bind(user.userId),
    ]);
    await recordAudit(env, user.userId, 'ACCOUNT_DELETION_REQUESTED', 'WARNING', 'User', 'SOFT_DELETED', 'Account scheduled for deletion', meta.correlationId);
    return jsonResponse({
      contractId: `del_${user.userId.slice(0, 8)}_${now}`,
      status: 'PENDING_DELETION',
      submittedAtMillis: now,
      retentionGracePeriodHours: 72,
    });
  }

  return null;
}
