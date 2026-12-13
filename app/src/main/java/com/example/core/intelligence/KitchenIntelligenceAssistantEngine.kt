package com.example.core.intelligence

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiResult
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.RestockingAndWasteEngine
import com.example.core.model.AllergyOption
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.AssistantActionKind
import com.example.core.model.AssistantActionPreview
import com.example.core.model.AssistantChatMessage
import com.example.core.model.DietaryTag
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation
import com.example.core.model.UnifiedKitchenAnalyticsSnapshot
import com.example.core.navigation.ZestoryRoutes
import com.example.core.safety.FoodFreshnessAssessmentEngine
import java.util.UUID

/**
 * Assistant for Kitchen Intelligence & Natural-Language Q&A.
 * Enforces:
 * - Authorized workspace & permission boundaries
 * - Allergy & strict diet safety filtering
 * - Separation of Verified Facts vs Calculated Estimates vs AI Provider status
 * - Clarification prompts on ambiguous input
 * - Explicit preview & user confirmation before any state-changing action
 */
object KitchenIntelligenceAssistantEngine {

  val suggestedQueries: List<String> = listOf(
    "What can I cook tonight with items expiring soon?",
    "Which ingredients are we wasting most this month?",
    "What should we buy before this weekend?",
    "How much did we spend on groceries recently?",
    "What tasks or meals are planned this week?",
    "Why did my inventory change recently?",
  )

  suspend fun answerQuery(
    query: String,
    snapshot: UnifiedKitchenAnalyticsSnapshot,
    inventory: List<InventoryItem>,
    storageLocations: List<StorageLocation>,
    events: List<InventoryEventRecord>,
    purchases: List<PurchaseRecord>,
    recipes: List<Recipe>,
    shoppingItems: List<ShoppingListItem>,
    mealPlanEntries: List<MealPlanEntry>,
    tasks: List<KitchenTask>,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    currencySymbol: String,
    aiGateway: AiGateway? = null,
    nowMs: Long = System.currentTimeMillis(),
  ): AssistantChatMessage {
    val clean = query.trim()
    val lower = clean.lowercase()
    val msgId = "ast_${UUID.randomUUID().toString().take(8)}"

    val isHousehold = activeHousehold != null
    val canViewInventory = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_INVENTORY).allowed
    val canViewShopping = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_SHOPPING).allowed
    val canViewMealPlan = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_MEAL_PLAN).allowed
    val canViewTasks = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_TASKS).allowed

    // 1. Check explicit state-changing "add ... to shopping list" request (Preview + Confirmation required)
    if (lower.startsWith("add ") && (lower.contains("shopping") || lower.contains("list") || lower.contains("buy"))) {
      val extractedName = clean
        .removePrefix("add ")
        .removePrefix("Add ")
        .substringBefore(" to shopping")
        .substringBefore(" to the shopping")
        .substringBefore(" to list")
        .trim()

      if (extractedName.isBlank() || extractedName.length < 2) {
        return AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = "Which ingredient would you like to add to your shopping list?",
          clarificationPrompt = "Try phrasing like: \"Add Milk to shopping list\" or \"Add 2 kg Potatoes to shopping list\".",
          sourcesUsed = listOf("Shopping intent parser"),
        )
      }

      val canEditShopping = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.EDIT_SHOPPING).allowed
      if (!canEditShopping) {
        return AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = "Your current household role (${currentMember?.role?.label ?: "Member"}) does not allow modifying shared shopping lists.",
          sourcesUsed = listOf("HouseholdPermissionEngine"),
          safetyNotes = listOf("Action blocked by KitchenPermission.EDIT_SHOPPING."),
        )
      }

      val safetyCheck = SafetyValidationEngine.validateCandidateIngredient(extractedName, allergies, strictDietaryTags)
      val safetyWarnings = buildList {
        if (safetyCheck.verdict == SafetyVerdict.BLOCKED) {
          addAll(safetyCheck.allergyConflicts)
          addAll(safetyCheck.strictDietViolations)
        }
      }

      val preview = AssistantActionPreview(
        id = "act_${UUID.randomUUID().toString().take(8)}",
        title = "Add \"$extractedName\" to Shopping List",
        description = if (safetyWarnings.isNotEmpty()) {
          "Note: Conflicts with your allergy/dietary profile (${safetyWarnings.joinToString("; ")}). Review before confirming."
        } else {
          "Preview adding \"$extractedName\" to your default shopping list (${snapshot.activeWorkspaceName})."
        },
        targetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
        actionKind = AssistantActionKind.ADD_SHOPPING_ITEM_CONFIRMED,
        payloadItemName = extractedName,
        payloadQty = "1",
        stateChangeSummary = "Inserts or merges \"$extractedName\" in active shopping list only after you tap Confirm.",
        requiresConfirmation = true,
      )

      return AssistantChatMessage(
        id = msgId,
        isUser = false,
        text = "I prepared a preview to add \"$extractedName\" to your shopping list. Confirm below if you want to apply this change.",
        sourcesUsed = listOf("ShoppingRepository preview", "SafetyValidationEngine"),
        distinctionTags = listOf("Confirmation Required"),
        safetyNotes = safetyWarnings,
        proposedAction = preview,
      )
    }

    // 2. Ambiguous short queries -> ask clarifying question rather than guessing
    if (lower.length < 6 || lower in setOf("help", "stats", "analytics", "kitchen", "show", "what")) {
      return AssistantChatMessage(
        id = msgId,
        isUser = false,
        text = "Could you share what area you want to inspect?",
        clarificationPrompt = "Pick a focus area: expiring meals tonight, food waste, weekend shopping needs, recent grocery spending, or household plans.",
        sourcesUsed = listOf("Assistant clarification helper"),
      )
    }

    // Optional Phase 4 Gateway diagnostic note (never blocks local authorized answering)
    val gatewayNote = when (aiGateway?.currentMode) {
      AiOperatingMode.CONNECTED -> {
        val res = aiGateway.planKitchenCommand(
          commandText = clean,
          activeRecipe = recipes.firstOrNull(),
          selectedIngredients = emptyList(),
          inventoryNames = if (canViewInventory) inventory.map { it.displayName } else emptyList(),
        )
        if (res is AiResult.Success) "Provider Mode: Connected (${res.provenance.label})" else "Local authorized analytics engine"
      }
      AiOperatingMode.DEMO_SIMULATED -> "Authorized Local Data + Phase 4 Demo Intelligence"
      else -> "Authorized Local Analytics Engine (Offline-ready)"
    }

    // 3. Domain Question Routing
    return when {
      // Q1: Cook tonight / expiring soon
      lower.contains("cook") || lower.contains("expir") || lower.contains("tonight") || lower.contains("dinner") -> {
        if (!canViewInventory) {
          return permissionDeniedReply(msgId, "VIEW_INVENTORY", currentMember)
        }
        val locMap = storageLocations.associateBy { it.id }
        val useSoonKeys = mutableSetOf<String>()
        val useSoonNames = mutableListOf<String>()
        val unsafeBlockedNames = mutableListOf<String>()

        inventory.filter { !it.isArchived }.forEach { item ->
          item.activeBatches.forEach { batch ->
            val assessed = FoodFreshnessAssessmentEngine.assessBatch(item.displayName, item.category, batch, locMap[batch.storageLocationId], nowMs = nowMs)
            when (assessed.assessedStatus) {
              AssessedFreshnessStatus.NEEDS_INSPECTION -> unsafeBlockedNames.add(item.displayName)
              AssessedFreshnessStatus.USE_SOON -> {
                useSoonKeys.add(IngredientIntelligenceEngine.canonicalKey(item.canonicalKey))
                useSoonNames.add(item.displayName)
              }
              else -> Unit
            }
          }
        }

        val safeCandidates = recipes.filter { recipe ->
          val safety = SafetyValidationEngine.validateRecipe(recipe, allergies, strictDietaryTags)
          safety.verdict != SafetyVerdict.BLOCKED
        }.map { recipe ->
          val priorityMatches = recipe.ingredients.count { IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in useSoonKeys }
          val checks = InventoryRecipeBridge.compareRecipeAgainstInventory(recipe, inventory, recipe.defaultServings)
          val readyCount = checks.count { it.matchStatus.name.startsWith("AVAILABLE") }
          Triple(recipe, priorityMatches, readyCount)
        }.sortedWith(compareByDescending<Triple<Recipe, Int, Int>> { it.second }.thenByDescending { it.third })

        val topRecipe = safeCandidates.firstOrNull()
        val text = buildString {
          if (useSoonNames.isNotEmpty()) {
            append("Measured near-expiry items: ${useSoonNames.distinct().joinToString(", ")}.\n")
          } else {
            append("No items are currently flagged Use-Soon in your active stock.\n")
          }
          if (topRecipe != null) {
            append("Top allergy- & diet-safe match: \"${topRecipe.first.title}\" (${topRecipe.third}/${topRecipe.first.ingredients.size} ingredients on hand, ~${topRecipe.first.totalMinutes} min).")
          } else {
            append("No catalog recipe passed all active allergy/diet constraints cleanly.")
          }
          if (unsafeBlockedNames.isNotEmpty()) {
            append("\nSafety exclusion: ${unsafeBlockedNames.distinct().joinToString(", ")} flagged Needs Inspection — excluded from suggestions.")
          }
        }
        AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = text,
          sourcesUsed = listOf("Inventory batches", "FoodFreshnessAssessmentEngine", "SafetyValidationEngine"),
          distinctionTags = listOf("Measured Stock", "Allergy & Diet Filtered"),
          safetyNotes = buildList {
            if (allergies.isNotEmpty()) add("Filtered out allergens: ${allergies.joinToString { it.label }}")
            if (strictDietaryTags.isNotEmpty()) add("Enforced strict diets: ${strictDietaryTags.joinToString { it.label }}")
          },
          proposedAction = topRecipe?.let { (r, _, _) ->
            AssistantActionPreview(
              id = "act_open_recipe_${r.id}",
              title = "Open ${r.title}",
              description = "View ingredients, steps, and safety disclaimers.",
              targetRoute = ZestoryRoutes.recipeDetail(r.id),
              actionKind = AssistantActionKind.NAVIGATE_RECIPE_DETAIL,
              payloadRecipeId = r.id,
              stateChangeSummary = "Opens recipe details (no data changed).",
              requiresConfirmation = false,
            )
          },
          aiProvenanceLabel = gatewayNote,
        )
      }

      // Q2: Waste insights
      lower.contains("wast") || lower.contains("spoil") || lower.contains("discard") -> {
        if (!canViewInventory) {
          return permissionDeniedReply(msgId, "VIEW_INVENTORY", currentMember)
        }
        val waste = snapshot.foodWaste
        val count = waste.avoidableWasteCount.value ?: 0
        val topList = waste.topWastedIngredients.joinToString(", ") { "${it.first} (${it.second}x)" }
        val lossText = waste.measuredFinancialLoss.displayValue
        val text = if (count == 0) {
          "Measured Waste Fact (${snapshot.dateRangeLabel}): 0 confirmed avoidable disposal logs recorded."
        } else {
          "Measured Waste Fact (${snapshot.dateRangeLabel}): $count avoidable disposal event(s). " +
            (if (topList.isNotBlank()) "Most wasted: $topList. " else "") +
            "Recorded financial impact: $lossText."
        }
        AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = text,
          sourcesUsed = listOf("FoodWasteRecord", "FoodWasteAndRecommendationEngine"),
          distinctionTags = listOf("Measured Facts Only", waste.measuredFinancialLoss.completeness.label),
          safetyNotes = listOf("Financial loss reflects only entered prices; missing prices are never guessed."),
          proposedAction = AssistantActionPreview(
            id = "act_open_waste",
            title = "Open Waste & Prevention Hub",
            description = "Inspect disposal reasons and leftover reuse options.",
            targetRoute = ZestoryRoutes.foodSafetyWorkspace("WASTE"),
            actionKind = AssistantActionKind.NAVIGATE_FOOD_SAFETY,
            stateChangeSummary = "Navigates to Food Safety & Waste Prevention.",
            requiresConfirmation = false,
          ),
          aiProvenanceLabel = gatewayNote,
        )
      }

      // Q3: Buy / restock / shopping
      lower.contains("buy") || lower.contains("shop") || lower.contains("weekend") || lower.contains("restock") -> {
        if (!canViewShopping && !canViewInventory) {
          return permissionDeniedReply(msgId, "VIEW_SHOPPING", currentMember)
        }
        val lowStock = if (canViewInventory) inventory.filter { !it.isArchived && InventoryUnitAggregator.isLowStock(it) } else emptyList()
        val restockRecs = if (canViewInventory) RestockingAndWasteEngine.buildRestockingRecommendations(inventory, events, nowMs) else emptyList()
        val pendingShop = if (canViewShopping) shoppingItems.filter { !it.isChecked } else emptyList()

        val text = buildString {
          append("Current Unchecked Shopping Items: ${pendingShop.size}")
          if (pendingShop.isNotEmpty()) {
            append(" (e.g., ${pendingShop.take(3).joinToString { it.name }})")
          }
          append(".\n")
          if (lowStock.isNotEmpty()) {
            append("Measured Low-Stock Items: ${lowStock.take(4).joinToString { it.displayName }}.\n")
          }
          if (restockRecs.isNotEmpty()) {
            append("Estimated Restock Suggestions: ${restockRecs.take(3).joinToString { "${it.displayName} (${it.reason})" }}.")
          }
        }
        AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = text,
          sourcesUsed = listOf("ShoppingRepository", "InventoryRepository", "RestockingIntelligence"),
          distinctionTags = listOf("Measured Lists", "Estimate Suggestions"),
          proposedAction = AssistantActionPreview(
            id = "act_open_shop",
            title = "Open Smart Shopping Lists",
            description = "Review unchecked items and meal-plan shortfalls.",
            targetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
            actionKind = AssistantActionKind.NAVIGATE_SHOPPING,
            stateChangeSummary = "Opens Shopping Workspace (read-only navigation).",
            requiresConfirmation = false,
          ),
          aiProvenanceLabel = gatewayNote,
        )
      }

      // Q4: Spending
      lower.contains("spend") || lower.contains("cost") || lower.contains("money") || lower.contains("price") || lower.contains("budget") -> {
        if (!canViewShopping && !canViewInventory) {
          return permissionDeniedReply(msgId, "VIEW_SHOPPING", currentMember)
        }
        val shop = snapshot.shopping
        val trips = shop.purchaseCount.value ?: 0
        val text = "Measured Spend (${snapshot.dateRangeLabel}): ${shop.recordedSpendingTotal.displayValue} across $trips logged purchase trip(s). " +
          if (shop.recordedSpendingTotal.excludedRecordCount > 0) {
            "(${shop.recordedSpendingTotal.excludedRecordCount} trip(s) without entered prices were excluded rather than estimated.)"
          } else {
            "All trips in range included entered price totals."
          }
        AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = text,
          sourcesUsed = listOf("PurchaseRecord prices"),
          distinctionTags = listOf("Measured Prices Only", shop.recordedSpendingTotal.completeness.label),
          aiProvenanceLabel = gatewayNote,
        )
      }

      // Q5: Household tasks or planned meals
      lower.contains("task") || lower.contains("household") || lower.contains("plan") || lower.contains("week") || lower.contains("meal") -> {
        if (!canViewMealPlan && !canViewTasks) {
          return permissionDeniedReply(msgId, "VIEW_MEAL_PLAN / VIEW_TASKS", currentMember)
        }
        val todayKey = LocalDateHelper.todayKey(nowMs)
        val upcomingMeals = if (canViewMealPlan) mealPlanEntries.filter { it.localDateKey >= todayKey }.take(4) else emptyList()
        val openTasks = if (canViewTasks) tasks.filter { !it.isCompleted }.take(4) else emptyList()
        val text = buildString {
          append("Workspace: ${snapshot.activeWorkspaceName}.\n")
          if (canViewMealPlan) {
            append("Upcoming Meals (${upcomingMeals.size}): ")
            append(if (upcomingMeals.isEmpty()) "None scheduled yet.\n" else upcomingMeals.joinToString { "${it.localDateKey} ${it.slotDisplayName}" } + ".\n")
          }
          if (canViewTasks) {
            append("Open Kitchen Tasks (${openTasks.size}): ")
            append(if (openTasks.isEmpty()) "All clear!" else openTasks.joinToString { it.title } + ".")
          }
        }
        AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = text,
          sourcesUsed = listOf("PlanningRepository", "HouseholdPermissionEngine"),
          distinctionTags = listOf("Recorded Schedule"),
          proposedAction = AssistantActionPreview(
            id = "act_open_planner",
            title = "Open Meal Planner & Tasks",
            description = "View upcoming meal slots and assign/complete tasks.",
            targetRoute = ZestoryRoutes.planningWorkspace("MEAL_PLAN"),
            actionKind = AssistantActionKind.NAVIGATE_PLANNER,
            stateChangeSummary = "Opens Meal Planner Workspace.",
            requiresConfirmation = false,
          ),
          aiProvenanceLabel = gatewayNote,
        )
      }

      // Q6: Why inventory changed / summary fallback
      else -> {
        if (!canViewInventory) {
          return permissionDeniedReply(msgId, "VIEW_INVENTORY", currentMember)
        }
        val recentEv = events.filter { !it.isUndone }.sortedByDescending { it.createdAtMillis }.take(4)
        val text = if (recentEv.isEmpty()) {
          "Kitchen Overview (${snapshot.activeWorkspaceName}): ${snapshot.inventory.totalActiveItems.displayValue} active item(s), " +
            "${snapshot.freshness.approachingRecordedDateCount.displayValue} approaching date(s), and no recent non-undone inventory change events in ${snapshot.dateRangeLabel}."
        } else {
          "Recent Verified Inventory Changes (undone events excluded):\n" +
            recentEv.joinToString("\n") { ev ->
              "• ${ev.eventType.label}: ${ev.itemDisplayName}${ev.quantityDelta?.let { " (${InventoryUnitAggregator.formatDecimal(it)} ${ev.unit})" } ?: ""}"
            }
        }
        AssistantChatMessage(
          id = msgId,
          isUser = false,
          text = text,
          sourcesUsed = listOf("InventoryEventRecord", "KitchenAnalyticsEngine"),
          distinctionTags = listOf("Measured Logs"),
          aiProvenanceLabel = gatewayNote,
        )
      }
    }
  }

  private fun permissionDeniedReply(
    msgId: String,
    permName: String,
    member: HouseholdMember?,
  ): AssistantChatMessage = AssistantChatMessage(
    id = msgId,
    isUser = false,
    text = "Access restricted: your current household role (${member?.role?.label ?: "Member"}) does not include $permName in this workspace.",
    sourcesUsed = listOf("HouseholdPermissionEngine"),
    safetyNotes = listOf("Switch to your Personal Kitchen or ask a Household Administrator for access."),
  )
}
