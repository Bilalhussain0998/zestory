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
    val topMap = runCatching { mapAdapter.fromJson(cleanJsonPayload(rawJson)) }.getOrNull()
      ?: return AiResult.Failure(
        AiFailure.InvalidResponse(
          message = "Unable to parse AI recipe JSON payload (malformed or truncated output).",
          rawIssues = listOf("Invalid JSON syntax"),
        ),
      )

    val parsedMap: Map<String, Any?> = run {
      val nested = (topMap["recipe"] as? Map<*, *>)
        ?: (topMap["data"] as? Map<*, *>)
        ?: (topMap["result"] as? Map<*, *>)
      if (topMap["title"] == null && nested != null) {
        nested.entries.mapNotNull { (k, v) -> (k as? String)?.let { it to v } }.toMap()
      } else {
        topMap
      }
    }

    fun parseIntFlexible(value: Any?): Int? = when (value) {
      is Number -> value.toInt()
      is String -> Regex("""\d+""").find(value)?.value?.toIntOrNull()
      else -> null
    }

    fun parseDoubleFlexible(value: Any?): Double? = when (value) {
      is Number -> value.toDouble()
      is String -> {
        val trimmed = value.trim()
        trimmed.toDoubleOrNull() ?: Regex("""^(\d+)\s*/\s*(\d+)$""").find(trimmed)?.let { m ->
          val num = m.groupValues[1].toDoubleOrNull()
          val den = m.groupValues[2].toDoubleOrNull()
          if (num != null && den != null && den != 0.0) num / den else null
        } ?: Regex("""\d+(?:\.\d+)?""").find(trimmed)?.value?.toDoubleOrNull()
      }
      else -> null
    }

    val title = listOf("title", "name", "recipeName")
      .firstNotNullOfOrNull { k -> (parsedMap[k] as? String)?.trim()?.takeIf { it.isNotBlank() } }
      .orEmpty()
    val rawIngredients = listOf("ingredients", "ingredientList")
      .firstNotNullOfOrNull { k -> parsedMap[k] as? List<*> }
    val rawSteps = listOf("steps", "instructions", "directions")
      .firstNotNullOfOrNull { k -> parsedMap[k] as? List<*> }
    if (title.isBlank() || rawIngredients.isNullOrEmpty() || rawSteps.isNullOrEmpty()) {
      return AiResult.Failure(
        AiFailure.InvalidResponse(
          message = "AI recipe response is missing required fields.",
          rawIssues = listOf("title, ingredients, and steps are required"),
        ),
      )
    }

    val id = (parsedMap["id"] as? String)?.trim()?.takeIf { it.isNotBlank() }
      ?: "ai_rec_${System.currentTimeMillis()}"
    val subtitle = (parsedMap["description"] as? String)?.trim()
      ?: (parsedMap["subtitle"] as? String)?.trim().orEmpty()
    val cuisine = (parsedMap["cuisine"] as? String)?.trim().orEmpty().ifBlank { "Global" }
    val mealType = parseMealType(parsedMap["mealType"] as? String)
    val difficulty = parseDifficulty(parsedMap["difficulty"] as? String)
    val rawPrep = parseIntFlexible(parsedMap["prepMinutes"]) ?: 10
    val rawCook = parseIntFlexible(parsedMap["cookMinutes"]) ?: 15
    val prepMinutes = rawPrep.coerceAtLeast(0).let { if (it + rawCook.coerceAtLeast(0) <= 0) 5 else it }
    val cookMinutes = rawCook.coerceAtLeast(0)
    val servings = (parseIntFlexible(parsedMap["servingCount"]) ?: parseIntFlexible(parsedMap["servings"]) ?: 2)
      .coerceIn(1, 50)

    val ingredients = rawIngredients.mapIndexedNotNull { idx, item ->
      when (item) {
        is String -> {
          val name = item.trim()
          if (name.isBlank()) return@mapIndexedNotNull null
          val key = IngredientIntelligenceEngine.canonicalKey(name).ifBlank { name.lowercase() }
          RecipeIngredient(
            id = "ai_ing_${idx}_$key",
            name = name,
            normalizedKey = key,
            baseQuantity = null,
            unit = "",
            category = IngredientIdentityResolver.inferCategory(key),
          )
        }
        is Map<*, *> -> {
          val name = listOf("name", "ingredient", "item", "title")
            .firstNotNullOfOrNull { k -> (item[k] as? String)?.trim()?.takeIf { it.isNotBlank() } }
            ?: return@mapIndexedNotNull null
          val rawQty = parseDoubleFlexible(item["quantity"] ?: item["amount"])
          val qty = rawQty?.takeIf { it > 0.0 }
          val unit = (item["unit"] as? String)?.trim().orEmpty()
          val prep = (item["preparationNote"] as? String)?.trim().orEmpty()
          val isOpt = (item["isOptional"] as? Boolean) ?: false
          val key = IngredientIntelligenceEngine.canonicalKey(name).ifBlank { name.lowercase() }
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
        else -> null
      }
    }

    val rawParsedSteps = rawSteps.mapIndexedNotNull { idx, item ->
      when (item) {
        is String -> {
          val instruction = item.trim()
          if (instruction.isBlank()) return@mapIndexedNotNull null
          RecipeStep(
            stepNumber = idx + 1,
            title = "Step ${idx + 1}",
            instruction = instruction,
          )
        }
        is Map<*, *> -> {
          val instruction = listOf("instruction", "description", "text", "detail", "step", "title")
            .firstNotNullOfOrNull { k -> (item[k] as? String)?.trim()?.takeIf { it.isNotBlank() } }
            ?: return@mapIndexedNotNull null
          val stepTitle = (item["title"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: "Step ${idx + 1}"
          val durationMin = parseIntFlexible(item["durationMinutes"] ?: item["estimatedMinutes"])?.takeIf { it > 0 }
          RecipeStep(
            stepNumber = idx + 1,
            title = stepTitle,
            instruction = instruction,
            estimatedMinutes = durationMin,
            suggestedTimerSeconds = durationMin?.let { it * 60 },
            techniqueNote = (item["temperatureNote"] as? String)?.trim(),
          )
        }
        else -> null
      }
    }
    val steps = rawParsedSteps.mapIndexed { idx, step ->
      val num = idx + 1
      step.copy(
        stepNumber = num,
        title = if (step.title.startsWith("Step ")) "Step $num" else step.title,
      )
    }

    if (ingredients.isEmpty() || steps.isEmpty()) {
      return AiResult.Failure(
        AiFailure.InvalidResponse(
          message = "AI recipe response did not contain valid ingredients and cooking steps.",
          rawIssues = listOf("valid ingredients and steps are required"),
        ),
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
