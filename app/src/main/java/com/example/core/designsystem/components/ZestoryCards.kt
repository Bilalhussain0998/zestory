package com.example.core.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.visualization.VisualizationQualityTier

@Composable
fun EditorialRecipeCard(
  title: String,
  cuisine: String,
  cookMinutes: Int,
  dietaryLabel: String?,
  availabilitySummary: String?,
  @DrawableRes imageRes: Int,
  isSaved: Boolean,
  onClick: () -> Unit,
  onToggleSave: () -> Unit,
  modifier: Modifier = Modifier,
  compact: Boolean = false,
  testTag: String = "recipe_card",
  remoteImageUrl: String? = null,
) {
  val motion = LocalZestoryMotionConfig.current
  val cardInteraction = remember { MutableInteractionSource() }
  val isPressed by cardInteraction.collectIsPressedAsState()
  val cardElevation by animateDpAsState(
    targetValue = if (isPressed) 3.dp else 1.dp,
    animationSpec = motion.shortTween(),
    label = "recipeCardElevation",
  )

  Card(
    modifier = modifier
      .zestoryPressScale(cardInteraction)
      .clip(MaterialTheme.shapes.large)
      .semantics(mergeDescendants = true) {
        stateDescription = if (isSaved) "Saved recipe" else "Not saved"
      }
      .clickable(
        interactionSource = cardInteraction,
        indication = androidx.compose.material3.ripple(),
        onClick = onClick,
      )
      .testTag(testTag),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.6f)),
    elevation = CardDefaults.cardElevation(defaultElevation = cardElevation),
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(if (compact) 132.dp else 172.dp),
      ) {
        ZestoryFoodImage(
          title = title,
          imageRes = imageRes,
          remoteImageUrl = remoteImageUrl,
          qualityTier = if (compact) VisualizationQualityTier.LOW else VisualizationQualityTier.STANDARD,
          modifier = Modifier.matchParentSize(),
        )
        Box(
          modifier = Modifier
            .matchParentSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                startY = 120f,
              ),
            ),
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Top,
        ) {
          if (dietaryLabel != null) {
            Surface(
              shape = RoundedCornerShape(50),
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            ) {
              Text(
                text = dietaryLabel,
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreenDeep,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          } else {
            Spacer(Modifier.width(1.dp))
          }

          val saveBg by animateColorAsState(
            targetValue = if (isSaved) ZestoryLeafGreenContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            animationSpec = motion.shortTween(),
            label = "saveBg_$testTag",
          )
          val saveIconScale by animateFloatAsState(
            targetValue = if (isSaved && !motion.isReducedMotion) 1.12f else 1f,
            animationSpec = motion.snappySpring(),
            label = "saveIconScale_$testTag",
          )
          Surface(
            shape = CircleShape,
            color = saveBg,
          ) {
            IconButton(
              onClick = onToggleSave,
              modifier = Modifier
                .size(36.dp)
                .minimumInteractiveComponentSize()
                .testTag("${testTag}_save_button"),
            ) {
              AnimatedContent(
                targetState = isSaved,
                transitionSpec = { motion.statusContentTransform() },
                label = "saveIconContent_$testTag",
              ) { saved ->
                Icon(
                  imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                  contentDescription = if (saved) "Remove from saved" else "Save recipe",
                  tint = ZestoryForestGreen,
                  modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                      scaleX = saveIconScale
                      scaleY = saveIconScale
                    },
                )
              }
            }
          }
        }
      }

      Column(modifier = Modifier.padding(14.dp)) {
        Text(
          text = title,
          style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.Schedule,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = "${cookMinutes}m",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = "• $cuisine",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (availabilitySummary != null) {
          Spacer(Modifier.height(8.dp))
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = ZestoryLeafGreenContainer,
          ) {
            Text(
              text = availabilitySummary,
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreenDeep,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }
    }
  }
}
