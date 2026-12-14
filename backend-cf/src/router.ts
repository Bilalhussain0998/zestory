import { resolveSecrets, verifyJwtHs256 } from './crypto.ts';
import type { AuthPrincipal, RequestMeta, WorkerEnv } from './types.ts';

export class HttpApiError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function extractRequestMeta(request: Request): RequestMeta {
  return {
    requestId: request.headers.get('x-request-id') || `req_${crypto.randomUUID().slice(0, 12)}`,
    correlationId: request.headers.get('x-correlation-id') || `corr_${crypto.randomUUID().slice(0, 12)}`,
    appVersion: request.headers.get('x-app-version') || '1.0.0',
  };
}

export function corsHeaders(request: Request, env: WorkerEnv): Record<string, string> {
  const configured = (env.CORS_ALLOWED_ORIGINS ?? '*').trim();
  const origin = request.headers.get('origin');
  let allowOrigin = '*';
  if (configured !== '*' && origin) {
    const allowed = configured
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    allowOrigin = allowed.includes(origin) ? origin : allowed[0] ?? 'null';
  }
  return {
    'Access-Control-Allow-Origin': allowOrigin,
    'Access-Control-Allow-Methods': 'GET, POST, PUT, PATCH, DELETE, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization, X-Request-Id, X-Correlation-Id, X-App-Version, X-Checksum-Sha256',
    'X-Content-Type-Options': 'nosniff',
    'X-Frame-Options': 'DENY',
  };
}

export function jsonResponse(
  data: unknown,
  status = 200,
  extraHeaders: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      ...extraHeaders,
    },
  });
}

export async function readJsonBody<T = Record<string, unknown>>(request: Request): Promise<T> {
  try {
    return (await request.json()) as T;
  } catch {
    throw new HttpApiError(400, 'INVALID_JSON', 'Request body must be valid JSON.');
  }
}

export async function requireAuth(request: Request, env: WorkerEnv): Promise<AuthPrincipal> {
  const header = request.headers.get('authorization') ?? '';
  if (!header.startsWith('Bearer ')) {
    throw new HttpApiError(401, 'UNAUTHORIZED', 'Bearer access token is required.');
  }
  const token = header.slice('Bearer '.length).trim();
  const secrets = resolveSecrets(env);
  const claims = await verifyJwtHs256<{ sub?: string; sid?: string; email?: string | null; type?: string }>(
    token,
    secrets.jwtAccessSecret,
  );
  if (!claims || !claims.sub || !claims.sid || claims.type !== 'access') {
    throw new HttpApiError(401, 'INVALID_ACCESS_TOKEN', 'Access token invalid or expired.');
  }

  const session = await env.DB.prepare(
    `SELECT session_id, is_revoked, expires_at FROM account_sessions WHERE session_id = ? AND user_id = ?`,
  )
    .bind(claims.sid, claims.sub)
    .first<{ session_id: string; is_revoked: number; expires_at: number }>();

  if (!session || session.is_revoked === 1 || session.expires_at < Date.now()) {
    throw new HttpApiError(401, 'SESSION_REVOKED', 'Session expired or revoked.');
  }

  return {
    userId: claims.sub,
    sessionId: claims.sid,
    email: claims.email ?? null,
  };
}

export async function optionalAuth(request: Request, env: WorkerEnv): Promise<AuthPrincipal | null> {
  const header = request.headers.get('authorization') ?? '';
  if (!header.startsWith('Bearer ')) {
    return null;
  }
  try {
    return await requireAuth(request, env);
  } catch {
    return null;
  }
}

export async function recordAudit(
  env: WorkerEnv,
  userId: string | null,
  action: string,
  severity: 'INFO' | 'WARNING' | 'CRITICAL',
  resourceType: string,
  outcome: string,
  detail: string,
  correlationId: string,
) {
  await env.DB.prepare(
    `INSERT INTO audit_logs (id, user_id, action, severity, resource_type, outcome, detail, correlation_id, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  )
    .bind(
      `aud_${crypto.randomUUID().slice(0, 12)}`,
      userId,
      action,
      severity,
      resourceType,
      outcome,
      detail,
      correlationId,
      Date.now(),
    )
    .run();
}
