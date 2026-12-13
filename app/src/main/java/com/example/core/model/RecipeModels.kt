package com.example.core.model

import androidx.annotation.DrawableRes

enum class MealType(val label: String) {
  BREAKFAST("Breakfast"),
  LUNCH("Lunch"),
  DINNER("Dinner"),
  SNACK("Snacks"),
  DESSERT("Desserts"),
}

enum class DietaryTag(val label: String, val requiresVerificationNotice: Boolean = false) {
  QUICK("Quick Meals"),
  HEALTHY("Healthy"),
  POPULAR("Popular"),
  DESSERT("Desserts"),
  VEGETARIAN("Vegetarian"),
  VEGAN("Vegan"),
  GLUTEN_FREE("Gluten-Free", requiresVerificationNotice = true),
  HALAL("Halal", requiresVerificationNotice = true),
  PESCATARIAN("Pescatarian"),
  KETO("Keto"),
  DAIRY_FREE("Dairy-Free", requiresVerificationNotice = true),
}

enum class RecipeDifficulty(val label: String) {
  EASY("Easy"),
  MEDIUM("Medium"),
  CHEF("Chef"),
}

data class NutritionEstimate(
  val caloriesPerServing: Int,
  val proteinGrams: Int,
  val carbsGrams: Int,
  val fatGrams: Int,
  val isEstimate: Boolean = true,
)

data class RecipeIngredient(
  val id: String,
  val name: String,
  val normalizedKey: String,
  val baseQuantity: Double?,
  val unit: String,
  val category: IngredientCategory,
  val preparationNote: String = "",
  val allergenTags: List<String> = emptyList(),
  val isOptional: Boolean = false,
  val preparationState: String = preparationNote,
  val ingredientGroup: String = "Main",
)

data class RecipeStep(
  val stepNumber: Int,
  val title: String,
  val instruction: String,
  val suggestedTimerSeconds: Int? = null,
  val estimatedMinutes: Int? = suggestedTimerSeconds?.let { (it / 60).coerceAtLeast(1) },
  val techniqueNote: String? = null,
  @DrawableRes val imageRes: Int? = null,
)

data class Recipe(
  val id: String,
  val title: String,
  val subtitle: String,
  val cuisine: String,
  val mealType: MealType,
  val cookMinutes: Int,
  val prepMinutes: Int,
  val defaultServings: Int,
  val difficulty: RecipeDifficulty,
  val dietaryTags: List<DietaryTag>,
  @DrawableRes val imageRes: Int,
  val ingredients: List<RecipeIngredient>,
  val steps: List<RecipeStep>,
  val equipment: List<String> = emptyList(),
  val nutritionEstimate: NutritionEstimate? = null,
  val estimatedCaloriesPerServing: Int? = nutritionEstimate?.caloriesPerServing,
  val isAiGenerated: Boolean = false,
  val isDevelopmentSample: Boolean = true,
  val nutritionIsEstimate: Boolean = true,
  val sourceAttribution: String = "Zestory Development Catalog",
  val createdAtMillis: Long = 1733400000000L,
  val provenanceType: RecipeProvenanceType = if (isAiGenerated) RecipeProvenanceType.AI_GENERATED else RecipeProvenanceType.CATALOG,
  val originalRecipeId: String? = null,
  val lastModifiedAtMillis: Long = createdAtMillis,
  val servingSuggestions: List<String> = emptyList(),
  val storageGuidance: String? = null,
  val substitutionSuggestions: List<String> = emptyList(),
  val cookingTechniques: List<String> = emptyList(),
  val threeDModelAssetRef: String? = null,
  val isNutritionVerified: Boolean = false,
) {
  val totalMinutes: Int
    get() = prepMinutes + cookMinutes
}

data class RecipeMatchResult(
  val recipe: Recipe,
  val availableIngredients: List<RecipeIngredient>,
  val missingIngredients: List<RecipeIngredient>,
  val missingOptionalIngredients: List<RecipeIngredient> = emptyList(),
  val requiredCount: Int = recipe.ingredients.count { !it.isOptional },
  val availableRequiredCount: Int = availableIngredients.count { !it.isOptional },
  val availabilityPercent: Int,
  val hasUncertainIngredientInput: Boolean = false,
  val allergyWarnings: List<String> = emptyList(),
)

enum class AvailabilityFilter(val label: String) {
  ALL("Any Match"),
  AT_LEAST_HALF("50%+ Ingredients"),
  READY_TO_COOK("All Required Ready"),
}

data class RecipeFilter(
  val searchQuery: String = "",
  val cuisine: String? = null,
  val mealType: MealType? = null,
  val maxCookMinutes: Int? = null,
  val dietaryTag: DietaryTag? = null,
  val difficulty: RecipeDifficulty? = null,
  val availabilityFilter: AvailabilityFilter = AvailabilityFilter.ALL,
  val maxMissingCount: Int? = null,
)
