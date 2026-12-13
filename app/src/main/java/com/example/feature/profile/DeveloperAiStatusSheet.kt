package com.example.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderConfig
import com.example.core.ai.config.ProviderConfigStatus
import com.example.core.ai.config.ProviderObservabilityRecord
import com.example.core.ai.gateway.AiUsageSnapshot
import com.example.core.common.AppConfig
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeveloperAiStatusSheet(
  operatingMode: AiOperatingMode,
  providerConfigs: List<AiProviderConfig>,
  observability: Map<String, ProviderObservabilityRecord>,
  usageSnapshot: AiUsageSnapshot,
  statusResolver: (AiProviderConfig) -> ProviderConfigStatus,
  onSelectMode: (AiOperatingMode) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Developer AI & Provider Status", style = MaterialTheme.typography.titleLarge)
            Text(
              text = "Environment: ${if (AppConfig.isBackendConfigured) "Backend Configured" else "Local Dev (No Secrets on Client)"}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(onClick = onDismiss) { Text("Done") }
        }
      }

      // Operating Mode Switcher
      item {
        Card(
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AI Execution Mode", style = MaterialTheme.typography.titleMedium)
            Text(
              text = operatingMode.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = operatingMode == AiOperatingMode.UNCONFIGURED,
                onClick = { onSelectMode(AiOperatingMode.UNCONFIGURED) },
                label = { Text("Unconfigured") },
                leadingIcon = { Icon(Icons.Outlined.CloudOff, contentDescription = null) },
                modifier = Modifier.testTag("dev_mode_unconfigured"),
              )
              FilterChip(
                selected = operatingMode == AiOperatingMode.DEMO_SIMULATED,
                onClick = { onSelectMode(AiOperatingMode.DEMO_SIMULATED) },
                label = { Text("Simulated Demo") },
                leadingIcon = { Icon(Icons.Outlined.Science, contentDescription = null) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ZestoryLeafGreenContainer,
                  selectedLabelColor = ZestoryForestGreenDeep,
                ),
                modifier = Modifier.testTag("dev_mode_demo"),
              )
              FilterChip(
                selected = operatingMode == AiOperatingMode.CONNECTED,
                onClick = { onSelectMode(AiOperatingMode.CONNECTED) },
                enabled = AppConfig.isBackendConfigured,
                label = { Text(if (AppConfig.isBackendConfigured) "Connected" else "Connected (Needs Gateway URL)") },
                leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
                modifier = Modifier.testTag("dev_mode_connected"),
              )
            }
          }
        }
      }

      // Usage & Fair-Use Telemetry (never shows secret keys or fabricated costs)
      item {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = ZestoryForestGreenSoft,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("AI Telemetry & Fair-Use Monitor (Free Access)", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
            Text(
              text = "Requests: ${usageSnapshot.totalRequests} (OK: ${usageSnapshot.successfulRequests}, Failed: ${usageSnapshot.failedRequests}, Cache Hits: ${usageSnapshot.cacheSavedRequests})",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreen,
            )
            Text(
              text = "Avg Latency: ${usageSnapshot.averageLatencyMs}ms • Tokens: ${usageSnapshot.knownPromptTokens ?: "Awaiting live provider"} • Est. Cost: ${usageSnapshot.estimatedCostUsd ?: "Not configured"}",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreen,
            )
          }
        }
      }

      // Registered Providers
      items(providerConfigs, key = { it.providerId }) { cfg ->
        val status = statusResolver(cfg)
        val obs = observability[cfg.providerId]
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(cfg.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
              Spacer(Modifier.width(8.dp))
              Surface(
                shape = RoundedCornerShape(50),
                color = when (status) {
                  ProviderConfigStatus.READY -> ZestoryLeafGreenContainer
                  ProviderConfigStatus.DEMO_MODE_ONLY -> ZestoryForestGreenSoft
                  else -> ZestoryWarningContainer
                },
              ) {
                Text(
                  text = status.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (status == ProviderConfigStatus.AWAITING_BACKEND_CREDENTIALS) ZestoryWarning else ZestoryForestGreenDeep,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
            Text(
              text = "Capabilities: ${cfg.capabilities.joinToString { it.label }}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Model placeholder: ${cfg.modelIdentifier} • Timeout: ${cfg.timeoutMs}ms • Retries: ${cfg.retryPolicy.maxAttempts}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!AppConfig.isBackendConfigured) {
              Text(
                text = "Missing server config: ${cfg.missingConfiguration.joinToString()}",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryWarning,
              )
            }
            obs?.lastErrorMessage?.let { err ->
              Text(
                text = "Last status notice (${obs.lastRequestId}): $err",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryWarning,
              )
            }
            obs?.lastSuccessTimestampMs?.let { ts ->
              Text(
                text = "Last success: req ${obs.lastRequestId} ($ts)",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreen,
              )
            }
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
