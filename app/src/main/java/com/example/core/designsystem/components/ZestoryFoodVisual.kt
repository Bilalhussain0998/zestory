package com.example.core.designsystem.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryShimmerBox
import com.example.core.designsystem.theme.LocalAccessibilityPreferences
import com.example.core.designsystem.theme.LocalPerformanceProfile
import com.example.core.designsystem.theme.LocalVisualizationPreferences
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryWarmSurfaceVariant
import com.example.core.visualization.LayeredVisualAsset
import com.example.core.visualization.ResolvedDishVisual
import com.example.core.visualization.VisualizationQualityTier
import com.example.core.visualization.VisualizationTier
import java.io.File

/**
 * Clean, high-reliability 2D food photograph component backed by Coil.
 * Respects device memory/quality tier, preserves natural dish aspect ratios,
 * and falls back cleanly to bundled photography when offline or remote image fails.
 */
@Composable
fun ZestoryFoodImage(
  title: String,
  @DrawableRes imageRes: Int,
  remoteImageUrl: String? = null,
  qualityTier: VisualizationQualityTier = VisualizationQualityTier.AUTO,
  reducedMotion: Boolean = LocalAccessibilityPreferences.current.reducedMotionEnabled ||
    LocalPerformanceProfile.current.reduceComplexAnimations,
  contentScale: ContentScale = ContentScale.Crop,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val maxDim = when (qualityTier) {
    VisualizationQualityTier.LOW -> 640
    VisualizationQualityTier.STANDARD -> 1024
    VisualizationQualityTier.HIGH -> 1600
    VisualizationQualityTier.AUTO -> 1200
  }

  val safeFallbackRes = imageRes.takeIf { it != 0 } ?: com.example.R.drawable.img_dish_harvest_bowl
  val cleanRemoteUrl = remoteImageUrl?.takeIf { it.isNotBlank() }

  if (cleanRemoteUrl == null) {
    Image(
      painter = painterResource(id = safeFallbackRes),
      contentDescription = title,
      contentScale = contentScale,
      modifier = modifier.testTag("zestory_food_image"),
    )
    return
  }

  val request = remember(cleanRemoteUrl, maxDim, reducedMotion, safeFallbackRes) {
    ImageRequest.Builder(context)
      .data(cleanRemoteUrl)
      .size(maxDim)
      .scale(Scale.FILL)
      .crossfade(!reducedMotion)
      .placeholder(safeFallbackRes)
      .error(safeFallbackRes)
      .fallback(safeFallbackRes)
      .build()
  }

  SubcomposeAsyncImage(
    model = request,
    contentDescription = title,
    contentScale = contentScale,
    modifier = modifier.testTag("zestory_food_image"),
    loading = {
      Image(
        painter = painterResource(id = safeFallbackRes),
        contentDescription = title,
        contentScale = contentScale,
        modifier = Modifier.fillMaxSize(),
      )
    },
    error = {
      Image(
        painter = painterResource(id = safeFallbackRes),
        contentDescription = title,
        contentScale = contentScale,
        modifier = Modifier.fillMaxSize(),
      )
    },
  )
}

/**
 * Natural 2.5D layered depth showcase using horizontal orbital scrub + optional
 * clamped device-motion gravity parallax (never hijacking vertical list scroll).
 * Falls back cleanly to static ZestoryFoodImage when layers are unvalidated or reduced-motion is enabled.
 */
@Composable
fun ZestoryLayered25DShowcase(
  title: String,
  layeredAsset: LayeredVisualAsset?,
  @DrawableRes fallbackImageRes: Int,
  remoteImageUrl: String? = null,
  enableMotionSensor: Boolean = true,
  reducedMotion: Boolean = LocalAccessibilityPreferences.current.reducedMotionEnabled ||
    LocalPerformanceProfile.current.reduceComplexAnimations,
  showDepthBadge: Boolean = true,
  modifier: Modifier = Modifier,
) {
  if (layeredAsset == null || !layeredAsset.hasValidatedSegmentation || reducedMotion) {
    ZestoryFoodImage(
      title = title,
      imageRes = fallbackImageRes,
      remoteImageUrl = remoteImageUrl,
      reducedMotion = reducedMotion,
      modifier = modifier,
    )
    return
  }

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var dragTiltX by remember(layeredAsset.assetId) { mutableFloatStateOf(0f) }
  var sensorTiltX by remember(layeredAsset.assetId) { mutableFloatStateOf(0f) }
  var sensorTiltY by remember(layeredAsset.assetId) { mutableFloatStateOf(0f) }

  if (enableMotionSensor) {
    DisposableEffect(context, lifecycleOwner, enableMotionSensor) {
      val sensorManager = runCatching {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
      }.getOrNull()
      val gravityOrAccel = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

      val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
          val values = event?.values ?: return
          if (values.size >= 2) {
            // Subtle clamped tilt in [-1f, 1f] so food proportions remain natural
            sensorTiltX = (values[0] / 9.81f).coerceIn(-0.85f, 0.85f)
            sensorTiltY = ((values[1] - 4.5f) / 9.81f).coerceIn(-0.6f, 0.6f)
          }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
      }

      fun registerSensor() {
        if (sensorManager != null && gravityOrAccel != null) {
          runCatching {
            sensorManager.registerListener(listener, gravityOrAccel, SensorManager.SENSOR_DELAY_UI)
          }
        }
      }

      fun unregisterSensor() {
        runCatching { sensorManager?.unregisterListener(listener) }
      }

      val observer = LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_RESUME -> registerSensor()
          Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregisterSensor()
          else -> Unit
        }
      }
      lifecycleOwner.lifecycle.addObserver(observer)
      if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
        registerSensor()
      }

      onDispose {
        unregisterSensor()
        lifecycleOwner.lifecycle.removeObserver(observer)
      }
    }
  }

  val combinedX by animateFloatAsState(
    targetValue = (dragTiltX + sensorTiltX * 8f).coerceIn(-12f, 12f),
    animationSpec = tween(durationMillis = 120),
    label = "parallaxX",
  )
  val combinedY by animateFloatAsState(
    targetValue = (sensorTiltY * 6f).coerceIn(-8f, 8f),
    animationSpec = tween(durationMillis = 120),
    label = "parallaxY",
  )

  BoxWithConstraints(
    modifier = modifier
      .clip(RoundedCornerShape(16.dp))
      .pointerInput(layeredAsset.assetId) {
        // Horizontal drag only — preserves vertical LazyColumn / Scroll flings cleanly
        detectHorizontalDragGestures(
          onDragEnd = { dragTiltX = 0f },
          onDragCancel = { dragTiltX = 0f },
        ) { _, dragAmount ->
          dragTiltX = (dragTiltX + dragAmount * 0.08f).coerceIn(-10f, 10f)
        }
      }
      .testTag("dish_25d_layered_showcase"),
  ) {
    // Background depth plate layer
    Image(
      painter = painterResource(id = layeredAsset.backgroundLayerRes),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .fillMaxSize()
        .alpha(0.32f)
        .graphicsLayer {
          scaleX = 1.08f
          scaleY = 1.08f
          translationX = combinedX * layeredAsset.backgroundParallaxFactor * -1.2f
          translationY = combinedY * layeredAsset.backgroundParallaxFactor * -1.2f
        },
    )

    // Primary dish subject layer with restrained perspective depth
    ZestoryFoodImage(
      title = title,
      imageRes = layeredAsset.dishSubjectLayerRes,
      remoteImageUrl = layeredAsset.remoteSubjectUrl ?: remoteImageUrl,
      reducedMotion = reducedMotion,
      modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
          scaleX = 1.04f
          scaleY = 1.04f
          rotationY = combinedX * 0.55f
          rotationX = combinedY * 0.45f
          translationX = combinedX * layeredAsset.subjectParallaxFactor
          translationY = combinedY * layeredAsset.subjectParallaxFactor
          cameraDistance = 16f * density
        },
    )

    // Soft editorial contrast scrim
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.14f), Color.Transparent, Color.Black.copy(alpha = 0.48f)),
          ),
        ),
    )

    if (showDepthBadge) {
      Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(10.dp)
          .graphicsLayer {
            translationX = combinedX * layeredAsset.garnishParallaxFactor * 0.6f
          },
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Layers,
            contentDescription = null,
            tint = ZestoryForestGreen,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = layeredAsset.garnishTag?.let { "2.5D • $it" } ?: "2.5D Depth",
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryForestGreenDeep,
          )
        }
      }
    }
  }
}

/**
 * Unified adaptive food visualization showcase component.
 * Automatically renders 3D GLB (Filament), Layered 2.5D depth, or crisp 2D food photography
 * based on resolved tier, asset availability, and user/device capability constraints.
 */
@Composable
fun ZestoryDishVisualShowcase(
  resolvedVisual: ResolvedDishVisual,
  preferMotionSensor: Boolean = LocalVisualizationPreferences.current.deviceMotionParallaxEnabled,
  preferredTierOverride: VisualizationTier? = null,
  showModeBadge: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val accessibility = LocalAccessibilityPreferences.current
  val perf = LocalPerformanceProfile.current
  val reducedMotion = accessibility.reducedMotionEnabled || perf.reduceComplexAnimations

  var fallbackToNon3D by remember(resolvedVisual.recipeId, resolvedVisual.cachedLocalGlbPath) {
    mutableStateOf(false)
  }

  val targetTier = when {
    preferredTierOverride != null -> preferredTierOverride
    else -> resolvedVisual.selectedTier
  }

  val effectiveTier = when {
    targetTier == VisualizationTier.INTERACTIVE_3D &&
      !fallbackToNon3D &&
      !reducedMotion &&
      !resolvedVisual.cachedLocalGlbPath.isNullOrBlank() ->
      VisualizationTier.INTERACTIVE_3D

    (targetTier == VisualizationTier.LAYERED_2_5D || targetTier == VisualizationTier.INTERACTIVE_3D) &&
      resolvedVisual.layeredAsset?.hasValidatedSegmentation == true &&
      !reducedMotion ->
      VisualizationTier.LAYERED_2_5D

    else -> VisualizationTier.PHOTOGRAPHY_2D
  }

  val motion = LocalZestoryMotionConfig.current

  Box(
    modifier = modifier
      .aspectRatio(resolvedVisual.imageAsset.aspectRatio.coerceIn(1.2f, 1.85f), matchHeightConstraintsFirst = false)
      .clip(RoundedCornerShape(18.dp))
      .testTag("dish_visual_showcase_${effectiveTier.name.lowercase()}"),
  ) {
    AnimatedContent(
      targetState = effectiveTier,
      modifier = Modifier.fillMaxSize(),
      transitionSpec = {
        if (motion.isReducedMotion) {
          androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
        } else {
          fadeIn(motion.mediumTween()) togetherWith fadeOut(motion.shortTween())
        }
      },
      label = "dishVisualTierTransition",
    ) { renderedTier ->
      Box(modifier = Modifier.fillMaxSize()) {
        when (renderedTier) {
          VisualizationTier.INTERACTIVE_3D -> {
            ZestoryInteractive3DModelViewer(
              dishTitle = resolvedVisual.recipeTitle,
              glbFile = resolvedVisual.cachedLocalGlbPath?.let(::File),
              assetMetadata = resolvedVisual.threeDAsset,
              fallbackDrawableRes = resolvedVisual.imageAsset.fallbackDrawableRes,
              fallbackImageUrl = resolvedVisual.imageAsset.remoteImageUrl,
              reducedMotion = reducedMotion,
              onFallbackTriggered = { fallbackToNon3D = true },
              modifier = Modifier.fillMaxSize(),
            )
          }

          VisualizationTier.LAYERED_2_5D -> {
            ZestoryLayered25DShowcase(
              title = resolvedVisual.recipeTitle,
              layeredAsset = resolvedVisual.layeredAsset,
              fallbackImageRes = resolvedVisual.imageAsset.fallbackDrawableRes,
              remoteImageUrl = resolvedVisual.imageAsset.remoteImageUrl,
              enableMotionSensor = preferMotionSensor && resolvedVisual.capabilitySummary.supportsMotionParallax,
              reducedMotion = reducedMotion,
              showDepthBadge = showModeBadge,
              modifier = Modifier.fillMaxSize(),
            )
          }

          VisualizationTier.PHOTOGRAPHY_2D -> {
            ZestoryFoodImage(
              title = resolvedVisual.recipeTitle,
              imageRes = resolvedVisual.imageAsset.fallbackDrawableRes,
              remoteImageUrl = resolvedVisual.imageAsset.remoteImageUrl,
              qualityTier = resolvedVisual.capabilitySummary.resolvedQualityTier,
              reducedMotion = reducedMotion,
              modifier = Modifier.fillMaxSize(),
            )
            if (showModeBadge) {
              Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier
                  .align(Alignment.BottomStart)
                  .padding(10.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = ZestoryForestGreen,
                    modifier = Modifier.size(13.dp),
                  )
                  Spacer(Modifier.width(4.dp))
                  Text(
                    text = if (resolvedVisual.imageAsset.isVerifiedRealPhoto) "Dish Photography" else "Representative Dish Photo",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreenDeep,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
