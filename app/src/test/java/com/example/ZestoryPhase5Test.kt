package com.example

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.data.InventoryRepository
import com.example.core.data.RecipeCatalogSeed
import com.example.core.database.AutomationExecutionLogEntity
import com.example.core.database.InventoryAlertEntity
import com.example.core.database.InventoryAutomationRuleEntity
import com.example.core.database.InventoryBatchEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.InventoryEventEntity
import com.example.core.database.InventorySavedViewEntity
import com.example.core.database.InventoryV2Dao
import com.example.core.database.ProductIdentityEntity
import com.example.core.database.PurchaseRecordEntity
import com.example.core.database.StorageLocationEntity
import com.example.core.inventory.BarcodeLookupResult
import com.example.core.inventory.ConflictResolutionChoice
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryAlertAndAutomationEngine
import com.example.core.inventory.InventoryAnalyticsEngine
import com.example.core.inventory.InventoryConflictResolver
import com.example.core.inventory.InventoryFilterEngine
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.InventorySyncResult
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.LocalOnlyGuestSyncProvider
import com.example.core.inventory.MultiSourceInventoryAdapters
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.inventory.RestockingAndWasteEngine
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.model.ExpiryDateSource
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFilterState
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.InventorySortOption
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.PurchaseLineItem
import com.example.core.model.StorageLocationType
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

private class FakeInventoryV2Dao : InventoryV2Dao {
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
  override suspend fun deleteEntry(id: String) {
    entriesFlow.value = entriesFlow.value.filterNot { it.id == id }
  }

  override fun observeBatches(): Flow<List<InventoryBatchEntity>> = batchesFlow
  override suspend fun getBatchesForItem(itemId: String): List<InventoryBatchEntity> =
    batchesFlow.value.filter { it.inventoryItemId == itemId }.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }
  override suspend fun getBatchById(batchId: String): InventoryBatchEntity? =
    batchesFlow.value.firstOrNull { it.id == batchId }
  override suspend fun upsertBatch(batch: InventoryBatchEntity) {
    batchesFlow.value = batchesFlow.value.filterNot { it.id == batch.id } + batch
  }
  override suspend fun deleteBatch(batchId: String) {
    batchesFlow.value = batchesFlow.value.filterNot { it.id == batchId }
  }
  override suspend fun deleteBatchesForItem(itemId: String) {
    batchesFlow.value = batchesFlow.value.filterNot { it.inventoryItemId == itemId }
  }

  override fun observeEvents(): Flow<List<InventoryEventEntity>> = eventsFlow.map { it.sortedByDescending { e -> e.createdAtMillis } }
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
  override suspend fun deleteAlert(id: String) {
    alertsFlow.value = alertsFlow.value.filterNot { it.id == id }
  }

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
  override suspend fun deleteSavedView(id: String) {
    viewsFlow.value = viewsFlow.value.filterNot { it.id == id }
  }

  override suspend fun clearAllEntries() { entriesFlow.value = emptyList() }
  override suspend fun clearAllBatches() { batchesFlow.value = emptyList() }
  override suspend fun clearAllEvents() { eventsFlow.value = emptyList() }
  override suspend fun clearAllPurchases() { purchasesFlow.value = emptyList() }
  override suspend fun clearAllAlerts() { alertsFlow.value = emptyList() }
}

class ZestoryPhase5Test {

  private fun newRepo(): InventoryRepository = InventoryRepository(FakeInventoryV2Dao())

  @Test
  fun batchSeparationAndUnitCompatibleAggregation_keepsDistinctBatchesAndConvertsUnitsSafely() = runBlocking {
    val repo = newRepo()
    val now = System.currentTimeMillis()
    val milkOpened = StagedInventoryCandidate(
      tempId = "c1",
      displayName = "Whole Milk",
      canonicalKey = "whole milk",
      category = InventoryCategory.DAIRY,
      quantity = 500.0,
      unit = "ml",
      storageLocationId = "loc_fridge",
      expiryDateMillis = now + 2 * 86_400_000L,
      expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
      isOpened = true,
      batchLabel = "Opened Carton",
      source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
      requiresConfirmation = false,
    )
    val milkUnopened = StagedInventoryCandidate(
      tempId = "c2",
      displayName = "Whole Milk",
      canonicalKey = "whole milk",
      category = InventoryCategory.DAIRY,
      quantity = 1.0,
      unit = "L",
      storageLocationId = "loc_fridge",
      expiryDateMillis = now + 10 * 86_400_000L,
      expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
      isOpened = false,
      batchLabel = "Sealed Carton",
      source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
      requiresConfirmation = false,
    )

    repo.saveStagedCandidates(listOf(milkOpened, milkUnopened), mergeUnderSameCanonicalItem = true)
    val items = repo.items.first()
    assertEquals(1, items.size)
    assertEquals(2, items.first().batches.size) // Separate packages never combined into one!

    val agg = InventoryUnitAggregator.aggregateItemStock(items.first())
    assertTrue(agg.hasCompatibleUnitsOnly)
    assertEquals(1500.0, agg.totalQuantity!!, 0.01) // 500 ml + 1 L = 1500 ml
    assertTrue(agg.displaySummary.contains("1.5 L"))
  }

  @Test
  fun duplicateCanonicalDetectionAndIncompatibleUnits_neverCorruptCounts() = runBlocking {
    val repo = newRepo()
    val c1 = StagedInventoryCandidate(
      tempId = "1", displayName = "Spinach", canonicalKey = "spinach",
      category = InventoryCategory.VEGETABLES, quantity = 250.0, unit = "g",
      storageLocationId = "loc_fridge", source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
    )
    val c2 = StagedInventoryCandidate(
      tempId = "2", displayName = "Spinach", canonicalKey = "spinach",
      category = InventoryCategory.VEGETABLES, quantity = 2.0, unit = "bunches",
      storageLocationId = "loc_fridge", source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
    )
    repo.saveStagedCandidates(listOf(c1, c2), mergeUnderSameCanonicalItem = true)
    assertNotNull(repo.findPotentialDuplicate("spinach"))

    val agg = InventoryUnitAggregator.aggregateItemStock(repo.items.first().first())
    assertFalse(agg.hasCompatibleUnitsOnly)
    assertNull(agg.totalQuantity)
    assertTrue(agg.displaySummary.contains("250 g"))
    assertTrue(agg.displaySummary.contains("2 bunches"))
  }

  @Test
  fun nestedStorageCreationAndDeletion_movesAffectedItemsSafelyToPantry() = runBlocking {
    val repo = newRepo()
    repo.ensureDefaultsInitialized()
    repo.addOrUpdateStorageLocation(
      name = "Top Spice Shelf",
      type = StorageLocationType.SHELF,
      parentLocationId = "loc_pantry",
      userCapacityNote = "12 jars max",
      userCapacityMaxItems = 12,
      existingId = "loc_custom_shelf",
    )
    val locs = repo.storageLocations.first()
    val custom = locs.firstOrNull { it.id == "loc_custom_shelf" }
    assertNotNull(custom)
    assertEquals("loc_pantry", custom!!.parentLocationId)

    repo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "s1", displayName = "Cumin", canonicalKey = "cumin",
          category = InventoryCategory.SPICES, quantity = 50.0, unit = "g",
          storageLocationId = "loc_custom_shelf", source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
        ),
      ),
    )

    repo.deleteCustomStorageLocation("loc_custom_shelf")
    val itemAfter = repo.items.first().first()
    assertEquals("loc_pantry", itemAfter.primaryStorageId)
    assertEquals("loc_pantry", itemAfter.batches.first().storageLocationId)
  }

  @Test
  fun consumptionPartialDeductionAndUndo_restoresPreviousStockAndLogsAudit() = runBlocking {
    val repo = newRepo()
    repo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "g1", displayName = "Garlic", canonicalKey = "garlic",
          category = InventoryCategory.VEGETABLES, quantity = 6.0, unit = "cloves",
          storageLocationId = "loc_pantry", source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
        ),
      ),
    )
    val item = repo.items.first().first()
    val batch = item.batches.first()

    val evt = repo.recordConsumptionOrAdjustment(
      itemId = item.id,
      batchId = batch.id,
      eventType = InventoryEventType.MANUAL_CONSUMPTION,
      quantityToDeduct = 2.0,
      note = "Used for stir fry",
    )
    assertNotNull(evt)
    assertEquals(4.0, repo.items.first().first().batches.first().quantity!!, 0.01)

    assertTrue(repo.undoInventoryEvent(evt!!.id))
    assertEquals(6.0, repo.items.first().first().batches.first().quantity!!, 0.01)
    assertTrue(repo.events.first().any { it.eventType == InventoryEventType.UNDO_REVERT })
  }

  @Test
  fun recipeMatchingAndPostCookDeductionPreview_prioritizesEarliestExpiringBatch() = runBlocking {
    val repo = newRepo()
    val now = System.currentTimeMillis()
    val chickenRecipe = RecipeCatalogSeed.recipes.first() // Pan-Seared Lemon Herb Salmon uses salmon/asparagus/tomato/lemon/garlic/olive oil
    val garlicEarly = StagedInventoryCandidate(
      tempId = "ge", displayName = "Garlic", canonicalKey = "garlic",
      category = InventoryCategory.VEGETABLES, quantity = 4.0, unit = "cloves",
      storageLocationId = "loc_pantry", expiryDateMillis = now + 1 * 86_400_000L,
      batchLabel = "Expiring Soon", source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
    )
    val garlicLate = StagedInventoryCandidate(
      tempId = "gl", displayName = "Garlic", canonicalKey = "garlic",
      category = InventoryCategory.VEGETABLES, quantity = 10.0, unit = "cloves",
      storageLocationId = "loc_pantry", expiryDateMillis = now + 20 * 86_400_000L,
      batchLabel = "Fresh Bulb", source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
    )
    repo.saveStagedCandidates(listOf(garlicEarly, garlicLate), mergeUnderSameCanonicalItem = true)
    val inventory = repo.items.first()

    val checks = InventoryRecipeBridge.compareRecipeAgainstInventory(chickenRecipe, inventory, chickenRecipe.defaultServings)
    val garlicCheck = checks.firstOrNull { it.ingredient.normalizedKey == "garlic" }
    assertNotNull(garlicCheck)
    assertEquals(RecipeIngredientStockMatch.AVAILABLE_SUFFICIENT, garlicCheck!!.matchStatus)

    val deductions = InventoryRecipeBridge.proposePostCookDeductions(chickenRecipe, inventory, chickenRecipe.defaultServings)
    val garlicDed = deductions.firstOrNull { it.inventoryItemName == "Garlic" }
    assertNotNull(garlicDed)
    assertEquals("Expiring Soon", garlicDed!!.batchLabel) // FEFO selected earliest expiry batch!

    val deductedCount = repo.applyPostCookDeductions(chickenRecipe.id, chickenRecipe.title, listOf(garlicDed))
    assertEquals(1, deductedCount)
    val updatedEarlyBatch = repo.items.first().first().batches.first { it.batchLabel == "Expiring Soon" }
    assertTrue(updatedEarlyBatch.quantity!! < 4.0)
  }

  @Test
  fun barcodeLookup_neverFabricatesUnknownProductsAndSeparatesDemoMode() = runBlocking {
    val registry = AiProviderRegistry()
    val gateway = ZestoryAiModule.createDefaultGateway(registry)
    val adapters = MultiSourceInventoryAdapters(gateway)

    // Unconfigured mode -> NotConfigured (never fabricates!)
    registry.setOperatingMode(AiOperatingMode.UNCONFIGURED)
    val unconf = adapters.fromBarcode("999999999999", "US")
    assertTrue(unconf is BarcodeLookupResult.NotConfigured)

    // Demo simulated mode -> known demo barcode matches with simulated flag; unknown barcode -> NoMatch
    registry.setOperatingMode(AiOperatingMode.DEMO_SIMULATED)
    val demoMatch = adapters.fromBarcode("004119601012", "US")
    assertTrue(demoMatch is BarcodeLookupResult.Matched && demoMatch.isSimulatedDemo)

    val noMatch = adapters.fromBarcode("123456789012", "US")
    assertTrue(noMatch is BarcodeLookupResult.NoMatch)
  }

  @Test
  fun packagedLabelAndReceiptReceiving_preserveUnconfirmedStateUntilUserConfirms() = runBlocking {
    val repo = newRepo()
    val gateway = ZestoryAiModule.createDefaultGateway(AiProviderRegistry())
    val adapters = MultiSourceInventoryAdapters(gateway)

    val labelRes = adapters.fromPackagedLabel(
      rawLabelText = "Product: Almond Crackers\nContains: Tree Nuts\nNet: 150 g",
      imageBytes = null,
      localeCode = "en",
    )
    assertNotNull(labelRes)
    assertEquals("Almond Crackers", labelRes!!.productName.value)
    assertTrue(labelRes.allergens.contains("Tree Nuts"))
    assertFalse(labelRes.expiryDateReadable) // Did not invent expiry date!
    assertTrue(labelRes.safetyDisclaimer.contains("allergen-free"))

    val receipt = adapters.fromReceiptText("Green Grocer\nOat Milk 3.99\nBananas 2.50\nTOTAL 6.49", "$")
    assertNotNull(receipt)
    assertEquals(2, receipt!!.lineItems.size)
    // Nothing confirmed yet -> confirming 0 received items saves 0 items
    val savedZero = repo.confirmPurchaseReceiving(
      storeName = receipt.storeName,
      purchaseDateMillis = receipt.purchaseDateMillis,
      currencySymbol = "$",
      source = InventoryInputSource.RECEIPT_SCAN,
      lineItems = receipt.lineItems,
    )
    assertEquals(0, savedZero)
    assertEquals(0, repo.items.first().size)

    // Confirming only 1 line saves only that 1 confirmed line!
    val partiallyConfirmed = receipt.lineItems.mapIndexed { idx, line ->
      if (idx == 0) line.copy(receivedQuantity = 1.0, unit = "L", isConfirmedReceived = true) else line
    }
    val savedOne = repo.confirmPurchaseReceiving(
      storeName = receipt.storeName,
      purchaseDateMillis = receipt.purchaseDateMillis,
      currencySymbol = "$",
      source = InventoryInputSource.RECEIPT_SCAN,
      lineItems = partiallyConfirmed,
    )
    assertEquals(1, savedOne)
    assertEquals(1, repo.items.first().size)
  }

  @Test
  fun freshnessAlertsQuietHoursSnoozeAndAutomationSafetyRules() = runBlocking {
    val repo = newRepo()
    val now = System.currentTimeMillis()
    repo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "f1", displayName = "Greek Yogurt", canonicalKey = "greek yogurt",
          category = InventoryCategory.DAIRY, quantity = 1.0, unit = "tub",
          storageLocationId = "loc_fridge", expiryDateMillis = now + 86_400_000L, // 1 day left
          expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
          source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
        ),
      ),
    )
    val items = repo.items.first()
    val activePrefs = InventoryNotificationPreferences(expiryAlertsEnabled = true, quietHoursEnabled = false)
    val alerts = InventoryAlertAndAutomationEngine.evaluateAlerts(items, emptyList(), activePrefs, now)
    assertTrue(alerts.isNotEmpty())

    // During quiet hours matching current hour, no new alerts are generated
    val currentHour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val quietPrefs = InventoryNotificationPreferences(
      expiryAlertsEnabled = true,
      quietHoursEnabled = true,
      quietStartHour = currentHour,
      quietEndHour = (currentHour + 2) % 24,
    )
    val duringQuiet = InventoryAlertAndAutomationEngine.evaluateAlerts(items, emptyList(), quietPrefs, now)
    assertTrue(duringQuiet.isEmpty())

    // Snoozing suppresses alert until snooze expires
    repo.refreshAlertsAndRunLowRiskAutomation(activePrefs)
    val alertId = repo.alerts.first().first().id
    repo.snoozeAlert(alertId, durationMillis = 86_400_000L)
    val afterSnooze = InventoryAlertAndAutomationEngine.evaluateAlerts(items, repo.alerts.first(), activePrefs, now)
    assertTrue(afterSnooze.isEmpty())

    // High-risk post-cook deduction rule must default to confirmation-required (autoRunEnabled = false)
    val rules = repo.automationRules.first()
    val deductRule = rules.first { it.id == "rule_recipe_deduct_confirm" }
    assertFalse(deductRule.autoRunEnabled)
    assertFalse(deductRule.actionType.isLowRisk)
  }

  @Test
  fun bulkOperationsPartialFailureUndo_andRestockingSufficientHistoryGate() = runBlocking {
    val repo = newRepo()
    repo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "b1", displayName = "Oats", canonicalKey = "oats",
          category = InventoryCategory.GRAINS, quantity = 500.0, unit = "g",
          storageLocationId = "loc_pantry", source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
        ),
      ),
    )
    val oatsId = repo.items.first().first().id
    // Restocking engine should NOT invent restock when no consumption history and no min stock!
    val noHistoryRestock = RestockingAndWasteEngine.buildRestockingRecommendations(repo.items.first(), repo.events.first())
    assertTrue(noHistoryRestock.isEmpty())

    // Bulk move with one valid ID and one missing ID reports partial success & supports undo
    val bulkSummary = repo.bulkMoveStorage(setOf(oatsId, "missing_id"), "loc_freezer")
    assertEquals(listOf(oatsId), bulkSummary.succeededIds)
    assertEquals(listOf("missing_id"), bulkSummary.failedIds)
    assertEquals("loc_freezer", repo.items.first().first().primaryStorageId)

    repo.undoBulkCategoryAndStorage(bulkSummary)
    assertEquals("loc_pantry", repo.items.first().first().primaryStorageId)

    // Analytics stays grounded in actuals (no fabricated savings)
    val analytics = InventoryAnalyticsEngine.compute(repo.items.first(), repo.events.first(), repo.purchaseRecords.first(), repo.storageLocations.first())
    assertTrue(analytics.recordedSpendingByCurrency.isEmpty())
    assertEquals(0, analytics.recordedWasteEvents)
  }

  @Test
  fun syncConflictResolver_backupExportImport_andGuestOfflineMode() = runBlocking {
    val repo = newRepo()
    repo.saveStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "x1", displayName = "olive oil", canonicalKey = "olive oil",
          category = InventoryCategory.PANTRY, quantity = 750.0, unit = "ml",
          storageLocationId = "loc_pantry", source = InventoryInputSource.MANUAL_ENTRY,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED, requiresConfirmation = false,
        ),
      ),
    )
    val localItems = repo.items.first()
    val syncProvider = LocalOnlyGuestSyncProvider()
    assertFalse(syncProvider.isConfigured)
    assertTrue(syncProvider.syncWithCloud(localItems) is InventorySyncResult.NotConfiguredGuestOnly)

    val modifiedRemote = localItems.map { it.copy(displayName = "Extra Virgin Olive Oil", updatedAtMillis = it.updatedAtMillis + 5000) }
    val (keptLocal, conflicts) = InventoryConflictResolver.resolveConflicts(localItems, modifiedRemote)
    assertEquals(1, conflicts.size)
    assertEquals("Olive oil", keptLocal.first().displayName)

    val (chosenRemote, unresolved) = InventoryConflictResolver.resolveConflicts(
      localItems,
      modifiedRemote,
      userChoices = mapOf(localItems.first().id to ConflictResolutionChoice.KEEP_REMOTE),
    )
    assertTrue(unresolved.isEmpty())
    assertEquals("Extra Virgin Olive Oil", chosenRemote.first().displayName)

    // Backup JSON export -> clear -> import round-trip
    val json = repo.exportInventoryJson()
    repo.clearAllInventoryData()
    assertEquals(0, repo.items.first().size)
    val imported = repo.importInventoryJson(json)
    assertEquals(1, imported)
    assertEquals(1, repo.items.first().size)

    // Filter & Sort verification
    val filtered = InventoryFilterEngine.apply(
      repo.items.first(),
      InventoryFilterState(searchQuery = "olive", sortOption = InventorySortOption.NAME),
      repo.storageLocations.first().associateBy { it.id },
    )
    assertEquals(1, filtered.size)
    assertEquals(FreshnessIntelligence.evaluateBatchStatus(filtered.first().batches.first()), filtered.first().batches.first().freshnessStatus)
  }
}
