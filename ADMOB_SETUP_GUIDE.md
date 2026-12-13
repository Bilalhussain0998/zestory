# Zestory Google AdMob & UMP Setup Guide

Zestory is **100% free and strictly ad-supported**—there are **no subscriptions, no premium plans, no paid credits, and no feature paywalls**. Every kitchen feature (CameraX scanner, ingredient recognition, AI recipe studio, inventory, planning, and guided cooking) remains freely accessible.

---

## 1. AdMob & UMP SDK Overview
Zestory integrates:
- **Google Mobile Ads SDK** (`com.google.android.gms:play-services-ads`) for Native Advanced ads (`NativeAdView` embedded in Jetpack Compose `AndroidView`).
- **Google User Messaging Platform (UMP) SDK** (`com.google.android.ump:user-messaging-platform`) for GDPR/EEA/UK/US privacy consent collection and regional privacy-options updates.

---

## 2. Environment Separation (Development Test vs. Production)

| Build Type | AdMob App ID | Native Ad Unit IDs | Enforcement |
| :--- | :--- | :--- | :--- |
| **`debug`** | Official Google Test ID (`ca-app-pub-3940256099942544~3347511713`) | Official Google Test Native ID (`ca-app-pub-3940256099942544/2247696110`) | `app/build.gradle.kts` (`manifestPlaceholders["admobAppId"]`) and `AdMobConfigProvider` strictly override production values in debug builds so development devices never hit production inventory. |
| **`release`** | Configured via `ZESTORY_ADMOB_APP_ID` | Configured via `ZESTORY_ADMOB_NATIVE_*_ID` or optional backend remote config | `AdMobConfigProvider` validates official `ca-app-pub-XXXXXXXXXXXXXXXX~NNNNNNNNNN` / `/` syntax and disables unconfigured placements cleanly instead of falling back to test IDs in release. |

---

## 3. Manual Setup in Google AdMob Console
1. Sign in to **[AdMob](https://admob.google.com/)** and register your Android app using Zestory's `applicationId`:
   - `com.aistudio.zestory.k7m2xp`
2. Copy the **AdMob App ID** (`ca-app-pub-...~...`).
3. Create **Native Advanced** ad units for Zestory's approved browsing placements:
   - **Discover Feed**: `ZESTORY_ADMOB_NATIVE_DISCOVER_ID`
   - **Curated Recipe Browsing**: `ZESTORY_ADMOB_NATIVE_BROWSING_ID`
   - **Saved Recipes**: `ZESTORY_ADMOB_NATIVE_SAVED_ID`
   - *(Optional future browsing slot, disabled by default)*: `ZESTORY_ADMOB_NATIVE_EXPLORE_ID`
4. Wait for AdMob account/app review before expecting live production fill.
5. Configure **Privacy & messaging** inside AdMob for EEA/UK (GDPR) and US state regulations so the UMP SDK can display the consent form on first launch when regionally required.
6. Set up your `app-ads.txt` file on your developer website domain once published.

---

## 4. Configuring Release Identifiers Safely (Without Hardcoding)
Do **not** commit real production AdMob App IDs or Ad Unit IDs to Git.

Pass them via Gradle properties, AI Studio / CI environment variables, or local un-committed `.env` (loaded via `System.getenv` / `project.findProperty` in `app/build.gradle.kts`):

```bash
export ZESTORY_ADMOB_APP_ID="ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY"
export ZESTORY_ADMOB_NATIVE_DISCOVER_ID="ca-app-pub-XXXXXXXXXXXXXXXX/1111111111"
export ZESTORY_ADMOB_NATIVE_BROWSING_ID="ca-app-pub-XXXXXXXXXXXXXXXX/2222222222"
export ZESTORY_ADMOB_NATIVE_SAVED_ID="ca-app-pub-XXXXXXXXXXXXXXXX/3333333333"
```

---

## 5. Optional Backend Remote Config (`GET /api/v1/config/monetization`)
Zestory includes an optional public NestJS endpoint (`backend/src/monetization/monetization.controller.ts`) controlled via backend environment variables (`ADMOB_ADS_ENABLED`, `ADMOB_ENABLED_PLACEMENTS`, `ADMOB_NATIVE_*_ID`, `ADMOB_COOLDOWN_SECONDS`, `ADMOB_GLOBAL_INTERVAL_SECONDS`, `ADMOB_MAX_REQUESTS_PER_SESSION`, `ADMOB_MIN_APP_VERSION`).
- Contains **zero secrets** or API credentials.
- Android caches the last valid remote config locally and always falls back to safe local defaults when offline or when `AppConfig.isBackendConfigured` is `false`.

---

## 6. Approved vs. Strictly Prohibited Placements
- **Approved Native Placements Only**:
  - **Discover Feed** (between editorial cuisine strips and recommendations)
  - **Curated Recipe Browsing** (between curated collections)
  - **Saved Recipes** (only after non-empty saved recipe cards)
- **Strictly Prohibited Workflows (`ProhibitedAdWorkflows` guard)**:
  - Live CameraX scanner & camera preview
  - Ingredient detection, selection, and review
  - Image upload / AI recipe generation & studio workflows
  - Active guided cooking mode, timers, and food safety alerts
  - Authentication, consent management, account deletion, backup, export/import
  - Forced interstitial ads or paywall/rewarded-unlock gates

---

## 7. Policy, Disclosure & UMP Consent Flow
- Every rendered native ad includes an explicit **`Ad`** attribution pill (`Sponsored Partner`), distinct card background (`#F8F6EF`), and accessible CTA (`minHeight = 48.dp`), and **collapses cleanly (`0.dp`)** when unavailable or offline.
- **UMP Lifecycle**: `MainActivity` refreshes consent asynchronously without blocking launch; `MobileAds.initialize` runs on a background dispatcher only when `canRequestAds == true`.
- **Non-Personalized Ads (`npa=1`)**: When personalized ad consent is declined/withheld via TCF, `NativeAdManager` automatically attaches `npa = "1"` via `AdMobAdapter`.
- **Revoking / Updating Consent**: Users can reopen Google UMP privacy settings anytime via **Profile → Privacy Dashboard → Advertising & Ad Privacy Options → Manage Ad Privacy Options** when required in their region.

---

## 8. Verifying Test Ads Before Play Release
1. Build and run a `debug` build: verify Google test Native Ads display the **`Test Ad`** badge cleanly in Discover and Saved screens.
2. Disconnect network / toggle Airplane mode: confirm Discover and Saved screens collapse ad slots with **zero layout shift** and full offline functionality.
3. Run automated verification suites:
   - Android: `./gradlew :app:testDebugUnitTest` (`ZestoryPhase19AdMobTest`)
   - Backend: `npm --prefix backend test && npm --prefix backend run build`
4. Verify `Release` APK builds only with real production `ZESTORY_ADMOB_*` values or intentionally disabled unconfigured placements before submitting to Google Play.
