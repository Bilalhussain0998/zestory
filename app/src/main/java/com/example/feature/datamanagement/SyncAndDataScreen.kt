package com.example.feature.datamanagement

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.CloudSyncStatus
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.SyncChangeState
import com.example.core.model.SyncConflictStrategy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SyncAndDataScreen(
  viewModel: DataManagementViewModel,
  onNavigateBack: () -> Unit,
  onOpenAccountManagement: () -> Unit,
  onOpenBackupAndRestore: () -> Unit,
  onOpenExportImport: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val pendingCount = state.syncChanges.count { it.state == SyncChangeState.PENDING || it.state == SyncChangeState.IN_FLIGHT }
  val failedCount = state.syncChanges.count { it.state == SyncChangeState.FAILED }
  val unresolvedConflicts = state.conflicts.filter { !it.isResolved }
  val timeFmt = rememberDateFormatter()

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Sync, Storage & Data Integrity") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("sync_back_button")) {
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
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = ZestoryLeafGreenContainer,
              border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.3f)),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = state.statusBannerMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.clearBanner() }) {
                  Text("Dismiss")
                }
              }
            }
          }
        }

        // Data Mode & Vault Summary Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                  imageVector = if (state.preferences.privacyAndLearningSettings.localOnlyStorageMode) {
                    Icons.Outlined.CloudOff
                  } else {
                    Icons.Outlined.CloudSync
                  },
                  contentDescription = null,
                  tint = ZestoryForestGreen,
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text("Data Mode: ${state.dataMode.label}", style = MaterialTheme.typography.titleMedium)
                  Text(state.dataMode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(50), color = ZestoryForestGreenSoft) {
                  Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                      text = if (state.isKeystoreVaultActive) "Keystore Encrypted Vault" else "Standard Vault",
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreen,
                    )
                  }
                }
                Surface(
                  shape = RoundedCornerShape(50),
                  color = if (state.isCloudSyncConfigured) ZestoryLeafGreenContainer else ZestoryWarningContainer,
                ) {
                  Text(
                    text = if (state.isCloudSyncConfigured) "Cloud Backend Connected" else "Backend Pending Setup",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.isCloudSyncConfigured) ZestoryForestGreen else ZestoryWarning,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  )
                }
              }
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = onOpenAccountManagement,
                  modifier = Modifier.testTag("sync_open_account_button"),
                ) {
                  Icon(Icons.Outlined.ManageAccounts, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Account & Devices")
                }
                OutlinedButton(
                  onClick = onOpenBackupAndRestore,
                  modifier = Modifier.testTag("sync_open_backup_button"),
                ) {
                  Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Backup & Restore")
                }
                OutlinedButton(
                  onClick = onOpenExportImport,
                  modifier = Modifier.testTag("sync_open_export_button"),
                ) {
                  Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Export & Import")
                }
              }
            }
          }
        }

        // Cloud Sync Status & Controls Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Synchronization Status", style = MaterialTheme.typography.titleMedium)
                  Text(
                    text = state.syncStatus.label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = when (state.syncStatus) {
                      CloudSyncStatus.UP_TO_DATE -> ZestoryForestGreen
                      CloudSyncStatus.SYNC_NEEDS_ATTENTION, CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE -> ZestoryWarning
                      else -> MaterialTheme.colorScheme.onSurface
                    },
                  )
                }
                Button(
                  onClick = { viewModel.triggerSyncNow() },
                  enabled = !state.isBusy,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.testTag("sync_retry_now_button"),
                ) {
                  Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Check & Sync")
                }
              }

              val lastSync = state.preferences.privacyAndLearningSettings.lastCloudSyncAtMillis
              Text(
                text = "Pending queued changes: $pendingCount • Failed: $failedCount • Tombstones: ${state.tombstones.size}\n" +
                  "Last cloud sync: ${lastSync?.let { timeFmt.format(Date(it)) } ?: "Not synced yet (Local-first active)"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              ToggleRow(
                title = "Local-Only Storage Mode",
                subtitle = "Keep all data strictly on this device; disable all remote sync attempts",
                checked = state.preferences.privacyAndLearningSettings.localOnlyStorageMode,
                onCheckedChange = { viewModel.setLocalOnlyMode(it) },
                testTag = "sync_local_only_switch",
              )
              ToggleRow(
                title = "Background Auto-Sync (When Connected)",
                subtitle = "Schedule WorkManager sync in the background when backend is available",
                checked = state.preferences.privacyAndLearningSettings.autoSyncEnabled,
                onCheckedChange = { viewModel.setAutoSyncEnabled(it) },
                testTag = "sync_auto_switch",
              )
              ToggleRow(
                title = "Sync on Wi-Fi Only",
                subtitle = "Avoid cellular data consumption for batch synchronization",
                checked = state.preferences.privacyAndLearningSettings.wifiOnlySync,
                onCheckedChange = { viewModel.setWifiOnlySync(it) },
                testTag = "sync_wifi_only_switch",
              )

              Text("Default Conflict Policy", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SyncConflictStrategy.entries.forEach { strategy ->
                  FilterChip(
                    selected = state.preferences.privacyAndLearningSettings.conflictStrategy == strategy,
                    onClick = { viewModel.setConflictStrategy(strategy) },
                    label = { Text(strategy.label) },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                    ),
                  )
                }
              }
            }
          }
        }

        // Unresolved Conflicts Section
        if (unresolvedConflicts.isNotEmpty()) {
          item {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning)
              Spacer(Modifier.width(8.dp))
              Text("Sync Conflicts Requiring Attention (${unresolvedConflicts.size})", style = MaterialTheme.typography.titleMedium)
            }
          }
          items(unresolvedConflicts, key = { it.id }) { conflict ->
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, ZestoryWarning.copy(alpha = 0.5f)),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${conflict.entityTitle} (${conflict.domain.label})", style = MaterialTheme.typography.titleSmall)
                Text("This device (v${conflict.localVersion}): ${conflict.localSummary}", style = MaterialTheme.typography.bodySmall)
                Text("Cloud / Remote (v${conflict.remoteVersion}): ${conflict.remoteSummary}", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  OutlinedButton(onClick = { viewModel.resolveConflict(conflict.id, DataConflictResolutionPolicy.KEEP_LOCAL) }) {
                    Text("Keep This Device")
                  }
                  OutlinedButton(onClick = { viewModel.resolveConflict(conflict.id, DataConflictResolutionPolicy.KEEP_REMOTE) }) {
                    Text("Keep Remote")
                  }
                  Button(
                    onClick = { viewModel.resolveConflict(conflict.id, DataConflictResolutionPolicy.MERGE_SAFE_FIELDS) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  ) {
                    Text("Merge Safely")
                  }
                }
              }
            }
          }
        }

        // Database Integrity & Health Card
        item {
          val report = state.integrityReport
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(8.dp))
                  Text("Local Database Integrity", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                  onClick = { viewModel.refreshIntegrityAndStatus() },
                  modifier = Modifier.testTag("sync_check_integrity_button"),
                ) {
                  Text("Verify")
                }
              }
              if (report != null) {
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = if (report.integrityPassed) ZestoryForestGreenSoft else ZestoryWarningContainer,
                ) {
                  Text(
                    text = report.summaryMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (report.integrityPassed) ZestoryForestGreen else ZestoryWarning,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                  )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  report.countsByArea.forEach { (area, count) ->
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.background) {
                      Text(
                        text = "$area: $count",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                      )
                    }
                  }
                }
                if (!report.integrityPassed) {
                  Button(
                    onClick = { viewModel.repairOrphans() },
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning, contentColor = Color.White),
                  ) {
                    Text("Repair Dangling Links Safely")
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

@Composable
internal fun ToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
internal fun rememberDateFormatter(): SimpleDateFormat =
  androidx.compose.runtime.remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
