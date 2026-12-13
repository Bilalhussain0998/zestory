package com.example.core.ads

import com.example.core.navigation.ZestoryRoutes

enum class AdPlacement(
  val key: String,
  val displayName: String,
  val defaultEnabled: Boolean,
) {
  DISCOVER_FEED(
    key = "discover_feed",
    displayName = "Discover Feed",
    defaultEnabled = true,
  ),
  RECIPE_BROWSING(
    key = "recipe_browsing",
    displayName = "Curated Recipe Browsing",
    defaultEnabled = true,
  ),
  SAVED_RECIPES(
    key = "saved_recipes",
    displayName = "Saved Recipes",
    defaultEnabled = true,
  ),
  FUTURE_EXPLORE_STRIP(
    key = "future_explore_strip",
    displayName = "Explore Strip (Reserved)",
    defaultEnabled = false,
  ),
  ;

  companion object {
    fun fromKey(key: String?): AdPlacement? =
      entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) || it.name.equals(key?.trim(), ignoreCase = true) }
  }
}

enum class AdEnvironmentMode(val label: String) {
  DEVELOPMENT_TEST("Development / Official Test Ads"),
  PRODUCTION("Production Inventory"),
}

enum class AdErrorCategory(val label: String) {
  NETWORK_UNAVAILABLE("Network Unavailable"),
  NO_FILL("No Ad Fill"),
  TIMEOUT("Request Timeout"),
  CONSENT_BLOCKED("Awaiting Consent"),
  INVALID_CONFIG("Configuration Missing or Invalid"),
  THROTTLED("Frequency / Cooldown Active"),
  SDK_UNINITIALIZED("Ads SDK Unavailable"),
  SDK_FAILURE("SDK Load Error"),
}

data class AdPolicyConfig(
  val environmentMode: AdEnvironmentMode,
  val appId: String,
  val configVersion: Int = 1,
  val minSupportedAppVersion: String = "1.0.0",
  val enabledPlacements: Set<AdPlacement> = setOf(
    AdPlacement.DISCOVER_FEED,
    AdPlacement.RECIPE_BROWSING,
    AdPlacement.SAVED_RECIPES,
  ),
  val placementUnitIds: Map<AdPlacement, String> = emptyMap(),
  val minCooldownMillisPerPlacement: Long = 90_000L,
  val globalMinIntervalMillis: Long = 20_000L,
  val maxRequestsPerSession: Int = 12,
  val maxRetryCountPerPlacement: Int = 1,
  val adCacheTtlMillis: Long = 10 * 60_000L,
  val requestTimeoutMillis: Long = 10_000L,
  val allowNonPersonalizedFallback: Boolean = true,
  val missingConfigurationWarnings: List<String> = emptyList(),
  val isRemoteConfigApplied: Boolean = false,
) {
  fun adUnitIdFor(placement: AdPlacement): String? =
    placementUnitIds[placement]?.takeIf { it.isNotBlank() }

  fun isPlacementEnabled(placement: AdPlacement): Boolean =
    placement in enabledPlacements && !adUnitIdFor(placement).isNullOrBlank()
}

data class AdConsentState(
  val consentFlowCompleted: Boolean = false,
  val canRequestAds: Boolean = false,
  val personalizedAdsAllowed: Boolean = false,
  val isPrivacyOptionsRequired: Boolean = false,
  val lastUpdatedMillis: Long? = null,
  val statusLabel: String = "Checking regional ad privacy preferences",
  val lastError: String? = null,
)

interface AdHandle {
  val placement: AdPlacement
  val adUnitId: String
  val headline: String
  val body: String?
  val callToAction: String?
  val advertiser: String?
  val loadedAtMillis: Long
  val isTestAd: Boolean

  fun isExpired(nowMillis: Long, ttlMillis: Long): Boolean =
    nowMillis - loadedAtMillis >= ttlMillis

  fun destroy()
}

sealed interface AdSlotUiState {
  data object Disabled : AdSlotUiState
  data object Idle : AdSlotUiState
  data object Loading : AdSlotUiState
  data class Loaded(
    val adHandle: AdHandle,
    val isNonPersonalized: Boolean,
  ) : AdSlotUiState

  data class Unavailable(
    val category: AdErrorCategory,
    val message: String,
  ) : AdSlotUiState
}

data class AdPlacementMetrics(
  val placement: AdPlacement,
  val requestAttempts: Int = 0,
  val loadSuccesses: Int = 0,
  val impressions: Int = 0,
  val failuresByCategory: Map<AdErrorCategory, Int> = emptyMap(),
  val lastRequestAtMillis: Long? = null,
  val lastSuccessAtMillis: Long? = null,
)

data class AdAnalyticsSnapshot(
  val totalRequests: Int = 0,
  val totalLoads: Int = 0,
  val totalImpressions: Int = 0,
  val totalFailures: Int = 0,
  val byPlacement: Map<AdPlacement, AdPlacementMetrics> = AdPlacement.entries.associateWith {
    AdPlacementMetrics(placement = it)
  },
)

/**
 * Explicit structural safeguard preventing advertisements from ever appearing inside
 * protected utility, camera, AI generation, cooking, food safety, auth, or privacy workflows.
 */
object ProhibitedAdWorkflows {
  val prohibitedRoutes: Set<String> = setOf(
    ZestoryRoutes.SCAN,
    ZestoryRoutes.INGREDIENT_REVIEW,
    ZestoryRoutes.GUIDED_COOKING,
    ZestoryRoutes.FOOD_SAFETY_WORKSPACE,
    ZestoryRoutes.ACCOUNT_MANAGEMENT,
    ZestoryRoutes.CONSENT_MANAGEMENT,
    ZestoryRoutes.BACKUP_AND_RESTORE,
    ZestoryRoutes.DATA_EXPORT_IMPORT,
    ZestoryRoutes.SECURITY_CENTER,
    ZestoryRoutes.PRIVACY_DASHBOARD,
    ZestoryRoutes.RECIPE_DETAIL,
    "ai_generation",
    "ai_recipe_studio",
    "timer_overlay",
    "camera_preview",
    "image_upload_processing",
  )

  fun isPlacementAllowedInRoute(route: String?, placement: AdPlacement): Boolean {
    if (route.isNullOrBlank()) return false
    val baseRoute = route.substringBefore("/").substringBefore("?")
    if (prohibitedRoutes.any { prohibited ->
        val baseProhibited = prohibited.substringBefore("/").substringBefore("?")
        route.equals(prohibited, ignoreCase = true) || baseRoute.equals(baseProhibited, ignoreCase = true)
      }
    ) {
      return false
    }
    return when (placement) {
      AdPlacement.DISCOVER_FEED, AdPlacement.RECIPE_BROWSING ->
        baseRoute.equals(ZestoryRoutes.DISCOVER, ignoreCase = true)
      AdPlacement.SAVED_RECIPES ->
        baseRoute.equals(ZestoryRoutes.SAVED, ignoreCase = true)
      AdPlacement.FUTURE_EXPLORE_STRIP ->
        baseRoute.equals(ZestoryRoutes.DISCOVER, ignoreCase = true)
    }
  }
}
