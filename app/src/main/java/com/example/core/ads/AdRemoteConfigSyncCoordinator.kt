package com.example.core.ads

import com.example.core.backend.ZestoryBackendApiService
import com.example.core.common.AppConfig
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Fetches optional remote AdMob policy configuration from Zestory backend in the background.
 * Never blocks app launch; silently retains cached config or safe local defaults when offline/unconfigured.
 */
class AdRemoteConfigSyncCoordinator(
  private val configProvider: AdMobConfigProvider,
  private val serviceProvider: () -> ZestoryBackendApiService?,
  ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  private val scope = CoroutineScope(SupervisorJob() + ioDispatcher + CoroutineExceptionHandler { _, _ -> })
  private val refreshStarted = AtomicBoolean(false)

  fun refreshInBackgroundOnce() {
    if (!AppConfig.isBackendConfigured) return
    if (!refreshStarted.compareAndSet(false, true)) return
    scope.launch {
      refreshNow()
    }
  }

  suspend fun refreshNow(): Boolean {
    if (!AppConfig.isBackendConfigured) return false
    val service = serviceProvider() ?: return false
    val fetched = runCatching { service.getMonetizationConfig() }.getOrNull() ?: return false
    configProvider.applyRemoteConfig(fetched)
    return true
  }

  fun shutdown() {
    scope.cancel()
  }
}
