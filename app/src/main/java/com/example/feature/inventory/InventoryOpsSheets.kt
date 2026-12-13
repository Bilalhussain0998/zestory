package com.example.feature.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.InventoryInputSource
import com.example.core.model.StorageLocationType

@Composable
fun UseFirstTab(
  state: InventoryWorkspaceUiState,
  onOpenItemDetail: (String) -> Unit,
  onFindRecipesForIngredient: (String) -> Unit,
  onScheduleUseFirstMeal: () -> Unit = {},
  onOpenFoodSafety: (String) -> Unit = {},
) {
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Use First — Food Waste Prevention", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Prioritized by expiry, opened status, leftovers, and possible spoilage.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row {
          TextButton(onClick = { onOpenFoodSafety("OVERVIEW") }, modifier = Modifier.testTag("use_first_food_safety_button")) {
            Text("Safety Hub")
          }
          if (state.useFirstQueue.isNotEmpty()) {
            TextButton(onClick = onScheduleUseFirstMeal, modifier = Modifier.testTag("use_first_plan_button")) {
              Text("Plan Meal")
            }
          }
        }
      }
    }
    if (state.useFirstQueue.isEmpty()) {
      item { EmptyOpsCard("No urgent items right now. Great job keeping food fresh!") }
    } else {
      items(state.useFirstQueue, key = { "${it.item.id}_${it.urgentBatch.id}" }) { cand ->
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(cand.item.displayName, style = MaterialTheme.typography.titleMedium)
              Surface(shape = RoundedCornerShape(8.dp), color = ZestoryWarningContainer) {
                Text(cand.freshnessStatus.label, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
              }
            }
            Text(cand.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(onClick = { onOpenItemDetail(cand.item.id) }) { Text("Inspect Batch") }
              Button(
                onClick = { onFindRecipesForIngredient(cand.item.displayName) },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              ) { Text("Find Recipes (${cand.matchingRecipeIds.size})") }
            }
          }
        }
      }
    }
  }
}

@Composable
fun RestockingTab(
  state: InventoryWorkspaceUiState,
  viewModel: InventoryViewModel,
) {
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Suggested Restocking", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Only triggered from recorded depletion, low-stock thresholds, or 2+ consumption events.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (state.restockingSuggestions.isNotEmpty()) {
          Button(
            onClick = { viewModel.addAllRestockingToShoppingList() },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier.testTag("restock_add_all_button"),
          ) { Text("Shop All") }
        }
      }
    }
    if (state.restockingSuggestions.isEmpty()) {
      item { EmptyOpsCard("No restocking suggestions yet — set minimum stock thresholds or log usage.") }
    } else {
      items(state.restockingSuggestions, key = { it.itemId }) { rec ->
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(rec.displayName, style = MaterialTheme.typography.titleSmall)
              Text(
                text = "Current: ${rec.currentSummary} • ${rec.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (rec.isEstimate) {
                Text("Estimate", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
              }
            }
            IconButton(onClick = { viewModel.addRestockingItemToShoppingList(rec) }) {
              Icon(Icons.Outlined.AddShoppingCart, contentDescription = "Add to shopping list", tint = ZestoryForestGreen)
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageManagerTab(
  state: InventoryWorkspaceUiState,
  viewModel: InventoryViewModel,
) {
  var name by remember { mutableStateOf("") }
  var type by remember { mutableStateOf(StorageLocationType.SHELF) }
  var parentId by remember { mutableStateOf<String?>("loc_pantry") }
  var capacityNote by remember { mutableStateOf("") }
  var capacityMax by remember { mutableStateOf("") }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Create Custom / Nested Storage", style = MaterialTheme.typography.titleMedium)
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name (e.g. Top Shelf, Spice Rack)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("storage_create_name_input"),
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(StorageLocationType.entries, key = { it.name }) { t ->
              FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
            }
          }
          Text("Parent Container (optional)", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = parentId == null, onClick = { parentId = null }, label = { Text("Top-level") })
            state.storageLocations.filter { it.parentLocationId == null }.forEach { root ->
              FilterChip(selected = parentId == root.id, onClick = { parentId = root.id }, label = { Text(root.name) })
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = capacityMax,
              onValueChange = { capacityMax = it.filter(Char::isDigit) },
              label = { Text("User Max Items") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = capacityNote,
              onValueChange = { capacityNote = it },
              label = { Text("Capacity Note") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          Button(
            onClick = {
              viewModel.saveStorageLocation(name, type, parentId, capacityNote, capacityMax.toIntOrNull())
              name = ""; capacityNote = ""; capacityMax = ""
            },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier.fillMaxWidth().testTag("storage_create_button"),
          ) { Text("Save Storage Location") }
        }
      }
    }

    items(state.storageOverview, key = { it.location.id }) { entry ->
      val loc = entry.location
      Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (entry.parentName != null) "${entry.parentName} › ${loc.name}" else loc.name,
              style = MaterialTheme.typography.titleSmall,
            )
            val capText = loc.userCapacityMaxItems?.let { " • Cap: ${entry.activeBatchCount}/$it" }.orEmpty()
            Text(
              text = "${loc.type.label} • ${entry.activeBatchCount} batch(es)$capText",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (!loc.isDefault) {
            IconButton(onClick = { viewModel.deleteStorageLocation(loc.id) }) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete storage")
            }
          }
        }
      }
    }
  }
}

@Composable
fun PurchaseReceivingTab(
  state: InventoryWorkspaceUiState,
  viewModel: InventoryViewModel,
) {
  var receiptText by remember { mutableStateOf("") }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Receive & Reconcile Purchases", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Compare expected vs received quantities before adding stock. Unconfirmed items are never added.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            onClick = { viewModel.loadReceivingFromShoppingList() },
            modifier = Modifier.fillMaxWidth().testTag("rcv_load_shopping_button"),
          ) { Text("Load Weekly Groceries List") }
          OutlinedTextField(
            value = receiptText,
            onValueChange = { receiptText = it },
            label = { Text("Or paste receipt lines") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
          )
          Button(
            onClick = { viewModel.parseReceiptForReceiving(receiptText) },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier.fillMaxWidth(),
          ) { Text("Extract Receipt for Comparison") }
        }
      }
    }

    if (state.stagedReceivingLines.isNotEmpty()) {
      item {
        Text("Receiving Comparison (${state.receivingStoreName})", style = MaterialTheme.typography.titleSmall)
      }
      items(state.stagedReceivingLines, key = { it.id }) { line ->
        var qtyInput by remember(line.id) {
          mutableStateOf(line.receivedQuantity?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty())
        }
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = line.isConfirmedReceived,
                onCheckedChange = { checked -> viewModel.updateReceivingLine(line.id, qtyInput, checked) },
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(line.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                  text = "Expected: ${line.expectedQuantity?.let { InventoryUnitAggregator.formatDecimal(it) } ?: "Not specified"} ${line.unit}",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
            OutlinedTextField(
              value = qtyInput,
              onValueChange = {
                qtyInput = it
                viewModel.updateReceivingLine(line.id, it, line.isConfirmedReceived)
              },
              label = { Text("Received quantity (${line.unit.ifBlank { "qty" }})") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
      item {
        Button(
          onClick = { viewModel.confirmStagedReceiving(InventoryInputSource.SHOPPING_RECEIPT) },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          modifier = Modifier.fillMaxWidth().testTag("rcv_confirm_button"),
        ) { Text("Confirm Received Items into Inventory") }
      }
    }
  }
}

@Composable
fun AlertsAndAutomationTab(
  state: InventoryWorkspaceUiState,
  viewModel: InventoryViewModel,
  onOpenFoodSafety: (String) -> Unit = {},
) {
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      OutlinedButton(
        onClick = { onOpenFoodSafety("OVERVIEW") },
        modifier = Modifier.fillMaxWidth().testTag("alerts_open_food_safety_button"),
      ) {
        Text("Open Food Safety, Leftovers & Recall Hub")
      }
    }
    item {
      Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Notification & Quiet Hours", style = MaterialTheme.typography.titleMedium)
          PrefSwitchRow("Expiry Reminders", state.notificationPrefs.expiryAlertsEnabled) { v ->
            viewModel.updateNotificationPreferences { it.copy(expiryAlertsEnabled = v) }
          }
          PrefSwitchRow("Low Stock Reminders", state.notificationPrefs.lowStockAlertsEnabled) { v ->
            viewModel.updateNotificationPreferences { it.copy(lowStockAlertsEnabled = v) }
          }
          PrefSwitchRow("Opened Package Alerts", state.notificationPrefs.openedPackageAlertsEnabled) { v ->
            viewModel.updateNotificationPreferences { it.copy(openedPackageAlertsEnabled = v) }
          }
          PrefSwitchRow("Quiet Hours (${state.notificationPrefs.quietStartHour}:00–${state.notificationPrefs.quietEndHour}:00)", state.notificationPrefs.quietHoursEnabled) { v ->
            viewModel.updateNotificationPreferences { it.copy(quietHoursEnabled = v) }
          }
        }
      }
    }

    item { Text("Active Alerts (${state.alerts.size})", style = MaterialTheme.typography.titleMedium) }
    if (state.alerts.isEmpty()) {
      item { EmptyOpsCard("No active alerts.") }
    } else {
      items(state.alerts, key = { it.id }) { alert ->
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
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

    item { Text("Automation Rules", style = MaterialTheme.typography.titleMedium) }
    items(state.automationRules, key = { it.id }) { rule ->
      Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(rule.name, style = MaterialTheme.typography.titleSmall)
          Text(
            text = "Trigger: ${rule.triggerType.label} • Action: ${rule.actionType.label}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { viewModel.toggleAutomationRuleAutoRun(rule) }) {
              Text(if (rule.autoRunEnabled) "Auto-Run: ON" else if (rule.actionType.isLowRisk) "Auto-Run: OFF" else "Always Confirm")
            }
            TextButton(onClick = { viewModel.toggleAutomationRulePaused(rule) }) {
              Text(if (rule.isPaused) "Resume Rule" else "Pause Rule")
            }
          }
        }
      }
    }

    if (state.automationLogs.isNotEmpty()) {
      item { Text("Execution Log", style = MaterialTheme.typography.titleMedium) }
      items(state.automationLogs.take(10), key = { it.id }) { log ->
        Text(
          text = "• ${log.ruleName}: ${log.summary} (${if (log.wasAutoExecuted) "Auto" else "Confirmed"})",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
fun InventoryAnalyticsTab(state: InventoryWorkspaceUiState) {
  val a = state.analytics
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Grounded Kitchen Insights", style = MaterialTheme.typography.titleMedium)
          Text(a.analyticsDisclaimer, style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
          Text("Tracked Ingredients: ${a.totalRecordedIngredients} (${a.totalActiveBatches} active packages)")
          Text("Recorded Consumption Events: ${a.recordedConsumptionEvents}")
          Text("Recorded Spoilage / Waste Events: ${a.recordedWasteEvents}")
          Text("Low-Stock Items: ${a.lowStockCount} • Expiring/Expired Batches: ${a.approachingExpiryCount}")
          if (a.recordedSpendingByCurrency.isEmpty()) {
            Text("Recorded Spending: No prices entered yet", style = MaterialTheme.typography.bodySmall)
          } else {
            a.recordedSpendingByCurrency.forEach { (sym, total) ->
              Text("Recorded Spending ($sym): $sym${InventoryUnitAggregator.formatDecimal(total)}")
            }
          }
          if (a.topUsedIngredients.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("Top Used Ingredients", style = MaterialTheme.typography.labelLarge)
            a.topUsedIngredients.forEach { (name, count) ->
              Text("• $name: $count event(s)", style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    }
  }
}

@Composable
fun InventorySyncAndBackupTab(
  state: InventoryWorkspaceUiState,
  viewModel: InventoryViewModel,
) {
  var showImportDialog by remember { mutableStateOf(false) }
  var showClearConfirm by remember { mutableStateOf(false) }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Guest Local-First & Cloud Sync", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "All inventory works offline in Guest Mode. Connect backend authentication & Firestore later without losing local records.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = { viewModel.attemptCloudSync() },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier.fillMaxWidth().testTag("sync_cloud_attempt_button"),
          ) { Text("Check Cloud Sync Status") }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { viewModel.exportBackupJson() }, modifier = Modifier.weight(1f)) {
              Text("Export JSON")
            }
            OutlinedButton(onClick = { showImportDialog = true }, modifier = Modifier.weight(1f)) {
              Text("Import JSON")
            }
          }
          TextButton(onClick = { showClearConfirm = true }) {
            Text("Delete All Local Inventory Data", color = ZestoryWarning)
          }
        }
      }
    }
  }

  state.exportedJson?.let { json ->
    AlertDialog(
      onDismissRequest = { viewModel.dismissExportedJson() },
      title = { Text("Inventory Backup JSON") },
      text = {
        OutlinedTextField(value = json, onValueChange = {}, readOnly = true, maxLines = 8)
      },
      confirmButton = { TextButton(onClick = { viewModel.dismissExportedJson() }) { Text("Close") } },
    )
  }

  if (showImportDialog) {
    var inputJson by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showImportDialog = false },
      title = { Text("Import Inventory JSON") },
      text = {
        OutlinedTextField(value = inputJson, onValueChange = { inputJson = it }, label = { Text("Paste JSON backup") }, minLines = 4)
      },
      confirmButton = {
        Button(
          onClick = { viewModel.importBackupJson(inputJson); showImportDialog = false },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Import") }
      },
      dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Cancel") } },
    )
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Delete All Inventory?") },
      text = { Text("This permanently deletes all local inventory items, batches, events, and purchase logs.") },
      confirmButton = {
        Button(
          onClick = { viewModel.clearAllGuestInventory(); showClearConfirm = false },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
        ) { Text("Delete Everything") }
      },
      dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun PrefSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun EmptyOpsCard(message: String) {
  Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = ZestoryForestGreen, modifier = Modifier.padding(16.dp))
  }
}
