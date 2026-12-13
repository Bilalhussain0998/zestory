package com.example.core.model

enum class DashboardWidgetType(
  val title: String,
  val subtitle: String,
  val categoryLabel: String,
) {
  KITCHEN_INSIGHTS(
    title = "Personalized Kitchen Insights",
    subtitle = "Prioritized facts, alerts & actionable tips",
    categoryLabel = "Intelligence",
  ),
  INVENTORY_SUMMARY(
    title = "Kitchen Inventory Snapshot",
    subtitle = "Tracked stock, low stock & movement trend",
    categoryLabel = "Inventory",
  ),
  FRESHNESS_OVERVIEW(
    title = "Freshness & Safety Overview",
    subtitle = "Use-soon batches, inspection flags & opened packs",
    categoryLabel = "Freshness",
  ),
  EXPIRING_SOON(
    title = "Ingredients Needing Attention",
    subtitle = "Items approaching Use-By or Best-Before dates",
    categoryLabel = "Freshness",
  ),
  UPCOMING_MEALS(
    title = "Upcoming Planned Meals",
    subtitle = "Next scheduled meals from your kitchen calendar",
    categoryLabel = "Meal Plan",
  ),
  RECIPE_SUGGESTIONS(
    title = "Recipe Recommendations",
    subtitle = "Diet-filtered dishes tailored to your profile",
    categoryLabel = "Recipes",
  ),
  BEST_INGREDIENT_MATCHES(
    title = "Best Pantry Matches",
    subtitle = "Allergy-safe recipes ranked by stock coverage",
    categoryLabel = "Recipes",
  ),
  SHOPPING_PROGRESS(
    title = "Shopping List Progress",
    subtitle = "Active list completion & recent recorded spend",
    categoryLabel = "Shopping",
  ),
  RESTOCKING_SUGGESTIONS(
    title = "Suggested Restocking",
    subtitle = "Low-stock thresholds & recurring restock alerts",
    categoryLabel = "Inventory",
  ),
  FOOD_WASTE_SUMMARY(
    title = "Food Waste & Prevention",
    subtitle = "Avoidable disposals vs active consumption saves",
    categoryLabel = "Food Waste",
  ),
  KITCHEN_TASKS(
    title = "Meal Prep & Kitchen Tasks",
    subtitle = "Upcoming prep steps & scheduled reminders",
    categoryLabel = "Planning",
  ),
  HOUSEHOLD_ACTIVITY(
    title = "Household Collaboration",
    subtitle = "Shared shopping, meal & member updates",
    categoryLabel = "Household",
  ),
  SAVED_RECIPES(
    title = "Saved Recipe Shortcuts",
    subtitle = "Quick access to your bookmarked favorites",
    categoryLabel = "Recipes",
  ),
  RECENT_ACTIVITY(
    title = "Recent Kitchen Activity",
    subtitle = "Chronological inventory & cooking event log",
    categoryLabel = "Activity",
  ),
}

enum class DashboardWidgetSize(val label: String) {
  COMPACT("Compact"),
  STANDARD("Standard"),
  EXPANDED("Expanded"),
}

enum class DashboardStagePreset(
  val label: String,
  val description: String,
) {
  NEW_USER(
    label = "New Kitchen",
    description = "Focused starter view highlighting insights, pantry setup & discovery.",
  ),
  GUEST_USER(
    label = "Guest Mode",
    description = "Streamlined local-only essentials without account or household widgets.",
  ),
  SMALL_INVENTORY(
    label = "Compact Pantry",
    description = "Highlights expiring items, quick recipe matches & shopping progress.",
  ),
  EXTENSIVE_INVENTORY(
    label = "Stocked Kitchen",
    description = "Full inventory, freshness, waste prevention & restocking controls.",
  ),
  PERSONAL(
    label = "Personal Kitchen",
    description = "Balanced daily view for solo meal planning, recipes & stock health.",
  ),
  HOUSEHOLD(
    label = "Shared Household",
    description = "Prioritizes shared shopping, tasks, member activity & meal coordination.",
  ),
}

data class DashboardWidgetConfig(
  val widgetType: DashboardWidgetType,
  val orderIndex: Int,
  val isVisible: Boolean = true,
  val size: DashboardWidgetSize = DashboardWidgetSize.STANDARD,
  val isCollapsed: Boolean = false,
  val maxItemsToShow: Int = 3,
  val showChartOrSparkline: Boolean = true,
)

data class DashboardLayoutSnapshot(
  val id: String,
  val workspaceKey: String,
  val presetUsed: DashboardStagePreset,
  val widgets: List<DashboardWidgetConfig>,
  val previousWidgets: List<DashboardWidgetConfig>? = null,
  val syncStatus: ResourceSyncStatus = ResourceSyncStatus.LOCAL_ONLY,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class AnalyticsTimeRangePreset(val label: String) {
  TODAY("Today"),
  LAST_7_DAYS("7 Days"),
  LAST_30_DAYS("30 Days"),
  LAST_90_DAYS("90 Days"),
  THIS_MONTH("This Month"),
  PREVIOUS_MONTH("Last Month"),
  CUSTOM("Custom"),
}

data class AnalyticsFilter(
  val timeRangePreset: AnalyticsTimeRangePreset = AnalyticsTimeRangePreset.LAST_30_DAYS,
  val customStartDateKey: String? = null,
  val customEndDateKey: String? = null,
  val workspaceId: String? = null,
  val ingredientCategory: InventoryCategory? = null,
  val mealType: MealType? = null,
  val storageLocationId: String? = null,
  val purchaseSource: InventoryInputSource? = null,
  val householdMemberId: String? = null,
)

enum class MetricNature(val badgeText: String) {
  MEASURED("Measured"),
  CALCULATED("Calculated"),
  ESTIMATED("Estimate"),
  UNAVAILABLE("Unavailable"),
}

enum class DataCompletenessLevel(val label: String) {
  COMPLETE("Complete"),
  PARTIAL("Partial Data"),
  INCOMPLETE_OR_MISSING("Missing / Incomplete"),
}

data class TransparentMetric<T>(
  val id: String,
  val label: String,
  val value: T?,
  val displayValue: String,
  val unit: String = "",
  val nature: MetricNature,
  val completeness: DataCompletenessLevel,
  val sourceDescription: String,
  val calculationMethod: String,
  val dateRangeLabel: String,
  val inclusionExclusionRules: String,
  val assumptionsNote: String? = null,
  val excludedRecordCount: Int = 0,
)

data class AnalyticsSeriesPoint(
  val label: String,
  val value: Float,
  val secondaryValue: Float? = null,
  val accessibleDescription: String = "$label: $value",
)

enum class InsightKind(val label: String) {
  FACT_OBSERVATION("Observed Fact"),
  CURRENT_MEASUREMENT("Measured"),
  CALCULATED_METRIC("Calculated"),
  PREDICTION_ESTIMATE("Estimate"),
}

data class KitchenInsightItem(
  val id: String,
  val dedupKey: String,
  val title: String,
  val explanation: String,
  val whyItMatters: String,
  val suggestedActionLabel: String,
  val actionTargetRoute: String,
  val kind: InsightKind,
  val confidenceLabel: String,
  val reasoningSteps: List<String> = emptyList(),
  val sourceAttribution: String,
  val priorityScore: Int = 50,
  val isEstimate: Boolean = false,
  val relatedRecipeId: String? = null,
  val feedbackUseful: Boolean? = null,
)

data class PredictiveForecastItem(
  val id: String,
  val title: String,
  val topicName: String,
  val categoryLabel: String,
  val forecastHorizonLabel: String,
  val predictionSummary: String,
  val reasoning: String,
  val dataSupportCount: Int,
  val kind: InsightKind,
  val isEstimate: Boolean = true,
  val disclaimer: String = "Deterministic estimate from recorded local history — verify before purchasing.",
)

data class KitchenActivityFeedItem(
  val id: String,
  val timestampMillis: Long,
  val categoryLabel: String,
  val title: String,
  val detail: String,
  val actorName: String? = null,
  val workspaceId: String? = null,
)

data class InventoryCategoryAnalytics(
  val totalActiveItems: TransparentMetric<Int>,
  val totalActiveBatches: TransparentMetric<Int>,
  val utilizationRatePercent: TransparentMetric<Int>,
  val lowStockItemsCount: TransparentMetric<Int>,
  val restockingPatternCount: TransparentMetric<Int>,
  val categoryDistribution: List<AnalyticsSeriesPoint>,
  val quantityMovementTrend: List<AnalyticsSeriesPoint>,
  val frequentlyUsedIngredients: List<Pair<String, Int>>,
  val underusedIngredients: List<Pair<String, Int>>,
  val unmeasuredOrIncompatibleNote: String? = null,
)

data class FreshnessCategoryAnalytics(
  val approachingRecordedDateCount: TransparentMetric<Int>,
  val inspectionOrReviewNeededCount: TransparentMetric<Int>,
  val openedPackagesCount: TransparentMetric<Int>,
  val unopenedPackagesCount: TransparentMetric<Int>,
  val freshnessActionsLogged: TransparentMetric<Int>,
  val statusDistribution: List<AnalyticsSeriesPoint>,
  val dateSourceConfidenceBreakdown: List<AnalyticsSeriesPoint>,
)

data class RecipeCategoryAnalytics(
  val recipesCookedCount: TransparentMetric<Int>,
  val averageCookTimeMinutes: TransparentMetric<Int>,
  val savedTotalCount: TransparentMetric<Int>,
  val savedAlsoCookedCount: TransparentMetric<Int>,
  val mostPreparedRecipes: List<Pair<String, Int>>,
  val cuisinePreferences: List<AnalyticsSeriesPoint>,
  val cookingTimeDistribution: List<AnalyticsSeriesPoint>,
  val ingredientUtilizationRatePercent: TransparentMetric<Int>,
)

data class ShoppingCategoryAnalytics(
  val purchaseCount: TransparentMetric<Int>,
  val activeShoppingCompletionPercent: TransparentMetric<Int>,
  val plannedVsPurchasedRatePercent: TransparentMetric<Int>,
  val recordedSpendingTotal: TransparentMetric<Double>,
  val frequentlyPurchasedIngredients: List<Pair<String, Int>>,
  val repeatedPurchaseCount: Int,
  val spendingTrend: List<AnalyticsSeriesPoint>,
)

data class MealPlanningCategoryAnalytics(
  val plannedMealsCount: TransparentMetric<Int>,
  val completedMealsCount: TransparentMetric<Int>,
  val planningConsistencyPercent: TransparentMetric<Int>,
  val mealVarietyDistinctCount: TransparentMetric<Int>,
  val leftoverUtilizationPercent: TransparentMetric<Int>,
  val weeklyPlanningTrend: List<AnalyticsSeriesPoint>,
)

data class FoodWasteCategoryAnalytics(
  val confirmedWasteRecordsCount: TransparentMetric<Int>,
  val avoidableWasteCount: TransparentMetric<Int>,
  val wastePreventedActionsCount: TransparentMetric<Int>,
  val measuredFinancialLoss: TransparentMetric<Double>,
  val wasteQuantitiesByUnitSummary: List<String>,
  val wasteReasonsDistribution: List<AnalyticsSeriesPoint>,
  val wasteTrend: List<AnalyticsSeriesPoint>,
  val topWastedIngredients: List<Pair<String, Int>>,
)

data class HouseholdCategoryAnalytics(
  val isHouseholdActive: Boolean,
  val isAuthorizedToView: Boolean,
  val permissionNotice: String? = null,
  val sharedShoppingCompletionRate: TransparentMetric<Int>,
  val tasksCompletedCount: TransparentMetric<Int>,
  val inventoryContributionsCount: TransparentMetric<Int>,
  val mealPlanParticipationCount: TransparentMetric<Int>,
  val memberParticipationChart: List<AnalyticsSeriesPoint>,
)

data class UnifiedKitchenAnalyticsSnapshot(
  val filter: AnalyticsFilter,
  val dateRangeStartMillis: Long,
  val dateRangeEndMillis: Long,
  val dateRangeLabel: String,
  val periodComparisonNote: String,
  val activeWorkspaceName: String,
  val computedAtMillis: Long,
  val isOfflineMode: Boolean = true,
  val staleDataNote: String? = null,
  val inventory: InventoryCategoryAnalytics,
  val freshness: FreshnessCategoryAnalytics,
  val recipes: RecipeCategoryAnalytics,
  val shopping: ShoppingCategoryAnalytics,
  val mealPlanning: MealPlanningCategoryAnalytics,
  val foodWaste: FoodWasteCategoryAnalytics,
  val household: HouseholdCategoryAnalytics,
  val predictions: List<PredictiveForecastItem>,
  val activityFeed: List<KitchenActivityFeedItem>,
)

enum class AssistantActionKind {
  ADD_SHOPPING_ITEM_CONFIRMED,
  NAVIGATE_RECIPE_DETAIL,
  NAVIGATE_FOOD_SAFETY,
  NAVIGATE_SHOPPING,
  NAVIGATE_PLANNER,
}

data class AssistantActionPreview(
  val id: String,
  val title: String,
  val description: String,
  val targetRoute: String? = null,
  val actionKind: AssistantActionKind,
  val payloadItemName: String? = null,
  val payloadQty: String? = null,
  val payloadRecipeId: String? = null,
  val stateChangeSummary: String,
  val requiresConfirmation: Boolean = false,
  val isExecuted: Boolean = false,
)

data class AssistantChatMessage(
  val id: String,
  val isUser: Boolean,
  val text: String,
  val clarificationPrompt: String? = null,
  val sourcesUsed: List<String> = emptyList(),
  val distinctionTags: List<String> = emptyList(),
  val safetyNotes: List<String> = emptyList(),
  val proposedAction: AssistantActionPreview? = null,
  val aiProvenanceLabel: String = "Authorized Local Intelligence",
)

enum class AnalyticsReportScope(val label: String) {
  EXECUTIVE_SUMMARY("Executive Summary"),
  INVENTORY_SUMMARY("Inventory & Freshness"),
  SHOPPING_SUMMARY("Shopping & Spend"),
  FOOD_WASTE_REPORT("Food Waste Report"),
  HOUSEHOLD_REPORT("Household Report"),
  DATE_RANGE_FULL("Full Period Report"),
}

data class ReportSection(
  val heading: String,
  val rows: List<Pair<String, String>>,
)

data class ExportedReportPayload(
  val scope: AnalyticsReportScope,
  val workspaceLabel: String,
  val dateRangeLabel: String,
  val generatedAtMillis: Long,
  val title: String,
  val summaryText: String,
  val csvContent: String,
  val sections: List<ReportSection>,
  val incompleteDataWarnings: List<String> = emptyList(),
  val excludedUnauthorizedNotes: List<String> = emptyList(),
)
