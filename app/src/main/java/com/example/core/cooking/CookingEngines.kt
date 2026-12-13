package com.example.core.cooking

import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.engine.VisualAssetManager
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.gateway.AiGateway
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.MeasurementLocalizationEngine
import com.example.core.model.ContextHelpAdvice
import com.example.core.model.ContextHelpTopic
import com.example.core.model.CookingSafetyItem
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionSummaryIntelligence
import com.example.core.model.CookingTimer
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.InventoryCategory
import com.example.core.model.Recipe
import com.example.core.model.StepTemperatureGuidance
import com.example.core.model.StructuredCookingStep
import com.example.core.model.StructuredStepIngredientRef
import com.example.core.model.TemperatureUnit
import com.example.core.model.UserPreferences
import com.example.core.model.VoiceCommandIntent
import com.example.core.model.VoiceCommandParseResult
import com.example.core.safety.FoodSafetyReferenceCatalog

/**
 * Intelligent Cooking Step Engine:
 * Adapts recipe steps cleanly for detail level, servings, measurement system, and safety references
 * without modifying or overwriting the source Recipe data.
 */
object CookingStepEngine {

  private val commonEquipmentKeywords = listOf(
    "skillet", "pan", "pot", "saucepan", "oven", "baking sheet", "sheet pan",
    "bowl", "knife", "cutting board", "whisk", "blender", "air fryer", "grill",
    "thermometer", "colander", "strainer",
  )

  private val techniqueKeywords = listOf(
    "simmer", "sauté", "saute", "roast", "bake", "sear", "boil", "whisk",
    "fold", "chop", "mince", "slice", "dice", "steam", "grill", "broil", "braise",
  )

  fun buildStructuredSteps(
    recipe: Recipe,
    servings: Int,
    preferences: UserPreferences,
    detailLevel: InstructionDetailLevel,
    stepNotes: Map<Int, String> = emptyMap(),
    completedSteps: Set<Int> = emptySet(),
  ): List<StructuredCookingStep> {
    val scalingReport = AdaptiveScalingEngine.scaleRecipe(recipe, servings)
    val scaledById = scalingReport.lines.associateBy { it.ingredientId }
    val targetTempUnit = preferences.localizationPreferences.temperatureUnit
    val measurementSystem = preferences.localizationPreferences.measurementSystem

    return recipe.steps.map { step ->
      val (adaptedText, tipNote) = AdaptiveRecommendationEngine.adaptStepForCookingPreference(
        step = step,
        detailLevel = detailLevel,
        targetTempUnit = targetTempUnit,
      )
      val lowerStep = "${step.title} ${step.instruction}".lowercase()

      // Identify ingredients referenced in this step
      val matchedIngredients = recipe.ingredients.filter { ing ->
        val tokens = ing.name.lowercase().split(" ").filter { it.length >= 3 }
        lowerStep.contains(ing.name.lowercase()) ||
          lowerStep.contains(ing.normalizedKey.lowercase()) ||
          tokens.any { lowerStep.contains(it) }
      }.ifEmpty {
        if (step.stepNumber == 1) recipe.ingredients.take(3) else emptyList()
      }

      val ingRefs = matchedIngredients.map { ing ->
        val scaledLine = scaledById[ing.id]
        val converted = MeasurementLocalizationEngine.convertIngredientQuantity(
          quantity = scaledLine?.scaledQuantity ?: ing.baseQuantity,
          unit = scaledLine?.scaledUnit ?: ing.unit,
          ingredientName = ing.name,
          targetSystem = measurementSystem,
        )
        StructuredStepIngredientRef(
          ingredientId = ing.id,
          name = ing.name,
          formattedQuantity = converted.formattedConverted.ifBlank { scaledLine?.formattedScaled ?: "to taste" },
          preparationAction = ing.preparationState.ifBlank { ing.preparationNote }.ifBlank { "prepped" },
          isOptional = ing.isOptional,
        )
      }

      val prepActions = buildList {
        matchedIngredients.mapNotNull { it.preparationState.ifBlank { it.preparationNote }.takeIf { p -> p.isNotBlank() } }
          .distinct()
          .forEach { add(it.replaceFirstChar { c -> c.uppercase() }) }
        if (isEmpty() && step.stepNumber == 1) add("Gather and measure highlighted ingredients")
      }

      val detectedTech = techniqueKeywords.firstOrNull { lowerStep.contains(it) }
        ?.replaceFirstChar { it.uppercase() }
        ?: recipe.cookingTechniques.firstOrNull()
        ?: "Prep & Cook"

      val detectedEquip = commonEquipmentKeywords.filter { lowerStep.contains(it) }
        .map { it.replaceFirstChar { c -> c.uppercase() } }
        .ifEmpty { recipe.equipment.take(2) }
        .distinct()

      val verifiedTemp = FoodSafetyReferenceCatalog.verifiedCookingTemperatureFor(
        "${step.title} ${step.instruction} ${matchedIngredients.joinToString(" ") { it.name }}",
      )
      val tempGuidance = verifiedTemp?.let { ref ->
        val valueText = if (targetTempUnit == TemperatureUnit.CELSIUS) {
          "${ref.celsius}°C (${ref.fahrenheit}°F)"
        } else {
          "${ref.fahrenheit}°F (${ref.celsius}°C)"
        }
        StepTemperatureGuidance(
          displayText = "Verified safe minimum for ${ref.foodGroup}: $valueText. ${ref.notes}",
          isVerifiedSafetyReference = true,
          sourceAttribution = ref.sourceAttribution,
        )
      }

      val safetyNotes = buildList {
        if (verifiedTemp != null) {
          add("Verify internal temperature with a calibrated food thermometer — color/appearance alone does not guarantee safety.")
        }
        if (matchedIngredients.any { it.category == com.example.core.model.IngredientCategory.MEAT_SEAFOOD }) {
          add("Prevent cross-contamination: wash hands, knives, and boards after touching raw protein.")
        }
        if (lowerStep.contains("oil") || lowerStep.contains("sear") || lowerStep.contains("boil")) {
          add("Turn pot handles inward and stand back slightly when adding ingredients to hot oil.")
        }
      }

      val visualRes = step.imageRes ?: if (recipe.imageRes != 0) recipe.imageRes else {
        VisualAssetManager.resolveBestFallbackDrawable(
          recipe.title,
          recipe.ingredients.map { it.name },
          recipe.dietaryTags,
        )
      }

      StructuredCookingStep(
        stepNumber = step.stepNumber,
        title = step.title,
        adaptedInstruction = adaptedText,
        rawInstruction = step.instruction,
        requiredIngredients = ingRefs,
        preparationActions = prepActions,
        cookingTechnique = detectedTech,
        requiredEquipment = detectedEquip,
        estimatedMinutes = step.estimatedMinutes ?: step.suggestedTimerSeconds?.let { (it / 60).coerceAtLeast(1) },
        suggestedTimerSeconds = step.suggestedTimerSeconds,
        temperatureGuidance = tempGuidance,
        visualRes = visualRes,
        visualDescription = "Visual guide for Step ${step.stepNumber}: ${step.title} (${recipe.title})",
        safetyNotes = safetyNotes,
        commonMistakesNote = inferCommonMistakes(detectedTech),
        tipNote = tipNote,
        isCompleted = step.stepNumber in completedSteps,
        personalNote = stepNotes[step.stepNumber].orEmpty(),
      )
    }
  }

  private fun inferCommonMistakes(technique: String): String = when (technique.lowercase()) {
    "sauté", "saute", "sear" -> "Overcrowding the pan traps steam instead of browning; leave small gaps or cook in batches."
    "simmer" -> "Boiling rapidly instead of a gentle simmer can toughen proteins or break dairy sauces."
    "roast", "bake" -> "Opening the oven door too often drops heat rapidly; check near the end of the range."
    "whisk", "fold" -> "Over-mixing knocks air out of batters or emulsified dressings; fold gently until just combined."
    else -> "Keep prep ingredients within arm's reach before applying high heat."
  }
}

/**
 * Advisory session intelligence — highlights unfinished prep, incomplete prior steps, and pending timers
 * without ever automatically skipping, advancing, or mutating the user's cooking session.
 */
object CookingSessionIntelligenceEngine {

  fun analyzeSession(
    recipe: Recipe,
    session: CookingSessionState,
    timers: List<CookingTimer>,
    prepChecklistItems: List<String>,
  ): CookingSessionSummaryIntelligence {
    val totalSteps = recipe.steps.size
    val currentStepNumber = (session.currentStepIndex + 1).coerceIn(1, totalSteps.coerceAtLeast(1))
    val incompletePrior = recipe.steps
      .map { it.stepNumber }
      .filter { it < currentStepNumber && it !in session.completedStepNumbers }

    val activeTimersCount = timers.count { it.isRunning || (!it.isCompleted && it.remainingSeconds > 0) }
    val unfinishedPrep = prepChecklistItems.count { it !in session.checkedPrepTasks }
    val uncheckedIngredients = recipe.ingredients.count { !it.isOptional && it.id !in session.checkedIngredientIds }

    val highestCompleted = session.completedStepNumbers.maxOrNull() ?: 0
    val suggestedStepIdx = when {
      incompletePrior.isNotEmpty() -> (incompletePrior.first() - 1).coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
      highestCompleted in 1 until totalSteps -> highestCompleted.coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
      else -> session.currentStepIndex.coerceIn(0, (totalSteps - 1).coerceAtLeast(0))
    }

    val nextSuggestion = when {
      incompletePrior.isNotEmpty() ->
        "Earlier step ${incompletePrior.joinToString(", ")} is still unmarked — tap Overview to revisit or confirm."
      activeTimersCount > 0 ->
        "$activeTimersCount timer(s) active — monitor until done before finishing."
      unfinishedPrep > 0 && session.currentStepIndex == 0 ->
        "$unfinishedPrep prep checklist item(s) remain before cooking."
      session.completedStepNumbers.size >= totalSteps ->
        "All $totalSteps steps marked complete — ready to wrap up & review ingredients."
      else ->
        "Continue Step $currentStepNumber (${recipe.steps.getOrNull(session.currentStepIndex)?.title ?: ""})."
    }

    return CookingSessionSummaryIntelligence(
      completedStepsCount = session.completedStepNumbers.size,
      totalStepsCount = totalSteps,
      incompletePriorSteps = incompletePrior,
      pendingTimersCount = activeTimersCount,
      unfinishedPrepItemsCount = unfinishedPrep,
      uncheckedIngredientsCount = uncheckedIngredients,
      suggestedResumeStepIndex = suggestedStepIdx,
      nextActionSuggestion = nextSuggestion,
    )
  }
}

/**
 * Deterministic multilingual-friendly Voice Command Parser.
 * Works completely offline on recognized speech transcripts without requiring cloud LLM calls.
 */
object VoiceCommandParserEngine {

  fun parse(transcript: String, activeTimers: List<CookingTimer> = emptyList()): VoiceCommandParseResult {
    val clean = transcript.trim()
    val lower = clean.lowercase()

    return when {
      listOf("stop voice", "stop listening", "turn off mic", "mic off", "mute", "band karo").any { it in lower } ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.STOP_VOICE,
          feedbackSpokenText = "Voice assistance stopped.",
        )
      listOf("next step", "next", "continue", "go forward", "agla step", "siguiente").any { it in lower } ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.NEXT_STEP,
          feedbackSpokenText = "Moving to the next step.",
        )
      listOf("previous step", "previous", "go back", "last step", "back step", "pichla step", "anterior").any { it in lower } ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.PREVIOUS_STEP,
          feedbackSpokenText = "Going back to the previous step.",
        )
      listOf("repeat", "say again", "read step", "again", "dobara", "repetir").any { it in lower } ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.REPEAT_INSTRUCTION,
          feedbackSpokenText = "Repeating current step instruction.",
        )
      listOf("pause timer", "stop timer", "hold timer", "timer roko").any { it in lower } ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.PAUSE_TIMER,
          feedbackSpokenText = "Pausing active timer.",
        )
      listOf("resume timer", "continue timer", "unpause timer").any { it in lower } ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.RESUME_TIMER,
          feedbackSpokenText = "Resuming paused timer.",
        )
      listOf("time left", "remaining time", "how much time", "timer status", "kitna time").any { it in lower } -> {
        val summary = if (activeTimers.isEmpty()) {
          "No active timers right now."
        } else {
          activeTimers.joinToString(", ") { t ->
            val m = t.remainingSeconds / 60
            val s = t.remainingSeconds % 60
            "${t.label}: ${m}m ${s}s"
          }
        }
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.QUERY_REMAINING_TIME,
          feedbackSpokenText = summary,
        )
      }
      listOf("start timer", "set timer", "timer for", "begin timer", "timer lagao").any { it in lower } -> {
        val minsMatch = Regex("""(\d{1,3})\s*(?:minute|minutes|min|mins|m)?""").find(lower)
        val mins = minsMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 240)
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.START_TIMER,
          extractedMinutes = mins,
          feedbackSpokenText = if (mins != null) "Starting a $mins-minute timer." else "Starting step timer.",
        )
      }
      else ->
        VoiceCommandParseResult(
          rawTranscript = clean,
          intent = VoiceCommandIntent.ASK_QUESTION,
          extractedQuestion = clean,
          feedbackSpokenText = "Asking cooking assistant: $clean",
        )
    }
  }
}

/**
 * Grounded Food Safety & Handling Guidance for Active Cooking.
 */
object CookingSafetyGuidanceEngine {

  fun buildCookingSafetyChecklist(recipe: Recipe): List<CookingSafetyItem> {
    val items = mutableListOf<CookingSafetyItem>()
    val categories = recipe.ingredients.map { InventoryCategory.fromIngredientCategory(it.category, it.normalizedKey) }.toSet()

    categories.forEach { cat ->
      val ref = FoodSafetyReferenceCatalog.referenceForCategory(cat)
      items.add(
        CookingSafetyItem(
          id = "safe_${ref.id}",
          categoryLabel = ref.title,
          guidance = ref.crossContaminationNote,
          sourceAttribution = "${ref.sourceAttribution} (${ref.lastReviewedDate})",
          isVerifiedReference = true,
        ),
      )
    }

    val rawProteins = recipe.ingredients.filter { it.category == com.example.core.model.IngredientCategory.MEAT_SEAFOOD }
    rawProteins.forEach { ing ->
      FoodSafetyReferenceCatalog.verifiedCookingTemperatureFor(ing.name)?.let { ref ->
        items.add(
          CookingSafetyItem(
            id = "temp_${ing.normalizedKey}",
            categoryLabel = "${ref.foodGroup} Minimum Internal Temp",
            guidance = "${ref.fahrenheit}°F / ${ref.celsius}°C — ${ref.notes}",
            sourceAttribution = ref.sourceAttribution,
            isVerifiedReference = true,
          ),
        )
      }
    }

    // Leftover cooling & reheating reminder (static USDA reference)
    val leftoverRef = FoodSafetyReferenceCatalog.referenceForCategory(InventoryCategory.LEFTOVERS)
    items.add(
      CookingSafetyItem(
        id = "safe_leftovers_cooling",
        categoryLabel = "Post-Cook Leftover Cooling & Reheating",
        guidance = "${leftoverRef.unopenedGuidance} ${leftoverRef.openedGuidance} Never judge food safety by color or smell alone.",
        sourceAttribution = "${leftoverRef.sourceAttribution} (${leftoverRef.lastReviewedDate})",
        isVerifiedReference = true,
      ),
    )

    return items.distinctBy { it.id }
  }
}

/**
 * Context-Aware Step Help Engine: blends deterministic offline culinary/safety explanations
 * with configurable AiGateway responses, never mislabeling AI output as verified food-safety policy.
 */
object ContextHelpEngine {

  suspend fun generateContextualHelp(
    topic: ContextHelpTopic,
    recipe: Recipe,
    step: StructuredCookingStep,
    preferences: UserPreferences,
    aiGateway: AiGateway,
  ): ContextHelpAdvice {
    if (topic == ContextHelpTopic.REPEAT_INSTRUCTION) {
      return ContextHelpAdvice(
        topic = topic,
        stepNumber = step.stepNumber,
        title = "Step ${step.stepNumber}: ${step.title}",
        content = step.adaptedInstruction,
        provenanceLabel = "Local Recipe Instruction",
        isVerifiedSafetyGuidance = false,
      )
    }

    if (topic == ContextHelpTopic.TRANSLATE_INSTRUCTION) {
      return when (val res = aiGateway.translateRecipe(recipe, preferences.languagePreferences.languageCode)) {
        is AiResult.Success -> {
          val translatedStep = res.data.translatedSteps.firstOrNull { it.stepNumber == step.stepNumber }
          ContextHelpAdvice(
            topic = topic,
            stepNumber = step.stepNumber,
            title = "Translated (${preferences.languagePreferences.languageCode.uppercase()})",
            content = translatedStep?.instruction ?: step.adaptedInstruction,
            provenanceLabel = res.provenance.label,
            isVerifiedSafetyGuidance = false,
          )
        }
        is AiResult.Failure -> ContextHelpAdvice(
          topic = topic,
          stepNumber = step.stepNumber,
          title = "Translation Unavailable",
          content = "${res.failure.message}\n\nOriginal Step: ${step.adaptedInstruction}",
          provenanceLabel = "Offline Fallback",
          isVerifiedSafetyGuidance = false,
        )
      }
    }

    // Deterministic grounded help works offline immediately; enriched via KitchenAssistantProvider if Demo/Real mode is active
    val question = when (topic) {
      ContextHelpTopic.EXPLAIN_STEP -> "What does cooking step ${step.stepNumber} (${step.title}) mean?"
      ContextHelpTopic.SIMPLIFY_INSTRUCTION -> "Simplify step ${step.stepNumber}: ${step.rawInstruction}"
      ContextHelpTopic.SHOW_TECHNIQUE -> "Explain the ${step.cookingTechnique} technique for step ${step.stepNumber}."
      ContextHelpTopic.PREP_INGREDIENT -> "How should I prep the ingredients for step ${step.stepNumber}?"
      ContextHelpTopic.EQUIPMENT_ALTERNATIVE -> "What equipment alternatives work for ${step.requiredEquipment.joinToString()} in step ${step.stepNumber}?"
      ContextHelpTopic.COMMON_MISTAKES -> "What common mistakes should I avoid in step ${step.stepNumber}?"
      ContextHelpTopic.CORRECTIVE_ACTION -> "How can I fix common issues during step ${step.stepNumber}?"
      ContextHelpTopic.TRANSLATE_INSTRUCTION, ContextHelpTopic.REPEAT_INSTRUCTION -> ""
    }

    val gatewayResp = aiGateway.askCookingAssistant(
      CookingAssistantRequest(
        question = question,
        recipe = recipe,
        currentStepNumber = step.stepNumber,
        servings = recipe.defaultServings,
        activeTimerLabels = emptyList(),
        availableEquipment = step.requiredEquipment.ifEmpty { recipe.equipment },
        dietaryRestrictions = preferences.strictDietaryTags,
        allergies = preferences.allergies,
      ),
    )

    val deterministicFallback = buildDeterministicStepHelp(topic, step)

    return if (gatewayResp is AiResult.Success && gatewayResp.provenance != AiProvenance.NOT_CONFIGURED) {
      ContextHelpAdvice(
        topic = topic,
        stepNumber = step.stepNumber,
        title = "${topic.label} — Step ${step.stepNumber}",
        content = "${gatewayResp.data.answer}\n\nLocal Step Reference: $deterministicFallback",
        provenanceLabel = "${gatewayResp.provenance.label} (Advisory)",
        isVerifiedSafetyGuidance = false,
        safetyDisclaimer = gatewayResp.data.safetyGuidanceNote
          ?: "AI-generated culinary help is advisory only and is not verified food-safety advice.",
      )
    } else {
      ContextHelpAdvice(
        topic = topic,
        stepNumber = step.stepNumber,
        title = "${topic.label} — Step ${step.stepNumber}",
        content = deterministicFallback,
        provenanceLabel = "Offline Step Intelligence",
        isVerifiedSafetyGuidance = step.temperatureGuidance != null && topic == ContextHelpTopic.EXPLAIN_STEP,
        safetyDisclaimer = step.safetyNotes.firstOrNull(),
      )
    }
  }

  private fun buildDeterministicStepHelp(topic: ContextHelpTopic, step: StructuredCookingStep): String = when (topic) {
    ContextHelpTopic.EXPLAIN_STEP ->
      "Focus on \"${step.cookingTechnique}\": ${step.adaptedInstruction}" +
        (step.tipNote?.let { "\n\nTip: $it" }.orEmpty())
    ContextHelpTopic.SIMPLIFY_INSTRUCTION -> {
      val ingList = step.requiredIngredients.joinToString(", ") { "${it.name} (${it.formattedQuantity})" }
      "Quick action: ${step.rawInstruction.split(". ").firstOrNull() ?: step.rawInstruction}" +
        if (ingList.isNotBlank()) "\nIngredients needed here: $ingList." else ""
    }
    ContextHelpTopic.SHOW_TECHNIQUE ->
      "Technique (${step.cookingTechnique}): " + when (step.cookingTechnique.lowercase()) {
        "simmer" -> "Keep gentle small bubbles rising occasionally — avoid a rolling boil so texture stays tender."
        "sauté", "saute", "sear" -> "Preheat the pan before adding oil, then cook uncovered until edges turn fragrant and lightly golden."
        "roast", "bake" -> "Spread ingredients in a single layer with room for hot air circulation."
        else -> step.tipNote ?: "Keep heat moderate and watch aroma, sizzle sound, and texture rather than clock alone."
      }
    ContextHelpTopic.PREP_INGREDIENT ->
      if (step.requiredIngredients.isEmpty()) {
        "No new ingredients are introduced on this step; check utensils and heat before continuing."
      } else {
        step.requiredIngredients.joinToString("\n") { ref ->
          "• ${ref.name} (${ref.formattedQuantity}): prepare as ${ref.preparationAction}."
        }
      }
    ContextHelpTopic.EQUIPMENT_ALTERNATIVE -> {
      val eq = step.requiredEquipment.firstOrNull()?.lowercase().orEmpty()
      when {
        "oven" in eq -> "No oven? Use a covered heavy skillet over low heat or an air fryer (reduce time by ~20% and check doneness early)."
        "whisk" in eq -> "No whisk? Two forks or shaking dressings in a tight lidded jar works cleanly."
        "blender" in eq -> "No blender? Mash smoothly with a fork or use a finely minced paste."
        else -> "You can substitute a comparable heavy-bottomed pan or heatproof dish with careful heat monitoring."
      }
    }
    ContextHelpTopic.COMMON_MISTAKES -> step.commonMistakesNote
    ContextHelpTopic.CORRECTIVE_ACTION ->
      "If sticking or browning too fast: lower heat immediately and add 1–2 tbsp water or broth.\n" +
        "If sauce looks too watery: simmer uncovered 2–3 minutes.\n" +
        "If over-seasoned: balance with lemon juice, plain grains, or unsalted broth."
    else -> step.adaptedInstruction
  }
}
