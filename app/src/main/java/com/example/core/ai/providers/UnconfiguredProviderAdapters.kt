package com.example.core.ai.providers

import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.AiValidationEngine
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.validation.CookingAssistantResponse
import com.example.core.ai.validation.FreshnessAssessmentResult
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.KitchenCommandIntent
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.ai.validation.ProposedKitchenAction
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
import com.example.core.model.FreshnessObservation
import com.example.core.model.Recipe
import com.example.core.model.UserPreferences

/**
 * Unconfigured adapters: never make fake network calls, never return simulated results as real AI,
 * and fail honestly with NotConfigured so UI can offer Demo Mode or offline deterministic fallbacks.
 */
class UnconfiguredVisionAdapter : VisionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_NEMOTRON
  override suspend fun recognizeFoodFrame(
    imageBytes: ByteArray,
    frameDigest: String,
    localeCode: String,
    includePackagedLabelExtraction: Boolean,
  ): AiResult<VisionFrameAnalysisResult> = AiResult.Failure(
    AiFailure.NotConfigured(
      "NVIDIA Nemotron Vision is not configured yet. Enable Demo Sample Mode or configure the backend AI gateway.",
    ),
  )
}

class UnconfiguredObjectDetectorAdapter : ObjectDetectionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_OBJECT_DETECTOR
  override suspend fun detectAndTrackObjects(
    frameWidth: Int,
    frameHeight: Int,
    frameIndex: Int,
    averageLuma: Double,
  ): AiResult<List<TrackedObjectRegion>> = AiResult.Failure(
    AiFailure.NotConfigured(
      "Object detector is not connected. Bounding boxes remain disabled unless an active detector provides coordinates.",
    ),
  )
}

class UnconfiguredRecipeGenAdapter : RecipeGenerationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun generateRecipe(request: RecipeGenerationRequest): AiResult<GeneratedRecipeResult> =
    AiResult.Failure(
      AiFailure.NotConfigured(
        "ERNIE 5.5 Recipe Generation awaits backend gateway credentials. Browse catalog recipes offline or enable Demo Mode in Profile -> Developer AI Status.",
      ),
    )
}

class UnconfiguredRecipeEditAdapter : RecipeEditingProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun editRecipe(
    request: RecipeEditRequest,
    userPreferences: UserPreferences,
  ): AiResult<RecipeEditResult> =
    AiResult.Failure(
      AiFailure.NotConfigured(
        "AI Recipe Editing (ERNIE 5.5) awaits backend configuration. Local serving scaling remains active.",
      ),
    )
}

class UnconfiguredSubstitutionAdapter : SubstitutionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun suggestSubstitutions(request: SubstitutionRequest): AiResult<List<SubstitutionOption>> =
    AiResult.Failure(
      AiFailure.NotConfigured(
        "AI Substitutions require ERNIE 5.5 backend configuration or Developer Demo Mode.",
      ),
    )
}

class UnconfiguredTranslationAdapter : TranslationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun translateRecipe(recipe: Recipe, targetLanguageCode: String): AiResult<TranslatedRecipeResult> =
    AiResult.Failure(
      AiFailure.NotConfigured(
        "AI Recipe Translation requires backend configuration. Original ${recipe.sourceAttribution} text remains displayed.",
      ),
    )
}

class LocalFallbackNutritionAdapter : NutritionEstimationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun estimateNutrition(recipe: Recipe, servings: Int): AiResult<NutritionAnalysisResult> {
    val result = com.example.core.ai.engine.IngredientNutritionReferenceEngine.estimateFromIngredients(
      recipe = recipe,
      servings = servings,
    )
    return AiResult.Success(result, provenance = AiProvenance.LOCAL_DETERMINISTIC)
  }
}

class UnconfiguredFoodUnderstandingAdapter : FoodUnderstandingProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_NEMOTRON
  override suspend fun assessVisualFreshness(
    ingredientName: String,
    averageLuma: Double,
    imageBytes: ByteArray?,
  ): AiResult<FreshnessAssessmentResult> = AiResult.Success(
    data = FreshnessAssessmentResult(
      ingredientName = ingredientName,
      observation = FreshnessObservation.UNABLE_TO_ASSESS,
      lightingUncertain = averageLuma < 45.0,
      imageQualityOk = false,
      visualExplanation = "Visual freshness assessment requires NVIDIA Nemotron Vision credentials. Always inspect smell, texture, and storage date.",
      confidenceTier = null,
      requiresUserConfirmation = true,
    ),
    provenance = AiProvenance.NOT_CONFIGURED,
  )
}

class LocalFallbackSearchIntelligenceAdapter : SearchIntelligenceProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun interpretSearchQuery(
    query: String,
    userPreferences: UserPreferences,
  ): AiResult<SemanticSearchQueryPlan> {
    val clean = query.trim()
    val tokens = clean.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    val timeMatch = Regex("""(\d{1,3})\s*(?:min|mins|minutes|m)\b""").find(clean.lowercase())
    val maxMins = timeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
    val inferredIngredients = tokens.map { IngredientIntelligenceEngine.canonicalKey(it) }.distinct()
    return AiResult.Success(
      data = SemanticSearchQueryPlan(
        originalQuery = query,
        normalizedTokens = tokens,
        inferredIngredients = inferredIngredients,
        inferredMaxMinutes = maxMins,
        inferredDietaryTags = userPreferences.strictDietaryTags,
        explanation = "Local keyword & typo-tolerant database search active (ERNIE semantic search awaits backend).",
        isLocalFallback = true,
      ),
      provenance = AiProvenance.LOCAL_DETERMINISTIC,
    )
  }
}

class LocalFallbackAssistantAdapter : KitchenAssistantProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun answerCookingQuestion(
    request: CookingAssistantRequest,
  ): AiResult<CookingAssistantResponse> = AiResult.Failure(
    AiFailure.NotConfigured(
      "Live Cooking Assistant (ERNIE 5.5) awaits backend gateway setup. Step guidance & USDA food safety charts remain available offline below, or enable Demo Mode in Profile -> Developer AI Status.",
    ),
  )

  override suspend fun planKitchenCommand(
    commandText: String,
    activeRecipe: Recipe?,
    selectedIngredientNames: List<String>,
    inventoryNames: List<String>,
  ): AiResult<KitchenCommandPlan> {
    // Deterministic intent classification always works offline; sensitive actions still require explicit confirmation.
    val lower = commandText.trim().lowercase()
    val plan = when {
      lower.contains("shopping") || lower.contains("add") && lower.contains("missing") ->
        KitchenCommandPlan(
          originalCommand = commandText,
          intent = KitchenCommandIntent.ADD_MISSING_TO_SHOPPING_LIST,
          summary = "Preview adding missing ingredients for ${activeRecipe?.title ?: "your selected recipe"} to Weekly Groceries.",
          proposedActions = listOf(
            ProposedKitchenAction(
              actionId = "act_shop_missing",
              description = "Add missing ingredients to Weekly Groceries",
              isStateChanging = true,
              targetSummary = activeRecipe?.title ?: "Current recipe",
            ),
          ),
          requiresConfirmation = true,
        )
      lower.contains("20") || lower.contains("quick") || lower.contains("fast") ->
        KitchenCommandPlan(
          originalCommand = commandText,
          intent = KitchenCommandIntent.FIND_QUICK_RECIPES,
          summary = "Filter Discovery catalog for recipes ready in ≤ 20 minutes (local fallback).",
          proposedActions = listOf(
            ProposedKitchenAction(
              actionId = "act_filter_20m",
              description = "Apply ≤ 20 min Quick filter on Discover",
              isStateChanging = false,
              targetSummary = "Discovery filter",
            ),
          ),
          requiresConfirmation = false,
        )
      lower.contains("use first") || lower.contains("expir") || lower.contains("inventory") ->
        KitchenCommandPlan(
          originalCommand = commandText,
          intent = KitchenCommandIntent.INVENTORY_PRIORITY,
          summary = if (inventoryNames.isEmpty()) {
            "No local kitchen inventory items logged yet. Add produce in Profile -> Kitchen Inventory."
          } else {
            "Review earliest-added items first: ${inventoryNames.take(3).joinToString(", ")}."
          },
          proposedActions = emptyList(),
          requiresConfirmation = false,
          guidanceItems = inventoryNames.take(5),
        )
      else ->
        KitchenCommandPlan(
          originalCommand = commandText,
          intent = KitchenCommandIntent.FIND_RECIPES_BY_INGREDIENTS,
          summary = "Search local recipes matching your query using deterministic keyword matching (ERNIE AI awaits backend).",
          proposedActions = emptyList(),
          requiresConfirmation = false,
        )
    }
    return AiResult.Success(plan, provenance = AiProvenance.LOCAL_DETERMINISTIC)
  }
}

class UnconfiguredVisualGuidanceAdapter : VisualGuidanceProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_VISUAL_IMAGING
  override suspend fun requestVisualGuidance(recipe: Recipe, stepNumber: Int?): AiResult<VisualGuidanceResult> =
    AiResult.Success(
      data = VisualGuidanceResult(
        recipeId = recipe.id,
        stepNumber = stepNumber,
        imageUrlOrNull = null,
        fallbackDrawableRes = if (recipe.imageRes != 0) recipe.imageRes else com.example.core.ai.engine.VisualAssetManager.resolveBestFallbackDrawable(
          recipe.title,
          recipe.ingredients.map { it.name },
          recipe.dietaryTags,
        ),
        promptUsed = "${recipe.title} — ${stepNumber?.let { "Step $it" } ?: "Hero"}",
        statusMessage = "Visual generation provider not configured — displaying validated static/2.5D fallback.",
      ),
      provenance = AiProvenance.LOCAL_DETERMINISTIC,
    )
}
