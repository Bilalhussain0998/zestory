package com.example.feature.safety

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.FreshnessObservationTag
import com.example.core.model.InventoryCategory
import com.example.core.model.WasteReason
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FoodSafetyWorkspaceScreen(
  viewModel: FoodSafetyViewModel,
  onNavigateBack: () -> Unit,
  onOpenItemDetail: (String) -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onFindRecipesForIngredient: (String) -> Unit,
  onOpenMealPlanner: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var inspectTarget by remember { mutableStateOf<BatchAssessmentItem?>(null) }
  var wasteTarget by remember { mutableStateOf<BatchAssessmentItem?>(null) }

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
            Text("Food Safety & Waste Prevention", style = MaterialTheme.typography.titleLarge)
            Text(
              text = "${state.activeWorkspaceName} • Conservative Kitchen Guidance",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("safety_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            items(state.availableHouseholds, key = { "fs_ws_${it.id}" }) { hh ->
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
          items(FoodSafetyWorkspaceTab.entries, key = { it.name }) { tab ->
            FilterChip(
              selected = state.activeTab == tab,
              onClick = { viewModel.selectTab(tab) },
              label = { Text(tab.label) },
              modifier = Modifier.testTag("safety_tab_${tab.name}"),
            )
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          when (state.activeTab) {
            FoodSafetyWorkspaceTab.OVERVIEW -> FoodSafetyOverviewTab(
              state = state,
              viewModel = viewModel,
              onInspect = { inspectTarget = it },
              onLogDisposal = { wasteTarget = it },
              onOpenItemDetail = onOpenItemDetail,
            )
            FoodSafetyWorkspaceTab.WASTE_SAVINGS -> WasteReductionAndAnalyticsTab(
              state = state,
              viewModel = viewModel,
              onOpenItemDetail = onOpenItemDetail,
              onOpenRecipeDetail = onOpenRecipeDetail,
              onFindRecipesForIngredient = onFindRecipesForIngredient,
              onOpenMealPlanner = onOpenMealPlanner,
            )
            FoodSafetyWorkspaceTab.LEFTOVERS -> LeftoversSafetyTab(
              state = state,
              viewModel = viewModel,
            )
            FoodSafetyWorkspaceTab.STORAGE_RECALL -> StorageGuidesAndRecallTab(
              state = state,
              viewModel = viewModel,
              onOpenItemDetail = onOpenItemDetail,
            )
          }
        }
      }
    }
  }

  inspectTarget?.let { target ->
    var selectedTags by remember(target.batch.id) {
      mutableStateOf(
        target.batch.userObservationTags.mapNotNull { raw ->
          runCatching { FreshnessObservationTag.valueOf(raw) }.getOrNull()
        }.toSet(),
      )
    }
    var note by remember(target.batch.id) { mutableStateOf(target.batch.packageConditionNote) }
    AlertDialog(
      onDismissRequest = { inspectTarget = null },
      title = { Text("Inspect ${target.item.displayName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Check smell, color, texture & seal. Never taste doubtful high-risk food.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FreshnessObservationTag.entries.forEach { tag ->
              FilterChip(
                selected = tag in selectedTags,
                onClick = { selectedTags = if (tag in selectedTags) selectedTags - tag else selectedTags + tag },
                label = { Text(tag.label) },
              )
            }
          }
          OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Package condition note") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.markBatchInspected(target.item, target.batch, selectedTags.toList(), note)
            inspectTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save Inspection") }
      },
      dismissButton = { TextButton(onClick = { inspectTarget = null }) { Text("Cancel") } },
    )
  }

  wasteTarget?.let { target ->
    var selectedReason by remember(target.batch.id) { mutableStateOf(WasteReason.EXPIRED_AND_DISCARDED) }
    var qtyText by remember(target.batch.id) { mutableStateOf(target.batch.quantity?.toString().orEmpty()) }
    var lossText by remember(target.batch.id) { mutableStateOf("") }
    var notes by remember(target.batch.id) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { wasteTarget = null },
      title = { Text("Confirm Disposal: ${target.item.displayName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WasteReason.entries.forEach { reason ->
              FilterChip(selected = selectedReason == reason, onClick = { selectedReason = reason }, label = { Text(reason.label) })
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = qtyText,
              onValueChange = { qtyText = it },
              label = { Text("Qty (${target.batch.unit.ifBlank { "qty" }})") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = lossText,
              onValueChange = { lossText = it },
              label = { Text("Est. loss (${state.userPreferences.currencySymbol})") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.logWasteDisposal(target.item, target.batch, selectedReason, qtyText, lossText, notes)
            wasteTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
        ) { Text("Confirm Disposal") }
      },
      dismissButton = { TextButton(onClick = { wasteTarget = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun FoodSafetyOverviewTab(
  state: FoodSafetyUiState,
  viewModel: FoodSafetyViewModel,
  onInspect: (BatchAssessmentItem) -> Unit,
  onLogDisposal: (BatchAssessmentItem) -> Unit,
  onOpenItemDetail: (String) -> Unit,
) {
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = ZestoryForestGreen)
          Spacer(Modifier.width(10.dp))
          Text(
            text = "Zestory never verifies food as safe to eat from photos or estimates alone. Always inspect odor, texture, mold, and packaging physically.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
          )
        }
      }
    }

    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricPillCard("Past Date / Inspect", "${state.pastDateCount + state.inspectionNeededCount}", isAlert = (state.pastDateCount + state.inspectionNeededCount) > 0, modifier = Modifier.weight(1f))
        MetricPillCard("Use Soon", "${state.useSoonCount}", isAlert = state.useSoonCount > 0, modifier = Modifier.weight(1f))
        MetricPillCard("Uncertain", "${state.uncertainDateCount}", isAlert = false, modifier = Modifier.weight(1f))
        MetricPillCard("Leftovers", "${state.activeLeftovers.size}", isAlert = false, modifier = Modifier.weight(1f))
      }
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          FilterChip(
            selected = state.selectedCategoryFilter == null,
            onClick = { viewModel.toggleCategoryFilter(null) },
            label = { Text("All Categories") },
          )
        }
        items(InventoryCategory.entries, key = { it.name }) { cat ->
          FilterChip(
            selected = state.selectedCategoryFilter == cat,
            onClick = { viewModel.toggleCategoryFilter(cat) },
            label = { Text(cat.label) },
          )
        }
      }
    }

    if (state.activeAlerts.isNotEmpty()) {
      item {
        Text("Active Safety & Expiry Reminders (${state.activeAlerts.size})", style = MaterialTheme.typography.titleMedium)
      }
      items(state.activeAlerts.take(6), key = { it.id }) { alert ->
        Card(
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarning.copy(alpha = 0.4f)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${alert.priority.label}: ${alert.title}", style = MaterialTheme.typography.titleSmall, color = ZestoryWarning)
            Text(alert.message, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              TextButton(onClick = { viewModel.markAlertReviewed(alert.id) }) { Text("Mark Reviewed") }
              TextButton(onClick = { viewModel.snoozeAlert(alert.id) }) { Text("Snooze 24h") }
              TextButton(onClick = { viewModel.dismissAlert(alert.id) }) { Text("Dismiss") }
            }
          }
        }
      }
    }

    item {
      Text("Batch Freshness & Provenance Monitor (${state.allAssessments.size})", style = MaterialTheme.typography.titleMedium)
    }
    if (state.allAssessments.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "No active packages tracked under the current filter.",
            style = MaterialTheme.typography.bodyMedium,
            color = ZestoryForestGreen,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(state.allAssessments, key = { it.batch.id }) { entry ->
        val st = entry.assessment
        val warn = st.assessedStatus != AssessedFreshnessStatus.FRESH
        val recordedDateMs = entry.batch.useByDateMillis ?: entry.batch.bestBeforeDateMillis ?: entry.batch.expiryDateMillis
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, if (warn) ZestoryWarning.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Column(modifier = Modifier.weight(1f)) {
                Text("${entry.item.displayName} • ${entry.batch.batchLabel.ifBlank { "Package" }}", style = MaterialTheme.typography.titleSmall)
                Text(
                  text = "${entry.storageLocation?.name ?: entry.batch.storageLocationId} • ${st.dateConfidence.label}",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryForestGreen,
                )
              }
              Surface(shape = RoundedCornerShape(8.dp), color = if (warn) ZestoryWarningContainer else ZestoryForestGreenSoft) {
                Text(
                  text = st.assessedStatus.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (warn) ZestoryWarning else ZestoryForestGreen,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
            Text(st.recommendedAction, style = MaterialTheme.typography.bodySmall)
            recordedDateMs?.let { ms ->
              Text("Recorded date: ${DateFormat.getDateInstance().format(Date(ms))}", style = MaterialTheme.typography.labelSmall)
            }
            Text(st.safetyGuardrailNotice, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(onClick = { onInspect(entry) }) {
                Icon(Icons.AutoMirrored.Outlined.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Inspect")
              }
              OutlinedButton(onClick = { onOpenItemDetail(entry.item.id) }) { Text("Details") }
              if (state.canEditSharedInventory) {
                TextButton(onClick = { onLogDisposal(entry) }) {
                  Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryWarning)
                  Spacer(Modifier.width(4.dp))
                  Text("Log Disposal", color = ZestoryWarning)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MetricPillCard(label: String, value: String, isAlert: Boolean, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (isAlert) ZestoryWarningContainer else ZestoryForestGreenSoft,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(value, style = MaterialTheme.typography.titleMedium, color = if (isAlert) ZestoryWarning else ZestoryForestGreen)
      Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
