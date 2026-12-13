package com.example.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedRecipeDao {
  @Query("SELECT recipeId FROM saved_recipes ORDER BY savedAtMillis DESC")
  fun observeSavedRecipeIds(): Flow<List<String>>

  @Query("SELECT EXISTS(SELECT 1 FROM saved_recipes WHERE recipeId = :recipeId)")
  fun observeIsSaved(recipeId: String): Flow<Boolean>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSaved(entity: SavedRecipeEntity)

  @Query("DELETE FROM saved_recipes WHERE recipeId = :recipeId")
  suspend fun deleteSaved(recipeId: String)

  @Query("SELECT * FROM recipe_collections ORDER BY isDefault DESC, sortOrder ASC, createdAtMillis ASC")
  fun observeCollections(): Flow<List<RecipeCollectionEntity>>

  @Query("SELECT * FROM recipe_collections WHERE id = :collectionId LIMIT 1")
  suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCollection(entity: RecipeCollectionEntity)

  @Query("UPDATE recipe_collections SET name = :newName, updatedAtMillis = :updatedAt WHERE id = :collectionId AND isDefault = 0")
  suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long = System.currentTimeMillis())

  @Query("UPDATE recipe_collections SET description = :description, isSharedWithHousehold = :shared, updatedAtMillis = :updatedAt WHERE id = :collectionId AND isDefault = 0")
  suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long = System.currentTimeMillis())

  @Query("UPDATE recipe_collections SET sortOrder = :sortOrder, updatedAtMillis = :updatedAt WHERE id = :collectionId AND isDefault = 0")
  suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long = System.currentTimeMillis())

  @Query("DELETE FROM recipe_collections WHERE id = :collectionId AND isDefault = 0")
  suspend fun deleteCollection(collectionId: String)

  @Query("SELECT * FROM collection_recipe_cross_ref")
  fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>>

  @Query("SELECT * FROM collection_recipe_cross_ref WHERE collectionId = :collectionId")
  suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef>

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef)

  @Query("DELETE FROM collection_recipe_cross_ref WHERE collectionId = :collectionId AND recipeId = :recipeId")
  suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String)

  @Query("DELETE FROM collection_recipe_cross_ref WHERE collectionId = :collectionId")
  suspend fun clearCollectionRefs(collectionId: String)
}

@Dao
interface RecentlyViewedDao {
  @Query("SELECT recipeId FROM recently_viewed ORDER BY viewedAtMillis DESC LIMIT 12")
  fun observeRecentlyViewedIds(): Flow<List<String>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun recordView(entity: RecentlyViewedEntity)

  @Query("DELETE FROM recently_viewed")
  suspend fun clearHistory()
}

@Dao
interface ShoppingDao {
  @Query("SELECT * FROM shopping_lists ORDER BY isArchived ASC, createdAtMillis ASC")
  fun observeLists(): Flow<List<ShoppingListEntity>>

  @Query("SELECT * FROM shopping_lists WHERE id = :listId LIMIT 1")
  suspend fun getListById(listId: String): ShoppingListEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertList(list: ShoppingListEntity)

  @Query("UPDATE shopping_lists SET name = :name, updatedAtMillis = :updatedAt WHERE id = :listId")
  suspend fun renameList(listId: String, name: String, updatedAt: Long = System.currentTimeMillis())

  @Query("UPDATE shopping_lists SET isArchived = :archived, updatedAtMillis = :updatedAt WHERE id = :listId")
  suspend fun setListArchived(listId: String, archived: Boolean, updatedAt: Long = System.currentTimeMillis())

  @Query("UPDATE shopping_lists SET budgetLimit = :budget, notes = :notes, updatedAtMillis = :updatedAt WHERE id = :listId")
  suspend fun updateListDetails(listId: String, budget: Double?, notes: String, updatedAt: Long = System.currentTimeMillis())

  @Query("DELETE FROM shopping_lists WHERE id = :listId")
  suspend fun deleteList(listId: String)

  @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY isChecked ASC, sortOrder ASC, category ASC, name ASC")
  fun observeItemsForList(listId: String): Flow<List<ShoppingItemEntity>>

  @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY sortOrder ASC, name ASC")
  suspend fun getItemsForListOnce(listId: String): List<ShoppingItemEntity>

  @Query("SELECT * FROM shopping_items")
  fun observeAllItems(): Flow<List<ShoppingItemEntity>>

  @Query("SELECT * FROM shopping_items WHERE listId = :listId AND normalizedKey = :normalizedKey LIMIT 1")
  suspend fun findByKeyInList(listId: String, normalizedKey: String): ShoppingItemEntity?

  @Query("SELECT * FROM shopping_items WHERE listId = :listId AND normalizedKey = :normalizedKey")
  suspend fun findAllByKeyInList(listId: String, normalizedKey: String): List<ShoppingItemEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertItem(item: ShoppingItemEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertItems(items: List<ShoppingItemEntity>)

  @Update
  suspend fun updateItem(item: ShoppingItemEntity)

  @Query("DELETE FROM shopping_items WHERE id = :itemId")
  suspend fun deleteItem(itemId: String)

  @Query("DELETE FROM shopping_items WHERE listId = :listId AND isChecked = 1")
  suspend fun clearCheckedInList(listId: String)

  @Query("DELETE FROM shopping_items WHERE listId = :listId")
  suspend fun deleteItemsInList(listId: String)

  @Transaction
  suspend fun deleteListWithItems(listId: String) {
    deleteItemsInList(listId)
    deleteList(listId)
  }

  @Transaction
  suspend fun duplicateListWithItems(newList: ShoppingListEntity, copiedItems: List<ShoppingItemEntity>) {
    insertList(newList)
    if (copiedItems.isNotEmpty()) {
      upsertItems(copiedItems)
    }
  }
}

@Dao
interface InventoryDao {
  @Query("SELECT * FROM inventory_items ORDER BY addedAtMillis DESC")
  fun observeInventory(): Flow<List<InventoryItemEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertInventoryItem(item: InventoryItemEntity)

  @Query("DELETE FROM inventory_items WHERE id = :id")
  suspend fun deleteInventoryItem(id: String)
}

@Dao
interface ScannerSessionDao {
  @Query("SELECT * FROM scanner_session_items ORDER BY updatedAtMillis ASC")
  suspend fun getAllSessionItems(): List<ScannerSessionItemEntity>

  @Query("SELECT normalizedKey FROM scanner_suppressed_keys")
  suspend fun getAllSuppressedKeys(): List<String>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSessionItem(item: ScannerSessionItemEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSuppressedKey(key: ScannerSuppressedKeyEntity)

  @Query("DELETE FROM scanner_suppressed_keys WHERE normalizedKey = :normalizedKey")
  suspend fun deleteSuppressedKey(normalizedKey: String)

  @Query("DELETE FROM scanner_session_items WHERE id = :id")
  suspend fun deleteSessionItem(id: String)

  @Query("DELETE FROM scanner_session_items")
  suspend fun clearSessionItems()

  @Query("DELETE FROM scanner_suppressed_keys")
  suspend fun clearSuppressedKeys()
}

@Dao
interface InventoryV2Dao {
  @Query("SELECT * FROM storage_locations ORDER BY isDefault DESC, createdAtMillis ASC")
  fun observeStorageLocations(): Flow<List<StorageLocationEntity>>

  @Query("SELECT * FROM storage_locations ORDER BY isDefault DESC, createdAtMillis ASC")
  suspend fun getStorageLocationsOnce(): List<StorageLocationEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertStorageLocation(location: StorageLocationEntity)

  @Query("DELETE FROM storage_locations WHERE id = :id AND isDefault = 0")
  suspend fun deleteCustomStorageLocation(id: String)

  @Query("SELECT * FROM product_identities")
  fun observeProducts(): Flow<List<ProductIdentityEntity>>

  @Query("SELECT * FROM product_identities WHERE barcode = :barcode LIMIT 1")
  suspend fun findProductByBarcode(barcode: String): ProductIdentityEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertProduct(product: ProductIdentityEntity)

  @Query("SELECT * FROM inventory_entries ORDER BY updatedAtMillis DESC")
  fun observeEntries(): Flow<List<InventoryEntryEntity>>

  @Query("SELECT * FROM inventory_entries ORDER BY updatedAtMillis DESC")
  suspend fun getEntriesOnce(): List<InventoryEntryEntity>

  @Query("SELECT * FROM inventory_entries WHERE canonicalKey = :canonicalKey AND isArchived = 0 LIMIT 1")
  suspend fun findActiveEntryByCanonicalKey(canonicalKey: String): InventoryEntryEntity?

  @Query("SELECT * FROM inventory_entries WHERE id = :id LIMIT 1")
  suspend fun getEntryById(id: String): InventoryEntryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertEntry(entry: InventoryEntryEntity)

  @Query("DELETE FROM inventory_entries WHERE id = :id")
  suspend fun deleteEntry(id: String)

  @Query("SELECT * FROM inventory_batches ORDER BY COALESCE(expiryDateMillis, 9223372036854775807) ASC, createdAtMillis DESC")
  fun observeBatches(): Flow<List<InventoryBatchEntity>>

  @Query("SELECT * FROM inventory_batches WHERE inventoryItemId = :itemId ORDER BY COALESCE(expiryDateMillis, 9223372036854775807) ASC")
  suspend fun getBatchesForItem(itemId: String): List<InventoryBatchEntity>

  @Query("SELECT * FROM inventory_batches WHERE id = :batchId LIMIT 1")
  suspend fun getBatchById(batchId: String): InventoryBatchEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBatch(batch: InventoryBatchEntity)

  @Query("DELETE FROM inventory_batches WHERE id = :batchId")
  suspend fun deleteBatch(batchId: String)

  @Query("DELETE FROM inventory_batches WHERE inventoryItemId = :itemId")
  suspend fun deleteBatchesForItem(itemId: String)

  @Query("SELECT * FROM inventory_events ORDER BY createdAtMillis DESC")
  fun observeEvents(): Flow<List<InventoryEventEntity>>

  @Query("SELECT * FROM inventory_events WHERE id = :eventId LIMIT 1")
  suspend fun getEventById(eventId: String): InventoryEventEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertEvent(event: InventoryEventEntity)

  @Query("SELECT * FROM purchase_records ORDER BY purchaseDateMillis DESC")
  fun observePurchaseRecords(): Flow<List<PurchaseRecordEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPurchaseRecord(record: PurchaseRecordEntity)

  @Query("SELECT * FROM inventory_alerts ORDER BY createdAtMillis DESC")
  fun observeAlerts(): Flow<List<InventoryAlertEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAlert(alert: InventoryAlertEntity)

  @Query("DELETE FROM inventory_alerts WHERE id = :id")
  suspend fun deleteAlert(id: String)

  @Query("SELECT * FROM inventory_automation_rules")
  fun observeAutomationRules(): Flow<List<InventoryAutomationRuleEntity>>

  @Query("SELECT * FROM inventory_automation_rules")
  suspend fun getAutomationRulesOnce(): List<InventoryAutomationRuleEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAutomationRule(rule: InventoryAutomationRuleEntity)

  @Query("SELECT * FROM inventory_automation_logs ORDER BY executedAtMillis DESC LIMIT 50")
  fun observeAutomationLogs(): Flow<List<AutomationExecutionLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAutomationLog(log: AutomationExecutionLogEntity)

  @Query("SELECT * FROM inventory_saved_views ORDER BY name ASC")
  fun observeSavedViews(): Flow<List<InventorySavedViewEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSavedView(view: InventorySavedViewEntity)

  @Query("DELETE FROM inventory_saved_views WHERE id = :id")
  suspend fun deleteSavedView(id: String)

  @Query("DELETE FROM inventory_entries")
  suspend fun clearAllEntries()

  @Query("DELETE FROM inventory_batches")
  suspend fun clearAllBatches()

  @Query("DELETE FROM inventory_events")
  suspend fun clearAllEvents()

  @Query("DELETE FROM purchase_records")
  suspend fun clearAllPurchases()

  @Query("DELETE FROM inventory_alerts")
  suspend fun clearAllAlerts()
}

@Dao
interface PlanningDao {
  @Query("SELECT * FROM meal_plan_entries ORDER BY localDateKey ASC, sortOrder ASC, createdAtMillis ASC")
  fun observeMealPlanEntries(): Flow<List<MealPlanEntryEntity>>

  @Query("SELECT * FROM meal_plan_entries ORDER BY localDateKey ASC, sortOrder ASC")
  suspend fun getMealPlanEntriesOnce(): List<MealPlanEntryEntity>

  @Query("SELECT * FROM meal_plan_entries WHERE id = :id LIMIT 1")
  suspend fun getMealPlanEntryById(id: String): MealPlanEntryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMealPlanEntry(entry: MealPlanEntryEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMealPlanEntries(entries: List<MealPlanEntryEntity>)

  @Query("DELETE FROM meal_plan_entries WHERE id = :id")
  suspend fun deleteMealPlanEntry(id: String)

  @Query("SELECT * FROM kitchen_tasks ORDER BY isCompleted ASC, localDateKey ASC, dueAtMillis ASC")
  fun observeKitchenTasks(): Flow<List<KitchenTaskEntity>>

  @Query("SELECT * FROM kitchen_tasks WHERE id = :id LIMIT 1")
  suspend fun getKitchenTaskById(id: String): KitchenTaskEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertKitchenTask(task: KitchenTaskEntity)

  @Query("DELETE FROM kitchen_tasks WHERE id = :id")
  suspend fun deleteKitchenTask(id: String)

  @Query("SELECT * FROM meal_prep_sessions ORDER BY scheduledDateKey ASC, updatedAtMillis DESC")
  fun observeMealPrepSessions(): Flow<List<MealPrepSessionEntity>>

  @Query("SELECT * FROM meal_prep_sessions WHERE id = :id LIMIT 1")
  suspend fun getMealPrepSessionById(id: String): MealPrepSessionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMealPrepSession(session: MealPrepSessionEntity)

  @Query("DELETE FROM meal_prep_sessions WHERE id = :id")
  suspend fun deleteMealPrepSession(id: String)

  @Query("SELECT * FROM workflow_audit_logs ORDER BY createdAtMillis DESC LIMIT 60")
  fun observeWorkflowAuditLogs(): Flow<List<WorkflowAuditEntity>>

  @Query("SELECT * FROM workflow_audit_logs WHERE id = :id LIMIT 1")
  suspend fun getWorkflowAuditById(id: String): WorkflowAuditEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWorkflowAudit(entry: WorkflowAuditEntity)
}

@Dao
interface HouseholdDao {
  @Query("SELECT * FROM households WHERE isDeleted = 0 ORDER BY updatedAtMillis DESC")
  fun observeHouseholds(): Flow<List<HouseholdEntity>>

  @Query("SELECT * FROM households WHERE isDeleted = 0 ORDER BY updatedAtMillis DESC")
  suspend fun getHouseholdsOnce(): List<HouseholdEntity>

  @Query("SELECT * FROM households WHERE id = :householdId AND isDeleted = 0 LIMIT 1")
  suspend fun getHouseholdById(householdId: String): HouseholdEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertHousehold(entity: HouseholdEntity)

  @Query("UPDATE households SET isDeleted = 1, updatedAtMillis = :updatedAt WHERE id = :householdId")
  suspend fun markHouseholdDeleted(householdId: String, updatedAt: Long = System.currentTimeMillis())

  @Query("SELECT * FROM household_members WHERE householdId = :householdId ORDER BY joinedAtMillis ASC")
  fun observeMembers(householdId: String): Flow<List<HouseholdMemberEntity>>

  @Query("SELECT * FROM household_members ORDER BY joinedAtMillis ASC")
  fun observeAllMembers(): Flow<List<HouseholdMemberEntity>>

  @Query("SELECT * FROM household_members WHERE householdId = :householdId ORDER BY joinedAtMillis ASC")
  suspend fun getMembersOnce(householdId: String): List<HouseholdMemberEntity>

  @Query("SELECT * FROM household_members WHERE id = :memberId LIMIT 1")
  suspend fun getMemberById(memberId: String): HouseholdMemberEntity?

  @Query("SELECT * FROM household_members WHERE householdId = :householdId AND userId = :userId LIMIT 1")
  suspend fun findMemberByUserInHousehold(householdId: String, userId: String): HouseholdMemberEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMember(member: HouseholdMemberEntity)

  @Query("SELECT * FROM household_invitations WHERE householdId = :householdId ORDER BY createdAtMillis DESC")
  fun observeInvitationsForHousehold(householdId: String): Flow<List<HouseholdInvitationEntity>>

  @Query("SELECT * FROM household_invitations ORDER BY createdAtMillis DESC")
  fun observeAllInvitations(): Flow<List<HouseholdInvitationEntity>>

  @Query("SELECT * FROM household_invitations WHERE id = :invitationId LIMIT 1")
  suspend fun getInvitationById(invitationId: String): HouseholdInvitationEntity?

  @Query("SELECT * FROM household_invitations WHERE UPPER(inviteCode) = UPPER(:code) LIMIT 1")
  suspend fun findInvitationByCode(code: String): HouseholdInvitationEntity?

  @Query("SELECT * FROM household_invitations WHERE householdId = :householdId")
  suspend fun getInvitationsForHouseholdOnce(householdId: String): List<HouseholdInvitationEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertInvitation(invitation: HouseholdInvitationEntity)

  @Query("SELECT * FROM household_activity WHERE householdId = :householdId AND isPrivate = 0 ORDER BY createdAtMillis DESC LIMIT 120")
  fun observeActivityForHousehold(householdId: String): Flow<List<HouseholdActivityEntity>>

  @Query("SELECT * FROM household_activity WHERE householdId = :householdId ORDER BY createdAtMillis DESC")
  suspend fun getActivityForHouseholdOnce(householdId: String): List<HouseholdActivityEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertActivity(entry: HouseholdActivityEntity)

  @Query("UPDATE household_activity SET isRead = 1 WHERE id = :entryId")
  suspend fun markActivityRead(entryId: String)

  @Query("UPDATE household_activity SET isRead = 1 WHERE householdId = :householdId")
  suspend fun markAllActivityRead(householdId: String)

  @Query("SELECT * FROM household_notifications WHERE householdId = :householdId ORDER BY createdAtMillis DESC LIMIT 80")
  fun observeNotificationsForHousehold(householdId: String): Flow<List<HouseholdNotificationEntity>>

  @Query("SELECT * FROM household_notifications ORDER BY createdAtMillis DESC LIMIT 100")
  fun observeAllNotifications(): Flow<List<HouseholdNotificationEntity>>

  @Query("SELECT * FROM household_notifications WHERE dedupKey = :dedupKey ORDER BY createdAtMillis DESC LIMIT 1")
  suspend fun findLatestNotificationByDedup(dedupKey: String): HouseholdNotificationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertNotification(notification: HouseholdNotificationEntity)

  @Query("UPDATE household_notifications SET isRead = 1 WHERE id = :notificationId")
  suspend fun markNotificationRead(notificationId: String)

  @Query("SELECT * FROM collaboration_conflicts WHERE householdId = :householdId ORDER BY isResolved ASC, createdAtMillis DESC")
  fun observeConflicts(householdId: String): Flow<List<CollaborationConflictEntity>>

  @Query("SELECT * FROM collaboration_conflicts WHERE id = :conflictId LIMIT 1")
  suspend fun getConflictById(conflictId: String): CollaborationConflictEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConflict(conflict: CollaborationConflictEntity)

  @Query("SELECT * FROM sync_outbox_ops WHERE householdId = :householdId ORDER BY createdAtMillis DESC")
  fun observeOutboxForHousehold(householdId: String): Flow<List<SyncOutboxEntity>>

  @Query("SELECT * FROM sync_outbox_ops ORDER BY createdAtMillis DESC")
  fun observeAllOutbox(): Flow<List<SyncOutboxEntity>>

  @Query("SELECT * FROM sync_outbox_ops WHERE householdId = :householdId AND status != 'SYNCED'")
  suspend fun getPendingOutboxOnce(householdId: String): List<SyncOutboxEntity>

  @Query("SELECT * FROM sync_outbox_ops WHERE operationKey = :operationKey LIMIT 1")
  suspend fun findOutboxByOperationKey(operationKey: String): SyncOutboxEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertOutboxOp(op: SyncOutboxEntity)

  @Transaction
  suspend fun transferHouseholdOwnership(
    householdId: String,
    previousOwnerMemberId: String,
    newOwnerMemberId: String,
    nowMillis: Long,
  ) {
    val household = getHouseholdById(householdId) ?: return
    val prevOwner = getMemberById(previousOwnerMemberId) ?: return
    val newOwner = getMemberById(newOwnerMemberId) ?: return
    upsertMember(prevOwner.copy(role = "ADMINISTRATOR", updatedAtMillis = nowMillis))
    upsertMember(newOwner.copy(role = "OWNER", updatedAtMillis = nowMillis))
    upsertHousehold(household.copy(ownerMemberId = newOwnerMemberId, updatedAtMillis = nowMillis, version = household.version + 1L))
  }
}

@Database(
  entities = [
    SavedRecipeEntity::class,
    RecipeCollectionEntity::class,
    CollectionRecipeCrossRef::class,
    RecentlyViewedEntity::class,
    ShoppingListEntity::class,
    ShoppingItemEntity::class,
    InventoryItemEntity::class,
    ScannerSessionItemEntity::class,
    ScannerSuppressedKeyEntity::class,
    StorageLocationEntity::class,
    ProductIdentityEntity::class,
    InventoryEntryEntity::class,
    InventoryBatchEntity::class,
    InventoryEventEntity::class,
    PurchaseRecordEntity::class,
    InventoryAlertEntity::class,
    InventoryAutomationRuleEntity::class,
    AutomationExecutionLogEntity::class,
    InventorySavedViewEntity::class,
    MealPlanEntryEntity::class,
    KitchenTaskEntity::class,
    MealPrepSessionEntity::class,
    WorkflowAuditEntity::class,
    HouseholdEntity::class,
    HouseholdMemberEntity::class,
    HouseholdInvitationEntity::class,
    HouseholdActivityEntity::class,
    HouseholdNotificationEntity::class,
    CollaborationConflictEntity::class,
    SyncOutboxEntity::class,
    WasteRecordEntity::class,
    LeftoverRecordEntity::class,
    RecallVerificationEntity::class,
    FoodSafetyAuditEntity::class,
    DashboardLayoutEntity::class,
    InsightFeedbackEntity::class,
    BehavioralSignalEntity::class,
    InferredPreferenceEntity::class,
    RecommendationFeedbackEntity::class,
    TranslationCacheEntity::class,
    NotificationHistoryEntity::class,
    PreferenceConflictEntity::class,
    SearchHistoryEntity::class,
    DiscoveryFeedbackEntity::class,
    CreatedRecipeEntity::class,
    RecipeDraftEntity::class,
    RecipeVersionEntity::class,
    RecipeGenerationHistoryEntity::class,
    RecipeVisualAssetEntity::class,
    CookingSessionEntity::class,
    CookingTimerEntity::class,
    CookingSessionFeedbackEntity::class,
    SyncChangeLogEntity::class,
    DeletionTombstoneEntity::class,
    SyncCheckpointEntity::class,
    DataConflictRecordEntity::class,
    AccountSessionEntity::class,
    BackupMetadataEntity::class,
    MigrationRunLogEntity::class,
    WorkflowExecutionEntity::class,
    WorkflowStepEntity::class,
    CommandHistoryEntity::class,
    SavedSearchEntity::class,
    DismissedShortcutEntity::class,
    BackgroundActivityEntity::class,
    ConsentRecordEntity::class,
    SecurityAuditEventEntity::class,
    ReauthChallengeEntity::class,
  ],
  version = 15,
  exportSchema = false,
)
abstract class ZestoryDatabase : RoomDatabase() {
  abstract fun savedRecipeDao(): SavedRecipeDao
  abstract fun recentlyViewedDao(): RecentlyViewedDao
  abstract fun shoppingDao(): ShoppingDao
  abstract fun inventoryDao(): InventoryDao
  abstract fun scannerSessionDao(): ScannerSessionDao
  abstract fun inventoryV2Dao(): InventoryV2Dao
  abstract fun planningDao(): PlanningDao
  abstract fun householdDao(): HouseholdDao
  abstract fun foodSafetyDao(): FoodSafetyDao
  abstract fun dashboardDao(): DashboardDao
  abstract fun personalizationDao(): PersonalizationDao
  abstract fun discoveryDao(): DiscoveryDao
  abstract fun culinaryStudioDao(): CulinaryStudioDao
  abstract fun cookingDao(): CookingDao
  abstract fun dataManagementDao(): DataManagementDao
  abstract fun commandCenterDao(): CommandCenterDao
  abstract fun securityGovernanceDao(): SecurityGovernanceDao

  companion object {
    val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS saved_recipes (recipeId TEXT NOT NULL PRIMARY KEY, savedAtMillis INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS recipe_collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, isDefault INTEGER NOT NULL, createdAtMillis INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS collection_recipe_cross_ref (collectionId TEXT NOT NULL, recipeId TEXT NOT NULL, PRIMARY KEY(collectionId, recipeId))")
        db.execSQL("CREATE TABLE IF NOT EXISTS recently_viewed (recipeId TEXT NOT NULL PRIMARY KEY, viewedAtMillis INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS shopping_lists (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, templateType TEXT NOT NULL, createdAtMillis INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS shopping_items (id TEXT NOT NULL PRIMARY KEY, listId TEXT NOT NULL, name TEXT NOT NULL, normalizedKey TEXT NOT NULL, quantity TEXT NOT NULL, category TEXT NOT NULL, sourceRecipeTitle TEXT, isChecked INTEGER NOT NULL, estimatedPrice REAL, isPriceVerified INTEGER NOT NULL, updatedAtMillis INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS inventory_items (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, normalizedKey TEXT NOT NULL, category TEXT NOT NULL, quantityLabel TEXT NOT NULL, storageLocation TEXT NOT NULL, lifecycleState TEXT NOT NULL, freshnessObservation TEXT NOT NULL, addedAtMillis INTEGER NOT NULL, expiryHintMillis INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS scanner_session_items (id TEXT NOT NULL PRIMARY KEY, normalizedKey TEXT NOT NULL, displayName TEXT NOT NULL, category TEXT NOT NULL, confidence REAL NOT NULL, confidenceTier TEXT NOT NULL, possibleMatchesJoined TEXT NOT NULL, freshness TEXT NOT NULL, source TEXT NOT NULL, isSelected INTEGER NOT NULL, isRecentlyRemoved INTEGER NOT NULL, quantity TEXT NOT NULL, unit TEXT NOT NULL, bboxLeft REAL, bboxTop REAL, bboxRight REAL, bboxBottom REAL, packagedProductName TEXT, packagedIngredientsJoined TEXT, packagedConfidence REAL, packagedReadable INTEGER, updatedAtMillis INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS scanner_suppressed_keys (normalizedKey TEXT NOT NULL PRIMARY KEY, suppressedAtMillis INTEGER NOT NULL)")
      }
    }

    val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS storage_locations (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            type TEXT NOT NULL,
            parentLocationId TEXT,
            userCapacityNote TEXT NOT NULL,
            userCapacityMaxItems INTEGER,
            isDefault INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS product_identities (
            productId TEXT NOT NULL PRIMARY KEY,
            barcode TEXT,
            brand TEXT,
            productName TEXT NOT NULL,
            packageSizeLabel TEXT,
            ingredientsJson TEXT NOT NULL,
            allergenTagsJson TEXT NOT NULL,
            nutritionSummary TEXT,
            imageUrl TEXT,
            regionCode TEXT,
            dataSource TEXT NOT NULL,
            verificationStatus TEXT NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_entries (
            id TEXT NOT NULL PRIMARY KEY,
            canonicalKey TEXT NOT NULL,
            displayName TEXT NOT NULL,
            category TEXT NOT NULL,
            subCategory TEXT NOT NULL,
            customCategoryLabel TEXT NOT NULL,
            tagsJoined TEXT NOT NULL,
            minimumStockQuantity REAL,
            minimumStockUnit TEXT NOT NULL,
            preferredRestockQuantity REAL,
            preferredRestockUnit TEXT NOT NULL,
            notes TEXT NOT NULL,
            primaryStorageId TEXT NOT NULL,
            isArchived INTEGER NOT NULL,
            syncState TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_batches (
            id TEXT NOT NULL PRIMARY KEY,
            inventoryItemId TEXT NOT NULL,
            productIdentityId TEXT,
            productBrand TEXT,
            productName TEXT,
            barcode TEXT,
            batchLabel TEXT NOT NULL,
            quantity REAL,
            unit TEXT NOT NULL,
            storageLocationId TEXT NOT NULL,
            purchaseDateMillis INTEGER,
            openingDateMillis INTEGER,
            expiryDateMillis INTEGER,
            bestBeforeDateMillis INTEGER,
            expiryDateSource TEXT NOT NULL,
            isOpened INTEGER NOT NULL,
            freshnessStatus TEXT NOT NULL,
            aiVisualObservationNote TEXT,
            storageGuidanceNote TEXT,
            source TEXT NOT NULL,
            verificationStatus TEXT NOT NULL,
            imageUrisJoined TEXT NOT NULL,
            isMarkedForDisposal INTEGER NOT NULL,
            isArchived INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_events (
            id TEXT NOT NULL PRIMARY KEY,
            inventoryItemId TEXT NOT NULL,
            batchId TEXT,
            canonicalKey TEXT NOT NULL,
            itemDisplayName TEXT NOT NULL,
            eventType TEXT NOT NULL,
            quantityDelta REAL,
            unit TEXT NOT NULL,
            previousQuantity REAL,
            newQuantity REAL,
            note TEXT NOT NULL,
            relatedRecipeId TEXT,
            relatedRecipeTitle TEXT,
            isUndone INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS purchase_records (
            id TEXT NOT NULL PRIMARY KEY,
            storeName TEXT NOT NULL,
            purchaseDateMillis INTEGER NOT NULL,
            currencySymbol TEXT NOT NULL,
            totalPaid REAL,
            source TEXT NOT NULL,
            lineItemsJson TEXT NOT NULL,
            notes TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_alerts (
            id TEXT NOT NULL PRIMARY KEY,
            dedupKey TEXT NOT NULL,
            type TEXT NOT NULL,
            priority TEXT NOT NULL,
            title TEXT NOT NULL,
            message TEXT NOT NULL,
            inventoryItemId TEXT,
            batchId TEXT,
            snoozedUntilMillis INTEGER,
            isDismissed INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_automation_rules (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            triggerType TEXT NOT NULL,
            actionType TEXT NOT NULL,
            autoRunEnabled INTEGER NOT NULL,
            isPaused INTEGER NOT NULL,
            thresholdDaysOrPercent INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_automation_logs (
            id TEXT NOT NULL PRIMARY KEY,
            ruleId TEXT NOT NULL,
            ruleName TEXT NOT NULL,
            summary TEXT NOT NULL,
            wasAutoExecuted INTEGER NOT NULL,
            requiredConfirmation INTEGER NOT NULL,
            executedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_saved_views (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            filterJson TEXT NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN isTemplate INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN budgetLimit REAL")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN updatedAtMillis INTEGER NOT NULL DEFAULT 0")

        db.execSQL("ALTER TABLE shopping_items ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN preferredProduct TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN unit TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN sourceInventoryRef TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN sourceMealPlanId TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN isUnavailable INTEGER NOT NULL DEFAULT 0")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS meal_plan_entries (
            id TEXT NOT NULL PRIMARY KEY,
            localDateKey TEXT NOT NULL,
            slotType TEXT NOT NULL,
            customSlotLabel TEXT NOT NULL,
            recipeId TEXT,
            customMealTitle TEXT,
            notes TEXT NOT NULL,
            servings INTEGER NOT NULL,
            status TEXT NOT NULL,
            repeatType TEXT NOT NULL,
            parentLeftoverId TEXT,
            isLeftoverReuse INTEGER NOT NULL,
            estimatedPrepMinutes INTEGER,
            estimatedCookMinutes INTEGER,
            sortOrder INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS kitchen_tasks (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            notes TEXT NOT NULL,
            type TEXT NOT NULL,
            priority TEXT NOT NULL,
            localDateKey TEXT NOT NULL,
            dueAtMillis INTEGER NOT NULL,
            reminderMinutesBefore INTEGER,
            recurrenceRule TEXT NOT NULL,
            assignedMemberName TEXT,
            relatedMealPlanId TEXT,
            relatedShoppingListId TEXT,
            relatedInventoryItemId TEXT,
            isCompleted INTEGER NOT NULL,
            completedAtMillis INTEGER,
            snoozedUntilMillis INTEGER,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS meal_prep_sessions (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            scheduledDateKey TEXT NOT NULL,
            recipeSelectionsJson TEXT NOT NULL,
            stepsJson TEXT NOT NULL,
            allocationsJson TEXT NOT NULL,
            preparedBatchSummary TEXT NOT NULL,
            leftoverStorageId TEXT,
            leftoverExpiryDateMillis INTEGER,
            leftoverQuantityLabel TEXT NOT NULL,
            status TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS workflow_audit_logs (
            id TEXT NOT NULL PRIMARY KEY,
            workflowType TEXT NOT NULL,
            summary TEXT NOT NULL,
            affectedIdsJson TEXT NOT NULL,
            canUndo INTEGER NOT NULL,
            undoPayloadJson TEXT NOT NULL,
            isUndone INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN workspaceId TEXT")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN ownerMemberId TEXT")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN requiresPurchaseApproval INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN version INTEGER NOT NULL DEFAULT 1")

        db.execSQL("ALTER TABLE shopping_items ADD COLUMN workspaceId TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN assignedMemberId TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN assignedMemberName TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN completedByMemberId TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN completedByMemberName TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN lastModifiedByName TEXT")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
        db.execSQL("ALTER TABLE shopping_items ADD COLUMN version INTEGER NOT NULL DEFAULT 1")

        db.execSQL("ALTER TABLE inventory_entries ADD COLUMN workspaceId TEXT")
        db.execSQL("ALTER TABLE inventory_entries ADD COLUMN lastModifiedByMemberId TEXT")
        db.execSQL("ALTER TABLE inventory_entries ADD COLUMN lastModifiedByName TEXT")
        db.execSQL("ALTER TABLE inventory_entries ADD COLUMN version INTEGER NOT NULL DEFAULT 1")

        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN workspaceId TEXT")
        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN isPrivatePersonal INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN assignedCookMemberId TEXT")
        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN assignedCookMemberName TEXT")
        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN lastModifiedByName TEXT")
        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
        db.execSQL("ALTER TABLE meal_plan_entries ADD COLUMN version INTEGER NOT NULL DEFAULT 1")

        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN assignedMemberId TEXT")
        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN assignedByMemberId TEXT")
        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN workspaceId TEXT")
        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN approvalStatus TEXT NOT NULL DEFAULT 'OPEN'")
        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN requiresVerification INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN verifiedByMemberName TEXT")
        db.execSQL("ALTER TABLE kitchen_tasks ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS households (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            description TEXT NOT NULL,
            avatarEmoji TEXT NOT NULL,
            profileImageUri TEXT,
            ownerMemberId TEXT NOT NULL,
            defaultServings INTEGER NOT NULL,
            shareMemberAllergiesSafely INTEGER NOT NULL,
            allowMemberInvites INTEGER NOT NULL,
            requirePurchaseApproval INTEGER NOT NULL,
            isDeleted INTEGER NOT NULL,
            syncStatus TEXT NOT NULL,
            version INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS household_members (
            id TEXT NOT NULL PRIMARY KEY,
            householdId TEXT NOT NULL,
            userId TEXT NOT NULL,
            displayName TEXT NOT NULL,
            email TEXT,
            avatarColorHex TEXT NOT NULL,
            role TEXT NOT NULL,
            grantedPermissionsJoined TEXT NOT NULL,
            revokedPermissionsJoined TEXT NOT NULL,
            isGuestAccount INTEGER NOT NULL,
            isCurrentLocalUser INTEGER NOT NULL,
            membershipStatus TEXT NOT NULL,
            shareDietaryPreferences INTEGER NOT NULL,
            sharedAllergiesJoined TEXT NOT NULL,
            sharedStrictDietsJoined TEXT NOT NULL,
            joinedAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS household_invitations (
            id TEXT NOT NULL PRIMARY KEY,
            householdId TEXT NOT NULL,
            householdName TEXT NOT NULL,
            invitedByMemberId TEXT NOT NULL,
            invitedByName TEXT NOT NULL,
            targetEmail TEXT,
            inviteCode TEXT NOT NULL,
            shareLinkUri TEXT NOT NULL,
            assignedRole TEXT NOT NULL,
            channel TEXT NOT NULL,
            status TEXT NOT NULL,
            isBackendDispatched INTEGER NOT NULL,
            acceptedByMemberId TEXT,
            expiresAtMillis INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS household_activity (
            id TEXT NOT NULL PRIMARY KEY,
            householdId TEXT NOT NULL,
            category TEXT NOT NULL,
            actorMemberId TEXT NOT NULL,
            actorName TEXT NOT NULL,
            title TEXT NOT NULL,
            summary TEXT NOT NULL,
            targetResourceId TEXT,
            targetResourceType TEXT,
            isRead INTEGER NOT NULL,
            isPrivate INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS household_notifications (
            id TEXT NOT NULL PRIMARY KEY,
            householdId TEXT NOT NULL,
            dedupKey TEXT NOT NULL,
            category TEXT NOT NULL,
            title TEXT NOT NULL,
            message TEXT NOT NULL,
            targetResourceId TEXT,
            isRead INTEGER NOT NULL,
            isDispatchedToSystemPush INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS collaboration_conflicts (
            id TEXT NOT NULL PRIMARY KEY,
            householdId TEXT NOT NULL,
            resourceType TEXT NOT NULL,
            resourceId TEXT NOT NULL,
            resourceTitle TEXT NOT NULL,
            localSummary TEXT NOT NULL,
            remoteSummary TEXT NOT NULL,
            remoteEditorName TEXT NOT NULL,
            localVersion INTEGER NOT NULL,
            remoteVersion INTEGER NOT NULL,
            isResolved INTEGER NOT NULL,
            resolutionLabel TEXT,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS sync_outbox_ops (
            id TEXT NOT NULL PRIMARY KEY,
            householdId TEXT NOT NULL,
            operationKey TEXT NOT NULL,
            resourceType TEXT NOT NULL,
            resourceId TEXT NOT NULL,
            summary TEXT NOT NULL,
            status TEXT NOT NULL,
            retryCount INTEGER NOT NULL,
            lastError TEXT,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN storageDateMillis INTEGER")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN useByDateMillis INTEGER")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN useByDateSource TEXT NOT NULL DEFAULT 'NONE_PROVIDED'")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN bestBeforeDateSource TEXT NOT NULL DEFAULT 'NONE_PROVIDED'")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN dateConfidenceName TEXT NOT NULL DEFAULT 'MISSING_OR_UNCERTAIN'")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN packageConditionNote TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN storageConditionNote TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN userObservationTagsJoined TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN lastReviewedAtMillis INTEGER")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN estimatedFreshnessWindowDays INTEGER")
        db.execSQL("ALTER TABLE inventory_batches ADD COLUMN retainAttachedPhotos INTEGER NOT NULL DEFAULT 1")

        db.execSQL("ALTER TABLE inventory_alerts ADD COLUMN workspaceId TEXT")
        db.execSQL("ALTER TABLE inventory_alerts ADD COLUMN lastReviewedAtMillis INTEGER")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS waste_records (
            id TEXT NOT NULL PRIMARY KEY,
            inventoryItemId TEXT,
            batchId TEXT,
            leftoverId TEXT,
            itemName TEXT NOT NULL,
            canonicalKey TEXT NOT NULL,
            category TEXT NOT NULL,
            reason TEXT NOT NULL,
            disposedQuantity REAL,
            unit TEXT NOT NULL,
            estimatedFinancialLoss REAL,
            currencySymbol TEXT NOT NULL,
            isFinancialImpactEstimate INTEGER NOT NULL,
            isUserConfirmed INTEGER NOT NULL,
            notes TEXT NOT NULL,
            workspaceId TEXT,
            recordedByMemberId TEXT,
            recordedByMemberName TEXT,
            recordedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS leftover_records (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            sourceRecipeId TEXT,
            sourceRecipeTitle TEXT,
            sourceMealPlanId TEXT,
            preparedAtMillis INTEGER NOT NULL,
            storageLocationId TEXT NOT NULL,
            storageMethod TEXT NOT NULL,
            containerInfo TEXT NOT NULL,
            initialServings REAL NOT NULL,
            remainingServings REAL NOT NULL,
            unit TEXT NOT NULL,
            qualityWindowDaysEstimate INTEGER,
            reviewByMillis INTEGER,
            isConfirmedConsumed INTEGER NOT NULL,
            isConfirmedDiscarded INTEGER NOT NULL,
            reheatingHistoryJson TEXT NOT NULL,
            handlingGuidanceNote TEXT NOT NULL,
            workspaceId TEXT,
            ownerMemberId TEXT,
            ownerMemberName TEXT,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS recall_verifications (
            id TEXT NOT NULL PRIMARY KEY,
            inventoryItemId TEXT NOT NULL,
            batchId TEXT NOT NULL,
            itemDisplayName TEXT NOT NULL,
            recallId TEXT NOT NULL,
            recallTitle TEXT NOT NULL,
            recallReason TEXT NOT NULL,
            sourceAttribution TEXT NOT NULL,
            status TEXT NOT NULL,
            matchConfidence TEXT NOT NULL,
            lastCheckedAtMillis INTEGER NOT NULL,
            verifiedByMemberName TEXT,
            notes TEXT NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS food_safety_audit_logs (
            id TEXT NOT NULL PRIMARY KEY,
            actionType TEXT NOT NULL,
            targetItemId TEXT,
            targetBatchId TEXT,
            summary TEXT NOT NULL,
            actorMemberName TEXT,
            workspaceId TEXT,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS dashboard_layouts (
            workspaceKey TEXT NOT NULL PRIMARY KEY,
            id TEXT NOT NULL,
            presetUsed TEXT NOT NULL,
            widgetsJson TEXT NOT NULL,
            previousWidgetsJson TEXT,
            syncStatus TEXT NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS insight_feedback (
            dedupKey TEXT NOT NULL PRIMARY KEY,
            isDismissed INTEGER NOT NULL,
            snoozedUntilMillis INTEGER,
            feedbackUseful INTEGER,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS behavioral_signals (
            id TEXT NOT NULL PRIMARY KEY,
            signalType TEXT NOT NULL,
            targetKey TEXT NOT NULL,
            targetLabel TEXT NOT NULL,
            cuisine TEXT,
            mealType TEXT,
            durationMinutes INTEGER,
            weight REAL NOT NULL,
            isExplicitFeedback INTEGER NOT NULL,
            recordedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inferred_preferences (
            id TEXT NOT NULL PRIMARY KEY,
            domain TEXT NOT NULL,
            preferenceKey TEXT NOT NULL,
            displayLabel TEXT NOT NULL,
            score REAL NOT NULL,
            supportCount INTEGER NOT NULL,
            isSuppressedByUser INTEGER NOT NULL,
            isPinnedByUser INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS recommendation_feedback (
            recipeId TEXT NOT NULL PRIMARY KEY,
            sentiment INTEGER NOT NULL,
            reasonNote TEXT NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS translation_cache (
            cacheKey TEXT NOT NULL PRIMARY KEY,
            recipeId TEXT NOT NULL,
            languageCode TEXT NOT NULL,
            translatedTitle TEXT NOT NULL,
            translatedSubtitle TEXT NOT NULL,
            translatedPayloadJson TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS notification_history (
            id TEXT NOT NULL PRIMARY KEY,
            dedupKey TEXT NOT NULL,
            category TEXT NOT NULL,
            priority TEXT NOT NULL,
            title TEXT NOT NULL,
            message TEXT NOT NULL,
            wasSuppressedBySettings INTEGER NOT NULL,
            suppressionReason TEXT,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS preference_conflicts (
            id TEXT NOT NULL PRIMARY KEY,
            fieldPath TEXT NOT NULL,
            localSummary TEXT NOT NULL,
            remoteSummary TEXT NOT NULL,
            resolvedSummary TEXT NOT NULL,
            strategyApplied TEXT NOT NULL,
            resolvedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE recipe_collections ADD COLUMN description TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE recipe_collections ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE recipe_collections ADD COLUMN isCurated INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE recipe_collections ADD COLUMN isSharedWithHousehold INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE recipe_collections ADD COLUMN updatedAtMillis INTEGER NOT NULL DEFAULT 0")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS search_history (
            id TEXT NOT NULL PRIMARY KEY,
            queryText TEXT NOT NULL,
            mode TEXT NOT NULL,
            resultCount INTEGER NOT NULL,
            localUserId TEXT NOT NULL,
            searchedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS discovery_feedback (
            id TEXT NOT NULL PRIMARY KEY,
            recipeId TEXT NOT NULL,
            actionType TEXT NOT NULL,
            note TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS created_recipes (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            recipeJson TEXT NOT NULL,
            provenanceType TEXT NOT NULL,
            originalRecipeId TEXT,
            sourceAttribution TEXT NOT NULL,
            isSaved INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS recipe_drafts (
            draftId TEXT NOT NULL PRIMARY KEY,
            sourceRecipeId TEXT,
            modeName TEXT NOT NULL,
            selectedIngredientsJson TEXT NOT NULL,
            manualIngredientInput TEXT NOT NULL,
            promptIdea TEXT NOT NULL,
            preferencesJson TEXT NOT NULL,
            workingRecipeJson TEXT,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS recipe_versions (
            id TEXT NOT NULL PRIMARY KEY,
            recipeId TEXT NOT NULL,
            versionNumber INTEGER NOT NULL,
            recipeJson TEXT NOT NULL,
            changeSummary TEXT NOT NULL,
            modifiedFieldsJoined TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS recipe_generation_history (
            id TEXT NOT NULL PRIMARY KEY,
            modeLabel TEXT NOT NULL,
            promptSummary TEXT NOT NULL,
            status TEXT NOT NULL,
            resultRecipeId TEXT,
            resultRecipeTitle TEXT,
            errorMessage TEXT,
            partialRecoveryHint TEXT,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS recipe_visual_assets (
            id TEXT NOT NULL PRIMARY KEY,
            recipeId TEXT NOT NULL,
            stepNumber INTEGER,
            assetType TEXT NOT NULL,
            promptUsed TEXT NOT NULL,
            fallbackDrawableRes INTEGER NOT NULL,
            variantIndex INTEGER NOT NULL,
            isAiGeneratedConcept INTEGER NOT NULL,
            isVerifiedRealPhoto INTEGER NOT NULL,
            threeDAssetRef TEXT,
            isConsistentWithRecipe INTEGER NOT NULL,
            validationNotesJoined TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS cooking_sessions (
            sessionId TEXT NOT NULL PRIMARY KEY,
            recipeId TEXT NOT NULL,
            recipeTitle TEXT NOT NULL,
            status TEXT NOT NULL,
            currentStepIndex INTEGER NOT NULL,
            servings INTEGER NOT NULL,
            completedStepsJoined TEXT NOT NULL,
            checkedIngredientsJoined TEXT NOT NULL,
            checkedEquipmentJoined TEXT NOT NULL,
            checkedPrepTasksJoined TEXT NOT NULL,
            stepNotesJson TEXT NOT NULL,
            instructionDetailLevel TEXT NOT NULL,
            highContrastCooking INTEGER NOT NULL,
            cookingTextScale REAL NOT NULL,
            reducedMotion INTEGER NOT NULL,
            keepScreenAwake INTEGER NOT NULL,
            workspaceId TEXT,
            sessionStartedAtMillis INTEGER NOT NULL,
            lastActiveAtMillis INTEGER NOT NULL,
            completedAtMillis INTEGER,
            actualTotalMinutes INTEGER,
            userRating INTEGER,
            difficultyFeedback TEXT,
            postCookNotes TEXT NOT NULL,
            recordedModifications TEXT NOT NULL,
            recordedSubstitutions TEXT NOT NULL,
            completionPhotoUri TEXT
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS cooking_timers (
            id TEXT NOT NULL PRIMARY KEY,
            sessionId TEXT NOT NULL,
            label TEXT NOT NULL,
            stepNumber INTEGER,
            stepTitle TEXT,
            remainingSeconds INTEGER NOT NULL,
            totalSeconds INTEGER NOT NULL,
            isRunning INTEGER NOT NULL,
            isCompleted INTEGER NOT NULL,
            targetEndEpochMs INTEGER,
            createdAtMillis INTEGER NOT NULL,
            completedAtMillis INTEGER
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS cooking_feedback (
            id TEXT NOT NULL PRIMARY KEY,
            sessionId TEXT NOT NULL,
            recipeId TEXT NOT NULL,
            recipeTitle TEXT NOT NULL,
            rating INTEGER NOT NULL,
            difficultyFeedback TEXT NOT NULL,
            actualTotalMinutes INTEGER,
            actualServings INTEGER NOT NULL,
            cookingNotes TEXT NOT NULL,
            modifications TEXT NOT NULL,
            substitutions TEXT NOT NULL,
            photoUri TEXT,
            savedPersonalImprovementRecipeId TEXT,
            createdAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS sync_change_log (
            operationId TEXT NOT NULL PRIMARY KEY,
            domain TEXT NOT NULL,
            entityId TEXT NOT NULL,
            operationType TEXT NOT NULL,
            version INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL,
            deviceId TEXT NOT NULL,
            payloadDigest TEXT NOT NULL,
            syncState TEXT NOT NULL,
            retryCount INTEGER NOT NULL,
            nextRetryAtMillis INTEGER,
            lastError TEXT,
            workspaceId TEXT
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS deletion_tombstones (
            tombstoneId TEXT NOT NULL PRIMARY KEY,
            domain TEXT NOT NULL,
            entityId TEXT NOT NULL,
            workspaceId TEXT,
            deletedByUserId TEXT NOT NULL,
            deletedAtMillis INTEGER NOT NULL,
            syncedAtMillis INTEGER,
            retentionUntilMillis INTEGER NOT NULL,
            canRestore INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS sync_checkpoints (
            domainWorkspaceKey TEXT NOT NULL PRIMARY KEY,
            domain TEXT NOT NULL,
            workspaceKey TEXT NOT NULL,
            cursorToken TEXT,
            lastSyncedAtMillis INTEGER,
            pendingCount INTEGER NOT NULL,
            failedCount INTEGER NOT NULL,
            lastStatus TEXT NOT NULL,
            lastMessage TEXT NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS data_conflict_records (
            id TEXT NOT NULL PRIMARY KEY,
            domain TEXT NOT NULL,
            entityId TEXT NOT NULL,
            entityTitle TEXT NOT NULL,
            localVersion INTEGER NOT NULL,
            remoteVersion INTEGER NOT NULL,
            localModifiedAtMillis INTEGER NOT NULL,
            remoteModifiedAtMillis INTEGER NOT NULL,
            sourceSummary TEXT NOT NULL,
            localSummary TEXT NOT NULL,
            remoteSummary TEXT NOT NULL,
            isResolved INTEGER NOT NULL,
            appliedPolicy TEXT,
            resolvedAtMillis INTEGER,
            workspaceId TEXT
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS account_sessions (
            sessionId TEXT NOT NULL PRIMARY KEY,
            userId TEXT NOT NULL,
            deviceId TEXT NOT NULL,
            deviceName TEXT NOT NULL,
            authMethod TEXT NOT NULL,
            email TEXT,
            emailVerified INTEGER NOT NULL,
            isCurrentDevice INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            lastActiveAtMillis INTEGER NOT NULL,
            expiresAtMillis INTEGER,
            isRevoked INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS backup_metadata (
            backupId TEXT NOT NULL PRIMARY KEY,
            fileName TEXT NOT NULL,
            uriOrPath TEXT NOT NULL,
            schemaVersion INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            recordCountsJson TEXT NOT NULL,
            checksumSha256 TEXT NOT NULL,
            isEncrypted INTEGER NOT NULL,
            backupLocationType TEXT NOT NULL,
            isVerified INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS migration_run_logs (
            migrationId TEXT NOT NULL PRIMARY KEY,
            targetUserId TEXT NOT NULL,
            step TEXT NOT NULL,
            totalEligible INTEGER NOT NULL,
            processedCount INTEGER NOT NULL,
            skippedDuplicates INTEGER NOT NULL,
            failedCount INTEGER NOT NULL,
            lastBatchCursor INTEGER NOT NULL,
            errorMessage TEXT,
            verifiedAtMillis INTEGER,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS workflow_executions (
            id TEXT NOT NULL PRIMARY KEY,
            workflowType TEXT NOT NULL,
            title TEXT NOT NULL,
            summary TEXT NOT NULL,
            sourceCommandText TEXT,
            status TEXT NOT NULL,
            riskLevel TEXT NOT NULL,
            workspaceId TEXT,
            actorUserId TEXT,
            affectedRoute TEXT,
            affectedEntitySummary TEXT NOT NULL,
            rollbackToken TEXT,
            canRollback INTEGER NOT NULL,
            isRolledBack INTEGER NOT NULL,
            errorMessage TEXT,
            requiresConfirmation INTEGER NOT NULL,
            requestPayloadJson TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL,
            completedAtMillis INTEGER
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS workflow_steps (
            stepId TEXT NOT NULL PRIMARY KEY,
            workflowId TEXT NOT NULL,
            stepOrder INTEGER NOT NULL,
            title TEXT NOT NULL,
            description TEXT NOT NULL,
            dependsOnStepIdsJoined TEXT NOT NULL,
            canRunInParallel INTEGER NOT NULL,
            status TEXT NOT NULL,
            affectedEntityIdsJoined TEXT NOT NULL,
            rollbackPayload TEXT,
            errorMessage TEXT,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS command_history (
            id TEXT NOT NULL PRIMARY KEY,
            commandText TEXT NOT NULL,
            intentName TEXT NOT NULL,
            domainName TEXT NOT NULL,
            riskLevel TEXT NOT NULL,
            statusLabel TEXT NOT NULL,
            workflowId TEXT,
            localUserId TEXT NOT NULL,
            executedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS saved_searches (
            id TEXT NOT NULL PRIMARY KEY,
            label TEXT NOT NULL,
            queryText TEXT NOT NULL,
            domainFilterName TEXT,
            isCommand INTEGER NOT NULL,
            localUserId TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            lastUsedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS dismissed_command_shortcuts (
            dedupKey TEXT NOT NULL PRIMARY KEY,
            dismissedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS background_activities (
            id TEXT NOT NULL PRIMARY KEY,
            category TEXT NOT NULL,
            title TEXT NOT NULL,
            subtitle TEXT NOT NULL,
            status TEXT NOT NULL,
            progressFraction REAL,
            relatedWorkflowId TEXT,
            relatedRoute TEXT,
            canRetry INTEGER NOT NULL,
            canCancel INTEGER NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            updatedAtMillis INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_13_14 = object : androidx.room.migration.Migration(13, 14) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS consent_records (
            category TEXT NOT NULL PRIMARY KEY,
            isGranted INTEGER NOT NULL,
            policyVersion TEXT NOT NULL,
            purposeSummary TEXT NOT NULL,
            decidedAtMillis INTEGER NOT NULL,
            isOptional INTEGER NOT NULL,
            updatedByUserId TEXT NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS security_audit_events (
            eventId TEXT NOT NULL PRIMARY KEY,
            eventType TEXT NOT NULL,
            severity TEXT NOT NULL,
            actorUserId TEXT NOT NULL,
            workspaceId TEXT,
            targetResource TEXT NOT NULL,
            outcome TEXT NOT NULL,
            sanitizedDetail TEXT NOT NULL,
            createdAtMillis INTEGER NOT NULL,
            isDiagnosticOnly INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS reauth_challenges (
            tokenId TEXT NOT NULL PRIMARY KEY,
            actorUserId TEXT NOT NULL,
            operationType TEXT NOT NULL,
            issuedAtMillis INTEGER NOT NULL,
            expiresAtMillis INTEGER NOT NULL,
            verificationMethod TEXT NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_recipe_recipeId ON collection_recipe_cross_ref(recipeId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_lists_archived_created ON shopping_lists(isArchived, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_lists_workspace ON shopping_lists(workspaceId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_items_list_key ON shopping_items(listId, normalizedKey)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_items_list_checked_sort ON shopping_items(listId, isChecked, sortOrder)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_product_identities_barcode ON product_identities(barcode)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_entries_canonical_archived ON inventory_entries(canonicalKey, isArchived)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_entries_updated ON inventory_entries(updatedAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_entries_workspace ON inventory_entries(workspaceId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_batches_item_expiry ON inventory_batches(inventoryItemId, expiryDateMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_batches_storage ON inventory_batches(storageLocationId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_events_item_created ON inventory_events(inventoryItemId, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_alerts_dedup_dismissed ON inventory_alerts(dedupKey, isDismissed)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_meal_plan_entries_date_sort ON meal_plan_entries(localDateKey, sortOrder)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_meal_plan_entries_workspace ON meal_plan_entries(workspaceId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_kitchen_tasks_completed_date_due ON kitchen_tasks(isCompleted, localDateKey, dueAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_kitchen_tasks_workspace ON kitchen_tasks(workspaceId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_household_members_hh_user ON household_members(householdId, userId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_household_invitations_hh ON household_invitations(householdId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_household_invitations_code ON household_invitations(inviteCode)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_household_activity_hh_created ON household_activity(householdId, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_household_notifications_hh_created ON household_notifications(householdId, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_household_notifications_dedup ON household_notifications(dedupKey)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_collaboration_conflicts_hh_resolved ON collaboration_conflicts(householdId, isResolved)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_outbox_hh_status ON sync_outbox_ops(householdId, status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_outbox_opKey ON sync_outbox_ops(operationKey)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_cooking_sessions_recipe_status ON cooking_sessions(recipeId, status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_cooking_sessions_status_active ON cooking_sessions(status, lastActiveAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_cooking_timers_session_completed ON cooking_timers(sessionId, isCompleted)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_cooking_feedback_recipe_created ON cooking_feedback(recipeId, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recipe_versions_recipe_ver ON recipe_versions(recipeId, versionNumber)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recipe_visual_assets_recipe_var ON recipe_visual_assets(recipeId, variantIndex)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_change_log_state_updated ON sync_change_log(syncState, updatedAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_workflow_steps_workflow_order ON workflow_steps(workflowId, stepOrder)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_command_history_user_exec ON command_history(localUserId, executedAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_searches_user_used ON saved_searches(localUserId, lastUsedAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_security_audit_created_diag ON security_audit_events(createdAtMillis, isDiagnosticOnly)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reauth_challenges_actor_op ON reauth_challenges(actorUserId, operationType)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_behavioral_signals_recorded ON behavioral_signals(recordedAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notification_history_supp_created ON notification_history(wasSuppressedBySettings, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_search_history_user_searched ON search_history(localUserId, searchedAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_discovery_feedback_recipe_type ON discovery_feedback(recipeId, actionType)")
      }
    }
  }
}
