package com.example.core.network

import com.example.core.common.AppConfig
import com.example.core.model.AllergyOption
import com.example.core.model.BoundingBox
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.DietaryTag
import com.example.core.model.FreshnessObservation
import com.example.core.model.IngredientCategory
import com.example.core.model.PackagedFoodInfo
import com.example.core.model.Recipe
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Backend API Gateway contract for Zestory NestJS + PostgreSQL backend.
 * Private AI provider keys (NVIDIA Nemotron, ERNIE 5.5) are strictly kept server-side.
 */
interface ZestoryApiGateway {
  @POST("v1/vision/analyze-frame")
  suspend fun analyzeFoodFrame(@Body request: VisionFrameRequest): VisionFrameResponse

  @POST("v1/recipes/generate-alternative")
  suspend fun generateRecipeAlternative(@Body request: RecipeAlternativeRequest): RecipeAlternativeResponse

  @POST("v1/recipes/translate")
  suspend fun translateRecipe(@Body request: RecipeTranslationRequest): RecipeTranslationResponse
}

data class VisionFrameRequest(
  val imageBase64: String,
  val localeCode: String,
  val includePackagedLabelExtraction: Boolean = true,
)

data class VisionFrameResponse(
  val detections: List<VisionIngredientCandidate>,
  val modelProvider: String,
)

data class VisionIngredientCandidate(
  val candidateName: String,
  val confidence: Float,
  val possibleMatches: List<String>,
  val freshnessHint: String?,
  val packagedProductName: String?,
  val extractedLabelIngredients: List<String>,
)

data class RecipeAlternativeRequest(
  val recipeId: String,
  val availableIngredients: List<String>,
  val allergies: List<String>,
  val strictDietaryTags: List<String>,
  val targetLanguage: String,
)

data class RecipeAlternativeResponse(
  val title: String,
  val instructions: List<String>,
  val substitutions: List<String>,
  val safetyDisclaimer: String,
)

data class RecipeTranslationRequest(
  val recipeId: String,
  val targetLanguageCode: String,
)

data class RecipeTranslationResponse(
  val translatedTitle: String,
  val translatedInstructions: List<String>,
  val preservedOriginalTerms: Map<String, String>,
)

sealed interface ProviderResult<out T> {
  data class Success<T>(val value: T) : ProviderResult<T>
  data class NotConfigured(val message: String) : ProviderResult<Nothing>
  data class NetworkError(val message: String) : ProviderResult<Nothing>
}

/**
 * 1. Object Detection & Tracking Engine interface.
 * Bounding boxes and tracking IDs originate strictly from a detector that supports coordinates
 * (e.g., on-device detector), never assumed from NVIDIA Nemotron vision text responses.
 */
interface ObjectDetectionEngine {
  suspend fun detectTrackableRegions(frameWidth: Int, frameHeight: Int): List<TrackedRegion>
}

data class TrackedRegion(
  val trackingId: String,
  val boundingBox: BoundingBox,
  val isLowLight: Boolean = false,
)

/**
 * 2. Food Recognition & Visual Understanding Provider (NVIDIA Nemotron adapter).
 */
interface FoodVisionProvider {
  val providerName: String
  suspend fun recognizeFood(imageBase64: String, localeCode: String): ProviderResult<List<VisionIngredientCandidate>>
}

/**
 * 3. Ingredient Identity Resolution & Normalization.
 */
object IngredientIdentityResolver {
  private val synonyms = mapOf(
    "roma tomato" to "tomato",
    "cherry tomatoes" to "tomato",
    "heirloom tomato" to "tomato",
    "tomatoes" to "tomato",
    "scallion" to "green onion",
    "spring onion" to "green onion",
    "garlic clove" to "garlic",
    "garlic cloves" to "garlic",
    "extra virgin olive oil" to "olive oil",
    "evoo" to "olive oil",
    "lemons" to "lemon",
    "lime juice" to "lime",
    "avocados" to "avocado",
    "salmon fillet" to "salmon",
    "chicken breast" to "chicken",
    "garbanzo beans" to "chickpeas",
    "chickpea" to "chickpeas",
    "greek yogurt" to "yogurt",
    "bell peppers" to "bell pepper",
  )

  fun normalizeKey(rawName: String): String {
    val cleaned = rawName.trim().lowercase().replace(Regex("\\s+"), " ")
    return synonyms[cleaned] ?: cleaned.removeSuffix("s").takeIf {
      cleaned.length > 4 && cleaned.endsWith("s") && !cleaned.endsWith("ss") && cleaned != "chickpeas" && cleaned != "couscous" && cleaned != "asparagus"
    } ?: cleaned
  }

  fun inferCategory(name: String): IngredientCategory {
    val key = normalizeKey(name)
    return when {
      key in listOf("tomato", "avocado", "lemon", "garlic", "basil", "asparagus", "spinach", "onion", "cucumber", "parsley", "mint", "bell pepper", "mixed berries", "blueberry", "strawberry") -> IngredientCategory.PRODUCE
      key in listOf("salmon", "chicken", "egg", "eggs", "shrimp", "tofu") -> IngredientCategory.MEAT_SEAFOOD
      key in listOf("milk", "butter", "cheese", "feta", "parmesan", "yogurt") -> IngredientCategory.DAIRY
      key in listOf("olive oil", "quinoa", "chickpeas", "tahini", "pasta", "rice", "flour", "sugar", "honey", "salt", "black pepper", "soy sauce") -> IngredientCategory.PANTRY
      key in listOf("bread", "sourdough", "pita", "pie crust") -> IngredientCategory.BAKERY
      else -> IngredientCategory.OTHER
    }
  }

  fun detectAllergyConflicts(recipe: Recipe, allergies: Set<AllergyOption>): List<String> {
    if (allergies.isEmpty()) return emptyList()
    val warnings = mutableListOf<String>()
    for (allergy in allergies) {
      val matchedIngredient = recipe.ingredients.firstOrNull { ingredient ->
        val lowered = ingredient.name.lowercase()
        val key = ingredient.normalizedKey.lowercase()
        allergy.derivatives.any { deriv -> lowered.contains(deriv) || key.contains(deriv) } ||
          ingredient.allergenTags.any { tag -> tag.equals(allergy.name, ignoreCase = true) }
      }
      if (matchedIngredient != null) {
        warnings.add("Contains ${matchedIngredient.name} (${allergy.label} risk)")
      }
    }
    return warnings
  }
}

/**
 * 4. Recipe Intelligence Provider (ERNIE 5.5 adapter).
 */
interface RecipeIntelligenceProvider {
  val providerName: String
  suspend fun generateAlternative(
    recipe: Recipe,
    availableIngredients: List<String>,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    languageCode: String,
  ): ProviderResult<RecipeAlternativeResponse>
}

class UnconfiguredFoodVisionProvider : FoodVisionProvider {
  override val providerName: String = "NVIDIA Nemotron (Awaiting Backend Gateway)"

  override suspend fun recognizeFood(
    imageBase64: String,
    localeCode: String,
  ): ProviderResult<List<VisionIngredientCandidate>> {
    if (!AppConfig.isBackendConfigured) {
      return ProviderResult.NotConfigured(
        "Live AI food recognition requires backend API gateway & Nemotron credentials. Use Manual Entry or Demo Sample Mode.",
      )
    }
    return ProviderResult.NetworkError("Backend gateway unreachable.")
  }
}

class UnconfiguredRecipeIntelligenceProvider : RecipeIntelligenceProvider {
  override val providerName: String = "ERNIE 5.5 (Awaiting Backend Gateway)"

  override suspend fun generateAlternative(
    recipe: Recipe,
    availableIngredients: List<String>,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    languageCode: String,
  ): ProviderResult<RecipeAlternativeResponse> {
    return ProviderResult.NotConfigured(
      "AI recipe customization (ERNIE 5.5) requires a configured backend gateway. Standard catalog recipes and serving scaling remain fully available offline.",
    )
  }
}

class HttpFoodVisionProvider(
  private val gatewayProvider: () -> com.example.core.ai.providers.ZestoryBackendGatewayApi? = {
    com.example.core.ai.providers.BackendGatewayClientFactory().createOrNull()
  },
) : FoodVisionProvider {
  override val providerName: String
    get() = "NVIDIA Nemotron Vision (${AppConfig.environment.label})"

  override suspend fun recognizeFood(
    imageBase64: String,
    localeCode: String,
  ): ProviderResult<List<VisionIngredientCandidate>> {
    val api = gatewayProvider() ?: return UnconfiguredFoodVisionProvider().recognizeFood(imageBase64, localeCode)
    return try {
      val digest = "vis_${imageBase64.hashCode().toString(16)}_${System.currentTimeMillis()}"
      val response = api.recognizeFood(
        requestId = digest,
        body = mapOf(
          "frameDigest" to digest,
          "localeCode" to localeCode,
          "includePackagedLabelExtraction" to true,
          "mimeType" to "image/jpeg",
          "imageBase64" to imageBase64,
        ),
      )
      if ((response["status"] as? String)?.equals("NOT_CONFIGURED", ignoreCase = true) == true) {
        return ProviderResult.NotConfigured(
          (response["message"] as? String) ?: "NVIDIA Nemotron Vision API key is not configured on backend server.",
        )
      }
      @Suppress("UNCHECKED_CAST")
      val rawItems = (response["detections"] as? List<Map<String, Any?>>)
        ?: (response["items"] as? List<Map<String, Any?>>)
        ?: emptyList()
      val mapped = rawItems.mapNotNull { item ->
        val candidateNames = (item["candidateFoodNames"] as? List<*>)?.mapNotNull { it as? String }?.filter { it.isNotBlank() }
          ?: emptyList()
        val name = (item["normalizedIdentity"] as? String)?.takeIf { it.isNotBlank() }
          ?: candidateNames.firstOrNull()
          ?: (item["displayName"] as? String)
          ?: (item["candidateName"] as? String)
          ?: return@mapNotNull null
        val confNum = (item["confidence"] as? Number)?.toFloat()
        val confidence = confNum?.coerceIn(0f, 1f) ?: when ((item["confidenceClassification"] as? String)?.uppercase()) {
          "HIGH" -> 0.90f
          "NEEDS_CONFIRMATION" -> 0.65f
          "UNCERTAIN" -> 0.40f
          else -> 0.55f
        }
        val matches = candidateNames.ifEmpty {
          (item["possibleMatches"] as? List<*>)?.mapNotNull { it as? String } ?: listOf(name)
        }
        val labelIngredients = (item["extractedLabelIngredients"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        VisionIngredientCandidate(
          candidateName = name,
          confidence = confidence,
          possibleMatches = matches,
          freshnessHint = (item["freshnessHint"] as? String) ?: (item["explanation"] as? String),
          packagedProductName = item["packagedProductName"] as? String,
          extractedLabelIngredients = labelIngredients,
        )
      }
      ProviderResult.Success(mapped)
    } catch (t: Throwable) {
      ProviderResult.NetworkError("Food vision gateway request failed: ${t.localizedMessage ?: "network error"}")
    }
  }
}

class HttpRecipeIntelligenceProvider(
  private val gatewayProvider: () -> com.example.core.ai.providers.ZestoryBackendGatewayApi? = {
    com.example.core.ai.providers.BackendGatewayClientFactory().createOrNull()
  },
) : RecipeIntelligenceProvider {
  override val providerName: String
    get() = "Zestory Multi-Model AI (${AppConfig.environment.label})"

  override suspend fun generateAlternative(
    recipe: Recipe,
    availableIngredients: List<String>,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    languageCode: String,
  ): ProviderResult<RecipeAlternativeResponse> {
    val api = gatewayProvider() ?: return UnconfiguredRecipeIntelligenceProvider().generateAlternative(
      recipe, availableIngredients, allergies, strictDietaryTags, languageCode,
    )
    return try {
      val response = api.generateRecipe(
        requestId = "alt_${recipe.id}_${System.currentTimeMillis()}",
        body = mapOf(
          "mode" to "REGENERATE_OR_IMPROVE",
          "availableIngredients" to availableIngredients.ifEmpty { recipe.ingredients.map { it.name } },
          "cuisine" to recipe.cuisine,
          "mealType" to recipe.mealType.name,
          "maxCookingMinutes" to (recipe.prepMinutes + recipe.cookMinutes).coerceAtLeast(15),
          "servingCount" to recipe.defaultServings,
          "allergies" to allergies.map { it.name },
          "strictDietaryTags" to strictDietaryTags.map { it.name },
          "requestedDishName" to recipe.title,
          "languageCode" to languageCode,
        ),
      )
      if ((response["status"] as? String)?.equals("NOT_CONFIGURED", ignoreCase = true) == true) {
        return ProviderResult.NotConfigured(
          (response["message"] as? String) ?: "OpenRouter credentials are not configured on the backend server.",
        )
      }
      val title = (response["title"] as? String)?.ifBlank { recipe.title } ?: recipe.title
      val stepsRaw = (response["steps"] as? List<*>) ?: emptyList<Any>()
      val instructions = stepsRaw.mapNotNull { entry ->
        when (entry) {
          is String -> entry.takeIf { it.isNotBlank() }
          is Map<*, *> -> (entry["instruction"] as? String)?.takeIf { it.isNotBlank() }
          else -> null
        }
      }
      val substitutions = ((response["substitutions"] as? List<*>) ?: emptyList<Any>()).mapNotNull { it as? String }
      val winningModel = (response["modelProvider"] as? String)?.takeIf { it.isNotBlank() }
        ?: "Fastest OpenRouter Model"
      val disclaimer = (response["safetyDisclaimer"] as? String)
        ?: "AI-adapted recipe via $winningModel. Always verify allergens and internal cooking temperatures."
      ProviderResult.Success(
        RecipeAlternativeResponse(
          title = title,
          instructions = instructions.ifEmpty { recipe.steps.map { it.instruction } },
          substitutions = substitutions,
          safetyDisclaimer = disclaimer,
        ),
      )
    } catch (t: Throwable) {
      ProviderResult.NetworkError("Recipe gateway request failed: ${t.localizedMessage ?: "network error"}")
    }
  }
}

/**
 * Clearly labelled Demo Sample detections used ONLY when the user explicitly activates
 * Development / Demo Sample Mode in the Scanner. Never misrepresented as real AI recognition.
 */
object DemoScannerSampleCatalog {
  fun createSampleDetections(): List<DetectedIngredient> = listOf(
    DetectedIngredient(
      id = "demo_tomato",
      normalizedKey = "tomato",
      displayName = "Heirloom Tomato",
      category = IngredientCategory.PRODUCE,
      confidence = 0.94f,
      confidenceTier = ConfidenceTier.HIGH,
      freshness = FreshnessObservation.FRESH_LOOKING,
      source = DetectionSource.DEMO_SAMPLE,
      isSelected = true,
      boundingBoxNormalized = BoundingBox(0.14f, 0.24f, 0.44f, 0.48f),
    ),
    DetectedIngredient(
      id = "demo_avocado",
      normalizedKey = "avocado",
      displayName = "Avocado",
      category = IngredientCategory.PRODUCE,
      confidence = 0.91f,
      confidenceTier = ConfidenceTier.HIGH,
      freshness = FreshnessObservation.FRESH_LOOKING,
      source = DetectionSource.DEMO_SAMPLE,
      isSelected = true,
      boundingBoxNormalized = BoundingBox(0.54f, 0.28f, 0.85f, 0.52f),
    ),
    DetectedIngredient(
      id = "demo_lemon",
      normalizedKey = "lemon",
      displayName = "Lemon",
      category = IngredientCategory.PRODUCE,
      confidence = 0.88f,
      confidenceTier = ConfidenceTier.HIGH,
      freshness = FreshnessObservation.FRESH_LOOKING,
      source = DetectionSource.DEMO_SAMPLE,
      isSelected = true,
      boundingBoxNormalized = BoundingBox(0.26f, 0.54f, 0.52f, 0.72f),
    ),
    DetectedIngredient(
      id = "demo_herb_uncertain",
      normalizedKey = "basil",
      displayName = "Fresh Herb (Basil / Parsley?)",
      category = IngredientCategory.PRODUCE,
      confidence = 0.63f,
      confidenceTier = ConfidenceTier.NEEDS_CONFIRMATION,
      possibleMatches = listOf("Fresh Basil", "Flat-Leaf Parsley", "Cilantro"),
      freshness = FreshnessObservation.FRESH_LOOKING,
      source = DetectionSource.DEMO_SAMPLE,
      isSelected = false,
      boundingBoxNormalized = BoundingBox(0.54f, 0.52f, 0.84f, 0.72f),
    ),
    DetectedIngredient(
      id = "demo_overlapping_garlic",
      normalizedKey = "garlic",
      displayName = "Partially Visible Bulb",
      category = IngredientCategory.PRODUCE,
      confidence = 0.44f,
      confidenceTier = ConfidenceTier.UNCERTAIN,
      possibleMatches = listOf("Garlic", "Shallot", "White Onion"),
      freshness = FreshnessObservation.UNABLE_TO_ASSESS,
      source = DetectionSource.DEMO_SAMPLE,
      isSelected = false,
      boundingBoxNormalized = BoundingBox(0.46f, 0.48f, 0.68f, 0.66f),
    ),
    DetectedIngredient(
      id = "demo_packaged_tahini",
      normalizedKey = "tahini",
      displayName = "Artisan Tahini Jar",
      category = IngredientCategory.PANTRY,
      confidence = 0.76f,
      confidenceTier = ConfidenceTier.NEEDS_CONFIRMATION,
      possibleMatches = listOf("Tahini", "Almond Butter"),
      freshness = FreshnessObservation.UNABLE_TO_ASSESS,
      source = DetectionSource.DEMO_SAMPLE,
      isSelected = false,
      packagedFoodInfo = PackagedFoodInfo(
        productName = "Roasted Sesame Tahini",
        extractedIngredients = listOf("100% Hulled Sesame Seeds"),
        extractionConfidence = 0.82f,
        isReadable = true,
      ),
    ),
  )

  val commonQuickSuggestions: List<String> = listOf(
    "Tomato", "Garlic", "Lemon", "Olive Oil", "Avocado", "Salmon", "Asparagus",
    "Chickpeas", "Quinoa", "Cucumber", "Parsley", "Tahini", "Basil",
    "Eggs", "Spinach", "Pasta", "Feta Cheese", "Mixed Berries", "Mint", "Butter",
  )
}
