package com.example.feature.security

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.model.ConsentCategory
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsentManagementScreen(
  viewModel: SecurityPrivacyViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var disclosureCategory by remember { mutableStateOf<ConsentCategory?>(null) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Consent Management") },
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("consent_mgmt_back"),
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
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = ZestoryLeafGreenContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
              Icon(Icons.AutoMirrored.Outlined.FactCheck, contentDescription = null, tint = ZestoryForestGreenDeep)
              Spacer(Modifier.width(10.dp))
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "Independent, Non-Bundled Privacy Controls",
                  style = MaterialTheme.typography.titleSmall,
                  color = ZestoryForestGreenDeep,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "Each purpose below is controlled separately and can be granted or revoked at any time. Policy version: ${state.governancePrefs.consentPolicyVersion}.",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreenDeep,
                )
              }
            }
          }
        }

        state.statusMessage?.let { msg ->
          item {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.secondaryContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
          }
        }

        val orderedRecords = if (state.consentRecords.isNotEmpty()) {
          state.consentRecords
        } else {
          emptyList()
        }

        items(orderedRecords, key = { it.category.name }) { record ->
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(record.category.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                  Text(
                    text = if (record.isOptional) "Optional • Separate Consent" else "Required for Local App Storage",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
                  )
                }
                Switch(
                  checked = record.isGranted,
                  enabled = record.isOptional,
                  onCheckedChange = { checked -> viewModel.toggleConsent(record.category, checked) },
                  colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
                  modifier = Modifier.testTag("consent_switch_${record.category.name.lowercase()}"),
                )
              }
              Text(record.purposeSummary, style = MaterialTheme.typography.bodySmall)
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "v${record.policyVersion} • Updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(record.decidedAtMillis))}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                  onClick = { disclosureCategory = record.category },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Outlined.Info, contentDescription = null)
                  Spacer(Modifier.width(4.dp))
                  Text("Details")
                }
              }
            }
          }
        }
      }
    }
  }

  disclosureCategory?.let { cat ->
    AlertDialog(
      onDismissRequest = { disclosureCategory = null },
      title = { Text(cat.title) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(cat.purposeSummary, style = MaterialTheme.typography.bodyMedium)
          Text(cat.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(onClick = { disclosureCategory = null }) { Text("Close") }
      },
    )
  }
}
