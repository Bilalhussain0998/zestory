package com.example

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.providers.BackendErrorClassifier
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResponseParser
import com.example.core.ai.validation.AiResult
import com.example.core.common.AppConfig
import com.example.core.common.BackendEnvironment
import com.example.core.data.RecipeRepository
import com.example.core.data.ScannerSessionRepository
import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.RecentlyViewedDao
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.IngredientCategory
import com.example.core.model.RecipeFilter
import com.example.core.network.IngredientIdentityResolver
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ZestoryScannerAndMatchingTest {

  private class StubSavedDao : SavedRecipeDao {
    override fun observeSavedRecipeIds(): Flow<List<String>> = flowOf(emptyList())
    override fun observeIsSaved(recipeId: String): Flow<Boolean> = flowOf(false)
    override suspend fun insertSaved(entity: SavedRecipeEntity) {}
    override suspend fun deleteSaved(recipeId: String) {}
    override fun observeCollections(): Flow<List<RecipeCollectionEntity>> = flowOf(emptyList())
    override fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>> = flowOf(emptyList())
    override suspend fun insertCollection(entity: RecipeCollectionEntity) {}
    override suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long) {}
    override suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long) {}
    override suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long) {}
    override suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity? = null
    override suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef> = emptyList()
    override suspend fun deleteCollection(collectionId: String) {}
    override suspend fun clearCollectionRefs(collectionId: String) {}
    override suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef) {}
    override suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {}
  }

  private class StubRecentDao : RecentlyViewedDao {
    override fun observeRecentlyViewedIds(): Flow<List<String>> = flowOf(emptyList())
    override suspend fun recordView(entity: RecentlyViewedEntity) {}
    override suspend fun clearHistory() {}
  }

  @Test
  fun `vision parser strips think tags, supports alternate ingredient keys, and respects omitted confidence`() {
    val fencedReasoningPayload = """
      <think>Analyzing food items on cutting board...</think>
      ```json
      {
        "ingredients": [
          {"name": "Fresh Baby Spinach", "confidence": 0.91},
          {"displayName": "Red Onion", "confidence": 0.62},
          {"label": "Avocado"}
        ]
      }
      ```
    """.trimIndent()

    val res = AiResponseParser.parseVisionCandidatesJson(fencedReasoningPayload)
    assertTrue(res is AiResult.Success)
    val items = (res as AiResult.Success).data
    assertEquals(3, items.size)

    assertEquals("Fresh Baby Spinach", items[0].candidateFoodNames.first())
    assertEquals("spinach", items[0].normalizedIdentity)
    assertEquals(ConfidenceTier.HIGH, items[0].confidenceTier)
    assertEquals(false, items[0].confirmationRequired)

    assertEquals("Red Onion", items[1].candidateFoodNames.first())
    assertEquals("onion", items[1].normalizedIdentity)
    assertEquals(ConfidenceTier.NEEDS_CONFIRMATION, items[1].confidenceTier)
    assertEquals(true, items[1].confirmationRequired)

    assertEquals("Avocado", items[2].candidateFoodNames.first())
    assertEquals("avocado", items[2].normalizedIdentity)
    assertNull(items[2].confidenceTier)
    assertEquals(true, items[2].confirmationRequired)
  }

  @Test
  fun `ingredient normalization unifies plural, color, and multilingual terms while protecting distinct compounds`() {
    assertEquals("egg", IngredientIdentityResolver.normalizeKey("Eggs"))
    assertEquals("onion", IngredientIdentityResolver.normalizeKey("Red Onion"))
    assertEquals("spinach", IngredientIdentityResolver.normalizeKey("Fresh Baby Spinach"))
    assertEquals("bell pepper", IngredientIdentityResolver.normalizeKey("Red Bell Pepper"))
    assertEquals("potato", IngredientIdentityResolver.normalizeKey("Aloo"))
    assertEquals("tomato", IngredientIdentityResolver.normalizeKey("Tamatar"))
    assertEquals("garlic", IngredientIdentityResolver.normalizeKey("Garlic Cloves"))

    // Protected phrases remain distinct
    assertEquals("almond milk", IngredientIntelligenceEngine.canonicalKey("Fresh Almond Milk"))
    assertEquals("peanut butter", IngredientIntelligenceEngine.canonicalKey("Peanut Butter"))
    assertEquals("olive oil", IngredientIntelligenceEngine.canonicalKey("Extra Virgin Olive Oil"))
  }

  @Test
  fun `recipe matching engine matches scanned plural and descriptive ingredient variants cleanly`() {
    val repo = RecipeRepository(StubSavedDao(), StubRecentDao())
    val session = ScannerSessionRepository()
    session.addManualIngredient("Eggs")
    session.addManualIngredient("Fresh Baby Spinach")
    session.addManualIngredient("Butter")
    session.addManualIngredient("Feta Cheese")

    val matches = repo.matchAndFilterRecipes(
      availableIngredients = session.ingredients.value,
      filter = RecipeFilter(),
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
    )

    val omelette = matches.first { it.recipe.id == "rec_spinach_feta_omelette" }
    assertEquals(4, omelette.requiredCount)
    assertEquals(4, omelette.availableRequiredCount)
    assertEquals(100, omelette.availabilityPercent)

    // Bilingual / synonym detection also matches catalog recipes
    val pastaMatches = repo.matchAndFilterRecipes(
      availableIngredients = listOf(
        DetectedIngredient(
          id = "d_tamatar",
          normalizedKey = "tomato",
          displayName = "Tamatar",
          category = IngredientCategory.PRODUCE,
          confidence = 0.9f,
          confidenceTier = ConfidenceTier.HIGH,
          source = DetectionSource.CAMERA_VISION,
          isSelected = true,
        ),
        DetectedIngredient(
          id = "d_spag",
          normalizedKey = "spaghetti",
          displayName = "Spaghetti",
          category = IngredientCategory.PANTRY,
          confidence = 0.9f,
          confidenceTier = ConfidenceTier.HIGH,
          source = DetectionSource.CAMERA_VISION,
          isSelected = true,
        ),
      ),
      filter = RecipeFilter(),
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
    )
    val pasta = pastaMatches.first { it.recipe.id == "rec_garlic_basil_pasta" }
    assertTrue(pasta.availableIngredients.any { it.normalizedKey == "tomato" })
    assertTrue(pasta.availableIngredients.any { it.normalizedKey == "pasta" })
  }

  @Test
  fun `BackendErrorClassifier extracts OpenRouter gateway JSON error details and Connected gateway handles 502`() = runBlocking {
    val errorBody = """{"code":"AI_RACE_FAILED","message":"All OpenRouter models returned 404"}"""
      .toResponseBody("application/json".toMediaType())
    val failure = BackendErrorClassifier.classify(
      HttpException(Response.error<Any>(502, errorBody)),
    )
    assertTrue(failure is AiFailure.BackendUnavailable)
    assertTrue(failure.message.contains("AI_RACE_FAILED"))
    assertTrue(failure.message.contains("502"))

    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    try {
      server.createContext("/api/v1/ai-gateway/vision/recognize") { ex: HttpExchange ->
        val bytes = """{"code":"AI_RACE_FAILED","message":"No valid vision endpoint"}""".toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(502, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
      }
      server.start()
      AppConfig.configure(
        baseUrl = "http://127.0.0.1:${server.address.port}/api",
        environment = BackendEnvironment.LOCAL_DEV,
        allowLoopbackHttp = true,
      )
      val registry = AiProviderRegistry(initialMode = AiOperatingMode.CONNECTED)
      val gateway = ZestoryAiModule.createDefaultGateway(registry)
      val visRes = gateway.recognizeFood(
        imageBytes = ByteArray(128) { 7 },
        widthPx = 320,
        heightPx = 240,
        averageLuma = 120.0,
        isOnline = true,
        localeCode = "en-US",
      )
      assertTrue(visRes is AiResult.Failure)
      val f = (visRes as AiResult.Failure).failure
      assertTrue(f is AiFailure.BackendUnavailable)
      assertTrue(f.message.contains("AI_RACE_FAILED"))
    } finally {
      runCatching { server.stop(0) }
      AppConfig.resetToDefaults()
    }
  }
}
