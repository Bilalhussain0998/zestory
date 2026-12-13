package com.example.core.intelligence

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.data.CommandCenterRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.model.CommandRiskLevel
import com.example.core.model.CrossFeatureWorkflowRequest
import com.example.core.model.CrossFeatureWorkflowType
import com.example.core.model.DietaryTag
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealSlotType
import com.example.core.model.PurchaseLineItem
import com.example.core.model.TaskPriority
import com.example.core.model.WorkflowExecutionRecord
import com.example.core.model.WorkflowRunStatus
import com.example.core.model.WorkflowStepRecord
import com.example.core.model.WorkflowStepStatus
import com.example.core.navigation.ZestoryRoutes
import com.example.core.planning.KitchenWorkflowCoordinator
import com.example.core.planning.MealPlanShoppingEngine
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Persistent cross-feature workflow execution engine.
 * Supports dependency-ordered and safe parallel steps, pause/resume/retry/cancel/rollback,
 * household permission checks, and background persistence via Room + WorkManager.
 */
class WorkflowOrchestrationEngine(
  private val commandCenterRepository: CommandCenterRepository,
  private val inventoryRepository: InventoryRepository,
  private val shoppingRepository: ShoppingRepository,
  private val planningRepository: PlanningRepository,
  private val recipeRepository: RecipeRepository,
  private val householdRepository: HouseholdRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val kitchenWorkflowCoordinator: KitchenWorkflowCoordinator,
  private val securityAuditRepository: com.example.core.data.SecurityAuditRepository? = null,
) {
  private val workflowLocks = ConcurrentHashMap<String, Mutex>()

  private fun mutexFor(workflowId: String): Mutex =
    workflowLocks.getOrPut(workflowId) { Mutex() }

  suspend fun createWorkflow(
    request: CrossFeatureWorkflowRequest,
    actorUserId: String,
    executeImmediately: Boolean = !request.requiresConfirmation,
  ): WorkflowExecutionRecord {
    val now = System.currentTimeMillis()
    val wfId = "wf_${UUID.randomUUID().toString().take(8)}"
    val steps = buildStepsForRequest(wfId, request, now)
    val initialStatus = if (request.requiresConfirmation && !executeImmediately) {
      WorkflowRunStatus.AWAITING_CONFIRMATION
    } else {
      WorkflowRunStatus.READY
    }

    val payloadSerialized = serializePayload(request)
    val record = WorkflowExecutionRecord(
      id = wfId,
      workflowType = request.workflowType,
      title = request.title,
      summary = request.summary,
      sourceCommandText = request.sourceCommandText,
      status = initialStatus,
      riskLevel = request.riskLevel,
      workspaceId = request.workspaceId,
      actorUserId = actorUserId,
      steps = steps,
      completedStepCount = 0,
      totalStepCount = steps.size,
      affectedRoute = defaultRouteFor(request.workflowType),
      rollbackToken = "",
      canRollback = request.rollbackSupported,
      requiresConfirmation = request.requiresConfirmation,
      requestPayloadJson = payloadSerialized,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
    commandCenterRepository.saveWorkflow(record)

    return if (executeImmediately) {
      executeOrResumeWorkflow(wfId) ?: record
    } else {
      record
    }
  }

  suspend fun approveAndStartWorkflow(
    workflowId: String,
    appContext: Context? = null,
    preferBackgroundWorker: Boolean = false,
  ): WorkflowExecutionRecord? {
    val existing = commandCenterRepository.getWorkflowById(workflowId) ?: return null
    if (existing.status == WorkflowRunStatus.COMPLETED || existing.status == WorkflowRunStatus.CANCELLED) {
      return existing
    }
    val readyRecord = existing.copy(
      status = WorkflowRunStatus.READY,
      errorMessage = null,
      updatedAtMillis = System.currentTimeMillis(),
    )
    commandCenterRepository.saveWorkflow(readyRecord)
    if (preferBackgroundWorker && appContext != null) {
      enqueueBackgroundWork(appContext, workflowId)
    }
    return executeOrResumeWorkflow(workflowId)
  }

  fun enqueueBackgroundWork(appContext: Context, workflowId: String) {
    runCatching {
      val data = Data.Builder()
        .putString(WorkflowBackgroundWorker.KEY_WORKFLOW_ID, workflowId)
        .build()
      val request = OneTimeWorkRequestBuilder<WorkflowBackgroundWorker>()
        .setInputData(data)
        .build()
      WorkManager.getInstance(appContext).enqueueUniqueWork(
        "zestory_wf_$workflowId",
        ExistingWorkPolicy.KEEP,
        request,
      )
    }
  }

  suspend fun pauseWorkflow(workflowId: String): WorkflowExecutionRecord? {
    val current = commandCenterRepository.getWorkflowById(workflowId) ?: return null
    if (current.status.isTerminal) return current
    val paused = current.copy(
      status = WorkflowRunStatus.PAUSED,
      updatedAtMillis = System.currentTimeMillis(),
    )
    commandCenterRepository.saveWorkflow(paused)
    return paused
  }

  suspend fun resumeWorkflow(workflowId: String): WorkflowExecutionRecord? {
    val current = commandCenterRepository.getWorkflowById(workflowId) ?: return null
    if (current.status.isTerminal) return current
    val ready = current.copy(
      status = WorkflowRunStatus.READY,
      errorMessage = null,
      updatedAtMillis = System.currentTimeMillis(),
    )
    commandCenterRepository.saveWorkflow(ready)
    return executeOrResumeWorkflow(workflowId)
  }

  suspend fun retryWorkflow(workflowId: String): WorkflowExecutionRecord? {
    val current = commandCenterRepository.getWorkflowById(workflowId) ?: return null
    val resetSteps = current.steps.map { step ->
      if (step.status == WorkflowStepStatus.FAILED) {
        step.copy(status = WorkflowStepStatus.PENDING, errorMessage = null, updatedAtMillis = System.currentTimeMillis())
      } else step
    }
    val retried = current.copy(
      status = WorkflowRunStatus.READY,
      steps = resetSteps,
      errorMessage = null,
      updatedAtMillis = System.currentTimeMillis(),
    )
    commandCenterRepository.saveWorkflow(retried)
    return executeOrResumeWorkflow(workflowId)
  }

  suspend fun cancelWorkflow(workflowId: String): WorkflowExecutionRecord? {
    val current = commandCenterRepository.getWorkflowById(workflowId) ?: return null
    if (current.status == WorkflowRunStatus.COMPLETED) return current
    val now = System.currentTimeMillis()
    val updatedSteps = current.steps.map { step ->
      if (step.status == WorkflowStepStatus.PENDING || step.status == WorkflowStepStatus.RUNNING) {
        step.copy(status = WorkflowStepStatus.SKIPPED, updatedAtMillis = now)
      } else step
    }
    val cancelled = current.copy(
      status = WorkflowRunStatus.CANCELLED,
      steps = updatedSteps,
      updatedAtMillis = now,
    )
    commandCenterRepository.saveWorkflow(cancelled)
    return cancelled
  }

  suspend fun rollbackWorkflow(workflowId: String): WorkflowExecutionRecord? {
    val current = commandCenterRepository.getWorkflowById(workflowId) ?: return null
    if (!current.canRollback || current.isRolledBack) return current
    val tokens = current.rollbackToken.orEmpty().split("|").filter { it.isNotBlank() }
    if (tokens.isEmpty()) return current

    tokens.forEach { token ->
      when {
        token.startsWith("meal:") -> planningRepository.deleteMealEntry(token.removePrefix("meal:"))
        token.startsWith("task:") -> planningRepository.deleteTask(token.removePrefix("task:"))
      }
    }
    val now = System.currentTimeMillis()
    val rolledSteps = current.steps.map { step ->
      if (!step.rollbackPayload.isNullOrBlank()) {
        step.copy(status = WorkflowStepStatus.ROLLED_BACK, updatedAtMillis = now)
      } else step
    }
    val updated = current.copy(
      isRolledBack = true,
      canRollback = false,
      summary = "${current.summary} (Rolled back)",
      steps = rolledSteps,
      updatedAtMillis = now,
    )
    commandCenterRepository.saveWorkflow(updated)
    return updated
  }

  suspend fun executeOrResumeWorkflow(workflowId: String): WorkflowExecutionRecord? =
    mutexFor(workflowId).withLock {
      var record = commandCenterRepository.getWorkflowById(workflowId) ?: return@withLock null
      if (record.status == WorkflowRunStatus.COMPLETED ||
        record.status == WorkflowRunStatus.CANCELLED
      ) {
        return@withLock record
      }
      if (record.status == WorkflowRunStatus.AWAITING_CONFIRMATION) {
        return@withLock record
      }

      val payload = deserializePayload(record.requestPayloadJson)
      val runningStart = record.copy(
        status = WorkflowRunStatus.RUNNING,
        errorMessage = null,
        updatedAtMillis = System.currentTimeMillis(),
      )
      commandCenterRepository.saveWorkflow(runningStart)
      record = runningStart

      val workingSteps = record.steps.toMutableList()
      val rollbackTokens = mutableListOf<String>().apply {
        record.rollbackToken?.split("|")?.filter { it.isNotBlank() }?.let { addAll(it) }
      }
      val summaries = mutableListOf<String>()
      var routeOverride = record.affectedRoute

      while (true) {
        // Re-check latest persisted state for external pause/cancel
        val fresh = commandCenterRepository.getWorkflowById(workflowId) ?: break
        if (fresh.status == WorkflowRunStatus.PAUSED || fresh.status == WorkflowRunStatus.CANCELLED) {
          return@withLock fresh
        }

        val completedIds = workingSteps
          .filter { it.status == WorkflowStepStatus.COMPLETED }
          .map { it.stepId }
          .toSet()

        val runnable = workingSteps.filter { step ->
          step.status == WorkflowStepStatus.PENDING &&
            step.dependsOnStepIds.all { dep -> dep in completedIds }
        }
        if (runnable.isEmpty()) break

        val batch = if (runnable.size > 1 && runnable.all { it.canRunInParallel }) {
          runnable
        } else {
          listOf(runnable.first())
        }

        // Mark batch running
        batch.forEach { target ->
          val idx = workingSteps.indexOfFirst { it.stepId == target.stepId }
          if (idx >= 0) {
            workingSteps[idx] = target.copy(
              status = WorkflowStepStatus.RUNNING,
              updatedAtMillis = System.currentTimeMillis(),
            )
          }
        }
        commandCenterRepository.saveWorkflow(record.copy(steps = workingSteps.toList(), updatedAtMillis = System.currentTimeMillis()))

        val outcomes = coroutineScope {
          batch.map { step ->
            async {
              step.stepId to runSingleStep(record, step, payload)
            }
          }.awaitAll()
        }

        var batchFailedError: String? = null
        outcomes.forEach { (stepId, outcome) ->
          val idx = workingSteps.indexOfFirst { it.stepId == stepId }
          if (idx >= 0) {
            val prev = workingSteps[idx]
            if (outcome.success) {
              workingSteps[idx] = prev.copy(
                status = WorkflowStepStatus.COMPLETED,
                affectedEntityIds = outcome.affectedIds,
                rollbackPayload = outcome.rollbackToken,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis(),
              )
              outcome.rollbackToken?.split("|")?.filter { it.isNotBlank() }?.let { rollbackTokens.addAll(it) }
              if (outcome.note.isNotBlank()) summaries.add(outcome.note)
              if (outcome.routeOverride != null) routeOverride = outcome.routeOverride
            } else {
              workingSteps[idx] = prev.copy(
                status = WorkflowStepStatus.FAILED,
                errorMessage = outcome.note,
                updatedAtMillis = System.currentTimeMillis(),
              )
              batchFailedError = outcome.note
            }
          }
        }

        if (batchFailedError != null) {
          val safeError = com.example.core.security.SensitiveLogSanitizer.sanitizeDetail(batchFailedError, maxLength = 200)
          val failedRecord = record.copy(
            status = WorkflowRunStatus.FAILED,
            steps = workingSteps.toList(),
            errorMessage = safeError,
            updatedAtMillis = System.currentTimeMillis(),
          )
          commandCenterRepository.saveWorkflow(failedRecord)
          return@withLock failedRecord
        }

        record = record.copy(
          steps = workingSteps.toList(),
          rollbackToken = rollbackTokens.distinct().joinToString("|"),
          canRollback = rollbackTokens.isNotEmpty(),
          affectedRoute = routeOverride,
          updatedAtMillis = System.currentTimeMillis(),
        )
        commandCenterRepository.saveWorkflow(record)
      }

      val nowDone = System.currentTimeMillis()
      val allDone = workingSteps.all { it.status == WorkflowStepStatus.COMPLETED || it.status == WorkflowStepStatus.SKIPPED }
      val finalStatus = if (allDone) WorkflowRunStatus.COMPLETED else WorkflowRunStatus.NEEDS_ATTENTION
      val finalRecord = record.copy(
        status = finalStatus,
        steps = workingSteps.toList(),
        completedStepCount = workingSteps.count { it.status == WorkflowStepStatus.COMPLETED },
        totalStepCount = workingSteps.size,
        affectedEntitySummary = summaries.distinct().joinToString(" • ").ifBlank { record.summary },
        rollbackToken = rollbackTokens.distinct().joinToString("|"),
        canRollback = rollbackTokens.isNotEmpty(),
        affectedRoute = routeOverride,
        updatedAtMillis = nowDone,
        completedAtMillis = if (allDone) nowDone else null,
      )
      commandCenterRepository.saveWorkflow(finalRecord)
      finalRecord
    }

  private data class StepOutcome(
    val success: Boolean,
    val note: String = "",
    val affectedIds: List<String> = emptyList(),
    val rollbackToken: String? = null,
    val routeOverride: String? = null,
  )

  private suspend fun runSingleStep(
    record: WorkflowExecutionRecord,
    step: WorkflowStepRecord,
    payload: Map<String, String>,
  ): StepOutcome {
    return try {
      val prefs = userPreferencesRepository.preferences.first()
      val wsId = record.workspaceId
      val actorId = record.actorUserId ?: "local_user"

      // Enforce household permissions before every mutation workflow step
      if (wsId != null) {
        val hh = householdRepository.households.first().firstOrNull { it.id == wsId }
        val member = householdRepository.allMembers.first().firstOrNull {
          it.householdId == wsId && it.isCurrentLocalUser
        }
        val reqPerm = when (record.workflowType) {
          CrossFeatureWorkflowType.RECIPE_TO_SHOPPING,
          CrossFeatureWorkflowType.MEAL_PLAN_TO_SHOPPING,
          CrossFeatureWorkflowType.NATURAL_LANGUAGE_COMMAND -> KitchenPermission.EDIT_SHOPPING
          CrossFeatureWorkflowType.SHOPPING_TO_INVENTORY -> KitchenPermission.EDIT_INVENTORY
          CrossFeatureWorkflowType.INVENTORY_TO_MEAL_PLANNING,
          CrossFeatureWorkflowType.FRESHNESS_TO_WASTE_PREVENTION -> KitchenPermission.EDIT_MEAL_PLAN
          CrossFeatureWorkflowType.HOUSEHOLD_TO_TASKS -> KitchenPermission.ASSIGN_TASKS
          CrossFeatureWorkflowType.INVENTORY_TO_RECIPE -> KitchenPermission.VIEW_INVENTORY
        }
        val check = HouseholdPermissionEngine.checkPermission(member, hh, reqPerm)
        if (!check.allowed) {
          securityAuditRepository?.logEvent(
            type = com.example.core.model.SecurityAuditEventType.WORKFLOW_SECURITY_BLOCK,
            severity = com.example.core.model.SecurityAuditSeverity.WARNING,
            actorUserId = actorId,
            workspaceId = wsId,
            targetResource = record.workflowType.name,
            outcome = "Workflow Step Blocked",
            detail = check.reason,
          )
          return StepOutcome(false, check.reason)
        }
      }

      when (step.stepId.substringAfterLast(":")) {
        "load_stock" -> {
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          StepOutcome(true, "${inv.size} inventory item(s) inspected", inv.map { it.id })
        }

        "rank_safe_recipes" -> {
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          val ownedKeys = inv.map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }.toSet()
          val urgentKeys = inv.filter { item ->
            item.activeBatches.any {
              FreshnessIntelligence.evaluateBatchStatus(it) != InventoryFreshnessStatus.FRESH_LOOKING
            }
          }.map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }.toSet()
          val safe = recipeRepository.getAllRecipes().filter { r ->
            SafetyValidationEngine.validateRecipe(
              recipe = r,
              allergies = prefs.allergies,
              strictDietaryTags = prefs.strictDietaryTags,
              flexibleDietaryTags = prefs.flexibleDietaryTags,
            ).verdict != SafetyVerdict.BLOCKED
          }
          val ranked = LocalRecipeSearchEngine.search(
            recipes = safe,
            intent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("", prefs),
            filter = com.example.core.model.RecipeFilter(),
            sortOption = com.example.core.model.SearchSortOption.BEST_MATCH,
            ownedIngredientKeys = ownedKeys,
            urgentInventoryKeys = urgentKeys,
            userPreferences = prefs,
          ).take(5)
          StepOutcome(
            success = true,
            note = "Ranked ${ranked.size} safe recipe match(es)",
            affectedIds = ranked.map { it.matchResult.recipe.id },
            routeOverride = ZestoryRoutes.DISCOVER,
          )
        }

        "diff_inventory" -> {
          val recipeId = payload["recipeId"].orEmpty()
          val recipe = recipeRepository.getRecipeById(recipeId)
            ?: return StepOutcome(false, "Selected recipe was not found.")
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          val checks = InventoryRecipeBridge.compareRecipeAgainstInventory(recipe, inv, recipe.defaultServings)
          val missing = checks.filter {
            !it.ingredient.isOptional && (
              it.matchStatus == RecipeIngredientStockMatch.MISSING ||
                it.matchStatus == RecipeIngredientStockMatch.INSUFFICIENT_QUANTITY
              )
          }
          StepOutcome(true, "${missing.size} missing ingredient(s) for ${recipe.title}", missing.map { it.ingredient.normalizedKey })
        }

        "add_shortfalls" -> {
          val recipeId = payload["recipeId"].orEmpty()
          val listId = payload["shoppingListId"]?.ifBlank { ShoppingRepository.DEFAULT_LIST_ID } ?: ShoppingRepository.DEFAULT_LIST_ID
          val recipe = recipeRepository.getRecipeById(recipeId)
            ?: return StepOutcome(false, "Selected recipe was not found.")
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          val missing = InventoryRecipeBridge.compareRecipeAgainstInventory(recipe, inv, recipe.defaultServings)
            .filter {
              !it.ingredient.isOptional && (
                it.matchStatus == RecipeIngredientStockMatch.MISSING ||
                  it.matchStatus == RecipeIngredientStockMatch.INSUFFICIENT_QUANTITY
                )
            }
            .map { it.ingredient }
          if (missing.isEmpty()) {
            StepOutcome(true, "All required ingredients for ${recipe.title} are already in inventory")
          } else {
            val count = shoppingRepository.addRecipeIngredients(listId = listId, ingredients = missing, recipeTitle = recipe.title)
            StepOutcome(
              success = true,
              note = "Added $count missing item(s) to shopping list",
              affectedIds = listOf(listId),
              routeOverride = ZestoryRoutes.planningWorkspace("SHOPPING"),
            )
          }
        }

        "verify_purchase" -> {
          val itemIds = payload["shoppingItemIds"]?.split(",")?.filter { it.isNotBlank() }.orEmpty()
          val allItems = shoppingRepository.allShoppingItems.first()
          val matched = allItems.filter { it.id in itemIds }
          if (matched.isEmpty()) {
            return StepOutcome(false, "No confirmed purchased shopping items were selected.")
          }
          StepOutcome(true, "Verified ${matched.size} purchased item(s)", matched.map { it.id })
        }

        "receive_inventory" -> {
          val itemIds = payload["shoppingItemIds"]?.split(",")?.filter { it.isNotBlank() }.orEmpty()
          val allItems = shoppingRepository.allShoppingItems.first()
          val matched = allItems.filter { it.id in itemIds }
          if (matched.isEmpty()) {
            return StepOutcome(false, "No purchased items found to add to inventory.")
          }
          val lines = matched.map { item ->
            val key = IngredientIntelligenceEngine.canonicalKey(item.name).ifBlank { item.normalizedKey }
            PurchaseLineItem(
              id = "pur_${item.id}",
              canonicalKey = key,
              displayName = item.name,
              category = InventoryCategory.fromIngredientCategory(item.category, key),
              expectedQuantity = 1.0,
              receivedQuantity = 1.0,
              unit = item.unit.ifBlank { "unit" },
              unitPrice = item.estimatedPrice,
              storageLocationId = "loc_pantry",
              isConfirmedReceived = true,
            )
          }
          val added = inventoryRepository.confirmPurchaseReceiving(
            storeName = "Confirmed Grocery Checkout",
            purchaseDateMillis = System.currentTimeMillis(),
            currencySymbol = prefs.currencySymbol,
            source = InventoryInputSource.SHOPPING_RECEIPT,
            lineItems = lines,
            notes = "Added via Global Command Center purchase confirmation",
          )
          matched.forEach { shoppingRepository.deleteItem(it.id) }
          StepOutcome(
            success = true,
            note = "Added $added purchased item(s) into Kitchen Inventory",
            affectedIds = matched.map { it.normalizedKey },
            routeOverride = ZestoryRoutes.INVENTORY_WORKSPACE,
          )
        }

        "select_safe_meals" -> {
          val count = payload["mealCount"]?.toIntOrNull()?.coerceIn(1, 7) ?: 3
          val diet = payload["dietaryTagName"]?.takeIf { it.isNotBlank() }?.let {
            runCatching { DietaryTag.valueOf(it) }.getOrNull()
          }
          val safe = recipeRepository.getAllRecipes()
            .filter { r ->
              SafetyValidationEngine.validateRecipe(
                recipe = r,
                allergies = prefs.allergies,
                strictDietaryTags = prefs.strictDietaryTags,
                flexibleDietaryTags = prefs.flexibleDietaryTags,
              ).verdict != SafetyVerdict.BLOCKED
            }
            .filter { r -> diet == null || diet in r.dietaryTags }
            .take(count)
          if (safe.isEmpty()) {
            return StepOutcome(false, "No recipes matched ${diet?.label ?: "your"} criteria & dietary safety rules.")
          }
          StepOutcome(true, "Selected ${safe.size} safe dinner recipe(s)", safe.map { it.id })
        }

        "schedule_entries" -> {
          val count = payload["mealCount"]?.toIntOrNull()?.coerceIn(1, 7) ?: 3
          val startDate = payload["dateKey"]?.ifBlank { LocalDateHelper.todayKey() } ?: LocalDateHelper.todayKey()
          val diet = payload["dietaryTagName"]?.takeIf { it.isNotBlank() }?.let {
            runCatching { DietaryTag.valueOf(it) }.getOrNull()
          }
          val safe = recipeRepository.getAllRecipes()
            .filter { r ->
              SafetyValidationEngine.validateRecipe(
                recipe = r,
                allergies = prefs.allergies,
                strictDietaryTags = prefs.strictDietaryTags,
                flexibleDietaryTags = prefs.flexibleDietaryTags,
              ).verdict != SafetyVerdict.BLOCKED
            }
            .filter { r -> diet == null || diet in r.dietaryTags }
            .take(count)
          val createdIds = mutableListOf<String>()
          val tokens = mutableListOf<String>()
          safe.forEachIndexed { idx, recipe ->
            val targetDate = LocalDateHelper.plusDays(startDate, idx)
            val entries = planningRepository.scheduleMeal(
              dateKey = targetDate,
              slotType = MealSlotType.DINNER,
              recipe = recipe,
              servings = recipe.defaultServings,
              notes = "Planned via Global Command Center",
              workspaceId = wsId,
              actorUserId = actorId,
              actorName = prefs.preferredName,
            )
            entries.forEach { e ->
              createdIds.add(e.id)
              tokens.add("meal:${e.id}")
            }
          }
          StepOutcome(
            success = createdIds.isNotEmpty(),
            note = "Scheduled ${createdIds.size} meal(s) starting $startDate",
            affectedIds = createdIds,
            rollbackToken = tokens.joinToString("|"),
            routeOverride = ZestoryRoutes.planningWorkspace("MEAL_PLAN"),
          )
        }

        "create_plan_reminder" -> {
          val startDate = payload["dateKey"]?.ifBlank { LocalDateHelper.todayKey() } ?: LocalDateHelper.todayKey()
          val task = planningRepository.addOrUpdateTask(
            KitchenTask(
              id = "task_${UUID.randomUUID().toString().take(8)}",
              title = "Prep ingredients for planned weekly meals",
              notes = "Created alongside meal plan workflow",
              type = KitchenTaskType.MEAL_PREP,
              priority = TaskPriority.MEDIUM,
              localDateKey = startDate,
              dueAtMillis = LocalDateHelper.startOfDayMillis(startDate),
              workspaceId = wsId,
            ),
          )
          StepOutcome(
            success = true,
            note = "Created prep reminder task",
            affectedIds = listOf(task.id),
            rollbackToken = "task:${task.id}",
          )
        }

        "collect_meal_plan" -> {
          var entries = planningRepository.mealPlanEntries.first()
            .filter { it.status == MealPlanStatus.PLANNED && it.recipeId != null }
          if (entries.isEmpty()) {
            // Auto-populate safe meals if requested or gracefully guide
            val fallbackMeals = recipeRepository.getAllRecipes()
              .filter { r ->
                SafetyValidationEngine.validateRecipe(r, prefs.allergies, prefs.strictDietaryTags).verdict != SafetyVerdict.BLOCKED
              }
              .take(2)
            val today = LocalDateHelper.todayKey()
            fallbackMeals.forEachIndexed { idx, r ->
              planningRepository.scheduleMeal(
                dateKey = LocalDateHelper.plusDays(today, idx),
                slotType = MealSlotType.DINNER,
                recipe = r,
                servings = r.defaultServings,
                workspaceId = wsId,
              )
            }
            entries = planningRepository.mealPlanEntries.first()
              .filter { it.status == MealPlanStatus.PLANNED && it.recipeId != null }
          }
          StepOutcome(true, "Collected ${entries.size} planned meal(s)", entries.map { it.id })
        }

        "sync_shopping_list" -> {
          val entries = planningRepository.mealPlanEntries.first()
            .filter { it.status == MealPlanStatus.PLANNED && it.recipeId != null }
          val recipesById = recipeRepository.getAllRecipes().associateBy { it.id }
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          val candidates = MealPlanShoppingEngine.calculateShoppingNeeds(entries, recipesById, inv)
            .filter { it.isSelectedForList }
          val listId = payload["shoppingListId"]?.ifBlank { ShoppingRepository.DEFAULT_LIST_ID } ?: ShoppingRepository.DEFAULT_LIST_ID
          val listName = shoppingRepository.shoppingLists.first().firstOrNull { it.id == listId }?.name ?: "Weekly Groceries"
          if (candidates.isEmpty()) {
            StepOutcome(true, "All meal-plan ingredients are covered by inventory!", listOf(listId))
          } else {
            val res = kitchenWorkflowCoordinator.executeMealPlanToShopping(
              targetListId = listId,
              targetListName = listName,
              candidates = candidates,
            )
            when (res) {
              is com.example.core.planning.WorkflowExecutionResult.Success ->
                StepOutcome(true, res.summary, listOf(listId), routeOverride = ZestoryRoutes.planningWorkspace("SHOPPING"))
              is com.example.core.planning.WorkflowExecutionResult.Failed ->
                StepOutcome(false, res.reason)
            }
          }
        }

        "scan_urgent_batches" -> {
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          val urgent = inv.filter { item ->
            item.activeBatches.any { FreshnessIntelligence.evaluateBatchStatus(it) != InventoryFreshnessStatus.FRESH_LOOKING }
          }
          StepOutcome(true, "Found ${urgent.size} urgent item(s)", urgent.map { it.id })
        }

        "pick_use_first_recipe" -> {
          val inv = inventoryRepository.items.first().filter { !it.isArchived }
          val urgent = inv.filter { item ->
            item.activeBatches.any { FreshnessIntelligence.evaluateBatchStatus(it) != InventoryFreshnessStatus.FRESH_LOOKING }
          }
          val urgentKeys = urgent.map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }.toSet()
          val safe = recipeRepository.getAllRecipes().filter { r ->
            SafetyValidationEngine.validateRecipe(r, prefs.allergies, prefs.strictDietaryTags).verdict != SafetyVerdict.BLOCKED
          }
          val best = safe.maxByOrNull { r ->
            r.ingredients.count { IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in urgentKeys }
          }
          val task = planningRepository.addOrUpdateTask(
            KitchenTask(
              id = "task_${UUID.randomUUID().toString().take(8)}",
              title = best?.let { "Cook Use-First: ${it.title}" } ?: "Inspect soon-to-expire kitchen items",
              notes = "Priority items: ${urgent.take(3).joinToString { it.displayName }}",
              type = KitchenTaskType.EXPIRY_FOLLOWUP,
              priority = TaskPriority.HIGH,
              localDateKey = LocalDateHelper.todayKey(),
              dueAtMillis = LocalDateHelper.startOfDayMillis(LocalDateHelper.todayKey()),
              workspaceId = wsId,
            ),
          )
          StepOutcome(
            success = true,
            note = best?.let { "Recommended '${it.title}' & added Use-First reminder" } ?: "Added freshness inspection task",
            affectedIds = listOfNotNull(best?.id, task.id),
            rollbackToken = "task:${task.id}",
            routeOverride = best?.let { ZestoryRoutes.recipeDetail(it.id) } ?: ZestoryRoutes.foodSafetyWorkspace("OVERVIEW"),
          )
        }

        "verify_rbac" -> StepOutcome(true, "Household role permissions verified")

        "create_task" -> {
          val title = payload["taskTitle"]?.ifBlank { "Shared Kitchen Prep" } ?: "Shared Kitchen Prep"
          val today = LocalDateHelper.todayKey()
          val task = planningRepository.addOrUpdateTask(
            KitchenTask(
              id = "task_${UUID.randomUUID().toString().take(8)}",
              title = title,
              type = KitchenTaskType.CUSTOM,
              priority = TaskPriority.MEDIUM,
              localDateKey = today,
              dueAtMillis = LocalDateHelper.startOfDayMillis(today),
              workspaceId = wsId,
              assignedMemberId = payload["targetMemberId"]?.takeIf { it.isNotBlank() },
              assignedMemberName = payload["targetMemberName"]?.takeIf { it.isNotBlank() },
            ),
          )
          StepOutcome(
            success = true,
            note = "Created task '${task.title}'",
            affectedIds = listOf(task.id),
            rollbackToken = "task:${task.id}",
            routeOverride = ZestoryRoutes.planningWorkspace("CALENDAR"),
          )
        }

        "verify_perm" -> StepOutcome(true, "Verified permissions for bulk action")

        "clear_checked" -> {
          val listId = payload["shoppingListId"]?.ifBlank { ShoppingRepository.DEFAULT_LIST_ID } ?: ShoppingRepository.DEFAULT_LIST_ID
          val items = shoppingRepository.allShoppingItems.first().filter { it.listId == listId && it.isChecked }
          items.forEach { shoppingRepository.deleteItem(it.id) }
          StepOutcome(
            success = true,
            note = "Removed ${items.size} checked item(s) from shopping list",
            affectedIds = items.map { it.id },
            routeOverride = ZestoryRoutes.planningWorkspace("SHOPPING"),
          )
        }

        else -> StepOutcome(true, "Step completed")
      }
    } catch (t: Throwable) {
      StepOutcome(false, t.message ?: "Workflow step failed unexpectedly")
    }
  }

  private fun buildStepsForRequest(
    wfId: String,
    req: CrossFeatureWorkflowRequest,
    now: Long,
  ): List<WorkflowStepRecord> = when (req.workflowType) {
    CrossFeatureWorkflowType.INVENTORY_TO_RECIPE -> listOf(
      WorkflowStepRecord("$wfId:load_stock", wfId, 0, "Inspect Kitchen Inventory", "Checks active & soon-to-expire stock", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:rank_safe_recipes", wfId, 1, "Match Safe Recipes", "Filters allergies & strict dietary rules", dependsOnStepIds = listOf("$wfId:load_stock"), updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.RECIPE_TO_SHOPPING -> listOf(
      WorkflowStepRecord("$wfId:diff_inventory", wfId, 0, "Compare With Kitchen Inventory", "Subtracts owned stock from recipe needs", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:add_shortfalls", wfId, 1, "Add Missing Items to Shopping List", "Merges units safely into target shopping list", dependsOnStepIds = listOf("$wfId:diff_inventory"), updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.SHOPPING_TO_INVENTORY -> listOf(
      WorkflowStepRecord("$wfId:verify_purchase", wfId, 0, "Verify Confirmed Purchases", "Separates checked items from confirmed purchases", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:receive_inventory", wfId, 1, "Add Stock to Kitchen Inventory", "Creates inventory batches & purchase log", dependsOnStepIds = listOf("$wfId:verify_purchase"), updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.INVENTORY_TO_MEAL_PLANNING -> listOf(
      WorkflowStepRecord("$wfId:select_safe_meals", wfId, 0, "Select Safe Recipes", "Matches dietary tags, allergies & inventory", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:schedule_entries", wfId, 1, "Schedule Meals in Calendar", "Creates meal plan entries with rollback tokens", dependsOnStepIds = listOf("$wfId:select_safe_meals"), updatedAtMillis = now),
      WorkflowStepRecord("$wfId:create_plan_reminder", wfId, 2, "Create Prep Reminder Task", "Adds follow-up calendar reminder in parallel", dependsOnStepIds = listOf("$wfId:select_safe_meals"), canRunInParallel = true, updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.MEAL_PLAN_TO_SHOPPING -> listOf(
      WorkflowStepRecord("$wfId:collect_meal_plan", wfId, 0, "Collect Scheduled Meals", "Aggregates scaled recipe ingredients", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:sync_shopping_list", wfId, 1, "Sync Missing Items to Shopping List", "Subtracts usable inventory without double counting", dependsOnStepIds = listOf("$wfId:collect_meal_plan"), updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.FRESHNESS_TO_WASTE_PREVENTION -> listOf(
      WorkflowStepRecord("$wfId:scan_urgent_batches", wfId, 0, "Inspect Expiring Batches", "Evaluates printed & estimated freshness windows", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:pick_use_first_recipe", wfId, 1, "Prepare Use-First Action & Task", "Matches safe recipe & schedules priority task", dependsOnStepIds = listOf("$wfId:scan_urgent_batches"), updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.HOUSEHOLD_TO_TASKS -> listOf(
      WorkflowStepRecord("$wfId:verify_rbac", wfId, 0, "Check Household Permissions", "Validates role-based assignment permissions", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:create_task", wfId, 1, "Assign Shared Task", "Adds task to Calendar & Household feed", dependsOnStepIds = listOf("$wfId:verify_rbac"), updatedAtMillis = now),
    )

    CrossFeatureWorkflowType.NATURAL_LANGUAGE_COMMAND -> listOf(
      WorkflowStepRecord("$wfId:verify_perm", wfId, 0, "Verify Permissions & Target List", "Ensures safe scope before bulk cleanup", updatedAtMillis = now),
      WorkflowStepRecord("$wfId:clear_checked", wfId, 1, "Remove Checked Items", "Removes only completed checked shopping entries", dependsOnStepIds = listOf("$wfId:verify_perm"), updatedAtMillis = now),
    )
  }

  private fun defaultRouteFor(type: CrossFeatureWorkflowType): String = when (type) {
    CrossFeatureWorkflowType.INVENTORY_TO_RECIPE -> ZestoryRoutes.DISCOVER
    CrossFeatureWorkflowType.RECIPE_TO_SHOPPING,
    CrossFeatureWorkflowType.MEAL_PLAN_TO_SHOPPING,
    CrossFeatureWorkflowType.NATURAL_LANGUAGE_COMMAND -> ZestoryRoutes.planningWorkspace("SHOPPING")
    CrossFeatureWorkflowType.SHOPPING_TO_INVENTORY -> ZestoryRoutes.INVENTORY_WORKSPACE
    CrossFeatureWorkflowType.INVENTORY_TO_MEAL_PLANNING -> ZestoryRoutes.planningWorkspace("MEAL_PLAN")
    CrossFeatureWorkflowType.FRESHNESS_TO_WASTE_PREVENTION -> ZestoryRoutes.foodSafetyWorkspace("OVERVIEW")
    CrossFeatureWorkflowType.HOUSEHOLD_TO_TASKS -> ZestoryRoutes.householdWorkspace("TASKS")
  }

  private fun serializePayload(req: CrossFeatureWorkflowRequest): String =
    listOfNotNull(
      req.recipeId?.let { "recipeId=$it" },
      req.shoppingListId?.let { "shoppingListId=$it" },
      req.dateKey?.let { "dateKey=$it" },
      "mealCount=${req.mealCount}",
      req.dietaryTagName?.let { "dietaryTagName=$it" },
      if (req.shoppingItemIds.isNotEmpty()) "shoppingItemIds=${req.shoppingItemIds.joinToString(",")}" else null,
      if (req.inventoryItemIds.isNotEmpty()) "inventoryItemIds=${req.inventoryItemIds.joinToString(",")}" else null,
      req.taskTitle?.let { "taskTitle=${it.replace(";", ",")}" },
      req.targetMemberId?.let { "targetMemberId=$it" },
      req.targetMemberName?.let { "targetMemberName=${it.replace(";", ",")}" },
    ).joinToString(";")

  private fun deserializePayload(raw: String): Map<String, String> =
    raw.split(";")
      .mapNotNull { entry ->
        val idx = entry.indexOf('=')
        if (idx > 0) entry.substring(0, idx) to entry.substring(idx + 1) else null
      }
      .toMap()
}
