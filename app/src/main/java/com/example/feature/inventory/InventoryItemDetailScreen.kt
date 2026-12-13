package com.example.feature.inventory

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoCamera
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryPackageBatch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InventoryItemDetailScreen(
  viewModel: InventoryItemDetailViewModel,
  onNavigateBack: () -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val item = state.item
  val snackbarHostState = remember { SnackbarHostState() }

  var showAddBatchDialog by remember { mutableStateOf(false) }
  var showEditMetaDialog by remember { mutableStateOf(false) }
  var consumeBatchTarget by remember { mutableStateOf<InventoryPackageBatch?>(null) }
  var moveStorageBatchTarget by remember { mutableStateOf<InventoryPackageBatch?>(null) }
  var freshnessBatchTarget by remember { mutableStateOf<InventoryPackageBatch?>(null) }
  var inspectBatchTarget by remember { mutableStateOf<InventoryPackageBatch?>(null) }
  var wasteBatchTarget by remember { mutableStateOf<InventoryPackageBatch?>(null) }
  var photoTargetBatch by remember { mutableStateOf<InventoryPackageBatch?>(null) }

  val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    val target = photoTargetBatch
    if (uri != null && target != null) {
      viewModel.attachImageUri(target, uri.toString())
    }
    photoTargetBatch = null
  }

  LaunchedEffect(state.statusMessage, state.lastUndoableEvent) {
    val msg = state.statusMessage ?: return@LaunchedEffect
    val hasUndo = state.lastUndoableEvent != null
    val res = snackbarHostState.showSnackbar(msg, actionLabel = if (hasUndo) "Undo" else null, duration = SnackbarDuration.Short)
    if (res == SnackbarResult.ActionPerformed && hasUndo) viewModel.undoLastEvent()
    viewModel.dismissStatus()
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text(item?.displayName ?: "Inventory Item", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("inv_detail_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          if (item != null) {
            IconButton(onClick = { showEditMetaDialog = true }, modifier = Modifier.testTag("inv_detail_edit_meta")) {
              Icon(Icons.Outlined.Edit, contentDescription = "Edit item metadata")
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    if (item == null) {
      Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
        Text("Item no longer exists or was deleted.")
      }
      return@Scaffold
    }

    val storageMap = remember(state.storageLocations) { state.storageLocations.associateBy { it.id } }

    Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // 1. Overview
        item {
          DetailSectionCard("1. Overview") {
            Text("${item.displayName} (${item.category.label}${if (item.subCategory.isNotBlank()) " • ${item.subCategory}" else ""})", style = MaterialTheme.typography.titleMedium)
            Text("Canonical Key: ${item.canonicalKey} • Primary Storage: ${storageMap[item.primaryStorageId]?.name ?: "Pantry"}", style = MaterialTheme.typography.bodySmall)
            Text("Sync State: ${item.syncState.label}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
            if (item.notes.isNotBlank()) Text("Notes: ${item.notes}", style = MaterialTheme.typography.bodySmall)
          }
        }

        // 2. Quantity & Packages / Batches (plus 3. Freshness Assessment & Provenance)
        item {
          DetailSectionCard("2. Quantity & Packages / Batches (${item.batches.size})") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Total Active: ${state.aggregatedStock.displaySummary}", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreen)
              TextButton(onClick = { showAddBatchDialog = true }, modifier = Modifier.testTag("inv_detail_add_batch_button")) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text("Add Package")
              }
            }
            item.batches.forEach { batch ->
              val assessment = state.batchAssessments[batch.id]
              val evalStatus = FreshnessIntelligence.evaluateBatchStatus(batch)
              val storageName = storageMap[batch.storageLocationId]?.name ?: batch.storageLocationId
              val isAlerted = (assessment?.assessedStatus?.needsAttention == true) || evalStatus.isWarningOrCritical
              val dateConfLabel = assessment?.dateConfidence?.label
                ?: runCatching { com.example.core.model.DateConfidenceTier.valueOf(batch.dateConfidenceName).label }.getOrDefault("Date Unconfirmed")
              val obsDisplayLabels = batch.userObservationTags.mapNotNull { raw ->
                runCatching { com.example.core.model.FreshnessObservationTag.valueOf(raw).label }.getOrNull()
              }
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                      text = "${batch.batchLabel.ifBlank { "Package" }} • ${batch.quantity ?: "?"} ${batch.unit}",
                      style = MaterialTheme.typography.titleSmall,
                    )
                    Surface(shape = RoundedCornerShape(8.dp), color = if (isAlerted) ZestoryWarningContainer else ZestoryForestGreenSoft) {
                      Text(
                        text = assessment?.assessedStatus?.label ?: evalStatus.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isAlerted) ZestoryWarning else ZestoryForestGreen,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  }
                  Text(
                    text = "Storage: $storageName • ${if (batch.isOpened) "Opened" else "Unopened"} • Confidence: $dateConfLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  val dateParts = buildList {
                    batch.purchaseDateMillis?.let { add("Purchased ${DateFormat.getDateInstance().format(Date(it))}") }
                    batch.storageDateMillis?.let { add("Stored ${DateFormat.getDateInstance().format(Date(it))}") }
                    batch.openingDateMillis?.let { add("Opened ${DateFormat.getDateInstance().format(Date(it))}") }
                    batch.useByDateMillis?.let { add("Use-By ${DateFormat.getDateInstance().format(Date(it))} (${batch.useByDateSource.label})") }
                    batch.bestBeforeDateMillis?.let { add("Best-Before ${DateFormat.getDateInstance().format(Date(it))} (${batch.bestBeforeDateSource.label})") }
                    if (batch.useByDateMillis == null && batch.bestBeforeDateMillis == null) {
                      batch.expiryDateMillis?.let { add("Recorded date ${DateFormat.getDateInstance().format(Date(it))} (${batch.expiryDateSource.label})") }
                    }
                    batch.estimatedFreshnessWindowDays?.let { add("Est. quality window ~${it}d (guidance only)") }
                    batch.lastReviewedAtMillis?.let { add("Last inspected ${DateFormat.getDateInstance().format(Date(it))}") }
                  }
                  if (dateParts.isNotEmpty()) {
                    Text(dateParts.joinToString(" • "), style = MaterialTheme.typography.labelSmall)
                  }
                  if (obsDisplayLabels.isNotEmpty()) {
                    Text("Observations: ${obsDisplayLabels.joinToString()}", style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                  }
                  if (batch.packageConditionNote.isNotBlank()) {
                    Text("Package note: ${batch.packageConditionNote}", style = MaterialTheme.typography.labelSmall)
                  }
                  if (assessment != null) {
                    Text(assessment.recommendedAction, style = MaterialTheme.typography.bodySmall, color = if (isAlerted) ZestoryWarning else ZestoryForestGreen)
                    Text(assessment.safetyGuardrailNotice, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                  if (batch.imageUris.isNotEmpty()) {
                    Text("Attached Photos: ${batch.imageUris.size}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
                  }
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { consumeBatchTarget = batch }) { Text("Consume / Adjust") }
                    TextButton(onClick = { inspectBatchTarget = batch }) { Text("Mark Inspected") }
                    TextButton(onClick = { wasteBatchTarget = batch }) { Text("Log Disposal") }
                    TextButton(onClick = { viewModel.toggleBatchOpened(batch.id, !batch.isOpened) }) {
                      Text(if (batch.isOpened) "Mark Sealed" else "Mark Opened")
                    }
                    TextButton(onClick = { moveStorageBatchTarget = batch }) { Text("Move Storage") }
                    TextButton(onClick = { freshnessBatchTarget = batch }) { Text("Edit Date") }
                    TextButton(onClick = {
                      photoTargetBatch = batch
                      photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                      Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                      Text(" Photo")
                    }
                  }
                }
              }
            }
          }
        }

        // 3. Storage & Food Safety Reference Guidance
        state.storageGuidance?.let { guide ->
          item {
            DetailSectionCard("3. Storage & Food Safety Guidance") {
              Text("Recommended Zone: ${guide.recommendedZone.label} (${guide.recommendedZone.referenceTempRange})", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen)
              Text("Unopened: ${guide.unopenedGuidance}", style = MaterialTheme.typography.bodySmall)
              Text("Opened / Unsealed: ${guide.openedGuidance}", style = MaterialTheme.typography.bodySmall)
              Text("Container & Moisture: ${guide.containerRecommendation}", style = MaterialTheme.typography.bodySmall)
              if (guide.crossContaminationNote.isNotBlank()) {
                Text("Separation: ${guide.crossContaminationNote}", style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
              }
              Text("Source: ${guide.sourceAttribution} • Reviewed ${guide.lastReviewedDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              if (state.regionGuidanceNote.isNotBlank()) {
                Text(state.regionGuidanceNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { viewModel.requestAiStorageGuidance() }, enabled = !state.isLoadingAiAdvice) {
                  Text(if (state.isLoadingAiAdvice) "Loading Advice..." else "Preview AI Storage Tip")
                }
              }
              state.aiAdvice?.let { adv ->
                Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
                  Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(adv.storageRecommendation, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen)
                    Text(adv.wastePreventionIdea, style = MaterialTheme.typography.bodySmall)
                    Text(adv.safetyDisclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                }
              }
            }
          }
        }

        // 5. Purchase History
        item {
          DetailSectionCard("5. Purchase History (${state.relatedPurchases.size})") {
            if (state.relatedPurchases.isEmpty()) {
              Text("No linked purchase logs yet.", style = MaterialTheme.typography.bodySmall)
            } else {
              state.relatedPurchases.forEach { pur ->
                Text("• ${pur.storeName} (${DateFormat.getDateInstance().format(Date(pur.purchaseDateMillis))}) — ${pur.source.label}", style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }

        // 6. Consumption History
        item {
          val consumeEvents = state.itemEvents.filter {
            it.eventType in setOf(InventoryEventType.RECIPE_COOKING, InventoryEventType.MANUAL_CONSUMPTION, InventoryEventType.HOUSEHOLD_USE, InventoryEventType.SPOILAGE_DISCARD)
          }
          DetailSectionCard("6. Consumption History (${consumeEvents.size})") {
            if (consumeEvents.isEmpty()) {
              Text("No consumption recorded yet.", style = MaterialTheme.typography.bodySmall)
            } else {
              consumeEvents.take(8).forEach { ev ->
                Text(
                  text = "• ${ev.eventType.label}: ${ev.note}${if (ev.isUndone) " [UNDONE]" else ""}",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }

        // 7. Related Recipes
        item {
          DetailSectionCard("7. Related Recipes (${state.relatedRecipes.size})") {
            if (state.relatedRecipes.isEmpty()) {
              Text("No matching catalog recipes found for ${item.displayName}.", style = MaterialTheme.typography.bodySmall)
            } else {
              state.relatedRecipes.forEach { r ->
                OutlinedButton(onClick = { onOpenRecipeDetail(r.id) }, modifier = Modifier.fillMaxWidth()) {
                  Text("${r.title} (${r.totalMinutes}m)")
                }
              }
            }
          }
        }

        // 8. Item Usage & Waste Analytics
        item {
          DetailSectionCard("8. Item Analytics (Recorded Only)") {
            Text("Recorded uses: ${state.itemConsumptionCount} • Recorded waste/spoilage: ${state.itemWasteCount}", style = MaterialTheme.typography.bodySmall)
            Text("Low-stock threshold: ${item.minimumStockQuantity?.let { "$it ${item.minimumStockUnit}" } ?: "Not set"}", style = MaterialTheme.typography.bodySmall)
          }
        }

        // 10. Activity Log & Provenance
        item {
          DetailSectionCard("10. Activity Log & Provenance (${state.itemEvents.size})") {
            state.itemEvents.take(10).forEach { ev ->
              Text("• ${ev.eventType.label} — ${ev.note}", style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    }
  }

  if (showAddBatchDialog) {
    var qty by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(item?.batches?.firstOrNull()?.unit.orEmpty()) }
    var label by remember { mutableStateOf("") }
    var expDays by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf(false) }
    var storageId by remember { mutableStateOf(item?.primaryStorageId ?: "loc_pantry") }

    AlertDialog(
      onDismissRequest = { showAddBatchDialog = false },
      title = { Text("Add New Package / Batch") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Package/Batch Label") }, singleLine = true)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Qty") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(1f))
          }
          OutlinedTextField(value = expDays, onValueChange = { expDays = it.filter(Char::isDigit) }, label = { Text("Expires in days") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.storageLocations, key = { it.id }) { loc ->
              FilterChip(selected = storageId == loc.id, onClick = { storageId = loc.id }, label = { Text(loc.name) })
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Already opened", modifier = Modifier.weight(1f))
            Switch(checked = opened, onCheckedChange = { opened = it })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.addNewPackageBatch(qty, unit, storageId, label, expDays, opened)
            showAddBatchDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Add Batch") }
      },
      dismissButton = { TextButton(onClick = { showAddBatchDialog = false }) { Text("Cancel") } },
    )
  }

  if (showEditMetaDialog && item != null) {
    var name by remember { mutableStateOf(item.displayName) }
    var cat by remember { mutableStateOf(item.category) }
    var minQty by remember { mutableStateOf(item.minimumStockQuantity?.toString().orEmpty()) }
    var minUnit by remember { mutableStateOf(item.minimumStockUnit) }
    var notes by remember { mutableStateOf(item.notes) }

    AlertDialog(
      onDismissRequest = { showEditMetaDialog = false },
      title = { Text("Edit Item Details") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = minQty, onValueChange = { minQty = it }, label = { Text("Min Stock") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = minUnit, onValueChange = { minUnit = it }, label = { Text("Min Unit") }, singleLine = true, modifier = Modifier.weight(1f))
          }
          OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(InventoryCategory.entries, key = { it.name }) { c ->
              FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c.label) })
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateMetadata(name, cat, item.subCategory, item.customCategoryLabel, minQty, minUnit, item.preferredRestockQuantity?.toString().orEmpty(), item.preferredRestockUnit, notes, item.primaryStorageId)
            showEditMetaDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showEditMetaDialog = false }) { Text("Cancel") } },
    )
  }

  consumeBatchTarget?.let { batch ->
    var qty by remember(batch.id) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { consumeBatchTarget = null },
      title = { Text("Consume: ${batch.batchLabel}") },
      text = {
        OutlinedTextField(
          value = qty,
          onValueChange = { qty = it },
          label = { Text("Quantity used (${batch.unit.ifBlank { "qty" }})") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.consumeFromBatch(batch.id, qty, InventoryEventType.MANUAL_CONSUMPTION); consumeBatchTarget = null },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Record Used") }
      },
      dismissButton = {
        TextButton(onClick = {
          consumeBatchTarget = null
          wasteBatchTarget = batch
        }) {
          Text("Log Disposal")
        }
      },
    )
  }

  moveStorageBatchTarget?.let { batch ->
    AlertDialog(
      onDismissRequest = { moveStorageBatchTarget = null },
      title = { Text("Move Package Storage") },
      text = {
        Column {
          state.storageLocations.forEach { loc ->
            TextButton(
              onClick = { viewModel.moveBatchStorage(batch.id, loc.id, loc.name); moveStorageBatchTarget = null },
              modifier = Modifier.fillMaxWidth(),
            ) { Text(loc.name) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { moveStorageBatchTarget = null }) { Text("Close") } },
    )
  }

  freshnessBatchTarget?.let { batch ->
    var expDays by remember(batch.id) { mutableStateOf("") }
    var selected by remember(batch.id) { mutableStateOf(batch.freshnessStatus) }
    AlertDialog(
      onDismissRequest = { freshnessBatchTarget = null },
      title = { Text("Update Freshness & Expiry") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = expDays,
            onValueChange = { expDays = it.filter(Char::isDigit) },
            label = { Text("Set expires in N days (optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
          )
          InventoryFreshnessStatus.entries.forEach { st ->
            FilterChip(selected = selected == st, onClick = { selected = st }, label = { Text(st.label) })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.updateBatchFreshness(batch, selected, expDays); freshnessBatchTarget = null },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Apply") }
      },
      dismissButton = { TextButton(onClick = { freshnessBatchTarget = null }) { Text("Cancel") } },
    )
  }

  inspectBatchTarget?.let { batch ->
    var selectedTags by remember(batch.id) {
      mutableStateOf(
        batch.userObservationTags.mapNotNull { raw ->
          runCatching { com.example.core.model.FreshnessObservationTag.valueOf(raw) }.getOrNull()
        }.toSet(),
      )
    }
    var pkgNote by remember(batch.id) { mutableStateOf(batch.packageConditionNote) }
    AlertDialog(
      onDismissRequest = { inspectBatchTarget = null },
      title = { Text("Physical Inspection Check") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Only mark what you observe directly. Do not taste questionable perishable food.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.example.core.model.FreshnessObservationTag.entries.forEach { tag ->
              FilterChip(
                selected = tag in selectedTags,
                onClick = {
                  selectedTags = if (tag in selectedTags) selectedTags - tag else selectedTags + tag
                },
                label = { Text(tag.label) },
              )
            }
          }
          OutlinedTextField(
            value = pkgNote,
            onValueChange = { pkgNote = it },
            label = { Text("Package condition note (seal, bulge, leaks)") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.markBatchPhysicallyInspected(batch, selectedTags.toList(), pkgNote)
            inspectBatchTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save Inspection") }
      },
      dismissButton = { TextButton(onClick = { inspectBatchTarget = null }) { Text("Cancel") } },
    )
  }

  wasteBatchTarget?.let { batch ->
    var selectedReason by remember(batch.id) { mutableStateOf(com.example.core.model.WasteReason.EXPIRED_AND_DISCARDED) }
    var qtyText by remember(batch.id) { mutableStateOf(batch.quantity?.toString().orEmpty()) }
    var lossText by remember(batch.id) { mutableStateOf("") }
    var notes by remember(batch.id) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { wasteBatchTarget = null },
      title = { Text("Confirm Disposal Reason") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.example.core.model.WasteReason.entries.forEach { reason ->
              FilterChip(
                selected = selectedReason == reason,
                onClick = { selectedReason = reason },
                label = { Text(reason.label) },
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = qtyText,
              onValueChange = { qtyText = it },
              label = { Text("Qty (${batch.unit.ifBlank { "qty" }})") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = lossText,
              onValueChange = { lossText = it },
              label = { Text("Est. cost (${state.userPreferences.currencySymbol})") },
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
            viewModel.logWasteDisposal(batch, selectedReason, qtyText, lossText, notes)
            wasteBatchTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
        ) { Text("Confirm Disposal") }
      },
      dismissButton = { TextButton(onClick = { wasteBatchTarget = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun DetailSectionCard(title: String, content: @Composable () -> Unit) {
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreen)
      content()
    }
  }
}
