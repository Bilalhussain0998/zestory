package com.example.core.ai.providers

import com.example.R
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.AiValidationEngine
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.validation.CookingAssistantResponse
import com.example.core.ai.validation.FreshnessAssessmentResult
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.KitchenCommandIntent
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.ai.validation.ProposedKitchenAction
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeEditResult
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.ai.validation.TrackedObjectRegion
import com.example.core.ai.validation.TranslatedRecipeResult
import com.example.core.ai.validation.VisionCandidateItem
import com.example.core.ai.validation.VisionFrameAnalysisResult
import com.example.core.ai.validation.VisualGuidanceSpec
import com.example.core.model.BoundingBox
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectionSource
import com.example.core.model.DietaryTag
import com.example.core.model.FreshnessObservation
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.UserPreferences
import com.example.core.network.IngredientIdentityResolver

/**
 * Simulated Demo Providers — used ONLY when AiOperatingMode.DEMO_SIMULATED is explicitly active
 * (Developer Demo Mode or unit tests). Every result is explicitly marked DEMO_SIMULATED.
 */
class DemoVisionAdapter : VisionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_NEMOTRON

  override suspend fun recognizeFoodFrame(
    imageBytes: ByteArray,
    frameDigest: String,
    localeCode: String,
    includePackagedLabelExtraction: Boolean,
  ): AiResult<VisionFrameAnalysisResult> {
    val items = listOf(
      VisionCandidateItem(
        detectionId = "sim_vis_tomato",
        candidateFoodNames = listOf("Heirloom Tomato", "Beefsteak Tomato"),
        normalizedIdentity = "tomato",
        category = IngredientCategory.PRODUCE,
        confidenceTier = ConfidenceTier.HIGH,
        boundingBox = null, // Vision provider never assumes bounding boxes
        detectionSource = DetectionSource.DEMO_SAMPLE,
        recognitionExplanation = "Simulated Demo sample: round red ribbed fruit recognized visually.",
        confirmationRequired = false,
      ),
      VisionCandidateItem(
        detectionId = "sim_vis_herb",
        candidateFoodNames = listOf("Fresh Basil", "Flat-Leaf Parsley"),
        normalizedIdentity = "basil",
        category = IngredientCategory.PRODUCE,
        confidenceTier = ConfidenceTier.NEEDS_CONFIRMATION,
        boundingBox = null,
        detectionSource = DetectionSource.DEMO_SAMPLE,
        recognitionExplanation = "Simulated Demo sample: leafy green herb requires confirmation.",
        confirmationRequired = true,
      ),
    )
    return AiResult.Success(
      data = VisionFrameAnalysisResult(
        frameDigest = frameDigest,
        items = items,
        trackedObjectsCount = 0,
        disclaimer = "Simulated Demo recognition (not live NVIDIA Nemotron output).",
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
    )
  }
}

class DemoObjectDetectorAdapter : ObjectDetectionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_OBJECT_DETECTOR
  override suspend fun detectAndTrackObjects(
    frameWidth: Int,
    frameHeight: Int,
    frameIndex: Int,
    averageLuma: Double,
  ): AiResult<List<TrackedObjectRegion>> = AiResult.Success(
    data = listOf(
      TrackedObjectRegion(
        trackingId = "trk_01",
        boundingBox = BoundingBox(0.14f, 0.24f, 0.44f, 0.48f),
        detectorConfidence = 0.91f,
        frameIndex = frameIndex,
        isLowLight = averageLuma < 45.0,
      ),
      TrackedObjectRegion(
        trackingId = "trk_02",
        boundingBox = BoundingBox(0.54f, 0.52f, 0.84f, 0.72f),
        detectorConfidence = 0.78f,
        frameIndex = frameIndex,
        isLowLight = averageLuma < 45.0,
      ),
    ),
    provenance = AiProvenance.DEMO_SIMULATED,
  )
}

class DemoRecipeGenerationAdapter : RecipeGenerationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5

  override suspend fun generateRecipe(request: RecipeGenerationRequest): AiResult<GeneratedRecipeResult> {
    val activeIngs = when (request.mode) {
      RecipeGenerationMode.LEFTOVER_RESCUE ->
        (request.leftoverItems + request.availableIngredients).ifEmpty { request.inventoryItems }
      else -> request.availableIngredients.ifEmpty { request.inventoryItems }
    }.ifEmpty { listOf("Tomato", "Garlic", "Olive Oil") }

    val fallbackPool = if (request.mode == RecipeGenerationMode.BUDGET_AWARE) {
      listOf("Chickpeas", "Onion", "Garlic", "Spinach", "Olive Oil")
    } else {
      listOf("Lemon", "Spinach", "Chickpeas", "Quinoa", "Fresh Basil")
    }

    val candidatePool = (activeIngs + fallbackPool)
      .distinctBy { IngredientIntelligenceEngine.canonicalKey(it) }

    // Deterministic pre-filter so demo recipes respect user allergies & strict diets immediately.
    val filteredPool = candidatePool.filter { name ->
      val report = SafetyValidationEngine.validateCandidateIngredient(name, request.allergies, request.strictDietaryTags)
      report.verdict != SafetyVerdict.BLOCKED
    }.ifEmpty { listOf("Tomato", "Olive Oil", "Garlic") }

    val cookMins = when {
      request.regenerationGoal == RecipeRegenerationGoal.MAKE_QUICKER -> 12
      request.mode == RecipeGenerationMode.QUICK -> (request.maxCookingMinutes ?: 15).coerceIn(8, 22)
      else -> (request.maxCookingMinutes ?: 22).coerceIn(10, 50)
    }
    val prepMins = if (request.regenerationGoal == RecipeRegenerationGoal.MAKE_QUICKER || request.mode == RecipeGenerationMode.QUICK) 5 else 10

    val limitCount = when {
      request.regenerationGoal == RecipeRegenerationGoal.FEWER_INGREDIENTS -> 4
      request.mode == RecipeGenerationMode.USE_WHAT_I_HAVE -> filteredPool.size.coerceIn(3, 6)
      else -> 6
    }

    val selectedIngredients = filteredPool.take(limitCount).mapIndexed { idx, name ->
      val understanding = com.example.core.ai.engine.IngredientUnderstandingEngine.parseAndUnderstand(name)
      val key = understanding.canonicalKey.ifBlank { IngredientIntelligenceEngine.canonicalKey(name) }
      RecipeIngredient(
        id = "demo_gen_ing_$idx",
        name = understanding.displayName,
        normalizedKey = key,
        baseQuantity = understanding.quantity ?: when {
          key == "olive oil" -> 2.0
          key in listOf("garlic", "lemon") -> 2.0
          else -> 180.0
        },
        unit = understanding.rawUnit.ifBlank {
          when {
            key == "olive oil" -> "tbsp"
            key in listOf("garlic", "lemon") -> "whole"
            else -> "g"
          }
        },
        category = understanding.category,
        preparationNote = understanding.preparationStates.joinToString(", ").ifBlank { if (idx == 0) "prepped fresh" else "" },
        isOptional = idx >= 4,
        preparationState = understanding.preparationStates.joinToString(", ").ifBlank { if (idx == 0) "prepped fresh" else "" },
        ingredientGroup = understanding.ingredientGroup,
      )
    }

    val chosenCuisine = request.cuisine?.takeIf { it.isNotBlank() } ?: when (request.mode) {
      RecipeGenerationMode.CUISINE_BASED -> "Mediterranean"
      RecipeGenerationMode.BUDGET_AWARE -> "Home Pantry"
      else -> "Mediterranean"
    }
    val heroName = selectedIngredients.firstOrNull()?.name ?: "Harvest"
    val title = when (request.mode) {
      RecipeGenerationMode.SPECIFIC_DISH ->
        "${request.requestedDishName?.takeIf { it.isNotBlank() } ?: "Custom Skillet Bowl"} (Demo Studio)"
      RecipeGenerationMode.USE_WHAT_I_HAVE -> "Zero-Waste $heroName Pantry Skillet [Demo]"
      RecipeGenerationMode.CREATIVE -> "Charred $heroName & Herb Fusion [Demo]"
      RecipeGenerationMode.QUICK -> "15-Min $heroName Express Bowl [Demo]"
      RecipeGenerationMode.BUDGET_AWARE -> "Budget Pantry $heroName One-Pan [Demo]"
      RecipeGenerationMode.DIETARY_SPECIFIC -> "${request.strictDietaryTags.firstOrNull()?.label ?: "Safe"} $heroName Plate [Demo]"
      RecipeGenerationMode.CUISINE_BASED -> "$chosenCuisine-Style $heroName Medley [Demo]"
      RecipeGenerationMode.LEFTOVER_RESCUE -> "Leftover Rescue $heroName Skillet [Demo]"
      RecipeGenerationMode.ADVANCED -> "$chosenCuisine $heroName Chef Plate [Demo]"
    }

    val modeLimitations = buildList {
      if (request.mode == RecipeGenerationMode.BUDGET_AWARE && request.optionalBudgetLimit == null && request.knownIngredientPricesCount == 0) {
        add("Budget limit and ingredient prices were not provided; favoring common low-cost pantry staples without fabricating exact prices.")
      }
      if (request.mode == RecipeGenerationMode.LEFTOVER_RESCUE && request.leftoverItems.isEmpty()) {
        add("No active leftover batches were logged; using selected/inventory ingredients instead.")
      }
      if (request.mode == RecipeGenerationMode.CUISINE_BASED && request.cuisine.isNullOrBlank()) {
        add("No cuisine selected; defaulted to Mediterranean style.")
      }
      if (request.mode == RecipeGenerationMode.SPECIFIC_DISH && request.requestedDishName.isNullOrBlank()) {
        add("No custom idea entered; generated a general skillet concept.")
      }
    }.takeIf { it.isNotEmpty() }?.joinToString(" ")

    val detail = request.instructionDetailLevel
    val step1Inst = when (detail) {
      com.example.core.model.InstructionDetailLevel.BEGINNER_DETAILED ->
        "Wash produce, chop ${selectedIngredients.take(2).joinToString(" & ") { it.name }} into even bite-size pieces so they cook at the same pace, and warm olive oil gently over medium heat."
      com.example.core.model.InstructionDetailLevel.CONCISE ->
        "Prep ${selectedIngredients.take(2).joinToString(" & ") { it.name }}. Sweat aromatics 3m over medium heat."
      com.example.core.model.InstructionDetailLevel.STANDARD ->
        "Wash and chop ${selectedIngredients.take(2).joinToString(" & ") { it.name }}. Warm olive oil in a wide skillet over medium heat."
    }
    val step2Inst = when (detail) {
      com.example.core.model.InstructionDetailLevel.BEGINNER_DETAILED ->
        "Add ${selectedIngredients.drop(1).take(3).joinToString { it.name }} and stir every 1–2 minutes for ${cookMins - 4} minutes until tender and fragrant (serves ${request.servingCount}). Verify hot internal temperature if using protein."
      com.example.core.model.InstructionDetailLevel.CONCISE ->
        "Sear & toss remaining base ingredients ${cookMins - 4}m for ${request.servingCount} serving(s)."
      com.example.core.model.InstructionDetailLevel.STANDARD ->
        "Add main ingredients and cook for ${cookMins - 4} minutes, tossing evenly for ${request.servingCount} serving(s)."
    }

    val steps = listOf(
      RecipeStep(
        stepNumber = 1,
        title = "Prep & Warm Aromatics",
        instruction = step1Inst,
        suggestedTimerSeconds = 180,
        estimatedMinutes = 3,
        techniqueNote = "Keep heat moderate so aromatics turn fragrant without scorching.",
      ),
      RecipeStep(
        stepNumber = 2,
        title = "Sear & Combine",
        instruction = step2Inst,
        suggestedTimerSeconds = (cookMins - 4).coerceAtLeast(2) * 60,
        estimatedMinutes = (cookMins - 4).coerceAtLeast(2),
        techniqueNote = "Avoid overcrowding the pan for even browning.",
      ),
      RecipeStep(
        stepNumber = 3,
        title = "Finish & Plate",
        instruction = "Adjust seasoning to taste, add fresh herbs or citrus, then plate warm.",
        suggestedTimerSeconds = null,
        estimatedMinutes = 2,
      ),
    )

    val tags = buildSet {
      addAll(request.strictDietaryTags)
      addAll(request.dietaryPreferences)
      if (prepMins + cookMins <= 25) add(DietaryTag.QUICK)
    }.toList()

    val imgRes = com.example.core.ai.engine.VisualAssetManager.resolveBestFallbackDrawable(
      title,
      selectedIngredients.map { it.name },
      tags,
    )

    val draftRecipe = Recipe(
      id = "ai_demo_${System.currentTimeMillis()}",
      title = title,
      subtitle = "Simulated Demo Recipe (${request.mode.label} • ${request.budget.label}) — not live ERNIE 5.5 output.",
      cuisine = chosenCuisine,
      mealType = request.mealType ?: MealType.DINNER,
      cookMinutes = cookMins,
      prepMinutes = prepMins,
      defaultServings = request.servingCount.coerceIn(1, 24),
      difficulty = request.difficulty ?: RecipeDifficulty.EASY,
      dietaryTags = tags,
      imageRes = imgRes,
      ingredients = selectedIngredients,
      steps = steps,
      equipment = request.cookingEquipment.ifEmpty {
        listOf(request.cookingMethod?.takeIf { it.isNotBlank() } ?: "Large Skillet", "Chef's Knife")
      },
      isAiGenerated = true,
      isDevelopmentSample = true,
      nutritionIsEstimate = true,
      sourceAttribution = "Simulated Demo (ERNIE 5.5 Adapter Preview)",
      provenanceType = com.example.core.model.RecipeProvenanceType.AI_GENERATED,
      servingSuggestions = listOf("Serve warm with toasted flatbread or steamed grains.", "Finish with citrus zest just before plating."),
      storageGuidance = "Refrigerate leftovers in an airtight container within 2 hours and use within 3 days (estimate).",
      substitutionSuggestions = listOf("Use parsley or cilantro if fresh basil is unavailable.", "Swap olive oil with neutral cooking oil if preferred."),
      cookingTechniques = listOf("Aromatics Sweat", "Medium-High Pan Sear"),
      isNutritionVerified = false,
    )

    val computedNutrition = com.example.core.ai.engine.IngredientNutritionReferenceEngine
      .estimateFromIngredients(draftRecipe, draftRecipe.defaultServings)
    val recipe = draftRecipe.copy(
      nutritionEstimate = computedNutrition.perServing,
      estimatedCaloriesPerServing = computedNutrition.perServing.caloriesPerServing,
    )

    val safetyReport = SafetyValidationEngine.validateRecipe(
      recipe = recipe,
      allergies = request.allergies,
      strictDietaryTags = request.strictDietaryTags,
    )
    val ownedSet = (request.availableIngredients + request.inventoryItems + request.leftoverItems)
      .map { IngredientIntelligenceEngine.canonicalKey(it) }
      .toSet()

    return AiResult.Success(
      data = GeneratedRecipeResult(
        recipe = recipe,
        availableIngredientNames = selectedIngredients.filter { it.normalizedKey in ownedSet }.map { it.name },
        missingIngredientNames = selectedIngredients.filterNot { it.normalizedKey in ownedSet }.map { it.name },
        substitutionHints = recipe.substitutionSuggestions,
        visualGuidance = VisualGuidanceSpec(heroPromptHint = recipe.title, fallbackToCatalogImage = true),
        safetyReport = safetyReport,
        promptId = if (request.regenerationGoal != null) "recipe_regeneration" else "recipe_generation",
        promptVersion = "1.2.0",
        modeLimitationsNote = modeLimitations,
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
      safetyReport = safetyReport,
    )
  }
}

class DemoRecipeEditingAdapter : RecipeEditingProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5

  override suspend fun editRecipe(
    request: RecipeEditRequest,
    userPreferences: UserPreferences,
  ): AiResult<RecipeEditResult> {
    val orig = request.recipe
    var modifiedFields = listOf("subtitle")
    var updated = orig
    var untouched = orig.steps.map { it.stepNumber }

    when (request.operation) {
      RecipeEditOperation.REPLACE_INGREDIENT -> {
        val target = request.targetIngredientName?.trim().orEmpty()
        val replacement = request.replacementIngredientName?.trim().orEmpty()
        if (target.isNotBlank() && replacement.isNotBlank()) {
          val newIngs = orig.ingredients.map { ing ->
            if (ing.name.equals(target, ignoreCase = true) || ing.normalizedKey == IngredientIntelligenceEngine.canonicalKey(target)) {
              ing.copy(
                name = replacement.replaceFirstChar { it.uppercase() },
                normalizedKey = IngredientIntelligenceEngine.canonicalKey(replacement),
              )
            } else ing
          }
          val changedSteps = orig.steps.map { st ->
            if (st.instruction.contains(target, ignoreCase = true)) {
              st.copy(instruction = st.instruction.replace(target, replacement, ignoreCase = true))
            } else st
          }
          untouched = orig.steps.filterIndexed { i, st -> st.instruction == changedSteps[i].instruction }.map { it.stepNumber }
          updated = orig.copy(ingredients = newIngs, steps = changedSteps)
          modifiedFields = listOf("ingredients[$target -> $replacement]")
          return AiResult.Success(
            RecipeEditResult(
              updatedRecipe = updated,
              modifiedFields = modifiedFields,
              editSummary = "[Demo Selective Edit] Replaced \"$target\" with \"$replacement\" while keeping ${untouched.size} step(s) untouched.",
              untouchedStepNumbers = untouched,
            ),
            provenance = AiProvenance.DEMO_SIMULATED,
          )
        }
      }
      RecipeEditOperation.REGENERATE_TITLE -> {
        val altTitle = "${orig.cuisine} ${orig.ingredients.firstOrNull()?.name ?: "Kitchen"} Harvest Special [Demo]"
        updated = orig.copy(title = altTitle)
        modifiedFields = listOf("title")
      }
      RecipeEditOperation.REWRITE_STEP -> {
        val targetStep = request.targetStepNumber ?: 1
        val nextSteps = orig.steps.map { st ->
          if (st.stepNumber == targetStep) {
            st.copy(
              instruction = "Refined step $targetStep: ${st.instruction.trim().removeSuffix(".")}, keeping heat balanced and tasting before advancing.",
              techniqueNote = "Clarified cooking cue [Demo]",
            )
          } else st
        }
        untouched = orig.steps.filter { it.stepNumber != targetStep }.map { it.stepNumber }
        updated = orig.copy(steps = nextSteps)
        modifiedFields = listOf("step_$targetStep")
      }
      RecipeEditOperation.SIMPLIFY_INSTRUCTIONS -> {
        val nextSteps = orig.steps.map { st ->
          st.copy(
            instruction = st.instruction.split(".").firstOrNull()?.trim()?.takeIf { it.isNotBlank() }?.plus(".") ?: st.instruction,
            techniqueNote = "Simplified cue",
          )
        }
        untouched = emptyList()
        updated = orig.copy(steps = nextSteps)
        modifiedFields = listOf("steps")
      }
      RecipeEditOperation.REDUCE_PREP_TIME -> {
        val newPrep = (orig.prepMinutes * 0.6).toInt().coerceAtLeast(3)
        updated = orig.copy(
          prepMinutes = newPrep,
          subtitle = "${orig.subtitle} • Streamlined prep [Demo]",
        )
        modifiedFields = listOf("prepMinutes", "subtitle")
      }
      RecipeEditOperation.SUGGEST_TECHNIQUE -> {
        val altTech = listOf("Sheet-Pan Roast", "Gentle Steam-Sauté", "High-Heat Sear")
          .firstOrNull { it !in orig.cookingTechniques } ?: "Pan Roast"
        updated = orig.copy(cookingTechniques = (orig.cookingTechniques + altTech).distinct())
        modifiedFields = listOf("cookingTechniques")
      }
      RecipeEditOperation.ADJUST_SERVING_SUGGESTION -> {
        updated = orig.copy(
          servingSuggestions = listOf(
            "Plate in warmed shallow bowls with crisp greens and citrus wedges.",
            "Pair with crusty sourdough or herb rice.",
          ),
        )
        modifiedFields = listOf("servingSuggestions")
      }
      RecipeEditOperation.MAKE_QUICKER -> {
        val newCook = (orig.cookMinutes * 0.7).toInt().coerceAtLeast(8)
        updated = orig.copy(cookMinutes = newCook)
        modifiedFields = listOf("cookMinutes")
      }
      RecipeEditOperation.CHANGE_CUISINE -> {
        val c = request.targetCuisine?.takeIf { it.isNotBlank() } ?: "Fusion"
        updated = orig.copy(cuisine = c, subtitle = "${orig.subtitle} ($c Style [Demo])")
        modifiedFields = listOf("cuisine", "subtitle")
      }
      RecipeEditOperation.CHANGE_DIFFICULTY -> {
        updated = orig.copy(difficulty = request.targetDifficulty ?: RecipeDifficulty.EASY)
        modifiedFields = listOf("difficulty")
      }
      RecipeEditOperation.CHANGE_SERVINGS -> {
        val s = (request.targetServings ?: orig.defaultServings).coerceIn(1, 24)
        updated = orig.copy(defaultServings = s)
        modifiedFields = listOf("defaultServings")
      }
      RecipeEditOperation.ADAPT_TO_EQUIPMENT -> {
        val eq = request.targetEquipment.ifEmpty { listOf("Air Fryer", "Mixing Bowl") }
        updated = orig.copy(equipment = eq)
        modifiedFields = listOf("equipment")
      }
      else -> {
        updated = orig.copy(subtitle = "${orig.subtitle} [${request.operation.label} Demo]")
        modifiedFields = listOf("subtitle")
      }
    }

    return AiResult.Success(
      data = RecipeEditResult(
        updatedRecipe = updated.copy(lastModifiedAtMillis = System.currentTimeMillis()),
        modifiedFields = modifiedFields,
        editSummary = "[Demo] Applied ${request.operation.label} to ${modifiedFields.joinToString()} while keeping ${untouched.size} step(s) unchanged.",
        untouchedStepNumbers = untouched,
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
    )
  }
}

class DemoSubstitutionAdapter : SubstitutionProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5

  override suspend fun suggestSubstitutions(request: SubstitutionRequest): AiResult<List<SubstitutionOption>> {
    val key = IngredientIntelligenceEngine.canonicalKey(request.originalIngredient)
    val candidates = when (key) {
      "butter" -> listOf("Olive Oil" to 0.75, "Coconut Oil" to 1.0)
      "milk" -> listOf("Oat Milk" to 1.0, "Soy Milk" to 1.0)
      "feta" -> listOf("Goat Cheese" to 1.0, "Tofu Crumble" to 1.0)
      "tahini" -> listOf("Sunflower Seed Butter" to 1.0, "Greek Yogurt" to 1.0)
      "salmon" -> listOf("Firm Tofu" to 1.0, "Trout Fillet" to 1.0)
      "pasta" -> listOf("Quinoa" to 1.0, "Rice Noodles" to 1.0)
      "spinach" -> listOf("Kale" to 1.0, "Swiss Chard" to 1.0)
      "egg" -> listOf("Chia Seed Egg" to 1.0, "Silken Tofu" to 1.0)
      else -> listOf("Greek Yogurt" to 1.0, "Olive Oil" to 0.75)
    }
    val invKeys = request.userInventory.map { IngredientIntelligenceEngine.canonicalKey(it) }.toSet()
    val options = candidates.map { (name, ratio) ->
      val safety = SafetyValidationEngine.validateCandidateIngredient(name, request.allergies, request.strictDietaryTags)
      val inInv = IngredientIntelligenceEngine.canonicalKey(name) in invKeys
      SubstitutionOption(
        substituteName = name,
        replacementQuantity = request.requiredQuantity?.let { it * ratio },
        replacementUnit = request.unit,
        tasteImpact = if (inInv) "Available in your kitchen! Balanced flavor shift for ${request.recipeTitle}." else "Slight flavor shift suited for ${request.recipeTitle}.",
        textureImpact = if (ratio < 1.0) "Slightly lighter richness; adjust moisture slightly." else "Comparable body and mouthfeel.",
        cookingMethodImpact = "Compatible with ${request.cookingMethod.ifBlank { "standard prep" }}; watch heat gently on swap.",
        limitations = "Simulated demo suggestion — verify flavor balance & packaging labels.",
        safetyReport = safety,
        uncertaintyNote = if (safety.verdict != SafetyVerdict.PASSED_DETERMINISTIC_CHECKS) "Requires label verification" else null,
        requiresUserConfirmation = true,
      )
    }
    return AiResult.Success(options, provenance = AiProvenance.DEMO_SIMULATED)
  }
}

class DemoTranslationAdapter : TranslationProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5

  override suspend fun translateRecipe(recipe: Recipe, targetLanguageCode: String): AiResult<TranslatedRecipeResult> {
    val prefix = when (targetLanguageCode.lowercase()) {
      "es" -> "[ES Demo]"
      "fr" -> "[FR Demo]"
      "ur" -> "[UR Demo]"
      "ar" -> "[AR Demo]"
      else -> "[${targetLanguageCode.uppercase()} Demo]"
    }
    // Preserve canonical keys, baseQuantity, unit, timers, and temperatures intact.
    val translatedIngs = recipe.ingredients.map { ing ->
      ing.copy(
        preparationNote = if (ing.preparationNote.isBlank()) "" else "$prefix ${ing.preparationNote}",
      )
    }
    val translatedSteps = recipe.steps.map { step ->
      step.copy(
        title = "$prefix ${step.title}",
        instruction = "$prefix ${step.instruction}",
      )
    }
    return AiResult.Success(
      data = TranslatedRecipeResult(
        sourceRecipeId = recipe.id,
        targetLanguageCode = targetLanguageCode,
        translatedTitle = "$prefix ${recipe.title}",
        translatedSubtitle = "$prefix ${recipe.subtitle}",
        translatedIngredients = translatedIngs,
        translatedSteps = translatedSteps,
        substitutionGuidanceNotes = listOf("Measurements, units, timers, and temperatures preserved exactly."),
        preservedMeasurementsCheckPassed = true,
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
    )
  }
}

class DemoFoodUnderstandingAdapter : FoodUnderstandingProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_NEMOTRON
  override suspend fun assessVisualFreshness(
    ingredientName: String,
    averageLuma: Double,
    imageBytes: ByteArray?,
  ): AiResult<FreshnessAssessmentResult> {
    val lowLight = averageLuma < 45.0
    return AiResult.Success(
      data = FreshnessAssessmentResult(
        ingredientName = ingredientName,
        observation = if (lowLight) FreshnessObservation.UNABLE_TO_ASSESS else FreshnessObservation.FRESH_LOOKING,
        lightingUncertain = lowLight,
        imageQualityOk = !lowLight,
        visualExplanation = if (lowLight) {
          "[Demo] Lighting too dim to assess \"$ingredientName\" visually."
        } else {
          "[Demo] Surface color appears vibrant; confirm texture and aroma before eating."
        },
        confidenceTier = if (lowLight) ConfidenceTier.UNCERTAIN else ConfidenceTier.NEEDS_CONFIRMATION,
        requiresUserConfirmation = true,
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
    )
  }

  override suspend fun adviseStorageAndWaste(
    request: com.example.core.ai.validation.StorageAndWasteAdviceRequest,
  ): AiResult<com.example.core.ai.validation.StorageAndWasteAdviceResult> {
    val openNote = if (request.isOpened) "Reseal in an airtight container now that it is opened." else "Keep factory seal intact until prep."
    return AiResult.Success(
      data = com.example.core.ai.validation.StorageAndWasteAdviceResult(
        itemName = request.itemName,
        storageRecommendation = "[Demo AI] Store ${request.itemName} in ${request.storageLocationName}. $openNote",
        wastePreventionIdea = if (request.daysUntilRecordedDate != null && request.daysUntilRecordedDate <= 3) {
          "[Demo AI] Prioritize ${request.itemName} in tonight's skillet/soup batch or freeze portioned if suitable."
        } else {
          "[Demo AI] Rotate ${request.itemName} toward front of shelf for easier visibility."
        },
        leftoverReuseNote = "[Demo AI] Pair leftover portions with cooked grains or leafy salad.",
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
    )
  }
}

class DemoAssistantAdapter : KitchenAssistantProvider {
  override val providerId: String = AiProviderRegistry.PROVIDER_ERNIE_5_5
  private val fallback = LocalFallbackAssistantAdapter()

  override suspend fun answerCookingQuestion(request: CookingAssistantRequest): AiResult<CookingAssistantResponse> {
    val q = request.question.lowercase()
    val step = request.recipe.steps.firstOrNull { it.stepNumber == request.currentStepNumber }
    val safetyNote = buildString {
      if (listOf("chicken", "turkey", "poultry", "meat", "salmon", "fish", "egg", "temp", "cooked", "reheat").any { it in q }) {
        append("Verified temperature reference: Poultry/leftovers 165°F (74°C), fish/whole cuts 145°F (63°C), ground meat 160°F (71°C) via USDA/FDA guidelines. Always verify with a calibrated thermometer — never rely on color alone.")
      }
      if (request.allergies.isNotEmpty() || request.dietaryRestrictions.isNotEmpty()) {
        if (isNotEmpty()) append(" ")
        append("Active safety guards respected: ${(request.allergies.map { it.label } + request.dietaryRestrictions.map { it.label }).joinToString(", ")}.")
      }
    }.takeIf { it.isNotBlank() }

    val answer = when {
      q.contains("mean") || q.contains("explain") ->
        "[Demo Advisory — Step ${request.currentStepNumber}] \"${step?.title ?: "This step"}\" means: ${step?.instruction ?: "Follow the heat and timing cues shown."} Look for aroma and gentle sizzling rather than rushing high heat."
      q.contains("onion") && (q.contains("ready") || q.contains("done")) ->
        "[Demo Advisory] Onions are usually ready when translucent at the edges, softened cleanly with a gentle squeeze of a wooden spoon, and fragrant without dark burnt spots."
      q.contains("without an oven") || q.contains("no oven") ->
        "[Demo Advisory] Prepare without an oven by using a covered heavy-bottomed skillet over low-medium heat (checking bottom moisture every few minutes) or an air fryer for crisp finishes."
      q.contains("thick") || q.contains("sauce") ->
        "[Demo Advisory] On Step ${request.currentStepNumber}, loosen the sauce gradually with 1–2 tbsp warm water, stock, or safe liquid while stirring over low heat."
      q.contains("spicy") ->
        "[Demo Advisory] Balance excess heat in ${request.recipe.title} with lemon juice, extra safe base grains, or dairy-free yogurt depending on your dietary restrictions."
      q.contains("earlier") || q.contains("prep") ->
        "[Demo Advisory] For Step ${request.currentStepNumber} (${step?.title ?: "current step"}), chopping aromatics and measuring dry goods ahead works cleanly; keep chilled perishables refrigerated until cooking."
      q.contains("instead") || q.contains("replace") || q.contains("substitute") -> {
        val safeHints = com.example.core.intelligence.AdaptiveRecommendationEngine.safeIngredientSubstitutes(
          ingredientName = q,
          allergies = request.allergies,
          strictDietaryTags = request.dietaryRestrictions,
        )
        val suggestionStr = if (safeHints.isNotEmpty()) "Safe pantry ideas: ${safeHints.joinToString(", ")}." else "Open the Ingredient Substitution helper to confirm safe pantry swaps."
        "[Demo Advisory] $suggestionStr Check package labels before cooking for ${request.servings} servings."
      }
      q.contains("next") -> {
        val nextStep = request.recipe.steps.firstOrNull { it.stepNumber == request.currentStepNumber + 1 }
        if (nextStep != null) {
          "[Demo Advisory] Finish Step ${request.currentStepNumber} first; next up is Step ${nextStep.stepNumber}: \"${nextStep.title}\"."
        } else {
          "[Demo Advisory] You are on the final step (${request.currentStepNumber}). Once texture and safe temperatures are verified, tap Finish to review ingredients & notes."
        }
      }
      else ->
        "[Demo Advisory — Step ${request.currentStepNumber}] Keep ${request.availableEquipment.firstOrNull() ?: "your pan"} at steady medium heat and follow \"${step?.title ?: "this step"}\" closely."
    }

    return AiResult.Success(
      data = CookingAssistantResponse(
        answer = answer,
        safetyGuidanceNote = safetyNote,
        referencedStepNumber = request.currentStepNumber,
        followUpPrompts = listOf(
          "What does this cooking step mean?",
          "How do I know when onions are ready?",
          "Why is my sauce too thick?",
          "What should I do next?",
        ),
      ),
      provenance = AiProvenance.DEMO_SIMULATED,
    )
  }

  override suspend fun planKitchenCommand(
    commandText: String,
    activeRecipe: Recipe?,
    selectedIngredientNames: List<String>,
    inventoryNames: List<String>,
  ): AiResult<KitchenCommandPlan> {
    val lower = commandText.trim().lowercase()
    if (lower.contains("3 days") || lower.contains("meal") || lower.contains("suggest")) {
      return AiResult.Success(
        data = KitchenCommandPlan(
          originalCommand = commandText,
          intent = KitchenCommandIntent.MEAL_PLAN_SUGGESTION,
          summary = "[Demo Plan] 3-day suggestion prioritizing ${selectedIngredientNames.firstOrNull() ?: "your pantry staples"}:",
          proposedActions = listOf(
            ProposedKitchenAction(
              actionId = "act_plan_preview",
              description = "Preview 3-day dish lineup in Discover",
              isStateChanging = false,
              targetSummary = "No changes applied until confirmed",
            ),
          ),
          requiresConfirmation = false,
          guidanceItems = listOf(
            "Day 1: Herb-Roasted Salmon & Asparagus",
            "Day 2: Chickpea Quinoa Harvest Bowl",
            "Day 3: Garlic Lemon Pasta",
          ),
        ),
        provenance = AiProvenance.DEMO_SIMULATED,
      )
    }
    val local = fallback.planKitchenCommand(commandText, activeRecipe, selectedIngredientNames, inventoryNames)
    return if (local is AiResult.Success) {
      local.copy(provenance = AiProvenance.DEMO_SIMULATED)
    } else local
  }
}
