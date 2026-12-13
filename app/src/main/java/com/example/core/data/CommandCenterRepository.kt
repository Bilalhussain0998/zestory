package com.example.core.data

import com.example.core.database.BackgroundActivityEntity
import com.example.core.database.CommandCenterDao
import com.example.core.database.CommandHistoryEntity
import com.example.core.database.DismissedShortcutEntity
import com.example.core.database.SavedSearchEntity
import com.example.core.database.WorkflowExecutionEntity
import com.example.core.database.WorkflowStepEntity
import com.example.core.model.BackgroundActivityCategory
import com.example.core.model.BackgroundActivityItem
import com.example.core.model.CommandHistoryRecord
import com.example.core.model.CommandInterpretation
import com.example.core.model.CommandRiskLevel
import com.example.core.model.CrossFeatureWorkflowType
import com.example.core.model.SavedSearchShortcut
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.WorkflowExecutionRecord
import com.example.core.model.WorkflowRunStatus
import com.example.core.model.WorkflowStepRecord
import com.example.core.model.WorkflowStepStatus
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class CommandCenterRepository(
  private val dao: CommandCenterDao,
) {
  val workflows: Flow<List<WorkflowExecutionRecord>> =
    combine(dao.observeWorkflows(), dao.observeAllWorkflowSteps()) { executions, steps ->
      val stepsByWorkflow = steps.groupBy { it.workflowId }
      executions.map { exec ->
        val workflowSteps = (stepsByWorkflow[exec.id] ?: emptyList())
          .sortedBy { it.stepOrder }
          .map { it.toDomain() }
        exec.toDomain(workflowSteps)
      }
    }

  val backgroundActivities: Flow<List<BackgroundActivityItem>> =
    dao.observeBackgroundActivities().map { list -> list.map { it.toDomain() } }

  val dismissedShortcutKeys: Flow<Set<String>> =
    dao.observeDismissedShortcuts().map { list -> list.map { it.dedupKey }.toSet() }

  fun observeCommandHistory(localUserId: String): Flow<List<CommandHistoryRecord>> =
    dao.observeCommandHistory(localUserId).map { list -> list.map { it.toDomain() } }

  fun observeSavedSearches(localUserId: String): Flow<List<SavedSearchShortcut>> =
    dao.observeSavedSearches(localUserId).map { list -> list.map { it.toDomain() } }

  suspend fun getWorkflowById(workflowId: String): WorkflowExecutionRecord? {
    val entity = dao.getWorkflowById(workflowId) ?: return null
    val steps = dao.getStepsForWorkflowOnce(workflowId).map { it.toDomain() }
    return entity.toDomain(steps)
  }

  suspend fun saveWorkflow(record: WorkflowExecutionRecord) {
    val completedCount = record.steps.count { it.status == WorkflowStepStatus.COMPLETED }
    val totalCount = record.steps.size
    val progress = if (totalCount > 0) completedCount.toFloat() / totalCount.toFloat() else null
    dao.saveWorkflowWithSteps(
      workflow = record.toEntity(),
      steps = record.steps.map { it.toEntity() },
    )
    dao.upsertBackgroundActivity(
      BackgroundActivityEntity(
        id = "bg_wf_${record.id}",
        category = BackgroundActivityCategory.WORKFLOW.name,
        title = record.title,
        subtitle = "${record.status.label} • ${record.summary}",
        status = record.status.name,
        progressFraction = progress,
        relatedWorkflowId = record.id,
        relatedRoute = record.affectedRoute,
        canRetry = record.status == WorkflowRunStatus.FAILED || record.status == WorkflowRunStatus.NEEDS_ATTENTION,
        canCancel = !record.status.isTerminal,
        createdAtMillis = record.createdAtMillis,
        updatedAtMillis = record.updatedAtMillis,
      ),
    )
  }

  /**
   * Restores interrupted active workflows after app crash or process restart
   * so user tasks remain visible and safely resumable.
   */
  suspend fun recoverInterruptedWorkflowsOnStartup(nowMillis: Long = System.currentTimeMillis()): Int {
    val all = dao.getWorkflowsOnce()
    var recovered = 0
    for (wf in all) {
      if (wf.status == WorkflowRunStatus.RUNNING.name) {
        val steps = dao.getStepsForWorkflowOnce(wf.id).map { step ->
          if (step.status == WorkflowStepStatus.RUNNING.name) {
            step.copy(status = WorkflowStepStatus.PENDING.name, updatedAtMillis = nowMillis)
          } else step
        }
        val updated = wf.copy(
          status = WorkflowRunStatus.PAUSED.name,
          errorMessage = "Paused safely after interruption — tap Resume to continue.",
          updatedAtMillis = nowMillis,
        )
        dao.saveWorkflowWithSteps(updated, steps)
        dao.upsertBackgroundActivity(
          BackgroundActivityEntity(
            id = "bg_wf_${wf.id}",
            category = BackgroundActivityCategory.WORKFLOW.name,
            title = wf.title,
            subtitle = "Paused after restart • Tap Resume in Workflow Monitor",
            status = WorkflowRunStatus.PAUSED.name,
            progressFraction = if (steps.isEmpty()) null else {
              steps.count { it.status == WorkflowStepStatus.COMPLETED.name }.toFloat() / steps.size
            },
            relatedWorkflowId = wf.id,
            relatedRoute = wf.affectedRoute,
            canRetry = true,
            canCancel = true,
            createdAtMillis = wf.createdAtMillis,
            updatedAtMillis = nowMillis,
          ),
        )
        recovered++
      }
    }
    return recovered
  }

  suspend fun recordCommandHistory(
    interpretation: CommandInterpretation,
    workflowId: String?,
    statusLabel: String,
    localUserId: String,
    privacy: SearchPrivacyPreferences,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    if (!privacy.commandHistoryEnabled || privacy.searchHistoryPaused) return
    val text = interpretation.rawQuery.trim()
    if (text.isBlank()) return
    dao.upsertCommandHistory(
      CommandHistoryEntity(
        id = "cmdh_${UUID.randomUUID().toString().take(8)}",
        commandText = text,
        intentName = interpretation.intent.name,
        domainName = interpretation.domain.name,
        riskLevel = interpretation.riskLevel.name,
        statusLabel = statusLabel,
        workflowId = workflowId,
        localUserId = localUserId,
        executedAtMillis = nowMillis,
      ),
    )
  }

  suspend fun deleteCommandHistoryById(id: String) {
    dao.deleteCommandHistoryById(id)
  }

  suspend fun clearCommandHistoryForUser(localUserId: String) {
    dao.clearCommandHistoryForUser(localUserId)
  }

  suspend fun saveSearchShortcut(
    label: String,
    queryText: String,
    domainFilterName: String?,
    isCommand: Boolean,
    localUserId: String,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    val cleanQuery = queryText.trim()
    if (cleanQuery.isBlank()) return
    dao.upsertSavedSearch(
      SavedSearchEntity(
        id = "saved_search_${UUID.randomUUID().toString().take(8)}",
        label = label.trim().ifBlank { cleanQuery },
        queryText = cleanQuery,
        domainFilterName = domainFilterName,
        isCommand = isCommand,
        localUserId = localUserId,
        createdAtMillis = nowMillis,
        lastUsedAtMillis = nowMillis,
      ),
    )
  }

  suspend fun deleteSavedSearch(id: String) {
    dao.deleteSavedSearch(id)
  }

  suspend fun dismissShortcut(dedupKey: String, nowMillis: Long = System.currentTimeMillis()) {
    dao.dismissShortcut(DismissedShortcutEntity(dedupKey = dedupKey, dismissedAtMillis = nowMillis))
  }

  suspend fun clearDismissedShortcuts() {
    dao.clearDismissedShortcuts()
  }

  suspend fun recordExternalBackgroundActivity(item: BackgroundActivityItem) {
    dao.upsertBackgroundActivity(
      BackgroundActivityEntity(
        id = item.id,
        category = item.category.name,
        title = item.title,
        subtitle = item.subtitle,
        status = item.status.name,
        progressFraction = item.progressFraction,
        relatedWorkflowId = item.relatedWorkflowId,
        relatedRoute = item.relatedRoute,
        canRetry = item.canRetry,
        canCancel = item.canCancel,
        createdAtMillis = item.createdAtMillis,
        updatedAtMillis = item.updatedAtMillis,
      ),
    )
  }

  private fun WorkflowExecutionEntity.toDomain(steps: List<WorkflowStepRecord>): WorkflowExecutionRecord =
    WorkflowExecutionRecord(
      id = id,
      workflowType = runCatching { CrossFeatureWorkflowType.valueOf(workflowType) }
        .getOrDefault(CrossFeatureWorkflowType.NATURAL_LANGUAGE_COMMAND),
      title = title,
      summary = summary,
      sourceCommandText = sourceCommandText,
      status = runCatching { WorkflowRunStatus.valueOf(status) }.getOrDefault(WorkflowRunStatus.DRAFT),
      riskLevel = runCatching { CommandRiskLevel.valueOf(riskLevel) }.getOrDefault(CommandRiskLevel.LOW),
      workspaceId = workspaceId,
      actorUserId = actorUserId,
      steps = steps,
      completedStepCount = steps.count { it.status == WorkflowStepStatus.COMPLETED },
      totalStepCount = steps.size,
      affectedRoute = affectedRoute,
      affectedEntitySummary = affectedEntitySummary,
      rollbackToken = rollbackToken,
      canRollback = canRollback,
      isRolledBack = isRolledBack,
      errorMessage = errorMessage,
      requiresConfirmation = requiresConfirmation,
      requestPayloadJson = requestPayloadJson,
      createdAtMillis = createdAtMillis,
      updatedAtMillis = updatedAtMillis,
      completedAtMillis = completedAtMillis,
    )

  private fun WorkflowExecutionRecord.toEntity(): WorkflowExecutionEntity =
    WorkflowExecutionEntity(
      id = id,
      workflowType = workflowType.name,
      title = title,
      summary = summary,
      sourceCommandText = sourceCommandText,
      status = status.name,
      riskLevel = riskLevel.name,
      workspaceId = workspaceId,
      actorUserId = actorUserId,
      affectedRoute = affectedRoute,
      affectedEntitySummary = affectedEntitySummary,
      rollbackToken = rollbackToken,
      canRollback = canRollback,
      isRolledBack = isRolledBack,
      errorMessage = errorMessage,
      requiresConfirmation = requiresConfirmation,
      requestPayloadJson = requestPayloadJson,
      createdAtMillis = createdAtMillis,
      updatedAtMillis = updatedAtMillis,
      completedAtMillis = completedAtMillis,
    )

  private fun WorkflowStepEntity.toDomain(): WorkflowStepRecord =
    WorkflowStepRecord(
      stepId = stepId,
      workflowId = workflowId,
      stepOrder = stepOrder,
      title = title,
      description = description,
      dependsOnStepIds = dependsOnStepIdsJoined.split(",").filter { it.isNotBlank() },
      canRunInParallel = canRunInParallel,
      status = runCatching { WorkflowStepStatus.valueOf(status) }.getOrDefault(WorkflowStepStatus.PENDING),
      affectedEntityIds = affectedEntityIdsJoined.split(",").filter { it.isNotBlank() },
      rollbackPayload = rollbackPayload,
      errorMessage = errorMessage,
      updatedAtMillis = updatedAtMillis,
    )

  private fun WorkflowStepRecord.toEntity(): WorkflowStepEntity =
    WorkflowStepEntity(
      stepId = stepId,
      workflowId = workflowId,
      stepOrder = stepOrder,
      title = title,
      description = description,
      dependsOnStepIdsJoined = dependsOnStepIds.joinToString(","),
      canRunInParallel = canRunInParallel,
      status = status.name,
      affectedEntityIdsJoined = affectedEntityIds.joinToString(","),
      rollbackPayload = rollbackPayload,
      errorMessage = errorMessage,
      updatedAtMillis = updatedAtMillis,
    )

  private fun CommandHistoryEntity.toDomain(): CommandHistoryRecord =
    CommandHistoryRecord(
      id = id,
      commandText = commandText,
      intentName = intentName,
      domainName = domainName,
      riskLevel = runCatching { CommandRiskLevel.valueOf(riskLevel) }.getOrDefault(CommandRiskLevel.LOW),
      statusLabel = statusLabel,
      workflowId = workflowId,
      executedAtMillis = executedAtMillis,
      localUserId = localUserId,
    )

  private fun SavedSearchEntity.toDomain(): SavedSearchShortcut =
    SavedSearchShortcut(
      id = id,
      label = label,
      queryText = queryText,
      domainFilterName = domainFilterName,
      isCommand = isCommand,
      localUserId = localUserId,
      createdAtMillis = createdAtMillis,
      lastUsedAtMillis = lastUsedAtMillis,
    )

  private fun BackgroundActivityEntity.toDomain(): BackgroundActivityItem =
    BackgroundActivityItem(
      id = id,
      category = runCatching { BackgroundActivityCategory.valueOf(category) }.getOrDefault(BackgroundActivityCategory.WORKFLOW),
      title = title,
      subtitle = subtitle,
      status = runCatching { WorkflowRunStatus.valueOf(status) }.getOrDefault(WorkflowRunStatus.READY),
      progressFraction = progressFraction,
      relatedWorkflowId = relatedWorkflowId,
      relatedRoute = relatedRoute,
      canRetry = canRetry,
      canCancel = canCancel,
      createdAtMillis = createdAtMillis,
      updatedAtMillis = updatedAtMillis,
    )
}
