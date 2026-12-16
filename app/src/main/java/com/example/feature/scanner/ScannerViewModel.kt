package com.example.feature.scanner

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResult
import com.example.core.common.AppConfig
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.common.ImageCompressionHelper
import com.example.core.data.ScannerSessionRepository
import com.example.core.data.SecurityAuditRepository
import com.example.core.model.ConfidenceTier
import com.example.core.model.ConsentCategory
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.FreshnessObservation
import com.example.core.model.IngredientCategory
import com.example.core.model.ScannerDetectionStatus
import com.example.core.network.FoodVisionProvider
import com.example.core.network.IngredientIdentityResolver
import com.example.core.network.StructuredIngredientDataset
import com.example.core.network.StructuredIngredientEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScannerUiState(
  val detectedIngredients: List<DetectedIngredient> = emptyList(),
  val recentlyRemoved: List<DetectedIngredient> = emptyList(),
  val selectedCount: Int = 0,
  val isPaused: Boolean = false,
  val isFlashEnabled: Boolean = false,
  val isFlashSupported: Boolean = false,
  val useFrontCamera: Boolean = false,
  val isLowLight: Boolean = false,
  val isTrayExpanded: Boolean = false,
  val isDemoModeActive: Boolean = false,
  val cameraError: String? = null,
  val detectionStatus: ScannerDetectionStatus = ScannerDetectionStatus.Idle,
  val providerNotice: String? = null,
  val freshnessBanner: String? = null,
  val needsAiConsentEnable: Boolean = false,
  val captureTrigger: Int = 0,
  val hasLatestFrame: Boolean = false,
  val showRelatedPopup: Boolean = false,
  val scannedPopupSeedItems: List<DetectedIngredient> = emptyList(),
  val relatedIngredientSuggestions: List<StructuredIngredientEntry> = emptyList(),
  val structuredSuggestions: List<StructuredIngredientEntry> = StructuredIngredientDataset.entries,
)

class ScannerViewModel(
  private val sessionRepository: ScannerSessionRepository,
  @Suppress("unused") private val foodVisionProvider: FoodVisionProvider,
  private val aiGateway: AiGateway,
  private val capabilityMonitor: DeviceCapabilityMonitor? = null,
  private val securityAuditRepository: SecurityAuditRepository? = null,
) : ViewModel() {

  private val _controls = MutableStateFlow(ScannerControlsState())
  private var lastFrameAnalyzedAtMs: Long = 0L
  private var frameCounter: Int = 0
  private var analysisJob: Job? = null
  private var frameCaptureTimeoutJob: Job? = null

  @Volatile
  private var latestJpegFrame: Triple<ByteArray, Int, Int>? = null

  @Volatile
  private var latestAverageLuma: Double = 110.0

  private val analysisErrorHandler = CoroutineExceptionHandler { _, throwable ->
    if (throwable !is CancellationException) {
      _controls.value = _controls.value.copy(
        detectionStatus = ScannerDetectionStatus.ConnectionIssueRetrying(
          throwable.localizedMessage ?: "Transient frame analysis error",
        ),
        providerNotice = throwable.localizedMessage ?: "Vision scan encountered a temporary error.",
      )
    }
  }

  val uiState: StateFlow<ScannerUiState> = combine(
    sessionRepository.ingredients,
    sessionRepository.recentlyRemoved,
    sessionRepository.demoModeActive,
    _controls,
  ) { ingredients, removed, demoActive, controls ->
    ScannerUiState(
      detectedIngredients = ingredients,
      recentlyRemoved = removed,
      selectedCount = ingredients.count { it.isSelected },
      isPaused = controls.isPaused,
      isFlashEnabled = controls.isFlashEnabled,
      isFlashSupported = controls.isFlashSupported,
      useFrontCamera = controls.useFrontCamera,
      isLowLight = controls.isLowLight,
      isTrayExpanded = controls.isTrayExpanded,
      isDemoModeActive = demoActive,
      cameraError = controls.cameraError,
      detectionStatus = controls.detectionStatus,
      providerNotice = controls.providerNotice,
      freshnessBanner = controls.freshnessBanner,
      needsAiConsentEnable = controls.needsAiConsentEnable,
      captureTrigger = controls.captureTrigger,
      hasLatestFrame = controls.hasLatestFrame,
      showRelatedPopup = controls.showRelatedPopup,
      scannedPopupSeedItems = controls.scannedPopupSeedItems,
      relatedIngredientSuggestions = controls.relatedIngredientSuggestions,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = ScannerUiState(),
  )

  fun onCameraStarted(context: Context) {
    val online = isNetworkAvailable(context)
    val mode = aiGateway.currentMode
    val status = when {
      !online && mode == AiOperatingMode.CONNECTED ->
        ScannerDetectionStatus.OfflineFallback("Offline — manual search & cached recipes available")
      !AppConfig.isBackendConfigured && mode != AiOperatingMode.DEMO_SIMULATED ->
        ScannerDetectionStatus.Idle
      else -> ScannerDetectionStatus.ScanningForIngredients
    }
    val notice = if (!AppConfig.isBackendConfigured && mode != AiOperatingMode.DEMO_SIMULATED) {
      "Cloud AI Gateway not configured. Use Scan Photo after setup or Manual Add."
    } else null
    _controls.value = _controls.value.copy(detectionStatus = status, providerNotice = notice)
  }

  fun onCameraBound(hasFlash: Boolean) {
    _controls.value = _controls.value.copy(
      isFlashSupported = hasFlash,
      isFlashEnabled = if (hasFlash) _controls.value.isFlashEnabled else false,
      cameraError = null,
    )
  }

  fun onCameraUnavailable(errorMessage: String) {
    _controls.value = _controls.value.copy(
      cameraError = errorMessage,
      isFlashSupported = false,
      isFlashEnabled = false,
    )
  }

  fun retryCamera() {
    _controls.value = _controls.value.copy(
      cameraError = null,
      detectionStatus = ScannerDetectionStatus.ScanningForIngredients,
    )
  }

  fun onFrameSampled(
    averageLuma: Double,
    context: Context,
    frameWidth: Int = 1080,
    frameHeight: Int = 1920,
    sampledBytes: ByteArray? = null,
    fromManualCapture: Boolean = false,
  ) {
    val now = System.currentTimeMillis()
    latestAverageLuma = averageLuma
    val validJpeg = sampledBytes?.takeIf { it.size > 128 }
    if (validJpeg != null) {
      frameCaptureTimeoutJob?.cancel()
      latestJpegFrame = Triple(validJpeg, frameWidth.coerceAtLeast(1), frameHeight.coerceAtLeast(1))
      if (!_controls.value.hasLatestFrame) {
        _controls.value = _controls.value.copy(hasLatestFrame = true)
      }
    }

    val lowLight = averageLuma < 45.0
    if (_controls.value.isLowLight != lowLight) {
      _controls.value = _controls.value.copy(isLowLight = lowLight)
    }

    if (!fromManualCapture && (_controls.value.isPaused || aiGateway.currentMode != AiOperatingMode.DEMO_SIMULATED)) {
      return
    }
    val samplingIntervalMs = maxOf(
      4_200L,
      capabilityMonitor?.profile?.value?.scannerAnalysisIntervalMs ?: 2_200L,
    )
    if (!fromManualCapture) {
      if (analysisJob?.isActive == true) return
      if (now - lastFrameAnalyzedAtMs < samplingIntervalMs) return
    }
    if (validJpeg == null && aiGateway.currentMode == AiOperatingMode.CONNECTED) {
      return
    }

    lastFrameAnalyzedAtMs = now
    frameCounter++

    val payload = validJpeg ?: byteArrayOf(
      (frameCounter and 0xFF).toByte(),
      (averageLuma.toInt().coerceIn(0, 255)).toByte(),
    )
    launchVisionAnalysis(
      context = context,
      imageBytes = payload,
      widthPx = frameWidth.coerceAtLeast(1),
      heightPx = frameHeight.coerceAtLeast(1),
      averageLuma = averageLuma,
      forceRefresh = fromManualCapture,
      openRelatedPopupOnSuccess = fromManualCapture,
    )
  }

  fun scanLatestFrameNow(context: Context) {
    val cached = latestJpegFrame
    if (cached != null) {
      frameCaptureTimeoutJob?.cancel()
      analysisJob?.cancel()
      launchVisionAnalysis(
        context = context,
        imageBytes = cached.first,
        widthPx = cached.second,
        heightPx = cached.third,
        averageLuma = latestAverageLuma,
        forceRefresh = true,
        openRelatedPopupOnSuccess = true,
      )
    } else {
      // Ask preview analyzer for an immediate fresh JPEG capture with safety timeout
      frameCaptureTimeoutJob?.cancel()
      _controls.value = _controls.value.copy(
        captureTrigger = _controls.value.captureTrigger + 1,
        detectionStatus = ScannerDetectionStatus.AnalyzingFood,
        providerNotice = "Capturing frame for AI analysis...",
      )
      frameCaptureTimeoutJob = viewModelScope.launch {
        delay(4_500L)
        if (_controls.value.detectionStatus is ScannerDetectionStatus.AnalyzingFood && latestJpegFrame == null) {
          _controls.value = _controls.value.copy(
            detectionStatus = ScannerDetectionStatus.ScanningForIngredients,
            providerNotice = "Camera frame not ready yet — tap Scan Frame again or pick a photo with Scan Photo.",
          )
        }
      }
    }
  }

  fun analyzePhotoUri(context: Context, uri: Uri) {
    frameCaptureTimeoutJob?.cancel()
    analysisJob?.cancel()
    analysisJob = viewModelScope.launch(analysisErrorHandler) {
      _controls.value = _controls.value.copy(
        detectionStatus = ScannerDetectionStatus.AnalyzingFood,
        providerNotice = "Compressing & analyzing photo with AI...",
        needsAiConsentEnable = false,
      )
      val compressed = withContext(Dispatchers.IO) {
        ImageCompressionHelper.compressUriToJpeg(context, uri)
      }
      if (compressed == null) {
        _controls.value = _controls.value.copy(
          detectionStatus = ScannerDetectionStatus.ScanningForIngredients,
          providerNotice = "Could not read selected photo. Please try another image.",
        )
        return@launch
      }
      val (bytes, w, h) = compressed
      runVisionRecognitionSuspend(
        context = context,
        imageBytes = bytes,
        widthPx = w,
        heightPx = h,
        averageLuma = 128.0,
        forceRefresh = true,
        openRelatedPopupOnSuccess = true,
      )
    }
  }

  fun enableCloudAiConsent(context: Context) {
    viewModelScope.launch {
      securityAuditRepository?.setConsent(ConsentCategory.AI_PROCESSING, true)
      securityAuditRepository?.setConsent(ConsentCategory.CAMERA_AND_IMAGE_PROCESSING, true)
      _controls.value = _controls.value.copy(
        needsAiConsentEnable = false,
        providerNotice = "Cloud AI enabled — tap Scan Frame or Scan Photo.",
      )
      latestJpegFrame?.let { scanLatestFrameNow(context) }
    }
  }

  private fun launchVisionAnalysis(
    context: Context,
    imageBytes: ByteArray,
    widthPx: Int,
    heightPx: Int,
    averageLuma: Double,
    forceRefresh: Boolean,
    openRelatedPopupOnSuccess: Boolean = false,
  ) {
    analysisJob = viewModelScope.launch(analysisErrorHandler) {
      runVisionRecognitionSuspend(
        context = context,
        imageBytes = imageBytes,
        widthPx = widthPx,
        heightPx = heightPx,
        averageLuma = averageLuma,
        forceRefresh = forceRefresh,
        openRelatedPopupOnSuccess = openRelatedPopupOnSuccess,
      )
    }
  }

  private suspend fun runVisionRecognitionSuspend(
    context: Context,
    imageBytes: ByteArray,
    widthPx: Int,
    heightPx: Int,
    averageLuma: Double,
    forceRefresh: Boolean,
    openRelatedPopupOnSuccess: Boolean = false,
  ) {
    val online = isNetworkAvailable(context)
    if (!online && aiGateway.currentMode == AiOperatingMode.CONNECTED) {
      _controls.value = _controls.value.copy(
        detectionStatus = ScannerDetectionStatus.OfflineFallback("No network — using manual mode"),
        providerNotice = "No internet connection. Add ingredients manually or reconnect.",
      )
      return
    }
    try {
      _controls.value = _controls.value.copy(
        detectionStatus = ScannerDetectionStatus.AnalyzingFood,
        needsAiConsentEnable = false,
      )
      when (
        val result = aiGateway.recognizeFood(
          imageBytes = imageBytes,
          widthPx = widthPx.coerceAtLeast(1),
          heightPx = heightPx.coerceAtLeast(1),
          averageLuma = averageLuma,
          isOnline = online,
          localeCode = "en",
          forceRefresh = forceRefresh,
        )
      ) {
        is AiResult.Success -> {
          val mapped = result.data.items.map { item ->
            val tier = item.confidenceTier ?: ConfidenceTier.NEEDS_CONFIRMATION
            val primaryName = item.candidateFoodNames.firstOrNull()?.trim()
              ?.takeIf { it.isNotBlank() }
              ?: item.normalizedIdentity.replaceFirstChar { it.uppercase() }
            val normKey = IngredientIdentityResolver.normalizeKey(
              item.normalizedIdentity.ifBlank { primaryName },
            )
            DetectedIngredient(
              id = "vision_${normKey}_${item.detectionId}",
              normalizedKey = normKey,
              displayName = primaryName,
              category = item.category,
              confidence = when (tier) {
                ConfidenceTier.HIGH -> 0.92f
                ConfidenceTier.NEEDS_CONFIRMATION -> 0.72f
                ConfidenceTier.UNCERTAIN -> 0.45f
              },
              confidenceTier = tier,
              possibleMatches = item.candidateFoodNames.distinct(),
              freshness = FreshnessObservation.UNABLE_TO_ASSESS,
              source = DetectionSource.CAMERA_VISION,
              isSelected = tier == ConfidenceTier.HIGH,
              boundingBoxNormalized = item.boundingBox,
              packagedFoodInfo = item.packagedFoodInfo,
            )
          }
          if (mapped.isNotEmpty()) {
            sessionRepository.mergeDetections(mapped)
          }
          val existingKeys = sessionRepository.ingredients.value.map { it.normalizedKey }.toSet()
          val related = if (mapped.isNotEmpty()) {
            StructuredIngredientDataset.suggestRelatedIngredients(
              detectedKeys = mapped.map { it.normalizedKey },
              excludeKeys = existingKeys,
              limit = 8,
            )
          } else {
            emptyList()
          }
          val highCount = mapped.count { it.isSelected }
          val notice = when {
            mapped.isEmpty() ->
              "No food spotted in this view — point closer or use Scan Photo."
            highCount == 0 ->
              "Found ${mapped.size} food(s) — confirm & add related items • ${result.data.disclaimer}"
            else ->
              "Detected ${mapped.size} item(s) • ${result.data.disclaimer}"
          }
          _controls.value = _controls.value.copy(
            detectionStatus = ScannerDetectionStatus.ScanningForIngredients,
            providerNotice = notice,
            needsAiConsentEnable = false,
            showRelatedPopup = openRelatedPopupOnSuccess && mapped.isNotEmpty(),
            scannedPopupSeedItems = if (mapped.isNotEmpty()) mapped else _controls.value.scannedPopupSeedItems,
            relatedIngredientSuggestions = if (mapped.isNotEmpty()) related else _controls.value.relatedIngredientSuggestions,
          )
        }
        is AiResult.Failure -> when (val f = result.failure) {
          is AiFailure.NotConfigured -> _controls.value = _controls.value.copy(
            detectionStatus = ScannerDetectionStatus.Idle,
            providerNotice = f.message,
          )
          is AiFailure.NoInternet -> _controls.value = _controls.value.copy(
            detectionStatus = ScannerDetectionStatus.OfflineFallback(f.message),
            providerNotice = f.message,
          )
          is AiFailure.ProviderUnavailable -> _controls.value = _controls.value.copy(
            detectionStatus = ScannerDetectionStatus.Idle,
            providerNotice = f.message,
            needsAiConsentEnable = f.message.contains("Consent", ignoreCase = true),
          )
          else -> _controls.value = _controls.value.copy(
            detectionStatus = ScannerDetectionStatus.ConnectionIssueRetrying(f.message),
            providerNotice = f.message,
          )
        }
      }
    } catch (cancel: CancellationException) {
      if (_controls.value.detectionStatus is ScannerDetectionStatus.AnalyzingFood) {
        _controls.value = _controls.value.copy(detectionStatus = ScannerDetectionStatus.ScanningForIngredients)
      }
      throw cancel
    }
  }

  fun assessSelectedIngredientFreshness(ingredientName: String) {
    viewModelScope.launch {
      val avgLuma = if (_controls.value.isLowLight) 30.0 else 110.0
      when (val res = aiGateway.assessFreshness(ingredientName, avgLuma)) {
        is AiResult.Success -> {
          _controls.value = _controls.value.copy(
            freshnessBanner = "${res.data.ingredientName}: ${res.data.observation.label} — ${res.data.visualExplanation} (${res.data.safetyNote})",
          )
        }
        is AiResult.Failure -> {
          _controls.value = _controls.value.copy(freshnessBanner = res.failure.message)
        }
      }
    }
  }

  fun togglePause() {
    val nextPaused = !_controls.value.isPaused
    if (nextPaused) {
      frameCaptureTimeoutJob?.cancel()
      analysisJob?.cancel()
    }
    _controls.value = _controls.value.copy(isPaused = nextPaused)
  }

  override fun onCleared() {
    frameCaptureTimeoutJob?.cancel()
    analysisJob?.cancel()
    super.onCleared()
  }

  fun toggleFlash() {
    if (_controls.value.isFlashSupported) {
      _controls.value = _controls.value.copy(isFlashEnabled = !_controls.value.isFlashEnabled)
    }
  }

  fun switchCamera() {
    _controls.value = _controls.value.copy(
      useFrontCamera = !_controls.value.useFrontCamera,
      isFlashEnabled = false,
      cameraError = null,
    )
  }

  fun toggleTrayExpanded() {
    _controls.value = _controls.value.copy(isTrayExpanded = !_controls.value.isTrayExpanded)
  }

  fun toggleDemoMode(enable: Boolean) {
    sessionRepository.toggleDemoMode(enable)
  }

  fun toggleIngredientSelection(id: String) {
    sessionRepository.toggleSelection(id)
  }

  fun confirmPossibleMatch(id: String, chosenName: String) {
    sessionRepository.confirmPossibleMatch(id, chosenName)
  }

  fun dismissUncertainMatch(id: String) {
    sessionRepository.dismissUncertainDetection(id)
  }

  fun removeIngredient(id: String) {
    sessionRepository.removeIngredient(id)
  }

  fun restoreRemoved(id: String) {
    sessionRepository.restoreRemovedIngredient(id)
  }

  fun addManualIngredient(name: String, category: IngredientCategory? = null) {
    sessionRepository.addManualIngredient(name, explicitCategory = category)
  }

  fun openRelatedPopup() {
    val current = sessionRepository.ingredients.value
    val seed = _controls.value.scannedPopupSeedItems.ifEmpty { current }
    val keys = current.map { it.normalizedKey }.toSet()
    val suggestions = StructuredIngredientDataset.suggestRelatedIngredients(
      detectedKeys = seed.map { it.normalizedKey }.ifEmpty { keys },
      excludeKeys = keys,
      limit = 8,
    )
    _controls.value = _controls.value.copy(
      scannedPopupSeedItems = seed,
      relatedIngredientSuggestions = suggestions,
      showRelatedPopup = true,
    )
  }

  fun dismissRelatedPopup() {
    _controls.value = _controls.value.copy(showRelatedPopup = false)
  }

  fun toggleRelatedSuggestion(entry: StructuredIngredientEntry) {
    val existing = sessionRepository.ingredients.value.firstOrNull { it.normalizedKey == entry.normalizedKey }
    if (existing != null && existing.isSelected) {
      sessionRepository.removeIngredient(existing.id)
    } else {
      sessionRepository.addManualIngredient(entry.displayName, explicitCategory = entry.category)
    }
  }

  fun clearSelectionOnly() {
    sessionRepository.clearSelectionOnly()
  }

  fun clearScan() {
    _controls.value = _controls.value.copy(
      showRelatedPopup = false,
      scannedPopupSeedItems = emptyList(),
      relatedIngredientSuggestions = emptyList(),
    )
    sessionRepository.clearSession()
  }

  private fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  private data class ScannerControlsState(
    val isPaused: Boolean = false,
    val isFlashEnabled: Boolean = false,
    val isFlashSupported: Boolean = false,
    val useFrontCamera: Boolean = false,
    val isLowLight: Boolean = false,
    val isTrayExpanded: Boolean = false,
    val cameraError: String? = null,
    val detectionStatus: ScannerDetectionStatus = ScannerDetectionStatus.Idle,
    val providerNotice: String? = null,
    val freshnessBanner: String? = null,
    val needsAiConsentEnable: Boolean = false,
    val captureTrigger: Int = 0,
    val hasLatestFrame: Boolean = false,
    val showRelatedPopup: Boolean = false,
    val scannedPopupSeedItems: List<DetectedIngredient> = emptyList(),
    val relatedIngredientSuggestions: List<StructuredIngredientEntry> = emptyList(),
  )

  class Factory(
    private val sessionRepository: ScannerSessionRepository,
    private val foodVisionProvider: FoodVisionProvider,
    private val aiGateway: AiGateway,
    private val capabilityMonitor: DeviceCapabilityMonitor? = null,
    private val securityAuditRepository: SecurityAuditRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ScannerViewModel(
        sessionRepository = sessionRepository,
        foodVisionProvider = foodVisionProvider,
        aiGateway = aiGateway,
        capabilityMonitor = capabilityMonitor,
        securityAuditRepository = securityAuditRepository,
      ) as T
  }
}
