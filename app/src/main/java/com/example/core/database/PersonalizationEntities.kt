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
  tableName = "behavioral_signals",
  indices = [Index(name = "index_behavioral_signals_recorded", value = ["recordedAtMillis"])],
)
data class BehavioralSignalEntity(
  @PrimaryKey val id: String,
  val signalType: String,
  val targetKey: String,
  val targetLabel: String,
  val cuisine: String? = null,
  val mealType: String? = null,
  val durationMinutes: Int? = null,
  val weight: Double,
  val isExplicitFeedback: Boolean,
  val recordedAtMillis: Long,
)

@Entity(tableName = "inferred_preferences")
data class InferredPreferenceEntity(
  @PrimaryKey val id: String,
  val domain: String,
  val preferenceKey: String,
  val displayLabel: String,
  val score: Double,
  val supportCount: Int,
  val isSuppressedByUser: Boolean,
  val isPinnedByUser: Boolean,
  val updatedAtMillis: Long,
)

@Entity(tableName = "recommendation_feedback")
data class RecommendationFeedbackEntity(
  @PrimaryKey val recipeId: String,
  val sentiment: Int, // +1 liked / more like this, -1 disliked / less like this
  val reasonNote: String = "",
  val updatedAtMillis: Long,
)

@Entity(tableName = "translation_cache")
data class TranslationCacheEntity(
  @PrimaryKey val cacheKey: String, // recipeId:langCode:titleHash
  val recipeId: String,
  val languageCode: String,
  val translatedTitle: String,
  val translatedSubtitle: String,
  val translatedPayloadJson: String,
  val createdAtMillis: Long,
)

@Entity(
  tableName = "notification_history",
  indices = [Index(name = "index_notification_history_supp_created", value = ["wasSuppressedBySettings", "createdAtMillis"])],
)
data class NotificationHistoryEntity(
  @PrimaryKey val id: String,
  val dedupKey: String,
  val category: String,
  val priority: String,
  val title: String,
  val message: String,
  val wasSuppressedBySettings: Boolean,
  val suppressionReason: String? = null,
  val createdAtMillis: Long,
)

@Entity(tableName = "preference_conflicts")
data class PreferenceConflictEntity(
  @PrimaryKey val id: String,
  val fieldPath: String,
  val localSummary: String,
  val remoteSummary: String,
  val resolvedSummary: String,
  val strategyApplied: String,
  val resolvedAtMillis: Long,
)

@Dao
interface PersonalizationDao {
  @Query("SELECT * FROM behavioral_signals ORDER BY recordedAtMillis DESC LIMIT 200")
  fun observeSignals(): Flow<List<BehavioralSignalEntity>>

  @Query("SELECT * FROM behavioral_signals ORDER BY recordedAtMillis DESC")
  suspend fun getAllSignalsOnce(): List<BehavioralSignalEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSignal(signal: BehavioralSignalEntity)

  @Query("DELETE FROM behavioral_signals WHERE id = :id")
  suspend fun deleteSignalById(id: String)

  @Query("DELETE FROM behavioral_signals")
  suspend fun clearAllSignals()

  @Query("SELECT * FROM inferred_preferences ORDER BY score DESC")
  fun observeInferredPreferences(): Flow<List<InferredPreferenceEntity>>

  @Query("SELECT * FROM inferred_preferences ORDER BY score DESC")
  suspend fun getInferredPreferencesOnce(): List<InferredPreferenceEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertInferredPreference(pref: InferredPreferenceEntity)

  @Query("DELETE FROM inferred_preferences WHERE id = :id")
  suspend fun deleteInferredPreference(id: String)

  @Query("DELETE FROM inferred_preferences")
  suspend fun clearAllInferredPreferences()

  @Query("SELECT * FROM recommendation_feedback ORDER BY updatedAtMillis DESC")
  fun observeFeedback(): Flow<List<RecommendationFeedbackEntity>>

  @Query("SELECT * FROM recommendation_feedback")
  suspend fun getFeedbackOnce(): List<RecommendationFeedbackEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFeedback(feedback: RecommendationFeedbackEntity)

  @Query("DELETE FROM recommendation_feedback WHERE recipeId = :recipeId")
  suspend fun deleteFeedback(recipeId: String)

  @Query("DELETE FROM recommendation_feedback")
  suspend fun clearAllFeedback()

  @Query("SELECT * FROM translation_cache WHERE cacheKey = :cacheKey LIMIT 1")
  suspend fun getCachedTranslation(cacheKey: String): TranslationCacheEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTranslationCache(entry: TranslationCacheEntity)

  @Query("DELETE FROM translation_cache")
  suspend fun clearTranslationCache()

  @Query("SELECT * FROM notification_history ORDER BY createdAtMillis DESC LIMIT 120")
  fun observeNotificationHistory(): Flow<List<NotificationHistoryEntity>>

  @Query("SELECT COUNT(*) FROM notification_history WHERE wasSuppressedBySettings = 0 AND createdAtMillis >= :sinceMillis")
  suspend fun countDeliveredSince(sinceMillis: Long): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertNotificationHistory(entry: NotificationHistoryEntity)

  @Query("DELETE FROM notification_history")
  suspend fun clearNotificationHistory()

  @Query("SELECT * FROM preference_conflicts ORDER BY resolvedAtMillis DESC LIMIT 50")
  fun observeConflicts(): Flow<List<PreferenceConflictEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertConflict(conflict: PreferenceConflictEntity)

  @Query("DELETE FROM preference_conflicts")
  suspend fun clearConflicts()
}
