package com.example

import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.ShoppingRepository
import com.example.core.database.AutomationExecutionLogEntity
import com.example.core.database.CollaborationConflictEntity
import com.example.core.database.CollectionRecipeCrossRef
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
import com.example.core.database.MealPlanEntryEntity
import com.example.core.database.MealPrepSessionEntity
import com.example.core.database.PlanningDao
import com.example.core.database.ProductIdentityEntity
import com.example.core.database.PurchaseRecordEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.ShoppingDao
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.database.StorageLocationEntity
import com.example.core.database.SyncOutboxEntity
import com.example.core.database.WorkflowAuditEntity
import com.example.core.household.HouseholdIntelligenceEngine
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.household.HouseholdSyncAndConflictEngine
import com.example.core.household.LocalOfflineCollaborationBackend
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.model.AllergyOption
import com.example.core.model.ConflictResolutionStrategy
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.GuestMigrationResourceType
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdNotificationCategory
import com.example.core.model.HouseholdNotificationPrefs
import com.example.core.model.HouseholdRole
import com.example.core.model.IngredientCategory
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventorySyncState
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.InvitationChannel
import com.example.core.model.InvitationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.MealSlotType
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.SyncOutboxStatus
import com.example.core.model.TaskApprovalStatus
import com.example.core.model.TaskPriority
import com.example.core.model.UserPreferences
import java.util.Calendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Phase7FakeHouseholdDao : HouseholdDao {
  private val householdsFlow = MutableStateFlow<List<HouseholdEntity>>(emptyList())
  private val membersFlow = MutableStateFlow<List<HouseholdMemberEntity>>(emptyList())
  private val invitationsFlow = MutableStateFlow<List<HouseholdInvitationEntity>>(emptyList())
  private val activityFlow = MutableStateFlow<List<HouseholdActivityEntity>>(emptyList())
  private val notificationsFlow = MutableStateFlow<List<HouseholdNotificationEntity>>(emptyList())
  private val conflictsFlow = MutableStateFlow<List<CollaborationConflictEntity>>(emptyList())
  private val outboxFlow = MutableStateFlow<List<SyncOutboxEntity>>(emptyList())

  override fun observeHouseholds(): Flow<List<HouseholdEntity>> =
    householdsFlow.map { list -> list.filter { !it.isDeleted }.sortedByDescending { it.updatedAtMillis } }

  override suspend fun getHouseholdsOnce(): List<HouseholdEntity> =
    householdsFlow.value.filter { !it.isDeleted }

  override suspend fun getHouseholdById(householdId: String): HouseholdEntity? =
    householdsFlow.value.firstOrNull { it.id == householdId && !it.isDeleted }

  override suspend fun upsertHousehold(entity: HouseholdEntity) {
    householdsFlow.value = householdsFlow.value.filterNot { it.id == entity.id } + entity
  }

  override suspend fun markHouseholdDeleted(householdId: String, updatedAt: Long) {
    householdsFlow.value = householdsFlow.value.map {
      if (it.id == householdId) it.copy(isDeleted = true, updatedAtMillis = updatedAt) else it
    }
  }

  override fun observeMembers(householdId: String): Flow<List<HouseholdMemberEntity>> =
    membersFlow.map { list -> list.filter { it.householdId == householdId }.sortedBy { it.joinedAtMillis } }

  override fun observeAllMembers(): Flow<List<HouseholdMemberEntity>> =
    membersFlow.map { list -> list.sortedBy { it.joinedAtMillis } }

  override suspend fun getMembersOnce(householdId: String): List<HouseholdMemberEntity> =
    membersFlow.value.filter { it.householdId == householdId }.sortedBy { it.joinedAtMillis }

  override suspend fun getMemberById(memberId: String): HouseholdMemberEntity? =
    membersFlow.value.firstOrNull { it.id == memberId }

  override suspend fun findMemberByUserInHousehold(householdId: String, userId: String): HouseholdMemberEntity? =
    membersFlow.value.firstOrNull { it.householdId == householdId && it.userId == userId }

  override suspend fun upsertMember(member: HouseholdMemberEntity) {
    membersFlow.value = membersFlow.value.filterNot { it.id == member.id } + member
  }

  override fun observeInvitationsForHousehold(householdId: String): Flow<List<HouseholdInvitationEntity>> =
    invitationsFlow.map { list -> list.filter { it.householdId == householdId }.sortedByDescending { it.createdAtMillis } }

  override fun observeAllInvitations(): Flow<List<HouseholdInvitationEntity>> =
    invitationsFlow.map { list -> list.sortedByDescending { it.createdAtMillis } }

  override suspend fun getInvitationById(invitationId: String): HouseholdInvitationEntity? =
    invitationsFlow.value.firstOrNull { it.id == invitationId }

  override suspend fun findInvitationByCode(code: String): HouseholdInvitationEntity? =
    invitationsFlow.value.firstOrNull { it.inviteCode.equals(code, ignoreCase = true) }

  override suspend fun getInvitationsForHouseholdOnce(householdId: String): List<HouseholdInvitationEntity> =
    invitationsFlow.value.filter { it.householdId == householdId }

  override suspend fun upsertInvitation(invitation: HouseholdInvitationEntity) {
    invitationsFlow.value = invitationsFlow.value.filterNot { it.id == invitation.id } + invitation
  }

  override fun observeActivityForHousehold(householdId: String): Flow<List<HouseholdActivityEntity>> =
    activityFlow.map { list ->
      list.filter { it.householdId == householdId && !it.isPrivate }.sortedByDescending { it.createdAtMillis }
    }

  override suspend fun getActivityForHouseholdOnce(householdId: String): List<HouseholdActivityEntity> =
    activityFlow.value.filter { it.householdId == householdId }.sortedByDescending { it.createdAtMillis }

  override suspend fun insertActivity(entry: HouseholdActivityEntity) {
    activityFlow.value = activityFlow.value.filterNot { it.id == entry.id } + entry
  }

  override suspend fun markActivityRead(entryId: String) {
    activityFlow.value = activityFlow.value.map { if (it.id == entryId) it.copy(isRead = true) else it }
  }

  override suspend fun markAllActivityRead(householdId: String) {
    activityFlow.value = activityFlow.value.map { if (it.householdId == householdId) it.copy(isRead = true) else it }
  }

  override fun observeNotificationsForHousehold(householdId: String): Flow<List<HouseholdNotificationEntity>> =
    notificationsFlow.map { list -> list.filter { it.householdId == householdId }.sortedByDescending { it.createdAtMillis } }

  override fun observeAllNotifications(): Flow<List<HouseholdNotificationEntity>> =
    notificationsFlow.map { list -> list.sortedByDescending { it.createdAtMillis } }

  override suspend fun findLatestNotificationByDedup(dedupKey: String): HouseholdNotificationEntity? =
    notificationsFlow.value.filter { it.dedupKey == dedupKey }.maxByOrNull { it.createdAtMillis }

  override suspend fun insertNotification(notification: HouseholdNotificationEntity) {
    notificationsFlow.value = notificationsFlow.value.filterNot { it.id == notification.id } + notification
  }

  override suspend fun markNotificationRead(notificationId: String) {
    notificationsFlow.value = notificationsFlow.value.map { if (it.id == notificationId) it.copy(isRead = true) else it }
  }

  override fun observeConflicts(householdId: String): Flow<List<CollaborationConflictEntity>> =
    conflictsFlow.map { list -> list.filter { it.householdId == householdId } }

  override suspend fun getConflictById(conflictId: String): CollaborationConflictEntity? =
    conflictsFlow.value.firstOrNull { it.id == conflictId }

  override suspend fun upsertConflict(conflict: CollaborationConflictEntity) {
    conflictsFlow.value = conflictsFlow.value.filterNot { it.id == conflict.id } + conflict
  }

  override fun observeOutboxForHousehold(householdId: String): Flow<List<SyncOutboxEntity>> =
    outboxFlow.map { list -> list.filter { it.householdId == householdId }.sortedByDescending { it.createdAtMillis } }

  override fun observeAllOutbox(): Flow<List<SyncOutboxEntity>> =
    outboxFlow.map { list -> list.sortedByDescending { it.createdAtMillis } }

  override suspend fun getPendingOutboxOnce(householdId: String): List<SyncOutboxEntity> =
    outboxFlow.value.filter { it.householdId == householdId && it.status != "SYNCED" }

  override suspend fun findOutboxByOperationKey(operationKey: String): SyncOutboxEntity? =
    outboxFlow.value.firstOrNull { it.operationKey == operationKey }

  override suspend fun upsertOutboxOp(op: SyncOutboxEntity) {
    outboxFlow.value = outboxFlow.value.filterNot { it.id == op.id } + op
  }
}

private class Phase7FakeInventoryDao : InventoryV2Dao {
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
  override suspend fun getEntryById(id: String): InventoryEntryEntity? = entriesFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertEntry(entry: InventoryEntryEntity) {
    entriesFlow.value = entriesFlow.value.filterNot { it.id == entry.id } + entry
  }
  override suspend fun deleteEntry(id: String) { entriesFlow.value = entriesFlow.value.filterNot { it.id == id } }
  override fun observeBatches(): Flow<List<InventoryBatchEntity>> = batchesFlow
  override suspend fun getBatchesForItem(itemId: String): List<InventoryBatchEntity> =
    batchesFlow.value.filter { it.inventoryItemId == itemId }.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }
  override suspend fun getBatchById(batchId: String): InventoryBatchEntity? = batchesFlow.value.firstOrNull { it.id == batchId }
  override suspend fun upsertBatch(batch: InventoryBatchEntity) {
    batchesFlow.value = batchesFlow.value.filterNot { it.id == batch.id } + batch
  }
  override suspend fun deleteBatch(batchId: String) { batchesFlow.value = batchesFlow.value.filterNot { it.id == batchId } }
  override suspend fun deleteBatchesForItem(itemId: String) {
    batchesFlow.value = batchesFlow.value.filterNot { it.inventoryItemId == itemId }
  }
  override fun observeEvents(): Flow<List<InventoryEventEntity>> = eventsFlow
  override suspend fun getEventById(eventId: String): InventoryEventEntity? = eventsFlow.value.firstOrNull { it.id == eventId }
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
  override suspend fun insertAutomationLog(log: AutomationExecutionLogEntity) { logsFlow.value = listOf(log) + logsFlow.value }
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

private class Phase7FakeShoppingDao : ShoppingDao {
  private val listsFlow = MutableStateFlow<List<ShoppingListEntity>>(emptyList())
  private val itemsFlow = MutableStateFlow<List<ShoppingItemEntity>>(emptyList())

  override fun observeLists(): Flow<List<ShoppingListEntity>> = listsFlow
  override suspend fun getListById(listId: String): ShoppingListEntity? = listsFlow.value.firstOrNull { it.id == listId }
  override suspend fun insertList(list: ShoppingListEntity) {
    listsFlow.value = listsFlow.value.filterNot { it.id == list.id } + list
  }
  override suspend fun renameList(listId: String, name: String, updatedAt: Long) {
    listsFlow.value = listsFlow.value.map { if (it.id == listId) it.copy(name = name, updatedAtMillis = updatedAt) else it }
  }
  override suspend fun setListArchived(listId: String, archived: Boolean, updatedAt: Long) {
    listsFlow.value = listsFlow.value.map { if (it.id == listId) it.copy(isArchived = archived, updatedAtMillis = updatedAt) else it }
  }
  override suspend fun updateListDetails(listId: String, budget: Double?, notes: String, updatedAt: Long) {
    listsFlow.value = listsFlow.value.map {
      if (it.id == listId) it.copy(budgetLimit = budget, notes = notes, updatedAtMillis = updatedAt) else it
    }
  }
  override suspend fun deleteList(listId: String) { listsFlow.value = listsFlow.value.filterNot { it.id == listId } }
  override fun observeItemsForList(listId: String): Flow<List<ShoppingItemEntity>> =
    itemsFlow.map { list -> list.filter { it.listId == listId } }
  override suspend fun getItemsForListOnce(listId: String): List<ShoppingItemEntity> =
    itemsFlow.value.filter { it.listId == listId }
  override fun observeAllItems(): Flow<List<ShoppingItemEntity>> = itemsFlow
  override suspend fun findByKeyInList(listId: String, normalizedKey: String): ShoppingItemEntity? =
    itemsFlow.value.firstOrNull { it.listId == listId && it.normalizedKey == normalizedKey }
  override suspend fun findAllByKeyInList(listId: String, normalizedKey: String): List<ShoppingItemEntity> =
    itemsFlow.value.filter { it.listId == listId && it.normalizedKey == normalizedKey }
  override suspend fun upsertItem(item: ShoppingItemEntity) {
    itemsFlow.value = itemsFlow.value.filterNot { it.id == item.id } + item
  }
  override suspend fun upsertItems(items: List<ShoppingItemEntity>) {
    val ids = items.map { it.id }.toSet()
    itemsFlow.value = itemsFlow.value.filterNot { it.id in ids } + items
  }
  override suspend fun updateItem(item: ShoppingItemEntity) = upsertItem(item)
  override suspend fun deleteItem(itemId: String) { itemsFlow.value = itemsFlow.value.filterNot { it.id == itemId } }
  override suspend fun clearCheckedInList(listId: String) {
    itemsFlow.value = itemsFlow.value.filterNot { it.listId == listId && it.isChecked }
  }
  override suspend fun deleteItemsInList(listId: String) {
    itemsFlow.value = itemsFlow.value.filterNot { it.listId == listId }
  }
}

private class Phase7FakePlanningDao : PlanningDao {
  private val entriesFlow = MutableStateFlow<List<MealPlanEntryEntity>>(emptyList())
  private val tasksFlow = MutableStateFlow<List<KitchenTaskEntity>>(emptyList())
  private val sessionsFlow = MutableStateFlow<List<MealPrepSessionEntity>>(emptyList())
  private val auditFlow = MutableStateFlow<List<WorkflowAuditEntity>>(emptyList())

  override fun observeMealPlanEntries(): Flow<List<MealPlanEntryEntity>> = entriesFlow
  override suspend fun getMealPlanEntriesOnce(): List<MealPlanEntryEntity> = entriesFlow.value
  override suspend fun getMealPlanEntryById(id: String): MealPlanEntryEntity? = entriesFlow.value.firstOrNull { it.id == id }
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
  override suspend fun getKitchenTaskById(id: String): KitchenTaskEntity? = tasksFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertKitchenTask(task: KitchenTaskEntity) {
    tasksFlow.value = tasksFlow.value.filterNot { it.id == task.id } + task
  }
  override suspend fun deleteKitchenTask(id: String) { tasksFlow.value = tasksFlow.value.filterNot { it.id == id } }
  override fun observeMealPrepSessions(): Flow<List<MealPrepSessionEntity>> = sessionsFlow
  override suspend fun getMealPrepSessionById(id: String): MealPrepSessionEntity? = sessionsFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertMealPrepSession(session: MealPrepSessionEntity) {
    sessionsFlow.value = sessionsFlow.value.filterNot { it.id == session.id } + session
  }
  override suspend fun deleteMealPrepSession(id: String) { sessionsFlow.value = sessionsFlow.value.filterNot { it.id == id } }
  override fun observeWorkflowAuditLogs(): Flow<List<WorkflowAuditEntity>> = auditFlow
  override suspend fun getWorkflowAuditById(id: String): WorkflowAuditEntity? = auditFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertWorkflowAudit(entry: WorkflowAuditEntity) {
    auditFlow.value = auditFlow.value.filterNot { it.id == entry.id } + entry
  }
}

private class Phase7FakeSavedRecipeDao : SavedRecipeDao {
  private val savedFlow = MutableStateFlow<List<String>>(emptyList())
  override fun observeSavedRecipeIds(): Flow<List<String>> = savedFlow
  override fun observeIsSaved(recipeId: String): Flow<Boolean> = savedFlow.map { recipeId in it }
  override suspend fun insertSaved(entity: SavedRecipeEntity) {
    savedFlow.value = (savedFlow.value + entity.recipeId).distinct()
  }
  override suspend fun deleteSaved(recipeId: String) { savedFlow.value = savedFlow.value.filterNot { it == recipeId } }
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

class ZestoryPhase7Test {

  private fun createHarness(): Triple<HouseholdRepository, Phase7FakeHouseholdDao, Triple<InventoryRepository, ShoppingRepository, PlanningRepository>> {
    val hhDao = Phase7FakeHouseholdDao()
    val invDao = Phase7FakeInventoryDao()
    val shopDao = Phase7FakeShoppingDao()
    val planDao = Phase7FakePlanningDao()
    val savedDao = Phase7FakeSavedRecipeDao()

    val hhRepo = HouseholdRepository(
      householdDao = hhDao,
      inventoryV2Dao = invDao,
      shoppingDao = shopDao,
      planningDao = planDao,
      savedRecipeDao = savedDao,
      backend = LocalOfflineCollaborationBackend(),
    )
    val invRepo = InventoryRepository(invDao, hhRepo)
    val shopRepo = ShoppingRepository(shopDao, hhRepo)
    val planRepo = PlanningRepository(planDao, hhRepo)
    return Triple(hhRepo, hhDao, Triple(invRepo, shopRepo, planRepo))
  }

  private fun ownerPrefs(userId: String = "user_maya", name: String = "Maya") = UserPreferences(
    localUserId = userId,
    preferredName = name,
    accountEmail = "$userId@zestory.local",
    isRegisteredAccount = true,
    allergies = setOf(AllergyOption.PEANUTS),
    strictDietaryTags = setOf(DietaryTag.GLUTEN_FREE),
  )

  private fun guestPrefs(userId: String = "user_sam", name: String = "Sam") = UserPreferences(
    localUserId = userId,
    preferredName = name,
    isRegisteredAccount = false,
  )

  @Test
  fun householdCreationMultiWorkspaceAndPrivacyIsolation_keepPersonalPrivateFromShared() = runBlocking {
    val (hhRepo, _, repos) = createHarness()
    val (_, _, planRepo) = repos
    val owner = ownerPrefs()

    val hh1 = hhRepo.createHousehold(
      name = "Riverdale Loft",
      description = "Shared apartment pantry",
      defaultServings = 4,
      userPrefs = owner,
    ).data!!
    val hh2 = hhRepo.createHousehold(
      name = "Weekend Cabin",
      description = "Lake house kitchen",
      defaultServings = 6,
      userPrefs = owner,
    ).data!!

    val joined = hhRepo.households.first()
    assertEquals(2, joined.size)

    // Schedule a shared meal and a private personal meal while in household context
    planRepo.scheduleMeal(
      dateKey = "2026-12-07",
      slotType = MealSlotType.DINNER,
      customMealTitle = "Shared Taco Night",
      servings = 4,
      workspaceId = hh1.id,
      isPrivatePersonal = false,
      actorUserId = owner.localUserId,
      actorName = owner.preferredName,
    )
    planRepo.scheduleMeal(
      dateKey = "2026-12-07",
      slotType = MealSlotType.LUNCH,
      customMealTitle = "Private Personal Salad",
      servings = 1,
      workspaceId = hh1.id,
      isPrivatePersonal = true,
      actorUserId = owner.localUserId,
      actorName = owner.preferredName,
    )

    val allMeals = planRepo.mealPlanEntries.first()
    val visibleInPersonal = allMeals.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(it.workspaceId, it.isPrivatePersonal, activeWorkspaceId = null)
    }
    val visibleInHh1 = allMeals.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(it.workspaceId, it.isPrivatePersonal, activeWorkspaceId = hh1.id)
    }
    val visibleInHh2 = allMeals.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(it.workspaceId, it.isPrivatePersonal, activeWorkspaceId = hh2.id)
    }

    assertEquals(listOf("Private Personal Salad"), visibleInPersonal.map { it.customMealTitle })
    assertEquals(listOf("Shared Taco Night"), visibleInHh1.map { it.customMealTitle })
    assertTrue(visibleInHh2.isEmpty())

    // Private meal must NEVER leak into household activity feed
    val activity = hhRepo.observeActivity(hh1.id).first()
    assertFalse(activity.any { it.summary.contains("Private Personal Salad") })
  }

  @Test
  fun invitations_validateAcceptCodeDeepLinkExpiryRevokeDuplicateAndHonestEmailStatus() = runBlocking {
    val (hhRepo, hhDao, _) = createHarness()
    val owner = ownerPrefs()
    val hh = hhRepo.createHousehold(name = "Green Kitchen", userPrefs = owner).data!!

    // Honest offline email backend behavior
    val emailInviteRes = hhRepo.createInvitation(
      householdId = hh.id,
      actorUserId = owner.localUserId,
      targetEmail = "alex@example.com",
      assignedRole = HouseholdRole.MEMBER,
      channel = InvitationChannel.EMAIL,
    )
    assertTrue(emailInviteRes.success)
    val emailInv = emailInviteRes.data!!
    assertFalse(emailInv.isBackendDispatched)
    assertTrue(emailInviteRes.message.contains("backend", ignoreCase = true))

    // Duplicate email invite blocked
    val dupInvite = hhRepo.createInvitation(
      householdId = hh.id,
      actorUserId = owner.localUserId,
      targetEmail = "alex@example.com",
      assignedRole = HouseholdRole.MEMBER,
      channel = InvitationChannel.EMAIL,
    )
    assertFalse(dupInvite.success)

    // Accept via deep-link format with guest user (no mandatory account registration!)
    val guestJoiner = guestPrefs(userId = "guest_alex", name = "Alex")
    val acceptOutcome = hhRepo.acceptInvitationByCode(emailInv.shareLinkUri, guestJoiner)
    assertTrue(acceptOutcome.success)
    assertEquals(HouseholdRole.MEMBER, acceptOutcome.data?.role)
    assertTrue(acceptOutcome.data?.isGuestAccount == true)

    // Duplicate membership prevented if code or another invite is reused
    val reuseOutcome = hhRepo.acceptInvitationByCode(emailInv.inviteCode, guestJoiner)
    assertFalse(reuseOutcome.success)

    // Revoked invitation cannot be accepted
    val codeInv = hhRepo.createInvitation(
      householdId = hh.id,
      actorUserId = owner.localUserId,
      targetEmail = null,
      assignedRole = HouseholdRole.LIMITED_MEMBER,
      channel = InvitationChannel.INVITE_CODE,
    ).data!!
    hhRepo.revokeOrCancelInvitation(codeInv.id, owner.localUserId, revoke = true)
    val revokedAccept = hhRepo.acceptInvitationByCode(codeInv.inviteCode, guestPrefs("user_leo", "Leo"))
    assertFalse(revokedAccept.success)

    // Expired invitation rejected and marked EXPIRED
    val expInv = hhRepo.createInvitation(
      householdId = hh.id,
      actorUserId = owner.localUserId,
      targetEmail = null,
      assignedRole = HouseholdRole.MEMBER,
      channel = InvitationChannel.SHARE_LINK,
    ).data!!
    val expiredAccept = hhRepo.acceptInvitationByCode(
      inviteCodeOrLink = expInv.inviteCode,
      joiningUserPrefs = guestPrefs("user_nina", "Nina"),
      nowMillis = expInv.expiresAtMillis + 10_000L,
    )
    assertFalse(expiredAccept.success)
    assertEquals(InvitationStatus.EXPIRED.name, hhDao.getInvitationById(expInv.id)?.status)
  }

  @Test
  fun rbacPermissions_enforceInheritanceOverridesAndOwnerExclusiveGuards() = runBlocking {
    val (hhRepo, _, _) = createHarness()
    val owner = ownerPrefs("user_owner", "Owner Maya")
    val hh = hhRepo.createHousehold(name = "Chef Studio", userPrefs = owner).data!!

    val limited = hhRepo.addSimulatedOrInvitedMemberLocally(hh.id, "Kid Sam", HouseholdRole.LIMITED_MEMBER).data!!
    val admin = hhRepo.addSimulatedOrInvitedMemberLocally(hh.id, "Co-Lead Dan", HouseholdRole.ADMINISTRATOR).data!!

    // Limited member can view and complete tasks, but cannot edit inventory or delete household
    assertTrue(HouseholdPermissionEngine.checkPermission(limited, hh, KitchenPermission.VIEW_INVENTORY).allowed)
    assertTrue(HouseholdPermissionEngine.checkPermission(limited, hh, KitchenPermission.COMPLETE_TASKS).allowed)
    assertFalse(HouseholdPermissionEngine.checkPermission(limited, hh, KitchenPermission.EDIT_INVENTORY).allowed)
    assertFalse(HouseholdPermissionEngine.checkPermission(limited, hh, KitchenPermission.DELETE_HOUSEHOLD).allowed)

    // Grant EDIT_INVENTORY explicitly to Limited Member, revoke VIEW_ACTIVITY
    val updatedLimited = hhRepo.updateMemberRoleAndPermissions(
      householdId = hh.id,
      actorUserId = owner.localUserId,
      targetMemberId = limited.id,
      newRole = HouseholdRole.CUSTOM,
      grantedPermissions = setOf(KitchenPermission.EDIT_INVENTORY),
      revokedPermissions = setOf(KitchenPermission.VIEW_ACTIVITY),
    ).data!!
    assertTrue(HouseholdPermissionEngine.checkPermission(updatedLimited, hh, KitchenPermission.EDIT_INVENTORY).allowed)
    assertFalse(HouseholdPermissionEngine.checkPermission(updatedLimited, hh, KitchenPermission.VIEW_ACTIVITY).allowed)

    // Even if someone attempts to grant DELETE_HOUSEHOLD or TRANSFER_OWNERSHIP as override to Admin, engine forbids it
    val adminWithAttemptedOwnerGrant = admin.copy(grantedPermissions = setOf(KitchenPermission.DELETE_HOUSEHOLD))
    assertFalse(HouseholdPermissionEngine.checkPermission(adminWithAttemptedOwnerGrant, hh, KitchenPermission.DELETE_HOUSEHOLD).allowed)
    assertFalse(HouseholdPermissionEngine.checkPermission(adminWithAttemptedOwnerGrant, hh, KitchenPermission.TRANSFER_OWNERSHIP).allowed)
    assertTrue(HouseholdPermissionEngine.checkPermission(admin, hh, KitchenPermission.RESOLVE_CONFLICTS).allowed)

    // Non-owner cannot delete household
    val adminDeleteAttempt = hhRepo.deleteHouseholdWithOwnerConfirmation(hh.id, admin.userId, hh.name)
    assertFalse(adminDeleteAttempt.success)
  }

  @Test
  fun sharedInventoryAndShopping_trackAttributionOutboxAndOptimisticVersionConflict() = runBlocking {
    val (hhRepo, _, repos) = createHarness()
    val (invRepo, shopRepo, _) = repos
    val owner = ownerPrefs("user_owner", "Maya")
    val hh = hhRepo.createHousehold(name = "Pantry Collective", userPrefs = owner).data!!

    // Shared inventory add by Owner
    val savedIds = invRepo.saveStagedCandidates(
      candidates = listOf(
        StagedInventoryCandidate(
          tempId = "s1",
          displayName = "Olive Oil",
          canonicalKey = "olive oil",
          category = InventoryCategory.PANTRY,
          quantity = 750.0,
          unit = "ml",
          storageLocationId = "loc_pantry",
          expiryDateMillis = System.currentTimeMillis() + 60 * 86_400_000L,
          expiryDateSource = ExpiryDateSource.USER_ENTERED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
      workspaceId = hh.id,
      actorUserId = owner.localUserId,
      actorName = owner.preferredName,
    )
    assertEquals(1, savedIds.size)
    val item = invRepo.items.first().first { it.id == savedIds.first() }
    assertEquals(hh.id, item.workspaceId)
    assertEquals("Maya", item.lastModifiedByName)
    assertEquals(InventorySyncState.PENDING_SYNC, item.syncState)

    // Version bumps to v2 on valid update
    val updateOk = invRepo.updateSharedItemWithConflictCheck(
      itemId = item.id,
      expectedBaseVersion = 1L,
      newNotes = "Extra virgin bottle",
      newMinimumStockQuantity = 250.0,
      actorUserId = owner.localUserId,
    )
    assertTrue(updateOk.success)
    assertEquals(2L, updateOk.data?.version)

    // Concurrent stale edit at expectedBaseVersion = 1L triggers CollaborationConflict!
    val conflictOutcome = invRepo.updateSharedItemWithConflictCheck(
      itemId = item.id,
      expectedBaseVersion = 1L,
      newNotes = "Stale offline note",
      newMinimumStockQuantity = 100.0,
      actorUserId = owner.localUserId,
      simulatedRemoteEditorName = "Maya",
    )
    assertFalse(conflictOutcome.success)
    val conflicts = hhRepo.observeConflicts(hh.id).first()
    assertEquals(1, conflicts.size)
    assertFalse(conflicts.first().isResolved)

    // Admin/Owner resolves conflict
    val resolved = hhRepo.resolveConflict(conflicts.first().id, owner.localUserId, ConflictResolutionStrategy.KEEP_REMOTE)
    assertTrue(resolved.success)
    assertTrue(hhRepo.observeConflicts(hh.id).first().first().isResolved)

    // Shared shopping list: assignment & completion attribution & outbox queue
    val listId = shopRepo.createList(
      name = "Friday Groceries",
      templateType = "Custom",
      workspaceId = hh.id,
      actorUserId = owner.localUserId,
      requiresPurchaseApproval = false,
    )!!
    shopRepo.addManualItem(listId, "Sourdough Bread", "1 loaf", IngredientCategory.BAKERY)
    val bread = shopRepo.observeItems(listId).first().first()
    val assignee = hhRepo.addSimulatedOrInvitedMemberLocally(hh.id, "Liam", HouseholdRole.MEMBER).data!!
    shopRepo.assignItemToMember(bread, assignee.id, assignee.displayName, owner.localUserId)
    val assignedBread = shopRepo.observeItems(listId).first().first { it.id == bread.id }
    assertEquals("Liam", assignedBread.assignedMemberName)
    assertEquals(ResourceSyncStatus.LOCAL_PENDING_SYNC, assignedBread.syncStatus)

    shopRepo.toggleChecked(assignedBread, assignee.id, assignee.displayName)
    val checkedBread = shopRepo.observeItems(listId).first().first { it.id == bread.id }
    assertTrue(checkedBread.isChecked)
    assertEquals("Liam", checkedBread.completedByMemberName)

    val outboxOps = hhRepo.observeOutbox(hh.id).first()
    assertTrue(outboxOps.any { it.resourceType == "SHOPPING_LIST" || it.resourceType == "INVENTORY_ITEM" })
  }

  @Test
  fun householdTasks_supportAssignmentAcceptanceVerificationAndRoleGates() = runBlocking {
    val (hhRepo, _, repos) = createHarness()
    val (_, _, planRepo) = repos
    val owner = ownerPrefs("user_owner", "Maya")
    val hh = hhRepo.createHousehold(name = "Kitchen Crew", userPrefs = owner).data!!
    val member = hhRepo.addSimulatedOrInvitedMemberLocally(hh.id, "Eli", HouseholdRole.MEMBER).data!!

    val task = planRepo.addOrUpdateTask(
      KitchenTask(
        id = "task_clean_1",
        title = "Sanitize cutting boards",
        type = KitchenTaskType.CLEANING,
        priority = TaskPriority.HIGH,
        localDateKey = "2026-12-08",
        workspaceId = hh.id,
        requiresVerification = true,
      ),
    )

    // Member (non-admin) cannot assign tasks
    val memberAssignAttempt = planRepo.assignOrReassignTask(
      taskId = task.id,
      targetMemberId = member.id,
      targetMemberName = member.displayName,
      actorUserId = member.userId,
      actorMemberId = member.id,
      actorName = member.displayName,
    )
    assertFalse(memberAssignAttempt.success)

    // Owner assigns task to Eli
    val ownerAssign = planRepo.assignOrReassignTask(
      taskId = task.id,
      targetMemberId = member.id,
      targetMemberName = member.displayName,
      actorUserId = owner.localUserId,
      actorMemberId = hh.ownerMemberId,
      actorName = owner.preferredName,
    )
    assertTrue(ownerAssign.success)

    // Eli accepts task -> ACCEPTED
    val accepted = planRepo.acceptAssignedTask(task.id, member.id, member.displayName)
    assertEquals(TaskApprovalStatus.ACCEPTED, accepted.data?.approvalStatus)

    // Eli marks done -> PENDING_VERIFICATION because requiresVerification = true
    val toggled = planRepo.toggleTaskCompleted(task.id, member.displayName)
    assertTrue(toggled?.isCompleted == true)
    assertEquals(TaskApprovalStatus.PENDING_VERIFICATION, toggled?.approvalStatus)

    // Regular member cannot verify completion
    val memberVerifyAttempt = planRepo.verifyCompletedTask(task.id, member.userId, member.displayName)
    assertFalse(memberVerifyAttempt.success)

    // Owner verifies completion -> VERIFIED
    val ownerVerify = planRepo.verifyCompletedTask(task.id, owner.localUserId, owner.preferredName)
    assertTrue(ownerVerify.success)
    assertEquals(TaskApprovalStatus.VERIFIED, ownerVerify.data?.approvalStatus)
    assertEquals("Maya", ownerVerify.data?.verifiedByMemberName)
  }

  @Test
  fun notifications_respectQuietHoursCategoryTogglesAndDeduplication() = runBlocking {
    val (hhRepo, _, _) = createHarness()
    val owner = ownerPrefs()
    val hh = hhRepo.createHousehold(name = "Quiet Loft", userPrefs = owner).data!!

    val prefsWithToggleOff = HouseholdNotificationPrefs(shoppingUpdatesEnabled = false, quietHoursEnabled = false)
    val blockedByToggle = hhRepo.createNotificationIfAllowed(
      householdId = hh.id,
      dedupKey = "shop_1",
      category = HouseholdNotificationCategory.SHOPPING_UPDATE,
      title = "Milk added",
      message = "Added milk",
      prefs = prefsWithToggleOff,
      nowMillis = 1_000_000_000L,
    )
    assertNull(blockedByToggle)

    // Quiet hours 22 -> 7 checks hour of day from Calendar
    val cal23 = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, 23)
      set(Calendar.MINUTE, 15)
    }
    val quietPrefs = HouseholdNotificationPrefs(quietHoursEnabled = true, quietStartHour = 22, quietEndHour = 7)
    val blockedQuiet = hhRepo.createNotificationIfAllowed(
      householdId = hh.id,
      dedupKey = "task_1",
      category = HouseholdNotificationCategory.TASK_ASSIGNED,
      title = "Prep assigned",
      message = "Chop onions",
      prefs = quietPrefs,
      nowMillis = cal23.timeInMillis,
    )
    assertNull(blockedQuiet)

    // Allowed outside quiet hours, then deduplicated within minimum interval
    val cal14 = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, 14)
      set(Calendar.MINUTE, 0)
    }
    val firstNotif = hhRepo.createNotificationIfAllowed(
      householdId = hh.id,
      dedupKey = "task_dedup_key",
      category = HouseholdNotificationCategory.TASK_ASSIGNED,
      title = "Prep assigned",
      message = "Chop onions",
      prefs = quietPrefs,
      nowMillis = cal14.timeInMillis,
    )
    assertNotNull(firstNotif)

    val dupNotif = hhRepo.createNotificationIfAllowed(
      householdId = hh.id,
      dedupKey = "task_dedup_key",
      category = HouseholdNotificationCategory.TASK_ASSIGNED,
      title = "Prep assigned again",
      message = "Duplicate within 5 minutes",
      prefs = quietPrefs,
      nowMillis = cal14.timeInMillis + 120_000L,
    )
    assertNull(dupNotif)
  }

  @Test
  fun guestMigrationPreviewAndExecution_detectsDuplicatesAndPreservesPersonalData() = runBlocking {
    val (hhRepo, _, repos) = createHarness()
    val (invRepo, shopRepo, planRepo) = repos
    val owner = ownerPrefs("user_guest_1", "Guest Chef")

    // Personal inventory: Rice (already in household -> duplicate) + Honey (unique)
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "p1",
          displayName = "Basmati Rice",
          canonicalKey = "rice",
          category = InventoryCategory.GRAINS,
          quantity = 1.0,
          unit = "kg",
          storageLocationId = "loc_pantry",
          expiryDateMillis = null,
          expiryDateSource = ExpiryDateSource.NONE_PROVIDED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
        StagedInventoryCandidate(
          tempId = "p2",
          displayName = "Wildflower Honey",
          canonicalKey = "honey",
          category = InventoryCategory.PANTRY,
          quantity = 250.0,
          unit = "g",
          storageLocationId = "loc_pantry",
          expiryDateMillis = null,
          expiryDateSource = ExpiryDateSource.NONE_PROVIDED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
      workspaceId = null,
    )
    shopRepo.createList(name = "Personal Errands", templateType = "Custom", workspaceId = null)
    planRepo.scheduleMeal(
      dateKey = "2026-12-09",
      slotType = MealSlotType.DINNER,
      customMealTitle = "Personal Veggie Bowl",
      workspaceId = null,
    )

    val hh = hhRepo.createHousehold(name = "Family Table", userPrefs = owner).data!!
    // Household already has Rice
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "h1",
          displayName = "Rice",
          canonicalKey = "rice",
          category = InventoryCategory.GRAINS,
          quantity = 2.0,
          unit = "kg",
          storageLocationId = "loc_pantry",
          expiryDateMillis = null,
          expiryDateSource = ExpiryDateSource.NONE_PROVIDED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
      workspaceId = hh.id,
      actorUserId = owner.localUserId,
    )

    val preview = hhRepo.buildGuestMigrationPreview(hh.id)!!
    val riceCand = preview.candidates.first { it.resourceType == GuestMigrationResourceType.INVENTORY_ITEM && it.title == "Basmati Rice" }
    val honeyCand = preview.candidates.first { it.resourceType == GuestMigrationResourceType.INVENTORY_ITEM && it.title == "Wildflower Honey" }
    assertTrue(riceCand.duplicateInHousehold)
    assertFalse(riceCand.isSelected)
    assertFalse(honeyCand.duplicateInHousehold)
    assertTrue(honeyCand.isSelected)

    val selectedIds = preview.candidates.filter { it.isSelected }.map { it.id }.toSet()
    val migrationResult = hhRepo.executeGuestMigration(hh.id, owner.localUserId, selectedIds)
    assertTrue(migrationResult.succeeded)
    assertEquals(1, migrationResult.migratedInventoryCount)
    assertEquals(1, migrationResult.migratedShoppingListCount)
    assertEquals(1, migrationResult.migratedMealPlanCount)

    // Non-destructive verification: original personal records remain untouched
    val personalInv = invRepo.items.first().filter { it.workspaceId == null && !it.isArchived }
    val sharedInv = invRepo.items.first().filter { it.workspaceId == hh.id && !it.isArchived }
    assertEquals(2, personalInv.size)
    assertTrue(sharedInv.any { it.canonicalKey == "honey" })
  }

  @Test
  fun memberRemovalOwnershipTransferAndHouseholdDelete_preserveHistoryAndPersonalData() = runBlocking {
    val (hhRepo, _, repos) = createHarness()
    val (invRepo, _, _) = repos
    val owner = ownerPrefs("user_owner", "Maya")
    val hh = hhRepo.createHousehold(name = "Bistro Flat", userPrefs = owner).data!!

    val coCook = hhRepo.addSimulatedOrInvitedMemberLocally(hh.id, "Chef Leo", HouseholdRole.MEMBER).data!!
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "c_garlic",
          displayName = "Garlic",
          canonicalKey = "garlic",
          category = InventoryCategory.VEGETABLES,
          quantity = 3.0,
          unit = "bulbs",
          storageLocationId = "loc_pantry",
          expiryDateMillis = null,
          expiryDateSource = ExpiryDateSource.NONE_PROVIDED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
      workspaceId = hh.id,
      actorUserId = coCook.userId,
      actorName = coCook.displayName,
    )

    // Remove Leo -> status becomes REMOVED, permissions revoked, but activity log attribution preserved
    val removeOutcome = hhRepo.removeMember(hh.id, owner.localUserId, coCook.id)
    assertTrue(removeOutcome.success)
    val removedMember = hhRepo.observeMembers(hh.id).first().first { it.id == coCook.id }
    assertEquals(HouseholdMembershipStatus.REMOVED, removedMember.membershipStatus)
    assertFalse(HouseholdPermissionEngine.checkPermission(removedMember, hh, KitchenPermission.VIEW_INVENTORY).allowed)
    val history = hhRepo.observeActivity(hh.id).first()
    assertTrue(history.any { it.actorName == "Chef Leo" && it.summary.contains("Garlic") })

    // Add Admin and transfer ownership
    val successor = hhRepo.addSimulatedOrInvitedMemberLocally(hh.id, "Admin Nora", HouseholdRole.ADMINISTRATOR).data!!
    val ownerCantLeaveFirst = hhRepo.leaveHousehold(hh.id, owner.localUserId)
    assertFalse(ownerCantLeaveFirst.success)

    val transferRes = hhRepo.transferOwnership(hh.id, owner.localUserId, successor.id)
    assertTrue(transferRes.success)
    val updatedHh = hhRepo.households.first().first { it.id == hh.id }
    assertEquals(successor.id, updatedHh.ownerMemberId)
    val formerOwner = hhRepo.observeMembers(hh.id).first().first { it.userId == owner.localUserId }
    assertEquals(HouseholdRole.ADMINISTRATOR, formerOwner.role)

    // Personal inventory stays untouched when new Owner deletes household with exact name confirmation
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "p_tea",
          displayName = "Matcha",
          canonicalKey = "matcha",
          category = InventoryCategory.BEVERAGES,
          quantity = 50.0,
          unit = "g",
          storageLocationId = "loc_pantry",
          expiryDateMillis = null,
          expiryDateSource = ExpiryDateSource.NONE_PROVIDED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
      workspaceId = null,
    )
    val wrongNameDel = hhRepo.deleteHouseholdWithOwnerConfirmation(hh.id, successor.userId, "Wrong Name")
    assertFalse(wrongNameDel.success)

    val rightNameDel = hhRepo.deleteHouseholdWithOwnerConfirmation(hh.id, successor.userId, "Bistro Flat")
    assertTrue(rightNameDel.success)
    assertTrue(hhRepo.households.first().none { it.id == hh.id })
    assertTrue(invRepo.items.first().any { it.workspaceId == null && it.canonicalKey == "matcha" })
  }

  @Test
  fun syncOutboxRetryAndPrivacySafeDietaryIntelligence_workCorrectlyOffline() = runBlocking {
    val (hhRepo, _, repos) = createHarness()
    val (invRepo, _, _) = repos
    val owner = ownerPrefs("user_owner", "Maya") // has PEANUTS + GLUTEN_FREE
    val hh = hhRepo.createHousehold(
      name = "Safe Kitchen",
      defaultServings = 4,
      userPrefs = owner,
      shareCurrentDietarySafely = true,
    ).data!!

    // Add second member who keeps dietary profile PRIVATE vs third member sharing DAIRY allergy
    hhRepo.addSimulatedOrInvitedMemberLocally(
      householdId = hh.id,
      displayName = "Private Pat",
      role = HouseholdRole.MEMBER,
      sharedAllergies = setOf(AllergyOption.SHELLFISH),
      shareDietaryPreferences = false,
    )
    hhRepo.addSimulatedOrInvitedMemberLocally(
      householdId = hh.id,
      displayName = "Open Kai",
      role = HouseholdRole.MEMBER,
      sharedAllergies = setOf(AllergyOption.DAIRY),
      shareDietaryPreferences = true,
    )

    val members = hhRepo.observeMembers(hh.id).first()
    val safetyProfile = HouseholdIntelligenceEngine.combineSafeDietaryConstraints(hh, members)
    assertEquals(2, safetyProfile.contributingMemberCount)
    assertTrue(AllergyOption.PEANUTS in safetyProfile.allergies)
    assertTrue(AllergyOption.DAIRY in safetyProfile.allergies)
    assertFalse(AllergyOption.SHELLFISH in safetyProfile.allergies)

    // Peanut recipe rejected, GF+dairy-free+peanut-free recipe accepted
    val unsafeRecipe = Recipe(
      id = "r_peanut",
      title = "Satay Noodles",
      subtitle = "Peanut sauce",
      cuisine = "Thai",
      mealType = MealType.DINNER,
      dietaryTags = listOf(DietaryTag.GLUTEN_FREE),
      prepMinutes = 10,
      cookMinutes = 15,
      difficulty = RecipeDifficulty.EASY,
      defaultServings = 2,
      imageRes = R.drawable.img_hero_kitchen,
      ingredients = listOf(RecipeIngredient("i1", "Peanut Butter", "peanut butter", 40.0, "g", IngredientCategory.PANTRY)),
      steps = listOf(RecipeStep(1, "Mix", "Stir sauce", 5)),
      nutritionEstimate = NutritionEstimate(400, 15, 40, 20),
    )
    val safeRecipe = Recipe(
      id = "r_safe",
      title = "Herb Roasted Salmon",
      subtitle = "GF Dairy Free",
      cuisine = "Mediterranean",
      mealType = MealType.DINNER,
      dietaryTags = listOf(DietaryTag.GLUTEN_FREE),
      prepMinutes = 10,
      cookMinutes = 20,
      difficulty = RecipeDifficulty.EASY,
      defaultServings = 4,
      imageRes = R.drawable.img_hero_kitchen,
      ingredients = listOf(RecipeIngredient("i2", "Salmon", "salmon", 400.0, "g", IngredientCategory.MEAT_SEAFOOD)),
      steps = listOf(RecipeStep(1, "Roast", "Bake salmon", 20)),
      nutritionEstimate = NutritionEstimate(420, 34, 8, 22),
    )
    assertFalse(HouseholdIntelligenceEngine.isRecipeSafeForHousehold(unsafeRecipe, safetyProfile))
    assertTrue(HouseholdIntelligenceEngine.isRecipeSafeForHousehold(safeRecipe, safetyProfile))

    // Idempotent outbox enqueue & offline retry tracking
    val op1 = hhRepo.enqueueOutboxOperation(hh.id, "idemp_op_1", "INVENTORY_ITEM", "inv_1", "Add tomato")
    val opDup = hhRepo.enqueueOutboxOperation(hh.id, "idemp_op_1", "INVENTORY_ITEM", "inv_1", "Add tomato duplicate")
    assertEquals(op1.id, opDup.id)

    val retryResult = hhRepo.retryPendingOutbox(hh.id)
    assertFalse(retryResult.isBackendConfigured)
    val outboxAfterRetry = hhRepo.observeOutbox(hh.id).first()
    assertTrue(outboxAfterRetry.all { it.retryCount == 1 && it.status == SyncOutboxStatus.QUEUED })

    // JSON export includes household + members safely
    invRepo.saveStagedCandidates(emptyList(), workspaceId = hh.id)
    val json = HouseholdSyncAndConflictEngine.exportHouseholdJson(
      household = hh,
      members = members,
      inventoryItems = emptyList(),
      shoppingLists = emptyList(),
      mealPlans = emptyList(),
      tasks = emptyList(),
      activity = emptyList(),
    )
    assertTrue(json.contains("Safe Kitchen"))
    assertTrue(json.contains("Open Kai"))
  }
}
