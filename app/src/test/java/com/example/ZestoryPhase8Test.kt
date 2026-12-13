package com.example

import com.example.core.ai.config.AiOperatingMode
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.database.AutomationExecutionLogEntity
import com.example.core.database.CollaborationConflictEntity
import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.FoodSafetyAuditEntity
import com.example.core.database.FoodSafetyDao
import com.example.core.database.HouseholdActivityEntity
import com.example.core.database.HouseholdDao
import com.example.core.database.HouseholdEntity
import com.example.core.database.HouseholdInvitationEntity
import com.example.core.database.HouseholdMemberEntity
import com.example.core.database.HouseholdNotificationEntity
import com.example.core.database.InventoryAlertEntity
import com.example.core.database.InventoryAutomationRuleEntity
import com.example.core.database.InventoryBatchEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.InventoryEventEntity
import com.example.core.database.InventorySavedViewEntity
import com.example.core.database.InventoryV2Dao
import com.example.core.database.KitchenTaskEntity
import com.example.core.database.LeftoverRecordEntity
import com.example.core.database.MealPlanEntryEntity
import com.example.core.database.MealPrepSessionEntity
import com.example.core.database.PlanningDao
import com.example.core.database.ProductIdentityEntity
import com.example.core.database.PurchaseRecordEntity
import com.example.core.database.RecallVerificationEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.ShoppingDao
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.database.StorageLocationEntity
import com.example.core.database.SyncOutboxEntity
import com.example.core.database.WasteRecordEntity
import com.example.core.database.WorkflowAuditEntity
import com.example.core.household.LocalOfflineCollaborationBackend
import com.example.core.inventory.DefaultLabelExtractionAdapter
import com.example.core.inventory.InventoryAlertAndAutomationEngine
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.model.AllergyOption
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.DateConfidenceTier
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.FoodRecallNotice
import com.example.core.model.FreshnessObservationTag
import com.example.core.model.IngredientCategory
import com.example.core.model.InventoryAlert
import com.example.core.model.InventoryAlertPriority
import com.example.core.model.InventoryAlertType
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.LeftoverStorageMethod
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.RecallMatchConfidence
import com.example.core.model.RecallStatus
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.StorageLocation
import com.example.core.model.StorageLocationType
import com.example.core.model.UserPreferences
import com.example.core.model.WasteReason
import com.example.core.model.WasteRecommendationType
import com.example.core.safety.DemoSimulatedFoodRecallProvider
import com.example.core.safety.FoodFreshnessAssessmentEngine
import com.example.core.safety.FoodRecallMatchingEngine
import com.example.core.safety.FoodSafetyReferenceCatalog
import com.example.core.safety.FoodWasteAndRecommendationEngine
import com.example.core.safety.UnconfiguredFoodRecallProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Phase8FakeFoodSafetyDao : FoodSafetyDao {
  private val wasteFlow = MutableStateFlow<List<WasteRecordEntity>>(emptyList())
  private val leftoversFlow = MutableStateFlow<List<LeftoverRecordEntity>>(emptyList())
  private val recallsFlow = MutableStateFlow<List<RecallVerificationEntity>>(emptyList())
  private val auditsFlow = MutableStateFlow<List<FoodSafetyAuditEntity>>(emptyList())

  override fun observeWasteRecords(): Flow<List<WasteRecordEntity>> = wasteFlow
  override suspend fun getWasteRecordsOnce(): List<WasteRecordEntity> = wasteFlow.value
  override suspend fun upsertWasteRecord(record: WasteRecordEntity) {
    wasteFlow.value = wasteFlow.value.filterNot { it.id == record.id } + record
  }
  override suspend fun deleteWasteRecord(id: String) {
    wasteFlow.value = wasteFlow.value.filterNot { it.id == id }
  }

  override fun observeLeftovers(): Flow<List<LeftoverRecordEntity>> = leftoversFlow
  override suspend fun getLeftoversOnce(): List<LeftoverRecordEntity> = leftoversFlow.value
  override suspend fun getLeftoverById(id: String): LeftoverRecordEntity? =
    leftoversFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertLeftover(record: LeftoverRecordEntity) {
    leftoversFlow.value = leftoversFlow.value.filterNot { it.id == record.id } + record
  }
  override suspend fun deleteLeftover(id: String) {
    leftoversFlow.value = leftoversFlow.value.filterNot { it.id == id }
  }

  override fun observeRecallVerifications(): Flow<List<RecallVerificationEntity>> = recallsFlow
  override suspend fun getRecallVerificationsOnce(): List<RecallVerificationEntity> = recallsFlow.value
  override suspend fun findRecallVerification(batchId: String, recallId: String): RecallVerificationEntity? =
    recallsFlow.value.firstOrNull { it.batchId == batchId && it.recallId == recallId }
  override suspend fun upsertRecallVerification(record: RecallVerificationEntity) {
    recallsFlow.value = recallsFlow.value.filterNot { it.id == record.id } + record
  }

  override fun observeSafetyAuditLogs(): Flow<List<FoodSafetyAuditEntity>> = auditsFlow
  override suspend fun insertSafetyAudit(entry: FoodSafetyAuditEntity) {
    auditsFlow.value = listOf(entry) + auditsFlow.value
  }
}

private class Phase8FakeInventoryDao : InventoryV2Dao {
  private val storageFlow = MutableStateFlow<List<StorageLocationEntity>>(emptyList())
  private val productsFlow = MutableStateFlow<List<ProductIdentityEntity>>(emptyList())
  private val entriesFlow = MutableStateFlow<List<InventoryEntryEntity>>(emptyList())
  private val batchesFlow = MutableStateFlow<List<InventoryBatchEntity>>(emptyList())
  private val eventsFlow = MutableStateFlow<List<InventoryEventEntity>>(emptyList())
  private val purchasesFlow = MutableStateFlow<List<PurchaseRecordEntity>>(emptyList())
  private val alertsFlow = MutableStateFlow<List<InventoryAlertEntity>>(emptyList())
  private val rulesFlow = MutableStateFlow<List<InventoryAutomationRuleEntity>>(emptyList())
  private val logsFlow = MutableStateFlow<List<AutomationExecutionLogEntity>>(emptyList())
  private val viewsFlow = MutableStateFlow<List<InventorySavedViewEntity>>(emptyList())

  override fun observeStorageLocations(): Flow<List<StorageLocationEntity>> = storageFlow
  override suspend fun getStorageLocationsOnce(): List<StorageLocationEntity> = storageFlow.value
  override suspend fun upsertStorageLocation(location: StorageLocationEntity) {
    storageFlow.value = storageFlow.value.filterNot { it.id == location.id } + location
  }
  override suspend fun deleteCustomStorageLocation(id: String) {
    storageFlow.value = storageFlow.value.filterNot { it.id == id && !it.isDefault }
  }
  override fun observeProducts(): Flow<List<ProductIdentityEntity>> = productsFlow
  override suspend fun findProductByBarcode(barcode: String): ProductIdentityEntity? =
    productsFlow.value.firstOrNull { it.barcode == barcode }
  override suspend fun upsertProduct(product: ProductIdentityEntity) {
    productsFlow.value = productsFlow.value.filterNot { it.productId == product.productId } + product
  }
  override fun observeEntries(): Flow<List<InventoryEntryEntity>> = entriesFlow
  override suspend fun getEntriesOnce(): List<InventoryEntryEntity> = entriesFlow.value
  override suspend fun findActiveEntryByCanonicalKey(canonicalKey: String): InventoryEntryEntity? =
    entriesFlow.value.firstOrNull { it.canonicalKey == canonicalKey && !it.isArchived }
  override suspend fun getEntryById(id: String): InventoryEntryEntity? =
    entriesFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertEntry(entry: InventoryEntryEntity) {
    entriesFlow.value = entriesFlow.value.filterNot { it.id == entry.id } + entry
  }
  override suspend fun deleteEntry(id: String) { entriesFlow.value = entriesFlow.value.filterNot { it.id == id } }
  override fun observeBatches(): Flow<List<InventoryBatchEntity>> = batchesFlow
  override suspend fun getBatchesForItem(itemId: String): List<InventoryBatchEntity> =
    batchesFlow.value.filter { it.inventoryItemId == itemId }.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }
  override suspend fun getBatchById(batchId: String): InventoryBatchEntity? =
    batchesFlow.value.firstOrNull { it.id == batchId }
  override suspend fun upsertBatch(batch: InventoryBatchEntity) {
    batchesFlow.value = batchesFlow.value.filterNot { it.id == batch.id } + batch
  }
  override suspend fun deleteBatch(batchId: String) { batchesFlow.value = batchesFlow.value.filterNot { it.id == batchId } }
  override suspend fun deleteBatchesForItem(itemId: String) {
    batchesFlow.value = batchesFlow.value.filterNot { it.inventoryItemId == itemId }
  }
  override fun observeEvents(): Flow<List<InventoryEventEntity>> = eventsFlow
  override suspend fun getEventById(eventId: String): InventoryEventEntity? =
    eventsFlow.value.firstOrNull { it.id == eventId }
  override suspend fun upsertEvent(event: InventoryEventEntity) {
    eventsFlow.value = eventsFlow.value.filterNot { it.id == event.id } + event
  }
  override fun observePurchaseRecords(): Flow<List<PurchaseRecordEntity>> = purchasesFlow
  override suspend fun upsertPurchaseRecord(record: PurchaseRecordEntity) {
    purchasesFlow.value = purchasesFlow.value.filterNot { it.id == record.id } + record
  }
  override fun observeAlerts(): Flow<List<InventoryAlertEntity>> = alertsFlow
  override suspend fun upsertAlert(alert: InventoryAlertEntity) {
    alertsFlow.value = alertsFlow.value.filterNot { it.id == alert.id } + alert
  }
  override suspend fun deleteAlert(id: String) { alertsFlow.value = alertsFlow.value.filterNot { it.id == id } }
  override fun observeAutomationRules(): Flow<List<InventoryAutomationRuleEntity>> = rulesFlow
  override suspend fun getAutomationRulesOnce(): List<InventoryAutomationRuleEntity> = rulesFlow.value
  override suspend fun upsertAutomationRule(rule: InventoryAutomationRuleEntity) {
    rulesFlow.value = rulesFlow.value.filterNot { it.id == rule.id } + rule
  }
  override fun observeAutomationLogs(): Flow<List<AutomationExecutionLogEntity>> = logsFlow
  override suspend fun insertAutomationLog(log: AutomationExecutionLogEntity) {
    logsFlow.value = listOf(log) + logsFlow.value
  }
  override fun observeSavedViews(): Flow<List<InventorySavedViewEntity>> = viewsFlow
  override suspend fun upsertSavedView(view: InventorySavedViewEntity) {
    viewsFlow.value = viewsFlow.value.filterNot { it.id == view.id } + view
  }
  override suspend fun deleteSavedView(id: String) { viewsFlow.value = viewsFlow.value.filterNot { it.id == id } }
  override suspend fun clearAllEntries() { entriesFlow.value = emptyList() }
  override suspend fun clearAllBatches() { batchesFlow.value = emptyList() }
  override suspend fun clearAllEvents() { eventsFlow.value = emptyList() }
  override suspend fun clearAllPurchases() { purchasesFlow.value = emptyList() }
  override suspend fun clearAllAlerts() { alertsFlow.value = emptyList() }
}

private class Phase8FakePlanningDao : PlanningDao {
  private val entriesFlow = MutableStateFlow<List<MealPlanEntryEntity>>(emptyList())
  private val tasksFlow = MutableStateFlow<List<KitchenTaskEntity>>(emptyList())
  private val sessionsFlow = MutableStateFlow<List<MealPrepSessionEntity>>(emptyList())
  private val auditFlow = MutableStateFlow<List<WorkflowAuditEntity>>(emptyList())

  override fun observeMealPlanEntries(): Flow<List<MealPlanEntryEntity>> = entriesFlow
  override suspend fun getMealPlanEntriesOnce(): List<MealPlanEntryEntity> = entriesFlow.value
  override suspend fun getMealPlanEntryById(id: String): MealPlanEntryEntity? =
    entriesFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertMealPlanEntry(entry: MealPlanEntryEntity) {
    entriesFlow.value = entriesFlow.value.filterNot { it.id == entry.id } + entry
  }
  override suspend fun upsertMealPlanEntries(entries: List<MealPlanEntryEntity>) {
    val ids = entries.map { it.id }.toSet()
    entriesFlow.value = entriesFlow.value.filterNot { it.id in ids } + entries
  }
  override suspend fun deleteMealPlanEntry(id: String) {
    entriesFlow.value = entriesFlow.value.filterNot { it.id == id }
  }
  override fun observeKitchenTasks(): Flow<List<KitchenTaskEntity>> = tasksFlow
  override suspend fun getKitchenTaskById(id: String): KitchenTaskEntity? =
    tasksFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertKitchenTask(task: KitchenTaskEntity) {
    tasksFlow.value = tasksFlow.value.filterNot { it.id == task.id } + task
  }
  override suspend fun deleteKitchenTask(id: String) { tasksFlow.value = tasksFlow.value.filterNot { it.id == id } }
  override fun observeMealPrepSessions(): Flow<List<MealPrepSessionEntity>> = sessionsFlow
  override suspend fun getMealPrepSessionById(id: String): MealPrepSessionEntity? =
    sessionsFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertMealPrepSession(session: MealPrepSessionEntity) {
    sessionsFlow.value = sessionsFlow.value.filterNot { it.id == session.id } + session
  }
  override suspend fun deleteMealPrepSession(id: String) {
    sessionsFlow.value = sessionsFlow.value.filterNot { it.id == id }
  }
  override fun observeWorkflowAuditLogs(): Flow<List<WorkflowAuditEntity>> = auditFlow
  override suspend fun getWorkflowAuditById(id: String): WorkflowAuditEntity? =
    auditFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertWorkflowAudit(entry: WorkflowAuditEntity) {
    auditFlow.value = auditFlow.value.filterNot { it.id == entry.id } + entry
  }
}

private class Phase8FakeHouseholdDao : HouseholdDao {
  private val householdsFlow = MutableStateFlow<List<HouseholdEntity>>(emptyList())
  private val membersFlow = MutableStateFlow<List<HouseholdMemberEntity>>(emptyList())
  private val invitationsFlow = MutableStateFlow<List<HouseholdInvitationEntity>>(emptyList())
  private val activityFlow = MutableStateFlow<List<HouseholdActivityEntity>>(emptyList())
  private val notificationsFlow = MutableStateFlow<List<HouseholdNotificationEntity>>(emptyList())
  private val conflictsFlow = MutableStateFlow<List<CollaborationConflictEntity>>(emptyList())
  private val outboxFlow = MutableStateFlow<List<SyncOutboxEntity>>(emptyList())

  override fun observeHouseholds(): Flow<List<HouseholdEntity>> = householdsFlow
  override suspend fun getHouseholdsOnce(): List<HouseholdEntity> = householdsFlow.value
  override suspend fun getHouseholdById(householdId: String): HouseholdEntity? =
    householdsFlow.value.firstOrNull { it.id == householdId }
  override suspend fun upsertHousehold(entity: HouseholdEntity) {
    householdsFlow.value = householdsFlow.value.filterNot { it.id == entity.id } + entity
  }
  override suspend fun markHouseholdDeleted(householdId: String, updatedAt: Long) {}
  override fun observeMembers(householdId: String): Flow<List<HouseholdMemberEntity>> =
    membersFlow.map { list -> list.filter { it.householdId == householdId } }
  override fun observeAllMembers(): Flow<List<HouseholdMemberEntity>> = membersFlow
  override suspend fun getMembersOnce(householdId: String): List<HouseholdMemberEntity> =
    membersFlow.value.filter { it.householdId == householdId }
  override suspend fun getMemberById(memberId: String): HouseholdMemberEntity? =
    membersFlow.value.firstOrNull { it.id == memberId }
  override suspend fun findMemberByUserInHousehold(householdId: String, userId: String): HouseholdMemberEntity? =
    membersFlow.value.firstOrNull { it.householdId == householdId && it.userId == userId }
  override suspend fun upsertMember(member: HouseholdMemberEntity) {
    membersFlow.value = membersFlow.value.filterNot { it.id == member.id } + member
  }
  override fun observeInvitationsForHousehold(householdId: String): Flow<List<HouseholdInvitationEntity>> =
    invitationsFlow.map { list -> list.filter { it.householdId == householdId } }
  override fun observeAllInvitations(): Flow<List<HouseholdInvitationEntity>> = invitationsFlow
  override suspend fun getInvitationById(invitationId: String): HouseholdInvitationEntity? =
    invitationsFlow.value.firstOrNull { it.id == invitationId }
  override suspend fun findInvitationByCode(code: String): HouseholdInvitationEntity? =
    invitationsFlow.value.firstOrNull { it.inviteCode == code }
  override suspend fun getInvitationsForHouseholdOnce(householdId: String): List<HouseholdInvitationEntity> =
    invitationsFlow.value.filter { it.householdId == householdId }
  override suspend fun upsertInvitation(invitation: HouseholdInvitationEntity) {
    invitationsFlow.value = invitationsFlow.value.filterNot { it.id == invitation.id } + invitation
  }
  override fun observeActivityForHousehold(householdId: String): Flow<List<HouseholdActivityEntity>> = activityFlow
  override suspend fun getActivityForHouseholdOnce(householdId: String): List<HouseholdActivityEntity> = activityFlow.value
  override suspend fun insertActivity(entry: HouseholdActivityEntity) {
    activityFlow.value = activityFlow.value + entry
  }
  override suspend fun markActivityRead(entryId: String) {}
  override suspend fun markAllActivityRead(householdId: String) {}
  override fun observeNotificationsForHousehold(householdId: String): Flow<List<HouseholdNotificationEntity>> = notificationsFlow
  override fun observeAllNotifications(): Flow<List<HouseholdNotificationEntity>> = notificationsFlow
  override suspend fun findLatestNotificationByDedup(dedupKey: String): HouseholdNotificationEntity? = null
  override suspend fun insertNotification(notification: HouseholdNotificationEntity) {}
  override suspend fun markNotificationRead(notificationId: String) {}
  override fun observeConflicts(householdId: String): Flow<List<CollaborationConflictEntity>> = conflictsFlow
  override suspend fun getConflictById(conflictId: String): CollaborationConflictEntity? = null
  override suspend fun upsertConflict(conflict: CollaborationConflictEntity) {}
  override fun observeOutboxForHousehold(householdId: String): Flow<List<SyncOutboxEntity>> = outboxFlow
  override fun observeAllOutbox(): Flow<List<SyncOutboxEntity>> = outboxFlow
  override suspend fun getPendingOutboxOnce(householdId: String): List<SyncOutboxEntity> = emptyList()
  override suspend fun findOutboxByOperationKey(operationKey: String): SyncOutboxEntity? = null
  override suspend fun upsertOutboxOp(op: SyncOutboxEntity) {}
}

private class Phase8FakeShoppingDao : ShoppingDao {
  override fun observeLists(): Flow<List<ShoppingListEntity>> = MutableStateFlow(emptyList())
  override suspend fun getListById(listId: String): ShoppingListEntity? = null
  override suspend fun insertList(list: ShoppingListEntity) {}
  override suspend fun renameList(listId: String, name: String, updatedAt: Long) {}
  override suspend fun setListArchived(listId: String, archived: Boolean, updatedAt: Long) {}
  override suspend fun updateListDetails(listId: String, budget: Double?, notes: String, updatedAt: Long) {}
  override suspend fun deleteList(listId: String) {}
  override fun observeItemsForList(listId: String): Flow<List<ShoppingItemEntity>> = MutableStateFlow(emptyList())
  override suspend fun getItemsForListOnce(listId: String): List<ShoppingItemEntity> = emptyList()
  override fun observeAllItems(): Flow<List<ShoppingItemEntity>> = MutableStateFlow(emptyList())
  override suspend fun findByKeyInList(listId: String, normalizedKey: String): ShoppingItemEntity? = null
  override suspend fun findAllByKeyInList(listId: String, normalizedKey: String): List<ShoppingItemEntity> = emptyList()
  override suspend fun upsertItem(item: ShoppingItemEntity) {}
  override suspend fun upsertItems(items: List<ShoppingItemEntity>) {}
  override suspend fun updateItem(item: ShoppingItemEntity) {}
  override suspend fun deleteItem(itemId: String) {}
  override suspend fun clearCheckedInList(listId: String) {}
  override suspend fun deleteItemsInList(listId: String) {}
}

private class Phase8FakeSavedRecipeDao : SavedRecipeDao {
  override fun observeSavedRecipeIds(): Flow<List<String>> = MutableStateFlow(emptyList())
  override fun observeIsSaved(recipeId: String): Flow<Boolean> = MutableStateFlow(false)
  override suspend fun insertSaved(entity: SavedRecipeEntity) {}
  override suspend fun deleteSaved(recipeId: String) {}
  override fun observeCollections(): Flow<List<RecipeCollectionEntity>> = MutableStateFlow(emptyList())
  override suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity? = null
  override suspend fun insertCollection(entity: RecipeCollectionEntity) {}
  override suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long) {}
  override suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long) {}
  override suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long) {}
  override suspend fun deleteCollection(collectionId: String) {}
  override fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>> = MutableStateFlow(emptyList())
  override suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef> = emptyList()
  override suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef) {}
  override suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {}
  override suspend fun clearCollectionRefs(collectionId: String) {}
}

class ZestoryPhase8Test {

  private val oneDayMs = 86_400_000L
  private val nowMs = 1_765_000_000_000L

  private val fridgeLoc = StorageLocation("loc_fridge", "Main Fridge", StorageLocationType.REFRIGERATOR, isDefault = true)
  private val freezerLoc = StorageLocation("loc_freezer", "Freezer", StorageLocationType.FREEZER, isDefault = true)
  private val pantryLoc = StorageLocation("loc_pantry", "Pantry", StorageLocationType.PANTRY, isDefault = true)

  private fun createSafetyHarness(): Triple<InventoryRepository, FoodSafetyRepository, PlanningRepository> {
    val invDao = Phase8FakeInventoryDao()
    val fsDao = Phase8FakeFoodSafetyDao()
    val planDao = Phase8FakePlanningDao()
    val hhDao = Phase8FakeHouseholdDao()
    val hhRepo = HouseholdRepository(
      householdDao = hhDao,
      inventoryV2Dao = invDao,
      shoppingDao = Phase8FakeShoppingDao(),
      planningDao = planDao,
      savedRecipeDao = Phase8FakeSavedRecipeDao(),
      backend = LocalOfflineCollaborationBackend(),
    )
    val invRepo = InventoryRepository(invDao, hhRepo)
    val fsRepo = FoodSafetyRepository(fsDao, invRepo, hhRepo)
    val planRepo = PlanningRepository(planDao, hhRepo)
    return Triple(invRepo, fsRepo, planRepo)
  }

  private fun recipeFixture(
    id: String,
    title: String,
    ingredients: List<RecipeIngredient>,
    dietaryTags: List<DietaryTag> = emptyList(),
  ) = Recipe(
    id = id,
    title = title,
    subtitle = "Test recipe $title",
    cuisine = "Test",
    mealType = MealType.DINNER,
    cookMinutes = 15,
    prepMinutes = 10,
    defaultServings = 2,
    difficulty = RecipeDifficulty.EASY,
    dietaryTags = dietaryTags,
    imageRes = 0,
    ingredients = ingredients,
    steps = listOf(RecipeStep(1, "Prep", "Prepare ingredients cleanly.", 300)),
    nutritionEstimate = NutritionEstimate(350, 20, 30, 12),
  )

  @Test
  fun freshnessEngine_separatesDateSources_andEnforcesUseByVsBestBeforeAndSafetyGuardrails() {
    // 1. Past Use-By date (printed label) -> PAST_DATE with safety-critical warning
    val pastUseByBatch = InventoryPackageBatch(
      id = "b_useby",
      inventoryItemId = "i_chicken",
      quantity = 500.0,
      unit = "g",
      storageLocationId = fridgeLoc.id,
      useByDateMillis = nowMs - 2 * oneDayMs,
      useByDateSource = ExpiryDateSource.PRINTED_LABEL,
    )
    val useByAssessed = FoodFreshnessAssessmentEngine.assessBatch(
      itemName = "Chicken Breast",
      category = InventoryCategory.MEAT,
      batch = pastUseByBatch,
      storageLocation = fridgeLoc,
      nowMs = nowMs,
    )
    assertEquals(AssessedFreshnessStatus.PAST_DATE, useByAssessed.assessedStatus)
    assertEquals(DateConfidenceTier.HIGH_PRINTED_VERIFIED, useByAssessed.dateConfidence)
    assertTrue(useByAssessed.recommendedAction.contains("Use-By", ignoreCase = true))

    // 2. Past Best-Before quality date -> explains quality vs safety distinction explicitly
    val pastBestBeforeBatch = InventoryPackageBatch(
      id = "b_bb",
      inventoryItemId = "i_oats",
      quantity = 400.0,
      unit = "g",
      storageLocationId = pantryLoc.id,
      bestBeforeDateMillis = nowMs - 3 * oneDayMs,
      bestBeforeDateSource = ExpiryDateSource.PRINTED_LABEL,
    )
    val bbAssessed = FoodFreshnessAssessmentEngine.assessBatch(
      itemName = "Rolled Oats",
      category = InventoryCategory.GRAINS,
      batch = pastBestBeforeBatch,
      storageLocation = pantryLoc,
      nowMs = nowMs,
    )
    assertEquals(AssessedFreshnessStatus.PAST_DATE, bbAssessed.assessedStatus)
    assertTrue(bbAssessed.recommendedAction.contains("Best-Before", ignoreCase = true))
    assertTrue(bbAssessed.recommendedAction.contains("does not automatically mean unsafe", ignoreCase = true))

    // 3. Adverse observation -> NEEDS_INSPECTION and never recommend tasting
    val moldyBatch = InventoryPackageBatch(
      id = "b_mold",
      inventoryItemId = "i_berries",
      quantity = 200.0,
      unit = "g",
      storageLocationId = fridgeLoc.id,
      useByDateMillis = nowMs + 4 * oneDayMs,
      useByDateSource = ExpiryDateSource.PRINTED_LABEL,
      userObservationTags = listOf(FreshnessObservationTag.MOLD_OR_SLIME.name),
    )
    val moldAssessed = FoodFreshnessAssessmentEngine.assessBatch(
      itemName = "Strawberries",
      category = InventoryCategory.FRUITS,
      batch = moldyBatch,
      storageLocation = fridgeLoc,
      nowMs = nowMs,
    )
    assertEquals(AssessedFreshnessStatus.NEEDS_INSPECTION, moldAssessed.assessedStatus)
    assertTrue(moldAssessed.recommendedAction.contains("Do not taste", ignoreCase = true))

    // 4. Perishable meat stored in Pantry -> NEEDS_INSPECTION
    val warmMeatBatch = InventoryPackageBatch(
      id = "b_warm_meat",
      inventoryItemId = "i_fish",
      quantity = 300.0,
      unit = "g",
      storageLocationId = pantryLoc.id,
    )
    val warmAssessed = FoodFreshnessAssessmentEngine.assessBatch(
      itemName = "Salmon Fillet",
      category = InventoryCategory.SEAFOOD,
      batch = warmMeatBatch,
      storageLocation = pantryLoc,
      nowMs = nowMs,
    )
    assertEquals(AssessedFreshnessStatus.NEEDS_INSPECTION, warmAssessed.assessedStatus)
    assertTrue(warmAssessed.contributingFactors.any { it.contains("cold storage", ignoreCase = true) })

    // 5. AI-extracted date stays unconfirmed -> FRESHNESS_UNCERTAIN
    val aiExtractedBatch = InventoryPackageBatch(
      id = "b_ai",
      inventoryItemId = "i_milk",
      quantity = 1.0,
      unit = "L",
      storageLocationId = fridgeLoc.id,
      expiryDateMillis = nowMs + 5 * oneDayMs,
      expiryDateSource = ExpiryDateSource.AI_EXTRACTED,
    )
    val aiAssessed = FoodFreshnessAssessmentEngine.assessBatch(
      itemName = "Whole Milk",
      category = InventoryCategory.DAIRY,
      batch = aiExtractedBatch,
      storageLocation = fridgeLoc,
      nowMs = nowMs,
    )
    assertEquals(DateConfidenceTier.AI_EXTRACTED_UNCONFIRMED, aiAssessed.dateConfidence)
    assertEquals(AssessedFreshnessStatus.FRESHNESS_UNCERTAIN, aiAssessed.assessedStatus)

    // 6. Estimated freshness window NEVER masquerades as verified expiry
    val estimatedBatch = InventoryPackageBatch(
      id = "b_est",
      inventoryItemId = "i_spinach",
      quantity = 150.0,
      unit = "g",
      storageLocationId = fridgeLoc.id,
      purchaseDateMillis = nowMs - 2 * oneDayMs,
      estimatedFreshnessWindowDays = 5,
    )
    val estAssessed = FoodFreshnessAssessmentEngine.assessBatch(
      itemName = "Baby Spinach",
      category = InventoryCategory.VEGETABLES,
      batch = estimatedBatch,
      storageLocation = fridgeLoc,
      nowMs = nowMs,
    )
    assertTrue(estAssessed.isEstimatedWindowOnly)
    assertEquals(DateConfidenceTier.ESTIMATED_GUIDANCE, estAssessed.dateConfidence)
    assertTrue(estAssessed.missingOrInconsistentNote?.contains("not a verified expiry date", ignoreCase = true) == true)
  }

  @Test
  fun foodSafetyReferenceCatalog_includesAttributionDatesAndCrossContaminationGuidance() {
    assertTrue(FoodSafetyReferenceCatalog.entries.isNotEmpty())
    FoodSafetyReferenceCatalog.entries.forEach { entry ->
      assertTrue(entry.sourceAttribution.isNotBlank())
      assertTrue(entry.lastReviewedDate.isNotBlank())
      assertTrue(entry.crossContaminationNote.isNotBlank())
      assertTrue(entry.isStaticBundledReference)
    }
    val meatRef = FoodSafetyReferenceCatalog.referenceForCategory(InventoryCategory.MEAT)
    assertTrue(meatRef.crossContaminationNote.contains("below", ignoreCase = true))
    assertTrue(FoodSafetyReferenceCatalog.regionGuidanceNote("GB").contains("Food Standards Agency"))
    assertTrue(FoodSafetyReferenceCatalog.regionGuidanceNote("EU").contains("EFSA"))
  }

  @Test
  fun alertEngine_generatesInspectionMissingDateFrozenAndRespectsDismissalAndQuietHours() {
    val item = InventoryItem(
      id = "item_alerts",
      canonicalKey = "spinach",
      displayName = "Fresh Spinach",
      category = InventoryCategory.VEGETABLES,
      primaryStorageId = fridgeLoc.id,
      batches = listOf(
        InventoryPackageBatch(
          id = "b_moldy",
          inventoryItemId = "item_alerts",
          quantity = 1.0,
          unit = "bag",
          storageLocationId = fridgeLoc.id,
          userObservationTags = listOf(FreshnessObservationTag.UNUSUAL_ODOR.name),
        ),
        InventoryPackageBatch(
          id = "b_frozen_old",
          inventoryItemId = "item_alerts",
          quantity = 2.0,
          unit = "bags",
          storageLocationId = freezerLoc.id,
          storageDateMillis = nowMs - 75 * oneDayMs,
        ),
      ),
    )

    val prefs = InventoryNotificationPreferences(
      expiryAlertsEnabled = true,
      storageReviewAlertsEnabled = true,
      quietHoursEnabled = false,
      alertDaysBeforeExpiry = 3,
    )
    val alerts = InventoryAlertAndAutomationEngine.evaluateAlerts(
      inventory = listOf(item),
      existingAlerts = emptyList(),
      prefs = prefs,
      nowMs = nowMs,
      storageLocations = listOf(fridgeLoc, freezerLoc, pantryLoc),
    )
    assertTrue(alerts.any { it.type == InventoryAlertType.INSPECTION_REQUIRED && it.batchId == "b_moldy" })
    assertTrue(alerts.any { it.type == InventoryAlertType.FROZEN_TRACKING && it.batchId == "b_frozen_old" })

    // Dismissed alert must stay suppressed across re-evaluation
    val dismissed = alerts.first { it.type == InventoryAlertType.INSPECTION_REQUIRED }.copy(isDismissed = true)
    val reEvaluated = InventoryAlertAndAutomationEngine.evaluateAlerts(
      inventory = listOf(item),
      existingAlerts = listOf(dismissed),
      prefs = prefs,
      nowMs = nowMs,
      storageLocations = listOf(fridgeLoc, freezerLoc, pantryLoc),
    )
    assertFalse(reEvaluated.any { it.dedupKey == dismissed.dedupKey })

    // Snoozed alert remains suppressed until snoozedUntilMillis passes
    val snoozedAlert = InventoryAlert(
      id = "alert_frozen_review:b_frozen_old",
      dedupKey = "frozen_review:b_frozen_old",
      type = InventoryAlertType.FROZEN_TRACKING,
      priority = InventoryAlertPriority.LOW,
      title = "Snoozed",
      message = "Snoozed",
      inventoryItemId = item.id,
      batchId = "b_frozen_old",
      snoozedUntilMillis = nowMs + oneDayMs,
    )
    val whileSnoozed = InventoryAlertAndAutomationEngine.evaluateAlerts(
      inventory = listOf(item),
      existingAlerts = listOf(snoozedAlert),
      prefs = prefs,
      nowMs = nowMs,
      storageLocations = listOf(fridgeLoc, freezerLoc, pantryLoc),
    )
    assertFalse(whileSnoozed.any { it.dedupKey == "frozen_review:b_frozen_old" })
  }

  @Test
  fun wasteAnalyticsAndRecommendations_honorAllergiesDietsHazardBlockAndMeasuredLosses() = runBlocking {
    val (invRepo, fsRepo, _) = createSafetyHarness()

    // Save three active ingredients: Bell Pepper (healthy Use-Soon), Cherry Tomatoes (partially spoiled/wasted), Heavy Cream (past Use-By hazard)
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "s_pepper",
          displayName = "Red Bell Pepper",
          canonicalKey = "bell pepper",
          category = InventoryCategory.VEGETABLES,
          quantity = 2.0,
          unit = "pcs",
          storageLocationId = fridgeLoc.id,
          useByDateMillis = nowMs + 1 * oneDayMs,
          useByDateSource = ExpiryDateSource.PRINTED_LABEL,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        ),
        StagedInventoryCandidate(
          tempId = "s_tomato",
          displayName = "Cherry Tomatoes",
          canonicalKey = "tomato",
          category = InventoryCategory.VEGETABLES,
          quantity = 300.0,
          unit = "g",
          storageLocationId = fridgeLoc.id,
          useByDateMillis = nowMs + 1 * oneDayMs,
          useByDateSource = ExpiryDateSource.PRINTED_LABEL,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        ),
        StagedInventoryCandidate(
          tempId = "s_old_cream",
          displayName = "Heavy Cream",
          canonicalKey = "cream",
          category = InventoryCategory.DAIRY,
          quantity = 200.0,
          unit = "ml",
          storageLocationId = fridgeLoc.id,
          useByDateMillis = nowMs - 2 * oneDayMs,
          useByDateSource = ExpiryDateSource.PRINTED_LABEL,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        ),
      ),
    )
    val inventory = invRepo.items.first()
    val tomatoItem = inventory.first { it.canonicalKey == "tomato" }
    val tomatoBatchId = tomatoItem.activeBatches.first().id

    // Record waste with explicit financial loss & another without price
    val outcome1 = fsRepo.recordConfirmedWasteDisposal(
      item = tomatoItem,
      batchId = tomatoBatchId,
      itemName = "Cherry Tomatoes",
      category = InventoryCategory.VEGETABLES,
      reason = WasteReason.SPOILED,
      disposedQuantity = 100.0,
      unit = "g",
      estimatedFinancialLoss = 2.50,
      currencySymbol = "$",
      deductFromBatch = true,
    )
    assertTrue(outcome1.success)
    // Verify batch stock was deducted to 200 g
    val updatedTomato = invRepo.items.first().first { it.id == tomatoItem.id }
    assertEquals(200.0, updatedTomato.activeBatches.first().quantity ?: 0.0, 0.01)

    // Repeat spoilage entry + unpriced purchase
    fsRepo.recordConfirmedWasteDisposal(
      item = null,
      batchId = null,
      itemName = "Cherry Tomatoes",
      category = InventoryCategory.VEGETABLES,
      reason = WasteReason.DISCARDED,
      disposedQuantity = 50.0,
      unit = "g",
      estimatedFinancialLoss = null,
      deductFromBatch = false,
    )
    val analytics = FoodWasteAndRecommendationEngine.computeAnalytics(
      wasteRecords = fsRepo.wasteRecords.first(),
      events = invRepo.events.first(),
      leftovers = emptyList(),
      purchases = listOf(
        PurchaseRecord(
          id = "p_1",
          storeName = "Market",
          purchaseDateMillis = nowMs,
          currencySymbol = "$",
          totalPaid = 10.0,
          source = InventoryInputSource.MANUAL_ENTRY,
          lineItems = listOf(
            PurchaseLineItem("l1", "spinach", "Spinach", InventoryCategory.VEGETABLES, 1.0, 1.0, "bag", unitPrice = 3.0),
          ),
        ),
      ),
    )
    assertEquals(2, analytics.totalConfirmedWasteRecords)
    assertEquals(2, analytics.avoidableWasteCount)
    assertEquals(2.50, analytics.measuredFinancialLossByCurrency["$"] ?: 0.0, 0.01)

    // Recipes: peanut-containing (MUST be blocked), expired cream & spoiled tomato (MUST NOT trigger), safe bell pepper (MUST appear)
    val peanutRecipe = recipeFixture(
      id = "r_peanut_pepper",
      title = "Peanut Pepper Stir-Fry",
      ingredients = listOf(
        RecipeIngredient("ing_p0", "Red Bell Pepper", "bell pepper", 1.0, "pcs", IngredientCategory.PRODUCE),
        RecipeIngredient("ing_p1", "Roasted Peanuts", "peanuts", 50.0, "g", IngredientCategory.PANTRY, allergenTags = listOf("PEANUTS")),
      ),
    )
    val creamRecipe = recipeFixture(
      id = "r_expired_cream",
      title = "Cream Pasta",
      ingredients = listOf(
        RecipeIngredient("ing_c1", "Heavy Cream", "cream", 150.0, "ml", IngredientCategory.DAIRY),
      ),
    )
    val spoiledTomatoRecipe = recipeFixture(
      id = "r_spoiled_tomato",
      title = "Tomato Bruschetta",
      ingredients = listOf(
        RecipeIngredient("ing_t1", "Cherry Tomatoes", "tomato", 150.0, "g", IngredientCategory.PRODUCE),
      ),
    )
    val safePepperRecipe = recipeFixture(
      id = "r_safe_pepper",
      title = "Roasted Bell Pepper Herb Bowl",
      ingredients = listOf(
        RecipeIngredient("ing_b2", "Red Bell Pepper", "bell pepper", 1.0, "pcs", IngredientCategory.PRODUCE),
      ),
      dietaryTags = listOf(DietaryTag.GLUTEN_FREE),
    )

    val recs = FoodWasteAndRecommendationEngine.generateRecommendations(
      inventory = invRepo.items.first(),
      leftovers = emptyList(),
      recipes = listOf(peanutRecipe, creamRecipe, spoiledTomatoRecipe, safePepperRecipe),
      mealPlanEntries = emptyList(),
      wasteRecords = fsRepo.wasteRecords.first(),
      storageLocations = listOf(fridgeLoc, freezerLoc, pantryLoc),
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = setOf(DietaryTag.GLUTEN_FREE),
      nowMs = nowMs,
    )
    assertFalse(recs.any { it.relatedRecipeId == "r_peanut_pepper" })
    assertFalse(recs.any { it.relatedRecipeId == "r_expired_cream" })
    assertFalse(recs.any { it.relatedRecipeId == "r_spoiled_tomato" })
    assertTrue(recs.any { it.relatedRecipeId == "r_safe_pepper" && it.type == WasteRecommendationType.PRIORITY_RECIPE })
    // 2 confirmed tomato disposals also triggers Buy Smaller Qty recommendation
    assertTrue(recs.any { it.type == WasteRecommendationType.SHOPPING_ADJUSTMENT })
  }

  @Test
  fun leftoverLifecycle_andMealPrepIntegration_trackReheatingConsumptionAndDisposal() = runBlocking {
    val (invRepo, fsRepo, planRepo) = createSafetyHarness()

    // Direct leftover logging, reheating, and partial serve
    val created = fsRepo.saveLeftoverRecord(
      title = "Roast Vegetable Lentil Soup",
      storageMethod = LeftoverStorageMethod.REFRIGERATED,
      containerInfo = "Shallow glass tub",
      servings = 4.0,
      qualityWindowDaysEstimate = 3,
    )
    assertTrue(created.isActive)
    assertNotNull(created.reviewByMillis)

    val afterServe = fsRepo.logLeftoverReheatingAndServe(
      leftoverId = created.id,
      servingsUsed = 1.5,
      reheatingMethod = "Stovetop simmering",
      temperatureConfirmed = true,
      notes = "Steaming throughout",
      actorName = "Maya",
    )
    assertNotNull(afterServe)
    assertEquals(2.5, afterServe!!.remainingServings, 0.01)
    assertEquals(1, afterServe.reheatingHistory.size)
    assertFalse(afterServe.isConfirmedConsumed)

    // Discard remaining 2.5 servings -> marks leftover discarded & writes waste record
    val discardOutcome = fsRepo.discardLeftoverWithReason(
      leftoverId = created.id,
      reason = WasteReason.EXPIRED_AND_DISCARDED,
      notes = "Exceeded 3-day quality window",
    )
    assertTrue(discardOutcome.success)
    val postDiscard = fsRepo.leftovers.first().first { it.id == created.id }
    assertTrue(postDiscard.isConfirmedDiscarded)
    assertFalse(postDiscard.isActive)
    assertEquals(1, fsRepo.wasteRecords.first().count { it.leftoverId == created.id })

    // Batch Meal Prep integration saves a structured leftover record too
    val soupRecipe = recipeFixture(
      id = "r_soup",
      title = "Herb Chickpea Soup",
      ingredients = emptyList(),
    )
    val session = planRepo.buildSessionPlan(
      title = "Sunday Batch Soup",
      scheduledDateKey = "2026-12-06",
      selectedRecipes = listOf(soupRecipe to 4),
      inventory = emptyList(),
    )
    val (_, addedCount) = planRepo.confirmMealPrepConsumptionAndSaveLeftovers(
      session = session,
      inventoryRepository = invRepo,
      recordLeftoverBatch = true,
      leftoverName = "Batch Herb Soup",
      leftoverQty = 3.0,
      leftoverUnit = "servings",
      leftoverStorageId = fridgeLoc.id,
      leftoverExpiryMillis = nowMs + 3 * oneDayMs,
      foodSafetyRepository = fsRepo,
    )
    assertEquals(1, addedCount)
    assertTrue(fsRepo.leftovers.first().any { it.title == "Batch Herb Soup" && it.isActive })
  }

  @Test
  fun packagedLabelAdapter_extractsSeparateUseByBestBeforeAndFreezingInstructions() = runBlocking {
    val adapter = DefaultLabelExtractionAdapter()
    val result = adapter.extractFromLabelTextOrImage(
      rawLabelHint = """
        Free-Range Chicken Broth
        Brand: Valley Kitchen
        Net: 1000 ml
        Ingredients: Chicken Stock, Sea Salt, Celery
        Contains: Celery
        Use By: 2026-12-18
        Best Before: 2026-12-22
        Open: Use within 3 days after opening
        Storage: Keep refrigerated below 4 C; suitable for home freezing
      """.trimIndent(),
      imageBytes = null,
      localeCode = "en_US",
    )
    assertNotNull(result)
    assertEquals("Free-Range Chicken Broth", result!!.productName.value)
    assertEquals("Valley Kitchen", result.brand.value)
    assertEquals("2026-12-18", result.useByDateText)
    assertEquals("2026-12-22", result.bestBeforeDateText)
    assertNotNull(result.useByDateMillis)
    assertNotNull(result.bestBeforeDateMillis)
    assertTrue(result.freezingInstructions?.contains("freez", ignoreCase = true) == true)
    assertTrue(result.openAfterInstructions?.contains("3 days", ignoreCase = true) == true)

    // Missing dates cleanly reported without inventing dates
    val missingDate = adapter.extractFromLabelTextOrImage(
      rawLabelHint = "Plain Crackers\nIngredients: Wheat Flour",
      imageBytes = null,
      localeCode = "en_US",
    )
    assertNotNull(missingDate)
    assertFalse(missingDate!!.expiryDateReadable)
    assertTrue(missingDate.unreadableSections.any { it.contains("missing", ignoreCase = true) })
  }

  @Test
  fun recallIntelligence_distinguishesOfflineUnconfiguredVsDemoFeedAndExactMatching() = runBlocking {
    val unconfigured = FoodRecallMatchingEngine.recallProviderForMode(AiOperatingMode.UNCONFIGURED)
    assertTrue(unconfigured is UnconfiguredFoodRecallProvider)
    assertFalse(unconfigured.isRealTimeMonitoring)
    assertTrue(unconfigured.fetchActiveRecallNotices("US").isEmpty())

    val demoProvider = FoodRecallMatchingEngine.recallProviderForMode(AiOperatingMode.DEMO_SIMULATED)
    assertTrue(demoProvider is DemoSimulatedFoodRecallProvider)
    assertFalse(demoProvider.isRealTimeMonitoring)
    val notices = demoProvider.fetchActiveRecallNotices("US")
    assertTrue(notices.isNotEmpty())
    assertTrue(notices.all { it.isSimulatedDemo })

    val matchingMilk = InventoryItem(
      id = "i_milk",
      canonicalKey = "milk",
      displayName = "Organic Whole Milk",
      category = InventoryCategory.DAIRY,
      batches = listOf(
        InventoryPackageBatch(
          id = "b_milk_exact",
          inventoryItemId = "i_milk",
          productBrand = "Demo Creamery",
          productName = "Organic Whole Milk",
          barcode = "004119601012",
          batchLabel = "LOT-DEMO-99",
          quantity = 1.0,
          unit = "L",
          storageLocationId = fridgeLoc.id,
        ),
      ),
    )
    val unrelatedApples = InventoryItem(
      id = "i_apples",
      canonicalKey = "apple",
      displayName = "Fuji Apples",
      category = InventoryCategory.FRUITS,
      batches = listOf(
        InventoryPackageBatch(
          id = "b_apple",
          inventoryItemId = "i_apples",
          quantity = 4.0,
          unit = "pcs",
          storageLocationId = pantryLoc.id,
        ),
      ),
    )

    val verifications = FoodRecallMatchingEngine.evaluateInventoryAgainstNotices(
      inventory = listOf(matchingMilk, unrelatedApples),
      notices = notices,
      existingVerifications = emptyList(),
      nowMs = nowMs,
    )
    assertEquals(1, verifications.size)
    assertEquals(RecallMatchConfidence.EXACT_BARCODE_LOT, verifications.first().matchConfidence)
    assertEquals(RecallStatus.POTENTIAL_MATCH_NEEDS_REVIEW, verifications.first().status)

    // Verify user dismissal persistence via FoodSafetyRepository
    val (invRepo, fsRepo, _) = createSafetyHarness()
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "s_milk",
          displayName = "Organic Whole Milk",
          canonicalKey = "milk",
          category = InventoryCategory.DAIRY,
          quantity = 1.0,
          unit = "L",
          storageLocationId = fridgeLoc.id,
          barcode = "004119601012",
          batchLabel = "LOT-DEMO-99",
          source = InventoryInputSource.BARCODE_SCAN,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        ),
      ),
    )
    val (_, found) = fsRepo.runRecallCheck(invRepo.items.first(), AiOperatingMode.DEMO_SIMULATED, "US")
    assertEquals(1, found.size)
    fsRepo.updateRecallVerificationStatus(
      record = found.first(),
      newStatus = RecallStatus.USER_DISMISSED_NOT_AFFECTED,
      memberName = "Maya",
      notes = "Confirmed carton printed LOT-999-SAFE",
    )
    val storedRecall = fsRepo.recallVerifications.first().first()
    assertEquals(RecallStatus.USER_DISMISSED_NOT_AFFECTED, storedRecall.status)
    assertEquals("Maya", storedRecall.verifiedByMemberName)
  }

  @Test
  fun householdRbac_blocksLimitedMemberFromConfirmingWasteDisposal() = runBlocking {
    val invDao = Phase8FakeInventoryDao()
    val fsDao = Phase8FakeFoodSafetyDao()
    val planDao = Phase8FakePlanningDao()
    val hhDao = Phase8FakeHouseholdDao()
    val hhRepo = HouseholdRepository(
      householdDao = hhDao,
      inventoryV2Dao = invDao,
      shoppingDao = Phase8FakeShoppingDao(),
      planningDao = planDao,
      savedRecipeDao = Phase8FakeSavedRecipeDao(),
      backend = LocalOfflineCollaborationBackend(),
    )
    val invRepo = InventoryRepository(invDao, hhRepo)
    val fsRepo = FoodSafetyRepository(fsDao, invRepo, hhRepo)

    val owner = UserPreferences(localUserId = "u_owner", preferredName = "Maya", isRegisteredAccount = true)
    val hh = hhRepo.createHousehold(name = "Shared Loft", description = "Loft", defaultServings = 4, userPrefs = owner).data!!

    val limitedInvite = hhRepo.createInvitation(
      householdId = hh.id,
      actorUserId = owner.localUserId,
      targetEmail = "sam@example.com",
      assignedRole = com.example.core.model.HouseholdRole.LIMITED_MEMBER,
      channel = com.example.core.model.InvitationChannel.INVITE_CODE,
    ).data!!
    val limitedUser = UserPreferences(localUserId = "u_limited", preferredName = "Guest Sam", isRegisteredAccount = true)
    hhRepo.acceptInvitationByCode(limitedInvite.inviteCode, limitedUser)

    val deniedOutcome = fsRepo.recordConfirmedWasteDisposal(
      item = null,
      batchId = null,
      itemName = "Milk",
      category = InventoryCategory.DAIRY,
      reason = WasteReason.SPOILED,
      disposedQuantity = 1.0,
      unit = "L",
      workspaceId = hh.id,
      actorUserId = limitedUser.localUserId,
      actorName = limitedUser.preferredName,
    )
    assertFalse(deniedOutcome.success)
    assertEquals(0, fsRepo.wasteRecords.first().size)
  }
}
