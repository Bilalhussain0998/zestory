package com.example.core.intelligence

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.ai.validation.SemanticSearchQueryPlan
import com.example.core.model.AllergyOption
import com.example.core.model.AvailabilityFilter
import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.BehavioralSignalType
import com.example.core.model.CuratedDiscoverCollection
import com.example.core.model.DietaryTag
import com.example.core.model.IngredientDiscoveryGroup
import com.example.core.model.IngredientMatchMode
import com.example.core.model.MealType
import com.example.core.model.ParsedSearchIntent
import com.example.core.model.PersonalizationContext
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeFilter
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeMatchResult
import com.example.core.model.RichSearchResult
import com.example.core.model.SearchSortOption
import com.example.core.model.TrendScope
import com.example.core.model.TrendingRecipeEntry
import com.example.core.model.UserPreferences
import com.example.core.model.VisualSearchAnalysis
import com.example.core.model.VisualSearchCandidate
import com.example.core.network.IngredientIdentityResolver
import java.util.Calendar
import kotlin.math.abs

/**
 * Reusable search provider abstraction so local deterministic indexing can later swap/combine
 * cleanly with remote semantic/vector search backends without changing UI or ViewModels.
 */
interface RecipeSearchProvider {
  fun parseNaturalLanguageQuery(
    rawQuery: String,
    userPreferences: UserPreferences,
    aiPlan: SemanticSearchQueryPlan? = null,
  ): ParsedSearchIntent

  fun search(
    recipes: List<Recipe>,
    intent: ParsedSearchIntent,
    filter: RecipeFilter,
    sortOption: SearchSortOption,
    ownedIngredientKeys: Set<String>,
    urgentInventoryKeys: Set<String>,
    userPreferences: UserPreferences,
    personalizationContext: PersonalizationContext? = null,
    engagementCounts: Map<String, Int> = emptyMap(),
    hiddenRecipeIds: Set<String> = emptySet(),
    similarToRecipeId: String? = null,
    differentFromRecipeIds: Set<String> = emptySet(),
  ): List<RichSearchResult>
}

object LocalRecipeSearchEngine : RecipeSearchProvider {

  private val fillerWords = setOf(
    "what", "can", "i", "cook", "make", "with", "using", "use", "and", "or", "the", "a", "an",
    "for", "me", "my", "find", "show", "recipes", "recipe", "meals", "meal", "dishes", "dish", "food",
    "foods", "ingredient", "ingredients", "item", "items", "stock", "pantry", "fridge", "kitchen",
    "leftover", "leftovers", "left", "available", "have", "got", "some", "something", "anything",
    "in", "on", "at", "to", "from", "under", "less", "than", "minutes", "minute", "mins", "min",
    "that", "which", "need", "needs", "attention", "soon", "expiring", "expire", "about",
    "traditional", "authentic", "style", "homemade", "please", "want", "ideas", "options", "of",
  )

  private val bilingualIngredientAliases: Map<String, List<String>> = mapOf(
    "potato" to listOf("potatoes", "aloo", "alu", "pomme de terre", "patata"),
    "egg" to listOf("eggs", "anda", "anday", "huevo", "oeuf"),
    "chicken" to listOf("murghi", "murgi", "pollo", "poulet"),
    "tomato" to listOf("tomatoes", "tamatar", "pomodoro", "tomate"),
    "onion" to listOf("onions", "pyaz", "piyaz", "cebolla", "oignon"),
    "spinach" to listOf("palak", "espinacas"),
    "garlic" to listOf("lehsan", "lahsun", "ajo", "ail"),
    "lemon" to listOf("nimbu", "limon", "citron"),
    "cilantro" to listOf("coriander", "dhania", "dhaniya"),
    "eggplant" to listOf("aubergine", "brinjal", "baingan"),
    "zucchini" to listOf("courgette", "tori"),
    "chickpeas" to listOf("chana", "garbanzo", "garbanzos"),
    "yogurt" to listOf("dahi", "curd", "greek yogurt"),
    "butter" to listOf("makkhan", "mantequilla", "beurre"),
    "salmon" to listOf("fish"),
    "banana" to listOf("bananas", "kela"),
    "avocado" to listOf("avocados"),
    "cucumber" to listOf("kheera"),
    "mixed berries" to listOf("berries", "berry", "blackberry", "raspberry", "strawberry"),
    "pasta" to listOf("spaghetti", "penne", "noodles"),
    "sourdough" to listOf("bread", "toast"),
  )

  private val cuisineKeywordAliases: Map<String, List<String>> = mapOf(
    "Mediterranean" to listOf("mediterranean", "greek"),
    "Middle Eastern" to listOf("middle eastern", "levantine", "arabic", "tahini"),
    "Italian" to listOf("italian", "pasta", "tuscan"),
    "French Rustic" to listOf("french", "galette"),
    "Modern European" to listOf("european", "modern european"),
    "Modern Café" to listOf("cafe", "café", "brunch"),
    "Pakistani" to listOf("pakistani", "pakistan", "desi", "south asian", "karahi"),
  )

  private val equipmentKeywords = listOf("oven", "skillet", "toaster", "pot", "grill", "blender", "air fryer")

  val sampleSearchPrompts: List<String> = listOf(
    "Quick dinner without an oven",
    "Vegetarian meals under 30 minutes",
    "What can I cook with tomato and garlic?",
    "Meals using ingredients that need attention",
    "Breakfast with spinach and eggs",
    "Desserts using berries",
  )

  fun expandTermWithSynonyms(term: String): Set<String> {
    val clean = term.trim().lowercase()
    if (clean.isBlank()) return emptySet()
    val out = linkedSetOf(clean)
    val canonical = IngredientIntelligenceEngine.canonicalKey(clean)
    if (canonical.isNotBlank()) out.add(canonical)
    GlobalLanguageEngine.expandSearchQueryTerms(clean).forEach { out.add(it) }
    bilingualIngredientAliases.forEach { (canon, aliases) ->
      if (clean == canon || clean in aliases || canonical == canon) {
        out.add(canon)
        out.addAll(aliases)
      }
    }
    return out
  }

  override fun parseNaturalLanguageQuery(
    rawQuery: String,
    userPreferences: UserPreferences,
    aiPlan: SemanticSearchQueryPlan?,
  ): ParsedSearchIntent {
    val clean = rawQuery.trim()
    if (clean.isBlank()) {
      return ParsedSearchIntent(rawQuery = rawQuery, normalizedTokens = emptyList(), expandedTerms = emptyList())
    }
    val lower = clean.lowercase()

    // Extract exclusions like "without an oven", "no oven", "without dairy", "no garlic"
    val excludedTerms = mutableListOf<String>()
    val excludedEquipment = mutableListOf<String>()
    val exclusionRegex = Regex("""\b(?:without|no|exclude|avoid)\s+(?:an?\s+)?([a-z0-9-]+)""")
    exclusionRegex.findAll(lower).forEach { match ->
      val target = match.groupValues[1].trim()
      if (target in equipmentKeywords) {
        excludedEquipment.add(target)
      } else if (target.isNotBlank()) {
        excludedTerms.add(target)
      }
    }

    // Time extraction: "under 30 minutes", "<= 20m", "20 min"
    val timeRegex = Regex("""(?:under|within|in|<=|<)?\s*(\d{1,3})\s*(?:minutes|minute|mins|min|m)\b""")
    val explicitMins = timeRegex.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val inferredMaxMinutes = explicitMins ?: aiPlan?.inferredMaxMinutes ?: when {
      lower.contains("quick") || lower.contains("fast") || lower.contains("weeknight") -> 25
      else -> null
    }

    val inferredMealType = when {
      lower.contains("breakfast") || lower.contains("brunch") || lower.contains("morning") -> MealType.BREAKFAST
      lower.contains("lunch") -> MealType.LUNCH
      lower.contains("dinner") || lower.contains("supper") -> MealType.DINNER
      lower.contains("snack") || lower.contains("bites") -> MealType.SNACK
      lower.contains("dessert") || lower.contains("sweet") || lower.contains("galette") || lower.contains("cake") -> MealType.DESSERT
      else -> null
    }

    val inferredDietary = when {
      lower.contains("vegan") -> DietaryTag.VEGAN
      lower.contains("vegetarian") || lower.contains("meatless") || lower.contains("veggie") -> DietaryTag.VEGETARIAN
      lower.contains("gluten-free") || lower.contains("gluten free") -> DietaryTag.GLUTEN_FREE
      lower.contains("keto") || lower.contains("low carb") -> DietaryTag.KETO
      lower.contains("pescatarian") -> DietaryTag.PESCATARIAN
      lower.contains("healthy") || lower.contains("light") -> DietaryTag.HEALTHY
      lower.contains("halal") -> DietaryTag.HALAL
      else -> null
    }

    val inferredCuisine = cuisineKeywordAliases.entries.firstOrNull { (_, keywords) ->
      keywords.any { lower.contains(it) }
    }?.key

    val prioritizeUrgent = lower.contains("need attention") ||
      lower.contains("expir") ||
      lower.contains("use first") ||
      lower.contains("use-first") ||
      lower.contains("use soon") ||
      lower.contains("waste")

    // Remove negation phrases & intent keywords so remaining tokens represent subject/ingredient words
    var strippedForTokens = exclusionRegex.replace(lower, " ")
    strippedForTokens = timeRegex.replace(strippedForTokens, " ")
    val intentWords = setOf(
      "quick", "fast", "breakfast", "brunch", "lunch", "dinner", "snack", "snacks", "dessert", "desserts",
      "vegan", "vegetarian", "healthy", "halal", "keto", "pescatarian", "expiring", "attention",
    )

    val rawTokens = strippedForTokens
      .replace(Regex("[^a-z0-9\\s-]"), " ")
      .split(Regex("\\s+"))
      .filter { it.length >= 2 && it !in fillerWords && it !in intentWords && it !in excludedEquipment && it !in excludedTerms }
      .distinct()

    val expanded = linkedSetOf<String>()
    rawTokens.forEach { tok -> expanded.addAll(expandTermWithSynonyms(tok)) }
    val inferredIngredients = rawTokens.map { IngredientIntelligenceEngine.canonicalKey(it) }.distinct()

    val summaryParts = buildList {
      if (inferredMealType != null) add("Meal: ${inferredMealType.label}")
      if (inferredDietary != null) add("Diet: ${inferredDietary.label}")
      if (inferredCuisine != null) add("Cuisine: $inferredCuisine")
      if (inferredMaxMinutes != null) add("≤ ${inferredMaxMinutes}m")
      if (excludedEquipment.isNotEmpty()) add("No ${excludedEquipment.joinToString()}")
      if (excludedTerms.isNotEmpty()) add("Without ${excludedTerms.joinToString()}")
      if (prioritizeUrgent) add("Prioritize soon-to-expire stock")
      if (inferredIngredients.isNotEmpty()) add("Terms: ${inferredIngredients.joinToString()}")
    }

    val reformulations = buildList {
      if (inferredCuisine == "Pakistani") add("Try searching 'chicken' or 'spinach'")
      if (inferredIngredients.any { it.contains("banana") }) add("Try 'Mixed Berry' or 'Desserts'")
      if (inferredIngredients.any { it.contains("potato") }) add("Try 'Eggs' or 'Quick Breakfast'")
      if (excludedEquipment.contains("oven")) add("Try 'Skillet' or '15-Minute' dishes")
    }.distinct()

    return ParsedSearchIntent(
      rawQuery = clean,
      normalizedTokens = rawTokens,
      expandedTerms = expanded.toList(),
      inferredIngredients = inferredIngredients,
      excludedTerms = excludedTerms,
      excludedEquipment = excludedEquipment,
      inferredCuisine = inferredCuisine,
      inferredMealType = inferredMealType,
      inferredMaxMinutes = inferredMaxMinutes,
      inferredDietaryTag = inferredDietary,
      prioritizeUrgentInventory = prioritizeUrgent,
      explanationSummary = if (summaryParts.isEmpty()) {
        "Local typo-tolerant & synonym recipe search"
      } else {
        "Understood: ${summaryParts.joinToString(" • ")}"
      },
      queryReformulations = reformulations,
      isOfflineLocalParse = aiPlan?.isLocalFallback ?: true,
    )
  }

  override fun search(
    recipes: List<Recipe>,
    intent: ParsedSearchIntent,
    filter: RecipeFilter,
    sortOption: SearchSortOption,
    ownedIngredientKeys: Set<String>,
    urgentInventoryKeys: Set<String>,
    userPreferences: UserPreferences,
    personalizationContext: PersonalizationContext?,
    engagementCounts: Map<String, Int>,
    hiddenRecipeIds: Set<String>,
    similarToRecipeId: String?,
    differentFromRecipeIds: Set<String>,
  ): List<RichSearchResult> {
    val allergies = userPreferences.allergies
    val strictDiets = userPreferences.strictDietaryTags
    val simTarget = similarToRecipeId?.let { id -> recipes.firstOrNull { it.id == id } }

    return recipes.asSequence()
      .filter { it.id !in hiddenRecipeIds }
      .filter { recipe ->
        // Hard allergy & strict diet safety enforcement
        val safetyReport = SafetyValidationEngine.validateRecipe(
          recipe = recipe,
          allergies = allergies,
          strictDietaryTags = strictDiets,
          flexibleDietaryTags = userPreferences.flexibleDietaryTags,
        )
        val hasCustomBlock = AdaptiveRecommendationEngine.hasCustomDietaryConflict(recipe, userPreferences.customDietaryNotes)
        safetyReport.verdict != SafetyVerdict.BLOCKED && !hasCustomBlock
      }
      .filter { recipe ->
        val effectiveCuisine = filter.cuisine ?: intent.inferredCuisine
        val effectiveMeal = filter.mealType ?: intent.inferredMealType
        val effectiveMaxTime = filter.maxCookMinutes ?: intent.inferredMaxMinutes
        val effectiveDietary = filter.dietaryTag ?: intent.inferredDietaryTag

        val matchesCuisine = effectiveCuisine == null ||
          recipe.cuisine.equals(effectiveCuisine, ignoreCase = true) ||
          recipe.cuisine.lowercase().contains(effectiveCuisine.lowercase())
        val matchesMeal = effectiveMeal == null || recipe.mealType == effectiveMeal
        val matchesTime = effectiveMaxTime == null || recipe.totalMinutes <= effectiveMaxTime
        val matchesDiet = effectiveDietary == null || effectiveDietary in recipe.dietaryTags
        val matchesDifficulty = filter.difficulty == null || recipe.difficulty == filter.difficulty

        // Excluded equipment (e.g., "without an oven")
        val eqText = (recipe.equipment.joinToString(" ") + " " + recipe.steps.joinToString(" ") { it.instruction }).lowercase()
        val hasExcludedEquipment = intent.excludedEquipment.any { ex ->
          when (ex) {
            "oven" -> eqText.contains("oven") || eqText.contains("preheating oven") || eqText.contains("bake ")
            else -> eqText.contains(ex)
          }
        }
        // Excluded ingredients/terms (e.g. "no garlic")
        val ingAllText = recipe.ingredients.joinToString(" ") { "${it.name} ${it.normalizedKey}" }.lowercase()
        val hasExcludedTerm = intent.excludedTerms.any { term -> ingAllText.contains(term) }

        matchesCuisine && matchesMeal && matchesTime && matchesDiet && matchesDifficulty &&
          !hasExcludedEquipment && !hasExcludedTerm
      }
      .mapNotNull { recipe ->
        val tokenMatch = evaluateQueryTokens(recipe, intent)
        if (!tokenMatch.matches) return@mapNotNull null

        val available = mutableListOf<RecipeIngredient>()
        val missingRequired = mutableListOf<RecipeIngredient>()
        val missingOptional = mutableListOf<RecipeIngredient>()
        for (ing in recipe.ingredients) {
          val k = IngredientIdentityResolver.normalizeKey(ing.normalizedKey)
          if (k in ownedIngredientKeys || expandTermWithSynonyms(k).any { it in ownedIngredientKeys }) {
            available.add(ing)
          } else if (ing.isOptional) {
            missingOptional.add(ing)
          } else {
            missingRequired.add(ing)
          }
        }
        val reqCount = recipe.ingredients.count { !it.isOptional }
        val availReq = available.count { !it.isOptional }
        val pct = if (reqCount == 0) 0 else ((availReq * 100f) / reqCount).toInt()
        val missingReqCount = reqCount - availReq

        if (filter.maxMissingCount != null && missingReqCount > filter.maxMissingCount) return@mapNotNull null
        val availOk = when (filter.availabilityFilter) {
          AvailabilityFilter.ALL -> true
          AvailabilityFilter.AT_LEAST_HALF -> pct >= 50
          AvailabilityFilter.READY_TO_COOK -> missingReqCount == 0
        }
        if (!availOk) return@mapNotNull null

        val matchResult = RecipeMatchResult(
          recipe = recipe,
          availableIngredients = available,
          missingIngredients = missingRequired + missingOptional,
          missingOptionalIngredients = missingOptional,
          requiredCount = reqCount,
          availableRequiredCount = availReq,
          availabilityPercent = pct,
          allergyWarnings = IngredientIdentityResolver.detectAllergyConflicts(recipe, allergies),
        )

        val urgentUses = recipe.ingredients.filter { ing ->
          val canonical = IngredientIntelligenceEngine.canonicalKey(ing.name)
          val normalized = IngredientIdentityResolver.normalizeKey(ing.normalizedKey)
          canonical in urgentInventoryKeys ||
            normalized in urgentInventoryKeys ||
            expandTermWithSynonyms(normalized).any { it in urgentInventoryKeys }
        }

        val explanations = buildList {
          if (tokenMatch.matchedSynonyms.isNotEmpty()) {
            add("Matched: ${tokenMatch.matchedSynonyms.take(3).joinToString()}")
          }
          if (urgentUses.isNotEmpty()) {
            add("Uses expiring stock: ${urgentUses.joinToString { it.name }}")
          }
          if (availReq > 0) {
            add("In kitchen: ${available.take(3).joinToString { it.name }}")
          }
          if (intent.excludedEquipment.isNotEmpty()) {
            add("No ${intent.excludedEquipment.joinToString()} needed")
          }
          if (recipe.totalMinutes <= 20) {
            add("Ready in ${recipe.totalMinutes}m")
          }
          if (personalizationContext != null && recipe.cuisine in userPreferences.favoriteCuisines) {
            add("Preferred ${recipe.cuisine} cuisine")
          }
        }.distinct()

        val urgentWeight = if (intent.prioritizeUrgentInventory) 80.0 else 25.0
        var score = tokenMatch.score + (pct * 0.45) + (urgentUses.size * urgentWeight)
        if (personalizationContext != null && userPreferences.personalizationEnabled) {
          if (recipe.cuisine in userPreferences.favoriteCuisines) score += 14.0
          val cuisineAff = personalizationContext.inferredCuisineAffinity[recipe.cuisine.lowercase()] ?: 0.0
          score += cuisineAff * 4.0
          if (recipe.id in personalizationContext.boostedRecipeIds) score += 16.0
          if (recipe.id in personalizationContext.suppressedRecipeIds) score -= 35.0
        }
        if (simTarget != null && recipe.id != simTarget.id) {
          val sim = computeSimilarityScore(simTarget, recipe)
          score += sim * 40.0
        }
        if (recipe.id in differentFromRecipeIds) {
          score -= 30.0
        } else if (differentFromRecipeIds.isNotEmpty()) {
          val refRecipes = recipes.filter { it.id in differentFromRecipeIds }
          if (refRecipes.none { it.cuisine.equals(recipe.cuisine, ignoreCase = true) }) {
            score += 18.0
          }
        }

        RichSearchResult(
          matchResult = matchResult,
          relevanceScore = score,
          matchExplanations = explanations,
          matchedSynonyms = tokenMatch.matchedSynonyms,
          localEngagementCount = engagementCounts[recipe.id] ?: 0,
        )
      }
      .sortedWith(
        when (sortOption) {
          SearchSortOption.RELEVANCE -> compareByDescending<RichSearchResult> { it.relevanceScore }
            .thenByDescending { it.matchResult.availabilityPercent }
            .thenBy { it.matchResult.recipe.totalMinutes }
          SearchSortOption.SHORTEST_TIME -> compareBy<RichSearchResult> { it.matchResult.recipe.totalMinutes }
            .thenByDescending { it.relevanceScore }
          SearchSortOption.BEST_MATCH -> compareByDescending<RichSearchResult> { it.matchResult.availabilityPercent }
            .thenByDescending { it.relevanceScore }
            .thenBy { it.matchResult.recipe.totalMinutes }
          SearchSortOption.LOCAL_ENGAGEMENT -> compareByDescending<RichSearchResult> { it.localEngagementCount }
            .thenByDescending { it.relevanceScore }
          SearchSortOption.NEWEST -> compareByDescending<RichSearchResult> { it.matchResult.recipe.createdAtMillis }
            .thenByDescending { it.relevanceScore }
        },
      )
      .toList()
  }

  private data class QueryTokenEval(
    val matches: Boolean,
    val score: Double,
    val matchedSynonyms: List<String>,
  )

  private fun evaluateQueryTokens(recipe: Recipe, intent: ParsedSearchIntent): QueryTokenEval {
    if (intent.normalizedTokens.isEmpty()) {
      return QueryTokenEval(matches = true, score = 10.0, matchedSynonyms = emptyList())
    }
    val titleLower = recipe.title.lowercase()
    val subLower = recipe.subtitle.lowercase()
    val cuisineLower = recipe.cuisine.lowercase()
    val eqLower = recipe.equipment.joinToString(" ").lowercase()
    val stepsLower = recipe.steps.joinToString(" ") { "${it.title} ${it.instruction}" }.lowercase()
    val ingLower = recipe.ingredients.map { "${it.name.lowercase()} ${it.normalizedKey.lowercase()}" }
    val allSearchWords = (titleLower + " " + cuisineLower + " " + ingLower.joinToString(" ") + " " + stepsLower)
      .split(Regex("[\\s,&.-]+"))
      .filter { it.length >= 3 }

    var score = 0.0
    val matchedTerms = mutableListOf<String>()
    var matchedCount = 0

    for (token in intent.normalizedTokens) {
      val synonyms = expandTermWithSynonyms(token)
      val exactTitle = synonyms.any { titleLower.contains(it) }
      val exactIng = ingLower.any { ingStr -> synonyms.any { syn -> ingStr.contains(syn) } }
      val exactMeta = synonyms.any { cuisineLower.contains(it) || subLower.contains(it) || eqLower.contains(it) || stepsLower.contains(it) }
      val fuzzyHit = !exactTitle && !exactIng && !exactMeta && token.length >= 4 &&
        allSearchWords.any { w -> levenshteinDistance(token, w) <= 1 }

      when {
        exactTitle -> {
          score += 30.0
          matchedCount++
          matchedTerms.add(token)
        }
        exactIng -> {
          score += 24.0
          matchedCount++
          val canonicalHit = synonyms.firstOrNull { syn -> ingLower.any { it.contains(syn) } } ?: token
          matchedTerms.add(if (canonicalHit != token) "$token→$canonicalHit" else token)
        }
        exactMeta -> {
          score += 14.0
          matchedCount++
          matchedTerms.add(token)
        }
        fuzzyHit -> {
          score += 10.0
          matchedCount++
          matchedTerms.add("$token (typo match)")
        }
      }
    }

    // Require all tokens when <= 2 tokens; for longer multi-ingredient natural queries ("potatoes eggs"), allow strong partial >= 50%
    val threshold = if (intent.normalizedTokens.size <= 1) 1 else (intent.normalizedTokens.size + 1) / 2
    val ok = matchedCount >= threshold
    return QueryTokenEval(
      matches = ok,
      score = score + (matchedCount * 10.0),
      matchedSynonyms = matchedTerms.distinct(),
    )
  }

  fun computeSimilarityScore(a: Recipe, b: Recipe): Double {
    val keysA = a.ingredients.map { it.normalizedKey.lowercase() }.toSet()
    val keysB = b.ingredients.map { it.normalizedKey.lowercase() }.toSet()
    val unionSize = (keysA + keysB).size.coerceAtLeast(1)
    val ingOverlap = (keysA intersect keysB).size.toDouble() / unionSize
    val cuisineBonus = if (a.cuisine.equals(b.cuisine, ignoreCase = true)) 0.35 else 0.0
    val mealBonus = if (a.mealType == b.mealType) 0.2 else 0.0
    val diffBonus = if (abs(a.totalMinutes - b.totalMinutes) <= 10) 0.1 else 0.0
    return (ingOverlap * 0.65) + cuisineBonus + mealBonus + diffBonus
  }

  fun autocompleteSuggestions(
    partialQuery: String,
    recipes: List<Recipe>,
    recentQueries: List<String>,
  ): List<String> {
    val clean = partialQuery.trim().lowercase()
    if (clean.isBlank()) {
      return (recentQueries.take(4) + sampleSearchPrompts.take(4)).distinct()
    }
    val matches = linkedSetOf<String>()
    recentQueries.filter { it.lowercase().contains(clean) }.take(3).forEach { matches.add(it) }
    recipes.map { it.title }.filter { it.lowercase().contains(clean) }.take(4).forEach { matches.add(it) }
    recipes.flatMap { it.ingredients }.map { it.name }.distinct()
      .filter { it.lowercase().contains(clean) }.take(4).forEach { matches.add(it) }
    recipes.map { it.cuisine }.distinct()
      .filter { it.lowercase().contains(clean) }.take(3).forEach { matches.add(it) }
    return matches.take(8).toList()
  }

  private fun levenshteinDistance(a: String, b: String): Int {
    if (abs(a.length - b.length) > 2) return 99
    val dp = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
      var prev = dp[0]
      dp[0] = i
      for (j in 1..b.length) {
        val temp = dp[j]
        dp[j] = if (a[i - 1] == b[j - 1]) prev else 1 + minOf(prev, dp[j], dp[j - 1])
        prev = temp
      }
    }
    return dp[b.length]
  }
}

object IngredientDiscoveryEngine {
  fun discoverBySelectedIngredients(
    recipes: List<Recipe>,
    selectedIngredientInputs: List<String>,
    matchMode: IngredientMatchMode,
    maxMissingCount: Int?,
    urgentInventoryKeys: Set<String>,
    userPreferences: UserPreferences,
    hiddenRecipeIds: Set<String> = emptySet(),
  ): IngredientDiscoveryGroup {
    val normalizedSelected = selectedIngredientInputs
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .flatMap { LocalRecipeSearchEngine.expandTermWithSynonyms(it) }
      .toSet()

    val safeRecipes = recipes.asSequence()
      .filter { it.id !in hiddenRecipeIds }
      .filter { recipe ->
        val report = SafetyValidationEngine.validateRecipe(
          recipe = recipe,
          allergies = userPreferences.allergies,
          strictDietaryTags = userPreferences.strictDietaryTags,
          flexibleDietaryTags = userPreferences.flexibleDietaryTags,
        )
        val customConflict = AdaptiveRecommendationEngine.hasCustomDietaryConflict(recipe, userPreferences.customDietaryNotes)
        report.verdict != SafetyVerdict.BLOCKED && !customConflict
      }
      .toList()

    val richList = safeRecipes.mapNotNull { recipe ->
      val available = mutableListOf<RecipeIngredient>()
      val missingRequired = mutableListOf<RecipeIngredient>()
      val missingOptional = mutableListOf<RecipeIngredient>()

      for (ing in recipe.ingredients) {
        val ingExpanded = LocalRecipeSearchEngine.expandTermWithSynonyms(ing.normalizedKey) +
          LocalRecipeSearchEngine.expandTermWithSynonyms(ing.name)
        if (ingExpanded.any { it in normalizedSelected }) {
          available.add(ing)
        } else if (ing.isOptional) {
          missingOptional.add(ing)
        } else {
          missingRequired.add(ing)
        }
      }

      if (normalizedSelected.isNotEmpty() && available.isEmpty()) return@mapNotNull null

      val reqCount = recipe.ingredients.count { !it.isOptional }
      val availReqCount = available.count { !it.isOptional }
      val missingReqCount = reqCount - availReqCount
      val pct = if (reqCount == 0) 0 else ((availReqCount * 100f) / reqCount).toInt()

      if (matchMode == IngredientMatchMode.EXACT_ONLY && missingReqCount > 0) return@mapNotNull null
      if (maxMissingCount != null && missingReqCount > maxMissingCount) return@mapNotNull null

      val urgentMatches = recipe.ingredients.filter {
        IngredientIntelligenceEngine.canonicalKey(it.name) in urgentInventoryKeys && it in available
      }
      val warnings = IngredientIdentityResolver.detectAllergyConflicts(recipe, userPreferences.allergies)
      val explanations = buildList {
        if (available.isNotEmpty()) add("Matched: ${available.joinToString { it.name }}")
        if (urgentMatches.isNotEmpty()) add("Use first (expiring): ${urgentMatches.joinToString { it.name }}")
        if (missingReqCount == 0) add("All required ingredients ready") else add("Needs $missingReqCount extra ingredient(s)")
      }
      RichSearchResult(
        matchResult = RecipeMatchResult(
          recipe = recipe,
          availableIngredients = available,
          missingIngredients = missingRequired + missingOptional,
          missingOptionalIngredients = missingOptional,
          requiredCount = reqCount,
          availableRequiredCount = availReqCount,
          availabilityPercent = pct,
          allergyWarnings = warnings,
        ),
        relevanceScore = pct + (urgentMatches.size * 30.0) - (missingReqCount * 6.0),
        matchExplanations = explanations,
      )
    }.sortedByDescending { it.relevanceScore }

    val fully = richList.filter { it.matchResult.availableRequiredCount == it.matchResult.requiredCount && it.matchResult.requiredCount > 0 }
    val partial = richList.filter {
      val missing = it.matchResult.requiredCount - it.matchResult.availableRequiredCount
      missing in 1..2 && it.matchResult.availableRequiredCount > 0
    }
    val needsExtra = richList.filter {
      val missing = it.matchResult.requiredCount - it.matchResult.availableRequiredCount
      missing >= 3 || it.matchResult.availableRequiredCount == 0
    }
    return IngredientDiscoveryGroup(
      fullyAvailable = fully,
      partiallyAvailable = partial,
      needsExtraIngredients = needsExtra,
    )
  }
}

object TrendingAndRegionalDiscoveryEngine {

  /**
   * Computes honest local trending and emerging entries strictly from recorded user interactions.
   * Never fabricates global viewer/cook counts; displays explicit provenance notice.
   */
  fun buildTrendingAndEmerging(
    rankedMatches: List<RecipeMatchResult>,
    signals: List<BehavioralSignalRecord>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<TrendingRecipeEntry> {
    if (rankedMatches.isEmpty()) return emptyList()
    val recentWindowMs = 14L * 86_400_000L
    val interactionScoreById = mutableMapOf<String, Double>()
    val countById = mutableMapOf<String, Int>()

    signals.forEach { sig ->
      val ageBonus = if (nowMs - sig.recordedAtMillis <= recentWindowMs) 1.5 else 1.0
      val weight = when (sig.signalType) {
        BehavioralSignalType.RECIPE_COOKED -> 3.0
        BehavioralSignalType.RECIPE_SAVED -> 2.0
        BehavioralSignalType.REC_THUMBS_UP -> 2.0
        BehavioralSignalType.RECIPE_VIEWED -> 1.0
        else -> 0.0
      } * ageBonus
      if (weight > 0.0) {
        interactionScoreById[sig.targetKey] = (interactionScoreById[sig.targetKey] ?: 0.0) + weight
        countById[sig.targetKey] = (countById[sig.targetKey] ?: 0) + 1
      }
    }

    val activeIds = interactionScoreById.entries.sortedByDescending { it.value }.map { it.key }
    val entries = mutableListOf<TrendingRecipeEntry>()

    rankedMatches.filter { it.recipe.id in activeIds }.sortedByDescending { interactionScoreById[it.recipe.id] ?: 0.0 }
      .take(4)
      .forEach { match ->
        val count = countById[match.recipe.id] ?: 0
        entries.add(
          TrendingRecipeEntry(
            matchResult = match,
            scope = TrendScope.LOCAL_ENGAGEMENT,
            badgeLabel = "Kitchen Activity ($count)",
            activityScore = interactionScoreById[match.recipe.id] ?: 0.0,
            interactionCount = count,
            isLiveGlobalTrend = false,
            provenanceNote = "Based on your saved/cooked history on this device (no global trend server connected).",
          ),
        )
      }

    // Add less-explored / emerging catalog items so discovery stays fresh without inventing numbers
    rankedMatches.filter { match -> entries.none { it.matchResult.recipe.id == match.recipe.id } }
      .take(4)
      .forEach { match ->
        entries.add(
          TrendingRecipeEntry(
            matchResult = match,
            scope = TrendScope.EMERGING,
            badgeLabel = "Unexplored Pick",
            activityScore = 0.0,
            interactionCount = 0,
            isLiveGlobalTrend = false,
            provenanceNote = "Local catalog pick — global trend backend not connected.",
          ),
        )
      }
    return entries
  }

  fun buildCuratedCollections(
    rankedMatches: List<RecipeMatchResult>,
    userPreferences: UserPreferences,
    monthZeroBased: Int = Calendar.getInstance().get(Calendar.MONTH),
  ): List<CuratedDiscoverCollection> {
    if (rankedMatches.isEmpty()) return emptyList()
    val usedIds = mutableSetOf<String>()

    fun takeDistinct(predicate: (RecipeMatchResult) -> Boolean, max: Int = 5): List<RecipeMatchResult> {
      val preferred = rankedMatches.filter { predicate(it) && it.recipe.id !in usedIds }.take(max)
      val fallback = if (preferred.size < 2) {
        rankedMatches.filter { predicate(it) && it !in preferred }.take(max - preferred.size)
      } else emptyList()
      val chosen = preferred + fallback
      chosen.forEach { usedIds.add(it.recipe.id) }
      return chosen
    }

    val regionCode = userPreferences.regionalPreferences.countryCode
    val regionProfile = RegionalCookingIntelligence.regionForCode(regionCode)
    val seasonLabel = RegionalCookingIntelligence.currentSeasonLabel(regionCode, monthZeroBased)
    val seasonalKeywords = RegionalCookingIntelligence.seasonalIngredientsForMonth(regionCode, monthZeroBased)

    val seasonalPicks = takeDistinct({ m ->
      m.recipe.ingredients.any { ing -> seasonalKeywords.any { kw -> ing.name.lowercase().contains(kw) } }
    })
    val quickPicks = takeDistinct({ it.recipe.totalMinutes <= 25 })
    val beginnerPicks = takeDistinct({ it.recipe.difficulty == RecipeDifficulty.EASY })
    val healthyPicks = takeDistinct({ DietaryTag.HEALTHY in it.recipe.dietaryTags || DietaryTag.VEGAN in it.recipe.dietaryTags || DietaryTag.VEGETARIAN in it.recipe.dietaryTags })
    val noOvenPicks = takeDistinct({ m ->
      val steps = m.recipe.steps.joinToString(" ") { it.instruction }.lowercase()
      !steps.contains("oven") && !m.recipe.equipment.any { it.contains("Baking", ignoreCase = true) }
    })
    val regionalPicks = takeDistinct({ m ->
      regionProfile.regionalCuisines.any { rc -> m.recipe.cuisine.contains(rc, ignoreCase = true) }
    })

    return buildList {
      if (seasonalPicks.isNotEmpty()) {
        add(
          CuratedDiscoverCollection(
            id = "curated_seasonal",
            title = "$seasonLabel Harvest (${regionProfile.displayName})",
            subtitle = "Matches seasonal ingredients without location tracking",
            categoryTag = "Seasonal",
            recipes = seasonalPicks,
            provenanceNote = "Based on manual region '${regionProfile.displayName}'",
          ),
        )
      }
      if (quickPicks.isNotEmpty()) {
        add(
          CuratedDiscoverCollection(
            id = "curated_quick",
            title = "Weeknight Quick Meals",
            subtitle = "Ready in 25 minutes or less",
            categoryTag = "Quick",
            recipes = quickPicks,
          ),
        )
      }
      if (beginnerPicks.isNotEmpty()) {
        add(
          CuratedDiscoverCollection(
            id = "curated_beginner",
            title = "Beginner-Friendly Classics",
            subtitle = "Approachable techniques & clear steps",
            categoryTag = "Beginner",
            recipes = beginnerPicks,
          ),
        )
      }
      if (healthyPicks.isNotEmpty()) {
        add(
          CuratedDiscoverCollection(
            id = "curated_healthy",
            title = "Healthy & Plant-Forward",
            subtitle = "Balanced bowls, greens & wholesome plates",
            categoryTag = "Healthy",
            recipes = healthyPicks,
          ),
        )
      }
      if (noOvenPicks.isNotEmpty()) {
        add(
          CuratedDiscoverCollection(
            id = "curated_no_oven",
            title = "Skillet & No-Oven Cooking",
            subtitle = "Stovetop & assembly dishes — no baking required",
            categoryTag = "Stovetop",
            recipes = noOvenPicks,
          ),
        )
      }
      if (regionalPicks.isNotEmpty()) {
        add(
          CuratedDiscoverCollection(
            id = "curated_regional",
            title = "${regionProfile.displayName} Kitchen Inspiration",
            subtitle = "Regional cuisine interests (no dietary assumptions made)",
            categoryTag = "Regional",
            recipes = regionalPicks,
          ),
        )
      }
    }
  }

  fun findSimilarRecipes(
    targetRecipe: Recipe,
    allRecipes: List<Recipe>,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    limit: Int = 4,
  ): List<Recipe> {
    return allRecipes.asSequence()
      .filter { it.id != targetRecipe.id }
      .filter { recipe ->
        SafetyValidationEngine.validateRecipe(
          recipe = recipe,
          allergies = allergies,
          strictDietaryTags = strictDietaryTags,
        ).verdict != SafetyVerdict.BLOCKED
      }
      .sortedByDescending { LocalRecipeSearchEngine.computeSimilarityScore(targetRecipe, it) }
      .take(limit)
      .toList()
  }
}

object MultimodalSearchHelper {
  fun analyzeTransientVisualSearch(
    userHintText: String,
    visionIngredientLabels: List<String>,
    providerStatusMessage: String,
    retainImages: Boolean,
  ): VisualSearchAnalysis {
    val combined = (visionIngredientLabels + userHintText.split(",", " ").map { it.trim() })
      .filter { it.length >= 3 }
      .distinctBy { IngredientIntelligenceEngine.canonicalKey(it) }
      .take(8)

    val candidates = combined.mapIndexed { idx, raw ->
      val key = IngredientIntelligenceEngine.canonicalKey(raw)
      VisualSearchCandidate(
        id = "vis_${idx}_$key",
        label = raw.replaceFirstChar { it.uppercase() },
        canonicalKey = key,
        confidence = if (visionIngredientLabels.contains(raw)) 0.65f else 0.9f,
        isSelected = true,
        isUncertain = visionIngredientLabels.isEmpty() || raw in visionIngredientLabels,
      )
    }

    return VisualSearchAnalysis(
      candidates = candidates,
      suggestedDishStyleQuery = userHintText.takeIf { it.isNotBlank() },
      providerUsedLabel = providerStatusMessage,
      isUncertainNotice = "Image-based suggestions only include items you confirm. Hidden or pantry ingredients are never assumed.",
      imageRetainedOnDisk = retainImages,
    )
  }
}
