package com.example.feature.scanner

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryAnimatedIntCounter
import com.example.core.designsystem.motion.ZestoryAnimatedStatusText
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.LocalPerformanceProfile
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.IngredientCategory
import com.example.core.model.ScannerDetectionStatus
import com.example.core.network.StructuredIngredientDataset
import java.util.concurrent.Executors
import kotlin.math.roundToInt

private enum class CameraPermissionState {
  GRANTED,
  DENIED_CAN_ASK,
  PERMANENTLY_DENIED,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScannerScreen(
  viewModel: ScannerViewModel,
  onNavigateBack: () -> Unit,
  onContinueToReview: () -> Unit,
  cameraConsentEnabled: Boolean = true,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val performanceProfile = LocalPerformanceProfile.current
  val hasCameraHardware = remember(context) {
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
  }

  var hasAskedPermission by rememberSaveable { mutableStateOf(false) }

  fun evaluatePermission(): CameraPermissionState {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
      PackageManager.PERMISSION_GRANTED
    if (granted) return CameraPermissionState.GRANTED
    val activity = context as? Activity
    val shouldShowRationale = activity != null &&
      ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
    return if (hasAskedPermission && !shouldShowRationale) {
      CameraPermissionState.PERMANENTLY_DENIED
    } else {
      CameraPermissionState.DENIED_CAN_ASK
    }
  }

  var permissionState by remember { mutableStateOf(evaluatePermission()) }

  val permissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasAskedPermission = true
    permissionState = if (granted) {
      CameraPermissionState.GRANTED
    } else {
      evaluatePermission()
    }
  }

  // Re-check permission if user returns from Android App Settings
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        permissionState = evaluatePermission()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(Unit) {
    // Only report initial camera readiness; never abruptly auto-prompt OS permission on screen open.
    viewModel.onCameraStarted(context)
  }

  var showManualSheet by remember { mutableStateOf(false) }
  var showExitConfirmDialog by remember { mutableStateOf(false) }
  var disambiguationTarget by remember { mutableStateOf<DetectedIngredient?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      viewModel.analyzePhotoUri(context, uri)
    }
  }

  val attemptExit = {
    if (state.selectedCount > 0) {
      showExitConfirmDialog = true
    } else {
      onNavigateBack()
    }
  }

  BackHandler(enabled = true) {
    attemptExit()
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color(0xFF0E1410)),
  ) {
    // 1. Live CameraX Preview or Permission / Consent / Unavailable Fallback
    when {
      !cameraConsentEnabled -> {
        CameraFallbackNotice(
          title = "Camera scanning is paused in Privacy Controls",
          description = "You turned off Camera & Image Processing consent. Add ingredients manually, try Demo Sample Mode, or re-enable Camera consent in Profile -> Consent Management.",
          primaryButtonLabel = "Add Ingredients Manually",
          onPrimaryClick = { showManualSheet = true },
        )
      }
      !hasCameraHardware -> {
        CameraFallbackNotice(
          title = "Camera hardware unavailable",
          description = "No camera sensor was detected on this device. Add ingredients manually or try Demo Sample Mode below.",
          primaryButtonLabel = "Add Ingredients Manually",
          onPrimaryClick = { showManualSheet = true },
        )
      }
      permissionState == CameraPermissionState.GRANTED && state.cameraError == null -> {
        CameraXPreviewSurface(
          useFrontCamera = state.useFrontCamera,
          isFlashEnabled = state.isFlashEnabled,
          isPaused = state.isPaused,
          minSampleIntervalMs = performanceProfile.scannerAnalysisIntervalMs,
          captureTrigger = state.captureTrigger,
          onCameraBound = { hasFlash -> viewModel.onCameraBound(hasFlash) },
          onCameraError = { msg -> viewModel.onCameraUnavailable(msg) },
          onLumaSampled = { avgLuma, frameW, frameH, jpegBytes, fromManual ->
            viewModel.onFrameSampled(
              averageLuma = avgLuma,
              context = context,
              frameWidth = frameW,
              frameHeight = frameH,
              sampledBytes = jpegBytes,
              fromManualCapture = fromManual,
            )
          },
          modifier = Modifier.fillMaxSize(),
        )
        ScannerViewfinderBrackets(
          isActiveScanning = !state.isPaused && state.detectedIngredients.isEmpty(),
          modifier = Modifier.fillMaxSize(),
        )
      }
      permissionState == CameraPermissionState.GRANTED && state.cameraError != null -> {
        CameraFallbackNotice(
          title = "Camera unavailable",
          description = state.cameraError ?: "Unable to initialize device camera. You can still add ingredients manually or try Demo Sample Mode.",
          primaryButtonLabel = "Add Ingredients Manually",
          onPrimaryClick = { showManualSheet = true },
          secondaryButtonLabel = "Retry Camera",
          onSecondaryClick = { viewModel.retryCamera() },
        )
      }
      permissionState == CameraPermissionState.PERMANENTLY_DENIED -> {
        CameraFallbackNotice(
          title = "Camera permission disabled",
          description = "Zestory needs camera access to scan your kitchen ingredients live. Open app settings to allow camera access, or add ingredients manually.",
          primaryButtonLabel = "Open App Settings",
          onPrimaryClick = {
            val intent = Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.fromParts("package", context.packageName, null),
            )
            context.startActivity(intent)
          },
          showSettingsIcon = true,
          secondaryButtonLabel = "Add Manually",
          onSecondaryClick = { showManualSheet = true },
        )
      }
      else -> {
        CameraFallbackNotice(
          title = "Camera access needed to scan food",
          description = "Allow camera access to preview ingredients live, or add ingredients manually below.",
          primaryButtonLabel = "Enable Camera",
          onPrimaryClick = {
            hasAskedPermission = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
          },
          secondaryButtonLabel = "Add Manually",
          onSecondaryClick = { showManualSheet = true },
        )
      }
    }

    // 2. Interactive Ingredient Detection Overlays (independent IDs; never merges overlapping objects)
    val motion = LocalZestoryMotionConfig.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val widthPx = constraints.maxWidth.toFloat()
      val heightPx = constraints.maxHeight.toFloat()
      state.detectedIngredients.forEachIndexed { idx, item ->
        val box = item.boundingBoxNormalized ?: return@forEachIndexed
        val x = (box.left * widthPx).roundToInt()
        val y = (box.top * heightPx).roundToInt()
        val entryProgress = remember(item.id) { Animatable(if (motion.isReducedMotion) 1f else 0f) }
        LaunchedEffect(item.id, motion.isReducedMotion) {
          if (!motion.isReducedMotion && entryProgress.value < 1f) {
            val stagger = if (motion.allowStaggeredReveal) (idx.coerceAtMost(4) * 35L) else 0L
            if (stagger > 0L) kotlinx.coroutines.delay(stagger)
            entryProgress.animateTo(1f, animationSpec = motion.snappySpring())
          } else {
            entryProgress.snapTo(1f)
          }
        }
        val bgColor by animateColorAsState(
          targetValue = when {
            item.isSelected -> ZestoryForestGreen.copy(alpha = 0.92f)
            item.confidenceTier != ConfidenceTier.HIGH -> ZestoryWarningContainer.copy(alpha = 0.96f)
            else -> Color.Black.copy(alpha = 0.74f)
          },
          animationSpec = motion.shortTween(),
          label = "overlayBg_${item.id}",
        )
        val borderColor by animateColorAsState(
          targetValue = if (item.isSelected) ZestoryLeafGreen else Color.White.copy(alpha = 0.75f),
          animationSpec = motion.shortTween(),
          label = "overlayBorder_${item.id}",
        )
        val selectionScale by animateFloatAsState(
          targetValue = if (item.isSelected && !motion.isReducedMotion) 1.04f else 1f,
          animationSpec = motion.snappySpring(),
          label = "overlayScale_${item.id}",
        )
        val overlayInteraction = remember(item.id) { MutableInteractionSource() }

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = bgColor,
          border = BorderStroke(
            width = if (item.isSelected) 2.dp else 1.5.dp,
            color = borderColor,
          ),
          modifier = Modifier
            .offset { IntOffset(x, y) }
            .zestoryPressScale(overlayInteraction)
            .graphicsLayer {
              val p = entryProgress.value
              val combinedScale = (0.90f + 0.10f * p) * selectionScale
              scaleX = combinedScale
              scaleY = combinedScale
              alpha = 0.7f + 0.3f * p
            }
            .semantics {
              stateDescription = if (item.isSelected) "Selected" else "Not selected"
            }
            .clickable(
              interactionSource = overlayInteraction,
              indication = androidx.compose.material3.ripple(),
            ) {
              if (item.confidenceTier != ConfidenceTier.HIGH && item.possibleMatches.isNotEmpty() && !item.isSelected) {
                disambiguationTarget = item
              } else {
                viewModel.toggleIngredientSelection(item.id)
              }
            }
            .testTag("scanner_overlay_${item.id}"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          ) {
            AnimatedVisibility(
              visible = item.isSelected,
              enter = if (motion.isReducedMotion) androidx.compose.animation.EnterTransition.None else fadeIn(motion.shortTween()) + scaleIn(initialScale = 0.7f, animationSpec = motion.snappySpring()),
              exit = if (motion.isReducedMotion) androidx.compose.animation.ExitTransition.None else fadeOut(motion.shortTween()) + scaleOut(targetScale = 0.7f),
            ) {
              Row {
                Icon(
                  imageVector = Icons.Filled.CheckCircle,
                  contentDescription = "Selected",
                  tint = ZestoryLeafGreen,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
              }
            }
            Column {
              Text(
                text = item.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = if (item.isSelected || item.confidenceTier == ConfidenceTier.HIGH) Color.White else ZestoryCharcoal,
              )
              val subLabel = when {
                item.confidenceTier == ConfidenceTier.UNCERTAIN -> "Uncertain • tap to identify"
                item.confidenceTier == ConfidenceTier.NEEDS_CONFIRMATION -> "Tap to confirm"
                item.source == DetectionSource.DEMO_SAMPLE -> "Demo sample • ${item.freshness.label}"
                else -> item.category.displayName
              }
              Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (item.isSelected || item.confidenceTier == ConfidenceTier.HIGH) Color.White.copy(alpha = 0.85f) else ZestoryWarning,
              )
            }
          }
        }
      }
    }

    // 3. Top Controls Bar (Close, Status Pill, Flash, Camera Switch)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.58f)) {
          IconButton(
            onClick = attemptExit,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("scanner_close_button"),
          ) {
            Icon(Icons.Outlined.Close, contentDescription = "Close scanner", tint = Color.White)
          }
        }

        Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.65f)) {
          val statusLabel = when {
            state.isPaused -> "Scanner paused"
            state.isDemoModeActive -> "Demo Sample Mode (Sample Data)"
            state.detectionStatus is ScannerDetectionStatus.ScanningForIngredients -> "Scanning for ingredients"
            state.detectionStatus is ScannerDetectionStatus.AnalyzingFood -> "Analyzing food"
            state.detectionStatus is ScannerDetectionStatus.ConnectionIssueRetrying -> "Connection issue — retrying"
            state.detectionStatus is ScannerDetectionStatus.OfflineFallback -> "Offline — manual mode"
            else -> "Ready — manual or demo scan"
          }
          ZestoryAnimatedStatusText(
            text = statusLabel,
            style = MaterialTheme.typography.labelMedium,
            color = if (state.isDemoModeActive) ZestoryLeafGreen else Color.White,
            maxLines = 1,
            modifier = Modifier
              .semantics { liveRegion = LiveRegionMode.Polite }
              .padding(horizontal = 14.dp, vertical = 8.dp),
          )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.58f)) {
            IconButton(
              onClick = { viewModel.toggleFlash() },
              enabled = state.isFlashSupported,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("scanner_flash_button"),
            ) {
              Icon(
                imageVector = if (state.isFlashEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                contentDescription = if (state.isFlashSupported) "Toggle flash" else "Flash unavailable",
                tint = when {
                  !state.isFlashSupported -> Color.White.copy(alpha = 0.35f)
                  state.isFlashEnabled -> ZestoryLeafGreen
                  else -> Color.White
                },
              )
            }
          }
          Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.58f)) {
            IconButton(
              onClick = { viewModel.switchCamera() },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("scanner_switch_camera_button"),
            ) {
              Icon(Icons.Outlined.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
            }
          }
        }
      }

      Spacer(Modifier.height(10.dp))

      // Secondary action pills: Pause/Resume, Demo Sample Mode toggle, Low-light hint
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          Surface(
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.58f),
            modifier = Modifier.clickable { viewModel.togglePause() }.testTag("scanner_pause_button"),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
              Icon(
                imageVector = if (state.isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(if (state.isPaused) "Resume" else "Pause", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
          }
        }
        item {
          Surface(
            shape = RoundedCornerShape(50),
            color = if (state.isDemoModeActive) ZestoryForestGreen else Color.Black.copy(alpha = 0.58f),
            border = if (state.isDemoModeActive) BorderStroke(1.dp, ZestoryLeafGreen) else null,
            modifier = Modifier.clickable { viewModel.toggleDemoMode(!state.isDemoModeActive) }.testTag("scanner_demo_mode_toggle"),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
              Icon(Icons.Outlined.Science, contentDescription = null, tint = ZestoryLeafGreen, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = if (state.isDemoModeActive) "Demo Samples: On" else "Demo Sample Mode",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
              )
            }
          }
        }
        if (state.detectedIngredients.isNotEmpty()) {
          item {
            Surface(
              shape = RoundedCornerShape(50),
              color = ZestoryForestGreen.copy(alpha = 0.92f),
              border = BorderStroke(1.dp, ZestoryLeafGreen),
              modifier = Modifier
                .clickable { viewModel.openRelatedPopup() }
                .testTag("scanner_open_related_popup_button"),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ZestoryLeafGreen, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Related +", style = MaterialTheme.typography.labelMedium, color = Color.White)
              }
            }
          }
        }
        if (state.isLowLight) {
          item {
            Surface(shape = RoundedCornerShape(50), color = ZestoryWarningContainer) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                Icon(Icons.Outlined.LightMode, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Low light — enable flash", style = MaterialTheme.typography.labelSmall, color = ZestoryCharcoal)
              }
            }
          }
        }
      }

      if (state.providerNotice != null && !state.isDemoModeActive) {
        Spacer(Modifier.height(8.dp))
        Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.68f)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = state.providerNotice.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = Color.White.copy(alpha = 0.92f),
              modifier = Modifier.weight(1f),
            )
            if (state.needsAiConsentEnable) {
              TextButton(
                onClick = { viewModel.enableCloudAiConsent(context) },
                modifier = Modifier.testTag("scanner_enable_ai_button"),
              ) {
                Text("Enable AI", color = ZestoryLeafGreen)
              }
            }
          }
        }
      }
    }

    // 4. Bottom Docked AI Action Strip + Detected Chips (for detections without bounding boxes) + Expandable Tray
    val trayChevronRotation by animateFloatAsState(
      targetValue = if (state.isTrayExpanded) 180f else 0f,
      animationSpec = motion.snappySpring(),
      label = "scannerTrayChevron",
    )
    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .navigationBarsPadding(),
    ) {
      // Floating AI-detected chips for vision models that return ingredient identifications without boxes
      val unboxedDetections = state.detectedIngredients.filter { it.boundingBoxNormalized == null }
      if (unboxedDetections.isNotEmpty() && !state.isTrayExpanded) {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.padding(bottom = 8.dp).testTag("scanner_unboxed_detections_row"),
        ) {
          items(unboxedDetections, key = { "chip_${it.id}" }) { item ->
            Surface(
              shape = RoundedCornerShape(50),
              color = when {
                item.isSelected -> ZestoryForestGreen.copy(alpha = 0.94f)
                item.confidenceTier != ConfidenceTier.HIGH -> ZestoryWarningContainer.copy(alpha = 0.96f)
                else -> Color.Black.copy(alpha = 0.78f)
              },
              border = BorderStroke(
                width = if (item.isSelected) 1.5.dp else 1.dp,
                color = if (item.isSelected) ZestoryLeafGreen else Color.White.copy(alpha = 0.65f),
              ),
              modifier = Modifier
                .animateItem()
                .clickable {
                  if (item.confidenceTier != ConfidenceTier.HIGH && item.possibleMatches.size > 1 && !item.isSelected) {
                    disambiguationTarget = item
                  } else {
                    viewModel.toggleIngredientSelection(item.id)
                  }
                }
                .testTag("scanner_chip_${item.normalizedKey}"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              ) {
                if (item.isSelected) {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = ZestoryLeafGreen,
                    modifier = Modifier.size(15.dp),
                  )
                  Spacer(Modifier.width(5.dp))
                }
                Text(
                  text = if (item.confidenceTier == ConfidenceTier.HIGH || item.isSelected) {
                    item.displayName
                  } else {
                    "${item.displayName} • Tap"
                  },
                  style = MaterialTheme.typography.labelMedium,
                  color = if (item.isSelected || item.confidenceTier == ConfidenceTier.HIGH) Color.White else ZestoryCharcoal,
                )
              }
            }
          }
        }
      }

      // Direct AI Capture & Photo Picker Pills
      if (!state.isTrayExpanded) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (permissionState == CameraPermissionState.GRANTED && cameraConsentEnabled && state.cameraError == null) {
            Button(
              onClick = { viewModel.scanLatestFrameNow(context) },
              enabled = state.detectionStatus !is ScannerDetectionStatus.AnalyzingFood,
              shape = RoundedCornerShape(50),
              colors = ButtonDefaults.buttonColors(
                containerColor = ZestoryForestGreen.copy(alpha = 0.94f),
                contentColor = Color.White,
              ),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("scanner_capture_button"),
            ) {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = if (state.detectionStatus is ScannerDetectionStatus.AnalyzingFood) "Scanning..." else "Scan Frame",
                maxLines = 1,
              )
            }
          }
          OutlinedButton(
            onClick = {
              photoPickerLauncher.launch(
                androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
              )
            },
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = Color.Black.copy(alpha = 0.65f),
              contentColor = Color.White,
            ),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("scanner_pick_photo_button"),
          ) {
            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp), tint = ZestoryLeafGreen)
            Spacer(Modifier.width(6.dp))
            Text(
              text = if (state.detectionStatus is ScannerDetectionStatus.AnalyzingFood) "New Photo" else "Scan Photo",
              maxLines = 1,
            )
          }
        }
      }

      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .animateContentSize(animationSpec = motion.spatialSpring()),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
      ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
        // Tray Header (tap to expand/collapse)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .semantics {
              stateDescription = if (state.isTrayExpanded) "Expanded" else "Collapsed"
            }
            .clickable { viewModel.toggleTrayExpanded() }
            .testTag("scanner_tray_toggle"),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            ZestoryAnimatedIntCounter(
              value = state.selectedCount,
              format = { "Selected ($it)" },
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
              imageVector = Icons.Outlined.KeyboardArrowUp,
              contentDescription = if (state.isTrayExpanded) "Collapse tray" else "Expand tray",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.graphicsLayer { rotationZ = trayChevronRotation },
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (state.selectedCount > 0 && state.isTrayExpanded) {
              TextButton(
                onClick = { viewModel.clearSelectionOnly() },
                modifier = Modifier.testTag("scanner_clear_selection_button"),
              ) {
                Text("Clear Selection")
              }
            } else if (state.detectedIngredients.isNotEmpty() && state.isTrayExpanded) {
              TextButton(
                onClick = { viewModel.clearScan() },
                modifier = Modifier.testTag("scanner_clear_button"),
              ) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Clear Scan")
              }
            }
            TextButton(
              onClick = { showManualSheet = true },
              modifier = Modifier.testTag("scanner_manual_add_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Manual Add")
            }
          }
        }

        // Undo recovery pill when items were recently removed
        ZestoryCollapsibleSection(visible = state.recentlyRemoved.isNotEmpty()) {
          state.recentlyRemoved.firstOrNull()?.let { latestRemoved ->
            Column {
              Spacer(Modifier.height(6.dp))
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = ZestoryLeafGreenContainer,
                modifier = Modifier
                  .clickable { viewModel.restoreRemoved(latestRemoved.id) }
                  .testTag("scanner_restore_removed_button"),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                  Icon(Icons.Outlined.Restore, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Restore: ${latestRemoved.displayName}", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreen)
                }
              }
            }
          }
        }

        Spacer(Modifier.height(10.dp))

        val selectedItems = state.detectedIngredients.filter { it.isSelected }

        if (!state.isTrayExpanded) {
          // COLLAPSED STATE: Compact thumbnail strip + Continue CTA (maximizes camera visibility)
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (selectedItems.isEmpty()) {
              Text(
                text = "Tap detected foods or Manual Add",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
              )
            } else {
              LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                items(selectedItems, key = { "thumb_${it.id}" }) { item ->
                  IngredientThumbnailBadge(
                    item = item,
                    onClick = { viewModel.toggleTrayExpanded() },
                    modifier = Modifier.animateItem(),
                  )
                }
              }
            }

            val continueBtnInteraction = remember { MutableInteractionSource() }
            Button(
              onClick = onContinueToReview,
              enabled = state.selectedCount > 0,
              interactionSource = continueBtnInteraction,
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier
                .height(48.dp)
                .zestoryPressScale(continueBtnInteraction, enabled = state.selectedCount > 0)
                .testTag("scanner_continue_button"),
            ) {
              Text("Continue (${state.selectedCount})")
            }
          }
        } else {
          // EXPANDED STATE: Full thumbnails, names, source tags, remove controls, Clear Selection, Continue
          if (state.detectedIngredients.isEmpty()) {
            Text(
              text = "No ingredients added yet. Tap Manual Add or enable Demo Sample Mode.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(state.detectedIngredients, key = { "tray_${it.id}" }) { item ->
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = if (item.isSelected) ZestoryLeafGreenContainer else MaterialTheme.colorScheme.surfaceVariant,
                  border = BorderStroke(
                    width = if (item.isSelected) 1.5.dp else 1.dp,
                    color = if (item.isSelected) ZestoryForestGreen else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                  ),
                  modifier = Modifier
                    .fillMaxWidth()
                    .animateItem()
                    .clickable {
                      if (item.confidenceTier != ConfidenceTier.HIGH && item.possibleMatches.isNotEmpty() && !item.isSelected) {
                        disambiguationTarget = item
                      } else {
                        viewModel.toggleIngredientSelection(item.id)
                      }
                    }
                    .testTag("scanner_tray_row_${item.normalizedKey}"),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  ) {
                    IngredientThumbnailBadge(item = item, onClick = { viewModel.toggleIngredientSelection(item.id) })
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(item.displayName, style = MaterialTheme.typography.labelLarge, color = ZestoryCharcoal)
                      val sourceText = when (item.source) {
                        DetectionSource.MANUAL_ENTRY -> "Manual Entry"
                        DetectionSource.DEMO_SAMPLE -> "Demo Sample"
                        DetectionSource.CAMERA_VISION -> "Camera Vision"
                        DetectionSource.PACKAGED_LABEL -> "Packaged Label"
                      }
                      Text(
                        text = "${item.category.displayName} • $sourceText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    if (item.isSelected) {
                      Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = ZestoryForestGreen,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    IconButton(
                      onClick = { viewModel.removeIngredient(item.id) },
                      modifier = Modifier.size(34.dp).testTag("scanner_tray_remove_${item.normalizedKey}"),
                    ) {
                      Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove ${item.displayName}",
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }
            }
          }

          Spacer(Modifier.height(12.dp))

          Button(
            onClick = onContinueToReview,
            enabled = state.selectedCount > 0,
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp)
              .testTag("scanner_continue_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          ) {
            Text(
              text = if (state.selectedCount > 0) "Continue (${state.selectedCount} selected)" else "Select ingredients to continue",
              style = MaterialTheme.typography.titleMedium,
            )
          }
        }
      }
      }
    }
  }

  // Manual Ingredient Search & Custom Entry Sheet (Offline-capable structured dataset)
  if (showManualSheet) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = { showManualSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .navigationBarsPadding(),
      ) {
        Text("Add Ingredients Manually", style = MaterialTheme.typography.titleLarge)
        Text(
          text = "Works offline — search structured ingredients or enter any custom food.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          label = { Text("Search or enter custom ingredient") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("scanner_manual_search_input"),
        )
        Spacer(Modifier.height(10.dp))

        val matches = remember(query) { StructuredIngredientDataset.search(query) }
        val exactInDataset = matches.any { it.displayName.equals(query.trim(), ignoreCase = true) }

        if (query.isNotBlank() && !exactInDataset) {
          Button(
            onClick = {
              viewModel.addManualIngredient(query)
              query = ""
            },
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().testTag("scanner_manual_confirm_add"),
          ) {
            Text("Add Custom: \"${query.trim()}\"")
          }
          Spacer(Modifier.height(10.dp))
        }

        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(matches, key = { it.normalizedKey }) { entry ->
            val existing = state.detectedIngredients.firstOrNull { it.normalizedKey == entry.normalizedKey }
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (existing != null && existing.isSelected) ZestoryLeafGreenContainer else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  if (existing != null) {
                    viewModel.removeIngredient(existing.id)
                  } else {
                    viewModel.addManualIngredient(entry.displayName, entry.category)
                  }
                }
                .testTag("scanner_dataset_item_${entry.normalizedKey}"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(entry.displayName, style = MaterialTheme.typography.titleSmall)
                  Text(entry.category.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (existing != null && existing.isSelected) {
                  Text("Added • Remove", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreen)
                } else {
                  Text("+ Add", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreen)
                }
              }
            }
          }
        }
        Spacer(Modifier.height(16.dp))
      }
    }
  }

  // Low-Confidence / Uncertain Disambiguation Dialog with "None of these" and "Manual Search"
  disambiguationTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { disambiguationTarget = null },
      title = { Text("Identify Ingredient") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "\"${target.displayName}\" (${(target.confidence * 100).toInt()}% confidence) needs confirmation:",
            style = MaterialTheme.typography.bodyMedium,
          )
          target.possibleMatches.forEach { match ->
            OutlinedButton(
              onClick = {
                viewModel.confirmPossibleMatch(target.id, match)
                disambiguationTarget = null
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(match)
            }
          }
          OutlinedButton(
            onClick = {
              viewModel.dismissUncertainMatch(target.id)
              disambiguationTarget = null
            },
            modifier = Modifier.fillMaxWidth().testTag("scanner_disambiguation_none_button"),
          ) {
            Text("None of these")
          }
          TextButton(
            onClick = {
              disambiguationTarget = null
              showManualSheet = true
            },
            modifier = Modifier.fillMaxWidth().testTag("scanner_disambiguation_manual_button"),
          ) {
            Text("Search Manually Instead")
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { disambiguationTarget = null }) { Text("Close") }
      },
    )
  }

  // Post-Scan Detected & Related Foods Quick-Add Popup
  if (state.showRelatedPopup) {
    Dialog(
      onDismissRequest = { viewModel.dismissRelatedPopup() },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .widthIn(max = 520.dp)
          .testTag("scanner_related_ingredients_popup"),
      ) {
        Column(modifier = Modifier.padding(20.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Detected & Related Foods",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
              )
              Text(
                text = "Confirm scanned items & 1-tap add related ingredients.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { viewModel.dismissRelatedPopup() },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("scanner_related_popup_close_button"),
            ) {
              Icon(Icons.Outlined.Close, contentDescription = "Close popup")
            }
          }

          Spacer(Modifier.height(12.dp))

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 380.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            val liveDetectedSeed = state.scannedPopupSeedItems.mapNotNull { seed ->
              state.detectedIngredients.firstOrNull { it.normalizedKey == seed.normalizedKey } ?: seed
            }.ifEmpty { state.detectedIngredients }

            if (liveDetectedSeed.isNotEmpty()) {
              Text(
                text = "Scanned Foods (${liveDetectedSeed.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                liveDetectedSeed.forEach { item ->
                  Surface(
                    shape = RoundedCornerShape(50),
                    color = if (item.isSelected) ZestoryForestGreen else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                      width = 1.dp,
                      color = if (item.isSelected) ZestoryLeafGreen else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clickable {
                        if (item.confidenceTier != ConfidenceTier.HIGH && item.possibleMatches.size > 1 && !item.isSelected) {
                          disambiguationTarget = item
                        } else {
                          viewModel.toggleIngredientSelection(item.id)
                        }
                      }
                      .testTag("scanner_popup_detected_${item.normalizedKey}"),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                      Icon(
                        imageVector = if (item.isSelected) Icons.Filled.CheckCircle else Icons.Outlined.Add,
                        contentDescription = if (item.isSelected) "Selected" else "Select ${item.displayName}",
                        tint = if (item.isSelected) ZestoryLeafGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(Modifier.width(6.dp))
                      Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (item.isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                      )
                    }
                  }
                }
              }
            }

            if (state.relatedIngredientSuggestions.isNotEmpty()) {
              HorizontalDivider()
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Related Foods to Add",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                  onClick = {
                    viewModel.dismissRelatedPopup()
                    showManualSheet = true
                  },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("scanner_related_search_more_button"),
                ) {
                  Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Search More")
                }
              }

              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                state.relatedIngredientSuggestions.forEach { entry ->
                  val isAdded = state.detectedIngredients.any {
                    it.normalizedKey == entry.normalizedKey && it.isSelected
                  }
                  Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isAdded) ZestoryForestGreen else ZestoryLeafGreenContainer,
                    border = BorderStroke(
                      width = 1.dp,
                      color = if (isAdded) ZestoryLeafGreen else ZestoryForestGreen.copy(alpha = 0.35f),
                    ),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clickable { viewModel.toggleRelatedSuggestion(entry) }
                      .testTag("scanner_related_item_${entry.normalizedKey}"),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                      Icon(
                        imageVector = if (isAdded) Icons.Filled.CheckCircle else Icons.Outlined.Add,
                        contentDescription = if (isAdded) "Added" else "Add ${entry.displayName}",
                        tint = if (isAdded) ZestoryLeafGreen else ZestoryForestGreen,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(Modifier.width(6.dp))
                      Text(
                        text = if (isAdded) "${entry.displayName} • Added" else entry.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isAdded) Color.White else ZestoryCharcoal,
                      )
                    }
                  }
                }
              }
            }
          }

          Spacer(Modifier.height(16.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { viewModel.dismissRelatedPopup() },
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("scanner_related_popup_keep_scanning_button"),
            ) {
              Text("Keep Scanning", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
              onClick = {
                viewModel.dismissRelatedPopup()
                if (state.selectedCount > 0) {
                  onContinueToReview()
                }
              },
              enabled = state.selectedCount > 0,
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("scanner_related_popup_done_button"),
            ) {
              Text("Continue (${state.selectedCount})", maxLines = 1)
            }
          }
        }
      }
    }
  }

  // Exit Confirmation Dialog: Keep Scanning / Exit Scanner
  if (showExitConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showExitConfirmDialog = false },
      title = { Text("Exit Scanner?") },
      text = {
        Text("You have ${state.selectedCount} selected ingredient(s). Keep scanning or exit scanner?")
      },
      confirmButton = {
        Button(
          onClick = { showExitConfirmDialog = false },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          modifier = Modifier.testTag("scanner_keep_scanning_button"),
        ) {
          Text("Keep Scanning")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showExitConfirmDialog = false
            onNavigateBack()
          },
          modifier = Modifier.testTag("scanner_exit_scanner_button"),
        ) {
          Text("Exit Scanner")
        }
      },
    )
  }
}

@Composable
private fun IngredientThumbnailBadge(
  item: DetectedIngredient,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .size(38.dp)
      .clip(CircleShape)
      .background(ZestoryForestGreenSoft)
      .border(1.5.dp, ZestoryForestGreen, CircleShape)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = item.displayName.take(2).uppercase(),
      style = MaterialTheme.typography.labelMedium,
      color = ZestoryForestGreen,
    )
  }
}

@Composable
private fun ScannerViewfinderBrackets(
  isActiveScanning: Boolean,
  modifier: Modifier = Modifier,
) {
  val motion = LocalZestoryMotionConfig.current
  val bracketAlpha = if (isActiveScanning && motion.allowShimmerSweep) {
    val inf = rememberInfiniteTransition(label = "scannerReticle")
    val a by inf.animateFloat(
      initialValue = 0.35f,
      targetValue = 0.72f,
      animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
      label = "scannerReticleAlpha",
    )
    a
  } else 0.42f

  Canvas(modifier = modifier) {
    val boxSize = size.minDimension * 0.62f
    val left = (size.width - boxSize) / 2f
    val top = (size.height - boxSize) * 0.42f
    val right = left + boxSize
    val bottom = top + boxSize
    val arm = boxSize * 0.14f
    val stroke = 2.5.dp.toPx()
    val color = ZestoryLeafGreen.copy(alpha = bracketAlpha)

    // Top-left
    drawLine(color, Offset(left, top), Offset(left + arm, top), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(left, top), Offset(left, top + arm), strokeWidth = stroke, cap = StrokeCap.Round)
    // Top-right
    drawLine(color, Offset(right - arm, top), Offset(right, top), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(right, top), Offset(right, top + arm), strokeWidth = stroke, cap = StrokeCap.Round)
    // Bottom-left
    drawLine(color, Offset(left, bottom - arm), Offset(left, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(left, bottom), Offset(left + arm, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
    // Bottom-right
    drawLine(color, Offset(right - arm, bottom), Offset(right, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(right, bottom - arm), Offset(right, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
  }
}

@Composable
private fun CameraFallbackNotice(
  title: String,
  description: String,
  primaryButtonLabel: String,
  onPrimaryClick: () -> Unit,
  showSettingsIcon: Boolean = false,
  secondaryButtonLabel: String? = null,
  onSecondaryClick: (() -> Unit)? = null,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(32.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = if (showSettingsIcon) Icons.Outlined.Settings else Icons.Outlined.VideocamOff,
        contentDescription = null,
        tint = ZestoryLeafGreen,
        modifier = Modifier.size(44.dp),
      )
      Spacer(Modifier.height(14.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = Color.White,
        modifier = Modifier.semantics { heading() },
      )
      Spacer(Modifier.height(8.dp))
      Text(
        text = description,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.8f),
      )
      Spacer(Modifier.height(20.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
          onClick = onPrimaryClick,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryLeafGreen, contentColor = ZestoryCharcoal),
          modifier = Modifier.testTag("scanner_permission_primary_button"),
        ) {
          Text(primaryButtonLabel)
        }
        if (secondaryButtonLabel != null && onSecondaryClick != null) {
          OutlinedButton(
            onClick = onSecondaryClick,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
          ) {
            Text(secondaryButtonLabel)
          }
        }
      }
    }
  }
}

@Composable
private fun CameraXPreviewSurface(
  useFrontCamera: Boolean,
  isFlashEnabled: Boolean,
  isPaused: Boolean,
  minSampleIntervalMs: Long,
  captureTrigger: Int,
  onCameraBound: (Boolean) -> Unit,
  onCameraError: (String) -> Unit,
  onLumaSampled: (Double, Int, Int, ByteArray, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val previewView = remember { PreviewView(context) }
  val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
  var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
  var isDisposed by remember { mutableStateOf(false) }
  val latestCaptureTrigger = remember { java.util.concurrent.atomic.AtomicInteger(captureTrigger) }
  LaunchedEffect(captureTrigger) {
    latestCaptureTrigger.set(captureTrigger)
  }

  DisposableEffect(lifecycleOwner) {
    isDisposed = false
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        runCatching { boundProvider?.unbindAll() }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      isDisposed = true
      lifecycleOwner.lifecycle.removeObserver(observer)
      runCatching { boundProvider?.unbindAll() }
      runCatching { analysisExecutor.shutdownNow() }
    }
  }

  LaunchedEffect(useFrontCamera, isFlashEnabled, isPaused, minSampleIntervalMs) {
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    cameraProviderFuture.addListener(
      {
        if (isDisposed || analysisExecutor.isShutdown) return@addListener
        val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrElse { err ->
          onCameraError("Camera initialization failed: ${err.localizedMessage ?: "unknown error"}")
          return@addListener
        }
        boundProvider = cameraProvider
        val selector = if (useFrontCamera) {
          CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
          CameraSelector.DEFAULT_BACK_CAMERA
        }
        val hasCamera = runCatching { cameraProvider.hasCamera(selector) }.getOrDefault(false)
        if (!hasCamera) {
          onCameraError("Requested camera lens is not available on this device.")
          return@addListener
        }

        val preview = Preview.Builder().build().also {
          it.surfaceProvider = previewView.surfaceProvider
        }
        val imageAnalysis = ImageAnalysis.Builder()
          .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
          .build()

        var lastSampleTimeMs = 0L
        var handledTrigger = latestCaptureTrigger.get()
        if (!analysisExecutor.isShutdown) {
          runCatching {
            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
              try {
                val requestedTrigger = latestCaptureTrigger.get()
                val manualRequested = requestedTrigger != handledTrigger
                val now = System.currentTimeMillis()
                val effectiveInterval = minOf(1_200L, minSampleIntervalMs)
                if (!manualRequested && (isPaused || now - lastSampleTimeMs < effectiveInterval)) {
                  return@setAnalyzer
                }
                val buffer = imageProxy.planes.firstOrNull()?.buffer
                var avgLuma = 110.0
                if (buffer != null) {
                  val dup = buffer.duplicate()
                  val sampleStep = 64
                  var sum = 0L
                  var count = 0
                  var i = 0
                  val limit = dup.remaining()
                  while (i < limit) {
                    sum += (dup.get(i).toInt() and 0xFF)
                    count++
                    i += sampleStep
                  }
                  if (count > 0) avgLuma = sum.toDouble() / count
                }
                val encoded = com.example.core.common.ImageCompressionHelper.compressImageProxyToJpeg(imageProxy)
                if (encoded != null) {
                  lastSampleTimeMs = now
                  handledTrigger = requestedTrigger
                  onLumaSampled(
                    avgLuma,
                    encoded.second,
                    encoded.third,
                    encoded.first,
                    manualRequested,
                  )
                }
              } finally {
                imageProxy.close()
              }
            }
          }
        }

        runCatching {
          cameraProvider.unbindAll()
          if (isDisposed) return@addListener
          val camera = cameraProvider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            imageAnalysis,
          )
          val hasFlash = camera.cameraInfo.hasFlashUnit()
          onCameraBound(hasFlash)
          if (hasFlash) {
            camera.cameraControl.enableTorch(isFlashEnabled)
          }
        }.onFailure { err ->
          onCameraError("Unable to start camera preview: ${err.localizedMessage ?: "error"}")
        }
      },
      ContextCompat.getMainExecutor(context),
    )
  }

  AndroidView(
    factory = { previewView },
    modifier = modifier,
  )
}
