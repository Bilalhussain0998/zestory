package com.example.feature.household

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Key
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.model.HouseholdMember

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdWorkspaceScreen(
  viewModel: HouseholdViewModel,
  onNavigateBack: () -> Unit,
  onOpenInventory: () -> Unit,
  onOpenShopping: () -> Unit,
  onOpenPlanning: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var showCreateDialog by remember { mutableStateOf(false) }
  var showJoinDialog by remember { mutableStateOf(false) }
  var showInviteDialog by remember { mutableStateOf(false) }
  var showSettingsDialog by remember { mutableStateOf(false) }
  var showDeleteDialog by remember { mutableStateOf(false) }
  var showNotifPrefsDialog by remember { mutableStateOf(false) }
  var editingMember by remember { mutableStateOf<HouseholdMember?>(null) }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Household Collaboration", style = MaterialTheme.typography.titleLarge)
            Text(
              text = state.selectedHousehold?.let { "${it.avatarEmoji} ${it.name}" } ?: "Personal Kitchen Only",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("hh_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          TextButton(onClick = { showJoinDialog = true }, modifier = Modifier.testTag("hh_join_action")) {
            Text("Join")
          }
          TextButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("hh_create_action")) {
            Text("New")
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
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 780.dp)) {
        if (state.joinedHouseholds.isEmpty()) {
          HouseholdEmptyOnboardingCard(
            pendingIncomingInvitesCount = state.pendingIncomingInvitations.size,
            onCreate = { showCreateDialog = true },
            onJoin = { showJoinDialog = true },
          )
        } else {
          if (state.joinedHouseholds.size > 1) {
            LazyRow(
              contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(state.joinedHouseholds, key = { it.id }) { hh ->
                FilterChip(
                  selected = state.selectedHousehold?.id == hh.id,
                  onClick = { viewModel.selectHousehold(hh.id) },
                  label = { Text("${hh.avatarEmoji} ${hh.name}") },
                )
              }
            }
          }

          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(HouseholdWorkspaceTab.entries, key = { it.name }) { tab ->
              FilterChip(
                selected = state.activeTab == tab,
                onClick = { viewModel.selectTab(tab) },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("hh_tab_${tab.name}"),
              )
            }
          }

          val activeHh = state.selectedHousehold
          if (activeHh != null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              when (state.activeTab) {
                HouseholdWorkspaceTab.OVERVIEW -> HouseholdOverviewTab(
                  state = state,
                  household = activeHh,
                  viewModel = viewModel,
                  onOpenSettings = { showSettingsDialog = true },
                  onOpenDeleteConfirm = { showDeleteDialog = true },
                  onOpenInventory = onOpenInventory,
                  onOpenShopping = onOpenShopping,
                  onOpenPlanning = onOpenPlanning,
                )
                HouseholdWorkspaceTab.MEMBERS -> HouseholdMembersTab(
                  state = state,
                  household = activeHh,
                  viewModel = viewModel,
                  onOpenCreateInvite = { showInviteDialog = true },
                  onEditMember = { editingMember = it },
                )
                HouseholdWorkspaceTab.ACTIVITY -> HouseholdActivityAndAlertsTab(
                  state = state,
                  viewModel = viewModel,
                  onOpenNotifPrefs = { showNotifPrefsDialog = true },
                )
                HouseholdWorkspaceTab.TASKS -> HouseholdTasksTab(
                  state = state,
                  viewModel = viewModel,
                )
                HouseholdWorkspaceTab.SMART_SYNC -> HouseholdSmartAndSyncTab(
                  state = state,
                  viewModel = viewModel,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    CreateHouseholdDialog(
      onDismiss = { showCreateDialog = false },
      onCreate = { n, d, e, srv, share -> viewModel.createHousehold(n, d, e, srv, share) },
    )
  }

  if (showJoinDialog) {
    JoinHouseholdDialog(
      onDismiss = { showJoinDialog = false },
      onJoin = { code -> viewModel.joinByInviteCode(code) },
    )
  }

  if (showInviteDialog) {
    CreateInviteDialog(
      onDismiss = { showInviteDialog = false },
      onCreateInvite = { email, role, ch -> viewModel.createInvitation(email, role, ch) },
    )
  }

  val selectedHousehold = state.selectedHousehold
  if (showSettingsDialog && selectedHousehold != null) {
    HouseholdSettingsDialog(
      household = selectedHousehold,
      onDismiss = { showSettingsDialog = false },
      onSave = { n, d, e, srv, allergy, inv, app ->
        viewModel.updateHouseholdSettings(n, d, e, srv, allergy, inv, app)
      },
    )
  }

  if (showDeleteDialog && selectedHousehold != null) {
    DeleteHouseholdConfirmDialog(
      household = selectedHousehold,
      onDismiss = { showDeleteDialog = false },
      onConfirmDelete = { typed -> viewModel.deleteSelectedHousehold(typed) },
    )
  }

  if (showNotifPrefsDialog) {
    NotificationPrefsDialog(
      prefs = state.preferences.householdNotificationPrefs,
      onDismiss = { showNotifPrefsDialog = false },
      onUpdate = { transform -> viewModel.updateNotificationPrefs(transform) },
    )
  }

  editingMember?.let { member ->
    EditMemberPermissionsDialog(
      member = member,
      onDismiss = { editingMember = null },
      onSave = { role, granted, revoked -> viewModel.updateMemberRoleAndOverrides(member.id, role, granted, revoked) },
    )
  }

  state.migrationPreview?.let { preview ->
    GuestMigrationDialog(
      preview = preview,
      onToggleCandidate = { viewModel.toggleMigrationCandidate(it) },
      onConfirm = { viewModel.executeMigration() },
      onDismiss = { viewModel.dismissMigrationPreview() },
    )
  }

  state.exportedJson?.let { json ->
    AlertDialog(
      onDismissRequest = { viewModel.dismissExportedJson() },
      title = { Text("Household Data Export (JSON)") },
      text = {
        Box(modifier = Modifier.fillMaxWidth().height(260.dp).verticalScroll(rememberScrollState())) {
          Text(json, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = { TextButton(onClick = { viewModel.dismissExportedJson() }) { Text("Close") } },
    )
  }
}

@Composable
private fun HouseholdEmptyOnboardingCard(
  pendingIncomingInvitesCount: Int,
  onCreate: () -> Unit,
  onJoin: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth().padding(20.dp),
  ) {
    Column(modifier = Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Icon(Icons.Outlined.Groups, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(44.dp))
      Text("Collaborate in Shared Kitchens", style = MaterialTheme.typography.titleLarge)
      Text(
        text = "Create a household to share inventory, shopping lists, meal plans, and tasks with clear roles—while keeping your Personal Kitchen private.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (pendingIncomingInvitesCount > 0) {
        Text(
          text = "$pendingIncomingInvitesCount pending invitation(s) available to accept by code.",
          style = MaterialTheme.typography.labelLarge,
          color = ZestoryForestGreen,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
          onClick = onCreate,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          modifier = Modifier.weight(1f).testTag("hh_empty_create_button"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Create")
        }
        OutlinedButton(
          onClick = onJoin,
          modifier = Modifier.weight(1f).testTag("hh_empty_join_button"),
        ) {
          Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Join Code")
        }
      }
    }
  }
}
