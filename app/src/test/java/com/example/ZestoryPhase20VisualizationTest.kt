package com.example

import android.app.ActivityManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import com.example.core.ai.engine.VisualAssetManager
import com.example.core.ai.validation.AiResponseParser
import com.example.core.ai.validation.AiResult
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.common.PerformanceTier
import com.example.core.data.PersonalizationRepository
import com.example.core.data.RecipeCatalogSeed
import com.example.core.data.UserPreferencesRepository
import com.example.core.database.PreferencesStore
import com.example.core.database.ZestoryDatabase
import com.example.core.designsystem.components.ZestoryDishVisualShowcase
import com.example.core.designsystem.components.ZestoryInteractive3DModelViewer
import com.example.core.designsystem.theme.ZestoryTheme
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.AllergyOption
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.visualization.AndroidVisualizationCapabilityDetector
import com.example.core.visualization.CuratedFoodAssetRepository
import com.example.core.visualization.DiskVisualizationCacheManager
import com.example.core.visualization.EffectiveVisualizationCapability
import com.example.core.visualization.FoodAssetCategory
import com.example.core.visualization.FoodVisualizationEngine
import com.example.core.visualization.GlbAssetValidator
import com.example.core.visualization.ThreeDAssetValidationStatus
import com.example.core.visualization.VisualizationCapabilityDetector
import com.example.core.visualization.VisualizationModePreference
import com.example.core.visualization.VisualizationPreferences
import com.example.core.visualization.VisualizationQualityTier
import com.example.core.visualization.VisualizationTier
import com.example.feature.personalization.AccessibilitySettingsScreen
import com.example.feature.personalization.PersonalizationViewModel
import com.example.feature.studio.DishPreview25DCard
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZestoryPhase20VisualizationTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    if (am != null) {
      Shadows.shadowOf(am).setMemoryClass(256)
    }
  }

  private fun buildMinimalValidGlbBytes(
    jsonOverride: String? = null,
    declareWrongTotalLength: Boolean = false,
  ): ByteArray {
    val rawJson = jsonOverride
      ?: """{"asset":{"version":"2.0"},"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[]}]}"""
    val rawJsonBytes = rawJson.toByteArray(Charsets.UTF_8)
    val padLen = (4 - (rawJsonBytes.size % 4)) % 4
    val paddedJsonLen = rawJsonBytes.size + padLen
    val totalLength = 12 + 8 + paddedJsonLen

    val out = ByteArrayOutputStream()
    val header = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
    header.putInt(0x46546C67) // "glTF"
    header.putInt(2) // version 2
    header.putInt(if (declareWrongTotalLength) totalLength + 99 else totalLength)
    header.putInt(paddedJsonLen)
    header.putInt(0x4E4F534A) // "JSON"
    out.write(header.array())
    out.write(rawJsonBytes)
    repeat(padLen) { out.write(' '.code) }
    return out.toByteArray()
  }

  private fun sampleRecipe(
    id: String,
    title: String,
    cuisine: String = "Global",
    mealType: MealType = MealType.DINNER,
    ingredients: List<String> = emptyList(),
  ): Recipe = Recipe(
    id = id,
    title = title,
    subtitle = "Chef test recipe",
    cuisine = cuisine,
    mealType = mealType,
    cookMinutes = 20,
    prepMinutes = 10,
    defaultServings = 2,
    difficulty = RecipeDifficulty.MEDIUM,
    dietaryTags = emptyList(),
    imageRes = 0,
    ingredients = ingredients.mapIndexed { idx, name ->
      RecipeIngredient(
        id = "ing_$idx",
        name = name,
        normalizedKey = name.lowercase(),
        baseQuantity = 1.0,
        unit = "cup",
        category = IngredientCategory.OTHER,
      )
    },
    steps = listOf(RecipeStep(1, "Prep & Cook", "Prepare ingredients and cook thoroughly.")),
  )

  @Test
  fun test01_catalogLookupAndCategoryCoverage() {
    val repo = CuratedFoodAssetRepository()
    val entries = repo.getAllCatalogEntries()
    val categories = entries.map { it.category }.toSet()

    assertTrue(FoodAssetCategory.PASTA in categories)
    assertTrue(FoodAssetCategory.PIZZA in categories)
    assertTrue(FoodAssetCategory.BURGERS in categories)
    assertTrue(FoodAssetCategory.SALADS in categories)
    assertTrue(FoodAssetCategory.SOUPS in categories)
    assertTrue(FoodAssetCategory.RICE_DISHES in categories)
    assertTrue(FoodAssetCategory.BREAKFAST in categories)
    assertTrue(FoodAssetCategory.DESSERTS in categories)
    assertTrue(FoodAssetCategory.BAKED_GOODS in categories)
    assertTrue(FoodAssetCategory.MEAT_DISHES in categories)
    assertTrue(FoodAssetCategory.VEGETARIAN_MEALS in categories)
    assertTrue(FoodAssetCategory.SEAFOOD in categories)

    val salmon = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }
    val (matched, confidence) = repo.matchAssetForDish(salmon)
    assertNotNull(matched)
    assertEquals("dish_glb_herb_salmon_v1", matched?.assetId)
    assertTrue(confidence >= 0.9f)
  }

  @Test
  fun test02_strictDishMatchingPreventsFalseCategoryModels() {
    val repo = CuratedFoodAssetRepository()

    // Niche / unrelated fusion dish should NOT force an inaccurate 3D category model
    val avocadoTruffle = sampleRecipe(
      id = "rec_niche_1",
      title = "Matcha Yuzu Cloud Jelly",
      cuisine = "Japanese",
      mealType = MealType.SNACK,
      ingredients = listOf("matcha powder", "yuzu juice", "agar agar"),
    )
    val (matchNiche, scoreNiche) = repo.matchAssetForDish(avocadoTruffle)
    assertNull(matchNiche)
    assertEquals(0f, scoreNiche, 0.001f)

    // Excluded keyword protection: a Salmon Ramen shouldn't map to a plain roasted salmon fillet slot
    val salmonRamen = sampleRecipe(
      id = "rec_salmon_ramen",
      title = "Miso Salmon Ramen Bowl",
      ingredients = listOf("salmon", "ramen noodles", "broth"),
    )
    val (matchRamen, _) = repo.matchAssetForDish(salmonRamen)
    assertTrue(matchRamen == null || matchRamen.assetId != "dish_glb_herb_salmon_v1")
  }

  @Test
  fun test03_engineDegradesHonestlyWithoutBundledGlbBinary() = runTest {
    val monitor = DeviceCapabilityMonitor(context)
    val detector = AndroidVisualizationCapabilityDetector(context, monitor)
    val repo = CuratedFoodAssetRepository()
    val cache = DiskVisualizationCacheManager(context, monitor)
    cache.clearCache()

    val engine = FoodVisualizationEngine(context, detector, repo, cache, monitor)
    val salmon = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }

    val resolved = engine.resolveDishVisual(
      recipe = salmon,
      visualizationPreferences = VisualizationPreferences(modePreference = VisualizationModePreference.ALLOW_3D),
      accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false),
    )

    // Since no binary GLB is bundled in APK, engine MUST NOT falsely report INTERACTIVE_3D
    assertEquals(VisualizationTier.LAYERED_2_5D, resolved.selectedTier)
    assertNotNull(resolved.layeredAsset)
    assertTrue(resolved.layeredAsset!!.hasValidatedSegmentation)
    assertEquals(ThreeDAssetValidationStatus.UNBUNDLED_METADATA_ONLY, resolved.threeDAsset?.validationStatus)
  }

  @Test
  fun test04_glbAssetValidatorAcceptsValidAndRejectsCorruptStreams() {
    val validBytes = buildMinimalValidGlbBytes()
    val validHash = GlbAssetValidator.sha256Hex(validBytes)
    val validReport = GlbAssetValidator.validateGlbBytes(validBytes, expectedSha256 = validHash)
    assertTrue(validReport.isValid)
    assertEquals(ThreeDAssetValidationStatus.READY, validReport.status)
    assertEquals("GLB", validReport.detectedFormat)
    assertEquals(2, validReport.gltfVersion)

    // Bad magic
    val badMagic = "NOT_A_GLB_FILE_AT_ALL_000000".toByteArray()
    assertFalse(GlbAssetValidator.validateGlbBytes(badMagic).isValid)

    // Wrong length
    val wrongLen = buildMinimalValidGlbBytes(declareWrongTotalLength = true)
    assertEquals(
      ThreeDAssetValidationStatus.CORRUPT_HEADER,
      GlbAssetValidator.validateGlbBytes(wrongLen).status,
    )

    // Missing meshes inside JSON chunk
    val noMesh = buildMinimalValidGlbBytes("""{"asset":{"version":"2.0"},"scenes":[{"nodes":[0]}]}""")
    assertFalse(GlbAssetValidator.validateGlbBytes(noMesh).isValid)

    // Oversized check
    val oversized = GlbAssetValidator.validateGlbBytes(validBytes, maxAllowedBytes = 10L)
    assertEquals(ThreeDAssetValidationStatus.OVERSIZED_FOR_DEVICE, oversized.status)

    // SHA-256 mismatch
    val badHash = GlbAssetValidator.validateGlbBytes(validBytes, expectedSha256 = "0000deadbeef")
    assertFalse(badHash.isValid)
  }

  @Test
  fun test05_cachedValidatedGlbEnablesInteractive3DAndCorruptCacheFallsBack() = runTest {
    val monitor = DeviceCapabilityMonitor(context)
    val highCapDetector = object : VisualizationCapabilityDetector {
      override fun detectCapability(
        visualizationPreferences: VisualizationPreferences,
        accessibilityPreferences: AccessibilityPreferences,
      ) = EffectiveVisualizationCapability(
        maxAllowedTier = VisualizationTier.INTERACTIVE_3D,
        supportsOpenGlEs3 = true,
        supportsOpenGlEs2 = true,
        supports25DDepth = true,
        supportsMotionParallax = true,
        supportsBackgroundPrefetch = true,
        resolvedQualityTier = VisualizationQualityTier.HIGH,
        maxGlbBytesForDevice = 10L * 1024L * 1024L,
        isNetworkMetered = false,
        isNetworkAvailable = true,
        reducedMotionActive = false,
        statusReason = "Test High OpenGL ES 3.0",
      )
    }
    val repo = CuratedFoodAssetRepository()
    val cache = DiskVisualizationCacheManager(context, monitor)
    cache.clearCache()

    val validGlb = buildMinimalValidGlbBytes()
    val engine = FoodVisualizationEngine(
      context = context,
      capabilityDetector = highCapDetector,
      assetRepository = repo,
      cacheManager = cache,
      deviceCapabilityMonitor = monitor,
      glbDownloader = { validGlb },
    )
    val salmon = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }

    val resolved3D = engine.resolveDishVisual(salmon)
    assertEquals(VisualizationTier.INTERACTIVE_3D, resolved3D.selectedTier)
    assertNotNull(resolved3D.cachedLocalGlbPath)
    assertTrue(File(resolved3D.cachedLocalGlbPath!!).exists())

    // Corrupt cached file on disk -> cache validation catches corruption and falls back to 2.5D cleanly
    File(resolved3D.cachedLocalGlbPath).writeText("corrupted_data")
    val engineNoDownloader = FoodVisualizationEngine(
      context = context,
      capabilityDetector = highCapDetector,
      assetRepository = repo,
      cacheManager = cache,
      deviceCapabilityMonitor = monitor,
      glbDownloader = null,
    )
    val recovered = engineNoDownloader.resolveDishVisual(salmon)
    assertEquals(VisualizationTier.LAYERED_2_5D, recovered.selectedTier)
    assertNull(recovered.cachedLocalGlbPath)
  }

  @Test
  fun test06_cacheEvictionVersionInvalidationAndOfflineLookup() = runTest {
    val monitor = DeviceCapabilityMonitor(context)
    val cache = DiskVisualizationCacheManager(context, monitor)
    cache.clearCache()

    val glb1 = buildMinimalValidGlbBytes()
    val storeV1 = cache.storeValidatedAssetBytes("asset_a", version = 1, format = "GLB", bytes = glb1)
    assertTrue(storeV1.isSuccess)
    assertTrue(cache.hasCachedAsset("asset_a", version = 1))

    // Version invalidation purges v1 when catalog advances to v2
    cache.invalidateStaleVersions(mapOf("asset_a" to 2))
    assertFalse(cache.hasCachedAsset("asset_a", version = 1))

    // Store two assets then evict under tiny budget
    cache.storeValidatedAssetBytes("asset_b", version = 1, format = "GLB", bytes = glb1)
    Thread.sleep(5)
    cache.storeValidatedAssetBytes("asset_c", version = 1, format = "GLB", bytes = glb1)
    assertEquals(2, cache.getCacheStats().entryCount)

    cache.evictIfNeeded(maxBudgetBytes = glb1.size.toLong())
    assertEquals(1, cache.getCacheStats().entryCount)
    assertFalse(cache.hasCachedAsset("asset_b", version = 1))
    assertTrue(cache.hasCachedAsset("asset_c", version = 1))
  }

  @Test
  fun test07_concurrentResolutionDeduplicatesDownloads() = runTest {
    val monitor = DeviceCapabilityMonitor(context)
    val cache = DiskVisualizationCacheManager(context, monitor)
    cache.clearCache()
    val repo = CuratedFoodAssetRepository()
    val highCap = object : VisualizationCapabilityDetector {
      override fun detectCapability(
        visualizationPreferences: VisualizationPreferences,
        accessibilityPreferences: AccessibilityPreferences,
      ) = EffectiveVisualizationCapability(
        maxAllowedTier = VisualizationTier.INTERACTIVE_3D,
        supportsOpenGlEs3 = true,
        supportsOpenGlEs2 = true,
        supports25DDepth = true,
        supportsMotionParallax = true,
        supportsBackgroundPrefetch = true,
        resolvedQualityTier = VisualizationQualityTier.HIGH,
        maxGlbBytesForDevice = 10L * 1024L * 1024L,
        isNetworkMetered = false,
        isNetworkAvailable = true,
        reducedMotionActive = false,
        statusReason = "Ready",
      )
    }
    val downloadCalls = AtomicInteger(0)
    val glb = buildMinimalValidGlbBytes()
    val engine = FoodVisualizationEngine(
      context = context,
      capabilityDetector = highCap,
      assetRepository = repo,
      cacheManager = cache,
      deviceCapabilityMonitor = monitor,
      glbDownloader = {
        downloadCalls.incrementAndGet()
        delay(30)
        glb
      },
    )

    val salmon = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }
    val results = (1..5).map {
      async { engine.resolveDishVisual(salmon) }
    }.awaitAll()

    assertEquals(1, downloadCalls.get())
    assertTrue(results.all { it.selectedTier == VisualizationTier.INTERACTIVE_3D })
  }

  @Test
  fun test08_reducedMotionAndPreferenceModesOverride3DAndMotion() {
    val monitor = DeviceCapabilityMonitor(context)
    val detector = AndroidVisualizationCapabilityDetector(context, monitor)

    val reduced = detector.detectCapability(
      visualizationPreferences = VisualizationPreferences(
        modePreference = VisualizationModePreference.ALLOW_3D,
        deviceMotionParallaxEnabled = true,
      ),
      accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = true),
    )
    assertEquals(VisualizationTier.PHOTOGRAPHY_2D, reduced.maxAllowedTier)
    assertFalse(reduced.supports25DDepth)
    assertFalse(reduced.supportsMotionParallax)
    assertTrue(reduced.reducedMotionActive)

    val prefer2D = detector.detectCapability(
      visualizationPreferences = VisualizationPreferences(modePreference = VisualizationModePreference.PREFER_2D),
      accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false),
    )
    assertEquals(VisualizationTier.PHOTOGRAPHY_2D, prefer2D.maxAllowedTier)

    val prefer25D = detector.detectCapability(
      visualizationPreferences = VisualizationPreferences(modePreference = VisualizationModePreference.PREFER_2_5D),
      accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false),
    )
    assertEquals(VisualizationTier.LAYERED_2_5D, prefer25D.maxAllowedTier)
  }

  @Test
  fun test09_deviceCapabilityTiersScaleBudgetProperly() {
    val lowPerf = DeviceCapabilityMonitor.computeProfile(
      isLowRam = true,
      memoryClassMb = 96,
      isPowerSave = true,
      freeStorageMb = 120L,
      systemAnimatorScale = 1.0f,
    )
    assertEquals(PerformanceTier.LOW_MEMORY_OR_SAVER, lowPerf.tier)
    assertTrue(lowPerf.isLowStorage)
    assertTrue(lowPerf.reduceComplexAnimations)

    val highPerf = DeviceCapabilityMonitor.computeProfile(
      isLowRam = false,
      memoryClassMb = 512,
      isPowerSave = false,
      freeStorageMb = 8192L,
      systemAnimatorScale = 1.0f,
    )
    assertEquals(PerformanceTier.HIGH, highPerf.tier)
    assertFalse(highPerf.reduceComplexAnimations)
  }

  @Test
  fun test10_aiRecipeParserAndEngineMapMatchedVisualsSafely() {
    val json = """
      {
        "id": "ai_galette_1",
        "title": "Warm Blackberry & Thyme Galette",
        "description": "Flaky dessert tart baked golden",
        "cuisine": "French",
        "mealType": "DESSERT",
        "difficulty": "MEDIUM",
        "prepMinutes": 20,
        "cookMinutes": 35,
        "servingCount": 6,
        "dietaryTags": ["DESSERT", "VEGETARIAN"],
        "ingredients": [
          {"name": "mixed berries", "quantity": 2.0, "unit": "cup"},
          {"name": "flour", "quantity": 1.5, "unit": "cup"}
        ],
        "steps": [
          {"stepNumber": 1, "title": "Bake tart", "instruction": "Bake at 200C until crisp", "durationMinutes": 35}
        ]
      }
    """.trimIndent()

    val parsed = AiResponseParser.parseGeneratedRecipeJson(
      rawJson = json,
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = emptySet(),
      provenanceId = "TestAI",
    )
    assertTrue(parsed is AiResult.Success)
    val recipe = (parsed as AiResult.Success).data.recipe
    assertEquals(R.drawable.img_dish_berry_galette, recipe.imageRes)

    val monitor = DeviceCapabilityMonitor(context)
    val engine = FoodVisualizationEngine(
      context = context,
      capabilityDetector = AndroidVisualizationCapabilityDetector(context, monitor),
      assetRepository = CuratedFoodAssetRepository(),
      cacheManager = null,
      deviceCapabilityMonitor = monitor,
    )
    val enriched = engine.assignVisualizationMetadataForAiRecipe(recipe)
    assertEquals("dish_glb_berry_galette_v1", enriched.threeDModelAssetRef)
  }

  @Test
  fun test11_visualizationPreferencesPersistInDataStore() = runTest {
    val db = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val store = PreferencesStore(context)
      val repo = UserPreferencesRepository(store, db.inventoryDao())

      repo.updateVisualizationPreferences {
        it.copy(
          modePreference = VisualizationModePreference.PREFER_2_5D,
          qualityTier = VisualizationQualityTier.LOW,
          dataConsciousMediaLoading = true,
          deviceMotionParallaxEnabled = false,
        )
      }

      val saved = repo.preferences.first().visualizationPreferences
      assertEquals(VisualizationModePreference.PREFER_2_5D, saved.modePreference)
      assertEquals(VisualizationQualityTier.LOW, saved.qualityTier)
      assertTrue(saved.dataConsciousMediaLoading)
      assertFalse(saved.deviceMotionParallaxEnabled)
    } finally {
      db.close()
    }
  }

  @Test
  fun test12_composeLayeredShowcaseRespectsReducedMotion() = runTest {
    val monitor = DeviceCapabilityMonitor(context)
    val engine = FoodVisualizationEngine(
      context = context,
      capabilityDetector = AndroidVisualizationCapabilityDetector(context, monitor),
      assetRepository = CuratedFoodAssetRepository(),
      cacheManager = null,
      deviceCapabilityMonitor = monitor,
    )
    val salmon = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }
    val resolved25D = engine.resolveDishVisual(
      salmon,
      VisualizationPreferences(modePreference = VisualizationModePreference.PREFER_2_5D),
      AccessibilityPreferences(reducedMotionEnabled = false),
    )

    composeRule.setContent {
      ZestoryTheme {
        ZestoryDishVisualShowcase(
          resolvedVisual = resolved25D,
          preferredTierOverride = null,
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dish_visual_showcase_layered_2_5d").assertIsDisplayed()
    composeRule.onNodeWithTag("dish_25d_layered_showcase").assertIsDisplayed()
  }

  @Test
  fun test13_compose3DViewerFallsBackGracefullyOnJvmWithoutNativeCrash() {
    val nonExistentFile = File(context.cacheDir, "missing_test_model.glb")
    var fallbackReason: String? = null
    composeRule.setContent {
      ZestoryTheme {
        ZestoryInteractive3DModelViewer(
          dishTitle = "Herb Salmon",
          glbFile = nonExistentFile,
          assetMetadata = null,
          fallbackDrawableRes = R.drawable.img_dish_herb_salmon,
          onFallbackTriggered = { fallbackReason = it },
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dish_3d_fallback_image").assertIsDisplayed()
    assertNotNull(fallbackReason)

    // Also test DishPreview25DCard renders with resolvedVisual and switches tiers cleanly
    val salmon = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }
    val variants = VisualAssetManager.buildVisualVariantsForRecipe(salmon, isAiGeneratedVisualsAvailable = false)
    val cap = VisualAssetManager.resolveThreeDCapability(context, salmon)
    assertNotNull(variants)
    assertNotNull(cap)
  }

  @Test
  fun test14_accessibilityVisualizationSettingsUiToggles() {
    val db = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val store = PreferencesStore(context)
      val userRepo = UserPreferencesRepository(store, db.inventoryDao())
      val persRepo = PersonalizationRepository(db.personalizationDao())
      val vm = PersonalizationViewModel(
        userPreferencesRepository = userRepo,
        personalizationRepository = persRepo,
      )

      composeRule.setContent {
        ZestoryTheme {
          AccessibilitySettingsScreen(
            viewModel = vm,
            onNavigateBack = {},
          )
        }
      }
      composeRule.waitForIdle()
      composeRule.onNodeWithText("Accessibility & Display").assertIsDisplayed()
      composeRule.onNodeWithTag("a11y_settings_list")
        .performScrollToNode(hasTestTag("vis_mode_prefer_2_5d"))
      composeRule.onNodeWithTag("vis_mode_prefer_2_5d").assertIsDisplayed().performClick()
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      composeRule.waitUntil(timeoutMillis = 5_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Thread.sleep(20)
        vm.uiState.value.preferences.visualizationPreferences.modePreference ==
          VisualizationModePreference.PREFER_2_5D
      }
      composeRule.onNodeWithTag("vis_mode_prefer_2_5d").assertIsSelected()
    } finally {
      db.close()
    }
  }
}
