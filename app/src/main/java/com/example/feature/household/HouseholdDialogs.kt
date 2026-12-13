package com.example.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.GuestMigrationPreview
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdNotificationPrefs
import com.example.core.model.HouseholdRole
import com.example.core.model.InvitationChannel
import com.example.core.model.KitchenPermission
import com.example.core.model.NotificationFrequency

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateHouseholdDialog(
  onDismiss: () -> Unit,
  onCreate: (name: String, desc: String, emoji: String, servings: Int, shareDietary: Boolean) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var description by remember { mutableStateOf("") }
  var emoji by remember { mutableStateOf("🏡") }
  var servings by remember { mutableIntStateOf(4) }
  var shareDietary by remember { mutableStateOf(true) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create Shared Household") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf("🏡", "🍳", "🥗", "🌿", "🍲").forEach { icon ->
            FilterChip(selected = emoji == icon, onClick = { emoji = icon }, label = { Text(icon) })
          }
        }
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Household Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("hh_create_name_input"),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          label = { Text("Description (optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Default Servings: $servings", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { servings = (servings - 1).coerceAtLeast(1) }) { Text("-") }
            OutlinedButton(onClick = { servings = (servings + 1).coerceAtMost(16) }) { Text("+") }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Share Allergy Safety Profile", style = MaterialTheme.typography.labelLarge)
            Text("Helps household meal suggestions protect allergies without exposing personal logs", style = MaterialTheme.typography.bodySmall)
          }
          Switch(checked = shareDietary, onCheckedChange = { shareDietary = it })
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onCreate(name, description, emoji, servings, shareDietary); onDismiss() },
        enabled = name.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("hh_create_confirm_button"),
      ) { Text("Create") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun JoinHouseholdDialog(
  onDismiss: () -> Unit,
  onJoin: (String) -> Unit,
) {
  var codeOrLink by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Join Existing Household") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Paste an invite code (e.g., ZES-1A2B3C) or share link (zestory://household/join?code=...).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = codeOrLink,
          onValueChange = { codeOrLink = it },
          label = { Text("Invite code or link") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("hh_join_code_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onJoin(codeOrLink); onDismiss() },
        enabled = codeOrLink.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("hh_join_confirm_button"),
      ) { Text("Join") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateInviteDialog(
  onDismiss: () -> Unit,
  onCreateInvite: (email: String?, role: HouseholdRole, channel: InvitationChannel) -> Unit,
) {
  var email by remember { mutableStateOf("") }
  var role by remember { mutableStateOf(HouseholdRole.MEMBER) }
  var channel by remember { mutableStateOf(InvitationChannel.INVITE_CODE) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Invite Household Member") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Channel", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          InvitationChannel.entries.forEach { ch ->
            FilterChip(selected = channel == ch, onClick = { channel = ch }, label = { Text(ch.label) })
          }
        }
        if (channel == InvitationChannel.EMAIL) {
          Text(
            text = "Note: Live email delivery requires backend mail setup; invite code & share link remain usable locally.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryWarning,
          )
        }
        OutlinedTextField(
          value = email,
          onValueChange = { email = it },
          label = { Text(if (channel == InvitationChannel.EMAIL) "Target Email (Required)" else "Email (Optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("Assigned Role", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(HouseholdRole.LIMITED_MEMBER, HouseholdRole.MEMBER, HouseholdRole.ADMINISTRATOR).forEach { r ->
            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) })
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onCreateInvite(email.takeIf { it.isNotBlank() }, role, channel); onDismiss() },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("hh_invite_confirm_button"),
      ) { Text("Create Invite") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMemberPermissionsDialog(
  member: HouseholdMember,
  onDismiss: () -> Unit,
  onSave: (role: HouseholdRole, granted: Set<KitchenPermission>, revoked: Set<KitchenPermission>) -> Unit,
) {
  var selectedRole by remember(member.id) { mutableStateOf(member.role) }
  var granted by remember(member.id) { mutableStateOf(member.grantedPermissions) }
  var revoked by remember(member.id) { mutableStateOf(member.revokedPermissions) }
  val basePerms = remember(selectedRole) { HouseholdPermissionEngine.basePermissionsForRole(selectedRole) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Permissions: ${member.displayName}") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          Text("Role", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
              HouseholdRole.LIMITED_MEMBER,
              HouseholdRole.MEMBER,
              HouseholdRole.ADMINISTRATOR,
              HouseholdRole.CUSTOM,
            ).forEach { r ->
              FilterChip(selected = selectedRole == r, onClick = { selectedRole = r }, label = { Text(r.label) })
            }
          }
        }
        items(
          KitchenPermission.entries.filter {
            it != KitchenPermission.TRANSFER_OWNERSHIP && it != KitchenPermission.DELETE_HOUSEHOLD
          },
          key = { it.name },
        ) { perm ->
          val effectivelyOn = (perm in basePerms || perm in granted) && perm !in revoked
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(perm.label, style = MaterialTheme.typography.bodyMedium)
              Text(perm.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
              checked = effectivelyOn,
              onCheckedChange = { checked ->
                if (checked) {
                  revoked = revoked - perm
                  if (perm !in basePerms) granted = granted + perm
                } else {
                  granted = granted - perm
                  if (perm in basePerms) revoked = revoked + perm
                }
              },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(selectedRole, granted, revoked); onDismiss() },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Save Access") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun HouseholdSettingsDialog(
  household: Household,
  onDismiss: () -> Unit,
  onSave: (String, String, String, Int, Boolean, Boolean, Boolean) -> Unit,
) {
  var name by remember(household.id) { mutableStateOf(household.name) }
  var description by remember(household.id) { mutableStateOf(household.description) }
  var emoji by remember(household.id) { mutableStateOf(household.avatarEmoji) }
  var servings by remember(household.id) { mutableIntStateOf(household.defaultServings) }
  var shareAllergies by remember(household.id) { mutableStateOf(household.shareMemberAllergiesSafely) }
  var allowMemberInvites by remember(household.id) { mutableStateOf(household.allowMemberInvites) }
  var requireApproval by remember(household.id) { mutableStateOf(household.requirePurchaseApproval) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Household Settings") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Default Servings: $servings", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { servings = (servings - 1).coerceAtLeast(1) }) { Text("-") }
            OutlinedButton(onClick = { servings = (servings + 1).coerceAtMost(20) }) { Text("+") }
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Share opted-in allergy safety", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          Switch(checked = shareAllergies, onCheckedChange = { shareAllergies = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Allow Members to create invites", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          Switch(checked = allowMemberInvites, onCheckedChange = { allowMemberInvites = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Require Admin/Owner purchase approval", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          Switch(checked = requireApproval, onCheckedChange = { requireApproval = it })
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(name, description, emoji, servings, shareAllergies, allowMemberInvites, requireApproval); onDismiss() },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun GuestMigrationDialog(
  preview: GuestMigrationPreview,
  onToggleCandidate: (String) -> Unit,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Copy Personal Data to ${preview.targetHouseholdName}") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          Text(
            text = "Non-destructive copy: your personal guest inventory, lists, and meal plans stay untouched.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
          )
        }
        if (preview.candidates.isEmpty()) {
          item { Text("No eligible personal records found to migrate.", style = MaterialTheme.typography.bodySmall) }
        } else {
          items(preview.candidates, key = { it.id }) { cand ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (cand.duplicateInHousehold) ZestoryWarningContainer.copy(alpha = 0.45f) else ZestoryForestGreenSoft,
            ) {
              Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = cand.isSelected, onCheckedChange = { onToggleCandidate(cand.id) })
                Column(modifier = Modifier.weight(1f)) {
                  Text("${cand.resourceType.label}: ${cand.title}", style = MaterialTheme.typography.titleSmall)
                  Text(cand.detail, style = MaterialTheme.typography.bodySmall)
                  cand.duplicateReason?.let { warn ->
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
        onClick = onConfirm,
        enabled = preview.candidates.any { it.isSelected },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("hh_migration_confirm_button"),
      ) { Text("Copy Selected") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationPrefsDialog(
  prefs: HouseholdNotificationPrefs,
  onDismiss: () -> Unit,
  onUpdate: ((HouseholdNotificationPrefs) -> HouseholdNotificationPrefs) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Household Notification Controls") },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().height(330.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Quiet Hours (${prefs.quietStartHour}:00–${prefs.quietEndHour}:00)", style = MaterialTheme.typography.labelLarge)
            Switch(checked = prefs.quietHoursEnabled, onCheckedChange = { v -> onUpdate { it.copy(quietHoursEnabled = v) } })
          }
        }
        item {
          Text("Delivery Cadence", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NotificationFrequency.entries.forEach { freq ->
              FilterChip(
                selected = prefs.frequency == freq,
                onClick = { onUpdate { it.copy(frequency = freq) } },
                label = { Text(freq.label) },
              )
            }
          }
        }
        item {
          TogglePrefRow("Invitations", prefs.invitationsEnabled) { v -> onUpdate { it.copy(invitationsEnabled = v) } }
          TogglePrefRow("Task Assignments", prefs.taskAssignmentsEnabled) { v -> onUpdate { it.copy(taskAssignmentsEnabled = v) } }
          TogglePrefRow("Shopping Updates", prefs.shoppingUpdatesEnabled) { v -> onUpdate { it.copy(shoppingUpdatesEnabled = v) } }
          TogglePrefRow("Completed Purchases", prefs.purchaseCompletedEnabled) { v -> onUpdate { it.copy(purchaseCompletedEnabled = v) } }
          TogglePrefRow("Inventory Changes", prefs.inventoryChangesEnabled) { v -> onUpdate { it.copy(inventoryChangesEnabled = v) } }
          TogglePrefRow("Freshness Alerts", prefs.freshnessAlertsEnabled) { v -> onUpdate { it.copy(freshnessAlertsEnabled = v) } }
          TogglePrefRow("Meal Prep Reminders", prefs.mealRemindersEnabled) { v -> onUpdate { it.copy(mealRemindersEnabled = v) } }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
  )
}

@Composable
private fun TogglePrefRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
fun DeleteHouseholdConfirmDialog(
  household: Household,
  onDismiss: () -> Unit,
  onConfirmDelete: (String) -> Unit,
) {
  var typedName by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Delete '${household.name}'?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Owner-only action. Deleting this household removes shared workspace access while leaving your Personal Kitchen data untouched. Type \"${household.name}\" to confirm.",
          style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
          value = typedName,
          onValueChange = { typedName = it },
          label = { Text("Household Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("hh_delete_confirm_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmDelete(typedName); onDismiss() },
        enabled = typedName.trim().equals(household.name.trim(), ignoreCase = true),
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning),
        modifier = Modifier.testTag("hh_delete_confirm_button"),
      ) { Text("Delete Household") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
