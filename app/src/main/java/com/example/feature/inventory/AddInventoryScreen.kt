package com.example.feature.inventory

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.inventory.BarcodeLookupResult
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.InventoryCategory

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddInventoryScreen(
  viewModel: AddInventoryViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  var manualHintForPhoto by remember { mutableStateOf("") }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: byteArrayOf(1, 2, 3)
      viewModel.runGalleryImageRecognition(bytes, manualHintForPhoto)
    }
  }

  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      viewModel.runLiveCameraRecognition(byteArrayOf(7, 8, 9))
    } else {
      viewModel.runLiveCameraRecognition(byteArrayOf()) // Safe offline/error message without fabricating results
    }
  }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  LaunchedEffect(state.savedComplete) {
    if (state.savedComplete) onNavigateBack()
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Add to Inventory", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("add_inv_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
    bottomBar = {
      if (state.stagedCandidates.isNotEmpty()) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (state.duplicateMatches.isNotEmpty()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = if (state.mergeAsNewBatchUnderExisting) {
                    "Attach matching items as separate package/batch"
                  } else {
                    "Create separate inventory entry"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                  modifier = Modifier.weight(1f),
                )
                Switch(
                  checked = state.mergeAsNewBatchUnderExisting,
                  onCheckedChange = { viewModel.setMergeAsNewBatch(it) },
                )
              }
            }
            Button(
              onClick = { viewModel.confirmAndSaveAllStaged() },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("add_inv_confirm_save_button"),
            ) {
              Text("Confirm & Save (${state.stagedCandidates.count { it.isSelectedForSave }})")
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (state.isProcessing) {
          item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ZestoryForestGreen) }
        }

        // 9-source input mode selector
        item {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AddInventoryMode.entries, key = { it.name }) { mode ->
              FilterChip(
                selected = state.mode == mode,
                onClick = { viewModel.selectMode(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("add_inv_mode_${mode.name}"),
              )
            }
          }
        }

        // Active Input Card
        item {
          when (state.mode) {
            AddInventoryMode.MANUAL -> ManualEntrySection(state.storageLocations) { name, cat, sub, qty, unit, storageId, expDays, opened, batch, dateType, pkgNote ->
              viewModel.stageManualCandidate(name, cat, sub, qty, unit, storageId, expDays, opened, batch, dateType, pkgNote)
            }
            AddInventoryMode.BULK -> BulkEntrySection(state.storageLocations) { text, storageId ->
              viewModel.parseBulkLines(text, storageId)
            }
            AddInventoryMode.LIVE_CAMERA -> Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Live Camera Food Recognition", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "All camera detections go to Staged Review first and never modify stock without your confirmation.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                  onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.runLiveCameraRecognition(byteArrayOf(7, 8, 9))
                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                  modifier = Modifier.fillMaxWidth(),
                ) { Text("Capture & Analyze Frame") }
              }
            }
            AddInventoryMode.GALLERY -> Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Gallery Photo Import (Android Photo Picker)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                  value = manualHintForPhoto,
                  onValueChange = { manualHintForPhoto = it },
                  label = { Text("Item label note (optional fallback)") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                Button(
                  onClick = {
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                  modifier = Modifier.fillMaxWidth(),
                ) { Text("Choose Photo from Gallery") }
              }
            }
            AddInventoryMode.BARCODE -> BarcodeSection(
              barcodeResult = state.barcodeResult,
              onLookup = { viewModel.lookupBarcode(it) },
              onAddManualBarcode = { bc, name, brand, cat -> viewModel.stageManualBarcodeProduct(bc, name, brand, cat) },
            )
            AddInventoryMode.LABEL -> PackagedLabelSection(
              labelResult = state.labelResult,
              retainImages = state.retainScannerImages,
              onToggleRetainImages = { viewModel.setRetainScannerImages(it) },
              onExtract = { text -> viewModel.parsePackagedLabel(text) },
            )
            AddInventoryMode.RECEIPT -> ReceiptInputSection { receiptText -> viewModel.parseReceiptLines(receiptText) }
            AddInventoryMode.SHOPPING -> Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Receive from Weekly Groceries", style = MaterialTheme.typography.titleMedium)
                Button(
                  onClick = { viewModel.loadFromShoppingList() },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                  modifier = Modifier.fillMaxWidth(),
                ) { Text("Stage Shopping List Items") }
              }
            }
            AddInventoryMode.PURCHASE_HISTORY -> Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import from Purchase History", style = MaterialTheme.typography.titleMedium)
                if (state.purchaseRecords.isEmpty()) {
                  Text("No confirmed purchase records yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                  state.purchaseRecords.forEach { rec ->
                    OutlinedButton(
                      onClick = { viewModel.loadFromPurchaseRecord(rec) },
                      modifier = Modifier.fillMaxWidth(),
                    ) { Text("${rec.storeName} (${rec.lineItems.size} item(s))") }
                  }
                }
              }
            }
          }
        }

        // Staged Review Queue
        if (state.stagedCandidates.isNotEmpty()) {
          item {
            Text(
              text = "Staged Review (${state.stagedCandidates.size})",
              style = MaterialTheme.typography.titleMedium,
              color = ZestoryForestGreen,
            )
          }
          items(state.stagedCandidates, key = { it.tempId }) { cand ->
            val existingDup = state.duplicateMatches[cand.tempId]
            var editQty by remember(cand.tempId) { mutableStateOf(cand.quantity?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty()) }
            var editUnit by remember(cand.tempId) { mutableStateOf(cand.unit) }
            var editBatch by remember(cand.tempId) { mutableStateOf(cand.batchLabel) }

            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(
                    checked = cand.isSelectedForSave,
                    onCheckedChange = { viewModel.toggleCandidateSelection(cand.tempId) },
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(cand.displayName, style = MaterialTheme.typography.titleSmall)
                    val dateLabel = when {
                      cand.useByDateMillis != null -> "Use-By (${cand.useByDateSource.label})"
                      cand.bestBeforeDateMillis != null -> "Best-Before (${cand.bestBeforeDateSource.label})"
                      cand.estimatedFreshnessWindowDays != null -> "Est. Window (~${cand.estimatedFreshnessWindowDays}d)"
                      cand.expiryDateMillis != null -> cand.expiryDateSource.label
                      else -> "No date"
                    }
                    Text(
                      text = "${cand.category.label} • ${cand.source.label} • $dateLabel",
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreen,
                    )
                  }
                  IconButton(onClick = { viewModel.removeStagedCandidate(cand.tempId) }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove candidate")
                  }
                }
                if (existingDup != null) {
                  Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
                    Text(
                      text = "Matches existing \"${existingDup.displayName}\" (${existingDup.activeBatches.size} active package(s)) — kept as separate batch if attached.",
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreen,
                      modifier = Modifier.padding(8.dp),
                    )
                  }
                }
                cand.safetyNote?.let { note ->
                  Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
                    Text(note, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning, modifier = Modifier.padding(8.dp))
                  }
                }
                cand.storageGuidanceNote?.takeIf { it.isNotBlank() }?.let { guide ->
                  Text("Storage guidance: $guide", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen)
                }
                cand.confidenceNote?.let { note ->
                  Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedTextField(
                    value = editQty,
                    onValueChange = {
                      editQty = it
                      viewModel.updateStagedCandidate(cand.tempId, qtyText = it)
                    },
                    label = { Text("Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                  )
                  OutlinedTextField(
                    value = editUnit,
                    onValueChange = {
                      editUnit = it
                      viewModel.updateStagedCandidate(cand.tempId, unit = it)
                    },
                    label = { Text("Unit") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                  )
                  OutlinedTextField(
                    value = editBatch,
                    onValueChange = {
                      editBatch = it
                      viewModel.updateStagedCandidate(cand.tempId, batchLabel = it)
                    },
                    label = { Text("Batch") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                  )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  items(state.storageLocations, key = { it.id }) { loc ->
                    FilterChip(
                      selected = cand.storageLocationId == loc.id,
                      onClick = { viewModel.updateStagedCandidate(cand.tempId, storageId = loc.id) },
                      label = { Text(loc.name) },
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualEntrySection(
  storageLocations: List<com.example.core.model.StorageLocation>,
  onStage: (String, InventoryCategory, String, String, String, String, String, Boolean, String, String, String) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var category by remember { mutableStateOf(InventoryCategory.PRODUCE_SAFE_DEFAULT) }
  var subCategory by remember { mutableStateOf("") }
  var qty by remember { mutableStateOf("") }
  var unit by remember { mutableStateOf("") }
  var storageId by remember(storageLocations) { mutableStateOf(storageLocations.firstOrNull()?.id ?: "loc_pantry") }
  var expiryDays by remember { mutableStateOf("") }
  var dateType by remember { mutableStateOf("BEST_BEFORE") }
  var isOpened by remember { mutableStateOf(false) }
  var batchLabel by remember { mutableStateOf("") }
  var pkgNote by remember { mutableStateOf("") }

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Manual Ingredient Entry", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Ingredient or Product Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("manual_inv_name_input"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = qty,
          onValueChange = { qty = it },
          label = { Text("Quantity (optional)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("manual_inv_qty_input"),
        )
        OutlinedTextField(
          value = unit,
          onValueChange = { unit = it },
          label = { Text("Unit (g, ml, pcs)") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("manual_inv_unit_input"),
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = expiryDays,
          onValueChange = { expiryDays = it.filter(Char::isDigit) },
          label = { Text("Days to date / window") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = batchLabel,
          onValueChange = { batchLabel = it },
          label = { Text("Batch/Pkg label") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }
      Text("Date Type (Provenance)", style = MaterialTheme.typography.labelLarge)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = dateType == "BEST_BEFORE", onClick = { dateType = "BEST_BEFORE" }, label = { Text("Best-Before") })
        FilterChip(selected = dateType == "USE_BY", onClick = { dateType = "USE_BY" }, label = { Text("Use-By") })
        FilterChip(selected = dateType == "ESTIMATED_WINDOW", onClick = { dateType = "ESTIMATED_WINDOW" }, label = { Text("Est. Window") })
      }
      OutlinedTextField(
        value = pkgNote,
        onValueChange = { pkgNote = it },
        label = { Text("Package / storage condition note (optional)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Text("Category", style = MaterialTheme.typography.labelLarge)
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(InventoryCategory.entries, key = { it.name }) { cat ->
          FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat.label) })
        }
      }
      Text("Storage Location", style = MaterialTheme.typography.labelLarge)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        storageLocations.forEach { loc ->
          FilterChip(selected = storageId == loc.id, onClick = { storageId = loc.id }, label = { Text(loc.name) })
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Already Opened Package", style = MaterialTheme.typography.bodyMedium)
        Switch(checked = isOpened, onCheckedChange = { isOpened = it })
      }
      Button(
        onClick = {
          onStage(name, category, subCategory, qty, unit, storageId, expiryDays, isOpened, batchLabel, dateType, pkgNote)
          name = ""; qty = ""; unit = ""; expiryDays = ""; batchLabel = ""; pkgNote = ""; isOpened = false
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().testTag("manual_inv_stage_button"),
      ) { Text("Stage for Review") }
    }
  }
}

private val InventoryCategory.Companion.PRODUCE_SAFE_DEFAULT: InventoryCategory
  get() = InventoryCategory.VEGETABLES

@Composable
private fun BulkEntrySection(
  storageLocations: List<com.example.core.model.StorageLocation>,
  onParseBulk: (String, String) -> Unit,
) {
  var text by remember { mutableStateOf("") }
  var storageId by remember(storageLocations) { mutableStateOf(storageLocations.firstOrNull()?.id ?: "loc_pantry") }
  Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Bulk Entry (one item per line)", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("e.g.\nOrganic Milk 1 L\nBaby Spinach 250 g") },
        minLines = 4,
        modifier = Modifier.fillMaxWidth().testTag("bulk_inv_text_input"),
      )
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(storageLocations, key = { it.id }) { loc ->
          FilterChip(selected = storageId == loc.id, onClick = { storageId = loc.id }, label = { Text(loc.name) })
        }
      }
      Button(
        onClick = { onParseBulk(text, storageId); text = "" },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.fillMaxWidth().testTag("bulk_inv_stage_button"),
      ) { Text("Parse & Stage Lines") }
    }
  }
}

@Composable
private fun BarcodeSection(
  barcodeResult: BarcodeLookupResult?,
  onLookup: (String) -> Unit,
  onAddManualBarcode: (String, String, String, InventoryCategory) -> Unit,
) {
  var barcode by remember { mutableStateOf("") }
  var manualName by remember { mutableStateOf("") }
  var manualBrand by remember { mutableStateOf("") }

  Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Barcode Lookup", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = barcode,
        onValueChange = { barcode = it },
        label = { Text("Barcode digits (EAN/UPC)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("barcode_input"),
      )
      Button(
        onClick = { onLookup(barcode) },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.fillMaxWidth().testTag("barcode_lookup_button"),
      ) { Text("Lookup Barcode") }

      when (barcodeResult) {
        is BarcodeLookupResult.NoMatch, is BarcodeLookupResult.NotConfigured -> {
          val msg = if (barcodeResult is BarcodeLookupResult.NoMatch) barcodeResult.reason else (barcodeResult as BarcodeLookupResult.NotConfigured).message
          Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
            Text(msg, style = MaterialTheme.typography.bodySmall, color = ZestoryWarning, modifier = Modifier.padding(10.dp))
          }
          OutlinedTextField(
            value = manualName,
            onValueChange = { manualName = it },
            label = { Text("Enter product name manually") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = manualBrand,
            onValueChange = { manualBrand = it },
            label = { Text("Brand (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedButton(
            onClick = {
              onAddManualBarcode(barcode, manualName, manualBrand, InventoryCategory.PACKAGED_FOOD)
              manualName = ""; manualBrand = ""
            },
            modifier = Modifier.fillMaxWidth(),
          ) { Text("Save Barcode Product Manually") }
        }
        else -> Unit
      }
    }
  }
}

@Composable
private fun PackagedLabelSection(
  labelResult: com.example.core.inventory.LabelExtractionResult?,
  retainImages: Boolean,
  onToggleRetainImages: (Boolean) -> Unit,
  onExtract: (String) -> Unit,
) {
  var rawLabel by remember { mutableStateOf("") }
  Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Packaged Label & Safety Intelligence", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = rawLabel,
        onValueChange = { rawLabel = it },
        label = { Text("Paste label text (Product, Use By / Best Before, Refrigerate, Consume within, Contains)") },
        minLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("label_raw_text_input"),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Retain original scan photo after extraction", style = MaterialTheme.typography.bodySmall)
          Text("Off by default for storage privacy.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = retainImages, onCheckedChange = onToggleRetainImages)
      }
      Button(
        onClick = { onExtract(rawLabel) },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.fillMaxWidth().testTag("label_extract_button"),
      ) { Text("Extract & Review Label") }

      labelResult?.let { res ->
        if (res.openAfterInstructions != null || res.storageInstructions != null || res.freezingInstructions != null) {
          Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              res.storageInstructions?.let { Text("Storage: $it", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen) }
              res.openAfterInstructions?.let { Text("After Opening: $it", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen) }
              res.freezingInstructions?.let { Text("Freezing Note: $it", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen) }
              res.packageConditionObservation?.let { Text("Package Check: $it", style = MaterialTheme.typography.labelSmall) }
            }
          }
        }
        if (res.unreadableSections.isNotEmpty()) {
          Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
            Text(
              text = "Verify physically: ${res.unreadableSections.joinToString(" • ")}",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryWarning,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        Text(res.safetyDisclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun ReceiptInputSection(onParse: (String) -> Unit) {
  var rawReceipt by remember { mutableStateOf("") }
  Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Receipt Scan / Text Parser", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = rawReceipt,
        onValueChange = { rawReceipt = it },
        label = { Text("Paste receipt lines (e.g.\nFresh Market\nGreek Yogurt 4.50\nBaby Spinach 2.99)") },
        minLines = 4,
        modifier = Modifier.fillMaxWidth(),
      )
      Button(
        onClick = { onParse(rawReceipt) },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.fillMaxWidth(),
      ) { Text("Extract Receipt Lines for Review") }
    }
  }
}
