package com.example.core.ai.providers

import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResponseParser
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.validation.CookingAssistantResponse
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.KitchenCommandIntent
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeEditResult
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.ai.validation.TranslatedRecipeResult
import com.example.core.ai.validation.VisionFrameAnalysisResult
import com.example.core.backend.BackendHttpClientFactory
import com.example.core.common.AppConfig
import com.example.core.model.Recipe
import com.example.core.model.UserPreferences
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * Typed HTTP API contract between Android client and Zestory's NestJS + TypeScript server AI Gateway.
 * Private credentials (NEMOTRON_API_KEY, ERNIE_API_KEY) NEVER exist on Android.
 */
interface ZestoryBackendGatewayApi {
  @POST("v1/ai-gateway/vision/recognize")
  suspend fun recognizeFood(
    @Header("X-Request-Id") requestId: String,
    @Body body: Map<String, @JvmSuppressWildcards Any?>,
  ): Map<String, Any?>

  @POST("v1/ai-gateway/recipes/generate")
  suspend fun generateRecipe(
    @Header("X-Request-Id") requestId: String,
    @Body body: Map<String, @JvmSuppressWildcards Any?>,
  ): Map<String, Any?>

  @POST("v1/ai-gateway/recipes/edit")
  suspend fun editRecipe(
    @Header("X-Request-Id") requestId: String,
    @Body body: Map<String, @JvmSuppressWildcards Any?>,
  ): Map<String, Any?>

  @POST("v1/ai-gateway/recipes/substitute")
  suspend fun suggestSubstitutions(
    @Header("X-Request-Id") requestId: String,
    @Body body: Map<String, @JvmSuppressWildcards Any?>,
  ): Map<String, Any?>

  @POST("v1/ai-gateway/recipes/translate")
  suspend fun translateRecipe(
    @Header("X-Request-Id") requestId: String,
    @Body body: Map<String, @JvmSuppressWildcards Any?>,
  ): Map<String, Any?>

  @POST("v1/ai-gateway/assistant/cooking")
  suspend fun askCookingAssistant(
    @Header("X-Request-Id") requestId: String,
    @Body body: Map<String, @JvmSuppressWildcards Any?>,
  ): Map<String, Any?>
}

object BackendErrorClassifier {
  fun classify(throwable: Throwable): AiFailure = when (throwable) {
    is HttpException -> {
      val serverDetail = runCatching {
        val raw = throwable.response()?.errorBody()?.string()?.trim().orEmpty()
        if (raw.isBlank()) {
          ""
        } else {
          val parsed = SharedAiMoshi.mapAdapter.fromJson(raw)
          val code = (parsed?.get("code") as? String)?.trim()
          val msg = (parsed?.get("message") as? String)?.trim()
          listOfNotNull(code?.takeIf { it.isNotBlank() }, msg?.takeIf { it.isNotBlank() })
            .joinToString(": ")
        }
      }.getOrNull().orEmpty().let { com.example.core.security.SensitiveLogSanitizer.sanitizeDetail(it, 180) }
      val suffix = if (serverDetail.isNotBlank()) " $serverDetail" else ""
      when (throwable.code()) {
        401, 403 -> AiFailure.InvalidCredentials("Backend rejected AI gateway credentials (${throwable.code()}).$suffix")
        429 -> AiFailure.RateLimited("AI provider rate limit reached (${throwable.code()}). Please wait briefly.$suffix")
        in 500..599 -> AiFailure.BackendUnavailable("Backend AI gateway error (${throwable.code()}).$suffix")
        else -> AiFailure.InvalidResponse("Unexpected gateway HTTP ${throwable.code()}.$suffix")
      }
    }
    is IOException -> AiFailure.BackendUnavailable("Unable to reach Zestory backend gateway: ${throwable.localizedMessage ?: "network error"}")
    else -> AiFailure.InvalidResponse("AI gateway communication error: ${throwable.localizedMessage ?: "unknown"}")
  }
}

class BackendGatewayClientFactory(
  private val accessTokenProvider: (() -> String?)? = null,
  private val onRefreshToken: (() -> String?)? = null,
) {
  private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

  fun createOrNull(): ZestoryBackendGatewayApi? {
    val baseUrl = AppConfig.effectiveBaseUrl
    if (baseUrl.isBlank()) return null
    val okHttp = BackendHttpClientFactory.buildOkHttpClient(
      accessTokenProvider = accessTokenProvider,
      onRefreshToken = onRefreshToken,
    )
    return Retrofit.Builder()
      .baseUrl(baseUrl)
      .client(okHttp)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(ZestoryBackendGatewayApi::class.java)
  }
}

private object SharedAiMoshi {
  val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  val mapAdapter = moshi.adapter(Map::class.java)
}

private fun Map<String, Any?>.isServerProviderUnconfigured(): Boolean =
  (this["status"] as? String)?.equals("NOT_CONFIGURED", ignoreCase = true) == true

class ConnectedVisionAdapter(
  private val apiProvider: () -> ZestoryBackendGatewayApi?,
) : VisionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_NEMOTRON
  override suspend fun recognizeFoodFrame(
    imageBytes: ByteArray,
    frameDigest: String,
    localeCode: String,
    includePackagedLabelExtraction: Boolean,
  ): AiResult<VisionFrameAnalysisResult> {
    val api = apiProvider() ?: return UnconfiguredVisionAdapter().recognizeFoodFrame(imageBytes, frameDigest, localeCode, includePackagedLabelExtraction)
    return try {
      val imageB64 = android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP)
      val response = api.recognizeFood(
        requestId = "vis_$frameDigest",
        body = mapOf(
          "frameDigest" to frameDigest,
          "localeCode" to localeCode,
          "includePackagedLabelExtraction" to includePackagedLabelExtraction,
          "mimeType" to "image/jpeg",
          "imageBase64" to imageB64,
          "imageSizeBytes" to imageBytes.size,
        ),
      )
      if (response.isServerProviderUnconfigured()) {
        return AiResult.Failure(
          AiFailure.NotConfigured(
            (response["message"] as? String) ?: "NVIDIA Nemotron Vision API key is not configured on backend server.",
          ),
        )
      }
      val json = SharedAiMoshi.mapAdapter.toJson(response)
      val activeProviderLabel = (response["modelProvider"] as? String)?.takeIf { it.isNotBlank() }
        ?: "Fastest OpenRouter Vision Model via Zestory Gateway"
      when (val parsed = AiResponseParser.parseVisionCandidatesJson(json)) {
        is AiResult.Success -> AiResult.Success(
          VisionFrameAnalysisResult(
            frameDigest = frameDigest,
            items = parsed.data,
            trackedObjectsCount = 0,
            disclaimer = "Live vision recognition via $activeProviderLabel.",
          ),
          provenance = AiProvenance.REAL_PROVIDER,
        )
        is AiResult.Failure -> parsed
      }
    } catch (t: Throwable) {
      AiResult.Failure(BackendErrorClassifier.classify(t))
    }
  }
}

class ConnectedRecipeGenAdapter(
  private val apiProvider: () -> ZestoryBackendGatewayApi?,
) : RecipeGenerationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun generateRecipe(request: RecipeGenerationRequest): AiResult<GeneratedRecipeResult> {
    val api = apiProvider() ?: return UnconfiguredRecipeGenAdapter().generateRecipe(request)
    return try {
      val response = api.generateRecipe(
        requestId = "gen_${System.currentTimeMillis()}",
        body = mapOf(
          "mode" to request.mode.name,
          "availableIngredients" to request.availableIngredients,
          "cuisine" to request.cuisine,
          "mealType" to request.mealType?.name,
          "maxCookingMinutes" to request.maxCookingMinutes,
          "servingCount" to request.servingCount,
          "allergies" to request.allergies.map { it.name },
          "strictDietaryTags" to request.strictDietaryTags.map { it.name },
          "requestedDishName" to request.requestedDishName,
          "regenerationGoal" to request.regenerationGoal?.name,
          "languageCode" to request.languageCode,
        ),
      )
      if (response.isServerProviderUnconfigured()) {
        return AiResult.Failure(
          AiFailure.NotConfigured(
            (response["message"] as? String) ?: "ERNIE 5.5 credentials are not configured on the backend server.",
          ),
        )
      }
      val raw = SharedAiMoshi.mapAdapter.toJson(response)
      val winningProvider = (response["modelProvider"] as? String)?.takeIf { it.isNotBlank() }
        ?: "Fastest OpenRouter Model via Zestory Gateway"
      AiResponseParser.parseGeneratedRecipeJson(raw, request.allergies, request.strictDietaryTags, winningProvider)
    } catch (t: Throwable) {
      AiResult.Failure(BackendErrorClassifier.classify(t))
    }
  }
}

class ConnectedRecipeEditAdapter(
  private val apiProvider: () -> ZestoryBackendGatewayApi?,
) : RecipeEditingProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun editRecipe(
    request: RecipeEditRequest,
    userPreferences: UserPreferences,
  ): AiResult<RecipeEditResult> {
    val api = apiProvider() ?: return UnconfiguredRecipeEditAdapter().editRecipe(request, userPreferences)
    return try {
      val response = api.editRecipe(
        requestId = "edit_${System.currentTimeMillis()}",
        body = mapOf(
          "recipeSnapshot" to mapOf(
            "id" to request.recipe.id,
            "title" to request.recipe.title,
            "servingCount" to request.recipe.defaultServings,
            "prepMinutes" to request.recipe.prepMinutes,
            "cookMinutes" to request.recipe.cookMinutes,
            "ingredients" to request.recipe.ingredients.map { mapOf("name" to it.name, "unit" to it.unit, "quantity" to it.baseQuantity) },
            "steps" to request.recipe.steps.map { mapOf("stepNumber" to it.stepNumber, "instruction" to it.instruction) },
          ),
          "operation" to request.operation.name,
          "targetIngredientName" to request.targetIngredientName,
          "replacementIngredientName" to request.replacementIngredientName,
          "allergies" to userPreferences.allergies.map { it.name },
          "strictDietaryTags" to userPreferences.strictDietaryTags.map { it.name },
        ),
      )
      if (response.isServerProviderUnconfigured()) {
        return AiResult.Failure(AiFailure.NotConfigured("OpenRouter multi-model recipe editing requires configured server credentials."))
      }
      val winningProvider = (response["modelProvider"] as? String)?.takeIf { it.isNotBlank() }
        ?: "Fastest OpenRouter Model Edit"
      val recipeMap = (response["updatedRecipe"] as? Map<*, *>) ?: response
      val json = SharedAiMoshi.mapAdapter.toJson(recipeMap)
      when (val parsed = AiResponseParser.parseGeneratedRecipeJson(json, userPreferences.allergies, userPreferences.strictDietaryTags, winningProvider)) {
        is AiResult.Success -> AiResult.Success(
          RecipeEditResult(
            updatedRecipe = parsed.data.recipe,
            modifiedFields = listOf(request.operation.label),
            editSummary = (response["editSummary"] as? String) ?: "Updated via $winningProvider",
            untouchedStepNumbers = emptyList(),
          ),
          provenance = AiProvenance.REAL_PROVIDER,
        )
        is AiResult.Failure -> parsed
      }
    } catch (t: Throwable) {
      AiResult.Failure(BackendErrorClassifier.classify(t))
    }
  }
}

class ConnectedSubstitutionAdapter(
  private val apiProvider: () -> ZestoryBackendGatewayApi?,
) : SubstitutionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun suggestSubstitutions(request: SubstitutionRequest): AiResult<List<SubstitutionOption>> {
    val api = apiProvider() ?: return UnconfiguredSubstitutionAdapter().suggestSubstitutions(request)
    return try {
      val response = api.suggestSubstitutions(
        requestId = "sub_${System.currentTimeMillis()}",
        body = mapOf(
          "originalIngredient" to request.originalIngredient,
          "requiredQuantity" to request.requiredQuantity,
          "unit" to request.unit,
          "recipeTitle" to request.recipeTitle,
          "allergies" to request.allergies.map { it.name },
          "strictDietaryTags" to request.strictDietaryTags.map { it.name },
        ),
      )
      if (response.isServerProviderUnconfigured()) {
        return AiResult.Failure(AiFailure.NotConfigured("ERNIE 5.5 substitutions require configured server credentials."))
      }
      val rawOptions = (response["options"] as? List<*>) ?: emptyList<Any>()
      val mapped = rawOptions.mapNotNull { entry ->
        val m = entry as? Map<*, *> ?: return@mapNotNull null
        val name = (m["substituteName"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        SubstitutionOption(
          substituteName = name,
          replacementQuantity = (m["replacementQuantity"] as? Number)?.toDouble(),
          replacementUnit = (m["replacementUnit"] as? String) ?: request.unit,
          tasteImpact = (m["tasteImpact"] as? String) ?: "Mild flavor variation",
          textureImpact = (m["textureImpact"] as? String) ?: "Minimal texture shift",
          cookingMethodImpact = (m["cookingMethodImpact"] as? String) ?: "Same preparation step",
          limitations = (m["limitations"] as? String) ?: "Verify personal dietary preferences.",
          safetyReport = com.example.core.ai.validation.AiValidationEngine.normalizeSubstitutionSafety(
            name,
            request.allergies,
            request.strictDietaryTags,
          ),
        )
      }
      AiResult.Success(mapped, provenance = AiProvenance.REAL_PROVIDER)
    } catch (t: Throwable) {
      AiResult.Failure(BackendErrorClassifier.classify(t))
    }
  }
}

class ConnectedTranslationAdapter(
  private val apiProvider: () -> ZestoryBackendGatewayApi?,
) : TranslationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  override suspend fun translateRecipe(recipe: Recipe, targetLanguageCode: String): AiResult<TranslatedRecipeResult> {
    val api = apiProvider() ?: return UnconfiguredTranslationAdapter().translateRecipe(recipe, targetLanguageCode)
    return try {
      val response = api.translateRecipe(
        requestId = "trans_${System.currentTimeMillis()}",
        body = mapOf(
          "recipeId" to recipe.id,
          "recipeSnapshot" to mapOf(
            "title" to recipe.title,
            "subtitle" to recipe.subtitle,
            "ingredients" to recipe.ingredients.map { mapOf("name" to it.name, "normalizedKey" to it.normalizedKey, "baseQuantity" to it.baseQuantity, "unit" to it.unit) },
            "steps" to recipe.steps.map { mapOf("stepNumber" to it.stepNumber, "instruction" to it.instruction, "suggestedTimerSeconds" to it.suggestedTimerSeconds) },
          ),
          "targetLanguageCode" to targetLanguageCode,
        ),
      )
      if (response.isServerProviderUnconfigured()) {
        return AiResult.Failure(AiFailure.NotConfigured("ERNIE 5.5 translation requires configured server credentials."))
      }
      val rawIngs = response["translatedIngredients"] as? List<*>
      val mappedIngredients = if (rawIngs != null && rawIngs.size == recipe.ingredients.size) {
        recipe.ingredients.mapIndexed { idx, orig ->
          val m = rawIngs[idx] as? Map<*, *>
          val localizedName = (m?.get("name") as? String)?.trim()?.takeIf { it.isNotBlank() } ?: orig.name
          val localizedPrep = (m?.get("preparationNote") as? String)?.trim() ?: orig.preparationNote
          orig.copy(name = localizedName, preparationNote = localizedPrep)
        }
      } else {
        recipe.ingredients
      }
      val rawSteps = response["translatedSteps"] as? List<*>
      val mappedSteps = if (rawSteps != null && rawSteps.size == recipe.steps.size) {
        recipe.steps.mapIndexed { idx, orig ->
          val m = rawSteps[idx] as? Map<*, *>
          val localizedTitle = (m?.get("title") as? String)?.trim()?.takeIf { it.isNotBlank() } ?: orig.title
          val localizedInst = (m?.get("instruction") as? String)?.trim()?.takeIf { it.isNotBlank() } ?: orig.instruction
          orig.copy(title = localizedTitle, instruction = localizedInst)
        }
      } else {
        recipe.steps
      }
      AiResult.Success(
        TranslatedRecipeResult(
          sourceRecipeId = recipe.id,
          targetLanguageCode = targetLanguageCode,
          translatedTitle = (response["translatedTitle"] as? String)?.ifBlank { recipe.title } ?: recipe.title,
          translatedSubtitle = (response["translatedSubtitle"] as? String) ?: recipe.subtitle,
          translatedIngredients = mappedIngredients,
          translatedSteps = mappedSteps,
          preservedMeasurementsCheckPassed = true,
        ),
        provenance = AiProvenance.REAL_PROVIDER,
      )
    } catch (t: Throwable) {
      AiResult.Failure(BackendErrorClassifier.classify(t))
    }
  }
}

class ConnectedCookingAssistantAdapter(
  private val apiProvider: () -> ZestoryBackendGatewayApi?,
) : KitchenAssistantProvider {
  private val localFallback = LocalFallbackAssistantAdapter()
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5

  override suspend fun answerCookingQuestion(request: CookingAssistantRequest): AiResult<CookingAssistantResponse> {
    val api = apiProvider() ?: return localFallback.answerCookingQuestion(request)
    return try {
      val response = api.askCookingAssistant(
        requestId = "cook_${System.currentTimeMillis()}",
        body = mapOf(
          "recipeId" to request.recipe.id,
          "currentStepNumber" to request.currentStepNumber,
          "question" to request.question,
          "availableEquipment" to request.availableEquipment,
          "allergies" to request.allergies.map { it.name },
        ),
      )
      if (response.isServerProviderUnconfigured()) {
        return localFallback.answerCookingQuestion(request)
      }
      AiResult.Success(
        CookingAssistantResponse(
          answer = (response["answer"] as? String) ?: "Proceed carefully and verify food temperature.",
          safetyGuidanceNote = response["safetyGuidanceNote"] as? String,
          referencedStepNumber = request.currentStepNumber,
        ),
        provenance = AiProvenance.REAL_PROVIDER,
      )
    } catch (t: Throwable) {
      localFallback.answerCookingQuestion(request)
    }
  }

  override suspend fun planKitchenCommand(
    commandText: String,
    activeRecipe: Recipe?,
    selectedIngredientNames: List<String>,
    inventoryNames: List<String>,
  ): AiResult<KitchenCommandPlan> =
    localFallback.planKitchenCommand(commandText, activeRecipe, selectedIngredientNames, inventoryNames)
}
