package com.example.feature.cooking

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.cooking.CookingTimerController
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CookingTimer

/**
 * Contextual Kitchen Companion quick access dock shown above the existing 5-tab bar
 * whenever a cooking session or timer is active, preserving session state when minimized.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KitchenCompanionBar(
  activeSession: CookingSessionState?,
  activeTimers: List<CookingTimer>,
  recentSessions: List<CookingSessionState>,
  onResumeSession: (String) -> Unit,
  onToggleTimer: (String) -> Unit,
  onOpenCookingAssistant: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (activeSession == null && activeTimers.isEmpty()) return

  var expanded by remember { mutableStateOf(false) }
  val runningOrPendingTimers = activeTimers.filter { !it.isCompleted }
  val hasRunningTimer = runningOrPendingTimers.any { it.isRunning }
  val motion = LocalZestoryMotionConfig.current
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = motion.snappySpring(),
    label = "companionChevron",
  )
  val dotAlpha = if (hasRunningTimer && motion.allowShimmerSweep) {
    val inf = rememberInfiniteTransition(label = "companionPulse")
    val a by inf.animateFloat(
      initialValue = 0.45f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
      label = "companionDotAlpha",
    )
    a
  } else 1f
  val resumeInteraction = remember { MutableInteractionSource() }

  Surface(
    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
    color = ZestoryLeafGreenContainer,
    border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.35f)),
    shadowElevation = 6.dp,
    modifier = modifier
      .fillMaxWidth()
      .testTag("kitchen_companion_bar"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { expanded = !expanded },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(contentAlignment = Alignment.TopEnd) {
            Icon(Icons.Outlined.Restaurant, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
            if (hasRunningTimer) {
              Box(
                modifier = Modifier
                  .size(7.dp)
                  .graphicsLayer { alpha = dotAlpha }
                  .clip(CircleShape)
                  .background(ZestoryLeafGreen),
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = activeSession?.recipeTitle ?: "Active Kitchen Timers",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = ZestoryForestGreenDeep,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            val stepSummary = activeSession?.let {
              "Step ${it.currentStepIndex + 1} • ${it.status.label}"
            } ?: ""
            val timerSummary = if (runningOrPendingTimers.isNotEmpty()) {
              val t = runningOrPendingTimers.first()
              " • ${t.label} ${CookingTimerController.formatClock(t.remainingSeconds)}"
            } else ""
            Text(
              text = "$stepSummary$timerSummary".trim(' ', '•'),
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
              maxLines = 1,
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (activeSession != null) {
            Button(
              onClick = { onResumeSession(activeSession.recipeId) },
              interactionSource = resumeInteraction,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .height(36.dp)
                .zestoryPressScale(resumeInteraction)
                .testTag("companion_resume_button"),
            ) {
              Text(
                text = if (activeSession.status == CookingSessionStatus.PAUSED) "Resume" else "Open",
                style = MaterialTheme.typography.labelSmall,
              )
            }
          }
          IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("companion_expand_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ExpandMore,
              contentDescription = if (expanded) "Minimize companion" else "Expand companion",
              tint = ZestoryForestGreenDeep,
              modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
          }
        }
      }

      ZestoryCollapsibleSection(visible = expanded) {
        Column(
          modifier = Modifier.padding(top = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (activeTimers.isNotEmpty()) {
            Text("Active Timers (${activeTimers.size})", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              activeTimers.forEach { t ->
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = if (t.isCompleted) ZestoryWarningContainer else MaterialTheme.colorScheme.surface,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(14.dp), tint = ZestoryForestGreen)
                    Text(
                      "${t.label}: ${CookingTimerController.formatClock(t.remainingSeconds)}",
                      style = MaterialTheme.typography.labelSmall,
                    )
                    if (!t.isCompleted) {
                      IconButton(onClick = { onToggleTimer(t.id) }, modifier = Modifier.size(26.dp)) {
                        Icon(
                          imageVector = if (t.isRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                          contentDescription = "Toggle timer",
                          modifier = Modifier.size(14.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (activeSession != null) {
              OutlinedButton(
                onClick = { onResumeSession(activeSession.recipeId) },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Outlined.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Checklist & Steps", style = MaterialTheme.typography.labelSmall)
              }
            }
            OutlinedButton(
              onClick = onOpenCookingAssistant,
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Kitchen Assistant", style = MaterialTheme.typography.labelSmall)
            }
          }

          val completedOrRecent = recentSessions.filter { it.sessionId != activeSession?.sessionId }.take(2)
          if (completedOrRecent.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(14.dp), tint = ZestoryForestGreen)
              Text(
                "Recent: ${completedOrRecent.joinToString(" • ") { "${it.recipeTitle} (${it.status.label})" }}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}
