package com.example.core.household

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.gateway.AiGateway
import com.example.core.data.RecipeCatalogSeed
import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdSuggestion
import com.example.core.model.HouseholdSuggestionType
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.MealPlanEntry
import com.example.core.model.Recipe
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.ShoppingListItem

/**
 * Generates explainable, approval-gated household kitchen intelligence suggestions.
 * Respects opted-in member allergy & strict dietary constraints collectively without exposing
 * private individual dietary profiles, and combines shared inventory, shopping, and meal plan signals.
 */
object HouseholdIntelligenceEngine {

  data class CombinedHouseholdSafetyProfile(
    val allergies: Set<AllergyOption>,
    val strictDiets: Set<DietaryTag>,
    val contributingMemberCount: Int,
  )

  fun combineSafeDietaryConstraints(
    household: Household,
    members: List<HouseholdMember>,
  ): CombinedHouseholdSafetyProfile {
    if (!household.shareMemberAllergiesSafely) {
      return CombinedHouseholdSafetyProfile(emptySet(), emptySet(), 0)
    }
    val optedIn = members.filter {
      it.membershipStatus == HouseholdMembershipStatus.ACTIVE && it.shareDietaryPreferences
    }
    val allergies = optedIn.flatMap { it.sharedAllergies }.toSet()
    val strict = optedIn.flatMap { it.sharedStrictDiets }.toSet()
    return CombinedHouseholdSafetyProfile(
      allergies = allergies,
      strictDiets = strict,
      contributingMemberCount = optedIn.size,
    )
  }

  fun isRecipeSafeForHousehold(
    recipe: Recipe,
    safetyProfile: CombinedHouseholdSafetyProfile,
  ): Boolean {
    if (safetyProfile.allergies.isEmpty() && safetyProfile.strictDiets.isEmpty()) return true
    val ingTokens = recipe.ingredients.flatMap { ing ->
      listOf(ing.name.lowercase(), ing.normalizedKey.lowercase()) + ing.allergenTags.map { it.lowercase() }
    }
    val allergyConflict = safetyProfile.allergies.any { allergy ->
      val key = allergy.name.lowercase()
      val terms = allergy.derivatives.map { it.lowercase() } + key
      ingTokens.any { token -> terms.any { term -> token.contains(term) } }
    }
    if (allergyConflict) return false

    val strictConflict = safetyProfile.strictDiets.any { tag ->
      when (tag) {
        DietaryTag.VEGAN -> DietaryTag.VEGAN !in recipe.dietaryTags
        DietaryTag.VEGETARIAN -> DietaryTag.VEGETARIAN !in recipe.dietaryTags && DietaryTag.VEGAN !in recipe.dietaryTags
        DietaryTag.GLUTEN_FREE -> DietaryTag.GLUTEN_FREE !in recipe.dietaryTags
        DietaryTag.HALAL -> DietaryTag.HALAL !in recipe.dietaryTags && ingTokens.any { it.contains("pork") || it.contains("bacon") || it.contains("wine") }
        else -> false
      }
    }
    return !strictConflict
  }

  fun buildSuggestions(
    household: Household,
    members: List<HouseholdMember>,
    sharedInventory: List<InventoryItem>,
    sharedShoppingItems: List<ShoppingListItem>,
    sharedMealPlans: List<MealPlanEntry>,
    recentActivity: List<HouseholdActivityEntry>,
    aiGateway: AiGateway? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<HouseholdSuggestion> {
    val activeSharedInventory = sharedInventory.filter { it.workspaceId == household.id && !it.isArchived }
    val invKeys = activeSharedInventory.map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }.toSet()
    val safety = combineSafeDietaryConstraints(household, members)
    val aiActive = aiGateway?.currentMode == AiOperatingMode.CONNECTED
    val suggestions = mutableListOf<HouseholdSuggestion>()

    // 1. Food waste reduction: soon-to-expire shared batches
    val threeDaysMs = nowMillis + 3 * 86_400_000L
    val expiringItems = activeSharedInventory.filter { item ->
      item.activeBatches.any { b ->
        (b.expiryDateMillis != null && b.expiryDateMillis <= threeDaysMs) ||
          b.freshnessStatus == InventoryFreshnessStatus.USE_SOON ||
          b.freshnessStatus == InventoryFreshnessStatus.POSSIBLE_SPOILAGE
      }
    }
    if (expiringItems.isNotEmpty()) {
      val names = expiringItems.take(3).joinToString(", ") { it.displayName }
      suggestions.add(
        HouseholdSuggestion(
          id = "hsug_waste_${household.id}",
          householdId = household.id,
          type = HouseholdSuggestionType.FOOD_WASTE_REDUCTION,
          title = "Use-First Shared Stock Alert",
          explanation = "$names in ${household.name}'s shared kitchen need priority use soon. Scheduling a shared meal reduces household waste.",
          actionLabel = "Plan Use-First Meal",
          relatedItemId = expiringItems.first().id,
          isAiBacked = aiActive,
          isEstimate = true,
          requiresApproval = true,
        ),
      )
    }

    // 2. Shared inventory meal suggestion respecting household allergies without exposing personal private diets
    val safeRecipes = RecipeCatalogSeed.recipes.filter { isRecipeSafeForHousehold(it, safety) }
    val bestRecipe = safeRecipes.maxByOrNull { r ->
      r.ingredients.count { !it.isOptional && IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in invKeys }
    }
    if (bestRecipe != null && activeSharedInventory.isNotEmpty()) {
      val matchedCount = bestRecipe.ingredients.count {
        !it.isOptional && IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in invKeys
      }
      val safetyNote = if (safety.allergies.isNotEmpty() || safety.strictDiets.isNotEmpty()) {
        " Cleared for ${safety.contributingMemberCount} opted-in household dietary safety profile(s)."
      } else ""
      suggestions.add(
        HouseholdSuggestion(
          id = "hsug_meal_${bestRecipe.id}",
          householdId = household.id,
          type = HouseholdSuggestionType.SHARED_INVENTORY_MEAL,
          title = "Shared Meal for ${household.defaultServings}: ${bestRecipe.title}",
          explanation = "Uses $matchedCount shared ingredient(s) currently in ${household.name}'s stock.$safetyNote",
          actionLabel = "Add to Shared Calendar",
          relatedRecipeId = bestRecipe.id,
          isAiBacked = aiActive,
          isEstimate = true,
          requiresApproval = true,
        ),
      )
    }

    // 3. Frequent / duplicate shopping consolidation
    val sharedUnchecked = sharedShoppingItems.filter { it.workspaceId == household.id && !it.isChecked }
    val duplicatesByKey = sharedUnchecked.groupBy { it.normalizedKey }.filter { it.value.size > 1 }
    if (duplicatesByKey.isNotEmpty()) {
      val dupNames = duplicatesByKey.values.take(2).joinToString(", ") { it.first().name }
      suggestions.add(
        HouseholdSuggestion(
          id = "hsug_shop_dup_${household.id}",
          householdId = household.id,
          type = HouseholdSuggestionType.PURCHASE_CONSOLIDATION,
          title = "Consolidate Overlapping Shopping Entries",
          explanation = "Multiple entries detected for $dupNames across shared lists. Review and merge before grocery checkout.",
          actionLabel = "Review Shopping Lists",
          isAiBacked = false,
          isEstimate = false,
          requiresApproval = true,
        ),
      )
    }

    // 4. Upcoming meal plan prep responsibilities
    val unassignedMeals = sharedMealPlans.filter {
      it.workspaceId == household.id && !it.isPrivatePersonal && it.assignedCookMemberId == null
    }
    if (unassignedMeals.isNotEmpty()) {
      suggestions.add(
        HouseholdSuggestion(
          id = "hsug_prep_${household.id}",
          householdId = household.id,
          type = HouseholdSuggestionType.UPCOMING_PREP,
          title = "${unassignedMeals.size} Shared Meal(s) Have No Assigned Cook",
          explanation = "Choose a cook or create a prep task explicitly so everyone in ${household.name} knows tonight's plan.",
          actionLabel = "Assign Responsibility",
          isAiBacked = false,
          isEstimate = false,
          requiresApproval = true,
        ),
      )
    }

    // 5. Inventory inconsistency or sync conflict hint
    val uncertainOrLow = activeSharedInventory.filter { item ->
      item.activeBatches.any { it.quantity == null } ||
        recentActivity.any { it.targetResourceId == item.id && it.title.contains("Conflict", ignoreCase = true) }
    }
    if (uncertainOrLow.isNotEmpty()) {
      suggestions.add(
        HouseholdSuggestion(
          id = "hsug_check_${household.id}",
          householdId = household.id,
          type = HouseholdSuggestionType.INVENTORY_INCONSISTENCY,
          title = "Verify Uncertain Shared Stock Quantities",
          explanation = "${uncertainOrLow.first().displayName} (and ${uncertainOrLow.size - 1} more) has unmeasured quantity or recent multi-member edits.",
          actionLabel = "Create Check Task",
          relatedItemId = uncertainOrLow.first().id,
          isAiBacked = false,
          isEstimate = true,
          requiresApproval = true,
        ),
      )
    }

    // Also inspect meal plan sync statuses for pending offline updates
    if (sharedMealPlans.any { it.workspaceId == household.id && it.syncStatus == ResourceSyncStatus.LOCAL_PENDING_SYNC } && suggestions.isEmpty()) {
      suggestions.add(
        HouseholdSuggestion(
          id = "hsug_sync_${household.id}",
          householdId = household.id,
          type = HouseholdSuggestionType.INVENTORY_INCONSISTENCY,
          title = "Offline Changes Queued for ${household.name}",
          explanation = "Shared edits are stored safely on this device and queued in the sync outbox until cloud collaboration is connected.",
          actionLabel = "Inspect Sync Queue",
          isAiBacked = false,
          isEstimate = false,
          requiresApproval = true,
        ),
      )
    }

    return suggestions
  }
}
