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
  tableName = "search_history",
  indices = [Index(name = "index_search_history_user_searched", value = ["localUserId", "searchedAtMillis"])],
)
data class SearchHistoryEntity(
  @PrimaryKey val id: String,
  val queryText: String,
  val mode: String,
  val resultCount: Int,
  val localUserId: String,
  val searchedAtMillis: Long,
)

@Entity(
  tableName = "discovery_feedback",
  indices = [Index(name = "index_discovery_feedback_recipe_type", value = ["recipeId", "actionType"])],
)
data class DiscoveryFeedbackEntity(
  @PrimaryKey val id: String,
  val recipeId: String,
  val actionType: String,
  val note: String = "",
  val createdAtMillis: Long,
)

@Dao
interface DiscoveryDao {
  @Query("SELECT * FROM search_history WHERE localUserId = :localUserId ORDER BY searchedAtMillis DESC LIMIT 60")
  fun observeSearchHistory(localUserId: String): Flow<List<SearchHistoryEntity>>

  @Query("SELECT * FROM search_history ORDER BY searchedAtMillis DESC LIMIT 60")
  suspend fun getAllSearchHistoryOnce(): List<SearchHistoryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSearchHistory(entry: SearchHistoryEntity)

  @Query("DELETE FROM search_history WHERE id = :id")
  suspend fun deleteSearchHistoryById(id: String)

  @Query("DELETE FROM search_history WHERE localUserId = :localUserId")
  suspend fun clearSearchHistoryForUser(localUserId: String)

  @Query("DELETE FROM search_history")
  suspend fun clearAllSearchHistory()

  @Query("SELECT * FROM discovery_feedback ORDER BY createdAtMillis DESC")
  fun observeDiscoveryFeedback(): Flow<List<DiscoveryFeedbackEntity>>

  @Query("SELECT * FROM discovery_feedback ORDER BY createdAtMillis DESC")
  suspend fun getAllDiscoveryFeedbackOnce(): List<DiscoveryFeedbackEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDiscoveryFeedback(entity: DiscoveryFeedbackEntity)

  @Query("DELETE FROM discovery_feedback WHERE recipeId = :recipeId AND actionType = :actionType")
  suspend fun deleteFeedbackByRecipeAndType(recipeId: String, actionType: String)

  @Query("DELETE FROM discovery_feedback WHERE id = :id")
  suspend fun deleteFeedbackById(id: String)

  @Query("DELETE FROM discovery_feedback")
  suspend fun clearAllDiscoveryFeedback()
}
