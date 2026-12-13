package com.example.core.intelligence

import com.example.core.inventory.FreshnessIntelligence
import com.example.core.model.CommandDomainCategory
import com.example.core.model.CommandShortcutSuggestion
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionStatus
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.ProactiveSuggestionFrequency
import com.example.core.model.ShoppingListItem
import com.example.core.model.UserPreferences
import com.example.core.navigation.ZestoryRoutes

/**
 * Generates grounded, dismissible command suggestions based strictly on real local kitchen state
 * (never invented urgencies or fake counts), honoring ProactiveSuggestionFrequency settings.
 */
object CommandSuggestionEngine {

  val exampleCommands: List<String> = listOf(
    "What can I cook with the ingredients in my kitchen?",
    "Show me food that expires soon.",
    "Add the missing ingredients from this recipe to my shopping list.",
    "Plan three vegetarian dinners for next week.",
    "Show my saved chicken recipes.",
    "Add these purchased items to my inventory.",
    "What should I use before it expires?",
    "Create a shopping list for my weekly meal plan.",
    "Show my unfinished cooking tasks.",
    "Find recipes that match my available ingredients and cooking preferences.",
  )

  fun buildSuggestions(
    inventoryItems: List<InventoryItem>,
    shoppingItems: List<ShoppingListItem>,
    mealPlans: List<MealPlanEntry>,
    cookingSessions: List<CookingSessionState>,
    preferences: UserPreferences,
    dismissedKeys: Set<String>,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<CommandShortcutSuggestion> {
    val freq = preferences.searchPrivacyPreferences.proactiveSuggestionFrequency
    if (freq == ProactiveSuggestionFrequency.OFF) return emptyList()

    val maxCount = when (freq) {
      ProactiveSuggestionFrequency.OFF -> 0
      ProactiveSuggestionFrequency.LOW -> 2
      ProactiveSuggestionFrequency.BALANCED -> 4
      ProactiveSuggestionFrequency.HIGH -> 6
    }

    val candidates = mutableListOf<CommandShortcutSuggestion>()

    val urgentItems = inventoryItems.filter { item ->
      !item.isArchived && item.activeBatches.any { b ->
        FreshnessIntelligence.evaluateBatchStatus(b, nowMillis) != InventoryFreshnessStatus.FRESH_LOOKING
      }
    }
    if (urgentItems.isNotEmpty()) {
      val names = urgentItems.take(2).joinToString(", ") { it.displayName }
      candidates.add(
        CommandShortcutSuggestion(
          id = "sug_expiring",
          dedupKey = "sug_expiring_${urgentItems.size}",
          title = "Use $names before expiry",
          subtitle = "${urgentItems.size} item(s) need freshness attention",
          commandText = "What should I use before it expires?",
          badgeLabel = "Expiring Soon",
          domain = CommandDomainCategory.FRESHNESS_WASTE,
          targetRoute = ZestoryRoutes.foodSafetyWorkspace("OVERVIEW"),
        ),
      )
    }

    val unfinishedSession = cookingSessions.firstOrNull {
      it.status == CookingSessionStatus.ACTIVE || it.status == CookingSessionStatus.PAUSED
    }
    if (unfinishedSession != null) {
      candidates.add(
        CommandShortcutSuggestion(
          id = "sug_resume_cook",
          dedupKey = "sug_resume_${unfinishedSession.sessionId}",
          title = "Resume ${unfinishedSession.recipeTitle}",
          subtitle = "Step ${unfinishedSession.currentStepIndex + 1} (${unfinishedSession.status.label})",
          commandText = "Show my unfinished cooking tasks.",
          badgeLabel = "Unfinished Cook",
          domain = CommandDomainCategory.COOKING_ASSISTANCE,
          targetRoute = ZestoryRoutes.guidedCooking(unfinishedSession.recipeId),
        ),
      )
    }

    val checkedShopCount = shoppingItems.count { it.isChecked && !it.isUnavailable }
    if (checkedShopCount > 0) {
      candidates.add(
        CommandShortcutSuggestion(
          id = "sug_receive_shop",
          dedupKey = "sug_receive_$checkedShopCount",
          title = "Move $checkedShopCount checked item(s) to Inventory",
          subtitle = "Confirm purchases before adding stock",
          commandText = "Add these purchased items to my inventory.",
          badgeLabel = "Receive Stock",
          domain = CommandDomainCategory.INVENTORY,
          targetRoute = ZestoryRoutes.INVENTORY_WORKSPACE,
        ),
      )
    }

    val plannedCount = mealPlans.count { it.status == MealPlanStatus.PLANNED && it.recipeId != null }
    if (plannedCount > 0) {
      candidates.add(
        CommandShortcutSuggestion(
          id = "sug_plan_shop",
          dedupKey = "sug_plan_shop_$plannedCount",
          title = "Build shopping list from $plannedCount meal(s)",
          subtitle = "Subtracts current inventory stock",
          commandText = "Create a shopping list for my weekly meal plan.",
          badgeLabel = "Meal Plan Sync",
          domain = CommandDomainCategory.SHOPPING_LIST,
          targetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
        ),
      )
    }

    if (inventoryItems.isNotEmpty()) {
      candidates.add(
        CommandShortcutSuggestion(
          id = "sug_cook_inv",
          dedupKey = "sug_cook_inv_${inventoryItems.size}",
          title = "Cook with ${inventoryItems.size} kitchen item(s)",
          subtitle = "Matches your preferences & dietary safety rules",
          commandText = "Find recipes that match my available ingredients and cooking preferences.",
          badgeLabel = "Cook Now",
          domain = CommandDomainCategory.RECIPE_DISCOVERY,
          targetRoute = ZestoryRoutes.DISCOVER,
        ),
      )
    } else {
      candidates.add(
        CommandShortcutSuggestion(
          id = "sug_plan_veg",
          dedupKey = "sug_plan_veg",
          title = "Plan 3 vegetarian dinners for next week",
          subtitle = "Schedules balanced meals with one-tap undo",
          commandText = "Plan three vegetarian dinners for next week.",
          badgeLabel = "Quick Plan",
          domain = CommandDomainCategory.MEAL_PLANNING,
          targetRoute = ZestoryRoutes.planningWorkspace("MEAL_PLAN"),
        ),
      )
    }

    return candidates
      .filter { it.dedupKey !in dismissedKeys }
      .take(maxCount)
  }
}
