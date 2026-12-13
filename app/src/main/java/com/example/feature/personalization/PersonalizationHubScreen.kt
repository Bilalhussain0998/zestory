package com.example.feature.personalization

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
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.SyncConflictStrategy

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonalizationHubScreen(
  viewModel: PersonalizationViewModel,
  onNavigateBack: () -> Unit,
  onOpenCookingPrefs: () -> Unit,
  onOpenLanguageRegionUnits: () -> Unit,
  onOpenAccessibility: () -> Unit,
  onOpenNotificationCenter: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var showResetDialog by remember { mutableStateOf(false) }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  val prefs = state.preferences
  val privacy = prefs.privacyAndLearningSettings

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Personalization & Privacy") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("pers_hub_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Overview & Quick Navigation Tiles
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Text("Control Your Experience", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Text(
                text = "Personalization works without requiring an account or live AI credentials. Strict allergies and dietary rules always override inferred trends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = onOpenCookingPrefs,
                  modifier = Modifier.testTag("pers_nav_cooking"),
                ) {
                  Icon(Icons.Outlined.RestaurantMenu, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Cooking & Diet")
                }
                OutlinedButton(
                  onClick = onOpenLanguageRegionUnits,
                  modifier = Modifier.testTag("pers_nav_language_units"),
                ) {
                  Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Language & Units")
                }
                OutlinedButton(
                  onClick = onOpenAccessibility,
                  modifier = Modifier.testTag("pers_nav_accessibility"),
                ) {
                  Icon(Icons.Outlined.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Accessibility")
                }
                OutlinedButton(
                  onClick = onOpenNotificationCenter,
                  modifier = Modifier.testTag("pers_nav_notifications"),
                ) {
                  Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Notifications")
                }
              }
            }
          }
        }

        // Master Personalization & Learning Toggles
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Psychology, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Intelligence & Adaptive Controls", style = MaterialTheme.typography.titleMedium)
              }
              ToggleSettingRow(
                title = "Personalized Recommendations",
                subtitle = "Rank recipes by your tastes, inventory, and seasonal relevance",
                checked = privacy.personalizedRecommendationsEnabled,
                onCheckedChange = { enabled ->
                  viewModel.updatePrivacy { it.copy(personalizedRecommendationsEnabled = enabled) }
                },
                testTag = "pers_toggle_recommendations",
              )
              ToggleSettingRow(
                title = "Behavioral Preference Learning",
                subtitle = "Learn patterns from viewed, saved, and cooked recipes on-device",
                checked = privacy.behavioralLearningEnabled,
                onCheckedChange = { enabled ->
                  viewModel.updatePrivacy { it.copy(behavioralLearningEnabled = enabled) }
                },
                testTag = "pers_toggle_behavioral_learning",
              )
              ToggleSettingRow(
                title = "Adaptive Home Ordering",
                subtitle = "Prioritize urgent expiry and active cooking widgets automatically",
                checked = privacy.adaptiveHomeOrderingEnabled,
                onCheckedChange = { enabled ->
                  viewModel.updatePrivacy { it.copy(adaptiveHomeOrderingEnabled = enabled) }
                },
                testTag = "pers_toggle_adaptive_home",
              )
            }
          }
        }

        // Behavioral Inferred Preferences Inspector (User Inspectable & Editable)
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Learned Preference Insights (${state.inferredPreferences.size})", style = MaterialTheme.typography.titleMedium)
                  Text(
                    text = "Signals recorded: ${state.behavioralSignals.size}. Pin, mute, or delete any pattern.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                if (state.behavioralSignals.isNotEmpty() || state.inferredPreferences.isNotEmpty()) {
                  TextButton(
                    onClick = { viewModel.clearLearningHistory() },
                    modifier = Modifier.testTag("pers_clear_learning_button"),
                  ) {
                    Text("Clear History")
                  }
                }
              }

              if (state.inferredPreferences.isEmpty()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
                  Text(
                    text = "No inferred taste trends stored yet. Browse, save, or cook recipes to see transparent insights here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZestoryForestGreen,
                    modifier = Modifier.padding(12.dp),
                  )
                }
              } else {
                state.inferredPreferences.take(10).forEach { inf ->
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (inf.isSuppressedByUser) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    else ZestoryLeafGreenContainer.copy(alpha = 0.55f),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "${inf.displayLabel} (${inf.domain})",
                          style = MaterialTheme.typography.bodyMedium,
                          fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                          text = buildString {
                            append("Based on ${inf.supportCount} interaction(s)")
                            if (inf.isPinnedByUser) append(" • Pinned")
                            if (inf.isSuppressedByUser) append(" • Muted by you")
                          },
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      IconButton(onClick = { viewModel.toggleInferredPinned(inf.id, !inf.isPinnedByUser) }) {
                        Icon(
                          Icons.Outlined.PushPin,
                          contentDescription = "Pin preference",
                          tint = if (inf.isPinnedByUser) ZestoryForestGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                      TextButton(onClick = { viewModel.toggleInferredSuppressed(inf.id, !inf.isSuppressedByUser) }) {
                        Text(if (inf.isSuppressedByUser) "Unmute" else "Mute")
                      }
                      IconButton(onClick = { viewModel.deleteInferred(inf.id) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete insight", modifier = Modifier.size(18.dp))
                      }
                    }
                  }
                }
              }
            }
          }
        }

        // Privacy, Household Boundaries, Local-First & Sync Conflict Resolution
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Security, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Privacy, Household & Sync Policy", style = MaterialTheme.typography.titleMedium)
              }
              ToggleSettingRow(
                title = "Local-Only Storage Mode",
                subtitle = "Keep all personalization strictly on this device",
                checked = privacy.localOnlyStorageMode,
                onCheckedChange = { local ->
                  viewModel.updatePrivacy { it.copy(localOnlyStorageMode = local, cloudSyncEnabled = !local && it.cloudSyncEnabled) }
                },
                testTag = "pers_toggle_local_only",
              )
              ToggleSettingRow(
                title = "Share Allergies with Household",
                subtitle = "Opt-in safety sharing so shared meals protect members",
                checked = privacy.shareAllergiesWithHousehold,
                onCheckedChange = { share ->
                  viewModel.updatePrivacy { it.copy(shareAllergiesWithHousehold = share) }
                },
                testTag = "pers_toggle_share_allergies",
              )
              ToggleSettingRow(
                title = "Share Cuisine Tastes with Household",
                subtitle = "Personal budgets, private notes & learning signals stay private",
                checked = privacy.shareFlexiblePreferencesWithHousehold,
                onCheckedChange = { share ->
                  viewModel.updatePrivacy { it.copy(shareFlexiblePreferencesWithHousehold = share) }
                },
                testTag = "pers_toggle_share_flexible",
              )
              state.householdSharedView?.let { shared ->
                Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
                  Text(
                    text = "Household Visibility: ${shared.sharedNotice}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
                    modifier = Modifier.padding(10.dp),
                  )
                }
              }

              Text("Multi-Device Conflict Resolution Strategy", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SyncConflictStrategy.entries.forEach { strat ->
                  FilterChip(
                    selected = privacy.conflictStrategy == strat,
                    onClick = { viewModel.updatePrivacy { it.copy(conflictStrategy = strat) } },
                    label = { Text(strat.label) },
                  )
                }
              }

              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                  onClick = { viewModel.exportPreferencesSnapshot() },
                  modifier = Modifier.weight(1f).testTag("pers_export_button"),
                ) {
                  Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Export Snapshot")
                }
                OutlinedButton(
                  onClick = { viewModel.simulateSafeConflictResolution() },
                  modifier = Modifier.weight(1f).testTag("pers_test_conflict_button"),
                ) {
                  Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Verify Sync Safety")
                }
              }

              Button(
                onClick = { showResetDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarningContainer, contentColor = ZestoryWarning),
                modifier = Modifier.fillMaxWidth().testTag("pers_reset_button"),
              ) {
                Text("Reset Personalization Data")
              }
            }
          }
        }

        // Search History & Multimodal Privacy Controls (Phase 11)
        item {
          val searchPriv = prefs.searchPrivacyPreferences
          Card(
            shape = RoundedCornerShape(22.dp),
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
                  Icon(Icons.Outlined.History, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(8.dp))
                  Text("Search & Multimodal Privacy", style = MaterialTheme.typography.titleMedium)
                }
                if (state.searchHistoryCount > 0) {
                  TextButton(
                    onClick = { viewModel.clearSearchHistory() },
                    modifier = Modifier.testTag("pers_clear_search_history_button"),
                  ) {
                    Text("Clear (${state.searchHistoryCount})")
                  }
                }
              }
              Text(
                text = "Local queries are scoped per profile (${prefs.localUserId}). Guest searches remain isolated.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              ToggleSettingRow(
                title = "Pause Search History",
                subtitle = "Stop saving new text, voice, or photo searches locally",
                checked = searchPriv.searchHistoryPaused,
                onCheckedChange = { paused ->
                  viewModel.updateSearchPrivacy { it.copy(searchHistoryPaused = paused) }
                },
                testTag = "pers_toggle_pause_search_history",
              )
              ToggleSettingRow(
                title = "Save Voice Search Transcripts",
                subtitle = "Keep voice transcripts in recent searches for quick replay",
                checked = searchPriv.voiceSearchHistoryEnabled,
                onCheckedChange = { enabled ->
                  viewModel.updateSearchPrivacy { it.copy(voiceSearchHistoryEnabled = enabled) }
                },
                testTag = "pers_toggle_voice_search_history",
              )
              ToggleSettingRow(
                title = "Save Photo Search Cue Queries",
                subtitle = "Photos remain transient; only confirmed ingredient keywords are stored",
                checked = searchPriv.imageSearchHistoryEnabled,
                onCheckedChange = { enabled ->
                  viewModel.updateSearchPrivacy { it.copy(imageSearchHistoryEnabled = enabled) }
                },
                testTag = "pers_toggle_image_search_history",
              )
            }
          }
        }

        state.latestExport?.let { exp ->
          item {
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = ZestoryForestGreenSoft),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Export Ready (${exp.storageModeLabel})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(exp.humanReadableSummary, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }

        if (state.conflictHistory.isNotEmpty()) {
          item {
            Text("Sync Conflict Audit Log", style = MaterialTheme.typography.titleSmall)
          }
          items(state.conflictHistory, key = { it.id }) { conf ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp)) {
                Text("${conf.fieldPath}: ${conf.resolvedSummary}", style = MaterialTheme.typography.labelLarge)
                Text("Local: ${conf.localSummary} vs Remote: ${conf.remoteSummary}", style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      }
    }
  }

  if (showResetDialog) {
    AlertDialog(
      onDismissRequest = { showResetDialog = false },
      title = { Text("Reset Personal Preferences?") },
      text = {
        Text("Choose whether to keep your allergy & strict dietary safety rules intact while resetting preferences and learning history.")
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.resetPersonalPreferences(keepSafetyRules = true)
            showResetDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("pers_confirm_reset_keep_safety"),
        ) { Text("Reset (Keep Safety)") }
      },
      dismissButton = {
        TextButton(
          onClick = {
            viewModel.resetPersonalPreferences(keepSafetyRules = false)
            showResetDialog = false
          },
        ) { Text("Reset Everything", color = Color(0xFFB3261E)) }
      },
    )
  }
}

@Composable
internal fun ToggleSettingRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
      modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
    )
  }
}
