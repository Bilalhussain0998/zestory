package com.example.core.ai.gateway

import com.example.core.ai.config.AiCapability
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.providers.FoodUnderstandingProvider
import com.example.core.ai.providers.KitchenAssistantProvider
import com.example.core.ai.providers.NutritionEstimationProvider
import com.example.core.ai.providers.ObjectDetectionProvider
import com.example.core.ai.providers.RecipeEditingProvider
import com.example.core.ai.providers.RecipeGenerationProvider
import com.example.core.ai.providers.SearchIntelligenceProvider
import com.example.core.ai.providers.SubstitutionProvider
import com.example.core.ai.providers.TranslationProvider
import com.example.core.ai.providers.VisionProvider
import com.example.core.ai.providers.VisualGuidanceProvider
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.AiValidationEngine
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.validation.CookingAssistantResponse
import com.example.core.ai.validation.FreshnessAssessmentResult
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeEditResult
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.SemanticSearchQueryPlan
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.ai.validation.TrackedObjectRegion
import com.example.core.ai.validation.TranslatedRecipeResult
import com.example.core.ai.validation.VisionFrameAnalysisResult
import com.example.core.ai.validation.VisualGuidanceResult
import com.example.core.model.Recipe
import com.example.core.model.UserPreferences

/**
 * Provider-independent AI Gateway orchestrating all AI requests for Zestory screens.
 * Handles mode routing (Unconfigured / Demo Simulated / Backend Connected),
 * caching, deduplication, deterministic safety checks, schema validation, and observability.
 */
class AiGateway(
  val registry: AiProviderRegistry,
  val cacheManager: AiCacheManager = AiCacheManager(),
  val usageMonitor: AiUsageMonitor = AiUsageMonitor(registry.fairUsePolicy),
  val requestManager: AiRequestManager = AiRequestManager(registry, cacheManager, usageMonitor),
  val visionFrameProcessor: VisionFrameProcessor = VisionFrameProcessor(),
  private val visionSelector: (AiOperatingMode) -> VisionProvider,
  private val objectDetectorSelector: (AiOperatingMode) -> ObjectDetectionProvider,
  private val recipeGenSelector: (AiOperatingMode) -> RecipeGenerationProvider,
  private val recipeEditSelector: (AiOperatingMode) -> RecipeEditingProvider,
  private val substitutionSelector: (AiOperatingMode) -> SubstitutionProvider,
  private val translationSelector: (AiOperatingMode) -> TranslationProvider,
  private val nutritionSelector: (AiOperatingMode) -> NutritionEstimationProvider,
  private val foodUnderstandingSelector: (AiOperatingMode) -> FoodUnderstandingProvider,
  private val searchSelector: (AiOperatingMode) -> SearchIntelligenceProvider,
  private val assistantSelector: (AiOperatingMode) -> KitchenAssistantProvider,
  private val visualGuidanceSelector: (AiOperatingMode) -> VisualGuidanceProvider,
) {
  @Volatile
  private var privacyGate: ((AiCapability) -> AiFailure?)? = null

  fun attachPrivacyGate(gate: (AiCapability) -> AiFailure?) {
    privacyGate = gate
  }

  private fun enforcePrivacyGate(capability: AiCapability): AiResult.Failure? {
    if (currentMode != AiOperatingMode.CONNECTED) return null
    val failure = privacyGate?.invoke(capability) ?: return null
    return AiResult.Failure(failure)
  }

  val currentMode: AiOperatingMode
    get() = registry.operatingMode.value

  suspend fun recognizeFood(
    imageBytes: ByteArray,
    widthPx: Int,
    heightPx: Int,
    averageLuma: Double,
    isOnline: Boolean,
    localeCode: String,
    forceRefresh: Boolean = false,
  ): AiResult<VisionFrameAnalysisResult> {
    enforcePrivacyGate(AiCapability.FOOD_RECOGNITION)?.let { return it }
    val prepared = visionFrameProcessor.prepareFrame(
      bytes = imageBytes,
      widthPx = widthPx,
      heightPx = heightPx,
      averageLuma = averageLuma,
      isOnline = isOnline && currentMode == AiOperatingMode.CONNECTED,
      forceBypassThrottle = forceRefresh,
    )
    val digest = when (prepared) {
      is PreparedVisionFrame.Ready -> prepared.frameDigest
      is PreparedVisionFrame.Skipped -> {
        if (currentMode == AiOperatingMode.CONNECTED && !isOnline) {
          return AiResult.Failure(AiFailure.NoInternet())
        }
        "demo_${imageBytes.size}_${averageLuma.toInt()}"
      }
    }
    return requestManager.execute(
      capability = AiCapability.FOOD_RECOGNITION,
      dedupKey = "vision:$digest:$localeCode:${currentMode.name}",
      useCache = !forceRefresh,
      isVisionFrame = true,
    ) { _, _ ->
      val result = visionSelector(currentMode).recognizeFoodFrame(
        imageBytes = if (prepared is PreparedVisionFrame.Ready) prepared.compressedBytes else imageBytes,
        frameDigest = digest,
        localeCode = localeCode,
      )
      if (result is AiResult.Success) {
        val validation = AiValidationEngine.validateVisionCandidates(result.data.items)
        if (!validation.isValid) {
          return@execute AiResult.Failure(AiFailure.InvalidResponse("Invalid vision candidates", validation.errors))
        }
      }
      result
    }
  }

  suspend fun detectTrackedObjects(
    frameWidth: Int,
    frameHeight: Int,
    frameIndex: Int,
    averageLuma: Double,
  ): AiResult<List<TrackedObjectRegion>> =
    requestManager.execute(
      capability = AiCapability.OBJECT_DETECTION,
      dedupKey = "detect:$frameWidth:$frameHeight:$frameIndex:${currentMode.name}",
      useCache = false,
    ) { _, _ ->
      objectDetectorSelector(currentMode).detectAndTrackObjects(frameWidth, frameHeight, frameIndex, averageLuma)
    }

  suspend fun generateRecipe(request: RecipeGenerationRequest): AiResult<GeneratedRecipeResult> {
    enforcePrivacyGate(AiCapability.RECIPE_GENERATION)?.let { return it }
    val dedupKey = "gen:${request.mode.name}:${request.availableIngredients.sorted()}:${request.cuisine}:${request.mealType}:${request.maxCookingMinutes}:${request.difficulty}:${request.servingCount}:${request.requestedDishName}:${request.regenerationGoal}:${request.budget}:${currentMode.name}"
    return requestManager.execute(
      capability = AiCapability.RECIPE_GENERATION,
      dedupKey = dedupKey,
      useCache = request.regenerationGoal == null,
    ) { _, _ ->
      val res = recipeGenSelector(currentMode).generateRecipe(request)
      if (res is AiResult.Success) {
        val outcome = AiValidationEngine.validateGeneratedRecipe(
          recipe = res.data.recipe,
          allergies = request.allergies,
          strictDietaryTags = request.strictDietaryTags,
        )
        val breakdown = com.example.core.ai.validation.RecipeQualityValidator.validate(
          recipe = res.data.recipe,
          allergies = request.allergies,
          strictDietaryTags = request.strictDietaryTags,
        )
        if (!outcome.isValid || !breakdown.isStructurallyValid || !breakdown.isSafetyCleared) {
          return@execute if (!breakdown.isSafetyCleared || res.data.safetyReport.allergyConflicts.isNotEmpty() || res.data.safetyReport.strictDietViolations.isNotEmpty()) {
            AiResult.Failure(
              AiFailure.SafetyBlocked(
                message = "Safety validation blocked this generated recipe.",
                report = res.data.safetyReport,
              ),
            )
          } else {
            val allErrors = (outcome.errors + breakdown.blockingErrors).distinct()
            AiResult.Failure(AiFailure.InvalidResponse("Generated recipe failed validation.", allErrors))
          }
        }
      }
      res
    }
  }

  fun cancelRecipeGeneration(request: RecipeGenerationRequest) {
    val dedupKey = "gen:${request.mode.name}:${request.availableIngredients.sorted()}:${request.cuisine}:${request.mealType}:${request.maxCookingMinutes}:${request.difficulty}:${request.servingCount}:${request.requestedDishName}:${request.regenerationGoal}:${request.budget}:${currentMode.name}"
    requestManager.cancelRequest(dedupKey)
  }

  suspend fun editRecipe(
    request: RecipeEditRequest,
    preferences: UserPreferences,
  ): AiResult<RecipeEditResult> {
    enforcePrivacyGate(AiCapability.RECIPE_EDITING)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.RECIPE_EDITING,
      dedupKey = "edit:${request.recipe.id}:${request.operation.name}:${request.targetIngredientName}:${request.replacementIngredientName}:${request.targetCuisine}:${request.targetServings}:${currentMode.name}",
      useCache = false,
    ) { _, _ ->
      val res = recipeEditSelector(currentMode).editRecipe(request, preferences)
      if (res is AiResult.Success) {
        val validation = AiValidationEngine.validateGeneratedRecipe(
          recipe = res.data.updatedRecipe,
          allergies = preferences.allergies,
          strictDietaryTags = preferences.strictDietaryTags,
        )
        if (!validation.isValid) {
          return@execute AiResult.Failure(
            AiFailure.InvalidResponse(
              message = validation.errors.firstOrNull() ?: "Edited recipe failed safety or schema validation.",
              rawIssues = validation.errors,
            ),
          )
        }
      }
      res
    }
  }

  suspend fun suggestSubstitutions(request: SubstitutionRequest): AiResult<List<SubstitutionOption>> {
    enforcePrivacyGate(AiCapability.INGREDIENT_SUBSTITUTION)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.INGREDIENT_SUBSTITUTION,
      dedupKey = "sub:${request.recipeTitle}:${request.originalIngredient}:${request.allergies}:${request.strictDietaryTags}:${currentMode.name}",
      useCache = true,
    ) { _, _ ->
      val res = substitutionSelector(currentMode).suggestSubstitutions(request)
      if (res is AiResult.Success) {
        // Enforce deterministic safety filter so unsafe substitutions are never surfaced as cleared.
        val filtered = res.data.map { opt ->
          val check = AiValidationEngine.normalizeSubstitutionSafety(
            substituteName = opt.substituteName,
            allergies = request.allergies,
            strictDietaryTags = request.strictDietaryTags,
          )
          opt.copy(safetyReport = check)
        }.filter { it.isSafeToSuggest }
        return@execute AiResult.Success(filtered, res.provenance, res.usage)
      }
      res
    }
  }

  suspend fun translateRecipe(recipe: Recipe, targetLanguageCode: String): AiResult<TranslatedRecipeResult> {
    enforcePrivacyGate(AiCapability.RECIPE_TRANSLATION)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.RECIPE_TRANSLATION,
      dedupKey = "trans:${recipe.id}:$targetLanguageCode:${recipe.title.hashCode()}:${currentMode.name}",
      useCache = true,
    ) { _, _ ->
      val res = translationSelector(currentMode).translateRecipe(recipe, targetLanguageCode)
      if (res is AiResult.Success) {
        val check = AiValidationEngine.validateTranslatedRecipe(recipe, res.data)
        if (!check.isValid) {
          return@execute AiResult.Failure(
            AiFailure.InvalidResponse("Translation altered quantities, units, or ingredient identity.", check.errors),
          )
        }
      }
      res
    }
  }

  suspend fun estimateNutrition(recipe: Recipe, servings: Int): AiResult<NutritionAnalysisResult> {
    enforcePrivacyGate(AiCapability.NUTRITION_ESTIMATION)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.NUTRITION_ESTIMATION,
      dedupKey = "nutr:${recipe.id}:$servings:${currentMode.name}",
      useCache = true,
    ) { _, _ ->
      nutritionSelector(currentMode).estimateNutrition(recipe, servings)
    }
  }

  suspend fun assessFreshness(
    ingredientName: String,
    averageLuma: Double,
    imageBytes: ByteArray? = null,
  ): AiResult<FreshnessAssessmentResult> {
    enforcePrivacyGate(AiCapability.FRESHNESS_UNDERSTANDING)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.FRESHNESS_UNDERSTANDING,
      dedupKey = "fresh:$ingredientName:${averageLuma.toInt()}:${currentMode.name}",
      useCache = false,
    ) { _, _ ->
      foodUnderstandingSelector(currentMode).assessVisualFreshness(ingredientName, averageLuma, imageBytes)
    }
  }

  suspend fun adviseStorageAndWaste(
    request: com.example.core.ai.validation.StorageAndWasteAdviceRequest,
  ): AiResult<com.example.core.ai.validation.StorageAndWasteAdviceResult> =
    requestManager.execute(
      capability = AiCapability.FRESHNESS_UNDERSTANDING,
      dedupKey = "advice:${request.itemName}:${request.storageLocationName}:${request.isOpened}:${currentMode.name}",
      useCache = true,
    ) { _, _ ->
      foodUnderstandingSelector(currentMode).adviseStorageAndWaste(request)
    }

  suspend fun interpretSearchQuery(query: String, preferences: UserPreferences): AiResult<SemanticSearchQueryPlan> {
    enforcePrivacyGate(AiCapability.SEARCH_INTELLIGENCE)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.SEARCH_INTELLIGENCE,
      dedupKey = "search:${query.trim().lowercase()}:${preferences.languageCode}:${currentMode.name}",
      useCache = true,
    ) { _, _ ->
      searchSelector(currentMode).interpretSearchQuery(query, preferences)
    }
  }

  suspend fun askCookingAssistant(request: CookingAssistantRequest): AiResult<CookingAssistantResponse> {
    enforcePrivacyGate(AiCapability.COOKING_ASSISTANT)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.COOKING_ASSISTANT,
      dedupKey = "cook:${request.recipe.id}:${request.currentStepNumber}:${request.question.trim().lowercase()}:${currentMode.name}",
      useCache = false,
    ) { _, _ ->
      assistantSelector(currentMode).answerCookingQuestion(request)
    }
  }

  suspend fun planKitchenCommand(
    commandText: String,
    activeRecipe: Recipe?,
    selectedIngredients: List<String>,
    inventoryNames: List<String>,
  ): AiResult<KitchenCommandPlan> {
    enforcePrivacyGate(AiCapability.KITCHEN_ASSISTANT)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.KITCHEN_ASSISTANT,
      dedupKey = "cmd:${commandText.trim().lowercase()}:${activeRecipe?.id}:${currentMode.name}",
      useCache = false,
    ) { _, _ ->
      assistantSelector(currentMode).planKitchenCommand(
        commandText = commandText,
        activeRecipe = activeRecipe,
        selectedIngredientNames = selectedIngredients,
        inventoryNames = inventoryNames,
      )
    }
  }

  suspend fun requestVisualGuidance(recipe: Recipe, stepNumber: Int? = null): AiResult<VisualGuidanceResult> {
    enforcePrivacyGate(AiCapability.VISUAL_GUIDANCE)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.VISUAL_GUIDANCE,
      dedupKey = "vis:${recipe.id}:$stepNumber:${currentMode.name}",
      useCache = true,
    ) { _, _ ->
      visualGuidanceSelector(currentMode).requestVisualGuidance(recipe, stepNumber)
    }
  }

  suspend fun generateRecipeVisuals(
    recipe: Recipe,
    assetType: com.example.core.model.RecipeVisualAssetType = com.example.core.model.RecipeVisualAssetType.HERO,
    forceRegenerate: Boolean = false,
  ): AiResult<List<com.example.core.model.RecipeVisualAsset>> {
    enforcePrivacyGate(AiCapability.VISUAL_GUIDANCE)?.let { return it }
    return requestManager.execute(
      capability = AiCapability.VISUAL_GUIDANCE,
      dedupKey = "vis_variants:${recipe.id}:${assetType.name}:${currentMode.name}:${recipe.lastModifiedAtMillis}",
      useCache = !forceRegenerate,
    ) { _, _ ->
      visualGuidanceSelector(currentMode).generateVisualVariants(recipe, assetType)
    }
  }
}
