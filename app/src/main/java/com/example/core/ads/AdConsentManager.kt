package com.example.core.ads

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class ConsentPlatformResult(
  val canRequestAds: Boolean,
  val personalizedAdsAllowed: Boolean,
  val isPrivacyOptionsRequired: Boolean,
  val statusLabel: String,
  val errorMessage: String? = null,
)

interface ConsentPlatformClient {
  suspend fun gatherConsent(activity: Activity): ConsentPlatformResult
  suspend fun showPrivacyOptions(activity: Activity): ConsentPlatformResult
  fun currentCachedState(context: Context): AdConsentState?
}

/**
 * Production Google UMP SDK adapter using official UserMessagingPlatform flows:
 * - requestConsentInfoUpdate
 * - loadAndShowConsentFormIfRequired
 * - canRequestAds / PrivacyOptionsRequirementStatus
 * - IABTCF_PurposeConsents inspection for non-personalized fallback ("npa=1")
 */
class GoogleUmpConsentClient(
  private val allowNonPersonalizedFallback: Boolean = true,
) : ConsentPlatformClient {
  companion object {
    private const val CONSENT_CACHE_PREFS = "zestory_ump_consent_cache"
    private const val KEY_CAN_REQUEST = "can_request_ads"
    private const val KEY_PERSONALIZED = "personalized_ads_allowed"
    private const val KEY_PRIVACY_OPTIONS = "privacy_options_required"
    private const val KEY_STATUS_LABEL = "status_label"
    private const val KEY_UPDATED_AT = "updated_at_ms"

    /**
     * Checks IAB TCF v2 string written by UMP in default shared preferences.
     * Purpose 1 (store/access info on device) and Purpose 3/4 (personalized ad profile/selection)
     * must be '1' when consent is obtained under TCF to serve personalized ads.
     */
    fun isPersonalizedConsentGrantedFromTcf(tcfPurposeConsents: String?): Boolean {
      if (tcfPurposeConsents.isNullOrBlank()) return true // Not governed by TCF string (e.g. NOT_REQUIRED region)
      val storeAccess = tcfPurposeConsents.getOrNull(0) == '1'
      val adSelection = tcfPurposeConsents.getOrNull(2) == '1' || tcfPurposeConsents.getOrNull(3) == '1'
      return storeAccess && adSelection
    }
  }

  override fun currentCachedState(context: Context): AdConsentState? {
    val prefs = context.applicationContext.getSharedPreferences(CONSENT_CACHE_PREFS, Context.MODE_PRIVATE)
    if (!prefs.contains(KEY_UPDATED_AT)) return null
    return AdConsentState(
      consentFlowCompleted = true,
      canRequestAds = prefs.getBoolean(KEY_CAN_REQUEST, false),
      personalizedAdsAllowed = prefs.getBoolean(KEY_PERSONALIZED, false),
      isPrivacyOptionsRequired = prefs.getBoolean(KEY_PRIVACY_OPTIONS, false),
      lastUpdatedMillis = prefs.getLong(KEY_UPDATED_AT, 0L).takeIf { it > 0L },
      statusLabel = prefs.getString(KEY_STATUS_LABEL, null) ?: "Saved privacy preferences",
    )
  }

  override suspend fun gatherConsent(activity: Activity): ConsentPlatformResult {
    return runCatching {
      val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
      val params = ConsentRequestParameters.Builder()
        .setTagForUnderAgeOfConsent(false)
        .build()

      val updateError = requestConsentUpdate(activity, consentInfo, params)
      if (updateError == null && !activity.isFinishing && !activity.isDestroyed) {
        loadAndShowFormIfRequired(activity)
      }
      buildSnapshot(activity, consentInfo, updateError)
    }.getOrElse { throwable ->
      val cached = currentCachedState(activity)
      ConsentPlatformResult(
        canRequestAds = cached?.canRequestAds ?: false,
        personalizedAdsAllowed = cached?.personalizedAdsAllowed ?: false,
        isPrivacyOptionsRequired = cached?.isPrivacyOptionsRequired ?: false,
        statusLabel = "Consent check failed safely; using previous preferences",
        errorMessage = throwable.message ?: "Consent SDK unavailable",
      )
    }
  }

  override suspend fun showPrivacyOptions(activity: Activity): ConsentPlatformResult {
    return runCatching {
      val formError = suspendCancellableCoroutine<String?> { cont ->
        activity.runOnUiThread {
          UserMessagingPlatform.showPrivacyOptionsForm(activity) { err ->
            if (cont.isActive) cont.resume(err?.message)
          }
        }
      }
      val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
      buildSnapshot(activity, consentInfo, formError)
    }.getOrElse { throwable ->
      val cached = currentCachedState(activity)
      ConsentPlatformResult(
        canRequestAds = cached?.canRequestAds ?: false,
        personalizedAdsAllowed = cached?.personalizedAdsAllowed ?: false,
        isPrivacyOptionsRequired = cached?.isPrivacyOptionsRequired ?: false,
        statusLabel = "Privacy options form unavailable right now",
        errorMessage = throwable.message,
      )
    }
  }

  private suspend fun requestConsentUpdate(
    activity: Activity,
    consentInfo: ConsentInformation,
    params: ConsentRequestParameters,
  ): String? = suspendCancellableCoroutine { cont ->
    consentInfo.requestConsentInfoUpdate(
      activity,
      params,
      {
        if (cont.isActive) cont.resume(null)
      },
      { requestError ->
        if (cont.isActive) cont.resume(requestError.message)
      },
    )
  }

  private suspend fun loadAndShowFormIfRequired(activity: Activity): String? =
    suspendCancellableCoroutine { cont ->
      activity.runOnUiThread {
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
          if (cont.isActive) cont.resume(formError?.message)
        }
      }
    }

  private fun buildSnapshot(
    context: Context,
    consentInfo: ConsentInformation,
    errorMessage: String?,
  ): ConsentPlatformResult {
    val sdkCanRequest = consentInfo.canRequestAds()
    val privacyRequired =
      consentInfo.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    val defaultPrefs = context.applicationContext.getSharedPreferences(
      "${context.packageName}_preferences",
      Context.MODE_PRIVATE,
    )
    val tcfPurposeConsents = defaultPrefs.getString("IABTCF_PurposeConsents", null)
    val personalizedAllowed = if (!sdkCanRequest) {
      false
    } else if (consentInfo.consentStatus == ConsentInformation.ConsentStatus.NOT_REQUIRED) {
      true
    } else {
      isPersonalizedConsentGrantedFromTcf(tcfPurposeConsents)
    }

    val effectiveCanRequest = sdkCanRequest || (!tcfPurposeConsents.isNullOrBlank() && allowNonPersonalizedFallback && privacyRequired && false)
    // Always respect consentInfo.canRequestAds() as the authoritative UMP gate
    val statusLabel = when {
      !effectiveCanRequest && errorMessage != null -> "Consent unavailable offline; ads paused"
      !effectiveCanRequest -> "Consent required before loading ads"
      personalizedAllowed -> "Consent active (Standard ads)"
      else -> "Limited privacy mode active (Non-personalized ads)"
    }

    persistCache(
      context = context,
      canRequestAds = effectiveCanRequest,
      personalizedAdsAllowed = personalizedAllowed,
      privacyOptionsRequired = privacyRequired,
      statusLabel = statusLabel,
    )

    return ConsentPlatformResult(
      canRequestAds = effectiveCanRequest,
      personalizedAdsAllowed = personalizedAllowed,
      isPrivacyOptionsRequired = privacyRequired,
      statusLabel = statusLabel,
      errorMessage = errorMessage,
    )
  }

  private fun persistCache(
    context: Context,
    canRequestAds: Boolean,
    personalizedAdsAllowed: Boolean,
    privacyOptionsRequired: Boolean,
    statusLabel: String,
  ) {
    val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(CONSENT_CACHE_PREFS, Context.MODE_PRIVATE)
    prefs.edit()
      .putBoolean(KEY_CAN_REQUEST, canRequestAds)
      .putBoolean(KEY_PERSONALIZED, personalizedAdsAllowed)
      .putBoolean(KEY_PRIVACY_OPTIONS, privacyOptionsRequired)
      .putString(KEY_STATUS_LABEL, statusLabel)
      .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
      .apply()
  }
}

class AdConsentManager(
  context: Context? = null,
  private val client: ConsentPlatformClient = GoogleUmpConsentClient(),
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private val initialCached = context?.let { runCatching { client.currentCachedState(it) }.getOrNull() }
  private val _consentState = MutableStateFlow(
    initialCached ?: AdConsentState(
      consentFlowCompleted = false,
      canRequestAds = false,
      personalizedAdsAllowed = false,
      isPrivacyOptionsRequired = false,
      statusLabel = "Ad consent pending initialization",
    ),
  )
  val consentState: StateFlow<AdConsentState> = _consentState.asStateFlow()

  val current: AdConsentState
    get() = _consentState.value

  suspend fun refreshConsentOnLaunch(activity: Activity): AdConsentState {
    val result = client.gatherConsent(activity)
    val next = AdConsentState(
      consentFlowCompleted = true,
      canRequestAds = result.canRequestAds,
      personalizedAdsAllowed = result.personalizedAdsAllowed,
      isPrivacyOptionsRequired = result.isPrivacyOptionsRequired,
      lastUpdatedMillis = clock(),
      statusLabel = result.statusLabel,
      lastError = result.errorMessage,
    )
    _consentState.value = next
    return next
  }

  suspend fun openPrivacyOptionsForm(activity: Activity): AdConsentState {
    val result = client.showPrivacyOptions(activity)
    val next = AdConsentState(
      consentFlowCompleted = true,
      canRequestAds = result.canRequestAds,
      personalizedAdsAllowed = result.personalizedAdsAllowed,
      isPrivacyOptionsRequired = result.isPrivacyOptionsRequired,
      lastUpdatedMillis = clock(),
      statusLabel = result.statusLabel,
      lastError = result.errorMessage,
    )
    _consentState.value = next
    return next
  }

  fun updateStateForTesting(state: AdConsentState) {
    _consentState.value = state
  }
}
