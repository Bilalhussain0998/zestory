package com.example.core.ai.validation

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag
import com.example.core.model.Recipe
import com.example.core.model.RecipeValidationBreakdown
import kotlin.math.abs

/**
 * Phase 12 Comprehensive Recipe Generation & Editing Quality Validation Pipeline.
 * Validates structural completeness, unit consistency, ingredient-to-step coverage,
 * duration plausibility, equipment alignment, contradictory instructions, preparation steps,
 * dietary restrictions, and allergy conflicts.
 * Separates verified structural checks, AI culinary suggestions, estimated values, and unverified facts.
 */
object RecipeQualityValidator {

  private val recognizedUnits = setOf(
    "", "g", "kg", "oz", "lb", "ml", "l", "tsp", "tbsp", "cup", "fl oz", "pt",
    "whole", "piece", "clove", "slice", "fillet", "bunch", "can", "pinch", "to taste", "sprig", "head",
  )

  private val preparationCues = listOf("chop", "slice", "mince", "dice", "grate", "wash", "rinse", "peel", "whisk", "prep", "drain", "trim", "cut", "mix")

  fun validate(
    recipe: Recipe,
    allergies: Set<AllergyOption> = emptySet(),
    strictDietaryTags: Set<DietaryTag> = emptySet(),
    excludedEquipment: Set<String> = emptySet(),
  ): RecipeValidationBreakdown {
    val blocking = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val structuralFacts = mutableListOf<String>()
    val aiSuggestions = mutableListOf<String>()
    val estimated = mutableListOf<String>()
    val unverified = mutableListOf<String>()

    // 1. Required fields & serving calculation
    if (recipe.id.isBlank()) blocking.add("Missing recipe ID.")
    if (recipe.title.isBlank()) blocking.add("Missing recipe title.")
    if (recipe.subtitle.isBlank()) warnings.add("Short description is blank.")
    if (recipe.cuisine.isBlank()) warnings.add("Cuisine is unspecified.")
    if (recipe.defaultServings !in 1..50) blocking.add("Invalid serving count (${recipe.defaultServings}).")
    if (recipe.prepMinutes < 0 || recipe.cookMinutes < 0 || recipe.totalMinutes <= 0) {
      blocking.add("Preparation and cooking durations must sum to at least 1 minute.")
    }
    if (recipe.ingredients.isEmpty()) blocking.add("Recipe must include at least one ingredient.")
    if (recipe.steps.isEmpty()) blocking.add("Recipe must include numbered cooking instructions.")

    // 2. Ingredient quantities & unit consistency
    recipe.ingredients.forEach { ing ->
      if (ing.name.isBlank() || ing.normalizedKey.isBlank()) {
        blocking.add("An ingredient entry is missing its name or canonical identity.")
      }
      if (ing.baseQuantity != null && ing.baseQuantity <= 0.0) {
        blocking.add("Ingredient \"${ing.name}\" has non-positive quantity (${ing.baseQuantity}).")
      }
      if (ing.baseQuantity == null && !ing.isOptional) {
        warnings.add("Quantity not specified for \"${ing.name}\" — will scale by note only.")
      }
      val unitLower = ing.unit.trim().lowercase()
      if (unitLower !in recognizedUnits && unitLower.isNotBlank()) {
        warnings.add("Unusual measurement unit \"${ing.unit}\" on \"${ing.name}\" — verify conversion.")
      }
    }

    // 3. Instruction completeness & sequential ordering
    val expectedOrder = (1..recipe.steps.size).toList()
    if (recipe.steps.isNotEmpty() && recipe.steps.map { it.stepNumber } != expectedOrder) {
      blocking.add("Cooking step numbers must be sequential (1..${recipe.steps.size}).")
    }
    recipe.steps.forEach { step ->
      if (step.instruction.isBlank()) {
        blocking.add("Step ${step.stepNumber} has empty instruction text.")
      } else if (step.instruction.length < 10) {
        warnings.add("Step ${step.stepNumber} instruction is very brief.")
      }
    }

    // 4. Ingredient-to-instruction consistency
    val allStepsText = recipe.steps.joinToString(" ") { "${it.title} ${it.instruction}" }.lowercase()
    val requiredIngredients = recipe.ingredients.filterNot { it.isOptional }
    val unmentionedRequired = requiredIngredients.filter { ing ->
      val key = IngredientIntelligenceEngine.canonicalKey(ing.name)
      val nameLower = ing.name.lowercase()
      val words = (nameLower.split(" ") + key.split(" ")).filter { it.length >= 3 }
      words.none { w -> allStepsText.contains(w) }
    }
    if (requiredIngredients.isNotEmpty() && unmentionedRequired.size == requiredIngredients.size && !allStepsText.contains("ingredient")) {
      warnings.add("Steps do not explicitly reference any listed ingredients — verify preparation flow.")
    } else if (unmentionedRequired.isNotEmpty() && unmentionedRequired.size <= 3) {
      warnings.add("Verify where ${unmentionedRequired.joinToString { it.name }} are added in the steps.")
    }

    // 5. Missing preparation steps check
    val hasPrepNotes = recipe.ingredients.any { it.preparationNote.isNotBlank() || it.preparationState.isNotBlank() }
    val stepsMentionPrep = preparationCues.any { allStepsText.contains(it) }
    if (hasPrepNotes && !stepsMentionPrep && recipe.prepMinutes == 0) {
      warnings.add("Ingredients specify prep notes, but prep duration is 0m and no prep cue appears in steps.")
    }

    // 6. Duration plausibility
    val stepMinSum = recipe.steps.mapNotNull { it.estimatedMinutes }.sum()
    if (stepMinSum > 0 && abs(stepMinSum - recipe.totalMinutes) > (recipe.totalMinutes.coerceAtLeast(10) * 1.5)) {
      warnings.add("Step timer sum (~${stepMinSum}m) differs noticeably from total time (${recipe.totalMinutes}m).")
    }

    // 7. Equipment alignment & contradictory instruction checks
    val eqLower = recipe.equipment.joinToString(" ").lowercase()
    if ((allStepsText.contains("bake ") || allStepsText.contains("preheat oven")) && !eqLower.contains("oven")) {
      warnings.add("Instructions mention oven baking, but \"Oven\" is not listed in required equipment.")
    }
    excludedEquipment.forEach { excluded ->
      val ex = excluded.trim().lowercase()
      if (ex.isNotBlank() && (eqLower.contains(ex) || allStepsText.contains(ex))) {
        blocking.add("Contradiction: uses excluded equipment \"$excluded\".")
      }
    }
    if (DietaryTag.QUICK in recipe.dietaryTags && recipe.totalMinutes > 35) {
      warnings.add("Tagged Quick Meals but total time is ${recipe.totalMinutes}m.")
    }

    // 8. Safety, allergies & strict dietary validation
    val safetyReport = SafetyValidationEngine.validateRecipe(
      recipe = recipe,
      allergies = allergies,
      strictDietaryTags = strictDietaryTags,
    )
    if (safetyReport.verdict == SafetyVerdict.BLOCKED) {
      blocking.addAll(safetyReport.allergyConflicts)
      blocking.addAll(safetyReport.strictDietViolations)
    }
    safetyReport.uncertaintyReasons.forEach { reason ->
      if (reason !in unverified) unverified.add(reason)
    }

    // Populate clean 4-part epistemic breakdown
    structuralFacts.add("${recipe.ingredients.size} ingredient(s) validated (${requiredIngredients.size} required, ${recipe.ingredients.size - requiredIngredients.size} optional)")
    structuralFacts.add("${recipe.steps.size} sequential cooking step(s) for ${recipe.defaultServings} serving(s)")
    structuralFacts.add(safetyReport.verdict.label)

    if (recipe.servingSuggestions.isNotEmpty()) {
      aiSuggestions.addAll(recipe.servingSuggestions.map { "Serving idea: $it" })
    }
    if (!recipe.storageGuidance.isNullOrBlank()) {
      aiSuggestions.add("Storage guidance: ${recipe.storageGuidance}")
    }
    if (recipe.substitutionSuggestions.isNotEmpty()) {
      aiSuggestions.addAll(recipe.substitutionSuggestions.map { "Suggested swap: $it" })
    }
    if (recipe.cookingTechniques.isNotEmpty()) {
      aiSuggestions.add("Techniques: ${recipe.cookingTechniques.joinToString(", ")}")
    }

    recipe.nutritionEstimate?.let {
      estimated.add("Nutrition estimate (~${it.caloriesPerServing} kcal / serving) — calculated from reference averages")
    }
    estimated.add("Prep ${recipe.prepMinutes}m + Cook ${recipe.cookMinutes}m = ${recipe.totalMinutes}m total (estimated)")

    if (recipe.isAiGenerated) {
      unverified.add("AI-generated culinary draft — not physically kitchen-tested.")
    } else if (recipe.isDevelopmentSample) {
      unverified.add("Catalog recipe — always verify brand allergen labels and doneness temperatures.")
    }
    if (!recipe.isNutritionVerified) {
      unverified.add("Nutrition figures are non-laboratory estimates.")
    }

    return RecipeValidationBreakdown(
      isStructurallyValid = blocking.isEmpty(),
      isSafetyCleared = safetyReport.verdict != SafetyVerdict.BLOCKED,
      blockingErrors = blocking.distinct(),
      warnings = warnings.distinct(),
      validatedStructuralFacts = structuralFacts.distinct(),
      aiCulinarySuggestions = aiSuggestions.distinct(),
      estimatedValues = estimated.distinct(),
      unverifiedInformation = unverified.distinct(),
    )
  }
}
