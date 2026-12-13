package com.example.core.ads

import android.content.Context
import com.google.android.gms.ads.MobileAds
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class AdSdkInitStatus {
  NOT_STARTED,
  INITIALIZING,
  READY,
  FAILED_SAFE,
}

fun interface MobileAdsSdkGateway {
  suspend fun initialize(context: Context): Boolean
}

class GoogleMobileAdsSdkGateway : MobileAdsSdkGateway {
  override suspend fun initialize(context: Context): Boolean {
    return runCatching {
      suspendCancellableCoroutine { cont ->
        MobileAds.initialize(context.applicationContext) {
          if (cont.isActive) cont.resume(true)
        }
      }
    }.getOrDefault(false)
  }
}

/**
 * Thread-safe, idempotent initializer for Google Mobile Ads SDK.
 * Runs off the blocking startup critical path, guarantees single execution per process,
 * and degrades gracefully if Google Play Services or SDK initialization fails.
 */
class AdSdkInitializer(
  private val sdkGateway: MobileAdsSdkGateway = GoogleMobileAdsSdkGateway(),
  ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  private val scope = CoroutineScope(
    SupervisorJob() + ioDispatcher + CoroutineExceptionHandler { _, _ ->
      _status.value = AdSdkInitStatus.FAILED_SAFE
    },
  )
  private val startedOrReady = AtomicBoolean(false)
  private val _status = MutableStateFlow(AdSdkInitStatus.NOT_STARTED)
  val status: StateFlow<AdSdkInitStatus> = _status.asStateFlow()

  val isReady: Boolean
    get() = _status.value == AdSdkInitStatus.READY

  fun ensureInitializedAsync(
    context: Context?,
    configProvider: AdMobConfigProvider,
    consentState: AdConsentState,
  ) {
    if (context == null) return
    val policy = configProvider.currentPolicy
    if (policy.appId.isBlank() || policy.enabledPlacements.isEmpty()) return
    if (!consentState.canRequestAds) return
    if (!startedOrReady.compareAndSet(false, true)) return

    _status.value = AdSdkInitStatus.INITIALIZING
    scope.launch {
      val ok = runCatching { sdkGateway.initialize(context) }.getOrDefault(false)
      _status.value = if (ok) AdSdkInitStatus.READY else AdSdkInitStatus.FAILED_SAFE
    }
  }

  suspend fun ensureInitializedBlocking(
    context: Context?,
    configProvider: AdMobConfigProvider,
    consentState: AdConsentState,
  ): Boolean {
    if (context == null) return false
    val policy = configProvider.currentPolicy
    if (policy.appId.isBlank() || policy.enabledPlacements.isEmpty()) return false
    if (!consentState.canRequestAds) return false
    if (_status.value == AdSdkInitStatus.READY) return true
    if (!startedOrReady.compareAndSet(false, true)) {
      return _status.value == AdSdkInitStatus.READY
    }
    _status.value = AdSdkInitStatus.INITIALIZING
    val ok = runCatching { sdkGateway.initialize(context) }.getOrDefault(false)
    _status.value = if (ok) AdSdkInitStatus.READY else AdSdkInitStatus.FAILED_SAFE
    return ok
  }

  fun shutdown() {
    scope.cancel()
  }
}
