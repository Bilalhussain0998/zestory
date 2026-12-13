package com.example.core.data

import com.example.core.database.DiscoveryDao
import com.example.core.database.DiscoveryFeedbackEntity
import com.example.core.database.SearchHistoryEntity
import com.example.core.model.DiscoveryFeedbackRecord
import com.example.core.model.DiscoveryFeedbackType
import com.example.core.model.SearchHistoryEntry
import com.example.core.model.SearchMode
import com.example.core.model.SearchPrivacyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DiscoveryRepository(
  private val discoveryDao: DiscoveryDao,
) {
  fun observeSearchHistory(localUserId: String): Flow<List<SearchHistoryEntry>> =
    discoveryDao.observeSearchHistory(localUserId).map { list ->
      list.map {
        SearchHistoryEntry(
          id = it.id,
          queryText = it.queryText,
          mode = runCatching { SearchMode.valueOf(it.mode) }.getOrDefault(SearchMode.TEXT),
          resultCount = it.resultCount,
          localUserId = it.localUserId,
          searchedAtMillis = it.searchedAtMillis,
        )
      }
    }

  val feedbackRecords: Flow<List<DiscoveryFeedbackRecord>> =
    discoveryDao.observeDiscoveryFeedback().map { list ->
      list.map {
        DiscoveryFeedbackRecord(
          id = it.id,
          recipeId = it.recipeId,
          actionType = runCatching { DiscoveryFeedbackType.valueOf(it.actionType) }.getOrDefault(DiscoveryFeedbackType.IRRELEVANT),
          note = it.note,
          createdAtMillis = it.createdAtMillis,
        )
      }
    }

  suspend fun recordSearch(
    queryText: String,
    mode: SearchMode,
    resultCount: Int,
    localUserId: String,
    privacy: SearchPrivacyPreferences,
  ) {
    val clean = queryText.trim()
    if (clean.isBlank()) return
    if (privacy.searchHistoryPaused) return
    if (mode == SearchMode.VOICE && !privacy.voiceSearchHistoryEnabled) return
    if (mode == SearchMode.IMAGE && !privacy.imageSearchHistoryEnabled) return

    discoveryDao.upsertSearchHistory(
      SearchHistoryEntity(
        id = "sh_${localUserId}_${clean.lowercase().hashCode()}_${mode.name}",
        queryText = clean,
        mode = mode.name,
        resultCount = resultCount,
        localUserId = localUserId,
        searchedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun deleteSearchHistoryEntry(id: String) {
    discoveryDao.deleteSearchHistoryById(id)
  }

  suspend fun clearSearchHistory(localUserId: String) {
    discoveryDao.clearSearchHistoryForUser(localUserId)
  }

  suspend fun recordDiscoveryFeedback(
    recipeId: String,
    actionType: DiscoveryFeedbackType,
    note: String = "",
  ) {
    discoveryDao.upsertDiscoveryFeedback(
      DiscoveryFeedbackEntity(
        id = "dfb_${recipeId}_${actionType.name}",
        recipeId = recipeId,
        actionType = actionType.name,
        note = note.trim(),
        createdAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun removeDiscoveryFeedback(recipeId: String, actionType: DiscoveryFeedbackType) {
    discoveryDao.deleteFeedbackByRecipeAndType(recipeId, actionType.name)
  }

  suspend fun clearAllFeedback() {
    discoveryDao.clearAllDiscoveryFeedback()
  }
}
