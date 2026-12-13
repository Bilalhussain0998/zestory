package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ads.AdBuildIdentifiers
import com.example.core.ads.AdEnvironmentMode
import com.example.core.ads.AdMobConfigProvider
import com.example.core.ads.AdPlacement
import com.example.core.ads.ProhibitedAdWorkflows
import com.example.core.ai.config.AiCapability
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.backend.BackendHttpClientFactory
import com.example.core.backend.HttpAuthBackendProvider
import com.example.core.backend.HttpCloudBackupBackendProvider
import com.example.core.backend.HttpCloudSyncBackendProvider
import com.example.core.backup.BackupAndRestoreManager
import com.example.core.backup.DataExportImportManager
import com.example.core.common.AppConfig
import com.example.core.common.BackendEnvironment
import com.example.core.cooking.CookingTimerController
import com.example.core.data.DataManagementRepository
import com.example.core.data.DatabaseIntegrityManager
import com.example.core.data.GuestToAccountMigrationManager
import com.example.core.data.HouseholdRepository
import com.example.core.data.ScannerSessionRepository
import com.example.core.data.SecurityAuditRepository
import com.example.core.database.DiscoveryFeedbackEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.SearchHistoryEntity
import com.example.core.database.ZestoryDatabase
import com.example.core.model.CookingTimer
import com.example.core.model.DietaryTag
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.navigation.ZestoryRoutes
import com.example.core.network.UnconfiguredFoodVisionProvider
import com.example.core.security.InMemoryCredentialVault
import com.example.core.security.SensitiveLogSanitizer
import com.example.core.sync.CloudSyncCoordinator
import com.example.feature.scanner.ScannerViewModel
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ZestoryPhase21ProductionAuditTest {

  private lateinit var context: Context
  private lateinit var database: ZestoryDatabase
  private lateinit var prefsStore: PreferencesStore
  private lateinit var vault: InMemoryCredentialVault
  private lateinit var firstPartyServer: HttpServer
  private lateinit var thirdPartyServer: HttpServer
  private var firstPartyPort: Int = 0
  private var thirdPartyPort: Int = 0

  @Before
  fun setUp() {
    AppConfig.resetToDefaults()
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    prefsStore = PreferencesStore(context)
    vault = InMemoryCredentialVault()
    firstPartyServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    thirdPartyServer = HttpServer.create(InetSocketAddress("localhost", 0), 0)
    firstPartyPort = firstPartyServer.address.port
    thirdPartyPort = thirdPartyServer.address.port
  }

  @After
  fun tearDown() {
    runCatching { firstPartyServer.stop(0) }
    runCatching { thirdPartyServer.stop(0) }
    AppConfig.resetToDefaults()
    database.close()
  }

  private fun respondJson(exchange: HttpExchange, status: Int, json: String) {
    val bytes = json.toByteArray(Charsets.UTF_8)
    exchange.responseHeaders.add("Content-Type", "application/json")
    exchange.sendResponseHeaders(status, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
  }

  @Test
  fun `CorrelationAndAuthInterceptor withholds Bearer token on third-party presigned storage hosts`() {
    val firstPartyAuth = AtomicReference<String?>(null)
    val thirdPartyAuth = AtomicReference<String?>(null)

    firstPartyServer.createContext("/api/v1/firstparty") { ex ->
      firstPartyAuth.set(ex.requestHeaders.getFirst("Authorization"))
      respondJson(ex, 200, """{"ok":true}""")
    }
    thirdPartyServer.createContext("/presigned-upload") { ex ->
      thirdPartyAuth.set(ex.requestHeaders.getFirst("Authorization"))
      respondJson(ex, 200, """{"ok":true}""")
    }
    firstPartyServer.start()
    thirdPartyServer.start()

    assertTrue(
      AppConfig.configure(
        baseUrl = "http://127.0.0.1:$firstPartyPort/api",
        environment = BackendEnvironment.LOCAL_DEV,
        allowLoopbackHttp = true,
      ),
    )

    val client = BackendHttpClientFactory.buildOkHttpClient(
      accessTokenProvider = { "secret_jwt_token_value" },
    )

    client.newCall(
      Request.Builder().url("http://127.0.0.1:$firstPartyPort/api/v1/firstparty").build(),
    ).execute().use { res ->
      assertEquals(200, res.code)
    }

    client.newCall(
      Request.Builder().url("http://localhost:$thirdPartyPort/presigned-upload?sig=hmac").build(),
    ).execute().use { res ->
      assertEquals(200, res.code)
    }

    assertEquals("Bearer secret_jwt_token_value", firstPartyAuth.get())
    assertNull(thirdPartyAuth.get())
  }

  @Test
  fun `AI Gateway refreshes expired Bearer token automatically and applies translated recipe steps and ingredients`() = runBlocking {
    val translateAttempts = AtomicInteger(0)
    val refreshInvoked = AtomicBoolean(false)
    val currentToken = AtomicReference("expired_token_1")

    firstPartyServer.createContext("/api/v1/ai-gateway/recipes/translate") { ex ->
      val auth = ex.requestHeaders.getFirst("Authorization")
      val attempt = translateAttempts.incrementAndGet()
      if (auth != "Bearer refreshed_token_2") {
        respondJson(ex, 401, """{"code":"TOKEN_EXPIRED","message":"Expired JWT"}""")
        return@createContext
      }
      assertEquals(2, attempt)
      respondJson(
        ex,
        200,
        """
        {
          "sourceRecipeId": "rec_en_1",
          "targetLanguageCode": "es",
          "translatedTitle": "Sopa de Tomate",
          "translatedSubtitle": "Sopa clásica casera",
          "translatedIngredients": [
            {
              "name": "Tomate Maduro",
              "normalizedKey": "tomato",
              "baseQuantity": 400.0,
              "unit": "g",
              "preparationNote": "picado"
            }
          ],
          "translatedSteps": [
            {
              "stepNumber": 1,
              "title": "Cocinar a fuego lento",
              "instruction": "Cocina los tomates picados durante 15 minutos."
            }
          ]
        }
        """.trimIndent(),
      )
    }
    firstPartyServer.start()

    assertTrue(
      AppConfig.configure(
        baseUrl = "http://127.0.0.1:$firstPartyPort/api",
        environment = BackendEnvironment.LOCAL_DEV,
        allowLoopbackHttp = true,
      ),
    )

    val registry = AiProviderRegistry().apply { setOperatingMode(AiOperatingMode.CONNECTED) }
    val gateway = ZestoryAiModule.createDefaultGateway(
      registry = registry,
      accessTokenProvider = { currentToken.get() },
      onRefreshToken = {
        refreshInvoked.set(true)
        currentToken.set("refreshed_token_2")
        "refreshed_token_2"
      },
    )

    val sampleRecipe = Recipe(
      id = "rec_en_1",
      title = "Tomato Soup",
      subtitle = "Classic homemade soup",
      cuisine = "Mediterranean",
      mealType = MealType.LUNCH,
      cookMinutes = 15,
      prepMinutes = 5,
      defaultServings = 2,
      difficulty = RecipeDifficulty.EASY,
      dietaryTags = listOf(DietaryTag.VEGAN),
      imageRes = 0,
      ingredients = listOf(
        RecipeIngredient(
          id = "ing_1",
          name = "Ripe Tomato",
          normalizedKey = "tomato",
          baseQuantity = 400.0,
          unit = "g",
          category = IngredientCategory.PRODUCE,
          preparationNote = "chopped",
        ),
      ),
      steps = listOf(
        RecipeStep(
          stepNumber = 1,
          title = "Simmer",
          instruction = "Simmer chopped tomatoes for 15 minutes.",
          suggestedTimerSeconds = 900,
        ),
      ),
    )

    val result = gateway.translateRecipe(sampleRecipe, "es")
    assertTrue("Expected Success after 401 refresh, got $result", result is AiResult.Success)
    val translated = (result as AiResult.Success).data
    assertTrue(refreshInvoked.get())
    assertEquals("Sopa de Tomate", translated.translatedTitle)
    assertEquals("Tomate Maduro", translated.translatedIngredients.first().name)
    assertEquals("picado", translated.translatedIngredients.first().preparationNote)
    assertEquals("tomato", translated.translatedIngredients.first().normalizedKey)
    assertEquals(400.0, translated.translatedIngredients.first().baseQuantity ?: 0.0, 0.001)
    assertEquals("Cocina los tomates picados durante 15 minutos.", translated.translatedSteps.first().instruction)
    assertEquals(900, translated.translatedSteps.first().suggestedTimerSeconds)
  }

  @Test
  fun `AI Gateway privacy gate blocks cloud AI calls when consent toggles are off`() = runBlocking {
    val registry = AiProviderRegistry().apply { setOperatingMode(AiOperatingMode.CONNECTED) }
    val gateway = ZestoryAiModule.createDefaultGateway(registry = registry)

    var cloudAllowed = false
    var cameraAllowed = true
    gateway.attachPrivacyGate { capability ->
      when {
        !cloudAllowed -> AiFailure.ProviderUnavailable("Cloud AI consent disabled.")
        capability == AiCapability.FOOD_RECOGNITION && !cameraAllowed ->
          AiFailure.ProviderUnavailable("Camera consent disabled.")
        else -> null
      }
    }

    val blockedCloud = gateway.suggestSubstitutions(
      SubstitutionRequest(
        originalIngredient = "butter",
        requiredQuantity = 30.0,
        unit = "g",
        recipeTitle = "Pasta",
        cookingMethod = "Saute",
        userInventory = emptyList(),
        allergies = emptySet(),
        strictDietaryTags = setOf(DietaryTag.VEGAN),
      ),
    )
    assertTrue(blockedCloud is AiResult.Failure)

    cloudAllowed = true
    cameraAllowed = false
    val blockedCamera = gateway.recognizeFood(
      imageBytes = byteArrayOf(1, 2, 3),
      widthPx = 640,
      heightPx = 480,
      averageLuma = 120.0,
      isOnline = true,
      localeCode = "en",
    )
    assertTrue(blockedCamera is AiResult.Failure)
  }

  @Test
  fun `AdMobConfigProvider enforces debug vs release isolation and prohibits ads in sensitive workflows`() {
    val debugConfig = AdMobConfigProvider(
      context = context,
      isDebugBuild = true,
      buildIdentifiers = AdBuildIdentifiers(
        appId = "ca-app-pub-1234567890123456~1234567890",
        nativeDiscoverId = "ca-app-pub-1234567890123456/1111111111",
        nativeBrowsingId = "ca-app-pub-1234567890123456/2222222222",
        nativeSavedId = "ca-app-pub-1234567890123456/3333333333",
        nativeExploreId = "ca-app-pub-1234567890123456/4444444444",
      ),
    ).currentPolicy
    assertEquals(AdEnvironmentMode.DEVELOPMENT_TEST, debugConfig.environmentMode)
    assertEquals(AdMobConfigProvider.OFFICIAL_TEST_APP_ID, debugConfig.appId)
    assertEquals(
      AdMobConfigProvider.OFFICIAL_TEST_NATIVE_AD_UNIT_ID,
      debugConfig.placementUnitIds[AdPlacement.DISCOVER_FEED],
    )

    val prodMissing = AdMobConfigProvider(
      context = context,
      isDebugBuild = false,
      buildIdentifiers = AdBuildIdentifiers(
        appId = AdMobConfigProvider.OFFICIAL_TEST_APP_ID,
        nativeDiscoverId = AdMobConfigProvider.OFFICIAL_TEST_NATIVE_AD_UNIT_ID,
        nativeBrowsingId = "",
        nativeSavedId = "",
        nativeExploreId = "",
      ),
    ).currentPolicy
    assertEquals(AdEnvironmentMode.PRODUCTION, prodMissing.environmentMode)
    assertTrue(prodMissing.enabledPlacements.isEmpty())
    assertTrue(prodMissing.missingConfigurationWarnings.isNotEmpty())

    assertFalse(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.SCAN, AdPlacement.DISCOVER_FEED))
    assertFalse(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.guidedCooking("rec_1"), AdPlacement.DISCOVER_FEED))
    assertFalse(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.recipeDetail("rec_1"), AdPlacement.DISCOVER_FEED))
    assertFalse(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.ACCOUNT_MANAGEMENT, AdPlacement.DISCOVER_FEED))
    assertFalse(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.CONSENT_MANAGEMENT, AdPlacement.DISCOVER_FEED))
    assertTrue(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.DISCOVER, AdPlacement.DISCOVER_FEED))
  }

  @Test
  fun `Account deletion wipes saved recipes, discovery history, recently viewed, and secrets cleanly`() = runBlocking {
    val householdRepo = HouseholdRepository(
      householdDao = database.householdDao(),
      inventoryV2Dao = database.inventoryV2Dao(),
      shoppingDao = database.shoppingDao(),
      planningDao = database.planningDao(),
      savedRecipeDao = database.savedRecipeDao(),
    )
    val syncBackend = HttpCloudSyncBackendProvider()
    val auditRepo = SecurityAuditRepository(context, database, prefsStore, vault)
    val syncCoord = CloudSyncCoordinator(
      context = context,
      dataManagementDao = database.dataManagementDao(),
      householdDao = database.householdDao(),
      preferencesStore = prefsStore,
      syncBackend = syncBackend,
      credentialVault = vault,
      securityAuditRepository = auditRepo,
    )
    val dataRepo = DataManagementRepository(
      database = database,
      preferencesStore = prefsStore,
      householdRepository = householdRepo,
      syncCoordinator = syncCoord,
      integrityManager = DatabaseIntegrityManager(database),
      migrationManager = GuestToAccountMigrationManager(database, prefsStore, syncCoord),
      backupManager = BackupAndRestoreManager(context, database, prefsStore),
      exportImportManager = DataExportImportManager(context, database, prefsStore),
      credentialVault = vault,
      authBackend = HttpAuthBackendProvider(),
      cloudSyncBackend = syncBackend,
      cloudBackupBackend = HttpCloudBackupBackendProvider(),
      securityAuditRepository = auditRepo,
    )

    database.savedRecipeDao().insertSaved(SavedRecipeEntity(recipeId = "rec_saved_1", savedAtMillis = 1_000L))
    database.recentlyViewedDao().recordView(RecentlyViewedEntity(recipeId = "rec_saved_1", viewedAtMillis = 1_000L))
    database.discoveryDao().upsertSearchHistory(
      SearchHistoryEntity(
        id = "sh_1",
        queryText = "pasta",
        mode = "TEXT",
        resultCount = 4,
        localUserId = "guest",
        searchedAtMillis = 1_000L,
      ),
    )
    database.discoveryDao().upsertDiscoveryFeedback(
      DiscoveryFeedbackEntity(
        id = "fb_1",
        recipeId = "rec_saved_1",
        actionType = "HELPFUL",
        note = "tasty",
        createdAtMillis = 1_000L,
      ),
    )

    val outcome = dataRepo.executeAccountDeletion(reauthVerificationToken = "", clearAllLocalData = true)
    assertTrue(outcome.localDataCleared)
    assertTrue(database.savedRecipeDao().observeSavedRecipeIds().first().isEmpty())
    assertTrue(database.recentlyViewedDao().observeRecentlyViewedIds().first().isEmpty())
    assertTrue(database.discoveryDao().getAllDiscoveryFeedbackOnce().isEmpty())
    assertTrue(database.discoveryDao().observeSearchHistory("guest").first().isEmpty())
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `ScannerViewModel retryCamera clears camera error and CookingTimerController reconciles restored timers`() {
    val testDispatcher = UnconfinedTestDispatcher()
    Dispatchers.setMain(testDispatcher)
    try {
      val sessionRepo = ScannerSessionRepository(database.scannerSessionDao())
      val vm = ScannerViewModel(
        sessionRepository = sessionRepo,
        foodVisionProvider = UnconfiguredFoodVisionProvider(),
        aiGateway = ZestoryAiModule.createDefaultGateway(),
      )
      val collectJob = kotlinx.coroutines.CoroutineScope(testDispatcher).launch {
        vm.uiState.collect {}
      }
      vm.onCameraUnavailable("Camera busy")
      assertEquals("Camera busy", vm.uiState.value.cameraError)
      vm.retryCamera()
      assertNull(vm.uiState.value.cameraError)
      collectJob.cancel()
      sessionRepo.close()
    } finally {
      Dispatchers.resetMain()
    }

    var nowMs = 1_000_000L
    val ctrl = CookingTimerController(
      appContext = context,
      clockMs = { nowMs },
      startBackgroundTicker = false,
    )
    val running = CookingTimer(
      id = "tm_1",
      sessionId = "sess_1",
      label = "Boil water",
      stepNumber = 1,
      remainingSeconds = 120,
      totalSeconds = 300,
      isRunning = true,
      isCompleted = false,
      targetEndEpochMs = nowMs + 120_000L,
    )
    val elapsedWhileAway = CookingTimer(
      id = "tm_done",
      sessionId = "sess_1",
      label = "Toast spices",
      stepNumber = 2,
      remainingSeconds = 30,
      totalSeconds = 60,
      isRunning = true,
      isCompleted = false,
      targetEndEpochMs = nowMs - 5_000L,
    )
    ctrl.restoreTimers(listOf(running, elapsedWhileAway))
    assertEquals(2, ctrl.timers.value.size)
    assertTrue(ctrl.timers.value.first { it.id == "tm_1" }.isRunning)
    assertTrue(ctrl.timers.value.first { it.id == "tm_done" }.isCompleted)

    // Verify duplicate step start guard resumes/reuses active timer instead of duplicating
    val dup = ctrl.startTimer(sessionId = "sess_1", label = "Boil water", durationSeconds = 300, stepNumber = 1)
    assertEquals("tm_1", dup.id)
    assertEquals(2, ctrl.timers.value.size)

    ctrl.cancelTimer("tm_1")
    ctrl.cancelTimer("tm_done")
    assertTrue(ctrl.timers.value.isEmpty())

    // Verify error message sanitizer strips tokens before surfacing UI/log strings
    val sanitized = SensitiveLogSanitizer.sanitizeDetail("Bearer abcdefghijk1234567890 failed", 120)
    assertFalse(sanitized.contains("abcdefghijk1234567890"))
  }
}
