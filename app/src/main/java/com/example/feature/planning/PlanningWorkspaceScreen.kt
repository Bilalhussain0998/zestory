package com.example.feature.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.model.LocalDateHelper
import com.example.core.model.ScheduleSuggestion

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanningWorkspaceScreen(
  viewModel: PlanningViewModel,
  onNavigateBack: () -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onOpenHouseholdHub: () -> Unit = {},
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var showAuditHistory by remember { mutableStateOf(false) }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Meal Plan & Kitchen Calendar", style = MaterialTheme.typography.titleLarge)
            Text(
              text = state.activeWorkspaceName + if (state.isSharedWorkspace) " • ${state.defaultServingsPreset} srv preset" else "",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("planning_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(onClick = onOpenHouseholdHub, modifier = Modifier.testTag("planning_household_hub_button")) {
            Icon(Icons.Outlined.Groups, contentDescription = "Household Collaboration", tint = ZestoryForestGreen)
          }
          IconButton(onClick = { showAuditHistory = true }, modifier = Modifier.testTag("planning_audit_button")) {
            Icon(Icons.Outlined.History, contentDescription = "Workflow Activity History")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 780.dp)) {
        if (state.availableHouseholds.isNotEmpty()) {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            item {
              FilterChip(
                selected = !state.isSharedWorkspace,
                onClick = { viewModel.switchWorkspace(null) },
                label = { Text("Personal") },
              )
            }
            items(state.availableHouseholds, key = { "plan_ws_${it.id}" }) { hh ->
              FilterChip(
                selected = state.activeWorkspaceId == hh.id,
                onClick = { viewModel.switchWorkspace(hh.id) },
                label = { Text("${hh.avatarEmoji} ${hh.name}") },
              )
            }
          }
        }
        LazyRow(
          contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(PlanningWorkspaceTab.entries, key = { it.name }) { tab ->
            FilterChip(
              selected = state.activeTab == tab,
              onClick = { viewModel.selectTab(tab) },
              label = { Text(tab.label) },
              modifier = Modifier.testTag("planning_tab_${tab.name}"),
            )
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          when (state.activeTab) {
            PlanningWorkspaceTab.MEAL_PLAN -> MealPlannerTab(state, viewModel, onOpenRecipeDetail)
            PlanningWorkspaceTab.CALENDAR_TASKS -> KitchenCalendarTab(state, viewModel)
            PlanningWorkspaceTab.MEAL_PREP -> MealPrepWorkspaceTab(state, viewModel)
          }
        }
      }
    }
  }

  // Workflow Confirmation Preview Dialog
  state.activeWorkflowPreview?.let { preview ->
    AlertDialog(
      onDismissRequest = { viewModel.dismissWorkflowPreview() },
      title = { Text(preview.title) },
      text = {
        LazyColumn(modifier = Modifier.fillMaxWidth().height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          item { Text(preview.summary, style = MaterialTheme.typography.bodySmall) }
          items(preview.affectedItems, key = { "${it.area}_${it.description}" }) { ch ->
            Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                Text("${ch.area}: ${ch.description}", style = MaterialTheme.typography.titleSmall)
                Text(
                  text = "${ch.quantityImpact}${if (ch.isEstimate) " (Estimate)" else ""}",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmMealPlanToShoppingWorkflow() },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("workflow_confirm_button"),
        ) { Text("Confirm & Apply") }
      },
      dismissButton = { TextButton(onClick = { viewModel.dismissWorkflowPreview() }) { Text("Cancel") } },
    )
  }

  // Smart Scheduling Suggestions Dialog
  if (state.showSuggestionsDialog) {
    SmartSuggestionsDialog(
      suggestions = state.smartSuggestions,
      onApply = { sug, queueMissing -> viewModel.applyScheduleSuggestion(sug, queueMissing) },
      onDismiss = { viewModel.dismissSuggestionsDialog() },
    )
  }

  // Workflow Activity & Undo History Dialog
  if (showAuditHistory) {
    AlertDialog(
      onDismissRequest = { showAuditHistory = false },
      title = { Text("Workflow Activity History") },
      text = {
        LazyColumn(modifier = Modifier.fillMaxWidth().height(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (state.workflowAuditLogs.isEmpty()) {
            item { Text("No workflow executions logged yet.", style = MaterialTheme.typography.bodySmall) }
          } else {
            items(state.workflowAuditLogs, key = { it.id }) { log ->
              Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(log.workflowType.label, style = MaterialTheme.typography.labelLarge)
                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                    if (log.isUndone) {
                      Text("Undone", style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                    }
                  }
                  if (log.canUndo && !log.isUndone) {
                    TextButton(onClick = { viewModel.undoWorkflow(log) }) { Text("Undo") }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showAuditHistory = false }) { Text("Close") } },
    )
  }
}

@Composable
private fun SmartSuggestionsDialog(
  suggestions: List<ScheduleSuggestion>,
  onApply: (ScheduleSuggestion, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Smart Meal Schedule Suggestions") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (suggestions.isEmpty()) {
          item { Text("No safe suggestions matched your allergies, strict dietary rules, or inventory.", style = MaterialTheme.typography.bodySmall) }
        } else {
          items(suggestions, key = { it.id }) { sug ->
            Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
              Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(sug.recipe.title, style = MaterialTheme.typography.titleSmall)
                Text(
                  text = "${LocalDateHelper.formatDisplayDate(sug.suggestedDateKey)} (${sug.suggestedSlot.label}) • ${sug.estimatedTimeMinutes} min • ${sug.servings} srv",
                  style = MaterialTheme.typography.labelMedium,
                  color = ZestoryForestGreen,
                )
                sug.reasons.forEach { r ->
                  Text("• $r", style = MaterialTheme.typography.bodySmall)
                }
                Text(sug.assumptionsNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Button(
                    onClick = { onApply(sug, false) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                    modifier = Modifier.weight(1f),
                  ) { Text("Schedule") }
                  if (sug.missingIngredientCount > 0) {
                    OutlinedButton(
                      onClick = { onApply(sug, true) },
                      modifier = Modifier.weight(1f),
                    ) { Text("+ Shop (${sug.missingIngredientCount})") }
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}
