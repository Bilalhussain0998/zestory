package com.example

import com.example.core.data.DiscoveryRepository
import com.example.core.data.RecipeCatalogSeed
import com.example.core.data.RecipeRepository
import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.DiscoveryDao
import com.example.core.database.DiscoveryFeedbackEntity
import com.example.core.database.RecentlyViewedDao
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.SearchHistoryEntity
import com.example.core.intelligence.IngredientDiscoveryEngine
import com.example.core.intelligence.LocalRecipeSearchEngine
import com.example.core.intelligence.MultimodalSearchHelper
import com.example.core.intelligence.TrendingAndRegionalDiscoveryEngine
import com.example.core.model.AllergyOption
import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.BehavioralSignalType
import com.example.core.model.DietaryTag
import com.example.core.model.DiscoveryFeedbackType
import com.example.core.model.IngredientCategory
import com.example.core.model.IngredientMatchMode
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeFilter
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeMatchResult
import com.example.core.model.RecipeStep
import com.example.core.model.SearchMode
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.SearchSortOption
import com.example.core.model.TrendScope
import com.example.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryPhase11Test {

  private fun customRecipe(
    id: String,
    title: String,
    cuisine: String = "Pakistani",
    mealType: MealType = MealType.DINNER,
    cookMinutes: Int = 20,
    ingredients: List<RecipeIngredient>,
    tags: List<DietaryTag> = emptyList(),
    equipment: List<String> = listOf("Skillet"),
    steps: List<RecipeStep> = listOf(RecipeStep(1, "Cook", "Cook together in a skillet until tender.")),
    createdAtMillis: Long = 1_000L,
  ) = Recipe(
    id = id,
    title = title,
    subtitle = "Custom test dish",
    cuisine = cuisine,
    mealType = mealType,
    cookMinutes = cookMinutes,
    prepMinutes = 5,
    defaultServings = 2,
    difficulty = RecipeDifficulty.EASY,
    dietaryTags = tags,
    imageRes = 0,
    equipment = equipment,
    ingredients = ingredients,
    steps = steps,
    createdAtMillis = createdAtMillis,
  )

  private fun ing(name: String, key: String = name.lowercase(), allergens: List<String> = emptyList(), optional: Boolean = false) =
    RecipeIngredient(
      id = "i_${name.lowercase().replace(" ", "_")}",
      name = name,
      normalizedKey = key,
      baseQuantity = 1.0,
      unit = "cup",
      category = IngredientCategory.PRODUCE,
      allergenTags = allergens,
      isOptional = optional,
    )

  @Test
  fun naturalLanguageSearch_parsesConstraintsEquipmentExclusionsAndUrgency() {
    val prefs = UserPreferences()
    val noOvenIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("Quick dinner without an oven", prefs)
    assertTrue("oven" in noOvenIntent.excludedEquipment)
    assertEquals(MealType.DINNER, noOvenIntent.inferredMealType)
    assertEquals(25, noOvenIntent.inferredMaxMinutes)

    val noOvenResults = LocalRecipeSearchEngine.search(
      recipes = RecipeCatalogSeed.recipes,
      intent = noOvenIntent,
      filter = RecipeFilter(),
      sortOption = SearchSortOption.RELEVANCE,
      ownedIngredientKeys = emptySet(),
      urgentInventoryKeys = emptySet(),
      userPreferences = prefs,
    )
    assertTrue(noOvenResults.isNotEmpty())
    assertFalse(noOvenResults.any { it.matchResult.recipe.id == "rec_mixed_berry_galette" })
    assertTrue(noOvenResults.all { it.matchResult.recipe.totalMinutes <= 25 })

    val vegUnder30Intent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("Vegetarian meals under 30 minutes", prefs)
    assertEquals(DietaryTag.VEGETARIAN, vegUnder30Intent.inferredDietaryTag)
    assertEquals(30, vegUnder30Intent.inferredMaxMinutes)
    val vegResults = LocalRecipeSearchEngine.search(
      recipes = RecipeCatalogSeed.recipes,
      intent = vegUnder30Intent,
      filter = RecipeFilter(),
      sortOption = SearchSortOption.RELEVANCE,
      ownedIngredientKeys = emptySet(),
      urgentInventoryKeys = emptySet(),
      userPreferences = prefs,
    )
    assertTrue(vegResults.isNotEmpty())
    assertTrue(vegResults.all { DietaryTag.VEGETARIAN in it.matchResult.recipe.dietaryTags && it.matchResult.recipe.totalMinutes <= 30 })

    val urgentIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("Meals using ingredients that need attention", prefs)
    assertTrue(urgentIntent.prioritizeUrgentInventory)
    val urgentResults = LocalRecipeSearchEngine.search(
      recipes = RecipeCatalogSeed.recipes,
      intent = urgentIntent,
      filter = RecipeFilter(),
      sortOption = SearchSortOption.RELEVANCE,
      ownedIngredientKeys = setOf("spinach", "egg"),
      urgentInventoryKeys = setOf("spinach"),
      userPreferences = prefs,
    )
    assertTrue(urgentResults.first().matchResult.recipe.ingredients.any { it.normalizedKey == "spinach" })
    assertTrue(urgentResults.first().matchExplanations.any { it.contains("expiring stock", ignoreCase = true) })
  }

  @Test
  fun multilingualSynonymsTransliterationAndTypoTolerance_matchExpectedRecipes() {
    val alooAnda = customRecipe(
      id = "rec_aloo_anda",
      title = "Aloo Anda Skillet",
      ingredients = listOf(ing("Potato", "potato"), ing("Eggs", "egg"), ing("Cilantro", "cilantro")),
    )
    val chickenKarahi = customRecipe(
      id = "rec_karahi",
      title = "Desi Chicken Karahi",
      ingredients = listOf(ing("Chicken", "chicken"), ing("Tomato", "tomato"), ing("Coriander", "coriander")),
    )
    val catalog = RecipeCatalogSeed.recipes + listOf(alooAnda, chickenKarahi)
    val prefs = UserPreferences()

    // Transliterated query: "aloo" -> potato
    val alooIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("aloo", prefs)
    val alooResults = LocalRecipeSearchEngine.search(catalog, alooIntent, RecipeFilter(), SearchSortOption.RELEVANCE, emptySet(), emptySet(), prefs)
    assertEquals("rec_aloo_anda", alooResults.first().matchResult.recipe.id)

    // Bilingual transliteration: "murghi" -> chicken
    val murghiIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("murghi", prefs)
    val murghiResults = LocalRecipeSearchEngine.search(catalog, murghiIntent, RecipeFilter(), SearchSortOption.RELEVANCE, emptySet(), emptySet(), prefs)
    assertTrue(murghiResults.any { it.matchResult.recipe.id == "rec_karahi" || it.matchResult.recipe.id == "rec_lemon_garlic_chicken" })

    // Coriander / Cilantro cross-matching
    val corianderIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("coriander", prefs)
    val corianderResults = LocalRecipeSearchEngine.search(catalog, corianderIntent, RecipeFilter(), SearchSortOption.RELEVANCE, emptySet(), emptySet(), prefs)
    assertTrue(corianderResults.any { it.matchResult.recipe.id == "rec_aloo_anda" })
    assertTrue(corianderResults.any { it.matchResult.recipe.id == "rec_karahi" })

    // Typo tolerance: "salmn" -> Salmon
    val typoIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("salmn", prefs)
    val typoResults = LocalRecipeSearchEngine.search(catalog, typoIntent, RecipeFilter(), SearchSortOption.RELEVANCE, emptySet(), emptySet(), prefs)
    assertEquals("rec_lemon_herb_salmon", typoResults.first().matchResult.recipe.id)
  }

  @Test
  fun allergyAndStrictDietSafety_alwaysEnforcedDuringSearchFeedbackAndSimilarity() {
    val peanutRecipe = customRecipe(
      id = "rec_peanut",
      title = "Spicy Peanut Noodles",
      cuisine = "Asian",
      ingredients = listOf(ing("Peanut Sauce", "peanut sauce", allergens = listOf("PEANUTS"))),
    )
    val dairyFreeSafe = customRecipe(
      id = "rec_safe_vegan",
      title = "Garlic Chickpea Bowl",
      cuisine = "Middle Eastern",
      ingredients = listOf(ing("Chickpeas"), ing("Garlic")),
      tags = listOf(DietaryTag.VEGAN, DietaryTag.DAIRY_FREE, DietaryTag.HALAL),
    )
    val catalog = RecipeCatalogSeed.recipes + listOf(peanutRecipe, dairyFreeSafe)
    val prefs = UserPreferences(
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = setOf(DietaryTag.DAIRY_FREE),
    )

    // Even with MORE_SIMILAR / MORE_DIFFERENT exploration, unsafe recipes must never appear
    val intent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("", prefs)
    val results = LocalRecipeSearchEngine.search(
      recipes = catalog,
      intent = intent,
      filter = RecipeFilter(),
      sortOption = SearchSortOption.RELEVANCE,
      ownedIngredientKeys = emptySet(),
      urgentInventoryKeys = emptySet(),
      userPreferences = prefs,
      similarToRecipeId = "rec_lemon_herb_salmon",
      differentFromRecipeIds = setOf("rec_garlic_basil_pasta"),
    )
    assertFalse(results.any { it.matchResult.recipe.id == "rec_peanut" })
    // Salmon has no dairy; omelette/galette have dairy so they must be filtered out under DAIRY_FREE
    assertFalse(results.any { it.matchResult.recipe.id == "rec_spinach_feta_omelette" })
    assertFalse(results.any { it.matchResult.recipe.id == "rec_mixed_berry_galette" })

    val similar = TrendingAndRegionalDiscoveryEngine.findSimilarRecipes(
      targetRecipe = dairyFreeSafe,
      allRecipes = catalog,
      allergies = prefs.allergies,
      strictDietaryTags = prefs.strictDietaryTags,
    )
    assertFalse(similar.any { it.id == "rec_peanut" || it.id == "rec_spinach_feta_omelette" })
  }

  @Test
  fun searchSorting_handlesShortestTimeBestMatchAndLocalEngagement() {
    val prefs = UserPreferences()
    val intent = LocalRecipeSearchEngine.parseNaturalLanguageQuery("", prefs)

    val byShortest = LocalRecipeSearchEngine.search(
      recipes = RecipeCatalogSeed.recipes,
      intent = intent,
      filter = RecipeFilter(),
      sortOption = SearchSortOption.SHORTEST_TIME,
      ownedIngredientKeys = emptySet(),
      urgentInventoryKeys = emptySet(),
      userPreferences = prefs,
    )
    assertTrue(byShortest.zipWithNext().all { (a, b) -> a.matchResult.recipe.totalMinutes <= b.matchResult.recipe.totalMinutes })

    val byEngagement = LocalRecipeSearchEngine.search(
      recipes = RecipeCatalogSeed.recipes,
      intent = intent,
      filter = RecipeFilter(),
      sortOption = SearchSortOption.LOCAL_ENGAGEMENT,
      ownedIngredientKeys = emptySet(),
      urgentInventoryKeys = emptySet(),
      userPreferences = prefs,
      engagementCounts = mapOf("rec_garlic_basil_pasta" to 9),
    )
    assertEquals("rec_garlic_basil_pasta", byEngagement.first().matchResult.recipe.id)
  }

  @Test
  fun trendingAndCuratedDiscovery_neverFabricatesGlobalCountsAndDeduplicates() {
    val matches = RecipeCatalogSeed.recipes.map {
      RecipeMatchResult(it, emptyList(), it.ingredients, availabilityPercent = 50)
    }
    val signals = listOf(
      BehavioralSignalRecord("s1", BehavioralSignalType.RECIPE_COOKED, "rec_garlic_basil_pasta", "Pasta", recordedAtMillis = 1_000_000L),
      BehavioralSignalRecord("s2", BehavioralSignalType.RECIPE_VIEWED, "rec_garlic_basil_pasta", "Pasta", recordedAtMillis = 1_000_500L),
    )
    val trending = TrendingAndRegionalDiscoveryEngine.buildTrendingAndEmerging(matches, signals, nowMs = 1_001_000L)
    assertTrue(trending.isNotEmpty())
    assertTrue(trending.all { !it.isLiveGlobalTrend })
    val first = trending.first()
    assertEquals(TrendScope.LOCAL_ENGAGEMENT, first.scope)
    assertEquals("rec_garlic_basil_pasta", first.matchResult.recipe.id)
    assertEquals(2, first.interactionCount)
    assertTrue(trending.any { it.scope == TrendScope.EMERGING })

    val curated = TrendingAndRegionalDiscoveryEngine.buildCuratedCollections(matches, UserPreferences(), monthZeroBased = 6)
    assertTrue(curated.isNotEmpty())
    val seasonal = curated.firstOrNull { it.id == "curated_seasonal" }
    val quick = curated.firstOrNull { it.id == "curated_quick" }
    assertNotNull(seasonal)
    assertNotNull(quick)
  }

  @Test
  fun ingredientDiscovery_distinguishesExactOnlyVsFlexibleAndPrioritizesExpiring() {
    val prefs = UserPreferences()
    // Exactly Spinach + Eggs + Feta + Butter covers rec_spinach_feta_omelette required ingredients
    val exactGroup = IngredientDiscoveryEngine.discoverBySelectedIngredients(
      recipes = RecipeCatalogSeed.recipes,
      selectedIngredientInputs = listOf("Spinach", "Eggs", "Feta", "Butter"),
      matchMode = IngredientMatchMode.EXACT_ONLY,
      maxMissingCount = 0,
      urgentInventoryKeys = setOf("spinach"),
      userPreferences = prefs,
    )
    assertEquals(listOf("rec_spinach_feta_omelette"), exactGroup.fullyAvailable.map { it.matchResult.recipe.id })
    assertTrue(exactGroup.partiallyAvailable.isEmpty())
    assertTrue(exactGroup.needsExtraIngredients.isEmpty())

    val flexGroup = IngredientDiscoveryEngine.discoverBySelectedIngredients(
      recipes = RecipeCatalogSeed.recipes,
      selectedIngredientInputs = listOf("Tomato", "Garlic"),
      matchMode = IngredientMatchMode.FLEXIBLE,
      maxMissingCount = 4,
      urgentInventoryKeys = setOf("tomato"),
      userPreferences = prefs,
    )
    val allFlex = flexGroup.partiallyAvailable + flexGroup.needsExtraIngredients
    assertTrue(allFlex.isNotEmpty())
    assertTrue(allFlex.first().matchExplanations.any { it.contains("expiring", ignoreCase = true) })
  }

  @Test
  fun visualSearchHelper_alwaysMarksCandidatesUncertainAndNeverAssumesHiddenItems() {
    val analysis = MultimodalSearchHelper.analyzeTransientVisualSearch(
      userHintText = "tomato, garlic",
      visionIngredientLabels = listOf("Avocado"),
      providerStatusMessage = "Offline visible cue selector — no cloud vision provider connected",
      retainImages = false,
    )
    assertFalse(analysis.imageRetainedOnDisk)
    assertTrue(analysis.candidates.any { it.canonicalKey == "avocado" && it.isUncertain })
    assertTrue(analysis.candidates.any { it.canonicalKey == "tomato" })
    assertFalse(analysis.candidates.any { it.canonicalKey == "salt" || it.canonicalKey == "butter" })
    assertTrue(analysis.isUncertainNotice.contains("never assumed", ignoreCase = true))
  }

  @Test
  fun collectionCrudAndSearchHistoryPrivacy_respectUserControlsAndGuestIsolation() = runBlocking {
    val fakeSavedDao = InMemorySavedRecipeDao()
    val fakeRecentDao = InMemoryRecentDao()
    val recipeRepo = RecipeRepository(fakeSavedDao, fakeRecentDao)

    val col1Id = recipeRepo.createCollection("Weeknight Hits", description = "Fast favorites", sharedWithHousehold = false)!!
    val col2Id = recipeRepo.createCollection("Weekend Grilling", description = "", sharedWithHousehold = true)!!
    recipeRepo.assignRecipeToCollection(col1Id, "rec_garlic_basil_pasta")
    recipeRepo.renameCollection(col1Id, "15-Min Favorites")
    recipeRepo.updateCollectionMetadata(col1Id, "Updated desc", true)
    val dupId = recipeRepo.duplicateCollection(col1Id)!!
    recipeRepo.moveCollectionOrder(listOf(col2Id, dupId, col1Id))

    val cols = recipeRepo.collections.first().filter { !it.isDefault }
    assertEquals(3, cols.size)
    assertEquals(col2Id, cols[0].id)
    val renamed = cols.first { it.id == col1Id }
    assertEquals("15-Min Favorites", renamed.name)
    assertEquals("Updated desc", renamed.description)
    assertTrue(renamed.isSharedWithHousehold)
    assertTrue("rec_garlic_basil_pasta" in renamed.recipeIds)
    val duplicated = cols.first { it.id == dupId }
    assertTrue("rec_garlic_basil_pasta" in duplicated.recipeIds)

    recipeRepo.removeRecipeFromCollection(col1Id, "rec_garlic_basil_pasta")
    recipeRepo.deleteCollection(dupId)
    val afterDelete = recipeRepo.collections.first().filter { !it.isDefault }
    assertEquals(2, afterDelete.size)
    assertTrue(afterDelete.first { it.id == col1Id }.recipeIds.isEmpty())

    // Search history privacy & guest isolation
    val fakeDiscoveryDao = InMemoryDiscoveryDao()
    val discRepo = DiscoveryRepository(fakeDiscoveryDao)
    val activePrivacy = SearchPrivacyPreferences(
      searchHistoryPaused = false,
      voiceSearchHistoryEnabled = false,
      imageSearchHistoryEnabled = false,
    )
    discRepo.recordSearch("pasta", SearchMode.TEXT, 2, "guest_local", activePrivacy)
    discRepo.recordSearch("salmon", SearchMode.VOICE, 1, "guest_local", activePrivacy) // suppressed when voiceSearchHistoryEnabled = false
    discRepo.recordSearch("tomato", SearchMode.IMAGE, 3, "guest_local", activePrivacy) // suppressed when imageSearchHistoryEnabled = false
    discRepo.recordSearch("chickpeas", SearchMode.TEXT, 2, "user_signed_in", activePrivacy)

    val guestHistory = discRepo.observeSearchHistory("guest_local").first()
    val userHistory = discRepo.observeSearchHistory("user_signed_in").first()
    assertEquals(listOf("pasta"), guestHistory.map { it.queryText })
    assertEquals(listOf("chickpeas"), userHistory.map { it.queryText })

    discRepo.recordSearch("garlic", SearchMode.TEXT, 2, "guest_local", activePrivacy.copy(searchHistoryPaused = true))
    assertEquals(1, discRepo.observeSearchHistory("guest_local").first().size)

    discRepo.clearSearchHistory("guest_local")
    assertTrue(discRepo.observeSearchHistory("guest_local").first().isEmpty())
    assertEquals(1, discRepo.observeSearchHistory("user_signed_in").first().size)

    // Discovery feedback persistence
    discRepo.recordDiscoveryFeedback("rec_garlic_basil_pasta", DiscoveryFeedbackType.HIDE, "")
    val fb = discRepo.feedbackRecords.first()
    assertEquals(1, fb.size)
    assertEquals(DiscoveryFeedbackType.HIDE, fb.first().actionType)
    discRepo.removeDiscoveryFeedback("rec_garlic_basil_pasta", DiscoveryFeedbackType.HIDE)
    assertTrue(discRepo.feedbackRecords.first().isEmpty())
  }
}

private class InMemorySavedRecipeDao : SavedRecipeDao {
  private val saved = MutableStateFlow<List<SavedRecipeEntity>>(emptyList())
  private val collections = MutableStateFlow<List<RecipeCollectionEntity>>(emptyList())
  private val refs = MutableStateFlow<List<CollectionRecipeCrossRef>>(emptyList())

  override fun observeSavedRecipeIds(): Flow<List<String>> = saved.map { l -> l.map { it.recipeId } }
  override fun observeIsSaved(recipeId: String): Flow<Boolean> = saved.map { l -> l.any { it.recipeId == recipeId } }
  override suspend fun insertSaved(entity: SavedRecipeEntity) {
    saved.value = saved.value.filterNot { it.recipeId == entity.recipeId } + entity
  }
  override suspend fun deleteSaved(recipeId: String) {
    saved.value = saved.value.filterNot { it.recipeId == recipeId }
  }
  override fun observeCollections(): Flow<List<RecipeCollectionEntity>> = collections.map { list ->
    list.sortedWith(compareByDescending<RecipeCollectionEntity> { it.isDefault }.thenBy { it.sortOrder }.thenBy { it.createdAtMillis })
  }
  override suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity? = collections.value.firstOrNull { it.id == collectionId }
  override suspend fun insertCollection(entity: RecipeCollectionEntity) {
    collections.value = collections.value.filterNot { it.id == entity.id } + entity
  }
  override suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long) {
    collections.value = collections.value.map { if (it.id == collectionId && !it.isDefault) it.copy(name = newName, updatedAtMillis = updatedAt) else it }
  }
  override suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long) {
    collections.value = collections.value.map { if (it.id == collectionId && !it.isDefault) it.copy(description = description, isSharedWithHousehold = shared, updatedAtMillis = updatedAt) else it }
  }
  override suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long) {
    collections.value = collections.value.map { if (it.id == collectionId && !it.isDefault) it.copy(sortOrder = sortOrder, updatedAtMillis = updatedAt) else it }
  }
  override suspend fun deleteCollection(collectionId: String) {
    collections.value = collections.value.filterNot { it.id == collectionId && !it.isDefault }
  }
  override fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>> = refs
  override suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef> = refs.value.filter { it.collectionId == collectionId }
  override suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef) {
    if (refs.value.none { it.collectionId == ref.collectionId && it.recipeId == ref.recipeId }) {
      refs.value = refs.value + ref
    }
  }
  override suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {
    refs.value = refs.value.filterNot { it.collectionId == collectionId && it.recipeId == recipeId }
  }
  override suspend fun clearCollectionRefs(collectionId: String) {
    refs.value = refs.value.filterNot { it.collectionId == collectionId }
  }
}

private class InMemoryRecentDao : RecentlyViewedDao {
  private val entries = MutableStateFlow<List<RecentlyViewedEntity>>(emptyList())
  override fun observeRecentlyViewedIds(): Flow<List<String>> = entries.map { it.sortedByDescending { e -> e.viewedAtMillis }.map { e -> e.recipeId } }
  override suspend fun recordView(entity: RecentlyViewedEntity) {
    entries.value = entries.value.filterNot { it.recipeId == entity.recipeId } + entity
  }
  override suspend fun clearHistory() { entries.value = emptyList() }
}

private class InMemoryDiscoveryDao : DiscoveryDao {
  private val history = MutableStateFlow<List<SearchHistoryEntity>>(emptyList())
  private val feedback = MutableStateFlow<List<DiscoveryFeedbackEntity>>(emptyList())

  override fun observeSearchHistory(localUserId: String): Flow<List<SearchHistoryEntity>> =
    history.map { l -> l.filter { it.localUserId == localUserId }.sortedByDescending { it.searchedAtMillis } }
  override suspend fun getAllSearchHistoryOnce(): List<SearchHistoryEntity> = history.value
  override suspend fun upsertSearchHistory(entry: SearchHistoryEntity) {
    history.value = history.value.filterNot { it.id == entry.id } + entry
  }
  override suspend fun deleteSearchHistoryById(id: String) {
    history.value = history.value.filterNot { it.id == id }
  }
  override suspend fun clearSearchHistoryForUser(localUserId: String) {
    history.value = history.value.filterNot { it.localUserId == localUserId }
  }
  override suspend fun clearAllSearchHistory() { history.value = emptyList() }

  override fun observeDiscoveryFeedback(): Flow<List<DiscoveryFeedbackEntity>> = feedback
  override suspend fun getAllDiscoveryFeedbackOnce(): List<DiscoveryFeedbackEntity> = feedback.value
  override suspend fun upsertDiscoveryFeedback(entity: DiscoveryFeedbackEntity) {
    feedback.value = feedback.value.filterNot { it.id == entity.id } + entity
  }
  override suspend fun deleteFeedbackByRecipeAndType(recipeId: String, actionType: String) {
    feedback.value = feedback.value.filterNot { it.recipeId == recipeId && it.actionType == actionType }
  }
  override suspend fun deleteFeedbackById(id: String) {
    feedback.value = feedback.value.filterNot { it.id == id }
  }
  override suspend fun clearAllDiscoveryFeedback() { feedback.value = emptyList() }
}
