package com.example.core.ads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

fun interface NetworkAvailabilityChecker {
  fun isNetworkConnected(): Boolean
}

class AndroidNetworkAvailabilityChecker(private val context: Context) : NetworkAvailabilityChecker {
  override fun isNetworkConnected(): Boolean {
    return runCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
  }
}

sealed interface AdPolicyDecision {
  data object Allowed : AdPolicyDecision
  data class Blocked(val category: AdErrorCategory, val reason: String) : AdPolicyDecision
}

/**
 * Enforces cooldowns, global request spacing, retry bounds, session caps,
 * regional consent gating, version compatibility, and prohibited route protection.
 */
class AdFrequencyPolicyEngine(
  private val networkChecker: NetworkAvailabilityChecker,
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private val lock = Any()
  private var sessionRequestCount: Int = 0
  private var lastGlobalRequestMillis: Long = 0L
  private val lastPlacementRequestMillis = mutableMapOf<AdPlacement, Long>()
  private val consecutiveFailuresByPlacement = mutableMapOf<AdPlacement, Int>()

  fun evaluateRequest(
    placement: AdPlacement,
    currentRoute: String?,
    policy: AdPolicyConfig,
    consentState: AdConsentState,
    sdkReady: Boolean,
    isVersionSupported: Boolean,
  ): AdPolicyDecision = synchronized(lock) {
    if (!ProhibitedAdWorkflows.isPlacementAllowedInRoute(currentRoute, placement)) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.INVALID_CONFIG,
        reason = "Ad placement blocked on route '$currentRoute'.",
      )
    }
    if (!isVersionSupported) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.INVALID_CONFIG,
        reason = "App version below minimum supported monetization version.",
      )
    }
    if (!policy.isPlacementEnabled(placement)) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.INVALID_CONFIG,
        reason = "Placement ${placement.key} is disabled or unconfigured.",
      )
    }
    if (policy.environmentMode == AdEnvironmentMode.DEVELOPMENT_TEST &&
      !AdMobConfigProvider.isOfficialTestId(policy.adUnitIdFor(placement))
    ) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.INVALID_CONFIG,
        reason = "Development build refused non-test ad unit ID.",
      )
    }
    if (!consentState.canRequestAds) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.CONSENT_BLOCKED,
        reason = "Consent required or pending before requesting ads.",
      )
    }
    if (!sdkReady) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.SDK_UNINITIALIZED,
        reason = "Mobile Ads SDK initialization not ready.",
      )
    }
    if (!networkChecker.isNetworkConnected()) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.NETWORK_UNAVAILABLE,
        reason = "Device offline; skipping ad network request.",
      )
    }
    if (sessionRequestCount >= policy.maxRequestsPerSession) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.THROTTLED,
        reason = "Session ad request cap (${policy.maxRequestsPerSession}) reached.",
      )
    }
    val now = clock()
    if (lastGlobalRequestMillis > 0L && now - lastGlobalRequestMillis < policy.globalMinIntervalMillis) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.THROTTLED,
        reason = "Global request spacing active.",
      )
    }
    val lastForPlacement = lastPlacementRequestMillis[placement] ?: 0L
    if (lastForPlacement > 0L && now - lastForPlacement < policy.minCooldownMillisPerPlacement) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.THROTTLED,
        reason = "Cooldown active for ${placement.displayName}.",
      )
    }
    val failures = consecutiveFailuresByPlacement[placement] ?: 0
    if (failures > policy.maxRetryCountPerPlacement) {
      return AdPolicyDecision.Blocked(
        category = AdErrorCategory.THROTTLED,
        reason = "Max retry limit reached for ${placement.displayName}.",
      )
    }
    return AdPolicyDecision.Allowed
  }

  fun recordAttempt(placement: AdPlacement) = synchronized(lock) {
    val now = clock()
    sessionRequestCount += 1
    lastGlobalRequestMillis = now
    lastPlacementRequestMillis[placement] = now
  }

  fun recordSuccess(placement: AdPlacement) = synchronized(lock) {
    consecutiveFailuresByPlacement[placement] = 0
  }

  fun recordFailure(placement: AdPlacement) = synchronized(lock) {
    consecutiveFailuresByPlacement[placement] = (consecutiveFailuresByPlacement[placement] ?: 0) + 1
  }

  fun resetSession() = synchronized(lock) {
    sessionRequestCount = 0
    lastGlobalRequestMillis = 0L
    lastPlacementRequestMillis.clear()
    consecutiveFailuresByPlacement.clear()
  }
}
