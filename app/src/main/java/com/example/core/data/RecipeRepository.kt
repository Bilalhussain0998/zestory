package com.example.core.data

import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.RecentlyViewedDao
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.model.AllergyOption
import com.example.core.model.AvailabilityFilter
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DietaryTag
import com.example.core.model.Recipe
import com.example.core.model.RecipeCollection
import com.example.core.model.RecipeFilter
import com.example.core.model.RecipeMatchResult
import com.example.core.network.IngredientIdentityResolver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class RecipeRepository(
  private val savedRecipeDao: SavedRecipeDao,
  private val recentlyViewedDao: RecentlyViewedDao,
) {
  private val catalog: List<Recipe> = RecipeCatalogSeed.recipes
  private val _generatedRecipes = MutableStateFlow<List<Recipe>>(emptyList())
  val generatedRecipes: StateFlow<List<Recipe>> = _generatedRecipes.asStateFlow()

  fun registerGeneratedOrEditedRecipe(recipe: Recipe) {
    val current = _generatedRecipes.value.filterNot { it.id == recipe.id }
    _generatedRecipes.value = listOf(recipe) + current
  }

  fun loadPersistedCreatedRecipes(recipes: List<Recipe>) {
    if (recipes.isEmpty()) return
    val existingIds = _generatedRecipes.value.map { it.id }.toSet()
    val toAppend = recipes.filterNot { it.id in existingIds }
    if (toAppend.isNotEmpty()) {
      _generatedRecipes.value = _generatedRecipes.value + toAppend
    }
  }

  fun getAllRecipes(): List<Recipe> = (_generatedRecipes.value + catalog).distinctBy { it.id }

  fun getRecipeById(id: String): Recipe? =
    _generatedRecipes.value.firstOrNull { it.id == id } ?: catalog.firstOrNull { it.id == id }

  val savedRecipeIds: Flow<Set<String>> =
    savedRecipeDao.observeSavedRecipeIds().map { it.toSet() }

  fun observeIsSaved(recipeId: String): Flow<Boolean> =
    savedRecipeDao.observeIsSaved(recipeId)

  val recentlyViewedRecipes: Flow<List<Recipe>> =
    recentlyViewedDao.observeRecentlyViewedIds().map { ids ->
      ids.mapNotNull { id -> getRecipeById(id) }
    }

  val collections: Flow<List<RecipeCollection>> =
    combine(
      savedRecipeDao.observeCollections(),
      savedRecipeDao.observeCollectionRefs(),
      savedRecipeIds,
    ) { cols, refs, savedIds ->
      val defaultCol = RecipeCollection(
        id = "col_all_saved",
        name = "All Saved",
        isDefault = true,
        recipeIds = savedIds.toList(),
      )
      val customCols = cols.filter { !it.isDefault }.map { entity ->
        RecipeCollection(
          id = entity.id,
          name = entity.name,
          isDefault = false,
          recipeIds = refs.filter { it.collectionId == entity.id }.map { it.recipeId },
          description = entity.description,
          sortOrder = entity.sortOrder,
          isCurated = entity.isCurated,
          isSharedWithHousehold = entity.isSharedWithHousehold,
          updatedAtMillis = entity.updatedAtMillis,
        )
      }
      listOf(defaultCol) + customCols
    }

  suspend fun ensureSaved(recipeId: String) {
    savedRecipeDao.insertSaved(SavedRecipeEntity(recipeId = recipeId))
  }

  suspend fun toggleSaved(recipeId: String, currentlySaved: Boolean) {
    if (currentlySaved) {
      savedRecipeDao.deleteSaved(recipeId)
    } else {
      savedRecipeDao.insertSaved(SavedRecipeEntity(recipeId = recipeId))
    }
  }

  suspend fun createCollection(
    name: String,
    description: String = "",
    sharedWithHousehold: Boolean = false,
  ): String? {
    val clean = name.trim()
    if (clean.isBlank()) return null
    val newId = "col_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}"
    savedRecipeDao.insertCollection(
      RecipeCollectionEntity(
        id = newId,
        name = clean,
        isDefault = false,
        description = description.trim(),
        sortOrder = (System.currentTimeMillis() % 100_000).toInt(),
        isSharedWithHousehold = sharedWithHousehold,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    return newId
  }

  suspend fun renameCollection(collectionId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isNotBlank()) savedRecipeDao.renameCollection(collectionId, clean)
  }

  suspend fun updateCollectionMetadata(collectionId: String, description: String, sharedWithHousehold: Boolean) {
    savedRecipeDao.updateCollectionMeta(collectionId, description.trim(), sharedWithHousehold)
  }

  suspend fun duplicateCollection(collectionId: String, newName: String? = null): String? {
    val src = savedRecipeDao.getCollectionById(collectionId) ?: return null
    val refs = savedRecipeDao.getCollectionRefsOnce(collectionId)
    val copyId = "col_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}_copy"
    savedRecipeDao.insertCollection(
      RecipeCollectionEntity(
        id = copyId,
        name = newName?.trim()?.takeIf { it.isNotBlank() } ?: "${src.name} (Copy)",
        isDefault = false,
        description = src.description,
        sortOrder = src.sortOrder + 1,
        isCurated = false,
        isSharedWithHousehold = false,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    refs.forEach { ref ->
      savedRecipeDao.addRecipeToCollection(CollectionRecipeCrossRef(copyId, ref.recipeId))
    }
    return copyId
  }

  suspend fun moveCollectionOrder(orderedCustomIds: List<String>) {
    orderedCustomIds.forEachIndexed { idx, id ->
      savedRecipeDao.updateCollectionSortOrder(id, idx)
    }
  }

  suspend fun deleteCollection(collectionId: String) {
    savedRecipeDao.clearCollectionRefs(collectionId)
    savedRecipeDao.deleteCollection(collectionId)
  }

  suspend fun assignRecipeToCollection(collectionId: String, recipeId: String) {
    savedRecipeDao.insertSaved(SavedRecipeEntity(recipeId = recipeId))
    savedRecipeDao.addRecipeToCollection(CollectionRecipeCrossRef(collectionId, recipeId))
  }

  suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {
    savedRecipeDao.removeRecipeFromCollection(collectionId, recipeId)
  }

  suspend fun recordViewed(recipeId: String) {
    recentlyViewedDao.recordView(RecentlyViewedEntity(recipeId = recipeId))
  }

  suspend fun clearRecentlyViewed() {
    recentlyViewedDao.clearHistory()
  }

  /**
   * Local matching, typo-tolerant search, allergy validation, and ranking engine:
   * - Never assumes missing ingredients are available
   * - Distinguishes required vs optional ingredients
   * - Flags uncertain user inputs and allergy conflicts
   * - Ranks: 1) Allergy-safe, 2) Best match %, 3) Shorter total time, 4) Cuisine/diet preference relevance
   */
  fun matchAndFilterRecipes(
    availableIngredients: List<DetectedIngredient>,
    filter: RecipeFilter,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    favoriteCuisines: Set<String> = emptySet(),
    inventoryItems: List<com.example.core.model.InventoryItem> = emptyList(),
  ): List<RecipeMatchResult> {
    val selectedIngredients = availableIngredients.filter { it.isSelected }
    val scannerKeys = selectedIngredients
      .flatMap { ing ->
        com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(
          ing.normalizedKey.ifBlank { ing.displayName },
        ) + com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(ing.displayName)
      }
      .toSet()
    val inventoryKeys = inventoryItems
      .filter { !it.isArchived && it.activeBatches.isNotEmpty() }
      .flatMap { item ->
        com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(
          item.canonicalKey.ifBlank { item.displayName },
        ) + com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(item.displayName)
      }
      .toSet()
    val ownedKeys = scannerKeys + inventoryKeys
    val hasUncertain = selectedIngredients.any { it.confidenceTier != ConfidenceTier.HIGH }

    return getAllRecipes()
      .asSequence()
      .filter { recipe ->
        val matchesSearch = matchesSearchWithTypoTolerance(recipe, filter.searchQuery)
        val matchesCuisine = filter.cuisine == null || recipe.cuisine.equals(filter.cuisine, ignoreCase = true)
        val matchesMealType = filter.mealType == null || recipe.mealType == filter.mealType
        val matchesTime = filter.maxCookMinutes == null || recipe.totalMinutes <= filter.maxCookMinutes
        val matchesTag = filter.dietaryTag == null || recipe.dietaryTags.contains(filter.dietaryTag)
        val matchesDifficulty = filter.difficulty == null || recipe.difficulty == filter.difficulty
        val matchesStrictDiet = strictDietaryTags.all { strict -> recipe.dietaryTags.contains(strict) }

        matchesSearch && matchesCuisine && matchesMealType && matchesTime && matchesTag && matchesDifficulty && matchesStrictDiet
      }
      .map { recipe ->
        val available = mutableListOf<com.example.core.model.RecipeIngredient>()
        val missingRequired = mutableListOf<com.example.core.model.RecipeIngredient>()
        val missingOptional = mutableListOf<com.example.core.model.RecipeIngredient>()

        for (ing in recipe.ingredients) {
          val ingKeys = com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(ing.normalizedKey) +
            com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(ing.name)
          if (ingKeys.any { it in ownedKeys }) {
            available.add(ing)
          } else if (ing.isOptional) {
            missingOptional.add(ing)
          } else {
            missingRequired.add(ing)
          }
        }

        val requiredIngredients = recipe.ingredients.filterNot { it.isOptional }
        val availableRequiredCount = available.count { !it.isOptional }
        val pct = if (requiredIngredients.isEmpty()) {
          0
        } else {
          ((availableRequiredCount * 100f) / requiredIngredients.size).toInt()
        }

        val allergyWarnings = IngredientIdentityResolver.detectAllergyConflicts(recipe, allergies)
        RecipeMatchResult(
          recipe = recipe,
          availableIngredients = available,
          missingIngredients = missingRequired + missingOptional,
          missingOptionalIngredients = missingOptional,
          requiredCount = requiredIngredients.size,
          availableRequiredCount = availableRequiredCount,
          availabilityPercent = pct,
          hasUncertainIngredientInput = hasUncertain && available.isNotEmpty(),
          allergyWarnings = allergyWarnings,
        )
      }
      .filter { result ->
        val missingRequiredCount = result.requiredCount - result.availableRequiredCount
        val withinMissingTolerance = filter.maxMissingCount == null || missingRequiredCount <= filter.maxMissingCount
        val matchesAvailability = when (filter.availabilityFilter) {
          AvailabilityFilter.ALL -> true
          AvailabilityFilter.AT_LEAST_HALF -> result.availabilityPercent >= 50
          AvailabilityFilter.READY_TO_COOK -> missingRequiredCount == 0
        }
        withinMissingTolerance && matchesAvailability
      }
      .sortedWith(
        compareByDescending<RecipeMatchResult> { it.allergyWarnings.isEmpty() }
          .thenByDescending { it.availabilityPercent }
          .thenBy { it.recipe.totalMinutes }
          .thenByDescending { it.recipe.cuisine in favoriteCuisines }
          .thenByDescending { DietaryTag.POPULAR in it.recipe.dietaryTags },
      )
      .toList()
  }

  private fun matchesSearchWithTypoTolerance(recipe: Recipe, query: String): Boolean {
    val clean = query.trim().lowercase()
    if (clean.isBlank()) return true
    val expandedTerms = com.example.core.intelligence.GlobalLanguageEngine.expandSearchQueryTerms(clean)
    val searchableTerms = buildList {
      add(recipe.title.lowercase())
      add(recipe.cuisine.lowercase())
      add(recipe.mealType.label.lowercase())
      recipe.ingredients.forEach { add(it.name.lowercase()) }
    }
    if (expandedTerms.any { q -> searchableTerms.any { it.contains(q) } }) return true

    // Basic typo tolerance: edit distance <= 1 for query tokens of length >= 4
    val tokens = clean.split(Regex("\\s+")).filter { it.length >= 4 }
    if (tokens.isEmpty()) return false
    val candidateWords = searchableTerms.flatMap { it.split(Regex("[\\s,&-]+")) }.filter { it.length >= 4 }
    return tokens.all { token ->
      candidateWords.any { word ->
        word.contains(token) || levenshteinDistance(token, word) <= 1
      }
    }
  }

  private fun levenshteinDistance(a: String, b: String): Int {
    if (kotlin.math.abs(a.length - b.length) > 2) return 99
    val dp = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
      var prev = dp[0]
      dp[0] = i
      for (j in 1..b.length) {
        val temp = dp[j]
        dp[j] = if (a[i - 1] == b[j - 1]) {
          prev
        } else {
          1 + minOf(prev, dp[j], dp[j - 1])
        }
        prev = temp
      }
    }
    return dp[b.length]
  }
}
