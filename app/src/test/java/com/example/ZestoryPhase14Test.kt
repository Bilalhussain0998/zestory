package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.backend.AuthBackendProvider
import com.example.core.backend.AuthBackendResponseDto
import com.example.core.backend.BackendCallResult
import com.example.core.backend.CloudSyncBackendProvider
import com.example.core.backend.SyncPullDeltaResponseDto
import com.example.core.backend.SyncPushBatchRequestDto
import com.example.core.backend.SyncPushBatchResponseDto
import com.example.core.backend.UnconfiguredAuthBackendProvider
import com.example.core.backend.UnconfiguredCloudBackupBackendProvider
import com.example.core.backend.UnconfiguredCloudSyncBackendProvider
import com.example.core.backup.BackupAndRestoreManager
import com.example.core.backup.DataExportImportManager
import com.example.core.data.DataManagementRepository
import com.example.core.data.DatabaseIntegrityManager
import com.example.core.data.GuestToAccountMigrationManager
import com.example.core.data.HouseholdRepository
import com.example.core.database.HouseholdEntity
import com.example.core.database.HouseholdMemberEntity
import com.example.core.database.InventoryBatchEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.ShoppingListEntity
import com.example.core.database.ZestoryDatabase
import com.example.core.household.LocalOfflineCollaborationBackend
import com.example.core.model.AccountSessionInfo
import com.example.core.model.AllergyOption
import com.example.core.model.AuthMethod
import com.example.core.model.BackupCategory
import com.example.core.model.CloudSyncStatus
import com.example.core.model.DataConflictItem
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.DataExportCategory
import com.example.core.model.DataExportFormat
import com.example.core.model.DataMode
import com.example.core.model.GuestAccountMigrationStep
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.IngredientCategory
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.ShoppingListItem
import com.example.core.model.SyncChangeOperationType
import com.example.core.model.SyncDomain
import com.example.core.model.UserPreferences
import com.example.core.security.InMemoryCredentialVault
import com.example.core.sync.CloudSyncCoordinator
import com.example.core.sync.SyncConflictEngine
import com.example.core.sync.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ZestoryPhase14Test {

  private lateinit var context: Context
  private lateinit var database: ZestoryDatabase
  private lateinit var prefsStore: PreferencesStore
  private lateinit var householdRepo: HouseholdRepository
  private lateinit var vault: InMemoryCredentialVault

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    prefsStore = PreferencesStore(context)
    vault = InMemoryCredentialVault()
    householdRepo = HouseholdRepository(
      householdDao = database.householdDao(),
      inventoryV2Dao = database.inventoryV2Dao(),
      shoppingDao = database.shoppingDao(),
      planningDao = database.planningDao(),
      savedRecipeDao = database.savedRecipeDao(),
      backend = LocalOfflineCollaborationBackend(),
    )
  }

  @After
  fun tearDown() {
    database.close()
  }

  private fun createRepository(
    authBackend: AuthBackendProvider = UnconfiguredAuthBackendProvider(),
    syncBackend: CloudSyncBackendProvider = UnconfiguredCloudSyncBackendProvider(),
  ): DataManagementRepository {
    val syncCoord = CloudSyncCoordinator(
      context = null,
      dataManagementDao = database.dataManagementDao(),
      householdDao = database.householdDao(),
      preferencesStore = prefsStore,
      syncBackend = syncBackend,
      credentialVault = vault,
    )
    return DataManagementRepository(
      database = database,
      preferencesStore = prefsStore,
      householdRepository = householdRepo,
      syncCoordinator = syncCoord,
      integrityManager = DatabaseIntegrityManager(database),
      migrationManager = GuestToAccountMigrationManager(database, prefsStore, syncCoord),
      backupManager = BackupAndRestoreManager(context, database, prefsStore),
      exportImportManager = DataExportImportManager(context, database, prefsStore),
      credentialVault = vault,
      authBackend = authBackend,
      cloudSyncBackend = syncBackend,
      cloudBackupBackend = UnconfiguredCloudBackupBackendProvider(),
    )
  }

  @Test
  fun roomMigration11To12CreatesAllPhase14TablesNonDestructively() {
    val callback = object : SupportSQLiteOpenHelper.Callback(11) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS legacy_probe (id TEXT NOT NULL PRIMARY KEY, val TEXT NOT NULL)")
        db.execSQL("INSERT INTO legacy_probe (id, val) VALUES ('k1', 'preserved')")
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    val helper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(null)
        .callback(callback)
        .build(),
    )
    val db = helper.writableDatabase
    ZestoryDatabase.MIGRATION_11_12.migrate(db)

    val expectedTables = listOf(
      "sync_change_log",
      "deletion_tombstones",
      "sync_checkpoints",
      "data_conflict_records",
      "account_sessions",
      "backup_metadata",
      "migration_run_logs",
    )
    expectedTables.forEach { table ->
      val cur = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table))
      cur.use { assertTrue("Table $table missing after migration", it.moveToFirst()) }
    }
    // Verify pre-existing table rows untouched
    db.query("SELECT val FROM legacy_probe WHERE id='k1'").use { cur ->
      assertTrue(cur.moveToFirst())
      assertEquals("preserved", cur.getString(0))
    }
    helper.close()
  }

  @Test
  fun guestModeWorksOfflineAndReportsHonestUnconfiguredStatus() = runBlocking {
    val repo = createRepository()
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_1", "roma_tomato", "Roma Tomato"))

    val prefs = prefsStore.preferencesFlow.first()
    assertEquals(DataMode.LOCAL_ONLY, repo.deriveDataMode(prefs))

    // Switch out of Local-Only lock while still Guest & unconfigured backend
    repo.setLocalOnlyStorageMode(false)
    val guestPrefs = prefsStore.preferencesFlow.first()
    assertEquals(DataMode.GUEST, repo.deriveDataMode(guestPrefs))

    val syncRes = repo.triggerSyncNow()
    assertEquals(CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE, syncRes.overallStatus)
    assertEquals(0, syncRes.pushedCount)
    assertTrue(syncRes.message.contains("not configured", ignoreCase = true))

    val signupRes = repo.signUpWithEmail("chef@zestory.test", "StrongPass123", "Chef")
    assertTrue(signupRes is BackendCallResult.Unconfigured)
  }

  @Test
  fun databaseIntegrityDetectsAndRepairsOrphanBatches() = runBlocking {
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_valid", "basil", "Fresh Basil"))
    database.inventoryV2Dao().upsertBatch(sampleBatch("b_valid", "inv_valid"))
    database.inventoryV2Dao().upsertBatch(sampleBatch("b_orphan", "missing_parent_id"))

    val integrityMgr = DatabaseIntegrityManager(database)
    val reportBefore = integrityMgr.runIntegrityInspection()
    assertFalse(reportBefore.integrityPassed)
    assertEquals(1, reportBefore.orphanBatchCount)

    val fixed = integrityMgr.repairOrphanReferencesSafely()
    assertEquals(1, fixed)

    val reportAfter = integrityMgr.runIntegrityInspection()
    assertTrue(reportAfter.integrityPassed)
    assertEquals(0, reportAfter.orphanBatchCount)
    assertEquals(1, database.inventoryV2Dao().getEntriesOnce().size)
  }

  @Test
  fun guestToAccountMigrationPreviewsDetectsDuplicatesResumesOnFailureAndVerifies() = runBlocking {
    val syncCoord = CloudSyncCoordinator(
      null,
      database.dataManagementDao(),
      database.householdDao(),
      prefsStore,
      UnconfiguredCloudSyncBackendProvider(),
      vault,
    )
    val mgr = GuestToAccountMigrationManager(database, prefsStore, syncCoord)

    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_a", "garlic", "Garlic"))
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_b", "red_onion", "Red Onion"))
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_c", "ginger", "Fresh Ginger"))
    database.shoppingDao().insertList(ShoppingListEntity(id = "shop_1", name = "Weekly", templateType = "WEEKLY"))

    // Test duplicate detection: matching ID flags overwrite, matching canonical key without ID keeps separate copy
    val preview = mgr.buildPreview(
      targetUserId = "user_cloud_42",
      targetEmail = "cook@example.com",
      knownRemoteEntityIds = setOf("inv_a"),
      knownRemoteInventoryCanonicalKeys = setOf("red_onion"),
    )
    assertEquals(3, preview.eligibleInventoryCount)
    assertEquals(2, preview.duplicateMatches.size)
    assertFalse(preview.duplicateMatches.first { it.localRecordId == "inv_a" }.preserveSeparateCopy)
    assertTrue(preview.duplicateMatches.first { it.localRecordId == "inv_b" }.preserveSeparateCopy)

    // Simulate interruption mid-batch -> retains FAILED state & checkpoint cursor
    val interrupted = mgr.runBatchedMigration(
      targetUserId = "user_cloud_42",
      targetEmail = "cook@example.com",
      knownRemoteEntityIds = setOf("inv_a"),
      batchSize = 2,
      failAfterCursorForTest = 2,
    )
    assertEquals(GuestAccountMigrationStep.FAILED, interrupted.step)
    assertNotNull(interrupted.errorMessage)
    assertEquals(2, interrupted.lastBatchCursor)

    // Resume from interrupted checkpoint cleanly without duplicating already-processed batches
    val resumed = mgr.runBatchedMigration(
      targetUserId = "user_cloud_42",
      targetEmail = "cook@example.com",
      resumeMigrationId = interrupted.migrationId,
      knownRemoteEntityIds = setOf("inv_a"),
      batchSize = 2,
    )
    assertEquals(GuestAccountMigrationStep.VERIFIED, resumed.step)
    assertNotNull(resumed.verifiedAtMillis)
    assertEquals(resumed.totalEligible, resumed.processedCount + resumed.skippedDuplicates)
    assertEquals("user_cloud_42", prefsStore.preferencesFlow.first().localUserId)
    assertTrue(prefsStore.preferencesFlow.first().isRegisteredAccount)
  }

  @Test
  fun syncOutboxTombstonesBackoffAndIdempotentPushWorkWithConfiguredFakeBackend() = runBlocking {
    val seenIdempotencyKeys = mutableListOf<String>()
    val fakeSyncBackend = object : CloudSyncBackendProvider {
      override val isConfigured: Boolean = true
      override val providerName: String = "Test Backend"

      override suspend fun pushBatch(accessToken: String, request: SyncPushBatchRequestDto): BackendCallResult<SyncPushBatchResponseDto> {
        seenIdempotencyKeys.add(request.idempotencyKey)
        return BackendCallResult.Success(
          SyncPushBatchResponseDto(
            acceptedOperationIds = request.changes.map { it.operationId },
            acceptedTombstoneIds = request.tombstones.map { it.tombstoneId },
            serverTimestampMillis = 999_000L,
            conflicts = emptyList(),
            nextCursorToken = "cursor_2",
          ),
        )
      }

      override suspend fun pullDelta(
        accessToken: String,
        domain: SyncDomain,
        workspaceId: String?,
        cursorToken: String?,
        pageSize: Int,
      ): BackendCallResult<SyncPullDeltaResponseDto> = BackendCallResult.Success(
        SyncPullDeltaResponseDto(domain, "cursor_2", false, emptyList(), emptyList(), emptyList(), 999_000L),
      )

      override suspend fun submitConflictResolution(
        accessToken: String,
        conflictId: String,
        policy: DataConflictResolutionPolicy,
      ): BackendCallResult<Boolean> = BackendCallResult.Success(true)
    }

    val fakeAuthBackend = object : AuthBackendProvider {
      override val isConfigured: Boolean = true
      override val providerName: String = "Test Auth"
      override suspend fun signUpWithEmail(email: String, passwordPlaintext: String, displayName: String, deviceId: String, deviceName: String) =
        BackendCallResult.Success(
          AuthBackendResponseDto(
            userId = "u_99",
            email = email,
            displayName = displayName,
            authMethod = AuthMethod.EMAIL_PASSWORD,
            emailVerified = true,
            sessionInfo = AccountSessionInfo("sess_1", "u_99", deviceId, deviceName, AuthMethod.EMAIL_PASSWORD, email, true, true, 100L, 100L),
            accessToken = "tok_secret_123",
            refreshToken = "ref_secret_456",
          ),
        )
      override suspend fun signInWithEmail(email: String, passwordPlaintext: String, deviceId: String, deviceName: String) =
        signUpWithEmail(email, passwordPlaintext, "Chef", deviceId, deviceName)
      override suspend fun signInWithGoogleIdToken(googleIdToken: String, deviceId: String, deviceName: String) =
        signUpWithEmail("g@test.com", "pw", "Chef", deviceId, deviceName)
      override suspend fun requestEmailVerification(email: String) = BackendCallResult.Success(true)
      override suspend fun requestPasswordReset(email: String) = BackendCallResult.Success(true)
      override suspend fun refreshSession(refreshToken: String, deviceId: String) =
        signUpWithEmail("a@b.com", "pw", "Chef", deviceId, "Dev")
      override suspend fun listActiveSessions(accessToken: String) = BackendCallResult.Success(emptyList<AccountSessionInfo>())
      override suspend fun revokeSession(accessToken: String, sessionId: String) = BackendCallResult.Success(true)
      override suspend fun signOut(accessToken: String, sessionId: String) = BackendCallResult.Success(true)
      override suspend fun deleteAccount(accessToken: String, reauthVerificationToken: String) =
        BackendCallResult.ValidationError("UNUSED", "Unused")
    }

    val repo = createRepository(authBackend = fakeAuthBackend, syncBackend = fakeSyncBackend)
    assertTrue(repo.signUpWithEmail("chef@zestory.app", "SecretPass1", "Chef") is BackendCallResult.Success)
    // Tokens must live strictly in vault, never leaked
    assertEquals("tok_secret_123", vault.readSessionTokens("sess_1")?.accessToken)

    repo.setCloudSyncEnabled(true)
    repo.recordLocalChange(SyncDomain.INVENTORY, "inv_x", SyncChangeOperationType.DELETE, 2L, "Deleted Olive Oil")
    assertEquals(1, database.dataManagementDao().getTombstonesOnce().size)

    val syncSummary = repo.triggerSyncNow()
    assertEquals(CloudSyncStatus.UP_TO_DATE, syncSummary.overallStatus)
    assertEquals(1, syncSummary.pushedCount)
    assertEquals(1, seenIdempotencyKeys.size)
    assertEquals(0, database.dataManagementDao().countPendingSync())

    // Exponential backoff progression caps safely at 1 hour
    assertTrue(CloudSyncCoordinator.computeBackoffDelayMillis(1) < CloudSyncCoordinator.computeBackoffDelayMillis(3))
    assertEquals(3_600_000L, CloudSyncCoordinator.computeBackoffDelayMillis(12))
  }

  @Test
  fun conflictResolutionPreservesSafetyAndEnforcesHouseholdRbac() = runBlocking {
    val localPrefs = UserPreferences(allergies = setOf(AllergyOption.PEANUTS), lastModifiedEpochMs = 100L)
    val remotePrefs = UserPreferences(allergies = setOf(AllergyOption.SHELLFISH), lastModifiedEpochMs = 200L)
    val resolvedPrefs = SyncConflictEngine.resolvePreferenceConflictSafely(
      localPrefs,
      remotePrefs,
      DataConflictResolutionPolicy.MERGE_SAFE_FIELDS,
    )
    assertTrue(AllergyOption.PEANUTS in resolvedPrefs.allergies)
    assertTrue(AllergyOption.SHELLFISH in resolvedPrefs.allergies)

    // Shopping deduplication keeps combined checked progress without creating duplicates
    val deduped = SyncConflictEngine.deduplicateShoppingItems(
      listOf(
        ShoppingListItem("i1", "l1", "Milk", "milk", "1", IngredientCategory.DAIRY, isChecked = false, unit = "L", updatedAtMillis = 100L),
        ShoppingListItem("i2", "l1", "Milk", "milk", "1", IngredientCategory.DAIRY, isChecked = true, unit = "L", updatedAtMillis = 200L),
      ),
    )
    assertEquals(1, deduped.size)
    assertTrue(deduped.first().isChecked)

    // RBAC guard blocks Limited Member from resolving household conflict
    val hh = Household(id = "hh1", name = "Family", ownerMemberId = "m_owner")
    val limitedMember = HouseholdMember("m_lim", "hh1", "u2", "Guest", role = HouseholdRole.LIMITED_MEMBER, membershipStatus = HouseholdMembershipStatus.ACTIVE)
    val adminMember = HouseholdMember("m_admin", "hh1", "u1", "Admin", role = HouseholdRole.ADMINISTRATOR, membershipStatus = HouseholdMembershipStatus.ACTIVE)

    val repo = createRepository()
    val conflict = DataConflictItem("c1", SyncDomain.SHOPPING, "l1", "Weekly List", 1L, 2L, 100L, 200L, "Remote", "1 item", "2 items", workspaceId = "hh1")
    database.dataManagementDao().upsertConflict(conflict.toEntity())

    val (denied, _) = repo.resolveConflict("c1", DataConflictResolutionPolicy.KEEP_LOCAL, hh, limitedMember)
    assertFalse(denied)

    val (allowed, _) = repo.resolveConflict("c1", DataConflictResolutionPolicy.MERGE_SAFE_FIELDS, hh, adminMember)
    assertTrue(allowed)
  }

  @Test
  fun backupEncryptionIntegrityVerificationAndSelectiveRestorePreserveNewerLocalData() = runBlocking {
    val manager = BackupAndRestoreManager(context, database, prefsStore)
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_old", "olive_oil", "Olive Oil", updatedAt = 5_000L))
    database.shoppingDao().insertList(ShoppingListEntity(id = "shop_bak", name = "Pantry Restock", templateType = "CUSTOM"))

    val encryptedDoc = manager.createBackupSnapshot(passphrase = "ZestoryStrongKey!99")
    assertTrue(encryptedDoc.isEncrypted)

    // Wrong passphrase must fail inspection safely
    val badPassPreview = manager.inspectBackupForRestore(encryptedDoc.rawFileText, passphrase = "WrongPassword")
    assertFalse(badPassPreview.isIntegrityChecksumValid)

    // Tampered file must reject checksum verification
    val plainDoc = manager.createBackupSnapshot(passphrase = null)
    val tampered = plainDoc.rawFileText.replace("Olive Oil", "Corrupted Oil")
    val tamperedPreview = manager.inspectBackupForRestore(tampered)
    assertFalse(tamperedPreview.isIntegrityChecksumValid)

    // Correct passphrase verifies cleanly & detects newer local edit
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_old", "olive_oil", "Extra Virgin Olive Oil (Newer)", updatedAt = 99_000L))
    database.shoppingDao().deleteList("shop_bak")

    val validPreview = manager.inspectBackupForRestore(encryptedDoc.rawFileText, passphrase = "ZestoryStrongKey!99")
    assertTrue(validPreview.isIntegrityChecksumValid)
    assertEquals(1, validPreview.newerLocalRecordCount)

    // Selective restore (Inventory + Shopping) preserves newer local Olive Oil while restoring missing Shopping list
    val restoreRes = manager.restoreFromBackup(
      rawText = encryptedDoc.rawFileText,
      passphrase = "ZestoryStrongKey!99",
      selectedCategories = setOf(BackupCategory.INVENTORY, BackupCategory.SHOPPING),
      preserveNewerLocalRecords = true,
    )
    assertTrue(restoreRes.succeeded)
    assertEquals(1, restoreRes.preservedNewerLocalCount)
    assertEquals("Extra Virgin Olive Oil (Newer)", database.inventoryV2Dao().getEntryById("inv_old")?.displayName)
    assertNotNull(database.shoppingDao().getListById("shop_bak"))
  }

  @Test
  fun dataExportStripsSecretsRespectsPermissionsAndRejectsCorruptImports() = runBlocking {
    val exportMgr = DataExportImportManager(context, database, prefsStore)
    vault.storeSessionTokens(com.example.core.security.StoredSessionSecrets("s1", "SUPER_SECRET_ACCESS_TOKEN", "SUPER_SECRET_REFRESH"))
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_exp_1", "spinach", "Baby Spinach"))

    val hh = Household(id = "hh_perm", name = "Shared Kitchen", ownerMemberId = "owner_1")
    val limited = HouseholdMember("m_1", "hh_perm", "u_1", "Viewer", role = HouseholdRole.LIMITED_MEMBER, membershipStatus = HouseholdMembershipStatus.ACTIVE)

    val restrictedPkg = exportMgr.buildExportPackage(
      categories = setOf(DataExportCategory.INVENTORY, DataExportCategory.PREFERENCES),
      format = DataExportFormat.JSON,
      activeHousehold = hh,
      currentMember = limited,
    )
    assertTrue(restrictedPkg.permissionWarnings.isNotEmpty())
    assertFalse(DataExportCategory.INVENTORY in restrictedPkg.categoriesIncluded)
    assertFalse(restrictedPkg.textContent.orEmpty().contains("SUPER_SECRET_ACCESS_TOKEN"))

    val personalPkg = exportMgr.buildExportPackage(
      categories = setOf(DataExportCategory.INVENTORY, DataExportCategory.PREFERENCES),
      format = DataExportFormat.JSON,
      activeHousehold = null,
      currentMember = null,
    )
    assertTrue(personalPkg.textContent.orEmpty().contains("Baby Spinach"))
    assertFalse(personalPkg.textContent.orEmpty().contains("SUPER_SECRET_ACCESS_TOKEN"))

    // Reject corrupted JSON cleanly
    val corruptCheck = exportMgr.validateImportContent("{broken json,,,", DataExportFormat.JSON)
    assertFalse(corruptCheck.isValid)
    assertNotNull(corruptCheck.blockingError)

    // Deduplicate existing inventory on merge import
    val personalJson = personalPkg.textContent.orEmpty()
    val mergePreview = exportMgr.validateImportContent(personalJson, DataExportFormat.JSON)
    assertTrue(mergePreview.isValid)
    assertEquals(1, mergePreview.duplicateIdsDetected)

    val applyRes = exportMgr.applyValidatedImport(personalJson, DataExportFormat.JSON, replaceExistingSameId = false)
    assertTrue(applyRes.succeeded)
    assertEquals(1, applyRes.skippedDuplicateCount)
  }

  @Test
  fun accountDeletionBlocksOwnedHouseholdWithMembersAndClearsSafelyAfterTransfer() = runBlocking {
    val repo = createRepository()
    database.inventoryV2Dao().upsertEntry(sampleInventoryEntry("inv_del", "rice", "Jasmine Rice"))

    database.householdDao().upsertHousehold(
      HouseholdEntity("hh_own", "Studio Loft", "", "🏡", null, "m_me", 2, false, true, false, false, "LOCAL_ONLY", 1L, 100L, 100L),
    )
    database.householdDao().upsertMember(
      HouseholdMemberEntity("m_me", "hh_own", "user_local_default", "Alex", null, "#174D35", HouseholdRole.OWNER.name, "", "", true, true, HouseholdMembershipStatus.ACTIVE.name, false, "", "", 100L, 100L),
    )
    database.householdDao().upsertMember(
      HouseholdMemberEntity("m_other", "hh_own", "u_friend", "Sam", null, "#8BCB45", HouseholdRole.MEMBER.name, "", "", false, false, HouseholdMembershipStatus.ACTIVE.name, false, "", "", 100L, 100L),
    )

    val plan = repo.buildAccountDeletionPlan()
    assertEquals(1, plan.ownedHouseholdsRequiringTransfer.size)

    val blockedOutcome = repo.executeAccountDeletion()
    assertTrue(blockedOutcome.blockedByOwnershipTransfer)
    assertFalse(blockedOutcome.localDataCleared)
    assertEquals(1, database.inventoryV2Dao().getEntriesOnce().size)

    // Transfer ownership to Sam and retry deletion
    database.householdDao().transferHouseholdOwnership("hh_own", "m_me", "m_other", 200L)
    val clearedOutcome = repo.executeAccountDeletion()
    assertFalse(clearedOutcome.blockedByOwnershipTransfer)
    assertTrue(clearedOutcome.localDataCleared)
    assertEquals(0, database.inventoryV2Dao().getEntriesOnce().size)
    assertFalse(prefsStore.preferencesFlow.first().isRegisteredAccount)
  }

  private fun sampleInventoryEntry(
    id: String,
    canonicalKey: String,
    displayName: String,
    updatedAt: Long = 10_000L,
  ) = InventoryEntryEntity(
    id = id,
    canonicalKey = canonicalKey,
    displayName = displayName,
    category = "PRODUCE",
    subCategory = "",
    customCategoryLabel = "",
    tagsJoined = "",
    minimumStockQuantity = null,
    minimumStockUnit = "",
    preferredRestockQuantity = null,
    preferredRestockUnit = "",
    notes = "",
    primaryStorageId = "loc_fridge",
    isArchived = false,
    syncState = ResourceSyncStatus.LOCAL_ONLY.name,
    createdAtMillis = 1_000L,
    updatedAtMillis = updatedAt,
  )

  private fun sampleBatch(id: String, itemId: String) = InventoryBatchEntity(
    id = id,
    inventoryItemId = itemId,
    productIdentityId = null,
    productBrand = null,
    productName = null,
    barcode = null,
    batchLabel = "Batch 1",
    quantity = 1.0,
    unit = "pcs",
    storageLocationId = "loc_fridge",
    purchaseDateMillis = null,
    openingDateMillis = null,
    expiryDateMillis = null,
    bestBeforeDateMillis = null,
    expiryDateSource = "NONE_PROVIDED",
    isOpened = false,
    freshnessStatus = "FRESH",
    aiVisualObservationNote = null,
    storageGuidanceNote = null,
    source = "MANUAL",
    verificationStatus = "VERIFIED",
    imageUrisJoined = "",
    isMarkedForDisposal = false,
    isArchived = false,
    createdAtMillis = 1_000L,
    updatedAtMillis = 1_000L,
  )
}
