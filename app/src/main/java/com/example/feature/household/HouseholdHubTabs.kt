package com.example.feature.household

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.ConflictResolutionStrategy
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.InvitationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.LocalDateHelper
import com.example.core.model.TaskApprovalStatus
import com.example.core.model.TaskPriority

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HouseholdOverviewTab(
  state: HouseholdWorkspaceUiState,
  household: Household,
  viewModel: HouseholdViewModel,
  onOpenSettings: () -> Unit,
  onOpenDeleteConfirm: () -> Unit,
  onOpenInventory: () -> Unit,
  onOpenShopping: () -> Unit,
  onOpenPlanning: () -> Unit,
) {
  val isActiveWorkspace = state.preferences.activeWorkspaceId == household.id
  val activeMembers = state.members.filter { it.membershipStatus == HouseholdMembershipStatus.ACTIVE }
  val canManageSettings = state.hasPermission(KitchenPermission.MANAGE_SETTINGS)
  val canDelete = state.hasPermission(KitchenPermission.DELETE_HOUSEHOLD)

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text("${household.avatarEmoji} ${household.name}", style = MaterialTheme.typography.titleLarge)
              Text(
                text = "Your role: ${state.currentMember?.role?.label ?: "Member"} • ${activeMembers.size} active member(s) • ${household.defaultServings} servings preset",
                style = MaterialTheme.typography.bodySmall,
                color = ZestoryForestGreen,
              )
              if (household.description.isNotBlank()) {
                Text(household.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
            if (canManageSettings) {
              OutlinedButton(onClick = onOpenSettings, modifier = Modifier.testTag("hh_open_settings_button")) {
                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Settings")
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatBadge("Inventory", "${state.sharedInventoryCount}", Modifier.weight(1f))
            StatBadge("Lists", "${state.sharedShoppingListCount}", Modifier.weight(1f))
            StatBadge("Meals", "${state.sharedMealPlanCount}", Modifier.weight(1f))
            StatBadge("Tasks", "${state.tasks.count { !it.isCompleted }}", Modifier.weight(1f))
          }

          Button(
            onClick = { viewModel.switchActiveWorkspace(if (isActiveWorkspace) null else household.id) },
            colors = ButtonDefaults.buttonColors(
              containerColor = if (isActiveWorkspace) ZestoryForestGreenSoft else ZestoryForestGreen,
              contentColor = if (isActiveWorkspace) ZestoryForestGreen else Color.White,
            ),
            modifier = Modifier.fillMaxWidth().testTag("hh_toggle_active_workspace_button"),
          ) {
            Text(if (isActiveWorkspace) "Switch Back to Personal Kitchen" else "Use '${household.name}' as Active Workspace")
          }

          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { viewModel.switchActiveWorkspace(household.id); onOpenInventory() }) { Text("Shared Inventory") }
            OutlinedButton(onClick = { viewModel.switchActiveWorkspace(household.id); onOpenShopping() }) { Text("Shared Shopping") }
            OutlinedButton(onClick = { viewModel.switchActiveWorkspace(household.id); onOpenPlanning() }) { Text("Shared Meal Plan") }
          }
        }
      }
    }

    // Opt-in Dietary & Allergy Safety Summary
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = ZestoryWarning)
            Spacer(Modifier.width(8.dp))
            Text("Privacy-Safe Allergy & Diet Protection", style = MaterialTheme.typography.titleMedium)
          }
          Text(state.combinedDietarySafetyNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Share my allergies/strict diets with ${household.name}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(
              checked = state.currentMember?.shareDietaryPreferences == true,
              onCheckedChange = { viewModel.updateMyDietarySharing(it) },
            )
          }
        }
      }
    }

    // Guest-to-Household Non-Destructive Copy + Leave / Delete
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Data & Membership Controls", style = MaterialTheme.typography.titleMedium)
          OutlinedButton(
            onClick = { viewModel.openMigrationPreview() },
            modifier = Modifier.fillMaxWidth().testTag("hh_open_migration_button"),
          ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Copy Personal Items into ${household.name}")
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = { viewModel.leaveSelectedHousehold() },
              modifier = Modifier.weight(1f).testTag("hh_leave_button"),
            ) { Text("Leave Household") }
            if (canDelete) {
              OutlinedButton(
                onClick = onOpenDeleteConfirm,
                modifier = Modifier.weight(1f).testTag("hh_delete_open_button"),
              ) { Text("Delete Household", color = ZestoryWarning) }
            }
          }
        }
      }
    }
  }
}

@Composable
fun HouseholdMembersTab(
  state: HouseholdWorkspaceUiState,
  household: Household,
  viewModel: HouseholdViewModel,
  onOpenCreateInvite: () -> Unit,
  onEditMember: (HouseholdMember) -> Unit,
) {
  var showAddPreviewMemberDialog by remember { mutableStateOf(false) }
  var transferTarget by remember { mutableStateOf<HouseholdMember?>(null) }
  val canInvite = state.hasPermission(KitchenPermission.INVITE_MEMBERS)
  val canManage = state.hasPermission(KitchenPermission.MANAGE_MEMBERS)
  val isOwner = state.hasPermission(KitchenPermission.TRANSFER_OWNERSHIP)

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (canInvite) {
          Button(
            onClick = onOpenCreateInvite,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
            modifier = Modifier.weight(1f).testTag("hh_create_invite_button"),
          ) {
            Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create Invite")
          }
        }
        if (canManage) {
          OutlinedButton(
            onClick = { showAddPreviewMemberDialog = true },
            modifier = Modifier.weight(1f).testTag("hh_add_local_member_button"),
          ) {
            Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("+ Local Member")
          }
        }
      }
    }

    item {
      Text("Household Members", style = MaterialTheme.typography.titleMedium)
    }

    items(state.members, key = { it.id }) { member ->
      val isSelf = member.id == state.currentMember?.id
      Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = member.displayName + if (isSelf) " (You)" else "",
                style = MaterialTheme.typography.titleSmall,
              )
              Text(
                text = "${member.role.label} • ${member.membershipStatus.label}" +
                  (member.email?.let { " • $it" } ?: " • Guest Mode"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Surface(shape = RoundedCornerShape(8.dp), color = ZestoryLeafGreenContainer) {
              Text(
                text = member.role.label,
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreen,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
          if (member.membershipStatus == HouseholdMembershipStatus.ACTIVE && !isSelf && member.id != household.ownerMemberId) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (canManage) {
                OutlinedButton(onClick = { onEditMember(member) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                  Text("Role & Perms")
                }
                if (member.role != HouseholdRole.ADMINISTRATOR || isOwner) {
                  TextButton(onClick = { viewModel.removeMember(member.id) }) {
                    Text("Remove", color = ZestoryWarning)
                  }
                }
              }
              if (isOwner) {
                TextButton(onClick = { transferTarget = member }) { Text("Make Owner") }
              }
            }
          }
        }
      }
    }

    if (state.invitations.isNotEmpty()) {
      item {
        Spacer(Modifier.height(4.dp))
        Text("Invitations (${state.invitations.size})", style = MaterialTheme.typography.titleMedium)
      }
      items(state.invitations, key = { it.id }) { inv ->
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "${inv.inviteCode} • ${inv.assignedRole.label} • ${inv.status.label}",
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "Link: ${inv.shareLinkUri}" + (inv.targetEmail?.let { " • For $it" } ?: ""),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canInvite && inv.status == InvitationStatus.PENDING) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { viewModel.renewInvitation(inv.id) }) { Text("Renew") }
                TextButton(onClick = { viewModel.revokeOrCancelInvitation(inv.id, revoke = true) }) { Text("Revoke", color = ZestoryWarning) }
              }
            }
          }
        }
      }
    }
  }

  if (showAddPreviewMemberDialog) {
    var mName by remember { mutableStateOf("") }
    var mEmail by remember { mutableStateOf("") }
    var mRole by remember { mutableStateOf(HouseholdRole.MEMBER) }
    AlertDialog(
      onDismissRequest = { showAddPreviewMemberDialog = false },
      title = { Text("Add Local Household Member") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Adds a member locally so you can assign tasks, test permissions, and review attribution offline.", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(value = mName, onValueChange = { mName = it }, label = { Text("Member Name") }, singleLine = true)
          OutlinedTextField(value = mEmail, onValueChange = { mEmail = it }, label = { Text("Email (optional)") }, singleLine = true)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(HouseholdRole.LIMITED_MEMBER, HouseholdRole.MEMBER, HouseholdRole.ADMINISTRATOR), key = { it.name }) { r ->
              FilterChip(selected = mRole == r, onClick = { mRole = r }, label = { Text(r.label) })
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.addLocalMemberPreview(mName, mRole, mEmail.takeIf { it.isNotBlank() }); showAddPreviewMemberDialog = false },
          enabled = mName.isNotBlank(),
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Add Member") }
      },
      dismissButton = { TextButton(onClick = { showAddPreviewMemberDialog = false }) { Text("Cancel") } },
    )
  }

  transferTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { transferTarget = null },
      title = { Text("Transfer Ownership?") },
      text = { Text("Transfer Owner role to ${target.displayName}? You will become an Administrator.") },
      confirmButton = {
        Button(
          onClick = { viewModel.transferOwnership(target.id); transferTarget = null },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Transfer") }
      },
      dismissButton = { TextButton(onClick = { transferTarget = null }) { Text("Cancel") } },
    )
  }
}

@Composable
fun HouseholdActivityAndAlertsTab(
  state: HouseholdWorkspaceUiState,
  viewModel: HouseholdViewModel,
  onOpenNotifPrefs: () -> Unit,
) {
  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.Notifications, contentDescription = null, tint = ZestoryForestGreen)
          Spacer(Modifier.width(6.dp))
          Text("Notifications (${state.unreadNotificationsCount} unread)", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = onOpenNotifPrefs) { Text("Alert Rules") }
      }
    }
    if (state.notifications.isNotEmpty()) {
      items(state.notifications.take(5), key = { it.id }) { n ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (n.isRead) MaterialTheme.colorScheme.surface else ZestoryForestGreenSoft,
        ) {
          Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text("${n.category.label}: ${n.title}", style = MaterialTheme.typography.titleSmall)
              Text(n.message, style = MaterialTheme.typography.bodySmall)
            }
            if (!n.isRead) {
              TextButton(onClick = { viewModel.markNotificationRead(n.id) }) { Text("Read") }
            }
          }
        }
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Unified Activity Hub", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { viewModel.markAllActivityRead() }) { Text("Mark All Read") }
      }
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          FilterChip(selected = state.activityUnreadOnly, onClick = { viewModel.toggleActivityUnreadOnly() }, label = { Text("Unread") })
        }
        items(HouseholdActivityCategory.entries, key = { it.name }) { cat ->
          FilterChip(
            selected = state.activityCategoryFilter == cat,
            onClick = { viewModel.setActivityCategoryFilter(cat) },
            label = { Text(cat.label) },
          )
        }
      }
    }

    if (state.activityFeed.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text("No household activity entries match the active filters.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
        }
      }
    } else {
      items(state.activityFeed, key = { it.id }) { entry ->
        Card(
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = if (entry.isRead) MaterialTheme.colorScheme.surface else ZestoryForestGreenSoft),
        ) {
          Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text("${entry.category.label} • ${entry.actorName}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
              Text(entry.title, style = MaterialTheme.typography.titleSmall)
              Text(entry.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!entry.isRead) {
              TextButton(onClick = { viewModel.markActivityRead(entry.id) }) { Text("Mark Read") }
            }
          }
        }
      }
    }
  }
}

@Composable
fun HouseholdTasksTab(
  state: HouseholdWorkspaceUiState,
  viewModel: HouseholdViewModel,
) {
  var showAddDialog by remember { mutableStateOf(false) }
  var assignTarget by remember { mutableStateOf<KitchenTask?>(null) }
  val canAssign = state.hasPermission(KitchenPermission.ASSIGN_TASKS)
  val canVerify = state.hasPermission(KitchenPermission.VERIFY_TASKS)
  val activeMembers = state.members.filter { it.membershipStatus == HouseholdMembershipStatus.ACTIVE }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Shared Responsibilities", style = MaterialTheme.typography.titleMedium)
          Text("Explicit assignment only — no silent automatic duty delegation.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(
          onClick = { showAddDialog = true },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("hh_add_task_button"),
        ) { Text("+ Task") }
      }
    }

    if (state.tasks.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text("No household tasks yet. Create a shopping run, meal prep, or inventory check task.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
        }
      }
    } else {
      items(state.tasks, key = { it.id }) { task ->
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = task.isCompleted,
                onCheckedChange = { viewModel.toggleTaskCompleted(task.id) },
                colors = CheckboxDefaults.colors(checkedColor = ZestoryForestGreen),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.titleSmall)
                Text(
                  text = listOfNotNull(
                    task.type.label,
                    task.assignedMemberName?.let { "Assigned: $it" } ?: "Unassigned",
                    task.approvalStatus.label,
                    task.verifiedByMemberName?.let { "Verified by $it" },
                  ).joinToString(" • "),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (task.assignedMemberId != null && task.approvalStatus == TaskApprovalStatus.OPEN && !task.isCompleted) {
                OutlinedButton(onClick = { viewModel.acceptTask(task.id) }) { Text("Accept Duty") }
              }
              if (task.isCompleted && task.approvalStatus == TaskApprovalStatus.PENDING_VERIFICATION && canVerify) {
                Button(onClick = { viewModel.verifyTask(task.id) }, colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen)) {
                  Text("Verify Done")
                }
              }
              if (canAssign) {
                OutlinedButton(onClick = { assignTarget = task }) { Text(if (task.assignedMemberId == null) "Assign" else "Reassign") }
              }
            }
          }
        }
      }
    }
  }

  if (showAddDialog) {
    var title by remember { mutableStateOf("") }
    var requireVerify by remember { mutableStateOf(true) }
    var pickedMember by remember { mutableStateOf<HouseholdMember?>(null) }
    AlertDialog(
      onDismissRequest = { showAddDialog = false },
      title = { Text("Add Shared Kitchen Task") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Task title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          if (canAssign && activeMembers.isNotEmpty()) {
            Text("Assign Member (Explicit)", style = MaterialTheme.typography.labelMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              item { FilterChip(selected = pickedMember == null, onClick = { pickedMember = null }, label = { Text("Unassigned") }) }
              items(activeMembers, key = { it.id }) { m ->
                FilterChip(selected = pickedMember?.id == m.id, onClick = { pickedMember = m }, label = { Text(m.displayName) })
              }
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Require verification when completed", style = MaterialTheme.typography.bodySmall)
            Switch(checked = requireVerify, onCheckedChange = { requireVerify = it })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.createAndAssignTask(
              title = title,
              type = KitchenTaskType.CUSTOM,
              priority = TaskPriority.MEDIUM,
              dateKey = LocalDateHelper.todayKey(),
              memberId = pickedMember?.id,
              memberName = pickedMember?.displayName,
              requiresVerification = requireVerify,
            )
            showAddDialog = false
          },
          enabled = title.isNotBlank(),
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Create") }
      },
      dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } },
    )
  }

  assignTarget?.let { task ->
    AlertDialog(
      onDismissRequest = { assignTarget = null },
      title = { Text("Assign '${task.title}'") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          activeMembers.forEach { m ->
            OutlinedButton(onClick = { viewModel.assignTask(task.id, m.id, m.displayName); assignTarget = null }, modifier = Modifier.fillMaxWidth()) {
              Text("${m.displayName} (${m.role.label})")
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { assignTarget = null }) { Text("Close") } },
    )
  }
}

@Composable
fun HouseholdSmartAndSyncTab(
  state: HouseholdWorkspaceUiState,
  viewModel: HouseholdViewModel,
) {
  val canResolveConflicts = state.hasPermission(KitchenPermission.RESOLVE_CONFLICTS)
  val canExport = state.hasPermission(KitchenPermission.EXPORT_DATA)

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Backend & Offline Outbox Status
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = ZestoryForestGreen)
            Spacer(Modifier.width(8.dp))
            Text("Offline Outbox & Sync Readiness", style = MaterialTheme.typography.titleMedium)
          }
          Text(state.backendStatusLabel, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen)
          Text(
            text = "${state.outboxOperations.size} operation(s) queued safely on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = { viewModel.retryOutbox() },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier.weight(1f).testTag("hh_retry_sync_button"),
            ) {
              Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Retry Sync")
            }
            if (canExport) {
              OutlinedButton(
                onClick = { viewModel.exportHouseholdJson() },
                modifier = Modifier.weight(1f).testTag("hh_export_json_button"),
              ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export JSON")
              }
            }
          }
        }
      }
    }

    // Active Conflicts
    val activeConflicts = state.conflicts.filter { !it.isResolved }
    if (activeConflicts.isNotEmpty()) {
      item { Text("Collaboration Conflicts (${activeConflicts.size})", style = MaterialTheme.typography.titleMedium, color = ZestoryWarning) }
      items(activeConflicts, key = { it.id }) { conf ->
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = ZestoryWarningContainer)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning)
              Spacer(Modifier.width(6.dp))
              Text("${conf.resourceType.label}: ${conf.resourceTitle}", style = MaterialTheme.typography.titleSmall, color = ZestoryWarning)
            }
            Text("Local (v${conf.localVersion}): ${conf.localSummary}", style = MaterialTheme.typography.bodySmall)
            Text("${conf.remoteEditorName} (v${conf.remoteVersion}): ${conf.remoteSummary}", style = MaterialTheme.typography.bodySmall)
            if (canResolveConflicts) {
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { viewModel.resolveConflict(conf.id, ConflictResolutionStrategy.KEEP_LOCAL) }) { Text("Keep Local") }
                OutlinedButton(onClick = { viewModel.resolveConflict(conf.id, ConflictResolutionStrategy.KEEP_REMOTE) }) { Text("Keep Member") }
                Button(
                  onClick = { viewModel.resolveConflict(conf.id, ConflictResolutionStrategy.MERGE_LATEST) },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                ) { Text("Merge") }
              }
            } else {
              Text("Ask an Administrator or Owner to resolve this conflict.", style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
            }
          }
        }
      }
    }

    // Explainable Approval-Gated Smart Insights
    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ZestoryForestGreen)
        Spacer(Modifier.width(6.dp))
        Text("Explainable Household Insights", style = MaterialTheme.typography.titleMedium)
      }
    }
    if (state.suggestions.isEmpty()) {
      item {
        Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text("No new household suggestions right now.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
        }
      }
    } else {
      items(state.suggestions, key = { it.id }) { sug ->
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(sug.type.label, style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
            Text(sug.title, style = MaterialTheme.typography.titleSmall)
            Text(sug.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { viewModel.approveSuggestion(sug) },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              ) { Text(sug.actionLabel) }
              TextButton(onClick = { viewModel.dismissSuggestion(sug.id) }) { Text("Dismiss") }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatBadge(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft, modifier = modifier) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(value, style = MaterialTheme.typography.titleMedium, color = ZestoryForestGreen)
      Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
