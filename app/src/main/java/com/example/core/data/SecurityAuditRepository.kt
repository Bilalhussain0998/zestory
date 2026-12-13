package com.example.core.data

import android.app.Activity
import android.content.Context
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.database.ConsentRecordEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.ReauthChallengeEntity
import com.example.core.database.SecurityAuditEventEntity
import com.example.core.database.ZestoryDatabase
import com.example.core.model.AiProviderPrivacyDisclosure
import com.example.core.model.AndroidPermissionType
import com.example.core.model.AuditedPermissionState
import com.example.core.model.ConsentCategory
import com.example.core.model.ConsentRecord
import com.example.core.model.DataGovernancePreferences
import com.example.core.model.PrivacyDashboardSummary
import com.example.core.model.ReauthVerificationToken
import com.example.core.model.SecurityAuditEvent
import com.example.core.model.SecurityAuditEventType
import com.example.core.model.SecurityAuditSeverity
import com.example.core.model.SecurityGovernanceConstants
import com.example.core.model.SensitiveOperationType
import com.example.core.security.AiDataMinimizationEngine
import com.example.core.security.CleanupOutcome
import com.example.core.security.PermissionGovernanceEngine
import com.example.core.security.SecureCredentialVault
import com.example.core.security.SensitiveLogSanitizer
import com.example.core.security.SensitiveOperationGate
import com.example.core.security.TempFileAndRetentionManager
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Central repository managing Zestory's non-bundled consent records,
 * sanitized security audit log, single-use re-authentication challenges,
 * temporary file retention cleanup, and honest Privacy Dashboard state.
 */
class SecurityAuditRepository(
  private val context: Context?,
  private val database: ZestoryDatabase,
  private val preferencesStore: PreferencesStore,
  private val credentialVault: SecureCredentialVault,
) {
  private val dao = database.securityGovernanceDao()
  private val governanceMutex = Mutex()

  val consentRecords: Flow<List<ConsentRecord>> = dao.observeConsentRecords().map { list ->
    list.mapNotNull { it.toModel() }
  }

  val auditEvents: Flow<List<SecurityAuditEvent>> = dao.observeAuditEvents().map { list ->
    list.map { it.toModel() }
  }

  val governancePreferences: Flow<DataGovernancePreferences> = preferencesStore.preferencesFlow.map {
    it.dataGovernancePreferences
  }

  suspend fun syncAndEnsureConsentRecords(nowMs: Long = System.currentTimeMillis()) =
    governanceMutex.withLock {
      val prefs = preferencesStore.preferencesFlow.first()
      val existing = dao.getConsentRecordsOnce().associateBy { it.category }
    val gov = prefs.dataGovernancePreferences

    val seeded = ConsentCategory.entries.map { cat ->
      val prev = existing[cat.name]
      if (prev == null) {
        val defaultGranted = when (cat) {
          ConsentCategory.ESSENTIAL_APP_FUNCTIONALITY -> true
          ConsentCategory.CAMERA_AND_IMAGE_PROCESSING -> gov.cameraVisionProcessingConsent
          ConsentCategory.VOICE_INPUT -> gov.voiceInputEnabled
          ConsentCategory.AI_PROCESSING -> gov.aiCloudProcessingConsent
          ConsentCategory.PERSONALIZATION -> prefs.personalizationEnabled
          ConsentCategory.ANALYTICS_AND_DIAGNOSTICS -> gov.optionalAnalyticsEnabled
          ConsentCategory.NOTIFICATIONS -> prefs.unifiedNotificationPreferences.mealPrepRemindersEnabled
          ConsentCategory.HOUSEHOLD_SHARING -> prefs.privacyAndLearningSettings.shareAllergiesWithHousehold
          ConsentCategory.DATA_RETENTION -> true
        }
        ConsentRecordEntity(
          category = cat.name,
          isGranted = if (!cat.isOptional) true else defaultGranted,
          policyVersion = SecurityGovernanceConstants.CURRENT_POLICY_VERSION,
          purposeSummary = cat.purposeSummary,
          decidedAtMillis = nowMs,
          isOptional = cat.isOptional,
          updatedByUserId = prefs.localUserId,
        )
      } else {
        // Essential functionality is always active; never auto-grant optional consents on version upgrades.
        val coercedGrant = if (!cat.isOptional) true else prev.isGranted
        prev.copy(
          isGranted = coercedGrant,
          purposeSummary = cat.purposeSummary,
          isOptional = cat.isOptional,
        )
      }
    }
    dao.upsertConsentRecords(seeded)

    if (gov.consentPolicyVersion != SecurityGovernanceConstants.CURRENT_POLICY_VERSION) {
      preferencesStore.updatePreferences { current ->
        current.copy(
          dataGovernancePreferences = current.dataGovernancePreferences.copy(
            consentPolicyVersion = SecurityGovernanceConstants.CURRENT_POLICY_VERSION,
          ),
        )
      }
      logEvent(
        type = SecurityAuditEventType.CONSENT_POLICY_UPGRADED,
        severity = SecurityAuditSeverity.INFO,
        actorUserId = prefs.localUserId,
        targetResource = "ConsentPolicy",
        outcome = "Updated to ${SecurityGovernanceConstants.CURRENT_POLICY_VERSION}",
        detail = "Policy metadata upgraded cleanly without silently enabling optional consents.",
        nowMs = nowMs,
      )
    }
  }

  suspend fun setConsent(
    category: ConsentCategory,
    granted: Boolean,
    nowMs: Long = System.currentTimeMillis(),
  ): Boolean = governanceMutex.withLock {
    if (!category.isOptional && !granted) {
      return@withLock false
    }
    val prefs = preferencesStore.preferencesFlow.first()
    val effectiveGranted = if (!category.isOptional) true else granted

    dao.upsertConsentRecord(
      ConsentRecordEntity(
        category = category.name,
        isGranted = effectiveGranted,
        policyVersion = SecurityGovernanceConstants.CURRENT_POLICY_VERSION,
        purposeSummary = category.purposeSummary,
        decidedAtMillis = nowMs,
        isOptional = category.isOptional,
        updatedByUserId = prefs.localUserId,
      ),
    )

    preferencesStore.updatePreferences { current ->
      val gov = current.dataGovernancePreferences
      val priv = current.privacyAndLearningSettings
      val sp = current.searchPrivacyPreferences
      when (category) {
        ConsentCategory.ESSENTIAL_APP_FUNCTIONALITY -> current
        ConsentCategory.CAMERA_AND_IMAGE_PROCESSING -> current.copy(
          dataGovernancePreferences = gov.copy(cameraVisionProcessingConsent = effectiveGranted),
          retainScannerImages = if (!effectiveGranted) false else current.retainScannerImages,
        )
        ConsentCategory.VOICE_INPUT -> current.copy(
          dataGovernancePreferences = gov.copy(voiceInputEnabled = effectiveGranted),
          searchPrivacyPreferences = sp.copy(voiceSearchHistoryEnabled = if (!effectiveGranted) false else sp.voiceSearchHistoryEnabled),
        )
        ConsentCategory.AI_PROCESSING -> current.copy(
          dataGovernancePreferences = gov.copy(aiCloudProcessingConsent = effectiveGranted),
          searchPrivacyPreferences = sp.copy(aiAssistedSearchEnabled = effectiveGranted),
        )
        ConsentCategory.PERSONALIZATION -> current.copy(
          personalizationEnabled = effectiveGranted,
          privacyAndLearningSettings = priv.copy(
            behavioralLearningEnabled = effectiveGranted,
            personalizedRecommendationsEnabled = effectiveGranted,
          ),
        )
        ConsentCategory.ANALYTICS_AND_DIAGNOSTICS -> current.copy(
          dataGovernancePreferences = gov.copy(optionalAnalyticsEnabled = effectiveGranted),
        )
        ConsentCategory.NOTIFICATIONS -> current.copy(
          unifiedNotificationPreferences = current.unifiedNotificationPreferences.copy(
            mealPrepRemindersEnabled = effectiveGranted,
            shoppingListRemindersEnabled = effectiveGranted,
            recipeSuggestionAlertsEnabled = effectiveGranted,
          ),
        )
        ConsentCategory.HOUSEHOLD_SHARING -> current.copy(
          privacyAndLearningSettings = priv.copy(
            shareAllergiesWithHousehold = effectiveGranted,
            shareFlexiblePreferencesWithHousehold = if (!effectiveGranted) false else priv.shareFlexiblePreferencesWithHousehold,
          ),
        )
        ConsentCategory.DATA_RETENTION -> current.copy(
          dataGovernancePreferences = gov.copy(
            tempFileRetentionHours = if (effectiveGranted) gov.tempFileRetentionHours else 1,
          ),
        )
      }
    }

    logEvent(
      type = SecurityAuditEventType.CONSENT_UPDATED,
      severity = SecurityAuditSeverity.INFO,
      actorUserId = prefs.localUserId,
      targetResource = category.name,
      outcome = if (effectiveGranted) "Granted" else "Revoked",
      detail = "${category.title} set to ${if (effectiveGranted) "enabled" else "disabled"}.",
      nowMs = nowMs,
    )
    return@withLock true
  }

  suspend fun updateLockScreenNotificationPrivacy(hideSensitive: Boolean) {
    val prefs = preferencesStore.preferencesFlow.first()
    preferencesStore.updatePreferences { current ->
      current.copy(
        dataGovernancePreferences = current.dataGovernancePreferences.copy(
          hideSensitiveNotificationsOnLockScreen = hideSensitive,
        ),
      )
    }
    logEvent(
      type = SecurityAuditEventType.CONSENT_UPDATED,
      severity = SecurityAuditSeverity.INFO,
      actorUserId = prefs.localUserId,
      targetResource = "LockScreenNotifications",
      outcome = if (hideSensitive) "Details Hidden" else "Details Visible",
      detail = "Lock-screen cooking timer notification privacy updated.",
    )
  }

  suspend fun updateRetentionSchedule(tempHours: Int, diagDays: Int) {
    val safeHours = tempHours.coerceIn(1, 168)
    val safeDays = diagDays.coerceIn(1, 90)
    preferencesStore.updatePreferences { current ->
      current.copy(
        dataGovernancePreferences = current.dataGovernancePreferences.copy(
          tempFileRetentionHours = safeHours,
          diagnosticLogRetentionDays = safeDays,
        ),
      )
    }
  }

  suspend fun logEvent(
    type: SecurityAuditEventType,
    severity: SecurityAuditSeverity,
    actorUserId: String,
    targetResource: String,
    outcome: String,
    detail: String,
    workspaceId: String? = null,
    isDiagnosticOnly: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val sanitizedActor = SensitiveLogSanitizer.sanitizeDetail(actorUserId, maxLength = 64).ifBlank { "unknown" }
    val sanitizedOutcome = SensitiveLogSanitizer.sanitizeDetail(outcome, maxLength = 80)
    val sanitizedDetail = SensitiveLogSanitizer.sanitizeDetail(detail, maxLength = 240)
    dao.insertAuditEvent(
      SecurityAuditEventEntity(
        eventId = "sec_${UUID.randomUUID().toString().take(12)}",
        eventType = type.name,
        severity = severity.name,
        actorUserId = sanitizedActor,
        workspaceId = workspaceId,
        targetResource = SensitiveLogSanitizer.sanitizeDetail(targetResource, maxLength = 64),
        outcome = sanitizedOutcome,
        sanitizedDetail = sanitizedDetail,
        createdAtMillis = nowMs,
        isDiagnosticOnly = isDiagnosticOnly,
      ),
    )
  }

  suspend fun issueReauthChallenge(
    actorUserId: String,
    operationType: SensitiveOperationType,
    verificationMethod: String = "Account Confirmation PIN / Re-auth",
    nowMs: Long = System.currentTimeMillis(),
  ): ReauthVerificationToken {
    val token = SensitiveOperationGate.createReauthToken(
      actorUserId = actorUserId,
      operationType = operationType,
      verificationMethod = verificationMethod,
      nowMs = nowMs,
    )
    dao.upsertReauthToken(
      ReauthChallengeEntity(
        tokenId = token.tokenId,
        actorUserId = token.actorUserId,
        operationType = token.operationType.name,
        issuedAtMillis = token.issuedAtMillis,
        expiresAtMillis = token.expiresAtMillis,
        verificationMethod = token.verificationMethod,
      ),
    )
    logEvent(
      type = SecurityAuditEventType.SENSITIVE_ACTION_CONFIRMED,
      severity = SecurityAuditSeverity.INFO,
      actorUserId = actorUserId,
      targetResource = operationType.name,
      outcome = "Challenge Issued",
      detail = "Short-lived re-auth token issued via $verificationMethod.",
      nowMs = nowMs,
    )
    return token
  }

  suspend fun verifyAndConsumeReauthToken(
    actorUserId: String,
    operationType: SensitiveOperationType,
    nowMs: Long = System.currentTimeMillis(),
  ): ReauthVerificationToken? {
    val entity = dao.getLatestReauthToken(actorUserId, operationType.name) ?: return null
    val model = ReauthVerificationToken(
      tokenId = entity.tokenId,
      actorUserId = entity.actorUserId,
      operationType = operationType,
      issuedAtMillis = entity.issuedAtMillis,
      expiresAtMillis = entity.expiresAtMillis,
      verificationMethod = entity.verificationMethod,
    )
    dao.pruneReauthTokens(nowMillis = nowMs, actorUserId = actorUserId)
    return if (model.isValid(nowMs)) model else null
  }

  suspend fun runRetentionCleanup(
    forceClearAllTemp: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
  ): CleanupOutcome = governanceMutex.withLock {
    val prefs = preferencesStore.preferencesFlow.first()
    val gov = prefs.dataGovernancePreferences
    val hours = if (forceClearAllTemp) 0 else gov.tempFileRetentionHours
    val outcome = TempFileAndRetentionManager.purgeExpiredCacheFiles(
      context = context,
      retentionHours = hours,
      nowMs = nowMs,
    )
    val cutoffDiag = nowMs - (gov.diagnosticLogRetentionDays.toLong() * 86_400_000L)
    val prunedLogs = dao.pruneExpiredDiagnosticLogs(cutoffDiag)
    if (outcome.deletedFilesCount > 0 || prunedLogs > 0 || forceClearAllTemp || gov.lastTempCleanupAtMillis == null) {
      preferencesStore.updatePreferences { current ->
        current.copy(
          dataGovernancePreferences = current.dataGovernancePreferences.copy(
            lastTempCleanupAtMillis = nowMs,
          ),
        )
      }
    }
    if (outcome.deletedFilesCount > 0 || prunedLogs > 0 || forceClearAllTemp) {
      logEvent(
        type = SecurityAuditEventType.TEMP_FILES_CLEANED,
        severity = SecurityAuditSeverity.INFO,
        actorUserId = prefs.localUserId,
        targetResource = "TempCacheAndDiagnosticLogs",
        outcome = "Cleaned ${outcome.deletedFilesCount} temp file(s), $prunedLogs expired diagnostic(s)",
        detail = "Saved recipes, inventory, and meal plans are untouched.",
        isDiagnosticOnly = true,
        nowMs = nowMs,
      )
    }
    return@withLock outcome
  }

  suspend fun clearDiagnosticAuditEvents(): Int {
    return dao.clearDiagnosticEvents()
  }

  fun inspectSystemPermissions(
    activity: Activity? = null,
    everRequested: Set<String> = emptySet(),
  ): List<AuditedPermissionState> {
    return PermissionGovernanceEngine.inspectAllPermissions(
      context = context,
      activity = activity,
      everRequestedPermissions = everRequested,
    )
  }

  fun buildProviderDisclosures(
    gov: DataGovernancePreferences,
    registry: AiProviderRegistry,
  ): List<AiProviderPrivacyDisclosure> = AiDataMinimizationEngine.buildProviderDisclosures(gov, registry)

  suspend fun buildPrivacyDashboardSummary(
    registry: AiProviderRegistry,
    activity: Activity? = null,
  ): PrivacyDashboardSummary {
    val prefs = preferencesStore.preferencesFlow.first()
    val gov = prefs.dataGovernancePreferences
    val invCount = runCatching { database.inventoryV2Dao().getEntriesOnce().size }.getOrDefault(0)
    val recCount = runCatching { database.culinaryStudioDao().getCreatedRecipesOnce().size }.getOrDefault(0)
    val auditCount = runCatching { dao.getAuditEventsOnce().size }.getOrDefault(0)
    val isGuest = prefs.accountEmail.isNullOrBlank()
    val cloudLabel = when {
      prefs.privacyAndLearningSettings.localOnlyStorageMode -> "Local-Only Device Mode"
      isGuest -> "Guest Mode (No remote sync active)"
      prefs.privacyAndLearningSettings.cloudSyncEnabled -> "Cloud Sync Ready (Awaiting Configured Backend)"
      else -> "Cloud Sync Off"
    }
    val aiLabel = when {
      !gov.aiCloudProcessingConsent -> "Disabled (Local Deterministic Only)"
      registry.operatingMode.value == AiOperatingMode.CONNECTED -> "Connected to AI Gateway"
      registry.operatingMode.value == AiOperatingMode.DEMO_SIMULATED -> "Demo Simulated Mode"
      else -> "Unconfigured (Local Deterministic Only)"
    }
    val hhSummary = if (prefs.privacyAndLearningSettings.shareAllergiesWithHousehold) {
      "Safety allergy notes shared inside active households; private recipes isolated."
    } else {
      "Personal dietary profile kept private; private recipes isolated."
    }
    return PrivacyDashboardSummary(
      accountStatusLabel = if (isGuest) "Guest Mode (${prefs.preferredName})" else "Signed-in: ${SensitiveLogSanitizer.sanitizeDetail(prefs.accountEmail, 40)}",
      isGuestMode = isGuest,
      isKeystoreVaultActive = credentialVault.isHardwareBackedOrKeystoreEncrypted(),
      localRecordsCount = invCount + recCount,
      cloudSyncStatusLabel = cloudLabel,
      aiModeLabel = aiLabel,
      aiCloudConsentGranted = gov.aiCloudProcessingConsent,
      personalizationEnabled = prefs.personalizationEnabled,
      optionalAnalyticsEnabled = gov.optionalAnalyticsEnabled,
      householdSharingSummary = hhSummary,
      systemPermissions = inspectSystemPermissions(activity),
      lockScreenPrivacyEnabled = gov.hideSensitiveNotificationsOnLockScreen,
      tempCacheBytes = TempFileAndRetentionManager.computeTempCacheBytes(context),
      auditEventsCount = auditCount,
      policyVersion = gov.consentPolicyVersion,
    )
  }

  private fun ConsentRecordEntity.toModel(): ConsentRecord? {
    val cat = runCatching { ConsentCategory.valueOf(category) }.getOrNull() ?: return null
    return ConsentRecord(
      category = cat,
      isGranted = isGranted,
      policyVersion = policyVersion,
      purposeSummary = purposeSummary,
      decidedAtMillis = decidedAtMillis,
      isOptional = isOptional,
      updatedByUserId = updatedByUserId,
    )
  }

  private fun SecurityAuditEventEntity.toModel(): SecurityAuditEvent {
    val type = runCatching { SecurityAuditEventType.valueOf(eventType) }.getOrNull()
      ?: SecurityAuditEventType.WORKFLOW_SECURITY_BLOCK
    val sev = runCatching { SecurityAuditSeverity.valueOf(severity) }.getOrNull()
      ?: SecurityAuditSeverity.INFO
    return SecurityAuditEvent(
      eventId = eventId,
      eventType = type,
      severity = sev,
      actorUserId = actorUserId,
      workspaceId = workspaceId,
      targetResource = targetResource,
      outcome = outcome,
      sanitizedDetail = sanitizedDetail,
      createdAtMillis = createdAtMillis,
      isDiagnosticOnly = isDiagnosticOnly,
    )
  }
}
