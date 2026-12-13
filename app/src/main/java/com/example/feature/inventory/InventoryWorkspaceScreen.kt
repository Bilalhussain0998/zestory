package com.example.feature.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.material3.Surface
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryWorkspaceScreen(
  viewModel: InventoryViewModel,
  onNavigateBack: () -> Unit,
  onOpenAddInventory: () -> Unit,
  onOpenItemDetail: (String) -> Unit,
  onFindRecipesForIngredient: (String) -> Unit,
  onScheduleUseFirstMeal: () -> Unit = {},
  onOpenHouseholdHub: () -> Unit = {},
  onOpenFoodSafety: (String) -> Unit = {},
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var showBulkDeleteConfirm by remember { mutableStateOf(false) }

  LaunchedEffect(state.statusMessage, state.lastUndoableEvent) {
    val msg = state.statusMessage ?: return@LaunchedEffect
    val hasUndo = state.lastUndoableEvent != null
    val result = snackbarHostState.showSnackbar(
      message = msg,
      actionLabel = if (hasUndo) "Undo" else null,
      duration = SnackbarDuration.Short,
    )
    if (result == SnackbarResult.ActionPerformed && hasUndo) {
      viewModel.undoLastConsumptionEvent()
    }
    viewModel.dismissStatus()
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Kitchen Inventory", style = MaterialTheme.typography.titleLarge)
            Text(
              text = "${state.activeWorkspaceName} • ${if (state.isAdvancedDashboard) "Advanced Dashboard" else "Clean List"}",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("inv_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(onClick = { onOpenFoodSafety("OVERVIEW") }, modifier = Modifier.testTag("inv_food_safety_button")) {
            Icon(Icons.Outlined.HealthAndSafety, contentDescription = "Food Safety & Waste Prevention", tint = ZestoryForestGreen)
          }
          IconButton(onClick = onOpenHouseholdHub, modifier = Modifier.testTag("inv_household_hub_button")) {
            Icon(Icons.Outlined.Groups, contentDescription = "Household Collaboration", tint = ZestoryForestGreen)
          }
          IconButton(
            onClick = { viewModel.toggleDashboardMode() },
            modifier = Modifier.testTag("inv_toggle_dashboard_mode"),
          ) {
            Icon(
              imageVector = if (state.isAdvancedDashboard) Icons.Outlined.ViewAgenda else Icons.Outlined.Dashboard,
              contentDescription = "Toggle Clean List or Advanced Dashboard",
              tint = ZestoryForestGreen,
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
    floatingActionButton = {
      if (state.canEditSharedInventory) {
        FloatingActionButton(
          onClick = onOpenAddInventory,
          containerColor = ZestoryForestGreen,
          contentColor = Color.White,
          modifier = Modifier.testTag("inv_fab_add"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = "Add to Inventory")
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 780.dp)) {
        if (state.availableHouseholds.isNotEmpty()) {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            item {
              FilterChip(
                selected = !state.isSharedWorkspace,
                onClick = { viewModel.switchWorkspace(null) },
                label = { Text("Personal") },
              )
            }
            items(state.availableHouseholds, key = { "inv_ws_${it.id}" }) { hh ->
              FilterChip(
                selected = state.activeWorkspaceId == hh.id,
                onClick = { viewModel.switchWorkspace(hh.id) },
                label = { Text("${hh.avatarEmoji} ${hh.name}") },
              )
            }
          }
        }
        if (state.isSharedWorkspace && !state.canEditSharedInventory) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = ZestoryWarningContainer,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
          ) {
            Text(
              text = "View-only access in ${state.activeWorkspaceName}. Ask an Owner/Admin for Edit Shared Inventory permission.",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryWarning,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        LazyRow(
          contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(InventoryWorkspaceTab.entries, key = { it.name }) { tab ->
            FilterChip(
              selected = state.activeTab == tab,
              onClick = { viewModel.selectTab(tab) },
              label = { Text(tab.label) },
              modifier = Modifier.testTag("inv_tab_${tab.name}"),
            )
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          when (state.activeTab) {
            InventoryWorkspaceTab.STOCK -> InventoryDashboardAndStockTab(
              state = state,
              viewModel = viewModel,
              onOpenItemDetail = onOpenItemDetail,
              onOpenAddInventory = onOpenAddInventory,
              onRequestBulkDelete = { showBulkDeleteConfirm = true },
            )
            InventoryWorkspaceTab.USE_FIRST -> UseFirstTab(
              state = state,
              onOpenItemDetail = onOpenItemDetail,
              onFindRecipesForIngredient = onFindRecipesForIngredient,
              onScheduleUseFirstMeal = onScheduleUseFirstMeal,
              onOpenFoodSafety = onOpenFoodSafety,
            )
            InventoryWorkspaceTab.RESTOCKING -> RestockingTab(state, viewModel)
            InventoryWorkspaceTab.STORAGE -> StorageManagerTab(state, viewModel)
            InventoryWorkspaceTab.RECEIVING -> PurchaseReceivingTab(state, viewModel)
            InventoryWorkspaceTab.ALERTS -> AlertsAndAutomationTab(state, viewModel, onOpenFoodSafety = onOpenFoodSafety)
            InventoryWorkspaceTab.ANALYTICS -> InventoryAnalyticsTab(state)
            InventoryWorkspaceTab.SYNC -> InventorySyncAndBackupTab(state, viewModel)
          }
        }
      }
    }
  }

  if (showBulkDeleteConfirm) {
    AlertDialog(
      onDismissRequest = { showBulkDeleteConfirm = false },
      title = { Text("Delete ${state.selectedItemIds.size} Selected Item(s)?") },
      text = { Text("Deleting selected inventory entries removes their packages from stock.") },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmBulkDelete(); showBulkDeleteConfirm = false },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
          modifier = Modifier.testTag("inv_confirm_bulk_delete"),
        ) { Text("Delete") }
      },
      dismissButton = { TextButton(onClick = { showBulkDeleteConfirm = false }) { Text("Cancel") } },
    )
  }
}
