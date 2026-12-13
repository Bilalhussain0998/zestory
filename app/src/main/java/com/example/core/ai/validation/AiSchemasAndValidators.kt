package com.example.core.ai.validation

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyValidationReport
import com.example.core.model.AllergyOption
import com.example.core.model.BoundingBox
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectionSource
import com.example.core.model.DietaryTag
import com.example.core.model.FreshnessObservation
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.PackagedFoodInfo
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.network.IngredientIdentityResolver

enum class AiProvenance(val label: String, val isSimulatedDemo: Boolean) {
  NOT_CONFIGURED("Unconfigured", false),
  DEMO_SIMULATED("Simulated Demo — Not Real AI", true),
  REAL_PROVIDER("Live AI Provider", false),
  LOCAL_DETERMINISTIC("Local Deterministic Fallback", false),
}

data class AiUsageMetadata(
  val requestId: String,
  val traceId: String,
  val providerId: String,
  val modelIdentifier: String,
  val latencyMs: Long,
  val promptTokens: Int? = null, // Null unless supplied by provider — never fabricated
  val completionTokens: Int? = null,
  val estimatedCostUsd: Double? = null, // Null unless official pricing configured
  val cacheHit: Boolean = false,
)

sealed class AiFailure(
  open val message: String,
  open val isRetryable: Boolean,
) {
  data class NotConfigured(override val message: String) : AiFailure(message, isRetryable = false)
  data class NoInternet(override val message: String = "No internet connection.") : AiFailure(message, isRetryable = true)
  data class ProviderUnavailable(override val message: String) : AiFailure(message, isRetryable = true)
  data class BackendUnavailable(override val message: String) : AiFailure(message, isRetryable = true)
  data class InvalidCredentials(override val message: String) : AiFailure(message, isRetryable = false)
  data class RateLimited(override val message: String, val retryAfterMs: Long = 2000L) : AiFailure(message, isRetryable = true)
  data class Timeout(override val message: String = "AI request timed out.") : AiFailure(message, isRetryable = true)
  data class InvalidResponse(override val message: String, val rawIssues: List<String> = emptyList()) :
    AiFailure(message, isRetryable = false)
  data class SafetyBlocked(override val message: String, val report: SafetyValidationReport) :
    AiFailure(message, isRetryable = false)
  data class Cancelled(override val message: String = "Request cancelled.") : AiFailure(message, isRetryable = false)
  data class FairUseLimitReached(override val message: String) : AiFailure(message, isRetryable = false)
}

sealed interface AiResult<out T> {
  data class Success<T>(
    val data: T,
    val provenance: AiProvenance,
    val usage: AiUsageMetadata? = null,
    val safetyReport: SafetyValidationReport? = null,
  ) : AiResult<T>

  data class Failure(
    val failure: AiFailure,
    val requestId: String? = null,
  ) : AiResult<Nothing>
}

// --- 1. Vision & Object Detection Schemas ---

data class TrackedObjectRegion(
  val trackingId: String,
  val boundingBox: BoundingBox,
  val detectorConfidence: Float? = null, // Null if detector didn't provide numeric confidence
  val frameIndex: Int = 0,
  val isLowLight: Boolean = false,
)

data class VisionCandidateItem(
  val detectionId: String,
  val candidateFoodNames: List<String>,
  val normalizedIdentity: String,
  val category: IngredientCategory,
  val confidenceTier: ConfidenceTier?, // Null when provider did not supply suitable confidence info
  val boundingBox: BoundingBox? = null, // Only supplied when an ObjectDetectionProvider provides coordinates
  val detectionSource: DetectionSource,
  val recognitionExplanation: String,
  val confirmationRequired: Boolean,
  val packagedFoodInfo: PackagedFoodInfo? = null,
)

data class VisionFrameAnalysisResult(
  val frameDigest: String,
  val items: List<VisionCandidateItem>,
  val trackedObjectsCount: Int,
  val disclaimer: String,
)

data class FreshnessAssessmentResult(
  val ingredientName: String,
  val observation: FreshnessObservation,
  val lightingUncertain: Boolean,
  val imageQualityOk: Boolean,
  val visualExplanation: String,
  val confidenceTier: ConfidenceTier?,
  val requiresUserConfirmation: Boolean = true,
  val safetyNote: String =
    "Visual cues only. Never guarantee food safety, smell, storage history, or exact expiry dates from an image.",
)

data class StorageAndWasteAdviceRequest(
  val itemName: String,
  val categoryLabel: String,
  val storageLocationName: String,
  val isOpened: Boolean,
  val daysUntilRecordedDate: Int?,
  val allergies: Set<AllergyOption>,
  val strictDietaryTags: Set<DietaryTag>,
)

data class StorageAndWasteAdviceResult(
  val itemName: String,
  val storageRecommendation: String,
  val wastePreventionIdea: String,
  val leftoverReuseNote: String?,
  val isEstimate: Boolean = true,
  val safetyDisclaimer: String =
    "AI storage & waste suggestions are advisory only and never override printed Use-By dates, allergy rules, or physical spoilage checks.",
)

// --- 2. Recipe Generation & Editing Schemas ---

enum class RecipeGenerationMode(val label: String, val description: String) {
  USE_WHAT_I_HAVE("Use My Ingredients", "Maximizes pantry/inventory and selected ingredients while minimizing missing items."),
  CREATIVE("Creative Cooking", "Inventive flavor pairings and curated culinary variations within all safety rules."),
  QUICK("Quick Meals", "Prioritizes short prep and cooking time for busy schedules."),
  BUDGET_AWARE("Budget-Aware", "Optimizes for your budget target and available price or pantry staple data."),
  DIETARY_SPECIFIC("Dietary-Specific", "Enforces strict dietary preferences, exclusions, and explicit allergy protection."),
  CUISINE_BASED("Cuisine-Based", "Builds authentic-style structure tailored to your chosen cuisine direction."),
  LEFTOVER_RESCUE("Leftover Rescue", "Transforms active leftovers and use-first batches into cohesive new meals."),
  SPECIFIC_DISH("Custom Idea", "Generates a structured recipe from your own dish idea or natural-language prompt."),
  ADVANCED("Advanced Studio", "Fine-grained control over cuisine, time, difficulty, equipment, servings, and budget."),
}

enum class RecipeRegenerationGoal(val label: String) {
  GENERATE_ANOTHER("Generate Another"),
  MAKE_QUICKER("Make Quicker"),
  MAKE_HEALTHIER("Make Healthier"),
  FEWER_INGREDIENTS("Fewer Ingredients"),
  REDUCE_MISSING("Reduce Missing"),
  CHANGE_CUISINE("Change Cuisine"),
  ADJUST_DIFFICULTY("Adjust Difficulty"),
  BUDGET_FRIENDLY("Budget Friendly"),
}

enum class BudgetTier(val label: String) {
  LOW("Budget-Friendly"),
  MODERATE("Moderate"),
  FLEXIBLE("Flexible"),
}

data class RecipeGenerationRequest(
  val mode: RecipeGenerationMode = RecipeGenerationMode.QUICK,
  val availableIngredients: List<String> = emptyList(),
  val inventoryItems: List<String> = emptyList(),
  val leftoverItems: List<String> = emptyList(),
  val missingIngredientTolerance: Int = 3,
  val cuisine: String? = null,
  val mealType: MealType? = null,
  val maxCookingMinutes: Int? = null,
  val difficulty: RecipeDifficulty? = null,
  val servingCount: Int = 2,
  val dietaryPreferences: Set<DietaryTag> = emptySet(),
  val strictDietaryTags: Set<DietaryTag> = emptySet(),
  val allergies: Set<AllergyOption> = emptySet(),
  val cookingEquipment: List<String> = emptyList(),
  val cookingMethod: String? = null,
  val budget: BudgetTier = BudgetTier.MODERATE,
  val optionalBudgetLimit: Double? = null,
  val knownIngredientPricesCount: Int = 0,
  val languageCode: String = "en",
  val seasonalContext: String? = null,
  val requestedDishName: String? = null,
  val instructionDetailLevel: com.example.core.model.InstructionDetailLevel =
    com.example.core.model.InstructionDetailLevel.STANDARD,
  val regenerationGoal: RecipeRegenerationGoal? = null,
  val baseRecipeId: String? = null,
  val creativeTemperatureLabel: String = "balanced",
  val personalizationContextSummary: String? = null,
)

data class VisualGuidanceSpec(
  val heroPromptHint: String,
  val stepImagePrompts: Map<Int, String> = emptyMap(),
  val fallbackToCatalogImage: Boolean = true,
)

data class GeneratedRecipeResult(
  val recipe: Recipe,
  val availableIngredientNames: List<String>,
  val missingIngredientNames: List<String>,
  val substitutionHints: List<String> = emptyList(),
  val visualGuidance: VisualGuidanceSpec,
  val safetyReport: SafetyValidationReport,
  val promptId: String,
  val promptVersion: String,
  val modeLimitationsNote: String? = null,
)

enum class RecipeEditOperation(val label: String) {
  CHANGE_SERVINGS("Adjust Servings"),
  CHANGE_CUISINE("Change Cuisine"),
  CHANGE_DIFFICULTY("Change Difficulty"),
  MAKE_QUICKER("Make Quicker"),
  MAKE_BUDGET_FRIENDLY("Budget-Friendly"),
  REDUCE_INGREDIENTS("Reduce Ingredients"),
  REPLACE_INGREDIENT("Replace Ingredient"),
  CHANGE_COOKING_METHOD("Change Method"),
  ADAPT_TO_EQUIPMENT("Adapt Equipment"),
  ADJUST_DIETARY("Adjust Dietary"),
  IMPROVE_INSTRUCTIONS("Clarify Steps"),
  REGENERATE_TITLE("New Title"),
  REWRITE_STEP("Rewrite Step"),
  SIMPLIFY_INSTRUCTIONS("Simplify Steps"),
  REDUCE_PREP_TIME("Reduce Prep Time"),
  SUGGEST_TECHNIQUE("Alternate Technique"),
  ADJUST_SERVING_SUGGESTION("Serving Suggestion"),
}

data class RecipeEditRequest(
  val recipe: Recipe,
  val operation: RecipeEditOperation,
  val targetIngredientName: String? = null,
  val replacementIngredientName: String? = null,
  val targetStepNumber: Int? = null,
  val targetCuisine: String? = null,
  val targetDifficulty: RecipeDifficulty? = null,
  val targetEquipment: List<String> = emptyList(),
  val targetDietary: DietaryTag? = null,
  val targetServings: Int? = null,
  val instructionNotes: String? = null,
)

data class RecipeVersionEntry(
  val versionNumber: Int,
  val recipe: Recipe,
  val changeSummary: String,
  val modifiedFields: List<String>,
  val timestampMs: Long = System.currentTimeMillis(),
)

data class RecipeEditResult(
  val updatedRecipe: Recipe,
  val modifiedFields: List<String>,
  val editSummary: String,
  val untouchedStepNumbers: List<Int>,
)

// --- 3. Substitution, Nutrition, Translation, Assistant, Search, Kitchen Commands ---

data class SubstitutionRequest(
  val originalIngredient: String,
  val requiredQuantity: Double?,
  val unit: String,
  val recipeTitle: String,
  val cookingMethod: String,
  val userInventory: List<String>,
  val allergies: Set<AllergyOption>,
  val strictDietaryTags: Set<DietaryTag>,
)

data class SubstitutionOption(
  val substituteName: String,
  val replacementQuantity: Double?,
  val replacementUnit: String,
  val tasteImpact: String,
  val textureImpact: String,
  val cookingMethodImpact: String,
  val limitations: String,
  val safetyReport: SafetyValidationReport,
  val uncertaintyNote: String? = null,
  val requiresUserConfirmation: Boolean = true,
) {
  val isSafeToSuggest: Boolean
    get() = safetyReport.verdict != SafetyVerdict.BLOCKED
}

private typealias SafetyVerdict = com.example.core.ai.engine.SafetyVerdict

data class NutritionAnalysisResult(
  val perServing: NutritionEstimate,
  val servings: Int,
  val wholeRecipeCalories: Int,
  val fiberGramsPerServing: Int?,
  val sugarGramsPerServing: Int?,
  val sodiumMgPerServing: Int?,
  val missingQuantityIngredients: List<String>,
  val calculationMethod: String,
  val isVerifiedDatabaseFact: Boolean = false,
  val disclaimer: String = "Estimated nutrition values only — not laboratory verified.",
  val micronutrientsSummary: Map<String, String> = emptyMap(),
  val referenceCoveragePercent: Int = 0,
  val unverifiedIngredients: List<String> = emptyList(),
)

data class TranslatedRecipeResult(
  val sourceRecipeId: String,
  val targetLanguageCode: String,
  val translatedTitle: String,
  val translatedSubtitle: String,
  val translatedIngredients: List<RecipeIngredient>,
  val translatedSteps: List<RecipeStep>,
  val substitutionGuidanceNotes: List<String> = emptyList(),
  val preservedMeasurementsCheckPassed: Boolean,
)

data class CookingAssistantRequest(
  val question: String,
  val recipe: Recipe,
  val currentStepNumber: Int,
  val servings: Int,
  val activeTimerLabels: List<String>,
  val availableEquipment: List<String>,
  val dietaryRestrictions: Set<DietaryTag>,
  val allergies: Set<AllergyOption>,
  val personalizationContextSummary: String? = null,
)

data class CookingAssistantResponse(
  val answer: String,
  val safetyGuidanceNote: String? = null,
  val referencedStepNumber: Int,
  val followUpPrompts: List<String> = emptyList(),
)

enum class KitchenCommandIntent {
  FIND_RECIPES_BY_INGREDIENTS,
  FIND_QUICK_RECIPES,
  ADD_MISSING_TO_SHOPPING_LIST,
  INVENTORY_PRIORITY,
  MEAL_PLAN_SUGGESTION,
  SUBSTITUTE_INGREDIENT,
  UNKNOWN_FALLBACK,
}

data class ProposedKitchenAction(
  val actionId: String,
  val description: String,
  val isStateChanging: Boolean,
  val targetSummary: String,
)

data class KitchenCommandPlan(
  val originalCommand: String,
  val intent: KitchenCommandIntent,
  val summary: String,
  val proposedActions: List<ProposedKitchenAction>,
  val requiresConfirmation: Boolean,
  val guidanceItems: List<String> = emptyList(),
)

data class SemanticSearchQueryPlan(
  val originalQuery: String,
  val normalizedTokens: List<String>,
  val inferredIngredients: List<String>,
  val inferredMaxMinutes: Int?,
  val inferredDietaryTags: Set<DietaryTag>,
  val explanation: String,
  val isLocalFallback: Boolean,
)

data class VisualGuidanceResult(
  val recipeId: String,
  val stepNumber: Int?,
  val imageUrlOrNull: String?,
  val fallbackDrawableRes: Int,
  val promptUsed: String,
  val statusMessage: String,
)

// --- 4. Schema Validators ---

data class ValidationOutcome(
  val isValid: Boolean,
  val errors: List<String> = emptyList(),
)

object AiValidationEngine {

  fun validateGeneratedRecipe(
    recipe: Recipe,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
  ): ValidationOutcome {
    val errors = mutableListOf<String>()
    if (recipe.id.isBlank()) errors.add("Missing recipe ID.")
    if (recipe.title.isBlank()) errors.add("Missing recipe title.")
    if (recipe.defaultServings !in 1..50) errors.add("Invalid serving count (${recipe.defaultServings}).")
    if (recipe.prepMinutes < 0 || recipe.cookMinutes < 0 || recipe.totalMinutes <= 0) {
      errors.add("Invalid time values (prep=${recipe.prepMinutes}, cook=${recipe.cookMinutes}).")
    }
    if (recipe.ingredients.isEmpty()) errors.add("Generated recipe has no ingredients.")
    if (recipe.steps.isEmpty()) errors.add("Generated recipe has no cooking instructions.")

    val expectedOrder = (1..recipe.steps.size).toList()
    if (recipe.steps.map { it.stepNumber } != expectedOrder) {
      errors.add("Cooking step ordering is invalid or non-sequential.")
    }
    recipe.ingredients.forEach { ing ->
      if (ing.name.isBlank() || ing.normalizedKey.isBlank()) {
        errors.add("Ingredient has empty name or normalized key.")
      }
      if (ing.baseQuantity != null && ing.baseQuantity <= 0.0) {
        errors.add("Ingredient \"${ing.name}\" has non-positive quantity (${ing.baseQuantity}).")
      }
    }

    val safetyReport = SafetyValidationEngine.validateRecipe(
      recipe = recipe,
      allergies = allergies,
      strictDietaryTags = strictDietaryTags,
    )
    if (safetyReport.verdict == SafetyVerdict.BLOCKED) {
      errors.addAll(safetyReport.allergyConflicts)
      errors.addAll(safetyReport.strictDietViolations)
    }

    return ValidationOutcome(isValid = errors.isEmpty(), errors = errors)
  }

  fun validateTranslatedRecipe(
    source: Recipe,
    translated: TranslatedRecipeResult,
  ): ValidationOutcome {
    val errors = mutableListOf<String>()
    if (translated.translatedTitle.isBlank()) errors.add("Translated title is blank.")
    if (translated.translatedIngredients.size != source.ingredients.size) {
      errors.add("Ingredient count changed during translation (${source.ingredients.size} -> ${translated.translatedIngredients.size}).")
    } else {
      source.ingredients.zip(translated.translatedIngredients).forEach { (orig, trans) ->
        if (orig.normalizedKey != trans.normalizedKey) {
          errors.add("Ingredient canonical identity drifted for ${orig.name} (${orig.normalizedKey} != ${trans.normalizedKey}).")
        }
        if (orig.baseQuantity != trans.baseQuantity || !orig.unit.equals(trans.unit, ignoreCase = true)) {
          errors.add("Quantity or unit altered during translation for ${orig.name}.")
        }
      }
    }
    if (translated.translatedSteps.size != source.steps.size) {
      errors.add("Step count altered during translation.")
    } else {
      source.steps.zip(translated.translatedSteps).forEach { (orig, trans) ->
        if (orig.suggestedTimerSeconds != trans.suggestedTimerSeconds) {
          errors.add("Timer duration altered during translation on step ${orig.stepNumber}.")
        }
        val tempRegex = Regex("""\d{2,3}\s*°?\s*[CF]\b""", RegexOption.IGNORE_CASE)
        val origTemps = tempRegex.findAll(orig.instruction).map { it.value.lowercase().replace(" ", "") }.toSet()
        val transTemps = tempRegex.findAll(trans.instruction).map { it.value.lowercase().replace(" ", "") }.toSet()
        if (origTemps.isNotEmpty() && !origTemps.all { it in transTemps }) {
          errors.add("Cooking temperature dropped or modified in translated step ${orig.stepNumber}.")
        }
      }
    }
    return ValidationOutcome(isValid = errors.isEmpty(), errors = errors)
  }

  fun validateVisionCandidates(items: List<VisionCandidateItem>): ValidationOutcome {
    val errors = mutableListOf<String>()
    items.forEach { item ->
      if (item.detectionId.isBlank()) errors.add("Vision detection missing detectionId.")
      if (item.candidateFoodNames.isEmpty()) errors.add("Vision detection ${item.detectionId} has no candidate food names.")
      if (item.normalizedIdentity.isBlank()) errors.add("Vision detection ${item.detectionId} has blank normalizedIdentity.")
      item.boundingBox?.let { box ->
        if (box.left < 0f || box.top < 0f || box.right > 1f || box.bottom > 1f || box.left >= box.right || box.top >= box.bottom) {
          errors.add("Invalid normalized bounding box on ${item.detectionId}.")
        }
      }
    }
    return ValidationOutcome(isValid = errors.isEmpty(), errors = errors)
  }

  fun recalculateNutritionForServings(
    baseEstimate: NutritionEstimate?,
    baseServings: Int,
    targetServings: Int,
    ingredients: List<RecipeIngredient>,
    method: String = "Ingredient heuristic estimate",
  ): NutritionAnalysisResult? {
    val estimate = baseEstimate ?: return null
    val safeTarget = targetServings.coerceIn(1, 50)
    val missingQty = ingredients.filter { it.baseQuantity == null }.map { it.name }
    val wholeCalories = estimate.caloriesPerServing * safeTarget
    return NutritionAnalysisResult(
      perServing = estimate.copy(isEstimate = true),
      servings = safeTarget,
      wholeRecipeCalories = wholeCalories,
      fiberGramsPerServing = (estimate.carbsGrams / 5).coerceAtLeast(1),
      sugarGramsPerServing = (estimate.carbsGrams / 7).coerceAtLeast(1),
      sodiumMgPerServing = 320,
      missingQuantityIngredients = missingQty,
      calculationMethod = if (missingQty.isNotEmpty()) "$method (partial quantities omitted)" else method,
    )
  }

  fun normalizeSubstitutionSafety(
    substituteName: String,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
  ): SafetyValidationReport =
    SafetyValidationEngine.validateCandidateIngredient(substituteName, allergies, strictDietaryTags)

  fun normalizeIngredientIdentity(raw: String): String =
    IngredientIdentityResolver.normalizeKey(raw).ifBlank { IngredientIntelligenceEngine.canonicalKey(raw) }
}
