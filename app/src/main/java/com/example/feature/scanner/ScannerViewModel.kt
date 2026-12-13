package com.example.feature.scanner

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResult
import com.example.core.common.AppConfig
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.data.ScannerSessionRepository
import com.example.core.model.DetectedIngredient
import com.example.core.model.IngredientCategory
import com.example.core.model.ScannerDetectionStatus
import com.example.core.network.FoodVisionProvider
import com.example.core.network.StructuredIngredientDataset
import com.example.core.network.StructuredIngredientEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
  val structuredSuggestions: List<StructuredIngredientEntry> = StructuredIngredientDataset.entries,
)

class ScannerViewModel(
  private val sessionRepository: ScannerSessionRepository,
  @Suppress("unused") private val foodVisionProvider: FoodVisionProvider,
  private val aiGateway: AiGateway,
  private val capabilityMonitor: DeviceCapabilityMonitor? = null,
) : ViewModel() {

  private val _controls = MutableStateFlow(ScannerControlsState())
  private var lastFrameAnalyzedAtMs: Long = 0L
  private var frameCounter: Int = 0
  private var analysisJob: Job? = null
  private val analysisErrorHandler = CoroutineExceptionHandler { _, throwable ->
    if (throwable !is CancellationException) {
      _controls.value = _controls.value.copy(
        detectionStatus = ScannerDetectionStatus.ConnectionIssueRetrying(
          throwable.localizedMessage ?: "Transient frame analysis error",
        ),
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
    val notice = if (!AppConfig.isBackendConfigured) {
      "Live NVIDIA Nemotron & Object Detection await backend credentials. Use Manual Entry or Demo Sample Mode."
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
  ) {
    val now = System.currentTimeMillis()
    val lowLight = averageLuma < 45.0
    if (_controls.value.isLowLight != lowLight) {
      _controls.value = _controls.value.copy(isLowLight = lowLight)
    }
    if (_controls.value.isPaused || aiGateway.currentMode == AiOperatingMode.UNCONFIGURED) return
    val samplingIntervalMs = capabilityMonitor?.profile?.value?.scannerAnalysisIntervalMs ?: 2_200L
    if (analysisJob?.isActive == true) return
    if (now - lastFrameAnalyzedAtMs < samplingIntervalMs) return
    lastFrameAnalyzedAtMs = now
    frameCounter++

    val online = isNetworkAvailable(context)
    if (!online && aiGateway.currentMode == AiOperatingMode.CONNECTED) {
      _controls.value = _controls.value.copy(
        detectionStatus = ScannerDetectionStatus.OfflineFallback("No network — using manual mode"),
      )
      return
    }

    val payload = sampledBytes?.takeIf { it.isNotEmpty() } ?: byteArrayOf(
      (frameCounter and 0xFF).toByte(),
      (averageLuma.toInt().coerceIn(0, 255)).toByte(),
    )
    analysisJob = viewModelScope.launch(analysisErrorHandler) {
      try {
        _controls.value = _controls.value.copy(detectionStatus = ScannerDetectionStatus.AnalyzingFood)
        // Run object tracking separately from Vision recognition
        aiGateway.detectTrackedObjects(
          frameWidth = frameWidth.coerceAtLeast(1),
          frameHeight = frameHeight.coerceAtLeast(1),
          frameIndex = frameCounter,
          averageLuma = averageLuma,
        )
        when (
          val result = aiGateway.recognizeFood(
            imageBytes = payload,
            widthPx = frameWidth.coerceAtLeast(1),
            heightPx = frameHeight.coerceAtLeast(1),
            averageLuma = averageLuma,
            isOnline = online,
            localeCode = "en",
          )
        ) {
          is AiResult.Success -> {
            _controls.value = _controls.value.copy(
              detectionStatus = ScannerDetectionStatus.ScanningForIngredients,
              providerNotice = result.data.disclaimer,
            )
          }
          is AiResult.Failure -> when (val f = result.failure) {
            is AiFailure.NotConfigured -> _controls.value = _controls.value.copy(
              detectionStatus = ScannerDetectionStatus.Idle,
              providerNotice = f.message,
            )
            is AiFailure.NoInternet -> _controls.value = _controls.value.copy(
              detectionStatus = ScannerDetectionStatus.OfflineFallback(f.message),
            )
            else -> _controls.value = _controls.value.copy(
              detectionStatus = ScannerDetectionStatus.ConnectionIssueRetrying(f.message),
            )
          }
        }
      } catch (cancel: CancellationException) {
        if (_controls.value.detectionStatus is ScannerDetectionStatus.AnalyzingFood) {
          _controls.value = _controls.value.copy(detectionStatus = ScannerDetectionStatus.Idle)
        }
        throw cancel
      }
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
      analysisJob?.cancel()
    }
    _controls.value = _controls.value.copy(isPaused = nextPaused)
  }

  override fun onCleared() {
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

  fun clearSelectionOnly() {
    sessionRepository.clearSelectionOnly()
  }

  fun clearScan() {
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
  )

  class Factory(
    private val sessionRepository: ScannerSessionRepository,
    private val foodVisionProvider: FoodVisionProvider,
    private val aiGateway: AiGateway,
    private val capabilityMonitor: DeviceCapabilityMonitor? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ScannerViewModel(sessionRepository, foodVisionProvider, aiGateway, capabilityMonitor) as T
  }
}
