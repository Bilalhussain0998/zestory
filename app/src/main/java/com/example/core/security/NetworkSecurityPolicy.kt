package com.example.core.security

import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Enforces HTTPS-only remote transport, URL credential checks, strict timeouts,
 * and redacted HTTP logging. Certificate pinning applies once a verified
 * production backend host and SPKI pin are configured.
 */
object NetworkSecurityPolicy {

  fun isHttpsUrlValid(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val trimmed = rawUrl.trim()
    if (trimmed.any { it.isWhitespace() }) return false
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (!uri.userInfo.isNullOrBlank()) return false
    val host = uri.host?.trim().orEmpty()
    if (host.isBlank()) return false
    return true
  }

  fun createHardenedOkHttpClient(
    connectTimeoutSec: Long = 15L,
    readTimeoutSec: Long = 20L,
    writeTimeoutSec: Long = 20L,
    pinnedHost: String? = null,
    spkiSha256Pin: String? = null,
    enableRedactedLogging: Boolean = false,
  ): OkHttpClient {
    val builder = OkHttpClient.Builder()
      .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
      .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
      .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
      .followRedirects(false)
      .followSslRedirects(false)

    if (!pinnedHost.isNullOrBlank() && !spkiSha256Pin.isNullOrBlank()) {
      val pin = CertificatePinner.Builder()
        .add(pinnedHost.trim(), spkiSha256Pin.trim())
        .build()
      builder.certificatePinner(pin)
    }

    if (enableRedactedLogging) {
      val logger = HttpLoggingInterceptor.Logger { message ->
        // Never print raw Authorization, Cookie, or API key headers.
        val redacted = SensitiveLogSanitizer.sanitizeDetail(message, maxLength = 220)
        println("[ZestoryNet] $redacted")
      }
      val interceptor = HttpLoggingInterceptor(logger).apply {
        level = HttpLoggingInterceptor.Level.BASIC
        redactHeader("Authorization")
        redactHeader("Cookie")
        redactHeader("Set-Cookie")
        redactHeader("X-API-Key")
      }
      builder.addInterceptor(interceptor)
    }

    return builder.build()
  }

  fun pinningStatusSummary(configuredBackendUrl: String? = null): String {
    return if (isHttpsUrlValid(configuredBackendUrl)) {
      "HTTPS enforced by Network Security Config. Add production SPKI pins when locking the API host."
    } else {
      "Cleartext HTTP traffic is blocked app-wide. TLS pinning hook ready once a production HTTPS backend URL is configured."
    }
  }
}
