package com.example.core.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object LocalDateHelper {
  private const val ONE_DAY_MS = 86_400_000L

  fun todayKey(nowMs: Long = System.currentTimeMillis()): String = keyFromMillis(nowMs)

  fun keyFromMillis(millis: Long): String {
    val cal = Calendar.getInstance(TimeZone.getDefault()).apply { timeInMillis = millis }
    return String.format(
      Locale.US,
      "%04d-%02d-%02d",
      cal.get(Calendar.YEAR),
      cal.get(Calendar.MONTH) + 1,
      cal.get(Calendar.DAY_OF_MONTH),
    )
  }

  fun startOfDayMillis(dateKey: String): Long {
    val parts = dateKey.split("-")
    val cal = Calendar.getInstance(TimeZone.getDefault())
    if (parts.size == 3) {
      val year = parts[0].toIntOrNull() ?: cal.get(Calendar.YEAR)
      val month = (parts[1].toIntOrNull() ?: 1) - 1
      val day = parts[2].toIntOrNull() ?: 1
      cal.set(year, month, day, 9, 0, 0)
      cal.set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
  }

  fun plusDays(dateKey: String, days: Int): String {
    val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
      timeInMillis = startOfDayMillis(dateKey)
      add(Calendar.DAY_OF_YEAR, days)
    }
    return keyFromMillis(cal.timeInMillis)
  }

  fun plusMonths(dateKey: String, months: Int): String {
    val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
      timeInMillis = startOfDayMillis(dateKey)
      add(Calendar.MONTH, months)
    }
    return keyFromMillis(cal.timeInMillis)
  }

  fun weekKeysStartingFrom(anchorDateKey: String): List<String> {
    val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
      timeInMillis = startOfDayMillis(anchorDateKey)
      val dow = get(Calendar.DAY_OF_WEEK)
      val delta = (dow - Calendar.MONDAY + 7) % 7
      add(Calendar.DAY_OF_YEAR, -delta)
    }
    val monday = keyFromMillis(cal.timeInMillis)
    return (0..6).map { plusDays(monday, it) }
  }

  fun monthDayKeys(anchorDateKey: String): List<String> {
    val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
      timeInMillis = startOfDayMillis(anchorDateKey)
      set(Calendar.DAY_OF_MONTH, 1)
    }
    val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstKey = keyFromMillis(cal.timeInMillis)
    return (0 until maxDay).map { plusDays(firstKey, it) }
  }

  fun formatDisplayDate(dateKey: String): String {
    val millis = startOfDayMillis(dateKey)
    return SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(millis)
  }

  fun formatMonthHeader(dateKey: String): String {
    val millis = startOfDayMillis(dateKey)
    return SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(millis)
  }

  fun isWithinRange(dateKey: String, startKey: String, endKey: String): Boolean =
    dateKey >= startKey && dateKey <= endKey

  fun daysBetween(startKey: String, endKey: String): Int =
    ((startOfDayMillis(endKey) - startOfDayMillis(startKey)) / ONE_DAY_MS).toInt()
}

enum class ShoppingSortOption(val label: String) {
  CATEGORY("Category"),
  MANUAL_ORDER("Custom Order"),
  NAME("Name"),
  PRICE_HIGH("Highest Price"),
  UNCHECKED_FIRST("Remaining First"),
}

enum class MealSlotType(val label: String, val sortIndex: Int) {
  BREAKFAST("Breakfast", 0),
  LUNCH("Lunch", 1),
  DINNER("Dinner", 2),
  SNACK("Snack", 3),
  CUSTOM("Custom", 4),
}

enum class MealPlanStatus(val label: String) {
  PLANNED("Planned"),
  PREPARED("Prepared"),
  COMPLETED("Completed"),
  SKIPPED("Skipped"),
}

enum class RepeatScheduleType(val label: String, val intervalDays: Int) {
  NONE("Does not repeat", 0),
  DAILY("Daily", 1),
  WEEKLY("Weekly", 7),
  BIWEEKLY("Every 2 Weeks", 14),
}

enum class MealCalendarViewMode(val label: String) {
  DAY("Day"),
  WEEK("Week"),
  MONTH("Month"),
  AGENDA("Agenda"),
}

data class MealPlanEntry(
  val id: String,
  val localDateKey: String,
  val slotType: MealSlotType,
  val customSlotLabel: String = "",
  val recipeId: String? = null,
  val customMealTitle: String? = null,
  val notes: String = "",
  val servings: Int = 2,
  val status: MealPlanStatus = MealPlanStatus.PLANNED,
  val repeatType: RepeatScheduleType = RepeatScheduleType.NONE,
  val parentLeftoverId: String? = null,
  val isLeftoverReuse: Boolean = false,
  val estimatedPrepMinutes: Int? = null,
  val estimatedCookMinutes: Int? = null,
  val sortOrder: Int = 0,
  val workspaceId: String? = null,
  val isPrivatePersonal: Boolean = false,
  val assignedCookMemberId: String? = null,
  val assignedCookMemberName: String? = null,
  val lastModifiedByName: String? = null,
  val syncStatus: ResourceSyncStatus = ResourceSyncStatus.LOCAL_ONLY,
  val version: Long = 1L,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
) {
  val slotDisplayName: String
    get() = if (slotType == MealSlotType.CUSTOM && customSlotLabel.isNotBlank()) customSlotLabel else slotType.label
}

data class MealEntryInsight(
  val entryId: String,
  val title: String,
  val availableIngredientCount: Int,
  val missingIngredientCount: Int,
  val missingIngredientNames: List<String>,
  val allergyWarnings: List<String>,
  val hasSlotConflict: Boolean,
  val totalTimeMinutes: Int,
)

enum class PlanIngredientNeedStatus(val label: String) {
  AVAILABLE("Available"),
  PARTIAL("Partial / Short"),
  MISSING("Missing"),
  UNCERTAIN_QTY("Check Stock Qty"),
}

data class PlannedShoppingCandidate(
  val canonicalKey: String,
  val displayName: String,
  val category: IngredientCategory,
  val requiredQuantity: Double?,
  val requiredUnit: String,
  val availableInventoryQuantity: Double?,
  val availableInventoryUnit: String,
  val shortfallQuantity: Double?,
  val shortfallDisplay: String,
  val status: PlanIngredientNeedStatus,
  val hasUncertainInventory: Boolean,
  val sourceRecipeTitles: List<String>,
  val sourceMealPlanIds: List<String>,
  val isSelectedForList: Boolean = status != PlanIngredientNeedStatus.AVAILABLE,
  val uncertaintyWarning: String? = null,
)

enum class KitchenTaskType(val label: String) {
  MEAL_PREP("Meal Prep"),
  SHOPPING_REMINDER("Shopping Duty"),
  BATCH_COOK("Batch Cooking"),
  FOOD_STORAGE("Food Storage"),
  INVENTORY_REVIEW("Inventory Check"),
  CLEANING("Kitchen Cleaning"),
  LEFTOVER_REMINDER("Leftover Follow-up"),
  EXPIRY_FOLLOWUP("Use-First / Expiry"),
  CUSTOM("Kitchen Task"),
}

enum class TaskPriority(val label: String, val rank: Int) {
  HIGH("High", 3),
  MEDIUM("Medium", 2),
  LOW("Low", 1),
}

enum class TaskRecurrenceRule(val label: String) {
  NONE("One-time"),
  DAILY("Daily"),
  WEEKLY("Weekly"),
  MONTHLY("Monthly"),
}

data class KitchenTask(
  val id: String,
  val title: String,
  val notes: String = "",
  val type: KitchenTaskType = KitchenTaskType.CUSTOM,
  val priority: TaskPriority = TaskPriority.MEDIUM,
  val localDateKey: String = LocalDateHelper.todayKey(),
  val dueAtMillis: Long = LocalDateHelper.startOfDayMillis(localDateKey),
  val reminderMinutesBefore: Int? = 30,
  val recurrenceRule: TaskRecurrenceRule = TaskRecurrenceRule.NONE,
  val assignedMemberName: String? = null,
  val assignedMemberId: String? = null,
  val assignedByMemberId: String? = null,
  val workspaceId: String? = null,
  val approvalStatus: TaskApprovalStatus = TaskApprovalStatus.OPEN,
  val requiresVerification: Boolean = false,
  val verifiedByMemberName: String? = null,
  val syncStatus: ResourceSyncStatus = ResourceSyncStatus.LOCAL_ONLY,
  val relatedMealPlanId: String? = null,
  val relatedShoppingListId: String? = null,
  val relatedInventoryItemId: String? = null,
  val isCompleted: Boolean = false,
  val completedAtMillis: Long? = null,
  val snoozedUntilMillis: Long? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

sealed interface CalendarAgendaItem {
  val dateKey: String
  val sortTimeMillis: Long

  data class ScheduledMeal(
    val entry: MealPlanEntry,
    val title: String,
    val missingCount: Int,
    override val dateKey: String = entry.localDateKey,
    override val sortTimeMillis: Long = LocalDateHelper.startOfDayMillis(entry.localDateKey) + entry.slotType.sortIndex * 3_600_000L,
  ) : CalendarAgendaItem

  data class TaskItem(
    val task: KitchenTask,
    override val dateKey: String = task.localDateKey,
    override val sortTimeMillis: Long = task.dueAtMillis,
  ) : CalendarAgendaItem

  data class ExpiryAlertItem(
    val alert: InventoryAlert,
    override val dateKey: String,
    override val sortTimeMillis: Long = LocalDateHelper.startOfDayMillis(dateKey),
  ) : CalendarAgendaItem
}

enum class MealPrepStatus(val label: String) {
  DRAFT("Draft"),
  IN_PROGRESS("In Progress"),
  COMPLETED("Completed"),
}

data class MealPrepRecipeSelection(
  val recipeId: String,
  val recipeTitle: String,
  val servings: Int,
)

data class MealPrepStepItem(
  val id: String,
  val title: String,
  val recipeTitle: String,
  val estimatedMinutes: Int,
  val timeOffsetMinutes: Int,
  val isCompleted: Boolean = false,
)

data class MealPrepIngredientAllocation(
  val id: String,
  val canonicalKey: String,
  val ingredientName: String,
  val requiredQuantity: Double?,
  val unit: String,
  val inventoryItemId: String? = null,
  val batchId: String? = null,
  val batchLabel: String? = null,
  val reservedQuantity: Double? = null,
  val isReservedOnly: Boolean = true,
  val isConsumptionConfirmed: Boolean = false,
  val note: String = "",
)

data class MealPrepSession(
  val id: String,
  val title: String,
  val scheduledDateKey: String,
  val recipeSelections: List<MealPrepRecipeSelection>,
  val steps: List<MealPrepStepItem>,
  val allocations: List<MealPrepIngredientAllocation>,
  val preparedBatchSummary: String = "",
  val leftoverStorageId: String? = null,
  val leftoverExpiryDateMillis: Long? = null,
  val leftoverQuantityLabel: String = "",
  val status: MealPrepStatus = MealPrepStatus.DRAFT,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class ScheduleSuggestion(
  val id: String,
  val recipe: Recipe,
  val suggestedDateKey: String,
  val suggestedSlot: MealSlotType,
  val servings: Int,
  val reasons: List<String>,
  val usesExpiringIngredients: List<String>,
  val missingIngredientCount: Int,
  val estimatedTimeMinutes: Int,
  val isEstimate: Boolean = true,
  val assumptionsNote: String,
  val isAiBacked: Boolean = false,
)

enum class KitchenWorkflowType(val label: String) {
  EXPIRY_TO_MEAL_AND_SHOPPING("Use-First Meal & Shopping"),
  MEAL_PLAN_TO_SHOPPING("Meal Plan to Shopping"),
  SHOPPING_CHECKOUT_TO_INVENTORY("Shopping Purchase to Inventory"),
  MEAL_PREP_RESERVE_AND_COOK("Meal Prep & Batch Cook"),
}

data class WorkflowChangePreviewItem(
  val area: String,
  val description: String,
  val quantityImpact: String,
  val isEstimate: Boolean = false,
)

data class KitchenWorkflowPreview(
  val id: String,
  val type: KitchenWorkflowType,
  val title: String,
  val summary: String,
  val affectedItems: List<WorkflowChangePreviewItem>,
  val requiresConfirmation: Boolean = true,
)

data class WorkflowAuditEntry(
  val id: String,
  val workflowType: KitchenWorkflowType,
  val summary: String,
  val affectedIdsJson: String,
  val canUndo: Boolean,
  val undoPayloadJson: String,
  val isUndone: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)
