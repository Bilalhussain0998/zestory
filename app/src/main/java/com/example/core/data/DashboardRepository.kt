package com.example.core.data

import com.example.core.database.DashboardDao
import com.example.core.database.DashboardLayoutEntity
import com.example.core.database.InsightFeedbackEntity
import com.example.core.model.DashboardLayoutSnapshot
import com.example.core.model.DashboardStagePreset
import com.example.core.model.DashboardWidgetConfig
import com.example.core.model.DashboardWidgetSize
import com.example.core.model.DashboardWidgetType
import com.example.core.model.ResourceSyncStatus
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DashboardRepository(
  private val dashboardDao: DashboardDao,
) {
  companion object {
    const val PERSONAL_WORKSPACE_KEY = "personal"

    private val moshi: Moshi = Moshi.Builder()
      .addLast(KotlinJsonAdapterFactory())
      .build()

    private val widgetListType = Types.newParameterizedType(List::class.java, DashboardWidgetConfig::class.java)
    private val widgetListAdapter: JsonAdapter<List<DashboardWidgetConfig>> = moshi.adapter(widgetListType)

    fun workspaceKeyFor(workspaceId: String?): String =
      if (workspaceId.isNullOrBlank()) PERSONAL_WORKSPACE_KEY else "household_$workspaceId"

    fun inferStagePreset(
      onboardingCompleted: Boolean,
      isRegisteredAccount: Boolean,
      activeWorkspaceId: String?,
      inventoryCount: Int,
    ): DashboardStagePreset = when {
      !activeWorkspaceId.isNullOrBlank() -> DashboardStagePreset.HOUSEHOLD
      !onboardingCompleted && !isRegisteredAccount -> DashboardStagePreset.GUEST_USER
      !isRegisteredAccount && inventoryCount == 0 -> DashboardStagePreset.GUEST_USER
      inventoryCount == 0 -> DashboardStagePreset.NEW_USER
      inventoryCount < 6 -> DashboardStagePreset.SMALL_INVENTORY
      inventoryCount >= 10 -> DashboardStagePreset.EXTENSIVE_INVENTORY
      else -> DashboardStagePreset.PERSONAL
    }

    fun buildPresetWidgets(preset: DashboardStagePreset): List<DashboardWidgetConfig> {
      val orderedPriority: List<DashboardWidgetType>
      val visibleSet: Set<DashboardWidgetType>
      when (preset) {
        DashboardStagePreset.NEW_USER -> {
          orderedPriority = listOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
            DashboardWidgetType.SAVED_RECIPES,
            DashboardWidgetType.RECENT_ACTIVITY,
          )
          visibleSet = setOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.SHOPPING_PROGRESS,
          )
        }
        DashboardStagePreset.GUEST_USER -> {
          orderedPriority = listOf(
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.SAVED_RECIPES,
            DashboardWidgetType.RECENT_ACTIVITY,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
          )
          visibleSet = setOf(
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.SHOPPING_PROGRESS,
          )
        }
        DashboardStagePreset.SMALL_INVENTORY -> {
          orderedPriority = listOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.SAVED_RECIPES,
            DashboardWidgetType.RECENT_ACTIVITY,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
          )
          visibleSet = setOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.SHOPPING_PROGRESS,
          )
        }
        DashboardStagePreset.EXTENSIVE_INVENTORY -> {
          orderedPriority = listOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.SAVED_RECIPES,
            DashboardWidgetType.RECENT_ACTIVITY,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
          )
          visibleSet = setOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.SHOPPING_PROGRESS,
          )
        }
        DashboardStagePreset.PERSONAL -> {
          orderedPriority = listOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.SAVED_RECIPES,
            DashboardWidgetType.RECENT_ACTIVITY,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
          )
          visibleSet = setOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
          )
        }
        DashboardStagePreset.HOUSEHOLD -> {
          orderedPriority = listOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
            DashboardWidgetType.EXPIRING_SOON,
            DashboardWidgetType.RESTOCKING_SUGGESTIONS,
            DashboardWidgetType.FOOD_WASTE_SUMMARY,
            DashboardWidgetType.BEST_INGREDIENT_MATCHES,
            DashboardWidgetType.RECIPE_SUGGESTIONS,
            DashboardWidgetType.SAVED_RECIPES,
            DashboardWidgetType.RECENT_ACTIVITY,
          )
          visibleSet = setOf(
            DashboardWidgetType.KITCHEN_INSIGHTS,
            DashboardWidgetType.HOUSEHOLD_ACTIVITY,
            DashboardWidgetType.SHOPPING_PROGRESS,
            DashboardWidgetType.KITCHEN_TASKS,
            DashboardWidgetType.UPCOMING_MEALS,
            DashboardWidgetType.INVENTORY_SUMMARY,
            DashboardWidgetType.FRESHNESS_OVERVIEW,
          )
        }
      }

      return orderedPriority.mapIndexed { idx, type ->
        DashboardWidgetConfig(
          widgetType = type,
          orderIndex = idx,
          isVisible = type in visibleSet,
        )
      }
    }
  }

  val insightFeedback: Flow<Map<String, InsightFeedbackEntity>> =
    dashboardDao.observeAllInsightFeedback().map { list ->
      list.associateBy { it.dedupKey }
    }

  fun observeLayout(workspaceId: String?): Flow<DashboardLayoutSnapshot?> =
    dashboardDao.observeLayoutForWorkspace(workspaceKeyFor(workspaceId)).map { entity ->
      entity?.toSnapshot()
    }

  suspend fun ensureOrGetLayout(
    workspaceId: String?,
    fallbackPreset: DashboardStagePreset,
  ): DashboardLayoutSnapshot {
    val key = workspaceKeyFor(workspaceId)
    val existing = dashboardDao.getLayoutForWorkspaceOnce(key)
    if (existing != null) return existing.toSnapshot()

    val widgets = buildPresetWidgets(fallbackPreset)
    val entity = DashboardLayoutEntity(
      workspaceKey = key,
      id = "layout_$key",
      presetUsed = fallbackPreset.name,
      widgetsJson = encodeWidgets(widgets),
      previousWidgetsJson = null,
      syncStatus = if (workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC.name else ResourceSyncStatus.LOCAL_ONLY.name,
      updatedAtMillis = System.currentTimeMillis(),
    )
    dashboardDao.upsertLayout(entity)
    return entity.toSnapshot()
  }

  suspend fun toggleWidgetVisibility(
    workspaceId: String?,
    widgetType: DashboardWidgetType,
    fallbackPreset: DashboardStagePreset,
  ) {
    val current = ensureOrGetLayout(workspaceId, fallbackPreset)
    val nextWidgets = current.widgets.map { cfg ->
      if (cfg.widgetType == widgetType) cfg.copy(isVisible = !cfg.isVisible) else cfg
    }
    saveWithPrevious(workspaceId, current, current.presetUsed, nextWidgets)
  }

  suspend fun toggleWidgetCollapsed(
    workspaceId: String?,
    widgetType: DashboardWidgetType,
    fallbackPreset: DashboardStagePreset,
  ) {
    val current = ensureOrGetLayout(workspaceId, fallbackPreset)
    val nextWidgets = current.widgets.map { cfg ->
      if (cfg.widgetType == widgetType) cfg.copy(isCollapsed = !cfg.isCollapsed) else cfg
    }
    saveWithPrevious(workspaceId, current, current.presetUsed, nextWidgets, updatePrevious = false)
  }

  suspend fun moveWidget(
    workspaceId: String?,
    widgetType: DashboardWidgetType,
    delta: Int,
    fallbackPreset: DashboardStagePreset,
  ) {
    val current = ensureOrGetLayout(workspaceId, fallbackPreset)
    val ordered = current.widgets.sortedBy { it.orderIndex }.toMutableList()
    val fromIdx = ordered.indexOfFirst { it.widgetType == widgetType }
    if (fromIdx < 0) return
    val toIdx = (fromIdx + delta).coerceIn(0, ordered.lastIndex)
    if (fromIdx == toIdx) return
    val moved = ordered.removeAt(fromIdx)
    ordered.add(toIdx, moved)
    val reindexed = ordered.mapIndexed { idx, cfg -> cfg.copy(orderIndex = idx) }
    saveWithPrevious(workspaceId, current, current.presetUsed, reindexed)
  }

  suspend fun updateWidgetOptions(
    workspaceId: String?,
    widgetType: DashboardWidgetType,
    fallbackPreset: DashboardStagePreset,
    size: DashboardWidgetSize? = null,
    maxItemsToShow: Int? = null,
    showChartOrSparkline: Boolean? = null,
  ) {
    val current = ensureOrGetLayout(workspaceId, fallbackPreset)
    val nextWidgets = current.widgets.map { cfg ->
      if (cfg.widgetType == widgetType) {
        cfg.copy(
          size = size ?: cfg.size,
          maxItemsToShow = maxItemsToShow ?: cfg.maxItemsToShow,
          showChartOrSparkline = showChartOrSparkline ?: cfg.showChartOrSparkline,
        )
      } else cfg
    }
    saveWithPrevious(workspaceId, current, current.presetUsed, nextWidgets)
  }

  suspend fun applyPreset(
    workspaceId: String?,
    preset: DashboardStagePreset,
  ) {
    val current = ensureOrGetLayout(workspaceId, preset)
    val presetWidgets = buildPresetWidgets(preset)
    saveWithPrevious(workspaceId, current, preset, presetWidgets)
  }

  suspend fun restorePreviousLayout(workspaceId: String?): Boolean {
    val key = workspaceKeyFor(workspaceId)
    val existing = dashboardDao.getLayoutForWorkspaceOnce(key) ?: return false
    val prevJson = existing.previousWidgetsJson ?: return false
    dashboardDao.upsertLayout(
      existing.copy(
        widgetsJson = prevJson,
        previousWidgetsJson = existing.widgetsJson,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    return true
  }

  suspend fun resetToDefaultLayout(
    workspaceId: String?,
    defaultPreset: DashboardStagePreset,
  ) {
    val current = ensureOrGetLayout(workspaceId, defaultPreset)
    val defaultWidgets = buildPresetWidgets(defaultPreset)
    saveWithPrevious(workspaceId, current, defaultPreset, defaultWidgets)
  }

  suspend fun dismissInsight(dedupKey: String) {
    val existing = dashboardDao.getInsightFeedback(dedupKey)
    dashboardDao.upsertInsightFeedback(
      (existing ?: InsightFeedbackEntity(dedupKey = dedupKey)).copy(
        isDismissed = true,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun snoozeInsight(dedupKey: String, hours: Int = 24) {
    val existing = dashboardDao.getInsightFeedback(dedupKey)
    val until = System.currentTimeMillis() + hours * 3_600_000L
    dashboardDao.upsertInsightFeedback(
      (existing ?: InsightFeedbackEntity(dedupKey = dedupKey)).copy(
        snoozedUntilMillis = until,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun setInsightUsefulFeedback(dedupKey: String, useful: Boolean) {
    val existing = dashboardDao.getInsightFeedback(dedupKey)
    dashboardDao.upsertInsightFeedback(
      (existing ?: InsightFeedbackEntity(dedupKey = dedupKey)).copy(
        feedbackUseful = useful,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun resetAllDismissedInsights() {
    dashboardDao.clearAllInsightFeedback()
  }

  private suspend fun saveWithPrevious(
    workspaceId: String?,
    current: DashboardLayoutSnapshot,
    preset: DashboardStagePreset,
    nextWidgets: List<DashboardWidgetConfig>,
    updatePrevious: Boolean = true,
  ) {
    val key = workspaceKeyFor(workspaceId)
    val syncStatus = if (workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC.name else ResourceSyncStatus.LOCAL_ONLY.name
    dashboardDao.upsertLayout(
      DashboardLayoutEntity(
        workspaceKey = key,
        id = current.id,
        presetUsed = preset.name,
        widgetsJson = encodeWidgets(nextWidgets),
        previousWidgetsJson = if (updatePrevious) encodeWidgets(current.widgets) else current.previousWidgets?.let(::encodeWidgets),
        syncStatus = syncStatus,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  private fun encodeWidgets(widgets: List<DashboardWidgetConfig>): String =
    widgetListAdapter.toJson(widgets)

  private fun decodeWidgets(json: String?, fallbackPreset: DashboardStagePreset): List<DashboardWidgetConfig> {
    if (json.isNullOrBlank()) return buildPresetWidgets(fallbackPreset)
    val parsed = runCatching { widgetListAdapter.fromJson(json) }.getOrNull() ?: return buildPresetWidgets(fallbackPreset)
    val byType = parsed.associateBy { it.widgetType }
    val defaults = buildPresetWidgets(fallbackPreset)
    val merged = parsed.toMutableList()
    defaults.forEach { def ->
      if (def.widgetType !in byType) {
        merged.add(def.copy(orderIndex = merged.size))
      }
    }
    return merged.sortedBy { it.orderIndex }.mapIndexed { idx, cfg -> cfg.copy(orderIndex = idx) }
  }

  private fun DashboardLayoutEntity.toSnapshot(): DashboardLayoutSnapshot {
    val preset = runCatching { DashboardStagePreset.valueOf(presetUsed) }.getOrDefault(DashboardStagePreset.PERSONAL)
    val currentWidgets = decodeWidgets(widgetsJson, preset)
    val prevWidgets = previousWidgetsJson?.let { decodeWidgets(it, preset) }
    val sync = runCatching { ResourceSyncStatus.valueOf(syncStatus) }.getOrDefault(ResourceSyncStatus.LOCAL_ONLY)
    return DashboardLayoutSnapshot(
      id = id,
      workspaceKey = workspaceKey,
      presetUsed = preset,
      widgets = currentWidgets,
      previousWidgets = prevWidgets,
      syncStatus = sync,
      updatedAtMillis = updatedAtMillis,
    )
  }
}
