package com.example.core.intelligence

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.database.InsightFeedbackEntity
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.AllergyOption
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.DietaryTag
import com.example.core.model.FoodWasteRecord
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.InsightKind
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenInsightItem
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.LeftoverRecord
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.PredictiveForecastItem
import com.example.core.model.Recipe
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation
import com.example.core.navigation.ZestoryRoutes
import com.example.core.safety.FoodFreshnessAssessmentEngine
import com.example.core.safety.FoodWasteAndRecommendationEngine

/**
 * Predictive Kitchen Intelligence & Personalized Insight Feed Engine.
 * Clearly distinguishes Measured Facts vs Calculated Metrics vs Deterministic Prediction Estimates.
 * Enforces allergy/diet safety gates, household permissions, deduplication, snooze, and dismissal.
 */
object PredictiveKitchenEngine {
  private const val ONE_DAY_MS = 86_400_000L

  fun buildPredictions(
    inventory: List<InventoryItem>,
    events: List<InventoryEventRecord>,
    wasteRecords: List<FoodWasteRecord>,
    mealPlans: List<MealPlanEntry>,
    shoppingItems: List<ShoppingListItem>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<PredictiveForecastItem> {
    val forecasts = mutableListOf<PredictiveForecastItem>()
    val validEvents = events.filter { !it.isUndone }

    // 1. Recurring restock intervals for items with >= 2 addition events
    inventory.filter { !it.isArchived }.forEach { item ->
      val key = IngredientIntelligenceEngine.canonicalKey(item.canonicalKey)
      val addTimes = validEvents
        .filter { it.eventType == InventoryEventType.ADDED && IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) == key }
        .map { it.createdAtMillis }
        .sorted()
      if (addTimes.size >= 2) {
        val intervals = addTimes.zipWithNext { a, b -> ((b - a) / ONE_DAY_MS).toInt().coerceAtLeast(1) }
        val avgDays = intervals.average().toInt().coerceAtLeast(1)
        val daysSinceLastAdd = ((nowMs - addTimes.last()) / ONE_DAY_MS).toInt().coerceAtLeast(0)
        val estDaysLeft = (avgDays - daysSinceLastAdd).coerceAtLeast(0)
        forecasts.add(
          PredictiveForecastItem(
            id = "pred_restock_${item.id}",
            title = "Likely restock for ${item.displayName}",
            topicName = item.displayName,
            categoryLabel = "Restock Estimate",
            forecastHorizonLabel = if (estDaysLeft == 0) "Due around now" else "In ~$estDaysLeft day(s)",
            predictionSummary = "History shows ${item.displayName} is typically restocked every ~$avgDays day(s) (${addTimes.size} additions recorded).",
            reasoning = "Computed mean interval across ${addTimes.size} recorded additions; last added $daysSinceLastAdd day(s) ago.",
            dataSupportCount = addTimes.size,
            kind = InsightKind.PREDICTION_ESTIMATE,
            isEstimate = true,
          ),
        )
      }
    }

    // 2. Repeated avoidable waste pattern
    val wasteCounts = wasteRecords.filter { it.isUserConfirmed && it.reason.countsAsAvoidableWaste }
      .groupingBy { it.itemName }
      .eachCount()
      .filter { it.value >= 2 }
    wasteCounts.entries.take(3).forEach { (name, count) ->
      forecasts.add(
        PredictiveForecastItem(
          id = "pred_overbuy_${IngredientIntelligenceEngine.canonicalKey(name)}",
          title = "Over-purchasing pattern: $name",
          topicName = name,
          categoryLabel = "Waste Risk Estimate",
          forecastHorizonLabel = "Next purchase cycle",
          predictionSummary = "$name has $count confirmed avoidable disposal logs. Consider reducing purchase pack size.",
          reasoning = "Derived from $count user-confirmed spoilage/expiry disposal records.",
          dataSupportCount = count,
          kind = InsightKind.PREDICTION_ESTIMATE,
          isEstimate = true,
        ),
      )
    }

    // 3. Forgotten / low-usage risk
    val forgotten = FoodWasteAndRecommendationEngine.findForgottenOrLowUsageItems(inventory, validEvents, staleDaysThreshold = 14, nowMs = nowMs)
    forgotten.take(2).forEach { cand ->
      forecasts.add(
        PredictiveForecastItem(
          id = "pred_forgotten_${cand.item.id}",
          title = "Underused item risk: ${cand.item.displayName}",
          topicName = cand.item.displayName,
          categoryLabel = "Underusage Risk",
          forecastHorizonLabel = "${cand.daysSinceLastActivity}d idle",
          predictionSummary = cand.reason,
          reasoning = "Last non-undone consumption or creation timestamp was ${cand.daysSinceLastActivity} day(s) ago.",
          dataSupportCount = 1,
          kind = InsightKind.CALCULATED_METRIC,
          isEstimate = true,
        ),
      )
    }

    // 4. Meal plan overlap with expiring inventory
    val todayKey = LocalDateHelper.todayKey(nowMs)
    val upcomingPlans = mealPlans.filter { it.status == MealPlanStatus.PLANNED && it.localDateKey >= todayKey }
    if (upcomingPlans.isNotEmpty() && shoppingItems.count { !it.isChecked } > 0) {
      val dupKeys = shoppingItems.filter { !it.isChecked }.groupingBy { it.normalizedKey }.eachCount().filter { it.value >= 2 }
      if (dupKeys.isNotEmpty()) {
        forecasts.add(
          PredictiveForecastItem(
            id = "pred_shop_overlap",
            title = "Potential duplicate items across active shopping lists",
            topicName = dupKeys.keys.joinToString(", "),
            categoryLabel = "Shopping Efficiency",
            forecastHorizonLabel = "Before next shop",
            predictionSummary = "${dupKeys.size} ingredient key(s) appear more than once in unchecked shopping entries.",
            reasoning = "Matched normalized ingredient keys across active ShoppingListItems.",
            dataSupportCount = dupKeys.size,
            kind = InsightKind.FACT_OBSERVATION,
            isEstimate = false,
            disclaimer = "Observed directly from current unchecked shopping list records.",
          ),
        )
      }
    }

    return forecasts.take(8)
  }

  fun generatePersonalizedInsights(
    inventory: List<InventoryItem>,
    storageLocations: List<StorageLocation>,
    events: List<InventoryEventRecord>,
    wasteRecords: List<FoodWasteRecord>,
    leftovers: List<LeftoverRecord>,
    recipes: List<Recipe>,
    mealPlanEntries: List<MealPlanEntry>,
    shoppingItems: List<ShoppingListItem>,
    tasks: List<KitchenTask>,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    feedbackMap: Map<String, InsightFeedbackEntity>,
    alertThresholdDays: Int = 3,
    nowMs: Long = System.currentTimeMillis(),
  ): List<KitchenInsightItem> {
    val rawInsights = mutableListOf<KitchenInsightItem>()
    val locMap = storageLocations.associateBy { it.id }
    val validEvents = events.filter { !it.isUndone }
    val isHousehold = activeHousehold != null
    val canViewInventory = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_INVENTORY).allowed
    val canViewShopping = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_SHOPPING).allowed
    val canViewTasks = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_TASKS).allowed

    // 1. Expiring soon / safety inspection items (respecting inventory permission)
    if (canViewInventory) {
      val urgentUseSoon = mutableListOf<Pair<InventoryItem, Int?>>()
      val inspectItems = mutableListOf<String>()

      inventory.filter { !it.isArchived }.forEach { item ->
        item.activeBatches.forEach { batch ->
          val assessed = FoodFreshnessAssessmentEngine.assessBatch(
            itemName = item.displayName,
            category = item.category,
            batch = batch,
            storageLocation = locMap[batch.storageLocationId],
            alertThresholdDays = alertThresholdDays,
            nowMs = nowMs,
          )
          when (assessed.assessedStatus) {
            AssessedFreshnessStatus.NEEDS_INSPECTION -> inspectItems.add(item.displayName)
            AssessedFreshnessStatus.USE_SOON -> urgentUseSoon.add(item to (assessed.daysUntilUseBy ?: assessed.daysUntilBestBefore))
            else -> Unit
          }
        }
      }

      if (inspectItems.isNotEmpty()) {
        val names = inspectItems.distinct().take(3)
        rawInsights.add(
          KitchenInsightItem(
            id = "ins_inspect_batches",
            dedupKey = "inspect:${names.sorted().joinToString(",")}",
            title = "${inspectItems.distinct().size} ingredient(s) need safety inspection",
            explanation = "${names.joinToString(", ")} flagged for odor, seal, storage zone, or past-date review.",
            whyItMatters = "Inspection-flagged items should never be auto-suggested into meals before physical review.",
            suggestedActionLabel = "Open Food Safety Hub",
            actionTargetRoute = ZestoryRoutes.foodSafetyWorkspace("FRESHNESS"),
            kind = InsightKind.CURRENT_MEASUREMENT,
            confidenceLabel = "Rule-based safety flag",
            reasoningSteps = listOf(
              "Assessed active batches against FoodFreshnessAssessmentEngine.",
              "Excluded flagged items from recipe recommendations until reviewed.",
            ),
            sourceAttribution = "Inventory batches & observation logs",
            priorityScore = 98,
            isEstimate = false,
          ),
        )
      }

      if (urgentUseSoon.isNotEmpty()) {
        val names = urgentUseSoon.map { it.first.displayName }.distinct().take(3)
        val priorityKeys = urgentUseSoon.map { IngredientIntelligenceEngine.canonicalKey(it.first.canonicalKey) }.toSet()
        // Suggest an allergy- & strict-diet-safe recipe using priority items if one matches
        val safeRecipeMatch = recipes.firstOrNull { recipe ->
          val safety = SafetyValidationEngine.validateRecipe(recipe, allergies, strictDietaryTags)
          safety.verdict != SafetyVerdict.BLOCKED &&
            recipe.ingredients.any { IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in priorityKeys }
        }
        rawInsights.add(
          KitchenInsightItem(
            id = "ins_use_soon",
            dedupKey = "use_soon:${names.sorted().joinToString(",")}",
            title = "Use soon: ${names.joinToString(", ")}",
            explanation = if (safeRecipeMatch != null) {
              "Approaching recorded date. Safe recipe match: ${safeRecipeMatch.title} (checked against your allergy & dietary rules)."
            } else {
              "${names.size} item(s) are inside your ${alertThresholdDays}-day Use-Soon window."
            },
            whyItMatters = "Prioritizing items approaching dates reduces avoidable spoilage.",
            suggestedActionLabel = if (safeRecipeMatch != null) "Cook ${safeRecipeMatch.title}" else "Review Freshness",
            actionTargetRoute = if (safeRecipeMatch != null) ZestoryRoutes.recipeDetail(safeRecipeMatch.id) else ZestoryRoutes.foodSafetyWorkspace("FRESHNESS"),
            kind = if (safeRecipeMatch != null) InsightKind.CALCULATED_METRIC else InsightKind.CURRENT_MEASUREMENT,
            confidenceLabel = "Based on recorded batch dates",
            reasoningSteps = listOf(
              "Checked non-inspection Use-Soon batches within ${alertThresholdDays}d threshold.",
              if (safeRecipeMatch != null) "Validated \"${safeRecipeMatch.title}\" via SafetyValidationEngine." else "No safe recipe match found in current catalog.",
            ),
            sourceAttribution = "Inventory dates & SafetyValidationEngine",
            priorityScore = 92,
            isEstimate = false,
            relatedRecipeId = safeRecipeMatch?.id,
          ),
        )
      }

      // Active leftovers reminder
      val activeLeftovers = leftovers.filter { it.isActive }
      if (activeLeftovers.isNotEmpty()) {
        val lo = activeLeftovers.first()
        rawInsights.add(
          KitchenInsightItem(
            id = "ins_leftover_${lo.id}",
            dedupKey = "leftover:${lo.id}",
            title = "Leftover ready to schedule: ${lo.title}",
            explanation = "${InventoryUnitAggregator.formatDecimal(lo.remainingServings)} ${lo.unit} stored (${lo.storageMethod.label}).",
            whyItMatters = "Planning leftovers into upcoming lunch or dinner prevents hidden fridge waste.",
            suggestedActionLabel = "Open Waste & Leftovers",
            actionTargetRoute = ZestoryRoutes.foodSafetyWorkspace("WASTE"),
            kind = InsightKind.FACT_OBSERVATION,
            confidenceLabel = "Recorded leftover log",
            reasoningSteps = listOf("Active leftover record with ${lo.remainingServings} ${lo.unit} remaining."),
            sourceAttribution = "Leftover tracker",
            priorityScore = 84,
            isEstimate = false,
          ),
        )
      }

      // Low-stock items
      val lowStock = inventory.filter { !it.isArchived && InventoryUnitAggregator.isLowStock(it) }
      if (lowStock.isNotEmpty()) {
        val names = lowStock.take(3).map { it.displayName }
        rawInsights.add(
          KitchenInsightItem(
            id = "ins_low_stock",
            dedupKey = "low_stock:${names.sorted().joinToString(",")}",
            title = "${lowStock.size} low-stock item(s) below minimum",
            explanation = "${names.joinToString(", ")} reached your configured minimum stock quantity.",
            whyItMatters = "Adding essentials before cooking prevents last-minute missing ingredients.",
            suggestedActionLabel = "Open Inventory & Restock",
            actionTargetRoute = ZestoryRoutes.INVENTORY_WORKSPACE,
            kind = InsightKind.CURRENT_MEASUREMENT,
            confidenceLabel = "Measured threshold check",
            reasoningSteps = listOf("Aggregated unit-compatible batch totals against minimumStockQuantity."),
            sourceAttribution = "Inventory stock thresholds",
            priorityScore = 80,
            isEstimate = false,
          ),
        )
      }
    }

    // 2. Duplicate unchecked items across shopping lists
    if (canViewShopping) {
      val unchecked = shoppingItems.filter { !it.isChecked }
      val duplicates = unchecked.groupBy { it.normalizedKey }.filter { it.value.size >= 2 }
      if (duplicates.isNotEmpty()) {
        val dupNames = duplicates.values.map { it.first().name }.take(3)
        rawInsights.add(
          KitchenInsightItem(
            id = "ins_shop_dup",
            dedupKey = "shop_dup:${duplicates.keys.sorted().joinToString(",")}",
            title = "Duplicate shopping entries detected",
            explanation = "${dupNames.joinToString(", ")} appear multiple times in unchecked shopping items.",
            whyItMatters = "Merging duplicate entries helps prevent over-purchasing.",
            suggestedActionLabel = "Review Shopping Lists",
            actionTargetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
            kind = InsightKind.FACT_OBSERVATION,
            confidenceLabel = "Direct list scan",
            reasoningSteps = listOf("Grouped unchecked ShoppingListItem records by canonical ingredient key."),
            sourceAttribution = "Active shopping lists",
            priorityScore = 76,
            isEstimate = false,
          ),
        )
      }
    }

    // 3. Household task deadlines today
    if (canViewTasks) {
      val todayKey = LocalDateHelper.todayKey(nowMs)
      val dueToday = tasks.filter { !it.isCompleted && it.localDateKey <= todayKey }
      if (dueToday.isNotEmpty()) {
        rawInsights.add(
          KitchenInsightItem(
            id = "ins_tasks_due",
            dedupKey = "tasks_due:$todayKey:${dueToday.size}",
            title = "${dueToday.size} kitchen task(s) due or overdue",
            explanation = "Includes \"${dueToday.first().title}\"${if (dueToday.size > 1) " and ${dueToday.size - 1} more" else ""}.",
            whyItMatters = "Keeping prep and storage checks on schedule keeps meal plans smooth.",
            suggestedActionLabel = "Open Kitchen Tasks",
            actionTargetRoute = ZestoryRoutes.planningWorkspace("TASKS"),
            kind = InsightKind.FACT_OBSERVATION,
            confidenceLabel = "Scheduled task check",
            reasoningSteps = listOf("Filtered incomplete tasks with due date <= $todayKey."),
            sourceAttribution = "Kitchen Tasks & Planner",
            priorityScore = 78,
            isEstimate = false,
          ),
        )
      }
    }

    // 4. Add top forecast estimates into the feed clearly labelled as estimates
    val forecasts = buildPredictions(inventory, validEvents, wasteRecords, mealPlanEntries, shoppingItems, nowMs)
    forecasts.filter { it.isEstimate }.take(2).forEach { pred ->
      rawInsights.add(
        KitchenInsightItem(
          id = "ins_${pred.id}",
          dedupKey = pred.id,
          title = pred.title,
          explanation = pred.predictionSummary,
          whyItMatters = pred.disclaimer,
          suggestedActionLabel = "View Analytics Hub",
          actionTargetRoute = ZestoryRoutes.KITCHEN_ANALYTICS,
          kind = InsightKind.PREDICTION_ESTIMATE,
          confidenceLabel = "${pred.dataSupportCount} supporting log(s)",
          reasoningSteps = listOf(pred.reasoning),
          sourceAttribution = "Historical pattern estimator",
          priorityScore = 66,
          isEstimate = true,
        ),
      )
    }

    // Apply user feedback, dismiss & snooze filter
    return rawInsights
      .distinctBy { it.dedupKey }
      .mapNotNull { item ->
        val fb = feedbackMap[item.dedupKey]
        val snoozed = fb?.snoozedUntilMillis
        if (fb?.isDismissed == true) return@mapNotNull null
        if (snoozed != null && snoozed > nowMs) return@mapNotNull null
        item.copy(feedbackUseful = fb?.feedbackUseful)
      }
      .sortedByDescending { it.priorityScore }
  }
}
