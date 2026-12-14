package com.example.core.ai.validation

import com.example.R
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.model.AllergyOption
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectionSource
import com.example.core.model.DietaryTag
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.network.IngredientIdentityResolver
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

/**
 * Defensive JSON / structured payload parser.
 * Handles invalid JSON, truncated output, missing fields, and wrong field types
 * without ever crashing the application.
 */
object AiResponseParser {

  private val moshi: Moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  private fun cleanJsonPayload(rawJson: String): String {
    val noThink = rawJson.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
    val fenceMatch = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(noThink)
    val unwrapped = fenceMatch?.groupValues?.getOrNull(1)?.trim() ?: noThink
    val firstObj = unwrapped.indexOf('{')
    val lastObj = unwrapped.lastIndexOf('}')
    return if (firstObj >= 0 && lastObj > firstObj) {
      unwrapped.substring(firstObj, lastObj + 1)
    } else {
      unwrapped
    }
  }

  fun parseGeneratedRecipeJson(
    rawJson: String,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    provenanceId: String,
  ): AiResult<GeneratedRecipeResult> {
    if (rawJson.isBlank()) {
      return AiResult.Failure(AiFailure.InvalidResponse("AI provider returned an empty response."))
    }
    val parsedMap = runCatching { mapAdapter.fromJson(cleanJsonPayload(rawJson)) }.getOrNull()
      ?: return AiResult.Failure(
        AiFailure.InvalidResponse(
          message = "Unable to parse AI recipe JSON payload (malformed or truncated output).",
          rawIssues = listOf("Invalid JSON syntax"),
        ),
      )

    val id = (parsedMap["id"] as? String)?.trim().orEmpty()
    val title = (parsedMap["title"] as? String)?.trim().orEmpty()
    val subtitle = (parsedMap["description"] as? String)?.trim()
      ?: (parsedMap["subtitle"] as? String)?.trim().orEmpty()
    val cuisine = (parsedMap["cuisine"] as? String)?.trim().orEmpty().ifBlank { "Global" }
    val mealType = parseMealType(parsedMap["mealType"] as? String)
    val difficulty = parseDifficulty(parsedMap["difficulty"] as? String)
    val prepMinutes = (parsedMap["prepMinutes"] as? Number)?.toInt() ?: -1
    val cookMinutes = (parsedMap["cookMinutes"] as? Number)?.toInt() ?: -1
    val servings = (parsedMap["servingCount"] as? Number)?.toInt() ?: -1

    val rawIngredients = parsedMap["ingredients"] as? List<*>
    val rawSteps = parsedMap["steps"] as? List<*>
    if (title.isBlank() || id.isBlank() || rawIngredients.isNullOrEmpty() || rawSteps.isNullOrEmpty() || prepMinutes < 0 || cookMinutes < 0 || servings <= 0) {
      return AiResult.Failure(
        AiFailure.InvalidResponse(
          message = "AI recipe response is missing required fields.",
          rawIssues = listOf("title, id, servings, positive times, ingredients, and steps are required"),
        ),
      )
    }

    val ingredients = rawIngredients.mapIndexedNotNull { idx, item ->
      val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
      val name = (m["name"] as? String)?.trim().orEmpty()
      if (name.isBlank()) return@mapIndexedNotNull null
      val qty = (m["quantity"] as? Number)?.toDouble()
      val unit = (m["unit"] as? String)?.trim().orEmpty()
      val prep = (m["preparationNote"] as? String)?.trim().orEmpty()
      val isOpt = (m["isOptional"] as? Boolean) ?: false
      val key = IngredientIntelligenceEngine.canonicalKey(name)
      RecipeIngredient(
        id = "ai_ing_${idx}_$key",
        name = name,
        normalizedKey = key,
        baseQuantity = qty,
        unit = unit,
        category = IngredientIdentityResolver.inferCategory(key),
        preparationNote = prep,
        isOptional = isOpt,
      )
    }

    val steps = rawSteps.mapIndexedNotNull { idx, item ->
      val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
      val stepNum = (m["stepNumber"] as? Number)?.toInt() ?: (idx + 1)
      val stepTitle = (m["title"] as? String)?.trim().orEmpty().ifBlank { "Step $stepNum" }
      val instruction = (m["instruction"] as? String)?.trim().orEmpty()
      if (instruction.isBlank()) return@mapIndexedNotNull null
      val durationMin = (m["durationMinutes"] as? Number)?.toInt()
      RecipeStep(
        stepNumber = stepNum,
        title = stepTitle,
        instruction = instruction,
        estimatedMinutes = durationMin,
        suggestedTimerSeconds = durationMin?.let { it * 60 },
        techniqueNote = (m["temperatureNote"] as? String)?.trim(),
      )
    }

    val nutritionMap = parsedMap["nutrition"] as? Map<*, *>
    val nutrition = nutritionMap?.let { nm ->
      val cal = (nm["caloriesPerServing"] as? Number)?.toInt() ?: return@let null
      NutritionEstimate(
        caloriesPerServing = cal,
        proteinGrams = (nm["proteinGrams"] as? Number)?.toInt() ?: 0,
        carbsGrams = (nm["carbsGrams"] as? Number)?.toInt() ?: 0,
        fatGrams = (nm["fatGrams"] as? Number)?.toInt() ?: 0,
        isEstimate = true,
      )
    }

    val equipment = (parsedMap["equipment"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

    val dietaryTags = parseDietaryTags(parsedMap["dietaryTags"] as? List<*>)
    val matchedDrawable = com.example.core.ai.engine.VisualAssetManager.resolveBestFallbackDrawable(
      title = title,
      ingredients = ingredients.map { it.name },
      dietaryTags = dietaryTags,
    )

    val recipe = Recipe(
      id = id,
      title = title,
      subtitle = subtitle,
      cuisine = cuisine,
      mealType = mealType,
      cookMinutes = cookMinutes,
      prepMinutes = prepMinutes,
      defaultServings = servings,
      difficulty = difficulty,
      dietaryTags = dietaryTags,
      imageRes = matchedDrawable,
      ingredients = ingredients,
      steps = steps,
      equipment = equipment,
      nutritionEstimate = nutrition,
      threeDModelAssetRef = (parsedMap["threeDModelAssetRef"] as? String)?.trim()?.takeIf { it.isNotBlank() },
      isAiGenerated = true,
      isDevelopmentSample = false,
      nutritionIsEstimate = true,
      sourceAttribution = provenanceId,
    )

    val validation = AiValidationEngine.validateGeneratedRecipe(recipe, allergies, strictDietaryTags)
    if (!validation.isValid) {
      val safetyReport = SafetyValidationEngine.validateRecipe(recipe, allergies, strictDietaryTags)
      return if (safetyReport.verdict == com.example.core.ai.engine.SafetyVerdict.BLOCKED) {
        AiResult.Failure(
          AiFailure.SafetyBlocked(
            message = "Generated recipe violated safety/allergy rules: ${validation.errors.firstOrNull().orEmpty()}",
            report = safetyReport,
          ),
        )
      } else {
        AiResult.Failure(
          AiFailure.InvalidResponse(
            message = "Generated recipe failed schema validation.",
            rawIssues = validation.errors,
          ),
        )
      }
    }

    val safetyReport = SafetyValidationEngine.validateRecipe(recipe, allergies, strictDietaryTags)
    return AiResult.Success(
      data = GeneratedRecipeResult(
        recipe = recipe,
        availableIngredientNames = emptyList(),
        missingIngredientNames = ingredients.map { it.name },
        visualGuidance = VisualGuidanceSpec(heroPromptHint = recipe.title),
        safetyReport = safetyReport,
        promptId = "recipe_generation",
        promptVersion = "1.0.0",
      ),
      provenance = AiProvenance.REAL_PROVIDER,
      safetyReport = safetyReport,
    )
  }

  fun parseVisionCandidatesJson(rawJson: String): AiResult<List<VisionCandidateItem>> {
    if (rawJson.isBlank()) {
      return AiResult.Failure(AiFailure.InvalidResponse("Empty vision response."))
    }
    val map = runCatching { mapAdapter.fromJson(cleanJsonPayload(rawJson)) }.getOrNull()
      ?: return AiResult.Failure(AiFailure.InvalidResponse("Malformed vision JSON payload."))

    val rawDetections = listOf("detections", "ingredients", "items", "foods", "detectedIngredients")
      .firstNotNullOfOrNull { key -> map[key] as? List<*> }
      ?: return AiResult.Failure(AiFailure.InvalidResponse("Missing detections array in vision response."))

    val candidates = rawDetections.mapIndexedNotNull { idx, entry ->
      val m = entry as? Map<*, *> ?: return@mapIndexedNotNull null
      val directNames = (m["candidateFoodNames"] as? List<*>)
        ?.mapNotNull { it as? String }
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        ?: emptyList()
      val names = directNames.ifEmpty {
        val fallback = listOf("name", "foodName", "ingredient", "label", "item", "displayName", "title", "candidateName")
          .firstNotNullOfOrNull { key -> (m[key] as? String)?.trim()?.takeIf { it.isNotBlank() } }
        if (fallback != null) listOf(fallback) else emptyList()
      }
      if (names.isEmpty()) return@mapIndexedNotNull null
      val normalized = (m["normalizedIdentity"] as? String)?.trim()?.takeIf { it.isNotBlank() }
        ?: IngredientIntelligenceEngine.canonicalKey(names.first())
      val confString = (m["confidenceClassification"] as? String)?.uppercase()
      val numericConfidence = (m["confidence"] as? Number)?.toFloat()
      val tier = when (confString) {
        "HIGH" -> ConfidenceTier.HIGH
        "NEEDS_CONFIRMATION" -> ConfidenceTier.NEEDS_CONFIRMATION
        "UNCERTAIN" -> ConfidenceTier.UNCERTAIN
        else -> when {
          numericConfidence == null -> null // Do not fabricate confidence when provider omitted it
          numericConfidence >= 0.78f -> ConfidenceTier.HIGH
          numericConfidence >= 0.50f -> ConfidenceTier.NEEDS_CONFIRMATION
          else -> ConfidenceTier.UNCERTAIN
        }
      }
      VisionCandidateItem(
        detectionId = (m["detectionId"] as? String)?.takeIf { it.isNotBlank() } ?: "det_$idx",
        candidateFoodNames = names,
        normalizedIdentity = normalized,
        category = IngredientIdentityResolver.inferCategory(normalized),
        confidenceTier = tier,
        boundingBox = null, // OpenRouter vision never supplies assumed bounding boxes
        detectionSource = DetectionSource.CAMERA_VISION,
        recognitionExplanation = (m["explanation"] as? String).orEmpty(),
        confirmationRequired = (m["confirmationRequired"] as? Boolean) ?: (tier != ConfidenceTier.HIGH),
      )
    }

    val outcome = AiValidationEngine.validateVisionCandidates(candidates)
    return if (outcome.isValid) {
      AiResult.Success(candidates, provenance = AiProvenance.REAL_PROVIDER)
    } else {
      AiResult.Failure(AiFailure.InvalidResponse("Vision payload failed validation.", outcome.errors))
    }
  }

  private fun parseMealType(raw: String?): MealType =
    MealType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
      ?: MealType.DINNER

  private fun parseDifficulty(raw: String?): RecipeDifficulty =
    RecipeDifficulty.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
      ?: RecipeDifficulty.EASY

  private fun parseDietaryTags(raw: List<*>?): List<DietaryTag> =
    raw?.mapNotNull { entry ->
      val text = entry as? String ?: return@mapNotNull null
      DietaryTag.entries.firstOrNull { it.name.equals(text, ignoreCase = true) || it.label.equals(text, ignoreCase = true) }
    }.orEmpty()
}
