package com.example.core.intelligence

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.model.AllergyOption
import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.BehavioralSignalType
import com.example.core.model.CookingSkillLevel
import com.example.core.model.DashboardWidgetConfig
import com.example.core.model.DashboardWidgetType
import com.example.core.model.DietaryTag
import com.example.core.model.InferredPreference
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.PersonalizationContext
import com.example.core.model.PersonalizationSection
import com.example.core.model.RankedRecipeRecommendation
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeMatchResult
import com.example.core.model.RecipeStep
import com.example.core.model.TemperatureUnit
import com.example.core.model.UserPreferences

/**
 * Centralized Phase 10 personalization, context caching, recommendation ranking,
 * discovery diversity, ingredient suggestions, waste prioritization, and adaptive cooking guidance.
 */
object AdaptiveRecommendationEngine {

  @Volatile
  private var cachedContext: PersonalizationContext? = null

  fun invalidateCache() {
    cachedContext = null
  }

  fun buildContext(
    preferences: UserPreferences,
    inferredPreferences: List<InferredPreference> = emptyList(),
    signals: List<BehavioralSignalRecord> = emptyList(),
    feedbackMap: Map<String, Int> = emptyMap(),
    inventoryItems: List<InventoryItem> = emptyList(),
    recentlyViewedIds: List<String> = emptyList(),
    nowMs: Long = System.currentTimeMillis(),
  ): PersonalizationContext {
    val activeInv = inventoryItems.filter { !it.isArchived && it.activeBatches.isNotEmpty() }
    val invKeys = activeInv.map { it.canonicalKey.lowercase() }.toSet()
    val urgentKeys = activeInv.filter { item ->
      item.activeBatches.any { batch ->
        val st = FreshnessIntelligence.evaluateBatchStatus(batch, nowMs)
        st == InventoryFreshnessStatus.USE_SOON || st == InventoryFreshnessStatus.EXPIRED
      }
    }.map { it.canonicalKey.lowercase() }.toSet()

    val hash = listOf(
      preferences.preferenceVersion,
      preferences.personalizationEnabled,
      preferences.privacyAndLearningSettings.behavioralLearningEnabled,
      preferences.allergies.sortedBy { it.name }.joinToString(","),
      preferences.strictDietaryTags.sortedBy { it.name }.joinToString(","),
      preferences.favoriteCuisines.sorted().joinToString(","),
      preferences.cookingPreferences.hashCode(),
      preferences.regionalPreferences.countryCode,
      preferences.languagePreferences.languageCode,
      inferredPreferences.size,
      signals.size,
      feedbackMap.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" },
      invKeys.sorted().joinToString(","),
      urgentKeys.sorted().joinToString(","),
      recentlyViewedIds.take(4).joinToString(","),
    ).joinToString("|")

    cachedContext?.takeIf { it.contextHash == hash }?.let { return it }

    val learningAllowed = preferences.personalizationEnabled && preferences.privacyAndLearningSettings.behavioralLearningEnabled
    val activeInferred = if (learningAllowed) inferredPreferences.filter { !it.isSuppressedByUser } else emptyList()

    val cuisineAff = activeInferred
      .filter { it.domain == "cuisine" }
      .associate { it.key.lowercase() to it.score }

    val ingAff = activeInferred
      .filter { it.domain == "ingredient" }
      .associate { it.key.lowercase() to it.score }

    val inferredMaxDur = activeInferred.firstOrNull { it.domain == "duration" }?.key?.toIntOrNull()
    val effectiveMaxDuration = preferences.cookingPreferences.maxPreferredDurationMinutes
      ?: if (learningAllowed) inferredMaxDur else null

    val suppressedRecipes = feedbackMap.filterValues { it < 0 }.keys
    val boostedRecipes = feedbackMap.filterValues { it > 0 }.keys
    val recentCookedOrShown = signals
      .filter { it.signalType == BehavioralSignalType.RECIPE_COOKED && (nowMs - it.recordedAtMillis) < 3L * 86_400_000L }
      .map { it.targetKey }
      .toSet() + recentlyViewedIds.take(2).toSet()

    val seasonal = if (preferences.regionalPreferences.seasonalAwarenessEnabled) {
      RegionalCookingIntelligence.seasonalIngredientsForMonth(preferences.regionalPreferences.countryCode)
    } else emptyList()

    val ctx = PersonalizationContext(
      contextHash = hash,
      preferences = preferences,
      effectiveAllergies = preferences.allergies,
      effectiveStrictDiets = preferences.strictDietaryTags,
      effectiveLanguageCode = preferences.languagePreferences.languageCode,
      effectiveRegionCode = preferences.regionalPreferences.countryCode,
      inferredCuisineAffinity = cuisineAff,
      inferredIngredientAffinity = ingAff,
      suppressedRecipeIds = suppressedRecipes,
      boostedRecipeIds = boostedRecipes,
      preferredMaxDurationMinutes = effectiveMaxDuration,
      seasonalKeywords = seasonal,
      activeInventoryKeys = invKeys,
      urgentExpiryKeys = urgentKeys,
      recentlyCookedOrShownIds = recentCookedOrShown,
      generatedAtMillis = nowMs,
    )
    cachedContext = ctx
    return ctx
  }

  /**
   * Deterministic ranking respecting strict allergies & strict diets above ALL preferences and behaviors.
   */
  fun rankRecipes(
    matches: List<RecipeMatchResult>,
    context: PersonalizationContext,
    savedRecipeIds: Set<String> = emptySet(),
    filterByStrictRules: Boolean = true,
  ): List<RankedRecipeRecommendation> {
    val prefs = context.preferences
    val cookPrefs = prefs.cookingPreferences

    val safePool = if (filterByStrictRules) {
      matches.filter { match ->
        val report = SafetyValidationEngine.validateRecipe(
          recipe = match.recipe,
          allergies = context.effectiveAllergies,
          strictDietaryTags = context.effectiveStrictDiets,
          flexibleDietaryTags = prefs.flexibleDietaryTags,
        )
        val hasCustomViolation = hasCustomDietaryConflict(match.recipe, prefs.customDietaryNotes)
        report.verdict != SafetyVerdict.BLOCKED && match.allergyWarnings.isEmpty() && !hasCustomViolation
      }
    } else matches

    if (!prefs.personalizationEnabled || !prefs.privacyAndLearningSettings.personalizedRecommendationsEnabled) {
      return safePool.sortedWith(
        compareByDescending<RecipeMatchResult> { it.allergyWarnings.isEmpty() }
          .thenByDescending { it.availabilityPercent }
          .thenBy { it.recipe.totalMinutes },
      ).map { match ->
        RankedRecipeRecommendation(
          matchResult = match,
          score = match.availabilityPercent.toDouble(),
          personalizationReasons = listOf("Standard order (Personalization paused)"),
          usedSignals = emptyList(),
        )
      }
    }

    val seenCuisineCounts = mutableMapOf<String, Int>()
    val rawScored = safePool.map { match ->
      val r = match.recipe
      var score = 0.0
      val reasons = mutableListOf<String>()
      val signalsUsed = mutableListOf<String>()

      // 1. Pantry & urgency relevance
      if (match.availabilityPercent > 0) {
        score += match.availabilityPercent * 0.45
        reasons.add("Matches ${match.availableRequiredCount} of ${match.requiredCount} required ingredients")
        signalsUsed.add("inventory_match")
      }
      val usesUrgentItem = r.ingredients.any {
        IngredientIntelligenceEngine.canonicalKey(it.name) in context.urgentExpiryKeys
      }
      if (usesUrgentItem) {
        score += 22.0
        reasons.add("Helps use soon-to-expire inventory")
        signalsUsed.add("freshness_priority")
      }

      // 2. Explicit Cooking Preferences
      if (cookPrefs.enabled) {
        if (r.cuisine in prefs.favoriteCuisines || r.cuisine in prefs.regionalPreferences.regionalCuisineInterest) {
          score += 18.0
          reasons.add("Matches your ${r.cuisine} preference")
          signalsUsed.add("explicit_cuisine")
        }
        if (r.mealType in cookPrefs.preferredMealTypes) {
          score += 10.0
          signalsUsed.add("explicit_meal_type")
        }
        context.preferredMaxDurationMinutes?.let { maxMin ->
          if (r.totalMinutes <= maxMin) {
            score += 12.0
            reasons.add("Ready within ${maxMin}m preference")
            signalsUsed.add("duration_preference")
          } else if (r.totalMinutes > maxMin + 20) {
            score -= 8.0
          }
        }
        if (cookPrefs.preferredDifficulties.isNotEmpty() && r.difficulty in cookPrefs.preferredDifficulties) {
          score += 6.0
        } else if (cookPrefs.skillLevel == CookingSkillLevel.BEGINNER && r.difficulty == RecipeDifficulty.EASY) {
          score += 8.0
          reasons.add("Great for your skill level")
        }
        val ingNamesLower = r.ingredients.map { it.name.lowercase() }
        val likedHits = cookPrefs.preferredIngredients.count { prefIng ->
          ingNamesLower.any { it.contains(prefIng.lowercase()) }
        }
        if (likedHits > 0) {
          score += likedHits * 7.0
          reasons.add("Includes preferred ingredients")
          signalsUsed.add("preferred_ingredients")
        }
        val dislikedHits = cookPrefs.dislikedIngredients.count { badIng ->
          ingNamesLower.any { it.contains(badIng.lowercase()) }
        }
        if (dislikedHits > 0) {
          score -= dislikedHits * 30.0
          reasons.add("Contains disliked ingredient")
        }
        if (r.equipment.isNotEmpty() && r.equipment.all { eq -> cookPrefs.availableEquipment.any { it.equals(eq, ignoreCase = true) } }) {
          score += 5.0
        }
      }

      // 3. Flexible dietary preferences
      val flexMatches = r.dietaryTags.count { it in prefs.flexibleDietaryTags }
      if (flexMatches > 0) {
        score += flexMatches * 8.0
        reasons.add("Aligns with flexible dietary style")
      }

      // 4. Behavioral signals & explicit thumbs feedback
      val cuisineAffinity = context.inferredCuisineAffinity[r.cuisine.lowercase()] ?: 0.0
      if (cuisineAffinity > 0.3 && r.cuisine !in prefs.favoriteCuisines) {
        score += (cuisineAffinity * 5.0).coerceAtMost(14.0)
        reasons.add("Based on your recent ${r.cuisine} cooking")
        signalsUsed.add("behavioral_cuisine")
      }
      val ingAffinityScore = r.ingredients.sumOf {
        context.inferredIngredientAffinity[it.normalizedKey.lowercase()] ?: 0.0
      }
      if (ingAffinityScore > 0.5) {
        score += (ingAffinityScore * 3.5).coerceAtMost(12.0)
        signalsUsed.add("behavioral_ingredients")
      }
      if (r.id in savedRecipeIds) {
        score += 4.0
        signalsUsed.add("saved_recipe")
      }
      if (r.id in context.boostedRecipeIds) {
        score += 18.0
        reasons.add("Boosted by your feedback")
        signalsUsed.add("feedback_thumbs_up")
      }
      val hasDownvote = r.id in context.suppressedRecipeIds
      if (hasDownvote) {
        score -= 45.0
        reasons.add("Shown lower due to your feedback")
        signalsUsed.add("feedback_thumbs_down")
      }

      // 5. Seasonal & Regional relevance
      val seasonalHits = context.seasonalKeywords.count { kw ->
        r.ingredients.any { it.name.lowercase().contains(kw) }
      }
      if (seasonalHits > 0) {
        score += seasonalHits * 4.5
        reasons.add("Features seasonal ingredients")
        signalsUsed.add("seasonal")
      }

      // 6. Mild staleness avoidance for very recently cooked/viewed items so recommendations rotate naturally
      if (r.id in context.recentlyCookedOrShownIds) {
        score -= 6.0
      }

      RankedRecipeRecommendation(
        matchResult = match,
        score = score,
        personalizationReasons = reasons.distinct().ifEmpty { listOf("Curated match in Zestory catalog") },
        usedSignals = signalsUsed.distinct(),
        isDiscoveryDiversified = false,
        hasFeedbackDownvote = hasDownvote,
      )
    }.sortedByDescending { it.score }

    // Gentle diversity pass: penalize 3rd+ consecutive item of the same cuisine slightly
    return rawScored.map { item ->
      val c = item.matchResult.recipe.cuisine
      val count = seenCuisineCounts[c] ?: 0
      seenCuisineCounts[c] = count + 1
      if (count >= 2 && item.score > 0) {
        item.copy(score = item.score - (count * 4.0), isDiscoveryDiversified = true)
      } else item
    }.sortedByDescending { it.score }
  }

  fun buildDiscoverySections(
    ranked: List<RankedRecipeRecommendation>,
    context: PersonalizationContext,
  ): List<PersonalizationSection> {
    if (ranked.isEmpty()) return emptyList()
    val visibleRanked = ranked.filterNot { it.hasFeedbackDownvote }.ifEmpty { ranked }

    val forYou = visibleRanked.take(6)
    val kitchenReady = visibleRanked.filter { it.matchResult.availabilityPercent >= 40 }.take(6)
    val quickPicks = visibleRanked.filter { it.matchResult.recipe.totalMinutes <= 25 }.take(6)
    val favoriteCuisinesLower = context.preferences.favoriteCuisines.map { it.lowercase() }.toSet()
    val exploreNew = visibleRanked
      .filter { it.matchResult.recipe.cuisine.lowercase() !in favoriteCuisinesLower }
      .ifEmpty { visibleRanked.reversed() }
      .take(6)

    return buildList {
      add(
        PersonalizationSection(
          id = "for_you",
          title = "Personalized For You",
          subtitle = "Ranked safely around your preferences & kitchen stock",
          items = forYou,
        ),
      )
      if (kitchenReady.isNotEmpty()) {
        add(
          PersonalizationSection(
            id = "kitchen_ready",
            title = "Best From Your Kitchen",
            subtitle = "Prioritizes available & expiring-soon ingredients",
            items = kitchenReady,
          ),
        )
      }
      if (quickPicks.isNotEmpty()) {
        add(
          PersonalizationSection(
            id = "quick_meals",
            title = "Quick & Approachable",
            subtitle = "25 minutes or less",
            items = quickPicks,
          ),
        )
      }
      if (exploreNew.isNotEmpty()) {
        add(
          PersonalizationSection(
            id = "explore_new",
            title = "Fresh Discovery",
            subtitle = "Diverse flavors outside your usual picks",
            items = exploreNew,
          ),
        )
      }
    }
  }

  fun hasCustomDietaryConflict(recipe: Recipe, customNotes: Set<String>): Boolean {
    if (customNotes.isEmpty()) return false
    val lowerIngs = recipe.ingredients.map { it.name.lowercase() }
    return customNotes.any { note ->
      val cleaned = note.trim().lowercase()
        .removePrefix("no ")
        .removePrefix("avoid ")
        .removeSuffix("-free")
        .trim()
      cleaned.length >= 3 && lowerIngs.any { it.contains(cleaned) }
    }
  }

  fun adaptStepForCookingPreference(
    step: RecipeStep,
    detailLevel: InstructionDetailLevel,
    targetTempUnit: TemperatureUnit,
  ): Pair<String, String?> {
    val localizedInstruction = MeasurementLocalizationEngine.localizeTemperaturesInText(step.instruction, targetTempUnit)
    return when (detailLevel) {
      InstructionDetailLevel.BEGINNER_DETAILED -> {
        val extraTip = step.techniqueNote ?: "Take your time—verify heat & texture cues before moving to the next step."
        val durationHint = step.suggestedTimerSeconds?.let { " (Suggested timer: ${it / 60} min)" }.orEmpty()
        "$localizedInstruction$durationHint" to extraTip
      }
      InstructionDetailLevel.STANDARD -> localizedInstruction to step.techniqueNote
      InstructionDetailLevel.CONCISE -> {
        val firstSentence = localizedInstruction.split(". ").firstOrNull()?.trimEnd('.')?.plus(".") ?: localizedInstruction
        firstSentence to null
      }
    }
  }

  fun adaptHomeWidgetOrder(
    widgets: List<DashboardWidgetConfig>,
    preferences: UserPreferences,
    expiringCount: Int,
    upcomingMealsCount: Int,
    openTasksCount: Int,
  ): List<DashboardWidgetConfig> {
    if (!preferences.personalizationEnabled || !preferences.privacyAndLearningSettings.adaptiveHomeOrderingEnabled) {
      return widgets.sortedBy { it.orderIndex }
    }
    return widgets.sortedWith(
      compareByDescending<DashboardWidgetConfig> { cfg ->
        var priorityBoost = 0
        if (cfg.widgetType == DashboardWidgetType.EXPIRING_SOON && expiringCount > 0) priorityBoost += 50
        if (cfg.widgetType == DashboardWidgetType.FRESHNESS_OVERVIEW && expiringCount > 0) priorityBoost += 40
        if (cfg.widgetType == DashboardWidgetType.UPCOMING_MEALS && upcomingMealsCount > 0) priorityBoost += 25
        if (cfg.widgetType == DashboardWidgetType.KITCHEN_TASKS && openTasksCount > 0) priorityBoost += 20
        if (cfg.widgetType == DashboardWidgetType.RECIPE_SUGGESTIONS && preferences.favoriteCuisines.isNotEmpty()) priorityBoost += 15
        priorityBoost
      }.thenBy { it.orderIndex },
    )
  }

  fun safeIngredientSubstitutes(
    ingredientName: String,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
  ): List<String> {
    val key = IngredientIntelligenceEngine.canonicalKey(ingredientName)
    val candidates = when {
      key.contains("milk") -> listOf("oat milk", "almond milk", "soy milk", "coconut milk")
      key.contains("butter") -> listOf("olive oil", "avocado oil", "plant-based butter")
      key.contains("cheese") || key.contains("feta") || key.contains("parmesan") -> listOf("nutritional yeast", "dairy-free cheese", "tofu crumble")
      key.contains("flour") || key.contains("pasta") -> listOf("rice flour", "oat flour", "gluten-free pasta", "quinoa")
      key.contains("peanut") -> listOf("sunflower seed butter", "tahini", "roasted chickpeas")
      key.contains("cream") -> listOf("coconut cream", "cashew cream", "silken tofu blend")
      else -> listOf("seasonal vegetables", "olive oil & herbs")
    }
    return candidates.filter { cand ->
      SafetyValidationEngine.validateCandidateIngredient(cand, allergies, strictDietaryTags).verdict != SafetyVerdict.BLOCKED
    }
  }
}
