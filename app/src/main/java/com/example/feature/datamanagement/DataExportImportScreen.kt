package com.example.feature.datamanagement

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.DataExportCategory
import com.example.core.model.DataExportFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DataExportImportScreen(
  viewModel: DataManagementViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var selectedCategories by remember { mutableStateOf(DataExportCategory.entries.toSet()) }
  var selectedFormat by remember { mutableStateOf(DataExportFormat.JSON) }
  var importFormat by remember { mutableStateOf(DataExportFormat.JSON) }
  var replaceSameId by remember { mutableStateOf(false) }

  val saveExportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("*/*"),
  ) { uri ->
    if (uri != null) {
      viewModel.generateAndWriteExport(selectedCategories, selectedFormat, safUri = uri, shareAfter = false)
    }
  }

  val openImportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      viewModel.inspectImportUri(uri, importFormat)
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Export & Import Data") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("export_import_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (state.statusBannerMessage != null) {
          item {
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryLeafGreenContainer) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(state.statusBannerMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen, modifier = Modifier.weight(1f))
                TextButton(onClick = { viewModel.clearBanner() }) { Text("Dismiss") }
              }
            }
          }
        }

        // Export Section
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.FileDownload, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Export Kitchen Data", style = MaterialTheme.typography.titleMedium)
              }

              Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "Secrets, tokens, and internal keys are never exported. Shared household workspaces obey member export permissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZestoryForestGreen,
                  )
                }
              }

              Text("Select Categories", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DataExportCategory.entries.forEach { cat ->
                  val selected = cat in selectedCategories
                  FilterChip(
                    selected = selected,
                    onClick = {
                      selectedCategories = if (selected) selectedCategories - cat else selectedCategories + cat
                    },
                    label = { Text(cat.label) },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                    ),
                  )
                }
              }

              Text("Output Format", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DataExportFormat.entries.forEach { fmt ->
                  FilterChip(
                    selected = selectedFormat == fmt,
                    onClick = { selectedFormat = fmt },
                    label = { Text(fmt.label) },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                    ),
                  )
                }
              }

              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = { saveExportLauncher.launch("zestory_export.${selectedFormat.extension}") },
                  enabled = selectedCategories.isNotEmpty() && !state.isBusy,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  modifier = Modifier.weight(1f).testTag("export_save_saf_button"),
                ) {
                  Text("Save via SAF")
                }
                OutlinedButton(
                  onClick = { viewModel.generateAndWriteExport(selectedCategories, selectedFormat, shareAfter = true) },
                  enabled = selectedCategories.isNotEmpty() && !state.isBusy,
                  modifier = Modifier.testTag("export_share_button"),
                ) {
                  Text("Share")
                }
              }
            }
          }
        }

        // Import Section
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.FileUpload, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Import Verified Data", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "Files are validated for schema and syntax before writing to Room, with automatic duplicate ID detection.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DataExportFormat.JSON, DataExportFormat.CSV).forEach { fmt ->
                  FilterChip(
                    selected = importFormat == fmt,
                    onClick = { importFormat = fmt },
                    label = { Text(fmt.extension.uppercase()) },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                    ),
                  )
                }
              }
              OutlinedButton(
                onClick = { openImportLauncher.launch(arrayOf("application/json", "text/csv", "text/comma-separated-values", "*/*")) },
                modifier = Modifier.fillMaxWidth().testTag("import_pick_file_button"),
              ) {
                Text("Select ${importFormat.extension.uppercase()} File to Validate")
              }

              val preview = state.importPreview
              if (preview != null) {
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = if (preview.isValid) ZestoryForestGreenSoft else ZestoryWarningContainer,
                ) {
                  Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!preview.isValid) {
                      Text(
                        text = preview.blockingError ?: "Import rejected due to validation error.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ZestoryWarning,
                      )
                    } else {
                      Text(
                        text = "Validated (${preview.sourceFormat.extension.uppercase()} v${preview.schemaVersion ?: 1})",
                        style = MaterialTheme.typography.labelLarge,
                        color = ZestoryForestGreen,
                      )
                      Text(
                        text = "Inventory: ${preview.newInventoryCount} • Recipes: ${preview.newRecipeCount} • Shopping: ${preview.newShoppingListCount}\n" +
                          "Duplicate IDs detected: ${preview.duplicateIdsDetected} • Matching keys: ${preview.duplicateCanonicalMatches}",
                        style = MaterialTheme.typography.bodySmall,
                      )
                      preview.warnings.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
                      }
                    }
                  }
                }
                if (preview.isValid) {
                  ToggleRow(
                    title = "Replace Matching Existing Records",
                    subtitle = "Off = skip existing duplicates safely (merge new only)",
                    checked = replaceSameId,
                    onCheckedChange = { replaceSameId = it },
                    testTag = "import_replace_switch",
                  )
                  Button(
                    onClick = { viewModel.applyValidatedImport(replaceSameId) },
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().testTag("import_apply_button"),
                  ) {
                    Text("Apply Verified Import")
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
