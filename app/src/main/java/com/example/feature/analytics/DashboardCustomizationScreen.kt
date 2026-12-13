package com.example.feature.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.Restore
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.model.DashboardStagePreset
import com.example.core.model.DashboardWidgetConfig
import com.example.core.model.DashboardWidgetSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardCustomizationScreen(
  viewModel: KitchenAnalyticsViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val layout = state.dashboardLayout
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  Scaffold(
    containerColor = ZestoryWarmIvory,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Personalize Dashboard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = "${state.activeHousehold?.name ?: "Personal Kitchen"} • ${layout?.syncStatus?.label ?: "Local Only"}",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("customize_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
      )
    },
  ) { innerPadding ->
    val widgets = layout?.widgets.orEmpty().sortedBy { it.orderIndex }

    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Surface(
          color = ZestoryForestGreenSoft,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Workspace & Sync Status", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ZestoryForestGreen)
            Text(
              text = "Personal and household dashboards store independent configurations in Room (${layout?.syncStatus?.label ?: "Local Only"}). Cloud layout sync activates once backend sync is deployed.",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryCharcoal,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { viewModel.restorePreviousLayout() },
                enabled = layout?.previousWidgets != null,
                modifier = Modifier.testTag("restore_previous_layout_button"),
              ) {
                Icon(Icons.Outlined.Restore, contentDescription = null)
                Spacer(Modifier.padding(2.dp))
                Text("Restore Previous")
              }
              OutlinedButton(
                onClick = { viewModel.resetDefaultLayout() },
                modifier = Modifier.testTag("reset_default_layout_button"),
              ) {
                Text("Reset Default")
              }
            }
          }
        }
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Kitchen Stage Presets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DashboardStagePreset.entries.forEach { preset ->
              FilterChip(
                selected = layout?.presetUsed == preset,
                onClick = { viewModel.applyStagePreset(preset) },
                label = { Text(preset.label) },
                modifier = Modifier.testTag("preset_chip_${preset.name.lowercase()}"),
              )
            }
          }
          layout?.presetUsed?.let {
            Text(it.description, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
          }
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Widget Library (${widgets.count { it.isVisible }}/${widgets.size} shown)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          OutlinedButton(onClick = { viewModel.resetDismissedInsights() }) {
            Text("Unhide Insights")
          }
        }
      }

      itemsIndexed(widgets, key = { _, w -> w.widgetType.name }) { idx, cfg ->
        WidgetCustomizeRow(
          config = cfg,
          canMoveUp = idx > 0,
          canMoveDown = idx < widgets.lastIndex,
          onToggleVisible = { viewModel.toggleWidgetVisibility(cfg.widgetType) },
          onMoveUp = { viewModel.moveWidget(cfg.widgetType, -1) },
          onMoveDown = { viewModel.moveWidget(cfg.widgetType, +1) },
          onSelectSize = { size -> viewModel.updateWidgetOptions(cfg.widgetType, size = size) },
          onSelectCount = { count -> viewModel.updateWidgetOptions(cfg.widgetType, maxItems = count) },
          onToggleChart = { viewModel.updateWidgetOptions(cfg.widgetType, showChart = !cfg.showChartOrSparkline) },
        )
      }
    }
  }
}

@Composable
private fun WidgetCustomizeRow(
  config: DashboardWidgetConfig,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onToggleVisible: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onSelectSize: (DashboardWidgetSize) -> Unit,
  onSelectCount: (Int) -> Unit,
  onToggleChart: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("widget_config_${config.widgetType.name.lowercase()}"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(config.widgetType.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text("${config.widgetType.categoryLabel} • ${config.widgetType.subtitle}", style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onMoveUp, enabled = canMoveUp) {
            Icon(Icons.Default.ArrowUpward, contentDescription = "Move ${config.widgetType.title} up")
          }
          IconButton(onClick = onMoveDown, enabled = canMoveDown) {
            Icon(Icons.Default.ArrowDownward, contentDescription = "Move ${config.widgetType.title} down")
          }
          Switch(
            checked = config.isVisible,
            onCheckedChange = { onToggleVisible() },
            modifier = Modifier.testTag("widget_switch_${config.widgetType.name.lowercase()}"),
          )
        }
      }

      if (config.isVisible) {
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          DashboardWidgetSize.entries.forEach { size ->
            FilterChip(
              selected = config.size == size,
              onClick = { onSelectSize(size) },
              label = { Text(size.label) },
            )
          }
          listOf(2, 3, 5).forEach { cnt ->
            FilterChip(
              selected = config.maxItemsToShow == cnt,
              onClick = { onSelectCount(cnt) },
              label = { Text("$cnt items") },
            )
          }
          FilterChip(
            selected = config.showChartOrSparkline,
            onClick = onToggleChart,
            label = { Text("Charts") },
          )
        }
      }
    }
  }
}
