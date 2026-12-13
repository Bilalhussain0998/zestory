package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "dashboard_layouts")
data class DashboardLayoutEntity(
  @PrimaryKey val workspaceKey: String,
  val id: String,
  val presetUsed: String,
  val widgetsJson: String,
  val previousWidgetsJson: String?,
  val syncStatus: String = "LOCAL_ONLY",
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "insight_feedback")
data class InsightFeedbackEntity(
  @PrimaryKey val dedupKey: String,
  val isDismissed: Boolean = false,
  val snoozedUntilMillis: Long? = null,
  val feedbackUseful: Boolean? = null,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Dao
interface DashboardDao {
  @Query("SELECT * FROM dashboard_layouts WHERE workspaceKey = :workspaceKey LIMIT 1")
  fun observeLayoutForWorkspace(workspaceKey: String): Flow<DashboardLayoutEntity?>

  @Query("SELECT * FROM dashboard_layouts WHERE workspaceKey = :workspaceKey LIMIT 1")
  suspend fun getLayoutForWorkspaceOnce(workspaceKey: String): DashboardLayoutEntity?

  @Query("SELECT * FROM dashboard_layouts")
  suspend fun getAllLayoutsOnce(): List<DashboardLayoutEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertLayout(entity: DashboardLayoutEntity)

  @Query("DELETE FROM dashboard_layouts WHERE workspaceKey = :workspaceKey")
  suspend fun deleteLayout(workspaceKey: String)

  @Query("SELECT * FROM insight_feedback")
  fun observeAllInsightFeedback(): Flow<List<InsightFeedbackEntity>>

  @Query("SELECT * FROM insight_feedback WHERE dedupKey = :dedupKey LIMIT 1")
  suspend fun getInsightFeedback(dedupKey: String): InsightFeedbackEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertInsightFeedback(entity: InsightFeedbackEntity)

  @Query("DELETE FROM insight_feedback")
  suspend fun clearAllInsightFeedback()
}
