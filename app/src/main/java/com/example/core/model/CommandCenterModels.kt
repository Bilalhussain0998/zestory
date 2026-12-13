package com.example.core.model

enum class SearchResultDomain(val label: String, val sortOrder: Int) {
  RECIPES("Recipes", 0),
  AI_RECIPES("AI & Studio Recipes", 1),
  SAVED_COLLECTIONS("Saved & Collections", 2),
  INVENTORY("Kitchen Inventory", 3),
  SHOPPING("Shopping Lists", 4),
  MEAL_PLANS("Meal Plans", 5),
  CALENDAR_TASKS("Calendar & Tasks", 6),
  COOKING_SESSIONS("Cooking Tasks & Timers", 7),
  FRESHNESS_WASTE("Freshness & Waste", 8),
  HOUSEHOLD("Household Workspace", 9),
  INGREDIENTS("Ingredients", 10),
}

enum class UniversalSearchSort(val label: String) {
  RELEVANCE("Relevance"),
  URGENCY("Urgency / Expiry"),
  TIME("Cook Time"),
  RECENT("Recent"),
  ALPHABETICAL("A–Z"),
}

enum class CommandDomainCategory(val label: String) {
  SEARCH_DISCOVERY("Search & Discovery"),
  NAVIGATION("Navigation"),
  INVENTORY("Kitchen Inventory"),
  RECIPE_DISCOVERY("Recipe Discovery"),
  RECIPE_CREATION("Recipe Studio"),
  SHOPPING_LIST("Shopping List"),
  MEAL_PLANNING("Meal Planning"),
  CALENDAR("Calendar & Tasks"),
  COOKING_ASSISTANCE("Guided Cooking"),
  FRESHNESS_WASTE("Freshness & Waste"),
  HOUSEHOLD("Household Collaboration"),
  DATA_MANAGEMENT("Data & Backup"),
}

enum class CommandRiskLevel(val label: String, val description: String) {
  LOW("Low Risk", "Read-only search, filter, or navigation — executes immediately"),
  MEDIUM("Medium Risk", "Creates or updates kitchen records — preview & confirm first"),
  HIGH("High Risk", "Bulk, destructive, or household permission change — explicit confirmation required"),
}

enum class CommandIntentType {
  COOK_FROM_INVENTORY,
  SHOW_EXPIRING_SOON,
  USE_FIRST_RECOMMENDATION,
  ADD_MISSING_RECIPE_INGREDIENTS_TO_SHOPPING,
  ADD_ITEMS_TO_SHOPPING,
  CREATE_SHOPPING_LIST_FOR_MEAL_PLAN,
  ADD_PURCHASED_TO_INVENTORY,
  PLAN_MEALS_BY_CRITERIA,
  SHOW_SAVED_RECIPES_FILTER,
  SHOW_UNFINISHED_COOKING,
  FIND_RECIPES_PREF_MATCH,
  CREATE_RECIPE_IN_STUDIO,
  CREATE_HOUSEHOLD_TASK,
  BULK_CLEAR_COMPLETED,
  NAVIGATE_SCREEN,
  SEARCH_ALL_DOMAINS,
}

enum class ContextualActionType {
  OPEN_ROUTE,
  SAVE_RECIPE,
  ADD_RECIPE_TO_COLLECTION,
  ADD_MISSING_TO_SHOPPING,
  SCHEDULE_MEAL_PLAN,
  RUN_WORKFLOW,
  OPEN_WORKFLOW_MONITOR,
  TOGGLE_SHOPPING_CHECK,
  OPEN_HOUSEHOLD_TASK,
}

data class SearchContextualAction(
  val id: String,
  val label: String,
  val actionType: ContextualActionType,
  val riskLevel: CommandRiskLevel,
  val targetRoute: String? = null,
  val targetEntityId: String = "",
  val secondaryEntityId: String? = null,
  val confirmationNote: String? = null,
)

data class UniversalSearchFilter(
  val query: String = "",
  val selectedDomains: Set<SearchResultDomain> = emptySet(), // empty = all domains
  val dietaryTag: DietaryTag? = null,
  val maxCookMinutes: Int? = null,
  val expiringOnly: Boolean = false,
  val allergySafeOnly: Boolean = true,
  val sortOption: UniversalSearchSort = UniversalSearchSort.RELEVANCE,
)

data class UniversalSearchItem(
  val id: String,
  val domain: SearchResultDomain,
  val title: String,
  val subtitle: String,
  val badgeLabel: String,
  val targetRoute: String,
  val relevanceScore: Double,
  val urgencyScore: Double = 0.0,
  val estimatedMinutes: Int? = null,
  val updatedAtMillis: Long = 0L,
  val matchReasons: List<String> = emptyList(),
  val truthLabel: String = "Verified Local Data",
  val contextualActions: List<SearchContextualAction> = emptyList(),
  val recipeId: String? = null,
  val inventoryItemId: String? = null,
  val shoppingListId: String? = null,
  val householdId: String? = null,
)

data class UniversalSearchWorkspaceResult(
  val query: String,
  val filter: UniversalSearchFilter,
  val resultsByDomain: Map<SearchResultDomain, List<UniversalSearchItem>>,
  val flatRankedResults: List<UniversalSearchItem>,
  val totalCount: Int,
  val explanationSummary: String,
  val semanticProviderUsed: Boolean = false,
  val providerStatusNote: String = "Indexed offline search across local repositories (no cloud semantic server required).",
)

data class CommandClarificationOption(
  val label: String,
  val value: String,
  val detail: String? = null,
)

data class CommandClarificationQuestion(
  val id: String,
  val parameterKey: String,
  val prompt: String,
  val options: List<CommandClarificationOption>,
)

enum class CrossFeatureWorkflowType(val label: String) {
  INVENTORY_TO_RECIPE("Inventory → Recipe Discovery"),
  RECIPE_TO_SHOPPING("Recipe → Missing Ingredients Shopping"),
  SHOPPING_TO_INVENTORY("Shopping → Confirmed Purchase Inventory"),
  INVENTORY_TO_MEAL_PLANNING("Inventory → Weekly Meal Planning"),
  MEAL_PLAN_TO_SHOPPING("Meal Plan → Consolidated Shopping List"),
  FRESHNESS_TO_WASTE_PREVENTION("Freshness → Use-First & Waste Prevention"),
  HOUSEHOLD_TO_TASKS("Household → Responsibility & Task Workflow"),
  NATURAL_LANGUAGE_COMMAND("Global Command Execution"),
}

enum class WorkflowRunStatus(val label: String, val isTerminal: Boolean = false) {
  DRAFT("Draft"),
  AWAITING_CONFIRMATION("Awaiting Confirmation"),
  READY("Ready"),
  RUNNING("Running"),
  PAUSED("Paused"),
  COMPLETED("Completed", isTerminal = true),
  FAILED("Failed", isTerminal = true),
  CANCELLED("Cancelled", isTerminal = true),
  NEEDS_ATTENTION("Needs Attention"),
}

enum class WorkflowStepStatus(val label: String) {
  PENDING("Pending"),
  WAITING_DEPENDENCY("Waiting Dependency"),
  AWAITING_CONFIRMATION("Awaiting Approval"),
  RUNNING("Running"),
  COMPLETED("Completed"),
  FAILED("Failed"),
  SKIPPED("Skipped"),
  ROLLED_BACK("Rolled Back"),
}

data class CrossFeatureWorkflowRequest(
  val workflowType: CrossFeatureWorkflowType,
  val title: String,
  val summary: String,
  val riskLevel: CommandRiskLevel = CommandRiskLevel.MEDIUM,
  val recipeId: String? = null,
  val shoppingListId: String? = null,
  val dateKey: String? = null,
  val mealCount: Int = 3,
  val dietaryTagName: String? = null,
  val itemNames: List<String> = emptyList(),
  val shoppingItemIds: List<String> = emptyList(),
  val inventoryItemIds: List<String> = emptyList(),
  val taskTitle: String? = null,
  val targetMemberId: String? = null,
  val targetMemberName: String? = null,
  val workspaceId: String? = null,
  val sourceCommandText: String? = null,
  val requiresConfirmation: Boolean = true,
  val rollbackSupported: Boolean = false,
  val runInBackground: Boolean = false,
)

data class WorkflowStepRecord(
  val stepId: String,
  val workflowId: String,
  val stepOrder: Int,
  val title: String,
  val description: String,
  val dependsOnStepIds: List<String> = emptyList(),
  val canRunInParallel: Boolean = false,
  val status: WorkflowStepStatus = WorkflowStepStatus.PENDING,
  val affectedEntityIds: List<String> = emptyList(),
  val rollbackPayload: String? = null,
  val errorMessage: String? = null,
  val updatedAtMillis: Long = 0L,
)

data class WorkflowExecutionRecord(
  val id: String,
  val workflowType: CrossFeatureWorkflowType,
  val title: String,
  val summary: String,
  val sourceCommandText: String? = null,
  val status: WorkflowRunStatus,
  val riskLevel: CommandRiskLevel,
  val workspaceId: String? = null,
  val actorUserId: String? = null,
  val steps: List<WorkflowStepRecord> = emptyList(),
  val completedStepCount: Int = 0,
  val totalStepCount: Int = 0,
  val affectedRoute: String? = null,
  val affectedEntitySummary: String = "",
  val rollbackToken: String? = null,
  val canRollback: Boolean = false,
  val isRolledBack: Boolean = false,
  val errorMessage: String? = null,
  val requiresConfirmation: Boolean = false,
  val requestPayloadJson: String = "",
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
  val completedAtMillis: Long? = null,
)

data class CommandInterpretation(
  val commandId: String,
  val rawQuery: String,
  val intent: CommandIntentType,
  val domain: CommandDomainCategory,
  val targetSummary: String,
  val actionDescription: String,
  val riskLevel: CommandRiskLevel,
  val extractedParams: Map<String, String> = emptyMap(),
  val missingParameters: List<CommandClarificationQuestion> = emptyList(),
  val permissionRequired: KitchenPermission? = null,
  val permissionAllowed: Boolean = true,
  val permissionBlockReason: String? = null,
  val expectedResultSummary: String = "",
  val navigationRoute: String? = null,
  val workflowRequest: CrossFeatureWorkflowRequest? = null,
  val truthDistinctionLabel: String = "Deterministic Local Parser",
  val duplicateWarning: String? = null,
  val rollbackSupported: Boolean = false,
  val rollbackSummary: String? = null,
  val aiEnhanced: Boolean = false,
)

data class CommandShortcutSuggestion(
  val id: String,
  val dedupKey: String,
  val title: String,
  val subtitle: String,
  val commandText: String,
  val badgeLabel: String,
  val domain: CommandDomainCategory,
  val targetRoute: String? = null,
)

enum class BackgroundActivityCategory(val label: String) {
  WORKFLOW("Workflow"),
  EXPORT("Data Export"),
  IMPORT("Data Import"),
  BACKUP("Backup"),
  RESTORE("Restore"),
  CLOUD_SYNC("Cloud Sync"),
  AI_JOB("AI Task"),
}

data class BackgroundActivityItem(
  val id: String,
  val category: BackgroundActivityCategory,
  val title: String,
  val subtitle: String,
  val status: WorkflowRunStatus,
  val progressFraction: Float? = null,
  val relatedWorkflowId: String? = null,
  val relatedRoute: String? = null,
  val canRetry: Boolean = false,
  val canCancel: Boolean = false,
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
)

data class CommandHistoryRecord(
  val id: String,
  val commandText: String,
  val intentName: String,
  val domainName: String,
  val riskLevel: CommandRiskLevel,
  val statusLabel: String,
  val workflowId: String? = null,
  val executedAtMillis: Long,
  val localUserId: String,
)

data class SavedSearchShortcut(
  val id: String,
  val label: String,
  val queryText: String,
  val domainFilterName: String? = null,
  val isCommand: Boolean = false,
  val localUserId: String,
  val createdAtMillis: Long,
  val lastUsedAtMillis: Long,
)
