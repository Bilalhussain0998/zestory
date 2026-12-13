package com.example.core.model

import androidx.annotation.DrawableRes
import com.example.core.ai.engine.FoodForm
import com.example.core.ai.engine.IngredientProvenance
import com.example.core.ai.engine.NormalizedUnitValue

enum class RecipeProvenanceType(val label: String) {
  CATALOG("Curated Catalog"),
  AI_GENERATED("AI-Generated Recipe"),
  USER_CREATED("User-Created Recipe"),
  EDITED_EXISTING("Edited from Existing Recipe"),
  IMPORTED("Imported Recipe"),
}

enum class GenerationAttemptStatus(val label: String) {
  PENDING("In Progress"),
  SUCCEEDED("Succeeded"),
  FAILED("Failed"),
  CANCELLED("Cancelled"),
}

enum class RecipeVisualAssetType(val label: String) {
  HERO("Hero Dish Visual"),
  FINISHED_DISH("Finished Dish Presentation"),
  INGREDIENT_PREP("Ingredient Presentation"),
  STEP_GUIDE("Step-by-Step Visual Guidance"),
}

enum class VisualFallbackMode(val label: String) {
  STATIC_CATALOG_IMAGE("Static Catalog Photo"),
  INTERACTIVE_2_5D_TURNTABLE("Interactive 2.5D Turntable"),
  GLB_ASSET_REFERENCE("3D glTF/GLB Asset Reference"),
}

data class ThreeDPreviewCapability(
  val deviceSupportsHardwareAcceleration: Boolean,
  val hasBundledGlbRenderer: Boolean,
  val hasValidGlbAssetRef: Boolean,
  val glbAssetUri: String? = null,
  val activeFallbackMode: VisualFallbackMode,
  val statusMessage: String,
)

data class RecipeVisualAsset(
  val id: String,
  val recipeId: String,
  val stepNumber: Int? = null,
  val assetType: RecipeVisualAssetType = RecipeVisualAssetType.HERO,
  val promptUsed: String,
  @DrawableRes val fallbackDrawableRes: Int,
  val variantIndex: Int = 1,
  val isAiGeneratedConcept: Boolean = false,
  val isVerifiedRealPhoto: Boolean = true,
  val threeDAssetRef: String? = null,
  val isConsistentWithRecipe: Boolean = true,
  val validationNotes: List<String> = emptyList(),
  val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class StudioIngredientAvailability(val label: String) {
  AVAILABLE_IN_INVENTORY("In Inventory"),
  AVAILABLE_IN_STUDIO("Selected by You"),
  LEFTOVER_RESCUE("Leftover Batch"),
  MISSING("Missing / To Shop"),
  OPTIONAL("Optional"),
}

data class StructuredIngredientUnderstanding(
  val rawInput: String,
  val displayName: String,
  val canonicalKey: String,
  val synonymsAndAliases: List<String>,
  val category: IngredientCategory,
  val quantity: Double?,
  val rawUnit: String,
  val normalizedUnit: NormalizedUnitValue?,
  val isOptionalQuantity: Boolean,
  val preparationStates: List<String>,
  val ingredientGroup: String,
  val isOptional: Boolean,
  val foodForm: FoodForm,
  val provenance: IngredientProvenance,
  val availability: StudioIngredientAvailability,
  val relatedAllergens: Set<AllergyOption> = emptySet(),
)

data class RecipeValidationBreakdown(
  val isStructurallyValid: Boolean,
  val isSafetyCleared: Boolean,
  val blockingErrors: List<String> = emptyList(),
  val warnings: List<String> = emptyList(),
  val validatedStructuralFacts: List<String> = emptyList(),
  val aiCulinarySuggestions: List<String> = emptyList(),
  val estimatedValues: List<String> = emptyList(),
  val unverifiedInformation: List<String> = emptyList(),
  val testingDisclaimer: String =
    "Generated recipes have not been physically kitchen-tested. Verify temperatures, allergens, seasoning, and doneness before serving.",
)

data class ServingScalingLine(
  val ingredientId: String,
  val ingredientName: String,
  val originalQuantity: Double?,
  val originalUnit: String,
  val scaledQuantity: Double?,
  val scaledUnit: String,
  val formattedOriginal: String,
  val formattedScaled: String,
  val isApproximateConversion: Boolean = false,
  val nonLinearNote: String? = null,
)

data class ServingScalingReport(
  val baseServings: Int,
  val targetServings: Int,
  val factor: Double,
  val lines: List<ServingScalingLine>,
  val scalingWarnings: List<String>,
  val hasApproximateConversions: Boolean,
)

data class RecipeGenerationHistoryItem(
  val id: String,
  val modeLabel: String,
  val promptSummary: String,
  val status: GenerationAttemptStatus,
  val resultRecipeId: String? = null,
  val resultRecipeTitle: String? = null,
  val errorMessage: String? = null,
  val partialRecoveryHint: String? = null,
  val canRetry: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class RecipeVersionDiff(
  val fromVersion: Int,
  val toVersion: Int,
  val changedFields: List<String>,
  val diffLines: List<String>,
)

data class StudioDraftSnapshot(
  val draftId: String = "studio_active_draft",
  val sourceRecipeId: String? = null,
  val modeName: String = "USE_WHAT_I_HAVE",
  val selectedIngredients: List<String> = emptyList(),
  val manualIngredientInput: String = "",
  val promptIdea: String = "",
  val cuisine: String? = null,
  val mealTypeName: String? = null,
  val maxMinutes: Int? = null,
  val difficultyName: String? = null,
  val selectedEquipment: List<String> = emptyList(),
  val dietaryTags: List<String> = emptyList(),
  val servingCount: Int = 2,
  val budgetLimitAmount: String = "",
  val instructionDetailName: String = "STANDARD",
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class RecipeExportFormat(val label: String, val mimeType: String, val extension: String) {
  FORMATTED_TEXT("Formatted Recipe Text", "text/plain", "txt"),
  RECIPE_CARD_IMAGE("Structured Recipe Card (PNG)", "image/png", "png"),
  PDF_DOCUMENT("PDF Recipe Sheet", "application/pdf", "pdf"),
}
