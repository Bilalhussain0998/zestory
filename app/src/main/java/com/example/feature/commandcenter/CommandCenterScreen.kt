package com.example.feature.commandcenter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.intelligence.CommandSuggestionEngine
import com.example.core.model.CommandInterpretation
import com.example.core.model.CommandRiskLevel
import com.example.core.model.ProactiveSuggestionFrequency
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.SearchResultDomain
import com.example.core.model.UniversalSearchItem
import com.example.core.model.UniversalSearchSort
import com.example.feature.discovery.VoiceSearchModalSheet

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CommandCenterScreen(
  viewModel: CommandCenterViewModel,
  onNavigateBack: () -> Unit,
  onNavigateRoute: (String) -> Unit,
  onOpenWorkflowMonitor: () -> Unit,
  onOpenBackgroundActivity: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  var showVoiceSheet by remember { mutableStateOf(false) }
  var showPrivacyHistorySheet by remember { mutableStateOf(false) }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.consumeStatusMessage()
    }
  }

  LaunchedEffect(state.pendingNavigationRoute) {
    state.pendingNavigationRoute?.let { route ->
      viewModel.consumePendingNavigationRoute()
      onNavigateRoute(route)
    }
  }

  Scaffold(
    containerColor = ZestoryWarmIvory,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Global Command Center", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = "${state.activeWorkspaceName} • Local Search & Workflows",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("command_center_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(onClick = onOpenWorkflowMonitor, modifier = Modifier.testTag("open_workflow_monitor_action")) {
            Box {
              Icon(Icons.Outlined.AccountTree, contentDescription = "Workflow Monitor", tint = ZestoryForestGreen)
              if (state.activeWorkflowCount > 0) {
                Badge(modifier = Modifier.align(Alignment.TopEnd)) {
                  Text("${state.activeWorkflowCount}")
                }
              }
            }
          }
          IconButton(onClick = onOpenBackgroundActivity, modifier = Modifier.testTag("open_bg_activity_action")) {
            Icon(Icons.Outlined.Sync, contentDescription = "Background Activity Center", tint = ZestoryForestGreen)
          }
          IconButton(onClick = { showPrivacyHistorySheet = true }, modifier = Modifier.testTag("open_command_privacy_action")) {
            Icon(Icons.Outlined.History, contentDescription = "Command history and privacy")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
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
          .widthIn(max = 780.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Unified Search + Natural Language Command Input
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = state.query,
              onValueChange = { viewModel.updateQuery(it) },
              placeholder = { Text("Search recipes, stock, or type a command...") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  if (state.query.isNotBlank()) {
                    IconButton(onClick = { viewModel.saveCurrentAsShortcut(state.query) }) {
                      Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save shortcut", tint = ZestoryForestGreen)
                    }
                    IconButton(onClick = { viewModel.updateQuery("") }) {
                      Icon(Icons.Outlined.Clear, contentDescription = "Clear command")
                    }
                  }
                  IconButton(onClick = { showVoiceSheet = true }, modifier = Modifier.testTag("command_voice_button")) {
                    Icon(Icons.Outlined.Mic, contentDescription = "Voice command", tint = ZestoryForestGreen)
                  }
                  IconButton(
                    onClick = { viewModel.submitCommand(context) },
                    modifier = Modifier.testTag("command_submit_button"),
                  ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Run command", tint = ZestoryForestGreen)
                  }
                }
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
              keyboardActions = KeyboardActions(onSend = { viewModel.submitCommand(context) }),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().testTag("command_center_input"),
            )

            Text(
              text = state.searchResult.providerStatusNote,
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        }

        // Command Interpretation & Clarification / Confirmation Card
        state.currentInterpretation?.let { interp ->
          item {
            CommandInterpretationPreviewCard(
              interpretation = interp,
              resolvedParams = state.resolvedClarificationParams,
              onSelectClarification = { k, v -> viewModel.selectClarificationOption(k, v) },
              onRunLowRisk = { viewModel.submitCommand(context) },
              onConfirmAndRun = { runBg -> viewModel.confirmAndRunWorkflow(context, runBg) },
              onOpenMonitor = onOpenWorkflowMonitor,
            )
          }
        }

        // Smart Suggestions & Saved Shortcuts (shown when query is blank or collapsed below preview)
        if (state.shortcutSuggestions.isNotEmpty() && state.query.isBlank()) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Suggested Kitchen Actions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              state.shortcutSuggestions.forEach { sug ->
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.surface,
                  border = BorderStroke(1.dp, ZestoryWarmOutline),
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.applySampleCommand(sug.commandText) }
                    .testTag("shortcut_${sug.id}"),
                ) {
                  Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(8.dp), color = ZestoryLeafGreenContainer) {
                          Text(
                            text = sug.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ZestoryForestGreenDeep,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                          )
                        }
                        Text(sug.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                      }
                      Text(sug.subtitle, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
                    }
                    IconButton(onClick = { viewModel.dismissShortcut(sug.dedupKey) }) {
                      Icon(Icons.Outlined.Close, contentDescription = "Dismiss suggestion", modifier = Modifier.size(18.dp))
                    }
                  }
                }
              }
            }
          }
        }

        // Natural Language Sample Command Chips
        if (state.query.isBlank()) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Try Natural-Language Commands", style = MaterialTheme.typography.labelLarge, color = ZestoryMutedText)
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CommandSuggestionEngine.exampleCommands.forEach { sample ->
                  AssistChip(
                    onClick = { viewModel.applySampleCommand(sample) },
                    label = { Text(sample, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  )
                }
              }
            }
          }
        }

        // Saved Shortcuts
        if (state.savedSearches.isNotEmpty() && state.query.isBlank()) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Saved Shortcuts", style = MaterialTheme.typography.labelLarge, color = ZestoryMutedText)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.savedSearches.forEach { saved ->
                  FilterChip(
                    selected = false,
                    onClick = { viewModel.applySampleCommand(saved.queryText) },
                    label = { Text(saved.label) },
                    trailingIcon = {
                      Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Delete saved shortcut",
                        modifier = Modifier.size(14.dp).clickable { viewModel.deleteSavedSearch(saved.id) },
                      )
                    },
                  )
                }
              }
            }
          }
        }

        // Domain Filter Chips & Sort Controls
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = state.filter.selectedDomains.isEmpty(),
                onClick = { viewModel.setDomainFilter(null) },
                label = { Text("All (${state.searchResult.totalCount})") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ZestoryLeafGreenContainer),
              )
              SearchResultDomain.entries.forEach { domain ->
                val count = state.searchResult.resultsByDomain[domain]?.size ?: 0
                if (count > 0 || domain in state.filter.selectedDomains) {
                  FilterChip(
                    selected = domain in state.filter.selectedDomains,
                    onClick = { viewModel.setDomainFilter(domain) },
                    label = { Text("${domain.label} ($count)") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ZestoryLeafGreenContainer),
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              UniversalSearchSort.entries.forEach { sort ->
                FilterChip(
                  selected = state.filter.sortOption == sort,
                  onClick = { viewModel.setSortOption(sort) },
                  label = { Text("Sort: ${sort.label}") },
                )
              }
              FilterChip(
                selected = state.filter.expiringOnly,
                onClick = { viewModel.toggleExpiringOnly() },
                label = { Text("Expiring Only") },
              )
            }
          }
        }

        // Grouped Universal Results
        if (state.searchResult.flatRankedResults.isEmpty()) {
          item {
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("No matching items found", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                  text = "Try broader keywords, clear domain filters, or inspect Kitchen Inventory & Recipes.",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryMutedText,
                )
              }
            }
          }
        } else {
          state.searchResult.resultsByDomain.forEach { (domain, list) ->
            item(key = "header_${domain.name}") {
              Text(
                text = "${domain.label} (${list.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = ZestoryForestGreenDeep,
              )
            }
            items(list.take(6), key = { it.id }) { item ->
              UniversalSearchResultCard(
                item = item,
                onNavigateRoute = onNavigateRoute,
                onContextualAction = { act ->
                  viewModel.executeContextualAction(act, onNavigateRoute)
                },
              )
            }
          }
        }
      }
    }
  }

  if (showVoiceSheet) {
    VoiceSearchModalSheet(
      initialQuery = state.query,
      languageCode = state.languageCode,
      onApplyTranscript = { transcript ->
        viewModel.applySampleCommand(transcript)
      },
      onDismiss = { showVoiceSheet = false },
    )
  }

  if (showPrivacyHistorySheet) {
    CommandPrivacyAndHistorySheet(
      history = state.commandHistory,
      privacy = state.privacyPreferences,
      onUpdatePrivacy = { fn -> viewModel.updateSearchPrivacy(fn) },
      onSetFrequency = { freq -> viewModel.setSuggestionFrequency(freq) },
      onSelectHistory = { cmd -> viewModel.applySampleCommand(cmd) },
      onDeleteHistory = { id -> viewModel.deleteHistoryEntry(id) },
      onClearHistory = { viewModel.clearCommandHistory() },
      onResetDismissed = { viewModel.resetDismissedShortcuts() },
      onDismiss = { showPrivacyHistorySheet = false },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommandInterpretationPreviewCard(
  interpretation: CommandInterpretation,
  resolvedParams: Map<String, String>,
  onSelectClarification: (String, String) -> Unit,
  onRunLowRisk: () -> Unit,
  onConfirmAndRun: (Boolean) -> Unit,
  onOpenMonitor: () -> Unit,
) {
  val riskBg = when (interpretation.riskLevel) {
    CommandRiskLevel.LOW -> ZestoryForestGreenSoft
    CommandRiskLevel.MEDIUM -> ZestoryLeafGreenContainer
    CommandRiskLevel.HIGH -> ZestoryWarningContainer
  }
  val riskText = when (interpretation.riskLevel) {
    CommandRiskLevel.HIGH -> ZestoryWarning
    else -> ZestoryForestGreenDeep
  }

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.2.dp, ZestoryForestGreen.copy(alpha = 0.4f)),
    modifier = Modifier.fillMaxWidth().testTag("command_preview_card"),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(interpretation.domain.label, style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreen)
        Surface(shape = RoundedCornerShape(50), color = riskBg) {
          Text(
            text = interpretation.riskLevel.label,
            style = MaterialTheme.typography.labelSmall,
            color = riskText,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Text(interpretation.targetSummary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      Text(interpretation.actionDescription, style = MaterialTheme.typography.bodySmall, color = ZestoryCharcoal)

      if (!interpretation.permissionAllowed) {
        Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
          Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              text = interpretation.permissionBlockReason ?: "Blocked by household permission rules.",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryWarning,
            )
          }
        }
      }

      interpretation.duplicateWarning?.let { dup ->
        Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer.copy(alpha = 0.7f)) {
          Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(dup, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
          }
        }
      }

      // Context-aware clarification questions when parameters are missing
      interpretation.missingParameters.forEach { q ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(q.prompt, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ZestoryForestGreenDeep)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            q.options.forEach { opt ->
              val selected = resolvedParams[q.parameterKey] == opt.value
              FilterChip(
                selected = selected,
                onClick = { onSelectClarification(q.parameterKey, opt.value) },
                label = {
                  Text(if (opt.detail != null) "${opt.label} (${opt.detail})" else opt.label)
                },
              )
            }
          }
        }
      }

      Text(
        text = "${interpretation.truthDistinctionLabel} • ${interpretation.expectedResultSummary}",
        style = MaterialTheme.typography.labelSmall,
        color = ZestoryMutedText,
      )

      if (interpretation.permissionAllowed && interpretation.missingParameters.isEmpty()) {
        if (interpretation.workflowRequest != null && interpretation.riskLevel != CommandRiskLevel.LOW) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = { onConfirmAndRun(false) },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier.weight(1f).testTag("command_confirm_run_button"),
            ) {
              Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Confirm & Run")
            }
            OutlinedButton(
              onClick = { onConfirmAndRun(true) },
              modifier = Modifier.testTag("command_run_background_button"),
            ) {
              Text("Run in Background")
            }
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = onRunLowRisk,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier.weight(1f).testTag("command_execute_low_risk_button"),
            ) {
              Text(if (interpretation.navigationRoute != null) "Open / Run" else "Run Command")
            }
            OutlinedButton(onClick = onOpenMonitor) {
              Text("Monitor")
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UniversalSearchResultCard(
  item: UniversalSearchItem,
  onNavigateRoute: (String) -> Unit,
  onContextualAction: (com.example.core.model.SearchContextualAction) -> Unit,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ZestoryWarmOutline),
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onNavigateRoute(item.targetRoute) },
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = item.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
          Text(
            text = item.badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryForestGreenDeep,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }
      Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = ZestoryCharcoal)
      if (item.matchReasons.isNotEmpty()) {
        Text(
          text = "${item.truthLabel} • ${item.matchReasons.joinToString(" • ")}",
          style = MaterialTheme.typography.labelSmall,
          color = ZestoryMutedText,
        )
      }
      if (item.contextualActions.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          item.contextualActions.forEach { act ->
            OutlinedButton(
              onClick = { onContextualAction(act) },
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Text(act.label, style = MaterialTheme.typography.labelMedium)
              if (act.actionType == com.example.core.model.ContextualActionType.OPEN_ROUTE) {
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CommandPrivacyAndHistorySheet(
  history: List<com.example.core.model.CommandHistoryRecord>,
  privacy: SearchPrivacyPreferences,
  onUpdatePrivacy: ((SearchPrivacyPreferences) -> SearchPrivacyPreferences) -> Unit,
  onSetFrequency: (ProactiveSuggestionFrequency) -> Unit,
  onSelectHistory: (String) -> Unit,
  onDeleteHistory: (String) -> Unit,
  onClearHistory: () -> Unit,
  onResetDismissed: () -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = ZestoryForestGreen)
          Spacer(Modifier.width(8.dp))
          Text("Command Privacy & History", style = MaterialTheme.typography.titleLarge)
        }
        if (history.isNotEmpty()) {
          TextButton(onClick = onClearHistory) { Text("Clear History") }
        }
      }

      PrivacySwitchRow("Local-only search mode (no cloud calls)", privacy.localOnlySearchMode) { checked ->
        onUpdatePrivacy { it.copy(localOnlySearchMode = checked) }
      }
      PrivacySwitchRow("AI-assisted command interpretation (when configured)", privacy.aiAssistedSearchEnabled) { checked ->
        onUpdatePrivacy { it.copy(aiAssistedSearchEnabled = checked) }
      }
      PrivacySwitchRow("Save command execution history", privacy.commandHistoryEnabled) { checked ->
        onUpdatePrivacy { it.copy(commandHistoryEnabled = checked) }
      }
      PrivacySwitchRow("Save voice command transcripts", privacy.voiceSearchHistoryEnabled) { checked ->
        onUpdatePrivacy { it.copy(voiceSearchHistoryEnabled = checked) }
      }

      Text("Proactive Suggestion Frequency", style = MaterialTheme.typography.labelLarge)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ProactiveSuggestionFrequency.entries.forEach { freq ->
          FilterChip(
            selected = privacy.proactiveSuggestionFrequency == freq,
            onClick = { onSetFrequency(freq) },
            label = { Text(freq.label) },
          )
        }
      }

      TextButton(onClick = onResetDismissed) { Text("Restore dismissed smart shortcuts") }

      if (history.isNotEmpty()) {
        Text("Recent Commands (${history.size})", style = MaterialTheme.typography.labelLarge)
        history.take(5).forEach { entry ->
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = ZestoryForestGreenSoft,
            modifier = Modifier.fillMaxWidth().clickable {
              onSelectHistory(entry.commandText)
              onDismiss()
            },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(entry.commandText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("${entry.domainName} • ${entry.statusLabel}", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
              }
              IconButton(onClick = { onDeleteHistory(entry.id) }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete history entry", modifier = Modifier.size(18.dp))
              }
            }
          }
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
private fun PrivacySwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
    )
  }
}
