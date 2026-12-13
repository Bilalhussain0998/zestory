package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "workflow_executions")
data class WorkflowExecutionEntity(
  @PrimaryKey val id: String,
  val workflowType: String,
  val title: String,
  val summary: String,
  val sourceCommandText: String? = null,
  val status: String,
  val riskLevel: String,
  val workspaceId: String? = null,
  val actorUserId: String? = null,
  val affectedRoute: String? = null,
  val affectedEntitySummary: String = "",
  val rollbackToken: String? = null,
  val canRollback: Boolean = false,
  val isRolledBack: Boolean = false,
  val errorMessage: String? = null,
  val requiresConfirmation: Boolean = false,
  val requestPayloadJson: String = "",
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val completedAtMillis: Long? = null,
)

@Entity(
  tableName = "workflow_steps",
  indices = [Index(name = "index_workflow_steps_workflow_order", value = ["workflowId", "stepOrder"])],
)
data class WorkflowStepEntity(
  @PrimaryKey val stepId: String,
  val workflowId: String,
  val stepOrder: Int,
  val title: String,
  val description: String,
  val dependsOnStepIdsJoined: String = "",
  val canRunInParallel: Boolean = false,
  val status: String,
  val affectedEntityIdsJoined: String = "",
  val rollbackPayload: String? = null,
  val errorMessage: String? = null,
  val updatedAtMillis: Long,
)

@Entity(
  tableName = "command_history",
  indices = [Index(name = "index_command_history_user_exec", value = ["localUserId", "executedAtMillis"])],
)
data class CommandHistoryEntity(
  @PrimaryKey val id: String,
  val commandText: String,
  val intentName: String,
  val domainName: String,
  val riskLevel: String,
  val statusLabel: String,
  val workflowId: String? = null,
  val localUserId: String,
  val executedAtMillis: Long,
)

@Entity(
  tableName = "saved_searches",
  indices = [Index(name = "index_saved_searches_user_used", value = ["localUserId", "lastUsedAtMillis"])],
)
data class SavedSearchEntity(
  @PrimaryKey val id: String,
  val label: String,
  val queryText: String,
  val domainFilterName: String? = null,
  val isCommand: Boolean = false,
  val localUserId: String,
  val createdAtMillis: Long,
  val lastUsedAtMillis: Long,
)

@Entity(tableName = "dismissed_command_shortcuts")
data class DismissedShortcutEntity(
  @PrimaryKey val dedupKey: String,
  val dismissedAtMillis: Long,
)

@Entity(tableName = "background_activities")
data class BackgroundActivityEntity(
  @PrimaryKey val id: String,
  val category: String,
  val title: String,
  val subtitle: String,
  val status: String,
  val progressFraction: Float? = null,
  val relatedWorkflowId: String? = null,
  val relatedRoute: String? = null,
  val canRetry: Boolean = false,
  val canCancel: Boolean = false,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

@Dao
interface CommandCenterDao {
  @Query("SELECT * FROM workflow_executions ORDER BY updatedAtMillis DESC LIMIT 60")
  fun observeWorkflows(): Flow<List<WorkflowExecutionEntity>>

  @Query("SELECT * FROM workflow_executions ORDER BY updatedAtMillis DESC")
  suspend fun getWorkflowsOnce(): List<WorkflowExecutionEntity>

  @Query("SELECT * FROM workflow_executions WHERE id = :workflowId LIMIT 1")
  suspend fun getWorkflowById(workflowId: String): WorkflowExecutionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWorkflow(entity: WorkflowExecutionEntity)

  @Query("SELECT * FROM workflow_steps ORDER BY stepOrder ASC")
  fun observeAllWorkflowSteps(): Flow<List<WorkflowStepEntity>>

  @Query("SELECT * FROM workflow_steps WHERE workflowId = :workflowId ORDER BY stepOrder ASC")
  suspend fun getStepsForWorkflowOnce(workflowId: String): List<WorkflowStepEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSteps(steps: List<WorkflowStepEntity>)

  @Query("DELETE FROM workflow_steps WHERE workflowId = :workflowId")
  suspend fun deleteStepsForWorkflow(workflowId: String)

  @Transaction
  suspend fun saveWorkflowWithSteps(
    workflow: WorkflowExecutionEntity,
    steps: List<WorkflowStepEntity>,
  ) {
    upsertWorkflow(workflow)
    deleteStepsForWorkflow(workflow.id)
    if (steps.isNotEmpty()) {
      upsertSteps(steps)
    }
  }

  @Query("SELECT * FROM command_history WHERE localUserId = :localUserId ORDER BY executedAtMillis DESC LIMIT 60")
  fun observeCommandHistory(localUserId: String): Flow<List<CommandHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCommandHistory(entity: CommandHistoryEntity)

  @Query("DELETE FROM command_history WHERE id = :id")
  suspend fun deleteCommandHistoryById(id: String)

  @Query("DELETE FROM command_history WHERE localUserId = :localUserId")
  suspend fun clearCommandHistoryForUser(localUserId: String)

  @Query("SELECT * FROM saved_searches WHERE localUserId = :localUserId ORDER BY lastUsedAtMillis DESC")
  fun observeSavedSearches(localUserId: String): Flow<List<SavedSearchEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSavedSearch(entity: SavedSearchEntity)

  @Query("DELETE FROM saved_searches WHERE id = :id")
  suspend fun deleteSavedSearch(id: String)

  @Query("SELECT * FROM dismissed_command_shortcuts")
  fun observeDismissedShortcuts(): Flow<List<DismissedShortcutEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun dismissShortcut(entity: DismissedShortcutEntity)

  @Query("DELETE FROM dismissed_command_shortcuts")
  suspend fun clearDismissedShortcuts()

  @Query("SELECT * FROM background_activities ORDER BY updatedAtMillis DESC LIMIT 80")
  fun observeBackgroundActivities(): Flow<List<BackgroundActivityEntity>>

  @Query("SELECT * FROM background_activities WHERE id = :id LIMIT 1")
  suspend fun getBackgroundActivityById(id: String): BackgroundActivityEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBackgroundActivity(entity: BackgroundActivityEntity)

  @Query("DELETE FROM background_activities WHERE id = :id")
  suspend fun deleteBackgroundActivity(id: String)
}
