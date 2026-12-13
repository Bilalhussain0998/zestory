package com.example.feature.commandcenter

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.gateway.AiGateway
import com.example.core.data.CommandCenterRepository
import com.example.core.data.DataManagementRepository
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.CommandExecutionContext
import com.example.core.intelligence.CommandSuggestionEngine
import com.example.core.intelligence.NaturalLanguageCommandEngine
import com.example.core.intelligence.UniversalSearchEngine
import com.example.core.intelligence.UniversalSearchSnapshot
import com.example.core.intelligence.WorkflowOrchestrationEngine
import com.example.core.model.BackgroundActivityCategory
import com.example.core.model.BackgroundActivityItem
import com.example.core.model.CommandHistoryRecord
import com.example.core.model.CommandIntentType
import com.example.core.model.CommandInterpretation
import com.example.core.model.CommandRiskLevel
import com.example.core.model.CommandShortcutSuggestion
import com.example.core.model.ContextualActionType
import com.example.core.model.CrossFeatureWorkflowRequest
import com.example.core.model.CrossFeatureWorkflowType
import com.example.core.model.DietaryTag
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealSlotType
import com.example.core.model.ProactiveSuggestionFrequency
import com.example.core.model.SavedSearchShortcut
import com.example.core.model.SearchContextualAction
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.SearchResultDomain
import com.example.core.model.UniversalSearchFilter
import com.example.core.model.UniversalSearchSort
import com.example.core.model.UniversalSearchWorkspaceResult
import com.example.core.model.UserPreferences
import com.example.core.model.WorkflowExecutionRecord
import com.example.core.model.WorkflowRunStatus
import com.example.core.navigation.ZestoryRoutes
import com.example.core.cooking.CookingTimerController
import com.example.core.data.CookingSessionRepository
import com.example.core.security.SensitiveLogSanitizer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CommandCenterUiState(
  val query: String = "",
  val filter: UniversalSearchFilter = UniversalSearchFilter(),
  val savedRecipesOnlyMode: Boolean = false,
  val unfinishedCookingOnlyMode: Boolean = false,
  val searchResult: UniversalSearchWorkspaceResult = UniversalSearchWorkspaceResult(
    query = "",
    filter = UniversalSearchFilter(),
    resultsByDomain = emptyMap(),
    flatRankedResults = emptyList(),
    totalCount = 0,
    explanationSummary = "",
  ),
  val currentInterpretation: CommandInterpretation? = null,
  val resolvedClarificationParams: Map<String, String> = emptyMap(),
  val shortcutSuggestions: List<CommandShortcutSuggestion> = emptyList(),
  val workflows: List<WorkflowExecutionRecord> = emptyList(),
  val activeWorkflowCount: Int = 0,
  val backgroundActivities: List<BackgroundActivityItem> = emptyList(),
  val commandHistory: List<CommandHistoryRecord> = emptyList(),
  val savedSearches: List<SavedSearchShortcut> = emptyList(),
  val privacyPreferences: SearchPrivacyPreferences = SearchPrivacyPreferences(),
  val languageCode: String = "en",
  val activeWorkspaceName: String = "Personal Kitchen",
  val statusMessage: String? = null,
  val pendingNavigationRoute: String? = null,
)

class CommandCenterViewModel(
  private val commandCenterRepository: CommandCenterRepository,
  private val workflowEngine: WorkflowOrchestrationEngine,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val inventoryRepository: InventoryRepository,
  private val shoppingRepository: ShoppingRepository,
  private val planningRepository: PlanningRepository,
  private val recipeRepository: RecipeRepository,
  private val cookingSessionRepository: CookingSessionRepository,
  private val cookingTimerController: CookingTimerController,
  private val foodSafetyRepository: FoodSafetyRepository,
  private val householdRepository: HouseholdRepository,
  private val personalizationRepository: PersonalizationRepository,
  private val dataManagementRepository: DataManagementRepository,
  private val aiGateway: AiGateway,
) : ViewModel() {

  private val _query = MutableStateFlow("")
  private val _filter = MutableStateFlow(UniversalSearchFilter())
  private val _savedOnly = MutableStateFlow(false)
  private val _unfinishedOnly = MutableStateFlow(false)
  private val _clarifications = MutableStateFlow<Map<String, String>>(emptyMap())
  private val _statusMessage = MutableStateFlow<String?>(null)
  private val _pendingNavRoute = MutableStateFlow<String?>(null)

  private val coroutineHandler = CoroutineExceptionHandler { _, throwable ->
    _statusMessage.value = SensitiveLogSanitizer.sanitizeErrorMessage(throwable)
  }

  private val controlFlow = combine(
    _query,
    _filter,
    _savedOnly,
    _unfinishedOnly,
    _clarifications,
  ) { q, f, savedOnly, unfinishedOnly, clar ->
    ControlState(q, f, savedOnly, unfinishedOnly, clar)
  }

  private val repoCoreFlow = combine(
    userPreferencesRepository.preferences,
    inventoryRepository.items,
    shoppingRepository.shoppingLists,
    shoppingRepository.allShoppingItems,
    planningRepository.mealPlanEntries,
  ) { prefs, inv, lists, shopItems, mealPlans ->
    RepoCore(prefs, inv, lists, shopItems, mealPlans)
  }

  private val personalizationFlow = combine(
    personalizationRepository.inferredPreferences,
    personalizationRepository.behavioralSignals,
    personalizationRepository.recommendationFeedback,
  ) { inferred, signals, feedback ->
    Triple(inferred, signals, feedback)
  }

  private val repoSecondaryFlow = combine(
    planningRepository.kitchenTasks,
    recipeRepository.savedRecipeIds,
    recipeRepository.collections,
    recipeRepository.generatedRecipes,
    personalizationFlow,
  ) { tasks, savedIds, cols, genRecipes, pData ->
    RepoSecondary(tasks, savedIds, cols, genRecipes, pData.first, pData.second, pData.third)
  }

  private val repoActivityFlow = combine(
    cookingSessionRepository.recentSessions,
    cookingTimerController.timers,
    foodSafetyRepository.leftovers,
    foodSafetyRepository.wasteRecords,
    householdRepository.households,
  ) { sessions, timers, leftovers, waste, households ->
    RepoActivity(sessions, timers, leftovers, waste, households)
  }

  private val commandDataFlow = combine(
    householdRepository.allMembers,
    commandCenterRepository.workflows,
    commandCenterRepository.dismissedShortcutKeys,
    commandCenterRepository.backgroundActivities,
    dataManagementRepository.backupHistoryFlow,
  ) { members, workflows, dismissedKeys, bgActivities, backups ->
    CommandRepoData(members, workflows, dismissedKeys, bgActivities, backups)
  }

  private val userIdFlow = userPreferencesRepository.preferences
    .map { prefs ->
      if (prefs.isRegisteredAccount && !prefs.accountEmail.isNullOrBlank()) {
        "user_${prefs.accountEmail}"
      } else {
        "guest_local"
      }
    }
    .distinctUntilChanged()

  @OptIn(ExperimentalCoroutinesApi::class)
  private val scopedCommandHistoryFlow = userIdFlow.flatMapLatest { uid ->
    commandCenterRepository.observeCommandHistory(uid)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private val scopedSavedSearchesFlow = userIdFlow.flatMapLatest { uid ->
    commandCenterRepository.observeSavedSearches(uid)
  }

  private suspend fun currentLocalUserId(): String {
    val prefs = userPreferencesRepository.preferences.first()
    return if (prefs.isRegisteredAccount && !prefs.accountEmail.isNullOrBlank()) {
      "user_${prefs.accountEmail}"
    } else {
      "guest_local"
    }
  }

  val uiState: StateFlow<CommandCenterUiState> = combine(
    combine(controlFlow, repoCoreFlow, repoSecondaryFlow) { c, r1, r2 -> Triple(c, r1, r2) },
    combine(repoActivityFlow, commandDataFlow, dataManagementRepository.syncChangesFlow) { r3, cmd, syncChanges -> Triple(r3, cmd, syncChanges) },
    combine(
      scopedCommandHistoryFlow,
      scopedSavedSearchesFlow,
      _statusMessage,
      _pendingNavRoute,
    ) { history, saved, status, navRoute ->
      ExtraUiData(history, saved, status, navRoute)
    },
  ) { (ctrl, core, sec), (act, cmd, syncChanges), extra ->
    val prefs = core.prefs

    val activeWsId = prefs.activeWorkspaceId
    val activeHh = cmd.householdsOrNull(act.households, activeWsId)
    val currentMember = cmd.members.firstOrNull {
      it.householdId == activeWsId && it.isCurrentLocalUser && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }
    val allRecipes = recipeRepository.getAllRecipes()
    val pCtx = AdaptiveRecommendationEngine.buildContext(
      preferences = prefs,
      inferredPreferences = sec.inferredPreferences,
      signals = sec.behavioralSignals,
      feedbackMap = sec.recommendationFeedback,
      inventoryItems = core.inv,
    )
    val snapshot = UniversalSearchSnapshot(
      recipes = allRecipes,
      savedRecipeIds = sec.savedIds,
      collections = sec.collections,
      inventoryItems = core.inv,
      shoppingLists = core.lists,
      shoppingItems = core.shopItems,
      mealPlans = core.mealPlans,
      kitchenTasks = sec.tasks,
      cookingSessions = act.sessions,
      cookingTimers = act.timers,
      leftovers = act.leftovers,
      wasteRecords = act.waste,
      households = act.households,
      householdMembers = cmd.members,
      userPreferences = prefs,
      personalizationContext = pCtx,
      activeWorkspaceId = activeWsId,
      currentMember = currentMember,
      activeHousehold = activeHh,
      semanticProviderConnected = aiGateway.currentMode == AiOperatingMode.CONNECTED,
    )

    val interpretation = if (ctrl.query.isNotBlank()) {
      NaturalLanguageCommandEngine.interpret(
        rawCommand = ctrl.query,
        context = CommandExecutionContext(
          recipes = allRecipes,
          savedRecipeIds = sec.savedIds,
          inventoryItems = core.inv,
          shoppingLists = core.lists,
          shoppingItems = core.shopItems,
          mealPlans = core.mealPlans,
          activeWorkflows = cmd.workflows,
          userPreferences = prefs,
          activeWorkspaceId = activeWsId,
          activeHousehold = activeHh,
          currentMember = currentMember,
          resolvedParams = ctrl.clarifications,
        ),
      )
    } else null

    val effectiveFilter = ctrl.filter.copy(
      query = ctrl.query,
      expiringOnly = ctrl.filter.expiringOnly ||
        interpretation?.intent == CommandIntentType.SHOW_EXPIRING_SOON ||
        interpretation?.intent == CommandIntentType.USE_FIRST_RECOMMENDATION,
    )

    val savedFilterFlag = ctrl.savedOnly || interpretation?.intent == CommandIntentType.SHOW_SAVED_RECIPES_FILTER
    val unfinishedFlag = ctrl.unfinishedOnly || interpretation?.intent == CommandIntentType.SHOW_UNFINISHED_COOKING

    val searchResult = UniversalSearchEngine.search(
      snapshot = snapshot,
      filter = effectiveFilter,
      savedRecipesOnly = savedFilterFlag,
      unfinishedCookingOnly = unfinishedFlag,
    )

    val suggestions = CommandSuggestionEngine.buildSuggestions(
      inventoryItems = core.inv,
      shoppingItems = core.shopItems,
      mealPlans = core.mealPlans,
      cookingSessions = act.sessions,
      preferences = prefs,
      dismissedKeys = cmd.dismissedKeys,
    )

    val backupActivities = cmd.backups.take(8).map { b ->
      BackgroundActivityItem(
        id = "bg_bk_${b.backupId}",
        category = BackgroundActivityCategory.BACKUP,
        title = "Backup: ${b.fileName}",
        subtitle = "${b.backupLocationType} • Schema v${b.schemaVersion}",
        status = WorkflowRunStatus.COMPLETED,
        progressFraction = 1f,
        relatedRoute = ZestoryRoutes.BACKUP_AND_RESTORE,
        createdAtMillis = b.createdAtMillis,
        updatedAtMillis = b.createdAtMillis,
      )
    }
    val syncPendingCount = syncChanges.count { it.state != com.example.core.model.SyncChangeState.SYNCED }
    val syncItem = if (syncChanges.isNotEmpty()) {
      listOf(
        BackgroundActivityItem(
          id = "bg_sync_summary",
          category = BackgroundActivityCategory.CLOUD_SYNC,
          title = if (syncPendingCount > 0) "Cloud Sync Queue ($syncPendingCount pending)" else "Sync Log Up to Date",
          subtitle = if (dataManagementRepository.isCloudSyncConfigured) "Cloud sync ready" else "Local-only outbox (cloud sync backend not configured)",
          status = if (syncPendingCount > 0) WorkflowRunStatus.PAUSED else WorkflowRunStatus.COMPLETED,
          progressFraction = if (syncPendingCount == 0) 1f else null,
          relatedRoute = ZestoryRoutes.SYNC_AND_DATA,
          updatedAtMillis = syncChanges.maxOf { it.updatedAtMillis },
        ),
      )
    } else emptyList()

    val mergedActivities = (cmd.bgActivities + backupActivities + syncItem)
      .distinctBy { it.id }
      .sortedByDescending { it.updatedAtMillis }

    CommandCenterUiState(
      query = ctrl.query,
      filter = effectiveFilter,
      savedRecipesOnlyMode = savedFilterFlag,
      unfinishedCookingOnlyMode = unfinishedFlag,
      searchResult = searchResult,
      currentInterpretation = interpretation,
      resolvedClarificationParams = ctrl.clarifications,
      shortcutSuggestions = suggestions,
      workflows = cmd.workflows,
      activeWorkflowCount = cmd.workflows.count { !it.status.isTerminal },
      backgroundActivities = mergedActivities,
      commandHistory = extra.guestHistory,
      savedSearches = extra.guestSaved,
      privacyPreferences = prefs.searchPrivacyPreferences,
      languageCode = prefs.languageCode,
      activeWorkspaceName = activeHh?.name ?: "Personal Kitchen",
      statusMessage = extra.status,
      pendingNavigationRoute = extra.navRoute,
    )
  }.flowOn(Dispatchers.Default)
    .distinctUntilChanged()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = CommandCenterUiState(),
    )

  fun updateQuery(newQuery: String) {
    _query.value = newQuery
    _clarifications.value = emptyMap()
    _savedOnly.value = false
    _unfinishedOnly.value = false
  }

  fun setDomainFilter(domain: SearchResultDomain?) {
    val current = _filter.value.selectedDomains
    val next = when {
      domain == null -> emptySet()
      domain in current -> current - domain
      else -> current + domain
    }
    _filter.value = _filter.value.copy(selectedDomains = next)
  }

  fun setSortOption(sort: UniversalSearchSort) {
    _filter.value = _filter.value.copy(sortOption = sort)
  }

  fun setDietaryFilter(tag: DietaryTag?) {
    _filter.value = _filter.value.copy(dietaryTag = if (_filter.value.dietaryTag == tag) null else tag)
  }

  fun toggleExpiringOnly() {
    _filter.value = _filter.value.copy(expiringOnly = !_filter.value.expiringOnly)
  }

  fun selectClarificationOption(paramKey: String, value: String) {
    _clarifications.value = _clarifications.value + (paramKey to value)
  }

  fun applySampleCommand(commandText: String) {
    _clarifications.value = emptyMap()
    _query.value = commandText
  }

  fun submitCommand(appContext: Context? = null) {
    val state = uiState.value
    val interp = state.currentInterpretation ?: return
    if (!interp.permissionAllowed) {
      _statusMessage.value = interp.permissionBlockReason ?: "Permission denied for this workspace action."
      return
    }
    if (interp.missingParameters.isNotEmpty()) {
      _statusMessage.value = "Please pick an option above to complete the missing detail."
      return
    }

    viewModelScope.launch(coroutineHandler) {
      val wfReq = interp.workflowRequest
      if (wfReq != null && (interp.riskLevel == CommandRiskLevel.LOW && !wfReq.requiresConfirmation)) {
        val created = workflowEngine.createWorkflow(
          request = wfReq,
          actorUserId = currentLocalUserId(),
          executeImmediately = true,
        )
        commandCenterRepository.recordCommandHistory(
          interpretation = interp,
          workflowId = created.id,
          statusLabel = created.status.label,
          localUserId = currentLocalUserId(),
          privacy = state.privacyPreferences,
        )
        _statusMessage.value = created.affectedEntitySummary.ifBlank { created.summary }
      } else if (wfReq != null) {
        // Medium/High risk: create awaiting confirmation so user explicitly confirms in preview or monitor
        _statusMessage.value = "Review the preview card and tap Confirm & Run to apply changes."
      } else {
        // Read-only / Search / Navigation low risk command
        commandCenterRepository.recordCommandHistory(
          interpretation = interp,
          workflowId = null,
          statusLabel = "Executed",
          localUserId = currentLocalUserId(),
          privacy = state.privacyPreferences,
        )
        if (interp.intent == CommandIntentType.NAVIGATE_SCREEN ||
          interp.intent == CommandIntentType.CREATE_RECIPE_IN_STUDIO
        ) {
          _pendingNavRoute.value = interp.navigationRoute
        } else {
          _statusMessage.value = "${interp.targetSummary} — ${state.searchResult.totalCount} matching result(s) below."
        }
      }
    }
  }

  fun confirmAndRunWorkflow(
    appContext: Context? = null,
    runInBackground: Boolean = false,
  ) {
    val state = uiState.value
    val interp = state.currentInterpretation ?: return
    val wfReq = interp.workflowRequest ?: return
    if (!interp.permissionAllowed) {
      _statusMessage.value = interp.permissionBlockReason ?: "Permission denied."
      return
    }
    if (interp.missingParameters.isNotEmpty()) {
      _statusMessage.value = "Please resolve the missing selection first."
      return
    }

    viewModelScope.launch(coroutineHandler) {
      val created = workflowEngine.createWorkflow(
        request = wfReq.copy(runInBackground = runInBackground),
        actorUserId = currentLocalUserId(),
        executeImmediately = !runInBackground,
      )
      val finalRecord = if (runInBackground && appContext != null) {
        workflowEngine.enqueueBackgroundWork(appContext, created.id)
        workflowEngine.approveAndStartWorkflow(created.id, appContext, preferBackgroundWorker = false) ?: created
      } else {
        created
      }
      commandCenterRepository.recordCommandHistory(
        interpretation = interp,
        workflowId = finalRecord.id,
        statusLabel = finalRecord.status.label,
        localUserId = currentLocalUserId(),
        privacy = state.privacyPreferences,
      )
      _statusMessage.value = if (finalRecord.status == WorkflowRunStatus.FAILED) {
        finalRecord.errorMessage ?: "Workflow failed — open Workflow Monitor to retry."
      } else {
        finalRecord.affectedEntitySummary.ifBlank { finalRecord.summary }
      }
    }
  }

  fun executeContextualAction(
    action: SearchContextualAction,
    onNavigate: (String) -> Unit,
  ) {
    viewModelScope.launch(coroutineHandler) {
      when (action.actionType) {
        ContextualActionType.OPEN_ROUTE,
        ContextualActionType.OPEN_WORKFLOW_MONITOR,
        ContextualActionType.OPEN_HOUSEHOLD_TASK -> {
          action.targetRoute?.let(onNavigate)
        }

        ContextualActionType.SAVE_RECIPE -> {
          recipeRepository.ensureSaved(action.targetEntityId)
          _statusMessage.value = "Saved recipe to your collection."
        }

        ContextualActionType.ADD_MISSING_TO_SHOPPING -> {
          val wf = workflowEngine.createWorkflow(
            request = CrossFeatureWorkflowRequest(
              workflowType = CrossFeatureWorkflowType.RECIPE_TO_SHOPPING,
              title = action.label,
              summary = action.confirmationNote ?: "Add missing ingredients to Shopping List",
              riskLevel = action.riskLevel,
              recipeId = action.targetEntityId,
              shoppingListId = ShoppingRepository.DEFAULT_LIST_ID,
              requiresConfirmation = false,
            ),
            actorUserId = currentLocalUserId(),
            executeImmediately = true,
          )
          _statusMessage.value = wf.affectedEntitySummary.ifBlank { "Updated shopping list." }
        }

        ContextualActionType.SCHEDULE_MEAL_PLAN -> {
          val recipe = recipeRepository.getRecipeById(action.targetEntityId) ?: return@launch
          val prefs = userPreferencesRepository.preferences.first()
          planningRepository.scheduleMeal(
            dateKey = LocalDateHelper.todayKey(),
            slotType = MealSlotType.DINNER,
            recipe = recipe,
            servings = recipe.defaultServings,
            workspaceId = prefs.activeWorkspaceId,
          )
          _statusMessage.value = "Scheduled '${recipe.title}' for tonight's dinner."
        }

        ContextualActionType.TOGGLE_SHOPPING_CHECK -> {
          val item = shoppingRepository.allShoppingItems.first().firstOrNull { it.id == action.targetEntityId }
            ?: return@launch
          shoppingRepository.toggleChecked(item)
          _statusMessage.value = "${item.name} marked ${if (!item.isChecked) "checked" else "unchecked"}."
        }

        ContextualActionType.RUN_WORKFLOW -> {
          val prefs = userPreferencesRepository.preferences.first()
          val req = if (action.id.startsWith("act_use_first")) {
            CrossFeatureWorkflowRequest(
              workflowType = CrossFeatureWorkflowType.FRESHNESS_TO_WASTE_PREVENTION,
              title = "Use-First: ${action.secondaryEntityId ?: "Priority Item"}",
              summary = action.confirmationNote ?: "Schedule Use-First recipe reminder",
              riskLevel = CommandRiskLevel.MEDIUM,
              inventoryItemIds = listOf(action.targetEntityId),
              workspaceId = prefs.activeWorkspaceId,
              requiresConfirmation = false,
              rollbackSupported = true,
            )
          } else {
            CrossFeatureWorkflowRequest(
              workflowType = CrossFeatureWorkflowType.INVENTORY_TO_RECIPE,
              title = "Cook With ${action.secondaryEntityId ?: "Inventory"}",
              summary = "Find safe recipes matching kitchen stock",
              riskLevel = CommandRiskLevel.LOW,
              inventoryItemIds = listOf(action.targetEntityId),
              workspaceId = prefs.activeWorkspaceId,
              requiresConfirmation = false,
            )
          }
          val wf = workflowEngine.createWorkflow(req, currentLocalUserId(), executeImmediately = true)
          _statusMessage.value = wf.affectedEntitySummary.ifBlank { wf.summary }
        }

        ContextualActionType.ADD_RECIPE_TO_COLLECTION -> {
          recipeRepository.ensureSaved(action.targetEntityId)
          _statusMessage.value = "Added to Saved Recipes."
        }
      }
    }
  }

  fun approveWorkflow(workflowId: String, context: Context? = null) {
    viewModelScope.launch(coroutineHandler) {
      val res = workflowEngine.approveAndStartWorkflow(workflowId, context, preferBackgroundWorker = false)
      _statusMessage.value = res?.affectedEntitySummary?.ifBlank { res.summary } ?: "Workflow updated."
    }
  }

  fun pauseWorkflow(workflowId: String) {
    viewModelScope.launch(coroutineHandler) {
      workflowEngine.pauseWorkflow(workflowId)
      _statusMessage.value = "Workflow paused."
    }
  }

  fun resumeWorkflow(workflowId: String) {
    viewModelScope.launch(coroutineHandler) {
      val res = workflowEngine.resumeWorkflow(workflowId)
      _statusMessage.value = res?.affectedEntitySummary?.ifBlank { "Resumed workflow." }
    }
  }

  fun retryWorkflow(workflowId: String) {
    viewModelScope.launch(coroutineHandler) {
      val res = workflowEngine.retryWorkflow(workflowId)
      _statusMessage.value = res?.affectedEntitySummary?.ifBlank { "Retried workflow." }
    }
  }

  fun cancelWorkflow(workflowId: String) {
    viewModelScope.launch(coroutineHandler) {
      workflowEngine.cancelWorkflow(workflowId)
      _statusMessage.value = "Workflow cancelled."
    }
  }

  fun rollbackWorkflow(workflowId: String) {
    viewModelScope.launch(coroutineHandler) {
      val res = workflowEngine.rollbackWorkflow(workflowId)
      _statusMessage.value = if (res?.isRolledBack == true) {
        "Workflow rolled back safely."
      } else {
        "Nothing reversible found for this workflow."
      }
    }
  }

  fun dismissShortcut(dedupKey: String) {
    viewModelScope.launch(coroutineHandler) { commandCenterRepository.dismissShortcut(dedupKey) }
  }

  fun resetDismissedShortcuts() {
    viewModelScope.launch(coroutineHandler) {
      commandCenterRepository.clearDismissedShortcuts()
      _statusMessage.value = "Restored dismissed command suggestions."
    }
  }

  fun saveCurrentAsShortcut(label: String) {
    val q = _query.value.trim()
    if (q.isBlank()) return
    viewModelScope.launch(coroutineHandler) {
      commandCenterRepository.saveSearchShortcut(
        label = label.ifBlank { q },
        queryText = q,
        domainFilterName = _filter.value.selectedDomains.firstOrNull()?.name,
        isCommand = uiState.value.currentInterpretation?.workflowRequest != null,
        localUserId = currentLocalUserId(),
      )
      _statusMessage.value = "Saved shortcut '$q'."
    }
  }

  fun deleteSavedSearch(id: String) {
    viewModelScope.launch(coroutineHandler) { commandCenterRepository.deleteSavedSearch(id) }
  }

  fun deleteHistoryEntry(id: String) {
    viewModelScope.launch(coroutineHandler) { commandCenterRepository.deleteCommandHistoryById(id) }
  }

  fun clearCommandHistory() {
    viewModelScope.launch(coroutineHandler) {
      commandCenterRepository.clearCommandHistoryForUser(currentLocalUserId())
      _statusMessage.value = "Cleared command history."
    }
  }

  fun updateSearchPrivacy(update: (SearchPrivacyPreferences) -> SearchPrivacyPreferences) {
    viewModelScope.launch(coroutineHandler) {
      userPreferencesRepository.updateSearchPrivacyPreferences(update)
    }
  }

  fun setSuggestionFrequency(frequency: ProactiveSuggestionFrequency) {
    updateSearchPrivacy { it.copy(proactiveSuggestionFrequency = frequency) }
  }

  fun consumeStatusMessage() {
    _statusMessage.value = null
  }

  fun consumePendingNavigationRoute() {
    _pendingNavRoute.value = null
  }

  private fun CommandRepoData.householdsOrNull(
    households: List<com.example.core.model.Household>,
    activeWsId: String?,
  ) = activeWsId?.let { id -> households.firstOrNull { it.id == id && !it.isDeleted } }

  private data class ControlState(
    val query: String,
    val filter: UniversalSearchFilter,
    val savedOnly: Boolean,
    val unfinishedOnly: Boolean,
    val clarifications: Map<String, String>,
  )

  private data class RepoCore(
    val prefs: UserPreferences,
    val inv: List<com.example.core.model.InventoryItem>,
    val lists: List<com.example.core.model.ShoppingListGroup>,
    val shopItems: List<com.example.core.model.ShoppingListItem>,
    val mealPlans: List<com.example.core.model.MealPlanEntry>,
  )

  private data class RepoSecondary(
    val tasks: List<com.example.core.model.KitchenTask>,
    val savedIds: Set<String>,
    val collections: List<com.example.core.model.RecipeCollection>,
    val genRecipes: List<com.example.core.model.Recipe>,
    val inferredPreferences: List<com.example.core.model.InferredPreference>,
    val behavioralSignals: List<com.example.core.model.BehavioralSignalRecord>,
    val recommendationFeedback: Map<String, Int>,
  )

  private data class RepoActivity(
    val sessions: List<com.example.core.model.CookingSessionState>,
    val timers: List<com.example.core.model.CookingTimer>,
    val leftovers: List<com.example.core.model.LeftoverRecord>,
    val waste: List<com.example.core.model.FoodWasteRecord>,
    val households: List<com.example.core.model.Household>,
  )

  private data class CommandRepoData(
    val members: List<com.example.core.model.HouseholdMember>,
    val workflows: List<WorkflowExecutionRecord>,
    val dismissedKeys: Set<String>,
    val bgActivities: List<BackgroundActivityItem>,
    val backups: List<com.example.core.model.BackupMetadata>,
  )

  private data class ExtraUiData(
    val guestHistory: List<CommandHistoryRecord>,
    val guestSaved: List<SavedSearchShortcut>,
    val status: String?,
    val navRoute: String?,
  )

  class Factory(
    private val commandCenterRepository: CommandCenterRepository,
    private val workflowEngine: WorkflowOrchestrationEngine,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val inventoryRepository: InventoryRepository,
    private val shoppingRepository: ShoppingRepository,
    private val planningRepository: PlanningRepository,
    private val recipeRepository: RecipeRepository,
    private val cookingSessionRepository: CookingSessionRepository,
    private val cookingTimerController: CookingTimerController,
    private val foodSafetyRepository: FoodSafetyRepository,
    private val householdRepository: HouseholdRepository,
    private val personalizationRepository: PersonalizationRepository,
    private val dataManagementRepository: DataManagementRepository,
    private val aiGateway: AiGateway,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return CommandCenterViewModel(
        commandCenterRepository = commandCenterRepository,
        workflowEngine = workflowEngine,
        userPreferencesRepository = userPreferencesRepository,
        inventoryRepository = inventoryRepository,
        shoppingRepository = shoppingRepository,
        planningRepository = planningRepository,
        recipeRepository = recipeRepository,
        cookingSessionRepository = cookingSessionRepository,
        cookingTimerController = cookingTimerController,
        foodSafetyRepository = foodSafetyRepository,
        householdRepository = householdRepository,
        personalizationRepository = personalizationRepository,
        dataManagementRepository = dataManagementRepository,
        aiGateway = aiGateway,
      ) as T
    }
  }
}
