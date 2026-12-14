package com.example.core.designsystem.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.designsystem.theme.ZestoryWarmSurfaceVariant
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tactile spring press scale applied cleanly on the GPU layer without affecting layout measurements
 * or blocking Material ripples. Automatically flattens to 1.0f when Reduced Motion is active.
 */
fun Modifier.zestoryPressScale(
  interactionSource: MutableInteractionSource,
  enabled: Boolean = true,
  pressedScale: Float? = null,
): Modifier = composed {
  val motion = LocalZestoryMotionConfig.current
  val isPressed by interactionSource.collectIsPressedAsState()
  val targetScale = if (enabled && isPressed) pressedScale ?: motion.pressScaleFactor else 1f
  val scale by animateFloatAsState(
    targetValue = targetScale,
    animationSpec = motion.snappySpring(),
    label = "zestoryPressScale",
  )
  this.graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}

/**
 * Scroll-driven card reveal & depth interpolation bound to a vertical [LazyListState].
 * Runs purely on the GPU [graphicsLayer] using [derivedStateOf] so scrolling stays 60fps.
 * Keeps alpha >= 0.80f so TalkBack and Compose UI tests never view partially-visible cards as hidden.
 */
fun Modifier.zestoryScrollItemMotion(
  listState: LazyListState,
  itemKey: Any,
): Modifier = composed {
  val motion = LocalZestoryMotionConfig.current
  if (motion.isReducedMotion || motion.mode == ZestoryMotionMode.SIMPLIFIED) {
    return@composed this
  }
  val visibilityProgress by remember(listState, itemKey) {
    derivedStateOf {
      val layout = listState.layoutInfo
      val itemInfo = layout.visibleItemsInfo.firstOrNull { it.key == itemKey }
        ?: return@derivedStateOf 1f
      val viewportHeight = (layout.viewportEndOffset - layout.viewportStartOffset).coerceAtLeast(1)
      val distanceFromBottom = layout.viewportEndOffset - itemInfo.offset
      val revealSpan = (viewportHeight * 0.28f).coerceAtLeast(120f)
      (distanceFromBottom / revealSpan).coerceIn(0f, 1f)
    }
  }
  val smoothProgress by animateFloatAsState(
    targetValue = visibilityProgress,
    animationSpec = motion.snappySpring(),
    label = "zestoryScrollReveal",
  )
  this.graphicsLayer {
    val p = smoothProgress.coerceIn(0f, 1f)
    val scale = 0.96f + 0.04f * p
    scaleX = scale
    scaleY = scale
    translationY = (1f - p) * 20f
    alpha = 0.82f + 0.18f * p
  }
}

/**
 * Horizontal carousel card scroll motion: subtly emphasizes cards near the viewport focal zone
 * and smoothly scales cards sliding in/out along the edges.
 */
fun Modifier.zestoryCarouselItemMotion(
  rowState: LazyListState,
  itemKey: Any,
): Modifier = composed {
  val motion = LocalZestoryMotionConfig.current
  if (motion.isReducedMotion) {
    return@composed this
  }
  val scaleTarget by remember(rowState, itemKey) {
    derivedStateOf {
      val layout = rowState.layoutInfo
      val itemInfo = layout.visibleItemsInfo.firstOrNull { it.key == itemKey }
        ?: return@derivedStateOf 1f
      val viewportWidth = (layout.viewportEndOffset - layout.viewportStartOffset).coerceAtLeast(1)
      val itemCenter = itemInfo.offset + itemInfo.size * 0.5f
      val viewportCenter = layout.viewportStartOffset + viewportWidth * 0.44f
      val normalizedDist = (kotlin.math.abs(itemCenter - viewportCenter) / (viewportWidth * 0.72f))
        .coerceIn(0f, 1f)
      1f - normalizedDist * 0.045f
    }
  }
  val animatedScale by animateFloatAsState(
    targetValue = scaleTarget,
    animationSpec = motion.snappySpring(),
    label = "zestoryCarouselScale",
  )
  this.graphicsLayer {
    scaleX = animatedScale
    scaleY = animatedScale
  }
}

/**
 * Scroll-linked parallax shift for hero photography when scrolling the top item off-screen.
 */
fun Modifier.zestoryParallaxHeader(
  listState: LazyListState,
  heroItemIndex: Int = 0,
  factor: Float = 0.32f,
  maxShiftPx: Float = 64f,
): Modifier = composed {
  val motion = LocalZestoryMotionConfig.current
  if (!motion.allowParallax) {
    return@composed this
  }
  val offsetPx by remember(listState, heroItemIndex) {
    derivedStateOf {
      if (listState.firstVisibleItemIndex > heroItemIndex) {
        maxShiftPx
      } else if (listState.firstVisibleItemIndex == heroItemIndex) {
        (listState.firstVisibleItemScrollOffset * factor).coerceIn(0f, maxShiftPx)
      } else {
        0f
      }
    }
  }
  this.graphicsLayer {
    translationY = offsetPx
    val progress = (offsetPx / maxShiftPx).coerceIn(0f, 1f)
    scaleX = 1f + 0.04f * progress
    scaleY = 1f + 0.04f * progress
  }
}

/**
 * Animated floating quick-return button that glides into view once the user scrolls past the top fold.
 */
@Composable
fun ZestoryScrollToTopButton(
  listState: LazyListState,
  modifier: Modifier = Modifier,
  showAfterItemIndex: Int = 2,
) {
  val motion = LocalZestoryMotionConfig.current
  val scope = rememberCoroutineScope()
  val isVisible by remember(listState, showAfterItemIndex) {
    derivedStateOf {
      listState.firstVisibleItemIndex >= showAfterItemIndex ||
        (listState.firstVisibleItemIndex == showAfterItemIndex - 1 && listState.firstVisibleItemScrollOffset > 360)
    }
  }

  AnimatedVisibility(
    visible = isVisible,
    enter = if (motion.isReducedMotion) {
      fadeIn(tween(0))
    } else {
      fadeIn(tween(motion.shortDurationMs)) + scaleIn(initialScale = 0.82f, animationSpec = motion.snappySpring())
    },
    exit = if (motion.isReducedMotion) {
      fadeOut(tween(0))
    } else {
      fadeOut(tween(motion.shortDurationMs)) + scaleOut(targetScale = 0.82f)
    },
    modifier = modifier,
  ) {
    val interaction = remember { MutableInteractionSource() }
    SmallFloatingActionButton(
      onClick = {
        scope.launch {
          if (motion.isReducedMotion) {
            listState.scrollToItem(0)
          } else {
            listState.animateScrollToItem(0)
          }
        }
      },
      containerColor = ZestoryForestGreen,
      contentColor = Color.White,
      shape = CircleShape,
      interactionSource = interaction,
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .zestoryPressScale(interaction)
        .testTag("zestory_scroll_top_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.KeyboardArrowUp,
        contentDescription = "Scroll to top",
      )
    }
  }
}

/**
 * Subtle one-time staggered reveal for dashboard/list blocks.
 * Preserves semantic presence on first frame so UI tests and TalkBack never stall waiting on hidden nodes,
 * and plays only once per `entranceKey` so tab returns stay fast and calm.
 */
@Composable
fun ZestoryStaggeredEntrance(
  entranceKey: String,
  index: Int,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val motion = LocalZestoryMotionConfig.current
  var hasPlayed by rememberSaveable(entranceKey) { mutableStateOf(false) }

  val shouldAnimate = motion.allowStaggeredReveal && !hasPlayed
  val progress = remember(entranceKey, shouldAnimate) {
    Animatable(if (shouldAnimate) 0f else 1f)
  }

  LaunchedEffect(entranceKey, shouldAnimate) {
    if (shouldAnimate) {
      val cappedIndex = index.coerceIn(0, motion.maxStaggerItems)
      val staggerMs = cappedIndex * motion.staggerStepDelayMs
      if (staggerMs > 0) delay(staggerMs.toLong())
      progress.animateTo(1f, animationSpec = motion.mediumTween())
      hasPlayed = true
    } else if (progress.value < 1f) {
      progress.snapTo(1f)
    }
  }

  val p = progress.value
  Box(
    modifier = modifier.graphicsLayer {
      alpha = 0.85f + 0.15f * p
      translationY = (1f - p) * 14f
    },
  ) {
    content()
  }
}

/**
 * Smooth collapsible container used for filter drawers, dashboard widgets, bulk toolbars, and checklists.
 */
@Composable
fun ZestoryCollapsibleSection(
  visible: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val motion = LocalZestoryMotionConfig.current
  AnimatedVisibility(
    visible = visible,
    enter = motion.expandEnterTransition(),
    exit = motion.collapseExitTransition(),
    modifier = modifier,
  ) {
    content()
  }
}

/**
 * Animated counter display with vertical directional flip when numeric counts change
 * (servings, selection tray count, shopping progress count, notification badge count).
 */
@Composable
fun ZestoryAnimatedIntCounter(
  value: Int,
  format: (Int) -> String = { it.toString() },
  style: TextStyle = MaterialTheme.typography.titleMedium,
  color: Color = MaterialTheme.colorScheme.onSurface,
  fontWeight: FontWeight? = null,
  modifier: Modifier = Modifier,
) {
  val motion = LocalZestoryMotionConfig.current
  AnimatedContent(
    targetState = value,
    transitionSpec = {
      motion.numericFlipTransform(increasing = targetState >= initialState)
    },
    label = "zestoryAnimatedIntCounter",
    modifier = modifier,
  ) { count ->
    Text(
      text = format(count),
      style = style,
      color = color,
      fontWeight = fontWeight,
    )
  }
}

/**
 * Animated status label/banner swap without layout jitter.
 */
@Composable
fun ZestoryAnimatedStatusText(
  text: String,
  style: TextStyle = MaterialTheme.typography.labelMedium,
  color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  maxLines: Int = 2,
  modifier: Modifier = Modifier,
) {
  val motion = LocalZestoryMotionConfig.current
  AnimatedContent(
    targetState = text,
    transitionSpec = { motion.statusContentTransform() },
    label = "zestoryStatusText",
    modifier = modifier,
  ) { label ->
    Text(
      text = label,
      style = style,
      color = color,
      maxLines = maxLines,
    )
  }
}

/**
 * Restrained shimmer placeholder tuned to Zestory Warm Ivory & Warm Surface Variant.
 * Automatically renders a calm static muted surface when Reduced Motion or Battery/Low-RAM mode is active.
 */
@Composable
fun ZestoryShimmerBox(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(12.dp),
  baseColor: Color = ZestoryWarmSurfaceVariant.copy(alpha = 0.72f),
  highlightColor: Color = ZestoryWarmSurface.copy(alpha = 0.92f),
) {
  val motion = LocalZestoryMotionConfig.current
  if (!motion.allowShimmerSweep) {
    Box(
      modifier = modifier
        .clip(shape)
        .background(baseColor),
    )
    return
  }

  val transition = rememberInfiniteTransition(label = "zestoryShimmer")
  val shift by transition.animateFloat(
    initialValue = -0.35f,
    targetValue = 1.35f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1250, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "zestoryShimmerShift",
  )

  val brush = Brush.linearGradient(
    colors = listOf(baseColor, highlightColor, baseColor),
    start = Offset(shift * 500f - 220f, 0f),
    end = Offset(shift * 500f + 220f, 160f),
  )

  Box(
    modifier = modifier
      .clip(shape)
      .background(brush),
  )
}

@Composable
fun ZestoryRecipeCardSkeleton(
  modifier: Modifier = Modifier,
  compact: Boolean = false,
) {
  Card(
    modifier = modifier.testTag("zestory_recipe_skeleton"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.45f)),
  ) {
    Column {
      ZestoryShimmerBox(
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(if (compact) 132.dp else 172.dp),
      )
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ZestoryShimmerBox(modifier = Modifier.fillMaxWidth(0.78f).height(18.dp), shape = RoundedCornerShape(6.dp))
        ZestoryShimmerBox(modifier = Modifier.fillMaxWidth(0.45f).height(14.dp), shape = RoundedCornerShape(6.dp))
        ZestoryShimmerBox(modifier = Modifier.fillMaxWidth(0.55f).height(24.dp), shape = RoundedCornerShape(8.dp))
      }
    }
  }
}

@Composable
fun ZestoryInventoryRowSkeleton(modifier: Modifier = Modifier) {
  Card(
    modifier = modifier.fillMaxWidth().testTag("zestory_inventory_skeleton"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.45f)),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      ZestoryShimmerBox(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(12.dp))
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ZestoryShimmerBox(modifier = Modifier.fillMaxWidth(0.6f).height(16.dp), shape = RoundedCornerShape(6.dp))
        ZestoryShimmerBox(modifier = Modifier.fillMaxWidth(0.4f).height(12.dp), shape = RoundedCornerShape(6.dp))
      }
      ZestoryShimmerBox(modifier = Modifier.width(64.dp).height(26.dp), shape = RoundedCornerShape(50))
    }
  }
}

/**
 * Stage-based AI Recipe / Intelligence busy card that ONLY renders while an honest in-flight
 * operation (`isGenerating == true`) is running — never simulates progress percentages.
 */
@Composable
fun ZestoryAiThinkingCard(
  stageLabel: String,
  detailText: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = ZestoryForestGreenSoft,
    border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.35f)),
    modifier = modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {}
      .testTag("zestory_ai_thinking_card"),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = CircleShape, color = ZestoryForestGreen.copy(alpha = 0.14f), modifier = Modifier.size(32.dp)) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Outlined.AutoAwesome,
              contentDescription = null,
              tint = ZestoryForestGreen,
              modifier = Modifier.size(18.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          ZestoryAnimatedStatusText(
            text = stageLabel,
            style = MaterialTheme.typography.titleSmall,
            color = ZestoryForestGreenDeep,
          )
          Text(
            text = detailText,
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
          )
        }
      }
      ZestoryShimmerBox(
        modifier = Modifier.fillMaxWidth(0.86f).height(14.dp),
        shape = RoundedCornerShape(6.dp),
        baseColor = ZestoryForestGreen.copy(alpha = 0.12f),
        highlightColor = ZestoryForestGreen.copy(alpha = 0.24f),
      )
      ZestoryShimmerBox(
        modifier = Modifier.fillMaxWidth(0.62f).height(12.dp),
        shape = RoundedCornerShape(6.dp),
        baseColor = ZestoryForestGreen.copy(alpha = 0.10f),
        highlightColor = ZestoryForestGreen.copy(alpha = 0.20f),
      )
    }
  }
}

/**
 * Honest animated error / retry card for failed network, sync, AI, or asset calls.
 */
@Composable
fun ZestoryErrorRetryBanner(
  message: String,
  onRetry: (() -> Unit)? = null,
  retryLabel: String = "Retry",
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = ZestoryWarningContainer,
    border = BorderStroke(1.dp, ZestoryWarning.copy(alpha = 0.35f)),
    modifier = modifier.fillMaxWidth().testTag("zestory_error_retry_banner"),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.ErrorOutline,
        contentDescription = null,
        tint = ZestoryWarning,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = ZestoryWarning,
        modifier = Modifier.weight(1f),
      )
      if (onRetry != null) {
        val interaction = remember { MutableInteractionSource() }
        OutlinedButton(
          onClick = onRetry,
          interactionSource = interaction,
          modifier = Modifier.zestoryPressScale(interaction).testTag("zestory_error_retry_button"),
        ) {
          Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text(retryLabel, style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}
