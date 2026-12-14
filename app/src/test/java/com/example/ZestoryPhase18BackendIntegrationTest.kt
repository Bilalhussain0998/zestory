package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.backend.BackendCallResult
import com.example.core.backend.BackendHttpClientFactory
import com.example.core.backend.HttpAuthBackendProvider
import com.example.core.backend.HttpCloudBackupBackendProvider
import com.example.core.backend.HttpCloudSyncBackendProvider
import com.example.core.backend.SyncPushBatchRequestDto
import com.example.core.backup.BackupAndRestoreManager
import com.example.core.backup.DataExportImportManager
import com.example.core.common.AppConfig
import com.example.core.common.BackendEnvironment
import com.example.core.data.DataManagementRepository
import com.example.core.data.DatabaseIntegrityManager
import com.example.core.data.GuestToAccountMigrationManager
import com.example.core.data.HouseholdRepository
import com.example.core.data.SecurityAuditRepository
import com.example.core.database.PreferencesStore
import com.example.core.database.ZestoryDatabase
import com.example.core.model.AllergyOption
import com.example.core.model.BackupMetadata
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.DietaryTag
import com.example.core.model.SyncChangeEntry
import com.example.core.model.SyncChangeOperationType
import com.example.core.model.SyncChangeState
import com.example.core.model.SyncDomain
import com.example.core.security.InMemoryCredentialVault
import com.example.core.sync.CloudSyncCoordinator
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ZestoryPhase18BackendIntegrationTest {

  private lateinit var context: Context
  private lateinit var database: ZestoryDatabase
  private lateinit var prefsStore: PreferencesStore
  private lateinit var vault: InMemoryCredentialVault
  private lateinit var server: HttpServer
  private var serverPort: Int = 0

  @Before
  fun setUp() {
    AppConfig.resetToDefaults()
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    prefsStore = PreferencesStore(context)
    vault = InMemoryCredentialVault()
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    serverPort = server.address.port
  }

  @After
  fun tearDown() {
    runCatching { server.stop(0) }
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
  fun `AppConfig rejects insecure non-loopback http URLs and resets safely`() {
    assertFalse(AppConfig.isBackendConfigured)
    assertEquals(BackendEnvironment.UNCONFIGURED, AppConfig.environment)

    assertFalse(AppConfig.configure("http://api.zestory.example.com/api", BackendEnvironment.PRODUCTION))
    assertFalse(AppConfig.isBackendConfigured)

    assertTrue(AppConfig.configure("https://api.zestory.example.com/api", BackendEnvironment.PRODUCTION))
    assertTrue(AppConfig.isBackendConfigured)
    assertTrue(AppConfig.configure(AppConfig.PRODUCTION_BACKEND_URL, BackendEnvironment.PRODUCTION))
    assertEquals("https://zestory.graphicgrove123659.workers.dev/api/", AppConfig.effectiveBaseUrl)
    assertEquals(BackendEnvironment.PRODUCTION, AppConfig.environment)
    assertEquals(AiOperatingMode.CONNECTED, AiProviderRegistry().operatingMode.value)

    AppConfig.resetToDefaults()
    assertFalse(AppConfig.isBackendConfigured)
    assertEquals("", AppConfig.effectiveBaseUrl)
  }

  @Test
  fun `Auth signup stores Keystore vault tokens and TokenRefreshAuthenticator refreshes on 401`() = runBlocking {
    val refreshCalls = AtomicInteger(0)
    val backupListCalls = AtomicInteger(0)

    server.createContext("/api/v1/auth/signup") { ex ->
      val body = ex.requestBody.bufferedReader().readText()
      assertTrue(body.contains("chef@zestory.test"))
      val now = System.currentTimeMillis()
      respondJson(
        ex,
        201,
        """
        {
          "userId": "usr_18_a",
          "email": "chef@zestory.test",
          "displayName": "Chef A",
          "authMethod": "EMAIL_PASSWORD",
          "emailVerified": false,
          "sessionInfo": {
            "sessionId": "sess_18_1",
            "userId": "usr_18_a",
            "deviceId": "dev_pixel",
            "deviceName": "Pixel",
            "authMethod": "EMAIL_PASSWORD",
            "email": "chef@zestory.test",
            "emailVerified": false,
            "isCurrentDevice": true,
            "createdAtMillis": $now,
            "lastActiveAtMillis": $now,
            "expiresAtMillis": ${now + 3600000},
            "isRevoked": false
          },
          "accessToken": "acc_initial_1",
          "refreshToken": "ref_initial_1"
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/auth/refresh") { ex ->
      refreshCalls.incrementAndGet()
      val now = System.currentTimeMillis()
      respondJson(
        ex,
        200,
        """
        {
          "userId": "usr_18_a",
          "email": "chef@zestory.test",
          "displayName": "Chef A",
          "authMethod": "EMAIL_PASSWORD",
          "emailVerified": false,
          "sessionInfo": {
            "sessionId": "sess_18_2",
            "userId": "usr_18_a",
            "deviceId": "dev_pixel",
            "deviceName": "Pixel",
            "authMethod": "EMAIL_PASSWORD",
            "email": "chef@zestory.test",
            "emailVerified": false,
            "isCurrentDevice": true,
            "createdAtMillis": $now,
            "lastActiveAtMillis": $now,
            "expiresAtMillis": ${now + 3600000},
            "isRevoked": false
          },
          "accessToken": "acc_rotated_2",
          "refreshToken": "ref_rotated_2"
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/backups") { ex ->
      val attempt = backupListCalls.incrementAndGet()
      val authHeader = ex.requestHeaders.getFirst("Authorization")
      if (attempt == 1) {
        assertEquals("Bearer acc_initial_1", authHeader)
        respondJson(ex, 401, """{"code":"TOKEN_EXPIRED","message":"Access token expired."}""")
      } else {
        assertEquals("Bearer acc_rotated_2", authHeader)
        respondJson(ex, 200, "[]")
      }
    }
    server.start()

    assertTrue(
      AppConfig.configure(
        baseUrl = "http://127.0.0.1:$serverPort/api",
        environment = BackendEnvironment.LOCAL_DEV,
        allowLoopbackHttp = true,
      ),
    )

    lateinit var repo: DataManagementRepository
    val authBackend = HttpAuthBackendProvider { BackendHttpClientFactory.createServiceOrNull() }
    val syncBackend = HttpCloudSyncBackendProvider()
    val backupBackend = HttpCloudBackupBackendProvider {
      BackendHttpClientFactory.createServiceOrNull(
        accessTokenProvider = { runBlocking { repo.getActiveAccessToken() } },
        onRefreshToken = { runBlocking { repo.refreshActiveSessionAndGetToken() } },
      )
    }

    val householdRepo = HouseholdRepository(
      householdDao = database.householdDao(),
      inventoryV2Dao = database.inventoryV2Dao(),
      shoppingDao = database.shoppingDao(),
      planningDao = database.planningDao(),
      savedRecipeDao = database.savedRecipeDao(),
    )
    val auditRepo = SecurityAuditRepository(context, database, prefsStore, vault)
    val syncCoordinator = CloudSyncCoordinator(context, database.dataManagementDao(), database.householdDao(), prefsStore, syncBackend, vault, auditRepo)
    repo = DataManagementRepository(
      database = database,
      preferencesStore = prefsStore,
      householdRepository = householdRepo,
      syncCoordinator = syncCoordinator,
      integrityManager = DatabaseIntegrityManager(database),
      migrationManager = GuestToAccountMigrationManager(database, prefsStore, syncCoordinator),
      backupManager = BackupAndRestoreManager(context, database, prefsStore),
      exportImportManager = DataExportImportManager(context, database, prefsStore),
      credentialVault = vault,
      authBackend = authBackend,
      cloudSyncBackend = syncBackend,
      cloudBackupBackend = backupBackend,
      securityAuditRepository = auditRepo,
    )

    val signUpRes = repo.signUpWithEmail("chef@zestory.test", "StrongPass123", "Chef A")
    assertTrue(signUpRes is BackendCallResult.Success)
    assertEquals("acc_initial_1", repo.getActiveAccessToken())

    // Trigger protected call with expired token -> OkHttp Authenticator refreshes & retries seamlessly
    val backupsRes = backupBackend.listRemoteBackups("acc_initial_1")
    assertTrue(backupsRes is BackendCallResult.Success)
    assertEquals(1, refreshCalls.get())
    assertEquals(2, backupListCalls.get())
    assertEquals("acc_rotated_2", repo.getActiveAccessToken())
  }

  @Test
  fun `CloudSyncBackend and CloudBackupBackend execute HTTP contracts and stay unconfigured offline`() = runBlocking {
    val unconfiguredSync = HttpCloudSyncBackendProvider()
    assertFalse(unconfiguredSync.isConfigured)
    val offlinePush = unconfiguredSync.pushBatch(
      "tok",
      SyncPushBatchRequestDto("k1", "d1", null, emptyList(), emptyList()),
    )
    assertTrue(offlinePush is BackendCallResult.Unconfigured)

    val payloadBytes = "{\"snapshot\":\"encrypted\"}".toByteArray(Charsets.UTF_8)
    val sha = MessageDigest.getInstance("SHA-256").digest(payloadBytes).joinToString("") { "%02x".format(it) }

    server.createContext("/api/v1/sync/push") { ex ->
      assertNotNull(ex.requestHeaders.getFirst("X-Correlation-Id"))
      assertEquals("Bearer tok_sync", ex.requestHeaders.getFirst("Authorization"))
      respondJson(
        ex,
        201,
        """
        {
          "acceptedOperationIds": ["op_1"],
          "acceptedTombstoneIds": [],
          "serverTimestampMillis": 1700000100000,
          "conflicts": [],
          "nextCursorToken": "12"
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/sync/pull") { ex ->
      respondJson(
        ex,
        200,
        """
        {
          "domain": "INVENTORY",
          "nextCursorToken": "12",
          "hasMore": false,
          "changedEntitiesJson": ["{\"entityId\":\"inv_1\"}"],
          "tombstones": [],
          "conflicts": [],
          "serverTimestampMillis": 1700000100000
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/backups/upload-target") { ex ->
      respondJson(
        ex,
        201,
        """
        {
          "backupId": "bk_cloud_1",
          "uploadUrl": "v1/backups/upload/bk_cloud_1?sig=test_sig",
          "storageObjectKey": "backups/usr_1/bk_cloud_1.json",
          "expiresAtMillis": ${System.currentTimeMillis() + 60000}
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/backups/upload/bk_cloud_1") { ex ->
      assertEquals("PUT", ex.requestMethod)
      assertEquals(sha, ex.requestHeaders.getFirst("X-Checksum-Sha256"))
      val uploaded = ex.requestBody.readBytes()
      assertEquals(payloadBytes.size, uploaded.size)
      respondJson(
        ex,
        200,
        """
        {
          "backupId": "bk_cloud_1",
          "fileName": "bk.zestory.json",
          "uriOrPath": "backups/usr_1/bk_cloud_1.json",
          "schemaVersion": 15,
          "createdAtMillis": ${System.currentTimeMillis()},
          "recordCounts": {"inventory": 4},
          "checksumSha256": "$sha",
          "isEncrypted": true,
          "backupLocationType": "Cloud Storage",
          "isVerified": true
        }
        """.trimIndent(),
      )
    }
    server.start()

    assertTrue(AppConfig.configure("http://127.0.0.1:$serverPort/api", BackendEnvironment.LOCAL_DEV, allowLoopbackHttp = true))

    val pushRes = unconfiguredSync.pushBatch(
      "tok_sync",
      SyncPushBatchRequestDto(
        idempotencyKey = "idem_1",
        deviceId = "dev_1",
        workspaceId = null,
        changes = listOf(
          SyncChangeEntry(
            operationId = "op_1",
            domain = SyncDomain.INVENTORY,
            entityId = "inv_1",
            operationType = SyncChangeOperationType.UPSERT,
            version = 1L,
            updatedAtMillis = 1700000000000L,
            deviceId = "dev_1",
            payloadDigest = "sha_1",
            state = SyncChangeState.PENDING,
          ),
        ),
        tombstones = emptyList(),
      ),
    )
    assertTrue(pushRes is BackendCallResult.Success)
    assertEquals(listOf("op_1"), (pushRes as BackendCallResult.Success).data.acceptedOperationIds)

    val pullRes = unconfiguredSync.pullDelta("tok_sync", SyncDomain.INVENTORY, null, "0", 25)
    assertTrue(pullRes is BackendCallResult.Success)
    assertEquals("12", (pullRes as BackendCallResult.Success).data.nextCursorToken)

    val backupProvider = HttpCloudBackupBackendProvider()
    val targetRes = backupProvider.requestSignedUploadTarget(
      "tok_sync",
      BackupMetadata("bk_cloud_1", "bk.zestory.json", "local", 15, 1700000000000L, mapOf("inventory" to 4), sha, true, "Cloud Storage", false),
    )
    assertTrue(targetRes is BackendCallResult.Success)
    val uploadedRes = backupProvider.uploadEncryptedSnapshot((targetRes as BackendCallResult.Success).data, payloadBytes, sha)
    assertTrue(uploadedRes is BackendCallResult.Success)
    assertTrue((uploadedRes as BackendCallResult.Success).data.isVerified)
  }

  @Test
  fun `Connected AiGateway handles live Nemotron, server NOT_CONFIGURED, and blocks unsafe allergens`() = runBlocking {
    server.createContext("/api/v1/ai-gateway/vision/recognize") { ex ->
      val body = ex.requestBody.bufferedReader().readText()
      assertTrue(body.contains("imageBase64"))
      respondJson(
        ex,
        200,
        """
        {
          "status": "OK",
          "detections": [
            {
              "detectionId": "det_live_1",
              "candidateFoodNames": ["Heirloom Tomato", "Roma Tomato"],
              "normalizedIdentity": "tomato",
              "confidenceClassification": "HIGH",
              "explanation": "Distinct ripe red tomato identified.",
              "confirmationRequired": false
            }
          ]
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/ai-gateway/recipes/generate") { ex ->
      respondJson(
        ex,
        200,
        """
        {
          "id": "rec_unsafe_1",
          "title": "Sesame Noodles",
          "subtitle": "Quick dish",
          "servingCount": 2,
          "prepMinutes": 5,
          "cookMinutes": 10,
          "difficulty": "EASY",
          "mealType": "DINNER",
          "cuisine": "Asian",
          "dietaryTags": [],
          "ingredients": [
            {"name": "Toasted Sesame Oil", "normalizedKey": "sesame oil", "quantity": 15.0, "unit": "ml"},
            {"name": "Noodles", "normalizedKey": "pasta", "quantity": 200.0, "unit": "g"}
          ],
          "steps": [{"stepNumber": 1, "instruction": "Toss cooked noodles with sesame oil."}],
          "safetyDisclaimer": "Check labels."
        }
        """.trimIndent(),
      )
    }

    server.createContext("/api/v1/ai-gateway/recipes/substitute") { ex ->
      respondJson(
        ex,
        200,
        """
        {
          "status": "NOT_CONFIGURED",
          "providerId": "ernie-5-5",
          "message": "ERNIE_API_KEY is missing on backend."
        }
        """.trimIndent(),
      )
    }
    server.start()

    assertTrue(AppConfig.configure("http://127.0.0.1:$serverPort/api", BackendEnvironment.LOCAL_DEV, allowLoopbackHttp = true))
    val registry = AiProviderRegistry()
    registry.setOperatingMode(AiOperatingMode.CONNECTED)
    assertEquals(AiOperatingMode.CONNECTED, registry.operatingMode.value)
    val gateway = ZestoryAiModule.createDefaultGateway(registry, accessTokenProvider = { "tok_ai" })

    // 1. Live Nemotron Vision path
    val visRes = gateway.recognizeFood(
      imageBytes = ByteArray(128) { 42 },
      widthPx = 640,
      heightPx = 480,
      averageLuma = 120.0,
      isOnline = true,
      localeCode = "en-US",
    )
    assertTrue(visRes is AiResult.Success)
    val visOk = visRes as AiResult.Success
    assertEquals(AiProvenance.REAL_PROVIDER, visOk.provenance)
    assertEquals("tomato", visOk.data.items.first().normalizedIdentity)
    assertNull(visOk.data.items.first().boundingBox)

    // 2. Local Safety Engine blocks sesame derivative even if backend response included it
    val genRes = gateway.generateRecipe(
      RecipeGenerationRequest(
        mode = RecipeGenerationMode.USE_WHAT_I_HAVE,
        availableIngredients = listOf("Noodles", "Garlic"),
        allergies = setOf(AllergyOption.SESAME),
        strictDietaryTags = setOf(DietaryTag.VEGAN),
        languageCode = "en",
      ),
    )
    assertTrue(genRes is AiResult.Failure)
    assertTrue((genRes as AiResult.Failure).failure is AiFailure.SafetyBlocked)

    // 3. Server NOT_CONFIGURED propagates honestly as AiFailure.NotConfigured
    val subRes = gateway.suggestSubstitutions(
      SubstitutionRequest(
        originalIngredient = "Butter",
        requiredQuantity = 30.0,
        unit = "g",
        recipeTitle = "Toast",
        cookingMethod = "Sauteing",
        userInventory = listOf("Olive Oil", "Bread"),
        allergies = emptySet(),
        strictDietaryTags = emptySet(),
      ),
    )
    assertTrue(subRes is AiResult.Failure)
    assertTrue((subRes as AiResult.Failure).failure is AiFailure.NotConfigured)
  }
}
