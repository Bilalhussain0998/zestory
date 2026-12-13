package com.example

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.config.AiCapability
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.AiCacheManager
import com.example.core.ai.gateway.AiRequestManager
import com.example.core.ai.gateway.AiUsageMonitor
import com.example.core.ai.gateway.VisionFrameProcessor
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.common.PerformanceTier
import com.example.core.cooking.CookingNotificationHelper
import com.example.core.cooking.CookingTimerController
import com.example.core.data.DatabaseIntegrityManager
import com.example.core.data.ScannerSessionRepository
import com.example.core.database.CommandHistoryEntity
import com.example.core.database.InventoryBatchEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.database.ZestoryDatabase
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.theme.ZestoryTheme
import com.example.core.model.AccessibilityPreferences
import com.example.core.network.UnconfiguredFoodVisionProvider
import com.example.feature.cooking.CookingScreen
import com.example.feature.cooking.CookingViewModel
import com.example.feature.scanner.ScannerViewModel
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 34])
class ZestoryPhase17QualityTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun roomLargeDatasetIndexedQueriesCompleteFastUnderStressLoad() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val now = System.currentTimeMillis()
      val shoppingDao = db.shoppingDao()
      val invDao = db.inventoryV2Dao()
      val cmdDao = db.commandCenterDao()

      val insertStartNs = System.nanoTime()
      db.withTransaction {
        shoppingDao.insertList(
          ShoppingListEntity(
            id = "bench_list",
            name = "Weekly Bench",
            templateType = "WEEKLY_SHOPPING",
            createdAtMillis = now,
            updatedAtMillis = now,
          ),
        )
        for (i in 1..500) {
          invDao.upsertEntry(
            InventoryEntryEntity(
              id = "inv_$i",
              canonicalKey = "ingredient_$i",
              displayName = "Ingredient $i",
              category = if (i % 2 == 0) "PRODUCE" else "PANTRY",
              subCategory = "",
              customCategoryLabel = "",
              tagsJoined = "",
              minimumStockQuantity = null,
              minimumStockUnit = "",
              preferredRestockQuantity = null,
              preferredRestockUnit = "",
              notes = "",
              primaryStorageId = if (i % 3 == 0) "pantry" else "fridge",
              isArchived = false,
              syncState = "LOCAL_ONLY",
              createdAtMillis = now + i,
              updatedAtMillis = now + i,
            ),
          )
          invDao.upsertBatch(
            InventoryBatchEntity(
              id = "batch_$i",
              inventoryItemId = "inv_$i",
              productIdentityId = null,
              productBrand = null,
              productName = null,
              barcode = null,
              batchLabel = "Pack $i",
              quantity = 2.0,
              unit = "pcs",
              storageLocationId = if (i % 3 == 0) "pantry" else "fridge",
              purchaseDateMillis = now,
              openingDateMillis = null,
              expiryDateMillis = now + (i * 86_400_000L),
              bestBeforeDateMillis = null,
              expiryDateSource = "PACKAGE_PRINTED",
              isOpened = false,
              freshnessStatus = "FRESH",
              aiVisualObservationNote = null,
              storageGuidanceNote = null,
              source = "MANUAL",
              verificationStatus = "CONFIRMED",
              imageUrisJoined = "",
              isMarkedForDisposal = false,
              isArchived = false,
              createdAtMillis = now + i,
              updatedAtMillis = now + i,
            ),
          )
          shoppingDao.upsertItem(
            ShoppingItemEntity(
              id = "shop_$i",
              listId = "bench_list",
              name = "Grocery $i",
              normalizedKey = "grocery_$i",
              quantity = "1",
              category = "PRODUCE",
              sourceRecipeTitle = null,
              isChecked = i % 4 == 0,
              sortOrder = i,
              updatedAtMillis = now + i,
            ),
          )
          cmdDao.upsertCommandHistory(
            CommandHistoryEntity(
              id = "cmd_$i",
              commandText = "find recipe $i",
              intentName = "SEARCH_RECIPES",
              domainName = "RECIPES",
              riskLevel = "LOW",
              statusLabel = "Executed",
              localUserId = "guest",
              executedAtMillis = now + i,
            ),
          )
        }
      }
      val insertMs = (System.nanoTime() - insertStartNs) / 1_000_000L

      val queryStartNs = System.nanoTime()
      val entries = invDao.getEntriesOnce()
      val foundByKey = invDao.findActiveEntryByCanonicalKey("ingredient_384")
      val batchesForItem = invDao.getBatchesForItem("inv_384")
      val shoppingItems = shoppingDao.getItemsForListOnce("bench_list")
      val shoppingMatch = shoppingDao.findByKeyInList("bench_list", "grocery_412")
      val integrityReport = DatabaseIntegrityManager(db).runIntegrityInspection(now)
      val queryMs = (System.nanoTime() - queryStartNs) / 1_000_000L

      println(
        "PHASE17_BENCHMARK insert_2000_rows_ms=$insertMs indexed_queries_ms=$queryMs total_records=${integrityReport.totalStoredRecords}",
      )

      assertEquals(500, entries.size)
      assertEquals("Ingredient 384", foundByKey?.displayName)
      assertEquals(1, batchesForItem.size)
      assertEquals(500, shoppingItems.size)
      assertEquals("Grocery 412", shoppingMatch?.name)
      assertTrue(integrityReport.integrityPassed)
      assertTrue("Indexed query batch exceeded 2000ms ($queryMs ms)", queryMs < 2000L)
    } finally {
      db.close()
    }
  }

  @Test
  fun deviceCapabilityMonitorAdaptsLowMemoryLowStorageAndHighTierCorrectly() {
    val lowRam = DeviceCapabilityMonitor.computeProfile(
      isLowRam = true,
      memoryClassMb = 96,
      isPowerSave = false,
      freeStorageMb = 1024L,
      systemAnimatorScale = 1.0f,
    )
    assertEquals(PerformanceTier.LOW_MEMORY_OR_SAVER, lowRam.tier)
    assertTrue(lowRam.preferRgb565)
    assertTrue(lowRam.reduceComplexAnimations)
    assertEquals(3_800L, lowRam.scannerAnalysisIntervalMs)
    assertEquals(0.12, lowRam.coilMemoryCachePercent, 0.001)
    assertEquals(16L, lowRam.coilDiskCacheMb)

    val powerSaverLowStorage = DeviceCapabilityMonitor.computeProfile(
      isLowRam = false,
      memoryClassMb = 256,
      isPowerSave = true,
      freeStorageMb = 120L,
      systemAnimatorScale = 0.0f,
    )
    assertEquals(PerformanceTier.LOW_MEMORY_OR_SAVER, powerSaverLowStorage.tier)
    assertTrue(powerSaverLowStorage.isLowStorage)
    assertEquals(10L, powerSaverLowStorage.coilDiskCacheMb)
    assertTrue(powerSaverLowStorage.reduceComplexAnimations)

    val tabletHigh = DeviceCapabilityMonitor.computeProfile(
      isLowRam = false,
      memoryClassMb = 512,
      isPowerSave = false,
      freeStorageMb = 8_192L,
      systemAnimatorScale = 1.0f,
    )
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
      assertEquals(PerformanceTier.HIGH, tabletHigh.tier)
      assertEquals(1_800L, tabletHigh.scannerAnalysisIntervalMs)
      assertEquals(48L, tabletHigh.coilDiskCacheMb)
      assertFalse(tabletHigh.reduceComplexAnimations)
      assertFalse(tabletHigh.preferRgb565)
    } else {
      assertEquals(PerformanceTier.BALANCED, tabletHigh.tier)
      assertEquals(2_400L, tabletHigh.scannerAnalysisIntervalMs)
      assertEquals(32L, tabletHigh.coilDiskCacheMb)
      assertTrue(tabletHigh.preferRgb565)
    }

    val processor = VisionFrameProcessor()
    processor.applyAdaptiveProfile(lowRam)
    assertEquals(3_800L, processor.config.minIntervalMs)
    assertEquals(720, processor.config.targetMaxDimensionPx)
    assertEquals(68, processor.config.jpegQualityPercent)
  }

  @Test
  fun aiRequestManagerBoundsTrackedStatusesDeduplicatesAndSkipsUnconfiguredRetries() = runBlocking {
    val registry = AiProviderRegistry()
    val manager = AiRequestManager(
      registry = registry,
      cacheManager = AiCacheManager(),
      usageMonitor = AiUsageMonitor(),
    )

    // 1. Concurrent identical calls must coalesce into 1 execution
    val calls = AtomicInteger(0)
    val concurrentResults = listOf(
      async {
        manager.execute(AiCapability.RECIPE_GENERATION, dedupKey = "same_req", useCache = false) { _, _ ->
          calls.incrementAndGet()
          delay(60)
          AiResult.Success("ok", AiProvenance.REAL_PROVIDER)
        }
      },
      async {
        manager.execute(AiCapability.RECIPE_GENERATION, dedupKey = "same_req", useCache = false) { _, _ ->
          calls.incrementAndGet()
          delay(60)
          AiResult.Success("ok", AiProvenance.REAL_PROVIDER)
        }
      },
    ).awaitAll()
    assertEquals(1, calls.get())
    assertTrue(concurrentResults.all { it is AiResult.Success })

    // 2. NotConfigured failure must not spin retry loops
    val unconfiguredAttempts = AtomicInteger(0)
    val failRes = manager.execute<String>(
      capability = AiCapability.RECIPE_GENERATION,
      dedupKey = "no_retry_unconfigured",
      useCache = false,
    ) { _, _ ->
      unconfiguredAttempts.incrementAndGet()
      AiResult.Failure(AiFailure.NotConfigured("Credentials missing"))
    }
    assertTrue(failRes is AiResult.Failure)
    assertEquals(1, unconfiguredAttempts.get())

    // 3. Running 35 distinct requests keeps activeRequests bounded <= 24
    for (i in 1..35) {
      manager.execute(
        capability = AiCapability.RECIPE_GENERATION,
        dedupKey = "bounded_req_$i",
        useCache = false,
      ) { _, _ ->
        AiResult.Success("item_$i", AiProvenance.REAL_PROVIDER)
      }
    }
    assertTrue(
      "Expected tracked status count <= 24, was ${manager.activeRequests.value.size}",
      manager.activeRequests.value.size <= 24,
    )
  }

  @Test
  fun scannerViewModelPreservesManualSelectionAndCancelsAnalysisOnPause() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sessionRepo = ScannerSessionRepository()
    sessionRepo.addManualIngredient("Tomato")
    val registry = AiProviderRegistry()
    registry.setOperatingMode(AiOperatingMode.UNCONFIGURED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)

    val vm = ScannerViewModel(
      sessionRepository = sessionRepo,
      foodVisionProvider = UnconfiguredFoodVisionProvider(),
      aiGateway = gateway,
      capabilityMonitor = DeviceCapabilityMonitor(context),
    )
    vm.onCameraStarted(context)
    assertEquals(1, sessionRepo.ingredients.value.count { it.isSelected })

    // Low-light signal still updates cleanly when paused/unconfigured without overwriting manual selection
    vm.onFrameSampled(averageLuma = 20.0, context = context)
    vm.togglePause()
    val pausedState = vm.uiState.first { it.isPaused }
    assertTrue(pausedState.isPaused)
    assertTrue(pausedState.isLowLight)
    assertEquals(1, pausedState.selectedCount)
  }

  @Test
  fun cookingTimerTicksDoNotRebuildStructuredStepsAndNotificationsDeduplicate() {
    val app = ApplicationProvider.getApplicationContext<ZestoryApplication>()
    val container = app.container
    val timerCtrl = CookingTimerController(app)
    val vm = CookingViewModel(
      recipeId = "rec_chickpea_harvest_bowl",
      recipeRepository = container.recipeRepository,
      userPreferencesRepository = container.userPreferencesRepository,
      aiGateway = container.aiGateway,
      inventoryRepository = container.inventoryRepository,
      timerController = timerCtrl,
    )

    val stepsBefore = vm.uiState.value.structuredSteps
    assertTrue(stepsBefore.isNotEmpty())

    timerCtrl.startTimer(sessionId = "s_perf", label = "Simmer", durationSeconds = 120, stepNumber = 1)
    timerCtrl.tickNow()
    timerCtrl.tickNow()
    val stepsAfter = vm.uiState.value.structuredSteps
    assertSame("1s timer tick must not reallocate structuredSteps", stepsBefore, stepsAfter)
    timerCtrl.shutdown()

    // Notification deduplication within window suppresses rapid double post
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    val firstPost = CookingNotificationHelper.postTimerFinishedNotification(
      context = app,
      timerId = "timer_dedup_1",
      label = "Boil Pasta",
      stepNumber = 2,
      recipeTitle = "Herb Pasta",
      soundEnabled = false,
      vibrationEnabled = false,
    )
    val secondDuplicatePost = CookingNotificationHelper.postTimerFinishedNotification(
      context = app,
      timerId = "timer_dedup_1",
      label = "Boil Pasta",
      stepNumber = 2,
      recipeTitle = "Herb Pasta",
      soundEnabled = false,
      vibrationEnabled = false,
    )
    assertTrue(firstPost)
    assertFalse(secondDuplicatePost)
  }

  @Test
  fun cookingMissingRecipeDisplaysGracefulFallbackAndCardExposesAccessibleSemantics() {
    val app = ApplicationProvider.getApplicationContext<ZestoryApplication>()
    val container = app.container
    val missingVm = CookingViewModel(
      recipeId = "nonexistent_recipe_process_death_id",
      recipeRepository = container.recipeRepository,
      userPreferencesRepository = container.userPreferencesRepository,
      aiGateway = container.aiGateway,
    )
    var exited = false

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = true)) {
        CookingScreen(
          viewModel = missingVm,
          onExitCooking = { exited = true },
        )
      }
    }

    composeRule.onNodeWithText("Recipe unavailable").assertIsDisplayed()
    composeRule.onNodeWithTag("cooking_missing_recipe_back").performClick()
    assertTrue("Back button must recover cleanly from missing recipe", exited)
  }

  @Test
  fun editorialRecipeCardExposesHeadingAndSavedStateSemantics() {
    composeRule.setContent {
      ZestoryTheme {
        EditorialRecipeCard(
          title = "Garlic Lemon Chickpea Bowl",
          cuisine = "Mediterranean",
          cookMinutes = 20,
          dietaryLabel = "Vegan",
          availabilitySummary = "4/4 required (100%)",
          imageRes = R.drawable.img_dish_harvest_bowl,
          isSaved = true,
          onClick = {},
          onToggleSave = {},
          testTag = "a11y_test_card",
        )
      }
    }

    composeRule.onNodeWithTag("a11y_test_card").assertIsDisplayed()
    composeRule.onNode(
      SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Saved recipe"),
    ).assertIsDisplayed()
  }
}
