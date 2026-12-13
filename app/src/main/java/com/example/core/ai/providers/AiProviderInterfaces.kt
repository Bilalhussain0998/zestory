package com.example.core.ai.providers

import com.example.core.ai.validation.AiResult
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
 * Provider-independent AI client interfaces.
 * UI screens & ViewModels talk exclusively to AiGateway, which routes to these adapters.
 * Replacing NVIDIA Nemotron, the object detector, or ERNIE 5.5 never requires rewriting screens.
 */

interface VisionProvider {
  val providerId: String
  suspend fun recognizeFoodFrame(
    imageBytes: ByteArray,
    frameDigest: String,
    localeCode: String,
    includePackagedLabelExtraction: Boolean = true,
  ): AiResult<VisionFrameAnalysisResult>
}

interface ObjectDetectionProvider {
  val providerId: String
  suspend fun detectAndTrackObjects(
    frameWidth: Int,
    frameHeight: Int,
    frameIndex: Int,
    averageLuma: Double,
  ): AiResult<List<TrackedObjectRegion>>
}

interface RecipeGenerationProvider {
  val providerId: String
  suspend fun generateRecipe(
    request: RecipeGenerationRequest,
  ): AiResult<GeneratedRecipeResult>
}

interface RecipeEditingProvider {
  val providerId: String
  suspend fun editRecipe(
    request: RecipeEditRequest,
    userPreferences: UserPreferences,
  ): AiResult<RecipeEditResult>
}

interface SubstitutionProvider {
  val providerId: String
  suspend fun suggestSubstitutions(
    request: SubstitutionRequest,
  ): AiResult<List<SubstitutionOption>>
}

interface TranslationProvider {
  val providerId: String
  suspend fun translateRecipe(
    recipe: Recipe,
    targetLanguageCode: String,
  ): AiResult<TranslatedRecipeResult>
}

interface NutritionEstimationProvider {
  val providerId: String
  suspend fun estimateNutrition(
    recipe: Recipe,
    servings: Int,
  ): AiResult<NutritionAnalysisResult>
}

interface FoodUnderstandingProvider {
  val providerId: String
  suspend fun assessVisualFreshness(
    ingredientName: String,
    averageLuma: Double,
    imageBytes: ByteArray? = null,
  ): AiResult<FreshnessAssessmentResult>

  suspend fun adviseStorageAndWaste(
    request: com.example.core.ai.validation.StorageAndWasteAdviceRequest,
  ): AiResult<com.example.core.ai.validation.StorageAndWasteAdviceResult> = AiResult.Failure(
    com.example.core.ai.validation.AiFailure.NotConfigured(
      "AI storage & waste coaching awaits backend provider configuration. Curated USDA/FDA static references remain available offline.",
    ),
  )
}

interface SearchIntelligenceProvider {
  val providerId: String
  suspend fun interpretSearchQuery(
    query: String,
    userPreferences: UserPreferences,
  ): AiResult<SemanticSearchQueryPlan>
}

interface KitchenAssistantProvider {
  val providerId: String
  suspend fun answerCookingQuestion(
    request: CookingAssistantRequest,
  ): AiResult<CookingAssistantResponse>

  suspend fun planKitchenCommand(
    commandText: String,
    activeRecipe: Recipe?,
    selectedIngredientNames: List<String>,
    inventoryNames: List<String>,
  ): AiResult<KitchenCommandPlan>
}

interface VisualGuidanceProvider {
  val providerId: String
  suspend fun requestVisualGuidance(
    recipe: Recipe,
    stepNumber: Int? = null,
  ): AiResult<VisualGuidanceResult>

  suspend fun generateVisualVariants(
    recipe: Recipe,
    assetType: com.example.core.model.RecipeVisualAssetType = com.example.core.model.RecipeVisualAssetType.HERO,
  ): AiResult<List<com.example.core.model.RecipeVisualAsset>> = AiResult.Success(
    data = com.example.core.ai.engine.VisualAssetManager.buildVisualVariantsForRecipe(
      recipe = recipe,
      isAiGeneratedVisualsAvailable = false,
    ),
    provenance = com.example.core.ai.validation.AiProvenance.LOCAL_DETERMINISTIC,
  )
}

interface ImageGenerationProvider : VisualGuidanceProvider
