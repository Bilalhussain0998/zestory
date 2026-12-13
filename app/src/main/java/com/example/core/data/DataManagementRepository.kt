package com.example.core.data

import android.net.Uri
import android.os.Build
import androidx.room.withTransaction
import com.example.core.backend.AuthBackendProvider
import com.example.core.backend.BackendCallResult
import com.example.core.backend.CloudBackupBackendProvider
import com.example.core.backend.CloudSyncBackendProvider
import com.example.core.backup.BackupAndRestoreManager
import com.example.core.backup.DataExportImportManager
import com.example.core.backup.GeneratedExportPackage
import com.example.core.backup.SerializedBackupDocument
import com.example.core.backup.toModel
import com.example.core.database.AccountSessionEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.ZestoryDatabase
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.AccountDeletionOutcome
import com.example.core.model.AccountDeletionPlan
import com.example.core.model.AccountSessionInfo
import com.example.core.model.AuthMethod
import com.example.core.model.BackupCategory
import com.example.core.model.BackupMetadata
import com.example.core.model.DataConflictItem
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.DataExportCategory
import com.example.core.model.DataExportFormat
import com.example.core.model.DatabaseIntegrityReport
import com.example.core.model.DeletionTombstone
import com.example.core.model.GuestToAccountMigrationPreview
import com.example.core.model.GuestToAccountMigrationState
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.ImportApplyResult
import com.example.core.model.ImportValidationPreview
import com.example.core.model.RestoreExecutionResult
import com.example.core.model.RestorePreviewReport
import com.example.core.model.SyncChangeEntry
import com.example.core.model.SyncChangeOperationType
import com.example.core.model.SyncCheckpoint
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.SyncDomain
import com.example.core.model.UserPreferences
import com.example.core.security.SecureCredentialVault
import com.example.core.security.StoredSessionSecrets
import com.example.core.sync.CloudSyncCoordinator
import com.example.core.sync.SyncConflictEngine
import com.example.core.sync.SyncRunSummary
import com.example.core.sync.toEntity
import com.example.core.sync.toModel
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class DataManagementRepository(
  private val database: ZestoryDatabase,
  private val preferencesStore: PreferencesStore,
  private val householdRepository: HouseholdRepository,
  private val syncCoordinator: CloudSyncCoordinator,
  private val integrityManager: DatabaseIntegrityManager,
  private val migrationManager: GuestToAccountMigrationManager,
  private val backupManager: BackupAndRestoreManager,
  private val exportImportManager: DataExportImportManager,
  private val credentialVault: SecureCredentialVault,
  private val authBackend: AuthBackendProvider,
  private val cloudSyncBackend: CloudSyncBackendProvider,
  private val cloudBackupBackend: CloudBackupBackendProvider,
  private val securityAuditRepository: SecurityAuditRepository? = null,
) {
  private val moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  private val dao = database.dataManagementDao()

  val preferencesFlow: Flow<UserPreferences> = preferencesStore.preferencesFlow
  val syncChangesFlow: Flow<List<SyncChangeEntry>> = dao.observeSyncChangeLog().map { list -> list.map { it.toModel() } }
  val syncCheckpointsFlow: Flow<List<SyncCheckpoint>> = dao.observeSyncCheckpoints().map { list -> list.map { it.toModel() } }
  val tombstonesFlow: Flow<List<DeletionTombstone>> = dao.observeTombstones().map { list -> list.map { it.toModel() } }
  val conflictsFlow: Flow<List<DataConflictItem>> = dao.observeConflicts().map { list -> list.map { it.toModel() } }
  val sessionsFlow: Flow<List<AccountSessionInfo>> = dao.observeAccountSessions().map { list -> list.map { it.toModel() } }
  val backupHistoryFlow: Flow<List<BackupMetadata>> = dao.observeBackupHistory().map { list -> list.map { it.toModel(mapAdapter) } }
  val migrationLogsFlow: Flow<List<GuestToAccountMigrationState>> = dao.observeMigrationLogs().map { list -> list.map { it.toModel() } }

  val isAuthBackendConfigured: Boolean get() = authBackend.isConfigured
  val isCloudSyncConfigured: Boolean get() = cloudSyncBackend.isConfigured
  val isCloudBackupConfigured: Boolean get() = cloudBackupBackend.isConfigured
  val isKeystoreVaultActive: Boolean get() = credentialVault.isHardwareBackedOrKeystoreEncrypted()

  suspend fun deriveSyncStatus(prefs: UserPreferences) = syncCoordinator.deriveHonestSyncStatus(prefs)
  fun deriveDataMode(prefs: UserPreferences) = syncCoordinator.deriveDataMode(prefs)

  suspend fun setLocalOnlyStorageMode(localOnly: Boolean) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(
          localOnlyStorageMode = localOnly,
          cloudSyncEnabled = if (localOnly) false else prefs.privacyAndLearningSettings.cloudSyncEnabled,
        ),
      )
    }
    val updated = preferencesStore.preferencesFlow.first()
    syncCoordinator.scheduleBackgroundSync(
      wifiOnly = updated.privacyAndLearningSettings.wifiOnlySync,
      autoSyncEnabled = !localOnly && updated.privacyAndLearningSettings.autoSyncEnabled,
    )
  }

  suspend fun setCloudSyncEnabled(enabled: Boolean) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(
          localOnlyStorageMode = if (enabled) false else prefs.privacyAndLearningSettings.localOnlyStorageMode,
          cloudSyncEnabled = enabled,
        ),
      )
    }
    val updated = preferencesStore.preferencesFlow.first()
    syncCoordinator.scheduleBackgroundSync(
      wifiOnly = updated.privacyAndLearningSettings.wifiOnlySync,
      autoSyncEnabled = enabled && updated.privacyAndLearningSettings.autoSyncEnabled,
    )
  }

  suspend fun setAutoSyncEnabled(enabled: Boolean) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(autoSyncEnabled = enabled),
      )
    }
    val updated = preferencesStore.preferencesFlow.first()
    syncCoordinator.scheduleBackgroundSync(
      wifiOnly = updated.privacyAndLearningSettings.wifiOnlySync,
      autoSyncEnabled = enabled && !updated.privacyAndLearningSettings.localOnlyStorageMode,
    )
  }

  suspend fun setWifiOnlySync(wifiOnly: Boolean) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(wifiOnlySync = wifiOnly),
      )
    }
    val updated = preferencesStore.preferencesFlow.first()
    syncCoordinator.scheduleBackgroundSync(
      wifiOnly = wifiOnly,
      autoSyncEnabled = updated.privacyAndLearningSettings.autoSyncEnabled && !updated.privacyAndLearningSettings.localOnlyStorageMode,
    )
  }

  suspend fun setAutoBackupEnabled(enabled: Boolean) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(autoBackupEnabled = enabled),
      )
    }
  }

  suspend fun setConflictStrategy(strategy: SyncConflictStrategy) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(conflictStrategy = strategy),
      )
    }
  }

  suspend fun triggerSyncNow(manualRetry: Boolean = true): SyncRunSummary {
    val summary = syncCoordinator.runSyncCycle(manualRetry = manualRetry)
    return summary
  }

  suspend fun recordLocalChange(
    domain: SyncDomain,
    entityId: String,
    operationType: SyncChangeOperationType,
    version: Long = 1L,
    payloadSummary: String,
    workspaceId: String? = null,
  ) = syncCoordinator.recordLocalChange(
    domain = domain,
    entityId = entityId,
    operationType = operationType,
    version = version,
    payloadSummary = payloadSummary,
    workspaceId = workspaceId,
  )

  suspend fun resolveConflict(
    conflictId: String,
    policy: DataConflictResolutionPolicy,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
  ): Pair<Boolean, String> {
    val entity = dao.getConflictById(conflictId) ?: return false to "Conflict record not found."
    val model = entity.toModel()
    if (!SyncConflictEngine.canMemberResolveWorkspaceConflict(model, currentMember, activeHousehold)) {
      return false to "Only household Administrators or Owners can resolve workspace conflicts."
    }
    val outcome = SyncConflictEngine.resolveItemConflict(model, policy)
    if (!outcome.resolved) {
      return false to outcome.summary
    }
    dao.upsertConflict(
      entity.copy(
        isResolved = true,
        appliedPolicy = outcome.appliedPolicy.name,
        resolvedAtMillis = System.currentTimeMillis(),
      ),
    )
    if (cloudSyncBackend.isConfigured) {
      val token = currentAccessToken()
      if (token != null) {
        cloudSyncBackend.submitConflictResolution(token, conflictId, policy)
      }
    }
    return true to outcome.summary
  }

  suspend fun signUpWithEmail(
    email: String,
    passwordPlaintext: String,
    displayName: String,
  ): BackendCallResult<AccountSessionInfo> {
    val cleanEmail = email.trim().lowercase()
    val cleanName = displayName.trim().ifBlank { "Chef" }
    if (!cleanEmail.contains("@") || passwordPlaintext.length < 8) {
      return BackendCallResult.ValidationError(
        code = "INVALID_CREDENTIALS",
        message = "Enter a valid email address and a password of at least 8 characters.",
      )
    }
    val deviceId = currentDeviceId()
    val deviceName = currentDeviceName()
    return when (val res = authBackend.signUpWithEmail(cleanEmail, passwordPlaintext, cleanName, deviceId, deviceName)) {
      is BackendCallResult.Success -> {
        persistAuthenticatedSession(res.data)
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.AUTH_SUCCESS,
          severity = com.example.core.model.SecurityAuditSeverity.INFO,
          actorUserId = res.data.userId,
          targetResource = "AccountSession",
          outcome = "Sign-up succeeded",
          detail = "Email account registered safely.",
        )
        BackendCallResult.Success(res.data.sessionInfo)
      }
      is BackendCallResult.Unauthorized, is BackendCallResult.ValidationError, is BackendCallResult.ServerError -> {
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.AUTH_FAILURE,
          severity = com.example.core.model.SecurityAuditSeverity.WARNING,
          actorUserId = "auth_candidate",
          targetResource = "AccountSession",
          outcome = "Sign-up failed",
          detail = "Account registration attempt was rejected.",
        )
        res
      }
      is BackendCallResult.Unconfigured -> res
      is BackendCallResult.NetworkUnavailable -> res
      is BackendCallResult.RateLimited -> res
      is BackendCallResult.Conflict -> res
    }
  }

  suspend fun signInWithEmail(
    email: String,
    passwordPlaintext: String,
  ): BackendCallResult<AccountSessionInfo> {
    val cleanEmail = email.trim().lowercase()
    if (!cleanEmail.contains("@") || passwordPlaintext.isBlank()) {
      return BackendCallResult.ValidationError("INVALID_INPUT", "Enter both your email and password.")
    }
    return when (
      val res = authBackend.signInWithEmail(cleanEmail, passwordPlaintext, currentDeviceId(), currentDeviceName())
    ) {
      is BackendCallResult.Success -> {
        persistAuthenticatedSession(res.data)
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.AUTH_SUCCESS,
          severity = com.example.core.model.SecurityAuditSeverity.INFO,
          actorUserId = res.data.userId,
          targetResource = "AccountSession",
          outcome = "Email Sign-in succeeded",
          detail = "Session created for current device.",
        )
        BackendCallResult.Success(res.data.sessionInfo)
      }
      is BackendCallResult.Unauthorized, is BackendCallResult.ValidationError, is BackendCallResult.ServerError -> {
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.AUTH_FAILURE,
          severity = com.example.core.model.SecurityAuditSeverity.WARNING,
          actorUserId = "auth_candidate",
          targetResource = "AccountSession",
          outcome = "Sign-in failed",
          detail = "Email sign-in rejected by auth provider.",
        )
        res
      }
      is BackendCallResult.Unconfigured -> res
      is BackendCallResult.NetworkUnavailable -> res
      is BackendCallResult.RateLimited -> res
      is BackendCallResult.Conflict -> res
    }
  }

  suspend fun signInWithGoogleIdToken(idToken: String): BackendCallResult<AccountSessionInfo> {
    if (idToken.isBlank()) {
      return BackendCallResult.ValidationError("MISSING_TOKEN", "Google ID token was empty.")
    }
    return when (val res = authBackend.signInWithGoogleIdToken(idToken, currentDeviceId(), currentDeviceName())) {
      is BackendCallResult.Success -> {
        persistAuthenticatedSession(res.data)
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.AUTH_SUCCESS,
          severity = com.example.core.model.SecurityAuditSeverity.INFO,
          actorUserId = res.data.userId,
          targetResource = "AccountSession",
          outcome = "Google Sign-in succeeded",
          detail = "Google session established cleanly.",
        )
        BackendCallResult.Success(res.data.sessionInfo)
      }
      is BackendCallResult.Unauthorized -> {
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.AUTH_FAILURE,
          severity = com.example.core.model.SecurityAuditSeverity.WARNING,
          actorUserId = "auth_candidate",
          targetResource = "AccountSession",
          outcome = "Google Sign-in unauthorized",
          detail = "Google sign-in rejected.",
        )
        res
      }
      is BackendCallResult.Unconfigured -> res
      is BackendCallResult.NetworkUnavailable -> res
      is BackendCallResult.RateLimited -> res
      is BackendCallResult.Conflict -> res
      is BackendCallResult.ValidationError -> res
      is BackendCallResult.ServerError -> res
    }
  }

  /**
   * Saves optional local profile identification when no cloud auth server is connected.
   * Explicitly does NOT mark email as cloud-verified or issue remote sync tokens.
   */
  suspend fun saveLocalMemberIdentity(displayName: String, optionalEmail: String?) {
    val cleanName = displayName.trim().ifBlank { "Chef" }
    val cleanEmail = optionalEmail?.trim()?.lowercase()?.takeIf { it.contains("@") }
    val nowMs = System.currentTimeMillis()
    val currentPrefs = preferencesStore.preferencesFlow.first()
    val userId = currentPrefs.localUserId
    preferencesStore.updatePreferences { cur ->
      cur.copy(
        preferredName = cleanName,
        accountEmail = cleanEmail ?: cur.accountEmail,
        isRegisteredAccount = cleanEmail != null,
        privacyAndLearningSettings = cur.privacyAndLearningSettings.copy(
          emailVerified = false,
          authMethodName = if (cleanEmail != null) AuthMethod.EMAIL_PASSWORD.name else AuthMethod.NONE_GUEST.name,
        ),
      )
    }
    if (cleanEmail != null) {
      dao.upsertAccountSession(
        AccountSessionEntity(
          sessionId = "local_dev_session",
          userId = userId,
          deviceId = currentDeviceId(),
          deviceName = "${currentDeviceName()} (Local Only)",
          authMethod = AuthMethod.EMAIL_PASSWORD.name,
          email = cleanEmail,
          emailVerified = false,
          isCurrentDevice = true,
          createdAtMillis = nowMs,
          lastActiveAtMillis = nowMs,
          expiresAtMillis = null,
          isRevoked = false,
        ),
      )
    }
  }

  suspend fun requestEmailVerification(email: String): BackendCallResult<Boolean> =
    authBackend.requestEmailVerification(email.trim().lowercase())

  suspend fun requestPasswordReset(email: String): BackendCallResult<Boolean> =
    authBackend.requestPasswordReset(email.trim().lowercase())

  suspend fun revokeSession(sessionId: String): Pair<Boolean, String> {
    dao.revokeAccountSession(sessionId)
    credentialVault.clearSessionTokens(sessionId)
    if (authBackend.isConfigured) {
      val token = currentAccessToken()
      if (token != null) {
        authBackend.revokeSession(token, sessionId)
      }
    }
    val prefs = preferencesStore.preferencesFlow.first()
    securityAuditRepository?.logEvent(
      type = com.example.core.model.SecurityAuditEventType.SESSION_REVOKED,
      severity = com.example.core.model.SecurityAuditSeverity.INFO,
      actorUserId = prefs.localUserId,
      targetResource = sessionId,
      outcome = "Session revoked",
      detail = "Device session and Keystore tokens cleared locally.",
    )
    return true to "Session revoked on this device."
  }

  suspend fun ensureValidSessionOrRefresh(nowMs: Long = System.currentTimeMillis()): Boolean {
    val active = dao.getAccountSessionsOnce().firstOrNull { it.isCurrentDevice && !it.isRevoked } ?: return false
    if (active.expiresAtMillis == null || nowMs <= active.expiresAtMillis) {
      return true
    }
    val secrets = credentialVault.readSessionTokens(active.sessionId)
    val refresh = secrets?.refreshToken
    if (authBackend.isConfigured && !refresh.isNullOrBlank()) {
      securityAuditRepository?.logEvent(
        type = com.example.core.model.SecurityAuditEventType.SESSION_REFRESH_REQUESTED,
        severity = com.example.core.model.SecurityAuditSeverity.INFO,
        actorUserId = active.userId,
        targetResource = active.sessionId,
        outcome = "Attempting refresh",
        detail = "Access session expired; attempting token refresh.",
        nowMs = nowMs,
      )
      val refreshed = authBackend.refreshSession(refresh, currentDeviceId())
      if (refreshed is BackendCallResult.Success) {
        persistAuthenticatedSession(refreshed.data)
        return true
      }
    }
    dao.revokeAccountSession(active.sessionId)
    credentialVault.clearSessionTokens(active.sessionId)
    securityAuditRepository?.logEvent(
      type = com.example.core.model.SecurityAuditEventType.SESSION_EXPIRED,
      severity = com.example.core.model.SecurityAuditSeverity.WARNING,
      actorUserId = active.userId,
      targetResource = active.sessionId,
      outcome = "Expired and cleared",
      detail = "Session expired and local secrets were cleared; re-authentication required for cloud actions.",
      nowMs = nowMs,
    )
    return false
  }

  suspend fun signOutToGuestMode(): String {
    val prefsSnapshot = preferencesStore.preferencesFlow.first()
    val sessions = dao.getAccountSessionsOnce()
    if (authBackend.isConfigured) {
      val current = sessions.firstOrNull { it.isCurrentDevice && !it.isRevoked }
      val token = current?.let { credentialVault.readSessionTokens(it.sessionId)?.accessToken }
      if (current != null && token != null) {
        authBackend.signOut(token, current.sessionId)
      }
    }
    credentialVault.clearAllSecrets()
    dao.clearAllAccountSessions()
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        isRegisteredAccount = false,
        accountEmail = null,
        privacyAndLearningSettings = prefs.privacyAndLearningSettings.copy(
          cloudSyncEnabled = false,
          emailVerified = false,
          authMethodName = AuthMethod.NONE_GUEST.name,
        ),
      )
    }
    securityAuditRepository?.logEvent(
      type = com.example.core.model.SecurityAuditEventType.SESSION_REVOKED,
      severity = com.example.core.model.SecurityAuditSeverity.INFO,
      actorUserId = prefsSnapshot.localUserId,
      targetResource = "AccountSession",
      outcome = "Signed out to Guest Mode",
      detail = "Credentials and active sessions cleared; local device records preserved.",
    )
    return "Signed out safely. All local kitchen data remains accessible in Guest Mode."
  }

  suspend fun runIntegrityInspection(): DatabaseIntegrityReport =
    integrityManager.runIntegrityInspection()

  suspend fun repairOrphanLinks(): Int =
    integrityManager.repairOrphanReferencesSafely()

  suspend fun previewGuestMigration(
    targetUserId: String,
    targetEmail: String?,
  ): GuestToAccountMigrationPreview = migrationManager.buildPreview(targetUserId, targetEmail)

  suspend fun executeOrResumeGuestMigration(
    targetUserId: String,
    targetEmail: String?,
    resumeMigrationId: String? = null,
  ): GuestToAccountMigrationState = migrationManager.runBatchedMigration(
    targetUserId = targetUserId,
    targetEmail = targetEmail,
    resumeMigrationId = resumeMigrationId,
  )

  suspend fun createLocalBackup(
    passphrase: String? = null,
    safUri: Uri? = null,
    fileName: String = "zestory_backup_${System.currentTimeMillis()}.zestory.json",
  ): SerializedBackupDocument {
    val doc = backupManager.createBackupSnapshot(
      passphrase = passphrase,
      fileName = fileName,
      safUri = safUri,
    )
    val actorId = preferencesStore.preferencesFlow.first().localUserId
    securityAuditRepository?.logEvent(
      type = com.example.core.model.SecurityAuditEventType.BACKUP_OUTCOME,
      severity = com.example.core.model.SecurityAuditSeverity.INFO,
      actorUserId = actorId,
      targetResource = doc.backupId,
      outcome = if (doc.isEncrypted) "Encrypted Backup Created" else "Unencrypted Backup Created",
      detail = "Snapshot checksum ${doc.checksumSha256.take(12)} verified.",
    )
    return doc
  }

  suspend fun triggerCloudBackupUpload(doc: SerializedBackupDocument): BackendCallResult<BackupMetadata> {
    if (!cloudBackupBackend.isConfigured) {
      return BackendCallResult.Unconfigured(
        "Cloud backup storage is not configured in this build. Your backup file is saved locally via Android SAF.",
      )
    }
    val token = currentAccessToken()
      ?: return BackendCallResult.Unauthorized("Sign in to upload backups to cloud storage.")
    val meta = BackupMetadata(
      backupId = doc.backupId,
      fileName = "zestory_cloud_${doc.backupId}.zestory.json",
      uriOrPath = "pending_upload",
      schemaVersion = doc.schemaVersion,
      createdAtMillis = doc.createdAtMillis,
      recordCounts = doc.recordCounts,
      checksumSha256 = doc.checksumSha256,
      isEncrypted = doc.isEncrypted,
      backupLocationType = "Cloud Storage",
      isVerified = false,
    )
    return when (val targetRes = cloudBackupBackend.requestSignedUploadTarget(token, meta)) {
      is BackendCallResult.Success -> cloudBackupBackend.uploadEncryptedSnapshot(
        target = targetRes.data,
        payloadBytes = doc.rawFileText.toByteArray(Charsets.UTF_8),
        checksumSha256 = doc.checksumSha256,
      )
      is BackendCallResult.Unconfigured -> targetRes
      is BackendCallResult.NetworkUnavailable -> targetRes
      is BackendCallResult.Unauthorized -> targetRes
      is BackendCallResult.RateLimited -> targetRes
      is BackendCallResult.Conflict -> targetRes
      is BackendCallResult.ValidationError -> targetRes
      is BackendCallResult.ServerError -> targetRes
    }
  }

  fun readSafUriText(uri: Uri): String? = backupManager.readSafUriText(uri)

  suspend fun inspectBackupForRestore(rawText: String, passphrase: String? = null): RestorePreviewReport =
    backupManager.inspectBackupForRestore(rawText, passphrase)

  suspend fun restoreBackup(
    rawText: String,
    passphrase: String? = null,
    selectedCategories: Set<BackupCategory> = BackupCategory.entries.toSet(),
    preserveNewerLocalRecords: Boolean = true,
  ): RestoreExecutionResult {
    val result = backupManager.restoreFromBackup(
      rawText = rawText,
      passphrase = passphrase,
      selectedCategories = selectedCategories,
      preserveNewerLocalRecords = preserveNewerLocalRecords,
    )
    val actorId = preferencesStore.preferencesFlow.first().localUserId
    securityAuditRepository?.logEvent(
      type = com.example.core.model.SecurityAuditEventType.RESTORE_OUTCOME,
      severity = if (result.succeeded) com.example.core.model.SecurityAuditSeverity.INFO else com.example.core.model.SecurityAuditSeverity.WARNING,
      actorUserId = actorId,
      targetResource = "BackupRestore",
      outcome = if (result.succeeded) "Restored ${result.restoredCount} records" else "Restore blocked",
      detail = result.message,
    )
    return result
  }

  suspend fun buildExportPackage(
    categories: Set<DataExportCategory>,
    format: DataExportFormat,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
  ): GeneratedExportPackage = exportImportManager.buildExportPackage(
    categories = categories,
    format = format,
    activeHousehold = activeHousehold,
    currentMember = currentMember,
  )

  fun writeExportToSafUri(uri: Uri, pkg: GeneratedExportPackage): Boolean =
    exportImportManager.writeExportToSafUri(uri, pkg)

  fun launchExportShareSheet(pkg: GeneratedExportPackage): Boolean =
    exportImportManager.launchShareSheet(pkg)

  suspend fun validateImport(rawText: String, format: DataExportFormat): ImportValidationPreview {
    val preview = exportImportManager.validateImportContent(rawText, format)
    if (!preview.isValid) {
      val actorId = preferencesStore.preferencesFlow.first().localUserId
      securityAuditRepository?.logEvent(
        type = com.example.core.model.SecurityAuditEventType.IMPORT_VALIDATION_REJECTED,
        severity = com.example.core.model.SecurityAuditSeverity.WARNING,
        actorUserId = actorId,
        targetResource = format.name,
        outcome = "Import Rejected",
        detail = preview.blockingError ?: "Import validation failed.",
      )
    }
    return preview
  }

  suspend fun applyImport(
    rawText: String,
    format: DataExportFormat,
    replaceExistingSameId: Boolean = false,
  ): ImportApplyResult = exportImportManager.applyValidatedImport(rawText, format, replaceExistingSameId)

  suspend fun buildAccountDeletionPlan(): AccountDeletionPlan {
    val prefs = preferencesStore.preferencesFlow.first()
    val households = database.householdDao().getHouseholdsOnce()
    val blockingHouseholds = mutableListOf<Household>()
    for (hh in households) {
      val members = database.householdDao().getMembersOnce(hh.id)
      val currentMember = members.firstOrNull { it.isCurrentLocalUser || it.userId == prefs.localUserId }
      val isOwner = currentMember != null &&
        currentMember.role == HouseholdRole.OWNER.name &&
        hh.ownerMemberId == currentMember.id
      val otherActiveMembers = members.any {
        it.id != currentMember?.id && it.membershipStatus == HouseholdMembershipStatus.ACTIVE.name
      }
      if (isOwner && otherActiveMembers) {
        blockingHouseholds.add(
          Household(
            id = hh.id,
            name = hh.name,
            description = hh.description,
            avatarEmoji = hh.avatarEmoji,
            ownerMemberId = hh.ownerMemberId,
            defaultServings = hh.defaultServings,
            shareMemberAllergiesSafely = hh.shareMemberAllergiesSafely,
            allowMemberInvites = hh.allowMemberInvites,
            requirePurchaseApproval = hh.requirePurchaseApproval,
            createdAtMillis = hh.createdAtMillis,
            updatedAtMillis = hh.updatedAtMillis,
          ),
        )
      }
    }

    val pendingSync = dao.countPendingSync()
    val integrity = integrityManager.runIntegrityInspection()
    val warnings = mutableListOf<String>()
    if (blockingHouseholds.isNotEmpty()) {
      warnings.add(
        "Transfer ownership of ${blockingHouseholds.joinToString { it.name }} before deleting your account.",
      )
    }
    if (pendingSync > 0) {
      warnings.add("$pendingSync local change(s) have not been synced to the cloud and will be permanently erased locally.")
    }
    if (!authBackend.isConfigured && prefs.isRegisteredAccount) {
      warnings.add("Cloud backend is not connected: this action wipes local data now and records a pending cloud deletion contract.")
    }

    return AccountDeletionPlan(
      userId = prefs.localUserId,
      email = prefs.accountEmail,
      isRegisteredAccount = prefs.isRegisteredAccount,
      isBackendConnected = authBackend.isConfigured,
      ownedHouseholdsRequiringTransfer = blockingHouseholds,
      pendingSyncChangesCount = pendingSync,
      localRecordsCount = integrity.totalStoredRecords,
      requiresReauth = authBackend.isConfigured && prefs.isRegisteredAccount,
      warnings = warnings,
    )
  }

  suspend fun executeAccountDeletion(
    reauthVerificationToken: String = "",
    clearAllLocalData: Boolean = true,
  ): AccountDeletionOutcome {
    val plan = buildAccountDeletionPlan()
    if (plan.ownedHouseholdsRequiringTransfer.isNotEmpty()) {
      return AccountDeletionOutcome(
        localDataCleared = false,
        remoteDeletionSubmitted = false,
        blockedByOwnershipTransfer = true,
        pendingBackendDeletionContractId = null,
        message = "Account deletion blocked: transfer ownership of ${plan.ownedHouseholdsRequiringTransfer.joinToString { it.name }} first.",
      )
    }

    var remoteSubmitted = false
    var pendingContractId: String? = null
    if (plan.isRegisteredAccount) {
      if (authBackend.isConfigured) {
        val token = currentAccessToken()
          ?: return AccountDeletionOutcome(
            localDataCleared = false,
            remoteDeletionSubmitted = false,
            blockedByOwnershipTransfer = false,
            pendingBackendDeletionContractId = null,
            message = "Active session required for remote account deletion.",
          )
        when (val res = authBackend.deleteAccount(token, reauthVerificationToken)) {
          is BackendCallResult.Success -> {
            remoteSubmitted = true
            pendingContractId = res.data.contractId
          }
          is BackendCallResult.Unconfigured -> {
            pendingContractId = "pending_del_${UUID.randomUUID().toString().take(8)}"
          }
          is BackendCallResult.Unauthorized -> {
            return AccountDeletionOutcome(false, false, false, null, res.message)
          }
          else -> {
            return AccountDeletionOutcome(false, false, false, null, "Remote deletion failed before completion. No local data wiped.")
          }
        }
      } else {
        pendingContractId = "pending_backend_delete_${UUID.randomUUID().toString().take(8)}"
      }
    }

    if (clearAllLocalData) {
      clearAllLocalUserRecordsSafely()
    }
    credentialVault.clearAllSecrets()
    dao.clearAllAccountSessions()
    preferencesStore.clearAllPersonalPreferencesKeepSafety(keepSafetyRules = false)
    preferencesStore.updatePreferences { cur ->
      cur.copy(
        preferredName = "Chef",
        accountEmail = null,
        isRegisteredAccount = false,
        activeWorkspaceId = null,
        privacyAndLearningSettings = cur.privacyAndLearningSettings.copy(
          cloudSyncEnabled = false,
          localOnlyStorageMode = true,
          emailVerified = false,
          authMethodName = AuthMethod.NONE_GUEST.name,
        ),
      )
    }

    securityAuditRepository?.logEvent(
      type = com.example.core.model.SecurityAuditEventType.DATA_DELETION_REQUESTED,
      severity = com.example.core.model.SecurityAuditSeverity.HIGH,
      actorUserId = plan.userId,
      targetResource = if (plan.isRegisteredAccount) "RegisteredAccount" else "LocalGuestData",
      outcome = if (remoteSubmitted) "Account Deletion Submitted & Local Wiped" else "Local Data Wiped",
      detail = "Local user records and secrets wiped cleanly.",
    )
    val message = when {
      remoteSubmitted -> "Account deletion submitted to cloud backend and all local data cleared."
      pendingContractId != null -> "All local data wiped. Cloud account deletion requires connecting to the configured backend (contract ref: $pendingContractId)."
      else -> "All local device data cleared and reset to a fresh Guest state."
    }
    return AccountDeletionOutcome(
      localDataCleared = clearAllLocalData,
      remoteDeletionSubmitted = remoteSubmitted,
      blockedByOwnershipTransfer = false,
      pendingBackendDeletionContractId = pendingContractId,
      message = message,
    )
  }

  private suspend fun clearAllLocalUserRecordsSafely() {
    database.withTransaction {
      database.inventoryV2Dao().clearAllBatches()
      database.inventoryV2Dao().clearAllEntries()
      database.inventoryV2Dao().clearAllEvents()
      database.inventoryV2Dao().clearAllPurchases()
      database.inventoryV2Dao().clearAllAlerts()
      database.culinaryStudioDao().getCreatedRecipesOnce().forEach {
        database.culinaryStudioDao().deleteCreatedRecipe(it.id)
      }
      database.savedRecipeDao().observeSavedRecipeIds().first().forEach {
        database.savedRecipeDao().deleteSaved(it)
      }
      database.shoppingDao().observeLists().first().forEach {
        database.shoppingDao().deleteListWithItems(it.id)
      }
      database.planningDao().getMealPlanEntriesOnce().forEach {
        database.planningDao().deleteMealPlanEntry(it.id)
      }
      database.planningDao().observeKitchenTasks().first().forEach {
        database.planningDao().deleteKitchenTask(it.id)
      }
      database.cookingDao().getSessionsOnce().forEach {
        database.cookingDao().deleteTimersForSession(it.sessionId)
        database.cookingDao().deleteSession(it.sessionId)
      }
      database.foodSafetyDao().getWasteRecordsOnce().forEach {
        database.foodSafetyDao().deleteWasteRecord(it.id)
      }
      database.foodSafetyDao().getLeftoversOnce().forEach {
        database.foodSafetyDao().deleteLeftover(it.id)
      }
      database.discoveryDao().clearAllSearchHistory()
      database.discoveryDao().clearAllDiscoveryFeedback()
      database.recentlyViewedDao().clearHistory()
      database.householdDao().getHouseholdsOnce().forEach { hh ->
        val members = database.householdDao().getMembersOnce(hh.id)
        val me = members.firstOrNull { it.isCurrentLocalUser }
        if (me != null) {
          database.householdDao().upsertMember(
            me.copy(membershipStatus = HouseholdMembershipStatus.LEFT.name, updatedAtMillis = System.currentTimeMillis()),
          )
        }
        val activeOthers = members.any { it.id != me?.id && it.membershipStatus == HouseholdMembershipStatus.ACTIVE.name }
        if (!activeOthers) {
          database.householdDao().markHouseholdDeleted(hh.id)
        }
      }
    }
  }

  private suspend fun persistAuthenticatedSession(dto: com.example.core.backend.AuthBackendResponseDto) {
    val staleCurrentSessions = dao.getAccountSessionsOnce().filter {
      it.isCurrentDevice && !it.isRevoked && it.sessionId != dto.sessionInfo.sessionId
    }
    staleCurrentSessions.forEach { stale ->
      dao.revokeAccountSession(stale.sessionId)
      credentialVault.clearSessionTokens(stale.sessionId)
    }
    credentialVault.storeSessionTokens(
      StoredSessionSecrets(
        sessionId = dto.sessionInfo.sessionId,
        accessToken = dto.accessToken,
        refreshToken = dto.refreshToken,
        lastUpdatedMillis = System.currentTimeMillis(),
      ),
    )
    dao.upsertAccountSession(
      AccountSessionEntity(
        sessionId = dto.sessionInfo.sessionId,
        userId = dto.userId,
        deviceId = dto.sessionInfo.deviceId,
        deviceName = dto.sessionInfo.deviceName,
        authMethod = dto.authMethod.name,
        email = dto.email,
        emailVerified = dto.emailVerified,
        isCurrentDevice = true,
        createdAtMillis = dto.sessionInfo.createdAtMillis,
        lastActiveAtMillis = dto.sessionInfo.lastActiveAtMillis,
        expiresAtMillis = dto.sessionInfo.expiresAtMillis,
        isRevoked = false,
      ),
    )
    preferencesStore.updatePreferences { cur ->
      cur.copy(
        localUserId = dto.userId,
        preferredName = dto.displayName.ifBlank { cur.preferredName },
        accountEmail = dto.email,
        isRegisteredAccount = true,
        privacyAndLearningSettings = cur.privacyAndLearningSettings.copy(
          emailVerified = dto.emailVerified,
          authMethodName = dto.authMethod.name,
        ),
      )
    }
  }

  private suspend fun currentAccessToken(): String? {
    val active = dao.getAccountSessionsOnce().firstOrNull { it.isCurrentDevice && !it.isRevoked } ?: return null
    return credentialVault.readSessionTokens(active.sessionId)?.accessToken
  }

  suspend fun getActiveAccessToken(): String? = currentAccessToken()

  suspend fun refreshActiveSessionAndGetToken(nowMs: Long = System.currentTimeMillis()): String? {
    val active = dao.getAccountSessionsOnce().firstOrNull { it.isCurrentDevice && !it.isRevoked } ?: return null
    val refresh = credentialVault.readSessionTokens(active.sessionId)?.refreshToken ?: return null
    if (!authBackend.isConfigured || refresh.isBlank()) return null
    return when (val refreshed = authBackend.refreshSession(refresh, currentDeviceId())) {
      is BackendCallResult.Success -> {
        persistAuthenticatedSession(refreshed.data)
        securityAuditRepository?.logEvent(
          type = com.example.core.model.SecurityAuditEventType.SESSION_REFRESH_REQUESTED,
          severity = com.example.core.model.SecurityAuditSeverity.INFO,
          actorUserId = refreshed.data.userId,
          targetResource = refreshed.data.sessionInfo.sessionId,
          outcome = "Token refreshed via authenticator",
          detail = "Rotated access and refresh tokens after 401 challenge.",
          nowMs = nowMs,
        )
        refreshed.data.accessToken
      }
      else -> null
    }
  }

  private fun currentDeviceId(): String = Build.MODEL
    ?.lowercase()
    ?.replace(Regex("[^a-z0-9]+"), "_")
    ?.ifBlank { "android_device" } ?: "android_device"

  private fun currentDeviceName(): String =
    listOfNotNull(Build.MANUFACTURER, Build.MODEL).joinToString(" ").ifBlank { "Android Device" }
}

private fun AccountSessionEntity.toModel(): AccountSessionInfo = AccountSessionInfo(
  sessionId = sessionId,
  userId = userId,
  deviceId = deviceId,
  deviceName = deviceName,
  authMethod = runCatching { AuthMethod.valueOf(authMethod) }.getOrDefault(AuthMethod.EMAIL_PASSWORD),
  email = email,
  emailVerified = emailVerified,
  isCurrentDevice = isCurrentDevice,
  createdAtMillis = createdAtMillis,
  lastActiveAtMillis = lastActiveAtMillis,
  expiresAtMillis = expiresAtMillis,
  isRevoked = isRevoked,
)
