package com.example.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.data.DashboardRepository
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.database.InsightFeedbackEntity
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.GlobalLanguageEngine
import com.example.core.intelligence.KitchenAnalyticsEngine
import com.example.core.intelligence.PredictiveKitchenEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.RestockingAndWasteEngine
import com.example.core.inventory.RestockingRecommendation
import com.example.core.model.AnalyticsFilter
import com.example.core.model.AnalyticsTimeRangePreset
import com.example.core.model.DashboardStagePreset
import com.example.core.model.DashboardWidgetConfig
import com.example.core.model.DashboardWidgetType
import com.example.core.model.DietaryTag
import com.example.core.model.FoodWasteRecord
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenInsightItem
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenWorkspaceScope
import com.example.core.model.LeftoverRecord
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation
import com.example.core.model.UnifiedKitchenAnalyticsSnapshot
import com.example.core.model.UserPreferences
import com.example.core.network.IngredientIdentityResolver
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

data class InventoryHomeSummary(
  val totalIngredients: Int = 0,
  val lowStockCount: Int = 0,
  val approachingExpiryCount: Int = 0,
  val useFirstHighlight: String? = null,
)

data class HomeUiState(
  val greeting: String = "Good day",
  val userName: String = "Chef",
  val recommendedRecipes: List<Recipe> = emptyList(),
  val recentlyViewedRecipes: List<Recipe> = emptyList(),
  val savedRecipeIds: Set<String> = emptySet(),
  val savedRecipesList: List<Recipe> = emptyList(),
  val allergyWarningsByRecipeId: Map<String, List<String>> = emptyMap(),
  val inventorySummary: InventoryHomeSummary = InventoryHomeSummary(),
  val activeWorkspaceId: String? = null,
  val activeWorkspaceName: String = "Personal Kitchen",
  val isSharedWorkspace: Boolean = false,
  val availableWorkspaces: List<KitchenWorkspaceScope> = listOf(KitchenWorkspaceScope.Personal),
  val unreadHouseholdNotifications: Int = 0,
  val stagePreset: DashboardStagePreset = DashboardStagePreset.NEW_USER,
  val visibleWidgets: List<DashboardWidgetConfig> = DashboardRepository.buildPresetWidgets(DashboardStagePreset.NEW_USER).filter { it.isVisible },
  val analyticsSnapshot: UnifiedKitchenAnalyticsSnapshot? = null,
  val insights: List<KitchenInsightItem> = emptyList(),
  val bestIngredientMatches: List<Pair<Recipe, Int>> = emptyList(),
  val upcomingMeals: List<MealPlanEntry> = emptyList(),
  val openTasks: List<KitchenTask> = emptyList(),
  val restockSuggestions: List<RestockingRecommendation> = emptyList(),
  val expiringItems: List<Pair<String, String>> = emptyList(),
  val recentHouseholdActivities: List<HouseholdActivityEntry> = emptyList(),
  val shoppingCompletedCount: Int = 0,
  val shoppingTotalCount: Int = 0,
  val activityVisibleLimit: Int = 5,
  val lastRefreshedMillis: Long = System.currentTimeMillis(),
  val isRefreshing: Boolean = false,
  val isOfflineMode: Boolean = true,
)

private data class HomeBaseStreams(
  val prefs: UserPreferences,
  val recent: List<Recipe>,
  val savedIds: Set<String>,
  val items: List<InventoryItem>,
  val locations: List<StorageLocation>,
  val events: List<InventoryEventRecord>,
  val purchases: List<PurchaseRecord>,
)

private data class HomeExtStreams(
  val households: List<Household>,
  val members: List<HouseholdMember>,
  val notifsCount: Int,
  val shoppingLists: List<ShoppingListGroup>,
  val shoppingItems: List<ShoppingListItem>,
  val mealPlans: List<MealPlanEntry>,
  val tasks: List<KitchenTask>,
  val wasteRecords: List<FoodWasteRecord>,
  val leftovers: List<LeftoverRecord>,
  val householdActivities: List<HouseholdActivityEntry>,
  val feedbackMap: Map<String, InsightFeedbackEntity>,
  val widgetConfigs: List<DashboardWidgetConfig>?,
  val presetOverride: DashboardStagePreset?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
  private val recipeRepository: RecipeRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val inventoryRepository: InventoryRepository? = null,
  private val householdRepository: HouseholdRepository? = null,
  private val shoppingRepository: ShoppingRepository? = null,
  private val planningRepository: PlanningRepository? = null,
  private val foodSafetyRepository: FoodSafetyRepository? = null,
  private val dashboardRepository: DashboardRepository? = null,
  private val personalizationRepository: PersonalizationRepository? = null,
) : ViewModel() {

  private val invFlow = inventoryRepository?.items ?: flowOf(emptyList())
  private val locFlow = inventoryRepository?.storageLocations ?: flowOf(emptyList())
  private val eventsFlow = inventoryRepository?.events ?: flowOf(emptyList())
  private val purchasesFlow = inventoryRepository?.purchaseRecords ?: flowOf(emptyList())
  private val householdsFlow = householdRepository?.households ?: flowOf(emptyList())
  private val membersFlow = householdRepository?.allMembers ?: flowOf(emptyList())
  private val notifsFlow = householdRepository?.allNotifications ?: flowOf(emptyList())
  private val shopListsFlow = shoppingRepository?.shoppingLists ?: flowOf(emptyList())
  private val shopItemsFlow = shoppingRepository?.allShoppingItems ?: flowOf(emptyList())
  private val mealPlansFlow = planningRepository?.mealPlanEntries ?: flowOf(emptyList())
  private val tasksFlow = planningRepository?.kitchenTasks ?: flowOf(emptyList())
  private val wasteFlow = foodSafetyRepository?.wasteRecords ?: flowOf(emptyList())
  private val leftoversFlow = foodSafetyRepository?.leftovers ?: flowOf(emptyList())
  private val feedbackFlow = dashboardRepository?.insightFeedback ?: flowOf(emptyMap())

  private val _refreshTick = MutableStateFlow(0L)
  private val _isRefreshing = MutableStateFlow(false)
  private val _activityLimit = MutableStateFlow(5)

  private val layoutFlow = userPreferencesRepository.preferences.flatMapLatest { prefs ->
    dashboardRepository?.observeLayout(prefs.activeWorkspaceId) ?: flowOf(null)
  }

  private val householdActFlow = userPreferencesRepository.preferences.flatMapLatest { prefs ->
    val wid = prefs.activeWorkspaceId
    if (wid != null && householdRepository != null) householdRepository.observeActivity(wid) else flowOf(emptyList())
  }

  private val baseStreamsFlow = combine(
    userPreferencesRepository.preferences,
    recipeRepository.recentlyViewedRecipes,
    recipeRepository.savedRecipeIds,
    combine(invFlow, locFlow, eventsFlow, purchasesFlow) { items, locs, evts, pur ->
      Quad(items, locs, evts, pur)
    },
  ) { prefs, recent, savedIds, invQuad ->
    HomeBaseStreams(
      prefs = prefs,
      recent = recent,
      savedIds = savedIds,
      items = invQuad.first,
      locations = invQuad.second,
      events = invQuad.third,
      purchases = invQuad.fourth,
    )
  }

  private val extStreamsFlow = combine(
    combine(householdsFlow, membersFlow, notifsFlow) { h, m, n -> Triple(h, m, n.count { !it.isRead }) },
    combine(shopListsFlow, shopItemsFlow, mealPlansFlow, tasksFlow) { sl, si, mp, t -> Quad(sl, si, mp, t) },
    combine(wasteFlow, leftoversFlow, householdActFlow, feedbackFlow) { w, l, ha, fb -> Quad(w, l, ha, fb) },
    layoutFlow,
  ) { hhTriple, planQuad, safetyQuad, layout ->
    HomeExtStreams(
      households = hhTriple.first,
      members = hhTriple.second,
      notifsCount = hhTriple.third,
      shoppingLists = planQuad.first,
      shoppingItems = planQuad.second,
      mealPlans = planQuad.third,
      tasks = planQuad.fourth,
      wasteRecords = safetyQuad.first,
      leftovers = safetyQuad.second,
      householdActivities = safetyQuad.third,
      feedbackMap = safetyQuad.fourth,
      widgetConfigs = layout?.widgets,
      presetOverride = layout?.presetUsed,
    )
  }

  val uiState: StateFlow<HomeUiState> = combine(
    baseStreamsFlow,
    extStreamsFlow,
    _refreshTick,
    _isRefreshing,
    _activityLimit,
  ) { base, ext, _, refreshing, activityLimit ->
    val prefs = base.prefs
    val all = recipeRepository.getAllRecipes()
    val personalized = rankRecommendations(all, prefs)
    val warningsMap = all.associate { recipe ->
      recipe.id to IngredientIdentityResolver.detectAllergyConflicts(recipe, prefs.allergies)
    }

    val activeMemberships = ext.members.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.associateBy { it.householdId }
    val activeHouseholds = ext.households.filter { !it.isDeleted && it.id in activeMemberships }
    val workspaces = buildList {
      add(KitchenWorkspaceScope.Personal)
      activeHouseholds.forEach { hh ->
        val role = activeMemberships[hh.id]?.role ?: HouseholdRole.MEMBER
        add(KitchenWorkspaceScope.HouseholdSpace(hh.id, hh.name, role))
      }
    }
    val validWorkspaceId = prefs.activeWorkspaceId?.takeIf { wid -> activeHouseholds.any { it.id == wid } }
    val activeHousehold = activeHouseholds.firstOrNull { it.id == validWorkspaceId }
    val currentMember = activeHousehold?.let { activeMemberships[it.id] }
    val isHousehold = activeHousehold != null
    val canViewInventory = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_INVENTORY).allowed
    val canViewShopping = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_SHOPPING).allowed
    val canViewMealPlan = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_MEAL_PLAN).allowed
    val canViewTasks = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_TASKS).allowed
    val canViewActivity = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_ACTIVITY).allowed

    val activeItems = if (!canViewInventory) emptyList() else base.items.filter {
      !it.isArchived &&
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(
          resourceWorkspaceId = it.workspaceId,
          isPrivatePersonal = false,
          activeWorkspaceId = validWorkspaceId,
        )
    }

    val nowMs = System.currentTimeMillis()
    val expiringList = activeItems.mapNotNull { item ->
      val urgentBatch = item.activeBatches.firstOrNull { b ->
        val st = FreshnessIntelligence.evaluateBatchStatus(b, nowMs)
        st == InventoryFreshnessStatus.USE_SOON || st == InventoryFreshnessStatus.EXPIRED
      }
      urgentBatch?.let { b ->
        val st = FreshnessIntelligence.evaluateBatchStatus(b, nowMs)
        item.displayName to st.label
      }
    }

    val lowStock = activeItems.count { InventoryUnitAggregator.isLowStock(it) }
    val useFirst = RestockingAndWasteEngine.buildUseFirstQueue(activeItems, all, base.events, nowMs).firstOrNull()

    val inferredPreset = DashboardRepository.inferStagePreset(
      onboardingCompleted = prefs.onboardingCompleted,
      isRegisteredAccount = prefs.isRegisteredAccount,
      activeWorkspaceId = validWorkspaceId,
      inventoryCount = activeItems.size,
    )
    val effectivePreset = ext.presetOverride ?: inferredPreset
    val rawWidgets = (ext.widgetConfigs ?: DashboardRepository.buildPresetWidgets(effectivePreset))
      .filter { it.isVisible }
    val todayKey = LocalDateHelper.todayKey(nowMs)
    val upcomingMeals = if (!canViewMealPlan) emptyList() else ext.mealPlans.filter { entry ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(entry.workspaceId, entry.isPrivatePersonal, validWorkspaceId) &&
        entry.status == MealPlanStatus.PLANNED &&
        entry.localDateKey >= todayKey
    }.sortedBy { it.localDateKey }

    val openTasks = if (!canViewTasks) emptyList() else ext.tasks.filter { task ->
      task.workspaceId == validWorkspaceId && !task.isCompleted
    }.sortedBy { it.dueAtMillis }

    val activeWidgets = AdaptiveRecommendationEngine.adaptHomeWidgetOrder(
      widgets = rawWidgets,
      preferences = prefs,
      expiringCount = expiringList.size,
      upcomingMealsCount = upcomingMeals.size,
      openTasksCount = openTasks.size,
    )

    val snapshot = KitchenAnalyticsEngine.computeUnifiedSnapshot(
      filter = AnalyticsFilter(timeRangePreset = AnalyticsTimeRangePreset.LAST_30_DAYS, workspaceId = validWorkspaceId),
      inventory = base.items,
      storageLocations = base.locations,
      events = base.events,
      purchases = base.purchases,
      wasteRecords = ext.wasteRecords,
      leftovers = ext.leftovers,
      recipes = all,
      savedRecipeIds = base.savedIds,
      shoppingLists = ext.shoppingLists,
      shoppingItems = ext.shoppingItems,
      mealPlanEntries = ext.mealPlans,
      tasks = ext.tasks,
      activeHousehold = activeHousehold,
      currentMember = currentMember,
      householdMembers = ext.members.filter { it.householdId == validWorkspaceId && it.membershipStatus == HouseholdMembershipStatus.ACTIVE },
      householdActivities = ext.householdActivities,
      alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
      currencySymbol = prefs.currencySymbol,
      isOfflineMode = true,
      nowMs = nowMs,
    )

    val insights = PredictiveKitchenEngine.generatePersonalizedInsights(
      inventory = activeItems,
      storageLocations = base.locations,
      events = base.events,
      wasteRecords = ext.wasteRecords,
      leftovers = ext.leftovers,
      recipes = all,
      mealPlanEntries = ext.mealPlans,
      shoppingItems = ext.shoppingItems,
      tasks = ext.tasks,
      activeHousehold = activeHousehold,
      currentMember = currentMember,
      allergies = prefs.allergies,
      strictDietaryTags = prefs.strictDietaryTags,
      feedbackMap = ext.feedbackMap,
      alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
      nowMs = nowMs,
    )

    val bestMatches = if (activeItems.isEmpty()) emptyList() else all.filter { recipe ->
      SafetyValidationEngine.validateRecipe(recipe, prefs.allergies, prefs.strictDietaryTags).verdict != SafetyVerdict.BLOCKED
    }.map { recipe ->
      val checks = InventoryRecipeBridge.compareRecipeAgainstInventory(recipe, activeItems, recipe.defaultServings)
      val ready = checks.count { it.matchStatus.name.startsWith("AVAILABLE") }
      val pct = if (recipe.ingredients.isEmpty()) 0 else ((ready.toFloat() / recipe.ingredients.size) * 100f).toInt()
      recipe to pct
    }.filter { it.second > 0 }.sortedByDescending { it.second }

    val restockRecs = RestockingAndWasteEngine.buildRestockingRecommendations(activeItems, base.events, nowMs)
    val visibleListIds = ext.shoppingLists.filter {
      !it.isArchived && HouseholdPermissionEngine.isResourceVisibleInWorkspace(it.workspaceId, false, validWorkspaceId)
    }.map { it.id }.toSet()
    val visibleShopItems = if (!canViewShopping) emptyList() else ext.shoppingItems.filter { it.listId in visibleListIds }
    val hhActVisible = if (canViewActivity && isHousehold) ext.householdActivities.take(activityLimit) else emptyList()

    HomeUiState(
      greeting = timeBasedGreeting(prefs.languagePreferences.languageCode),
      userName = prefs.preferredName,
      recommendedRecipes = personalized,
      recentlyViewedRecipes = base.recent,
      savedRecipeIds = base.savedIds,
      savedRecipesList = all.filter { it.id in base.savedIds },
      allergyWarningsByRecipeId = warningsMap,
      inventorySummary = InventoryHomeSummary(
        totalIngredients = activeItems.size,
        lowStockCount = lowStock,
        approachingExpiryCount = expiringList.size,
        useFirstHighlight = useFirst?.let { "${it.item.displayName} (${it.reason})" },
      ),
      activeWorkspaceId = validWorkspaceId,
      activeWorkspaceName = activeHousehold?.name ?: "Personal Kitchen",
      isSharedWorkspace = activeHousehold != null,
      availableWorkspaces = workspaces,
      unreadHouseholdNotifications = ext.notifsCount,
      stagePreset = effectivePreset,
      visibleWidgets = activeWidgets,
      analyticsSnapshot = snapshot,
      insights = insights,
      bestIngredientMatches = bestMatches,
      upcomingMeals = upcomingMeals,
      openTasks = openTasks,
      restockSuggestions = restockRecs,
      expiringItems = expiringList,
      recentHouseholdActivities = hhActVisible,
      shoppingCompletedCount = visibleShopItems.count { it.isChecked },
      shoppingTotalCount = visibleShopItems.size,
      activityVisibleLimit = activityLimit,
      lastRefreshedMillis = nowMs,
      isRefreshing = refreshing,
      isOfflineMode = true,
    )
  }
    .distinctUntilChanged()
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = HomeUiState(recommendedRecipes = recipeRepository.getAllRecipes()),
    )

  fun switchWorkspace(workspaceId: String?) {
    viewModelScope.launch {
      userPreferencesRepository.setActiveWorkspace(workspaceId)
    }
  }

  fun toggleSave(recipeId: String, currentlySaved: Boolean) {
    viewModelScope.launch {
      recipeRepository.toggleSaved(recipeId, currentlySaved)
    }
  }

  fun clearRecentlyViewed() {
    viewModelScope.launch {
      recipeRepository.clearRecentlyViewed()
    }
  }

  fun refreshDashboard() {
    viewModelScope.launch {
      _isRefreshing.value = true
      _refreshTick.value = System.currentTimeMillis()
      _isRefreshing.value = false
    }
  }

  fun toggleWidgetCollapsed(type: DashboardWidgetType) {
    val state = uiState.value
    viewModelScope.launch {
      dashboardRepository?.toggleWidgetCollapsed(state.activeWorkspaceId, type, state.stagePreset)
    }
  }

  fun dismissInsight(dedupKey: String) {
    viewModelScope.launch {
      dashboardRepository?.dismissInsight(dedupKey)
    }
  }

  fun snoozeInsight(dedupKey: String) {
    viewModelScope.launch {
      dashboardRepository?.snoozeInsight(dedupKey, hours = 24)
    }
  }

  fun markInsightHelpful(dedupKey: String, useful: Boolean) {
    viewModelScope.launch {
      dashboardRepository?.setInsightUsefulFeedback(dedupKey, useful)
    }
  }

  fun showMoreActivity() {
    _activityLimit.value += 5
  }

  private fun rankRecommendations(recipes: List<Recipe>, prefs: UserPreferences): List<Recipe> {
    val ctx = AdaptiveRecommendationEngine.buildContext(preferences = prefs)
    val matches = recipes.map { r ->
      com.example.core.model.RecipeMatchResult(
        recipe = r,
        availableIngredients = emptyList(),
        missingIngredients = r.ingredients,
        availabilityPercent = 0,
        allergyWarnings = IngredientIdentityResolver.detectAllergyConflicts(r, prefs.allergies),
      )
    }
    return AdaptiveRecommendationEngine.rankRecipes(
      matches = matches,
      context = ctx,
      filterByStrictRules = prefs.personalizationEnabled,
    ).map { it.matchResult.recipe }.ifEmpty { recipes }
  }

  private fun timeBasedGreeting(languageCode: String = "en"): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val key = when {
      hour < 12 -> "good_morning"
      hour < 17 -> "good_afternoon"
      else -> "good_evening"
    }
    return GlobalLanguageEngine.localizedUiString(key, languageCode)
  }

  class Factory(
    private val recipeRepository: RecipeRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val inventoryRepository: InventoryRepository? = null,
    private val householdRepository: HouseholdRepository? = null,
    private val shoppingRepository: ShoppingRepository? = null,
    private val planningRepository: PlanningRepository? = null,
    private val foodSafetyRepository: FoodSafetyRepository? = null,
    private val dashboardRepository: DashboardRepository? = null,
    private val personalizationRepository: PersonalizationRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      HomeViewModel(
        recipeRepository = recipeRepository,
        userPreferencesRepository = userPreferencesRepository,
        inventoryRepository = inventoryRepository,
        householdRepository = householdRepository,
        shoppingRepository = shoppingRepository,
        planningRepository = planningRepository,
        foodSafetyRepository = foodSafetyRepository,
        dashboardRepository = dashboardRepository,
        personalizationRepository = personalizationRepository,
      ) as T
  }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
