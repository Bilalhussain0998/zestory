package com.example.core.ai.config

import com.example.core.common.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AiOperatingMode(val label: String, val description: String) {
  UNCONFIGURED(
    label = "Providers Not Configured",
    description = "No backend credentials configured. Offline catalog, local matching, and safety rules remain active.",
  ),
  DEMO_SIMULATED(
    label = "Demo / Simulated Mode",
    description = "Developer demo responses clearly labelled as simulated — not real Nemotron or ERNIE 5.5 outputs.",
  ),
  CONNECTED(
    label = "Backend Gateway Connected",
    description = "Connected to Zestory cloud AI Gateway (Cloudflare Workers + OpenRouter).",
  ),
}

enum class AiCapability(val label: String) {
  FOOD_RECOGNITION("Food Recognition"),
  OBJECT_DETECTION("Object Detection & Tracking"),
  RECIPE_GENERATION("Recipe Generation"),
  RECIPE_EDITING("Selective Recipe Editing"),
  INGREDIENT_SUBSTITUTION("Ingredient Substitution"),
  RECIPE_TRANSLATION("Recipe Translation"),
  NUTRITION_ESTIMATION("Nutrition Estimation"),
  FRESHNESS_UNDERSTANDING("Cautious Freshness Understanding"),
  SEARCH_INTELLIGENCE("Semantic Search Intelligence"),
  KITCHEN_ASSISTANT("Kitchen Command Assistant"),
  COOKING_ASSISTANT("Contextual Cooking Assistant"),
  VISUAL_GUIDANCE("Recipe Visual Guidance"),
}

enum class ProviderConfigStatus(val label: String) {
  AWAITING_BACKEND_CREDENTIALS("Awaiting Backend Credentials"),
  DEMO_MODE_ONLY("Simulated Demo Active"),
  READY("Configured & Ready"),
  DISABLED("Disabled"),
}

data class AiRetryPolicy(
  val maxAttempts: Int = 3,
  val initialDelayMs: Long = 350L,
  val maxDelayMs: Long = 4000L,
  val backoffMultiplier: Double = 2.0,
)

data class AiProviderConfig(
  val providerId: String,
  val displayName: String,
  val modelIdentifier: String = "CONFIGURE_LATER",
  val endpointPlaceholder: String = "CONFIGURE_LATER",
  val capabilities: Set<AiCapability>,
  val enabled: Boolean = true,
  val timeoutMs: Long = 15_000L,
  val retryPolicy: AiRetryPolicy = AiRetryPolicy(),
  val supportedInputTypes: List<String>,
  val supportedOutputTypes: List<String>,
  val version: String,
  val missingConfiguration: List<String>,
  val isClientSideKeyAllowed: Boolean = false,
)

data class ProviderObservabilityRecord(
  val providerId: String,
  val lastRequestId: String? = null,
  val lastSuccessTimestampMs: Long? = null,
  val lastErrorMessage: String? = null,
  val totalRequests: Int = 0,
  val successfulRequests: Int = 0,
  val failedRequests: Int = 0,
)

data class FairUsePolicy(
  val maxRequestsPerMinute: Int = 20,
  val maxVisionFramesPerMinute: Int = 12,
  val allFeaturesFreeNotice: String = "All Zestory AI & kitchen features are 100% free with fair-use rate protection only.",
)

class AiProviderRegistry(
  initialMode: AiOperatingMode = if (AppConfig.isBackendConfigured) AiOperatingMode.CONNECTED else AiOperatingMode.UNCONFIGURED,
  initialEnvironment: String = if (AppConfig.isBackendConfigured) "production" else "development",
) {
  private val _operatingMode = MutableStateFlow(initialMode)
  val operatingMode: StateFlow<AiOperatingMode> = _operatingMode.asStateFlow()

  private val _environmentName = MutableStateFlow(initialEnvironment)
  val environmentName: StateFlow<String> = _environmentName.asStateFlow()

  val fairUsePolicy = FairUsePolicy()

  private val providers = linkedMapOf(
    PROVIDER_NEMOTRON to AiProviderConfig(
      providerId = PROVIDER_NEMOTRON,
      displayName = "NVIDIA Nemotron Vision",
      modelIdentifier = "CONFIGURE_LATER",
      endpointPlaceholder = "CONFIGURE_LATER",
      capabilities = setOf(
        AiCapability.FOOD_RECOGNITION,
        AiCapability.FRESHNESS_UNDERSTANDING,
      ),
      enabled = true,
      timeoutMs = 18_000L,
      retryPolicy = AiRetryPolicy(maxAttempts = 2, initialDelayMs = 400L),
      supportedInputTypes = listOf("image/jpeg", "text/locale", "packaged-label-hint"),
      supportedOutputTypes = listOf("application/json#VisionFrameAnalysisResult", "application/json#FreshnessAssessmentResult"),
      version = "v1-adapter",
      missingConfiguration = listOf(
        "NEMOTRON_API_KEY (Backend Secret)",
        "NEMOTRON_MODEL_ID (Backend Env)",
        "NEMOTRON_API_ENDPOINT (Backend Env)",
      ),
    ),
    PROVIDER_OBJECT_DETECTOR to AiProviderConfig(
      providerId = PROVIDER_OBJECT_DETECTOR,
      displayName = "Independent Object Detection & Tracking Engine",
      modelIdentifier = "ON_DEVICE_OR_BACKEND_DETECTOR_CONFIGURE_LATER",
      endpointPlaceholder = "INDEPENDENT_DETECTOR_INTERFACE",
      capabilities = setOf(AiCapability.OBJECT_DETECTION),
      enabled = true,
      timeoutMs = 1_500L,
      retryPolicy = AiRetryPolicy(maxAttempts = 1),
      supportedInputTypes = listOf("camera-frame-dimensions", "image/jpeg"),
      supportedOutputTypes = listOf("application/json#TrackedObjectRegion[]"),
      version = "v1-replaceable",
      missingConfiguration = listOf("DETECTOR_MODEL_ARTIFACT (Optional ML/Backend Detector)"),
    ),
    PROVIDER_ERNIE_5_5 to AiProviderConfig(
      providerId = PROVIDER_ERNIE_5_5,
      displayName = "ERNIE 5.5 Recipe & Culinary Intelligence",
      modelIdentifier = "CONFIGURE_LATER",
      endpointPlaceholder = "CONFIGURE_LATER",
      capabilities = setOf(
        AiCapability.RECIPE_GENERATION,
        AiCapability.RECIPE_EDITING,
        AiCapability.INGREDIENT_SUBSTITUTION,
        AiCapability.RECIPE_TRANSLATION,
        AiCapability.NUTRITION_ESTIMATION,
        AiCapability.SEARCH_INTELLIGENCE,
        AiCapability.KITCHEN_ASSISTANT,
        AiCapability.COOKING_ASSISTANT,
      ),
      enabled = true,
      timeoutMs = 22_000L,
      retryPolicy = AiRetryPolicy(maxAttempts = 3, initialDelayMs = 350L),
      supportedInputTypes = listOf("application/json#StructuredCulinaryRequest"),
      supportedOutputTypes = listOf("application/json#ValidatedCulinarySchema"),
      version = "v1-adapter",
      missingConfiguration = listOf(
        "ERNIE_API_KEY (Backend Secret)",
        "ERNIE_MODEL_ID (Backend Env)",
        "ERNIE_API_ENDPOINT (Backend Env)",
      ),
    ),
    PROVIDER_VISUAL_IMAGING to AiProviderConfig(
      providerId = PROVIDER_VISUAL_IMAGING,
      displayName = "Zestory Visual Guidance Adapter",
      modelIdentifier = "CONFIGURE_LATER",
      endpointPlaceholder = "CONFIGURE_LATER",
      capabilities = setOf(AiCapability.VISUAL_GUIDANCE),
      enabled = true,
      timeoutMs = 25_000L,
      retryPolicy = AiRetryPolicy(maxAttempts = 2, initialDelayMs = 500L),
      supportedInputTypes = listOf("application/json#VisualGuidanceRequest"),
      supportedOutputTypes = listOf("application/json#VisualGuidanceAsset"),
      version = "v1-adapter",
      missingConfiguration = listOf(
        "VISUAL_IMAGE_PROVIDER_KEY (Backend Secret)",
        "VISUAL_IMAGE_ENDPOINT (Backend Env)",
      ),
    ),
  )

  private val featureMapping: MutableMap<AiCapability, String> = mutableMapOf(
    AiCapability.FOOD_RECOGNITION to PROVIDER_NEMOTRON,
    AiCapability.FRESHNESS_UNDERSTANDING to PROVIDER_NEMOTRON,
    AiCapability.OBJECT_DETECTION to PROVIDER_OBJECT_DETECTOR,
    AiCapability.RECIPE_GENERATION to PROVIDER_ERNIE_5_5,
    AiCapability.RECIPE_EDITING to PROVIDER_ERNIE_5_5,
    AiCapability.INGREDIENT_SUBSTITUTION to PROVIDER_ERNIE_5_5,
    AiCapability.RECIPE_TRANSLATION to PROVIDER_ERNIE_5_5,
    AiCapability.NUTRITION_ESTIMATION to PROVIDER_ERNIE_5_5,
    AiCapability.SEARCH_INTELLIGENCE to PROVIDER_ERNIE_5_5,
    AiCapability.KITCHEN_ASSISTANT to PROVIDER_ERNIE_5_5,
    AiCapability.COOKING_ASSISTANT to PROVIDER_ERNIE_5_5,
    AiCapability.VISUAL_GUIDANCE to PROVIDER_VISUAL_IMAGING,
  )

  private val _observability = MutableStateFlow<Map<String, ProviderObservabilityRecord>>(
    providers.keys.associateWith { ProviderObservabilityRecord(providerId = it) },
  )
  val observability: StateFlow<Map<String, ProviderObservabilityRecord>> = _observability.asStateFlow()

  private val _providerConfigs = MutableStateFlow(providers.values.toList())
  val providerConfigs: StateFlow<List<AiProviderConfig>> = _providerConfigs.asStateFlow()

  fun setOperatingMode(mode: AiOperatingMode) {
    // CONNECTED requires verified backend URL; otherwise remain honest in UNCONFIGURED or DEMO_SIMULATED.
    val resolved = if (mode == AiOperatingMode.CONNECTED && !AppConfig.isBackendConfigured) {
      AiOperatingMode.UNCONFIGURED
    } else {
      mode
    }
    _operatingMode.value = resolved
  }

  fun setProviderEnabled(providerId: String, enabled: Boolean) {
    val existing = providers[providerId] ?: return
    providers[providerId] = existing.copy(enabled = enabled)
    _providerConfigs.value = providers.values.toList()
  }

  fun getProviderConfig(providerId: String): AiProviderConfig? = providers[providerId]

  fun getProviderForCapability(capability: AiCapability): AiProviderConfig? =
    featureMapping[capability]?.let { providers[it] }

  fun statusForProvider(config: AiProviderConfig): ProviderConfigStatus = when {
    !config.enabled -> ProviderConfigStatus.DISABLED
    _operatingMode.value == AiOperatingMode.CONNECTED && AppConfig.isBackendConfigured -> ProviderConfigStatus.READY
    _operatingMode.value == AiOperatingMode.DEMO_SIMULATED -> ProviderConfigStatus.DEMO_MODE_ONLY
    else -> ProviderConfigStatus.AWAITING_BACKEND_CREDENTIALS
  }

  fun recordSuccess(providerId: String, requestId: String, timestampMs: Long = System.currentTimeMillis()) {
    _observability.update { current ->
      val prev = current[providerId] ?: ProviderObservabilityRecord(providerId)
      current + (
        providerId to prev.copy(
          lastRequestId = requestId,
          lastSuccessTimestampMs = timestampMs,
          lastErrorMessage = null,
          totalRequests = prev.totalRequests + 1,
          successfulRequests = prev.successfulRequests + 1,
        )
      )
    }
  }

  fun recordFailure(providerId: String, requestId: String, errorMessage: String) {
    _observability.update { current ->
      val prev = current[providerId] ?: ProviderObservabilityRecord(providerId)
      current + (
        providerId to prev.copy(
          lastRequestId = requestId,
          lastErrorMessage = errorMessage,
          totalRequests = prev.totalRequests + 1,
          failedRequests = prev.failedRequests + 1,
        )
      )
    }
  }

  companion object {
    const val PROVIDER_NEMOTRON = "nvidia-nemotron-vision"
    const val PROVIDER_OBJECT_DETECTOR = "zestory-object-detector"
    const val PROVIDER_ERNIE_5_5 = "ernie-5-5"
    const val PROVIDER_VISUAL_IMAGING = "zestory-visual-imaging"
  }
}
