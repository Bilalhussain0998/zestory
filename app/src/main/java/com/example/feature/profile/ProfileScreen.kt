package com.example.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.AppConfig
import com.example.core.designsystem.components.ZestoryBrandMark
import com.example.core.designsystem.motion.ZestoryAnimatedIntCounter
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryScrollToTopButton
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.motion.zestoryScrollItemMotion
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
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
  isAuthBusy: Boolean = false,
  authStatusMessage: String? = null,
  onDismissAuthStatus: () -> Unit = {},
  onSyncCloudNow: (() -> Unit)? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val listState = rememberLazyListState()

  var showNameDialog by remember { mutableStateOf(false) }
  var showAddInventoryDialog by remember { mutableStateOf(false) }
  var showDeveloperAiStatus by remember { mutableStateOf(false) }
  var showDietaryEditor by remember { mutableStateOf(false) }
  var showAdvancedTools by remember { mutableStateOf(false) }

  val isCloudSignedIn = isGoogleSignedIn || state.preferences.isRegisteredAccount
  val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      state = listState,
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 720.dp)
        .testTag("profile_list"),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 76.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 1. Account & Cloud Sync Card — Clear 1-step action
      item(key = "profile_header") {
        ZestoryStaggeredEntrance(
          entranceKey = "profile_header",
          index = 0,
          modifier = Modifier.zestoryScrollItemMotion(listState, "profile_header"),
        ) {
          Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                ZestoryBrandMark(size = 52.dp, cornerRadius = 15.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = state.preferences.preferredName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Spacer(Modifier.height(2.dp))
                  Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isCloudSignedIn) ZestoryLeafGreenContainer else ZestoryForestGreenSoft,
                  ) {
                    Text(
                      text = when {
                        isGoogleSignedIn -> "Cloud Synced • ${googleEmail ?: "Google"}"
                        state.preferences.isRegisteredAccount -> "Account • ${state.preferences.accountEmail ?: "Signed in"}"
                        else -> "Guest Kitchen Mode • Device only"
                      },
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreenDeep,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                  }
                }
                IconButton(
                  onClick = { showNameDialog = true },
                  modifier = Modifier.testTag("profile_edit_name_button"),
                ) {
                  Icon(Icons.Outlined.Edit, contentDescription = "Edit kitchen name", tint = ZestoryForestGreen)
                }
              }

              ZestoryCollapsibleSection(visible = !authStatusMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryLeafGreenContainer) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = authStatusMessage.orEmpty(),
                      style = MaterialTheme.typography.bodySmall,
                      color = ZestoryForestGreenDeep,
                      modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissAuthStatus) {
                      Text("Dismiss")
                    }
                  }
                }
              }

              if (!isCloudSignedIn) {
                if (onContinueWithGoogle != null) {
                  val googleInteraction = remember { MutableInteractionSource() }
                  Button(
                    onClick = onContinueWithGoogle,
                    enabled = !isAuthBusy,
                    interactionSource = googleInteraction,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(50.dp)
                      .zestoryPressScale(googleInteraction)
                      .testTag("profile_google_signin_button"),
                  ) {
                    Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                      text = if (isAuthBusy) "Connecting Google..." else "Continue with Google",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }

                if (AppConfig.isBackendConfigured) {
                  val emailInteraction = remember { MutableInteractionSource() }
                  OutlinedButton(
                    onClick = onOpenAccountManagement,
                    enabled = !isAuthBusy,
                    interactionSource = emailInteraction,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(48.dp)
                      .zestoryPressScale(emailInteraction)
                      .testTag("profile_cloud_auth_button"),
                  ) {
                    Text("Sign Up or Sign In with Email")
                  }
                }

                Text(
                  text = "Your recipes & pantry work offline anytime. Sign in to back up and sync across devices.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  if (isGoogleSignedIn && onSyncCloudNow != null) {
                    val syncInteraction = remember { MutableInteractionSource() }
                    Button(
                      onClick = onSyncCloudNow,
                      enabled = !isAuthBusy,
                      interactionSource = syncInteraction,
                      colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                      shape = RoundedCornerShape(12.dp),
                      modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .zestoryPressScale(syncInteraction)
                        .testTag("profile_sync_now_button"),
                    ) {
                      Icon(Icons.Outlined.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(6.dp))
                      Text(if (isAuthBusy) "Syncing..." else "Sync Now")
                    }
                  }
                  OutlinedButton(
                    onClick = onOpenAccountManagement,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("profile_cloud_auth_button"),
                  ) {
                    Text("Manage Account")
                  }
                }
              }
            }
          }
        }
      }

      // 2. My Kitchen & Dietary Safety
      item(key = "profile_kitchen_card") {
        ZestoryStaggeredEntrance(
          entranceKey = "profile_kitchen_card",
          index = 1,
          modifier = Modifier.zestoryScrollItemMotion(listState, "profile_kitchen_card"),
        ) {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("My Kitchen & Diet", style = MaterialTheme.typography.titleMedium)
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

              HorizontalDivider(color = dividerColor)

              ProfileMenuRow(
                icon = Icons.Outlined.Groups,
                title = "Households & Collaboration",
                subtitle = "${state.activeHouseholds.size} household(s) • Active: ${state.activeWorkspaceName}",
                testTag = "profile_open_household_hub",
                onClick = onOpenHouseholdHub,
              )

              HorizontalDivider(color = dividerColor)

              val totalTracked = state.v2InventoryCount + state.inventoryItems.size
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(modifier = Modifier.weight(1f)) {
                  ProfileMenuRow(
                    icon = Icons.Outlined.Kitchen,
                    title = "Kitchen Inventory ($totalTracked)",
                    subtitle = "Batches, expiry & pantry tracking",
                    testTag = "profile_open_inventory_workspace_button",
                    onClick = onOpenInventoryWorkspace,
                  )
                }
                TextButton(
                  onClick = { showAddInventoryDialog = true },
                  modifier = Modifier.testTag("profile_quick_add_inventory_button"),
                ) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Add")
                }
              }

              if (state.inventoryItems.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  state.inventoryItems.take(3).forEach { item ->
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(start = 36.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                          text = "${item.storageLocation} • ${item.quantityLabel.ifBlank { "No qty" }}",
                          style = MaterialTheme.typography.labelSmall,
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

              HorizontalDivider(color = dividerColor)

              // Expandable Allergies & Strict Diet
              val dietarySummary = buildString {
                val aCount = state.preferences.allergies.size
                val dCount = state.preferences.strictDietaryTags.size
                if (aCount == 0 && dCount == 0) {
                  append("None selected • Tap to set allergies or diet")
                } else {
                  if (aCount > 0) append("$aCount allergy warning(s)")
                  if (aCount > 0 && dCount > 0) append(" • ")
                  if (dCount > 0) append("$dCount strict diet(s)")
                }
              }
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { showDietaryEditor = !showDietaryEditor }
                  .padding(vertical = 8.dp, horizontal = 4.dp)
                  .testTag("profile_toggle_dietary_editor"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = ZestoryWarning)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("Allergies & Strict Diet", style = MaterialTheme.typography.bodyLarge)
                  Text(dietarySummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                  imageVector = if (showDietaryEditor) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                  contentDescription = if (showDietaryEditor) "Collapse diet editor" else "Expand diet editor",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              ZestoryCollapsibleSection(visible = showDietaryEditor) {
                Column(
                  modifier = Modifier.padding(top = 6.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text("Allergies", style = MaterialTheme.typography.labelLarge)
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
                  Text("Strict Dietary Preferences", style = MaterialTheme.typography.labelLarge)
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
          }
        }
      }

      // 3. App Preferences
      item(key = "profile_settings_card") {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          modifier = Modifier.zestoryScrollItemMotion(listState, "profile_settings_card"),
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("App Preferences", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))

            ProfileMenuRow(
              icon = Icons.Outlined.Tune,
              title = "Personalization Hub",
              subtitle = "Taste ranking, cuisines & nutrition goals",
              testTag = "profile_open_personalization_hub",
              onClick = onOpenPersonalizationHub,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.RestaurantMenu,
              title = "Cooking & Diet Setup",
              subtitle = "Skill level, equipment & serving sizes",
              testTag = "profile_open_cooking_prefs",
              onClick = onOpenCookingPrefs,
            )
            HorizontalDivider(color = dividerColor)
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(modifier = Modifier.weight(1f)) {
                ProfileMenuRow(
                  icon = Icons.Outlined.Language,
                  title = "Language & Units",
                  subtitle = "${state.preferences.languagePreferences.languageCode.uppercase()} • ${state.preferences.measurementSystem.label}",
                  testTag = "profile_open_language_units",
                  onClick = onOpenLanguageRegionUnits,
                )
              }
              TextButton(onClick = { viewModel.toggleMeasurementSystem() }) {
                Text("Switch")
              }
            }
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.Notifications,
              title = "Notifications & Reminders",
              subtitle = "Expiry alerts & meal plan reminders",
              testTag = "profile_open_notifications",
              onClick = onOpenNotificationCenter,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.AccessibilityNew,
              title = "Accessibility & Motion",
              subtitle = "Text scale ${(state.preferences.accessibilityPreferences.textScaleFactor * 100).toInt()}% • Reduced motion",
              testTag = "profile_open_accessibility",
              onClick = onOpenAccessibility,
            )
            HorizontalDivider(color = dividerColor)

            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Smart Home Recommendations", style = MaterialTheme.typography.bodyLarge)
                Text(
                  "Rank home recipes using your kitchen stock",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = state.preferences.personalizationEnabled,
                onCheckedChange = { viewModel.togglePersonalization(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
              )
            }

            TextButton(onClick = { viewModel.replayOnboarding(onReplayOnboarding) }) {
              Text("Replay Welcome Guide")
            }
          }
        }
      }

      // 4. Sync, Account & Backups Card
      item(key = "profile_sync_backup_card") {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          modifier = Modifier.zestoryScrollItemMotion(listState, "profile_sync_backup_card"),
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Account, Sync & Backups", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))

            ProfileMenuRow(
              icon = Icons.Outlined.Devices,
              title = "Account & Connected Devices",
              subtitle = "Google sign-in, email login & active sessions",
              testTag = "profile_open_account_mgmt_button",
              onClick = onOpenAccountManagement,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.CloudSync,
              title = "Cloud Sync & Integrity",
              subtitle = if (state.preferences.privacyAndLearningSettings.localOnlyStorageMode) {
                "Local-only mode active"
              } else {
                "Sync status & conflict resolver"
              },
              testTag = "profile_open_sync_data_button",
              onClick = onOpenSyncAndData,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.Backup,
              title = "Backup & Restore",
              subtitle = "Create encrypted device or cloud snapshots",
              testTag = "profile_open_backup_restore_button",
              onClick = onOpenBackupAndRestore,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.ImportExport,
              title = "Export & Import",
              subtitle = "Save recipes & pantry as JSON, CSV or PDF",
              testTag = "profile_open_export_import_button",
              onClick = onOpenDataExportImport,
            )
          }
        }
      }

      // 5. Privacy, Security & Tools Card
      item(key = "profile_data_privacy_card") {
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          modifier = Modifier.zestoryScrollItemMotion(listState, "profile_data_privacy_card"),
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Privacy & Security", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))

            ProfileMenuRow(
              icon = Icons.Outlined.PrivacyTip,
              title = "Privacy Dashboard",
              subtitle = "Scanner frame handling & personal data control",
              testTag = "profile_open_privacy_dashboard_button",
              onClick = onOpenPrivacyDashboard,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.VerifiedUser,
              title = "Consent Controls",
              subtitle = "AI vision, telemetry & personalization permissions",
              testTag = "profile_open_consent_mgmt_button",
              onClick = onOpenConsentManagement,
            )
            HorizontalDivider(color = dividerColor)
            ProfileMenuRow(
              icon = Icons.Outlined.Security,
              title = "Security Center",
              subtitle = "Keystore protection & safety diagnostics",
              testTag = "profile_open_security_center_button",
              onClick = onOpenSecurityCenter,
            )
            HorizontalDivider(color = dividerColor)

            // Advanced & Developer Tools (collapsed by default so main Profile stays clean)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showAdvancedTools = !showAdvancedTools }
                .padding(vertical = 8.dp, horizontal = 4.dp)
                .testTag("profile_toggle_advanced_tools"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Outlined.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text("Advanced & Developer Tools", style = MaterialTheme.typography.bodyLarge)
                Text(
                  text = "Command Center, Workflows & AI Diagnostics (${state.aiOperatingMode.label})",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Icon(
                imageVector = if (showAdvancedTools) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (showAdvancedTools) "Collapse advanced tools" else "Expand advanced tools",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            ZestoryCollapsibleSection(visible = showAdvancedTools) {
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ProfileMenuRow(
                  icon = Icons.Outlined.Terminal,
                  title = "Global Command Center",
                  subtitle = "Quick actions & navigation",
                  testTag = "profile_open_command_center_button",
                  onClick = onOpenCommandCenter,
                )
                ProfileMenuRow(
                  icon = Icons.Outlined.Tune,
                  title = "Workflow Monitor",
                  subtitle = "Inspect multi-step kitchen jobs",
                  testTag = "profile_open_workflow_monitor_button",
                  onClick = onOpenWorkflowMonitor,
                )
                ProfileMenuRow(
                  icon = Icons.Outlined.CloudSync,
                  title = "Background Activity",
                  subtitle = "Sync & worker task queue",
                  testTag = "profile_open_background_activity_button",
                  onClick = onOpenBackgroundActivity,
                )
                ProfileMenuRow(
                  icon = Icons.Outlined.AutoAwesome,
                  title = "AI Engine & Provider Status",
                  subtitle = "Mode: ${state.aiOperatingMode.label}",
                  testTag = "profile_developer_ai_status_button",
                  onClick = { showDeveloperAiStatus = true },
                )
              }
            }

            Spacer(Modifier.height(4.dp))
            Text(
              text = "${AppConfig.APP_NAME} v${AppConfig.APP_VERSION} • ${AppConfig.APP_TAGLINE}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    ZestoryScrollToTopButton(
      listState = listState,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 18.dp, bottom = 18.dp),
    )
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
}

@Composable
private fun ProfileMenuRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  testTag: String,
  onClick: () -> Unit,
  iconTint: Color = ZestoryForestGreen,
) {
  val interaction = remember { MutableInteractionSource() }
  Surface(
    onClick = onClick,
    interactionSource = interaction,
    shape = RoundedCornerShape(12.dp),
    color = Color.Transparent,
    modifier = Modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .zestoryPressScale(interaction, pressedScale = 0.985f)
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 8.dp, horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(22.dp),
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
