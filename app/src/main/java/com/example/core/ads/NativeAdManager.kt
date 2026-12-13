package com.example.core.ads

import android.content.Context
import android.os.Bundle
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class GoogleNativeAdHandle(
  val nativeAd: NativeAd,
  override val placement: AdPlacement,
  override val adUnitId: String,
  override val loadedAtMillis: Long,
  override val isTestAd: Boolean,
) : AdHandle {
  private val destroyed = AtomicBoolean(false)

  override val headline: String
    get() = nativeAd.headline.orEmpty()
  override val body: String?
    get() = nativeAd.body
  override val callToAction: String?
    get() = nativeAd.callToAction
  override val advertiser: String?
    get() = nativeAd.advertiser

  override fun destroy() {
    if (destroyed.compareAndSet(false, true)) {
      runCatching { nativeAd.destroy() }
    }
  }
}

sealed interface AdLoadOutcome {
  data class Success(val adHandle: AdHandle) : AdLoadOutcome
  data class Failure(val category: AdErrorCategory, val message: String) : AdLoadOutcome
}

interface NativeAdLoaderGateway {
  suspend fun loadNativeAd(
    context: Context?,
    placement: AdPlacement,
    adUnitId: String,
    personalizedAdsAllowed: Boolean,
    isTestMode: Boolean,
    onImpressionRecorded: () -> Unit,
  ): AdLoadOutcome
}

class GoogleAdMobNativeAdLoader(
  private val clock: () -> Long = { System.currentTimeMillis() },
) : NativeAdLoaderGateway {
  override suspend fun loadNativeAd(
    context: Context?,
    placement: AdPlacement,
    adUnitId: String,
    personalizedAdsAllowed: Boolean,
    isTestMode: Boolean,
    onImpressionRecorded: () -> Unit,
  ): AdLoadOutcome {
    if (context == null) {
      return AdLoadOutcome.Failure(AdErrorCategory.SDK_FAILURE, "Android context unavailable for ad request.")
    }
    return runCatching {
      suspendCancellableCoroutine { cont ->
        val settled = AtomicBoolean(false)
        val loader = AdLoader.Builder(context.applicationContext, adUnitId)
          .forNativeAd { nativeAd ->
            val handle = GoogleNativeAdHandle(
              nativeAd = nativeAd,
              placement = placement,
              adUnitId = adUnitId,
              loadedAtMillis = clock(),
              isTestAd = isTestMode || AdMobConfigProvider.isOfficialTestId(adUnitId),
            )
            if (settled.compareAndSet(false, true) && cont.isActive) {
              cont.resume(AdLoadOutcome.Success(handle))
            } else {
              handle.destroy()
            }
          }
          .withAdListener(
            object : AdListener() {
              override fun onAdFailedToLoad(error: LoadAdError) {
                val category = when (error.code) {
                  AdRequest.ERROR_CODE_NETWORK_ERROR -> AdErrorCategory.NETWORK_UNAVAILABLE
                  AdRequest.ERROR_CODE_NO_FILL -> AdErrorCategory.NO_FILL
                  AdRequest.ERROR_CODE_INVALID_REQUEST,
                  AdRequest.ERROR_CODE_APP_ID_MISSING -> AdErrorCategory.INVALID_CONFIG
                  else -> AdErrorCategory.SDK_FAILURE
                }
                if (settled.compareAndSet(false, true) && cont.isActive) {
                  cont.resume(AdLoadOutcome.Failure(category, error.message))
                }
              }

              override fun onAdImpression() {
                onImpressionRecorded()
              }
            },
          )
          .withNativeAdOptions(
            NativeAdOptions.Builder()
              .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
              .build(),
          )
          .build()

        val requestBuilder = AdRequest.Builder()
        if (!personalizedAdsAllowed) {
          val npaExtras = Bundle().apply { putString("npa", "1") }
          requestBuilder.addNetworkExtrasBundle(AdMobAdapter::class.java, npaExtras)
        }
        loader.loadAd(requestBuilder.build())
      }
    }.getOrElse { t ->
      AdLoadOutcome.Failure(AdErrorCategory.SDK_FAILURE, t.message ?: "Native ad load exception.")
    }
  }
}

/**
 * Centralized placement-scoped Native Ad Manager handling:
 * - In-flight request deduplication (recomposition and multi-navigation safe)
 * - TTL caching per placement so revisiting screens reuses valid ads without extra network calls
 * - NativeAd memory cleanup on expiration and app shutdown
 * - Consent, frequency caps, timeouts, and failure collapsing
 */
class NativeAdManager(
  private val appContext: Context?,
  private val configProvider: AdMobConfigProvider,
  private val consentManager: AdConsentManager,
  private val sdkInitializer: AdSdkInitializer,
  private val frequencyPolicy: AdFrequencyPolicyEngine,
  private val analyticsTracker: AdAnalyticsTracker,
  private val loaderGateway: NativeAdLoaderGateway = GoogleAdMobNativeAdLoader(),
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val placementMutexes = AdPlacement.entries.associateWith { Mutex() }
  private val inFlightPlacements = mutableSetOf<AdPlacement>()

  private val _slotStates = MutableStateFlow<Map<AdPlacement, AdSlotUiState>>(
    AdPlacement.entries.associateWith { AdSlotUiState.Idle },
  )
  val slotStates: StateFlow<Map<AdPlacement, AdSlotUiState>> = _slotStates.asStateFlow()

  fun stateFor(placement: AdPlacement): AdSlotUiState =
    _slotStates.value[placement] ?: AdSlotUiState.Idle

  fun requestAdIfEligible(placement: AdPlacement, currentRoute: String?) {
    managerScope.launch {
      loadAdIfEligibleSuspend(placement, currentRoute)
    }
  }

  suspend fun loadAdIfEligibleSuspend(
    placement: AdPlacement,
    currentRoute: String?,
  ): AdSlotUiState {
    val mutex = placementMutexes.getValue(placement)
    return mutex.withLock {
      val now = clock()
      val policy = configProvider.currentPolicy
      val consent = consentManager.current
      val currentSlot = _slotStates.value[placement] ?: AdSlotUiState.Idle

      // 1. Prohibited workflow check always wins immediately
      if (!ProhibitedAdWorkflows.isPlacementAllowedInRoute(currentRoute, placement)) {
        updateState(placement, AdSlotUiState.Disabled)
        return@withLock AdSlotUiState.Disabled
      }

      if (!policy.isPlacementEnabled(placement)) {
        destroyLoadedIfAny(currentSlot)
        updateState(placement, AdSlotUiState.Disabled)
        return@withLock AdSlotUiState.Disabled
      }

      // 2. Reuse fresh cached native ad without re-requesting (recomposition & rotation safe)
      if (currentSlot is AdSlotUiState.Loaded &&
        !currentSlot.adHandle.isExpired(now, policy.adCacheTtlMillis)
      ) {
        return@withLock currentSlot
      }

      // 3. Deduplicate concurrent calls
      if (placement in inFlightPlacements) {
        return@withLock currentSlot
      }

      // 4. Evaluate consent, SDK, connectivity, cooldowns & session caps
      val decision = frequencyPolicy.evaluateRequest(
        placement = placement,
        currentRoute = currentRoute,
        policy = policy,
        consentState = consent,
        sdkReady = sdkInitializer.isReady,
        isVersionSupported = configProvider.isAppVersionSupported(policy),
      )

      if (decision is AdPolicyDecision.Blocked) {
        if (currentSlot is AdSlotUiState.Loaded && currentSlot.adHandle.isExpired(now, policy.adCacheTtlMillis)) {
          currentSlot.adHandle.destroy()
        }
        val next = AdSlotUiState.Unavailable(decision.category, decision.reason)
        updateState(placement, next)
        return@withLock next
      }

      val adUnitId = policy.adUnitIdFor(placement)
        ?: return@withLock AdSlotUiState.Disabled

      inFlightPlacements += placement
      destroyLoadedIfAny(currentSlot)
      updateState(placement, AdSlotUiState.Loading)
      frequencyPolicy.recordAttempt(placement)
      analyticsTracker.recordRequestAttempt(placement)

      try {
        val outcome = try {
          withTimeout(policy.requestTimeoutMillis) {
            loaderGateway.loadNativeAd(
              context = appContext,
              placement = placement,
              adUnitId = adUnitId,
              personalizedAdsAllowed = consent.personalizedAdsAllowed,
              isTestMode = policy.environmentMode == AdEnvironmentMode.DEVELOPMENT_TEST,
              onImpressionRecorded = { analyticsTracker.recordImpression(placement) },
            )
          }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
          AdLoadOutcome.Failure(AdErrorCategory.TIMEOUT, "Native ad request timed out.")
        }

        val finalState = when (outcome) {
          is AdLoadOutcome.Success -> {
            frequencyPolicy.recordSuccess(placement)
            analyticsTracker.recordLoadSuccess(placement)
            AdSlotUiState.Loaded(
              adHandle = outcome.adHandle,
              isNonPersonalized = !consent.personalizedAdsAllowed,
            )
          }
          is AdLoadOutcome.Failure -> {
            frequencyPolicy.recordFailure(placement)
            analyticsTracker.recordLoadFailure(placement, outcome.category)
            AdSlotUiState.Unavailable(outcome.category, outcome.message)
          }
        }
        updateState(placement, finalState)
        return@withLock finalState
      } finally {
        inFlightPlacements -= placement
      }
    }
  }

  fun onConsentOrConfigUpdated() {
    val consent = consentManager.current
    val policy = configProvider.currentPolicy
    if (!consent.canRequestAds || !configProvider.isAppVersionSupported(policy)) {
      clearLoadedAds()
    }
  }

  fun clearLoadedAds() {
    _slotStates.update { map ->
      map.mapValues { (placement, state) ->
        destroyLoadedIfAny(state)
        if (configProvider.currentPolicy.isPlacementEnabled(placement)) AdSlotUiState.Idle else AdSlotUiState.Disabled
      }
    }
  }

  fun shutdown() {
    clearLoadedAds()
    managerScope.cancel()
  }

  private fun destroyLoadedIfAny(state: AdSlotUiState) {
    if (state is AdSlotUiState.Loaded) {
      state.adHandle.destroy()
    }
  }

  private fun updateState(placement: AdPlacement, state: AdSlotUiState) {
    _slotStates.update { current -> current + (placement to state) }
  }
}
