package com.example.feature.analytics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.components.MetricTransparencyDialog
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.intelligence.ReportExportFormat
import com.example.core.model.AnalyticsReportScope
import com.example.core.model.AnalyticsTimeRangePreset
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryInputSource
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealType
import com.example.core.model.TransparentMetric
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenAnalyticsScreen(
  viewModel: KitchenAnalyticsViewModel,
  onNavigateBack: () -> Unit,
  onOpenCustomizeDashboard: () -> Unit,
  onOpenAssistant: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  var inspectedMetric by remember { mutableStateOf<TransparentMetric<*>?>(null) }
  var showCustomDateDialog by remember { mutableStateOf(false) }
  var showContextualFilters by remember { mutableStateOf(false) }
  var showExportDialog by remember { mutableStateOf(false) }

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
            Text("Kitchen Intelligence Hub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = state.snapshot?.activeWorkspaceName ?: "Personal Kitchen",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("analytics_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(onClick = { viewModel.refreshAnalytics() }, modifier = Modifier.testTag("analytics_refresh_button")) {
            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh analytics")
          }
          IconButton(onClick = onOpenAssistant, modifier = Modifier.testTag("analytics_assistant_button")) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = "Kitchen Assistant")
          }
          IconButton(onClick = { showExportDialog = true }, modifier = Modifier.testTag("analytics_export_button")) {
            Icon(Icons.Outlined.FileDownload, contentDescription = "Export and share report")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
      )
    },
  ) { innerPadding ->
    val snapshot = state.snapshot
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // 1. Offline / Stale & Workspace Header Bar
      if (snapshot != null) {
        item {
          Surface(
            color = ZestoryForestGreenSoft,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${snapshot.dateRangeLabel}",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = ZestoryForestGreen,
                )
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(snapshot.computedAtMillis))
                Text(
                  text = "${snapshot.staleDataNote ?: "Local database"} • Updated $timeStr",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryMutedText,
                )
                Text(
                  text = snapshot.periodComparisonNote,
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryMutedText,
                )
              }
              OutlinedButton(
                onClick = onOpenCustomizeDashboard,
                modifier = Modifier.testTag("open_customize_from_hub"),
              ) {
                Icon(Icons.Outlined.DashboardCustomize, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Layout")
              }
            }
          }
        }
      }

      // 2. Global Time Range Selector + Contextual Filter Toggle
      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AnalyticsTimeRangePreset.entries.forEach { preset ->
              FilterChip(
                selected = state.filter.timeRangePreset == preset,
                onClick = {
                  if (preset == AnalyticsTimeRangePreset.CUSTOM) {
                    showCustomDateDialog = true
                  } else {
                    viewModel.setTimeRangePreset(preset)
                  }
                },
                label = { Text(preset.label) },
                modifier = Modifier.testTag("range_chip_${preset.name.lowercase()}"),
              )
            }
            OutlinedButton(
              onClick = { showContextualFilters = !showContextualFilters },
              modifier = Modifier.testTag("toggle_contextual_filters"),
            ) {
              Icon(Icons.Outlined.FilterList, contentDescription = "Toggle contextual filters", modifier = Modifier.size(16.dp))
              Spacer(Modifier.size(4.dp))
              Text(if (showContextualFilters) "Hide Filters" else "Filters")
            }
          }

          ZestoryCollapsibleSection(visible = showContextualFilters) {
            ContextualFilterPanel(state = state, viewModel = viewModel)
          }
        }
      }

      // 3. Category Tabs (8 sections)
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AnalyticsHubCategory.entries.forEach { cat ->
            FilterChip(
              selected = state.selectedCategory == cat,
              onClick = { viewModel.selectCategory(cat) },
              label = { Text(cat.label) },
              modifier = Modifier.testTag("hub_tab_${cat.name.lowercase()}"),
            )
          }
        }
      }

      // 4. Selected Analytics Section
      if (snapshot != null) {
        item {
          val motion = LocalZestoryMotionConfig.current
          AnimatedContent(
            targetState = state.selectedCategory,
            transitionSpec = {
              fadeIn(motion.shortTween()) togetherWith fadeOut(motion.shortTween())
            },
            label = "analyticsSectionSwitch",
          ) { activeCategory ->
            when (activeCategory) {
              AnalyticsHubCategory.OVERVIEW -> OverviewAnalyticsSection(
                snapshot = snapshot,
                onInspectMetric = { inspectedMetric = it },
                onNavigateCategory = { viewModel.selectCategory(it) },
              )
              AnalyticsHubCategory.INVENTORY -> InventoryAnalyticsSection(snapshot) { inspectedMetric = it }
              AnalyticsHubCategory.FRESHNESS -> FreshnessAnalyticsSection(snapshot) { inspectedMetric = it }
              AnalyticsHubCategory.RECIPES -> RecipesAnalyticsSection(snapshot) { inspectedMetric = it }
              AnalyticsHubCategory.SHOPPING -> ShoppingAnalyticsSection(snapshot) { inspectedMetric = it }
              AnalyticsHubCategory.MEAL_PLANNING -> MealPlanningAnalyticsSection(snapshot) { inspectedMetric = it }
              AnalyticsHubCategory.FOOD_WASTE -> FoodWasteAnalyticsSection(snapshot) { inspectedMetric = it }
              AnalyticsHubCategory.HOUSEHOLD -> HouseholdAnalyticsSection(snapshot) { inspectedMetric = it }
            }
          }
        }

        // 5. Paginated Activity Feed
        item {
          Spacer(Modifier.height(6.dp))
          PaginatedActivityFeedSection(
            feed = snapshot.activityFeed,
            visibleLimit = state.activityVisibleLimit,
            onLoadMore = { viewModel.loadMoreActivityFeed() },
          )
        }
      }
    }
  }

  inspectedMetric?.let { metric ->
    MetricTransparencyDialog(metric = metric, onDismiss = { inspectedMetric = null })
  }

  if (showCustomDateDialog) {
    CustomDateRangeDialog(
      initialStart = state.filter.customStartDateKey ?: LocalDateHelper.plusDays(LocalDateHelper.todayKey(), -7),
      initialEnd = state.filter.customEndDateKey ?: LocalDateHelper.todayKey(),
      onDismiss = { showCustomDateDialog = false },
      onApply = { start, end ->
        viewModel.setTimeRangePreset(AnalyticsTimeRangePreset.CUSTOM, customStart = start, customEnd = end)
        showCustomDateDialog = false
      },
    )
  }

  if (showExportDialog) {
    ExportAnalyticsDialog(
      viewModel = viewModel,
      onDismiss = { showExportDialog = false },
      onShare = { scope, format ->
        viewModel.shareReport(context, scope, format)
        showExportDialog = false
      },
    )
  }
}

@Composable
private fun ContextualFilterPanel(
  state: KitchenAnalyticsUiState,
  viewModel: KitchenAnalyticsViewModel,
) {
  Surface(
    color = ZestoryWarmSurface,
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Contextual Filters", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { viewModel.clearContextualFilters() }) { Text("Clear") }
      }

      Text("Ingredient Category", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
      Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
          selected = state.filter.ingredientCategory == null,
          onClick = { viewModel.setIngredientCategoryFilter(null) },
          label = { Text("All") },
        )
        listOf(
          InventoryCategory.VEGETABLES,
          InventoryCategory.FRUITS,
          InventoryCategory.DAIRY,
          InventoryCategory.MEAT,
          InventoryCategory.GRAINS,
          InventoryCategory.PANTRY,
        ).forEach { cat ->
          FilterChip(
            selected = state.filter.ingredientCategory == cat,
            onClick = { viewModel.setIngredientCategoryFilter(cat) },
            label = { Text(cat.label) },
          )
        }
      }

      Text("Meal Type", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
      Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = state.filter.mealType == null, onClick = { viewModel.setMealTypeFilter(null) }, label = { Text("All") })
        MealType.entries.forEach { mt ->
          FilterChip(selected = state.filter.mealType == mt, onClick = { viewModel.setMealTypeFilter(mt) }, label = { Text(mt.label) })
        }
      }

      if (state.storageLocations.isNotEmpty()) {
        Text("Storage Location", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(selected = state.filter.storageLocationId == null, onClick = { viewModel.setStorageLocationFilter(null) }, label = { Text("All Zones") })
          state.storageLocations.forEach { loc ->
            FilterChip(
              selected = state.filter.storageLocationId == loc.id,
              onClick = { viewModel.setStorageLocationFilter(loc.id) },
              label = { Text(loc.name) },
            )
          }
        }
      }

      Text("Purchase / Input Source", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
      Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = state.filter.purchaseSource == null, onClick = { viewModel.setPurchaseSourceFilter(null) }, label = { Text("All Sources") })
        listOf(
          InventoryInputSource.MANUAL_ENTRY,
          InventoryInputSource.BARCODE_SCAN,
          InventoryInputSource.RECEIPT_SCAN,
          InventoryInputSource.SHOPPING_RECEIPT,
        ).forEach { src ->
          FilterChip(selected = state.filter.purchaseSource == src, onClick = { viewModel.setPurchaseSourceFilter(src) }, label = { Text(src.label) })
        }
      }

      if (state.activeHousehold != null && state.householdMembers.isNotEmpty()) {
        Text("Household Member", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(selected = state.filter.householdMemberId == null, onClick = { viewModel.setHouseholdMemberFilter(null) }, label = { Text("All Members") })
          state.householdMembers.forEach { member ->
            FilterChip(
              selected = state.filter.householdMemberId == member.id,
              onClick = { viewModel.setHouseholdMemberFilter(member.id) },
              label = { Text(member.displayName) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CustomDateRangeDialog(
  initialStart: String,
  initialEnd: String,
  onDismiss: () -> Unit,
  onApply: (String, String) -> Unit,
) {
  var start by remember { mutableStateOf(initialStart) }
  var end by remember { mutableStateOf(initialEnd) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Custom Date Range (YYYY-MM-DD)") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = start,
          onValueChange = { start = it },
          label = { Text("Start Date") },
          singleLine = true,
        )
        OutlinedTextField(
          value = end,
          onValueChange = { end = it },
          label = { Text("End Date") },
          singleLine = true,
        )
      }
    },
    confirmButton = {
      Button(onClick = { onApply(start.trim(), end.trim()) }) { Text("Apply") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun ExportAnalyticsDialog(
  viewModel: KitchenAnalyticsViewModel,
  onDismiss: () -> Unit,
  onShare: (AnalyticsReportScope, ReportExportFormat) -> Unit,
) {
  var selectedScope by remember { mutableStateOf(AnalyticsReportScope.EXECUTIVE_SUMMARY) }
  var selectedFormat by remember { mutableStateOf(ReportExportFormat.CSV) }
  val preview = remember(selectedScope) { viewModel.buildExportPreview(selectedScope) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Export & Share Kitchen Report") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Report Scope", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          AnalyticsReportScope.entries.forEach { sc ->
            FilterChip(
              selected = selectedScope == sc,
              onClick = { selectedScope = sc },
              label = { Text(sc.label) },
            )
          }
        }
        Text("Format", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ReportExportFormat.entries.forEach { fmt ->
            FilterChip(
              selected = selectedFormat == fmt,
              onClick = { selectedFormat = fmt },
              label = { Text(fmt.label) },
            )
          }
        }
        preview?.let { p ->
          Text(
            text = "Includes ${p.sections.size} section(s) for ${p.workspaceLabel} (${p.dateRangeLabel}).",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryCharcoal,
          )
          if (p.incompleteDataWarnings.isNotEmpty()) {
            Text(
              text = "Data notes: ${p.incompleteDataWarnings.first()}",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
          if (p.excludedUnauthorizedNotes.isNotEmpty()) {
            Text(
              text = p.excludedUnauthorizedNotes.first(),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onShare(selectedScope, selectedFormat) },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("confirm_export_share_button"),
      ) {
        Text("Share ${selectedFormat.extension.uppercase()}")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}
