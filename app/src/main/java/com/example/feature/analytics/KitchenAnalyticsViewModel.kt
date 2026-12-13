package com.example.feature.analytics

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.gateway.AiGateway
import com.example.core.data.DashboardRepository
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.database.InsightFeedbackEntity
import com.example.core.intelligence.AnalyticsExportManager
import com.example.core.intelligence.KitchenAnalyticsEngine
import com.example.core.intelligence.KitchenIntelligenceAssistantEngine
import com.example.core.intelligence.PredictiveKitchenEngine
import com.example.core.intelligence.ReportExportFormat
import com.example.core.model.AnalyticsFilter
import com.example.core.model.AnalyticsReportScope
import com.example.core.model.AnalyticsTimeRangePreset
import com.example.core.model.AssistantActionKind
import com.example.core.model.AssistantActionPreview
import com.example.core.model.AssistantChatMessage
import com.example.core.model.DashboardLayoutSnapshot
import com.example.core.model.DashboardStagePreset
import com.example.core.model.DashboardWidgetSize
import com.example.core.model.DashboardWidgetType
import com.example.core.model.ExportedReportPayload
import com.example.core.model.FoodWasteRecord
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenInsightItem
import com.example.core.model.KitchenTask
import com.example.core.model.LeftoverRecord
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealType
import com.example.core.model.PurchaseRecord
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation
import com.example.core.model.UnifiedKitchenAnalyticsSnapshot
import com.example.core.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AnalyticsHubCategory(val label: String) {
  OVERVIEW("Overview"),
  INVENTORY("Inventory"),
  FRESHNESS("Freshness"),
  RECIPES("Recipes"),
  SHOPPING("Shopping"),
  MEAL_PLANNING("Meal Plan"),
  FOOD_WASTE("Food Waste"),
  HOUSEHOLD("Household"),
}

data class KitchenAnalyticsUiState(
  val isLoading: Boolean = true,
  val isRefreshing: Boolean = false,
  val selectedCategory: AnalyticsHubCategory = AnalyticsHubCategory.OVERVIEW,
  val filter: AnalyticsFilter = AnalyticsFilter(),
  val snapshot: UnifiedKitchenAnalyticsSnapshot? = null,
  val insights: List<KitchenInsightItem> = emptyList(),
  val dashboardLayout: DashboardLayoutSnapshot? = null,
  val defaultPreset: DashboardStagePreset = DashboardStagePreset.PERSONAL,
  val storageLocations: List<StorageLocation> = emptyList(),
  val householdMembers: List<HouseholdMember> = emptyList(),
  val activeHousehold: Household? = null,
  val currentMember: HouseholdMember? = null,
  val activityVisibleLimit: Int = 20,
  val assistantMessages: List<AssistantChatMessage> = emptyList(),
  val isAssistantThinking: Boolean = false,
  val statusMessage: String? = null,
)

private data class RawKitchenBundle(
  val prefs: UserPreferences,
  val inventory: List<InventoryItem>,
  val storageLocations: List<StorageLocation>,
  val events: List<InventoryEventRecord>,
  val purchases: List<PurchaseRecord>,
  val wasteRecords: List<FoodWasteRecord>,
  val leftovers: List<LeftoverRecord>,
  val savedIds: Set<String>,
  val shoppingLists: List<ShoppingListGroup>,
  val shoppingItems: List<ShoppingListItem>,
  val mealPlans: List<MealPlanEntry>,
  val tasks: List<KitchenTask>,
  val households: List<Household>,
  val allMembers: List<HouseholdMember>,
  val householdActivities: List<HouseholdActivityEntry>,
  val feedbackMap: Map<String, InsightFeedbackEntity>,
  val savedLayout: DashboardLayoutSnapshot?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class KitchenAnalyticsViewModel(
  private val userPreferencesRepository: UserPreferencesRepository,
  private val inventoryRepository: InventoryRepository,
  private val shoppingRepository: ShoppingRepository,
  private val planningRepository: PlanningRepository,
  private val foodSafetyRepository: FoodSafetyRepository,
  private val householdRepository: HouseholdRepository,
  private val recipeRepository: RecipeRepository,
  private val dashboardRepository: DashboardRepository,
  private val aiGateway: AiGateway,
) : ViewModel() {

  private val _filter = MutableStateFlow(AnalyticsFilter())
  private val _selectedCategory = MutableStateFlow(AnalyticsHubCategory.OVERVIEW)
  private val _refreshTick = MutableStateFlow(0L)
  private val _isRefreshing = MutableStateFlow(false)
  private val _activityLimit = MutableStateFlow(20)
  private val _assistantMessages = MutableStateFlow(
    listOf(
      AssistantChatMessage(
        id = "welcome",
        isUser = false,
        text = "Ask about expiring meals tonight, food waste, weekend shopping, spending, or household plans. Answers strictly follow your permissions, allergies, and recorded data.",
        sourcesUsed = listOf("Authorized Kitchen Intelligence"),
        distinctionTags = listOf("Offline-Ready"),
      ),
    ),
  )
  private val _isAssistantThinking = MutableStateFlow(false)
  private val _statusMessage = MutableStateFlow<String?>(null)

  private var lastRawBundle: RawKitchenBundle? = null

  private val layoutAndFeedbackFlow: Flow<Pair<DashboardLayoutSnapshot?, Map<String, InsightFeedbackEntity>>> =
    userPreferencesRepository.preferences
      .flatMapLatest { prefs ->
        combine(
          dashboardRepository.observeLayout(prefs.activeWorkspaceId),
          dashboardRepository.insightFeedback,
        ) { layout, fb -> layout to fb }
      }

  private val rawBundleFlow: Flow<RawKitchenBundle> = combine(
    combine(
      userPreferencesRepository.preferences,
      inventoryRepository.items,
      inventoryRepository.storageLocations,
      inventoryRepository.events,
      inventoryRepository.purchaseRecords,
    ) { prefs, inv, locs, evts, pur ->
      RawPartA(prefs, inv, locs, evts, pur)
    },
    combine(
      foodSafetyRepository.wasteRecords,
      foodSafetyRepository.leftovers,
      recipeRepository.savedRecipeIds,
      shoppingRepository.shoppingLists,
      shoppingRepository.allShoppingItems,
    ) { waste, left, saved, lists, shopItems ->
      RawPartB(waste, left, saved, lists, shopItems)
    },
    combine(
      planningRepository.mealPlanEntries,
      planningRepository.kitchenTasks,
      householdRepository.households,
      householdRepository.allMembers,
    ) { plans, tasks, hh, mem ->
      RawPartC(plans, tasks, hh, mem)
    },
    userPreferencesRepository.preferences.flatMapLatest { p ->
      val wid = p.activeWorkspaceId
      if (wid != null) householdRepository.observeActivity(wid) else flowOf(emptyList())
    },
    layoutAndFeedbackFlow,
  ) { a, b, c, hhAct, layoutPair ->
    RawKitchenBundle(
      prefs = a.prefs,
      inventory = a.inventory,
      storageLocations = a.storageLocations,
      events = a.events,
      purchases = a.purchases,
      wasteRecords = b.wasteRecords,
      leftovers = b.leftovers,
      savedIds = b.savedIds,
      shoppingLists = b.shoppingLists,
      shoppingItems = b.shoppingItems,
      mealPlans = c.mealPlans,
      tasks = c.tasks,
      households = c.households,
      allMembers = c.allMembers,
      householdActivities = hhAct,
      feedbackMap = layoutPair.second,
      savedLayout = layoutPair.first,
    )
  }.distinctUntilChanged()

  val uiState: StateFlow<KitchenAnalyticsUiState> = combine(
    rawBundleFlow,
    _filter,
    _selectedCategory,
    combine(_refreshTick, _isRefreshing, _activityLimit) { t, r, l -> Triple(t, r, l) },
    combine(_assistantMessages, _isAssistantThinking, _statusMessage) { m, think, msg -> Triple(m, think, msg) },
  ) { bundle, filter, selectedCategory, uiCtrl, astCtrl ->
    lastRawBundle = bundle
    val prefs = bundle.prefs
    val activeMemberships = bundle.allMembers.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.associateBy { it.householdId }
    val activeHousehold = prefs.activeWorkspaceId?.let { wid ->
      bundle.households.firstOrNull { !it.isDeleted && it.id == wid && it.id in activeMemberships }
    }
    val currentMember = activeHousehold?.let { activeMemberships[it.id] }
    val validWorkspaceId = activeHousehold?.id
    val effectiveFilter = filter.copy(workspaceId = validWorkspaceId)
    val membersInHousehold = if (validWorkspaceId != null) {
      bundle.allMembers.filter { it.householdId == validWorkspaceId && it.membershipStatus == HouseholdMembershipStatus.ACTIVE }
    } else emptyList()

    val nowMs = System.currentTimeMillis()
    val allRecipes = recipeRepository.getAllRecipes()
    val snapshot = KitchenAnalyticsEngine.computeUnifiedSnapshot(
      filter = effectiveFilter,
      inventory = bundle.inventory,
      storageLocations = bundle.storageLocations,
      events = bundle.events,
      purchases = bundle.purchases,
      wasteRecords = bundle.wasteRecords,
      leftovers = bundle.leftovers,
      recipes = allRecipes,
      savedRecipeIds = bundle.savedIds,
      shoppingLists = bundle.shoppingLists,
      shoppingItems = bundle.shoppingItems,
      mealPlanEntries = bundle.mealPlans,
      tasks = bundle.tasks,
      activeHousehold = activeHousehold,
      currentMember = currentMember,
      householdMembers = membersInHousehold,
      householdActivities = bundle.householdActivities,
      alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
      currencySymbol = prefs.currencySymbol,
      isOfflineMode = true,
      nowMs = nowMs,
    )

    val insights = PredictiveKitchenEngine.generatePersonalizedInsights(
      inventory = bundle.inventory,
      storageLocations = bundle.storageLocations,
      events = bundle.events,
      wasteRecords = bundle.wasteRecords,
      leftovers = bundle.leftovers,
      recipes = allRecipes,
      mealPlanEntries = bundle.mealPlans,
      shoppingItems = bundle.shoppingItems,
      tasks = bundle.tasks,
      activeHousehold = activeHousehold,
      currentMember = currentMember,
      allergies = prefs.allergies,
      strictDietaryTags = prefs.strictDietaryTags,
      feedbackMap = bundle.feedbackMap,
      alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
      nowMs = nowMs,
    )

    val inferredPreset = DashboardRepository.inferStagePreset(
      onboardingCompleted = prefs.onboardingCompleted,
      isRegisteredAccount = prefs.isRegisteredAccount,
      activeWorkspaceId = validWorkspaceId,
      inventoryCount = bundle.inventory.count { !it.isArchived },
    )
    val layout = bundle.savedLayout ?: DashboardLayoutSnapshot(
      id = "preview_${DashboardRepository.workspaceKeyFor(validWorkspaceId)}",
      workspaceKey = DashboardRepository.workspaceKeyFor(validWorkspaceId),
      presetUsed = inferredPreset,
      widgets = DashboardRepository.buildPresetWidgets(inferredPreset),
    )

    KitchenAnalyticsUiState(
      isLoading = false,
      isRefreshing = uiCtrl.second,
      selectedCategory = selectedCategory,
      filter = effectiveFilter,
      snapshot = snapshot,
      insights = insights,
      dashboardLayout = layout,
      defaultPreset = inferredPreset,
      storageLocations = bundle.storageLocations,
      householdMembers = membersInHousehold,
      activeHousehold = activeHousehold,
      currentMember = currentMember,
      activityVisibleLimit = uiCtrl.third,
      assistantMessages = astCtrl.first,
      isAssistantThinking = astCtrl.second,
      statusMessage = astCtrl.third,
    )
  }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = KitchenAnalyticsUiState(),
    )

  fun selectCategory(category: AnalyticsHubCategory) {
    _selectedCategory.value = category
  }

  fun setTimeRangePreset(preset: AnalyticsTimeRangePreset, customStart: String? = null, customEnd: String? = null) {
    _filter.value = _filter.value.copy(
      timeRangePreset = preset,
      customStartDateKey = customStart ?: _filter.value.customStartDateKey,
      customEndDateKey = customEnd ?: _filter.value.customEndDateKey,
    )
  }

  fun setIngredientCategoryFilter(category: InventoryCategory?) {
    _filter.value = _filter.value.copy(ingredientCategory = category)
  }

  fun setMealTypeFilter(mealType: MealType?) {
    _filter.value = _filter.value.copy(mealType = mealType)
  }

  fun setStorageLocationFilter(locationId: String?) {
    _filter.value = _filter.value.copy(storageLocationId = locationId)
  }

  fun setPurchaseSourceFilter(source: InventoryInputSource?) {
    _filter.value = _filter.value.copy(purchaseSource = source)
  }

  fun setHouseholdMemberFilter(memberId: String?) {
    _filter.value = _filter.value.copy(householdMemberId = memberId)
  }

  fun clearContextualFilters() {
    _filter.value = AnalyticsFilter(
      timeRangePreset = _filter.value.timeRangePreset,
      customStartDateKey = _filter.value.customStartDateKey,
      customEndDateKey = _filter.value.customEndDateKey,
      workspaceId = _filter.value.workspaceId,
    )
  }

  fun refreshAnalytics() {
    viewModelScope.launch {
      _isRefreshing.value = true
      _refreshTick.value = System.currentTimeMillis()
      _isRefreshing.value = false
      _statusMessage.value = "Kitchen analytics refreshed."
    }
  }

  fun loadMoreActivityFeed() {
    _activityLimit.value += 20
  }

  // --- Dashboard Personalization Studio Actions ---

  fun toggleWidgetVisibility(type: DashboardWidgetType) {
    val state = uiState.value
    viewModelScope.launch {
      dashboardRepository.toggleWidgetVisibility(state.activeHousehold?.id, type, state.defaultPreset)
    }
  }

  fun moveWidget(type: DashboardWidgetType, delta: Int) {
    val state = uiState.value
    viewModelScope.launch {
      dashboardRepository.moveWidget(state.activeHousehold?.id, type, delta, state.defaultPreset)
    }
  }

  fun updateWidgetOptions(
    type: DashboardWidgetType,
    size: DashboardWidgetSize? = null,
    maxItems: Int? = null,
    showChart: Boolean? = null,
  ) {
    val state = uiState.value
    viewModelScope.launch {
      dashboardRepository.updateWidgetOptions(
        workspaceId = state.activeHousehold?.id,
        widgetType = type,
        fallbackPreset = state.defaultPreset,
        size = size,
        maxItemsToShow = maxItems,
        showChartOrSparkline = showChart,
      )
    }
  }

  fun applyStagePreset(preset: DashboardStagePreset) {
    val workspaceId = uiState.value.activeHousehold?.id
    viewModelScope.launch {
      dashboardRepository.applyPreset(workspaceId, preset)
      _statusMessage.value = "Applied \"${preset.label}\" dashboard preset."
    }
  }

  fun restorePreviousLayout() {
    val workspaceId = uiState.value.activeHousehold?.id
    viewModelScope.launch {
      val ok = dashboardRepository.restorePreviousLayout(workspaceId)
      _statusMessage.value = if (ok) "Restored previous dashboard layout." else "No previous layout saved to restore."
    }
  }

  fun resetDefaultLayout() {
    val state = uiState.value
    viewModelScope.launch {
      dashboardRepository.resetToDefaultLayout(state.activeHousehold?.id, state.defaultPreset)
      _statusMessage.value = "Reset dashboard to ${state.defaultPreset.label} defaults."
    }
  }

  fun resetDismissedInsights() {
    viewModelScope.launch {
      dashboardRepository.resetAllDismissedInsights()
      _statusMessage.value = "Restored all dismissed insights."
    }
  }

  // --- Assistant ---

  fun submitAssistantQuery(query: String) {
    val trimmed = query.trim()
    if (trimmed.isBlank()) return
    val state = uiState.value
    val bundle = lastRawBundle ?: return
    val snapshot = state.snapshot ?: return

    val userMsg = AssistantChatMessage(
      id = "user_${System.currentTimeMillis()}",
      isUser = true,
      text = trimmed,
    )
    _assistantMessages.value = _assistantMessages.value + userMsg
    _isAssistantThinking.value = true

    viewModelScope.launch(Dispatchers.Default) {
      val reply = KitchenIntelligenceAssistantEngine.answerQuery(
        query = trimmed,
        snapshot = snapshot,
        inventory = bundle.inventory,
        storageLocations = bundle.storageLocations,
        events = bundle.events,
        purchases = bundle.purchases,
        recipes = recipeRepository.getAllRecipes(),
        shoppingItems = bundle.shoppingItems,
        mealPlanEntries = bundle.mealPlans,
        tasks = bundle.tasks,
        activeHousehold = state.activeHousehold,
        currentMember = state.currentMember,
        allergies = bundle.prefs.allergies,
        strictDietaryTags = bundle.prefs.strictDietaryTags,
        currencySymbol = bundle.prefs.currencySymbol,
        aiGateway = aiGateway,
      )
      _assistantMessages.value = _assistantMessages.value + reply
      _isAssistantThinking.value = false
    }
  }

  fun confirmAssistantAction(messageId: String, preview: AssistantActionPreview) {
    if (preview.isExecuted) return
    val state = uiState.value
    val prefs = lastRawBundle?.prefs
    viewModelScope.launch {
      when (preview.actionKind) {
        AssistantActionKind.ADD_SHOPPING_ITEM_CONFIRMED -> {
          val itemName = preview.payloadItemName ?: return@launch
          val targetListId = lastRawBundle?.shoppingLists?.firstOrNull { !it.isArchived }?.id
            ?: ShoppingRepository.DEFAULT_LIST_ID
          shoppingRepository.addManualItem(
            listId = targetListId,
            name = itemName,
            quantity = preview.payloadQty ?: "1",
            actorUserId = prefs?.localUserId,
            actorName = state.currentMember?.displayName ?: prefs?.preferredName,
          )
          _assistantMessages.value = _assistantMessages.value.map { msg ->
            if (msg.id == messageId && msg.proposedAction != null) {
              msg.copy(proposedAction = msg.proposedAction.copy(isExecuted = true))
            } else msg
          }
          _statusMessage.value = "Confirmed: added \"$itemName\" to shopping list."
        }
        else -> Unit
      }
    }
  }

  // --- Export & Share ---

  fun buildExportPreview(scope: AnalyticsReportScope): ExportedReportPayload? {
    val state = uiState.value
    val snap = state.snapshot ?: return null
    return AnalyticsExportManager.buildPayload(
      scope = scope,
      snapshot = snap,
      activeHousehold = state.activeHousehold,
      currentMember = state.currentMember,
    )
  }

  fun shareReport(context: Context, scope: AnalyticsReportScope, format: ReportExportFormat) {
    val payload = buildExportPreview(scope) ?: return
    val ok = AnalyticsExportManager.launchShareSheet(context, payload, format)
    _statusMessage.value = if (ok) "Prepared ${format.label} for sharing." else "Could not open share chooser on this device."
  }

  fun clearStatusMessage() {
    _statusMessage.value = null
  }

  class Factory(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val inventoryRepository: InventoryRepository,
    private val shoppingRepository: ShoppingRepository,
    private val planningRepository: PlanningRepository,
    private val foodSafetyRepository: FoodSafetyRepository,
    private val householdRepository: HouseholdRepository,
    private val recipeRepository: RecipeRepository,
    private val dashboardRepository: DashboardRepository,
    private val aiGateway: AiGateway,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      KitchenAnalyticsViewModel(
        userPreferencesRepository = userPreferencesRepository,
        inventoryRepository = inventoryRepository,
        shoppingRepository = shoppingRepository,
        planningRepository = planningRepository,
        foodSafetyRepository = foodSafetyRepository,
        householdRepository = householdRepository,
        recipeRepository = recipeRepository,
        dashboardRepository = dashboardRepository,
        aiGateway = aiGateway,
      ) as T
  }
}

private data class RawPartA(
  val prefs: UserPreferences,
  val inventory: List<InventoryItem>,
  val storageLocations: List<StorageLocation>,
  val events: List<InventoryEventRecord>,
  val purchases: List<PurchaseRecord>,
)

private data class RawPartB(
  val wasteRecords: List<FoodWasteRecord>,
  val leftovers: List<LeftoverRecord>,
  val savedIds: Set<String>,
  val shoppingLists: List<ShoppingListGroup>,
  val shoppingItems: List<ShoppingListItem>,
)

private data class RawPartC(
  val mealPlans: List<MealPlanEntry>,
  val tasks: List<KitchenTask>,
  val households: List<Household>,
  val allMembers: List<HouseholdMember>,
)
