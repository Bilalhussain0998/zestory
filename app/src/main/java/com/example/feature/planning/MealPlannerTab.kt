package com.example.feature.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.HouseholdMember
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealCalendarViewMode
import com.example.core.model.MealEntryInsight
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealSlotType
import com.example.core.model.PlanIngredientNeedStatus
import com.example.core.model.Recipe
import com.example.core.model.RepeatScheduleType
import com.example.core.model.ResourceSyncStatus
import androidx.compose.material3.Switch

@Composable
fun MealPlannerTab(
  state: PlanningUiState,
  viewModel: PlanningViewModel,
  onOpenRecipeDetail: (String) -> Unit,
) {
  var showAddMealDialog by remember { mutableStateOf(false) }
  var swapTargetEntry by remember { mutableStateOf<MealPlanEntry?>(null) }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // View Mode & Date Navigator
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MealCalendarViewMode.entries, key = { it.name }) { mode ->
              FilterChip(
                selected = state.viewMode == mode,
                onClick = { viewModel.setViewMode(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("planner_mode_${mode.name}"),
              )
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = { viewModel.shiftSelectedDate(-1) }) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = if (state.viewMode == MealCalendarViewMode.MONTH) {
                  LocalDateHelper.formatMonthHeader(state.selectedDateKey)
                } else {
                  LocalDateHelper.formatDisplayDate(state.selectedDateKey)
                },
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "${state.visibleEntries.size} meal(s) in view",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreen,
              )
            }
            IconButton(onClick = { viewModel.shiftSelectedDate(1) }) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
            }
          }

          if (state.isSharedWorkspace && !state.canEditMeals) {
            Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
              Text(
                text = "View-only meal plan permissions in ${state.activeWorkspaceName}. You can still schedule Private Personal meals.",
                style = MaterialTheme.typography.bodySmall,
                color = ZestoryWarning,
                modifier = Modifier.fillMaxWidth().padding(10.dp),
              )
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = { showAddMealDialog = true },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier.weight(1f).testTag("planner_add_meal_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Add Meal")
            }
            OutlinedButton(
              onClick = { viewModel.openSmartSuggestions() },
              modifier = Modifier.weight(1f).testTag("planner_smart_suggest_button"),
            ) {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Smart Suggest")
            }
          }

          OutlinedButton(
            onClick = { viewModel.openShoppingGenerationPreview() },
            modifier = Modifier.fillMaxWidth().testTag("planner_generate_shopping_button"),
          ) {
            Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Generate Shopping List from Plan")
          }
        }
      }
    }

    // Horizontal quick week strip when in Week or Day view
    if (state.viewMode == MealCalendarViewMode.WEEK || state.viewMode == MealCalendarViewMode.DAY) {
      item {
        val weekKeys = LocalDateHelper.weekKeysStartingFrom(state.selectedDateKey)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(weekKeys, key = { it }) { dKey ->
            val count = state.mealPlanEntries.count { it.localDateKey == dKey && it.status != MealPlanStatus.SKIPPED }
            FilterChip(
              selected = dKey == state.selectedDateKey,
              onClick = { viewModel.selectDate(dKey) },
              label = { Text("${LocalDateHelper.formatDisplayDate(dKey)}${if (count > 0) " ($count)" else ""}") },
            )
          }
        }
      }
    }

    if (state.visibleEntries.isEmpty()) {
      item {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = ZestoryForestGreenSoft,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No meals scheduled in this ${state.viewMode.label.lowercase()} view", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreen)
            Spacer(Modifier.height(4.dp))
            Text(
              text = "Tap Add Meal or Smart Suggest to plan Breakfast, Lunch, Dinner, or Snacks.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      val groupedByDate = state.visibleEntries.groupBy { it.localDateKey }.toSortedMap()
      groupedByDate.forEach { (dateKey, dayEntries) ->
        item(key = "date_hdr_$dateKey") {
          Text(
            text = LocalDateHelper.formatDisplayDate(dateKey),
            style = MaterialTheme.typography.titleSmall,
            color = ZestoryForestGreen,
          )
        }
        items(dayEntries.sortedBy { it.slotType.sortIndex }, key = { it.id }) { entry ->
          val insight = state.entryInsights[entry.id]
          MealPlanEntryCard(
            entry = entry,
            insight = insight,
            onOpenRecipe = { entry.recipeId?.let(onOpenRecipeDetail) },
            onAdjustServings = { delta -> viewModel.updateServings(entry, entry.servings + delta) },
            onStatusChange = { st -> viewModel.updateStatus(entry.id, st) },
            onSwapRecipe = { swapTargetEntry = entry },
            onDuplicateNextDay = { viewModel.duplicateMealToNextDay(entry) },
            onPlanLeftover = {
              viewModel.scheduleLeftoverReuse(entry, LocalDateHelper.plusDays(entry.localDateKey, 1), MealSlotType.LUNCH)
            },
            onDelete = { viewModel.deleteMealEntry(entry.id) },
          )
        }
      }
    }
  }

  if (showAddMealDialog) {
    ScheduleMealDialog(
      defaultDateKey = state.selectedDateKey,
      recipes = state.allRecipes,
      isSharedWorkspace = state.isSharedWorkspace,
      defaultServingsPreset = state.defaultServingsPreset,
      canEditSharedMeals = state.canEditMeals,
      householdMembers = state.householdMembers,
      onDismiss = { showAddMealDialog = false },
      onSchedule = { dateKey, slot, customSlot, recipe, customTitle, servings, notes, repeat, occ, isPrivate, cookId, cookName ->
        viewModel.scheduleMeal(
          dateKey = dateKey,
          slotType = slot,
          customSlotLabel = customSlot,
          recipe = recipe,
          customMealTitle = customTitle,
          servings = servings,
          notes = notes,
          repeatType = repeat,
          repeatOccurrences = occ,
          isPrivatePersonal = isPrivate,
          assignedCookMemberId = cookId,
          assignedCookMemberName = cookName,
        )
        showAddMealDialog = false
      },
    )
  }

  swapTargetEntry?.let { entry ->
    SwapRecipeDialog(
      entry = entry,
      recipes = state.allRecipes,
      onDismiss = { swapTargetEntry = null },
      onSelectRecipe = { recipe ->
        viewModel.swapRecipe(entry.id, recipe)
        swapTargetEntry = null
      },
    )
  }

  if (state.showShoppingGenerationSheet) {
    MealPlanToShoppingDialog(
      state = state,
      onToggleCandidate = { viewModel.toggleCandidateSelected(it) },
      onSelectTargetList = { viewModel.setTargetShoppingList(it) },
      onPreviewAndConfirm = { viewModel.requestWorkflowPreviewMealPlanToShopping() },
      onDismiss = { viewModel.dismissShoppingSheet() },
    )
  }
}

@Composable
private fun MealPlanEntryCard(
  entry: MealPlanEntry,
  insight: MealEntryInsight?,
  onOpenRecipe: () -> Unit,
  onAdjustServings: (Int) -> Unit,
  onStatusChange: (MealPlanStatus) -> Unit,
  onSwapRecipe: () -> Unit,
  onDuplicateNextDay: () -> Unit,
  onPlanLeftover: () -> Unit,
  onDelete: () -> Unit,
) {
  var showMenu by remember { mutableStateOf(false) }

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth().clickable(enabled = entry.recipeId != null, onClick = onOpenRecipe),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Surface(shape = RoundedCornerShape(8.dp), color = ZestoryLeafGreenContainer) {
            Text(
              text = entry.slotDisplayName,
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
            Text(
              text = entry.status.label,
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          if (entry.isLeftoverReuse) {
            Surface(shape = RoundedCornerShape(8.dp), color = ZestoryWarningContainer) {
              Text("Leftover", style = MaterialTheme.typography.labelSmall, color = ZestoryWarning, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
            }
          }
          entry.assignedCookMemberName?.let { cook ->
            Surface(shape = RoundedCornerShape(8.dp), color = ZestoryForestGreenSoft) {
              Text("Cook: $cook", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
            }
          }
          if (entry.isPrivatePersonal) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
              Text("Private", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
            }
          }
        }
        Box {
          IconButton(onClick = { showMenu = true }) {
            Icon(Icons.Outlined.MoreVert, contentDescription = "Meal actions")
          }
          DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            MealPlanStatus.entries.forEach { st ->
              DropdownMenuItem(text = { Text("Mark ${st.label}") }, onClick = { showMenu = false; onStatusChange(st) })
            }
            DropdownMenuItem(text = { Text("Swap Recipe") }, onClick = { showMenu = false; onSwapRecipe() })
            DropdownMenuItem(text = { Text("Duplicate to Next Day") }, onClick = { showMenu = false; onDuplicateNextDay() })
            DropdownMenuItem(text = { Text("Plan Leftovers Tomorrow") }, onClick = { showMenu = false; onPlanLeftover() })
            DropdownMenuItem(
              text = { Text("Delete Meal", color = ZestoryWarning) },
              leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ZestoryWarning) },
              onClick = { showMenu = false; onDelete() },
            )
          }
        }
      }

      Text(insight?.title ?: entry.customMealTitle ?: "Meal", style = MaterialTheme.typography.titleMedium)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = buildString {
            if ((insight?.totalTimeMinutes ?: 0) > 0) append("${insight?.totalTimeMinutes} min • ")
            if (entry.repeatType != RepeatScheduleType.NONE) append("${entry.repeatType.label} • ")
            append(if ((insight?.missingIngredientCount ?: 0) == 0) "Ingredients ready" else "${insight?.missingIngredientCount} missing")
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = { onAdjustServings(-1) }) {
            Icon(Icons.Outlined.Remove, contentDescription = "Decrease servings", modifier = Modifier.size(18.dp))
          }
          Text("${entry.servings} srv", style = MaterialTheme.typography.labelLarge)
          IconButton(onClick = { onAdjustServings(1) }) {
            Icon(Icons.Outlined.Add, contentDescription = "Increase servings", modifier = Modifier.size(18.dp))
          }
        }
      }

      if (insight != null && (insight.hasSlotConflict || insight.allergyWarnings.isNotEmpty())) {
        Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
          Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = buildList {
                if (insight.hasSlotConflict) add("Multiple meals in same slot")
                if (insight.allergyWarnings.isNotEmpty()) add("Allergy: ${insight.allergyWarnings.joinToString()}")
              }.joinToString(" • "),
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryWarning,
            )
          }
        }
      }
      if (entry.notes.isNotBlank()) {
        Text(entry.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleMealDialog(
  defaultDateKey: String,
  recipes: List<Recipe>,
  isSharedWorkspace: Boolean,
  defaultServingsPreset: Int,
  canEditSharedMeals: Boolean,
  householdMembers: List<HouseholdMember>,
  onDismiss: () -> Unit,
  onSchedule: (String, MealSlotType, String, Recipe?, String?, Int, String, RepeatScheduleType, Int, Boolean, String?, String?) -> Unit,
) {
  var selectedSlot by remember { mutableStateOf(MealSlotType.DINNER) }
  var customSlot by remember { mutableStateOf("") }
  var selectedRecipe by remember { mutableStateOf<Recipe?>(recipes.firstOrNull()) }
  var customTitle by remember { mutableStateOf("") }
  var servings by remember {
    mutableIntStateOf(
      if (isSharedWorkspace) defaultServingsPreset else (recipes.firstOrNull()?.defaultServings ?: 2),
    )
  }
  var notes by remember { mutableStateOf("") }
  var repeatType by remember { mutableStateOf(RepeatScheduleType.NONE) }
  var isPrivatePersonal by remember { mutableStateOf(isSharedWorkspace && !canEditSharedMeals) }
  var selectedCook by remember { mutableStateOf<HouseholdMember?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Schedule Meal (${LocalDateHelper.formatDisplayDate(defaultDateKey)})") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isSharedWorkspace) {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Private Personal Entry", style = MaterialTheme.typography.labelLarge)
                Text("Hidden from shared household calendar & feeds", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Switch(
                checked = isPrivatePersonal,
                enabled = canEditSharedMeals,
                onCheckedChange = { isPrivatePersonal = it },
              )
            }
          }
          if (!isPrivatePersonal && householdMembers.isNotEmpty()) {
            item {
              Text("Assign Cook (optional)", style = MaterialTheme.typography.labelMedium)
              LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                  FilterChip(selected = selectedCook == null, onClick = { selectedCook = null }, label = { Text("Anyone") })
                }
                items(householdMembers, key = { it.id }) { m ->
                  FilterChip(
                    selected = selectedCook?.id == m.id,
                    onClick = { selectedCook = m },
                    label = { Text(m.displayName) },
                  )
                }
              }
            }
          }
        }
        item {
          Text("Meal Slot", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MealSlotType.entries.forEach { slot ->
              FilterChip(selected = selectedSlot == slot, onClick = { selectedSlot = slot }, label = { Text(slot.label) })
            }
          }
          if (selectedSlot == MealSlotType.CUSTOM) {
            OutlinedTextField(value = customSlot, onValueChange = { customSlot = it }, label = { Text("Custom slot label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          }
        }
        item {
          Text("Choose Recipe (or enter Custom Meal)", style = MaterialTheme.typography.labelMedium)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
              FilterChip(
                selected = selectedRecipe == null,
                onClick = { selectedRecipe = null },
                label = { Text("Custom Meal") },
              )
            }
            items(recipes.take(10), key = { it.id }) { rec ->
              FilterChip(
                selected = selectedRecipe?.id == rec.id,
                onClick = { selectedRecipe = rec; if (!isSharedWorkspace) servings = rec.defaultServings },
                label = { Text(rec.title) },
              )
            }
          }
          if (selectedRecipe == null) {
            OutlinedTextField(value = customTitle, onValueChange = { customTitle = it }, label = { Text("Custom meal name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          }
        }
        item {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Servings: $servings", style = MaterialTheme.typography.labelLarge)
            Row {
              IconButton(onClick = { servings = (servings - 1).coerceAtLeast(1) }) { Icon(Icons.Outlined.Remove, contentDescription = null) }
              IconButton(onClick = { servings = (servings + 1).coerceAtMost(24) }) { Icon(Icons.Outlined.Add, contentDescription = null) }
            }
          }
        }
        item {
          Text("Repeat Schedule", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RepeatScheduleType.entries.forEach { rep ->
              FilterChip(selected = repeatType == rep, onClick = { repeatType = rep }, label = { Text(rep.label) })
            }
          }
        }
        item {
          OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val occ = if (repeatType == RepeatScheduleType.NONE) 1 else 3
          onSchedule(
            defaultDateKey,
            selectedSlot,
            customSlot,
            selectedRecipe,
            customTitle,
            servings,
            notes,
            repeatType,
            occ,
            isPrivatePersonal,
            if (isPrivatePersonal) null else selectedCook?.id,
            if (isPrivatePersonal) null else selectedCook?.displayName,
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("planner_confirm_schedule_button"),
      ) { Text("Schedule") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun SwapRecipeDialog(
  entry: MealPlanEntry,
  recipes: List<Recipe>,
  onDismiss: () -> Unit,
  onSelectRecipe: (Recipe) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Swap Recipe (${entry.slotDisplayName})") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(recipes, key = { it.id }) { rec ->
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth().clickable { onSelectRecipe(rec) },
          ) {
            Column(modifier = Modifier.padding(10.dp)) {
              Text(rec.title, style = MaterialTheme.typography.titleSmall)
              Text("${rec.cuisine} • ${rec.totalMinutes} min", style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
private fun MealPlanToShoppingDialog(
  state: PlanningUiState,
  onToggleCandidate: (String) -> Unit,
  onSelectTargetList: (String) -> Unit,
  onPreviewAndConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Meal Plan -> Shopping List") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          Text("Target List", style = MaterialTheme.typography.labelMedium)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.shoppingLists, key = { it.id }) { list ->
              FilterChip(
                selected = list.id == state.targetShoppingListId,
                onClick = { onSelectTargetList(list.id) },
                label = { Text(list.name) },
              )
            }
          }
        }
        if (state.stagedShoppingCandidates.isEmpty()) {
          item { Text("No active recipe ingredients found in the selected view.", style = MaterialTheme.typography.bodySmall) }
        } else {
          items(state.stagedShoppingCandidates, key = { "${it.canonicalKey}_${it.requiredUnit}" }) { cand ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = if (cand.status == PlanIngredientNeedStatus.UNCERTAIN_QTY) ZestoryWarningContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            ) {
              Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                  checked = cand.isSelectedForList,
                  onCheckedChange = { onToggleCandidate(cand.canonicalKey) },
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text("${cand.displayName} (${cand.shortfallDisplay})", style = MaterialTheme.typography.titleSmall)
                  Text(
                    text = "${cand.status.label} • For: ${cand.sourceRecipeTitles.joinToString()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  cand.uncertaintyWarning?.let { warn ->
                    Text(warn, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onPreviewAndConfirm,
        enabled = state.stagedShoppingCandidates.any { it.isSelectedForList },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("planner_preview_shopping_button"),
      ) { Text("Review & Add") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
