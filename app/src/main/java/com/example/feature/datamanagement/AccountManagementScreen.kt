package com.example.feature.datamanagement

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryScrollToTopButton
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.motion.zestoryScrollItemMotion
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountManagementScreen(
  viewModel: DataManagementViewModel,
  onNavigateBack: () -> Unit,
  onOpenHouseholdHub: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val listState = rememberLazyListState()

  var isSignUpMode by remember { mutableStateOf(!state.preferences.isRegisteredAccount) }
  var nameInput by remember(state.preferences.preferredName) { mutableStateOf(state.preferences.preferredName) }
  var emailInput by remember(state.preferences.accountEmail) { mutableStateOf(state.preferences.accountEmail.orEmpty()) }
  var passwordInput by remember { mutableStateOf("") }
  var showDeleteConfirm by remember { mutableStateOf(false) }
  var reauthInput by remember { mutableStateOf("") }

  var showMigrationSection by remember { mutableStateOf(false) }
  var showDevicesSection by remember { mutableStateOf(false) }
  var showDeleteSection by remember { mutableStateOf(false) }
  val dateFmt = rememberDateFormatter()

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Cloud Account & Sign In") },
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
        state = listState,
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (state.statusBannerMessage != null) {
          item(key = "account_status_banner") {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = ZestoryLeafGreenContainer,
              modifier = Modifier.zestoryScrollItemMotion(listState, "account_status_banner"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = state.statusBannerMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreenDeep,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.clearBanner() }) { Text("Dismiss") }
              }
            }
          }
        }

        // 1. Primary Sign-In / Sign-Up Card (Clean, calm 2-step flow)
        item(key = "account_auth_card") {
          ZestoryStaggeredEntrance(
            entranceKey = "account_auth_card",
            index = 0,
            modifier = Modifier.zestoryScrollItemMotion(listState, "account_auth_card"),
          ) {
            Card(
              shape = RoundedCornerShape(24.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
              Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.Person, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = when {
                        state.isGoogleSignedIn -> "Google Cloud Connected"
                        state.preferences.isRegisteredAccount -> "Signed in as ${state.preferences.preferredName}"
                        else -> "Save Your Kitchen to the Cloud"
                      },
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = when {
                        state.isGoogleSignedIn -> state.googleEmail ?: state.googleDisplayName ?: "Connected Google Account"
                        state.preferences.isRegisteredAccount -> state.preferences.accountEmail ?: "Account saved"
                        else -> "Sign in with Google or create a free email account to sync recipes & pantry."
                      },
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
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                          Text(
                            text = "Cloud Backup & Sync Active",
                            style = MaterialTheme.typography.labelLarge,
                            color = ZestoryForestGreenDeep,
                          )
                          Text(
                            text = "${state.firestoreRecipesCount} recipe(s) & ${state.firestorePantryCount} pantry item(s) synced",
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
                          shape = RoundedCornerShape(12.dp),
                          modifier = Modifier.weight(1f).testTag("account_sync_firestore_button"),
                        ) {
                          Text(if (state.isBusy) "Syncing..." else "Sync Now")
                        }
                        OutlinedButton(
                          onClick = { viewModel.signOutToGuest() },
                          enabled = !state.isBusy,
                          shape = RoundedCornerShape(12.dp),
                          modifier = Modifier.testTag("account_google_signout_button"),
                        ) {
                          Text("Sign Out")
                        }
                      }
                    }
                  }
                } else {
                  val googleInteraction = remember { MutableInteractionSource() }
                  Button(
                    onClick = { viewModel.continueWithGoogle(context) },
                    enabled = !state.isBusy,
                    interactionSource = googleInteraction,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(50.dp)
                      .zestoryPressScale(googleInteraction)
                      .testTag("account_google_signin_button"),
                  ) {
                    Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.isBusy) "Connecting Google..." else "Continue with Google")
                  }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                  HorizontalDivider(modifier = Modifier.weight(1f))
                  Text(
                    text = "  or use Email & Password  ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  HorizontalDivider(modifier = Modifier.weight(1f))
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                  SegmentedButton(
                    selected = isSignUpMode,
                    onClick = { isSignUpMode = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("account_mode_signup_tab"),
                  ) {
                    Text("Create Account")
                  }
                  SegmentedButton(
                    selected = !isSignUpMode,
                    onClick = { isSignUpMode = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("account_mode_signin_tab"),
                  ) {
                    Text("Sign In")
                  }
                }

                ZestoryCollapsibleSection(visible = isSignUpMode) {
                  OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Your Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("account_name_input"),
                  )
                }

                OutlinedTextField(
                  value = emailInput,
                  onValueChange = { emailInput = it },
                  label = { Text("Email Address") },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.fillMaxWidth().testTag("account_email_input"),
                )

                OutlinedTextField(
                  value = passwordInput,
                  onValueChange = { passwordInput = it },
                  label = {
                    Text(if (isSignUpMode) "Create Password (8+ characters)" else "Password")
                  },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  visualTransformation = PasswordVisualTransformation(),
                  modifier = Modifier.fillMaxWidth().testTag("account_password_input"),
                )

                if (isSignUpMode) {
                  val signupInteraction = remember { MutableInteractionSource() }
                  Button(
                    onClick = { viewModel.signUpWithEmail(emailInput, passwordInput, nameInput) },
                    enabled = !state.isBusy,
                    interactionSource = signupInteraction,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(50.dp)
                      .zestoryPressScale(signupInteraction)
                      .testTag("account_cloud_signup_button"),
                  ) {
                    Text(if (state.isBusy) "Creating Account..." else "Create Cloud Account")
                  }
                } else {
                  val signinInteraction = remember { MutableInteractionSource() }
                  Button(
                    onClick = { viewModel.signInWithEmail(emailInput, passwordInput) },
                    enabled = !state.isBusy,
                    interactionSource = signinInteraction,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(50.dp)
                      .zestoryPressScale(signinInteraction)
                      .testTag("account_cloud_signin_button"),
                  ) {
                    Text(if (state.isBusy) "Signing In..." else "Sign In")
                  }
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  TextButton(
                    onClick = { viewModel.saveLocalIdentity(nameInput, emailInput) },
                    modifier = Modifier.testTag("account_save_local_button"),
                  ) {
                    Text("Save Name Offline Only")
                  }
                  if (emailInput.contains("@") && !isSignUpMode) {
                    TextButton(onClick = { viewModel.requestPasswordReset(emailInput) }) {
                      Text("Forgot Password?")
                    }
                  } else if (emailInput.contains("@") && state.preferences.isRegisteredAccount && !state.preferences.privacyAndLearningSettings.emailVerified) {
                    TextButton(onClick = { viewModel.requestEmailVerification(emailInput) }) {
                      Text("Verify Email")
                    }
                  }
                }
              }
            }
          }
        }

        // 2. Collapsible Secondary Section: Transfer Guest Data
        item(key = "account_migration_card") {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.zestoryScrollItemMotion(listState, "account_migration_card"),
          ) {
            Column(modifier = Modifier.padding(18.dp)) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { showMigrationSection = !showMigrationSection }
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("Transfer Guest Data to Account", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "Move recipes, pantry & lists safely without duplicates",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Icon(
                  imageVector = if (showMigrationSection) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              ZestoryCollapsibleSection(visible = showMigrationSection) {
                Column(
                  modifier = Modifier.padding(top = 12.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  val preview = state.migrationPreview
                  if (preview != null) {
                    Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
                      Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Ready to Transfer (${preview.totalEligibleRecords} items)", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreen)
                        Text(
                          text = "Inventory: ${preview.eligibleInventoryCount} • Recipes: ${preview.eligibleRecipeCount} • Collections: ${preview.eligibleCollectionCount}\n" +
                            "Shopping: ${preview.eligibleShoppingListCount} • Meal Plans: ${preview.eligibleMealPlanCount}",
                          style = MaterialTheme.typography.bodySmall,
                        )
                      }
                    }
                  }
                  val latestLog = state.migrationLogs.firstOrNull()
                  if (latestLog != null) {
                    Text(
                      text = "Last Run: ${latestLog.step.label} • ${latestLog.processedCount}/${latestLog.totalEligible} transferred",
                      style = MaterialTheme.typography.bodySmall,
                      color = ZestoryForestGreen,
                    )
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                      onClick = { viewModel.loadMigrationPreview() },
                      modifier = Modifier.weight(1f).testTag("account_preview_migration_button"),
                    ) {
                      Text("Preview Items")
                    }
                    Button(
                      onClick = {
                        val resumeId = latestLog?.takeIf { it.errorMessage != null }?.migrationId
                        viewModel.executeOrResumeMigration(resumeId)
                      },
                      enabled = !state.isBusy,
                      colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                      modifier = Modifier.weight(1f).testTag("account_run_migration_button"),
                    ) {
                      Text(if (latestLog?.errorMessage != null) "Resume" else "Transfer Now")
                    }
                  }
                }
              }
            }
          }
        }

        // 3. Collapsible Secondary Section: Active Devices & Sign Out
        item(key = "account_devices_card") {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.zestoryScrollItemMotion(listState, "account_devices_card"),
          ) {
            Column(modifier = Modifier.padding(18.dp)) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { showDevicesSection = !showDevicesSection }
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Outlined.Devices, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("Active Devices (${state.sessions.size})", style = MaterialTheme.typography.titleMedium)
                  Text(
                    if (state.sessions.isEmpty()) "Only this device in guest mode" else "Manage signed-in sessions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Icon(
                  imageVector = if (showDevicesSection) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              ZestoryCollapsibleSection(visible = showDevicesSection) {
                Column(
                  modifier = Modifier.padding(top = 12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  if (state.sessions.isEmpty()) {
                    Text(
                      text = "No remote device sessions are active.",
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
                      Text("Sign Out & Keep Data Locally")
                    }
                  }
                }
              }
            }
          }
        }

        // 4. Collapsible Secondary Section: Delete / Reset Data
        item(key = "account_danger_card") {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, ZestoryWarning.copy(alpha = 0.35f)),
            modifier = Modifier.zestoryScrollItemMotion(listState, "account_danger_card"),
          ) {
            Column(modifier = Modifier.padding(18.dp)) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { showDeleteSection = !showDeleteSection }
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = ZestoryWarning)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("Delete Account or Reset Data", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "Clear saved kitchen data or permanently delete account",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Icon(
                  imageVector = if (showDeleteSection) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              ZestoryCollapsibleSection(visible = showDeleteSection) {
                Column(
                  modifier = Modifier.padding(top = 12.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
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
                            Text("Transfer Household Ownership First")
                          }
                        }
                      }
                    }
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                      onClick = { viewModel.prepareAccountDeletionPlan() },
                      modifier = Modifier.weight(1f).testTag("account_review_deletion_button"),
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
                      modifier = Modifier.weight(1f).testTag("account_delete_button"),
                    ) {
                      Text("Delete / Reset")
                    }
                  }
                }
              }
            }
          }
        }
      }

      ZestoryScrollToTopButton(
        listState = listState,
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(end = 18.dp, bottom = 18.dp),
      )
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
              "This permanently clears local records and submits account deletion to the cloud server."
            } else {
              "This permanently wipes all local kitchen inventory, recipes, shopping lists, meal plans, and sessions from this device."
            },
            style = MaterialTheme.typography.bodySmall,
          )
          if (requiresReauth) {
            OutlinedTextField(
              value = reauthInput,
              onValueChange = { reauthInput = it },
              label = { Text("Verification Token") },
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
