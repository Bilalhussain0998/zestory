package com.example.core.visualization

import android.content.Context
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.Recipe
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Centralized Food Visualization Engine orchestrating:
 * 1) High-resolution 2D food photography
 * 2) Layered 2.5D depth presentation where validated layers exist
 * 3) Interactive 3D GLB/glTF dish assets rendered via Filament when validated & device-supported
 *
 * Thread-safe, offline-first, and deduplicates concurrent resolution requests per recipe + preference key.
 */
class FoodVisualizationEngine(
  private val context: Context?,
  private val capabilityDetector: VisualizationCapabilityDetector,
  private val assetRepository: FoodAssetRepository,
  private val cacheManager: VisualizationCacheManager?,
  private val deviceCapabilityMonitor: DeviceCapabilityMonitor,
  private val glbDownloader: (suspend (ThreeDFoodAssetMetadata) -> ByteArray?)? = null,
) : FoodVisualizationProvider, FoodImageProvider, LayeredImageProvider, ThreeDAssetProvider {

  private val inFlightResolutions = ConcurrentHashMap<String, CompletableDeferred<ResolvedDishVisual>>()

  override suspend fun resolveFoodImage(
    recipe: Recipe,
    capability: EffectiveVisualizationCapability,
  ): FoodImageAssetMetadata = withContext(Dispatchers.Default) {
    val (matched3D, _) = assetRepository.matchAssetForDish(recipe)
    assetRepository.resolveImageMetadata(recipe, matched3D)
  }

  override suspend fun resolveLayeredVisual(
    recipe: Recipe,
    imageAsset: FoodImageAssetMetadata,
    capability: EffectiveVisualizationCapability,
  ): LayeredVisualAsset? = withContext(Dispatchers.Default) {
    if (!capability.supports25DDepth) return@withContext null
    assetRepository.resolveLayeredMetadata(recipe, imageAsset)?.takeIf { it.hasValidatedSegmentation }
  }

  override suspend fun resolveValidatedThreeDAsset(
    recipe: Recipe,
    capability: EffectiveVisualizationCapability,
  ): Pair<ThreeDFoodAssetMetadata?, File?> = withContext(Dispatchers.IO) {
    if (capability.maxAllowedTier != VisualizationTier.INTERACTIVE_3D) {
      return@withContext null to null
    }
    val (matched, confidence) = assetRepository.matchAssetForDish(recipe)
    if (matched == null || confidence < 0.65f) {
      return@withContext null to null
    }
    val perf = deviceCapabilityMonitor.refreshProfile()
    val metaIssues = GlbAssetValidator.validateMetadataForDevice(matched, perf, capability)
    if (metaIssues.isNotEmpty()) {
      return@withContext matched.copy(validationStatus = ThreeDAssetValidationStatus.OVERSIZED_FOR_DEVICE) to null
    }

    // 1. Check disk cache first (offline-ready)
    val cachedFile = cacheManager?.getCachedGlbFileIfValid(
      assetId = matched.assetId,
      expectedVersion = matched.version,
      expectedSha256 = matched.sha256,
      maxAllowedBytes = capability.maxGlbBytesForDevice,
    )
    if (cachedFile != null) {
      return@withContext matched.copy(validationStatus = ThreeDAssetValidationStatus.READY) to cachedFile
    }

    // 2. Check optional APK assets/models/ path if shipped in future build
    val bundledPath = resolveBundledGlbAssetBytes(matched.assetUri)
    if (bundledPath != null && cacheManager != null) {
      val stored = cacheManager.storeValidatedAssetBytes(
        assetId = matched.assetId,
        version = matched.version,
        format = matched.format,
        bytes = bundledPath,
        expectedSha256 = matched.sha256,
        maxAllowedBytes = capability.maxGlbBytesForDevice,
      ).getOrNull()
      if (stored != null) {
        return@withContext matched.copy(validationStatus = ThreeDAssetValidationStatus.READY) to stored
      }
    }

    // 3. Optional remote fetch when network & policy permit (no metered/low-storage bloat)
    if (capability.supportsBackgroundPrefetch && glbDownloader != null) {
      val downloaded = runCatching { glbDownloader.invoke(matched) }.getOrNull()
      if (downloaded != null && cacheManager != null) {
        val stored = cacheManager.storeValidatedAssetBytes(
          assetId = matched.assetId,
          version = matched.version,
          format = matched.format,
          bytes = downloaded,
          expectedSha256 = matched.sha256,
          maxAllowedBytes = capability.maxGlbBytesForDevice,
        ).getOrNull()
        if (stored != null) {
          return@withContext matched.copy(validationStatus = ThreeDAssetValidationStatus.READY) to stored
        }
      }
    }

    // Honest status when metadata slot exists without a local validated .glb binary
    matched.copy(validationStatus = ThreeDAssetValidationStatus.UNBUNDLED_METADATA_ONLY) to null
  }

  override suspend fun resolveDishVisual(
    recipe: Recipe,
    visualizationPreferences: VisualizationPreferences,
    accessibilityPreferences: AccessibilityPreferences,
  ): ResolvedDishVisual {
    val dedupKey = "${recipe.id}:${recipe.lastModifiedAtMillis}:${visualizationPreferences.modePreference}:${visualizationPreferences.qualityTier}:${accessibilityPreferences.reducedMotionEnabled}"
    inFlightResolutions[dedupKey]?.let { existing ->
      return existing.await()
    }
    val deferred = CompletableDeferred<ResolvedDishVisual>()
    val prior = inFlightResolutions.putIfAbsent(dedupKey, deferred)
    if (prior != null) {
      return prior.await()
    }

    return try {
      val capability = capabilityDetector.detectCapability(visualizationPreferences, accessibilityPreferences)
      val (matched3D, matchConfidence) = assetRepository.matchAssetForDish(recipe)
      val imageAsset = assetRepository.resolveImageMetadata(recipe, matched3D)
      val layeredAsset = resolveLayeredVisual(recipe, imageAsset, capability)
      val (validated3D, cachedGlbFile) = resolveValidatedThreeDAsset(recipe, capability)

      val selectedTier = when {
        cachedGlbFile != null &&
          validated3D?.validationStatus == ThreeDAssetValidationStatus.READY &&
          capability.maxAllowedTier == VisualizationTier.INTERACTIVE_3D ->
          VisualizationTier.INTERACTIVE_3D

        layeredAsset != null &&
          capability.maxAllowedTier != VisualizationTier.PHOTOGRAPHY_2D ->
          VisualizationTier.LAYERED_2_5D

        else -> VisualizationTier.PHOTOGRAPHY_2D
      }

      val isFallback = selectedTier == VisualizationTier.PHOTOGRAPHY_2D &&
        (visualizationPreferences.modePreference == VisualizationModePreference.ALLOW_3D || matched3D != null)

      val fallbackReason = when {
        selectedTier == VisualizationTier.INTERACTIVE_3D -> null
        selectedTier == VisualizationTier.LAYERED_2_5D && validated3D?.validationStatus == ThreeDAssetValidationStatus.UNBUNDLED_METADATA_ONLY ->
          "Presenting 2.5D layered depth showcase; no GLB model binary cached offline for this dish."
        selectedTier == VisualizationTier.LAYERED_2_5D && capability.maxAllowedTier == VisualizationTier.LAYERED_2_5D ->
          capability.statusReason
        selectedTier == VisualizationTier.PHOTOGRAPHY_2D && capability.reducedMotionActive ->
          "Reduced motion active — showing clean static dish photography."
        selectedTier == VisualizationTier.PHOTOGRAPHY_2D && visualizationPreferences.modePreference == VisualizationModePreference.PREFER_2D ->
          "2D Photography mode selected."
        else -> null
      }

      val resolved = ResolvedDishVisual(
        recipeId = recipe.id,
        recipeTitle = recipe.title,
        category = imageAsset.category,
        selectedTier = selectedTier,
        imageAsset = imageAsset,
        layeredAsset = layeredAsset,
        threeDAsset = validated3D ?: matched3D,
        cachedLocalGlbPath = cachedGlbFile?.absolutePath,
        isOfflineReady = true,
        provenance = AssetProvenanceInfo(
          assetId = when (selectedTier) {
            VisualizationTier.INTERACTIVE_3D -> (validated3D ?: matched3D)?.assetId ?: imageAsset.assetId
            VisualizationTier.LAYERED_2_5D -> layeredAsset?.assetId ?: imageAsset.assetId
            VisualizationTier.PHOTOGRAPHY_2D -> imageAsset.assetId
          },
          tier = selectedTier,
          version = validated3D?.version ?: imageAsset.version,
          provenanceLabel = when (selectedTier) {
            VisualizationTier.INTERACTIVE_3D -> validated3D?.provenance ?: "Validated 3D Dish Asset"
            VisualizationTier.LAYERED_2_5D -> layeredAsset?.provenance ?: imageAsset.provenance
            VisualizationTier.PHOTOGRAPHY_2D -> imageAsset.provenance
          },
          licenseLabel = validated3D?.attributionLicense ?: imageAsset.attributionLicense,
          matchConfidence = matchConfidence,
          isFallbackPresentation = isFallback,
          fallbackReason = fallbackReason,
        ),
        capabilitySummary = capability,
      )
      deferred.complete(resolved)
      resolved
    } catch (t: Throwable) {
      deferred.completeExceptionally(t)
      throw t
    } finally {
      inFlightResolutions.remove(dedupKey, deferred)
    }
  }

  override suspend fun prefetchVisualsForRecipes(
    recipes: List<Recipe>,
    visualizationPreferences: VisualizationPreferences,
    accessibilityPreferences: AccessibilityPreferences,
  ) {
    val capability = capabilityDetector.detectCapability(visualizationPreferences, accessibilityPreferences)
    if (!capability.supportsBackgroundPrefetch) return
    val limit = when (capability.resolvedQualityTier) {
      VisualizationQualityTier.LOW -> 2
      VisualizationQualityTier.STANDARD -> 4
      VisualizationQualityTier.HIGH, VisualizationQualityTier.AUTO -> 6
    }
    recipes.take(limit).forEach { recipe ->
      runCatching {
        resolveDishVisual(recipe, visualizationPreferences, accessibilityPreferences)
      }
    }
  }

  override fun assignVisualizationMetadataForAiRecipe(recipe: Recipe): Recipe {
    val (matched, confidence) = assetRepository.matchAssetForDish(recipe)
    val imageMeta = assetRepository.resolveImageMetadata(recipe, matched)
    // Assign 3D asset ref ONLY when dish strictly matches a curated slot; never force wrong model
    val strictModelRef = if (matched != null && confidence >= 0.72f) matched.assetId else null
    return recipe.copy(
      imageRes = imageMeta.fallbackDrawableRes,
      threeDModelAssetRef = recipe.threeDModelAssetRef ?: strictModelRef,
    )
  }

  private fun resolveBundledGlbAssetBytes(assetUri: String): ByteArray? {
    val ctx = context ?: return null
    if (!assetUri.startsWith("asset://")) return null
    val relativePath = assetUri.removePrefix("asset://").trimStart('/')
    return runCatching {
      ctx.assets.open(relativePath).use { it.readBytes() }
    }.getOrNull()
  }
}
