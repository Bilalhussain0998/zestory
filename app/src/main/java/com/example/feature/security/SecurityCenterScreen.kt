package com.example.feature.security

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.SecurityAuditSeverity
import com.example.core.model.SensitiveOperationType
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SecurityCenterScreen(
  viewModel: SecurityPrivacyViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var showReauthDialog by remember { mutableStateOf(false) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Security & Integrity Center") },
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("security_center_back"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
          }
        },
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
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        state.statusMessage?.let { msg ->
          item {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = ZestoryLeafGreenContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(msg, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreenDeep, modifier = Modifier.padding(12.dp))
            }
          }
        }

        // 1. Keystore Vault, Transport & Backup Security
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("Keystore, Transport & Backup Recovery", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = if (state.summary?.isKeystoreVaultActive == true) {
                  "Android Keystore AES-256-GCM vault protects session tokens and is excluded from cloud auto-backup."
                } else {
                  "Session tokens stored in isolated memory/vault."
                },
                style = MaterialTheme.typography.bodySmall,
              )
              Text(
                text = "Network Transport: ${state.networkPinningSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Surface(shape = RoundedCornerShape(12.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                  text = "Backup Passphrase Notice: Encrypted .zestory.json snapshots use PBKDF2 + AES-GCM. Zestory does not store or recover forgotten backup passphrases.",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryWarning,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }
          }
        }

        // 2. Active Sessions & Re-Authentication Challenges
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = ZestoryForestGreen)
                  Spacer(Modifier.width(8.dp))
                  Text("Sessions & Re-Authentication", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                  onClick = viewModel::validateCurrentSession,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("security_validate_session_btn"),
                ) {
                  Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Verify")
                }
              }
              if (state.sessions.isEmpty()) {
                Text(
                  text = "Guest Mode Active — no remote authentication tokens stored on this device.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                state.sessions.forEach { sess ->
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Row(
                      modifier = Modifier.padding(12.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text("${sess.deviceName} (${sess.authMethod.name})", style = MaterialTheme.typography.labelLarge)
                        Text(
                          text = if (sess.isRevoked) "Revoked" else "Active Session",
                          style = MaterialTheme.typography.labelSmall,
                          color = if (sess.isRevoked) ZestoryWarning else ZestoryForestGreen,
                        )
                      }
                      if (!sess.isRevoked) {
                        OutlinedButton(onClick = { viewModel.revokeSession(sess.sessionId) }) {
                          Text("Revoke")
                        }
                      }
                    }
                  }
                }
              }
              Button(
                onClick = { showReauthDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("security_issue_reauth_btn"),
              ) {
                Text("Generate Re-Auth Verification Token")
              }
              state.latestReauthToken?.let { tok ->
                Surface(shape = RoundedCornerShape(10.dp), color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
                  Text(
                    text = "Token ${tok.tokenId} ready for ${tok.operationType.label} (${tok.verificationMethod})",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreenDeep,
                    modifier = Modifier.padding(10.dp),
                  )
                }
              }
            }
          }
        }

        // 3. Sanitized Security Audit Events
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.Security, contentDescription = null, tint = ZestoryForestGreen)
              Spacer(Modifier.width(8.dp))
              Text("Sanitized Security Audit Log (${state.auditEvents.size})", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(
              onClick = viewModel::clearDiagnosticLogs,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("security_clear_diag_btn"),
            ) {
              Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Clear Diag")
            }
          }
        }

        if (state.auditEvents.isEmpty()) {
          item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
              Text(
                text = "No security audit events recorded yet.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
              )
            }
          }
        } else {
          items(state.auditEvents.take(40), key = { it.eventId }) { ev ->
            val sevColor = when (ev.severity) {
              SecurityAuditSeverity.HIGH, SecurityAuditSeverity.WARNING -> ZestoryWarning
              SecurityAuditSeverity.INFO -> ZestoryForestGreen
            }
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text(ev.eventType.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = sevColor)
                  Text(ev.outcome, style = MaterialTheme.typography.labelSmall, color = sevColor)
                }
                Text(ev.sanitizedDetail, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Text(
                  text = "Target: ${ev.targetResource} • ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ev.createdAtMillis))}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showReauthDialog) {
    AlertDialog(
      onDismissRequest = { showReauthDialog = false },
      title = { Text("Issue Sensitive Operation Token") },
      text = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          SensitiveOperationType.entries.forEach { op ->
            OutlinedButton(
              onClick = {
                viewModel.issueReauthChallenge(op, "In-App Explicit Confirmation")
                showReauthDialog = false
              },
            ) {
              Text(op.label)
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showReauthDialog = false }) { Text("Cancel") }
      },
    )
  }
}
