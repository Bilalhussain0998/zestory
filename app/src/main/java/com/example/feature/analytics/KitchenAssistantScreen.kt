package com.example.feature.analytics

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.intelligence.KitchenIntelligenceAssistantEngine
import com.example.core.model.AssistantChatMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenAssistantScreen(
  viewModel: KitchenAnalyticsViewModel,
  onNavigateBack: () -> Unit,
  onNavigateRoute: (String) -> Unit,
  onOpenCommandCenter: () -> Unit = {},
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var inputQuery by remember { mutableStateOf("") }
  val snackbarHostState = remember { SnackbarHostState() }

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
            Text("Kitchen Intelligence Assistant", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text = "${state.activeHousehold?.name ?: "Personal Kitchen"} • Permission & Allergy Safe",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("assistant_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          TextButton(onClick = onOpenCommandCenter, modifier = Modifier.testTag("assistant_open_command_center")) {
            Text("Commands")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
      )
    },
    bottomBar = {
      Surface(color = ZestoryWarmSurface, tonalElevation = 4.dp) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = inputQuery,
              onValueChange = { inputQuery = it },
              placeholder = { Text("Ask about meals, waste, spending, tasks...") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("assistant_query_input"),
            )
            IconButton(
              onClick = {
                val q = inputQuery.trim()
                if (q.isNotBlank()) {
                  viewModel.submitAssistantQuery(q)
                  inputQuery = ""
                }
              },
              modifier = Modifier.testTag("assistant_send_button"),
            ) {
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send question", tint = ZestoryForestGreen)
            }
          }
        }
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Try asking:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ZestoryMutedText)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            KitchenIntelligenceAssistantEngine.suggestedQueries.forEach { prompt ->
              SuggestionChip(
                onClick = { viewModel.submitAssistantQuery(prompt) },
                label = { Text(prompt) },
              )
            }
          }
        }
      }

      items(state.assistantMessages, key = { it.id }) { msg ->
        AssistantMessageBubble(
          message = msg,
          onConfirmAction = {
            msg.proposedAction?.let { preview -> viewModel.confirmAssistantAction(msg.id, preview) }
          },
          onNavigate = { route -> onNavigateRoute(route) },
        )
      }

      if (state.isAssistantThinking) {
        item {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = ZestoryForestGreen)
            Text("Checking authorized kitchen records...", style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
          }
        }
      }
    }
  }
}

@Composable
private fun AssistantMessageBubble(
  message: AssistantChatMessage,
  onConfirmAction: () -> Unit,
  onNavigate: (String) -> Unit,
) {
  val bg = if (message.isUser) ZestoryForestGreen else ZestoryWarmSurface
  val textColor = if (message.isUser) ZestoryWarmIvory else ZestoryCharcoal

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = bg),
      border = if (message.isUser) null else BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth(0.92f),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!message.isUser) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(message.aiProvenanceLabel, style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen, fontWeight = FontWeight.SemiBold)
            if (message.distinctionTags.isNotEmpty()) {
              Text(message.distinctionTags.joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
            }
          }
        }

        Text(message.text, style = MaterialTheme.typography.bodyMedium, color = textColor)

        message.clarificationPrompt?.let { prompt ->
          Surface(color = ZestoryForestGreenSoft, shape = RoundedCornerShape(10.dp)) {
            Text(
              text = prompt,
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreen,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        if (message.safetyNotes.isNotEmpty()) {
          Surface(color = ZestoryWarningContainer, shape = RoundedCornerShape(10.dp)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              message.safetyNotes.forEach { note ->
                Text("Safety / Boundary: $note", style = MaterialTheme.typography.labelSmall, color = ZestoryCharcoal)
              }
            }
          }
        }

        if (!message.isUser && message.sourcesUsed.isNotEmpty()) {
          Text(
            text = "Sources: ${message.sourcesUsed.joinToString(", ")}",
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryMutedText,
          )
        }

        message.proposedAction?.let { preview ->
          Surface(
            color = ZestoryWarmIvory,
            border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(12.dp),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(preview.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ZestoryCharcoal)
              Text(preview.description, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
              Text(preview.stateChangeSummary, style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (preview.requiresConfirmation) {
                  Button(
                    onClick = onConfirmAction,
                    enabled = !preview.isExecuted,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                    modifier = Modifier.testTag("confirm_assistant_action_${preview.id}"),
                  ) {
                    Text(if (preview.isExecuted) "Applied" else "Confirm & Apply")
                  }
                }
                preview.targetRoute?.let { route ->
                  OutlinedButton(onClick = { onNavigate(route) }) {
                    Text("Open")
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
