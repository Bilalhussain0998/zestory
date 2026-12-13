package com.example.core.visualization

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.common.PerformanceTier
import com.example.core.model.AccessibilityPreferences

class AndroidVisualizationCapabilityDetector(
  private val context: Context?,
  private val deviceCapabilityMonitor: DeviceCapabilityMonitor,
) : VisualizationCapabilityDetector {

  override fun detectCapability(
    visualizationPreferences: VisualizationPreferences,
    accessibilityPreferences: AccessibilityPreferences,
  ): EffectiveVisualizationCapability {
    val perf = deviceCapabilityMonitor.refreshProfile()
    val glVersion = readReqGlEsVersion()
    val supportsGl3 = glVersion >= 0x30000
    val supportsGl2 = glVersion >= 0x20000
    val (networkAvailable, networkMetered) = readNetworkState()

    val reducedMotion = accessibilityPreferences.reducedMotionEnabled || perf.reduceComplexAnimations

    val resolvedQuality = when (visualizationPreferences.qualityTier) {
      VisualizationQualityTier.AUTO -> when {
        perf.tier == PerformanceTier.LOW_MEMORY_OR_SAVER -> VisualizationQualityTier.LOW
        visualizationPreferences.dataConsciousMediaLoading && networkMetered -> VisualizationQualityTier.LOW
        perf.tier == PerformanceTier.HIGH && !networkMetered -> VisualizationQualityTier.HIGH
        else -> VisualizationQualityTier.STANDARD
      }
      else -> visualizationPreferences.qualityTier
    }

    val maxGlbBytes = when (perf.tier) {
      PerformanceTier.LOW_MEMORY_OR_SAVER -> minOf(resolvedQuality.maxGlbBytes, 3L * 1024L * 1024L)
      PerformanceTier.BALANCED -> minOf(resolvedQuality.maxGlbBytes, 8L * 1024L * 1024L)
      PerformanceTier.HIGH -> resolvedQuality.maxGlbBytes
    }

    val maxTier: VisualizationTier
    val reason: String
    when {
      visualizationPreferences.modePreference == VisualizationModePreference.PREFER_2D -> {
        maxTier = VisualizationTier.PHOTOGRAPHY_2D
        reason = "User preference set to 2D Photography Only."
      }
      reducedMotion -> {
        maxTier = VisualizationTier.PHOTOGRAPHY_2D
        reason = "Reduced motion or power-saver mode is active; presenting clean static photography."
      }
      visualizationPreferences.modePreference == VisualizationModePreference.PREFER_2_5D -> {
        maxTier = if (supportsGl2 || context == null) VisualizationTier.LAYERED_2_5D else VisualizationTier.PHOTOGRAPHY_2D
        reason = "User preference set to Balanced 2D & 2.5D."
      }
      perf.isLowRamDevice || perf.isPowerSaveMode || !supportsGl3 -> {
        maxTier = if (supportsGl2) VisualizationTier.LAYERED_2_5D else VisualizationTier.PHOTOGRAPHY_2D
        reason = when {
          perf.isPowerSaveMode -> "Battery saver active; using energy-efficient 2.5D/2D presentation."
          perf.isLowRamDevice -> "Entry-level memory profile; keeping visualization lightweight."
          else -> "Hardware prefers 2.5D/2D presentation on this device."
        }
      }
      else -> {
        maxTier = VisualizationTier.INTERACTIVE_3D
        reason = "Hardware-accelerated 3D (OpenGL ES 3.0+) and 2.5D depth ready."
      }
    }

    val allowPrefetch = networkAvailable &&
      !perf.isLowStorage &&
      !perf.isPowerSaveMode &&
      !(visualizationPreferences.dataConsciousMediaLoading && networkMetered)

    val allowMotion = !reducedMotion &&
      visualizationPreferences.deviceMotionParallaxEnabled &&
      maxTier != VisualizationTier.PHOTOGRAPHY_2D

    return EffectiveVisualizationCapability(
      maxAllowedTier = maxTier,
      supportsOpenGlEs3 = supportsGl3,
      supportsOpenGlEs2 = supportsGl2,
      supports25DDepth = maxTier != VisualizationTier.PHOTOGRAPHY_2D,
      supportsMotionParallax = allowMotion,
      supportsBackgroundPrefetch = allowPrefetch,
      resolvedQualityTier = resolvedQuality,
      maxGlbBytesForDevice = maxGlbBytes,
      isNetworkMetered = networkMetered,
      isNetworkAvailable = networkAvailable,
      reducedMotionActive = reducedMotion,
      statusReason = reason,
    )
  }

  private fun readReqGlEsVersion(): Int {
    val ctx = context ?: return 0x20000
    return runCatching {
      val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val raw = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
      if (raw <= 0) 0x20000 else raw
    }.getOrDefault(0x20000)
  }

  private fun readNetworkState(): Pair<Boolean, Boolean> {
    val ctx = context ?: return true to false
    return runCatching {
      val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true to false
      val net = cm.activeNetwork ?: return false to true
      val caps = cm.getNetworkCapabilities(net) ?: return false to true
      val available = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
      available to metered
    }.getOrDefault(true to false)
  }
}
