package com.example.core.ai.gateway

import com.example.core.ai.config.AiCapability
import com.example.core.ai.config.FairUsePolicy
import com.example.core.common.AdaptivePerformanceProfile
import com.example.core.database.InventoryItemEntity
import com.example.core.model.DetectedIngredient
import com.example.core.model.Recipe
import com.example.core.model.UserPreferences
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory TTL cache for validated AI responses and recipe translations.
 */
class AiCacheManager(
  private val maxEntries: Int = 64,
  private val defaultTtlMs: Long = 15 * 60 * 1000L,
) {
  private data class Entry(
    val value: Any,
    val expiresAtMs: Long,
  )

  private val cache = LinkedHashMap<String, Entry>(maxEntries, 0.75f, true)
  private var hits = 0
  private var misses = 0

  @Synchronized
  @Suppress("UNCHECKED_CAST")
  fun <T : Any> get(key: String, nowMs: Long = System.currentTimeMillis()): T? {
    val item = cache[key] ?: run {
      misses++
      return null
    }
    if (nowMs > item.expiresAtMs) {
      cache.remove(key)
      misses++
      return null
    }
    hits++
    return item.value as? T
  }

  @Synchronized
  fun put(key: String, value: Any, ttlMs: Long = defaultTtlMs, nowMs: Long = System.currentTimeMillis()) {
    if (cache.size >= maxEntries) {
      val firstKey = cache.keys.firstOrNull()
      if (firstKey != null) cache.remove(firstKey)
    }
    cache[key] = Entry(value, nowMs + ttlMs)
  }

  @Synchronized
  fun stats(): Pair<Int, Int> = hits to misses

  @Synchronized
  fun clear() {
    cache.clear()
    hits = 0
    misses = 0
  }
}

data class AiUsageSnapshot(
  val totalRequests: Int = 0,
  val successfulRequests: Int = 0,
  val failedRequests: Int = 0,
  val cacheSavedRequests: Int = 0,
  val visionFramesSent: Int = 0,
  val averageLatencyMs: Long = 0L,
  val lastProviderId: String? = null,
  val lastModelIdentifier: String? = null,
  val lastFeatureUsed: String? = null,
  val knownPromptTokens: Int? = null, // Null unless real provider reports token counts
  val knownCompletionTokens: Int? = null,
  val estimatedCostUsd: Double? = null, // Null unless pricing table is configured
)

/**
 * Usage, latency, cache savings, and free fair-use monitor.
 * Never fabricates token counts or costs; keeps all Zestory features free without paywalls.
 */
class AiUsageMonitor(
  private val fairUsePolicy: FairUsePolicy = FairUsePolicy(),
) {
  private val _snapshot = MutableStateFlow(AiUsageSnapshot())
  val snapshot: StateFlow<AiUsageSnapshot> = _snapshot.asStateFlow()

  private val recentTimestamps = ArrayDeque<Long>()
  private var totalLatencySum = 0L

  @Synchronized
  fun canProceedFairUse(isVisionFrame: Boolean = false, nowMs: Long = System.currentTimeMillis()): Boolean {
    val windowStart = nowMs - 60_000L
    while (recentTimestamps.isNotEmpty() && recentTimestamps.first() < windowStart) {
      recentTimestamps.removeFirst()
    }
    val limit = if (isVisionFrame) fairUsePolicy.maxVisionFramesPerMinute else fairUsePolicy.maxRequestsPerMinute
    return recentTimestamps.size < limit
  }

  @Synchronized
  fun recordExecution(
    providerId: String,
    modelId: String,
    feature: AiCapability,
    latencyMs: Long,
    success: Boolean,
    cacheHit: Boolean,
    promptTokens: Int? = null,
    completionTokens: Int? = null,
    estimatedCostUsd: Double? = null,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    if (!cacheHit) {
      recentTimestamps.addLast(nowMs)
    }
    totalLatencySum += latencyMs
    _snapshot.update { prev ->
      val nextTotal = prev.totalRequests + 1
      prev.copy(
        totalRequests = nextTotal,
        successfulRequests = prev.successfulRequests + if (success) 1 else 0,
        failedRequests = prev.failedRequests + if (!success) 1 else 0,
        cacheSavedRequests = prev.cacheSavedRequests + if (cacheHit) 1 else 0,
        visionFramesSent = prev.visionFramesSent + if (feature == AiCapability.FOOD_RECOGNITION && !cacheHit) 1 else 0,
        averageLatencyMs = totalLatencySum / nextTotal.coerceAtLeast(1),
        lastProviderId = providerId,
        lastModelIdentifier = modelId,
        lastFeatureUsed = feature.label,
        knownPromptTokens = if (promptTokens != null) (prev.knownPromptTokens ?: 0) + promptTokens else prev.knownPromptTokens,
        knownCompletionTokens = if (completionTokens != null) (prev.knownCompletionTokens ?: 0) + completionTokens else prev.knownCompletionTokens,
        estimatedCostUsd = if (estimatedCostUsd != null) (prev.estimatedCostUsd ?: 0.0) + estimatedCostUsd else prev.estimatedCostUsd,
      )
    }
  }
}

data class KitchenContextSnapshot(
  val selectedIngredients: List<String>,
  val inventoryItemNames: List<String>,
  val preferences: UserPreferences,
  val activeRecipe: Recipe? = null,
  val activeStepNumber: Int? = null,
)

object AiContextManager {
  fun buildSnapshot(
    scannedIngredients: List<DetectedIngredient>,
    inventoryItems: List<InventoryItemEntity>,
    preferences: UserPreferences,
    activeRecipe: Recipe? = null,
    activeStepNumber: Int? = null,
  ): KitchenContextSnapshot = KitchenContextSnapshot(
    selectedIngredients = scannedIngredients.filter { it.isSelected }.map { it.displayName },
    inventoryItemNames = inventoryItems.map { it.name },
    preferences = preferences,
    activeRecipe = activeRecipe,
    activeStepNumber = activeStepNumber,
  )
}

data class VisionSamplingConfig(
  val minIntervalMs: Long = 2_200L,
  val targetMaxDimensionPx: Int = 1024,
  val jpegQualityPercent: Int = 80,
  val minAcceptableLuma: Double = 32.0,
)

sealed interface PreparedVisionFrame {
  data class Ready(
    val frameDigest: String,
    val compressedBytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val isLowLight: Boolean,
  ) : PreparedVisionFrame

  data class Skipped(val reason: String) : PreparedVisionFrame
}

/**
 * Prevents flooding remote AI vision services with raw camera frames:
 * - Sampling rate enforcement
 * - Quality/lighting checks
 * - Resize dimension calculation
 * - Digest-based frame deduplication
 */
class VisionFrameProcessor(
  initialConfig: VisionSamplingConfig = VisionSamplingConfig(),
) {
  @Volatile
  var config: VisionSamplingConfig = initialConfig
    private set

  private var lastProcessedMs: Long = 0L
  private var lastFrameDigest: String? = null

  fun applyAdaptiveProfile(profile: AdaptivePerformanceProfile) {
    config = config.copy(
      minIntervalMs = profile.scannerAnalysisIntervalMs,
      targetMaxDimensionPx = profile.visionMaxDimensionPx,
      jpegQualityPercent = profile.visionJpegQualityPercent,
    )
  }

  fun computeTargetDimensions(widthPx: Int, heightPx: Int): Pair<Int, Int> {
    if (widthPx <= 0 || heightPx <= 0) return 0 to 0
    val maxSide = maxOf(widthPx, heightPx)
    if (maxSide <= config.targetMaxDimensionPx) return widthPx to heightPx
    val scale = config.targetMaxDimensionPx.toDouble() / maxSide
    return (widthPx * scale).toInt().coerceAtLeast(1) to (heightPx * scale).toInt().coerceAtLeast(1)
  }

  fun prepareFrame(
    bytes: ByteArray,
    widthPx: Int,
    heightPx: Int,
    averageLuma: Double,
    isOnline: Boolean,
    nowMs: Long = System.currentTimeMillis(),
    forceBypassThrottle: Boolean = false,
  ): PreparedVisionFrame {
    if (!isOnline) {
      return PreparedVisionFrame.Skipped("Offline — network unavailable for remote vision call.")
    }
    if (!forceBypassThrottle && nowMs - lastProcessedMs < config.minIntervalMs) {
      return PreparedVisionFrame.Skipped("Frame throttled by sampling interval.")
    }
    if (bytes.isEmpty() || widthPx <= 0 || heightPx <= 0) {
      return PreparedVisionFrame.Skipped("Empty or invalid camera frame.")
    }
    val digest = sha256Short(bytes)
    if (!forceBypassThrottle && digest == lastFrameDigest) {
      return PreparedVisionFrame.Skipped("Duplicate unchanged frame skipped.")
    }
    lastProcessedMs = nowMs
    lastFrameDigest = digest
    val (targetW, targetH) = computeTargetDimensions(widthPx, heightPx)
    return PreparedVisionFrame.Ready(
      frameDigest = digest,
      compressedBytes = bytes,
      widthPx = targetW,
      heightPx = targetH,
      isLowLight = averageLuma < config.minAcceptableLuma,
    )
  }

  private fun sha256Short(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.take(8).joinToString("") { "%02x".format(it) }
  }
}
