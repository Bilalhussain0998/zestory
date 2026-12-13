package com.example

import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeCatalogSeed
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.database.AutomationExecutionLogEntity
import com.example.core.database.CollectionRecipeCrossRef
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
import com.example.core.database.RecentlyViewedDao
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.ShoppingDao
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.database.StorageLocationEntity
import com.example.core.database.WorkflowAuditEntity
import com.example.core.inventory.RestockingRecommendation
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.IngredientCategory
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealSlotType
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.PlanIngredientNeedStatus
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.RepeatScheduleType
import com.example.core.model.TaskPriority
import com.example.core.model.TaskRecurrenceRule
import com.example.core.model.UserPreferences
import com.example.core.planning.KitchenWorkflowCoordinator
import com.example.core.planning.MealPlanShoppingEngine
import com.example.core.planning.SmartSchedulingEngine
import com.example.core.planning.WorkflowExecutionResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Phase6FakeShoppingDao : ShoppingDao {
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
  override suspend fun deleteList(listId: String) {
    listsFlow.value = listsFlow.value.filterNot { it.id == listId }
  }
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
  override suspend fun deleteItem(itemId: String) {
    itemsFlow.value = itemsFlow.value.filterNot { it.id == itemId }
  }
  override suspend fun clearCheckedInList(listId: String) {
    itemsFlow.value = itemsFlow.value.filterNot { it.listId == listId && it.isChecked }
  }
  override suspend fun deleteItemsInList(listId: String) {
    itemsFlow.value = itemsFlow.value.filterNot { it.listId == listId }
  }
}

private class Phase6FakePlanningDao : PlanningDao {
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
  override suspend fun deleteKitchenTask(id: String) {
    tasksFlow.value = tasksFlow.value.filterNot { it.id == id }
  }
  override fun observeMealPrepSessions(): Flow<List<MealPrepSessionEntity>> = sessionsFlow
  override suspend fun getMealPrepSessionById(id: String): MealPrepSessionEntity? = sessionsFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertMealPrepSession(session: MealPrepSessionEntity) {
    sessionsFlow.value = sessionsFlow.value.filterNot { it.id == session.id } + session
  }
  override suspend fun deleteMealPrepSession(id: String) {
    sessionsFlow.value = sessionsFlow.value.filterNot { it.id == id }
  }
  override fun observeWorkflowAuditLogs(): Flow<List<WorkflowAuditEntity>> = auditFlow.map { it.sortedByDescending { e -> e.createdAtMillis } }
  override suspend fun getWorkflowAuditById(id: String): WorkflowAuditEntity? = auditFlow.value.firstOrNull { it.id == id }
  override suspend fun upsertWorkflowAudit(entry: WorkflowAuditEntity) {
    auditFlow.value = auditFlow.value.filterNot { it.id == entry.id } + entry
  }
}

private class Phase6FakeInventoryDao : InventoryV2Dao {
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

private class Phase6FakeSavedRecipeDao : SavedRecipeDao {
  override fun observeSavedRecipeIds(): Flow<List<String>> = flowOf(emptyList())
  override fun observeIsSaved(recipeId: String): Flow<Boolean> = flowOf(false)
  override suspend fun insertSaved(entity: SavedRecipeEntity) {}
  override suspend fun deleteSaved(recipeId: String) {}
  override fun observeCollections(): Flow<List<RecipeCollectionEntity>> = flowOf(emptyList())
  override suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity? = null
  override suspend fun insertCollection(entity: RecipeCollectionEntity) {}
  override suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long) {}
  override suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long) {}
  override suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long) {}
  override suspend fun deleteCollection(collectionId: String) {}
  override fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>> = flowOf(emptyList())
  override suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef> = emptyList()
  override suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef) {}
  override suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {}
  override suspend fun clearCollectionRefs(collectionId: String) {}
}

private class Phase6FakeRecentlyViewedDao : RecentlyViewedDao {
  override fun observeRecentlyViewedIds(): Flow<List<String>> = flowOf(emptyList())
  override suspend fun recordView(entity: RecentlyViewedEntity) {}
  override suspend fun clearHistory() {}
}

class ZestoryPhase6Test {

  private fun newRecipeRepository() = RecipeRepository(Phase6FakeSavedRecipeDao(), Phase6FakeRecentlyViewedDao())

  private fun testRecipe(
    id: String,
    title: String,
    servings: Int = 2,
    ingredients: List<RecipeIngredient>,
    dietary: List<DietaryTag> = emptyList(),
    prepMinutes: Int = 10,
    cookMinutes: Int = 15,
  ) = Recipe(
    id = id,
    title = title,
    subtitle = "Test dish",
    cuisine = "Mediterranean",
    mealType = MealType.DINNER,
    dietaryTags = dietary,
    prepMinutes = prepMinutes,
    cookMinutes = cookMinutes,
    difficulty = RecipeDifficulty.EASY,
    defaultServings = servings,
    imageRes = R.drawable.img_hero_kitchen,
    ingredients = ingredients,
    steps = listOf(RecipeStep(1, "Prep", "Prepare ingredients", estimatedMinutes = 10)),
    nutritionEstimate = NutritionEstimate(350, 20, 30, 14),
    equipment = listOf("Skillet"),
  )

  @Test
  fun multiListManagement_supportsTemplateCreateRenameDuplicateArchiveAndDelete() = runBlocking {
    val shoppingRepo = ShoppingRepository(Phase6FakeShoppingDao())
    shoppingRepo.ensureDefaultList()

    val tripId = shoppingRepo.createList(
      name = "Weekend Brunch",
      templateType = "Weekend",
      budgetLimit = 45.0,
      fromTemplateName = "Quick Restock",
    )!!
    val tripItems = shoppingRepo.observeItems(tripId).first()
    assertEquals(3, tripItems.size)

    shoppingRepo.renameList(tripId, "Sunday Market")
    val copyId = shoppingRepo.duplicateList(tripId, "Sunday Market Copy")!!
    val copyItems = shoppingRepo.observeItems(copyId).first()
    assertEquals(3, copyItems.size)

    shoppingRepo.setListArchived(copyId, true)
    var lists = shoppingRepo.shoppingLists.first()
    assertTrue(lists.first { it.id == copyId }.isArchived)
    assertEquals("Sunday Market", lists.first { it.id == tripId }.name)

    shoppingRepo.deleteList(copyId)
    lists = shoppingRepo.shoppingLists.first()
    assertFalse(lists.any { it.id == copyId })
  }

  @Test
  fun shoppingDuplicateMerging_combinesCompatibleUnitsAndKeepsIncompatibleUnitsSeparate() = runBlocking {
    val shoppingRepo = ShoppingRepository(Phase6FakeShoppingDao())
    shoppingRepo.ensureDefaultList()

    // 500 g + 1 kg -> 1.5 kg while preserving both recipe & restock provenance
    shoppingRepo.addRecipeIngredients(
      ingredients = listOf(
        RecipeIngredient("i1", "tomato", "Tomato", 500.0, "g", IngredientCategory.PRODUCE),
      ),
      recipeTitle = "Tomato Pasta",
    )
    shoppingRepo.addRestockingRecommendation(
      RestockingRecommendation(
        itemId = "inv_tomato",
        canonicalKey = "tomato",
        displayName = "Tomato",
        category = InventoryCategory.VEGETABLES,
        currentSummary = "0 g",
        reason = "Below minimum stock threshold",
        suggestedBuyQuantity = 1.0,
        suggestedUnit = "kg",
        isEstimate = false,
        hasSufficientHistory = true,
      ),
    )

    val mergedItems = shoppingRepo.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first()
    assertEquals(1, mergedItems.size)
    assertEquals("1.5 kg", mergedItems.first().quantity)
    assertTrue(mergedItems.first().sourceRecipeTitle?.contains("Tomato Pasta") == true)
    assertTrue(mergedItems.first().sourceInventoryRef?.contains("Restock:inv_tomato") == true)

    // Adding an incompatible unit ("2 whole") must stay separate rather than corrupting "1.5 kg"
    shoppingRepo.addRecipeIngredients(
      ingredients = listOf(
        RecipeIngredient("i2", "tomato", "Tomato", 2.0, "whole", IngredientCategory.PRODUCE),
      ),
      recipeTitle = "Caprese Salad",
    )
    val separatedItems = shoppingRepo.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first()
    assertEquals(2, separatedItems.size)
  }

  @Test
  fun shoppingToInventoryReceiving_flagsDuplicateInStockAndAddsOnlyConfirmedItems() = runBlocking {
    val shoppingRepo = ShoppingRepository(Phase6FakeShoppingDao())
    val invRepo = InventoryRepository(Phase6FakeInventoryDao())
    val planningRepo = PlanningRepository(Phase6FakePlanningDao())
    val coordinator = KitchenWorkflowCoordinator(planningRepo, shoppingRepo, invRepo, newRecipeRepository())

    // Existing stock of Spinach to trigger duplicate awareness
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "s1",
          displayName = "Baby Spinach",
          canonicalKey = "spinach",
          category = InventoryCategory.VEGETABLES,
          quantity = 200.0,
          unit = "g",
          storageLocationId = "loc_fridge",
          expiryDateMillis = System.currentTimeMillis() + 4 * 86_400_000L,
          expiryDateSource = ExpiryDateSource.USER_ENTERED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
    )

    shoppingRepo.ensureDefaultList()
    shoppingRepo.addManualItem(ShoppingRepository.DEFAULT_LIST_ID, "Spinach", "250 g", IngredientCategory.PRODUCE)
    shoppingRepo.addManualItem(ShoppingRepository.DEFAULT_LIST_ID, "Oats", "500 g", IngredientCategory.PANTRY)
    val shopItems = shoppingRepo.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first()
    // Mark both checked
    shopItems.forEach { shoppingRepo.toggleChecked(it) }

    val checked = shoppingRepo.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first().filter { it.isChecked }
    val invItems = invRepo.items.first()
    val recentPurchase = PurchaseRecord(
      id = "pur_recent",
      storeName = "Corner Market",
      purchaseDateMillis = System.currentTimeMillis() - 3_600_000L,
      currencySymbol = "$",
      source = InventoryInputSource.SHOPPING_RECEIPT,
      lineItems = listOf(
        PurchaseLineItem(
          id = "pl_spinach",
          canonicalKey = "spinach",
          displayName = "Spinach",
          category = InventoryCategory.VEGETABLES,
          expectedQuantity = 200.0,
          receivedQuantity = 200.0,
          unit = "g",
          isConfirmedReceived = true,
        ),
      ),
    )
    val candidates = shoppingRepo.buildPurchaseReviewCandidates(checked, invItems, recentPurchases = listOf(recentPurchase))
    assertEquals(2, candidates.size)
    val spinachCand = candidates.first { it.lineItem.canonicalKey == "spinach" }
    assertNotNull(spinachCand.matchedInventoryName)
    assertTrue(spinachCand.potentialDuplicatePurchase)
    assertFalse(candidates.first { it.lineItem.canonicalKey == "oats" }.potentialDuplicatePurchase)

    // User confirms ONLY Oats (unchecks Spinach during review)
    val reviewed = candidates.map { cand ->
      if (cand.lineItem.canonicalKey == "spinach") {
        cand.copy(lineItem = cand.lineItem.copy(isConfirmedReceived = false))
      } else cand
    }

    val result = coordinator.confirmShoppingCheckoutToInventory(
      storeName = "Fresh Market",
      currencySymbol = "$",
      candidates = reviewed,
      removeConfirmedFromShoppingList = true,
    )
    assertTrue(result is WorkflowExecutionResult.Success)
    val afterInv = invRepo.items.first()
    assertTrue(afterInv.any { it.canonicalKey == "oats" })
    assertEquals(1, afterInv.first { it.canonicalKey == "spinach" }.batches.size) // Spinach NOT duplicated!
    val remainingShop = shoppingRepo.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first()
    assertEquals(1, remainingShop.size)
    assertEquals("spinach", remainingShop.first().normalizedKey)
  }

  @Test
  fun mealPlanToShoppingCalculation_subtractsInventoryWithoutDoubleCountingAndFlagsUncertainStock() {
    val now = System.currentTimeMillis()
    val invRepo = InventoryRepository(Phase6FakeInventoryDao())
    runBlocking {
      // 300 g chicken breast in fridge, plus Spinach with UNKNOWN quantity (null)
      invRepo.saveStagedCandidates(
        listOf(
          StagedInventoryCandidate(
            tempId = "c1",
            displayName = "Chicken Breast",
            canonicalKey = "chicken breast",
            category = InventoryCategory.MEAT,
            quantity = 300.0,
            unit = "g",
            storageLocationId = "loc_fridge",
            expiryDateMillis = now + 5 * 86_400_000L,
            expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
            source = InventoryInputSource.MANUAL_ENTRY,
            verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
            requiresConfirmation = false,
          ),
          StagedInventoryCandidate(
            tempId = "c2",
            displayName = "Spinach",
            canonicalKey = "spinach",
            category = InventoryCategory.VEGETABLES,
            quantity = null,
            unit = "",
            storageLocationId = "loc_fridge",
            expiryDateMillis = now + 3 * 86_400_000L,
            expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
            source = InventoryInputSource.MANUAL_ENTRY,
            verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
            requiresConfirmation = false,
          ),
        ),
      )
    }
    val inventory = runBlocking { invRepo.items.first() }

    val r1 = testRecipe(
      id = "r1",
      title = "Grilled Chicken Bowl",
      servings = 2,
      ingredients = listOf(
        RecipeIngredient("r1_i1", "Chicken Breast", "chicken", 200.0, "g", IngredientCategory.MEAT_SEAFOOD),
        RecipeIngredient("r1_i2", "Spinach", "spinach", 100.0, "g", IngredientCategory.PRODUCE),
      ),
    )
    val r2 = testRecipe(
      id = "r2",
      title = "Chicken Stir Fry",
      servings = 2,
      ingredients = listOf(
        RecipeIngredient("r2_i1", "Chicken Breast", "chicken", 300.0, "g", IngredientCategory.MEAT_SEAFOOD),
      ),
    )

    val today = LocalDateHelper.todayKey()
    // r1 scaled 2 -> 4 servings needs 400 g chicken + 200 g spinach
    // r2 at 2 servings needs 300 g chicken -> total chicken needed = 700 g - 300 g stock = 400 g shortfall (PARTIAL)
    val entries = listOf(
      MealPlanEntry("m1", today, MealSlotType.LUNCH, recipeId = r1.id, servings = 4),
      MealPlanEntry("m2", today, MealSlotType.DINNER, recipeId = r2.id, servings = 2),
    )

    val needs = MealPlanShoppingEngine.calculateShoppingNeeds(
      entries = entries,
      recipesById = mapOf(r1.id to r1, r2.id to r2),
      inventory = inventory,
      nowMs = now,
    )

    val chickenNeed = needs.first { it.canonicalKey == "chicken" }
    assertEquals(PlanIngredientNeedStatus.PARTIAL, chickenNeed.status)
    assertEquals(700.0, chickenNeed.requiredQuantity!!, 0.1)
    assertEquals(300.0, chickenNeed.availableInventoryQuantity!!, 0.1)
    assertEquals(400.0, chickenNeed.shortfallQuantity!!, 0.1)

    val spinachNeed = needs.first { it.canonicalKey == "spinach" }
    assertEquals(PlanIngredientNeedStatus.UNCERTAIN_QTY, spinachNeed.status)
    assertTrue(spinachNeed.hasUncertainInventory)
    assertTrue(spinachNeed.isSelectedForList)
  }

  @Test
  fun mealPlanLifecycle_repeatMoveDuplicateSwapAndConflictDetection() = runBlocking {
    val planningRepo = PlanningRepository(Phase6FakePlanningDao())
    val today = "2026-12-07"
    val r1 = RecipeCatalogSeed.recipes.first()
    val r2 = RecipeCatalogSeed.recipes.last()

    val created = planningRepo.scheduleMeal(
      dateKey = today,
      slotType = MealSlotType.DINNER,
      recipe = r1,
      servings = 2,
      repeatType = RepeatScheduleType.WEEKLY,
      repeatOccurrences = 2,
    )
    assertEquals(2, created.size)
    assertEquals("2026-12-14", created[1].localDateKey)

    // Duplicate into same slot triggers conflict insight
    val dup = planningRepo.duplicateMealEntry(created[0].id, today, MealSlotType.DINNER)
    assertNotNull(dup)
    val allEntries = planningRepo.mealPlanEntries.first()
    val insights = MealPlanShoppingEngine.buildEntryInsights(
      entries = allEntries,
      recipesById = RecipeCatalogSeed.recipes.associateBy { it.id },
      inventory = emptyList(),
      prefs = UserPreferences(),
    )
    assertTrue(insights[created[0].id]!!.hasSlotConflict)

    planningRepo.moveMealEntry(dup!!.id, "2026-12-08", MealSlotType.LUNCH)
    planningRepo.replaceMealRecipe(dup.id, r2, keepServings = false)
    planningRepo.updateMealStatus(dup.id, MealPlanStatus.COMPLETED)

    val updatedDup = planningRepo.mealPlanEntries.first().first { it.id == dup.id }
    assertEquals("2026-12-08", updatedDup.localDateKey)
    assertEquals(MealSlotType.LUNCH, updatedDup.slotType)
    assertEquals(r2.id, updatedDup.recipeId)
    assertEquals(MealPlanStatus.COMPLETED, updatedDup.status)
  }

  @Test
  fun recurringTaskCompletion_automaticallySchedulesNextWeeklyOccurrence() = runBlocking {
    val planningRepo = PlanningRepository(Phase6FakePlanningDao())
    val task = planningRepo.addOrUpdateTask(
      KitchenTask(
        id = "t_clean",
        title = "Fridge Freshness Audit",
        type = KitchenTaskType.EXPIRY_FOLLOWUP,
        priority = TaskPriority.HIGH,
        localDateKey = "2026-12-07",
        dueAtMillis = LocalDateHelper.startOfDayMillis("2026-12-07"),
        recurrenceRule = TaskRecurrenceRule.WEEKLY,
      ),
    )

    planningRepo.toggleTaskCompleted(task.id)
    val tasks = planningRepo.kitchenTasks.first()
    assertEquals(2, tasks.size)
    val completed = tasks.first { it.id == task.id }
    val next = tasks.first { it.id != task.id }
    assertTrue(completed.isCompleted)
    assertFalse(next.isCompleted)
    assertEquals("2026-12-14", next.localDateKey)
    assertEquals(TaskRecurrenceRule.WEEKLY, next.recurrenceRule)
  }

  @Test
  fun mealPrepSession_reservesWithoutMutatingInventoryUntilConfirmedAndCreatesLeftoverBatch() = runBlocking {
    val planningRepo = PlanningRepository(Phase6FakePlanningDao())
    val invRepo = InventoryRepository(Phase6FakeInventoryDao())
    val now = System.currentTimeMillis()

    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "i_quinoa",
          displayName = "Quinoa",
          canonicalKey = "quinoa",
          category = InventoryCategory.PANTRY,
          quantity = 500.0,
          unit = "g",
          storageLocationId = "loc_pantry",
          expiryDateMillis = now + 30 * 86_400_000L,
          expiryDateSource = ExpiryDateSource.USER_ENTERED,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
    )

    val prepRecipe = testRecipe(
      id = "r_prep",
      title = "Quinoa Prep Bowl",
      servings = 2,
      ingredients = listOf(
        RecipeIngredient("p1", "quinoa", "Quinoa", 150.0, "g", IngredientCategory.PANTRY),
      ),
    )

    val invBefore = invRepo.items.first()
    val session = planningRepo.buildSessionPlan(
      title = "Sunday Quinoa Prep",
      scheduledDateKey = "2026-12-06",
      selectedRecipes = listOf(prepRecipe to 4), // needs 300 g
      inventory = invBefore,
    )
    planningRepo.saveMealPrepSession(session)

    // Reservation ONLY: stock remains 500 g until user confirms!
    assertTrue(session.allocations.all { it.isReservedOnly && !it.isConsumptionConfirmed })
    assertEquals(300.0, session.allocations.first().reservedQuantity!!, 0.1)
    assertEquals(500.0, invRepo.items.first().first().batches.first().quantity!!, 0.1)

    // Confirm prep completion & record leftover container
    val (deducted, leftovers) = planningRepo.confirmMealPrepConsumptionAndSaveLeftovers(
      session = session,
      inventoryRepository = invRepo,
      recordLeftoverBatch = true,
      leftoverName = "Cooked Quinoa Bowls",
      leftoverQty = 4.0,
      leftoverUnit = "servings",
      leftoverStorageId = "loc_fridge",
      leftoverExpiryMillis = now + 4 * 86_400_000L,
    )
    assertEquals(1, deducted)
    assertEquals(1, leftovers)

    val invAfter = invRepo.items.first()
    val quinoaAfter = invAfter.first { it.canonicalKey == "quinoa" }
    assertEquals(200.0, quinoaAfter.batches.first().quantity!!, 0.1)
    val leftoverItem = invAfter.first { it.category == InventoryCategory.LEFTOVERS }
    assertEquals("Cooked Quinoa Bowls", leftoverItem.displayName)
    assertEquals(4.0, leftoverItem.batches.first().quantity!!, 0.1)
  }

  @Test
  fun smartScheduling_excludesAllergiesAndEnforcesStrictDietWhileBoostingExpiringItems() = runBlocking {
    val invRepo = InventoryRepository(Phase6FakeInventoryDao())
    val now = System.currentTimeMillis()
    invRepo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "exp_salmon",
          displayName = "Salmon Fillet",
          canonicalKey = "salmon",
          category = InventoryCategory.SEAFOOD,
          quantity = 300.0,
          unit = "g",
          storageLocationId = "loc_fridge",
          expiryDateMillis = now + 86_400_000L, // expires tomorrow!
          expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
          requiresConfirmation = false,
        ),
      ),
    )

    val safeExpiringRecipe = testRecipe(
      id = "r_safe",
      title = "Herbed Salmon Plate",
      ingredients = listOf(RecipeIngredient("s1", "salmon", "Salmon Fillet", 250.0, "g", IngredientCategory.MEAT_SEAFOOD)),
      dietary = listOf(DietaryTag.GLUTEN_FREE),
    )
    val allergyRecipe = testRecipe(
      id = "r_peanut",
      title = "Peanut Salmon Noodles",
      ingredients = listOf(
        RecipeIngredient("s2", "salmon", "Salmon Fillet", 250.0, "g", IngredientCategory.MEAT_SEAFOOD),
        RecipeIngredient("s3", "peanut butter", "Peanut Butter", 30.0, "g", IngredientCategory.PANTRY),
      ),
      dietary = listOf(DietaryTag.GLUTEN_FREE),
    )
    val nonGfRecipe = testRecipe(
      id = "r_gluten",
      title = "Breaded Salmon Pasta",
      ingredients = listOf(RecipeIngredient("s4", "salmon", "Salmon Fillet", 250.0, "g", IngredientCategory.MEAT_SEAFOOD)),
      dietary = emptyList(),
    )

    val suggestions = SmartSchedulingEngine.generateSuggestions(
      recipes = listOf(allergyRecipe, nonGfRecipe, safeExpiringRecipe),
      savedRecipeIds = emptySet(),
      inventory = invRepo.items.first(),
      existingEntries = emptyList(),
      prefs = UserPreferences(
        allergies = setOf(AllergyOption.PEANUTS),
        strictDietaryTags = setOf(DietaryTag.GLUTEN_FREE),
      ),
      targetDateKey = "2026-12-07",
      nowMs = now,
    )

    assertEquals(1, suggestions.size)
    assertEquals("r_safe", suggestions.first().recipe.id)
    assertTrue(suggestions.first().isEstimate)
    assertTrue(suggestions.first().usesExpiringIngredients.isNotEmpty())
  }

  @Test
  fun workflowCoordinator_executesUseFirstWorkflowAndSupportsSafeUndo() = runBlocking {
    val planningRepo = PlanningRepository(Phase6FakePlanningDao())
    val shoppingRepo = ShoppingRepository(Phase6FakeShoppingDao())
    val invRepo = InventoryRepository(Phase6FakeInventoryDao())
    val coordinator = KitchenWorkflowCoordinator(planningRepo, shoppingRepo, invRepo, newRecipeRepository())

    val recipe = RecipeCatalogSeed.recipes.first()
    val result = coordinator.executeExpiryRecipeScheduleAndShop(
      recipe = recipe,
      dateKey = "2026-12-07",
      slotType = MealSlotType.DINNER,
      servings = 2,
      missingCandidates = emptyList(),
    )
    assertTrue(result is WorkflowExecutionResult.Success)
    val audit = (result as WorkflowExecutionResult.Success).auditEntry!!
    assertEquals(1, planningRepo.mealPlanEntries.first().size)
    assertEquals(1, planningRepo.kitchenTasks.first().size)

    val undone = coordinator.undoWorkflow(audit)
    assertTrue(undone)
    assertEquals(0, planningRepo.mealPlanEntries.first().size)
    assertEquals(0, planningRepo.kitchenTasks.first().size)
    assertTrue(planningRepo.workflowAuditLogs.first().first().isUndone)
  }

  @Test
  fun localDateHelper_computesWeekAndMonthBoundariesCleanly() {
    val week = LocalDateHelper.weekKeysStartingFrom("2026-12-09")
    assertEquals(7, week.size)
    val nextMonth = LocalDateHelper.plusMonths("2026-12-15", 1)
    assertEquals("2027-01-15", nextMonth)
    val monthDays = LocalDateHelper.monthDayKeys("2026-12-09")
    assertEquals(31, monthDays.size)
    assertEquals("2026-12-01", monthDays.first())
    assertEquals("2026-12-31", monthDays.last())
  }
}
