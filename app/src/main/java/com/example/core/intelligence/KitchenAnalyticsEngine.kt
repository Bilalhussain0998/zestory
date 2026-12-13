package com.example.core.intelligence

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.AnalyticsFilter
import com.example.core.model.AnalyticsSeriesPoint
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.DataCompletenessLevel
import com.example.core.model.DateConfidenceTier
import com.example.core.model.FoodWasteCategoryAnalytics
import com.example.core.model.FoodWasteRecord
import com.example.core.model.FreshnessCategoryAnalytics
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdCategoryAnalytics
import com.example.core.model.HouseholdMember
import com.example.core.model.InventoryCategoryAnalytics
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenActivityFeedItem
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.LeftoverRecord
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealPlanningCategoryAnalytics
import com.example.core.model.MetricNature
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.RecipeCategoryAnalytics
import com.example.core.model.ShoppingCategoryAnalytics
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation
import com.example.core.model.TransparentMetric
import com.example.core.model.UnifiedKitchenAnalyticsSnapshot
import com.example.core.safety.FoodFreshnessAssessmentEngine
import com.example.core.safety.FoodWasteAndRecommendationEngine
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Shared Metric Calculation & Data Quality Layer for Zestory Phase 9.
 * Computes all 7 analytics categories cleanly with full provenance, unit integrity,
 * reversal filtering, zero fabricated numbers, and RBAC permission enforcement.
 */
object KitchenAnalyticsEngine {

  private val consumptionEvents = setOf(
    InventoryEventType.RECIPE_COOKING,
    InventoryEventType.MANUAL_CONSUMPTION,
    InventoryEventType.HOUSEHOLD_USE,
  )

  fun computeUnifiedSnapshot(
    filter: AnalyticsFilter,
    inventory: List<InventoryItem>,
    storageLocations: List<StorageLocation>,
    events: List<InventoryEventRecord>,
    purchases: List<PurchaseRecord>,
    wasteRecords: List<FoodWasteRecord>,
    leftovers: List<LeftoverRecord>,
    recipes: List<Recipe>,
    savedRecipeIds: Set<String>,
    shoppingLists: List<ShoppingListGroup>,
    shoppingItems: List<ShoppingListItem>,
    mealPlanEntries: List<MealPlanEntry>,
    tasks: List<KitchenTask>,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
    householdMembers: List<HouseholdMember>,
    householdActivities: List<HouseholdActivityEntry>,
    alertThresholdDays: Int = 3,
    currencySymbol: String = "$",
    isOfflineMode: Boolean = true,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): UnifiedKitchenAnalyticsSnapshot {
    val resolvedRange = DateRangeResolver.resolve(filter, nowMs, timeZone)
    val startMs = resolvedRange.startMillis
    val endMs = resolvedRange.endMillis
    val activeWorkspaceId = filter.workspaceId

    // Permission verification when viewing a Household workspace
    val isHouseholdActive = activeWorkspaceId != null && activeHousehold != null
    val canViewInventory = !isHouseholdActive || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_INVENTORY).allowed
    val canViewShopping = !isHouseholdActive || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_SHOPPING).allowed
    val canViewMealPlan = !isHouseholdActive || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_MEAL_PLAN).allowed
    val canViewTasks = !isHouseholdActive || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_TASKS).allowed
    val canViewActivity = !isHouseholdActive || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_ACTIVITY).allowed

    // 1. Workspace + Contextual Filters
    val workspaceInventory = if (!canViewInventory) emptyList() else inventory.filter { item ->
      !item.isArchived &&
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(item.workspaceId, false, activeWorkspaceId) &&
        (filter.ingredientCategory == null || item.category == filter.ingredientCategory) &&
        (filter.storageLocationId == null || item.primaryStorageId == filter.storageLocationId || item.activeBatches.any { it.storageLocationId == filter.storageLocationId }) &&
        (filter.purchaseSource == null || item.activeBatches.any { it.source == filter.purchaseSource }) &&
        (filter.householdMemberId == null || item.lastModifiedByMemberId == filter.householdMemberId)
    }

    val visibleItemIds = workspaceInventory.map { it.id }.toSet()
    val validEvents = if (!canViewInventory) emptyList() else events.filter { ev ->
      !ev.isUndone &&
        ev.createdAtMillis in startMs..endMs &&
        (visibleItemIds.isEmpty() || filter.ingredientCategory == null || ev.inventoryItemId in visibleItemIds)
    }

    val locMap = storageLocations.associateBy { it.id }

    // --- CATEGORY 1: INVENTORY ---
    val activeBatches = workspaceInventory.flatMap { item ->
      item.activeBatches.filter { b ->
        (filter.storageLocationId == null || b.storageLocationId == filter.storageLocationId) &&
          (filter.purchaseSource == null || b.source == filter.purchaseSource)
      }.map { item to it }
    }
    val lowStockCount = workspaceInventory.count { InventoryUnitAggregator.isLowStock(it) }
    val unmeasuredOrMixedCount = workspaceInventory.count {
      val agg = InventoryUnitAggregator.aggregateItemStock(it)
      agg.hasUnknownQuantityBatch || !agg.hasCompatibleUnitsOnly
    }

    val usageByKey = validEvents.filter { it.eventType in consumptionEvents }
      .groupingBy { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
      .eachCount()

    val itemUsageRanking = workspaceInventory.map { item ->
      val key = IngredientIntelligenceEngine.canonicalKey(item.canonicalKey)
      item.displayName to (usageByKey[key] ?: 0)
    }
    val frequentlyUsed = itemUsageRanking.filter { it.second > 0 }.sortedByDescending { it.second }.take(5)
    val underused = FoodWasteAndRecommendationEngine.findForgottenOrLowUsageItems(workspaceInventory, events, staleDaysThreshold = 14, nowMs = nowMs)
      .take(5)
      .map { it.item.displayName to it.daysSinceLastActivity }

    val addedCount = validEvents.count { it.eventType == InventoryEventType.ADDED }
    val consumedCount = validEvents.count { it.eventType in consumptionEvents }
    val movementDenominator = addedCount + consumedCount
    val utilizationRate = if (movementDenominator > 0) ((consumedCount.toDouble() / movementDenominator) * 100.0).roundToInt().coerceIn(0, 100) else null

    val categoryDistribution = workspaceInventory.groupingBy { it.category }
      .eachCount()
      .entries
      .sortedByDescending { it.value }
      .take(6)
      .map { (cat, count) ->
        AnalyticsSeriesPoint(label = cat.label, value = count.toFloat(), accessibleDescription = "${cat.label}: $count item(s)")
      }

    val movementTrend = resolvedRange.buckets.map { b ->
      val inBucket = validEvents.filter { it.createdAtMillis in b.startMillis..b.endMillis }
      val added = inBucket.count { it.eventType == InventoryEventType.ADDED }
      val used = inBucket.count { it.eventType in consumptionEvents }
      AnalyticsSeriesPoint(
        label = b.label,
        value = added.toFloat(),
        secondaryValue = used.toFloat(),
        accessibleDescription = "${b.label}: $added added, $used used",
      )
    }

    val restockingPatternCount = workspaceInventory.count { item ->
      val key = IngredientIntelligenceEngine.canonicalKey(item.canonicalKey)
      val addEvents = events.count { !it.isUndone && it.eventType == InventoryEventType.ADDED && IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) == key }
      addEvents >= 2 || InventoryUnitAggregator.isLowStock(item)
    }

    val inventoryAnalytics = InventoryCategoryAnalytics(
      totalActiveItems = TransparentMetric(
        id = "inv_total_items",
        label = "Active Inventory Items",
        value = workspaceInventory.size,
        displayValue = workspaceInventory.size.toString(),
        unit = "items",
        nature = MetricNature.MEASURED,
        completeness = if (unmeasuredOrMixedCount > 0) DataCompletenessLevel.PARTIAL else DataCompletenessLevel.COMPLETE,
        sourceDescription = "InventoryRepository active non-archived items in workspace",
        calculationMethod = "Count of distinct active InventoryItem records matching active workspace & filters",
        dateRangeLabel = "Current stock snapshot",
        inclusionExclusionRules = "Excludes archived items; filters applied when selected.",
        assumptionsNote = if (unmeasuredOrMixedCount > 0) "$unmeasuredOrMixedCount item(s) have unspecified or mixed units." else null,
        excludedRecordCount = unmeasuredOrMixedCount,
      ),
      totalActiveBatches = TransparentMetric(
        id = "inv_total_batches",
        label = "Active Batches / Packages",
        value = activeBatches.size,
        displayValue = activeBatches.size.toString(),
        unit = "batches",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "InventoryPackageBatch entries across active stock",
        calculationMethod = "Count of non-archived batches with null or > 0 quantity",
        dateRangeLabel = "Current stock snapshot",
        inclusionExclusionRules = "Excludes depleted (qty = 0) and archived batches.",
      ),
      utilizationRatePercent = TransparentMetric(
        id = "inv_utilization_rate",
        label = "Consumption vs Addition Ratio",
        value = utilizationRate,
        displayValue = utilizationRate?.let { "$it%" } ?: "No events",
        unit = "%",
        nature = if (utilizationRate != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (utilizationRate != null) DataCompletenessLevel.COMPLETE else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "InventoryEventRecord history",
        calculationMethod = "Consumed events / (Added + Consumed events) * 100",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes undone actions (isUndone = true) and storage-move metadata events.",
        assumptionsNote = "Measures event turnover ratio rather than unit-weight throughput when units differ.",
      ),
      lowStockItemsCount = TransparentMetric(
        id = "inv_low_stock",
        label = "Low-Stock Items",
        value = lowStockCount,
        displayValue = lowStockCount.toString(),
        unit = "items",
        nature = MetricNature.CALCULATED,
        completeness = if (unmeasuredOrMixedCount > 0) DataCompletenessLevel.PARTIAL else DataCompletenessLevel.COMPLETE,
        sourceDescription = "InventoryItem minimum thresholds vs unit-compatible stock",
        calculationMethod = "Count of active items where compatible unit total <= minimumStockQuantity",
        dateRangeLabel = "Current stock snapshot",
        inclusionExclusionRules = "Items with incompatible units or missing quantities are excluded from threshold comparison rather than guessed.",
        excludedRecordCount = unmeasuredOrMixedCount,
      ),
      restockingPatternCount = TransparentMetric(
        id = "inv_restock_patterns",
        label = "Recurring Restock Needs",
        value = restockingPatternCount,
        displayValue = restockingPatternCount.toString(),
        unit = "items",
        nature = MetricNature.CALCULATED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Inventory history & minimum thresholds",
        calculationMethod = "Count of items currently low stock or with >= 2 addition events",
        dateRangeLabel = "All recorded history + current state",
        inclusionExclusionRules = "Excludes undone additions.",
      ),
      categoryDistribution = categoryDistribution,
      quantityMovementTrend = movementTrend,
      frequentlyUsedIngredients = frequentlyUsed,
      underusedIngredients = underused,
      unmeasuredOrIncompatibleNote = if (unmeasuredOrMixedCount > 0) {
        "$unmeasuredOrMixedCount item(s) excluded from unit-weight totals due to unspecified quantity or incompatible unit families."
      } else null,
    )

    // --- CATEGORY 2: FRESHNESS ---
    val assessments = activeBatches.map { (item, batch) ->
      FoodFreshnessAssessmentEngine.assessBatch(
        itemName = item.displayName,
        category = item.category,
        batch = batch,
        storageLocation = locMap[batch.storageLocationId],
        alertThresholdDays = alertThresholdDays,
        nowMs = nowMs,
      ) to batch
    }
    val approachingCount = assessments.count { it.first.assessedStatus == AssessedFreshnessStatus.USE_SOON }
    val inspectionNeededCount = assessments.count {
      it.first.assessedStatus in setOf(AssessedFreshnessStatus.NEEDS_INSPECTION, AssessedFreshnessStatus.PAST_DATE)
    }
    val uncertainDateCount = assessments.count { it.first.dateConfidence == DateConfidenceTier.MISSING_OR_UNCERTAIN || it.first.dateConfidence == DateConfidenceTier.AI_EXTRACTED_UNCONFIRMED }
    val openedCount = activeBatches.count { it.second.isOpened }
    val unopenedCount = activeBatches.size - openedCount
    val freshnessActionsLogged = validEvents.count {
      it.eventType in setOf(InventoryEventType.OPENED_PACKAGE, InventoryEventType.MOVED_STORAGE, InventoryEventType.SPOILAGE_DISCARD)
    }

    val freshnessStatusDist = AssessedFreshnessStatus.entries.mapNotNull { st ->
      val c = assessments.count { it.first.assessedStatus == st }
      if (c > 0) AnalyticsSeriesPoint(st.label, c.toFloat(), accessibleDescription = "${st.label}: $c batch(es)") else null
    }
    val confidenceBreakdown = DateConfidenceTier.entries.mapNotNull { tier ->
      val c = assessments.count { it.first.dateConfidence == tier }
      if (c > 0) AnalyticsSeriesPoint(tier.label, c.toFloat(), accessibleDescription = "${tier.label}: $c") else null
    }

    val freshnessAnalytics = FreshnessCategoryAnalytics(
      approachingRecordedDateCount = TransparentMetric(
        id = "fresh_use_soon",
        label = "Use Soon (Near Date)",
        value = approachingCount,
        displayValue = approachingCount.toString(),
        unit = "batches",
        nature = MetricNature.CALCULATED,
        completeness = if (uncertainDateCount > 0) DataCompletenessLevel.PARTIAL else DataCompletenessLevel.COMPLETE,
        sourceDescription = "FoodFreshnessAssessmentEngine across active batches",
        calculationMethod = "Count of batches within ${alertThresholdDays}d of Use-By/Best-Before or opened perishable threshold",
        dateRangeLabel = "Current stock + ${alertThresholdDays}d window",
        inclusionExclusionRules = "Distinguishes printed/user dates from estimated quality windows.",
        excludedRecordCount = uncertainDateCount,
      ),
      inspectionOrReviewNeededCount = TransparentMetric(
        id = "fresh_inspect",
        label = "Needs Inspection / Past Date",
        value = inspectionNeededCount,
        displayValue = inspectionNeededCount.toString(),
        unit = "batches",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Adverse observation tags, past recorded dates & storage checks",
        calculationMethod = "Count of batches flagged NEEDS_INSPECTION or PAST_DATE",
        dateRangeLabel = "Current stock snapshot",
        inclusionExclusionRules = "Flagged batches are never silently cleared as safe.",
      ),
      openedPackagesCount = TransparentMetric(
        id = "fresh_opened",
        label = "Opened Packages",
        value = openedCount,
        displayValue = openedCount.toString(),
        unit = "batches",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "InventoryPackageBatch.isOpened",
        calculationMethod = "Direct count of active opened batches",
        dateRangeLabel = "Current stock snapshot",
        inclusionExclusionRules = "Excludes archived batches.",
      ),
      unopenedPackagesCount = TransparentMetric(
        id = "fresh_unopened",
        label = "Unopened Packages",
        value = unopenedCount,
        displayValue = unopenedCount.toString(),
        unit = "batches",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "InventoryPackageBatch.!isOpened",
        calculationMethod = "Total active batches minus opened batches",
        dateRangeLabel = "Current stock snapshot",
        inclusionExclusionRules = "Excludes archived batches.",
      ),
      freshnessActionsLogged = TransparentMetric(
        id = "fresh_actions",
        label = "Freshness & Storage Logs",
        value = freshnessActionsLogged,
        displayValue = freshnessActionsLogged.toString(),
        unit = "events",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "InventoryEventRecord",
        calculationMethod = "Count of OPENED_PACKAGE, MOVED_STORAGE, and SPOILAGE_DISCARD events in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes undone actions.",
      ),
      statusDistribution = freshnessStatusDist,
      dateSourceConfidenceBreakdown = confidenceBreakdown,
    )

    // --- CATEGORY 3: RECIPES ---
    val recipeMap = recipes.associateBy { it.id }
    val filteredRecipesPool = recipes.filter { filter.mealType == null || it.mealType == filter.mealType }
    val allowedRecipeIds = filteredRecipesPool.map { it.id }.toSet()

    val cookingEvents = validEvents.filter {
      it.eventType == InventoryEventType.RECIPE_COOKING &&
        it.relatedRecipeId != null &&
        (filter.mealType == null || it.relatedRecipeId in allowedRecipeIds)
    }
    val completedMealsFromPlan = if (!canViewMealPlan) emptyList() else mealPlanEntries.filter { entry ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(entry.workspaceId, entry.isPrivatePersonal, activeWorkspaceId) &&
        entry.status == MealPlanStatus.COMPLETED &&
        LocalDateHelper.startOfDayMillis(entry.localDateKey) in startMs..endMs &&
        (filter.mealType == null || entry.recipeId == null || entry.recipeId in allowedRecipeIds)
    }

    val cookedRecipeIds = (cookingEvents.mapNotNull { it.relatedRecipeId } + completedMealsFromPlan.mapNotNull { it.recipeId })
    val totalCookedEvents = maxOf(cookingEvents.groupBy { "${it.relatedRecipeId}_${it.createdAtMillis / 60000L}" }.size, completedMealsFromPlan.size)

    val cookedRecipes = cookedRecipeIds.mapNotNull { recipeMap[it] }
    val avgCookMins = if (cookedRecipes.isNotEmpty()) {
      cookedRecipes.map { it.totalMinutes }.average().roundToInt()
    } else null

    val savedAlsoCooked = savedRecipeIds.count { it in cookedRecipeIds.toSet() }
    val mostPrepared = cookedRecipeIds.mapNotNull { recipeMap[it]?.title }
      .groupingBy { it }
      .eachCount()
      .entries
      .sortedByDescending { it.value }
      .take(5)
      .map { it.key to it.value }

    val cuisinePrefs = (cookedRecipes.ifEmpty { recipes.filter { it.id in savedRecipeIds } })
      .groupingBy { it.cuisine }
      .eachCount()
      .entries
      .sortedByDescending { it.value }
      .take(5)
      .map { AnalyticsSeriesPoint(it.key, it.value.toFloat(), accessibleDescription = "${it.key}: ${it.value}") }

    val timeDistSource = cookedRecipes.ifEmpty { recipes.filter { it.id in savedRecipeIds } }
    val cookTimeDist = if (timeDistSource.isEmpty()) emptyList() else listOf(
      AnalyticsSeriesPoint("<=20m", timeDistSource.count { it.totalMinutes <= 20 }.toFloat(), accessibleDescription = "Under 20 mins: ${timeDistSource.count { it.totalMinutes <= 20 }}"),
      AnalyticsSeriesPoint("21-40m", timeDistSource.count { it.totalMinutes in 21..40 }.toFloat(), accessibleDescription = "21 to 40 mins: ${timeDistSource.count { it.totalMinutes in 21..40 }}"),
      AnalyticsSeriesPoint(">40m", timeDistSource.count { it.totalMinutes > 40 }.toFloat(), accessibleDescription = "Over 40 mins: ${timeDistSource.count { it.totalMinutes > 40 }}"),
    )

    val inventoryKeys = workspaceInventory.map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }.toSet()
    val avgCoveragePercent = if (cookedRecipes.isNotEmpty() && inventoryKeys.isNotEmpty()) {
      cookedRecipes.map { r ->
        val totalIng = r.ingredients.size.coerceAtLeast(1)
        val matched = r.ingredients.count { IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in inventoryKeys }
        (matched.toDouble() / totalIng) * 100.0
      }.average().roundToInt()
    } else null

    val recipeAnalytics = RecipeCategoryAnalytics(
      recipesCookedCount = TransparentMetric(
        id = "rec_cooked",
        label = "Recipes Cooked",
        value = totalCookedEvents,
        displayValue = totalCookedEvents.toString(),
        unit = "sessions",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Post-cook deductions & completed MealPlanEntry records",
        calculationMethod = "Max of distinct RECIPE_COOKING sessions and COMPLETED meal plan slots in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes undone cooking deductions and skipped meal plans.",
      ),
      averageCookTimeMinutes = TransparentMetric(
        id = "rec_avg_time",
        label = "Avg Recipe Time",
        value = avgCookMins,
        displayValue = avgCookMins?.let { "$it min" } ?: "No cooked recipes",
        unit = "min",
        nature = if (avgCookMins != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (avgCookMins != null) DataCompletenessLevel.COMPLETE else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "Total prep + cook minutes of prepared recipes",
        calculationMethod = "Mean totalMinutes across prepared recipes in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Only includes recipes actually logged as cooked or completed.",
      ),
      savedTotalCount = TransparentMetric(
        id = "rec_saved_total",
        label = "Saved Recipes",
        value = savedRecipeIds.size,
        displayValue = savedRecipeIds.size.toString(),
        unit = "recipes",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "SavedRecipeDao",
        calculationMethod = "Count of currently saved recipe IDs",
        dateRangeLabel = "Current library",
        inclusionExclusionRules = "Includes all saved bookmarks.",
      ),
      savedAlsoCookedCount = TransparentMetric(
        id = "rec_saved_cooked",
        label = "Saved & Prepared",
        value = savedAlsoCooked,
        displayValue = savedAlsoCooked.toString(),
        unit = "recipes",
        nature = MetricNature.CALCULATED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Intersection of SavedRecipeDao and cooking logs",
        calculationMethod = "Count of saved recipes cooked in selected range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Respects date range & meal type filter.",
      ),
      mostPreparedRecipes = mostPrepared,
      cuisinePreferences = cuisinePrefs,
      cookingTimeDistribution = cookTimeDist,
      ingredientUtilizationRatePercent = TransparentMetric(
        id = "rec_ing_util",
        label = "Recipe Stock Coverage",
        value = avgCoveragePercent,
        displayValue = avgCoveragePercent?.let { "$it%" } ?: "No cooked data",
        unit = "%",
        nature = if (avgCoveragePercent != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (avgCoveragePercent != null) DataCompletenessLevel.PARTIAL else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "Cooked recipes compared against current stock keys",
        calculationMethod = "Mean % of cooked recipe ingredients present in current inventory",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Unavailable when no recipes are logged cooked or inventory is empty.",
      ),
    )

    // --- CATEGORY 4: SHOPPING ---
    val visibleLists = if (!canViewShopping) emptyList() else shoppingLists.filter { list ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(list.workspaceId, false, activeWorkspaceId) && !list.isArchived
    }
    val visibleListIds = visibleLists.map { it.id }.toSet()
    val visibleShopItems = if (!canViewShopping) emptyList() else shoppingItems.filter { it.listId in visibleListIds }
    val totalShopItems = visibleShopItems.size
    val checkedShopItems = visibleShopItems.count { it.isChecked }
    val shopCompletionPct = if (totalShopItems > 0) ((checkedShopItems.toDouble() / totalShopItems) * 100.0).roundToInt() else null

    val rangePurchases = if (!canViewShopping && !canViewInventory) emptyList() else purchases.filter { p ->
      p.purchaseDateMillis in startMs..endMs &&
        (filter.purchaseSource == null || p.source == filter.purchaseSource) &&
        (filter.ingredientCategory == null || p.lineItems.any { it.category == filter.ingredientCategory })
    }
    val pricedPurchases = rangePurchases.mapNotNull { rec ->
      rec.totalPaid ?: rec.lineItems.mapNotNull { li -> li.unitPrice }.takeIf { it.isNotEmpty() }?.sum()
    }
    val unpricedPurchaseCount = rangePurchases.size - pricedPurchases.size
    val totalSpend = if (pricedPurchases.isNotEmpty()) ((pricedPurchases.sum() * 100.0).roundToInt() / 100.0) else null

    val purchaseFreq = rangePurchases.flatMap { it.lineItems }
      .filter { filter.ingredientCategory == null || it.category == filter.ingredientCategory }
      .groupingBy { it.displayName }
      .eachCount()
    val topPurchased = purchaseFreq.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
    val repeatedPurchaseCount = purchaseFreq.count { it.value >= 2 }

    val plannedShopCount = visibleShopItems.count { !it.sourceMealPlanId.isNullOrBlank() || !it.sourceRecipeTitle.isNullOrBlank() }
    val plannedBoughtRate = if (plannedShopCount > 0) {
      ((visibleShopItems.count { it.isChecked && (!it.sourceMealPlanId.isNullOrBlank() || !it.sourceRecipeTitle.isNullOrBlank()) }.toDouble() / plannedShopCount) * 100.0).roundToInt()
    } else null

    val spendTrend = resolvedRange.buckets.map { b ->
      val inBucket = rangePurchases.filter { it.purchaseDateMillis in b.startMillis..b.endMillis }
      val bucketSum = inBucket.sumOf { rec ->
        rec.totalPaid ?: rec.lineItems.mapNotNull { it.unitPrice }.sum()
      }
      AnalyticsSeriesPoint(b.label, bucketSum.toFloat(), accessibleDescription = "${b.label}: $currencySymbol${formatTwoDecimals(bucketSum)}")
    }

    val shoppingAnalytics = ShoppingCategoryAnalytics(
      purchaseCount = TransparentMetric(
        id = "shop_purchase_count",
        label = "Purchase Trips Logged",
        value = rangePurchases.size,
        displayValue = rangePurchases.size.toString(),
        unit = "trips",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "PurchaseRecord logs",
        calculationMethod = "Count of PurchaseRecord entries within date range & filters",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Filtered by purchaseSource & ingredientCategory when set.",
      ),
      activeShoppingCompletionPercent = TransparentMetric(
        id = "shop_completion_pct",
        label = "Active List Completion",
        value = shopCompletionPct,
        displayValue = shopCompletionPct?.let { "$it%" } ?: "No items",
        unit = "%",
        nature = if (shopCompletionPct != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (shopCompletionPct != null) DataCompletenessLevel.COMPLETE else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "Active ShoppingListGroup items",
        calculationMethod = "Checked items ($checkedShopItems) / total items ($totalShopItems) * 100",
        dateRangeLabel = "Active lists snapshot",
        inclusionExclusionRules = "Excludes archived shopping lists.",
      ),
      plannedVsPurchasedRatePercent = TransparentMetric(
        id = "shop_planned_rate",
        label = "Planned Items Checked",
        value = plannedBoughtRate,
        displayValue = plannedBoughtRate?.let { "$it%" } ?: "No planned items",
        unit = "%",
        nature = if (plannedBoughtRate != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (plannedBoughtRate != null) DataCompletenessLevel.COMPLETE else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "ShoppingListItems linked to recipes or meal plans",
        calculationMethod = "Checked planned items / total planned items * 100",
        dateRangeLabel = "Active lists snapshot",
        inclusionExclusionRules = "Includes only items linked to recipe/meal plan.",
      ),
      recordedSpendingTotal = TransparentMetric(
        id = "shop_recorded_spend",
        label = "Recorded Spending",
        value = totalSpend,
        displayValue = totalSpend?.let { "$currencySymbol${formatTwoDecimals(it)}" } ?: "No price records",
        unit = currencySymbol,
        nature = if (totalSpend != null) MetricNature.MEASURED else MetricNature.UNAVAILABLE,
        completeness = when {
          totalSpend == null -> DataCompletenessLevel.INCOMPLETE_OR_MISSING
          unpricedPurchaseCount > 0 -> DataCompletenessLevel.PARTIAL
          else -> DataCompletenessLevel.COMPLETE
        },
        sourceDescription = "User-entered PurchaseRecord prices",
        calculationMethod = "Sum of totalPaid (or entered line-item unitPrices) in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Records without entered prices ($unpricedPurchaseCount) are excluded rather than estimated.",
        excludedRecordCount = unpricedPurchaseCount,
      ),
      frequentlyPurchasedIngredients = topPurchased,
      repeatedPurchaseCount = repeatedPurchaseCount,
      spendingTrend = spendTrend,
    )

    // --- CATEGORY 5: MEAL PLANNING ---
    val rangePlans = if (!canViewMealPlan) emptyList() else mealPlanEntries.filter { entry ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(entry.workspaceId, entry.isPrivatePersonal, activeWorkspaceId) &&
        LocalDateHelper.startOfDayMillis(entry.localDateKey) in startMs..endMs &&
        (filter.householdMemberId == null || entry.assignedCookMemberId == filter.householdMemberId) &&
        (filter.mealType == null || entry.recipeId == null || entry.recipeId in allowedRecipeIds)
    }
    val nonSkippedPlans = rangePlans.filter { it.status != MealPlanStatus.SKIPPED }
    val completedPlansCount = rangePlans.count { it.status == MealPlanStatus.COMPLETED || it.status == MealPlanStatus.PREPARED }
    val planConsistencyPct = if (nonSkippedPlans.isNotEmpty()) {
      ((completedPlansCount.toDouble() / nonSkippedPlans.size) * 100.0).roundToInt()
    } else null
    val distinctPlannedMeals = rangePlans.mapNotNull { entry ->
      entry.recipeId ?: entry.customMealTitle?.lowercase()?.trim()?.takeIf { it.isNotBlank() }
    }.distinct().size

    val workspaceLeftovers = if (!canViewInventory) emptyList() else leftovers.filter { lo ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(lo.workspaceId, false, activeWorkspaceId) &&
        lo.preparedAtMillis in startMs..endMs
    }
    val closedLeftovers = workspaceLeftovers.filter { it.isConfirmedConsumed || it.isConfirmedDiscarded }
    val leftoverUtilPct = if (closedLeftovers.isNotEmpty()) {
      ((workspaceLeftovers.count { it.isConfirmedConsumed }.toDouble() / closedLeftovers.size) * 100.0).roundToInt()
    } else null

    val planningTrend = resolvedRange.buckets.map { b ->
      val inB = rangePlans.filter { LocalDateHelper.startOfDayMillis(it.localDateKey) in b.startMillis..b.endMillis }
      AnalyticsSeriesPoint(
        label = b.label,
        value = inB.size.toFloat(),
        secondaryValue = inB.count { it.status == MealPlanStatus.COMPLETED || it.status == MealPlanStatus.PREPARED }.toFloat(),
        accessibleDescription = "${b.label}: ${inB.size} planned, ${inB.count { it.status == MealPlanStatus.COMPLETED }} completed",
      )
    }

    val mealPlanningAnalytics = MealPlanningCategoryAnalytics(
      plannedMealsCount = TransparentMetric(
        id = "plan_total",
        label = "Planned Meals",
        value = rangePlans.size,
        displayValue = rangePlans.size.toString(),
        unit = "meals",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "MealPlanEntry calendar records",
        calculationMethod = "Count of MealPlanEntry items within selected date range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Isolated strictly to active workspace; personal private plans stay hidden in households.",
      ),
      completedMealsCount = TransparentMetric(
        id = "plan_completed",
        label = "Completed / Prepped",
        value = completedPlansCount,
        displayValue = completedPlansCount.toString(),
        unit = "meals",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "MealPlanEntry status COMPLETED or PREPARED",
        calculationMethod = "Count of completed or prepared plan slots",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes skipped or still-planned entries.",
      ),
      planningConsistencyPercent = TransparentMetric(
        id = "plan_consistency",
        label = "Plan Adherence Rate",
        value = planConsistencyPct,
        displayValue = planConsistencyPct?.let { "$it%" } ?: "No plans",
        unit = "%",
        nature = if (planConsistencyPct != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (planConsistencyPct != null) DataCompletenessLevel.COMPLETE else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "Completed vs total scheduled meals",
        calculationMethod = "Completed & prepared meals / non-skipped planned meals * 100",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes explicitly skipped meals from denominator or marks unavailable if 0 plans.",
      ),
      mealVarietyDistinctCount = TransparentMetric(
        id = "plan_variety",
        label = "Distinct Dishes",
        value = distinctPlannedMeals,
        displayValue = distinctPlannedMeals.toString(),
        unit = "dishes",
        nature = MetricNature.CALCULATED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Unique recipe IDs or custom meal titles in plan",
        calculationMethod = "Distinct count of planned recipes/titles in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Counts repeated dishes once.",
      ),
      leftoverUtilizationPercent = TransparentMetric(
        id = "plan_leftover_util",
        label = "Leftover Reuse Rate",
        value = leftoverUtilPct,
        displayValue = leftoverUtilPct?.let { "$it%" } ?: "No closed leftovers",
        unit = "%",
        nature = if (leftoverUtilPct != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = if (leftoverUtilPct != null) DataCompletenessLevel.COMPLETE else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "LeftoverRecord confirmed outcomes",
        calculationMethod = "Confirmed consumed leftovers / (consumed + discarded leftovers) * 100",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes active leftovers still in fridge/freezer.",
      ),
      weeklyPlanningTrend = planningTrend,
    )

    // --- CATEGORY 6: FOOD WASTE ---
    val rangeWaste = if (!canViewInventory) emptyList() else wasteRecords.filter { w ->
      w.isUserConfirmed &&
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(w.workspaceId, false, activeWorkspaceId) &&
        w.recordedAtMillis in startMs..endMs &&
        (filter.ingredientCategory == null || w.category == filter.ingredientCategory) &&
        (filter.householdMemberId == null || w.recordedByMemberId == filter.householdMemberId)
    }
    val baseWasteSnap = FoodWasteAndRecommendationEngine.computeAnalytics(
      wasteRecords = rangeWaste,
      events = validEvents,
      leftovers = workspaceLeftovers,
      purchases = rangePurchases,
    )

    // Summarize disposed quantities ONLY per compatible unit (never mix g and pcs into a single sum!)
    val wasteQtyByUnit = mutableMapOf<String, Double>()
    var unmeasuredWasteQtyCount = 0
    rangeWaste.filter { it.reason.countsAsAvoidableWaste }.forEach { rec ->
      val q = rec.disposedQuantity
      val u = rec.unit.trim()
      if (q != null && q > 0.0 && u.isNotBlank()) {
        val norm = IngredientIntelligenceEngine.normalizeUnit(q, u)
        if (norm != null && norm.family != "raw") {
          wasteQtyByUnit[norm.canonicalUnit] = (wasteQtyByUnit[norm.canonicalUnit] ?: 0.0) + norm.quantity
        } else {
          wasteQtyByUnit[u] = (wasteQtyByUnit[u] ?: 0.0) + q
        }
      } else {
        unmeasuredWasteQtyCount++
      }
    }
    val wasteUnitSummary = wasteQtyByUnit.entries.map { (u, total) ->
      "${InventoryUnitAggregator.formatDecimal(total)} $u"
    }

    val wasteReasonsChart = baseWasteSnap.wasteByReason.entries.map { (reason, count) ->
      AnalyticsSeriesPoint(reason.label, count.toFloat(), accessibleDescription = "${reason.label}: $count record(s)")
    }
    val wasteTrend = resolvedRange.buckets.map { b ->
      val c = rangeWaste.count { it.reason.countsAsAvoidableWaste && it.recordedAtMillis in b.startMillis..b.endMillis }
      AnalyticsSeriesPoint(b.label, c.toFloat(), accessibleDescription = "${b.label}: $c avoidable disposal(s)")
    }
    val primaryLossValue = baseWasteSnap.measuredFinancialLossByCurrency[currencySymbol]
      ?: baseWasteSnap.measuredFinancialLossByCurrency.values.firstOrNull()

    val foodWasteAnalytics = FoodWasteCategoryAnalytics(
      confirmedWasteRecordsCount = TransparentMetric(
        id = "waste_confirmed_total",
        label = "Confirmed Disposal Logs",
        value = baseWasteSnap.totalConfirmedWasteRecords,
        displayValue = baseWasteSnap.totalConfirmedWasteRecords.toString(),
        unit = "logs",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "User-confirmed FoodWasteRecord entries",
        calculationMethod = "Count of user-confirmed disposal/consumption logs in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Unconfirmed disposal drafts are excluded.",
      ),
      avoidableWasteCount = TransparentMetric(
        id = "waste_avoidable",
        label = "Avoidable Waste Events",
        value = baseWasteSnap.avoidableWasteCount,
        displayValue = baseWasteSnap.avoidableWasteCount.toString(),
        unit = "events",
        nature = MetricNature.MEASURED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Spoiled, damaged, expired-discarded FoodWasteRecord entries",
        calculationMethod = "Count of records where WasteReason.countsAsAvoidableWaste = true",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes 'Used Completely' and 'Donated / Shared'.",
      ),
      wastePreventedActionsCount = TransparentMetric(
        id = "waste_prevented",
        label = "Consumption / Reuse Saves",
        value = baseWasteSnap.estimatedWastePreventedUsesCount,
        displayValue = baseWasteSnap.estimatedWastePreventedUsesCount.toString(),
        unit = "uses",
        nature = MetricNature.CALCULATED,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Active consumption events (cooking, manual use, household use)",
        calculationMethod = "Count of non-undone consumption events in selected range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes undone consumption logs.",
      ),
      measuredFinancialLoss = TransparentMetric(
        id = "waste_financial_loss",
        label = "Recorded Financial Loss",
        value = primaryLossValue,
        displayValue = primaryLossValue?.let { "$currencySymbol${formatTwoDecimals(it)}" } ?: "No price data",
        unit = currencySymbol,
        nature = if (primaryLossValue != null) MetricNature.MEASURED else MetricNature.UNAVAILABLE,
        completeness = if (primaryLossValue != null) DataCompletenessLevel.PARTIAL else DataCompletenessLevel.INCOMPLETE_OR_MISSING,
        sourceDescription = "Purchase unit prices & disposal loss inputs",
        calculationMethod = "Sum of entered disposal losses or matched purchase unit prices",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Items without user-entered prices are excluded rather than fabricated.",
        excludedRecordCount = unmeasuredWasteQtyCount,
      ),
      wasteQuantitiesByUnitSummary = wasteUnitSummary,
      wasteReasonsDistribution = wasteReasonsChart,
      wasteTrend = wasteTrend,
      topWastedIngredients = baseWasteSnap.topWastedIngredients,
    )

    // --- CATEGORY 7: HOUSEHOLD ---
    val workspaceTasks = if (!canViewTasks) emptyList() else tasks.filter { t ->
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(t.workspaceId, false, activeWorkspaceId) &&
        (filter.householdMemberId == null || t.assignedMemberId == filter.householdMemberId) &&
        (t.dueAtMillis in startMs..endMs || t.createdAtMillis in startMs..endMs)
    }
    val completedTasks = workspaceTasks.count { it.isCompleted }
    val invContributions = if (isHouseholdActive && canViewInventory) {
      householdActivities.count {
        it.householdId == activeWorkspaceId &&
          it.category == com.example.core.model.HouseholdActivityCategory.INVENTORY &&
          it.createdAtMillis in startMs..endMs &&
          (filter.householdMemberId == null || it.actorMemberId == filter.householdMemberId)
      }
    } else 0
    val mealParticipation = if (isHouseholdActive && canViewMealPlan) {
      rangePlans.count { it.assignedCookMemberId != null || !it.lastModifiedByName.isNullOrBlank() }
    } else 0

    val memberChart = if (isHouseholdActive && canViewActivity) {
      householdMembers.map { m ->
        val actCount = householdActivities.count { it.householdId == activeWorkspaceId && it.actorMemberId == m.id && it.createdAtMillis in startMs..endMs }
        val taskDone = workspaceTasks.count { it.isCompleted && it.assignedMemberId == m.id }
        val total = actCount + taskDone
        AnalyticsSeriesPoint(
          label = m.displayName.substringBefore(" "),
          value = total.toFloat(),
          accessibleDescription = "${m.displayName}: $total contribution(s)",
        )
      }
    } else emptyList()

    val isAuthorizedHouseholdAnalytics = !isHouseholdActive || (canViewActivity || canViewTasks || canViewShopping)
    val householdPermissionNotice = when {
      !isHouseholdActive -> "Switch to a Household workspace to view shared collaboration analytics."
      !isAuthorizedHouseholdAnalytics -> "Your current household role does not permit viewing shared collaboration metrics."
      !canViewActivity -> "Activity feed visibility is restricted by your household permissions; showing permitted summaries only."
      else -> null
    }

    val householdAnalytics = HouseholdCategoryAnalytics(
      isHouseholdActive = isHouseholdActive,
      isAuthorizedToView = isAuthorizedHouseholdAnalytics,
      permissionNotice = householdPermissionNotice,
      sharedShoppingCompletionRate = TransparentMetric(
        id = "hh_shop_rate",
        label = "Shared Shopping Progress",
        value = if (isHouseholdActive && canViewShopping) shopCompletionPct else null,
        displayValue = when {
          !isHouseholdActive -> "Personal mode"
          !canViewShopping -> "Restricted"
          shopCompletionPct != null -> "$shopCompletionPct%"
          else -> "0%"
        },
        unit = "%",
        nature = if (isHouseholdActive && canViewShopping && shopCompletionPct != null) MetricNature.CALCULATED else MetricNature.UNAVAILABLE,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Shared household shopping lists",
        calculationMethod = "Checked shared shopping items / total shared items * 100",
        dateRangeLabel = "Active household lists",
        inclusionExclusionRules = "Gated by KitchenPermission.VIEW_SHOPPING.",
      ),
      tasksCompletedCount = TransparentMetric(
        id = "hh_tasks_done",
        label = "Tasks Completed",
        value = if (canViewTasks) completedTasks else null,
        displayValue = if (canViewTasks) completedTasks.toString() else "Restricted",
        unit = "tasks",
        nature = if (canViewTasks) MetricNature.MEASURED else MetricNature.UNAVAILABLE,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "KitchenTask completion logs",
        calculationMethod = "Count of completed tasks in workspace & date range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Gated by KitchenPermission.VIEW_TASKS.",
      ),
      inventoryContributionsCount = TransparentMetric(
        id = "hh_inv_contrib",
        label = "Shared Inventory Updates",
        value = if (isHouseholdActive && canViewActivity) invContributions else null,
        displayValue = when {
          !isHouseholdActive -> "Personal mode"
          !canViewActivity -> "Restricted"
          else -> invContributions.toString()
        },
        unit = "updates",
        nature = if (isHouseholdActive && canViewActivity) MetricNature.MEASURED else MetricNature.UNAVAILABLE,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "HouseholdActivityEntry (INVENTORY category)",
        calculationMethod = "Count of inventory change logs in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Gated by KitchenPermission.VIEW_ACTIVITY.",
      ),
      mealPlanParticipationCount = TransparentMetric(
        id = "hh_meal_contrib",
        label = "Shared Meal Coordination",
        value = if (isHouseholdActive && canViewMealPlan) mealParticipation else null,
        displayValue = when {
          !isHouseholdActive -> "Personal mode"
          !canViewMealPlan -> "Restricted"
          else -> mealParticipation.toString()
        },
        unit = "meals",
        nature = if (isHouseholdActive && canViewMealPlan) MetricNature.MEASURED else MetricNature.UNAVAILABLE,
        completeness = DataCompletenessLevel.COMPLETE,
        sourceDescription = "Assigned or member-edited shared MealPlanEntry items",
        calculationMethod = "Count of assigned or member-updated meals in range",
        dateRangeLabel = resolvedRange.displayLabel,
        inclusionExclusionRules = "Excludes personal private meals; gated by VIEW_MEAL_PLAN.",
      ),
      memberParticipationChart = memberChart,
    )

    // --- COMBINED ACTIVITY FEED ---
    val activityItems = mutableListOf<KitchenActivityFeedItem>()
    validEvents.forEach { ev ->
      activityItems.add(
        KitchenActivityFeedItem(
          id = "ev_${ev.id}",
          timestampMillis = ev.createdAtMillis,
          categoryLabel = "Inventory",
          title = "${ev.eventType.label}: ${ev.itemDisplayName}",
          detail = buildString {
            if (ev.quantityDelta != null) {
              append("${InventoryUnitAggregator.formatDecimal(ev.quantityDelta)} ${ev.unit}".trim())
            }
            if (!ev.relatedRecipeTitle.isNullOrBlank()) {
              if (isNotEmpty()) append(" • ")
              append(ev.relatedRecipeTitle)
            }
            if (ev.note.isNotBlank()) {
              if (isNotEmpty()) append(" • ")
              append(ev.note)
            }
          }.ifBlank { ev.eventType.label },
          actorName = null,
          workspaceId = activeWorkspaceId,
        ),
      )
    }
    rangeWaste.forEach { w ->
      activityItems.add(
        KitchenActivityFeedItem(
          id = "waste_${w.id}",
          timestampMillis = w.recordedAtMillis,
          categoryLabel = "Waste Log",
          title = "${w.reason.label}: ${w.itemName}",
          detail = w.disposedQuantity?.let { "${InventoryUnitAggregator.formatDecimal(it)} ${w.unit}" } ?: w.notes.ifBlank { w.category.label },
          actorName = w.recordedByMemberName,
          workspaceId = w.workspaceId,
        ),
      )
    }
    if (isHouseholdActive && canViewActivity) {
      householdActivities
        .filter { it.householdId == activeWorkspaceId && !it.isPrivate && it.createdAtMillis in startMs..endMs }
        .forEach { h ->
          activityItems.add(
            KitchenActivityFeedItem(
              id = "hh_${h.id}",
              timestampMillis = h.createdAtMillis,
              categoryLabel = h.category.label,
              title = h.title,
              detail = h.summary,
              actorName = h.actorName,
              workspaceId = h.householdId,
            ),
          )
        }
    }
    val sortedFeed = activityItems.distinctBy { it.id }.sortedByDescending { it.timestampMillis }

    // Predictions (computed alongside)
    val predictions = PredictiveKitchenEngine.buildPredictions(
      inventory = workspaceInventory,
      events = events,
      wasteRecords = rangeWaste,
      mealPlans = rangePlans,
      shoppingItems = visibleShopItems,
      nowMs = nowMs,
    )

    val workspaceName = activeHousehold?.name ?: "Personal Kitchen"
    return UnifiedKitchenAnalyticsSnapshot(
      filter = filter,
      dateRangeStartMillis = startMs,
      dateRangeEndMillis = endMs,
      dateRangeLabel = resolvedRange.displayLabel,
      periodComparisonNote = DateRangeResolver.previousPeriodComparisonNote(resolvedRange, timeZone = timeZone),
      activeWorkspaceName = workspaceName,
      computedAtMillis = nowMs,
      isOfflineMode = isOfflineMode,
      staleDataNote = if (isOfflineMode) "Calculated offline from cached local database records." else null,
      inventory = inventoryAnalytics,
      freshness = freshnessAnalytics,
      recipes = recipeAnalytics,
      shopping = shoppingAnalytics,
      mealPlanning = mealPlanningAnalytics,
      foodWaste = foodWasteAnalytics,
      household = householdAnalytics,
      predictions = predictions,
      activityFeed = sortedFeed,
    )
  }

  private fun formatTwoDecimals(value: Double): String {
    val rounded = (value * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else String.format(java.util.Locale.US, "%.2f", rounded)
  }
}
