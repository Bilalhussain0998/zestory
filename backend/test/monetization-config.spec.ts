import { MonetizationController } from '../src/monetization/monetization.controller';

describe('MonetizationController (Public Non-Secret Remote Config)', () => {
  const originalEnv = { ...process.env };

  afterEach(() => {
    process.env = { ...originalEnv };
  });

  it('returns safe default placements and frequency caps without exposing secrets', () => {
    delete process.env.ADMOB_ADS_ENABLED;
    delete process.env.ADMOB_ENABLED_PLACEMENTS;
    delete process.env.ADMOB_NATIVE_DISCOVER_ID;

    const controller = new MonetizationController();
    const res = controller.getMonetizationConfig();

    expect(res.adsEnabled).toBe(true);
    expect(res.configVersion).toBe(1);
    expect(res.minSupportedAppVersion).toBe('1.0.0');
    expect(res.enabledPlacements).toEqual(['discover_feed', 'recipe_browsing', 'saved_recipes']);
    expect(res.placementUnitIds).toEqual({});
    expect(res.allowNonPersonalizedFallback).toBe(true);
  });

  it('filters invalid placement names and malformed AdMob unit IDs', () => {
    process.env.ADMOB_ADS_ENABLED = 'true';
    process.env.ADMOB_ENABLED_PLACEMENTS = 'discover_feed,invalid_slot,saved_recipes';
    process.env.ADMOB_NATIVE_DISCOVER_ID = 'ca-app-pub-1234567890123456/1234567890';
    process.env.ADMOB_NATIVE_SAVED_ID = 'not-a-valid-admob-id';
    process.env.ADMOB_COOLDOWN_SECONDS = '180';

    const controller = new MonetizationController();
    const res = controller.getMonetizationConfig();

    expect(res.enabledPlacements).toEqual(['discover_feed', 'saved_recipes']);
    expect(res.placementUnitIds).toEqual({
      discover_feed: 'ca-app-pub-1234567890123456/1234567890',
    });
    expect(res.minCooldownSecondsPerPlacement).toBe(180);
  });
});
