package com.example.feature.security

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrivacyDashboardScreen(
  viewModel: SecurityPrivacyViewModel,
  onNavigateBack: () -> Unit,
  onOpenConsentManagement: () -> Unit,
  onOpenSecurityCenter: () -> Unit,
  onOpenExportImport: () -> Unit,
  onOpenAccountManagement: () -> Unit,
) {
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    viewModel.refreshDashboard(context as? Activity)
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Privacy & Data Governance") },
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_dashboard_back"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
          }
        },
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
          .widthIn(max = 720.dp)
          .testTag("privacy_dashboard_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        state.statusMessage?.let { msg ->
          item {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = ZestoryLeafGreenContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = ZestoryForestGreenDeep,
                modifier = Modifier.padding(12.dp),
              )
            }
          }
        }

        // 1. Account, Storage & Local-First Protection Summary
        item {
          val summary = state.summary
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Your Data & Storage Overview", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = summary?.accountStatusLabel ?: "Guest Mode Active",
                style = MaterialTheme.typography.labelLarge,
                color = ZestoryForestGreen,
              )
              Text(
                text = "Local kitchen records: ${summary?.localRecordsCount ?: 0} • ${summary?.cloudSyncStatusLabel ?: "Local-first storage"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = if (summary?.isKeystoreVaultActive == true) {
                  "Credential protection: Android Keystore AES-256-GCM vault active for session secrets."
                } else {
                  "Credential protection: Session secrets isolated from logs & exports."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = summary?.householdSharingSummary ?: "Personal recipes stay private; household sharing is opt-in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                  onClick = onOpenConsentManagement,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_open_consents_btn"),
                ) {
                  Text("Manage Consents (${state.consentRecords.count { it.isGranted }}/${state.consentRecords.size})")
                }
                OutlinedButton(
                  onClick = onOpenSecurityCenter,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_open_security_btn"),
                ) {
                  Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Security Center")
                }
              }
            }
          }
        }

        // 2. AI Processing & Provider Disclosures
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Psychology, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("AI Data Processing Disclosures", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "AI inputs are scrubbed and minimized (no passwords, auth tokens, or unrelated household records are sent). Status: ${state.summary?.aiModeLabel ?: "Local Deterministic"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              state.providerDisclosures.forEach { disc ->
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = ZestoryForestGreenSoft.copy(alpha = 0.45f),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                      Text(disc.displayName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                      Text(
                        text = if (disc.isConsentGranted) "Consent Active" else "Paused",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZestoryForestGreen,
                      )
                    }
                    Text("Processing: ${disc.processingLocation}", style = MaterialTheme.typography.bodySmall)
                    Text("Sent if run: ${disc.dataTypesSent.joinToString("; ")}", style = MaterialTheme.typography.labelSmall)
                    Text(disc.retentionAndTrainingNotice, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                }
              }
            }
          }
        }

        // 3. System Permissions Governance & Manual Alternatives
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(8.dp))
                  Text("Device Permissions & Alternatives", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                  onClick = {
                    val intent = Intent(
                      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                      Uri.fromParts("package", context.packageName, null),
                    ).apply {
                      if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                  },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_open_android_settings"),
                ) {
                  Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("App Settings")
                }
              }
              state.auditedPermissions.forEachIndexed { idx, perm ->
                if (idx > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(perm.type.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(perm.status.label, style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreen)
                  }
                  Text("Purpose: ${perm.type.featurePurpose}", style = MaterialTheme.typography.bodySmall)
                  Text(
                    "Alternative: ${perm.type.manualAlternative}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        // 4. Lock-Screen Notifications & Data Retention Cleanup
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Notifications, Retention & Cache", style = MaterialTheme.typography.titleMedium)
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text("Hide Details on Lock Screen", style = MaterialTheme.typography.bodyLarge)
                  Text(
                    "Hides specific recipe names and household details when your device is locked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = state.governancePrefs.hideSensitiveNotificationsOnLockScreen,
                  onCheckedChange = viewModel::toggleLockScreenNotificationPrivacy,
                  colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
                  modifier = Modifier.testTag("privacy_lockscreen_switch"),
                )
              }
              HorizontalDivider()
              Text(
                "Temporary cache on device: ${(state.summary?.tempCacheBytes ?: 0L) / 1024L} KB • Auto-prune: ${state.governancePrefs.tempFileRetentionHours}h temp files / ${state.governancePrefs.diagnosticLogRetentionDays}d logs",
                style = MaterialTheme.typography.bodySmall,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(6 to 7, 24 to 14, 72 to 30).forEach { (hrs, days) ->
                  FilterChip(
                    selected = state.governancePrefs.tempFileRetentionHours == hrs,
                    onClick = { viewModel.updateRetentionSchedule(hrs, days) },
                    label = { Text("${hrs}h / ${days}d") },
                  )
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = viewModel::runTempCacheCleanupNow,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_clear_temp_btn"),
                ) {
                  Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Clear Temp Cache")
                }
                OutlinedButton(
                  onClick = onOpenExportImport,
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Text("Export Data")
                }
                OutlinedButton(
                  onClick = onOpenAccountManagement,
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Text("Delete Data")
                }
              }
            }
          }
        }

        // 5. Ad-Supported Free Access & UMP Ad Privacy Options
        item {
          val adConsent = state.adConsentState
          val adPolicy = state.adPolicyConfig
          val adStats = state.adAnalyticsSnapshot
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.testTag("privacy_ad_governance_card"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Advertising & Ad Privacy Options", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "Zestory is 100% free with no subscriptions or paywalls, supported by clearly labeled native ads on Discover and Saved screens.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "Consent status: ${adConsent.statusLabel}",
                style = MaterialTheme.typography.labelLarge,
                color = ZestoryForestGreen,
                modifier = Modifier.testTag("privacy_ad_consent_status"),
              )
              if (adPolicy != null) {
                Text(
                  text = "Inventory mode: ${adPolicy.environmentMode.label} • Config v${adPolicy.configVersion}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = "Session ad telemetry (actual SDK callbacks): ${adStats.totalRequests} requests • ${adStats.totalLoads} loaded • ${adStats.totalImpressions} impressions",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (adConsent.isPrivacyOptionsRequired) {
                Button(
                  onClick = { viewModel.openAdPrivacyOptions(context as? Activity) },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_manage_ad_options_btn"),
                ) {
                  Text("Manage Ad Privacy Options")
                }
              } else {
                Text(
                  text = "Regional privacy options form is not currently required for your device region.",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}
