import { jsonResponse } from '../router.ts';
import type { WorkerEnv } from '../types.ts';

const AD_UNIT_ID_PATTERN = /^ca-app-pub-\d{16}\/\d{10}$/;
const ALLOWED_PLACEMENTS = new Set([
  'discover_feed',
  'recipe_browsing',
  'saved_recipes',
  'future_explore_strip',
]);

function parsePositiveInt(raw: string | undefined, fallback: number, min: number, max: number): number {
  const parsed = Number.parseInt((raw ?? '').trim(), 10);
  if (!Number.isFinite(parsed)) return fallback;
  return Math.max(min, Math.min(max, parsed));
}

export async function handleConfigAndHealthRoutes(
  method: string,
  subPath: string,
  env: WorkerEnv,
): Promise<Response | null> {
  if (method === 'GET' && subPath === '/api/v1/health') {
    return jsonResponse({
      status: 'ok',
      runtime: 'cloudflare-workers',
      timestampIso: new Date().toISOString(),
    });
  }

  if (method === 'GET' && subPath === '/api/v1/health/ready') {
    let dbOk = false;
    try {
      const row = await env.DB.prepare('SELECT 1 as ok').first<{ ok: number }>();
      dbOk = row?.ok === 1;
    } catch {
      dbOk = false;
    }
    const r2Bound = Boolean(env.STORAGE);
    const openRouterConfigured = Boolean((env.OPENROUTER_API_KEY ?? '').trim());
    const ready = dbOk;
    return jsonResponse(
      {
        status: ready ? 'ready' : 'degraded',
        checks: {
          d1: dbOk ? 'UP' : 'DOWN',
          r2Storage: r2Bound ? 'BOUND' : 'D1_BLOB_FALLBACK',
          openRouterAi: openRouterConfigured ? 'CONFIGURED' : 'NOT_CONFIGURED',
        },
        timestampIso: new Date().toISOString(),
      },
      ready ? 200 : 503,
    );
  }

  if (method === 'GET' && subPath === '/api/v1/config/monetization') {
    const adsRaw = (env.ADMOB_ADS_ENABLED ?? 'true').trim().toLowerCase();
    const adsEnabled = adsRaw === '' ? true : adsRaw === 'true' || adsRaw === '1';

    const placementsRaw = (env.ADMOB_ENABLED_PLACEMENTS ?? '').trim();
    const enabledPlacements = placementsRaw
      ? placementsRaw
          .split(',')
          .map((s) => s.trim().toLowerCase())
          .filter((s) => ALLOWED_PLACEMENTS.has(s))
      : ['discover_feed', 'recipe_browsing', 'saved_recipes'];

    const unitCandidates: Record<string, string> = {
      discover_feed: (env.ADMOB_NATIVE_DISCOVER_ID ?? '').trim(),
      recipe_browsing: (env.ADMOB_NATIVE_BROWSING_ID ?? '').trim(),
      saved_recipes: (env.ADMOB_NATIVE_SAVED_ID ?? '').trim(),
      future_explore_strip: (env.ADMOB_NATIVE_EXPLORE_ID ?? '').trim(),
    };
    const placementUnitIds: Record<string, string> = {};
    for (const [k, v] of Object.entries(unitCandidates)) {
      if (v && AD_UNIT_ID_PATTERN.test(v)) placementUnitIds[k] = v;
    }

    const npaRaw = (env.ADMOB_ALLOW_NPA_FALLBACK ?? 'true').trim().toLowerCase();
    return jsonResponse(
      {
        configVersion: parsePositiveInt(env.ADMOB_CONFIG_VERSION, 1, 1, 10000),
        minSupportedAppVersion: (env.ADMOB_MIN_APP_VERSION ?? '').trim() || '1.0.0',
        adsEnabled,
        enabledPlacements,
        placementUnitIds,
        minCooldownSecondsPerPlacement: parsePositiveInt(env.ADMOB_COOLDOWN_SECONDS, 90, 15, 3600),
        globalMinIntervalSeconds: parsePositiveInt(env.ADMOB_GLOBAL_INTERVAL_SECONDS, 20, 5, 600),
        maxRequestsPerSession: parsePositiveInt(env.ADMOB_MAX_REQUESTS_PER_SESSION, 12, 0, 60),
        maxRetryCountPerPlacement: parsePositiveInt(env.ADMOB_MAX_RETRIES, 1, 0, 3),
        allowNonPersonalizedFallback: npaRaw === '' ? true : npaRaw === 'true' || npaRaw === '1',
      },
      200,
      { 'Cache-Control': 'public, max-age=300' },
    );
  }

  return null;
}
