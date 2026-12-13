package com.example.core.intelligence

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.ZestoryApplication

class WorkflowBackgroundWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val workflowId = inputData.getString(KEY_WORKFLOW_ID).orEmpty()
    if (workflowId.isBlank()) return Result.failure()
    val app = applicationContext as? ZestoryApplication ?: return Result.failure()
    val outcome = app.container.workflowOrchestrationEngine.executeOrResumeWorkflow(workflowId)
    return when {
      outcome == null -> Result.failure()
      outcome.status == com.example.core.model.WorkflowRunStatus.FAILED -> Result.failure()
      else -> Result.success()
    }
  }

  companion object {
    const val KEY_WORKFLOW_ID = "workflow_id"
  }
}
