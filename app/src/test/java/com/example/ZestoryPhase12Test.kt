package com.example

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.engine.IngredientNutritionReferenceEngine
import com.example.core.ai.engine.IngredientUnderstandingEngine
import com.example.core.ai.engine.VisualAssetManager
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.BudgetTier
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.RecipeQualityValidator
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.data.CulinaryStudioRepository
import com.example.core.data.RecipeRepository
import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.CreatedRecipeEntity
import com.example.core.database.CulinaryStudioDao
import com.example.core.database.RecentlyViewedDao
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.RecipeDraftEntity
import com.example.core.database.RecipeGenerationHistoryEntity
import com.example.core.database.RecipeJsonCodec
import com.example.core.database.RecipeVersionEntity
import com.example.core.database.RecipeVisualAssetEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.intelligence.RecipeExportManager
import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag
import com.example.core.model.GenerationAttemptStatus
import com.example.core.model.IngredientCategory
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeProvenanceType
import com.example.core.model.RecipeStep
import com.example.core.model.StudioDraftSnapshot
import com.example.core.model.StudioIngredientAvailability
import com.example.core.model.UserPreferences
import com.example.core.model.VisualFallbackMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryPhase12Test {

  private class FakeCulinaryStudioDao : CulinaryStudioDao {
    private val created = MutableStateFlow<List<CreatedRecipeEntity>>(emptyList())
    private val drafts = linkedMapOf<String, RecipeDraftEntity>()
    private val versions = MutableStateFlow<List<RecipeVersionEntity>>(emptyList())
    private val history = MutableStateFlow<List<RecipeGenerationHistoryEntity>>(emptyList())
    private val visuals = linkedMapOf<String, MutableList<RecipeVisualAssetEntity>>()

    override fun observeCreatedRecipes(): Flow<List<CreatedRecipeEntity>> = created
    override suspend fun getCreatedRecipesOnce(): List<CreatedRecipeEntity> = created.value
    override suspend fun getCreatedRecipeById(id: String): CreatedRecipeEntity? = created.value.firstOrNull { it.id == id }
    override suspend fun upsertCreatedRecipe(entity: CreatedRecipeEntity) {
      created.value = listOf(entity) + created.value.filterNot { it.id == entity.id }
    }
    override suspend fun deleteCreatedRecipe(id: String) {
      created.value = created.value.filterNot { it.id == id }
    }
    override suspend fun getDraft(draftId: String): RecipeDraftEntity? = drafts[draftId]
    override suspend fun upsertDraft(draft: RecipeDraftEntity) {
      drafts[draft.draftId] = draft
    }
    override suspend fun deleteDraft(draftId: String) {
      drafts.remove(draftId)
    }
    override fun observeVersionsForRecipe(recipeId: String): Flow<List<RecipeVersionEntity>> =
      versions.map { list -> list.filter { it.recipeId == recipeId }.sortedByDescending { it.versionNumber } }
    override suspend fun getVersionsForRecipeOnce(recipeId: String): List<RecipeVersionEntity> =
      versions.value.filter { it.recipeId == recipeId }.sortedByDescending { it.versionNumber }
    override suspend fun insertVersion(entity: RecipeVersionEntity) {
      versions.value = versions.value.filterNot { it.id == entity.id } + entity
    }
    override fun observeGenerationHistory(): Flow<List<RecipeGenerationHistoryEntity>> = history
    override suspend fun upsertGenerationHistory(entry: RecipeGenerationHistoryEntity) {
      history.value = listOf(entry) + history.value.filterNot { it.id == entry.id }
    }
    override suspend fun getVisualAssetsForRecipeOnce(recipeId: String): List<RecipeVisualAssetEntity> =
      visuals[recipeId].orEmpty()
    override suspend fun upsertVisualAssets(assets: List<RecipeVisualAssetEntity>) {
      val rid = assets.firstOrNull()?.recipeId ?: return
      visuals[rid] = assets.toMutableList()
    }
    override suspend fun clearVisualAssetsForRecipe(recipeId: String) {
      visuals.remove(recipeId)
    }
  }

  private class FakeSavedRecipeDao : SavedRecipeDao {
    private val savedIds = MutableStateFlow<List<String>>(emptyList())
    private val collections = MutableStateFlow<List<RecipeCollectionEntity>>(emptyList())
    private val refs = MutableStateFlow<List<CollectionRecipeCrossRef>>(emptyList())
    override fun observeSavedRecipeIds(): Flow<List<String>> = savedIds
    override fun observeIsSaved(recipeId: String): Flow<Boolean> = savedIds.map { recipeId in it }
    override suspend fun insertSaved(entity: SavedRecipeEntity) {
      if (entity.recipeId !in savedIds.value) savedIds.value = listOf(entity.recipeId) + savedIds.value
    }
    override suspend fun deleteSaved(recipeId: String) {
      savedIds.value = savedIds.value.filterNot { it == recipeId }
    }
    override fun observeCollections(): Flow<List<RecipeCollectionEntity>> = collections
    override suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity? =
      collections.value.firstOrNull { it.id == collectionId }
    override suspend fun insertCollection(entity: RecipeCollectionEntity) {
      collections.value = collections.value.filterNot { it.id == entity.id } + entity
    }
    override suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long) {}
    override suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long) {}
    override suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long) {}
    override suspend fun deleteCollection(collectionId: String) {}
    override fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>> = refs
    override suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef> =
      refs.value.filter { it.collectionId == collectionId }
    override suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef) {}
    override suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {}
    override suspend fun clearCollectionRefs(collectionId: String) {}
  }

  private class FakeRecentlyViewedDao : RecentlyViewedDao {
    private val ids = MutableStateFlow<List<String>>(emptyList())
    override fun observeRecentlyViewedIds(): Flow<List<String>> = ids
    override suspend fun recordView(entity: RecentlyViewedEntity) {}
    override suspend fun clearHistory() {}
  }

  private fun sampleRecipe(): Recipe = Recipe(
    id = "studio_sample_1",
    title = "Garlic Chickpea & Spinach Skillet",
    subtitle = "Savory Mediterranean skillet meal",
    cuisine = "Mediterranean",
    mealType = MealType.DINNER,
    cookMinutes = 14,
    prepMinutes = 6,
    defaultServings = 2,
    difficulty = RecipeDifficulty.EASY,
    dietaryTags = listOf(DietaryTag.VEGAN, DietaryTag.GLUTEN_FREE),
    imageRes = 0,
    ingredients = listOf(
      RecipeIngredient("i1", "Chickpeas", "chickpeas", 240.0, "g", IngredientCategory.PANTRY, "rinsed"),
      RecipeIngredient("i2", "Spinach", "spinach", 120.0, "g", IngredientCategory.PRODUCE, "washed"),
      RecipeIngredient("i3", "Olive Oil", "olive oil", 1.0, "tbsp", IngredientCategory.PANTRY, ""),
      RecipeIngredient("i4", "Garlic", "garlic", 2.0, "clove", IngredientCategory.PRODUCE, "minced"),
      RecipeIngredient("i5", "Salt", "salt", 0.5, "tsp", IngredientCategory.PANTRY, "to taste", isOptional = true),
    ),
    steps = listOf(
      RecipeStep(1, "Prep Aromatics", "Wash spinach, drain chickpeas, and mince garlic.", estimatedMinutes = 6),
      RecipeStep(2, "Warm & Sear", "Warm olive oil in a skillet, add garlic and chickpeas for 6 minutes.", suggestedTimerSeconds = 360, estimatedMinutes = 6),
      RecipeStep(3, "Wilt & Serve", "Fold in spinach until wilted, season with salt, and serve warm.", estimatedMinutes = 4),
    ),
    equipment = listOf("Skillet", "Cutting Board"),
    isAiGenerated = true,
    isDevelopmentSample = false,
    provenanceType = RecipeProvenanceType.AI_GENERATED,
    sourceAttribution = "Simulated Demo — Not Real AI",
    servingSuggestions = listOf("Serve with lemon wedges or warm flatbread"),
    storageGuidance = "Refrigerate airtight for up to 3 days.",
    cookingTechniques = listOf("Sautéing", "Wilting greens"),
  )

  @Test
  fun generationAcrossModes_respectsUnconfiguredMode_andDocumentsMissingDataInDemoMode() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.UNCONFIGURED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)

    // Unconfigured must fail cleanly with NotConfigured instead of faking live AI
    val unconf = gateway.generateRecipe(RecipeGenerationRequest(mode = RecipeGenerationMode.BUDGET_AWARE))
    assertTrue(unconf is AiResult.Failure)
    assertTrue((unconf as AiResult.Failure).failure is AiFailure.NotConfigured)

    // Switch to DEMO_SIMULATED and verify all Phase 12 modes
    registry.setOperatingMode(AiOperatingMode.DEMO_SIMULATED)

    val budgetRes = gateway.generateRecipe(
      RecipeGenerationRequest(
        mode = RecipeGenerationMode.BUDGET_AWARE,
        availableIngredients = listOf("Chickpeas", "Tomato"),
        budget = BudgetTier.LOW,
        knownIngredientPricesCount = 0,
      ),
    )
    assertTrue(budgetRes is AiResult.Success)
    val budgetData = (budgetRes as AiResult.Success).data
    assertNotNull(budgetData.modeLimitationsNote)
    assertTrue(budgetData.modeLimitationsNote!!.contains("price", ignoreCase = true))

    val leftoverRes = gateway.generateRecipe(
      RecipeGenerationRequest(
        mode = RecipeGenerationMode.LEFTOVER_RESCUE,
        leftoverItems = listOf("Roasted Potato", "Spinach"),
        instructionDetailLevel = InstructionDetailLevel.BEGINNER_DETAILED,
      ),
    )
    assertTrue(leftoverRes is AiResult.Success)
    val leftoverData = (leftoverRes as AiResult.Success).data
    assertTrue(leftoverData.recipe.steps.any { it.instruction.length > 30 })

    val cuisineRes = gateway.generateRecipe(
      RecipeGenerationRequest(
        mode = RecipeGenerationMode.CUISINE_BASED,
        cuisine = "Indian",
        availableIngredients = listOf("Chickpeas", "Tomato"),
      ),
    )
    assertTrue(cuisineRes is AiResult.Success)
    assertEquals("Indian", (cuisineRes as AiResult.Success).data.recipe.cuisine)
  }

  @Test
  fun ingredientUnderstanding_handlesQuantitiesUnitsPrepGroupingAndStrictNonEquivalence() {
    val parsed = IngredientUnderstandingEngine.parseAndUnderstand(
      rawInput = "2 tbsp finely chopped garlic",
      ownedInventoryKeys = setOf("garlic"),
    )
    assertEquals("Garlic", parsed.displayName)
    assertEquals("garlic", parsed.canonicalKey)
    assertEquals(2.0, parsed.quantity ?: 0.0, 0.01)
    assertEquals("tbsp", parsed.rawUnit)
    assertEquals("Aromatics", parsed.ingredientGroup)
    assertTrue(parsed.preparationStates.contains("finely chopped"))
    assertEquals(StudioIngredientAvailability.AVAILABLE_IN_INVENTORY, parsed.availability)

    val optionalParsed = IngredientUnderstandingEngine.parseAndUnderstand("Fresh basil (optional)")
    assertTrue(optionalParsed.isOptional)
    assertEquals(StudioIngredientAvailability.OPTIONAL, optionalParsed.availability)

    // Strict non-equivalence protection
    assertFalse(IngredientUnderstandingEngine.areIngredientsEquivalent("almond milk", "cow milk"))
    assertFalse(IngredientUnderstandingEngine.areIngredientsEquivalent("sweet potato", "potato"))
    assertTrue(IngredientUnderstandingEngine.areIngredientsEquivalent("scallion", "green onion"))
  }

  @Test
  fun qualityValidator_separatesFactsSuggestionsEstimatesAndDetectsBlockingDefects() {
    val valid = RecipeQualityValidator.validate(sampleRecipe())
    assertTrue(valid.isStructurallyValid)
    assertTrue(valid.isSafetyCleared)
    assertTrue(valid.validatedStructuralFacts.isNotEmpty())
    assertTrue(valid.aiCulinarySuggestions.isNotEmpty())
    assertTrue(valid.estimatedValues.isNotEmpty())
    assertTrue(valid.unverifiedInformation.any { it.contains("not physically kitchen-tested", ignoreCase = true) })

    // Invalid quantity + empty step + excluded equipment contradiction
    val broken = sampleRecipe().copy(
      ingredients = listOf(RecipeIngredient("bad", "Salt", "salt", -2.0, "tsp", IngredientCategory.PANTRY)),
      steps = listOf(RecipeStep(2, "Empty", "", null)),
      equipment = listOf("Deep Fryer"),
    )
    val invalidReport = RecipeQualityValidator.validate(
      recipe = broken,
      excludedEquipment = setOf("Deep Fryer"),
    )
    assertFalse(invalidReport.isStructurallyValid)
    assertTrue(invalidReport.blockingErrors.any { it.contains("non-positive", ignoreCase = true) })
    assertTrue(invalidReport.blockingErrors.any { it.contains("sequential", ignoreCase = true) })
    assertTrue(invalidReport.blockingErrors.any { it.contains("excluded equipment", ignoreCase = true) })
  }

  @Test
  fun safetyRules_blockAllergensDuringGenerationAndFilterSubstitutions() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.DEMO_SIMULATED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)

    // Dairy/Sesame allergy should never surface Dairy/Sesame substitutions or generated items
    val subRes = gateway.suggestSubstitutions(
      SubstitutionRequest(
        originalIngredient = "Butter",
        requiredQuantity = 2.0,
        unit = "tbsp",
        recipeTitle = "Warm Garlic Toast",
        cookingMethod = "Baking",
        userInventory = listOf("Olive Oil"),
        allergies = setOf(AllergyOption.DAIRY, AllergyOption.TREE_NUTS),
        strictDietaryTags = setOf(DietaryTag.DAIRY_FREE),
      ),
    )
    assertTrue(subRes is AiResult.Success)
    val opts = (subRes as AiResult.Success).data
    assertFalse(opts.any { it.substituteName.contains("butter", ignoreCase = true) || it.substituteName.contains("ghee", ignoreCase = true) })

    val genRes = gateway.generateRecipe(
      RecipeGenerationRequest(
        mode = RecipeGenerationMode.DIETARY_SPECIFIC,
        availableIngredients = listOf("Tahini", "Chickpeas", "Spinach", "Lemon"),
        allergies = setOf(AllergyOption.SESAME),
        strictDietaryTags = setOf(DietaryTag.VEGAN),
      ),
    )
    assertTrue(genRes is AiResult.Success)
    val generated = (genRes as AiResult.Success).data.recipe
    assertFalse(generated.ingredients.any { it.normalizedKey.contains("tahini") })
  }

  @Test
  fun selectiveSectionRegeneration_preservesUnaffectedSteps() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.DEMO_SIMULATED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)
    val base = sampleRecipe()

    // Rewrite Step 2 only — Step 1 and Step 3 remain intact
    val rewriteRes = gateway.editRecipe(
      RecipeEditRequest(
        recipe = base,
        operation = RecipeEditOperation.REWRITE_STEP,
        targetStepNumber = 2,
        instructionNotes = "add extra char",
      ),
      UserPreferences(),
    )
    assertTrue(rewriteRes is AiResult.Success)
    val updated = (rewriteRes as AiResult.Success).data.updatedRecipe
    assertEquals(base.steps[0].instruction, updated.steps[0].instruction)
    assertNotEquals(base.steps[1].instruction, updated.steps[1].instruction)
    assertEquals(base.steps[2].instruction, updated.steps[2].instruction)

    // Regenerate title only — ingredients and steps stay identical
    val titleRes = gateway.editRecipe(
      RecipeEditRequest(recipe = base, operation = RecipeEditOperation.REGENERATE_TITLE),
      UserPreferences(),
    )
    assertTrue(titleRes is AiResult.Success)
    val titled = (titleRes as AiResult.Success).data.updatedRecipe
    assertNotEquals(base.title, titled.title)
    assertEquals(base.ingredients, titled.ingredients)
  }

  @Test
  fun versionHistory_diffCompare_draftPersistence_andGenerationRecoveryHistory_workOffline() = runBlocking {
    val studioDao = FakeCulinaryStudioDao()
    val recipeRepo = RecipeRepository(FakeSavedRecipeDao(), FakeRecentlyViewedDao())
    val studioRepo = CulinaryStudioRepository(studioDao, recipeRepo)

    val v1Recipe = sampleRecipe()
    val saved = studioRepo.saveCreatedOrUpdatedRecipe(v1Recipe, changeSummary = "Initial v1")
    val v2Recipe = saved.copy(title = "Smoky Garlic Chickpea Skillet", cookMinutes = 18)
    studioRepo.saveCreatedOrUpdatedRecipe(v2Recipe, changeSummary = "Renamed & tuned cook time", modifiedFields = listOf("title", "time"))

    val versions = studioRepo.getVersionsOnce(saved.id)
    assertEquals(2, versions.size)
    val diff = studioRepo.computeVersionDiff(versions.last(), versions.first())
    assertTrue("title" in diff.changedFields)
    assertTrue(diff.diffLines.any { it.contains("Smoky Garlic Chickpea Skillet") })

    // Offline draft persistence
    val draft = StudioDraftSnapshot(
      modeName = RecipeGenerationMode.LEFTOVER_RESCUE.name,
      selectedIngredients = listOf("Chickpeas", "Spinach"),
      manualIngredientInput = "2 cloves minced garlic",
      promptIdea = "Warm Mediterranean bowl",
      servingCount = 4,
    )
    studioRepo.saveStudioDraft(draft, v2Recipe)
    val loadedDraft = studioRepo.loadStudioDraft()
    assertNotNull(loadedDraft)
    assertEquals(4, loadedDraft!!.first.servingCount)
    assertEquals(v2Recipe.title, loadedDraft.second?.title)

    // Failure & cancellation recovery history
    studioRepo.recordGenerationAttempt(
      attemptId = "att_1",
      modeLabel = "Quick Meals",
      promptSummary = "15m pasta",
      status = GenerationAttemptStatus.FAILED,
      errorMessage = "Temporary timeout",
      partialRecoveryHint = "Draft kept intact.",
    )
    val hist = studioRepo.generationHistory.first()
    assertEquals(1, hist.size)
    assertTrue(hist.first().canRetry)
    assertEquals(GenerationAttemptStatus.FAILED, hist.first().status)

    // Codec round-trip preserves Phase 12 provenance & notes
    val json = RecipeJsonCodec.encodeRecipe(v2Recipe)
    val decoded = RecipeJsonCodec.decodeRecipe(json)
    assertNotNull(decoded)
    assertEquals(RecipeProvenanceType.AI_GENERATED, decoded!!.provenanceType)
    assertEquals(v2Recipe.storageGuidance, decoded.storageGuidance)
  }

  @Test
  fun adaptiveScaling_nutritionReference_visualFallback_andExportFormatting_preserveAccuracyAndDisclaimers() {
    val base = sampleRecipe()

    // Scaling from 2 -> 8 servings: preserves baseRecipe, flags non-linear seasoning, converts large grams/tsp cleanly
    val scaling = AdaptiveScalingEngine.scaleRecipe(base, 8)
    assertEquals(2, scaling.baseServings)
    assertEquals(8, scaling.targetServings)
    assertTrue(scaling.scalingWarnings.isNotEmpty())
    assertTrue(base.ingredients.first().baseQuantity == 240.0) // Base recipe unmutated

    // Ingredient-level nutrition estimation calculates per-serving & whole-recipe + micronutrients + honest disclaimer
    val nutrition = IngredientNutritionReferenceEngine.estimateFromIngredients(base, 4)
    assertTrue(nutrition.perServing.caloriesPerServing > 0)
    assertEquals(4, nutrition.servings)
    assertTrue(nutrition.wholeRecipeCalories >= nutrition.perServing.caloriesPerServing * 3)
    assertTrue(nutrition.referenceCoveragePercent > 0)
    assertFalse(nutrition.isVerifiedDatabaseFact)
    assertTrue(nutrition.disclaimer.contains("not laboratory", ignoreCase = true))

    // Visual asset consistency & 2.5D/3D fallback capability
    val inconsistent = VisualAssetManager.validateVisualConsistency(base, "Grilled salmon with peanut glaze")
    assertFalse(inconsistent.first)
    val variants = VisualAssetManager.buildVisualVariantsForRecipe(base, isAiGeneratedVisualsAvailable = true)
    assertEquals(4, variants.size)
    assertTrue(variants.all { it.isAiGeneratedConcept })
    val cap = VisualAssetManager.resolveThreeDCapability(null, base)
    assertFalse(cap.hasBundledGlbRenderer)
    assertEquals(VisualFallbackMode.INTERACTIVE_2_5D_TURNTABLE, cap.activeFallbackMode)

    // Export formatting preserves scaled quantities, provenance, instructions & disclaimers
    val exported = RecipeExportManager.formatRecipeText(base, servings = 4, nutrition = nutrition)
    assertTrue(exported.contains(base.title))
    assertTrue(exported.contains("Servings: 4 (Original: 2)"))
    assertTrue(exported.contains(RecipeProvenanceType.AI_GENERATED.label))
    assertTrue(exported.contains("Whole Recipe (4 servings)"))
    assertTrue(exported.contains("not physically kitchen-tested", ignoreCase = true))
  }
}
