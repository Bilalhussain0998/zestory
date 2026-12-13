package com.example.core.data

import com.example.core.database.BehavioralSignalEntity
import com.example.core.database.InferredPreferenceEntity
import com.example.core.database.NotificationHistoryEntity
import com.example.core.database.PersonalizationDao
import com.example.core.database.PreferenceConflictEntity
import com.example.core.database.RecommendationFeedbackEntity
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.BehavioralLearningEngine
import com.example.core.intelligence.UnifiedNotificationEngine
import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.BehavioralSignalType
import com.example.core.model.InferredPreference
import com.example.core.model.MealType
import com.example.core.model.NotificationDispatchDecision
import com.example.core.model.NotificationHistoryRecord
import com.example.core.model.PersonalizationConflictRecord
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.UnifiedNotificationPreferences
import com.example.core.model.UnifiedNotificationRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class PersonalizationRepository(
  private val dao: PersonalizationDao,
) {
  val behavioralSignals: Flow<List<BehavioralSignalRecord>> =
    dao.observeSignals().map { list -> list.map { it.toDomain() } }

  val inferredPreferences: Flow<List<InferredPreference>> =
    dao.observeInferredPreferences().map { list -> list.map { it.toDomain() } }

  val recommendationFeedback: Flow<Map<String, Int>> =
    dao.observeFeedback().map { list -> list.associate { it.recipeId to it.sentiment } }

  val notificationHistory: Flow<List<NotificationHistoryRecord>> =
    dao.observeNotificationHistory().map { list -> list.map { it.toDomain() } }

  val conflictHistory: Flow<List<PersonalizationConflictRecord>> =
    dao.observeConflicts().map { list -> list.map { it.toDomain() } }

  suspend fun recordBehavioralSignal(
    signalType: BehavioralSignalType,
    targetKey: String,
    targetLabel: String,
    cuisine: String? = null,
    mealType: MealType? = null,
    durationMinutes: Int? = null,
    isExplicitFeedback: Boolean = false,
    privacySettings: PrivacyAndLearningSettings = PrivacyAndLearningSettings(),
  ) {
    if (!privacySettings.behavioralLearningEnabled && !isExplicitFeedback) return
    val now = System.currentTimeMillis()
    val entity = BehavioralSignalEntity(
      id = "sig_${signalType.name}_${targetKey.hashCode()}_$now",
      signalType = signalType.name,
      targetKey = targetKey,
      targetLabel = targetLabel,
      cuisine = cuisine,
      mealType = mealType?.name,
      durationMinutes = durationMinutes,
      weight = signalType.defaultWeight,
      isExplicitFeedback = isExplicitFeedback,
      recordedAtMillis = now,
    )
    dao.insertSignal(entity)
    recomputeInferredPreferences(privacySettings)
  }

  suspend fun recomputeInferredPreferences(
    privacySettings: PrivacyAndLearningSettings = PrivacyAndLearningSettings(),
  ) {
    val signals = dao.getAllSignalsOnce().map { it.toDomain() }
    val existing = dao.getInferredPreferencesOnce().map { it.toDomain() }
    val derived = BehavioralLearningEngine.deriveInferredPreferences(signals, existing, privacySettings)
    derived.forEach { inf ->
      dao.upsertInferredPreference(inf.toEntity())
    }
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun setInferredSuppressed(id: String, suppressed: Boolean) {
    val current = dao.getInferredPreferencesOnce().firstOrNull { it.id == id } ?: return
    dao.upsertInferredPreference(
      current.copy(isSuppressedByUser = suppressed, updatedAtMillis = System.currentTimeMillis()),
    )
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun setInferredPinned(id: String, pinned: Boolean) {
    val current = dao.getInferredPreferencesOnce().firstOrNull { it.id == id } ?: return
    dao.upsertInferredPreference(
      current.copy(isPinnedByUser = pinned, isSuppressedByUser = false, updatedAtMillis = System.currentTimeMillis()),
    )
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun deleteInferredPreference(id: String) {
    dao.deleteInferredPreference(id)
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun deleteBehavioralSignal(id: String) {
    dao.deleteSignalById(id)
    recomputeInferredPreferences()
  }

  suspend fun setRecommendationFeedback(recipeId: String, sentiment: Int, note: String = "") {
    dao.upsertFeedback(
      RecommendationFeedbackEntity(
        recipeId = recipeId,
        sentiment = sentiment,
        reasonNote = note,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun clearRecommendationFeedback(recipeId: String) {
    dao.deleteFeedback(recipeId)
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun evaluateAndLogNotification(
    request: UnifiedNotificationRequest,
    prefs: UnifiedNotificationPreferences,
  ): NotificationDispatchDecision {
    val now = System.currentTimeMillis()
    val dayAgo = now - 86_400_000L
    val deliveredToday = dao.countDeliveredSince(dayAgo)
    val decision = UnifiedNotificationEngine.evaluateDispatch(request, prefs, deliveredToday, now)
    dao.insertNotificationHistory(
      NotificationHistoryEntity(
        id = "nh_${request.dedupKey.hashCode()}_$now",
        dedupKey = request.dedupKey,
        category = request.category,
        priority = request.priority.name,
        title = request.title,
        message = request.message,
        wasSuppressedBySettings = !decision.shouldDeliver,
        suppressionReason = decision.suppressionReason,
        createdAtMillis = now,
      ),
    )
    return decision
  }

  suspend fun recordConflict(conflict: PersonalizationConflictRecord) {
    dao.insertConflict(
      PreferenceConflictEntity(
        id = conflict.id,
        fieldPath = conflict.fieldPath,
        localSummary = conflict.localSummary,
        remoteSummary = conflict.remoteSummary,
        resolvedSummary = conflict.resolvedSummary,
        strategyApplied = conflict.strategyApplied.name,
        resolvedAtMillis = conflict.resolvedAtMillis,
      ),
    )
  }

  suspend fun clearAllLearningData() {
    dao.clearAllSignals()
    dao.clearAllInferredPreferences()
    dao.clearAllFeedback()
    dao.clearTranslationCache()
    AdaptiveRecommendationEngine.invalidateCache()
  }

  suspend fun clearNotificationHistory() {
    dao.clearNotificationHistory()
  }

  suspend fun snapshotForExport(): Pair<List<BehavioralSignalRecord>, List<InferredPreference>> =
    behavioralSignals.first() to inferredPreferences.first()
}

private fun BehavioralSignalEntity.toDomain() = BehavioralSignalRecord(
  id = id,
  signalType = runCatching { BehavioralSignalType.valueOf(signalType) }.getOrDefault(BehavioralSignalType.RECIPE_VIEWED),
  targetKey = targetKey,
  targetLabel = targetLabel,
  cuisine = cuisine,
  mealType = mealType?.let { runCatching { MealType.valueOf(it) }.getOrNull() },
  durationMinutes = durationMinutes,
  weight = weight,
  isExplicitFeedback = isExplicitFeedback,
  recordedAtMillis = recordedAtMillis,
)

private fun InferredPreferenceEntity.toDomain() = InferredPreference(
  id = id,
  domain = domain,
  key = preferenceKey,
  displayLabel = displayLabel,
  score = score,
  supportCount = supportCount,
  isSuppressedByUser = isSuppressedByUser,
  isPinnedByUser = isPinnedByUser,
  updatedAtMillis = updatedAtMillis,
)

private fun InferredPreference.toEntity() = InferredPreferenceEntity(
  id = id,
  domain = domain,
  preferenceKey = key,
  displayLabel = displayLabel,
  score = score,
  supportCount = supportCount,
  isSuppressedByUser = isSuppressedByUser,
  isPinnedByUser = isPinnedByUser,
  updatedAtMillis = updatedAtMillis,
)

private fun NotificationHistoryEntity.toDomain() = NotificationHistoryRecord(
  id = id,
  dedupKey = dedupKey,
  category = category,
  priority = priority,
  title = title,
  message = message,
  wasSuppressedBySettings = wasSuppressedBySettings,
  suppressionReason = suppressionReason,
  createdAtMillis = createdAtMillis,
)

private fun PreferenceConflictEntity.toDomain() = PersonalizationConflictRecord(
  id = id,
  fieldPath = fieldPath,
  localSummary = localSummary,
  remoteSummary = remoteSummary,
  resolvedSummary = resolvedSummary,
  strategyApplied = runCatching { SyncConflictStrategy.valueOf(strategyApplied) }
    .getOrDefault(SyncConflictStrategy.PRESERVE_STRICTEST_SAFETY_AND_LATEST),
  resolvedAtMillis = resolvedAtMillis,
)
