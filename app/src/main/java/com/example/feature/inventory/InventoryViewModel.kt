package com.example.feature.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.data.BulkOperationSummary
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryAnalyticsEngine
import com.example.core.inventory.InventoryAnalyticsSnapshot
import com.example.core.inventory.InventoryFilterEngine
import com.example.core.inventory.InventorySyncProvider
import com.example.core.inventory.InventorySyncResult
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.MultiSourceInventoryAdapters
import com.example.core.inventory.RestockingAndWasteEngine
import com.example.core.inventory.RestockingRecommendation
import com.example.core.inventory.UseFirstCandidate
import com.example.core.model.AutomationExecutionLog
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.InventoryAlert
import com.example.core.model.InventoryAutomationRule
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFilterState
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.InventorySavedView
import com.example.core.model.InventorySortOption
import com.example.core.model.KitchenPermission
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.RecipeIngredient
import com.example.core.model.StorageLocation
import com.example.core.model.StorageLocationType
import com.example.core.model.UserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class InventoryWorkspaceTab(val label: String) {
  STOCK("Stock"),
  USE_FIRST("Use First"),
  RESTOCKING("Restock"),
  STORAGE("Storage"),
  RECEIVING("Receive"),
  ALERTS("Alerts & Rules"),
  ANALYTICS("Insights"),
  SYNC("Sync & Backup"),
}

data class StorageOverviewEntry(
  val location: StorageLocation,
  val activeBatchCount: Int,
  val parentName: String?,
)

data class InventoryWorkspaceUiState(
  val isAdvancedDashboard: Boolean = false,
  val activeTab: InventoryWorkspaceTab = InventoryWorkspaceTab.STOCK,
  val filter: InventoryFilterState = InventoryFilterState(),
  val savedViews: List<InventorySavedView> = emptyList(),
  val items: List<InventoryItem> = emptyList(),
  val totalActiveIngredients: Int = 0,
  val totalActiveBatches: Int = 0,
  val lowStockItems: List<InventoryItem> = emptyList(),
  val approachingExpiryItems: List<InventoryItem> = emptyList(),
  val recentlyAddedItems: List<InventoryItem> = emptyList(),
  val recentlyConsumedEvents: List<InventoryEventRecord> = emptyList(),
  val storageLocations: List<StorageLocation> = emptyList(),
  val storageOverview: List<StorageOverviewEntry> = emptyList(),
  val useFirstQueue: List<UseFirstCandidate> = emptyList(),
  val restockingSuggestions: List<RestockingRecommendation> = emptyList(),
  val alerts: List<InventoryAlert> = emptyList(),
  val notificationPrefs: InventoryNotificationPreferences = InventoryNotificationPreferences(),
  val automationRules: List<InventoryAutomationRule> = emptyList(),
  val automationLogs: List<AutomationExecutionLog> = emptyList(),
  val analytics: InventoryAnalyticsSnapshot = InventoryAnalyticsSnapshot(),
  val purchaseRecords: List<PurchaseRecord> = emptyList(),
  val stagedReceivingLines: List<PurchaseLineItem> = emptyList(),
  val receivingStoreName: String = "Local Store",
  val selectionMode: Boolean = false,
  val selectedItemIds: Set<String> = emptySet(),
  val lastBulkSummary: BulkOperationSummary? = null,
  val lastUndoableEvent: InventoryEventRecord? = null,
  val statusMessage: String? = null,
  val exportedJson: String? = null,
  val healthSummary: String = "All caught up",
  val activeWorkspaceId: String? = null,
  val activeWorkspaceName: String = "Personal Kitchen",
  val isSharedWorkspace: Boolean = false,
  val canEditSharedInventory: Boolean = true,
  val availableHouseholds: List<Household> = emptyList(),
)

class InventoryViewModel(
  private val inventoryRepository: InventoryRepository,
  private val recipeRepository: RecipeRepository,
  private val shoppingRepository: ShoppingRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val adapters: MultiSourceInventoryAdapters,
  private val syncProvider: InventorySyncProvider,
  private val householdRepository: HouseholdRepository? = null,
) : ViewModel() {

  private val _isAdvancedDashboard = MutableStateFlow(false)
  private val _activeTab = MutableStateFlow(InventoryWorkspaceTab.STOCK)
  private val _filter = MutableStateFlow(InventoryFilterState())
  private val _selectionMode = MutableStateFlow(false)
  private val _selectedItemIds = MutableStateFlow<Set<String>>(emptySet())
  private val _lastBulkSummary = MutableStateFlow<BulkOperationSummary?>(null)
  private val _lastUndoableEvent = MutableStateFlow<InventoryEventRecord?>(null)
  private val _statusMessage = MutableStateFlow<String?>(null)
  private val _exportedJson = MutableStateFlow<String?>(null)
  private val _stagedReceivingLines = MutableStateFlow<List<PurchaseLineItem>>(emptyList())
  private val _receivingStoreName = MutableStateFlow("Local Store")

  init {
    viewModelScope.launch {
      inventoryRepository.ensureDefaultsInitialized()
      val prefs = userPreferencesRepository.preferences.first().inventoryNotificationPreferences
      inventoryRepository.refreshAlertsAndRunLowRiskAutomation(prefs)
    }
  }

  private val coreDataFlow = combine(
    inventoryRepository.items,
    inventoryRepository.storageLocations,
    inventoryRepository.events,
    inventoryRepository.purchaseRecords,
    inventoryRepository.savedViews,
  ) { items, locs, events, purchases, views ->
    CoreInventoryData(items, locs, events, purchases, views)
  }

  private val householdsFlow = householdRepository?.households ?: flowOf(emptyList())
  private val membersFlow = householdRepository?.allMembers ?: flowOf(emptyList())

  private val opsDataFlow = combine(
    inventoryRepository.alerts,
    inventoryRepository.automationRules,
    inventoryRepository.automationLogs,
    userPreferencesRepository.preferences,
    combine(householdsFlow, membersFlow) { h, m -> h to m },
  ) { alerts, rules, logs, prefs, hhPair ->
    OpsInventoryData(alerts, rules, logs, prefs, hhPair.first, hhPair.second)
  }

  private val uiControlFlow = combine(
    _isAdvancedDashboard,
    _activeTab,
    _filter,
    combine(_selectionMode, _selectedItemIds) { m, ids -> m to ids },
    combine(_lastBulkSummary, _lastUndoableEvent, _statusMessage, _exportedJson) { b, u, s, j ->
      QuadState(b, u, s, j)
    },
  ) { adv, tab, filter, sel, quad ->
    UiControlState(adv, tab, filter, sel.first, sel.second, quad)
  }

  val uiState: StateFlow<InventoryWorkspaceUiState> = combine(
    coreDataFlow,
    opsDataFlow,
    uiControlFlow,
    combine(_stagedReceivingLines, _receivingStoreName) { lines, store -> lines to store },
  ) { core, ops, ctrl, rcv ->
    val activeMemberIds = ops.members.filter {
      (it.userId == ops.prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.associateBy { it.householdId }
    val activeHouseholds = ops.households.filter { !it.isDeleted && it.id in activeMemberIds }
    val validWorkspaceId = ops.prefs.activeWorkspaceId?.takeIf { wid -> activeHouseholds.any { it.id == wid } }
    val activeHousehold = activeHouseholds.firstOrNull { it.id == validWorkspaceId }
    val activeMember = validWorkspaceId?.let { activeMemberIds[it] }
    val canEdit = if (activeHousehold == null) true else {
      HouseholdPermissionEngine.checkPermission(activeMember, activeHousehold, KitchenPermission.EDIT_INVENTORY).allowed
    }

    val workspaceItems = core.items.filter { item ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = item.workspaceId,
        isPrivatePersonal = false,
        activeWorkspaceId = validWorkspaceId,
      )
    }

    val storageMap = core.locations.associateBy { it.id }
    val filtered = InventoryFilterEngine.apply(workspaceItems, ctrl.filter, storageMap)
    val activeItems = workspaceItems.filter { !it.isArchived }
    val allRecipes = recipeRepository.getAllRecipes()

    val lowStock = activeItems.filter { InventoryUnitAggregator.isLowStock(it) }
    val approachingExpiry = activeItems.filter { item ->
      item.activeBatches.any { b ->
        val st = FreshnessIntelligence.evaluateBatchStatus(b)
        st == InventoryFreshnessStatus.USE_SOON || st == InventoryFreshnessStatus.EXPIRED || st == InventoryFreshnessStatus.POSSIBLE_SPOILAGE
      }
    }
    val recentlyAdded = activeItems.sortedByDescending { it.createdAtMillis }.take(5)
    val recentlyConsumed = core.events.filter {
      !it.isUndone && it.eventType in setOf(
        InventoryEventType.RECIPE_COOKING,
        InventoryEventType.MANUAL_CONSUMPTION,
        InventoryEventType.HOUSEHOLD_USE,
        InventoryEventType.SPOILAGE_DISCARD,
      )
    }.take(6)

    val batchCounts = activeItems.flatMap { it.activeBatches }.groupingBy { it.storageLocationId }.eachCount()
    val storageOverview = core.locations.map { loc ->
      StorageOverviewEntry(
        location = loc,
        activeBatchCount = batchCounts[loc.id] ?: 0,
        parentName = loc.parentLocationId?.let { storageMap[it]?.name },
      )
    }

    val useFirst = RestockingAndWasteEngine.buildUseFirstQueue(activeItems, allRecipes, core.events)
    val restocking = RestockingAndWasteEngine.buildRestockingRecommendations(activeItems, core.events)
    val analytics = InventoryAnalyticsEngine.compute(workspaceItems, core.events, core.purchases, core.locations)

    val now = System.currentTimeMillis()
    val visibleAlerts = ops.alerts.filter {
      !it.isDismissed && (it.snoozedUntilMillis == null || it.snoozedUntilMillis <= now)
    }

    val healthText = when {
      activeItems.isEmpty() -> "No stock tracked yet in ${activeHousehold?.name ?: "Personal Kitchen"} — tap + Add Stock"
      approachingExpiry.isNotEmpty() -> "${approachingExpiry.size} item(s) need attention soon"
      lowStock.isNotEmpty() -> "${lowStock.size} item(s) at or below minimum stock"
      else -> "${activeItems.size} active ingredient(s) look well stocked"
    }

    InventoryWorkspaceUiState(
      isAdvancedDashboard = ctrl.isAdvancedDashboard,
      activeTab = ctrl.activeTab,
      filter = ctrl.filter,
      savedViews = core.savedViews,
      items = filtered,
      totalActiveIngredients = activeItems.size,
      totalActiveBatches = activeItems.sumOf { it.activeBatches.size },
      lowStockItems = lowStock,
      approachingExpiryItems = approachingExpiry,
      recentlyAddedItems = recentlyAdded,
      recentlyConsumedEvents = recentlyConsumed,
      storageLocations = core.locations,
      storageOverview = storageOverview,
      useFirstQueue = useFirst,
      restockingSuggestions = restocking,
      alerts = visibleAlerts,
      notificationPrefs = ops.prefs.inventoryNotificationPreferences,
      automationRules = ops.rules,
      automationLogs = ops.logs,
      analytics = analytics,
      purchaseRecords = core.purchases,
      stagedReceivingLines = rcv.first,
      receivingStoreName = rcv.second,
      selectionMode = ctrl.selectionMode,
      selectedItemIds = ctrl.selectedItemIds,
      lastBulkSummary = ctrl.quad.bulkSummary,
      lastUndoableEvent = ctrl.quad.undoableEvent,
      statusMessage = ctrl.quad.statusMessage,
      exportedJson = ctrl.quad.exportedJson,
      healthSummary = healthText,
      activeWorkspaceId = validWorkspaceId,
      activeWorkspaceName = activeHousehold?.name ?: "Personal Kitchen",
      isSharedWorkspace = activeHousehold != null,
      canEditSharedInventory = canEdit,
      availableHouseholds = activeHouseholds,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = InventoryWorkspaceUiState(),
  )

  fun switchWorkspace(workspaceId: String?) {
    viewModelScope.launch {
      userPreferencesRepository.setActiveWorkspace(workspaceId)
    }
  }

  fun toggleDashboardMode() {
    _isAdvancedDashboard.value = !_isAdvancedDashboard.value
  }

  fun selectTab(tab: InventoryWorkspaceTab) {
    _activeTab.value = tab
  }

  fun updateSearchQuery(query: String) {
    _filter.value = _filter.value.copy(searchQuery = query)
  }

  fun selectCategoryFilter(category: InventoryCategory?) {
    _filter.value = _filter.value.copy(category = if (_filter.value.category == category) null else category)
  }

  fun selectStorageFilter(storageId: String?) {
    _filter.value = _filter.value.copy(storageLocationId = if (_filter.value.storageLocationId == storageId) null else storageId)
  }

  fun selectFreshnessFilter(status: InventoryFreshnessStatus?) {
    _filter.value = _filter.value.copy(freshnessStatus = if (_filter.value.freshnessStatus == status) null else status)
  }

  fun toggleLowStockFilter() {
    _filter.value = _filter.value.copy(lowStockOnly = !_filter.value.lowStockOnly)
  }

  fun cycleOpenedFilter() {
    val next = when (_filter.value.openedOnly) {
      null -> true
      true -> false
      false -> null
    }
    _filter.value = _filter.value.copy(openedOnly = next)
  }

  fun toggleIncludeArchived() {
    _filter.value = _filter.value.copy(includeArchived = !_filter.value.includeArchived)
  }

  fun updateSort(sortOption: InventorySortOption) {
    _filter.value = _filter.value.copy(sortOption = sortOption)
  }

  fun updateBatchCodeFilter(query: String) {
    _filter.value = _filter.value.copy(batchCodeQuery = query)
  }

  fun clearFilters() {
    _filter.value = InventoryFilterState()
  }

  fun saveCurrentFilterView(name: String) {
    viewModelScope.launch {
      inventoryRepository.saveCustomView(name, _filter.value)
      _statusMessage.value = "Saved view \"$name\"."
    }
  }

  fun applySavedView(view: InventorySavedView) {
    _filter.value = view.filter
    _activeTab.value = InventoryWorkspaceTab.STOCK
  }

  fun deleteSavedView(id: String) {
    viewModelScope.launch { inventoryRepository.deleteSavedView(id) }
  }

  // --- Consumption & Undo ---

  fun quickConsumeItem(item: InventoryItem, batchId: String?, deductQty: Double?, eventType: InventoryEventType) {
    if (!uiState.value.canEditSharedInventory) {
      _statusMessage.value = "You have view-only inventory permissions in ${uiState.value.activeWorkspaceName}."
      return
    }
    viewModelScope.launch {
      val userPrefs = userPreferencesRepository.preferences.first()
      val evt = inventoryRepository.recordConsumptionOrAdjustment(
        itemId = item.id,
        batchId = batchId,
        eventType = eventType,
        quantityToDeduct = deductQty,
        prefs = userPrefs.inventoryNotificationPreferences,
      )
      if (evt != null) {
        _lastUndoableEvent.value = evt
        _statusMessage.value = "Logged ${eventType.label} for ${item.displayName}."
      }
    }
  }

  fun undoLastConsumptionEvent() {
    val evt = _lastUndoableEvent.value ?: return
    viewModelScope.launch {
      if (inventoryRepository.undoInventoryEvent(evt.id)) {
        _lastUndoableEvent.value = null
        _statusMessage.value = "Undid update to ${evt.itemDisplayName}."
      }
    }
  }

  // --- Bulk Selection & Edits ---

  fun toggleSelectionMode(forceValue: Boolean? = null) {
    val next = forceValue ?: !_selectionMode.value
    _selectionMode.value = next
    if (!next) _selectedItemIds.value = emptySet()
  }

  fun toggleItemSelection(itemId: String) {
    val cur = _selectedItemIds.value
    _selectedItemIds.value = if (itemId in cur) cur - itemId else cur + itemId
  }

  fun bulkUpdateCategory(category: InventoryCategory) {
    val ids = _selectedItemIds.value
    if (ids.isEmpty()) return
    viewModelScope.launch {
      val sum = inventoryRepository.bulkUpdateCategory(ids, category)
      _lastBulkSummary.value = sum
      _selectionMode.value = false
      _selectedItemIds.value = emptySet()
      _statusMessage.value = formatBulkStatus(sum)
    }
  }

  fun bulkMoveStorage(storageId: String) {
    val ids = _selectedItemIds.value
    if (ids.isEmpty()) return
    viewModelScope.launch {
      val sum = inventoryRepository.bulkMoveStorage(ids, storageId)
      _lastBulkSummary.value = sum
      _selectionMode.value = false
      _selectedItemIds.value = emptySet()
      _statusMessage.value = formatBulkStatus(sum)
    }
  }

  fun bulkSetArchived(archived: Boolean) {
    val ids = _selectedItemIds.value
    if (ids.isEmpty()) return
    viewModelScope.launch {
      val sum = inventoryRepository.bulkSetArchived(ids, archived)
      _lastBulkSummary.value = sum
      _selectionMode.value = false
      _selectedItemIds.value = emptySet()
      _statusMessage.value = formatBulkStatus(sum)
    }
  }

  fun confirmBulkDelete() {
    val ids = _selectedItemIds.value
    if (ids.isEmpty()) return
    viewModelScope.launch {
      val sum = inventoryRepository.bulkDelete(ids)
      _lastBulkSummary.value = null
      _selectionMode.value = false
      _selectedItemIds.value = emptySet()
      _statusMessage.value = formatBulkStatus(sum)
    }
  }

  fun undoLastBulkOperation() {
    val summary = _lastBulkSummary.value ?: return
    viewModelScope.launch {
      inventoryRepository.undoBulkCategoryAndStorage(summary)
      _lastBulkSummary.value = null
      _statusMessage.value = "Undid ${summary.operationLabel}."
    }
  }

  private fun formatBulkStatus(summary: BulkOperationSummary): String =
    if (summary.failedIds.isEmpty()) {
      "${summary.operationLabel}: updated ${summary.succeededIds.size} item(s)."
    } else {
      "${summary.operationLabel}: ${summary.succeededIds.size} succeeded, ${summary.failedIds.size} failed."
    }

  // --- Storage CRUD ---

  fun saveStorageLocation(
    name: String,
    type: StorageLocationType,
    parentId: String?,
    capacityNote: String,
    capacityMax: Int?,
    existingId: String? = null,
  ) {
    viewModelScope.launch {
      inventoryRepository.addOrUpdateStorageLocation(name, type, parentId, capacityNote, capacityMax, existingId)
      _statusMessage.value = "Saved storage \"$name\"."
    }
  }

  fun deleteStorageLocation(locationId: String) {
    viewModelScope.launch {
      inventoryRepository.deleteCustomStorageLocation(locationId)
      _statusMessage.value = "Removed custom storage location (items moved to Pantry)."
    }
  }

  // --- Restocking -> Shopping List ---

  fun addRestockingItemToShoppingList(rec: RestockingRecommendation) {
    viewModelScope.launch {
      val ing = RecipeIngredient(
        id = "restock_${rec.itemId}",
        name = rec.displayName,
        normalizedKey = rec.canonicalKey,
        baseQuantity = rec.suggestedBuyQuantity,
        unit = rec.suggestedUnit,
        category = rec.category.toRecipeCategory(),
      )
      shoppingRepository.addSingleRecipeIngredient(ing, "Restocking Suggestion")
      _statusMessage.value = "Added ${rec.displayName} to Weekly Groceries."
    }
  }

  fun addAllRestockingToShoppingList() {
    val list = uiState.value.restockingSuggestions
    if (list.isEmpty()) return
    viewModelScope.launch {
      val ingredients = list.map { rec ->
        RecipeIngredient(
          id = "restock_${rec.itemId}",
          name = rec.displayName,
          normalizedKey = rec.canonicalKey,
          baseQuantity = rec.suggestedBuyQuantity,
          unit = rec.suggestedUnit,
          category = rec.category.toRecipeCategory(),
        )
      }
      val count = shoppingRepository.addRecipeIngredients(ingredients = ingredients, recipeTitle = "Inventory Restock")
      _statusMessage.value = "Added $count restocking item(s) to Weekly Groceries."
    }
  }

  // --- Purchase Receiving Workflow ---

  fun loadReceivingFromShoppingList() {
    viewModelScope.launch {
      val shopItems = shoppingRepository.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first()
      val staged = adapters.fromShoppingItems(shopItems)
      _stagedReceivingLines.value = staged
      _receivingStoreName.value = "Weekly Groceries"
      _statusMessage.value = if (staged.isEmpty()) "Weekly Groceries is empty." else "Loaded ${staged.size} item(s). Confirm what actually arrived."
    }
  }

  fun parseReceiptForReceiving(rawReceiptText: String) {
    viewModelScope.launch {
      val currency = userPreferencesRepository.preferences.first().currencySymbol
      val parsed = adapters.fromReceiptText(rawReceiptText, currency)
      if (parsed == null) {
        _statusMessage.value = "Enter receipt lines first."
      } else {
        _receivingStoreName.value = parsed.storeName
        _stagedReceivingLines.value = parsed.lineItems
        _statusMessage.value = parsed.statusMessage
      }
    }
  }

  fun updateReceivingLine(lineId: String, receivedQtyText: String, confirmed: Boolean, discrepancyNote: String? = null) {
    val qty = receivedQtyText.toDoubleOrNull()
    _stagedReceivingLines.value = _stagedReceivingLines.value.map { line ->
      if (line.id == lineId) {
        line.copy(
          receivedQuantity = qty,
          isConfirmedReceived = confirmed,
          discrepancyNote = discrepancyNote ?: line.discrepancyNote,
        )
      } else line
    }
  }

  fun confirmStagedReceiving(source: InventoryInputSource) {
    val lines = _stagedReceivingLines.value
    if (lines.none { it.isConfirmedReceived }) {
      _statusMessage.value = "Select at least one received item to confirm into inventory."
      return
    }
    viewModelScope.launch {
      val currency = userPreferencesRepository.preferences.first().currencySymbol
      val savedCount = inventoryRepository.confirmPurchaseReceiving(
        storeName = _receivingStoreName.value,
        purchaseDateMillis = System.currentTimeMillis(),
        currencySymbol = currency,
        source = source,
        lineItems = lines,
      )
      _stagedReceivingLines.value = emptyList()
      _statusMessage.value = "Confirmed $savedCount received item(s) into inventory."
    }
  }

  // --- Alerts, Notification Prefs, Automation ---

  fun markAlertReviewed(alertId: String) {
    viewModelScope.launch {
      inventoryRepository.markAlertReviewed(alertId)
      _statusMessage.value = "Alert marked as reviewed."
    }
  }

  fun snoozeAlert(alertId: String) {
    viewModelScope.launch {
      inventoryRepository.snoozeAlert(alertId)
      _statusMessage.value = "Alert snoozed for 24 hours."
    }
  }

  fun dismissAlert(alertId: String) {
    viewModelScope.launch { inventoryRepository.dismissAlert(alertId) }
  }

  fun updateNotificationPreferences(transform: (InventoryNotificationPreferences) -> InventoryNotificationPreferences) {
    viewModelScope.launch {
      userPreferencesRepository.updateInventoryNotificationPreferences(transform)
      val next = userPreferencesRepository.preferences.first().inventoryNotificationPreferences
      inventoryRepository.refreshAlertsAndRunLowRiskAutomation(next)
    }
  }

  fun toggleAutomationRuleAutoRun(rule: InventoryAutomationRule) {
    if (!rule.actionType.isLowRisk) {
      _statusMessage.value = "High-risk stock deductions always require manual confirmation."
      return
    }
    viewModelScope.launch {
      inventoryRepository.updateAutomationRule(rule.copy(autoRunEnabled = !rule.autoRunEnabled))
    }
  }

  fun toggleAutomationRulePaused(rule: InventoryAutomationRule) {
    viewModelScope.launch {
      inventoryRepository.updateAutomationRule(rule.copy(isPaused = !rule.isPaused))
    }
  }

  // --- Sync & Backup ---

  fun attemptCloudSync() {
    viewModelScope.launch {
      val items = inventoryRepository.items.first()
      when (val res = syncProvider.syncWithCloud(items)) {
        is InventorySyncResult.Synced -> _statusMessage.value = "Synced ${res.uploadedCount} uploaded, ${res.downloadedCount} downloaded."
        is InventorySyncResult.ConflictDetected -> _statusMessage.value = "Found ${res.conflicts.size} sync conflict(s) requiring review."
        is InventorySyncResult.NotConfiguredGuestOnly -> _statusMessage.value = res.message
      }
    }
  }

  fun exportBackupJson() {
    viewModelScope.launch {
      _exportedJson.value = inventoryRepository.exportInventoryJson()
    }
  }

  fun dismissExportedJson() {
    _exportedJson.value = null
  }

  fun importBackupJson(rawJson: String) {
    viewModelScope.launch {
      val count = inventoryRepository.importInventoryJson(rawJson)
      _statusMessage.value = if (count > 0) "Imported $count item(s) locally." else "No valid items found in backup JSON."
    }
  }

  fun clearAllGuestInventory() {
    viewModelScope.launch {
      inventoryRepository.clearAllInventoryData()
      _statusMessage.value = "Cleared all local inventory records."
    }
  }

  fun dismissStatus() {
    _statusMessage.value = null
  }

  private data class CoreInventoryData(
    val items: List<InventoryItem>,
    val locations: List<StorageLocation>,
    val events: List<InventoryEventRecord>,
    val purchases: List<PurchaseRecord>,
    val savedViews: List<InventorySavedView>,
  )

  private data class OpsInventoryData(
    val alerts: List<InventoryAlert>,
    val rules: List<InventoryAutomationRule>,
    val logs: List<AutomationExecutionLog>,
    val prefs: UserPreferences,
    val households: List<Household>,
    val members: List<HouseholdMember>,
  )

  private data class QuadState(
    val bulkSummary: BulkOperationSummary?,
    val undoableEvent: InventoryEventRecord?,
    val statusMessage: String?,
    val exportedJson: String?,
  )

  private data class UiControlState(
    val isAdvancedDashboard: Boolean,
    val activeTab: InventoryWorkspaceTab,
    val filter: InventoryFilterState,
    val selectionMode: Boolean,
    val selectedItemIds: Set<String>,
    val quad: QuadState,
  )

  class Factory(
    private val inventoryRepository: InventoryRepository,
    private val recipeRepository: RecipeRepository,
    private val shoppingRepository: ShoppingRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val adapters: MultiSourceInventoryAdapters,
    private val syncProvider: InventorySyncProvider,
    private val householdRepository: HouseholdRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      InventoryViewModel(
        inventoryRepository = inventoryRepository,
        recipeRepository = recipeRepository,
        shoppingRepository = shoppingRepository,
        userPreferencesRepository = userPreferencesRepository,
        adapters = adapters,
        syncProvider = syncProvider,
        householdRepository = householdRepository,
      ) as T
  }
}
