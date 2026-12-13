package com.example.core.visualization

import com.example.core.model.AccessibilityPreferences
import com.example.core.model.Recipe
import java.io.File

interface VisualizationCapabilityDetector {
  fun detectCapability(
    visualizationPreferences: VisualizationPreferences,
    accessibilityPreferences: AccessibilityPreferences,
  ): EffectiveVisualizationCapability
}

interface VisualizationCacheManager {
  suspend fun getCachedGlbFileIfValid(
    assetId: String,
    expectedVersion: Int,
    expectedSha256: String = "",
    maxAllowedBytes: Long = Long.MAX_VALUE,
  ): File?

  suspend fun storeValidatedAssetBytes(
    assetId: String,
    version: Int,
    format: String,
    bytes: ByteArray,
    expectedSha256: String = "",
    maxAllowedBytes: Long = Long.MAX_VALUE,
  ): Result<File>

  suspend fun hasCachedAsset(assetId: String, version: Int): Boolean
  suspend fun invalidateStaleVersions(activeVersionsByAssetId: Map<String, Int>)
  suspend fun evictIfNeeded(maxBudgetBytes: Long)
  suspend fun clearCache()
  suspend fun getCacheStats(): VisualizationCacheStats
}

interface FoodAssetRepository {
  fun getAllCatalogEntries(): List<ThreeDFoodAssetMetadata>
  fun getCatalogVersion(): Int
  fun inferCategory(recipe: Recipe): FoodAssetCategory
  fun matchAssetForDish(recipe: Recipe): Pair<ThreeDFoodAssetMetadata?, Float>
  fun resolveImageMetadata(recipe: Recipe, matched3D: ThreeDFoodAssetMetadata?): FoodImageAssetMetadata
  fun resolveLayeredMetadata(recipe: Recipe, imageMeta: FoodImageAssetMetadata): LayeredVisualAsset?
  suspend fun syncRemoteCatalogIfAvailable(): Result<Int>
}

interface FoodImageProvider {
  suspend fun resolveFoodImage(
    recipe: Recipe,
    capability: EffectiveVisualizationCapability,
  ): FoodImageAssetMetadata
}

interface LayeredImageProvider {
  suspend fun resolveLayeredVisual(
    recipe: Recipe,
    imageAsset: FoodImageAssetMetadata,
    capability: EffectiveVisualizationCapability,
  ): LayeredVisualAsset?
}

interface ThreeDAssetProvider {
  suspend fun resolveValidatedThreeDAsset(
    recipe: Recipe,
    capability: EffectiveVisualizationCapability,
  ): Pair<ThreeDFoodAssetMetadata?, File?>
}

interface FoodVisualizationProvider {
  suspend fun resolveDishVisual(
    recipe: Recipe,
    visualizationPreferences: VisualizationPreferences = VisualizationPreferences(),
    accessibilityPreferences: AccessibilityPreferences = AccessibilityPreferences(),
  ): ResolvedDishVisual

  suspend fun prefetchVisualsForRecipes(
    recipes: List<Recipe>,
    visualizationPreferences: VisualizationPreferences = VisualizationPreferences(),
    accessibilityPreferences: AccessibilityPreferences = AccessibilityPreferences(),
  )

  fun assignVisualizationMetadataForAiRecipe(recipe: Recipe): Recipe
}
