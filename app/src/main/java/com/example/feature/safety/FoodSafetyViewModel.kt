package com.example.feature.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.StorageAndWasteAdviceRequest
import com.example.core.ai.validation.StorageAndWasteAdviceResult
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryAlertAndAutomationEngine
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.FoodSafetyAuditEntry
import com.example.core.model.FoodSafetyReferenceEntry
import com.example.core.model.FoodWasteAnalyticsSnapshot
import com.example.core.model.FoodWasteRecord
import com.example.core.model.FreshnessAssessmentOutput
import com.example.core.model.FreshnessObservationTag
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.InventoryAlert
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.KitchenPermission
import com.example.core.model.LeftoverRecord
import com.example.core.model.LeftoverStorageMethod
import com.example.core.model.RecallStatus
import com.example.core.model.RecallVerificationRecord
import com.example.core.model.StorageLocation
import com.example.core.model.UserPreferences
import com.example.core.model.WasteReason
import com.example.core.model.WasteReductionRecommendation
import com.example.core.safety.FoodFreshnessAssessmentEngine
import com.example.core.safety.FoodSafetyReferenceCatalog
import com.example.core.safety.FoodWasteAndRecommendationEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class FoodSafetyWorkspaceTab(val label: String) {
  OVERVIEW("Freshness"),
  WASTE_SAVINGS("Waste & Impact"),
  LEFTOVERS("Leftovers"),
  STORAGE_RECALL("Guides & Recalls"),
}

data class BatchAssessmentItem(
  val item: InventoryItem,
  val batch: InventoryPackageBatch,
  val storageLocation: StorageLocation?,
  val assessment: FreshnessAssessmentOutput,
)

data class FoodSafetyUiState(
  val activeTab: FoodSafetyWorkspaceTab = FoodSafetyWorkspaceTab.OVERVIEW,
  val selectedCategoryFilter: InventoryCategory? = null,
  val selectedDaysWindowFilter: Int = 30,
  val activeWorkspaceId: String? = null,
  val activeWorkspaceName: String = "Personal Kitchen",
  val isSharedWorkspace: Boolean = false,
  val canEditSharedInventory: Boolean = true,
  val availableHouseholds: List<Household> = emptyList(),
  val allItems: List<InventoryItem> = emptyList(),
  val allAssessments: List<BatchAssessmentItem> = emptyList(),
  val needsAttentionAssessments: List<BatchAssessmentItem> = emptyList(),
  val pastDateCount: Int = 0,
  val useSoonCount: Int = 0,
  val uncertainDateCount: Int = 0,
  val inspectionNeededCount: Int = 0,
  val activeAlerts: List<InventoryAlert> = emptyList(),
  val recommendations: List<WasteReductionRecommendation> = emptyList(),
  val forgottenItems: List<InventoryItem> = emptyList(),
  val wasteAnalytics: FoodWasteAnalyticsSnapshot = FoodWasteAnalyticsSnapshot(),
  val wasteRecords: List<FoodWasteRecord> = emptyList(),
  val activeLeftovers: List<LeftoverRecord> = emptyList(),
  val pastLeftovers: List<LeftoverRecord> = emptyList(),
  val storageReferences: List<FoodSafetyReferenceEntry> = FoodSafetyReferenceCatalog.entries,
  val regionGuidanceNote: String = "",
  val recallVerifications: List<RecallVerificationRecord> = emptyList(),
  val recallStatusMessage: String = "Optional recall check not configured in offline/local mode.",
  val safetyAuditLogs: List<FoodSafetyAuditEntry> = emptyList(),
  val notificationPrefs: InventoryNotificationPreferences = InventoryNotificationPreferences(),
  val userPreferences: UserPreferences = UserPreferences(),
  val aiAdvice: StorageAndWasteAdviceResult? = null,
  val isLoadingAi: Boolean = false,
  val statusMessage: String? = null,
)

class FoodSafetyViewModel(
  private val inventoryRepository: InventoryRepository,
  private val foodSafetyRepository: FoodSafetyRepository,
  private val recipeRepository: RecipeRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val aiGateway: AiGateway,
  initialTab: FoodSafetyWorkspaceTab = FoodSafetyWorkspaceTab.OVERVIEW,
  private val householdRepository: HouseholdRepository? = null,
) : ViewModel() {

  private val _activeTab = MutableStateFlow(initialTab)
  private val _categoryFilter = MutableStateFlow<InventoryCategory?>(null)
  private val _daysWindowFilter = MutableStateFlow(30)
  private val _recallMessage = MutableStateFlow("Optional recall feed is unconfigured in offline mode. Verify official local advisories directly.")
  private val _aiAdvice = MutableStateFlow<StorageAndWasteAdviceResult?>(null)
  private val _isLoadingAi = MutableStateFlow(false)
  private val _statusMessage = MutableStateFlow<String?>(null)

  init {
    viewModelScope.launch {
      inventoryRepository.ensureDefaultsInitialized()
      val prefs = userPreferencesRepository.preferences.first().inventoryNotificationPreferences
      inventoryRepository.refreshAlertsAndRunLowRiskAutomation(prefs)
    }
  }

  private val invStreamsFlow = combine(
    inventoryRepository.items,
    inventoryRepository.storageLocations,
    inventoryRepository.alerts,
    inventoryRepository.events,
    inventoryRepository.purchaseRecords,
  ) { items, locs, alerts, events, purchases ->
    listOf(items, locs, alerts, events, purchases)
  }

  private val safetyStreamsFlow = combine(
    foodSafetyRepository.wasteRecords,
    foodSafetyRepository.leftovers,
    foodSafetyRepository.recallVerifications,
    foodSafetyRepository.safetyAuditLogs,
    userPreferencesRepository.preferences,
  ) { wastes, leftovers, recalls, audits, prefs ->
    listOf(wastes, leftovers, recalls, audits, prefs)
  }

  private val householdsFlow = householdRepository?.households ?: flowOf(emptyList())
  private val membersFlow = householdRepository?.allMembers ?: flowOf(emptyList())

  private val controlsFlow = combine(
    combine(_activeTab, _categoryFilter, _daysWindowFilter) { t, c, d -> Triple(t, c, d) },
    combine(_recallMessage, _aiAdvice, _isLoadingAi, _statusMessage) { r, a, l, s -> QuadCtrl(r, a, l, s) },
    combine(householdsFlow, membersFlow) { h, m -> h to m },
  ) { nav, extra, hhPair ->
    listOf(nav, extra, hhPair.first, hhPair.second)
  }

  @Suppress("UNCHECKED_CAST")
  val uiState: StateFlow<FoodSafetyUiState> = combine(
    invStreamsFlow,
    safetyStreamsFlow,
    controlsFlow,
  ) { invList, safetyList, ctrlList ->
    val allItems = invList[0] as List<InventoryItem>
    val locs = invList[1] as List<StorageLocation>
    val storedAlerts = invList[2] as List<InventoryAlert>
    val events = invList[3] as List<com.example.core.model.InventoryEventRecord>
    val purchases = invList[4] as List<com.example.core.model.PurchaseRecord>

    val allWastes = safetyList[0] as List<FoodWasteRecord>
    val allLeftovers = safetyList[1] as List<LeftoverRecord>
    val allRecalls = safetyList[2] as List<RecallVerificationRecord>
    val allAudits = safetyList[3] as List<FoodSafetyAuditEntry>
    val prefs = safetyList[4] as UserPreferences

    val navTriple = ctrlList[0] as Triple<FoodSafetyWorkspaceTab, InventoryCategory?, Int>
    val extra = ctrlList[1] as QuadCtrl
    val allHouseholds = ctrlList[2] as List<Household>
    val allMembers = ctrlList[3] as List<HouseholdMember>

    val activeMemberByHh = allMembers.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.associateBy { it.householdId }
    val activeHouseholds = allHouseholds.filter { !it.isDeleted && it.id in activeMemberByHh }
    val validWorkspaceId = prefs.activeWorkspaceId?.takeIf { wid -> activeHouseholds.any { it.id == wid } }
    val activeHousehold = activeHouseholds.firstOrNull { it.id == validWorkspaceId }
    val currentMember = validWorkspaceId?.let { activeMemberByHh[it] }
    val canEdit = if (activeHousehold == null) true else {
      HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.EDIT_INVENTORY).allowed
    }

    val workspaceItems = allItems.filter { item ->
      !item.isArchived && HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = item.workspaceId,
        isPrivatePersonal = false,
        activeWorkspaceId = validWorkspaceId,
      )
    }
    val categoryFilter = navTriple.second
    val filteredItems = if (categoryFilter == null) workspaceItems else workspaceItems.filter { it.category == categoryFilter }

    val locsById = locs.associateBy { it.id }
    val now = System.currentTimeMillis()
    val windowCutoff = now - navTriple.third * 86_400_000L

    val batchAssessments = filteredItems.flatMap { item ->
      item.activeBatches.map { batch ->
        val out = FoodFreshnessAssessmentEngine.assessBatch(
          itemName = item.displayName,
          category = item.category,
          batch = batch,
          storageLocation = locsById[batch.storageLocationId],
          alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
          nowMs = now,
        )
        BatchAssessmentItem(item, batch, locsById[batch.storageLocationId], out)
      }
    }.sortedBy {
      when (it.assessment.assessedStatus) {
        AssessedFreshnessStatus.PAST_DATE -> 0
        AssessedFreshnessStatus.NEEDS_INSPECTION -> 1
        AssessedFreshnessStatus.USE_SOON -> 2
        AssessedFreshnessStatus.FRESHNESS_UNCERTAIN -> 3
        AssessedFreshnessStatus.FRESH -> 4
      }
    }

    val attentionList = batchAssessments.filter { it.assessment.assessedStatus.needsAttention }
    val workspaceWastes = allWastes.filter { w ->
      w.recordedAtMillis >= windowCutoff &&
        (categoryFilter == null || w.category == categoryFilter) &&
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(w.workspaceId, false, validWorkspaceId)
    }
    val workspaceLeftovers = allLeftovers.filter { l ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(l.workspaceId, false, validWorkspaceId)
    }
    val activeLeftovers = workspaceLeftovers.filter { !it.isConfirmedConsumed && !it.isConfirmedDiscarded }
    val pastLeftovers = workspaceLeftovers.filter { it.isConfirmedConsumed || it.isConfirmedDiscarded }

    val alerts = InventoryAlertAndAutomationEngine.evaluateAlerts(
      inventory = workspaceItems,
      existingAlerts = storedAlerts,
      prefs = prefs.inventoryNotificationPreferences,
      nowMs = now,
      storageLocations = locs,
    ).filter { !it.isDismissed && (it.snoozedUntilMillis == null || it.snoozedUntilMillis <= now) }

    val allRecipes = recipeRepository.getAllRecipes()
    val recs = FoodWasteAndRecommendationEngine.generateRecommendations(
      inventory = workspaceItems,
      leftovers = activeLeftovers,
      recipes = allRecipes,
      mealPlanEntries = emptyList(),
      wasteRecords = workspaceWastes,
      storageLocations = locs,
      allergies = prefs.allergies,
      strictDietaryTags = prefs.strictDietaryTags,
      alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
      nowMs = now,
    )
    val forgotten = FoodWasteAndRecommendationEngine.findForgottenOrLowUsageItems(
      inventory = workspaceItems,
      events = events,
      staleDaysThreshold = 14,
      nowMs = now,
    ).map { it.item }
    val analytics = FoodWasteAndRecommendationEngine.computeAnalytics(
      wasteRecords = workspaceWastes,
      events = events,
      leftovers = workspaceLeftovers,
      purchases = purchases,
    )

    val visibleItemIds = workspaceItems.map { it.id }.toSet()
    val workspaceRecalls = allRecalls.filter { it.inventoryItemId in visibleItemIds }
    val workspaceAudits = allAudits.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(it.workspaceId, false, validWorkspaceId)
    }

    FoodSafetyUiState(
      activeTab = navTriple.first,
      selectedCategoryFilter = categoryFilter,
      selectedDaysWindowFilter = navTriple.third,
      activeWorkspaceId = validWorkspaceId,
      activeWorkspaceName = activeHousehold?.name ?: "Personal Kitchen",
      isSharedWorkspace = activeHousehold != null,
      canEditSharedInventory = canEdit,
      availableHouseholds = activeHouseholds,
      allItems = workspaceItems,
      allAssessments = batchAssessments,
      needsAttentionAssessments = attentionList,
      pastDateCount = batchAssessments.count { it.assessment.assessedStatus == AssessedFreshnessStatus.PAST_DATE },
      useSoonCount = batchAssessments.count { it.assessment.assessedStatus == AssessedFreshnessStatus.USE_SOON },
      uncertainDateCount = batchAssessments.count { it.assessment.assessedStatus == AssessedFreshnessStatus.FRESHNESS_UNCERTAIN },
      inspectionNeededCount = batchAssessments.count { it.assessment.assessedStatus == AssessedFreshnessStatus.NEEDS_INSPECTION },
      activeAlerts = alerts,
      recommendations = recs,
      forgottenItems = forgotten,
      wasteAnalytics = analytics,
      wasteRecords = workspaceWastes,
      activeLeftovers = activeLeftovers,
      pastLeftovers = pastLeftovers,
      storageReferences = FoodSafetyReferenceCatalog.entries,
      regionGuidanceNote = FoodSafetyReferenceCatalog.regionGuidanceNote(prefs.regionCode),
      recallVerifications = workspaceRecalls,
      recallStatusMessage = extra.recallMsg,
      safetyAuditLogs = workspaceAudits,
      notificationPrefs = prefs.inventoryNotificationPreferences,
      userPreferences = prefs,
      aiAdvice = extra.aiAdvice,
      isLoadingAi = extra.isLoadingAi,
      statusMessage = extra.statusMsg,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = FoodSafetyUiState(activeTab = initialTab),
  )

  fun selectTab(tab: FoodSafetyWorkspaceTab) { _activeTab.value = tab }
  fun toggleCategoryFilter(cat: InventoryCategory?) {
    _categoryFilter.value = if (_categoryFilter.value == cat) null else cat
  }
  fun setDaysWindowFilter(days: Int) { _daysWindowFilter.value = days }
  fun switchWorkspace(workspaceId: String?) {
    viewModelScope.launch { userPreferencesRepository.setActiveWorkspace(workspaceId) }
  }

  fun markBatchInspected(
    item: InventoryItem,
    batch: InventoryPackageBatch,
    tags: List<FreshnessObservationTag>,
    note: String,
  ) {
    val state = uiState.value
    viewModelScope.launch {
      foodSafetyRepository.markBatchPhysicallyInspected(
        batchId = batch.id,
        itemId = item.id,
        itemName = item.displayName,
        workspaceId = state.activeWorkspaceId,
        actorName = state.userPreferences.preferredName,
        observationTags = tags,
        packageConditionNote = note,
      )
      _statusMessage.value = "Logged physical inspection for ${item.displayName}."
    }
  }

  fun logWasteDisposal(
    item: InventoryItem,
    batch: InventoryPackageBatch,
    reason: WasteReason,
    qtyText: String,
    lossText: String,
    notes: String,
  ) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = foodSafetyRepository.recordConfirmedWasteDisposal(
        item = item,
        batchId = batch.id,
        itemName = item.displayName,
        category = item.category,
        reason = reason,
        disposedQuantity = qtyText.toDoubleOrNull() ?: batch.quantity,
        unit = batch.unit,
        estimatedFinancialLoss = lossText.toDoubleOrNull(),
        currencySymbol = state.userPreferences.currencySymbol,
        notes = notes,
        deductFromBatch = true,
        workspaceId = state.activeWorkspaceId,
        actorUserId = state.userPreferences.localUserId,
        actorName = state.userPreferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun markAlertReviewed(alertId: String) {
    viewModelScope.launch {
      inventoryRepository.markAlertReviewed(alertId)
      _statusMessage.value = "Marked alert reviewed."
    }
  }

  fun snoozeAlert(alertId: String) {
    viewModelScope.launch {
      inventoryRepository.snoozeAlert(alertId)
      _statusMessage.value = "Snoozed alert for 24h."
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

  fun saveManualLeftover(
    title: String,
    storageMethod: LeftoverStorageMethod,
    containerInfo: String,
    servingsText: String,
    unit: String,
    reviewDaysText: String,
  ) {
    if (title.isBlank()) {
      _statusMessage.value = "Enter a leftover meal name."
      return
    }
    val state = uiState.value
    val storageId = when (storageMethod) {
      LeftoverStorageMethod.FROZEN -> "loc_freezer"
      LeftoverStorageMethod.REFRIGERATED -> "loc_fridge"
      LeftoverStorageMethod.ROOM_TEMPERATURE, LeftoverStorageMethod.OTHER -> "loc_pantry"
    }
    viewModelScope.launch {
      foodSafetyRepository.saveLeftoverRecord(
        title = title,
        storageLocationId = storageId,
        storageMethod = storageMethod,
        containerInfo = containerInfo,
        servings = servingsText.toDoubleOrNull() ?: 2.0,
        unit = unit,
        qualityWindowDaysEstimate = reviewDaysText.toIntOrNull(),
        workspaceId = state.activeWorkspaceId,
        ownerMemberId = state.userPreferences.localUserId,
        ownerName = state.userPreferences.preferredName,
      )
      _statusMessage.value = "Saved leftover \"$title\"."
    }
  }

  fun logLeftoverReheating(
    leftoverId: String,
    servingsUsedText: String,
    method: String,
    tempConfirmed: Boolean,
  ) {
    val state = uiState.value
    viewModelScope.launch {
      val updated = foodSafetyRepository.logLeftoverReheatingAndServe(
        leftoverId = leftoverId,
        servingsUsed = servingsUsedText.toDoubleOrNull() ?: 1.0,
        reheatingMethod = method,
        temperatureConfirmed = tempConfirmed,
        actorName = state.userPreferences.preferredName,
      )
      _statusMessage.value = if (updated != null) {
        "Logged reheating on ${updated.title}."
      } else "Leftover not found."
    }
  }

  fun discardLeftover(leftoverId: String, reason: WasteReason, notes: String) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = foodSafetyRepository.discardLeftoverWithReason(
        leftoverId = leftoverId,
        reason = reason,
        notes = notes,
        actorUserId = state.userPreferences.localUserId,
        actorName = state.userPreferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun runRecallCheck(simulatedDemoMode: Boolean = false) {
    val state = uiState.value
    val mode = if (simulatedDemoMode) AiOperatingMode.DEMO_SIMULATED else AiOperatingMode.UNCONFIGURED
    viewModelScope.launch {
      val (msg, matches) = foodSafetyRepository.runRecallCheck(
        inventory = state.allItems,
        mode = mode,
        regionCode = state.userPreferences.regionCode,
      )
      _recallMessage.value = if (matches.isEmpty()) msg else "$msg • Found ${matches.size} potential match(es) to verify manually."
      _statusMessage.value = _recallMessage.value
    }
  }

  fun updateRecallStatus(record: RecallVerificationRecord, newStatus: RecallStatus, notes: String = "") {
    val state = uiState.value
    viewModelScope.launch {
      foodSafetyRepository.updateRecallVerificationStatus(
        record = record,
        newStatus = newStatus,
        memberName = state.userPreferences.preferredName,
        notes = notes,
      )
      _statusMessage.value = "Updated recall review to ${newStatus.label}."
    }
  }

  fun requestAiAdviceForItem(item: InventoryItem) {
    val prefs = uiState.value.userPreferences
    val firstBatch = item.activeBatches.firstOrNull()
    viewModelScope.launch {
      _isLoadingAi.value = true
      val res = aiGateway.adviseStorageAndWaste(
        StorageAndWasteAdviceRequest(
          itemName = item.displayName,
          categoryLabel = item.category.label,
          storageLocationName = item.primaryStorageId,
          isOpened = firstBatch?.isOpened == true,
          daysUntilRecordedDate = firstBatch?.let { FreshnessIntelligence.daysUntilExpiry(it) },
          allergies = prefs.allergies,
          strictDietaryTags = prefs.strictDietaryTags,
        ),
      )
      _isLoadingAi.value = false
      when (res) {
        is AiResult.Success -> _aiAdvice.value = res.data
        is AiResult.Failure -> _statusMessage.value = res.failure.message
      }
    }
  }

  fun dismissAiAdvice() { _aiAdvice.value = null }
  fun dismissStatus() { _statusMessage.value = null }

  private data class QuadCtrl(
    val recallMsg: String,
    val aiAdvice: StorageAndWasteAdviceResult?,
    val isLoadingAi: Boolean,
    val statusMsg: String?,
  )

  class Factory(
    private val inventoryRepository: InventoryRepository,
    private val foodSafetyRepository: FoodSafetyRepository,
    private val recipeRepository: RecipeRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiGateway: AiGateway,
    private val initialTab: FoodSafetyWorkspaceTab = FoodSafetyWorkspaceTab.OVERVIEW,
    private val householdRepository: HouseholdRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      FoodSafetyViewModel(
        inventoryRepository = inventoryRepository,
        foodSafetyRepository = foodSafetyRepository,
        recipeRepository = recipeRepository,
        userPreferencesRepository = userPreferencesRepository,
        aiGateway = aiGateway,
        initialTab = initialTab,
        householdRepository = householdRepository,
      ) as T
  }
}
