package com.example.core.intelligence

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.model.CommandClarificationOption
import com.example.core.model.CommandClarificationQuestion
import com.example.core.model.CommandDomainCategory
import com.example.core.model.CommandIntentType
import com.example.core.model.CommandInterpretation
import com.example.core.model.CommandRiskLevel
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CrossFeatureWorkflowRequest
import com.example.core.model.CrossFeatureWorkflowType
import com.example.core.model.DietaryTag
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenPermission
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.Recipe
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.UserPreferences
import com.example.core.model.WorkflowExecutionRecord
import com.example.core.navigation.ZestoryRoutes
import java.util.UUID

data class CommandExecutionContext(
  val recipes: List<Recipe>,
  val savedRecipeIds: Set<String>,
  val inventoryItems: List<InventoryItem>,
  val shoppingLists: List<ShoppingListGroup>,
  val shoppingItems: List<ShoppingListItem>,
  val mealPlans: List<MealPlanEntry>,
  val activeWorkflows: List<WorkflowExecutionRecord> = emptyList(),
  val userPreferences: UserPreferences,
  val activeWorkspaceId: String? = null,
  val activeHousehold: Household? = null,
  val currentMember: HouseholdMember? = null,
  val activeRecipeId: String? = null,
  val nowMillis: Long = System.currentTimeMillis(),
  val resolvedParams: Map<String, String> = emptyMap(),
  val aiCommandPlan: KitchenCommandPlan? = null,
)

/**
 * Deterministic natural-language command parser + risk/permission policy evaluator.
 * Handles all 12 kitchen domains locally without requiring external API credentials,
 * while accepting optional validated AI Command Plan enrichments when a provider is configured.
 */
object NaturalLanguageCommandEngine {

  fun interpret(
    rawCommand: String,
    context: CommandExecutionContext,
  ): CommandInterpretation {
    val clean = rawCommand.trim()
    val lower = clean.lowercase()
    val cmdId = "cmd_${UUID.randomUUID().toString().take(8)}"

    val activeRecipe = context.resolvedParams["recipeId"]?.let { id ->
      context.recipes.firstOrNull { it.id == id }
    } ?: context.activeRecipeId?.let { id ->
      context.recipes.firstOrNull { it.id == id }
    } ?: context.recipes.firstOrNull { r ->
      r.title.length >= 5 && lower.contains(r.title.lowercase())
    }

    val activeLists = context.shoppingLists.filter { !it.isArchived }
    val selectedListId = context.resolvedParams["shoppingListId"]
      ?: activeLists.firstOrNull { lower.contains(it.name.lowercase()) }?.id
      ?: activeLists.firstOrNull()?.id
      ?: "list_weekly"
    val selectedListName = activeLists.firstOrNull { it.id == selectedListId }?.name ?: "Weekly Groceries"

    // 1. Destructive / Bulk High-Risk commands
    if ((lower.contains("delete all") || lower.contains("clear all") || lower.contains("remove all") || lower.contains("wipe")) &&
      (lower.contains("shopping") || lower.contains("completed") || lower.contains("history") || lower.contains("tasks"))
    ) {
      val perm = checkWorkspacePermission(context, KitchenPermission.EDIT_SHOPPING)
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.BULK_CLEAR_COMPLETED,
        domain = CommandDomainCategory.SHOPPING_LIST,
        targetSummary = "Bulk cleanup of completed items ($selectedListName)",
        actionDescription = "Removes checked/completed items from '$selectedListName'.",
        riskLevel = CommandRiskLevel.HIGH,
        extractedParams = mapOf("shoppingListId" to selectedListId),
        permissionRequired = if (context.activeWorkspaceId != null) KitchenPermission.EDIT_SHOPPING else null,
        permissionAllowed = perm.first,
        permissionBlockReason = perm.second,
        expectedResultSummary = "Checked items will be permanently removed after explicit confirmation.",
        workflowRequest = CrossFeatureWorkflowRequest(
          workflowType = CrossFeatureWorkflowType.NATURAL_LANGUAGE_COMMAND,
          title = "Bulk Clear Completed Items",
          summary = "Clear checked items in '$selectedListName'",
          riskLevel = CommandRiskLevel.HIGH,
          shoppingListId = selectedListId,
          workspaceId = context.activeWorkspaceId,
          sourceCommandText = clean,
          requiresConfirmation = true,
        ),
        aiEnhanced = context.aiCommandPlan != null,
      )
    }

    // 2. "Add the missing ingredients from this recipe to my shopping list"
    if ((lower.contains("missing") && (lower.contains("ingredient") || lower.contains("recipe")) && lower.contains("shop")) ||
      (lower.contains("add") && lower.contains("from") && lower.contains("recipe") && lower.contains("list"))
    ) {
      val missingQuestions = mutableListOf<CommandClarificationQuestion>()
      if (activeRecipe == null) {
        val candidates = context.recipes.take(5)
        missingQuestions.add(
          CommandClarificationQuestion(
            id = "q_recipe",
            parameterKey = "recipeId",
            prompt = "Which recipe's missing ingredients should be added?",
            options = candidates.map { r ->
              val missingCount = InventoryRecipeBridge.compareRecipeAgainstInventory(
                recipe = r,
                inventory = context.inventoryItems,
                targetServings = r.defaultServings,
              ).count { it.matchStatus == RecipeIngredientStockMatch.MISSING || it.matchStatus == RecipeIngredientStockMatch.INSUFFICIENT_QUANTITY }
              CommandClarificationOption(
                label = r.title,
                value = r.id,
                detail = "$missingCount missing item(s)",
              )
            },
          ),
        )
      }
      if (activeLists.size > 1 && context.resolvedParams["shoppingListId"] == null &&
        activeLists.none { lower.contains(it.name.lowercase()) }
      ) {
        missingQuestions.add(
          CommandClarificationQuestion(
            id = "q_list",
            parameterKey = "shoppingListId",
            prompt = "Which shopping list should receive the ingredients?",
            options = activeLists.take(5).map { l ->
              CommandClarificationOption(l.name, l.id, "${l.itemCount} existing item(s)")
            },
          ),
        )
      }

      val perm = checkWorkspacePermission(context, KitchenPermission.EDIT_SHOPPING)
      val dup = checkDuplicateWorkflow(context, CrossFeatureWorkflowType.RECIPE_TO_SHOPPING, activeRecipe?.id)

      val req = activeRecipe?.let { recipe ->
        CrossFeatureWorkflowRequest(
          workflowType = CrossFeatureWorkflowType.RECIPE_TO_SHOPPING,
          title = "Add Missing Ingredients: ${recipe.title}",
          summary = "Subtract kitchen inventory and add missing ingredients from '${recipe.title}' to '$selectedListName'.",
          riskLevel = CommandRiskLevel.MEDIUM,
          recipeId = recipe.id,
          shoppingListId = selectedListId,
          workspaceId = context.activeWorkspaceId,
          sourceCommandText = clean,
          requiresConfirmation = true,
        )
      }

      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.ADD_MISSING_RECIPE_INGREDIENTS_TO_SHOPPING,
        domain = CommandDomainCategory.SHOPPING_LIST,
        targetSummary = activeRecipe?.let { "${it.title} → $selectedListName" } ?: "Select a recipe & shopping list",
        actionDescription = "Compares recipe ingredients against active inventory batches and adds only missing items.",
        riskLevel = CommandRiskLevel.MEDIUM,
        extractedParams = buildMap {
          activeRecipe?.let { put("recipeId", it.id) }
          put("shoppingListId", selectedListId)
        },
        missingParameters = missingQuestions,
        permissionRequired = if (context.activeWorkspaceId != null) KitchenPermission.EDIT_SHOPPING else null,
        permissionAllowed = perm.first,
        permissionBlockReason = perm.second,
        expectedResultSummary = activeRecipe?.let { "Adds missing items for '${it.title}' into '$selectedListName'." }
          ?: "Select a recipe to preview exact missing items.",
        navigationRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
        workflowRequest = req,
        duplicateWarning = dup,
      )
    }

    // 3. "Create a shopping list for my weekly meal plan"
    if (lower.contains("shopping list") && (lower.contains("meal plan") || lower.contains("weekly plan") || lower.contains("planned meal"))) {
      val plannedMeals = context.mealPlans.filter { it.status == MealPlanStatus.PLANNED && it.recipeId != null }
      val perm = checkWorkspacePermission(context, KitchenPermission.EDIT_SHOPPING)
      val dup = checkDuplicateWorkflow(context, CrossFeatureWorkflowType.MEAL_PLAN_TO_SHOPPING, null)
      val questions = if (plannedMeals.isEmpty()) {
        listOf(
          CommandClarificationQuestion(
            id = "q_no_meals",
            parameterKey = "planFirst",
            prompt = "No planned meals found yet. Would you like to auto-plan 3 meals first or open Meal Planner?",
            options = listOf(
              CommandClarificationOption("Auto-plan 3 dinners & build list", "AUTO_PLAN", "Uses safe recipes matching preferences"),
            ),
          ),
        )
      } else emptyList()

      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.CREATE_SHOPPING_LIST_FOR_MEAL_PLAN,
        domain = CommandDomainCategory.SHOPPING_LIST,
        targetSummary = "Weekly Meal Plan (${plannedMeals.size} meal(s)) → Shopping List",
        actionDescription = "Aggregates required ingredients from scheduled meals, subtracts usable inventory, and adds shortfalls.",
        riskLevel = CommandRiskLevel.MEDIUM,
        extractedParams = buildMap {
          put("shoppingListId", selectedListId)
          context.resolvedParams["planFirst"]?.let { put("planFirst", it) }
        },
        missingParameters = if (context.resolvedParams["planFirst"] == null) questions else emptyList(),
        permissionRequired = if (context.activeWorkspaceId != null) KitchenPermission.EDIT_SHOPPING else null,
        permissionAllowed = perm.first,
        permissionBlockReason = perm.second,
        expectedResultSummary = "Creates consolidated shopping items in '$selectedListName' for ${plannedMeals.size} planned meal(s).",
        navigationRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
        workflowRequest = CrossFeatureWorkflowRequest(
          workflowType = CrossFeatureWorkflowType.MEAL_PLAN_TO_SHOPPING,
          title = "Meal Plan → Shopping List",
          summary = "Generate shopping items for weekly meal plan into '$selectedListName'.",
          riskLevel = CommandRiskLevel.MEDIUM,
          shoppingListId = selectedListId,
          workspaceId = context.activeWorkspaceId,
          sourceCommandText = clean,
          requiresConfirmation = true,
        ),
        duplicateWarning = dup,
      )
    }

    // 4. "Add these purchased items to my inventory"
    if ((lower.contains("purchased") || lower.contains("bought") || lower.contains("groceries") || lower.contains("checkout")) &&
      lower.contains("inventory")
    ) {
      val checkedItems = context.shoppingItems.filter { it.isChecked && !it.isUnavailable }
      val allUnarchivedItems = context.shoppingItems.filter { !it.isUnavailable }
      val perm = checkWorkspacePermission(context, KitchenPermission.EDIT_INVENTORY)
      val dup = checkDuplicateWorkflow(context, CrossFeatureWorkflowType.SHOPPING_TO_INVENTORY, null)

      val confirmedIdsParam = context.resolvedParams["confirmedItemIds"]
      val selectedItemIds = when {
        !confirmedIdsParam.isNullOrBlank() -> confirmedIdsParam.split(",").filter { it.isNotBlank() }
        checkedItems.isNotEmpty() -> checkedItems.map { it.id }
        else -> emptyList()
      }

      val questions = mutableListOf<CommandClarificationQuestion>()
      if (selectedItemIds.isEmpty()) {
        val candidatePool = allUnarchivedItems.take(6)
        if (candidatePool.isNotEmpty()) {
          questions.add(
            CommandClarificationQuestion(
              id = "q_purchase_confirm",
              parameterKey = "confirmedItemIds",
              prompt = "Checking an item doesn't mean it was bought yet. Select which item(s) you purchased:",
              options = listOf(
                CommandClarificationOption(
                  label = "Confirm top ${candidatePool.size} shopping item(s) as purchased",
                  value = candidatePool.joinToString(",") { it.id },
                  detail = candidatePool.joinToString(", ") { it.name },
                ),
              ) + candidatePool.take(4).map { item ->
                CommandClarificationOption(
                  label = "Only ${item.name}",
                  value = item.id,
                  detail = item.quantity.ifBlank { "1 unit" },
                )
              },
            ),
          )
        }
      }

      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.ADD_PURCHASED_TO_INVENTORY,
        domain = CommandDomainCategory.INVENTORY,
        targetSummary = "${selectedItemIds.size} purchased item(s) → Kitchen Inventory",
        actionDescription = "Records purchase batch verification & creates inventory batches in Kitchen Inventory.",
        riskLevel = CommandRiskLevel.MEDIUM,
        extractedParams = buildMap {
          if (selectedItemIds.isNotEmpty()) put("confirmedItemIds", selectedItemIds.joinToString(","))
        },
        missingParameters = questions,
        permissionRequired = if (context.activeWorkspaceId != null) KitchenPermission.EDIT_INVENTORY else null,
        permissionAllowed = perm.first,
        permissionBlockReason = perm.second,
        expectedResultSummary = if (selectedItemIds.isNotEmpty()) {
          "Adds ${selectedItemIds.size} confirmed purchased item(s) to inventory."
        } else {
          "No checked items found yet — confirm purchased items to proceed."
        },
        navigationRoute = ZestoryRoutes.INVENTORY_WORKSPACE,
        workflowRequest = if (selectedItemIds.isNotEmpty()) {
          CrossFeatureWorkflowRequest(
            workflowType = CrossFeatureWorkflowType.SHOPPING_TO_INVENTORY,
            title = "Receive Purchased Groceries → Inventory",
            summary = "Add ${selectedItemIds.size} confirmed purchased item(s) to inventory batches.",
            riskLevel = CommandRiskLevel.MEDIUM,
            shoppingItemIds = selectedItemIds,
            shoppingListId = selectedListId,
            workspaceId = context.activeWorkspaceId,
            sourceCommandText = clean,
            requiresConfirmation = true,
          )
        } else null,
        duplicateWarning = dup,
      )
    }

    // 5. "Plan three vegetarian dinners for next week"
    if (lower.contains("plan") && (lower.contains("dinner") || lower.contains("meal") || lower.contains("lunch") || lower.contains("breakfast"))) {
      val count = extractMealCount(lower) ?: 3
      val dietTag = when {
        lower.contains("vegan") -> DietaryTag.VEGAN
        lower.contains("vegetarian") || lower.contains("veggie") -> DietaryTag.VEGETARIAN
        lower.contains("keto") -> DietaryTag.KETO
        lower.contains("healthy") -> DietaryTag.HEALTHY
        lower.contains("halal") -> DietaryTag.HALAL
        lower.contains("gluten") -> DietaryTag.GLUTEN_FREE
        lower.contains("pescatarian") -> DietaryTag.PESCATARIAN
        else -> null
      }
      val startDate = context.resolvedParams["dateKey"] ?: if (lower.contains("next week")) {
        LocalDateHelper.plusDays(LocalDateHelper.todayKey(context.nowMillis), 7)
      } else {
        LocalDateHelper.todayKey(context.nowMillis)
      }
      val perm = checkWorkspacePermission(context, KitchenPermission.EDIT_MEAL_PLAN)
      val dup = checkDuplicateWorkflow(context, CrossFeatureWorkflowType.INVENTORY_TO_MEAL_PLANNING, dietTag?.name)

      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.PLAN_MEALS_BY_CRITERIA,
        domain = CommandDomainCategory.MEAL_PLANNING,
        targetSummary = "$count ${dietTag?.label ?: "Balanced"} dinner(s) starting $startDate",
        actionDescription = "Selects safe recipes respecting allergies & preferences and schedules them into Meal Planner.",
        riskLevel = CommandRiskLevel.MEDIUM,
        extractedParams = buildMap {
          put("mealCount", count.toString())
          put("dateKey", startDate)
          dietTag?.let { put("dietaryTag", it.name) }
        },
        permissionRequired = if (context.activeWorkspaceId != null) KitchenPermission.EDIT_MEAL_PLAN else null,
        permissionAllowed = perm.first,
        permissionBlockReason = perm.second,
        expectedResultSummary = "Schedules $count dinner entries starting $startDate with undo/rollback support.",
        navigationRoute = ZestoryRoutes.planningWorkspace("MEAL_PLAN"),
        workflowRequest = CrossFeatureWorkflowRequest(
          workflowType = CrossFeatureWorkflowType.INVENTORY_TO_MEAL_PLANNING,
          title = "Plan $count ${dietTag?.label ?: ""} Dinner(s)",
          summary = "Schedule $count allergy-safe meal(s) starting $startDate.",
          riskLevel = CommandRiskLevel.MEDIUM,
          dateKey = startDate,
          mealCount = count,
          dietaryTagName = dietTag?.name,
          workspaceId = context.activeWorkspaceId,
          sourceCommandText = clean,
          requiresConfirmation = true,
          rollbackSupported = true,
        ),
        duplicateWarning = dup,
        rollbackSupported = true,
        rollbackSummary = "Scheduled meal plan entries can be rolled back from Workflow Monitor.",
      )
    }

    // 6. "Show me food that expires soon" / "What should I use before it expires?"
    if (lower.contains("expir") || lower.contains("spoil") || lower.contains("use before") || lower.contains("use first")) {
      val useFirstMode = lower.contains("what should i use") || lower.contains("use before") || lower.contains("cook") || lower.contains("use first")
      val urgentCount = context.inventoryItems.count { item ->
        item.activeBatches.any {
          FreshnessIntelligence.evaluateBatchStatus(it, context.nowMillis) != InventoryFreshnessStatus.FRESH_LOOKING
        }
      }
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = if (useFirstMode) CommandIntentType.USE_FIRST_RECOMMENDATION else CommandIntentType.SHOW_EXPIRING_SOON,
        domain = CommandDomainCategory.FRESHNESS_WASTE,
        targetSummary = "$urgentCount item(s) needing freshness attention",
        actionDescription = if (useFirstMode) {
          "Surfaces soon-to-expire stock, recommends Use-First recipes, and prepares a waste-prevention plan."
        } else {
          "Filters inventory batches and leftovers by urgency & expiry confidence."
        },
        riskLevel = CommandRiskLevel.LOW,
        expectedResultSummary = "Displays expiring batches with date-confidence labels and safe Use-First actions.",
        navigationRoute = ZestoryRoutes.foodSafetyWorkspace("OVERVIEW"),
        workflowRequest = if (urgentCount > 0 && useFirstMode) {
          CrossFeatureWorkflowRequest(
            workflowType = CrossFeatureWorkflowType.FRESHNESS_TO_WASTE_PREVENTION,
            title = "Use-First Waste Prevention Workflow",
            summary = "Prioritize $urgentCount urgent ingredient(s) and schedule a Use-First cooking reminder.",
            riskLevel = CommandRiskLevel.MEDIUM,
            workspaceId = context.activeWorkspaceId,
            sourceCommandText = clean,
            requiresConfirmation = true,
            rollbackSupported = true,
          )
        } else null,
      )
    }

    // 7. "What can I cook with the ingredients in my kitchen?" / "Find recipes that match my available ingredients and cooking preferences."
    if ((lower.contains("cook") || lower.contains("find recipes") || lower.contains("recipes")) &&
      (lower.contains("kitchen") || lower.contains("ingredients") || lower.contains("have") || lower.contains("preferences") || lower.contains("pantry"))
    ) {
      val matchPrefs = lower.contains("preference")
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = if (matchPrefs) CommandIntentType.FIND_RECIPES_PREF_MATCH else CommandIntentType.COOK_FROM_INVENTORY,
        domain = CommandDomainCategory.RECIPE_DISCOVERY,
        targetSummary = "Kitchen Inventory (${context.inventoryItems.size} item(s)) → Safe Recipes",
        actionDescription = "Matches inventory stock against recipes, applying your dietary, allergy & time preferences.",
        riskLevel = CommandRiskLevel.LOW,
        expectedResultSummary = "Ranks recipes by verified ingredient availability and personalization profile.",
        navigationRoute = ZestoryRoutes.DISCOVER,
        workflowRequest = CrossFeatureWorkflowRequest(
          workflowType = CrossFeatureWorkflowType.INVENTORY_TO_RECIPE,
          title = "Kitchen Inventory → Recipe Matches",
          summary = "Analyze ${context.inventoryItems.size} inventory item(s) and compute top safe recipes.",
          riskLevel = CommandRiskLevel.LOW,
          workspaceId = context.activeWorkspaceId,
          sourceCommandText = clean,
          requiresConfirmation = false,
        ),
      )
    }

    // 8. "Show my saved chicken recipes" / saved filters
    if (lower.contains("saved") && (lower.contains("recipe") || lower.contains("chicken") || lower.contains("dish"))) {
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.SHOW_SAVED_RECIPES_FILTER,
        domain = CommandDomainCategory.RECIPE_DISCOVERY,
        targetSummary = "Saved Recipes (${context.savedRecipeIds.size}) matching '$clean'",
        actionDescription = "Searches inside your saved recipe library and custom collections.",
        riskLevel = CommandRiskLevel.LOW,
        expectedResultSummary = "Filters saved recipes safely without modifying records.",
        navigationRoute = ZestoryRoutes.SAVED,
      )
    }

    // 9. "Show my unfinished cooking tasks"
    if (lower.contains("unfinished") || lower.contains("pending cooking") || lower.contains("active cooking") || lower.contains("cooking task")) {
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.SHOW_UNFINISHED_COOKING,
        domain = CommandDomainCategory.COOKING_ASSISTANCE,
        targetSummary = "Unfinished cooking sessions, timers & kitchen tasks",
        actionDescription = "Lists paused/active cooking sessions, running timers, and incomplete kitchen tasks.",
        riskLevel = CommandRiskLevel.LOW,
        expectedResultSummary = "Lets you resume guided cooking or complete pending tasks in one tap.",
      )
    }

    // 10. Create recipe in Studio
    if ((lower.contains("create") || lower.contains("generate") || lower.contains("invent")) && lower.contains("recipe")) {
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.CREATE_RECIPE_IN_STUDIO,
        domain = CommandDomainCategory.RECIPE_CREATION,
        targetSummary = "AI Recipe Creation Studio",
        actionDescription = "Opens Zestory AI Recipe Creation Studio with local/configurable generation & safety verification.",
        riskLevel = CommandRiskLevel.LOW,
        expectedResultSummary = "Navigates directly to AI Recipe Creation Studio.",
        navigationRoute = ZestoryRoutes.RECIPE_STUDIO,
      )
    }

    // 11. Household Task Assignment (permission checked)
    if ((lower.contains("household") || lower.contains("assign")) && lower.contains("task")) {
      val perm = checkWorkspacePermission(context, KitchenPermission.ASSIGN_TASKS)
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.CREATE_HOUSEHOLD_TASK,
        domain = CommandDomainCategory.HOUSEHOLD,
        targetSummary = "Household Kitchen Task",
        actionDescription = "Creates a shared responsibility task in the active kitchen workspace.",
        riskLevel = CommandRiskLevel.MEDIUM,
        permissionRequired = if (context.activeWorkspaceId != null) KitchenPermission.ASSIGN_TASKS else null,
        permissionAllowed = perm.first,
        permissionBlockReason = perm.second,
        expectedResultSummary = "Adds task to Calendar & Household feed.",
        navigationRoute = ZestoryRoutes.householdWorkspace("TASKS"),
        workflowRequest = CrossFeatureWorkflowRequest(
          workflowType = CrossFeatureWorkflowType.HOUSEHOLD_TO_TASKS,
          title = "Create Household Kitchen Task",
          summary = clean,
          riskLevel = CommandRiskLevel.MEDIUM,
          taskTitle = clean.removePrefix("assign task").trim().ifBlank { "Shared Kitchen Prep" },
          workspaceId = context.activeWorkspaceId,
          sourceCommandText = clean,
          requiresConfirmation = true,
          rollbackSupported = true,
        ),
        rollbackSupported = true,
      )
    }

    // 12. Direct Navigation Commands
    val navRoute = detectNavigationRoute(lower)
    if (navRoute != null && (lower.startsWith("open ") || lower.startsWith("go to ") || lower.startsWith("show ") || lower.startsWith("view "))) {
      return CommandInterpretation(
        commandId = cmdId,
        rawQuery = clean,
        intent = CommandIntentType.NAVIGATE_SCREEN,
        domain = navRoute.second,
        targetSummary = navRoute.third,
        actionDescription = "Opens ${navRoute.third}.",
        riskLevel = CommandRiskLevel.LOW,
        expectedResultSummary = "Navigates immediately.",
        navigationRoute = navRoute.first,
      )
    }

    // Default: Universal Search across all domains
    return CommandInterpretation(
      commandId = cmdId,
      rawQuery = clean,
      intent = CommandIntentType.SEARCH_ALL_DOMAINS,
      domain = CommandDomainCategory.SEARCH_DISCOVERY,
      targetSummary = if (clean.isBlank()) "All Zestory Domains" else "Universal Search: '$clean'",
      actionDescription = "Searches across recipes, inventory, shopping lists, meal plans, tasks, and cooking history.",
      riskLevel = CommandRiskLevel.LOW,
      expectedResultSummary = "Ranked cross-domain results with safe contextual actions.",
    )
  }

  private fun checkWorkspacePermission(
    context: CommandExecutionContext,
    permission: KitchenPermission,
  ): Pair<Boolean, String?> {
    val ws = context.activeWorkspaceId ?: return true to null
    val hh = context.activeHousehold ?: return false to "Active household '$ws' not found."
    val check = HouseholdPermissionEngine.checkPermission(context.currentMember, hh, permission)
    return check.allowed to (if (check.allowed) null else check.reason)
  }

  private fun checkDuplicateWorkflow(
    context: CommandExecutionContext,
    type: CrossFeatureWorkflowType,
    entityHint: String?,
  ): String? {
    val activeDup = context.activeWorkflows.firstOrNull { wf ->
      !wf.status.isTerminal && wf.workflowType == type &&
        (entityHint == null || wf.requestPayloadJson.contains(entityHint, ignoreCase = true) || wf.summary.contains(entityHint, ignoreCase = true))
    }
    return activeDup?.let { "Similar workflow '${it.title}' is currently ${it.status.label}." }
  }

  private fun extractMealCount(lower: String): Int? {
    val wordMap = mapOf(
      "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
    )
    wordMap.forEach { (w, n) ->
      if (Regex("\\b$w\\b").containsMatchIn(lower)) return n
    }
    return Regex("\\b([1-7])\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
  }

  private fun detectNavigationRoute(lower: String): Triple<String, CommandDomainCategory, String>? = when {
    lower.contains("analytics") || lower.contains("report") -> Triple(ZestoryRoutes.KITCHEN_ANALYTICS, CommandDomainCategory.DATA_MANAGEMENT, "Kitchen Analytics Hub")
    lower.contains("assistant") -> Triple(ZestoryRoutes.KITCHEN_ASSISTANT, CommandDomainCategory.COOKING_ASSISTANCE, "Kitchen Intelligence Assistant")
    lower.contains("backup") || lower.contains("restore") -> Triple(ZestoryRoutes.BACKUP_AND_RESTORE, CommandDomainCategory.DATA_MANAGEMENT, "Backup & Restore")
    lower.contains("sync") || lower.contains("data management") -> Triple(ZestoryRoutes.SYNC_AND_DATA, CommandDomainCategory.DATA_MANAGEMENT, "Sync & Data Health")
    lower.contains("export") || lower.contains("import") -> Triple(ZestoryRoutes.DATA_EXPORT_IMPORT, CommandDomainCategory.DATA_MANAGEMENT, "Export & Import")
    lower.contains("personaliz") || lower.contains("preferences") -> Triple(ZestoryRoutes.PERSONALIZATION_HUB, CommandDomainCategory.NAVIGATION, "Personalization Hub")
    lower.contains("inventory") || lower.contains("pantry") || lower.contains("fridge") -> Triple(ZestoryRoutes.INVENTORY_WORKSPACE, CommandDomainCategory.INVENTORY, "Kitchen Inventory")
    lower.contains("food safety") || lower.contains("freshness") -> Triple(ZestoryRoutes.foodSafetyWorkspace("OVERVIEW"), CommandDomainCategory.FRESHNESS_WASTE, "Food Safety & Freshness")
    lower.contains("calendar") || lower.contains("task") -> Triple(ZestoryRoutes.planningWorkspace("CALENDAR"), CommandDomainCategory.CALENDAR, "Kitchen Calendar & Tasks")
    lower.contains("meal plan") || lower.contains("planner") -> Triple(ZestoryRoutes.planningWorkspace("MEAL_PLAN"), CommandDomainCategory.MEAL_PLANNING, "Meal Planner")
    lower.contains("shopping") -> Triple(ZestoryRoutes.planningWorkspace("SHOPPING"), CommandDomainCategory.SHOPPING_LIST, "Shopping Lists")
    lower.contains("household") || lower.contains("family") -> Triple(ZestoryRoutes.householdWorkspace("OVERVIEW"), CommandDomainCategory.HOUSEHOLD, "Household Hub")
    lower.contains("studio") -> Triple(ZestoryRoutes.RECIPE_STUDIO, CommandDomainCategory.RECIPE_CREATION, "AI Recipe Studio")
    lower.contains("scan") -> Triple(ZestoryRoutes.SCAN, CommandDomainCategory.INVENTORY, "Ingredient Scanner")
    lower.contains("discover") -> Triple(ZestoryRoutes.DISCOVER, CommandDomainCategory.RECIPE_DISCOVERY, "Discover Recipes")
    lower.contains("saved") -> Triple(ZestoryRoutes.SAVED, CommandDomainCategory.RECIPE_DISCOVERY, "Saved & Collections")
    else -> null
  }
}
