package com.example.feature.inventory

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.InventorySortOption
import com.example.core.model.StorageLocation

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InventoryDashboardAndStockTab(
  state: InventoryWorkspaceUiState,
  viewModel: InventoryViewModel,
  onOpenItemDetail: (String) -> Unit,
  onOpenAddInventory: () -> Unit,
  onRequestBulkDelete: () -> Unit,
) {
  var showSaveViewDialog by remember { mutableStateOf(false) }
  var showBulkCategoryDialog by remember { mutableStateOf(false) }
  var showBulkStorageDialog by remember { mutableStateOf(false) }
  var consumeTargetItem by remember { mutableStateOf<InventoryItem?>(null) }

  val storageMap = remember(state.storageLocations) { state.storageLocations.associateBy { it.id } }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Overview Summary (always visible; expanded widgets in Advanced Dashboard mode)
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
            Column(modifier = Modifier.weight(1f)) {
              Text("Inventory Health", style = MaterialTheme.typography.titleMedium)
              Text(state.healthSummary, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen)
            }
            OutlinedButton(onClick = { viewModel.toggleSelectionMode() }, modifier = Modifier.testTag("inv_bulk_mode_button")) {
              Text(if (state.selectionMode) "Done" else "Bulk Select")
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OverviewStatChip("Total", "${state.totalActiveIngredients}", Modifier.weight(1f))
            OverviewStatChip("Expiring", "${state.approachingExpiryItems.size}", Modifier.weight(1f), warn = state.approachingExpiryItems.isNotEmpty())
            OverviewStatChip("Low Stock", "${state.lowStockItems.size}", Modifier.weight(1f))
            OverviewStatChip("Restock", "${state.restockingSuggestions.size}", Modifier.weight(1f))
          }

          ZestoryCollapsibleSection(visible = state.isAdvancedDashboard) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              HorizontalDividerSpacing()
              Text("Storage Distribution", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.storageOverview.forEach { entry ->
                  Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
                    Text(
                      text = "${entry.location.name}: ${entry.activeBatchCount}",
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreen,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                  }
                }
              }
              if (state.recentlyAddedItems.isNotEmpty()) {
                Text("Recently Added", style = MaterialTheme.typography.labelLarge)
                Text(
                  text = state.recentlyAddedItems.joinToString(", ") { it.displayName },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (state.recentlyConsumedEvents.isNotEmpty()) {
                Text("Recently Consumed", style = MaterialTheme.typography.labelLarge)
                state.recentlyConsumedEvents.take(3).forEach { evt ->
                  Text(
                    text = "• ${evt.itemDisplayName}: ${evt.eventType.label} (${evt.quantityDelta?.let { InventoryUnitAggregator.formatDecimal(it) } ?: ""} ${evt.unit})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Bulk Action Bar
    item(key = "inv_bulk_action_bar") {
      ZestoryCollapsibleSection(visible = state.selectionMode) {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = ZestoryLeafGreenContainer),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${state.selectedItemIds.size} item(s) selected", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreen)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(onClick = { showBulkCategoryDialog = true }) { Text("Category") }
              OutlinedButton(onClick = { showBulkStorageDialog = true }) { Text("Move Storage") }
              OutlinedButton(onClick = { viewModel.bulkSetArchived(!state.filter.includeArchived) }) {
                Text(if (state.filter.includeArchived) "Restore" else "Archive")
              }
              OutlinedButton(onClick = onRequestBulkDelete) { Text("Delete") }
              state.lastBulkSummary?.takeIf { it.previousSnapshots.isNotEmpty() }?.let {
                TextButton(onClick = { viewModel.undoLastBulkOperation() }) { Text("Undo Bulk") }
              }
            }
          }
        }
      }
    }

    // Search, Saved Views, Filters & Sort
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          OutlinedTextField(
            value = state.filter.searchQuery,
            onValueChange = { viewModel.updateSearchQuery(it) },
            placeholder = { Text("Search name, brand, tag, or batch...") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
              if (state.filter.searchQuery.isNotBlank()) {
                IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                  Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                }
              }
            },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("inv_search_input"),
          )
          IconButton(onClick = { showSaveViewDialog = true }, modifier = Modifier.testTag("inv_save_view_button")) {
            Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save current view", tint = ZestoryForestGreen)
          }
        }

        if (state.savedViews.isNotEmpty()) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.savedViews, key = { it.id }) { view ->
              FilterChip(
                selected = false,
                onClick = { viewModel.applySavedView(view) },
                label = { Text("★ ${view.name}") },
                trailingIcon = {
                  Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Delete view",
                    modifier = Modifier.size(14.dp).clickable { viewModel.deleteSavedView(view.id) },
                  )
                },
              )
            }
          }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          item {
            FilterChip(
              selected = state.filter.lowStockOnly,
              onClick = { viewModel.toggleLowStockFilter() },
              label = { Text("Low Stock") },
            )
          }
          item {
            FilterChip(
              selected = state.filter.openedOnly != null,
              onClick = { viewModel.cycleOpenedFilter() },
              label = {
                Text(
                  when (state.filter.openedOnly) {
                    true -> "Opened"
                    false -> "Unopened"
                    null -> "Open/Sealed"
                  },
                )
              },
            )
          }
          item {
            FilterChip(
              selected = state.filter.freshnessStatus == InventoryFreshnessStatus.USE_SOON,
              onClick = { viewModel.selectFreshnessFilter(InventoryFreshnessStatus.USE_SOON) },
              label = { Text("Use Soon") },
            )
          }
          item {
            FilterChip(
              selected = state.filter.includeArchived,
              onClick = { viewModel.toggleIncludeArchived() },
              label = { Text("Archived") },
            )
          }
          items(state.storageLocations, key = { "f_${it.id}" }) { loc ->
            FilterChip(
              selected = state.filter.storageLocationId == loc.id,
              onClick = { viewModel.selectStorageFilter(loc.id) },
              label = { Text(loc.name) },
            )
          }
          items(InventoryCategory.entries.take(8), key = { "c_${it.name}" }) { cat ->
            FilterChip(
              selected = state.filter.category == cat,
              onClick = { viewModel.selectCategoryFilter(cat) },
              label = { Text(cat.label) },
            )
          }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(InventorySortOption.entries, key = { it.name }) { opt ->
            FilterChip(
              selected = state.filter.sortOption == opt,
              onClick = { viewModel.updateSort(opt) },
              label = { Text("Sort: ${opt.label}") },
            )
          }
        }
      }
    }

    if (state.items.isEmpty()) {
      item {
        Card(
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(36.dp))
            Text("No matching inventory items", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Add ingredients manually, scan barcodes/labels, or clear active filters.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(onClick = { viewModel.clearFilters() }) { Text("Clear Filters") }
              Button(
                onClick = onOpenAddInventory,
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              ) { Text("Add Stock") }
            }
          }
        }
      }
    } else {
      items(state.items, key = { it.id }) { item ->
        InventoryStockRowCard(
          item = item,
          storageMap = storageMap,
          selectionMode = state.selectionMode,
          isSelected = item.id in state.selectedItemIds,
          onToggleSelect = { viewModel.toggleItemSelection(item.id) },
          onOpenDetail = { onOpenItemDetail(item.id) },
          onQuickConsume = { consumeTargetItem = item },
          modifier = Modifier.animateItem(),
        )
      }
    }
  }

  if (showSaveViewDialog) {
    var viewName by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showSaveViewDialog = false },
      title = { Text("Save Filter View") },
      text = {
        OutlinedTextField(
          value = viewName,
          onValueChange = { viewName = it },
          label = { Text("View Name") },
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.saveCurrentFilterView(viewName); showSaveViewDialog = false },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showSaveViewDialog = false }) { Text("Cancel") } },
    )
  }

  if (showBulkCategoryDialog) {
    AlertDialog(
      onDismissRequest = { showBulkCategoryDialog = false },
      title = { Text("Bulk Change Category") },
      text = {
        LazyColumn(modifier = Modifier.height(260.dp)) {
          items(InventoryCategory.entries, key = { "bulk_cat_${it.name}" }) { cat ->
            TextButton(
              onClick = { viewModel.bulkUpdateCategory(cat); showBulkCategoryDialog = false },
              modifier = Modifier.fillMaxWidth(),
            ) { Text(cat.label) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showBulkCategoryDialog = false }) { Text("Close") } },
    )
  }

  if (showBulkStorageDialog) {
    AlertDialog(
      onDismissRequest = { showBulkStorageDialog = false },
      title = { Text("Bulk Move Storage") },
      text = {
        LazyColumn(modifier = Modifier.height(220.dp)) {
          items(state.storageLocations, key = { "bulk_loc_${it.id}" }) { loc ->
            TextButton(
              onClick = { viewModel.bulkMoveStorage(loc.id); showBulkStorageDialog = false },
              modifier = Modifier.fillMaxWidth(),
            ) { Text(loc.name) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showBulkStorageDialog = false }) { Text("Close") } },
    )
  }

  consumeTargetItem?.let { item ->
    var qtyText by remember(item.id) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { consumeTargetItem = null },
      title = { Text("Log Usage: ${item.displayName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val firstBatch = item.activeBatches.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }.firstOrNull()
          Text(
            text = "Current total: ${InventoryUnitAggregator.aggregateItemStock(item).displaySummary}",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = qtyText,
            onValueChange = { qtyText = it },
            label = { Text("Amount used (${firstBatch?.unit ?: "optional"})") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val firstBatch = item.activeBatches.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }.firstOrNull()
            viewModel.quickConsumeItem(item, firstBatch?.id, qtyText.toDoubleOrNull(), InventoryEventType.MANUAL_CONSUMPTION)
            consumeTargetItem = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Record Used") }
      },
      dismissButton = {
        TextButton(
          onClick = {
            val firstBatch = item.activeBatches.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }.firstOrNull()
            viewModel.quickConsumeItem(item, firstBatch?.id, qtyText.toDoubleOrNull(), InventoryEventType.SPOILAGE_DISCARD)
            consumeTargetItem = null
          },
        ) { Text("Mark Spoiled") }
      },
    )
  }
}

@Composable
private fun OverviewStatChip(label: String, value: String, modifier: Modifier = Modifier, warn: Boolean = false) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (warn) ZestoryWarningContainer else ZestoryForestGreenSoft,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(value, style = MaterialTheme.typography.titleMedium, color = if (warn) ZestoryWarning else ZestoryForestGreen)
      Text(label, style = MaterialTheme.typography.labelSmall, color = if (warn) ZestoryWarning else MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun HorizontalDividerSpacing() {
  Spacer(Modifier.height(4.dp))
}

@Composable
private fun InventoryStockRowCard(
  item: InventoryItem,
  storageMap: Map<String, StorageLocation>,
  selectionMode: Boolean,
  isSelected: Boolean,
  onToggleSelect: () -> Unit,
  onOpenDetail: () -> Unit,
  onQuickConsume: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val agg = remember(item) { InventoryUnitAggregator.aggregateItemStock(item) }
  val lowStock = remember(item) { InventoryUnitAggregator.isLowStock(item) }
  val worstFreshness = remember(item) {
    item.activeBatches.map { FreshnessIntelligence.evaluateBatchStatus(it) }.firstOrNull { it.isWarningOrCritical }
  }
  val storageName = storageMap[item.primaryStorageId]?.name ?: "Pantry"
  val motion = LocalZestoryMotionConfig.current
  val rowInteraction = remember { MutableInteractionSource() }
  val borderColor by animateColorAsState(
    targetValue = if (selectionMode && isSelected) ZestoryForestGreen else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    animationSpec = motion.shortTween(),
    label = "invCardBorder_${item.id}",
  )

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(if (selectionMode && isSelected) 1.5.dp else 1.dp, borderColor),
    modifier = modifier
      .fillMaxWidth()
      .zestoryPressScale(rowInteraction)
      .clickable(
        interactionSource = rowInteraction,
        indication = androidx.compose.material3.ripple(),
      ) { if (selectionMode) onToggleSelect() else onOpenDetail() }
      .testTag("inv_item_card_${item.id}"),
  ) {
    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
      if (selectionMode) {
        Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect() })
        Spacer(Modifier.width(6.dp))
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(item.displayName, style = MaterialTheme.typography.titleMedium)
          if (item.activeBatches.size > 1) {
            Surface(shape = RoundedCornerShape(50), color = ZestoryForestGreenSoft) {
              Text(
                text = "${item.activeBatches.size} pkgs",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreen,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
        Text(
          text = buildString {
            append("${agg.displaySummary} • $storageName • ${item.category.label}")
            if (item.workspaceId != null && !item.lastModifiedByName.isNullOrBlank()) {
              append(" • Updated by ${item.lastModifiedByName}")
            }
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (lowStock || worstFreshness != null || item.workspaceId != null) {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.workspaceId != null) {
              Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
                Text(
                  text = item.syncState.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryForestGreen,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
            worstFreshness?.let { st ->
              Surface(shape = RoundedCornerShape(8.dp), color = ZestoryWarningContainer) {
                Text(
                  text = st.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryWarning,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
            if (lowStock) {
              Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
                Text(
                  text = "Low Stock",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryForestGreen,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          }
        }
      }
      if (!selectionMode) {
        IconButton(onClick = onQuickConsume, modifier = Modifier.testTag("inv_quick_consume_${item.id}")) {
          Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "Log consumption", tint = ZestoryForestGreen)
        }
      }
    }
  }
}
