package com.example.core.planning

import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.PurchaseReviewCandidate
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.model.InventoryInputSource
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.KitchenWorkflowPreview
import com.example.core.model.KitchenWorkflowType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealSlotType
import com.example.core.model.PlannedShoppingCandidate
import com.example.core.model.Recipe
import com.example.core.model.TaskPriority
import com.example.core.model.WorkflowAuditEntry
import com.example.core.model.WorkflowChangePreviewItem
import java.util.UUID
import kotlinx.coroutines.flow.first

sealed interface WorkflowExecutionResult {
  data class Success(
    val summary: String,
    val auditEntry: WorkflowAuditEntry?,
  ) : WorkflowExecutionResult

  data class Failed(
    val reason: String,
    val partialSummary: String? = null,
  ) : WorkflowExecutionResult
}

/**
 * Coordinates cross-feature workflows across Shopping, Meal Planning, Kitchen Calendar, and Inventory:
 * - Builds explicit previews of proposed changes before applying
 * - Executes approved changes with failure protection and activity logging
 * - Supports safe Undo of reversible workflow operations
 */
class KitchenWorkflowCoordinator(
  private val planningRepository: PlanningRepository,
  private val shoppingRepository: ShoppingRepository,
  private val inventoryRepository: InventoryRepository,
  private val recipeRepository: RecipeRepository,
) {

  fun previewMealPlanToShopping(
    targetListName: String,
    candidates: List<PlannedShoppingCandidate>,
  ): KitchenWorkflowPreview {
    val selected = candidates.filter { it.isSelectedForList }
    return KitchenWorkflowPreview(
      id = "prev_mp_${UUID.randomUUID().toString().take(8)}",
      type = KitchenWorkflowType.MEAL_PLAN_TO_SHOPPING,
      title = "Add Missing Meal Plan Ingredients",
      summary = "Add ${selected.size} needed item(s) to '$targetListName' after subtracting usable inventory.",
      affectedItems = selected.map { cand ->
        WorkflowChangePreviewItem(
          area = "Shopping ($targetListName)",
          description = cand.displayName,
          quantityImpact = "${cand.shortfallDisplay} (${cand.status.label})",
          isEstimate = cand.hasUncertainInventory,
        )
      },
      requiresConfirmation = true,
    )
  }

  suspend fun executeMealPlanToShopping(
    targetListId: String,
    targetListName: String,
    candidates: List<PlannedShoppingCandidate>,
    createShoppingReminderTask: Boolean = true,
    reminderDateKey: String = LocalDateHelper.todayKey(),
  ): WorkflowExecutionResult {
    return try {
      val selected = candidates.filter { it.isSelectedForList }
      if (selected.isEmpty()) {
        return WorkflowExecutionResult.Failed("No missing or selected items to add.")
      }
      val addedCount = shoppingRepository.addPlannedCandidates(targetListId, selected)
      var taskId: String? = null
      if (createShoppingReminderTask) {
        val task = planningRepository.addOrUpdateTask(
          KitchenTask(
            id = "task_${UUID.randomUUID().toString().take(8)}",
            title = "Shop for meal plan ($addedCount item(s))",
            notes = "List: $targetListName",
            type = KitchenTaskType.SHOPPING_REMINDER,
            priority = TaskPriority.MEDIUM,
            localDateKey = reminderDateKey,
            dueAtMillis = LocalDateHelper.startOfDayMillis(reminderDateKey),
            relatedShoppingListId = targetListId,
          ),
        )
        taskId = task.id
      }
      val audit = planningRepository.recordWorkflowAudit(
        workflowType = KitchenWorkflowType.MEAL_PLAN_TO_SHOPPING,
        summary = "Added $addedCount item(s) from meal plan to '$targetListName'.",
        affectedIds = listOfNotNull(targetListId, taskId),
        canUndo = taskId != null,
        undoPayloadJson = taskId?.let { "task:$it" }.orEmpty(),
      )
      WorkflowExecutionResult.Success(
        summary = "Added $addedCount item(s) to $targetListName.",
        auditEntry = audit,
      )
    } catch (t: Throwable) {
      WorkflowExecutionResult.Failed(reason = t.message ?: "Failed to generate shopping list from meal plan.")
    }
  }

  fun previewExpiryRecipeScheduleAndShop(
    recipe: Recipe,
    dateKey: String,
    slotType: MealSlotType,
    servings: Int,
    missingCandidates: List<PlannedShoppingCandidate>,
  ): KitchenWorkflowPreview {
    val changes = buildList {
      add(
        WorkflowChangePreviewItem(
          area = "Meal Plan",
          description = "Schedule '${recipe.title}' (${slotType.label}, ${LocalDateHelper.formatDisplayDate(dateKey)})",
          quantityImpact = "$servings servings",
        ),
      )
      add(
        WorkflowChangePreviewItem(
          area = "Calendar Reminder",
          description = "Use-First cooking reminder on ${LocalDateHelper.formatDisplayDate(dateKey)}",
          quantityImpact = "${recipe.totalMinutes} min",
        ),
      )
      missingCandidates.filter { it.isSelectedForList }.forEach { cand ->
        add(
          WorkflowChangePreviewItem(
            area = "Shopping List",
            description = cand.displayName,
            quantityImpact = cand.shortfallDisplay,
            isEstimate = cand.hasUncertainInventory,
          ),
        )
      }
    }
    return KitchenWorkflowPreview(
      id = "prev_exp_${UUID.randomUUID().toString().take(8)}",
      type = KitchenWorkflowType.EXPIRY_TO_MEAL_AND_SHOPPING,
      title = "Schedule Use-First Meal & Shop Missing",
      summary = "Schedule '${recipe.title}' and queue ${missingCandidates.count { it.isSelectedForList }} missing item(s).",
      affectedItems = changes,
      requiresConfirmation = true,
    )
  }

  suspend fun executeExpiryRecipeScheduleAndShop(
    recipe: Recipe,
    dateKey: String,
    slotType: MealSlotType,
    servings: Int,
    missingCandidates: List<PlannedShoppingCandidate>,
    listId: String = ShoppingRepository.DEFAULT_LIST_ID,
  ): WorkflowExecutionResult {
    var createdEntry: MealPlanEntry? = null
    return try {
      val entries = planningRepository.scheduleMeal(
        dateKey = dateKey,
        slotType = slotType,
        recipe = recipe,
        servings = servings,
        notes = "Scheduled to use priority/expiring stock",
      )
      createdEntry = entries.firstOrNull()
      val task = planningRepository.addOrUpdateTask(
        KitchenTask(
          id = "task_${UUID.randomUUID().toString().take(8)}",
          title = "Cook Use-First: ${recipe.title}",
          type = KitchenTaskType.EXPIRY_FOLLOWUP,
          priority = TaskPriority.HIGH,
          localDateKey = dateKey,
          dueAtMillis = LocalDateHelper.startOfDayMillis(dateKey),
          relatedMealPlanId = createdEntry?.id,
        ),
      )
      val selectedMissing = missingCandidates.filter { it.isSelectedForList }
      if (selectedMissing.isNotEmpty()) {
        shoppingRepository.addPlannedCandidates(listId, selectedMissing)
      }
      val undoToken = listOfNotNull(
        createdEntry?.let { "meal:${it.id}" },
        "task:${task.id}",
      ).joinToString("|")
      val audit = planningRepository.recordWorkflowAudit(
        workflowType = KitchenWorkflowType.EXPIRY_TO_MEAL_AND_SHOPPING,
        summary = "Scheduled '${recipe.title}' on ${LocalDateHelper.formatDisplayDate(dateKey)} + ${selectedMissing.size} missing item(s).",
        affectedIds = listOfNotNull(createdEntry?.id, task.id),
        canUndo = true,
        undoPayloadJson = undoToken,
      )
      WorkflowExecutionResult.Success(
        summary = "Scheduled '${recipe.title}' and queued ${selectedMissing.size} missing item(s).",
        auditEntry = audit,
      )
    } catch (t: Throwable) {
      createdEntry?.let { runCatching { planningRepository.deleteMealEntry(it.id) } }
      WorkflowExecutionResult.Failed(reason = t.message ?: "Failed to schedule Use-First workflow.")
    }
  }

  suspend fun confirmShoppingCheckoutToInventory(
    storeName: String,
    currencySymbol: String,
    candidates: List<PurchaseReviewCandidate>,
    removeConfirmedFromShoppingList: Boolean,
  ): WorkflowExecutionResult {
    return try {
      val confirmed = candidates.filter { it.lineItem.isConfirmedReceived }
      if (confirmed.isEmpty()) {
        return WorkflowExecutionResult.Failed("Select at least one purchased item to add to Kitchen Inventory.")
      }
      val addedCount = inventoryRepository.confirmPurchaseReceiving(
        storeName = storeName.ifBlank { "Grocery Store" },
        purchaseDateMillis = System.currentTimeMillis(),
        currencySymbol = currencySymbol,
        source = InventoryInputSource.SHOPPING_RECEIPT,
        lineItems = confirmed.map { it.lineItem },
        notes = "Confirmed from Shopping List review",
      )
      if (removeConfirmedFromShoppingList) {
        confirmed.forEach { cand ->
          shoppingRepository.deleteItem(cand.sourceShoppingItemId)
        }
      }
      val audit = planningRepository.recordWorkflowAudit(
        workflowType = KitchenWorkflowType.SHOPPING_CHECKOUT_TO_INVENTORY,
        summary = "Received $addedCount purchased item(s) from '$storeName' into Kitchen Inventory.",
        affectedIds = confirmed.map { it.lineItem.canonicalKey },
        canUndo = false,
        undoPayloadJson = "",
      )
      WorkflowExecutionResult.Success(
        summary = "Received $addedCount item(s) into Kitchen Inventory.",
        auditEntry = audit,
      )
    } catch (t: Throwable) {
      WorkflowExecutionResult.Failed(reason = t.message ?: "Failed to save received items into inventory.")
    }
  }

  suspend fun undoWorkflow(entry: WorkflowAuditEntry): Boolean {
    if (!entry.canUndo || entry.isUndone || entry.undoPayloadJson.isBlank()) return false
    val tokens = entry.undoPayloadJson.split("|").filter { it.isNotBlank() }
    for (token in tokens) {
      when {
        token.startsWith("meal:") -> planningRepository.deleteMealEntry(token.removePrefix("meal:"))
        token.startsWith("task:") -> planningRepository.deleteTask(token.removePrefix("task:"))
      }
    }
    planningRepository.markWorkflowUndone(entry.id)
    return true
  }
}
