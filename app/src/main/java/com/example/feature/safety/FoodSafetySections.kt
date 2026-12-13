package com.example.feature.safety

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import com.example.core.model.LeftoverRecord
import com.example.core.model.LeftoverStorageMethod
import com.example.core.model.RecallStatus
import com.example.core.model.WasteReason
import com.example.core.model.WasteReductionRecommendation
import com.example.core.safety.FoodSafetyReferenceCatalog
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WasteReductionAndAnalyticsTab(
  state: FoodSafetyUiState,
  viewModel: FoodSafetyViewModel,
  onOpenItemDetail: (String) -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onFindRecipesForIngredient: (String) -> Unit,
  onOpenMealPlanner: () -> Unit,
) {
  val a = state.wasteAnalytics
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(7, 30, 90, 365).forEach { days ->
          FilterChip(
            selected = state.selectedDaysWindowFilter == days,
            onClick = { viewModel.setDaysWindowFilter(days) },
            label = { Text("${days}d") },
          )
        }
      }
    }

    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Measured Waste vs Estimated Impact (${state.selectedDaysWindowFilter}d)", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Measured: ${a.estimatedWastePreventedUsesCount} logged uses • ${a.totalConfirmedWasteRecords} confirmed disposals (Avoidable: ${a.avoidableWasteCount})",
            style = MaterialTheme.typography.bodySmall,
          )
          val lossSummary = if (a.measuredFinancialLossByCurrency.isEmpty()) {
            "Not priced yet"
          } else {
            a.measuredFinancialLossByCurrency.entries.joinToString { "${it.key}${InventoryUnitAggregator.formatDecimal(it.value)}" }
          }
          Text(
            text = "Measured financial loss: $lossSummary • Leftovers used/discarded: ${a.leftoversUtilizedCount}/${a.leftoversDiscardedCount}",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
          )
          if (a.topWastedIngredients.isNotEmpty()) {
            Text(
              text = "Most wasted ingredients: ${a.topWastedIngredients.joinToString { "${it.first} (${it.second})" }}",
              style = MaterialTheme.typography.labelSmall,
            )
          }
          Text(a.estimatedFinancialLossNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text(a.analyticsDisclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }

    item {
      Text("Allergy-Safe Waste Prevention Suggestions (${state.recommendations.size})", style = MaterialTheme.typography.titleMedium)
    }
    if (state.recommendations.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "No urgent waste prevention actions needed right now.",
            style = MaterialTheme.typography.bodyMedium,
            color = ZestoryForestGreen,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(state.recommendations, key = { it.id }) { rec ->
        RecommendationCard(
          rec = rec,
          onOpenItemDetail = onOpenItemDetail,
          onOpenRecipeDetail = onOpenRecipeDetail,
          onFindRecipesForIngredient = onFindRecipesForIngredient,
          onOpenMealPlanner = onOpenMealPlanner,
        )
      }
    }

    if (state.forgottenItems.isNotEmpty()) {
      item {
        Text("Low-Usage / Forgotten Stock (${state.forgottenItems.size})", style = MaterialTheme.typography.titleMedium)
      }
      items(state.forgottenItems, key = { "fg_${it.id}" }) { item ->
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(item.displayName, style = MaterialTheme.typography.titleSmall)
              Text("No usage logged in the last 14+ days.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { onOpenItemDetail(item.id) }) { Text("Inspect") }
          }
        }
      }
    }

    if (state.wasteRecords.isNotEmpty()) {
      item {
        Text("User-Confirmed Disposal History (${state.wasteRecords.size})", style = MaterialTheme.typography.titleMedium)
      }
      items(state.wasteRecords.take(10), key = { it.id }) { w ->
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${w.itemName} — ${w.reason.label}", style = MaterialTheme.typography.titleSmall, color = ZestoryWarning)
            Text(
              text = "${w.disposedQuantity?.let { "$it ${w.unit}" } ?: "Qty unspecified"} • ${DateFormat.getDateInstance().format(Date(w.recordedAtMillis))}",
              style = MaterialTheme.typography.bodySmall,
            )
            if (w.notes.isNotBlank()) Text(w.notes, style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }
}

@Composable
private fun RecommendationCard(
  rec: WasteReductionRecommendation,
  onOpenItemDetail: (String) -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onFindRecipesForIngredient: (String) -> Unit,
  onOpenMealPlanner: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(rec.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
          Text(rec.type.label, style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
        }
      }
      Text(rec.explanation, style = MaterialTheme.typography.bodySmall)
      if (rec.disclaimer.isNotBlank()) {
        Text(rec.disclaimer, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        rec.relatedRecipeId?.let { rid ->
          Button(onClick = { onOpenRecipeDetail(rid) }, colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen)) {
            Text("Cook Recipe")
          }
        }
        rec.relatedInventoryItemId?.let { iid ->
          OutlinedButton(onClick = { onOpenItemDetail(iid) }) { Text("View Item") }
          if (rec.relatedRecipeId == null) {
            TextButton(onClick = { onFindRecipesForIngredient(rec.targetIngredientNames.firstOrNull().orEmpty()) }) {
              Text("Find Recipes")
            }
          }
        }
        if (rec.relatedRecipeId == null && rec.relatedInventoryItemId == null) {
          OutlinedButton(onClick = onOpenMealPlanner) { Text("Open Planner") }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeftoversSafetyTab(
  state: FoodSafetyUiState,
  viewModel: FoodSafetyViewModel,
) {
  var showAddLeftoverDialog by remember { mutableStateOf(false) }
  var reheatTarget by remember { mutableStateOf<LeftoverRecord?>(null) }
  var discardTarget by remember { mutableStateOf<LeftoverRecord?>(null) }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Leftover & Prepared Food Safety", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Track when cooked dishes were prepared, storage zone, shallow containers, and reheating history.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = { showAddLeftoverDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier.fillMaxWidth().testTag("safety_add_leftover_button"),
          ) { Text("Log Prepared Leftover") }
        }
      }
    }

    item { Text("Active Leftovers (${state.activeLeftovers.size})", style = MaterialTheme.typography.titleMedium) }
    if (state.activeLeftovers.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text("No active leftover portions tracked right now.", style = MaterialTheme.typography.bodyMedium, color = ZestoryForestGreen, modifier = Modifier.padding(16.dp))
        }
      }
    } else {
      items(state.activeLeftovers, key = { it.id }) { lo ->
        val prepared = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lo.preparedAtMillis))
        val isDueSoon = lo.reviewByMillis != null && lo.reviewByMillis <= System.currentTimeMillis() + 86_400_000L
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, if (isDueSoon) ZestoryWarning.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(lo.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
              Text("${lo.remainingServings}/${lo.initialServings} ${lo.unit}", style = MaterialTheme.typography.labelSmall, color = if (isDueSoon) ZestoryWarning else ZestoryForestGreen)
            }
            Text("Prepared $prepared • ${lo.storageMethod.label} • ${lo.containerInfo}", style = MaterialTheme.typography.bodySmall)
            if (lo.reheatingHistory.isNotEmpty()) {
              Text("Reheating log (${lo.reheatingHistory.size}x): last via ${lo.reheatingHistory.last().method}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
            }
            Text(lo.handlingGuidanceNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = { reheatTarget = lo }, colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen)) {
                Text("Log Reheating")
              }
              OutlinedButton(onClick = { discardTarget = lo }) { Text("Confirm Discard") }
            }
          }
        }
      }
    }

    if (state.pastLeftovers.isNotEmpty()) {
      item { Text("Completed / Discarded Leftovers (${state.pastLeftovers.size})", style = MaterialTheme.typography.titleSmall) }
      items(state.pastLeftovers.take(6), key = { "past_${it.id}" }) { lo ->
        Text(
          text = "• ${lo.title} — ${if (lo.isConfirmedDiscarded) "Discarded" else "Consumed"} (${lo.reheatingHistory.size} reheat log(s))",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }

  if (showAddLeftoverDialog) {
    var title by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(LeftoverStorageMethod.REFRIGERATED) }
    var containerInfo by remember { mutableStateOf("Shallow airtight container") }
    var servings by remember { mutableStateOf("2") }
    var unit by remember { mutableStateOf("servings") }
    var reviewDays by remember { mutableStateOf("3") }
    AlertDialog(
      onDismissRequest = { showAddLeftoverDialog = false },
      title = { Text("Log Prepared Leftover") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Dish / meal name") }, singleLine = true)
          OutlinedTextField(value = containerInfo, onValueChange = { containerInfo = it }, label = { Text("Container / seal note") }, singleLine = true)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LeftoverStorageMethod.entries.forEach { m ->
              FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.label) })
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = servings, onValueChange = { servings = it }, label = { Text("Servings") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = reviewDays, onValueChange = { reviewDays = it.filter(Char::isDigit) }, label = { Text("Review d") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.saveManualLeftover(title, method, containerInfo, servings, unit, reviewDays)
            showAddLeftoverDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showAddLeftoverDialog = false }) { Text("Cancel") } },
    )
  }

  reheatTarget?.let { lo ->
    var servingsUsed by remember(lo.id) { mutableStateOf("1") }
    var method by remember(lo.id) { mutableStateOf("Stovetop") }
    var tempConfirmed by remember(lo.id) { mutableStateOf(false) }
    AlertDialog(
      onDismissRequest = { reheatTarget = null },
      title = { Text("Log Reheating: ${lo.title}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = servingsUsed, onValueChange = { servingsUsed = it }, label = { Text("Servings used") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
          OutlinedTextField(value = method, onValueChange = { method = it }, label = { Text("Method (Microwave, Stovetop, Oven)") }, singleLine = true)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Heated steaming hot throughout", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = tempConfirmed, onCheckedChange = { tempConfirmed = it })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.logLeftoverReheating(lo.id, servingsUsed, method, tempConfirmed); reheatTarget = null },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Log Reheat") }
      },
      dismissButton = { TextButton(onClick = { reheatTarget = null }) { Text("Cancel") } },
    )
  }

  discardTarget?.let { lo ->
    var reason by remember(lo.id) { mutableStateOf(WasteReason.DISCARDED) }
    var notes by remember(lo.id) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { discardTarget = null },
      title = { Text("Confirm Leftover Disposal") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WasteReason.entries.forEach { r -> FilterChip(selected = reason == r, onClick = { reason = r }, label = { Text(r.label) }) }
          }
          OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true)
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.discardLeftover(lo.id, reason, notes); discardTarget = null },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
        ) { Text("Confirm Discard") }
      },
      dismissButton = { TextButton(onClick = { discardTarget = null }) { Text("Cancel") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageGuidesAndRecallTab(
  state: FoodSafetyUiState,
  viewModel: FoodSafetyViewModel,
  onOpenItemDetail: (String) -> Unit,
) {
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Custom Alert Timing Preferences
    item {
      Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Custom Alert Timing & Safety Reminders", style = MaterialTheme.typography.titleMedium)
          Text("Notify before recorded expiry date:", style = MaterialTheme.typography.bodySmall)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 2, 3, 5, 7).forEach { days ->
              FilterChip(
                selected = state.notificationPrefs.alertDaysBeforeExpiry == days,
                onClick = { viewModel.updateNotificationPreferences { it.copy(alertDaysBeforeExpiry = days) } },
                label = { Text("${days}d ahead") },
              )
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Storage & inspection review reminders", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(
              checked = state.notificationPrefs.storageReviewAlertsEnabled,
              onCheckedChange = { v -> viewModel.updateNotificationPreferences { it.copy(storageReviewAlertsEnabled = v) } },
            )
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Leftover & opened package alerts", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(
              checked = state.notificationPrefs.leftoverAlertsEnabled,
              onCheckedChange = { v -> viewModel.updateNotificationPreferences { it.copy(leftoverAlertsEnabled = v) } },
            )
          }
        }
      }
    }

    // Optional Recall Verification Section
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Optional Food Recall Verification", style = MaterialTheme.typography.titleMedium)
          Text(state.recallStatusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { viewModel.runRecallCheck(simulatedDemoMode = false) },
              modifier = Modifier.weight(1f).testTag("safety_recall_check_live_button"),
            ) { Text("Check Feed Status") }
            Button(
              onClick = { viewModel.runRecallCheck(simulatedDemoMode = true) },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier.weight(1f).testTag("safety_recall_demo_button"),
            ) { Text("Run Demo Check") }
          }
        }
      }
    }

    if (state.recallVerifications.isNotEmpty()) {
      items(state.recallVerifications, key = { it.id }) { rec ->
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${rec.recallTitle} — ${rec.itemDisplayName}", style = MaterialTheme.typography.titleSmall, color = ZestoryWarning)
            Text("Confidence: ${rec.matchConfidence.label} • Status: ${rec.status.label}", style = MaterialTheme.typography.labelSmall)
            Text(rec.recallReason, style = MaterialTheme.typography.bodySmall)
            Text("Source: ${rec.sourceAttribution}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              TextButton(onClick = { viewModel.updateRecallStatus(rec, RecallStatus.USER_DISMISSED_NOT_AFFECTED) }) { Text("Not Affected") }
              TextButton(onClick = { viewModel.updateRecallStatus(rec, RecallStatus.CONFIRMED_AFFECTED) }) { Text("Confirmed Affected", color = ZestoryWarning) }
              TextButton(onClick = { onOpenItemDetail(rec.inventoryItemId) }) { Text("Inspect Item") }
            }
          }
        }
      }
    }

    // Curated Attributed Storage Knowledge Library
    item {
      Column {
        Text("Food Storage & Handling Knowledge Library", style = MaterialTheme.typography.titleMedium)
        Text(
          text = "Static bundled guidance • Catalog reviewed ${FoodSafetyReferenceCatalog.lastCatalogReviewedLabel}",
          style = MaterialTheme.typography.labelSmall,
          color = ZestoryForestGreen,
        )
        if (state.regionGuidanceNote.isNotBlank()) {
          Text(state.regionGuidanceNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
    items(state.storageReferences, key = { it.id }) { ref ->
      Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(ref.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${ref.recommendedZone.label} (${ref.recommendedZone.referenceTempRange})", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
          }
          Text("Unopened: ${ref.unopenedGuidance}", style = MaterialTheme.typography.bodySmall)
          Text("Opened: ${ref.openedGuidance}", style = MaterialTheme.typography.bodySmall)
          Text("Container: ${ref.containerRecommendation}", style = MaterialTheme.typography.bodySmall)
          if (ref.crossContaminationNote.isNotBlank()) {
            Text("Cross-contamination: ${ref.crossContaminationNote}", style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
          }
          Text("Attribution: ${ref.sourceAttribution} • Reviewed ${ref.lastReviewedDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}
