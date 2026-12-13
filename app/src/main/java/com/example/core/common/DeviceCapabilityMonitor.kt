package com.example.core.common

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PerformanceTier(val label: String) {
  LOW_MEMORY_OR_SAVER("Low Memory / Battery Saver"),
  BALANCED("Balanced"),
  HIGH("High Performance"),
}

/**
 * Runtime device capability & resource budget profile so Zestory adapts cleanly across
 * entry-level Android devices, battery saver mode, low-storage devices, and high-end tablets
 * without disabling core user features.
 */
@Immutable
data class AdaptivePerformanceProfile(
  val tier: PerformanceTier = PerformanceTier.BALANCED,
  val isLowRamDevice: Boolean = false,
  val memoryClassMb: Int = 192,
  val isPowerSaveMode: Boolean = false,
  val freeStorageMb: Long = 2048L,
  val isLowStorage: Boolean = false,
  val scannerAnalysisIntervalMs: Long = 2_200L,
  val visionMaxDimensionPx: Int = 1024,
  val visionJpegQualityPercent: Int = 80,
  val coilMemoryCachePercent: Double = 0.18,
  val coilDiskCacheMb: Long = 32L,
  val preferRgb565: Boolean = false,
  val reduceComplexAnimations: Boolean = false,
  val systemAnimatorDurationScale: Float = 1.0f,
  val pageBatchSize: Int = 24,
)

class DeviceCapabilityMonitor(
  private val context: Context? = null,
) {
  private val _profile = MutableStateFlow(readCurrentProfile())
  val profile: StateFlow<AdaptivePerformanceProfile> = _profile.asStateFlow()

  fun refreshProfile(): AdaptivePerformanceProfile {
    val updated = readCurrentProfile()
    _profile.value = updated
    return updated
  }

  private fun readCurrentProfile(): AdaptivePerformanceProfile {
    val ctx = context ?: return computeProfile(
      isLowRam = false,
      memoryClassMb = 256,
      isPowerSave = false,
      freeStorageMb = 2048L,
      systemAnimatorScale = 1.0f,
    )
    val activityManager = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val powerManager = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val isLowRam = runCatching { activityManager?.isLowRamDevice == true }.getOrDefault(false)
    val memClassMb = runCatching { activityManager?.memoryClass?.coerceAtLeast(32) ?: 192 }.getOrDefault(192)
    val isPowerSave = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)
    val animatorScale = runCatching {
      Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f)
    }.getOrDefault(1.0f)
    val freeStorageMb = runCatching {
      val stat = StatFs(ctx.filesDir.absolutePath)
      (stat.availableBytes / (1024L * 1024L)).coerceAtLeast(0L)
    }.getOrDefault(2048L)

    return computeProfile(
      isLowRam = isLowRam,
      memoryClassMb = memClassMb,
      isPowerSave = isPowerSave,
      freeStorageMb = freeStorageMb,
      systemAnimatorScale = animatorScale,
    )
  }

  companion object {
    const val LOW_STORAGE_THRESHOLD_MB = 256L

    fun computeProfile(
      isLowRam: Boolean,
      memoryClassMb: Int,
      isPowerSave: Boolean,
      freeStorageMb: Long,
      systemAnimatorScale: Float = 1.0f,
    ): AdaptivePerformanceProfile {
      val lowStorage = freeStorageMb < LOW_STORAGE_THRESHOLD_MB
      val lowMemoryTier = isLowRam || memoryClassMb <= 128 || isPowerSave
      val highTier = !lowMemoryTier && !lowStorage && memoryClassMb >= 384 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

      val tier = when {
        lowMemoryTier -> PerformanceTier.LOW_MEMORY_OR_SAVER
        highTier -> PerformanceTier.HIGH
        else -> PerformanceTier.BALANCED
      }

      val reduceAnims = lowMemoryTier || systemAnimatorScale == 0f
      return AdaptivePerformanceProfile(
        tier = tier,
        isLowRamDevice = isLowRam,
        memoryClassMb = memoryClassMb,
        isPowerSaveMode = isPowerSave,
        freeStorageMb = freeStorageMb,
        isLowStorage = lowStorage,
        scannerAnalysisIntervalMs = when (tier) {
          PerformanceTier.LOW_MEMORY_OR_SAVER -> 3_800L
          PerformanceTier.BALANCED -> 2_400L
          PerformanceTier.HIGH -> 1_800L
        },
        visionMaxDimensionPx = when (tier) {
          PerformanceTier.LOW_MEMORY_OR_SAVER -> 720
          PerformanceTier.BALANCED -> 1024
          PerformanceTier.HIGH -> 1280
        },
        visionJpegQualityPercent = when (tier) {
          PerformanceTier.LOW_MEMORY_OR_SAVER -> 68
          PerformanceTier.BALANCED -> 80
          PerformanceTier.HIGH -> 85
        },
        coilMemoryCachePercent = when (tier) {
          PerformanceTier.LOW_MEMORY_OR_SAVER -> 0.12
          PerformanceTier.BALANCED -> 0.18
          PerformanceTier.HIGH -> 0.22
        },
        coilDiskCacheMb = when {
          lowStorage -> 10L
          tier == PerformanceTier.LOW_MEMORY_OR_SAVER -> 16L
          tier == PerformanceTier.BALANCED -> 32L
          else -> 48L
        },
        preferRgb565 = isLowRam || memoryClassMb <= 128 || Build.VERSION.SDK_INT < Build.VERSION_CODES.O,
        reduceComplexAnimations = reduceAnims,
        systemAnimatorDurationScale = systemAnimatorScale,
        pageBatchSize = when (tier) {
          PerformanceTier.LOW_MEMORY_OR_SAVER -> 16
          PerformanceTier.BALANCED -> 24
          PerformanceTier.HIGH -> 32
        },
      )
    }
  }
}
