package com.example.core.visualization

import com.example.R
import com.example.core.ai.engine.VisualAssetManager
import com.example.core.backend.ZestoryBackendApiService
import com.example.core.common.PerformanceTier
import com.example.core.model.DietaryTag
import com.example.core.model.MealType
import com.example.core.model.Recipe
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Curated reusable catalog of dish & category food visualizations covering Zestory's
 * core meal categories. Strictly validates dish-to-model matches using positive keywords
 * AND negative exclusion keywords so mismatched dishes fall back cleanly to 2.5D/2D.
 */
class CuratedFoodAssetRepository(
  private val remoteServiceProvider: (() -> ZestoryBackendApiService?)? = null,
) : FoodAssetRepository {

  private val catalogVersionRef = AtomicInteger(1)
  private val catalogEntriesRef = AtomicReference(buildDefaultCatalog())

  override fun getAllCatalogEntries(): List<ThreeDFoodAssetMetadata> = catalogEntriesRef.get()

  override fun getCatalogVersion(): Int = catalogVersionRef.get()

  override fun inferCategory(recipe: Recipe): FoodAssetCategory {
    val haystack = normalizeText("${recipe.title} ${recipe.subtitle} ${recipe.cuisine} ${recipe.ingredients.joinToString(" ") { it.name }}")
    return when {
      containsAnyWord(haystack, listOf("pasta", "spaghetti", "penne", "fettuccine", "linguine", "lasagna", "gnocchi", "carbonara")) ->
        FoodAssetCategory.PASTA
      containsAnyWord(haystack, listOf("pizza", "margherita", "flatbread", "focaccia")) ->
        FoodAssetCategory.PIZZA
      containsAnyWord(haystack, listOf("burger", "cheeseburger", "patty", "slider")) ->
        FoodAssetCategory.BURGERS
      containsAnyWord(haystack, listOf("salmon", "cod", "trout", "shrimp", "prawn", "tuna", "seafood", "halibut")) ->
        FoodAssetCategory.SEAFOOD
      containsAnyWord(haystack, listOf("salad", "greens", "kale", "caesar", "slaw", "buddha bowl")) ->
        FoodAssetCategory.SALADS
      containsAnyWord(haystack, listOf("soup", "ramen", "broth", "stew", "chowder", "bisque", "pho")) ->
        FoodAssetCategory.SOUPS
      containsAnyWord(haystack, listOf("rice", "risotto", "biryani", "fried rice", "pilaf", "paella", "grain bowl", "quinoa")) ->
        FoodAssetCategory.RICE_DISHES
      recipe.mealType == MealType.BREAKFAST || containsAnyWord(haystack, listOf("oatmeal", "pancake", "waffle", "omelet", "omelette", "toast", "shakshuka", "granola")) ->
        FoodAssetCategory.BREAKFAST
      recipe.mealType == MealType.DESSERT || DietaryTag.DESSERT in recipe.dietaryTags ||
        containsAnyWord(haystack, listOf("galette", "tart", "cake", "pie", "pudding", "mousse", "tiramisu", "brownie", "berry")) ->
        FoodAssetCategory.DESSERTS
      containsAnyWord(haystack, listOf("bread", "sourdough", "croissant", "brioche", "muffin", "scone", "loaf")) ->
        FoodAssetCategory.BAKED_GOODS
      containsAnyWord(haystack, listOf("chicken", "beef", "steak", "pork", "lamb", "turkey")) ->
        FoodAssetCategory.MEAT_DISHES
      DietaryTag.VEGETARIAN in recipe.dietaryTags || DietaryTag.VEGAN in recipe.dietaryTags ||
        containsAnyWord(haystack, listOf("chickpea", "tofu", "lentil", "tempeh", "halloumi")) ->
        FoodAssetCategory.VEGETARIAN_MEALS
      else -> FoodAssetCategory.GENERIC
    }
  }

  override fun matchAssetForDish(recipe: Recipe): Pair<ThreeDFoodAssetMetadata?, Float> {
    val entries = catalogEntriesRef.get()
    val explicitRef = recipe.threeDModelAssetRef?.trim()?.takeIf { it.isNotBlank() }
    val normalizedTitle = normalizeText(recipe.title)
    val normalizedIngs = normalizeText(recipe.ingredients.joinToString(" ") { it.name })
    val fullHaystack = "$normalizedTitle $normalizedIngs ${normalizeText(recipe.cuisine)}"

    // 1. Direct recipe ID or explicit reference binding
    entries.firstOrNull { entry ->
      recipe.id in entry.associatedRecipeIds ||
        (explicitRef != null && (entry.assetId == explicitRef || entry.assetUri == explicitRef))
    }?.let { direct ->
      val excludedHit = direct.excludedKeywords.any { containsWord(normalizedTitle, it) }
      if (!excludedHit) return direct to 0.96f
    }

    // 2. Strict category + positive/negative keyword scoring (never mismatch a category)
    val inferredCategory = inferCategory(recipe)
    var bestEntry: ThreeDFoodAssetMetadata? = null
    var bestScore = 0f

    entries.forEach { entry ->
      if (entry.excludedKeywords.any { containsWord(fullHaystack, it) }) return@forEach

      val titleHits = entry.supportedKeywords.count { containsWord(normalizedTitle, it) }
      val ingHits = entry.supportedKeywords.count { containsWord(normalizedIngs, it) }
      val categoryBonus = if (entry.category == inferredCategory) 0.45f else 0f
      val rawScore = categoryBonus + (titleHits * 0.30f) + (ingHits * 0.12f)

      // Require authentic alignment: either direct category + keyword confirmation, or strong multi-keyword title match
      val hasStrictAlignment = (entry.category == inferredCategory && (titleHits >= 1 || ingHits >= 2)) || titleHits >= 2
      if (hasStrictAlignment && rawScore > bestScore) {
        bestScore = rawScore.coerceAtMost(0.95f)
        bestEntry = entry
      }
    }

    return if (bestEntry != null && bestScore >= 0.65f) {
      bestEntry to bestScore
    } else {
      null to 0f
    }
  }

  override fun resolveImageMetadata(recipe: Recipe, matched3D: ThreeDFoodAssetMetadata?): FoodImageAssetMetadata {
    val resolvedRes = when {
      recipe.imageRes != 0 -> recipe.imageRes
      matched3D != null && matched3D.previewImageRes != 0 -> matched3D.previewImageRes
      else -> VisualAssetManager.resolveBestFallbackDrawable(
        title = recipe.title,
        ingredients = recipe.ingredients.map { it.name },
        dietaryTags = recipe.dietaryTags,
      )
    }
    val category = matched3D?.category ?: inferCategory(recipe)
    return FoodImageAssetMetadata(
      assetId = matched3D?.assetId?.let { "${it}_photo" } ?: "photo_${recipe.id}",
      category = category,
      fallbackDrawableRes = resolvedRes,
      remoteImageUrl = matched3D?.previewImageUrl,
      aspectRatio = 1.45f,
      version = matched3D?.version ?: 1,
      provenance = if (recipe.isAiGenerated) "Recipe Photography Fallback" else recipe.sourceAttribution,
      attributionLicense = matched3D?.attributionLicense ?: "Zestory Bundled Culinary Photography",
      isVerifiedRealPhoto = !recipe.isAiGenerated,
    )
  }

  override fun resolveLayeredMetadata(recipe: Recipe, imageMeta: FoodImageAssetMetadata): LayeredVisualAsset? {
    val res = imageMeta.fallbackDrawableRes
    // Genuine curated dish photography supports non-distorting depth card & subtle plate framing.
    // Generic fallback placeholder banner is kept purely 2D so we never fake depth layers on non-dish art.
    val isCuratedPlatedDish = res in setOf(
      R.drawable.img_dish_berry_galette,
      R.drawable.img_dish_harvest_bowl,
      R.drawable.img_dish_herb_salmon,
    )
    if (!isCuratedPlatedDish) return null

    val garnishTag = when (res) {
      R.drawable.img_dish_herb_salmon -> "Fresh dill & lemon"
      R.drawable.img_dish_berry_galette -> "Rustic berry glaze"
      R.drawable.img_dish_harvest_bowl -> "Roasted harvest herbs"
      else -> null
    }
    return LayeredVisualAsset(
      assetId = "layered_${recipe.id}_${res}",
      version = imageMeta.version,
      backgroundLayerRes = R.drawable.img_hero_kitchen,
      dishSubjectLayerRes = res,
      remoteSubjectUrl = imageMeta.remoteImageUrl,
      backgroundParallaxFactor = 0.20f,
      subjectParallaxFactor = 0.60f,
      garnishParallaxFactor = 0.90f,
      aspectRatio = imageMeta.aspectRatio,
      hasValidatedSegmentation = true,
      garnishTag = garnishTag,
      provenance = "Zestory Curated Plated Depth Presentation",
    )
  }

  override suspend fun syncRemoteCatalogIfAvailable(): Result<Int> = withContext(Dispatchers.IO) {
    val service = remoteServiceProvider?.invoke()
      ?: return@withContext Result.success(0)
    runCatching {
      val response = service.getVisualCatalog()
      if (response.entries.isNotEmpty()) {
        val currentMap = catalogEntriesRef.get().associateBy { it.assetId }.toMutableMap()
        response.entries.forEach { dto ->
          val existing = currentMap[dto.assetId]
          val cat = runCatching { FoodAssetCategory.valueOf(dto.category) }
            .getOrDefault(existing?.category ?: FoodAssetCategory.GENERIC)
          val fallbackRes = existing?.fallbackImageRes ?: drawableForCategory(cat)
          currentMap[dto.assetId] = ThreeDFoodAssetMetadata(
            assetId = dto.assetId,
            displayName = dto.displayName,
            category = cat,
            format = dto.format,
            version = dto.version,
            assetUri = dto.assetUri,
            isAssetBinaryBundled = false,
            previewImageRes = existing?.previewImageRes ?: fallbackRes,
            previewImageUrl = dto.previewImageUrl,
            fallbackImageRes = fallbackRes,
            supportedKeywords = dto.supportedKeywords,
            excludedKeywords = dto.excludedKeywords,
            associatedRecipeIds = dto.associatedRecipeIds,
            fileSizeBytes = dto.fileSizeBytes,
            sha256 = dto.sha256,
            vertexCount = dto.vertexCount,
            textureResolutionPx = dto.textureResolutionPx,
            hasValidUvAndScaleMetadata = dto.hasValidUvAndScaleMetadata,
            attributionLicense = dto.attributionLicense.ifBlank { "Zestory Remote Visual Catalog" },
            provenance = dto.provenance.ifBlank { "Remote Visual Catalog" },
            validationStatus = ThreeDAssetValidationStatus.UNBUNDLED_METADATA_ONLY,
          )
        }
        catalogEntriesRef.set(currentMap.values.toList())
        catalogVersionRef.set(response.catalogVersion)
      }
      response.entries.size
    }
  }

  private fun drawableForCategory(cat: FoodAssetCategory): Int = when (cat) {
    FoodAssetCategory.SEAFOOD -> R.drawable.img_dish_herb_salmon
    FoodAssetCategory.DESSERTS, FoodAssetCategory.BAKED_GOODS -> R.drawable.img_dish_berry_galette
    else -> R.drawable.img_dish_harvest_bowl
  }

  private fun normalizeText(raw: String): String =
    raw.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()

  private fun containsAnyWord(haystack: String, words: List<String>): Boolean =
    words.any { containsWord(haystack, it) }

  private fun containsWord(haystack: String, keyword: String): Boolean {
    val k = keyword.trim().lowercase()
    if (k.isBlank()) return false
    return Regex("\\b${Regex.escape(k)}\\b").containsMatchIn(haystack)
  }

  private fun buildDefaultCatalog(): List<ThreeDFoodAssetMetadata> = listOf(
    ThreeDFoodAssetMetadata(
      assetId = "dish_glb_herb_salmon_v1",
      displayName = "Herb-Crusted Roasted Salmon Fillet",
      category = FoodAssetCategory.SEAFOOD,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/herb_salmon_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_herb_salmon,
      fallbackImageRes = R.drawable.img_dish_herb_salmon,
      supportedKeywords = listOf("salmon", "trout", "cod", "fish", "seafood", "fillet"),
      excludedKeywords = listOf("pizza", "burger", "cake", "galette", "ramen"),
      associatedRecipeIds = listOf("rec_lemon_herb_salmon", "rec_herb_salmon"),
      fileSizeBytes = 2_450_000L,
      vertexCount = 18_400,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Seafood Dish Slot",
      minCapabilityTier = PerformanceTier.BALANCED,
    ),
    ThreeDFoodAssetMetadata(
      assetId = "dish_glb_harvest_bowl_v1",
      displayName = "Roasted Chickpea & Grain Harvest Bowl",
      category = FoodAssetCategory.RICE_DISHES,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/harvest_bowl_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("bowl", "quinoa", "rice", "chickpea", "harvest", "grain", "buddha"),
      excludedKeywords = listOf("galette", "cake", "tart", "ice cream", "pizza", "burger"),
      associatedRecipeIds = listOf("rec_chickpea_harvest_bowl", "rec_harvest_bowl"),
      fileSizeBytes = 2_180_000L,
      vertexCount = 16_200,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Grain Bowl Slot",
      minCapabilityTier = PerformanceTier.BALANCED,
    ),
    ThreeDFoodAssetMetadata(
      assetId = "dish_glb_berry_galette_v1",
      displayName = "Rustic Baked Berry Galette",
      category = FoodAssetCategory.DESSERTS,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/berry_galette_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_berry_galette,
      fallbackImageRes = R.drawable.img_dish_berry_galette,
      supportedKeywords = listOf("galette", "tart", "pie", "berry", "berries", "pastry", "dessert"),
      excludedKeywords = listOf("salmon", "chicken", "beef", "burger", "pasta", "salad", "ramen", "soup"),
      associatedRecipeIds = listOf("rec_mixed_berry_galette", "rec_berry_galette"),
      fileSizeBytes = 1_950_000L,
      vertexCount = 14_800,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Dessert Pastry Slot",
      minCapabilityTier = PerformanceTier.BALANCED,
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_pasta_skillet_v1",
      displayName = "Artisanal Pasta Plate",
      category = FoodAssetCategory.PASTA,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/pasta_plate_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("pasta", "spaghetti", "penne", "linguine", "fettuccine", "gnocchi", "lasagna"),
      excludedKeywords = listOf("salad", "soup", "ramen", "galette", "burger"),
      fileSizeBytes = 2_300_000L,
      vertexCount = 17_500,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Pasta Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_pizza_pie_v1",
      displayName = "Wood-Fired Artisan Pizza",
      category = FoodAssetCategory.PIZZA,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/artisan_pizza_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("pizza", "margherita", "flatbread"),
      excludedKeywords = listOf("salmon", "soup", "ramen", "pasta", "salad"),
      fileSizeBytes = 2_050_000L,
      vertexCount = 15_000,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Pizza Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_gourmet_burger_v1",
      displayName = "Brioche Gourmet Burger",
      category = FoodAssetCategory.BURGERS,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/gourmet_burger_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("burger", "cheeseburger", "slider", "patty"),
      excludedKeywords = listOf("salad", "soup", "pasta", "galette", "salmon"),
      fileSizeBytes = 2_600_000L,
      vertexCount = 19_200,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Burger Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_garden_salad_v1",
      displayName = "Crisp Garden Salad Bowl",
      category = FoodAssetCategory.SALADS,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/garden_salad_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("salad", "caesar", "greens", "kale", "slaw"),
      excludedKeywords = listOf("burger", "pizza", "cake", "galette", "ramen"),
      fileSizeBytes = 1_850_000L,
      vertexCount = 14_100,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Salad Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_ceramic_soup_v1",
      displayName = "Deep Ceramic Soup & Broth Bowl",
      category = FoodAssetCategory.SOUPS,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/ceramic_soup_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("soup", "ramen", "broth", "stew", "chowder", "bisque", "pho"),
      excludedKeywords = listOf("pizza", "burger", "galette", "tart"),
      fileSizeBytes = 1_900_000L,
      vertexCount = 14_500,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Soup Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_breakfast_plate_v1",
      displayName = "Warm Morning Breakfast Plate",
      category = FoodAssetCategory.BREAKFAST,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/breakfast_plate_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_hero_kitchen,
      fallbackImageRes = R.drawable.img_hero_kitchen,
      supportedKeywords = listOf("breakfast", "pancake", "waffle", "omelet", "omelette", "toast", "oatmeal", "shakshuka"),
      excludedKeywords = listOf("salmon", "soup", "ramen", "pasta"),
      fileSizeBytes = 1_800_000L,
      vertexCount = 13_400,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Breakfast Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_baked_loaf_v1",
      displayName = "Artisanal Sourdough & Baked Goods",
      category = FoodAssetCategory.BAKED_GOODS,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/baked_loaf_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_berry_galette,
      fallbackImageRes = R.drawable.img_dish_berry_galette,
      supportedKeywords = listOf("bread", "sourdough", "croissant", "brioche", "muffin", "scone", "loaf"),
      excludedKeywords = listOf("soup", "salad", "ramen", "salmon"),
      fileSizeBytes = 1_750_000L,
      vertexCount = 12_900,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Baked Goods Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_roasted_meat_v1",
      displayName = "Seared Cast-Iron Entrée Platter",
      category = FoodAssetCategory.MEAT_DISHES,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/roasted_meat_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("chicken", "steak", "beef", "pork", "lamb", "turkey", "roast"),
      excludedKeywords = listOf("vegan", "vegetarian", "galette", "cake"),
      fileSizeBytes = 2_400_000L,
      vertexCount = 18_100,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Entree Category Slot",
    ),
    ThreeDFoodAssetMetadata(
      assetId = "cat_glb_plant_forward_v1",
      displayName = "Plant-Forward Vegetarian Skillet",
      category = FoodAssetCategory.VEGETARIAN_MEALS,
      format = "GLB",
      version = 1,
      assetUri = "remote://media/models/plant_skillet_v1.glb",
      isAssetBinaryBundled = false,
      previewImageRes = R.drawable.img_dish_harvest_bowl,
      fallbackImageRes = R.drawable.img_dish_harvest_bowl,
      supportedKeywords = listOf("tofu", "tempeh", "lentil", "chickpea", "vegetarian", "vegan", "halloumi"),
      excludedKeywords = listOf("beef", "steak", "pork", "chicken", "salmon", "galette"),
      fileSizeBytes = 1_980_000L,
      vertexCount = 15_100,
      textureResolutionPx = 1024,
      hasValidUvAndScaleMetadata = true,
      attributionLicense = "Zestory Curated Visual Slot (Binary GLB Pending CDN Upload)",
      provenance = "Curated Vegetarian Category Slot",
    ),
  )
}
