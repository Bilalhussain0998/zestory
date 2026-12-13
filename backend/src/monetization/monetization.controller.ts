import { Controller, Get, Header } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Public } from '../common/decorators/auth.decorators';
import { cleanEnv } from '../common/config/env.config';

export interface MonetizationRemoteConfigResponse {
  configVersion: number;
  minSupportedAppVersion: string;
  adsEnabled: boolean;
  enabledPlacements: string[];
  placementUnitIds: Record<string, string>;
  minCooldownSecondsPerPlacement: number;
  globalMinIntervalSeconds: number;
  maxRequestsPerSession: number;
  maxRetryCountPerPlacement: number;
  allowNonPersonalizedFallback: boolean;
}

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

@ApiTags('Remote Config')
@Controller('v1/config/monetization')
export class MonetizationController {
  @Public()
  @Get()
  @Header('Cache-Control', 'public, max-age=300')
  @ApiOperation({
    summary: 'Public non-secret AdMob placement policy & frequency configuration',
  })
  getMonetizationConfig(): MonetizationRemoteConfigResponse {
    const adsEnabledRaw = cleanEnv(process.env.ADMOB_ADS_ENABLED).toLowerCase();
    const adsEnabled = adsEnabledRaw === '' ? true : adsEnabledRaw === 'true' || adsEnabledRaw === '1';

    const placementsRaw = cleanEnv(process.env.ADMOB_ENABLED_PLACEMENTS);
    const enabledPlacements = placementsRaw
      ? placementsRaw
          .split(',')
          .map((item) => item.trim().toLowerCase())
          .filter((item) => ALLOWED_PLACEMENTS.has(item))
      : ['discover_feed', 'recipe_browsing', 'saved_recipes'];

    const unitCandidates: Record<string, string> = {
      discover_feed: cleanEnv(process.env.ADMOB_NATIVE_DISCOVER_ID),
      recipe_browsing: cleanEnv(process.env.ADMOB_NATIVE_BROWSING_ID),
      saved_recipes: cleanEnv(process.env.ADMOB_NATIVE_SAVED_ID),
      future_explore_strip: cleanEnv(process.env.ADMOB_NATIVE_EXPLORE_ID),
    };

    const placementUnitIds: Record<string, string> = {};
    for (const [placement, unitId] of Object.entries(unitCandidates)) {
      if (unitId && AD_UNIT_ID_PATTERN.test(unitId)) {
        placementUnitIds[placement] = unitId;
      }
    }

    const npaRaw = cleanEnv(process.env.ADMOB_ALLOW_NPA_FALLBACK).toLowerCase();
    const allowNonPersonalizedFallback = npaRaw === '' ? true : npaRaw === 'true' || npaRaw === '1';

    return {
      configVersion: parsePositiveInt(process.env.ADMOB_CONFIG_VERSION, 1, 1, 10000),
      minSupportedAppVersion: cleanEnv(process.env.ADMOB_MIN_APP_VERSION) || '1.0.0',
      adsEnabled,
      enabledPlacements,
      placementUnitIds,
      minCooldownSecondsPerPlacement: parsePositiveInt(process.env.ADMOB_COOLDOWN_SECONDS, 90, 15, 3600),
      globalMinIntervalSeconds: parsePositiveInt(process.env.ADMOB_GLOBAL_INTERVAL_SECONDS, 20, 5, 600),
      maxRequestsPerSession: parsePositiveInt(process.env.ADMOB_MAX_REQUESTS_PER_SESSION, 12, 0, 60),
      maxRetryCountPerPlacement: parsePositiveInt(process.env.ADMOB_MAX_RETRIES, 1, 0, 3),
      allowNonPersonalizedFallback,
    };
  }
}
