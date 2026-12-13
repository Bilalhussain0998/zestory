package com.example.core.ads

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import com.example.core.common.AppConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@JsonClass(generateAdapter = true)
data class MonetizationRemoteConfigWireDto(
  val configVersion: Int = 1,
  val minSupportedAppVersion: String = "1.0.0",
  val adsEnabled: Boolean = true,
  val enabledPlacements: List<String> = listOf("discover_feed", "recipe_browsing", "saved_recipes"),
  val placementUnitIds: Map<String, String> = emptyMap(),
  val minCooldownSecondsPerPlacement: Int = 90,
  val globalMinIntervalSeconds: Int = 20,
  val maxRequestsPerSession: Int = 12,
  val maxRetryCountPerPlacement: Int = 1,
  val allowNonPersonalizedFallback: Boolean = true,
)

data class AdBuildIdentifiers(
  val appId: String,
  val nativeDiscoverId: String,
  val nativeBrowsingId: String,
  val nativeSavedId: String,
  val nativeExploreId: String,
) {
  fun unitIdFor(placement: AdPlacement): String = when (placement) {
    AdPlacement.DISCOVER_FEED -> nativeDiscoverId
    AdPlacement.RECIPE_BROWSING -> nativeBrowsingId
    AdPlacement.SAVED_RECIPES -> nativeSavedId
    AdPlacement.FUTURE_EXPLORE_STRIP -> nativeExploreId
  }

  companion object {
    fun fromBuildConfig(): AdBuildIdentifiers = AdBuildIdentifiers(
      appId = BuildConfig.ADMOB_PROD_APP_ID,
      nativeDiscoverId = BuildConfig.ADMOB_PROD_NATIVE_DISCOVER_ID,
      nativeBrowsingId = BuildConfig.ADMOB_PROD_NATIVE_BROWSING_ID,
      nativeSavedId = BuildConfig.ADMOB_PROD_NATIVE_SAVED_ID,
      nativeExploreId = BuildConfig.ADMOB_PROD_NATIVE_EXPLORE_ID,
    )
  }
}

/**
 * Central AdMob configuration provider guaranteeing:
 * 1. Debug/development builds ALWAYS use official Google test IDs and never hit production inventory.
 * 2. Production builds require explicit, format-validated IDs from build configuration or remote config,
 *    never falling back to hardcoded test inventory.
 * 3. Optional remote config is cached locally and applied safely with strict validation and version gates.
 */
class AdMobConfigProvider(
  context: Context? = null,
  private val isDebugBuild: Boolean = BuildConfig.DEBUG,
  private val currentAppVersion: String = AppConfig.APP_VERSION,
  private val buildIdentifiers: AdBuildIdentifiers = AdBuildIdentifiers.fromBuildConfig(),
) {
  companion object {
    // Official Google AdMob Sample Identifiers (https://developers.google.com/admob/android/test-ads)
    const val OFFICIAL_TEST_APP_ID: String = "ca-app-pub-3940256099942544~3347511713"
    const val OFFICIAL_TEST_NATIVE_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/2247696110"

    private const val PREFS_NAME = "zestory_monetization_config_cache"
    private const val KEY_REMOTE_CONFIG_JSON = "remote_config_json"

    private val APP_ID_REGEX = Regex("^ca-app-pub-\\d{16}~\\d{10}$")
    private val AD_UNIT_ID_REGEX = Regex("^ca-app-pub-\\d{16}/\\d{10}$")

    fun isValidAppId(id: String?): Boolean = !id.isNullOrBlank() && APP_ID_REGEX.matches(id.trim())
    fun isValidAdUnitId(id: String?): Boolean = !id.isNullOrBlank() && AD_UNIT_ID_REGEX.matches(id.trim())
    fun isOfficialTestId(id: String?): Boolean =
      id?.trim()?.startsWith("ca-app-pub-3940256099942544") == true

    fun compareSemVer(current: String, minimum: String): Int {
      val cParts = current.trim().split(".").map { it.toIntOrNull() ?: 0 }
      val mParts = minimum.trim().split(".").map { it.toIntOrNull() ?: 0 }
      val maxLen = maxOf(cParts.size, mParts.size)
      for (i in 0 until maxLen) {
        val c = cParts.getOrElse(i) { 0 }
        val m = mParts.getOrElse(i) { 0 }
        if (c != m) return c.compareTo(m)
      }
      return 0
    }
  }

  private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  private val adapter = moshi.adapter(MonetizationRemoteConfigWireDto::class.java)
  private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private var inMemoryRemoteDto: MonetizationRemoteConfigWireDto? = loadCachedRemoteConfig()
  private val _policyConfig = MutableStateFlow(buildEffectiveConfig(inMemoryRemoteDto))
  val policyConfig: StateFlow<AdPolicyConfig> = _policyConfig.asStateFlow()

  val currentPolicy: AdPolicyConfig
    get() = _policyConfig.value

  fun isAppVersionSupported(policy: AdPolicyConfig = currentPolicy): Boolean =
    compareSemVer(currentAppVersion, policy.minSupportedAppVersion) >= 0

  fun applyRemoteConfig(dto: MonetizationRemoteConfigWireDto): AdPolicyConfig {
    inMemoryRemoteDto = dto
    prefs?.edit()?.putString(KEY_REMOTE_CONFIG_JSON, adapter.toJson(dto))?.apply()
    val rebuilt = buildEffectiveConfig(dto)
    _policyConfig.value = rebuilt
    return rebuilt
  }

  fun clearRemoteConfigForReset() {
    inMemoryRemoteDto = null
    prefs?.edit()?.remove(KEY_REMOTE_CONFIG_JSON)?.apply()
    _policyConfig.value = buildEffectiveConfig(null)
  }

  private fun loadCachedRemoteConfig(): MonetizationRemoteConfigWireDto? {
    val json = prefs?.getString(KEY_REMOTE_CONFIG_JSON, null) ?: return null
    return runCatching { adapter.fromJson(json) }.getOrNull()
  }

  private fun buildEffectiveConfig(remote: MonetizationRemoteConfigWireDto?): AdPolicyConfig {
    val warnings = mutableListOf<String>()

    val baseEnabledPlacements = if (remote != null) {
      if (!remote.adsEnabled) {
        emptySet()
      } else {
        remote.enabledPlacements.mapNotNull { AdPlacement.fromKey(it) }.toSet()
      }
    } else {
      AdPlacement.entries.filter { it.defaultEnabled }.toSet()
    }

    val cooldownMs = ((remote?.minCooldownSecondsPerPlacement ?: 90).coerceIn(15, 3600)) * 1000L
    val globalIntervalMs = ((remote?.globalMinIntervalSeconds ?: 20).coerceIn(5, 600)) * 1000L
    val maxSessionRequests = (remote?.maxRequestsPerSession ?: 12).coerceIn(0, 60)
    val maxRetries = (remote?.maxRetryCountPerPlacement ?: 1).coerceIn(0, 3)
    val minVersion = remote?.minSupportedAppVersion?.takeIf { it.isNotBlank() } ?: "1.0.0"

    if (compareSemVer(currentAppVersion, minVersion) < 0) {
      warnings += "Ad serving paused: app version $currentAppVersion is below minimum supported $minVersion."
    }

    if (isDebugBuild) {
      // STRICT ENVIRONMENT SEPARATION:
      // Debug builds always enforce official Google test IDs and discard any production unit overrides.
      val unitIds = AdPlacement.entries.associateWith { OFFICIAL_TEST_NATIVE_AD_UNIT_ID }
      return AdPolicyConfig(
        environmentMode = AdEnvironmentMode.DEVELOPMENT_TEST,
        appId = OFFICIAL_TEST_APP_ID,
        configVersion = remote?.configVersion ?: 1,
        minSupportedAppVersion = minVersion,
        enabledPlacements = baseEnabledPlacements,
        placementUnitIds = unitIds,
        minCooldownMillisPerPlacement = cooldownMs,
        globalMinIntervalMillis = globalIntervalMs,
        maxRequestsPerSession = maxSessionRequests,
        maxRetryCountPerPlacement = maxRetries,
        allowNonPersonalizedFallback = remote?.allowNonPersonalizedFallback ?: true,
        missingConfigurationWarnings = warnings,
        isRemoteConfigApplied = remote != null,
      )
    }

    // PRODUCTION MODE: Never use official Google test IDs or placeholder strings.
    val resolvedAppId = buildIdentifiers.appId.trim()
    val validAppId = isValidAppId(resolvedAppId) && !isOfficialTestId(resolvedAppId)
    if (!validAppId) {
      warnings += "Production AdMob App ID (ZESTORY_ADMOB_APP_ID) is missing or invalid."
    }

    val validPlacements = mutableSetOf<AdPlacement>()
    val unitIdMap = mutableMapOf<AdPlacement, String>()
    for (placement in baseEnabledPlacements) {
      val remoteUnit = remote?.placementUnitIds?.get(placement.key)?.trim().orEmpty()
      val buildUnit = buildIdentifiers.unitIdFor(placement).trim()
      val candidate = buildUnit.ifBlank { remoteUnit }

      when {
        candidate.isBlank() -> {
          warnings += "Missing production ad unit ID for ${placement.key}."
        }
        isOfficialTestId(candidate) -> {
          warnings += "Rejected Google test ad unit ID for ${placement.key} in production build."
        }
        !isValidAdUnitId(candidate) -> {
          warnings += "Malformed AdMob unit ID for ${placement.key}."
        }
        validAppId -> {
          validPlacements += placement
          unitIdMap[placement] = candidate
        }
      }
    }

    return AdPolicyConfig(
      environmentMode = AdEnvironmentMode.PRODUCTION,
      appId = if (validAppId) resolvedAppId else "",
      configVersion = remote?.configVersion ?: 1,
      minSupportedAppVersion = minVersion,
      enabledPlacements = validPlacements,
      placementUnitIds = unitIdMap,
      minCooldownMillisPerPlacement = cooldownMs,
      globalMinIntervalMillis = globalIntervalMs,
      maxRequestsPerSession = maxSessionRequests,
      maxRetryCountPerPlacement = maxRetries,
      allowNonPersonalizedFallback = remote?.allowNonPersonalizedFallback ?: true,
      missingConfigurationWarnings = warnings,
      isRemoteConfigApplied = remote != null,
    )
  }
}
