package com.example.core.designsystem.components

import android.view.Choreographer
import android.view.MotionEvent
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.designsystem.motion.ZestoryShimmerBox
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.visualization.GlbAssetValidator
import com.example.core.visualization.ThreeDFoodAssetMetadata
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.utils.Manipulator
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Safely initializes Google Filament native libraries once on real Android hardware.
 * Returns false gracefully on headless JVM / Robolectric or devices missing native JNI support.
 */
object FilamentRuntimeSupport {
  @Volatile
  private var initialized = false
  @Volatile
  private var failed = false

  fun ensureInitialized(): Boolean {
    if (initialized) return true
    if (failed) return false
    return synchronized(this) {
      if (initialized) return@synchronized true
      if (failed) return@synchronized false
      val ok = runCatching {
        Utils.init()
        true
      }.getOrElse {
        failed = true
        false
      }
      if (ok) initialized = true
      ok
    }
  }
}

internal class FilamentViewerHolder(
  val textureView: TextureView,
  val modelViewer: ModelViewer,
  val keyLightEntity: Int,
) {
  fun resetCamera() {
    modelViewer.transformToUnitCube()
  }

  fun destroy() {
    runCatching { modelViewer.destroyModel() }
    runCatching {
      modelViewer.scene.removeEntity(keyLightEntity)
      modelViewer.engine.destroyEntity(keyLightEntity)
      EntityManager.get().destroy(keyLightEntity)
    }
  }
}

/**
 * Interactive Filament 3D GLB/glTF dish viewer with orbit touch rotation, zoom bounds,
 * camera reset button, lifecycle-aware rendering, explicit GPU cleanup, and automatic
 * fallback to crisp 2D/2.5D photography when asset validation or GL initialization fails.
 */
@Composable
fun ZestoryInteractive3DModelViewer(
  dishTitle: String,
  glbFile: File?,
  assetMetadata: ThreeDFoodAssetMetadata?,
  @DrawableRes fallbackDrawableRes: Int,
  fallbackImageUrl: String? = null,
  reducedMotion: Boolean = false,
  onFallbackTriggered: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var isLoading by remember(glbFile?.absolutePath) { mutableStateOf(true) }
  var loadError by remember(glbFile?.absolutePath) { mutableStateOf<String?>(null) }
  var validatedBytes by remember(glbFile?.absolutePath) { mutableStateOf<ByteArray?>(null) }
  var resetTrigger by remember { mutableIntStateOf(0) }

  // Validate GLB bytes off the main thread before initializing GPU scene
  LaunchedEffect(glbFile?.absolutePath, assetMetadata?.sha256) {
    isLoading = true
    loadError = null
    validatedBytes = null

    if (glbFile == null || !glbFile.exists()) {
      isLoading = false
      loadError = "No local 3D model binary cached for this dish."
      onFallbackTriggered(loadError ?: "Missing GLB")
      return@LaunchedEffect
    }

    val (bytes, validation) = withContext(Dispatchers.IO) {
      val report = GlbAssetValidator.validateGlbFile(
        file = glbFile,
        expectedSha256 = assetMetadata?.sha256.orEmpty(),
      )
      val payload = if (report.isValid) runCatching { glbFile.readBytes() }.getOrNull() else null
      payload to report
    }

    if (!validation.isValid || bytes == null) {
      isLoading = false
      val errMsg = validation.issues.firstOrNull() ?: "GLB validation failed."
      loadError = errMsg
      onFallbackTriggered(errMsg)
      return@LaunchedEffect
    }

    if (!FilamentRuntimeSupport.ensureInitialized()) {
      isLoading = false
      val errMsg = "Hardware 3D renderer unavailable in current environment."
      loadError = errMsg
      onFallbackTriggered(errMsg)
      return@LaunchedEffect
    }

    validatedBytes = bytes
    isLoading = false
  }

  if (loadError != null || (validatedBytes == null && !isLoading)) {
    ZestoryFoodImage(
      title = dishTitle,
      imageRes = fallbackDrawableRes,
      remoteImageUrl = fallbackImageUrl,
      reducedMotion = reducedMotion,
      modifier = modifier.testTag("dish_3d_fallback_image"),
    )
    return
  }

  var viewerHolder by remember { mutableStateOf<FilamentViewerHolder?>(null) }

  LaunchedEffect(resetTrigger, viewerHolder) {
    if (resetTrigger > 0) {
      viewerHolder?.resetCamera()
    }
  }

  DisposableEffect(lifecycleOwner, viewerHolder) {
    val holder = viewerHolder
    val choreographer = Choreographer.getInstance()
    var isRunning = false

    val frameCallback = object : Choreographer.FrameCallback {
      override fun doFrame(frameTimeNanos: Long) {
        if (isRunning && holder != null) {
          runCatching { holder.modelViewer.render(frameTimeNanos) }
          choreographer.postFrameCallback(this)
        }
      }
    }

    fun startLoop() {
      if (!isRunning && holder != null) {
        isRunning = true
        choreographer.postFrameCallback(frameCallback)
      }
    }

    fun stopLoop() {
      if (isRunning) {
        isRunning = false
        choreographer.removeFrameCallback(frameCallback)
      }
    }

    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> startLoop()
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stopLoop()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
      startLoop()
    }

    onDispose {
      stopLoop()
      lifecycleOwner.lifecycle.removeObserver(observer)
      holder?.destroy()
      if (viewerHolder === holder) viewerHolder = null
    }
  }

  Box(
    modifier = modifier
      .semantics { contentDescription = "$dishTitle interactive 3D food view" }
      .testTag("dish_3d_model_viewer"),
  ) {
    val payload = validatedBytes
    if (payload != null) {
      AndroidView(
        factory = { ctx ->
          val textureView = TextureView(ctx).apply { isOpaque = false }
          val manipulator = Manipulator.Builder()
            .targetPosition(0f, 0f, 0f)
            .orbitHomePosition(0f, 0.8f, 2.2f)
            .zoomSpeed(0.05f)
            .build(Manipulator.Mode.ORBIT)

          val mv = ModelViewer(textureView, manipulator = manipulator).apply {
            view.blendMode = com.google.android.filament.View.BlendMode.TRANSLUCENT
            renderer.clearOptions = renderer.clearOptions.apply {
              clear = true
            }
          }

          val lightEntity = EntityManager.get().create()
          LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.97f, 0.92f)
            .intensity(95_000f)
            .direction(-0.4f, -1.0f, -0.5f)
            .castShadows(false)
            .build(mv.engine, lightEntity)
          mv.scene.addEntity(lightEntity)

          runCatching {
            mv.loadModelGlb(ByteBuffer.wrap(payload))
            mv.transformToUnitCube()
          }.onFailure { err ->
            loadError = err.message ?: "Failed to decode GLB geometry."
            onFallbackTriggered(loadError!!)
          }

          textureView.setOnTouchListener { v, event ->
            mv.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_DOWN) {
              v.parent?.requestDisallowInterceptTouchEvent(true)
            } else if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
              v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            true
          }

          viewerHolder = FilamentViewerHolder(textureView, mv, lightEntity)
          textureView
        },
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      ZestoryFoodImage(
        title = dishTitle,
        imageRes = fallbackDrawableRes,
        remoteImageUrl = fallbackImageUrl,
        reducedMotion = true,
        modifier = Modifier.fillMaxSize(),
      )
    }

    if (isLoading) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.24f)),
        contentAlignment = Alignment.Center,
      ) {
        ZestoryShimmerBox(
          shape = RoundedCornerShape(0.dp),
          baseColor = Color.White.copy(alpha = 0.08f),
          highlightColor = Color.White.copy(alpha = 0.18f),
          modifier = Modifier.fillMaxSize(),
        )
        Surface(
          shape = RoundedCornerShape(50),
          color = Color.Black.copy(alpha = 0.65f),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Text("Preparing 3D dish...", style = MaterialTheme.typography.labelMedium, color = Color.White)
          }
        }
      }
    }

    Row(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.ViewInAr,
            contentDescription = null,
            tint = ZestoryForestGreen,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "3D GLB",
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryForestGreenDeep,
          )
        }
      }
    }

    FilledTonalButton(
      onClick = { resetTrigger += 1 },
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(10.dp)
        .minimumInteractiveComponentSize()
        .testTag("dish_3d_reset_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.CenterFocusStrong,
        contentDescription = "Reset 3D camera view",
        modifier = Modifier.size(16.dp),
      )
      Spacer(Modifier.width(4.dp))
      Text("Reset View", style = MaterialTheme.typography.labelMedium)
    }
  }
}
