package com.example.feature.datamanagement

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.backend.BackendCallResult
import com.example.core.backup.GeneratedExportPackage
import com.example.core.data.DataManagementRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.RecipeRepository
import com.example.core.firebase.FirestoreKitchenRepository
import com.example.core.firebase.FirestoreStreamState
import com.example.core.firebase.GoogleAuthController
import com.example.core.firebase.GoogleSignInOutcome
import com.example.core.model.AccountDeletionOutcome
import com.example.core.model.AccountDeletionPlan
import com.example.core.model.AccountSessionInfo
import com.example.core.model.BackupCategory
import com.example.core.model.BackupMetadata
import com.example.core.model.CloudSyncStatus
import com.example.core.model.DataConflictItem
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.DataExportCategory
import com.example.core.model.DataExportFormat
import com.example.core.model.DataMode
import com.example.core.model.DatabaseIntegrityReport
import com.example.core.model.DeletionTombstone
import com.example.core.model.GuestToAccountMigrationPreview
import com.example.core.model.GuestToAccountMigrationState
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.ImportApplyResult
import com.example.core.model.ImportValidationPreview
import com.example.core.model.RestoreExecutionResult
import com.example.core.model.RestorePreviewReport
import com.example.core.model.SyncChangeEntry
import com.example.core.model.SyncCheckpoint
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.UserPreferences
import com.example.core.security.SensitiveLogSanitizer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class BaseDataStreams(
  val prefs: UserPreferences,
  val changes: List<SyncChangeEntry>,
  val checkpoints: List<SyncCheckpoint>,
  val tombstones: List<DeletionTombstone>,
  val conflicts: List<DataConflictItem>,
)

private data class AccountDataStreams(
  val sessions: List<AccountSessionInfo>,
  val backups: List<BackupMetadata>,
  val migrations: List<GuestToAccountMigrationState>,
  val households: List<Household>,
)

private data class AuxiliaryDataStreams(
  val integrity: DatabaseIntegrityReport?,
  val migPreview: GuestToAccountMigrationPreview?,
  val restPreview: RestorePreviewReport?,
  val impPreview: ImportValidationPreview?,
  val delPlan: AccountDeletionPlan?,
)

private data class RestoreImportUiStreams(
  val pendingRestoreRawText: String?,
  val restoreResult: RestoreExecutionResult?,
  val pendingImportRawText: String?,
  val pendingImportFormat: DataExportFormat,
  val importResult: ImportApplyResult?,
)

private data class OperationUiStreams(
  val deletionOutcome: AccountDeletionOutcome?,
  val lastExportPackage: GeneratedExportPackage?,
  val isBusy: Boolean,
  val syncStatus: CloudSyncStatus,
  val statusBannerMessage: String?,
)

private data class FirebaseCloudUiSnapshot(
  val isGoogleSignedIn: Boolean = false,
  val googleDisplayName: String? = null,
  val googleEmail: String? = null,
  val firestoreRecipesCount: Int = 0,
  val firestorePantryCount: Int = 0,
  val firestoreErrorMessage: String? = null,
)

data class DataManagementUiState(
  val preferences: UserPreferences = UserPreferences(),
  val dataMode: DataMode = DataMode.LOCAL_ONLY,
  val syncStatus: CloudSyncStatus = CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE,
  val isAuthBackendConfigured: Boolean = false,
  val isCloudSyncConfigured: Boolean = false,
  val isCloudBackupConfigured: Boolean = false,
  val isKeystoreVaultActive: Boolean = true,
  val isGoogleSignedIn: Boolean = false,
  val googleDisplayName: String? = null,
  val googleEmail: String? = null,
  val firestoreRecipesCount: Int = 0,
  val firestorePantryCount: Int = 0,
  val firestoreErrorMessage: String? = null,
  val syncChanges: List<SyncChangeEntry> = emptyList(),
  val syncCheckpoints: List<SyncCheckpoint> = emptyList(),
  val tombstones: List<DeletionTombstone> = emptyList(),
  val conflicts: List<DataConflictItem> = emptyList(),
  val sessions: List<AccountSessionInfo> = emptyList(),
  val backups: List<BackupMetadata> = emptyList(),
  val migrationLogs: List<GuestToAccountMigrationState> = emptyList(),
  val activeHousehold: Household? = null,
  val currentMember: HouseholdMember? = null,
  val integrityReport: DatabaseIntegrityReport? = null,
  val migrationPreview: GuestToAccountMigrationPreview? = null,
  val restorePreview: RestorePreviewReport? = null,
  val pendingRestoreRawText: String? = null,
  val restoreResult: RestoreExecutionResult? = null,
  val importPreview: ImportValidationPreview? = null,
  val pendingImportRawText: String? = null,
  val pendingImportFormat: DataExportFormat = DataExportFormat.JSON,
  val importResult: ImportApplyResult? = null,
  val deletionPlan: AccountDeletionPlan? = null,
  val deletionOutcome: AccountDeletionOutcome? = null,
  val lastExportPackage: GeneratedExportPackage? = null,
  val isBusy: Boolean = false,
  val statusBannerMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DataManagementViewModel(
  private val repository: DataManagementRepository,
  private val householdRepository: HouseholdRepository,
  private val googleAuthController: GoogleAuthController? = null,
  private val firestoreKitchenRepository: FirestoreKitchenRepository? = null,
  private val recipeRepository: RecipeRepository? = null,
  private val inventoryRepository: InventoryRepository? = null,
) : ViewModel() {

  private val _integrityReport = MutableStateFlow<DatabaseIntegrityReport?>(null)
  private val _migrationPreview = MutableStateFlow<GuestToAccountMigrationPreview?>(null)
  private val _restorePreview = MutableStateFlow<RestorePreviewReport?>(null)
  private val _pendingRestoreText = MutableStateFlow<String?>(null)
  private val _restoreResult = MutableStateFlow<RestoreExecutionResult?>(null)
  private val _importPreview = MutableStateFlow<ImportValidationPreview?>(null)
  private val _pendingImportText = MutableStateFlow<String?>(null)
  private val _pendingImportFormat = MutableStateFlow(DataExportFormat.JSON)
  private val _importResult = MutableStateFlow<ImportApplyResult?>(null)
  private val _deletionPlan = MutableStateFlow<AccountDeletionPlan?>(null)
  private val _deletionOutcome = MutableStateFlow<AccountDeletionOutcome?>(null)
  private val _lastExport = MutableStateFlow<GeneratedExportPackage?>(null)
  private val _isBusy = MutableStateFlow(false)
  private val _statusBanner = MutableStateFlow<String?>(null)
  private val _syncStatus = MutableStateFlow(CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE)

  private val firebaseCloudFlow: Flow<FirebaseCloudUiSnapshot> =
    if (googleAuthController == null || firestoreKitchenRepository == null) {
      flowOf(FirebaseCloudUiSnapshot())
    } else {
      googleAuthController.observeAuthUser().flatMapLatest { user ->
        if (user == null) {
          flowOf(FirebaseCloudUiSnapshot())
        } else {
          combine(
            firestoreKitchenRepository.observeRecipes(user.uid),
            firestoreKitchenRepository.observePantry(user.uid),
          ) { recipesState, pantryState ->
            val recipesCount = (recipesState as? FirestoreStreamState.Success)?.data?.size ?: 0
            val pantryCount = (pantryState as? FirestoreStreamState.Success)?.data?.size ?: 0
            val errMsg = (recipesState as? FirestoreStreamState.Error)?.message
              ?: (pantryState as? FirestoreStreamState.Error)?.message
            FirebaseCloudUiSnapshot(
              isGoogleSignedIn = true,
              googleDisplayName = user.displayName,
              googleEmail = user.email,
              firestoreRecipesCount = recipesCount,
              firestorePantryCount = pantryCount,
              firestoreErrorMessage = errMsg,
            )
          }
        }
      }
    }

  private val baseStreams = combine(
    repository.preferencesFlow,
    repository.syncChangesFlow,
    repository.syncCheckpointsFlow,
    repository.tombstonesFlow,
    repository.conflictsFlow,
  ) { prefs, changes, checkpoints, tombstones, conflicts ->
    BaseDataStreams(prefs, changes, checkpoints, tombstones, conflicts)
  }

  private val accountStreams = combine(
    repository.sessionsFlow,
    repository.backupHistoryFlow,
    repository.migrationLogsFlow,
    householdRepository.households,
  ) { sessions, backups, migrations, households ->
    AccountDataStreams(sessions, backups, migrations, households)
  }

  private val auxiliaryStreams = combine(
    _integrityReport,
    _migrationPreview,
    _restorePreview,
    _importPreview,
    _deletionPlan,
  ) { integrity, migPreview, restPreview, impPreview, delPlan ->
    AuxiliaryDataStreams(integrity, migPreview, restPreview, impPreview, delPlan)
  }

  private val restoreImportStreams = combine(
    _pendingRestoreText,
    _restoreResult,
    _pendingImportText,
    _pendingImportFormat,
    _importResult,
  ) { restText, restRes, impText, impFmt, impRes ->
    RestoreImportUiStreams(restText, restRes, impText, impFmt, impRes)
  }

  private val operationStreams = combine(
    _deletionOutcome,
    _lastExport,
    _isBusy,
    _syncStatus,
    _statusBanner,
  ) { delOut, lastExp, busy, syncSt, banner ->
    OperationUiStreams(delOut, lastExp, busy, syncSt, banner)
  }

  private val coroutineHandler = CoroutineExceptionHandler { _, throwable ->
    _isBusy.value = false
    _statusBanner.value = SensitiveLogSanitizer.sanitizeErrorMessage(throwable)
  }

  private val baseCombined = combine(
    baseStreams,
    accountStreams,
    auxiliaryStreams,
    restoreImportStreams,
    operationStreams,
  ) { base, acct, aux, restImp, ops ->
    val prefs = base.prefs
    val activeHh = prefs.activeWorkspaceId?.let { wid -> acct.households.firstOrNull { it.id == wid } }

    DataManagementUiState(
      preferences = prefs,
      dataMode = repository.deriveDataMode(prefs),
      syncStatus = ops.syncStatus,
      isAuthBackendConfigured = repository.isAuthBackendConfigured,
      isCloudSyncConfigured = repository.isCloudSyncConfigured,
      isCloudBackupConfigured = repository.isCloudBackupConfigured,
      isKeystoreVaultActive = repository.isKeystoreVaultActive,
      syncChanges = base.changes,
      syncCheckpoints = base.checkpoints,
      tombstones = base.tombstones,
      conflicts = base.conflicts,
      sessions = acct.sessions,
      backups = acct.backups,
      migrationLogs = acct.migrations,
      activeHousehold = activeHh,
      currentMember = null,
      integrityReport = aux.integrity,
      migrationPreview = aux.migPreview,
      restorePreview = aux.restPreview,
      pendingRestoreRawText = restImp.pendingRestoreRawText,
      restoreResult = restImp.restoreResult,
      importPreview = aux.impPreview,
      pendingImportRawText = restImp.pendingImportRawText,
      pendingImportFormat = restImp.pendingImportFormat,
      importResult = restImp.importResult,
      deletionPlan = aux.delPlan,
      deletionOutcome = ops.deletionOutcome,
      lastExportPackage = ops.lastExportPackage,
      isBusy = ops.isBusy,
      statusBannerMessage = ops.statusBannerMessage,
    )
  }

  val uiState: StateFlow<DataManagementUiState> = combine(
    baseCombined,
    firebaseCloudFlow,
  ) { state, cloud ->
    state.copy(
      isGoogleSignedIn = cloud.isGoogleSignedIn,
      googleDisplayName = cloud.googleDisplayName,
      googleEmail = cloud.googleEmail,
      firestoreRecipesCount = cloud.firestoreRecipesCount,
      firestorePantryCount = cloud.firestorePantryCount,
      firestoreErrorMessage = cloud.firestoreErrorMessage,
    )
  }.flowOn(Dispatchers.Default)
    .distinctUntilChanged()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = DataManagementUiState(),
    )

  private val _currentMemberFlow = MutableStateFlow<HouseholdMember?>(null)
  val currentMemberState: StateFlow<HouseholdMember?> = _currentMemberFlow.asStateFlow()

  init {
    refreshIntegrityAndStatus()
  }

  fun clearBanner() {
    _statusBanner.value = null
  }

  fun refreshIntegrityAndStatus() {
    viewModelScope.launch(coroutineHandler) {
      val prefs = repository.preferencesFlow.first()
      _syncStatus.value = repository.deriveSyncStatus(prefs)
      _integrityReport.value = repository.runIntegrityInspection()
      val wid = prefs.activeWorkspaceId
      _currentMemberFlow.value = if (wid != null) {
        householdRepository.observeMembers(wid).first().firstOrNull { it.isCurrentLocalUser }
      } else {
        null
      }
    }
  }

  fun setLocalOnlyMode(localOnly: Boolean) {
    viewModelScope.launch(coroutineHandler) {
      repository.setLocalOnlyStorageMode(localOnly)
      val prefs = repository.preferencesFlow.first()
      _syncStatus.value = repository.deriveSyncStatus(prefs)
      _statusBanner.value = if (localOnly) {
        "Switched to Local-Only mode. No cloud sync will run."
      } else {
        "Local-Only lock disabled. Offline-first sync tracking active."
      }
    }
  }

  fun setAutoSyncEnabled(enabled: Boolean) {
    viewModelScope.launch(coroutineHandler) { repository.setAutoSyncEnabled(enabled) }
  }

  fun setWifiOnlySync(wifiOnly: Boolean) {
    viewModelScope.launch(coroutineHandler) {
      repository.setWifiOnlySync(wifiOnly)
      val prefs = repository.preferencesFlow.first()
      _syncStatus.value = repository.deriveSyncStatus(prefs)
    }
  }

  fun setAutoBackupEnabled(enabled: Boolean) {
    viewModelScope.launch(coroutineHandler) { repository.setAutoBackupEnabled(enabled) }
  }

  fun setConflictStrategy(strategy: SyncConflictStrategy) {
    viewModelScope.launch(coroutineHandler) { repository.setConflictStrategy(strategy) }
  }

  fun triggerSyncNow() {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val res = repository.triggerSyncNow(manualRetry = true)
      _syncStatus.value = res.overallStatus
      _statusBanner.value = res.message
      _isBusy.value = false
    }
  }

  fun resolveConflict(conflictId: String, policy: DataConflictResolutionPolicy) {
    viewModelScope.launch(coroutineHandler) {
      val st = uiState.value
      val (ok, msg) = repository.resolveConflict(
        conflictId = conflictId,
        policy = policy,
        activeHousehold = st.activeHousehold,
        currentMember = _currentMemberFlow.value,
      )
      _statusBanner.value = msg
      if (ok) refreshIntegrityAndStatus()
    }
  }

  fun repairOrphans() {
    viewModelScope.launch(coroutineHandler) {
      val fixed = repository.repairOrphanLinks()
      _integrityReport.value = repository.runIntegrityInspection()
      _statusBanner.value = "Cleaned up $fixed orphan link(s) safely."
    }
  }

  fun signUpWithEmail(email: String, password: String, displayName: String) {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      when (val res = repository.signUpWithEmail(email, password, displayName)) {
        is BackendCallResult.Success -> {
          _statusBanner.value = "Account created for ${res.data.email}."
        }
        is BackendCallResult.Unconfigured -> _statusBanner.value = res.reason
        is BackendCallResult.ValidationError -> _statusBanner.value = res.message
        is BackendCallResult.NetworkUnavailable -> _statusBanner.value = res.message
        is BackendCallResult.Unauthorized -> _statusBanner.value = res.message
        is BackendCallResult.RateLimited -> _statusBanner.value = res.message
        is BackendCallResult.ServerError -> _statusBanner.value = res.message
        is BackendCallResult.Conflict -> _statusBanner.value = res.message
      }
      _isBusy.value = false
    }
  }

  fun signInWithEmail(email: String, password: String) {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      when (val res = repository.signInWithEmail(email, password)) {
        is BackendCallResult.Success -> _statusBanner.value = "Signed in as ${res.data.email}."
        is BackendCallResult.Unconfigured -> _statusBanner.value = res.reason
        is BackendCallResult.ValidationError -> _statusBanner.value = res.message
        is BackendCallResult.NetworkUnavailable -> _statusBanner.value = res.message
        is BackendCallResult.Unauthorized -> _statusBanner.value = res.message
        is BackendCallResult.RateLimited -> _statusBanner.value = res.message
        is BackendCallResult.ServerError -> _statusBanner.value = res.message
        is BackendCallResult.Conflict -> _statusBanner.value = res.message
      }
      _isBusy.value = false
    }
  }

  fun saveLocalIdentity(displayName: String, email: String) {
    viewModelScope.launch(coroutineHandler) {
      repository.saveLocalMemberIdentity(displayName, email)
      _statusBanner.value = "Saved local member profile without requiring cloud authentication."
    }
  }

  fun requestEmailVerification(email: String) {
    viewModelScope.launch(coroutineHandler) {
      when (val res = repository.requestEmailVerification(email)) {
        is BackendCallResult.Success -> _statusBanner.value = "Verification email queued."
        is BackendCallResult.Unconfigured -> _statusBanner.value = res.reason
        else -> _statusBanner.value = "Unable to request verification while offline or unconfigured."
      }
    }
  }

  fun requestPasswordReset(email: String) {
    viewModelScope.launch(coroutineHandler) {
      when (val res = repository.requestPasswordReset(email)) {
        is BackendCallResult.Success -> _statusBanner.value = "Password reset link dispatched if account exists."
        is BackendCallResult.Unconfigured -> _statusBanner.value = res.reason
        else -> _statusBanner.value = "Password reset unavailable while offline or unconfigured."
      }
    }
  }

  fun revokeSession(sessionId: String) {
    viewModelScope.launch(coroutineHandler) {
      val (_, msg) = repository.revokeSession(sessionId)
      _statusBanner.value = msg
    }
  }

  fun continueWithGoogle(activityContext: Context) {
    val authCtrl = googleAuthController ?: run {
      _statusBanner.value = "Google Sign-In is unavailable in this environment."
      return
    }
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      when (val outcome = authCtrl.signInWithGoogle(activityContext)) {
        is GoogleSignInOutcome.Success -> {
          val prefs = repository.preferencesFlow.first()
          val allergies = prefs.allergies.map { it.name }
          val dietTags = prefs.strictDietaryTags.map { it.name }
          val fsRes = firestoreKitchenRepository?.upsertUserProfile(outcome.user, allergies, dietTags)

          val workerRes = repository.signInWithGoogleIdToken(outcome.googleIdToken)
          val emailLabel = outcome.user.email ?: outcome.user.displayName ?: "Google account"
          if (workerRes !is BackendCallResult.Success) {
            repository.saveLocalMemberIdentity(
              displayName = outcome.user.displayName ?: emailLabel.substringBefore("@"),
              optionalEmail = outcome.user.email,
            )
          }
          syncKitchenItemsInternal()
          _statusBanner.value = when {
            workerRes is BackendCallResult.Success && fsRes?.isSuccess == true ->
              "Signed in as $emailLabel • Firebase Firestore & Cloud Sync active."
            fsRes?.isSuccess == true ->
              "Google Sign-In active ($emailLabel) • Cloud Firestore synced."
            else ->
              "Google signed in as $emailLabel."
          }
        }
        GoogleSignInOutcome.Cancelled -> Unit
        is GoogleSignInOutcome.NoAccountAvailable -> _statusBanner.value = outcome.message
        is GoogleSignInOutcome.Error -> _statusBanner.value = outcome.message
      }
      _isBusy.value = false
    }
  }

  fun syncKitchenToFirestore() {
    if (googleAuthController?.currentUser == null || firestoreKitchenRepository == null) {
      _statusBanner.value = "Sign in with Google first to sync kitchen records to Firestore."
      return
    }
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val (recipesOk, pantryOk) = syncKitchenItemsInternal()
      _statusBanner.value = "Synced $recipesOk saved/AI recipe(s) and $pantryOk pantry item(s) to Cloud Firestore."
      _isBusy.value = false
    }
  }

  private suspend fun syncKitchenItemsInternal(): Pair<Int, Int> {
    val fsRepo = firestoreKitchenRepository ?: return 0 to 0
    val user = googleAuthController?.currentUser ?: return 0 to 0
    val prefs = repository.preferencesFlow.first()
    fsRepo.upsertUserProfile(
      user = user,
      allergies = prefs.allergies.map { it.name },
      strictDietaryTags = prefs.strictDietaryTags.map { it.name },
    )
    var recipesSynced = 0
    var pantrySynced = 0
    val savedIds = recipeRepository?.savedRecipeIds?.first().orEmpty()
    val allRecipes = recipeRepository?.getAllRecipes().orEmpty()
    val recipesToSync = allRecipes.filter { it.id in savedIds || it.isAiGenerated }.take(25)
    recipesToSync.forEach { rec ->
      if (fsRepo.syncRecipe(rec).isSuccess) recipesSynced++
    }
    val pantryItems = inventoryRepository?.items?.first().orEmpty().take(40)
    pantryItems.forEach { item ->
      if (fsRepo.syncPantryItem(item).isSuccess) pantrySynced++
    }
    return recipesSynced to pantrySynced
  }

  fun signOutToGuest() {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val guestMsg = if (googleAuthController != null) {
        var msg = ""
        googleAuthController.signOut {
          msg = repository.signOutToGuestMode()
        }
        msg.ifBlank { "Signed out safely. All local kitchen data remains accessible in Guest Mode." }
      } else {
        repository.signOutToGuestMode()
      }
      _statusBanner.value = guestMsg
      _isBusy.value = false
    }
  }

  fun loadMigrationPreview() {
    viewModelScope.launch(coroutineHandler) {
      val prefs = repository.preferencesFlow.first()
      _migrationPreview.value = repository.previewGuestMigration(prefs.localUserId, prefs.accountEmail)
    }
  }

  fun executeOrResumeMigration(resumeId: String? = null) {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val prefs = repository.preferencesFlow.first()
      val result = repository.executeOrResumeGuestMigration(
        targetUserId = prefs.localUserId,
        targetEmail = prefs.accountEmail,
        resumeMigrationId = resumeId,
      )
      _statusBanner.value = if (result.errorMessage != null) {
        result.errorMessage
      } else {
        "Guest-to-Account migration verified (${result.processedCount} migrated, ${result.skippedDuplicates} duplicates skipped)."
      }
      refreshIntegrityAndStatus()
      _isBusy.value = false
    }
  }

  fun createBackupToSaf(uri: Uri?, passphrase: String?, fileName: String) {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val doc = repository.createLocalBackup(passphrase = passphrase, safUri = uri, fileName = fileName)
      _statusBanner.value = "Backup created (${doc.backupId}) • SHA-256 verified (${doc.checksumSha256.take(10)}…)."
      refreshIntegrityAndStatus()
      _isBusy.value = false
    }
  }

  fun loadBackupFromSaf(uri: Uri, passphrase: String? = null) {
    viewModelScope.launch(coroutineHandler) {
      val raw = repository.readSafUriText(uri)
      if (raw == null) {
        _statusBanner.value = "Could not read selected backup file."
        return@launch
      }
      _pendingRestoreText.value = raw
      _restorePreview.value = repository.inspectBackupForRestore(raw, passphrase)
      _restoreResult.value = null
    }
  }

  fun decryptLoadedBackup(passphrase: String) {
    viewModelScope.launch(coroutineHandler) {
      val raw = _pendingRestoreText.value ?: return@launch
      _restorePreview.value = repository.inspectBackupForRestore(raw, passphrase)
    }
  }

  fun executeRestore(
    passphrase: String?,
    categories: Set<BackupCategory>,
    preserveNewerLocal: Boolean,
  ) {
    viewModelScope.launch(coroutineHandler) {
      val raw = _pendingRestoreText.value ?: return@launch
      _isBusy.value = true
      val result = repository.restoreBackup(raw, passphrase, categories, preserveNewerLocal)
      _restoreResult.value = result
      _statusBanner.value = result.message
      refreshIntegrityAndStatus()
      _isBusy.value = false
    }
  }

  fun generateAndWriteExport(
    categories: Set<DataExportCategory>,
    format: DataExportFormat,
    safUri: Uri? = null,
    shareAfter: Boolean = false,
  ) {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val pkg = repository.buildExportPackage(
        categories = categories,
        format = format,
        activeHousehold = uiState.value.activeHousehold,
        currentMember = _currentMemberFlow.value,
      )
      _lastExport.value = pkg
      val wrote = if (safUri != null) repository.writeExportToSafUri(safUri, pkg) else false
      val shared = if (shareAfter) repository.launchExportShareSheet(pkg) else false
      _statusBanner.value = when {
        wrote -> "Export saved (${pkg.fileName})."
        shared -> "Share sheet opened for ${pkg.fileName}."
        else -> "Prepared ${pkg.fileName} (${pkg.categoriesIncluded.size} categories)."
      }
      _isBusy.value = false
    }
  }

  fun inspectImportUri(uri: Uri, format: DataExportFormat) {
    viewModelScope.launch(coroutineHandler) {
      val text = repository.readSafUriText(uri)
      if (text == null) {
        _statusBanner.value = "Unable to read selected import file."
        return@launch
      }
      _pendingImportText.value = text
      _pendingImportFormat.value = format
      _importPreview.value = repository.validateImport(text, format)
      _importResult.value = null
    }
  }

  fun applyValidatedImport(replaceSameId: Boolean) {
    viewModelScope.launch(coroutineHandler) {
      val text = _pendingImportText.value ?: return@launch
      _isBusy.value = true
      val res = repository.applyImport(text, _pendingImportFormat.value, replaceExistingSameId = replaceSameId)
      _importResult.value = res
      _statusBanner.value = res.message
      refreshIntegrityAndStatus()
      _isBusy.value = false
    }
  }

  fun prepareAccountDeletionPlan() {
    viewModelScope.launch(coroutineHandler) {
      _deletionPlan.value = repository.buildAccountDeletionPlan()
      _deletionOutcome.value = null
    }
  }

  fun confirmAccountDeletion(reauthToken: String, clearAllLocal: Boolean) {
    viewModelScope.launch(coroutineHandler) {
      _isBusy.value = true
      val outcome = repository.executeAccountDeletion(reauthToken, clearAllLocal)
      _deletionOutcome.value = outcome
      _statusBanner.value = outcome.message
      refreshIntegrityAndStatus()
      _isBusy.value = false
    }
  }

  class Factory(
    private val repository: DataManagementRepository,
    private val householdRepository: HouseholdRepository,
    private val googleAuthController: GoogleAuthController? = null,
    private val firestoreKitchenRepository: FirestoreKitchenRepository? = null,
    private val recipeRepository: RecipeRepository? = null,
    private val inventoryRepository: InventoryRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      DataManagementViewModel(
        repository = repository,
        householdRepository = householdRepository,
        googleAuthController = googleAuthController,
        firestoreKitchenRepository = firestoreKitchenRepository,
        recipeRepository = recipeRepository,
        inventoryRepository = inventoryRepository,
      ) as T
  }
}
