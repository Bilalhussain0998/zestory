package com.example.core.ads

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Privacy-conscious monetization diagnostics tracker.
 * Records only aggregated session counts derived directly from real SDK / policy callbacks.
 * Never fabricates impressions or revenue, and never logs personal user data.
 */
class AdAnalyticsTracker(
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private val _snapshot = MutableStateFlow(AdAnalyticsSnapshot())
  val snapshot: StateFlow<AdAnalyticsSnapshot> = _snapshot.asStateFlow()

  fun recordRequestAttempt(placement: AdPlacement) {
    val now = clock()
    _snapshot.update { current ->
      val prev = current.byPlacement[placement] ?: AdPlacementMetrics(placement)
      val nextMetrics = prev.copy(
        requestAttempts = prev.requestAttempts + 1,
        lastRequestAtMillis = now,
      )
      current.copy(
        totalRequests = current.totalRequests + 1,
        byPlacement = current.byPlacement + (placement to nextMetrics),
      )
    }
  }

  fun recordLoadSuccess(placement: AdPlacement) {
    val now = clock()
    _snapshot.update { current ->
      val prev = current.byPlacement[placement] ?: AdPlacementMetrics(placement)
      val nextMetrics = prev.copy(
        loadSuccesses = prev.loadSuccesses + 1,
        lastSuccessAtMillis = now,
      )
      current.copy(
        totalLoads = current.totalLoads + 1,
        byPlacement = current.byPlacement + (placement to nextMetrics),
      )
    }
  }

  fun recordLoadFailure(placement: AdPlacement, category: AdErrorCategory) {
    _snapshot.update { current ->
      val prev = current.byPlacement[placement] ?: AdPlacementMetrics(placement)
      val updatedFailures = prev.failuresByCategory.toMutableMap()
      updatedFailures[category] = (updatedFailures[category] ?: 0) + 1
      val nextMetrics = prev.copy(failuresByCategory = updatedFailures.toMap())
      current.copy(
        totalFailures = current.totalFailures + 1,
        byPlacement = current.byPlacement + (placement to nextMetrics),
      )
    }
  }

  fun recordImpression(placement: AdPlacement) {
    _snapshot.update { current ->
      val prev = current.byPlacement[placement] ?: AdPlacementMetrics(placement)
      val nextMetrics = prev.copy(impressions = prev.impressions + 1)
      current.copy(
        totalImpressions = current.totalImpressions + 1,
        byPlacement = current.byPlacement + (placement to nextMetrics),
      )
    }
  }

  fun resetForTesting() {
    _snapshot.value = AdAnalyticsSnapshot()
  }
}
