import type { VerifiedGoogleClaims } from './crypto.ts';
import { corsHeaders, extractRequestMeta, HttpApiError, jsonResponse } from './router.ts';
import { handleAiGatewayRoutes } from './routes/aiGateway.ts';
import { handleAuthRoutes } from './routes/auth.ts';
import { handleBackupAndMediaRoutes } from './routes/backupsAndMedia.ts';
import { handleConfigAndHealthRoutes } from './routes/configAndHealth.ts';
import { handleHouseholdRoutes } from './routes/households.ts';
import { handleSyncRoutes } from './routes/sync.ts';
import type { WorkerEnv } from './types.ts';

export interface WorkerRuntimeOverrides {
  googleVerifier?: (token: string, audiences: string[]) => Promise<VerifiedGoogleClaims>;
  fetchImpl?: typeof fetch;
}

function attachHeaders(response: Response, headers: Record<string, string>): Response {
  const nextHeaders = new Headers(response.headers);
  for (const [k, v] of Object.entries(headers)) {
    nextHeaders.set(k, v);
  }
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers: nextHeaders,
  });
}

export async function handleWorkerRequest(
  request: Request,
  env: WorkerEnv,
  overrides?: WorkerRuntimeOverrides,
): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, '') || '/';
  const method = request.method.toUpperCase();
  const baseHeaders = corsHeaders(request, env);
  const meta = extractRequestMeta(request);

  if (method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: baseHeaders });
  }

  try {
    const response =
      (await handleConfigAndHealthRoutes(method, path, env)) ??
      (await handleAuthRoutes(method, path, request, env, meta, overrides?.googleVerifier)) ??
      (await handleSyncRoutes(method, path, url, request, env)) ??
      (await handleBackupAndMediaRoutes(method, path, url, request, env)) ??
      (await handleHouseholdRoutes(method, path, request, env)) ??
      (await handleAiGatewayRoutes(method, path, request, env, meta, overrides?.fetchImpl ?? fetch));

    if (!response) {
      return attachHeaders(
        jsonResponse({ code: 'NOT_FOUND', message: `Route ${method} ${path} not found.` }, 404),
        { ...baseHeaders, 'X-Request-Id': meta.requestId },
      );
    }

    return attachHeaders(response, {
      ...baseHeaders,
      'X-Request-Id': meta.requestId,
      'X-Correlation-Id': meta.correlationId,
    });
  } catch (err) {
    if (err instanceof HttpApiError) {
      return attachHeaders(
        jsonResponse({ code: err.code, message: err.message }, err.status),
        { ...baseHeaders, 'X-Request-Id': meta.requestId },
      );
    }
    const msg = err instanceof Error ? err.message : 'Unexpected server error.';
    return attachHeaders(
      jsonResponse({ code: 'INTERNAL_SERVER_ERROR', message: msg }, 500),
      { ...baseHeaders, 'X-Request-Id': meta.requestId },
    );
  }
}

export default {
  async fetch(request: Request, env: WorkerEnv): Promise<Response> {
    return handleWorkerRequest(request, env);
  },
};
