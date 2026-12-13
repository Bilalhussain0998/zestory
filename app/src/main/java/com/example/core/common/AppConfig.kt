package com.example.core.common

import com.example.core.security.NetworkSecurityPolicy
import java.net.URI

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String, val isOffline: Boolean = false) : UiState<Nothing>
}

enum class BackendEnvironment(val label: String) {
  UNCONFIGURED("Offline / Local-First"),
  LOCAL_DEV("Local Development"),
  STAGING("Staging"),
  PRODUCTION("Production"),
}

object AppConfig {
  // Backend API gateway URL (NestJS + PostgreSQL + Prisma + Redis/BullMQ + Nemotron / ERNIE 5.5).
  // Remains empty in unconfigured local-first/offline builds unless configured via environment/build setup.
  const val API_BASE_URL: String = ""

  @Volatile
  private var runtimeBaseUrlOverride: String = ""

  @Volatile
  private var runtimeEnvironment: BackendEnvironment = BackendEnvironment.UNCONFIGURED

  @Volatile
  private var allowLoopbackHttpForDevOrTest: Boolean = false

  val effectiveBaseUrl: String
    get() {
      val raw = runtimeBaseUrlOverride.ifBlank { API_BASE_URL }.trim()
      if (raw.isBlank()) return ""
      val normalized = if (raw.endsWith("/")) raw else "$raw/"
      return if (isValidEndpointUrl(normalized)) normalized else ""
    }

  val environment: BackendEnvironment
    get() = if (effectiveBaseUrl.isBlank()) BackendEnvironment.UNCONFIGURED else runtimeEnvironment

  val isBackendConfigured: Boolean
    get() = effectiveBaseUrl.isNotBlank()

  val isLoopbackAllowedForTesting: Boolean
    get() = allowLoopbackHttpForDevOrTest

  fun configure(
    baseUrl: String,
    environment: BackendEnvironment = BackendEnvironment.PRODUCTION,
    allowLoopbackHttp: Boolean = false,
  ): Boolean {
    val clean = baseUrl.trim()
    val candidate = if (clean.isNotEmpty() && !clean.endsWith("/")) "$clean/" else clean
    allowLoopbackHttpForDevOrTest = allowLoopbackHttp
    if (!isValidEndpointUrl(candidate)) {
      runtimeBaseUrlOverride = ""
      runtimeEnvironment = BackendEnvironment.UNCONFIGURED
      return false
    }
    runtimeBaseUrlOverride = candidate
    runtimeEnvironment = environment
    return true
  }

  fun resetToDefaults() {
    runtimeBaseUrlOverride = ""
    runtimeEnvironment = BackendEnvironment.UNCONFIGURED
    allowLoopbackHttpForDevOrTest = false
  }

  private fun isValidEndpointUrl(url: String): Boolean {
    if (url.isBlank()) return false
    if (NetworkSecurityPolicy.isHttpsUrlValid(url)) return true
    if (!allowLoopbackHttpForDevOrTest) return false
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme.equals("http", ignoreCase = true) &&
      uri.userInfo.isNullOrBlank() &&
      (host == "127.0.0.1" || host == "localhost" || host == "10.0.2.2")
  }

  const val APP_NAME: String = "Zestory"
  const val APP_TAGLINE: String = "Scan. Discover. Cook."
  const val APP_VERSION: String = "1.0.0"
}
