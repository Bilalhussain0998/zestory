package com.example.core.planning

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.gateway.AiGateway
import com.example.core.inventory.RestockingAndWasteEngine
import com.example.core.model.InventoryItem
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealSlotType
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.ScheduleSuggestion
import com.example.core.model.UserPreferences
import com.example.core.network.IngredientIdentityResolver

/**
 * Generates explainable, safety-filtered meal schedule suggestions using:
 * - Phase 5 inventory freshness/Use-First priority
 * - User allergies, strict/flexible dietary rules, and favorite cuisines
 * - Time, difficulty, saved status, and existing meal plan gaps
 * - Optional Phase 4 AI Gateway mode awareness without live network calls
 */
object SmartSchedulingEngine {

  fun generateSuggestions(
    recipes: List<Recipe>,
    savedRecipeIds: Set<String>,
    inventory: List<InventoryItem>,
    existingEntries: List<MealPlanEntry>,
    prefs: UserPreferences,
    targetDateKey: String = LocalDateHelper.todayKey(),
    maxMinutes: Int? = null,
    preferredDifficulty: RecipeDifficulty? = null,
    preferredSlot: MealSlotType? = null,
    aiGateway: AiGateway? = null,
    nowMs: Long = System.currentTimeMillis(),
  ): List<ScheduleSuggestion> {
    val useFirstQueue = RestockingAndWasteEngine.buildUseFirstQueue(inventory, recipes, emptyList(), nowMs)
    val urgentKeys = useFirstQueue.map { IngredientIntelligenceEngine.canonicalKey(it.item.canonicalKey) }.toSet()
    val ownedKeys = inventory
      .filter { !it.isArchived && it.activeBatches.isNotEmpty() }
      .map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
      .toSet()

    val occupiedSlots = existingEntries
      .filter { it.status != MealPlanStatus.SKIPPED }
      .map { it.localDateKey to it.slotType }
      .toSet()

    val candidates = recipes.filter { recipe ->
      // Strict safety gate: NEVER suggest recipes with user allergy conflicts
      val allergyConflicts = IngredientIdentityResolver.detectAllergyConflicts(recipe, prefs.allergies)
      if (allergyConflicts.isNotEmpty()) return@filter false

      // Enforce strict dietary tags
      val strictOk = prefs.strictDietaryTags.all { tag -> tag in recipe.dietaryTags }
      if (!strictOk) return@filter false

      val timeOk = maxMinutes == null || recipe.totalMinutes <= maxMinutes
      val diffOk = preferredDifficulty == null || recipe.difficulty == preferredDifficulty
      timeOk && diffOk
    }

    val isAiActive = aiGateway != null && aiGateway.currentMode != AiOperatingMode.UNCONFIGURED

    val scored = candidates.map { recipe ->
      val reqKeys = recipe.ingredients.filterNot { it.isOptional }
        .map { IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) }
      val urgentMatches = recipe.ingredients
        .filter { IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in urgentKeys }
        .map { it.name }
        .distinct()
      val availableCount = reqKeys.count { it in ownedKeys }
      val missingCount = (reqKeys.size - availableCount).coerceAtLeast(0)
      val isSaved = recipe.id in savedRecipeIds
      val favCuisine = recipe.cuisine in prefs.favoriteCuisines
      val flexDietMatches = prefs.flexibleDietaryTags.count { it in recipe.dietaryTags }

      val score = (urgentMatches.size * 40) +
        (availableCount * 10) -
        (missingCount * 8) +
        (if (isSaved) 15 else 0) +
        (if (favCuisine) 12 else 0) +
        (flexDietMatches * 6) +
        (if (recipe.totalMinutes <= 25) 10 else 0)

      val mappedSlot = preferredSlot ?: when (recipe.mealType) {
        MealType.BREAKFAST -> MealSlotType.BREAKFAST
        MealType.LUNCH -> MealSlotType.LUNCH
        MealType.DINNER -> MealSlotType.DINNER
        MealType.SNACK, MealType.DESSERT -> MealSlotType.SNACK
      }
      val chosenDate = pickNextOpenDate(targetDateKey, mappedSlot, occupiedSlots)

      val reasons = buildList {
        if (urgentMatches.isNotEmpty()) {
          add("Uses expiring/priority stock: ${urgentMatches.joinToString(", ")}")
        }
        if (missingCount == 0 && reqKeys.isNotEmpty()) {
          add("All required ingredients are currently in inventory")
        } else if (availableCount > 0) {
          add("Matches $availableCount/${reqKeys.size} required ingredients")
        }
        if (isSaved) add("From your Saved Recipes")
        if (favCuisine) add("Matches favorite cuisine (${recipe.cuisine})")
        if (prefs.strictDietaryTags.isNotEmpty()) {
          add("Meets strict diet: ${prefs.strictDietaryTags.joinToString { it.label }}")
        }
        if (recipe.totalMinutes <= 25) add("Quick prep & cook (${recipe.totalMinutes} min)")
        if (isEmpty()) add("Balanced ${recipe.mealType.label.lowercase()} option")
      }

      val assumption = buildString {
        append("Estimate: assumes standard pantry staples and ${recipe.defaultServings} servings.")
        if (prefs.allergies.isNotEmpty()) {
          append(" Checked against allergies (${prefs.allergies.joinToString { it.label }}) — always verify packaged labels.")
        }
      }

      score to ScheduleSuggestion(
        id = "sug_${recipe.id}_${chosenDate}_${mappedSlot.name}",
        recipe = recipe,
        suggestedDateKey = chosenDate,
        suggestedSlot = mappedSlot,
        servings = recipe.defaultServings,
        reasons = reasons,
        usesExpiringIngredients = urgentMatches,
        missingIngredientCount = missingCount,
        estimatedTimeMinutes = recipe.totalMinutes,
        isEstimate = true,
        assumptionsNote = assumption,
        isAiBacked = isAiActive,
      )
    }

    return scored
      .sortedByDescending { it.first }
      .take(6)
      .map { it.second }
  }

  private fun pickNextOpenDate(
    startKey: String,
    slot: MealSlotType,
    occupiedSlots: Set<Pair<String, MealSlotType>>,
  ): String {
    for (offset in 0..6) {
      val candidate = LocalDateHelper.plusDays(startKey, offset)
      if ((candidate to slot) !in occupiedSlots) return candidate
    }
    return startKey
  }
}
