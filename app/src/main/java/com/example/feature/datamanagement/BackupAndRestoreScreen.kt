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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.BackupCategory
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BackupAndRestoreScreen(
  viewModel: DataManagementViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var useEncryption by remember { mutableStateOf(false) }
  var backupPassphrase by remember { mutableStateOf("") }
  var restorePassphrase by remember { mutableStateOf("") }
  var preserveNewerLocal by remember { mutableStateOf(true) }
  var selectedRestoreCategories by remember { mutableStateOf(BackupCategory.entries.toSet()) }
  val dateFmt = rememberDateFormatter()

  val createBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    if (uri != null) {
      val name = "zestory_backup_${System.currentTimeMillis()}.zestory.json"
      val pass = if (useEncryption) backupPassphrase.takeIf { it.isNotBlank() } else null
      viewModel.createBackupToSaf(uri, pass, name)
    }
  }

  val openBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      viewModel.loadBackupFromSaf(uri, restorePassphrase.takeIf { it.isNotBlank() })
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Backup & Recovery") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("backup_back_button")) {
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

        // Create Backup Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Backup, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Create Verified Local Backup", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "Includes SHA-256 integrity hash, schema version v12 metadata, and never includes passwords or auth tokens.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              ToggleRow(
                title = "Encrypt Backup with Passphrase (AES-GCM)",
                subtitle = "Protects backup file contents; keep your passphrase safe to restore",
                checked = useEncryption,
                onCheckedChange = { useEncryption = it },
                testTag = "backup_encryption_switch",
              )
              if (useEncryption) {
                OutlinedTextField(
                  value = backupPassphrase,
                  onValueChange = { backupPassphrase = it },
                  label = { Text("Backup Encryption Passphrase") },
                  singleLine = true,
                  visualTransformation = PasswordVisualTransformation(),
                  modifier = Modifier.fillMaxWidth().testTag("backup_passphrase_input"),
                )
              }
              ToggleRow(
                title = "Auto-Backup Reminder Preference",
                subtitle = if (state.isCloudBackupConfigured) "Schedule verified backups automatically" else "Local SAF backups recommended weekly (Cloud storage awaiting backend)",
                checked = state.preferences.privacyAndLearningSettings.autoBackupEnabled,
                onCheckedChange = { viewModel.setAutoBackupEnabled(it) },
                testTag = "backup_auto_switch",
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    val fileName = "zestory_backup_${System.currentTimeMillis()}.zestory.json"
                    createBackupLauncher.launch(fileName)
                  },
                  enabled = !state.isBusy && (!useEncryption || backupPassphrase.isNotBlank()),
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.weight(1f).testTag("backup_create_saf_button"),
                ) {
                  Text("Save Backup File (SAF)")
                }
                OutlinedButton(
                  onClick = {
                    val pass = if (useEncryption) backupPassphrase.takeIf { it.isNotBlank() } else null
                    viewModel.createBackupToSaf(null, pass, "zestory_snapshot_${System.currentTimeMillis()}.zestory.json")
                  },
                  enabled = !state.isBusy && (!useEncryption || backupPassphrase.isNotBlank()),
                  modifier = Modifier.testTag("backup_quick_verify_button"),
                ) {
                  Text("Verify Snapshot")
                }
              }
            }
          }
        }

        // Restore From File Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Restore, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Restore From Backup File", style = MaterialTheme.typography.titleMedium)
              }
              OutlinedButton(
                onClick = { openBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                modifier = Modifier.fillMaxWidth().testTag("restore_pick_file_button"),
              ) {
                Text("Select Backup File (SAF)")
              }

              val preview = state.restorePreview
              if (preview != null) {
                if (preview.isEncrypted && !preview.isIntegrityChecksumValid) {
                  OutlinedTextField(
                    value = restorePassphrase,
                    onValueChange = { restorePassphrase = it },
                    label = { Text("Enter Backup Passphrase") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().testTag("restore_passphrase_input"),
                  )
                  Button(
                    onClick = { viewModel.decryptLoadedBackup(restorePassphrase) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Decrypt & Verify")
                  }
                }

                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = if (preview.isIntegrityChecksumValid && preview.isSchemaCompatible) {
                    ZestoryForestGreenSoft
                  } else {
                    ZestoryWarningContainer
                  },
                ) {
                  Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      text = "Backup ${preview.backupId} • Schema v${preview.schemaVersion} • Checksum: ${if (preview.isIntegrityChecksumValid) "Verified" else "Unverified / Locked"}",
                      style = MaterialTheme.typography.labelLarge,
                      color = if (preview.isIntegrityChecksumValid) ZestoryForestGreen else ZestoryWarning,
                    )
                    if (preview.countsByCategory.isNotEmpty()) {
                      Text(
                        text = preview.countsByCategory.entries.joinToString(" • ") { "${it.key.name.lowercase()}: ${it.value}" },
                        style = MaterialTheme.typography.bodySmall,
                      )
                    }
                    preview.warnings.forEach { w ->
                      Text("• $w", style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
                    }
                  }
                }

                if (preview.isIntegrityChecksumValid && preview.isSchemaCompatible) {
                  Text("Select Categories to Restore", style = MaterialTheme.typography.labelLarge)
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackupCategory.entries.forEach { cat ->
                      val selected = cat in selectedRestoreCategories
                      FilterChip(
                        selected = selected,
                        onClick = {
                          selectedRestoreCategories = if (selected) {
                            selectedRestoreCategories - cat
                          } else {
                            selectedRestoreCategories + cat
                          }
                        },
                        label = { Text(cat.label) },
                        colors = FilterChipDefaults.filterChipColors(
                          selectedContainerColor = ZestoryLeafGreenContainer,
                          selectedLabelColor = ZestoryForestGreen,
                        ),
                      )
                    }
                  }
                  ToggleRow(
                    title = "Preserve Newer Local Records",
                    subtitle = "Skip restoring older backup items when newer edits exist on device",
                    checked = preserveNewerLocal,
                    onCheckedChange = { preserveNewerLocal = it },
                    testTag = "restore_preserve_newer_switch",
                  )
                  Button(
                    onClick = {
                      viewModel.executeRestore(
                        passphrase = restorePassphrase.takeIf { it.isNotBlank() },
                        categories = selectedRestoreCategories,
                        preserveNewerLocal = preserveNewerLocal,
                      )
                    },
                    enabled = selectedRestoreCategories.isNotEmpty() && !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("restore_confirm_button"),
                  ) {
                    Text("Apply Selected Restore")
                  }
                }
              }
            }
          }
        }

        // Recorded Backup History
        if (state.backups.isNotEmpty()) {
          item {
            Text("Backup Verification History (${state.backups.size})", style = MaterialTheme.typography.titleMedium)
          }
          items(state.backups, key = { it.backupId }) { meta ->
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (meta.isVerified) Icons.Outlined.CheckCircle else Icons.Outlined.Backup,
                  contentDescription = null,
                  tint = ZestoryForestGreen,
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(meta.fileName, style = MaterialTheme.typography.titleSmall)
                  Text(
                    text = "${meta.backupLocationType} • Schema v${meta.schemaVersion} • ${if (meta.isEncrypted) "AES-GCM Encrypted" else "Standard JSON"} • ${dateFmt.format(Date(meta.createdAtMillis))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "SHA-256: ${meta.checksumSha256.take(16)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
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
