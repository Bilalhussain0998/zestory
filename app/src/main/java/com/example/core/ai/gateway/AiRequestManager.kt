package com.example.core.ai.gateway

import com.example.core.ai.config.AiCapability
import com.example.core.ai.config.AiProviderConfig
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.AiUsageMetadata
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AiRequestStage {
  IDLE,
  QUEUED,
  RUNNING,
  RETRYING,
  SUCCEEDED,
  FAILED,
  CANCELLED,
}

data class AiRequestStatus(
  val requestId: String,
  val traceId: String,
  val capability: AiCapability,
  val stage: AiRequestStage,
  val attempt: Int = 1,
  val message: String? = null,
)

/**
 * Reliable AI Request Manager + Task Queue:
 * - Generates requestId & traceId per invocation
 * - Deduplicates identical concurrent in-flight requests
 * - Serves cached responses immediately when present
 * - Applies timeouts & exponential backoff retries ONLY on retryable failures
 * - Supports explicit task cancellation without crashing or blocking
 */
class AiRequestManager(
  private val registry: AiProviderRegistry,
  private val cacheManager: AiCacheManager,
  private val usageMonitor: AiUsageMonitor,
) {
  private data class InFlightEntry(
    val deferred: CompletableDeferred<AiResult<Any>>,
    @Volatile var job: kotlinx.coroutines.Job? = null,
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val inFlight = ConcurrentHashMap<String, InFlightEntry>()

  private val _activeRequests = MutableStateFlow<Map<String, AiRequestStatus>>(emptyMap())
  val activeRequests: StateFlow<Map<String, AiRequestStatus>> = _activeRequests.asStateFlow()

  @Suppress("UNCHECKED_CAST")
  suspend fun <T : Any> execute(
    capability: AiCapability,
    dedupKey: String,
    useCache: Boolean = true,
    isVisionFrame: Boolean = false,
    timeoutOverrideMs: Long? = null,
    block: suspend (requestId: String, traceId: String) -> AiResult<T>,
  ): AiResult<T> {
    val providerConfig = registry.getProviderForCapability(capability)
      ?: AiProviderConfig(
        providerId = "unknown",
        displayName = "Unregistered Provider",
        capabilities = setOf(capability),
        supportedInputTypes = emptyList(),
        supportedOutputTypes = emptyList(),
        version = "0",
        missingConfiguration = listOf("Provider not registered for ${capability.label}"),
      )

    if (!providerConfig.enabled) {
      val msg = "${providerConfig.displayName} is disabled in provider configuration."
      return AiResult.Failure(AiFailure.ProviderUnavailable(msg))
    }

    if (useCache) {
      val cached = cacheManager.get<T>(dedupKey)
      if (cached != null) {
        val reqId = "cache_${UUID.randomUUID().toString().take(8)}"
        val traceId = UUID.randomUUID().toString().take(12)
        usageMonitor.recordExecution(
          providerId = providerConfig.providerId,
          modelId = providerConfig.modelIdentifier,
          feature = capability,
          latencyMs = 1L,
          success = true,
          cacheHit = true,
        )
        return AiResult.Success(
          data = cached,
          provenance = AiProvenance.LOCAL_DETERMINISTIC,
          usage = AiUsageMetadata(
            requestId = reqId,
            traceId = traceId,
            providerId = providerConfig.providerId,
            modelIdentifier = providerConfig.modelIdentifier,
            latencyMs = 1L,
            cacheHit = true,
          ),
        )
      }
    }

    if (!usageMonitor.canProceedFairUse(isVisionFrame = isVisionFrame)) {
      return AiResult.Failure(
        AiFailure.FairUseLimitReached(
          "Fair-use protection paused rapid AI calls briefly so Zestory stays free for everyone. Please try again in a few seconds.",
        ),
      )
    }

    // Deduplicate concurrent identical requests (e.g. rapid double-tap).
    inFlight[dedupKey]?.let { existing ->
      return try {
        existing.deferred.await() as AiResult<T>
      } catch (_: CancellationException) {
        AiResult.Failure(AiFailure.Cancelled())
      }
    }

    val requestId = "req_${UUID.randomUUID().toString().take(8)}"
    val traceId = "tr_${UUID.randomUUID().toString().take(12)}"
    val deferred = CompletableDeferred<AiResult<Any>>()
    val entry = InFlightEntry(deferred = deferred)
    val raceWinner = inFlight.putIfAbsent(dedupKey, entry)
    if (raceWinner != null) {
      return try {
        raceWinner.deferred.await() as AiResult<T>
      } catch (_: CancellationException) {
        AiResult.Failure(AiFailure.Cancelled())
      }
    }

    updateStatus(AiRequestStatus(requestId, traceId, capability, AiRequestStage.QUEUED, 1))

    val job = scope.launch {
      val startMs = System.currentTimeMillis()
      try {
        val policy = providerConfig.retryPolicy
        val timeoutMs = timeoutOverrideMs ?: providerConfig.timeoutMs
        var attempt = 1
        var delayMs = policy.initialDelayMs
        var lastResult: AiResult<T>? = null

        while (attempt <= policy.maxAttempts.coerceAtLeast(1)) {
          updateStatus(
            AiRequestStatus(
              requestId = requestId,
              traceId = traceId,
              capability = capability,
              stage = if (attempt == 1) AiRequestStage.RUNNING else AiRequestStage.RETRYING,
              attempt = attempt,
            ),
          )

          val timedResult = withTimeoutOrNull(timeoutMs) {
            block(requestId, traceId)
          }

          val resolved: AiResult<T> = timedResult ?: AiResult.Failure(
            failure = AiFailure.Timeout("${providerConfig.displayName} timed out after ${timeoutMs}ms."),
            requestId = requestId,
          )
          lastResult = resolved

          if (resolved is AiResult.Success) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            if (useCache && resolved.provenance != AiProvenance.NOT_CONFIGURED) {
              cacheManager.put(dedupKey, resolved.data as Any)
            }
            registry.recordSuccess(providerConfig.providerId, requestId)
            usageMonitor.recordExecution(
              providerId = providerConfig.providerId,
              modelId = providerConfig.modelIdentifier,
              feature = capability,
              latencyMs = latency,
              success = true,
              cacheHit = false,
            )
            updateStatus(AiRequestStatus(requestId, traceId, capability, AiRequestStage.SUCCEEDED, attempt))
            val enriched = resolved.copy(
              usage = AiUsageMetadata(
                requestId = requestId,
                traceId = traceId,
                providerId = providerConfig.providerId,
                modelIdentifier = providerConfig.modelIdentifier,
                latencyMs = latency,
                cacheHit = false,
              ),
            )
            deferred.complete(enriched as AiResult<Any>)
            return@launch
          }

          val failure = (resolved as AiResult.Failure).failure
          val safeMessage = com.example.core.security.SensitiveLogSanitizer.sanitizeDetail(failure.message, maxLength = 180)
          // Never retry permanent failures (NotConfigured, InvalidCredentials, InvalidResponse, SafetyBlocked).
          if (!failure.isRetryable || attempt >= policy.maxAttempts) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            registry.recordFailure(providerConfig.providerId, requestId, safeMessage)
            usageMonitor.recordExecution(
              providerId = providerConfig.providerId,
              modelId = providerConfig.modelIdentifier,
              feature = capability,
              latencyMs = latency,
              success = false,
              cacheHit = false,
            )
            updateStatus(AiRequestStatus(requestId, traceId, capability, AiRequestStage.FAILED, attempt, safeMessage))
            deferred.complete(resolved.copy(requestId = requestId) as AiResult<Any>)
            return@launch
          }

          delay(delayMs.coerceAtMost(policy.maxDelayMs))
          delayMs = (delayMs * policy.backoffMultiplier).toLong().coerceAtMost(policy.maxDelayMs)
          attempt++
        }

        deferred.complete((lastResult ?: AiResult.Failure(AiFailure.ProviderUnavailable("Request failed."))) as AiResult<Any>)
      } catch (_: CancellationException) {
        updateStatus(AiRequestStatus(requestId, traceId, capability, AiRequestStage.CANCELLED, 1, "Cancelled by user"))
        deferred.complete(AiResult.Failure(AiFailure.Cancelled(), requestId = requestId))
      } finally {
        inFlight.remove(dedupKey, entry)
      }
    }
    entry.job = job

    deferred.invokeOnCompletion {
      if (deferred.isCancelled) {
        job.cancel()
      }
    }

    return try {
      deferred.await() as AiResult<T>
    } catch (_: CancellationException) {
      AiResult.Failure(AiFailure.Cancelled(), requestId = requestId)
    }
  }

  fun cancelRequest(dedupKey: String) {
    val entry = inFlight.remove(dedupKey) ?: return
    entry.job?.cancel()
    entry.deferred.complete(AiResult.Failure(AiFailure.Cancelled("Request cancelled by user.")))
  }

  private fun updateStatus(status: AiRequestStatus) {
    val updated = _activeRequests.value + (status.requestId to status)
    if (updated.size <= MAX_TRACKED_STATUSES) {
      _activeRequests.value = updated
      return
    }
    val active = updated.filterValues {
      it.stage == AiRequestStage.QUEUED || it.stage == AiRequestStage.RUNNING || it.stage == AiRequestStage.RETRYING
    }
    val recentTerminal = updated.entries
      .filterNot { it.key in active }
      .toList()
      .takeLast(MAX_TRACKED_STATUSES - active.size.coerceAtMost(MAX_TRACKED_STATUSES))
      .associate { it.toPair() }
    _activeRequests.value = active + recentTerminal
  }

  private companion object {
    const val MAX_TRACKED_STATUSES = 24
  }
}
