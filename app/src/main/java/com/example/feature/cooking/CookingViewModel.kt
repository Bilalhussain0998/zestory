package com.example.feature.cooking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.validation.CookingAssistantResponse
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.cooking.ContextHelpEngine
import com.example.core.cooking.CookingSafetyGuidanceEngine
import com.example.core.cooking.CookingSessionIntelligenceEngine
import com.example.core.cooking.CookingStepEngine
import com.example.core.cooking.CookingTimerController
import com.example.core.cooking.VoiceCommandParserEngine
import com.example.core.data.CompleteCookingOutcome
import com.example.core.data.CookingSessionRepository
import com.example.core.data.CulinaryStudioRepository
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.ProposedBatchDeduction
import com.example.core.inventory.RecipeInventoryCheck
import com.example.core.model.BehavioralSignalType
import com.example.core.model.ContextHelpAdvice
import com.example.core.model.ContextHelpTopic
import com.example.core.model.CookingDifficultyFeedback
import com.example.core.model.CookingSafetyItem
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CookingSessionSummaryIntelligence
import com.example.core.model.CookingTimer
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.Recipe
import com.example.core.model.ServingScalingReport
import com.example.core.model.StructuredCookingStep
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimerHistoryEvent
import com.example.core.model.UserPreferences
import com.example.core.model.VoiceCommandIntent
import com.example.core.model.VoiceCommandParseResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CookingWorkspaceMode {
  PREP_CHECKLIST,
  STEP_BY_STEP,
}

data class CookingUiState(
  val recipe: Recipe? = null,
  val session: CookingSessionState? = null,
  val workspaceMode: CookingWorkspaceMode = CookingWorkspaceMode.STEP_BY_STEP,
  val currentStepIndex: Int = 0,
  val structuredSteps: List<StructuredCookingStep> = emptyList(),
  val scalingReport: ServingScalingReport? = null,
  val inventoryChecks: List<RecipeInventoryCheck> = emptyList(),
  val safetyChecklist: List<CookingSafetyItem> = emptyList(),
  val prepChecklist: List<String> = emptyList(),
  val sessionIntelligence: CookingSessionSummaryIntelligence? = null,
  val timers: List<CookingTimer> = emptyList(),
  val timerHistory: List<TimerHistoryEvent> = emptyList(),
  val justCompletedTimerLabel: String? = null,
  val justCompletedTimerStepNumber: Int? = null,
  val isAssistantLoading: Boolean = false,
  val assistantResponse: CookingAssistantResponse? = null,
  val assistantStatusMessage: String? = null,
  val isLoadingContextHelp: Boolean = false,
  val contextHelpAdvice: ContextHelpAdvice? = null,
  val substitutionIngredientTarget: String? = null,
  val substitutionSuggestions: List<SubstitutionOption> = emptyList(),
  val substitutionFallbackNames: List<String> = emptyList(),
  val showPostCookCompletionSheet: Boolean = false,
  val showPostCookDeductionSheet: Boolean = false,
  val proposedDeductions: List<ProposedBatchDeduction> = emptyList(),
  val completionOutcome: CompleteCookingOutcome? = null,
  val instructionDetailLevel: InstructionDetailLevel = InstructionDetailLevel.STANDARD,
  val temperatureUnit: TemperatureUnit = TemperatureUnit.FAHRENHEIT,
  val languageCode: String = "en",
  val timerVibrationEnabled: Boolean = true,
  val timerSoundEnabled: Boolean = true,
  val isHighContrastCooking: Boolean = false,
  val cookingTextScale: Float = 1.0f,
  val isReducedMotion: Boolean = false,
  val keepScreenAwake: Boolean = true,
  val isVoiceActive: Boolean = false,
  val voiceStatusMessage: String? = null,
  val lastVoiceParseResult: VoiceCommandParseResult? = null,
  val recentSessions: List<CookingSessionState> = emptyList(),
  val userPreferences: UserPreferences = UserPreferences(),
  val statusBannerMessage: String? = null,
)

class CookingViewModel(
  recipeId: String,
  private val recipeRepository: RecipeRepository,
  private val userPreferencesRepository: UserPreferencesRepository? = null,
  private val aiGateway: AiGateway = ZestoryAiModule.createDefaultGateway(AiProviderRegistry()),
  private val inventoryRepository: InventoryRepository? = null,
  private val personalizationRepository: PersonalizationRepository? = null,
  private val cookingSessionRepository: CookingSessionRepository? = null,
  private val timerController: CookingTimerController = CookingTimerController(),
  private val foodSafetyRepository: FoodSafetyRepository? = null,
  private val planningRepository: PlanningRepository? = null,
  private val householdRepository: HouseholdRepository? = null,
  private val culinaryStudioRepository: CulinaryStudioRepository? = null,
) : ViewModel() {

  private val recipe: Recipe? = recipeRepository.getRecipeById(recipeId)
  private val _uiState = MutableStateFlow(CookingUiState(recipe = recipe))
  val uiState: StateFlow<CookingUiState> = _uiState.asStateFlow()

  private val fallbackSessionId = "cook_local_${recipeId}"

  init {
    initializeCookingSession()
    observePreferencesAndInventory()
    observeTimers()
  }

  private fun initializeCookingSession() {
    val target = recipe ?: return
    val safetyItems = CookingSafetyGuidanceEngine.buildCookingSafetyChecklist(target)
    val prepItems = buildPrepChecklist(target)

    val initialSession = CookingSessionState(
      sessionId = fallbackSessionId,
      recipeId = target.id,
      recipeTitle = target.title,
      status = CookingSessionStatus.ACTIVE,
      currentStepIndex = 0,
      servings = target.defaultServings,
    )
    _uiState.update { state ->
      rebuildDerivedState(
        state.copy(
          session = initialSession,
          safetyChecklist = safetyItems,
          prepChecklist = prepItems,
        ),
      )
    }

    val repo = cookingSessionRepository ?: return
    viewModelScope.launch {
      val prefs = userPreferencesRepository?.preferences?.first() ?: UserPreferences()
      val (restoredSession, restoredTimers) = repo.startOrRestoreSession(
        recipe = target,
        defaultServings = target.defaultServings,
        defaultDetailLevel = prefs.adaptiveCookingPreferences.instructionDetailLevel,
        highContrastDefault = prefs.accessibilityPreferences.highContrastEnabled,
        textScaleDefault = prefs.accessibilityPreferences.textScaleFactor,
        reducedMotionDefault = prefs.accessibilityPreferences.reducedMotionEnabled,
        workspaceId = prefs.activeWorkspaceId,
      )
      if (restoredTimers.isNotEmpty()) {
        val currentSessionTimers = timerController.timers.value.filter { it.sessionId == restoredSession.sessionId }
        if (currentSessionTimers.isEmpty()) {
          timerController.restoreTimers(timerController.timers.value + restoredTimers)
        }
      }
      timerController.updatePreferences(
        recipeTitle = target.title,
        sound = prefs.timerSoundEnabled,
        vibration = prefs.timerVibrationEnabled,
      )

      val wasRestored = restoredSession.currentStepIndex > 0 ||
        restoredSession.completedStepNumbers.isNotEmpty() ||
        restoredSession.checkedIngredientIds.isNotEmpty()

      _uiState.update { cur ->
        rebuildDerivedState(
          cur.copy(
            session = restoredSession,
            currentStepIndex = restoredSession.currentStepIndex.coerceIn(0, (target.steps.size - 1).coerceAtLeast(0)),
            instructionDetailLevel = restoredSession.instructionDetailLevel,
            isHighContrastCooking = restoredSession.highContrastCooking,
            cookingTextScale = restoredSession.cookingTextScale,
            isReducedMotion = restoredSession.reducedMotion,
            keepScreenAwake = restoredSession.keepScreenAwake,
            statusBannerMessage = if (wasRestored) {
              "Restored cooking session at Step ${restoredSession.currentStepIndex + 1}."
            } else null,
          ),
        )
      }
    }
  }

  private fun observePreferencesAndInventory() {
    viewModelScope.launch {
      userPreferencesRepository?.preferences?.collect { prefs ->
        timerController.updatePreferences(
          recipeTitle = recipe?.title ?: "Zestory Recipe",
          sound = prefs.timerSoundEnabled,
          vibration = prefs.timerVibrationEnabled,
        )
        _uiState.update { state ->
          rebuildDerivedState(
            state.copy(
              userPreferences = prefs,
              temperatureUnit = prefs.localizationPreferences.temperatureUnit,
              languageCode = prefs.languagePreferences.languageCode,
              timerVibrationEnabled = prefs.timerVibrationEnabled,
              timerSoundEnabled = prefs.timerSoundEnabled,
            ),
          )
        }
      }
    }

    val invRepo = inventoryRepository
    val target = recipe
    if (invRepo != null && target != null) {
      viewModelScope.launch {
        invRepo.items.collect { items ->
          val servings = _uiState.value.session?.servings ?: target.defaultServings
          val checks = InventoryRecipeBridge.compareRecipeAgainstInventory(target, items, servings)
          _uiState.update { it.copy(inventoryChecks = checks) }
        }
      }
    }

    cookingSessionRepository?.let { repo ->
      viewModelScope.launch {
        repo.recentSessions.collect { sessions ->
          _uiState.update { it.copy(recentSessions = sessions.take(8)) }
        }
      }
    }
  }

  private fun observeTimers() {
    viewModelScope.launch {
      timerController.timers.collect { allTimers ->
        val sid = _uiState.value.session?.sessionId ?: fallbackSessionId
        val sessionTimers = allTimers.filter { it.sessionId == sid || it.sessionId == fallbackSessionId }
        _uiState.update { state ->
          rebuildTimerIntelligenceOnly(state.copy(timers = sessionTimers))
        }
      }
    }
    viewModelScope.launch {
      timerController.timerHistory.collect { hist ->
        _uiState.update { it.copy(timerHistory = hist) }
      }
    }
    viewModelScope.launch {
      timerController.justCompletedTimer.collect { done ->
        _uiState.update {
          it.copy(
            justCompletedTimerLabel = done?.label,
            justCompletedTimerStepNumber = done?.stepNumber,
          )
        }
      }
    }
  }

  fun setWorkspaceMode(mode: CookingWorkspaceMode) {
    _uiState.update { it.copy(workspaceMode = mode) }
  }

  fun setStepIndex(index: Int) {
    val target = recipe ?: return
    val safeIdx = index.coerceIn(0, (target.steps.size - 1).coerceAtLeast(0))
    updateSessionState {
      it.copy(
        currentStepIndex = safeIdx,
        status = if (it.status == CookingSessionStatus.PREPARING) CookingSessionStatus.ACTIVE else it.status,
      )
    }
    _uiState.update { state ->
      rebuildDerivedState(state.copy(currentStepIndex = safeIdx, contextHelpAdvice = null))
    }
  }

  fun toggleStepComplete(stepNumber: Int) {
    updateSessionState { s ->
      val next = if (stepNumber in s.completedStepNumbers) {
        s.completedStepNumbers - stepNumber
      } else {
        s.completedStepNumbers + stepNumber
      }
      s.copy(completedStepNumbers = next)
    }
  }

  fun saveStepPersonalNote(stepNumber: Int, note: String) {
    updateSessionState { s ->
      val updatedNotes = s.stepNotes.toMutableMap()
      if (note.isBlank()) updatedNotes.remove(stepNumber) else updatedNotes[stepNumber] = note.trim()
      s.copy(stepNotes = updatedNotes)
    }
  }

  fun setServings(newServings: Int) {
    val safe = newServings.coerceIn(1, 24)
    updateSessionState { it.copy(servings = safe) }
    val invRepo = inventoryRepository
    val target = recipe
    if (invRepo != null && target != null) {
      viewModelScope.launch {
        val items = invRepo.items.first()
        val checks = InventoryRecipeBridge.compareRecipeAgainstInventory(target, items, safe)
        _uiState.update { it.copy(inventoryChecks = checks) }
      }
    }
  }

  fun toggleIngredientChecked(ingredientId: String) {
    updateSessionState { s ->
      val next = if (ingredientId in s.checkedIngredientIds) {
        s.checkedIngredientIds - ingredientId
      } else {
        s.checkedIngredientIds + ingredientId
      }
      s.copy(checkedIngredientIds = next)
    }
  }

  fun toggleEquipmentChecked(equipmentName: String) {
    updateSessionState { s ->
      val next = if (equipmentName in s.checkedEquipment) {
        s.checkedEquipment - equipmentName
      } else {
        s.checkedEquipment + equipmentName
      }
      s.copy(checkedEquipment = next)
    }
  }

  fun togglePrepTaskChecked(prepItem: String) {
    updateSessionState { s ->
      val next = if (prepItem in s.checkedPrepTasks) {
        s.checkedPrepTasks - prepItem
      } else {
        s.checkedPrepTasks + prepItem
      }
      s.copy(checkedPrepTasks = next)
    }
  }

  fun setInstructionDetailLevel(level: InstructionDetailLevel) {
    // Immediate UI update preserving currentStepIndex, checklist progress, and running timers
    updateSessionState { it.copy(instructionDetailLevel = level) }
    _uiState.update { state -> rebuildDerivedState(state.copy(instructionDetailLevel = level)) }
    viewModelScope.launch {
      userPreferencesRepository?.updateAdaptiveCookingPreferences { it.copy(instructionDetailLevel = level) }
    }
  }

  fun toggleHighContrastCooking() {
    val next = !_uiState.value.isHighContrastCooking
    updateSessionState { it.copy(highContrastCooking = next) }
    _uiState.update { it.copy(isHighContrastCooking = next) }
  }

  fun setCookingTextScale(scale: Float) {
    val safe = scale.coerceIn(0.9f, 1.5f)
    updateSessionState { it.copy(cookingTextScale = safe) }
    _uiState.update { it.copy(cookingTextScale = safe) }
  }

  fun toggleReducedMotion() {
    val next = !_uiState.value.isReducedMotion
    updateSessionState { it.copy(reducedMotion = next) }
    _uiState.update { it.copy(isReducedMotion = next) }
  }

  fun toggleKeepScreenAwake() {
    val next = !_uiState.value.keepScreenAwake
    updateSessionState { it.copy(keepScreenAwake = next) }
    _uiState.update { it.copy(keepScreenAwake = next) }
  }

  fun pauseCookingSession() {
    val cur = _uiState.value.session ?: return
    val nextStatus = if (cur.status == CookingSessionStatus.PAUSED) {
      CookingSessionStatus.ACTIVE
    } else {
      CookingSessionStatus.PAUSED
    }
    updateSessionState { it.copy(status = nextStatus) }
    viewModelScope.launch {
      if (nextStatus == CookingSessionStatus.PAUSED) {
        cookingSessionRepository?.pauseSession(cur)
      } else {
        cookingSessionRepository?.resumeSession(cur)
      }
    }
  }

  fun cancelCookingSession(onExit: () -> Unit) {
    val cur = _uiState.value.session
    val sid = cur?.sessionId ?: fallbackSessionId
    timerController.clearSessionTimers(sid)
    if (cur == null || cookingSessionRepository == null) {
      onExit()
      return
    }
    viewModelScope.launch {
      cookingSessionRepository.cancelOrAbandonSession(cur, asCancelled = true)
      onExit()
    }
  }

  // --- Timers (epoch-backed, duplicate-safe, explicit user actions) ---

  fun startSuggestedTimer(label: String, seconds: Int, stepNumber: Int? = _uiState.value.currentStepIndex + 1) {
    val sid = _uiState.value.session?.sessionId ?: fallbackSessionId
    val stepTitle = recipe?.steps?.firstOrNull { it.stepNumber == stepNumber }?.title
    timerController.startTimer(
      sessionId = sid,
      label = label,
      durationSeconds = seconds,
      stepNumber = stepNumber,
      stepTitle = stepTitle,
      preventDuplicateForStep = true,
    )
  }

  fun startCustomTimer(label: String, minutes: Int, seconds: Int = 0) {
    val sid = _uiState.value.session?.sessionId ?: fallbackSessionId
    val total = (minutes * 60 + seconds).coerceIn(10, 24 * 3600)
    timerController.startTimer(
      sessionId = sid,
      label = label.ifBlank { "Custom Timer" },
      durationSeconds = total,
      stepNumber = null,
      stepTitle = null,
      preventDuplicateForStep = false,
    )
  }

  fun toggleTimerRunning(id: String) {
    timerController.toggleTimerRunning(id)
  }

  fun adjustTimer(id: String, deltaSeconds: Int) {
    timerController.adjustTimer(id, deltaSeconds)
  }

  fun cancelTimer(id: String) {
    timerController.cancelTimer(id)
  }

  fun acknowledgeCompletedTimer() {
    timerController.acknowledgeCompletedTimer()
  }

  // --- Contextual Help & Substitutions ---

  fun requestContextHelp(topic: ContextHelpTopic) {
    val target = recipe ?: return
    val curStep = _uiState.value.structuredSteps.getOrNull(_uiState.value.currentStepIndex) ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingContextHelp = true) }
      val advice = ContextHelpEngine.generateContextualHelp(
        topic = topic,
        recipe = target,
        step = curStep,
        preferences = _uiState.value.userPreferences,
        aiGateway = aiGateway,
      )
      _uiState.update { it.copy(isLoadingContextHelp = false, contextHelpAdvice = advice) }
    }
  }

  fun dismissContextHelp() {
    _uiState.update { it.copy(contextHelpAdvice = null) }
  }

  fun requestIngredientSubstitution(ingredientName: String, qty: Double?, unit: String) {
    val target = recipe ?: return
    val prefs = _uiState.value.userPreferences
    viewModelScope.launch {
      val invNames = inventoryRepository?.items?.first()?.filter { !it.isArchived }?.map { it.displayName }.orEmpty()
      val req = SubstitutionRequest(
        originalIngredient = ingredientName,
        requiredQuantity = qty,
        unit = unit,
        recipeTitle = target.title,
        cookingMethod = _uiState.value.structuredSteps.getOrNull(_uiState.value.currentStepIndex)?.cookingTechnique ?: "Stovetop",
        userInventory = invNames,
        allergies = prefs.allergies,
        strictDietaryTags = prefs.strictDietaryTags,
      )
      val res = aiGateway.suggestSubstitutions(req)
      val deterministic = AdaptiveRecommendationEngine.safeIngredientSubstitutes(
        ingredientName = ingredientName,
        allergies = prefs.allergies,
        strictDietaryTags = prefs.strictDietaryTags,
      )
      _uiState.update {
        it.copy(
          substitutionIngredientTarget = ingredientName,
          substitutionSuggestions = if (res is AiResult.Success) res.data else emptyList(),
          substitutionFallbackNames = deterministic,
        )
      }
    }
  }

  fun dismissSubstitutionDialog() {
    _uiState.update {
      it.copy(
        substitutionIngredientTarget = null,
        substitutionSuggestions = emptyList(),
        substitutionFallbackNames = emptyList(),
      )
    }
  }

  // --- Cooking Assistant ---

  fun askCookingAssistant(question: String) {
    val target = recipe ?: return
    val cleanQ = question.trim()
    if (cleanQ.isBlank()) return

    viewModelScope.launch {
      val prefs = userPreferencesRepository?.preferences?.first() ?: _uiState.value.userPreferences
      _uiState.update { it.copy(isAssistantLoading = true, assistantStatusMessage = null) }
      val request = CookingAssistantRequest(
        question = cleanQ,
        recipe = target,
        currentStepNumber = _uiState.value.currentStepIndex + 1,
        servings = _uiState.value.session?.servings ?: target.defaultServings,
        activeTimerLabels = _uiState.value.timers.map { t ->
          val stepPart = t.stepNumber?.let { "Step $it: " }.orEmpty()
          "$stepPart${t.label} (${CookingTimerController.formatClock(t.remainingSeconds)})"
        },
        availableEquipment = target.equipment.ifEmpty { prefs.cookingPreferences.availableEquipment.toList() },
        dietaryRestrictions = prefs.strictDietaryTags,
        allergies = prefs.allergies,
        personalizationContextSummary = "Detail=${_uiState.value.instructionDetailLevel.label}; Skill=${prefs.cookingPreferences.skillLevel.label}; Region=${prefs.regionalPreferences.countryCode}",
      )
      when (val res = aiGateway.askCookingAssistant(request)) {
        is AiResult.Success -> _uiState.update {
          it.copy(
            isAssistantLoading = false,
            assistantResponse = res.data,
            assistantStatusMessage = "${res.provenance.label} • Advisory Guidance Only",
          )
        }
        is AiResult.Failure -> {
          // Offline contextual fallback response using Step Engine without mislabeling as live AI
          val step = _uiState.value.structuredSteps.getOrNull(_uiState.value.currentStepIndex)
          val offlineAnswer = if (step != null) {
            "Offline Step ${step.stepNumber} Context: ${step.adaptedInstruction}" +
              (step.temperatureGuidance?.let { "\n\n${it.displayText} (${it.sourceAttribution})" }.orEmpty())
          } else {
            res.failure.message
          }
          _uiState.update {
            it.copy(
              isAssistantLoading = false,
              assistantResponse = CookingAssistantResponse(
                answer = offlineAnswer,
                safetyGuidanceNote = res.failure.message,
                referencedStepNumber = _uiState.value.currentStepIndex + 1,
              ),
              assistantStatusMessage = res.failure.message,
            )
          }
        }
      }
    }
  }

  // --- Voice Commands (explicit user opt-in only) ---

  fun setVoiceListeningActive(active: Boolean, statusMessage: String? = null) {
    _uiState.update {
      it.copy(
        isVoiceActive = active,
        voiceStatusMessage = statusMessage,
      )
    }
  }

  fun handleVoiceTranscript(
    transcript: String,
    onMoveToStep: (Int) -> Unit = {},
  ): VoiceCommandParseResult {
    val parsed = VoiceCommandParserEngine.parse(transcript, _uiState.value.timers)
    val totalSteps = recipe?.steps?.size ?: 1
    val curIdx = _uiState.value.currentStepIndex

    when (parsed.intent) {
      VoiceCommandIntent.NEXT_STEP -> {
        val next = (curIdx + 1).coerceAtMost((totalSteps - 1).coerceAtLeast(0))
        setStepIndex(next)
        onMoveToStep(next)
      }
      VoiceCommandIntent.PREVIOUS_STEP -> {
        val prev = (curIdx - 1).coerceAtLeast(0)
        setStepIndex(prev)
        onMoveToStep(prev)
      }
      VoiceCommandIntent.REPEAT_INSTRUCTION -> {
        requestContextHelp(ContextHelpTopic.REPEAT_INSTRUCTION)
      }
      VoiceCommandIntent.START_TIMER -> {
        val step = _uiState.value.structuredSteps.getOrNull(curIdx)
        val secs = parsed.extractedMinutes?.times(60) ?: step?.suggestedTimerSeconds ?: 300
        startSuggestedTimer(
          label = step?.title ?: "Voice Timer",
          seconds = secs,
          stepNumber = curIdx + 1,
        )
      }
      VoiceCommandIntent.PAUSE_TIMER -> {
        _uiState.value.timers.firstOrNull { it.isRunning }?.let { timerController.pauseTimer(it.id) }
      }
      VoiceCommandIntent.RESUME_TIMER -> {
        _uiState.value.timers.firstOrNull { !it.isRunning && !it.isCompleted }?.let { timerController.resumeTimer(it.id) }
      }
      VoiceCommandIntent.QUERY_REMAINING_TIME -> Unit
      VoiceCommandIntent.ASK_QUESTION -> {
        parsed.extractedQuestion?.let { askCookingAssistant(it) }
      }
      VoiceCommandIntent.STOP_VOICE -> {
        _uiState.update { it.copy(isVoiceActive = false) }
      }
    }

    _uiState.update {
      it.copy(
        lastVoiceParseResult = parsed,
        voiceStatusMessage = parsed.feedbackSpokenText,
      )
    }
    return parsed
  }

  // --- Post-Cooking Completion, Inventory Confirmation & Feedback ---

  fun onFinishCookingRequested(onExitImmediately: () -> Unit) {
    val target = recipe
    if (target == null) {
      onExitImmediately()
      return
    }
    val repo = inventoryRepository
    val servings = _uiState.value.session?.servings ?: target.defaultServings
    viewModelScope.launch {
      val proposed = if (repo != null) {
        val items = repo.items.first()
        InventoryRecipeBridge.proposePostCookDeductions(target, items, servings)
      } else emptyList()
      _uiState.update {
        it.copy(
          proposedDeductions = proposed,
          showPostCookCompletionSheet = true,
        )
      }
    }
  }

  fun toggleProposedDeduction(deductionId: String) {
    _uiState.update { state ->
      state.copy(
        proposedDeductions = state.proposedDeductions.map {
          if (it.id == deductionId) it.copy(isSelected = !it.isSelected) else it
        },
      )
    }
  }

  fun updateProposedDeductionQuantity(deductionId: String, qtyText: String) {
    val parsed = qtyText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    _uiState.update { state ->
      state.copy(
        proposedDeductions = state.proposedDeductions.map {
          if (it.id == deductionId) it.copy(suggestedDeductQuantity = parsed, isSelected = parsed != null && parsed > 0.0) else it
        },
      )
    }
  }

  fun completeCookingWithFeedback(
    rating: Int,
    difficultyFeedback: CookingDifficultyFeedback,
    actualTotalMinutes: Int?,
    actualServings: Int,
    cookingNotes: String,
    modifications: String,
    substitutions: String,
    photoUri: String?,
    savePersonalRecipeCopy: Boolean,
    recordLeftover: Boolean,
    leftoverQuantity: Double?,
    leftoverStorageId: String,
    leftoverNotes: String,
    markMatchingMealPlanCompleted: Boolean,
    shareToHouseholdActivity: Boolean,
    onCompleted: () -> Unit,
  ) {
    val target = recipe ?: return onCompleted()
    val session = _uiState.value.session ?: return onCompleted()
    val deductions = _uiState.value.proposedDeductions
    val prefs = _uiState.value.userPreferences

    viewModelScope.launch {
      val repo = cookingSessionRepository
      if (repo != null) {
        val outcome = repo.completeCookingSession(
          recipe = target,
          session = session,
          rating = rating,
          difficultyFeedback = difficultyFeedback,
          actualTotalMinutes = actualTotalMinutes,
          actualServings = actualServings,
          cookingNotes = cookingNotes,
          modifications = modifications,
          substitutions = substitutions,
          photoUri = photoUri,
          savePersonalRecipeCopy = savePersonalRecipeCopy,
          confirmedInventoryDeductions = deductions,
          recordLeftover = recordLeftover,
          leftoverQuantity = leftoverQuantity,
          leftoverStorageId = leftoverStorageId,
          leftoverNotes = leftoverNotes,
          markMatchingMealPlanCompleted = markMatchingMealPlanCompleted,
          shareToHouseholdActivity = shareToHouseholdActivity,
          actorUserId = prefs.localUserId,
          actorName = prefs.preferredName,
          privacySettings = prefs.privacyAndLearningSettings,
        )
        timerController.clearSessionTimers(session.sessionId)
        _uiState.update {
          it.copy(
            session = outcome.completedSession,
            showPostCookCompletionSheet = false,
            showPostCookDeductionSheet = false,
            completionOutcome = outcome,
            statusBannerMessage = outcome.statusMessage,
          )
        }
      } else {
        inventoryRepository?.applyPostCookDeductions(target.id, target.title, deductions)
        logRecipeCookedFallback(prefs.privacyAndLearningSettings)
        timerController.clearSessionTimers(session.sessionId)
        _uiState.update { it.copy(showPostCookCompletionSheet = false, showPostCookDeductionSheet = false) }
      }
      onCompleted()
    }
  }

  fun confirmDeductionsAndExit(onExit: () -> Unit) {
    completeCookingWithFeedback(
      rating = 5,
      difficultyFeedback = CookingDifficultyFeedback.JUST_RIGHT,
      actualTotalMinutes = recipe?.totalMinutes,
      actualServings = _uiState.value.session?.servings ?: recipe?.defaultServings ?: 2,
      cookingNotes = "",
      modifications = "",
      substitutions = "",
      photoUri = null,
      savePersonalRecipeCopy = false,
      recordLeftover = false,
      leftoverQuantity = null,
      leftoverStorageId = "loc_fridge",
      leftoverNotes = "",
      markMatchingMealPlanCompleted = true,
      shareToHouseholdActivity = false,
      onCompleted = onExit,
    )
  }

  fun dismissDeductionSheetAndExit(onExit: () -> Unit) {
    _uiState.update { it.copy(showPostCookCompletionSheet = false, showPostCookDeductionSheet = false) }
    onExit()
  }

  fun dismissStatusBanner() {
    _uiState.update { it.copy(statusBannerMessage = null) }
  }

  private fun updateSessionState(transform: (CookingSessionState) -> CookingSessionState) {
    val cur = _uiState.value.session ?: return
    val next = transform(cur).copy(lastActiveAtMillis = System.currentTimeMillis())
    _uiState.update { state -> rebuildDerivedState(state.copy(session = next)) }
    viewModelScope.launch {
      cookingSessionRepository?.saveSessionSnapshot(next)
    }
  }

  private fun rebuildTimerIntelligenceOnly(state: CookingUiState): CookingUiState {
    val target = state.recipe ?: return state
    val session = state.session ?: return state
    val intel = CookingSessionIntelligenceEngine.analyzeSession(
      recipe = target,
      session = session,
      timers = state.timers,
      prepChecklistItems = state.prepChecklist,
    )
    return state.copy(sessionIntelligence = intel)
  }

  private fun rebuildDerivedState(state: CookingUiState): CookingUiState {
    val target = state.recipe ?: return state
    val session = state.session ?: return state
    val structured = CookingStepEngine.buildStructuredSteps(
      recipe = target,
      servings = session.servings,
      preferences = state.userPreferences,
      detailLevel = state.instructionDetailLevel,
      stepNotes = session.stepNotes,
      completedSteps = session.completedStepNumbers,
    )
    val scaling = AdaptiveScalingEngine.scaleRecipe(target, session.servings)
    val intel = CookingSessionIntelligenceEngine.analyzeSession(
      recipe = target,
      session = session,
      timers = state.timers,
      prepChecklistItems = state.prepChecklist,
    )
    return state.copy(
      structuredSteps = structured,
      scalingReport = scaling,
      sessionIntelligence = intel,
    )
  }

  private fun buildPrepChecklist(recipe: Recipe): List<String> = buildList {
    add("Review allergy & cross-contamination notes")
    val preps = recipe.ingredients.mapNotNull {
      val p = it.preparationState.ifBlank { it.preparationNote }
      if (p.isNotBlank()) "${it.name}: $p" else null
    }
    addAll(preps.take(4))
    if (recipe.equipment.isNotEmpty()) {
      add("Set out ${recipe.equipment.joinToString(", ")}")
    }
  }

  private fun logRecipeCookedFallback(privacy: PrivacyAndLearningSettings) {
    val target = recipe ?: return
    val pRepo = personalizationRepository ?: return
    viewModelScope.launch {
      pRepo.recordBehavioralSignal(
        signalType = BehavioralSignalType.RECIPE_COOKED,
        targetKey = target.id,
        targetLabel = target.title,
        cuisine = target.cuisine,
        mealType = target.mealType,
        durationMinutes = target.totalMinutes,
        privacySettings = privacy,
      )
    }
  }

  class Factory(
    private val recipeId: String,
    private val recipeRepository: RecipeRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiGateway: AiGateway,
    private val inventoryRepository: InventoryRepository? = null,
    private val personalizationRepository: PersonalizationRepository? = null,
    private val cookingSessionRepository: CookingSessionRepository? = null,
    private val timerController: CookingTimerController = CookingTimerController(),
    private val foodSafetyRepository: FoodSafetyRepository? = null,
    private val planningRepository: PlanningRepository? = null,
    private val householdRepository: HouseholdRepository? = null,
    private val culinaryStudioRepository: CulinaryStudioRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      CookingViewModel(
        recipeId = recipeId,
        recipeRepository = recipeRepository,
        userPreferencesRepository = userPreferencesRepository,
        aiGateway = aiGateway,
        inventoryRepository = inventoryRepository,
        personalizationRepository = personalizationRepository,
        cookingSessionRepository = cookingSessionRepository,
        timerController = timerController,
        foodSafetyRepository = foodSafetyRepository,
        planningRepository = planningRepository,
        householdRepository = householdRepository,
        culinaryStudioRepository = culinaryStudioRepository,
      ) as T
  }
}
