package com.example.feature.security

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ads.AdAnalyticsSnapshot
import com.example.core.ads.AdAnalyticsTracker
import com.example.core.ads.AdConsentManager
import com.example.core.ads.AdConsentState
import com.example.core.ads.AdEnvironmentMode
import com.example.core.ads.AdMobConfigProvider
import com.example.core.ads.AdPolicyConfig
import com.example.core.ads.AdSdkInitializer
import com.example.core.ads.NativeAdManager
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.data.DataManagementRepository
import com.example.core.data.SecurityAuditRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.model.AccountSessionInfo
import com.example.core.model.AiProviderPrivacyDisclosure
import com.example.core.model.AuditedPermissionState
import com.example.core.model.ConsentCategory
import com.example.core.model.ConsentRecord
import com.example.core.model.DataGovernancePreferences
import com.example.core.model.PrivacyDashboardSummary
import com.example.core.model.ReauthVerificationToken
import com.example.core.model.SecurityAuditEvent
import com.example.core.model.SensitiveOperationType
import com.example.core.model.UserPreferences
import com.example.core.security.NetworkSecurityPolicy
import com.example.core.security.SensitiveLogSanitizer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SecurityPrivacyUiState(
  val userPreferences: UserPreferences = UserPreferences(),
  val governancePrefs: DataGovernancePreferences = DataGovernancePreferences(),
  val consentRecords: List<ConsentRecord> = emptyList(),
  val auditEvents: List<SecurityAuditEvent> = emptyList(),
  val sessions: List<AccountSessionInfo> = emptyList(),
  val summary: PrivacyDashboardSummary? = null,
  val providerDisclosures: List<AiProviderPrivacyDisclosure> = emptyList(),
  val auditedPermissions: List<AuditedPermissionState> = emptyList(),
  val networkPinningSummary: String = NetworkSecurityPolicy.pinningStatusSummary(),
  val latestReauthToken: ReauthVerificationToken? = null,
  val statusMessage: String? = null,
  val adConsentState: AdConsentState = AdConsentState(),
  val adPolicyConfig: AdPolicyConfig? = null,
  val adAnalyticsSnapshot: AdAnalyticsSnapshot = AdAnalyticsSnapshot(),
)

class SecurityPrivacyViewModel(
  private val securityAuditRepository: SecurityAuditRepository,
  private val dataManagementRepository: DataManagementRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val aiProviderRegistry: AiProviderRegistry,
  private val adConsentManager: AdConsentManager? = null,
  private val adConfigProvider: AdMobConfigProvider? = null,
  private val adAnalyticsTracker: AdAnalyticsTracker? = null,
  private val adSdkInitializer: AdSdkInitializer? = null,
  private val nativeAdManager: NativeAdManager? = null,
) : ViewModel() {

  private val _auditedPermissions = MutableStateFlow<List<AuditedPermissionState>>(emptyList())
  private val _latestReauth = MutableStateFlow<ReauthVerificationToken?>(null)
  private val _statusMessage = MutableStateFlow<String?>(null)
  private val _summaryOverride = MutableStateFlow<PrivacyDashboardSummary?>(null)

  private val coroutineHandler = CoroutineExceptionHandler { _, throwable ->
    _statusMessage.value = SensitiveLogSanitizer.sanitizeErrorMessage(throwable)
  }

  private val consentFlowOrDefault = adConsentManager?.consentState ?: MutableStateFlow(AdConsentState())
  private val policyFlowOrDefault = adConfigProvider?.policyConfig ?: MutableStateFlow<AdPolicyConfig?>(null)
  private val analyticsFlowOrDefault = adAnalyticsTracker?.snapshot ?: MutableStateFlow(AdAnalyticsSnapshot())

  val uiState: StateFlow<SecurityPrivacyUiState> = combine(
    combine(
      userPreferencesRepository.preferences,
      securityAuditRepository.consentRecords,
      securityAuditRepository.auditEvents,
      dataManagementRepository.sessionsFlow,
    ) { prefs, consents, events, sessions ->
      CoreSecurityBundle(prefs, consents, events, sessions)
    },
    combine(_auditedPermissions, _latestReauth, _statusMessage, _summaryOverride) { perms, reauth, msg, sum ->
      ExtraSecurityBundle(perms, reauth, msg, sum)
    },
    combine(consentFlowOrDefault, policyFlowOrDefault, analyticsFlowOrDefault) { adConsent, adPolicy, adAnalytics ->
      AdPrivacyBundle(adConsent, adPolicy, adAnalytics)
    },
  ) { core, extra, adBundle ->
    val gov = core.prefs.dataGovernancePreferences
    val disclosures = securityAuditRepository.buildProviderDisclosures(gov, aiProviderRegistry)
    SecurityPrivacyUiState(
      userPreferences = core.prefs,
      governancePrefs = gov,
      consentRecords = core.consents,
      auditEvents = core.events,
      sessions = core.sessions,
      summary = extra.summary,
      providerDisclosures = disclosures,
      auditedPermissions = extra.perms,
      networkPinningSummary = NetworkSecurityPolicy.pinningStatusSummary(),
      latestReauthToken = extra.reauth,
      statusMessage = extra.statusMessage,
      adConsentState = adBundle.consent,
      adPolicyConfig = adBundle.policy,
      adAnalyticsSnapshot = adBundle.analytics,
    )
  }.flowOn(Dispatchers.Default)
    .distinctUntilChanged()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = SecurityPrivacyUiState(),
    )

  init {
    refreshDashboard(null)
  }

  fun refreshDashboard(activity: Activity? = null) {
    viewModelScope.launch(coroutineHandler) {
      securityAuditRepository.syncAndEnsureConsentRecords()
      val perms = withContext(Dispatchers.IO) {
        securityAuditRepository.inspectSystemPermissions(activity)
      }
      _auditedPermissions.value = perms
      _summaryOverride.value = withContext(Dispatchers.IO) {
        securityAuditRepository.buildPrivacyDashboardSummary(
          registry = aiProviderRegistry,
          activity = activity,
        )
      }
    }
  }

  fun toggleConsent(category: ConsentCategory, granted: Boolean) {
    viewModelScope.launch(coroutineHandler) {
      val updated = securityAuditRepository.setConsent(category, granted)
      if (!updated) {
        _statusMessage.value = "Essential App Functionality cannot be disabled because local storage is required."
      } else {
        _statusMessage.value = "${category.title}: ${if (granted) "Enabled" else "Disabled"}"
      }
      refreshDashboard(null)
    }
  }

  fun toggleLockScreenNotificationPrivacy(hideSensitive: Boolean) {
    viewModelScope.launch(coroutineHandler) {
      securityAuditRepository.updateLockScreenNotificationPrivacy(hideSensitive)
      _statusMessage.value = if (hideSensitive) {
        "Lock-screen cooking alerts will now hide recipe and household details."
      } else {
        "Lock-screen cooking alerts will show recipe details."
      }
      refreshDashboard(null)
    }
  }

  fun updateRetentionSchedule(tempHours: Int, diagDays: Int) {
    viewModelScope.launch(coroutineHandler) {
      securityAuditRepository.updateRetentionSchedule(tempHours, diagDays)
      _statusMessage.value = "Retention schedule saved: temp cache ${tempHours}h, diagnostics ${diagDays}d."
      refreshDashboard(null)
    }
  }

  fun runTempCacheCleanupNow() {
    viewModelScope.launch(coroutineHandler) {
      val outcome = securityAuditRepository.runRetentionCleanup(forceClearAllTemp = true)
      _statusMessage.value = "Cleaned ${outcome.deletedFilesCount} temporary cache file(s) (${outcome.freedBytes} bytes). Your recipes & inventory were preserved."
      refreshDashboard(null)
    }
  }

  fun clearDiagnosticLogs() {
    viewModelScope.launch(coroutineHandler) {
      val removed = securityAuditRepository.clearDiagnosticAuditEvents()
      _statusMessage.value = "Cleared $removed diagnostic log entry(s). Security audit milestones remain intact."
      refreshDashboard(null)
    }
  }

  fun issueReauthChallenge(operationType: SensitiveOperationType, methodLabel: String) {
    viewModelScope.launch(coroutineHandler) {
      val actorId = userPreferencesRepository.preferences.first().localUserId
      val token = securityAuditRepository.issueReauthChallenge(
        actorUserId = actorId,
        operationType = operationType,
        verificationMethod = methodLabel,
      )
      _latestReauth.value = token
      _statusMessage.value = "Verification token issued for ${operationType.label} (valid for 5 minutes)."
    }
  }

  fun validateCurrentSession() {
    viewModelScope.launch(coroutineHandler) {
      val valid = dataManagementRepository.ensureValidSessionOrRefresh()
      _statusMessage.value = if (valid) {
        "Active account session verified cleanly."
      } else {
        "No active remote session (Guest Mode or expired session cleared). Local features remain accessible."
      }
    }
  }

  fun revokeSession(sessionId: String) {
    viewModelScope.launch(coroutineHandler) {
      val (_, msg) = dataManagementRepository.revokeSession(sessionId)
      _statusMessage.value = msg
    }
  }

  fun openAdPrivacyOptions(activity: Activity?) {
    val manager = adConsentManager ?: return
    if (activity == null) {
      _statusMessage.value = "Privacy options form requires an active screen context."
      return
    }
    viewModelScope.launch(coroutineHandler) {
      val updated = manager.openPrivacyOptionsForm(activity)
      nativeAdManager?.onConsentOrConfigUpdated()
      val configProvider = adConfigProvider
      if (updated.canRequestAds && configProvider != null) {
        adSdkInitializer?.ensureInitializedAsync(activity.applicationContext, configProvider, updated)
      }
      _statusMessage.value = "Updated ad privacy preferences: ${updated.statusLabel}"
    }
  }

  fun clearStatusMessage() {
    _statusMessage.value = null
  }

  private data class CoreSecurityBundle(
    val prefs: UserPreferences,
    val consents: List<ConsentRecord>,
    val events: List<SecurityAuditEvent>,
    val sessions: List<AccountSessionInfo>,
  )

  private data class ExtraSecurityBundle(
    val perms: List<AuditedPermissionState>,
    val reauth: ReauthVerificationToken?,
    val statusMessage: String?,
    val summary: PrivacyDashboardSummary?,
  )

  private data class AdPrivacyBundle(
    val consent: AdConsentState,
    val policy: AdPolicyConfig?,
    val analytics: AdAnalyticsSnapshot,
  )

  class Factory(
    private val securityAuditRepository: SecurityAuditRepository,
    private val dataManagementRepository: DataManagementRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiProviderRegistry: AiProviderRegistry,
    private val adConsentManager: AdConsentManager? = null,
    private val adConfigProvider: AdMobConfigProvider? = null,
    private val adAnalyticsTracker: AdAnalyticsTracker? = null,
    private val adSdkInitializer: AdSdkInitializer? = null,
    private val nativeAdManager: NativeAdManager? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SecurityPrivacyViewModel(
      securityAuditRepository = securityAuditRepository,
      dataManagementRepository = dataManagementRepository,
      userPreferencesRepository = userPreferencesRepository,
      aiProviderRegistry = aiProviderRegistry,
      adConsentManager = adConsentManager,
      adConfigProvider = adConfigProvider,
      adAnalyticsTracker = adAnalyticsTracker,
      adSdkInitializer = adSdkInitializer,
      nativeAdManager = nativeAdManager,
    ) as T
  }
}
