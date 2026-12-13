package com.example.feature.cooking

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.AddAlarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.cooking.CookingTimerController
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryAnimatedIntCounter
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.model.ContextHelpTopic
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingTimer
import com.example.core.model.Recipe
import com.example.core.model.TimerHistoryEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrepOverviewWorkspace(
  recipe: Recipe,
  session: CookingSessionState,
  state: CookingUiState,
  viewModel: CookingViewModel,
  onStartStepByStep: () -> Unit,
) {
  val scaledById = remember(state.scalingReport) {
    state.scalingReport?.lines?.associateBy { it.ingredientId }.orEmpty()
  }
  val invByIngId = remember(state.inventoryChecks) {
    state.inventoryChecks.associateBy { it.ingredient.id }
  }

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Overview & Serving Adjuster
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(recipe.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          Text(
            "${recipe.cuisine} • Prep ${recipe.prepMinutes}m • Cook ${recipe.cookMinutes}m • ${recipe.difficulty.label}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Servings (${session.servings})", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              IconButton(
                onClick = { viewModel.setServings(session.servings - 1) },
                enabled = session.servings > 1,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_servings_minus"),
              ) {
                Icon(Icons.Outlined.Remove, contentDescription = "Decrease servings")
              }
              ZestoryAnimatedIntCounter(
                value = session.servings,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              IconButton(
                onClick = { viewModel.setServings(session.servings + 1) },
                enabled = session.servings < 24,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_servings_plus"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = "Increase servings")
              }
            }
          }
          state.scalingReport?.scalingWarnings?.firstOrNull()?.let { warn ->
            Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
              Text(warn, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(8.dp))
            }
          }
          val beginStepsInteraction = remember { MutableInteractionSource() }
          Button(
            onClick = onStartStepByStep,
            interactionSource = beginStepsInteraction,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(50.dp)
              .zestoryPressScale(beginStepsInteraction)
              .testTag("cooking_begin_steps_button"),
          ) {
            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Jump into Step-by-Step")
          }
        }
      }
    }

    // 2. Ingredient Checklist + Missing Warnings + Substitution Requests
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val checkedCount = session.checkedIngredientIds.size
          Text(
            "Ingredient Checklist ($checkedCount / ${recipe.ingredients.size})",
            style = MaterialTheme.typography.titleMedium,
            color = ZestoryForestGreenDeep,
          )
          Text(
            "Ingredients are NOT deducted yet — confirm actual amounts at the end of cooking.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          recipe.ingredients.forEach { ing ->
            val checked = ing.id in session.checkedIngredientIds
            val scaledLine = scaledById[ing.id]
            val stockCheck = invByIngId[ing.id]
            val isMissing = stockCheck?.matchStatus == RecipeIngredientStockMatch.MISSING ||
              stockCheck?.matchStatus == RecipeIngredientStockMatch.INSUFFICIENT_QUANTITY
            val motion = LocalZestoryMotionConfig.current
            val rowAlpha by animateFloatAsState(
              targetValue = if (checked) 0.68f else 1f,
              animationSpec = motion.shortTween(),
              label = "prepIngAlpha_${ing.id}",
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = rowAlpha }
                .clickable { viewModel.toggleIngredientChecked(ing.id) }
                .padding(vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = { viewModel.toggleIngredientChecked(ing.id) },
                modifier = Modifier.testTag("prep_ing_${ing.id}"),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${ing.name} — ${scaledLine?.formattedScaled ?: "as needed"}",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (checked) FontWeight.Normal else FontWeight.Medium,
                )
                if (stockCheck != null) {
                  Text(
                    text = stockCheck.availableSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isMissing) ZestoryWarning else ZestoryForestGreenDeep,
                  )
                }
              }
              TextButton(
                onClick = { viewModel.requestIngredientSubstitution(ing.name, scaledLine?.scaledQuantity, ing.unit) },
                modifier = Modifier.testTag("prep_sub_${ing.id}"),
              ) {
                Icon(Icons.Outlined.SwapHoriz, contentDescription = "Substitute ${ing.name}", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Sub", style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      }
    }

    // 3. Equipment Checklist
    item {
      val equipList = recipe.equipment.ifEmpty { listOf("Chef Knife", "Cutting Board", "Skillet / Pan") }
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Equipment Checklist", style = MaterialTheme.typography.titleMedium, color = ZestoryForestGreenDeep)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            equipList.forEach { eq ->
              val checked = eq in session.checkedEquipment
              FilterChip(
                selected = checked,
                onClick = { viewModel.toggleEquipmentChecked(eq) },
                label = { Text(eq) },
                leadingIcon = if (checked) {
                  { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                modifier = Modifier.minimumInteractiveComponentSize(),
              )
            }
          }
        }
      }
    }

    // 4. Preparation Tasks Checklist
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Preparation Checklist", style = MaterialTheme.typography.titleMedium, color = ZestoryForestGreenDeep)
          state.prepChecklist.forEach { task ->
            val checked = task in session.checkedPrepTasks
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.togglePrepTaskChecked(task) }
                .padding(vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(checked = checked, onCheckedChange = { viewModel.togglePrepTaskChecked(task) })
              Text(task, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
      }
    }

    // 5. Verified Food Safety & Handling Guidance
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = ZestoryForestGreenSoft),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = ZestoryForestGreen)
            Text("Food Safety & Cross-Contamination Guide", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
          }
          state.safetyChecklist.forEach { item ->
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.categoryLabel, style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
                Text(item.guidance, style = MaterialTheme.typography.bodySmall)
                Text(
                  "Source: ${item.sourceAttribution}",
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
}

@Composable
fun MultiTimerWorkspaceBar(
  timers: List<CookingTimer>,
  onToggleTimer: (String) -> Unit,
  onAdjustTimer: (String, Int) -> Unit,
  onCancelTimer: (String) -> Unit,
  onOpenAddCustomTimer: () -> Unit,
  onOpenHistory: () -> Unit,
) {
  val motion = LocalZestoryMotionConfig.current
  LazyRow(
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    items(timers, key = { it.id }) { timer ->
      val chipBg by animateColorAsState(
        targetValue = if (timer.isCompleted) ZestoryWarningContainer else ZestoryLeafGreenContainer,
        animationSpec = motion.shortTween(),
        label = "timerBg_${timer.id}",
      )
      val borderColor by animateColorAsState(
        targetValue = if (timer.isCompleted) ZestoryWarning.copy(alpha = 0.65f) else ZestoryForestGreen.copy(alpha = 0.45f),
        animationSpec = motion.shortTween(),
        label = "timerBorder_${timer.id}",
      )
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = chipBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.animateItem(),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
          Column {
            val stepTag = timer.stepNumber?.let { "Step $it • " } ?: "Custom • "
            Text(
              text = "$stepTag${timer.label}",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreenDeep,
              maxLines = 1,
            )
            // Keep ticking countdown crisp and static to avoid distracting jitter
            Text(
              text = if (timer.isCompleted) "DONE" else CookingTimerController.formatClock(timer.remainingSeconds),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = if (timer.isCompleted) ZestoryWarning else ZestoryForestGreen,
              modifier = if (timer.isCompleted) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            )
          }
          Spacer(Modifier.width(6.dp))
          if (!timer.isCompleted) {
            IconButton(
              onClick = { onToggleTimer(timer.id) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              AnimatedContent(
                targetState = timer.isRunning,
                transitionSpec = { fadeIn(motion.shortTween()) togetherWith fadeOut(motion.shortTween()) },
                label = "timerToggleIcon_${timer.id}",
              ) { running ->
                Icon(
                  imageVector = if (running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                  contentDescription = if (running) "Pause ${timer.label}" else "Resume ${timer.label}",
                  tint = ZestoryForestGreen,
                )
              }
            }
          }
          TextButton(
            onClick = { onAdjustTimer(timer.id, -60) },
            contentPadding = PaddingValues(horizontal = 4.dp),
          ) { Text("-1m", style = MaterialTheme.typography.labelSmall) }
          TextButton(
            onClick = { onAdjustTimer(timer.id, 60) },
            contentPadding = PaddingValues(horizontal = 4.dp),
          ) { Text("+1m", style = MaterialTheme.typography.labelSmall) }
          IconButton(
            onClick = { onCancelTimer(timer.id) },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Outlined.Close, contentDescription = "Cancel ${timer.label}", modifier = Modifier.size(16.dp))
          }
        }
      }
    }
    item {
      OutlinedButton(
        onClick = onOpenAddCustomTimer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_add_custom_timer_button"),
      ) {
        Icon(Icons.Outlined.AddAlarm, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Custom Timer")
      }
    }
    item {
      IconButton(
        onClick = onOpenHistory,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_timer_history_button"),
      ) {
        Icon(Icons.Outlined.History, contentDescription = "Timer history", tint = ZestoryForestGreen)
      }
    }
  }
}

@Composable
fun StepVisualReferenceCard(
  visualRes: Int?,
  description: String,
  onClickZoom: () -> Unit,
) {
  if (visualRes == null || visualRes == 0) return
  Card(
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClickZoom),
  ) {
    Row(
      modifier = Modifier.padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Image(
        painter = painterResource(id = visualRes),
        contentDescription = description,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .size(68.dp)
          .clip(RoundedCornerShape(10.dp)),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text("Visual Step Reference", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
        Text(description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
      }
      Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom visual guide", tint = ZestoryForestGreen)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContextualHelpAndVoiceStrip(
  isVoiceActive: Boolean,
  voiceStatus: String?,
  isLoadingHelp: Boolean,
  onToggleVoice: () -> Unit,
  onSubmitVoiceCommandText: (String) -> Unit,
  onSelectTopic: (ContextHelpTopic) -> Unit,
) {
  var typedVoiceCmd by remember { mutableStateOf("") }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Quick Step Help & Hands-Free Voice", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
      OutlinedButton(
        onClick = onToggleVoice,
        shape = RoundedCornerShape(50),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_voice_toggle_button"),
      ) {
        Icon(
          imageVector = if (isVoiceActive) Icons.Outlined.MicOff else Icons.Outlined.Mic,
          contentDescription = if (isVoiceActive) "Stop voice assistant" else "Start voice assistant",
          tint = if (isVoiceActive) ZestoryWarning else ZestoryForestGreen,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(if (isVoiceActive) "Stop Mic" else "Voice Off")
      }
    }

    ZestoryCollapsibleSection(visible = isVoiceActive) {
      Surface(shape = RoundedCornerShape(12.dp), color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = voiceStatus ?: "Voice commands ready — try 'Next step', 'Start timer 5 minutes', or 'Repeat'.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreenDeep,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = typedVoiceCmd,
              onValueChange = { typedVoiceCmd = it },
              label = { Text("Type command if mic unavailable") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("cooking_voice_text_input"),
            )
            Button(
              onClick = {
                if (typedVoiceCmd.isNotBlank()) {
                  onSubmitVoiceCommandText(typedVoiceCmd)
                  typedVoiceCmd = ""
                }
              },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_voice_text_send"),
            ) { Text("Run") }
          }
        }
      }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      ContextHelpTopic.entries.forEach { topic ->
        FilterChip(
          selected = false,
          enabled = !isLoadingHelp,
          onClick = { onSelectTopic(topic) },
          label = { Text(topic.label, style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("cooking_help_${topic.name}"),
        )
      }
    }
  }
}

@Composable
fun AddCustomTimerDialog(
  onDismiss: () -> Unit,
  onStartTimer: (label: String, minutes: Int) -> Unit,
) {
  var label by remember { mutableStateOf("Simmer / Check") }
  var minutesText by remember { mutableStateOf("5") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Start Custom Timer") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = label,
          onValueChange = { label = it },
          label = { Text("Timer Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = minutesText,
          onValueChange = { minutesText = it },
          label = { Text("Minutes (1-240)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val mins = minutesText.toIntOrNull()?.coerceIn(1, 240) ?: 5
          onStartTimer(label, mins)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Start Timer") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TimerHistorySheet(
  history: List<TimerHistoryEvent>,
  onDismiss: () -> Unit,
) {
  val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item {
        Text("Session Timer History", style = MaterialTheme.typography.titleLarge)
      }
      if (history.isEmpty()) {
        item {
          Text("No timer events logged yet in this session.", style = MaterialTheme.typography.bodyMedium)
        }
      } else {
        items(history, key = { it.id }) { ev ->
          Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
              Column(modifier = Modifier.weight(1f)) {
                Text("${ev.timerLabel} — ${ev.eventType.label}", style = MaterialTheme.typography.labelLarge)
                Text(ev.detail, style = MaterialTheme.typography.bodySmall)
              }
              Text(fmt.format(Date(ev.occurredAtMillis)), style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
