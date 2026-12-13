package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "meal_plan_entries",
  indices = [
    Index(name = "index_meal_plan_entries_date_sort", value = ["localDateKey", "sortOrder"]),
    Index(name = "index_meal_plan_entries_workspace", value = ["workspaceId"]),
  ],
)
data class MealPlanEntryEntity(
  @PrimaryKey val id: String,
  val localDateKey: String,
  val slotType: String,
  val customSlotLabel: String,
  val recipeId: String?,
  val customMealTitle: String?,
  val notes: String,
  val servings: Int,
  val status: String,
  val repeatType: String,
  val parentLeftoverId: String?,
  val isLeftoverReuse: Boolean,
  val estimatedPrepMinutes: Int?,
  val estimatedCookMinutes: Int?,
  val sortOrder: Int,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
  val workspaceId: String? = null,
  val isPrivatePersonal: Boolean = false,
  val assignedCookMemberId: String? = null,
  val assignedCookMemberName: String? = null,
  val lastModifiedByName: String? = null,
  val syncStatus: String = "LOCAL_ONLY",
  val version: Long = 1L,
)

@Entity(
  tableName = "kitchen_tasks",
  indices = [
    Index(name = "index_kitchen_tasks_completed_date_due", value = ["isCompleted", "localDateKey", "dueAtMillis"]),
    Index(name = "index_kitchen_tasks_workspace", value = ["workspaceId"]),
  ],
)
data class KitchenTaskEntity(
  @PrimaryKey val id: String,
  val title: String,
  val notes: String,
  val type: String,
  val priority: String,
  val localDateKey: String,
  val dueAtMillis: Long,
  val reminderMinutesBefore: Int?,
  val recurrenceRule: String,
  val assignedMemberName: String?,
  val relatedMealPlanId: String?,
  val relatedShoppingListId: String?,
  val relatedInventoryItemId: String?,
  val isCompleted: Boolean,
  val completedAtMillis: Long?,
  val snoozedUntilMillis: Long?,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
  val assignedMemberId: String? = null,
  val assignedByMemberId: String? = null,
  val workspaceId: String? = null,
  val approvalStatus: String = "OPEN",
  val requiresVerification: Boolean = false,
  val verifiedByMemberName: String? = null,
  val syncStatus: String = "LOCAL_ONLY",
)

@Entity(tableName = "meal_prep_sessions")
data class MealPrepSessionEntity(
  @PrimaryKey val id: String,
  val title: String,
  val scheduledDateKey: String,
  val recipeSelectionsJson: String,
  val stepsJson: String,
  val allocationsJson: String,
  val preparedBatchSummary: String,
  val leftoverStorageId: String?,
  val leftoverExpiryDateMillis: Long?,
  val leftoverQuantityLabel: String,
  val status: String,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "workflow_audit_logs")
data class WorkflowAuditEntity(
  @PrimaryKey val id: String,
  val workflowType: String,
  val summary: String,
  val affectedIdsJson: String,
  val canUndo: Boolean,
  val undoPayloadJson: String,
  val isUndone: Boolean,
  val createdAtMillis: Long = System.currentTimeMillis(),
)
