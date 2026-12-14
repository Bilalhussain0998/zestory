package com.example.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.AppConfig
import com.example.core.designsystem.components.ZestoryBrandMark
import com.example.core.designsystem.motion.ZestoryAnimatedIntCounter
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
  viewModel: ProfileViewModel,
  onReplayOnboarding: () -> Unit,
  onOpenInventoryWorkspace: () -> Unit = {},
  onOpenHouseholdHub: () -> Unit = {},
  onOpenPersonalizationHub: () -> Unit = {},
  onOpenCookingPrefs: () -> Unit = {},
  onOpenLanguageRegionUnits: () -> Unit = {},
  onOpenAccessibility: () -> Unit = {},
  onOpenNotificationCenter: () -> Unit = {},
  onOpenSyncAndData: () -> Unit = {},
  onOpenAccountManagement: () -> Unit = {},
  onOpenBackupAndRestore: () -> Unit = {},
  onOpenDataExportImport: () -> Unit = {},
  onOpenCommandCenter: () -> Unit = {},
  onOpenWorkflowMonitor: () -> Unit = {},
  onOpenBackgroundActivity: () -> Unit = {},
  onOpenPrivacyDashboard: () -> Unit = {},
  onOpenConsentManagement: () -> Unit = {},
  onOpenSecurityCenter: () -> Unit = {},
  isGoogleSignedIn: Boolean = false,
  googleEmail: String? = null,
  onContinueWithGoogle: (() -> Unit)? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var showNameDialog by remember { mutableStateOf(false) }
  var showRegisterDialog by remember { mutableStateOf(false) }
  var showAddInventoryDialog by remember { mutableStateOf(false) }
  var showDeveloperAiStatus by remember { mutableStateOf(false) }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 720.dp)
        .testTag("profile_list"),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Guest Account & Brand Header Card
      item {
        ZestoryStaggeredEntrance(entranceKey = "profile_header", index = 0) {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                ZestoryBrandMark(size = 52.dp, cornerRadius = 14.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = state.preferences.preferredName,
                    style = MaterialTheme.typography.titleLarge,
                  )
                  Text(
                    text = if (state.preferences.isRegisteredAccount) {
                      "Local Profile (${state.preferences.accountEmail ?: "Saved"}) • Guest-free"
                    } else {
                      "Guest Kitchen Mode • All personal features free"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ZestoryForestGreen,
                  )
                }
                TextButton(onClick = { showNameDialog = true }) {
                  Text("Edit")
                }
              }
              Spacer(Modifier.height(10.dp))
              if (onContinueWithGoogle != null && !isGoogleSignedIn) {
                Button(
                  onClick = onContinueWithGoogle,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth().testTag("profile_google_signin_button"),
                ) {
                  Icon(Icons.Outlined.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Continue with Google")
                }
                Spacer(Modifier.height(8.dp))
              }
              if (AppConfig.isBackendConfigured) {
                OutlinedButton(
                  onClick = onOpenAccountManagement,
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth().testTag("profile_cloud_auth_button"),
                ) {
                  Icon(Icons.Outlined.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(8.dp))
                  Text(
                    when {
                      isGoogleSignedIn -> "Google Connected (${googleEmail ?: "Synced"}) • Manage"
                      state.preferences.isRegisteredAccount -> "Manage Cloud Account & Sessions"
                      else -> "Email Sign Up / Sign In (Cloud AI)"
                    },
                  )
                }
                Spacer(Modifier.height(8.dp))
              }
              if (!state.preferences.isRegisteredAccount) {
                OutlinedButton(
                  onClick = { showRegisterDialog = true },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth().testTag("profile_optional_register_button"),
                ) {
                  Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Optional: Set Up Local Member Profile")
                }
                Spacer(Modifier.height(10.dp))
              }
              Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    if (AppConfig.isBackendConfigured) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                    contentDescription = null,
                    tint = ZestoryForestGreen,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(10.dp))
                  Text(
                    text = if (AppConfig.isBackendConfigured) {
                      "Cloud server connected (${AppConfig.environment.label}). Sign up or sign in to sync across devices, create backups, and use Live Cloud AI."
                    } else {
                      "Offline-first local storage is active. Personalization, dietary safety, households, and queues run locally without requiring an account."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ZestoryForestGreen,
                  )
                }
              }
            }
          }
        }
      }

      // Household Collaboration & Workspace Switcher
      item {
        ZestoryStaggeredEntrance(entranceKey = "profile_workspace", index = 1) {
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
                  Icon(Icons.Outlined.Groups, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(8.dp))
                  Column {
                    Text("Kitchen Workspace & Households", style = MaterialTheme.typography.titleMedium)
                    Text(
                      text = "Active: ${state.activeWorkspaceName}",
                      style = MaterialTheme.typography.bodySmall,
                      color = ZestoryForestGreen,
                    )
                  }
                }
                val totalAlerts = state.unreadNotificationsCount + state.pendingInvitesCount
                ZestoryCollapsibleSection(visible = totalAlerts > 0) {
                  Surface(shape = RoundedCornerShape(50), color = ZestoryWarningContainer) {
                    ZestoryAnimatedIntCounter(
                      value = totalAlerts,
                      format = { "$it new" },
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryWarning,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                  }
                }
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                FilterChip(
                  selected = !state.isSharedWorkspace,
                  onClick = { viewModel.switchWorkspace(null) },
                  label = { Text("Personal Kitchen") },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZestoryLeafGreenContainer,
                    selectedLabelColor = ZestoryForestGreen,
                  ),
                  modifier = Modifier.testTag("profile_workspace_personal"),
                )
                state.activeHouseholds.forEach { hh ->
                  FilterChip(
                    selected = state.preferences.activeWorkspaceId == hh.id,
                    onClick = { viewModel.switchWorkspace(hh.id) },
                    label = { Text("${hh.avatarEmoji} ${hh.name}") },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                    ),
                    modifier = Modifier.testTag("profile_workspace_${hh.id}"),
                  )
                }
              }
              val hhInteraction = remember { MutableInteractionSource() }
              Button(
                onClick = onOpenHouseholdHub,
                interactionSource = hhInteraction,
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .zestoryPressScale(hhInteraction)
                  .testTag("profile_open_household_hub"),
              ) {
                Text("Open Household Collaboration Hub (${state.activeHouseholds.size})")
              }
            }
          }
        }
      }

      // Allergy & Dietary Safety (High Priority)
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = ZestoryWarning)
              Spacer(Modifier.width(8.dp))
              Text("Allergy & Dietary Safety", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text(
              text = "Allergies flag ingredient derivatives and take priority over flexible preferences.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text("Allergies", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AllergyOption.entries.forEach { allergy ->
                val selected = allergy in state.preferences.allergies
                FilterChip(
                  selected = selected,
                  onClick = { viewModel.toggleAllergy(allergy) },
                  label = { Text(allergy.label) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZestoryWarningContainer,
                    selectedLabelColor = ZestoryWarning,
                  ),
                  modifier = Modifier.testTag("profile_allergy_${allergy.name}"),
                )
              }
            }
            Spacer(Modifier.height(12.dp))
            Text("Strict Dietary Preferences", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(
                DietaryTag.VEGETARIAN,
                DietaryTag.VEGAN,
                DietaryTag.PESCATARIAN,
                DietaryTag.GLUTEN_FREE,
                DietaryTag.DAIRY_FREE,
                DietaryTag.HALAL,
                DietaryTag.KETO,
              ).forEach { tag ->
                val selected = tag in state.preferences.strictDietaryTags
                FilterChip(
                  selected = selected,
                  onClick = { viewModel.toggleStrictDietary(tag) },
                  label = { Text(tag.label) },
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

      // Kitchen Inventory Quick View
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Kitchen, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                val totalTracked = state.v2InventoryCount + state.inventoryItems.size
                Text("Kitchen Inventory ($totalTracked)", style = MaterialTheme.typography.titleMedium)
              }
              TextButton(onClick = { showAddInventoryDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
              }
            }
            Text(
              text = "${state.v2InventoryCount} tracked in Kitchen Inventory Intelligence (batches, expiry, storage, restocking).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            val invBtnInteraction = remember { MutableInteractionSource() }
            Button(
              onClick = onOpenInventoryWorkspace,
              interactionSource = invBtnInteraction,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .zestoryPressScale(invBtnInteraction)
                .testTag("profile_open_inventory_workspace_button"),
            ) {
              Text("Open Full Inventory Workspace")
            }
            if (state.inventoryItems.isNotEmpty()) {
              Spacer(Modifier.height(8.dp))
              state.inventoryItems.forEach { item ->
                Row(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                      text = "${item.storageLocation} • ${item.quantityLabel.ifBlank { "No qty" }} • ${item.freshnessObservation}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = { viewModel.removeInventoryItem(item.id) }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${item.name}")
                  }
                }
              }
            }
          }
        }
      }

      // Personalization, Localization, Accessibility & Notification Hub
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.Tune, contentDescription = null, tint = ZestoryForestGreen)
              Spacer(Modifier.width(8.dp))
              Text("Personalization, Units & Accessibility", style = MaterialTheme.typography.titleMedium)
            }
            Text(
              text = "Language: ${state.preferences.languagePreferences.languageCode.uppercase()} • Region: ${state.preferences.regionalPreferences.regionDisplayName} • Text: ${(state.preferences.accessibilityPreferences.textScaleFactor * 100).toInt()}%",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreen,
            )
            val persBtnInteraction = remember { MutableInteractionSource() }
            Button(
              onClick = onOpenPersonalizationHub,
              interactionSource = persBtnInteraction,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .zestoryPressScale(persBtnInteraction)
                .testTag("profile_open_personalization_hub"),
            ) {
              Text("Open Personalization & Privacy Hub")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(
                onClick = onOpenCookingPrefs,
                modifier = Modifier.testTag("profile_open_cooking_prefs"),
              ) { Text("Cooking & Diet") }
              OutlinedButton(
                onClick = onOpenLanguageRegionUnits,
                modifier = Modifier.testTag("profile_open_language_units"),
              ) { Text("Language & Units") }
              OutlinedButton(
                onClick = onOpenAccessibility,
                modifier = Modifier.testTag("profile_open_accessibility"),
              ) { Text("Accessibility") }
              OutlinedButton(
                onClick = onOpenNotificationCenter,
                modifier = Modifier.testTag("profile_open_notifications"),
              ) { Text("Notifications") }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column {
                Text("Measurement Units", style = MaterialTheme.typography.bodyLarge)
                Text(state.preferences.measurementSystem.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              OutlinedButton(onClick = { viewModel.toggleMeasurementSystem() }) {
                Text("Switch")
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Personalized Recommendations", style = MaterialTheme.typography.bodyLarge)
                Text("Rank home recipes from preferences", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Switch(
                checked = state.preferences.personalizationEnabled,
                onCheckedChange = { viewModel.togglePersonalization(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Privacy: Temporary scanner frames are not stored permanently. ${AppConfig.APP_NAME} v${AppConfig.APP_VERSION} • ${AppConfig.APP_TAGLINE}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            TextButton(onClick = { viewModel.replayOnboarding(onReplayOnboarding) }) {
              Text("Replay Welcome Guide")
            }
          }
        }
      }

      // Data Management, Sync, Backup & Account Hub (Phase 14)
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = ZestoryForestGreen)
              Spacer(Modifier.width(8.dp))
              Text("Account, Sync, Backup & Data Control", style = MaterialTheme.typography.titleMedium)
            }
            Text(
              text = if (state.preferences.privacyAndLearningSettings.localOnlyStorageMode) {
                "Local-Only Mode Active • SAF encrypted backups & portable JSON/CSV/PDF exports available offline."
              } else {
                "Offline-First Sync Tracking • Manage account sessions, integrity checks, backups & data migration."
              },
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreen,
            )
            val syncBtnInteraction = remember { MutableInteractionSource() }
            Button(
              onClick = onOpenSyncAndData,
              interactionSource = syncBtnInteraction,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .zestoryPressScale(syncBtnInteraction)
                .testTag("profile_open_sync_data_button"),
            ) {
              Text("Open Sync & Data Integrity Hub")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(
                onClick = onOpenAccountManagement,
                modifier = Modifier.testTag("profile_open_account_mgmt_button"),
              ) { Text("Sign In / Account") }
              OutlinedButton(
                onClick = onOpenBackupAndRestore,
                modifier = Modifier.testTag("profile_open_backup_restore_button"),
              ) { Text("Backup & Restore") }
              OutlinedButton(
                onClick = onOpenDataExportImport,
                modifier = Modifier.testTag("profile_open_export_import_button"),
              ) { Text("Export & Import") }
              OutlinedButton(
                onClick = onOpenCommandCenter,
                modifier = Modifier.testTag("profile_open_command_center_button"),
              ) { Text("Command Center") }
              OutlinedButton(
                onClick = onOpenWorkflowMonitor,
                modifier = Modifier.testTag("profile_open_workflow_monitor_button"),
              ) { Text("Workflows") }
              OutlinedButton(
                onClick = onOpenBackgroundActivity,
                modifier = Modifier.testTag("profile_open_background_activity_button"),
              ) { Text("Activity Center") }
              OutlinedButton(
                onClick = onOpenPrivacyDashboard,
                modifier = Modifier.testTag("profile_open_privacy_dashboard_button"),
              ) { Text("Privacy Dashboard") }
              OutlinedButton(
                onClick = onOpenConsentManagement,
                modifier = Modifier.testTag("profile_open_consent_mgmt_button"),
              ) { Text("Consent Controls") }
              OutlinedButton(
                onClick = onOpenSecurityCenter,
                modifier = Modifier.testTag("profile_open_security_center_button"),
              ) { Text("Security Center") }
            }
          }
        }
      }

      // Developer AI & Provider Status Entry
      item {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("AI Intelligence & Provider Status", style = MaterialTheme.typography.titleMedium)
              Text(
                text = "Mode: ${state.aiOperatingMode.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            OutlinedButton(
              onClick = { showDeveloperAiStatus = true },
              modifier = Modifier.testTag("profile_developer_ai_status_button"),
            ) {
              Text("Inspect")
            }
          }
        }
      }
    }
  }

  if (showDeveloperAiStatus) {
    DeveloperAiStatusSheet(
      operatingMode = state.aiOperatingMode,
      providerConfigs = state.aiProviderConfigs,
      observability = state.aiObservability,
      usageSnapshot = state.aiUsageSnapshot,
      statusResolver = { viewModel.statusForProvider(it) },
      onSelectMode = { viewModel.setAiOperatingMode(it) },
      onDismiss = { showDeveloperAiStatus = false },
    )
  }

  if (showNameDialog) {
    var nameInput by remember { mutableStateOf(state.preferences.preferredName) }
    AlertDialog(
      onDismissRequest = { showNameDialog = false },
      title = { Text("Your Kitchen Name") },
      text = {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text("Display name") },
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateName(nameInput)
            showNameDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { showNameDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showAddInventoryDialog) {
    var name by remember { mutableStateOf("") }
    var storage by remember { mutableStateOf("Fridge") }
    var qty by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddInventoryDialog = false },
      title = { Text("Add Inventory Item") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Ingredient") }, singleLine = true)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Fridge", "Freezer", "Pantry").forEach { loc ->
              FilterChip(
                selected = storage == loc,
                onClick = { storage = loc },
                label = { Text(loc) },
              )
            }
          }
          OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Quantity (optional)") }, singleLine = true)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.addInventoryItem(name, storage, qty)
            showAddInventoryDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Add") }
      },
      dismissButton = {
        TextButton(onClick = { showAddInventoryDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showRegisterDialog) {
    var regName by remember { mutableStateOf(state.preferences.preferredName) }
    var regEmail by remember { mutableStateOf(state.preferences.accountEmail.orEmpty()) }
    AlertDialog(
      onDismissRequest = { showRegisterDialog = false },
      title = { Text("Optional Local Member Profile") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Staying in Guest Mode is always supported. Adding a name and optional email labels your contributions when collaborating in households.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(value = regName, onValueChange = { regName = it }, label = { Text("Display Name") }, singleLine = true)
          OutlinedTextField(value = regEmail, onValueChange = { regEmail = it }, label = { Text("Email (stored locally)") }, singleLine = true)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.registerLocalAccount(regName, regEmail)
            showRegisterDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("profile_confirm_register_button"),
        ) { Text("Save Profile") }
      },
      dismissButton = {
        TextButton(onClick = { showRegisterDialog = false }) { Text("Keep Guest Mode") }
      },
    )
  }
}
