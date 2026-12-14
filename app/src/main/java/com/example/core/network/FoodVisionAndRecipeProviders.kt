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
  private val distinctProtectedPhrases = setOf(
    "almond milk",
    "oat milk",
    "soy milk",
    "coconut milk",
    "apple cider vinegar",
    "peanut butter",
    "almond butter",
    "sunflower seed butter",
    "sesame oil",
    "olive oil",
    "rice vinegar",
    "sweet potato",
    "green onion",
    "bell pepper",
    "black pepper",
    "cayenne pepper",
    "red pepper flakes",
    "pie crust",
    "mixed berries",
    "brown rice",
  )

  private val strippableModifiers = setOf(
    "fresh",
    "organic",
    "raw",
    "ripe",
    "large",
    "medium",
    "small",
    "red",
    "yellow",
    "white",
    "purple",
    "baby",
    "whole",
    "chopped",
    "diced",
    "sliced",
    "minced",
  )

  private val nonSingularPluralWords = setOf(
    "chickpeas",
    "couscous",
    "asparagus",
    "mixed berries",
    "berries",
    "hummus",
    "oats",
  )

  private val synonyms = mapOf(
    "roma tomato" to "tomato",
    "cherry tomatoes" to "tomato",
    "cherry tomato" to "tomato",
    "heirloom tomato" to "tomato",
    "tomatoes" to "tomato",
    "tamatar" to "tomato",
    "scallion" to "green onion",
    "scallions" to "green onion",
    "spring onion" to "green onion",
    "spring onions" to "green onion",
    "red onion" to "onion",
    "yellow onion" to "onion",
    "white onion" to "onion",
    "onions" to "onion",
    "pyaz" to "onion",
    "piyaz" to "onion",
    "garlic clove" to "garlic",
    "garlic cloves" to "garlic",
    "lehsan" to "garlic",
    "lahsun" to "garlic",
    "extra virgin olive oil" to "olive oil",
    "evoo" to "olive oil",
    "lemons" to "lemon",
    "lemon juice" to "lemon",
    "nimbu" to "lemon",
    "limes" to "lime",
    "lime juice" to "lime",
    "avocados" to "avocado",
    "eggs" to "egg",
    "anda" to "egg",
    "anday" to "egg",
    "potatoes" to "potato",
    "aloo" to "potato",
    "alu" to "potato",
    "baby spinach" to "spinach",
    "fresh spinach" to "spinach",
    "palak" to "spinach",
    "salmon fillet" to "salmon",
    "salmon fillets" to "salmon",
    "atlantic salmon" to "salmon",
    "chicken breast" to "chicken",
    "chicken breasts" to "chicken",
    "murghi" to "chicken",
    "murgi" to "chicken",
    "garbanzo beans" to "chickpeas",
    "chickpea" to "chickpeas",
    "chana" to "chickpeas",
    "greek yogurt" to "yogurt",
    "dahi" to "yogurt",
    "bell peppers" to "bell pepper",
    "capsicum" to "bell pepper",
    "coriander" to "cilantro",
    "coriander leaves" to "cilantro",
    "dhania" to "cilantro",
    "dhaniya" to "cilantro",
    "prawns" to "shrimp",
    "basmati rice" to "rice",
    "jasmine rice" to "rice",
    "spaghetti" to "pasta",
    "penne" to "pasta",
    "feta cheese" to "feta",
    "parmigiano" to "parmesan",
    "sourdough bread" to "sourdough",
    "bread" to "sourdough",
    "berries" to "mixed berries",
    "blueberries" to "mixed berries",
    "strawberries" to "mixed berries",
    "raspberries" to "mixed berries",
  )

  fun normalizeKey(rawName: String): String {
    var cleaned = rawName.trim().lowercase().replace(Regex("\\s+"), " ")
    if (cleaned.isBlank()) return ""
    distinctProtectedPhrases.firstOrNull { cleaned == it || cleaned.startsWith("$it ") }?.let { return it }
    synonyms[cleaned]?.let { return it }

    val tokens = cleaned.split(" ").toMutableList()
    while (tokens.size > 1 && tokens.first() in strippableModifiers) {
      val candidateWithoutFirst = tokens.drop(1).joinToString(" ")
      if (candidateWithoutFirst in distinctProtectedPhrases) {
        return candidateWithoutFirst
      }
      tokens.removeAt(0)
      val joined = tokens.joinToString(" ")
      synonyms[joined]?.let { return it }
    }
    cleaned = tokens.joinToString(" ")
    distinctProtectedPhrases.firstOrNull { cleaned == it }?.let { return it }
    synonyms[cleaned]?.let { return it }

    return when {
      cleaned in nonSingularPluralWords -> cleaned
      cleaned.endsWith("oes") && cleaned.length > 4 -> cleaned.removeSuffix("es")
      cleaned.length > 3 && cleaned.endsWith("s") && !cleaned.endsWith("ss") -> cleaned.removeSuffix("s")
      else -> cleaned
    }.let { synonyms[it] ?: it }
  }

  fun inferCategory(name: String): IngredientCategory {
    val key = normalizeKey(name)
    return when {
      key in listOf(
        "tomato", "avocado", "lemon", "lime", "garlic", "basil", "asparagus", "spinach",
        "onion", "green onion", "cucumber", "parsley", "mint", "cilantro", "bell pepper",
        "potato", "sweet potato", "ginger", "carrot", "broccoli", "mushroom", "mixed berries",
        "blueberry", "strawberry",
      ) -> IngredientCategory.PRODUCE
      key in listOf("salmon", "chicken", "egg", "shrimp", "tofu", "beef", "lamb", "fish") -> IngredientCategory.MEAT_SEAFOOD
      key in listOf("milk", "butter", "cheese", "feta", "parmesan", "yogurt", "cream", "cheddar", "mozzarella") -> IngredientCategory.DAIRY
      key in listOf("olive oil", "quinoa", "chickpeas", "tahini", "pasta", "rice", "flour", "sugar", "honey", "salt", "black pepper", "soy sauce") -> IngredientCategory.PANTRY
      key in listOf("bread", "sourdough", "pita", "pie crust", "naan", "roti") -> IngredientCategory.BAKERY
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
      val classified = com.example.core.ai.providers.BackendErrorClassifier.classify(t)
      ProviderResult.NetworkError(classified.message)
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
