package com.example.feature.studio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.IngredientNutritionReferenceEngine
import com.example.core.ai.engine.IngredientUnderstandingEngine
import com.example.core.ai.engine.VisualAssetManager
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.BudgetTier
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeEditResult
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.RecipeQualityValidator
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.ai.validation.RecipeVersionEntry
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.data.CulinaryStudioRepository
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ScannerSessionRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.model.AllergyOption
import com.example.core.model.BehavioralSignalType
import com.example.core.model.DietaryTag
import com.example.core.model.GenerationAttemptStatus
import com.example.core.model.IngredientCategory
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealSlotType
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeGenerationHistoryItem
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeProvenanceType
import com.example.core.model.RecipeStep
import com.example.core.model.RecipeValidationBreakdown
import com.example.core.model.RecipeVersionDiff
import com.example.core.model.RecipeVisualAsset
import com.example.core.model.ServingScalingReport
import com.example.core.model.StructuredIngredientUnderstanding
import com.example.core.model.StudioDraftSnapshot
import com.example.core.model.ThreeDPreviewCapability
import com.example.core.model.UserPreferences
import com.example.core.network.IngredientIdentityResolver
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StudioUiState(
  val aiOperatingMode: AiOperatingMode = AiOperatingMode.UNCONFIGURED,
  val userPreferences: UserPreferences = UserPreferences(),
  val selectedMode: RecipeGenerationMode = RecipeGenerationMode.USE_WHAT_I_HAVE,
  val inventoryIngredientNames: List<String> = emptyList(),
  val leftoverIngredientNames: List<String> = emptyList(),
  val scannerIngredientNames: List<String> = emptyList(),
  val selectedIngredients: Set<String> = emptySet(),
  val manualIngredientInput: String = "",
  val structuredIngredients: List<StructuredIngredientUnderstanding> = emptyList(),
  val promptIdea: String = "",
  val selectedCuisine: String? = null,
  val selectedMealType: MealType? = null,
  val maxCookingMinutes: Int? = null,
  val selectedDifficulty: RecipeDifficulty? = null,
  val selectedEquipment: Set<String> = emptySet(),
  val excludedEquipment: Set<String> = emptySet(),
  val budgetTier: BudgetTier = BudgetTier.MODERATE,
  val budgetLimitText: String = "",
  val instructionDetailLevel: InstructionDetailLevel = InstructionDetailLevel.STANDARD,
  val servingCount: Int = 2,
  val dietaryPreferences: Set<DietaryTag> = emptySet(),
  val draftSavedTimestampMillis: Long? = null,
  val isGenerating: Boolean = false,
  val activeAttemptId: String? = null,
  val generatedResult: GeneratedRecipeResult? = null,
  val generatedProvenance: AiProvenance? = null,
  val validationBreakdown: RecipeValidationBreakdown? = null,
  val scalingReport: ServingScalingReport? = null,
  val nutritionAnalysis: NutritionAnalysisResult? = null,
  val visualVariants: List<RecipeVisualAsset> = emptyList(),
  val threeDCapability: ThreeDPreviewCapability? = null,
  val substitutionSuggestions: List<SubstitutionOption> = emptyList(),
  val generationHistory: List<RecipeGenerationHistoryItem> = emptyList(),
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val canRetryLastFailure: Boolean = false,
)

data class EditorUiState(
  val recipe: Recipe? = null,
  val isExistingSavedRecipe: Boolean = false,
  val isFromCatalogReadOnlyOrigin: Boolean = false,
  val validationBreakdown: RecipeValidationBreakdown? = null,
  val scalingReport: ServingScalingReport? = null,
  val nutritionAnalysis: NutritionAnalysisResult? = null,
  val visualVariants: List<RecipeVisualAsset> = emptyList(),
  val threeDCapability: ThreeDPreviewCapability? = null,
  val undoDepth: Int = 0,
  val redoDepth: Int = 0,
  val canUndo: Boolean = false,
  val canRedo: Boolean = false,
  val versionHistory: List<RecipeVersionEntry> = emptyList(),
  val versionDiff: RecipeVersionDiff? = null,
  val pendingSelectiveEdit: RecipeEditResult? = null,
  val isRunningSelectiveEdit: Boolean = false,
  val showOverwriteConfirmDialog: Boolean = false,
  val statusMessage: String? = null,
  val lastSavedRecipeId: String? = null,
)

class RecipeStudioViewModel(
  application: Application,
  private val aiGateway: AiGateway,
  private val recipeRepository: RecipeRepository,
  private val culinaryStudioRepository: CulinaryStudioRepository,
  private val inventoryRepository: InventoryRepository,
  private val foodSafetyRepository: FoodSafetyRepository,
  private val scannerSessionRepository: ScannerSessionRepository,
  private val shoppingRepository: ShoppingRepository,
  private val planningRepository: PlanningRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val personalizationRepository: PersonalizationRepository,
  private val foodVisualizationProvider: com.example.core.visualization.FoodVisualizationProvider? = null,
) : AndroidViewModel(application) {

  private val _studioState = MutableStateFlow(StudioUiState())
  val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

  private val _editorState = MutableStateFlow(EditorUiState())
  val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

  private val undoStack = mutableListOf<Recipe>()
  private val redoStack = mutableListOf<Recipe>()
  private var lastGenerationRequest: RecipeGenerationRequest? = null
  private var activeGenerationJob: Job? = null

  private val studioExceptionHandler = CoroutineExceptionHandler { _, _ -> }

  init {
    viewModelScope.launch(studioExceptionHandler) {
      combine(
        aiGateway.registry.operatingMode,
        userPreferencesRepository.preferences,
        inventoryRepository.items,
        foodSafetyRepository.leftovers,
        scannerSessionRepository.ingredients,
      ) { mode, prefs, inv, leftovers, scanner ->
        TupleFive(mode, prefs, inv, leftovers, scanner)
      }
        .flowOn(Dispatchers.Default)
        .collect { (mode, prefs, inv, leftovers, scanner) ->
          val invNames = inv.filter { !it.isArchived && it.activeBatches.isNotEmpty() }.map { it.displayName }.distinct()
          val leftoverNames = leftovers.filter { !it.isConfirmedConsumed && !it.isConfirmedDiscarded && it.remainingServings > 0.0 }
            .map { it.title }.distinct()
          val scannerNames = scanner.filter { it.isSelected }.map { it.displayName }.distinct()

          _studioState.update { cur ->
            val combinedSel = if (cur.selectedIngredients.isEmpty() && cur.manualIngredientInput.isBlank()) {
              (scannerNames + invNames.take(5)).toSet()
            } else cur.selectedIngredients
            val updated = cur.copy(
              aiOperatingMode = mode,
              userPreferences = prefs,
              inventoryIngredientNames = invNames,
              leftoverIngredientNames = leftoverNames,
              scannerIngredientNames = scannerNames,
              selectedIngredients = combinedSel,
              instructionDetailLevel = cur.instructionDetailLevel.takeIf { cur.draftSavedTimestampMillis != null }
                ?: prefs.adaptiveCookingPreferences.instructionDetailLevel,
              servingCount = if (cur.draftSavedTimestampMillis == null) prefs.cookingPreferences.preferredServingSize else cur.servingCount,
            )
            updated.copy(structuredIngredients = recomputeStructuredIngredients(updated))
          }
        }
    }

    viewModelScope.launch(studioExceptionHandler) {
      culinaryStudioRepository.generationHistory.collect { hist ->
        _studioState.update { it.copy(generationHistory = hist) }
      }
    }

    // Restore autosaved creation draft if present
    viewModelScope.launch(studioExceptionHandler) {
      withContext(Dispatchers.IO) {
        culinaryStudioRepository.loadStudioDraft()
      }?.let { (draft, workingRecipe) ->
        _studioState.update { cur ->
          val restoredMode = runCatching { RecipeGenerationMode.valueOf(draft.modeName) }
            .getOrDefault(RecipeGenerationMode.USE_WHAT_I_HAVE)
          val restoredMeal = draft.mealTypeName?.let { runCatching { MealType.valueOf(it) }.getOrNull() }
          val restoredDiff = draft.difficultyName?.let { runCatching { RecipeDifficulty.valueOf(it) }.getOrNull() }
          val restoredDetail = runCatching { InstructionDetailLevel.valueOf(draft.instructionDetailName) }
            .getOrDefault(cur.instructionDetailLevel)
          val restoredDiet = draft.dietaryTags.mapNotNull { runCatching { DietaryTag.valueOf(it) }.getOrNull() }.toSet()
          val next = cur.copy(
            selectedMode = restoredMode,
            selectedIngredients = draft.selectedIngredients.toSet(),
            manualIngredientInput = draft.manualIngredientInput,
            promptIdea = draft.promptIdea,
            selectedCuisine = draft.cuisine,
            selectedMealType = restoredMeal,
            maxCookingMinutes = draft.maxMinutes,
            selectedDifficulty = restoredDiff,
            selectedEquipment = draft.selectedEquipment.toSet(),
            dietaryPreferences = restoredDiet,
            servingCount = draft.servingCount.coerceIn(1, 24),
            budgetLimitText = draft.budgetLimitAmount,
            instructionDetailLevel = restoredDetail,
            draftSavedTimestampMillis = draft.updatedAtMillis,
            statusMessage = "Restored your offline creation draft.",
          )
          val withStruct = next.copy(structuredIngredients = recomputeStructuredIngredients(next))
          if (workingRecipe != null) {
            withStruct.copy(
              validationBreakdown = RecipeQualityValidator.validate(workingRecipe, cur.userPreferences.allergies, cur.userPreferences.strictDietaryTags),
              scalingReport = AdaptiveScalingEngine.scaleRecipe(workingRecipe, withStruct.servingCount),
              nutritionAnalysis = IngredientNutritionReferenceEngine.estimateFromIngredients(workingRecipe, withStruct.servingCount),
            )
          } else withStruct
        }
      }
    }
  }

  private fun recomputeStructuredIngredients(state: StudioUiState): List<StructuredIngredientUnderstanding> {
    val ownedKeys = state.inventoryIngredientNames.map { IngredientIntelligenceEngine.canonicalKey(it) }.toSet()
    val leftoverKeys = state.leftoverIngredientNames.map { IngredientIntelligenceEngine.canonicalKey(it) }.toSet()
    val selectedKeys = state.selectedIngredients.map { IngredientIntelligenceEngine.canonicalKey(it) }.toSet()

    val manualLines = state.manualIngredientInput.split("\n", ",").map { it.trim() }.filter { it.isNotBlank() }
    val allInputs = (state.selectedIngredients.toList() + manualLines).distinct()
    return allInputs.map { raw ->
      IngredientUnderstandingEngine.parseAndUnderstand(
        rawInput = raw,
        ownedInventoryKeys = ownedKeys,
        selectedStudioKeys = selectedKeys,
        leftoverKeys = leftoverKeys,
      )
    }
  }

  private fun persistStudioDraft(workingRecipe: Recipe? = _studioState.value.generatedResult?.recipe) {
    val s = _studioState.value
    viewModelScope.launch {
      val now = System.currentTimeMillis()
      culinaryStudioRepository.saveStudioDraft(
        draft = StudioDraftSnapshot(
          draftId = "studio_active_draft",
          sourceRecipeId = workingRecipe?.id,
          modeName = s.selectedMode.name,
          selectedIngredients = s.selectedIngredients.toList(),
          manualIngredientInput = s.manualIngredientInput,
          promptIdea = s.promptIdea,
          cuisine = s.selectedCuisine,
          mealTypeName = s.selectedMealType?.name,
          maxMinutes = s.maxCookingMinutes,
          difficultyName = s.selectedDifficulty?.name,
          selectedEquipment = s.selectedEquipment.toList(),
          dietaryTags = s.dietaryPreferences.map { it.name },
          servingCount = s.servingCount,
          budgetLimitAmount = s.budgetLimitText,
          instructionDetailName = s.instructionDetailLevel.name,
          updatedAtMillis = now,
        ),
        workingRecipe = workingRecipe,
      )
      _studioState.update { it.copy(draftSavedTimestampMillis = now) }
    }
  }

  fun setMode(mode: RecipeGenerationMode) {
    _studioState.update { it.copy(selectedMode = mode, errorMessage = null) }
    persistStudioDraft()
  }

  fun toggleIngredient(name: String) {
    _studioState.update { cur ->
      val nextSet = if (name in cur.selectedIngredients) cur.selectedIngredients - name else cur.selectedIngredients + name
      val updated = cur.copy(selectedIngredients = nextSet)
      updated.copy(structuredIngredients = recomputeStructuredIngredients(updated))
    }
    persistStudioDraft()
  }

  fun selectAllInventoryAndLeftovers() {
    _studioState.update { cur ->
      val nextSet = cur.selectedIngredients + cur.inventoryIngredientNames + cur.leftoverIngredientNames
      val updated = cur.copy(selectedIngredients = nextSet)
      updated.copy(structuredIngredients = recomputeStructuredIngredients(updated))
    }
    persistStudioDraft()
  }

  fun setManualIngredientInput(input: String) {
    _studioState.update { cur ->
      val updated = cur.copy(manualIngredientInput = input)
      updated.copy(structuredIngredients = recomputeStructuredIngredients(updated))
    }
    persistStudioDraft()
  }

  fun setPromptIdea(prompt: String) {
    _studioState.update { it.copy(promptIdea = prompt) }
    persistStudioDraft()
  }

  fun setCuisine(cuisine: String?) {
    _studioState.update { it.copy(selectedCuisine = cuisine) }
    persistStudioDraft()
  }

  fun setMealType(mealType: MealType?) {
    _studioState.update { it.copy(selectedMealType = mealType) }
    persistStudioDraft()
  }

  fun setMaxCookingMinutes(minutes: Int?) {
    _studioState.update { it.copy(maxCookingMinutes = minutes) }
    persistStudioDraft()
  }

  fun setDifficulty(difficulty: RecipeDifficulty?) {
    _studioState.update { it.copy(selectedDifficulty = difficulty) }
    persistStudioDraft()
  }

  fun toggleEquipment(equipment: String) {
    _studioState.update { cur ->
      val next = if (equipment in cur.selectedEquipment) cur.selectedEquipment - equipment else cur.selectedEquipment + equipment
      cur.copy(selectedEquipment = next)
    }
    persistStudioDraft()
  }

  fun setBudgetTier(tier: BudgetTier) {
    _studioState.update { it.copy(budgetTier = tier) }
    persistStudioDraft()
  }

  fun setBudgetLimitText(text: String) {
    _studioState.update { it.copy(budgetLimitText = text) }
    persistStudioDraft()
  }

  fun setInstructionDetailLevel(level: InstructionDetailLevel) {
    _studioState.update { it.copy(instructionDetailLevel = level) }
    persistStudioDraft()
  }

  fun setServingCount(servings: Int) {
    val safe = servings.coerceIn(1, 24)
    _studioState.update { cur ->
      val rec = cur.generatedResult?.recipe
      cur.copy(
        servingCount = safe,
        scalingReport = rec?.let { AdaptiveScalingEngine.scaleRecipe(it, safe) },
        nutritionAnalysis = rec?.let { IngredientNutritionReferenceEngine.estimateFromIngredients(it, safe) },
      )
    }
    persistStudioDraft()
  }

  fun toggleDietaryPreference(tag: DietaryTag) {
    _studioState.update { cur ->
      val next = if (tag in cur.dietaryPreferences) cur.dietaryPreferences - tag else cur.dietaryPreferences + tag
      cur.copy(dietaryPreferences = next)
    }
    persistStudioDraft()
  }

  fun generateRecipe(regenerationGoal: RecipeRegenerationGoal? = null) {
    val s = _studioState.value
    val prefs = s.userPreferences
    val allIngredientNames = s.structuredIngredients.map { it.displayName }.ifEmpty { s.selectedIngredients.toList() }
    val request = RecipeGenerationRequest(
      mode = s.selectedMode,
      availableIngredients = allIngredientNames,
      inventoryItems = s.inventoryIngredientNames,
      leftoverItems = s.leftoverIngredientNames,
      cuisine = s.selectedCuisine,
      mealType = s.selectedMealType,
      maxCookingMinutes = s.maxCookingMinutes,
      difficulty = s.selectedDifficulty,
      servingCount = s.servingCount,
      dietaryPreferences = s.dietaryPreferences + prefs.flexibleDietaryTags,
      strictDietaryTags = prefs.strictDietaryTags,
      allergies = prefs.allergies,
      cookingEquipment = s.selectedEquipment.toList(),
      budget = s.budgetTier,
      optionalBudgetLimit = s.budgetLimitText.toDoubleOrNull(),
      languageCode = prefs.languagePreferences.languageCode,
      requestedDishName = s.promptIdea.ifBlank { null },
      instructionDetailLevel = s.instructionDetailLevel,
      regenerationGoal = regenerationGoal,
      baseRecipeId = s.generatedResult?.recipe?.id,
    )
    lastGenerationRequest = request
    val attemptId = "gen_${System.currentTimeMillis()}"
    activeGenerationJob?.cancel()
    activeGenerationJob = viewModelScope.launch {
      _studioState.update {
        it.copy(
          isGenerating = true,
          activeAttemptId = attemptId,
          errorMessage = null,
          statusMessage = "Generating structured recipe (${s.selectedMode.label})...",
          canRetryLastFailure = false,
        )
      }
      culinaryStudioRepository.recordGenerationAttempt(
        attemptId = attemptId,
        modeLabel = s.selectedMode.label,
        promptSummary = s.promptIdea.ifBlank { allIngredientNames.take(3).joinToString(", ").ifBlank { s.selectedMode.label } },
        status = GenerationAttemptStatus.PENDING,
      )

      when (val res = aiGateway.generateRecipe(request)) {
        is AiResult.Success -> {
          val baseRecipe = res.data.recipe.copy(
            provenanceType = RecipeProvenanceType.AI_GENERATED,
            sourceAttribution = "${res.provenance.label} • ${s.selectedMode.label}",
          )
          val recipe = foodVisualizationProvider?.assignVisualizationMetadataForAiRecipe(baseRecipe) ?: baseRecipe
          val enrichedResult = res.data.copy(recipe = recipe)
          recipeRepository.registerGeneratedOrEditedRecipe(recipe)
          val breakdown = RecipeQualityValidator.validate(
            recipe = recipe,
            allergies = prefs.allergies,
            strictDietaryTags = prefs.strictDietaryTags,
            excludedEquipment = s.excludedEquipment,
          )
          val scaling = AdaptiveScalingEngine.scaleRecipe(recipe, s.servingCount)
          val nutrition = IngredientNutritionReferenceEngine.estimateFromIngredients(recipe, s.servingCount)
          val visuals = culinaryStudioRepository.getCachedOrBuildVisualVariants(
            recipe = recipe,
            isAiVisualAvailable = res.provenance == AiProvenance.REAL_PROVIDER || res.provenance.isSimulatedDemo,
          )
          val capability = VisualAssetManager.resolveThreeDCapability(getApplication(), recipe)
          val subResp = if (recipe.ingredients.isNotEmpty()) {
            val targetIng = enrichedResult.missingIngredientNames.firstOrNull()?.let { miss ->
              recipe.ingredients.firstOrNull { it.name.equals(miss, ignoreCase = true) }
            } ?: recipe.ingredients.first()
            when (val sr = aiGateway.suggestSubstitutions(
              SubstitutionRequest(
                originalIngredient = targetIng.name,
                requiredQuantity = targetIng.baseQuantity,
                unit = targetIng.unit,
                recipeTitle = recipe.title,
                cookingMethod = s.selectedEquipment.firstOrNull() ?: "Stovetop",
                userInventory = s.inventoryIngredientNames,
                allergies = prefs.allergies,
                strictDietaryTags = prefs.strictDietaryTags,
              ),
            )) {
              is AiResult.Success -> sr.data
              else -> emptyList()
            }
          } else emptyList()

          culinaryStudioRepository.recordGenerationAttempt(
            attemptId = attemptId,
            modeLabel = s.selectedMode.label,
            promptSummary = recipe.title,
            status = GenerationAttemptStatus.SUCCEEDED,
            resultRecipe = recipe,
          )
          persistStudioDraft(recipe)
          personalizationRepository.recordBehavioralSignal(
            signalType = BehavioralSignalType.RECIPE_VIEWED,
            targetKey = recipe.id,
            targetLabel = recipe.title,
            cuisine = recipe.cuisine,
            mealType = recipe.mealType,
            durationMinutes = recipe.totalMinutes,
            privacySettings = prefs.privacyAndLearningSettings,
          )
          _studioState.update {
            it.copy(
              isGenerating = false,
              activeAttemptId = null,
              generatedResult = enrichedResult,
              generatedProvenance = res.provenance,
              validationBreakdown = breakdown,
              scalingReport = scaling,
              nutritionAnalysis = nutrition,
              visualVariants = visuals,
              threeDCapability = capability,
              substitutionSuggestions = subResp,
              statusMessage = "${res.provenance.label}: Created \"${recipe.title}\"",
              errorMessage = null,
            )
          }
        }
        is AiResult.Failure -> {
          val status = if (res.failure is AiFailure.Cancelled) GenerationAttemptStatus.CANCELLED else GenerationAttemptStatus.FAILED
          culinaryStudioRepository.recordGenerationAttempt(
            attemptId = attemptId,
            modeLabel = s.selectedMode.label,
            promptSummary = s.promptIdea.ifBlank { s.selectedMode.label },
            status = status,
            errorMessage = res.failure.message,
            partialRecoveryHint = "Your ingredients & prompt remain safely preserved offline. Tap Retry or switch to Demo Mode.",
          )
          _studioState.update {
            it.copy(
              isGenerating = false,
              activeAttemptId = null,
              errorMessage = res.failure.message,
              statusMessage = "Inputs preserved in offline draft.",
              canRetryLastFailure = res.failure.isRetryable || res.failure is AiFailure.NotConfigured,
            )
          }
        }
      }
    }
  }

  fun cancelGeneration() {
    lastGenerationRequest?.let { aiGateway.cancelRecipeGeneration(it) }
    activeGenerationJob?.cancel()
    val attemptId = _studioState.value.activeAttemptId
    if (attemptId != null) {
      viewModelScope.launch {
        culinaryStudioRepository.recordGenerationAttempt(
          attemptId = attemptId,
          modeLabel = _studioState.value.selectedMode.label,
          promptSummary = _studioState.value.promptIdea.ifBlank { _studioState.value.selectedMode.label },
          status = GenerationAttemptStatus.CANCELLED,
          errorMessage = "Cancelled by user.",
          partialRecoveryHint = "Draft & selections remain intact.",
        )
      }
    }
    _studioState.update {
      it.copy(isGenerating = false, activeAttemptId = null, statusMessage = "Generation cancelled; your draft is safe.")
    }
  }

  fun retryFailedGeneration() {
    generateRecipe()
  }

  fun regenerateStudioVisuals() {
    val recipe = _studioState.value.generatedResult?.recipe ?: return
    viewModelScope.launch {
      val visuals = culinaryStudioRepository.getCachedOrBuildVisualVariants(
        recipe = recipe,
        isAiVisualAvailable = _studioState.value.aiOperatingMode != AiOperatingMode.UNCONFIGURED,
        forceRegenerate = true,
      )
      _studioState.update { it.copy(visualVariants = visuals, statusMessage = "Visual variants refreshed.") }
    }
  }

  fun saveGeneratedRecipeToCollection() {
    val recipe = _studioState.value.generatedResult?.recipe ?: return
    viewModelScope.launch {
      val saved = culinaryStudioRepository.saveCreatedOrUpdatedRecipe(
        recipe = recipe.copy(defaultServings = _studioState.value.servingCount),
        saveToBookmarkedSavedList = true,
        changeSummary = "Saved AI Studio recipe (${_studioState.value.selectedMode.label})",
        modifiedFields = listOf("created_in_studio"),
      )
      _studioState.update {
        it.copy(
          generatedResult = it.generatedResult?.copy(recipe = saved),
          statusMessage = "Saved \"${saved.title}\" to Saved Recipes.",
        )
      }
    }
  }

  fun addMissingToShoppingList() {
    val res = _studioState.value.generatedResult ?: return
    val factor = _studioState.value.servingCount.toDouble() / res.recipe.defaultServings.coerceAtLeast(1)
    val missingIngs = res.recipe.ingredients.filter { it.name in res.missingIngredientNames }
      .ifEmpty { res.recipe.ingredients.filterNot { it.isOptional } }
      .map { ing -> ing.copy(baseQuantity = ing.baseQuantity?.let { it * factor }) }
    viewModelScope.launch {
      shoppingRepository.addRecipeIngredients(
        ingredients = missingIngs,
        recipeTitle = res.recipe.title,
      )
      _studioState.update { it.copy(statusMessage = "Added ${missingIngs.size} ingredient(s) to your shopping list.") }
    }
  }

  fun scheduleGeneratedRecipeToday() {
    val recipe = _studioState.value.generatedResult?.recipe ?: return
    viewModelScope.launch {
      val saved = culinaryStudioRepository.saveCreatedOrUpdatedRecipe(recipe, saveToBookmarkedSavedList = true)
      planningRepository.scheduleMeal(
        dateKey = LocalDateHelper.todayKey(),
        slotType = MealSlotType.DINNER,
        recipe = saved,
        servings = _studioState.value.servingCount,
      )
      _studioState.update { it.copy(statusMessage = "Scheduled \"${saved.title}\" for Today's Dinner.") }
    }
  }

  fun createBlankRecipeDraftAndOpenEditor(): String {
    val now = System.currentTimeMillis()
    val s = _studioState.value
    val ingList = s.structuredIngredients.mapIndexed { idx, st ->
      RecipeIngredient(
        id = "user_ing_$idx",
        name = st.displayName,
        normalizedKey = st.canonicalKey,
        baseQuantity = st.quantity ?: 1.0,
        unit = st.rawUnit.ifBlank { "whole" },
        category = st.category,
        preparationNote = st.preparationStates.joinToString(", "),
        isOptional = st.isOptional,
        preparationState = st.preparationStates.joinToString(", "),
        ingredientGroup = st.ingredientGroup,
      )
    }.ifEmpty {
      listOf(
        RecipeIngredient(
          id = "user_ing_0",
          name = "Olive Oil",
          normalizedKey = "olive oil",
          baseQuantity = 1.0,
          unit = "tbsp",
          category = IngredientCategory.PANTRY,
        ),
      )
    }
    val blank = Recipe(
      id = "user_recipe_$now",
      title = s.promptIdea.ifBlank { "My Custom Kitchen Recipe" },
      subtitle = "Created manually in Zestory Culinary Studio",
      cuisine = s.selectedCuisine ?: "Mediterranean",
      mealType = s.selectedMealType ?: MealType.DINNER,
      cookMinutes = 15,
      prepMinutes = 10,
      defaultServings = s.servingCount,
      difficulty = s.selectedDifficulty ?: RecipeDifficulty.EASY,
      dietaryTags = s.dietaryPreferences.toList(),
      imageRes = R.drawable.img_dish_harvest_bowl,
      ingredients = ingList,
      steps = listOf(
        RecipeStep(1, "Prep Ingredients", "Wash, measure, and prep your listed ingredients cleanly.", estimatedMinutes = 10),
        RecipeStep(2, "Cook & Plate", "Cook ingredients until fragrant and tender, taste for seasoning, and serve warm.", estimatedMinutes = 15),
      ),
      equipment = s.selectedEquipment.toList().ifEmpty { listOf("Skillet", "Cutting Board") },
      isAiGenerated = false,
      isDevelopmentSample = false,
      provenanceType = RecipeProvenanceType.USER_CREATED,
      sourceAttribution = "User Created in Zestory Studio",
      createdAtMillis = now,
      lastModifiedAtMillis = now,
    )
    recipeRepository.registerGeneratedOrEditedRecipe(blank)
    return blank.id
  }

  // ==================== RECIPE EDITING STUDIO ====================

  fun loadRecipeForEditing(recipeId: String) {
    val existing = recipeRepository.getRecipeById(recipeId) ?: return
    undoStack.clear()
    redoStack.clear()
    viewModelScope.launch {
      val savedIds = recipeRepository.savedRecipeIds.first()
      val versions = culinaryStudioRepository.getVersionsOnce(recipeId).ifEmpty {
        listOf(
          RecipeVersionEntry(
            versionNumber = 1,
            recipe = existing,
            changeSummary = "Initial loaded state",
            modifiedFields = listOf("initial"),
            timestampMs = existing.lastModifiedAtMillis,
          ),
        )
      }
      val visuals = culinaryStudioRepository.getCachedOrBuildVisualVariants(
        recipe = existing,
        isAiVisualAvailable = aiGateway.currentMode != AiOperatingMode.UNCONFIGURED,
      )
      val prefs = userPreferencesRepository.preferences.first()
      val breakdown = RecipeQualityValidator.validate(existing, prefs.allergies, prefs.strictDietaryTags)
      _editorState.value = EditorUiState(
        recipe = existing,
        isExistingSavedRecipe = recipeId in savedIds && !existing.isDevelopmentSample,
        isFromCatalogReadOnlyOrigin = existing.isDevelopmentSample,
        validationBreakdown = breakdown,
        scalingReport = AdaptiveScalingEngine.scaleRecipe(existing, existing.defaultServings),
        nutritionAnalysis = IngredientNutritionReferenceEngine.estimateFromIngredients(existing, existing.defaultServings),
        visualVariants = visuals,
        threeDCapability = VisualAssetManager.resolveThreeDCapability(getApplication(), existing),
        versionHistory = versions,
      )
    }
  }

  private fun commitLocalEdit(mutated: Recipe, message: String? = null) {
    val current = _editorState.value.recipe ?: return
    undoStack.add(current)
    redoStack.clear()
    val updatedRecipe = mutated.copy(lastModifiedAtMillis = System.currentTimeMillis())
    val prefs = _studioState.value.userPreferences
    _editorState.update { st ->
      st.copy(
        recipe = updatedRecipe,
        validationBreakdown = RecipeQualityValidator.validate(updatedRecipe, prefs.allergies, prefs.strictDietaryTags),
        scalingReport = AdaptiveScalingEngine.scaleRecipe(updatedRecipe, updatedRecipe.defaultServings),
        nutritionAnalysis = IngredientNutritionReferenceEngine.estimateFromIngredients(updatedRecipe, updatedRecipe.defaultServings),
        undoDepth = undoStack.size,
        redoDepth = redoStack.size,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
        statusMessage = message,
      )
    }
  }

  fun undoEdit() {
    val cur = _editorState.value.recipe ?: return
    if (undoStack.isEmpty()) return
    val prev = undoStack.removeAt(undoStack.lastIndex)
    redoStack.add(cur)
    val prefs = _studioState.value.userPreferences
    _editorState.update { st ->
      st.copy(
        recipe = prev,
        validationBreakdown = RecipeQualityValidator.validate(prev, prefs.allergies, prefs.strictDietaryTags),
        scalingReport = AdaptiveScalingEngine.scaleRecipe(prev, prev.defaultServings),
        nutritionAnalysis = IngredientNutritionReferenceEngine.estimateFromIngredients(prev, prev.defaultServings),
        undoDepth = undoStack.size,
        redoDepth = redoStack.size,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
        statusMessage = "Undid last edit.",
      )
    }
  }

  fun redoEdit() {
    val cur = _editorState.value.recipe ?: return
    if (redoStack.isEmpty()) return
    val next = redoStack.removeAt(redoStack.lastIndex)
    undoStack.add(cur)
    val prefs = _studioState.value.userPreferences
    _editorState.update { st ->
      st.copy(
        recipe = next,
        validationBreakdown = RecipeQualityValidator.validate(next, prefs.allergies, prefs.strictDietaryTags),
        scalingReport = AdaptiveScalingEngine.scaleRecipe(next, next.defaultServings),
        nutritionAnalysis = IngredientNutritionReferenceEngine.estimateFromIngredients(next, next.defaultServings),
        undoDepth = undoStack.size,
        redoDepth = redoStack.size,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
        statusMessage = "Redid edit.",
      )
    }
  }

  fun updateBasicMetadata(
    title: String,
    subtitle: String,
    cuisine: String,
    mealType: MealType,
    prepMinutes: Int,
    cookMinutes: Int,
    servings: Int,
    difficulty: RecipeDifficulty,
    equipmentCsv: String,
    storageGuidance: String,
    servingSuggestionsCsv: String,
  ) {
    val cur = _editorState.value.recipe ?: return
    val nextProvenance = if (cur.provenanceType == RecipeProvenanceType.CATALOG) RecipeProvenanceType.EDITED_EXISTING else cur.provenanceType
    commitLocalEdit(
      cur.copy(
        title = title.ifBlank { cur.title },
        subtitle = subtitle,
        cuisine = cuisine.ifBlank { cur.cuisine },
        mealType = mealType,
        prepMinutes = prepMinutes.coerceAtLeast(0),
        cookMinutes = cookMinutes.coerceAtLeast(1),
        defaultServings = servings.coerceIn(1, 24),
        difficulty = difficulty,
        equipment = equipmentCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
        storageGuidance = storageGuidance.ifBlank { null },
        servingSuggestions = servingSuggestionsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
        provenanceType = nextProvenance,
      ),
      "Updated recipe details.",
    )
  }

  fun addIngredientLine(rawLine: String, groupOverride: String = "", isOptional: Boolean = false) {
    val cur = _editorState.value.recipe ?: return
    val clean = rawLine.trim()
    if (clean.isBlank()) return
    val parsed = IngredientUnderstandingEngine.parseAndUnderstand(clean)
    val newIng = RecipeIngredient(
      id = "ing_${System.currentTimeMillis()}_${cur.ingredients.size}",
      name = parsed.displayName,
      normalizedKey = parsed.canonicalKey,
      baseQuantity = parsed.quantity,
      unit = parsed.rawUnit,
      category = parsed.category,
      preparationNote = parsed.preparationStates.joinToString(", "),
      allergenTags = parsed.relatedAllergens.map { it.label },
      isOptional = isOptional || parsed.isOptional,
      preparationState = parsed.preparationStates.joinToString(", "),
      ingredientGroup = groupOverride.ifBlank { parsed.ingredientGroup },
    )
    commitLocalEdit(cur.copy(ingredients = cur.ingredients + newIng), "Added \"${newIng.name}\".")
  }

  fun updateIngredientAt(index: Int, updated: RecipeIngredient) {
    val cur = _editorState.value.recipe ?: return
    if (index !in cur.ingredients.indices) return
    val normalized = updated.copy(
      normalizedKey = IngredientIdentityResolver.normalizeKey(updated.name).ifBlank { updated.normalizedKey },
    )
    val list = cur.ingredients.toMutableList().apply { set(index, normalized) }
    commitLocalEdit(cur.copy(ingredients = list), "Updated \"${normalized.name}\".")
  }

  fun removeIngredientAt(index: Int) {
    val cur = _editorState.value.recipe ?: return
    if (cur.ingredients.size <= 1 || index !in cur.ingredients.indices) return
    val removed = cur.ingredients[index].name
    val list = cur.ingredients.toMutableList().apply { removeAt(index) }
    commitLocalEdit(cur.copy(ingredients = list), "Removed \"$removed\".")
  }

  fun addStep(title: String, instruction: String, estimatedMinutes: Int?, techniqueNote: String?) {
    val cur = _editorState.value.recipe ?: return
    if (instruction.isBlank()) return
    val num = cur.steps.size + 1
    val step = RecipeStep(
      stepNumber = num,
      title = title.ifBlank { "Step $num" },
      instruction = instruction.trim(),
      suggestedTimerSeconds = estimatedMinutes?.takeIf { it > 0 }?.times(60),
      estimatedMinutes = estimatedMinutes,
      techniqueNote = techniqueNote?.takeIf { it.isNotBlank() },
    )
    commitLocalEdit(cur.copy(steps = cur.steps + step), "Added Step $num.")
  }

  fun updateStepAt(index: Int, title: String, instruction: String, estimatedMinutes: Int?, techniqueNote: String?) {
    val cur = _editorState.value.recipe ?: return
    if (index !in cur.steps.indices || instruction.isBlank()) return
    val existing = cur.steps[index]
    val next = existing.copy(
      title = title.ifBlank { existing.title },
      instruction = instruction.trim(),
      estimatedMinutes = estimatedMinutes,
      suggestedTimerSeconds = estimatedMinutes?.takeIf { it > 0 }?.times(60),
      techniqueNote = techniqueNote?.takeIf { it.isNotBlank() },
    )
    val list = cur.steps.toMutableList().apply { set(index, next) }
    commitLocalEdit(cur.copy(steps = list), "Updated Step ${existing.stepNumber}.")
  }

  fun moveStep(fromIndex: Int, toIndex: Int) {
    val cur = _editorState.value.recipe ?: return
    if (fromIndex !in cur.steps.indices || toIndex !in cur.steps.indices || fromIndex == toIndex) return
    val list = cur.steps.toMutableList()
    val moved = list.removeAt(fromIndex)
    list.add(toIndex, moved)
    val renumbered = list.mapIndexed { idx, s -> s.copy(stepNumber = idx + 1) }
    commitLocalEdit(cur.copy(steps = renumbered), "Reordered cooking steps.")
  }

  fun removeStepAt(index: Int) {
    val cur = _editorState.value.recipe ?: return
    if (cur.steps.size <= 1 || index !in cur.steps.indices) return
    val list = cur.steps.toMutableList().apply { removeAt(index) }
    val renumbered = list.mapIndexed { idx, s -> s.copy(stepNumber = idx + 1) }
    commitLocalEdit(cur.copy(steps = renumbered), "Removed step and renumbered sequence.")
  }

  /**
   * Selective AI section regeneration: always proposes diff/preview BEFORE mutating the editor recipe.
   */
  fun requestSelectiveAiRegeneration(
    operation: RecipeEditOperation,
    targetIngredientName: String? = null,
    replacementName: String? = null,
    targetStepNumber: Int? = null,
    targetCuisine: String? = null,
    instructionNotes: String? = null,
  ) {
    val cur = _editorState.value.recipe ?: return
    viewModelScope.launch {
      _editorState.update { it.copy(isRunningSelectiveEdit = true, statusMessage = "Preparing ${operation.label} preview...") }
      val prefs = userPreferencesRepository.preferences.first()
      val req = RecipeEditRequest(
        recipe = cur,
        operation = operation,
        targetIngredientName = targetIngredientName,
        replacementIngredientName = replacementName,
        targetStepNumber = targetStepNumber,
        targetCuisine = targetCuisine,
        instructionNotes = instructionNotes,
      )
      when (val res = aiGateway.editRecipe(req, prefs)) {
        is AiResult.Success -> {
          _editorState.update {
            it.copy(
              isRunningSelectiveEdit = false,
              pendingSelectiveEdit = res.data,
              statusMessage = "Review proposed changes before applying.",
            )
          }
        }
        is AiResult.Failure -> {
          _editorState.update {
            it.copy(
              isRunningSelectiveEdit = false,
              statusMessage = res.failure.message,
            )
          }
        }
      }
    }
  }

  fun applyPendingSelectiveEdit() {
    val preview = _editorState.value.pendingSelectiveEdit ?: return
    commitLocalEdit(preview.updatedRecipe, "Applied ${preview.editSummary}")
    _editorState.update { it.copy(pendingSelectiveEdit = null) }
  }

  fun dismissPendingSelectiveEdit() {
    _editorState.update { it.copy(pendingSelectiveEdit = null, statusMessage = "Kept existing recipe unchanged.") }
  }

  fun compareWithPreviousVersion(selectedVersion: RecipeVersionEntry) {
    val history = _editorState.value.versionHistory
    val cur = _editorState.value.recipe ?: return
    val currentAsEntry = RecipeVersionEntry(
      versionNumber = (history.maxOfOrNull { it.versionNumber } ?: 1) + 1,
      recipe = cur,
      changeSummary = "Current Unsaved Working Copy",
      modifiedFields = emptyList(),
    )
    val diff = culinaryStudioRepository.computeVersionDiff(selectedVersion, currentAsEntry)
    _editorState.update { it.copy(versionDiff = diff) }
  }

  fun clearVersionDiff() {
    _editorState.update { it.copy(versionDiff = null) }
  }

  fun restoreVersion(entry: RecipeVersionEntry) {
    commitLocalEdit(entry.recipe, "Restored Version v${entry.versionNumber} (${entry.changeSummary}).")
    _editorState.update { it.copy(versionDiff = null) }
  }

  fun requestSaveRecipe() {
    val st = _editorState.value
    if (st.isExistingSavedRecipe && !st.isFromCatalogReadOnlyOrigin) {
      _editorState.update { it.copy(showOverwriteConfirmDialog = true) }
    } else if (st.isFromCatalogReadOnlyOrigin) {
      saveAsNewCopy()
    } else {
      confirmOverwriteSave()
    }
  }

  fun dismissOverwriteConfirmDialog() {
    _editorState.update { it.copy(showOverwriteConfirmDialog = false) }
  }

  fun confirmOverwriteSave() {
    val cur = _editorState.value.recipe ?: return
    viewModelScope.launch {
      val updated = culinaryStudioRepository.saveCreatedOrUpdatedRecipe(
        recipe = cur,
        saveToBookmarkedSavedList = true,
        changeSummary = "Updated in Editing Studio",
        modifiedFields = listOf("edited_in_studio"),
      )
      val versions = culinaryStudioRepository.getVersionsOnce(updated.id)
      _editorState.update {
        it.copy(
          recipe = updated,
          isExistingSavedRecipe = true,
          isFromCatalogReadOnlyOrigin = false,
          showOverwriteConfirmDialog = false,
          versionHistory = versions,
          lastSavedRecipeId = updated.id,
          statusMessage = "Saved changes to \"${updated.title}\" (v${versions.maxOfOrNull { v -> v.versionNumber } ?: 1}).",
        )
      }
    }
  }

  fun saveAsNewCopy() {
    val cur = _editorState.value.recipe ?: return
    viewModelScope.launch {
      val copy = culinaryStudioRepository.saveAsNewRecipeCopy(
        baseRecipe = cur,
        provenanceType = if (cur.isAiGenerated) RecipeProvenanceType.AI_GENERATED else RecipeProvenanceType.EDITED_EXISTING,
        changeSummary = "Saved as new recipe copy from ${cur.title}",
      )
      val versions = culinaryStudioRepository.getVersionsOnce(copy.id)
      _editorState.update {
        it.copy(
          recipe = copy,
          isExistingSavedRecipe = true,
          isFromCatalogReadOnlyOrigin = false,
          showOverwriteConfirmDialog = false,
          versionHistory = versions,
          lastSavedRecipeId = copy.id,
          statusMessage = "Saved new recipe copy \"${copy.title}\". Original remains untouched.",
        )
      }
    }
  }

  private data class TupleFive<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

  class Factory(
    private val application: Application,
    private val aiGateway: AiGateway,
    private val recipeRepository: RecipeRepository,
    private val culinaryStudioRepository: CulinaryStudioRepository,
    private val inventoryRepository: InventoryRepository,
    private val foodSafetyRepository: FoodSafetyRepository,
    private val scannerSessionRepository: ScannerSessionRepository,
    private val shoppingRepository: ShoppingRepository,
    private val planningRepository: PlanningRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val personalizationRepository: PersonalizationRepository,
    private val foodVisualizationProvider: com.example.core.visualization.FoodVisualizationProvider? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = RecipeStudioViewModel(
      application = application,
      aiGateway = aiGateway,
      recipeRepository = recipeRepository,
      culinaryStudioRepository = culinaryStudioRepository,
      inventoryRepository = inventoryRepository,
      foodSafetyRepository = foodSafetyRepository,
      scannerSessionRepository = scannerSessionRepository,
      shoppingRepository = shoppingRepository,
      planningRepository = planningRepository,
      userPreferencesRepository = userPreferencesRepository,
      personalizationRepository = personalizationRepository,
      foodVisualizationProvider = foodVisualizationProvider,
    ) as T
  }
}
