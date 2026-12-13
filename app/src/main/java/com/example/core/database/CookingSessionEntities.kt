package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
  tableName = "cooking_sessions",
  indices = [
    Index(name = "index_cooking_sessions_recipe_status", value = ["recipeId", "status"]),
    Index(name = "index_cooking_sessions_status_active", value = ["status", "lastActiveAtMillis"]),
  ],
)
data class CookingSessionEntity(
  @PrimaryKey val sessionId: String,
  val recipeId: String,
  val recipeTitle: String,
  val status: String,
  val currentStepIndex: Int,
  val servings: Int,
  val completedStepsJoined: String,
  val checkedIngredientsJoined: String,
  val checkedEquipmentJoined: String,
  val checkedPrepTasksJoined: String,
  val stepNotesJson: String,
  val instructionDetailLevel: String,
  val highContrastCooking: Boolean,
  val cookingTextScale: Float,
  val reducedMotion: Boolean,
  val keepScreenAwake: Boolean,
  val workspaceId: String?,
  val sessionStartedAtMillis: Long,
  val lastActiveAtMillis: Long,
  val completedAtMillis: Long?,
  val actualTotalMinutes: Int?,
  val userRating: Int?,
  val difficultyFeedback: String?,
  val postCookNotes: String,
  val recordedModifications: String,
  val recordedSubstitutions: String,
  val completionPhotoUri: String?,
)

@Entity(
  tableName = "cooking_timers",
  indices = [Index(name = "index_cooking_timers_session_completed", value = ["sessionId", "isCompleted"])],
)
data class CookingTimerEntity(
  @PrimaryKey val id: String,
  val sessionId: String,
  val label: String,
  val stepNumber: Int?,
  val stepTitle: String?,
  val remainingSeconds: Int,
  val totalSeconds: Int,
  val isRunning: Boolean,
  val isCompleted: Boolean,
  val targetEndEpochMs: Long?,
  val createdAtMillis: Long,
  val completedAtMillis: Long?,
)

@Entity(
  tableName = "cooking_feedback",
  indices = [Index(name = "index_cooking_feedback_recipe_created", value = ["recipeId", "createdAtMillis"])],
)
data class CookingSessionFeedbackEntity(
  @PrimaryKey val id: String,
  val sessionId: String,
  val recipeId: String,
  val recipeTitle: String,
  val rating: Int,
  val difficultyFeedback: String,
  val actualTotalMinutes: Int?,
  val actualServings: Int,
  val cookingNotes: String,
  val modifications: String,
  val substitutions: String,
  val photoUri: String?,
  val savedPersonalImprovementRecipeId: String?,
  val createdAtMillis: Long,
)

@Dao
interface CookingDao {
  @Query("SELECT * FROM cooking_sessions ORDER BY lastActiveAtMillis DESC LIMIT 30")
  fun observeSessions(): Flow<List<CookingSessionEntity>>

  @Query("SELECT * FROM cooking_sessions WHERE status IN ('PREPARING', 'ACTIVE', 'PAUSED') ORDER BY lastActiveAtMillis DESC LIMIT 1")
  fun observeLatestActiveOrPausedSession(): Flow<CookingSessionEntity?>

  @Query("SELECT * FROM cooking_sessions WHERE sessionId = :sessionId LIMIT 1")
  suspend fun getSessionById(sessionId: String): CookingSessionEntity?

  @Query("SELECT * FROM cooking_sessions WHERE recipeId = :recipeId AND status IN ('PREPARING', 'ACTIVE', 'PAUSED') ORDER BY lastActiveAtMillis DESC LIMIT 1")
  suspend fun getActiveOrPausedSessionForRecipe(recipeId: String): CookingSessionEntity?

  @Query("SELECT * FROM cooking_sessions ORDER BY lastActiveAtMillis DESC LIMIT 30")
  suspend fun getSessionsOnce(): List<CookingSessionEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSession(session: CookingSessionEntity)

  @Query("DELETE FROM cooking_sessions WHERE sessionId = :sessionId")
  suspend fun deleteSession(sessionId: String)

  @Query("SELECT * FROM cooking_timers ORDER BY createdAtMillis ASC")
  fun observeAllTimers(): Flow<List<CookingTimerEntity>>

  @Query("SELECT * FROM cooking_timers WHERE sessionId = :sessionId ORDER BY createdAtMillis ASC")
  suspend fun getTimersForSessionOnce(sessionId: String): List<CookingTimerEntity>

  @Query("SELECT * FROM cooking_timers WHERE isCompleted = 0 ORDER BY createdAtMillis ASC")
  suspend fun getPendingTimersOnce(): List<CookingTimerEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTimers(timers: List<CookingTimerEntity>)

  @Query("DELETE FROM cooking_timers WHERE sessionId = :sessionId")
  suspend fun deleteTimersForSession(sessionId: String)

  @Query("SELECT * FROM cooking_feedback ORDER BY createdAtMillis DESC LIMIT 40")
  fun observeFeedback(): Flow<List<CookingSessionFeedbackEntity>>

  @Query("SELECT * FROM cooking_feedback WHERE recipeId = :recipeId ORDER BY createdAtMillis DESC")
  suspend fun getFeedbackForRecipeOnce(recipeId: String): List<CookingSessionFeedbackEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFeedback(feedback: CookingSessionFeedbackEntity)
}
