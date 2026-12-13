package com.example.feature.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.gateway.AiGateway
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.InventoryAlertAndAutomationEngine
import com.example.core.model.LeftoverRecord
import com.example.core.model.LeftoverStorageMethod
import com.example.core.model.WasteReason
import com.example.core.model.CalendarAgendaItem
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.InventoryAlert
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.KitchenWorkflowPreview
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealCalendarViewMode
import com.example.core.model.MealEntryInsight
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealPrepSession
import com.example.core.model.MealSlotType
import com.example.core.model.PlannedShoppingCandidate
import com.example.core.model.Recipe
import com.example.core.model.RepeatScheduleType
import com.example.core.model.ScheduleSuggestion
import com.example.core.model.ShoppingListGroup
import com.example.core.model.StorageLocation
import com.example.core.model.TaskPriority
import com.example.core.model.TaskRecurrenceRule
import com.example.core.model.UserPreferences
import com.example.core.model.WorkflowAuditEntry
import com.example.core.planning.KitchenWorkflowCoordinator
import com.example.core.planning.MealPlanShoppingEngine
import com.example.core.planning.SmartSchedulingEngine
import com.example.core.planning.WorkflowExecutionResult
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class PlanningWorkspaceTab(val label: String) {
  MEAL_PLAN("Meal Plan"),
  CALENDAR_TASKS("Calendar & Tasks"),
  MEAL_PREP("Meal Prep"),
}

data class PlanningUiState(
  val activeTab: PlanningWorkspaceTab = PlanningWorkspaceTab.MEAL_PLAN,
  val selectedDateKey: String = LocalDateHelper.todayKey(),
  val viewMode: MealCalendarViewMode = MealCalendarViewMode.WEEK,
  val mealPlanEntries: List<MealPlanEntry> = emptyList(),
  val visibleEntries: List<MealPlanEntry> = emptyList(),
  val entryInsights: Map<String, MealEntryInsight> = emptyMap(),
  val kitchenTasks: List<KitchenTask> = emptyList(),
  val activeAlerts: List<InventoryAlert> = emptyList(),
  val calendarAgenda: List<CalendarAgendaItem> = emptyList(),
  val mealPrepSessions: List<MealPrepSession> = emptyList(),
  val smartSuggestions: List<ScheduleSuggestion> = emptyList(),
  val stagedShoppingCandidates: List<PlannedShoppingCandidate> = emptyList(),
  val showShoppingGenerationSheet: Boolean = false,
  val targetShoppingListId: String = ShoppingRepository.DEFAULT_LIST_ID,
  val shoppingLists: List<ShoppingListGroup> = emptyList(),
  val activeWorkflowPreview: KitchenWorkflowPreview? = null,
  val workflowAuditLogs: List<WorkflowAuditEntry> = emptyList(),
  val allRecipes: List<Recipe> = emptyList(),
  val storageLocations: List<StorageLocation> = emptyList(),
  val userPreferences: UserPreferences = UserPreferences(),
  val showSuggestionsDialog: Boolean = false,
  val statusMessage: String? = null,
  val activeWorkspaceId: String? = null,
  val activeWorkspaceName: String = "Personal Kitchen",
  val isSharedWorkspace: Boolean = false,
  val defaultServingsPreset: Int = 2,
  val canEditMeals: Boolean = true,
  val canAssignTasks: Boolean = true,
  val canVerifyTasks: Boolean = true,
  val currentMember: HouseholdMember? = null,
  val householdMembers: List<HouseholdMember> = emptyList(),
  val availableHouseholds: List<Household> = emptyList(),
  val activeLeftovers: List<LeftoverRecord> = emptyList(),
)

class PlanningViewModel(
  private val planningRepository: PlanningRepository,
  private val recipeRepository: RecipeRepository,
  private val inventoryRepository: InventoryRepository,
  private val shoppingRepository: ShoppingRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val aiGateway: AiGateway,
  private val workflowCoordinator: KitchenWorkflowCoordinator,
  initialTab: PlanningWorkspaceTab = PlanningWorkspaceTab.MEAL_PLAN,
  private val householdRepository: HouseholdRepository? = null,
  private val foodSafetyRepository: FoodSafetyRepository? = null,
) : ViewModel() {

  private val _activeTab = MutableStateFlow(initialTab)
  private val _selectedDateKey = MutableStateFlow(LocalDateHelper.todayKey())
  private val _viewMode = MutableStateFlow(MealCalendarViewMode.WEEK)
  private val _stagedCandidates = MutableStateFlow<List<PlannedShoppingCandidate>>(emptyList())
  private val _showShoppingSheet = MutableStateFlow(false)
  private val _targetListId = MutableStateFlow(ShoppingRepository.DEFAULT_LIST_ID)
  private val _activePreview = MutableStateFlow<KitchenWorkflowPreview?>(null)
  private val _pendingSuggestions = MutableStateFlow<List<ScheduleSuggestion>>(emptyList())
  private val _showSuggestionsDialog = MutableStateFlow(false)
  private val _statusMessage = MutableStateFlow<String?>(null)

  private data class UiNavControls(
    val tab: PlanningWorkspaceTab,
    val dateKey: String,
    val viewMode: MealCalendarViewMode,
    val targetListId: String,
    val showShopSheet: Boolean,
    val showSuggestions: Boolean,
  )

  private val navControlsFlow = combine(
    combine(_activeTab, _selectedDateKey, _viewMode) { t, d, vm -> Triple(t, d, vm) },
    combine(_targetListId, _showShoppingSheet, _showSuggestionsDialog) { lid, ss, sug -> Triple(lid, ss, sug) },
  ) { a, b ->
    UiNavControls(a.first, a.second, a.third, b.first, b.second, b.third)
  }

  private val planningStreamsFlow = combine(
    planningRepository.mealPlanEntries,
    planningRepository.kitchenTasks,
    planningRepository.mealPrepSessions,
    planningRepository.workflowAuditLogs,
  ) { meals, tasks, preps, audits ->
    listOf(meals, tasks, preps, audits)
  }

  private val dataStreamsFlow = combine(
    inventoryRepository.items,
    inventoryRepository.alerts,
    inventoryRepository.storageLocations,
    shoppingRepository.shoppingLists,
    userPreferencesRepository.preferences,
  ) { inv, alerts, locs, shopLists, prefs ->
    listOf(inv, alerts, locs, shopLists, prefs)
  }

  private val householdsFlow = householdRepository?.households ?: flowOf(emptyList())
  private val membersFlow = householdRepository?.allMembers ?: flowOf(emptyList())
  private val leftoversFlow = foodSafetyRepository?.leftovers ?: flowOf(emptyList())

  private val overlayStreamsFlow = combine(
    _stagedCandidates,
    _activePreview,
    _pendingSuggestions,
    _statusMessage,
    combine(householdsFlow, membersFlow, leftoversFlow) { hh, mem, lo -> Triple(hh, mem, lo) },
  ) { cands, prev, sugs, msg, hhTriple ->
    listOf(cands, prev, sugs, msg, hhTriple.first, hhTriple.second, hhTriple.third)
  }

  @Suppress("UNCHECKED_CAST")
  val uiState: StateFlow<PlanningUiState> = combine(
    navControlsFlow,
    planningStreamsFlow,
    dataStreamsFlow,
    overlayStreamsFlow,
  ) { nav, pStreams, dStreams, oStreams ->
    val allMeals = pStreams[0] as List<MealPlanEntry>
    val allTasks = pStreams[1] as List<KitchenTask>
    val preps = pStreams[2] as List<MealPrepSession>
    val audits = pStreams[3] as List<WorkflowAuditEntry>

    val allInv = dStreams[0] as List<InventoryItem>
    val storedAlerts = dStreams[1] as List<InventoryAlert>
    val locs = dStreams[2] as List<StorageLocation>
    val allShopLists = dStreams[3] as List<ShoppingListGroup>
    val prefs = dStreams[4] as UserPreferences

    val allHouseholds = oStreams[4] as List<Household>
    val allMembers = oStreams[5] as List<HouseholdMember>
    val allLeftovers = oStreams[6] as List<LeftoverRecord>

    val activeMemberByHh = allMembers.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.associateBy { it.householdId }
    val activeHouseholds = allHouseholds.filter { !it.isDeleted && it.id in activeMemberByHh }
    val validWorkspaceId = prefs.activeWorkspaceId?.takeIf { wid -> activeHouseholds.any { it.id == wid } }
    val activeHousehold = activeHouseholds.firstOrNull { it.id == validWorkspaceId }
    val currentMember = validWorkspaceId?.let { activeMemberByHh[it] }
    val hhMembers = if (validWorkspaceId != null) {
      allMembers.filter { it.householdId == validWorkspaceId && it.membershipStatus == HouseholdMembershipStatus.ACTIVE }
    } else emptyList()
    val workspaceLeftovers = allLeftovers.filter {
      !it.isConfirmedConsumed && !it.isConfirmedDiscarded && HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = it.workspaceId,
        isPrivatePersonal = false,
        activeWorkspaceId = validWorkspaceId,
      )
    }

    val canEditMeals = if (activeHousehold == null) true else {
      HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.EDIT_MEAL_PLAN).allowed
    }
    val canAssignTasks = if (activeHousehold == null) true else {
      HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.ASSIGN_TASKS).allowed
    }
    val canVerifyTasks = if (activeHousehold == null) true else {
      HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VERIFY_TASKS).allowed
    }

    val meals = allMeals.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = it.workspaceId,
        isPrivatePersonal = it.isPrivatePersonal,
        activeWorkspaceId = validWorkspaceId,
      )
    }
    val tasks = allTasks.filter { it.workspaceId == validWorkspaceId }
    val inv = allInv.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = it.workspaceId,
        isPrivatePersonal = false,
        activeWorkspaceId = validWorkspaceId,
      )
    }
    val shopLists = allShopLists.filter {
      !it.isArchived && HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = it.workspaceId,
        isPrivatePersonal = false,
        activeWorkspaceId = validWorkspaceId,
      )
    }

    val allRecipes = recipeRepository.getAllRecipes()
    val recipesById = allRecipes.associateBy { it.id }

    val rangeKeys = when (nav.viewMode) {
      MealCalendarViewMode.DAY -> listOf(nav.dateKey)
      MealCalendarViewMode.WEEK -> LocalDateHelper.weekKeysStartingFrom(nav.dateKey)
      MealCalendarViewMode.MONTH -> LocalDateHelper.monthDayKeys(nav.dateKey)
      MealCalendarViewMode.AGENDA -> (0..13).map { LocalDateHelper.plusDays(nav.dateKey, it) }
    }.toSet()

    val visibleMeals = meals.filter { it.localDateKey in rangeKeys }
    val insights = MealPlanShoppingEngine.buildEntryInsights(meals, recipesById, inv, prefs)

    val evaluatedAlerts = InventoryAlertAndAutomationEngine.evaluateAlerts(
      inventory = inv,
      existingAlerts = storedAlerts,
      prefs = prefs.inventoryNotificationPreferences,
      storageLocations = locs,
    )

    val agendaItems = buildList<CalendarAgendaItem> {
      meals.forEach { m ->
        val ins = insights[m.id]
        add(CalendarAgendaItem.ScheduledMeal(m, ins?.title ?: "Meal", ins?.missingIngredientCount ?: 0))
      }
      tasks.forEach { t ->
        add(CalendarAgendaItem.TaskItem(t))
      }
      evaluatedAlerts.forEach { alert ->
        add(CalendarAgendaItem.ExpiryAlertItem(alert, LocalDateHelper.keyFromMillis(alert.createdAtMillis)))
      }
    }.sortedBy { it.sortTimeMillis }

    PlanningUiState(
      activeTab = nav.tab,
      selectedDateKey = nav.dateKey,
      viewMode = nav.viewMode,
      mealPlanEntries = meals,
      visibleEntries = visibleMeals,
      entryInsights = insights,
      kitchenTasks = tasks,
      activeAlerts = evaluatedAlerts,
      calendarAgenda = agendaItems,
      mealPrepSessions = preps,
      smartSuggestions = oStreams[2] as List<ScheduleSuggestion>,
      stagedShoppingCandidates = oStreams[0] as List<PlannedShoppingCandidate>,
      showShoppingGenerationSheet = nav.showShopSheet,
      targetShoppingListId = nav.targetListId,
      shoppingLists = shopLists,
      activeWorkflowPreview = oStreams[1] as KitchenWorkflowPreview?,
      workflowAuditLogs = audits,
      allRecipes = allRecipes,
      storageLocations = locs,
      userPreferences = prefs,
      showSuggestionsDialog = nav.showSuggestions,
      statusMessage = oStreams[3] as String?,
      activeWorkspaceId = validWorkspaceId,
      activeWorkspaceName = activeHousehold?.name ?: "Personal Kitchen",
      isSharedWorkspace = activeHousehold != null,
      defaultServingsPreset = activeHousehold?.defaultServings ?: 2,
      canEditMeals = canEditMeals,
      canAssignTasks = canAssignTasks,
      canVerifyTasks = canVerifyTasks,
      currentMember = currentMember,
      householdMembers = hhMembers,
      availableHouseholds = activeHouseholds,
      activeLeftovers = workspaceLeftovers,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = PlanningUiState(activeTab = initialTab),
  )

  fun switchWorkspace(workspaceId: String?) {
    viewModelScope.launch { userPreferencesRepository.setActiveWorkspace(workspaceId) }
  }

  fun selectTab(tab: PlanningWorkspaceTab) { _activeTab.value = tab }
  fun selectDate(dateKey: String) { _selectedDateKey.value = dateKey }
  fun setViewMode(mode: MealCalendarViewMode) { _viewMode.value = mode }
  fun shiftSelectedDate(days: Int) {
    _selectedDateKey.value = LocalDateHelper.plusDays(_selectedDateKey.value, days)
  }

  // --- Meal Plan Operations ---

  fun scheduleMeal(
    dateKey: String,
    slotType: MealSlotType,
    customSlotLabel: String,
    recipe: Recipe?,
    customMealTitle: String?,
    servings: Int,
    notes: String,
    repeatType: RepeatScheduleType,
    repeatOccurrences: Int,
    isPrivatePersonal: Boolean = false,
    assignedCookMemberId: String? = null,
    assignedCookMemberName: String? = null,
  ) {
    val state = uiState.value
    if (!isPrivatePersonal && state.isSharedWorkspace && !state.canEditMeals) {
      _statusMessage.value = "View-only access: cannot schedule shared household meals."
      return
    }
    viewModelScope.launch {
      val prefs = state.userPreferences
      val created = planningRepository.scheduleMeal(
        dateKey = dateKey,
        slotType = slotType,
        customSlotLabel = customSlotLabel,
        recipe = recipe,
        customMealTitle = customMealTitle,
        servings = servings,
        notes = notes,
        repeatType = repeatType,
        repeatOccurrences = repeatOccurrences,
        workspaceId = if (isPrivatePersonal) null else state.activeWorkspaceId,
        isPrivatePersonal = isPrivatePersonal,
        assignedCookMemberId = assignedCookMemberId,
        assignedCookMemberName = assignedCookMemberName,
        actorUserId = prefs.localUserId,
        actorName = state.currentMember?.displayName ?: prefs.preferredName,
      )
      _statusMessage.value = if (isPrivatePersonal) {
        "Scheduled private personal meal starting ${LocalDateHelper.formatDisplayDate(dateKey)}."
      } else {
        "Scheduled ${created.size} meal(s) starting ${LocalDateHelper.formatDisplayDate(dateKey)}."
      }
    }
  }

  fun updateServings(entry: MealPlanEntry, newServings: Int) {
    viewModelScope.launch {
      planningRepository.updateMealEntry(entry.copy(servings = newServings.coerceIn(1, 24)))
    }
  }

  fun updateStatus(entryId: String, status: MealPlanStatus) {
    viewModelScope.launch { planningRepository.updateMealStatus(entryId, status) }
  }

  fun moveMealToDateAndSlot(entryId: String, newDateKey: String, slotType: MealSlotType) {
    viewModelScope.launch {
      planningRepository.moveMealEntry(entryId, newDateKey, slotType)
      _statusMessage.value = "Moved meal to ${LocalDateHelper.formatDisplayDate(newDateKey)}."
    }
  }

  fun duplicateMealToNextDay(entry: MealPlanEntry) {
    val nextDay = LocalDateHelper.plusDays(entry.localDateKey, 1)
    viewModelScope.launch {
      planningRepository.duplicateMealEntry(entry.id, nextDay, entry.slotType)
      _statusMessage.value = "Duplicated meal to ${LocalDateHelper.formatDisplayDate(nextDay)}."
    }
  }

  fun scheduleLeftoverReuse(parentEntry: MealPlanEntry, targetDateKey: String, slotType: MealSlotType) {
    val parentTitle = uiState.value.entryInsights[parentEntry.id]?.title ?: "Planned Meal"
    viewModelScope.launch {
      planningRepository.scheduleMeal(
        dateKey = targetDateKey,
        slotType = slotType,
        recipe = null,
        customMealTitle = "Leftovers: $parentTitle",
        servings = parentEntry.servings,
        notes = "Reusing leftovers from ${LocalDateHelper.formatDisplayDate(parentEntry.localDateKey)}",
        parentLeftoverId = parentEntry.id,
        isLeftoverReuse = true,
      )
      _statusMessage.value = "Planned leftover reuse on ${LocalDateHelper.formatDisplayDate(targetDateKey)}."
    }
  }

  fun swapRecipe(entryId: String, newRecipe: Recipe) {
    viewModelScope.launch {
      planningRepository.replaceMealRecipe(entryId, newRecipe, keepServings = true)
      _statusMessage.value = "Swapped meal to '${newRecipe.title}'."
    }
  }

  fun deleteMealEntry(entryId: String) {
    viewModelScope.launch {
      planningRepository.deleteMealEntry(entryId)
      _statusMessage.value = "Removed meal from plan."
    }
  }

  // --- Meal Plan -> Shopping Generation ---

  fun openShoppingGenerationPreview() {
    val state = uiState.value
    val entries = state.visibleEntries.ifEmpty { state.mealPlanEntries }
    val recipesById = state.allRecipes.associateBy { it.id }
    viewModelScope.launch {
      val inv = inventoryRepository.items.first()
      val cands = MealPlanShoppingEngine.calculateShoppingNeeds(entries, recipesById, inv)
      _stagedCandidates.value = cands
      _showShoppingSheet.value = true
    }
  }

  fun toggleCandidateSelected(canonicalKey: String) {
    _stagedCandidates.value = _stagedCandidates.value.map { c ->
      if (c.canonicalKey == canonicalKey) c.copy(isSelectedForList = !c.isSelectedForList) else c
    }
  }

  fun setTargetShoppingList(listId: String) { _targetListId.value = listId }

  fun requestWorkflowPreviewMealPlanToShopping() {
    val targetList = uiState.value.shoppingLists.firstOrNull { it.id == _targetListId.value }
    val listName = targetList?.name ?: "Weekly Groceries"
    _activePreview.value = workflowCoordinator.previewMealPlanToShopping(listName, _stagedCandidates.value)
  }

  fun confirmMealPlanToShoppingWorkflow() {
    val targetList = uiState.value.shoppingLists.firstOrNull { it.id == _targetListId.value }
    val listName = targetList?.name ?: "Weekly Groceries"
    viewModelScope.launch {
      when (
        val res = workflowCoordinator.executeMealPlanToShopping(
          targetListId = _targetListId.value,
          targetListName = listName,
          candidates = _stagedCandidates.value,
          createShoppingReminderTask = true,
          reminderDateKey = _selectedDateKey.value,
        )
      ) {
        is WorkflowExecutionResult.Success -> {
          _activePreview.value = null
          _showShoppingSheet.value = false
          _statusMessage.value = res.summary
        }
        is WorkflowExecutionResult.Failed -> {
          _activePreview.value = null
          _statusMessage.value = res.reason
        }
      }
    }
  }

  fun dismissShoppingSheet() { _showShoppingSheet.value = false }
  fun dismissWorkflowPreview() { _activePreview.value = null }

  fun undoWorkflow(entry: WorkflowAuditEntry) {
    viewModelScope.launch {
      val ok = workflowCoordinator.undoWorkflow(entry)
      _statusMessage.value = if (ok) "Undid workflow: ${entry.workflowType.label}" else "Unable to undo this entry."
    }
  }

  // --- Smart Scheduling Suggestions ---

  fun openSmartSuggestions(maxMinutes: Int? = null, slot: MealSlotType? = null) {
    viewModelScope.launch {
      val savedIds = recipeRepository.savedRecipeIds.first()
      val inv = inventoryRepository.items.first()
      val prefs = userPreferencesRepository.preferences.first()
      val suggestions = SmartSchedulingEngine.generateSuggestions(
        recipes = recipeRepository.getAllRecipes(),
        savedRecipeIds = savedIds,
        inventory = inv,
        existingEntries = uiState.value.mealPlanEntries,
        prefs = prefs,
        targetDateKey = _selectedDateKey.value,
        maxMinutes = maxMinutes,
        preferredSlot = slot,
        aiGateway = aiGateway,
      )
      _pendingSuggestions.value = suggestions
      _showSuggestionsDialog.value = true
    }
  }

  fun applyScheduleSuggestion(suggestion: ScheduleSuggestion, alsoQueueMissingToShopping: Boolean) {
    viewModelScope.launch {
      val inv = inventoryRepository.items.first()
      val tempEntry = MealPlanEntry(
        id = "tmp_${suggestion.recipe.id}",
        localDateKey = suggestion.suggestedDateKey,
        slotType = suggestion.suggestedSlot,
        recipeId = suggestion.recipe.id,
        servings = suggestion.servings,
      )
      val missing = if (alsoQueueMissingToShopping) {
        MealPlanShoppingEngine.calculateShoppingNeeds(
          entries = listOf(tempEntry),
          recipesById = mapOf(suggestion.recipe.id to suggestion.recipe),
          inventory = inv,
        ).filter { it.isSelectedForList }
      } else emptyList()

      val res = workflowCoordinator.executeExpiryRecipeScheduleAndShop(
        recipe = suggestion.recipe,
        dateKey = suggestion.suggestedDateKey,
        slotType = suggestion.suggestedSlot,
        servings = suggestion.servings,
        missingCandidates = missing,
        listId = _targetListId.value,
      )
      _showSuggestionsDialog.value = false
      _statusMessage.value = when (res) {
        is WorkflowExecutionResult.Success -> res.summary
        is WorkflowExecutionResult.Failed -> res.reason
      }
    }
  }

  fun dismissSuggestionsDialog() { _showSuggestionsDialog.value = false }

  // --- Kitchen Calendar Tasks & Quiet Hours ---

  fun createKitchenTask(
    title: String,
    notes: String,
    type: KitchenTaskType,
    priority: TaskPriority,
    dateKey: String,
    recurrenceRule: TaskRecurrenceRule,
    assignedMember: String?,
    assignedMemberId: String? = null,
    requiresVerification: Boolean = false,
  ) {
    if (title.isBlank()) return
    val state = uiState.value
    if (state.isSharedWorkspace && assignedMemberId != null && !state.canAssignTasks) {
      _statusMessage.value = "Only Administrators or Owners can assign tasks to household members."
      return
    }
    viewModelScope.launch {
      planningRepository.addOrUpdateTask(
        KitchenTask(
          id = "task_${UUID.randomUUID().toString().take(8)}",
          title = title,
          notes = notes,
          type = type,
          priority = priority,
          localDateKey = dateKey,
          dueAtMillis = LocalDateHelper.startOfDayMillis(dateKey),
          recurrenceRule = recurrenceRule,
          assignedMemberName = assignedMember?.trim()?.takeIf { it.isNotBlank() },
          assignedMemberId = assignedMemberId,
          assignedByMemberId = if (assignedMemberId != null) state.currentMember?.id else null,
          workspaceId = state.activeWorkspaceId,
          requiresVerification = requiresVerification,
        ),
      )
      _statusMessage.value = "Added task '$title'."
    }
  }

  fun assignTaskToMember(taskId: String, memberId: String?, memberName: String?) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = planningRepository.assignOrReassignTask(
        taskId = taskId,
        targetMemberId = memberId,
        targetMemberName = memberName,
        actorUserId = state.userPreferences.localUserId,
        actorMemberId = state.currentMember?.id,
        actorName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun acceptAssignedTask(taskId: String) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = planningRepository.acceptAssignedTask(
        taskId = taskId,
        actorMemberId = state.currentMember?.id ?: state.userPreferences.localUserId,
        actorName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun verifyTask(taskId: String) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = planningRepository.verifyCompletedTask(
        taskId = taskId,
        actorUserId = state.userPreferences.localUserId,
        verifierName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun toggleTaskCompleted(taskId: String) {
    val state = uiState.value
    viewModelScope.launch {
      planningRepository.toggleTaskCompleted(
        taskId = taskId,
        actorName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
    }
  }

  fun snoozeTask(taskId: String) {
    viewModelScope.launch {
      planningRepository.snoozeTask(taskId)
      _statusMessage.value = "Snoozed reminder for 4 hours."
    }
  }

  fun deleteTask(taskId: String) {
    viewModelScope.launch { planningRepository.deleteTask(taskId) }
  }

  fun toggleQuietHours(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateInventoryNotificationPreferences {
        it.copy(quietHoursEnabled = enabled)
      }
    }
  }

  // --- Meal Prep & Batch Cooking ---

  fun createMealPrepSession(title: String, dateKey: String, selectedRecipes: List<Pair<Recipe, Int>>) {
    if (selectedRecipes.isEmpty()) return
    viewModelScope.launch {
      val inv = inventoryRepository.items.first()
      val session = planningRepository.buildSessionPlan(title, dateKey, selectedRecipes, inv)
      planningRepository.saveMealPrepSession(session)
      _statusMessage.value = "Created meal prep session '${session.title}' (ingredients reserved only)."
    }
  }

  fun toggleMealPrepStep(session: MealPrepSession, stepId: String) {
    val updatedSteps = session.steps.map { st ->
      if (st.id == stepId) st.copy(isCompleted = !st.isCompleted) else st
    }
    val nextStatus = when {
      updatedSteps.all { it.isCompleted } -> com.example.core.model.MealPrepStatus.IN_PROGRESS
      updatedSteps.any { it.isCompleted } -> com.example.core.model.MealPrepStatus.IN_PROGRESS
      else -> session.status
    }
    viewModelScope.launch {
      planningRepository.saveMealPrepSession(session.copy(steps = updatedSteps, status = nextStatus))
    }
  }

  fun confirmMealPrepCompletion(
    session: MealPrepSession,
    recordLeftover: Boolean,
    leftoverName: String,
    leftoverQtyText: String,
    leftoverUnit: String,
    leftoverStorageId: String,
    leftoverDaysValid: Int?,
    leftoverContainerInfo: String = "Shallow airtight container",
  ) {
    val state = uiState.value
    val expiryMillis = leftoverDaysValid?.takeIf { it > 0 }?.let {
      System.currentTimeMillis() + it * 86_400_000L
    }
    viewModelScope.launch {
      val (deducted, leftoversSaved) = planningRepository.confirmMealPrepConsumptionAndSaveLeftovers(
        session = session,
        inventoryRepository = inventoryRepository,
        recordLeftoverBatch = recordLeftover,
        leftoverName = leftoverName,
        leftoverQty = leftoverQtyText.toDoubleOrNull(),
        leftoverUnit = leftoverUnit,
        leftoverStorageId = leftoverStorageId,
        leftoverExpiryMillis = expiryMillis,
        foodSafetyRepository = foodSafetyRepository,
        leftoverContainerInfo = leftoverContainerInfo,
        leftoverQualityWindowDays = leftoverDaysValid ?: 3,
        workspaceId = state.activeWorkspaceId,
        ownerMemberId = state.currentMember?.id ?: state.userPreferences.localUserId,
        ownerName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
      _statusMessage.value = "Completed prep: $deducted ingredient deduction(s), $leftoversSaved leftover batch(es) recorded."
    }
  }

  fun logLeftoverReheating(
    leftoverId: String,
    servingsUsedText: String,
    reheatingMethod: String,
    temperatureConfirmed: Boolean,
  ) {
    val repo = foodSafetyRepository ?: return
    val state = uiState.value
    viewModelScope.launch {
      val updated = repo.logLeftoverReheatingAndServe(
        leftoverId = leftoverId,
        servingsUsed = servingsUsedText.toDoubleOrNull() ?: 1.0,
        reheatingMethod = reheatingMethod,
        temperatureConfirmed = temperatureConfirmed,
        actorName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
      _statusMessage.value = if (updated != null) {
        "Logged reheating on ${updated.title} (${updated.remainingServings} ${updated.unit} remaining)."
      } else "Leftover not found."
    }
  }

  fun discardLeftover(leftoverId: String, reason: WasteReason, notes: String) {
    val repo = foodSafetyRepository ?: return
    val state = uiState.value
    viewModelScope.launch {
      val outcome = repo.discardLeftoverWithReason(
        leftoverId = leftoverId,
        reason = reason,
        notes = notes,
        actorUserId = state.userPreferences.localUserId,
        actorName = state.currentMember?.displayName ?: state.userPreferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun deleteMealPrepSession(sessionId: String) {
    viewModelScope.launch { planningRepository.deleteMealPrepSession(sessionId) }
  }

  fun dismissStatus() { _statusMessage.value = null }

  class Factory(
    private val planningRepository: PlanningRepository,
    private val recipeRepository: RecipeRepository,
    private val inventoryRepository: InventoryRepository,
    private val shoppingRepository: ShoppingRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiGateway: AiGateway,
    private val workflowCoordinator: KitchenWorkflowCoordinator,
    private val initialTab: PlanningWorkspaceTab = PlanningWorkspaceTab.MEAL_PLAN,
    private val householdRepository: HouseholdRepository? = null,
    private val foodSafetyRepository: FoodSafetyRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      PlanningViewModel(
        planningRepository = planningRepository,
        recipeRepository = recipeRepository,
        inventoryRepository = inventoryRepository,
        shoppingRepository = shoppingRepository,
        userPreferencesRepository = userPreferencesRepository,
        aiGateway = aiGateway,
        workflowCoordinator = workflowCoordinator,
        initialTab = initialTab,
        householdRepository = householdRepository,
        foodSafetyRepository = foodSafetyRepository,
      ) as T
  }
}
