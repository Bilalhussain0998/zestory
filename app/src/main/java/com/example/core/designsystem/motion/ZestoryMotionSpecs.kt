package com.example.core.designsystem.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.core.common.AdaptivePerformanceProfile
import com.example.core.common.PerformanceTier
import com.example.core.model.AccessibilityPreferences

/**
 * Calibrated motion tiers respecting user Reduced Motion preferences, system Animator Scale,
 * battery saver, and device memory/performance profile.
 */
enum class ZestoryMotionMode {
  FULL,
  SIMPLIFIED,
  REDUCED,
}

@Immutable
data class ZestoryMotionConfig(
  val mode: ZestoryMotionMode,
  val isReducedMotion: Boolean,
  val allowParallax: Boolean,
  val allowShimmerSweep: Boolean,
  val allowStaggeredReveal: Boolean,
  val shortDurationMs: Int,
  val mediumDurationMs: Int,
  val emphasizedDurationMs: Int,
  val chartRevealDurationMs: Int,
  val staggerStepDelayMs: Int,
  val maxStaggerItems: Int = 5,
  val pressScaleFactor: Float,
  val navBarScaleFactor: Float,
) {
  val easingStandard: Easing get() = ZestoryStandardEasing
  val easingEmphasized: Easing get() = ZestoryEmphasizedEasing

  fun <T> snappySpring(): FiniteAnimationSpec<T> = when (mode) {
    ZestoryMotionMode.REDUCED -> snap()
    ZestoryMotionMode.SIMPLIFIED -> tween(durationMillis = shortDurationMs, easing = ZestoryStandardEasing)
    ZestoryMotionMode.FULL -> spring(
      dampingRatio = Spring.DampingRatioNoBouncy,
      stiffness = Spring.StiffnessMedium,
    )
  }

  fun <T> spatialSpring(): FiniteAnimationSpec<T> = when (mode) {
    ZestoryMotionMode.REDUCED -> snap()
    ZestoryMotionMode.SIMPLIFIED -> tween(durationMillis = mediumDurationMs, easing = ZestoryEmphasizedEasing)
    ZestoryMotionMode.FULL -> spring(
      dampingRatio = 0.88f,
      stiffness = Spring.StiffnessMediumLow,
    )
  }

  fun <T> gentleSpring(): FiniteAnimationSpec<T> = when (mode) {
    ZestoryMotionMode.REDUCED -> snap()
    ZestoryMotionMode.SIMPLIFIED -> tween(durationMillis = mediumDurationMs, easing = FastOutSlowInEasing)
    ZestoryMotionMode.FULL -> spring(
      dampingRatio = 0.92f,
      stiffness = Spring.StiffnessLow,
    )
  }

  fun <T> shortTween(delayMillis: Int = 0): FiniteAnimationSpec<T> = when (mode) {
    ZestoryMotionMode.REDUCED -> snap()
    else -> tween(
      durationMillis = shortDurationMs,
      delayMillis = if (allowStaggeredReveal) delayMillis else 0,
      easing = ZestoryStandardEasing,
    )
  }

  fun <T> mediumTween(delayMillis: Int = 0): FiniteAnimationSpec<T> = when (mode) {
    ZestoryMotionMode.REDUCED -> snap()
    else -> tween(
      durationMillis = mediumDurationMs,
      delayMillis = if (allowStaggeredReveal) delayMillis else 0,
      easing = ZestoryEmphasizedEasing,
    )
  }

  fun <T> emphasizedTween(): FiniteAnimationSpec<T> = when (mode) {
    ZestoryMotionMode.REDUCED -> snap()
    else -> tween(durationMillis = emphasizedDurationMs, easing = ZestoryEmphasizedEasing)
  }

  fun expandEnterTransition(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(shortDurationMs, easing = ZestoryStandardEasing)) +
      expandVertically(tween(mediumDurationMs, easing = ZestoryEmphasizedEasing))
    ZestoryMotionMode.FULL -> fadeIn(tween(shortDurationMs, easing = ZestoryStandardEasing)) +
      expandVertically(
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
      )
  }

  fun collapseExitTransition(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeOut(tween(shortDurationMs, easing = ZestoryStandardEasing)) +
      shrinkVertically(tween(shortDurationMs, easing = ZestoryStandardEasing))
    ZestoryMotionMode.FULL -> fadeOut(tween(shortDurationMs, easing = ZestoryStandardEasing)) +
      shrinkVertically(tween(mediumDurationMs, easing = ZestoryStandardEasing))
  }

  fun overlayEnterTransition(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(shortDurationMs))
    ZestoryMotionMode.FULL -> fadeIn(tween(mediumDurationMs, easing = ZestoryEmphasizedEasing)) +
      scaleIn(
        initialScale = 0.94f,
        animationSpec = tween(mediumDurationMs, easing = ZestoryEmphasizedEasing),
      )
  }

  fun overlayExitTransition(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeOut(tween(shortDurationMs))
    ZestoryMotionMode.FULL -> fadeOut(tween(shortDurationMs)) +
      scaleOut(targetScale = 0.96f, animationSpec = tween(shortDurationMs))
  }

  fun numericFlipTransform(increasing: Boolean = true): ContentTransform {
    if (mode == ZestoryMotionMode.REDUCED) {
      return EnterTransition.None togetherWith ExitTransition.None
    }
    if (mode == ZestoryMotionMode.SIMPLIFIED) {
      return fadeIn(tween(shortDurationMs)) togetherWith fadeOut(tween(shortDurationMs))
    }
    val dir = if (increasing) 1 else -1
    return (slideInVertically(tween(shortDurationMs, easing = ZestoryEmphasizedEasing)) { dir * it / 3 } +
      fadeIn(tween(shortDurationMs))) togetherWith
      (slideOutVertically(tween(shortDurationMs, easing = ZestoryStandardEasing)) { -dir * it / 3 } +
        fadeOut(tween(shortDurationMs)))
  }

  fun statusContentTransform(): ContentTransform = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None togetherWith ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(shortDurationMs)) togetherWith fadeOut(tween(shortDurationMs))
    ZestoryMotionMode.FULL -> (fadeIn(tween(mediumDurationMs, easing = ZestoryEmphasizedEasing)) +
      slideInVertically(tween(mediumDurationMs, easing = ZestoryEmphasizedEasing)) { it / 5 }) togetherWith
      (fadeOut(tween(shortDurationMs)) +
        slideOutVertically(tween(shortDurationMs)) { -it / 6 })
  }

  // ---- Navigation Transitions ----

  fun topLevelEnter(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(shortDurationMs, easing = ZestoryStandardEasing))
    ZestoryMotionMode.FULL -> fadeIn(tween(mediumDurationMs, easing = ZestoryEmphasizedEasing)) +
      scaleIn(initialScale = 0.985f, animationSpec = tween(mediumDurationMs, easing = ZestoryEmphasizedEasing))
  }

  fun topLevelExit(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeOut(tween(shortDurationMs, easing = ZestoryStandardEasing))
    ZestoryMotionMode.FULL -> fadeOut(tween(shortDurationMs, easing = ZestoryStandardEasing))
  }

  fun detailEnter(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(mediumDurationMs, easing = ZestoryStandardEasing))
    ZestoryMotionMode.FULL -> slideInHorizontally(
      animationSpec = tween(emphasizedDurationMs, easing = ZestoryEmphasizedEasing),
      initialOffsetX = { fullWidth -> (fullWidth * 0.14f).toInt() },
    ) + fadeIn(tween(mediumDurationMs, easing = ZestoryStandardEasing))
  }

  fun detailExit(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeOut(tween(shortDurationMs))
    ZestoryMotionMode.FULL -> slideOutHorizontally(
      animationSpec = tween(mediumDurationMs, easing = ZestoryStandardEasing),
      targetOffsetX = { fullWidth -> -(fullWidth * 0.06f).toInt() },
    ) + fadeOut(tween(shortDurationMs))
  }

  fun detailPopEnter(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(mediumDurationMs))
    ZestoryMotionMode.FULL -> slideInHorizontally(
      animationSpec = tween(mediumDurationMs, easing = ZestoryEmphasizedEasing),
      initialOffsetX = { fullWidth -> -(fullWidth * 0.08f).toInt() },
    ) + fadeIn(tween(mediumDurationMs))
  }

  fun detailPopExit(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeOut(tween(shortDurationMs))
    ZestoryMotionMode.FULL -> slideOutHorizontally(
      animationSpec = tween(mediumDurationMs, easing = ZestoryStandardEasing),
      targetOffsetX = { fullWidth -> (fullWidth * 0.16f).toInt() },
    ) + fadeOut(tween(shortDurationMs))
  }

  fun modalEnter(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeIn(tween(mediumDurationMs))
    ZestoryMotionMode.FULL -> slideInVertically(
      animationSpec = tween(emphasizedDurationMs, easing = ZestoryEmphasizedEasing),
      initialOffsetY = { fullHeight -> (fullHeight * 0.10f).toInt() },
    ) + fadeIn(tween(mediumDurationMs))
  }

  fun modalExit(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    else -> fadeOut(tween(shortDurationMs))
  }

  fun modalPopEnter(): EnterTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> EnterTransition.None
    else -> fadeIn(tween(mediumDurationMs))
  }

  fun modalPopExit(): ExitTransition = when (mode) {
    ZestoryMotionMode.REDUCED -> ExitTransition.None
    ZestoryMotionMode.SIMPLIFIED -> fadeOut(tween(shortDurationMs))
    ZestoryMotionMode.FULL -> slideOutVertically(
      animationSpec = tween(mediumDurationMs, easing = ZestoryStandardEasing),
      targetOffsetY = { fullHeight -> (fullHeight * 0.10f).toInt() },
    ) + fadeOut(tween(shortDurationMs))
  }

  companion object {
    private val ZestoryStandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private val ZestoryEmphasizedEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    fun from(
      accessibility: AccessibilityPreferences = AccessibilityPreferences(),
      performance: AdaptivePerformanceProfile = AdaptivePerformanceProfile(),
    ): ZestoryMotionConfig {
      val mode = when {
        accessibility.reducedMotionEnabled || performance.systemAnimatorDurationScale <= 0f ->
          ZestoryMotionMode.REDUCED
        performance.reduceComplexAnimations || performance.tier == PerformanceTier.LOW_MEMORY_OR_SAVER ->
          ZestoryMotionMode.SIMPLIFIED
        else -> ZestoryMotionMode.FULL
      }

      return when (mode) {
        ZestoryMotionMode.REDUCED -> ZestoryMotionConfig(
          mode = ZestoryMotionMode.REDUCED,
          isReducedMotion = true,
          allowParallax = false,
          allowShimmerSweep = false,
          allowStaggeredReveal = false,
          shortDurationMs = 0,
          mediumDurationMs = 0,
          emphasizedDurationMs = 0,
          chartRevealDurationMs = 0,
          staggerStepDelayMs = 0,
          pressScaleFactor = 1f,
          navBarScaleFactor = 1f,
        )

        ZestoryMotionMode.SIMPLIFIED -> ZestoryMotionConfig(
          mode = ZestoryMotionMode.SIMPLIFIED,
          isReducedMotion = false,
          allowParallax = false,
          allowShimmerSweep = false,
          allowStaggeredReveal = false,
          shortDurationMs = 110,
          mediumDurationMs = 160,
          emphasizedDurationMs = 200,
          chartRevealDurationMs = 220,
          staggerStepDelayMs = 0,
          pressScaleFactor = 0.985f,
          navBarScaleFactor = 1.03f,
        )

        ZestoryMotionMode.FULL -> ZestoryMotionConfig(
          mode = ZestoryMotionMode.FULL,
          isReducedMotion = false,
          allowParallax = true,
          allowShimmerSweep = true,
          allowStaggeredReveal = true,
          shortDurationMs = 160,
          mediumDurationMs = 260,
          emphasizedDurationMs = 340,
          chartRevealDurationMs = 540,
          staggerStepDelayMs = 42,
          pressScaleFactor = 0.97f,
          navBarScaleFactor = 1.08f,
        )
      }
    }
  }
}

val LocalZestoryMotionConfig = staticCompositionLocalOf { ZestoryMotionConfig.from() }
