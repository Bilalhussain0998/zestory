package com.example.core.security

/**
 * Redacts credentials, tokens, passphrases, emails, and oversized base64 blobs
 * before writing diagnostic events, UI status messages, or logs.
 */
object SensitiveLogSanitizer {
  private val bearerRegex = Regex("(?i)bearer\\s+[a-z0-9._\\-+/=]+")
  private val jwtRegex = Regex("eyJ[a-zA-Z0-9_-]{6,}\\.[a-zA-Z0-9._-]+(?:\\.[a-zA-Z0-9._-]+)?")
  private val keyValueSecretRegex = Regex(
    "(?i)\\b(api[_-]?key|apikey|token|access[_-]?token|refresh[_-]?token|secret|password|passphrase|authorization|x-api-key)\\s*[:=]\\s*[^\\s,;\"']+",
  )
  private val emailRegex = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
  private val longBase64Regex = Regex("[A-Za-z0-9+/=_-]{64,}")

  fun sanitizeDetail(raw: String?, maxLength: Int = 240): String {
    if (raw.isNullOrBlank()) return ""
    var cleaned = raw.trim()
      .replace(bearerRegex, "Bearer [redacted]")
      .replace(jwtRegex, "[redacted-jwt]")
      .replace(keyValueSecretRegex) { match ->
        val key = match.groupValues.getOrNull(1) ?: "secret"
        "$key=[redacted]"
      }
      .replace(emailRegex, "[redacted-email]")
      .replace(longBase64Regex, "[redacted-payload]")
    cleaned = cleaned.replace('\n', ' ').replace('\r', ' ').replace(Regex("\\s+"), " ").trim()
    return if (cleaned.length > maxLength) cleaned.take(maxLength - 3) + "..." else cleaned
  }

  fun sanitizeErrorMessage(
    error: Throwable?,
    fallback: String = "An unexpected operation error occurred.",
  ): String {
    val msg = error?.message
    val sanitized = sanitizeDetail(msg, maxLength = 180)
    return sanitized.ifBlank { fallback }
  }
}
