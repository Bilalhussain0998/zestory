package com.example.feature.datamanagement

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountManagementScreen(
  viewModel: DataManagementViewModel,
  onNavigateBack: () -> Unit,
  onOpenHouseholdHub: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var nameInput by remember(state.preferences.preferredName) { mutableStateOf(state.preferences.preferredName) }
  var emailInput by remember(state.preferences.accountEmail) { mutableStateOf(state.preferences.accountEmail.orEmpty()) }
  var passwordInput by remember { mutableStateOf("") }
  var showDeleteConfirm by remember { mutableStateOf(false) }
  var reauthInput by remember { mutableStateOf("") }
  val dateFmt = rememberDateFormatter()

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Account, Sessions & Privacy") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("account_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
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
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (state.statusBannerMessage != null) {
          item {
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryLeafGreenContainer) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(state.statusBannerMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen, modifier = Modifier.weight(1f))
                TextButton(onClick = { viewModel.clearBanner() }) { Text("Dismiss") }
              }
            }
          }
        }

        // Account & Auth Foundation Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = if (state.preferences.isRegisteredAccount) {
                      "Member Profile: ${state.preferences.preferredName}"
                    } else {
                      "Guest Mode Active (Account Optional)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Text(
                    text = state.preferences.accountEmail?.let {
                      val ver = if (state.preferences.privacyAndLearningSettings.emailVerified) "Verified" else "Local / Unverified"
                      "$it • $ver"
                    } ?: "No email linked — full offline kitchen features remain unlocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              if (state.isGoogleSignedIn) {
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = ZestoryLeafGreenContainer,
                ) {
                  Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
                      Spacer(Modifier.width(8.dp))
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "Google & Cloud Firestore Connected",
                          style = MaterialTheme.typography.labelLarge,
                          color = ZestoryForestGreen,
                        )
                        Text(
                          text = "${state.googleEmail ?: state.googleDisplayName ?: "Google Account"} • Synced: ${state.firestoreRecipesCount} recipe(s), ${state.firestorePantryCount} pantry item(s)",
                          style = MaterialTheme.typography.bodySmall,
                          color = ZestoryForestGreen,
                        )
                      }
                    }
                    if (state.firestoreErrorMessage != null) {
                      Text(
                        text = state.firestoreErrorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ZestoryWarning,
                      )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      Button(
                        onClick = { viewModel.syncKitchenToFirestore() },
                        enabled = !state.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("account_sync_firestore_button"),
                      ) {
                        Text(if (state.isBusy) "Syncing..." else "Sync Kitchen to Cloud")
                      }
                      OutlinedButton(
                        onClick = { viewModel.signOutToGuest() },
                        enabled = !state.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("account_google_signout_button"),
                      ) {
                        Text("Sign Out")
                      }
                    }
                  }
                }
              } else {
                Button(
                  onClick = { viewModel.continueWithGoogle(context) },
                  enabled = !state.isBusy,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("account_google_signin_button"),
                ) {
                  Text(if (state.isBusy) "Connecting Google..." else "Continue with Google")
                }
              }

              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                HorizontalDivider(modifier = Modifier.weight(1f))
                Text(
                  text = "  or Email & Password  ",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(modifier = Modifier.weight(1f))
              }

              Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (state.isAuthBackendConfigured) ZestoryForestGreenSoft else ZestoryWarningContainer,
              ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = if (state.isAuthBackendConfigured) ZestoryForestGreen else ZestoryWarning,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = if (state.isAuthBackendConfigured) {
                      "Cloud authentication connected; session tokens encrypted in Android Keystore."
                    } else {
                      "Auth backend awaiting configuration. You can save an optional local member profile now, or connect a Zestory cloud auth server later."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.isAuthBackendConfigured) ZestoryForestGreen else ZestoryWarning,
                  )
                }
              }

              OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("account_name_input"),
              )
              OutlinedTextField(
                value = emailInput,
                onValueChange = { emailInput = it },
                label = { Text("Email Address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("account_email_input"),
              )
              OutlinedTextField(
                value = passwordInput,
                onValueChange = { passwordInput = it },
                label = { Text("Password (min 8 chars for cloud sign up)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("account_password_input"),
              )

              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = { viewModel.signUpWithEmail(emailInput, passwordInput, nameInput) },
                  enabled = !state.isBusy,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.testTag("account_cloud_signup_button"),
                ) {
                  Text(if (state.isBusy) "Working..." else "Cloud Sign Up")
                }
                OutlinedButton(
                  onClick = { viewModel.signInWithEmail(emailInput, passwordInput) },
                  enabled = !state.isBusy,
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.testTag("account_cloud_signin_button"),
                ) {
                  Text("Cloud Sign In")
                }
                OutlinedButton(
                  onClick = { viewModel.saveLocalIdentity(nameInput, emailInput) },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.testTag("account_save_local_button"),
                ) {
                  Text("Save Local Profile")
                }
                if (emailInput.contains("@")) {
                  TextButton(onClick = { viewModel.requestEmailVerification(emailInput) }) {
                    Text("Send Verification")
                  }
                  TextButton(onClick = { viewModel.requestPasswordReset(emailInput) }) {
                    Text("Reset Password")
                  }
                }
              }
            }
          }
        }

        // Guest-to-Account Migration Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Guest-to-Account Data Migration", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "Preview local guest items, detect exact-ID duplicates safely (without blind name merging), and migrate in verified batches with crash-safe resume.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              val preview = state.migrationPreview
              if (preview != null) {
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
                  Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Migration Preview (${preview.totalEligibleRecords} eligible items)", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreen)
                    Text(
                      text = "Inventory: ${preview.eligibleInventoryCount} • Recipes: ${preview.eligibleRecipeCount} • Collections: ${preview.eligibleCollectionCount}\n" +
                        "Shopping: ${preview.eligibleShoppingListCount} • Meal Plans: ${preview.eligibleMealPlanCount} • Cooking: ${preview.eligibleCookingSessionCount} • Households: ${preview.householdMembershipsCount}",
                      style = MaterialTheme.typography.bodySmall,
                    )
                    if (preview.duplicateMatches.isNotEmpty()) {
                      Text(
                        text = "${preview.duplicateMatches.size} potential duplicate(s) flagged — separate copies preserved unless IDs match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ZestoryWarning,
                      )
                    }
                  }
                }
              }

              val latestLog = state.migrationLogs.firstOrNull()
              if (latestLog != null) {
                Text(
                  text = "Last Run: ${latestLog.step.label} • Processed ${latestLog.processedCount}/${latestLog.totalEligible} (Skipped dup: ${latestLog.skippedDuplicates})",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                )
              }

              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = { viewModel.loadMigrationPreview() },
                  modifier = Modifier.testTag("account_preview_migration_button"),
                ) {
                  Text("Preview Migration")
                }
                Button(
                  onClick = {
                    val resumeId = latestLog?.takeIf { it.errorMessage != null }?.migrationId
                    viewModel.executeOrResumeMigration(resumeId)
                  },
                  enabled = !state.isBusy,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  modifier = Modifier.testTag("account_run_migration_button"),
                ) {
                  Text(if (latestLog?.errorMessage != null) "Resume Migration" else "Migrate & Verify")
                }
              }
            }
          }
        }

        // Active Devices & Sessions Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Devices, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Active Devices & Sessions (${state.sessions.size})", style = MaterialTheme.typography.titleMedium)
              }
              if (state.sessions.isEmpty()) {
                Text(
                  text = "Running in Guest Mode without active remote sessions.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                state.sessions.forEach { session ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(session.deviceName, style = MaterialTheme.typography.bodyMedium)
                      Text(
                        text = "${session.authMethod.label} • ${if (session.isRevoked) "Revoked" else "Active"} • ${dateFmt.format(Date(session.lastActiveAtMillis))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    if (!session.isRevoked) {
                      TextButton(onClick = { viewModel.revokeSession(session.sessionId) }) {
                        Text("Revoke", color = ZestoryWarning)
                      }
                    }
                  }
                }
              }
              if (state.preferences.isRegisteredAccount || state.sessions.isNotEmpty()) {
                OutlinedButton(
                  onClick = { viewModel.signOutToGuest() },
                  modifier = Modifier.fillMaxWidth().testTag("account_signout_guest_button"),
                ) {
                  Text("Sign Out & Keep Data in Guest Mode")
                }
              }
            }
          }
        }

        // Safe Account Deletion & Local Erase Card
        item {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, ZestoryWarning.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = ZestoryWarning)
                Spacer(Modifier.width(8.dp))
                Text("Account Deletion & Local Reset", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "Checks household ownership obligations first, clarifies local wipe vs remote backend deletion, and lets you permanently clear local data safely.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              val plan = state.deletionPlan
              if (plan != null) {
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryWarningContainer) {
                  Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                      text = "Local records on device: ${plan.localRecordsCount} • Unsynced changes: ${plan.pendingSyncChangesCount}",
                      style = MaterialTheme.typography.labelMedium,
                      color = ZestoryWarning,
                    )
                    plan.warnings.forEach { w ->
                      Text("• $w", style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
                    }
                    if (plan.ownedHouseholdsRequiringTransfer.isNotEmpty()) {
                      OutlinedButton(onClick = onOpenHouseholdHub) {
                        Text("Open Household Hub to Transfer Ownership")
                      }
                    }
                  }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = { viewModel.prepareAccountDeletionPlan() },
                  modifier = Modifier.testTag("account_review_deletion_button"),
                ) {
                  Text("Review Impact")
                }
                Button(
                  onClick = {
                    if (state.deletionPlan == null) viewModel.prepareAccountDeletionPlan()
                    showDeleteConfirm = true
                  },
                  enabled = state.deletionPlan?.ownedHouseholdsRequiringTransfer?.isEmpty() != false,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning, contentColor = Color.White),
                  modifier = Modifier.testTag("account_delete_button"),
                ) {
                  Text("Delete / Reset Data")
                }
              }
            }
          }
        }
      }
    }
  }

  if (showDeleteConfirm) {
    val requiresReauth = state.deletionPlan?.requiresReauth == true
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      title = { Text("Confirm Permanent Data Removal") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = if (state.isAuthBackendConfigured && state.preferences.isRegisteredAccount) {
              "This permanently clears local records and submits account deletion to the backend server."
            } else {
              "This permanently wipes all local kitchen inventory, recipes, shopping lists, meal plans, and sessions from this device."
            },
            style = MaterialTheme.typography.bodySmall,
          )
          if (requiresReauth) {
            OutlinedTextField(
              value = reauthInput,
              onValueChange = { reauthInput = it },
              label = { Text("Re-authentication Verification Token") },
              singleLine = true,
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.confirmAccountDeletion(reauthInput, clearAllLocal = true)
            showDeleteConfirm = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryWarning, contentColor = Color.White),
        ) {
          Text("Confirm Erase")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
      },
    )
  }
}
