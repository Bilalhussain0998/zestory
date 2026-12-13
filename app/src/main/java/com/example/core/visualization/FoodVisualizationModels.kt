package com.example.core.visualization

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.example.core.common.PerformanceTier
import com.squareup.moshi.JsonClass

enum class VisualizationTier(val label: String) {
  PHOTOGRAPHY_2D("2D Photography"),
  LAYERED_2_5D("2.5D Depth"),
  INTERACTIVE_3D("Interactive 3D"),
}

enum class VisualizationModePreference(val label: String, val description: String) {
  AUTO("Auto (Recommended)", "Selects 3D, 2.5D depth, or crisp 2D based on device, network, and asset availability."),
  PREFER_2D("2D Photography Only", "Clean, fast-loading food photography without parallax or 3D."),
  PREFER_2_5D("Balanced (2D & 2.5D)", "Subtle depth and interactive turntable where layered assets exist; skips 3D models."),
  ALLOW_3D("Interactive 3D When Available", "Prefers validated 3D dish models when hardware and network conditions permit."),
}

enum class VisualizationQualityTier(val label: String, val maxImageWidthPx: Int, val maxGlbBytes: Long) {
  AUTO("Auto", 1200, 12L * 1024L * 1024L),
  LOW("Data-Light", 640, 2L * 1024L * 1024L),
  STANDARD("Balanced", 1024, 6L * 1024L * 1024L),
  HIGH("High Detail", 1600, 14L * 1024L * 1024L),
}

@Immutable
data class VisualizationPreferences(
  val modePreference: VisualizationModePreference = VisualizationModePreference.AUTO,
  val qualityTier: VisualizationQualityTier = VisualizationQualityTier.AUTO,
  val dataConsciousMediaLoading: Boolean = false,
  val deviceMotionParallaxEnabled: Boolean = true,
  val maxCacheSizeMb: Int = 64,
)

enum class FoodAssetCategory(val label: String) {
  PASTA("Pasta"),
  PIZZA("Pizza"),
  BURGERS("Burgers"),
  SALADS("Salads"),
  SOUPS("Soups"),
  RICE_DISHES("Rice Dishes"),
  BREAKFAST("Breakfast"),
  DESSERTS("Desserts"),
  BAKED_GOODS("Baked Goods"),
  MEAT_DISHES("Meat Dishes"),
  VEGETARIAN_MEALS("Vegetarian Meals"),
  SEAFOOD("Seafood"),
  GENERIC("Culinary"),
}

enum class ThreeDAssetValidationStatus(val label: String) {
  READY("Validated 3D Asset"),
  UNBUNDLED_METADATA_ONLY("Metadata Catalog Only (No Local GLB Binary)"),
  INVALID_FORMAT("Invalid Format"),
  CORRUPT_HEADER("Corrupt GLB/glTF Header"),
  OVERSIZED_FOR_DEVICE("Exceeds Device Memory/Storage Budget"),
}

@Immutable
data class FoodImageAssetMetadata(
  val assetId: String,
  val category: FoodAssetCategory,
  @DrawableRes val fallbackDrawableRes: Int,
  val remoteImageUrl: String? = null,
  val aspectRatio: Float = 1.45f,
  val version: Int = 1,
  val provenance: String = "Zestory Curated Food Photography",
  val attributionLicense: String = "Zestory Bundled Editorial License",
  val isVerifiedRealPhoto: Boolean = true,
)

@Immutable
data class LayeredVisualAsset(
  val assetId: String,
  val version: Int = 1,
  @DrawableRes val backgroundLayerRes: Int,
  @DrawableRes val dishSubjectLayerRes: Int,
  val remoteSubjectUrl: String? = null,
  val backgroundParallaxFactor: Float = 0.25f,
  val subjectParallaxFactor: Float = 0.65f,
  val garnishParallaxFactor: Float = 1.0f,
  val aspectRatio: Float = 1.5f,
  val hasValidatedSegmentation: Boolean = false,
  val garnishTag: String? = null,
  val provenance: String = "Zestory Layered Composition",
)

@Immutable
data class ThreeDFoodAssetMetadata(
  val assetId: String,
  val displayName: String,
  val category: FoodAssetCategory,
  val format: String = "GLB",
  val version: Int = 1,
  val assetUri: String,
  val isAssetBinaryBundled: Boolean = false,
  @DrawableRes val previewImageRes: Int,
  val previewImageUrl: String? = null,
  @DrawableRes val fallbackImageRes: Int,
  val supportedKeywords: List<String> = emptyList(),
  val excludedKeywords: List<String> = emptyList(),
  val associatedRecipeIds: List<String> = emptyList(),
  val fileSizeBytes: Long = 0L,
  val sha256: String = "",
  val vertexCount: Int = 0,
  val textureResolutionPx: Int = 0,
  val hasValidUvAndScaleMetadata: Boolean = false,
  val attributionLicense: String = "Zestory Asset Catalog",
  val provenance: String = "Curated Dish Catalog",
  val validationStatus: ThreeDAssetValidationStatus = ThreeDAssetValidationStatus.UNBUNDLED_METADATA_ONLY,
  val minCapabilityTier: PerformanceTier = PerformanceTier.BALANCED,
)

@Immutable
data class GlbValidationResult(
  val isValid: Boolean,
  val status: ThreeDAssetValidationStatus,
  val detectedFormat: String = "UNKNOWN",
  val gltfVersion: Int = 0,
  val declaredByteLength: Long = 0L,
  val issues: List<String> = emptyList(),
  val jsonChunkSummary: String? = null,
)

@Immutable
data class EffectiveVisualizationCapability(
  val maxAllowedTier: VisualizationTier,
  val supportsOpenGlEs3: Boolean,
  val supportsOpenGlEs2: Boolean,
  val supports25DDepth: Boolean,
  val supportsMotionParallax: Boolean,
  val supportsBackgroundPrefetch: Boolean,
  val resolvedQualityTier: VisualizationQualityTier,
  val maxGlbBytesForDevice: Long,
  val isNetworkMetered: Boolean,
  val isNetworkAvailable: Boolean,
  val reducedMotionActive: Boolean,
  val statusReason: String,
)

@Immutable
data class AssetProvenanceInfo(
  val assetId: String,
  val tier: VisualizationTier,
  val version: Int,
  val provenanceLabel: String,
  val licenseLabel: String,
  val matchConfidence: Float,
  val isFallbackPresentation: Boolean,
  val fallbackReason: String? = null,
)

@Immutable
data class ResolvedDishVisual(
  val recipeId: String,
  val recipeTitle: String,
  val category: FoodAssetCategory,
  val selectedTier: VisualizationTier,
  val imageAsset: FoodImageAssetMetadata,
  val layeredAsset: LayeredVisualAsset?,
  val threeDAsset: ThreeDFoodAssetMetadata?,
  val cachedLocalGlbPath: String? = null,
  val isOfflineReady: Boolean = true,
  val provenance: AssetProvenanceInfo,
  val capabilitySummary: EffectiveVisualizationCapability,
)

@Immutable
data class VisualizationCacheStats(
  val entryCount: Int = 0,
  val totalSizeBytes: Long = 0L,
  val maxBudgetBytes: Long = 32L * 1024L * 1024L,
  val cacheDirectoryPath: String = "",
)

@JsonClass(generateAdapter = true)
data class VisualCatalogEntryWireDto(
  val assetId: String,
  val displayName: String,
  val category: String,
  val format: String,
  val version: Int,
  val assetUri: String,
  val previewImageUrl: String? = null,
  val supportedKeywords: List<String> = emptyList(),
  val excludedKeywords: List<String> = emptyList(),
  val associatedRecipeIds: List<String> = emptyList(),
  val fileSizeBytes: Long = 0L,
  val sha256: String = "",
  val vertexCount: Int = 0,
  val textureResolutionPx: Int = 0,
  val hasValidUvAndScaleMetadata: Boolean = false,
  val attributionLicense: String = "",
  val provenance: String = "",
)

@JsonClass(generateAdapter = true)
data class VisualCatalogResponseWireDto(
  val catalogVersion: Int = 1,
  val updatedAtMillis: Long = 0L,
  val cdnBaseUrl: String? = null,
  val entries: List<VisualCatalogEntryWireDto> = emptyList(),
)
