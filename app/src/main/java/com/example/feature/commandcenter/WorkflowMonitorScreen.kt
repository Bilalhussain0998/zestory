package com.example.feature.commandcenter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.WorkflowExecutionRecord
import com.example.core.model.WorkflowRunStatus
import com.example.core.model.WorkflowStepStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkflowMonitorScreen(
  viewModel: CommandCenterViewModel,
  onNavigateBack: () -> Unit,
  onNavigateRoute: (String) -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = androidx.compose.runtime.remember { SnackbarHostState() }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let {
      snackbarHostState.showSnackbar(it)
      viewModel.consumeStatusMessage()
    }
  }

  Scaffold(
    containerColor = ZestoryWarmIvory,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Workflow Monitor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = "${state.activeWorkflowCount} active • Persistent across restarts",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("workflow_monitor_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      if (state.workflows.isEmpty()) {
        Column(
          modifier = Modifier.padding(24.dp).widthIn(max = 520.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text("No workflows recorded yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            text = "Run multi-step commands from Global Command Center (like adding missing recipe ingredients or planning weekly meals) and monitor or undo them here.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryMutedText,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(state.workflows, key = { it.id }) { wf ->
            WorkflowExecutionCard(
              workflow = wf,
              onApprove = { viewModel.approveWorkflow(wf.id, context) },
              onPause = { viewModel.pauseWorkflow(wf.id) },
              onResume = { viewModel.resumeWorkflow(wf.id) },
              onRetry = { viewModel.retryWorkflow(wf.id) },
              onCancel = { viewModel.cancelWorkflow(wf.id) },
              onRollback = { viewModel.rollbackWorkflow(wf.id) },
              onOpenAffected = { wf.affectedRoute?.let(onNavigateRoute) },
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkflowExecutionCard(
  workflow: WorkflowExecutionRecord,
  onApprove: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onRetry: () -> Unit,
  onCancel: () -> Unit,
  onRollback: () -> Unit,
  onOpenAffected: () -> Unit,
) {
  val statusContainer = when (workflow.status) {
    WorkflowRunStatus.COMPLETED -> ZestoryLeafGreenContainer
    WorkflowRunStatus.FAILED, WorkflowRunStatus.NEEDS_ATTENTION -> ZestoryWarningContainer
    else -> ZestoryForestGreenSoft
  }
  val statusTint = when (workflow.status) {
    WorkflowRunStatus.FAILED, WorkflowRunStatus.NEEDS_ATTENTION -> ZestoryWarning
    else -> ZestoryForestGreenDeep
  }

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ZestoryWarmOutline),
    modifier = Modifier.fillMaxWidth().testTag("workflow_card_${workflow.id}"),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(workflow.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(workflow.workflowType.label, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
        }
        Surface(shape = RoundedCornerShape(50), color = statusContainer) {
          Text(
            text = workflow.status.label,
            style = MaterialTheme.typography.labelSmall,
            color = statusTint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Text(workflow.affectedEntitySummary.ifBlank { workflow.summary }, style = MaterialTheme.typography.bodySmall, color = ZestoryCharcoal)

      if (workflow.totalStepCount > 0) {
        val progress = workflow.completedStepCount.toFloat() / workflow.totalStepCount.toFloat()
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth(),
          color = ZestoryForestGreen,
        )
      }

      workflow.steps.forEach { step ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          val icon = when (step.status) {
            WorkflowStepStatus.COMPLETED -> Icons.Outlined.CheckCircle
            WorkflowStepStatus.FAILED -> Icons.Outlined.ErrorOutline
            WorkflowStepStatus.ROLLED_BACK -> Icons.AutoMirrored.Outlined.Undo
            else -> Icons.Outlined.HourglassBottom
          }
          val tint = when (step.status) {
            WorkflowStepStatus.COMPLETED -> ZestoryForestGreen
            WorkflowStepStatus.FAILED -> ZestoryWarning
            else -> ZestoryMutedText
          }
          Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("${step.stepOrder + 1}. ${step.title} (${step.status.label})", style = MaterialTheme.typography.labelMedium)
            Text(step.errorMessage ?: step.description, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
          }
        }
      }

      workflow.errorMessage?.let { err ->
        Surface(shape = RoundedCornerShape(8.dp), color = ZestoryWarningContainer) {
          Text(err, style = MaterialTheme.typography.bodySmall, color = ZestoryWarning, modifier = Modifier.padding(8.dp))
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (workflow.status == WorkflowRunStatus.AWAITING_CONFIRMATION) {
          Button(
            onClick = onApprove,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          ) { Text("Approve & Run") }
        }
        if (workflow.status == WorkflowRunStatus.RUNNING) {
          OutlinedButton(onClick = onPause) {
            Icon(Icons.Outlined.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Pause")
          }
        }
        if (workflow.status == WorkflowRunStatus.PAUSED || workflow.status == WorkflowRunStatus.READY) {
          Button(
            onClick = onResume,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          ) { Text("Resume") }
        }
        if (workflow.status == WorkflowRunStatus.FAILED || workflow.status == WorkflowRunStatus.NEEDS_ATTENTION) {
          OutlinedButton(onClick = onRetry) {
            Icon(Icons.Outlined.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Retry")
          }
        }
        if (!workflow.status.isTerminal) {
          OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
        if (workflow.canRollback && !workflow.isRolledBack) {
          OutlinedButton(onClick = onRollback) {
            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Undo / Rollback")
          }
        }
        if (workflow.affectedRoute != null && workflow.status == WorkflowRunStatus.COMPLETED) {
          OutlinedButton(onClick = onOpenAffected) { Text("Inspect Result") }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundActivityScreen(
  viewModel: CommandCenterViewModel,
  onNavigateBack: () -> Unit,
  onOpenWorkflowMonitor: () -> Unit,
  onNavigateRoute: (String) -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  Scaffold(
    containerColor = ZestoryWarmIvory,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Background Activity Center", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = "Workflows, Sync, Backups & Exports",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("bg_activity_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      if (state.backgroundActivities.isEmpty()) {
        Column(modifier = Modifier.padding(24.dp).widthIn(max = 520.dp)) {
          Text("No background jobs recorded yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            text = "Persisted workflows, local backups, data exports, and sync queues appear here and continue safely if you leave this screen.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryMutedText,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(state.backgroundActivities, key = { it.id }) { act ->
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, ZestoryWarmOutline),
              modifier = Modifier.fillMaxWidth().clickable {
                if (act.relatedWorkflowId != null) {
                  onOpenWorkflowMonitor()
                } else {
                  act.relatedRoute?.let(onNavigateRoute)
                }
              },
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(act.category.label, style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
                  Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
                    Text(
                      text = act.status.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreenDeep,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
                Text(act.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(act.subtitle, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
                act.progressFraction?.let { p ->
                  LinearProgressIndicator(progress = { p.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = ZestoryForestGreen)
                }
              }
            }
          }
        }
      }
    }
  }
}
