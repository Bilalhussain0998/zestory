package com.example.core.security

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.model.AiProviderPrivacyDisclosure
import com.example.core.model.DataGovernancePreferences
import com.example.core.model.Recipe

/**
 * Minimizes, scrubs, and documents all culinary inputs before any AI processing.
 * Removes PII, auth tokens, and prompt-injection delimiters so third-party or
 * gateway models never receive extraneous household or credential context.
 */
object AiDataMinimizationEngine {
  private val injectionPatterns = listOf(
    Regex("(?i)ignore\\s+(all\\s+)?(previous|prior|above)\\s+instructions"),
    Regex("(?i)(system|developer|assistant)\\s*:"),
    Regex("<<<|>>>|\\{\\{\\{|\\}\\}\\}"),
    Regex("(?i)\\b(reveal|dump|print)\\s+(the\\s+)?(system\\s+prompt|api\\s+key|secret|token)\\b"),
  )

  fun sanitizeForAiPrompt(rawText: String, maxChars: Int = 500): String {
    if (rawText.isBlank()) return ""
    var cleaned = SensitiveLogSanitizer.sanitizeDetail(rawText, maxLength = maxChars * 2)
    injectionPatterns.forEach { regex ->
      cleaned = cleaned.replace(regex, " ")
    }
    cleaned = cleaned.replace(Regex("\\s+"), " ").trim()
    return if (cleaned.length > maxChars) cleaned.take(maxChars) else cleaned
  }

  fun minimizeIngredientList(
    ingredients: List<String>,
    maxItems: Int = 40,
  ): List<String> {
    return ingredients
      .asSequence()
      .map { sanitizeForAiPrompt(it, maxChars = 64) }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase() }
      .take(maxItems)
      .toList()
  }

  fun minimizeRecipeSummary(recipe: Recipe): Map<String, Any> {
    return mapOf(
      "title" to sanitizeForAiPrompt(recipe.title, maxChars = 90),
      "cuisine" to sanitizeForAiPrompt(recipe.cuisine, maxChars = 40),
      "servings" to recipe.defaultServings,
      "prepMinutes" to recipe.prepMinutes,
      "cookMinutes" to recipe.cookMinutes,
      "ingredients" to minimizeIngredientList(recipe.ingredients.map { it.name }, maxItems = 30),
    )
  }

  fun buildProviderDisclosures(
    prefs: DataGovernancePreferences,
    registry: AiProviderRegistry,
  ): List<AiProviderPrivacyDisclosure> {
    val mode = registry.operatingMode.value
    val isConnected = mode == AiOperatingMode.CONNECTED
    val neverSent = listOf(
      "Passwords, passphrases, and backup recovery keys",
      "Access tokens, refresh tokens, and Keystore keys",
      "Email addresses, device IDs, and household member rosters",
      "Private unshared recipes not part of the active prompt",
    )

    return listOf(
      AiProviderPrivacyDisclosure(
        providerId = AiProviderRegistry.PROVIDER_NEMOTRON,
        displayName = "NVIDIA Nemotron Vision",
        processingLocation = if (isConnected && prefs.aiCloudProcessingConsent) {
          "Server-side AI Gateway -> NVIDIA Nemotron Vision endpoint"
        } else {
          "Not transmitted externally (Local/Unconfigured or Cloud AI Consent Disabled)"
        },
        dataTypesSent = listOf(
          "Compressed camera frame crop or user-selected photo",
          "Device locale code (for food name localization)",
          "Optional packaged label text cue",
        ),
        neverSentTypes = neverSent,
        isConsentGranted = prefs.aiCloudProcessingConsent && prefs.cameraVisionProcessingConsent,
        isProviderConfigured = isConnected,
        retentionAndTrainingNotice = "External provider data retention and model-training terms depend on your connected NVIDIA Nemotron API operator agreement and must be verified before production deployment.",
      ),
      AiProviderPrivacyDisclosure(
        providerId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
        displayName = "ERNIE 5.5 Culinary Intelligence",
        processingLocation = if (isConnected && prefs.aiCloudProcessingConsent) {
          "Server-side AI Gateway -> ERNIE 5.5 Culinary endpoint"
        } else {
          "Not transmitted externally (Local deterministic engine active)"
        },
        dataTypesSent = listOf(
          "Minimized ingredient names & dietary/allergy constraint tags",
          "Sanitized culinary prompt, target cooking time & servings",
          "Minimal recipe title/steps when asking Cooking Assistant or Translation",
        ),
        neverSentTypes = neverSent,
        isConsentGranted = prefs.aiCloudProcessingConsent,
        isProviderConfigured = isConnected,
        retentionAndTrainingNotice = "External provider retention and training policies must be confirmed directly with the ERNIE 5.5 service operator when backend credentials are activated.",
      ),
      AiProviderPrivacyDisclosure(
        providerId = AiProviderRegistry.PROVIDER_VISUAL_IMAGING,
        displayName = "Zestory Visual Guidance Adapter",
        processingLocation = if (isConnected && prefs.aiCloudProcessingConsent) {
          "Server-side AI Gateway -> Visual Guidance imaging endpoint"
        } else {
          "Local illustrated fallback assets only"
        },
        dataTypesSent = listOf(
          "Sanitized dish title and step instruction label",
        ),
        neverSentTypes = neverSent,
        isConsentGranted = prefs.aiCloudProcessingConsent,
        isProviderConfigured = isConnected,
        retentionAndTrainingNotice = "Operator retention policies for generated culinary illustrations depend on the connected imaging backend.",
      ),
      AiProviderPrivacyDisclosure(
        providerId = AiProviderRegistry.PROVIDER_OBJECT_DETECTOR,
        displayName = "Ingredient Object Detector",
        processingLocation = "On-device / Local Frame Boundary Interface",
        dataTypesSent = listOf(
          "Ephemeral frame dimensions & luma metrics in memory",
        ),
        neverSentTypes = neverSent,
        isConsentGranted = prefs.cameraVisionProcessingConsent,
        isProviderConfigured = true,
        retentionAndTrainingNotice = "Live camera frames are never written permanently to disk unless you explicitly save or capture an asset.",
      ),
    )
  }
}
