package com.example.feature.planning

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.CalendarAgendaItem
import com.example.core.model.HouseholdMember
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPrepSession
import com.example.core.model.MealPrepStatus
import com.example.core.model.Recipe
import com.example.core.model.TaskApprovalStatus
import com.example.core.model.TaskPriority
import com.example.core.model.TaskRecurrenceRule

@Composable
fun KitchenCalendarTab(
  state: PlanningUiState,
  viewModel: PlanningViewModel,
) {
  var showAddTaskDialog by remember { mutableStateOf(false) }
  var assignTaskTarget by remember { mutableStateOf<KitchenTask?>(null) }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Unified Kitchen Calendar", style = MaterialTheme.typography.titleMedium)
              Text(
                text = "Combines meals, prep tasks, expiry reminders & shopping alerts (local time).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Button(
              onClick = { showAddTaskDialog = true },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier.testTag("calendar_add_task_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Task")
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Quiet Hours (${state.userPreferences.inventoryNotificationPreferences.quietStartHour}:00–${state.userPreferences.inventoryNotificationPreferences.quietEndHour}:00)",
                style = MaterialTheme.typography.bodySmall,
              )
            }
            Switch(
              checked = state.userPreferences.inventoryNotificationPreferences.quietHoursEnabled,
              onCheckedChange = { viewModel.toggleQuietHours(it) },
            )
          }
        }
      }
    }

    if (state.calendarAgenda.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "Your kitchen calendar is clear! Schedule a meal or add a prep/shopping task.",
            style = MaterialTheme.typography.bodyMedium,
            color = ZestoryForestGreen,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(state.calendarAgenda, key = { item ->
        when (item) {
          is CalendarAgendaItem.ScheduledMeal -> "meal_${item.entry.id}"
          is CalendarAgendaItem.TaskItem -> "task_${item.task.id}"
          is CalendarAgendaItem.ExpiryAlertItem -> "alert_${item.alert.id}"
        }
      }) { item ->
        when (item) {
          is CalendarAgendaItem.ScheduledMeal -> {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
              Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "${LocalDateHelper.formatDisplayDate(item.dateKey)} • ${item.entry.slotDisplayName}",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryForestGreen,
                )
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text("${item.entry.servings} servings • ${item.entry.status.label}", style = MaterialTheme.typography.bodySmall)
              }
            }
          }
          is CalendarAgendaItem.TaskItem -> {
            val t = item.task
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(
                    checked = t.isCompleted,
                    onCheckedChange = { viewModel.toggleTaskCompleted(t.id) },
                    colors = CheckboxDefaults.colors(checkedColor = ZestoryForestGreen),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = t.title,
                      style = MaterialTheme.typography.titleSmall,
                      textDecoration = if (t.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    )
                    val meta = listOfNotNull(
                      LocalDateHelper.formatDisplayDate(t.localDateKey),
                      t.type.label,
                      t.priority.label,
                      if (t.recurrenceRule != TaskRecurrenceRule.NONE) t.recurrenceRule.label else null,
                      t.assignedMemberName?.let { "Assignee: $it" },
                      if (state.isSharedWorkspace) t.approvalStatus.label else null,
                      t.verifiedByMemberName?.let { "Verified by $it" },
                    ).joinToString(" • ")
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                  IconButton(onClick = { viewModel.snoozeTask(t.id) }) {
                    Icon(Icons.Outlined.Snooze, contentDescription = "Snooze task", modifier = Modifier.size(18.dp))
                  }
                  IconButton(onClick = { viewModel.deleteTask(t.id) }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete task", modifier = Modifier.size(18.dp))
                  }
                }
                if (state.isSharedWorkspace) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (t.assignedMemberId != null && t.approvalStatus == TaskApprovalStatus.OPEN && !t.isCompleted) {
                      OutlinedButton(
                        onClick = { viewModel.acceptAssignedTask(t.id) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                      ) { Text("Accept") }
                    }
                    if (t.isCompleted && t.approvalStatus == TaskApprovalStatus.PENDING_VERIFICATION && state.canVerifyTasks) {
                      Button(
                        onClick = { viewModel.verifyTask(t.id) },
                        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                      ) { Text("Verify Done") }
                    }
                    if (state.canAssignTasks) {
                      OutlinedButton(
                        onClick = { assignTaskTarget = t },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                      ) { Text(if (t.assignedMemberId == null) "Assign" else "Reassign") }
                    }
                  }
                }
              }
            }
          }
          is CalendarAgendaItem.ExpiryAlertItem -> {
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${item.alert.priority.label}: ${item.alert.title}", style = MaterialTheme.typography.titleSmall, color = ZestoryWarning)
                Text(item.alert.message, style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
              }
            }
          }
        }
      }
    }
  }

  if (showAddTaskDialog) {
    AddKitchenTaskDialog(
      defaultDateKey = state.selectedDateKey,
      isSharedWorkspace = state.isSharedWorkspace,
      canAssignTasks = state.canAssignTasks,
      householdMembers = state.householdMembers,
      onDismiss = { showAddTaskDialog = false },
      onSave = { title, notes, type, priority, dateKey, rule, assigneeName, assigneeId, requireVerify ->
        viewModel.createKitchenTask(
          title = title,
          notes = notes,
          type = type,
          priority = priority,
          dateKey = dateKey,
          recurrenceRule = rule,
          assignedMember = assigneeName,
          assignedMemberId = assigneeId,
          requiresVerification = requireVerify,
        )
        showAddTaskDialog = false
      },
    )
  }

  assignTaskTarget?.let { task ->
    AlertDialog(
      onDismissRequest = { assignTaskTarget = null },
      title = { Text("Assign '${task.title}'") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          TextButton(
            onClick = { viewModel.assignTaskToMember(task.id, null, null); assignTaskTarget = null },
            modifier = Modifier.fillMaxWidth(),
          ) { Text("Unassigned") }
          state.householdMembers.forEach { member ->
            OutlinedButton(
              onClick = { viewModel.assignTaskToMember(task.id, member.id, member.displayName); assignTaskTarget = null },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("${member.displayName} (${member.role.label})")
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { assignTaskTarget = null }) { Text("Close") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MealPrepWorkspaceTab(
  state: PlanningUiState,
  viewModel: PlanningViewModel,
) {
  var showCreateSessionDialog by remember { mutableStateOf(false) }
  var completionTarget by remember { mutableStateOf<MealPrepSession?>(null) }
  var reheatTarget by remember { mutableStateOf<com.example.core.model.LeftoverRecord?>(null) }
  var discardTarget by remember { mutableStateOf<com.example.core.model.LeftoverRecord?>(null) }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Meal Prep & Batch Cooking", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Reserve ingredients without deducting stock prematurely, batch tasks, and record prepared leftovers with reheating logs.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = { showCreateSessionDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier.fillMaxWidth().testTag("mealprep_create_session_button"),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("New Meal Prep Session")
          }
        }
      }
    }

    if (state.activeLeftovers.isNotEmpty()) {
      item {
        Text("Prepared Leftovers & Reheating Safety (${state.activeLeftovers.size})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreen)
      }
      items(state.activeLeftovers, key = { it.id }) { leftover ->
        val preparedDate = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
          .format(java.util.Date(leftover.preparedAtMillis))
        val isDueSoon = leftover.reviewByMillis != null && leftover.reviewByMillis <= System.currentTimeMillis() + 86_400_000L
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, if (isDueSoon) ZestoryWarning.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text(leftover.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
              Surface(shape = RoundedCornerShape(8.dp), color = if (isDueSoon) ZestoryWarningContainer else ZestoryForestGreenSoft) {
                Text(
                  text = "${leftover.remainingServings}/${leftover.initialServings} ${leftover.unit}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isDueSoon) ZestoryWarning else ZestoryForestGreen,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
            Text(
              text = "Prepared: $preparedDate • ${leftover.storageMethod.label} • ${leftover.containerInfo}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (leftover.reheatingHistory.isNotEmpty()) {
              Text(
                text = "Reheated ${leftover.reheatingHistory.size}x (last: ${leftover.reheatingHistory.last().method})",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreen,
              )
            }
            Text(leftover.handlingGuidanceNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { reheatTarget = leftover },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) { Text("Log Reheating & Serve") }
              OutlinedButton(
                onClick = { discardTarget = leftover },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) { Text("Confirm Discard") }
            }
          }
        }
      }
    }

    if (state.mealPrepSessions.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "No saved prep sessions yet. Bundle multiple recipes to batch-prep cleanly.",
            style = MaterialTheme.typography.bodyMedium,
            color = ZestoryForestGreen,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(state.mealPrepSessions, key = { it.id }) { session ->
        MealPrepSessionCard(
          session = session,
          onToggleStep = { stepId -> viewModel.toggleMealPrepStep(session, stepId) },
          onCompleteAndConfirm = { completionTarget = session },
          onDelete = { viewModel.deleteMealPrepSession(session.id) },
        )
      }
    }
  }

  if (showCreateSessionDialog) {
    CreateMealPrepSessionDialog(
      defaultDateKey = state.selectedDateKey,
      recipes = state.allRecipes,
      onDismiss = { showCreateSessionDialog = false },
      onCreate = { title, selected ->
        viewModel.createMealPrepSession(title, state.selectedDateKey, selected)
        showCreateSessionDialog = false
      },
    )
  }

  completionTarget?.let { session ->
    CompleteMealPrepDialog(
      session = session,
      state = state,
      onDismiss = { completionTarget = null },
      onConfirm = { recordLeftover, lName, lQty, lUnit, lStorage, lDays, containerInfo ->
        viewModel.confirmMealPrepCompletion(session, recordLeftover, lName, lQty, lUnit, lStorage, lDays, containerInfo)
        completionTarget = null
      },
    )
  }

  reheatTarget?.let { leftover ->
    var servingsUsed by remember(leftover.id) { mutableStateOf("1") }
    var method by remember(leftover.id) { mutableStateOf("Stovetop / Skillet") }
    var tempConfirmed by remember(leftover.id) { mutableStateOf(false) }
    AlertDialog(
      onDismissRequest = { reheatTarget = null },
      title = { Text("Log Reheating: ${leftover.title}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = servingsUsed,
            onValueChange = { servingsUsed = it },
            label = { Text("Servings used (of ${leftover.remainingServings})") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
          )
          OutlinedTextField(
            value = method,
            onValueChange = { method = it },
            label = { Text("Reheating method") },
            singleLine = true,
          )
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Heated steaming hot throughout", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = tempConfirmed, onCheckedChange = { tempConfirmed = it })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.logLeftoverReheating(leftover.id, servingsUsed, method, tempConfirmed)
            reheatTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Log & Serve") }
      },
      dismissButton = { TextButton(onClick = { reheatTarget = null }) { Text("Cancel") } },
    )
  }

  discardTarget?.let { leftover ->
    var reason by remember(leftover.id) { mutableStateOf(com.example.core.model.WasteReason.DISCARDED) }
    var notes by remember(leftover.id) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { discardTarget = null },
      title = { Text("Confirm Leftover Disposal") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.example.core.model.WasteReason.entries.forEach { r ->
              FilterChip(selected = reason == r, onClick = { reason = r }, label = { Text(r.label) })
            }
          }
          OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.discardLeftover(leftover.id, reason, notes)
            discardTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
        ) { Text("Confirm Discard") }
      },
      dismissButton = { TextButton(onClick = { discardTarget = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun MealPrepSessionCard(
  session: MealPrepSession,
  onToggleStep: (String) -> Unit,
  onCompleteAndConfirm: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(session.title, style = MaterialTheme.typography.titleMedium)
          Text(
            text = "${LocalDateHelper.formatDisplayDate(session.scheduledDateKey)} • ${session.recipeSelections.size} recipe(s) • ${session.status.label}",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
          )
        }
        IconButton(onClick = onDelete) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete prep session")
        }
      }

      if (session.allocations.isNotEmpty()) {
        Text("Grouped Ingredients & Reservations", style = MaterialTheme.typography.labelLarge)
        session.allocations.take(5).forEach { alloc ->
          Text(
            text = "• ${alloc.ingredientName}: ${alloc.note}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (session.steps.isNotEmpty()) {
        Text("Prep Timeline (${session.steps.count { it.isCompleted }}/${session.steps.size} done)", style = MaterialTheme.typography.labelLarge)
        session.steps.take(4).forEach { st ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = st.isCompleted, onCheckedChange = { onToggleStep(st.id) })
            Text(
              text = "${st.timeOffsetMinutes}m: ${st.title} (${st.recipeTitle})",
              style = MaterialTheme.typography.bodySmall,
              textDecoration = if (st.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
            )
          }
        }
      }

      if (session.status != MealPrepStatus.COMPLETED) {
        Button(
          onClick = onCompleteAndConfirm,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.fillMaxWidth().testTag("mealprep_complete_button_${session.id}"),
        ) { Text("Confirm Used Stock & Log Leftovers") }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddKitchenTaskDialog(
  defaultDateKey: String,
  isSharedWorkspace: Boolean,
  canAssignTasks: Boolean,
  householdMembers: List<HouseholdMember>,
  onDismiss: () -> Unit,
  onSave: (String, String, KitchenTaskType, TaskPriority, String, TaskRecurrenceRule, String?, String?, Boolean) -> Unit,
) {
  var title by remember { mutableStateOf("") }
  var notes by remember { mutableStateOf("") }
  var type by remember { mutableStateOf(KitchenTaskType.CUSTOM) }
  var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
  var recurrence by remember { mutableStateOf(TaskRecurrenceRule.NONE) }
  var assignee by remember { mutableStateOf("") }
  var selectedMember by remember { mutableStateOf<HouseholdMember?>(null) }
  var requireVerification by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Kitchen Task") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Task title") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item {
          Text("Task Type", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KitchenTaskType.entries.forEach { t ->
              FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
            }
          }
        }
        item {
          Text("Priority & Recurrence", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TaskPriority.entries.forEach { p -> FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.label) }) }
            TaskRecurrenceRule.entries.forEach { r -> FilterChip(selected = recurrence == r, onClick = { recurrence = r }, label = { Text(r.label) }) }
          }
        }
        if (isSharedWorkspace && canAssignTasks && householdMembers.isNotEmpty()) {
          item {
            Text("Assign Member", style = MaterialTheme.typography.labelMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              item {
                FilterChip(selected = selectedMember == null, onClick = { selectedMember = null }, label = { Text("Unassigned") })
              }
              items(householdMembers, key = { it.id }) { member ->
                FilterChip(
                  selected = selectedMember?.id == member.id,
                  onClick = { selectedMember = member },
                  label = { Text(member.displayName) },
                )
              }
            }
          }
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Require verification when done", style = MaterialTheme.typography.bodySmall)
              Switch(checked = requireVerification, onCheckedChange = { requireVerification = it })
            }
          }
        } else {
          item {
            OutlinedTextField(value = assignee, onValueChange = { assignee = it }, label = { Text("Assignee label (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            title,
            notes,
            type,
            priority,
            defaultDateKey,
            recurrence,
            selectedMember?.displayName ?: assignee,
            selectedMember?.id,
            requireVerification,
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Add Task") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun CreateMealPrepSessionDialog(
  defaultDateKey: String,
  recipes: List<Recipe>,
  onDismiss: () -> Unit,
  onCreate: (String, List<Pair<Recipe, Int>>) -> Unit,
) {
  var title by remember { mutableStateOf("Weekend Batch Prep") }
  val selectedMap = remember { mutableStateMapOf<String, Int>() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create Meal Prep Session") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Session title") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Text("Select Recipes (${LocalDateHelper.formatDisplayDate(defaultDateKey)})", style = MaterialTheme.typography.labelMedium) }
        items(recipes.take(8), key = { it.id }) { rec ->
          val checked = rec.id in selectedMap
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(
              checked = checked,
              onCheckedChange = { isChecked ->
                if (isChecked) selectedMap[rec.id] = rec.defaultServings else selectedMap.remove(rec.id)
              },
            )
            Text("${rec.title} (${rec.totalMinutes}m)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val picks = recipes.mapNotNull { r -> selectedMap[r.id]?.let { r to it } }
          onCreate(title, picks)
        },
        enabled = selectedMap.isNotEmpty(),
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Create Plan") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun CompleteMealPrepDialog(
  session: MealPrepSession,
  state: PlanningUiState,
  onDismiss: () -> Unit,
  onConfirm: (Boolean, String, String, String, String, Int?, String) -> Unit,
) {
  var recordLeftover by remember { mutableStateOf(true) }
  var leftoverName by remember { mutableStateOf("${session.title} Portions") }
  var qtyText by remember { mutableStateOf("4") }
  var unitText by remember { mutableStateOf("servings") }
  var storageId by remember { mutableStateOf("loc_fridge") }
  var validDays by remember { mutableStateOf("3") }
  var containerInfo by remember { mutableStateOf("Shallow airtight container") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Confirm Stock Used & Leftovers") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Confirming deducts reserved ingredients from Kitchen Inventory and logs leftover handling details.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
          Text("Save prepared portions as leftovers", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = recordLeftover, onCheckedChange = { recordLeftover = it })
        }
        if (recordLeftover) {
          OutlinedTextField(value = leftoverName, onValueChange = { leftoverName = it }, label = { Text("Leftover label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = containerInfo, onValueChange = { containerInfo = it }, label = { Text("Container note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = qtyText, onValueChange = { qtyText = it }, label = { Text("Qty") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(0.7f))
            OutlinedTextField(value = unitText, onValueChange = { unitText = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = validDays, onValueChange = { validDays = it.filter(Char::isDigit) }, label = { Text("Review d") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.7f))
          }
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.storageLocations, key = { it.id }) { loc ->
              FilterChip(selected = storageId == loc.id, onClick = { storageId = loc.id }, label = { Text(loc.name) })
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(recordLeftover, leftoverName, qtyText, unitText, storageId, validDays.toIntOrNull(), containerInfo) },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Confirm & Complete") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
