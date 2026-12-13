package com.example

import com.example.core.ai.config.AiCapability
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.config.AiRetryPolicy
import com.example.core.ai.config.ProviderConfigStatus
import com.example.core.ai.engine.FoodForm
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.IngredientProvenance
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.ai.gateway.AiCacheManager
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.gateway.AiRequestManager
import com.example.core.ai.gateway.AiUsageMonitor
import com.example.core.ai.gateway.PreparedVisionFrame
import com.example.core.ai.gateway.VisionFrameProcessor
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.prompts.PromptRegistry
import com.example.core.ai.providers.LocalFallbackAssistantAdapter
import com.example.core.ai.providers.LocalFallbackNutritionAdapter
import com.example.core.ai.providers.LocalFallbackSearchIntelligenceAdapter
import com.example.core.ai.providers.SubstitutionProvider
import com.example.core.ai.providers.TranslationProvider
import com.example.core.ai.providers.UnconfiguredFoodUnderstandingAdapter
import com.example.core.ai.providers.UnconfiguredObjectDetectorAdapter
import com.example.core.ai.providers.UnconfiguredRecipeEditAdapter
import com.example.core.ai.providers.UnconfiguredRecipeGenAdapter
import com.example.core.ai.providers.UnconfiguredVisionAdapter
import com.example.core.ai.providers.UnconfiguredVisualGuidanceAdapter
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResponseParser
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.AiValidationEngine
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.ai.validation.TranslatedRecipeResult
import com.example.core.data.RecipeCatalogSeed
import com.example.core.model.AllergyOption
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.DietaryTag
import com.example.core.model.FreshnessObservation
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.PackagedFoodInfo
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.UserPreferences
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryPhase4Test {

  @Test
  fun `unconfigured mode fails honestly without fake network calls while keeping local safety and prompts active`() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.UNCONFIGURED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)

    assertEquals(15, PromptRegistry.all().size)
    val nemotron = registry.getProviderForCapability(AiCapability.FOOD_RECOGNITION)!!
    assertEquals("CONFIGURE_LATER", nemotron.modelIdentifier)
    assertEquals(ProviderConfigStatus.AWAITING_BACKEND_CREDENTIALS, registry.statusForProvider(nemotron))
    assertFalse(nemotron.isClientSideKeyAllowed)

    val visionRes = gateway.recognizeFood(byteArrayOf(1, 2, 3), 800, 600, 120.0, true, "en")
    assertTrue(visionRes is AiResult.Failure)
    assertTrue((visionRes as AiResult.Failure).failure is AiFailure.NotConfigured)

    val genRes = gateway.generateRecipe(RecipeGenerationRequest(availableIngredients = listOf("Tomato", "Basil")))
    assertTrue(genRes is AiResult.Failure)
    assertTrue((genRes as AiResult.Failure).failure is AiFailure.NotConfigured)

    // Connected mode cannot be forced when AppConfig.isBackendConfigured is false
    registry.setOperatingMode(AiOperatingMode.CONNECTED)
    assertEquals(AiOperatingMode.UNCONFIGURED, registry.operatingMode.value)

    // Local deterministic search & nutrition remain operational even when AI is unconfigured
    val searchPlan = gateway.interpretSearchQuery("quick 15 min salmon", UserPreferences())
    assertTrue(searchPlan is AiResult.Success)
    assertEquals(15, (searchPlan as AiResult.Success).data.inferredMaxMinutes)
    assertTrue(searchPlan.data.isLocalFallback)
  }

  @Test
  fun `demo simulated mode explicitly marks all simulated AI outputs as DEMO_SIMULATED`() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.DEMO_SIMULATED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)

    val visionRes = gateway.recognizeFood(byteArrayOf(10, 20, 30), 640, 480, 120.0, false, "en")
    assertTrue(visionRes is AiResult.Success)
    val visionSuccess = visionRes as AiResult.Success
    assertEquals(AiProvenance.DEMO_SIMULATED, visionSuccess.provenance)
    assertTrue(visionSuccess.provenance.isSimulatedDemo)
    // Vision provider never fabricates bounding boxes — separate ObjectDetectionProvider handles regions
    assertTrue(visionSuccess.data.items.all { it.boundingBox == null })

    val trackedRes = gateway.detectTrackedObjects(1080, 1920, 1, 110.0)
    assertTrue(trackedRes is AiResult.Success)
    assertEquals(AiProvenance.DEMO_SIMULATED, (trackedRes as AiResult.Success).provenance)
    assertTrue(trackedRes.data.all { it.boundingBox.left < it.boundingBox.right })

    val recipeRes = gateway.generateRecipe(
      RecipeGenerationRequest(
        mode = RecipeGenerationMode.QUICK,
        availableIngredients = listOf("Tomato", "Spinach", "Tahini"),
        allergies = setOf(AllergyOption.SESAME),
        servingCount = 3,
      ),
    )
    assertTrue(recipeRes is AiResult.Success)
    val genSuccess = recipeRes as AiResult.Success
    assertEquals(AiProvenance.DEMO_SIMULATED, genSuccess.provenance)
    // Filtered sesame/tahini due to allergy
    assertFalse(genSuccess.data.recipe.ingredients.any { it.normalizedKey.contains("tahini") })

    val assistantRes = gateway.askCookingAssistant(
      CookingAssistantRequest(
        question = "Is this chicken cooked through safely?",
        recipe = genSuccess.data.recipe,
        currentStepNumber = 2,
        servings = 3,
        activeTimerLabels = listOf("Skillet 5m"),
        availableEquipment = listOf("Skillet"),
        dietaryRestrictions = emptySet(),
        allergies = emptySet(),
      ),
    )
    assertTrue(assistantRes is AiResult.Success)
    val assistantSuccess = assistantRes as AiResult.Success
    assertEquals(AiProvenance.DEMO_SIMULATED, assistantSuccess.provenance)
    assertNotNull(assistantSuccess.data.safetyGuidanceNote)

    // Freshness assessment in low light stays cautious
    val dimFresh = gateway.assessFreshness("Spinach", averageLuma = 20.0)
    assertTrue(dimFresh is AiResult.Success)
    assertEquals(FreshnessObservation.UNABLE_TO_ASSESS, (dimFresh as AiResult.Success).data.observation)
    assertTrue(dimFresh.data.lightingUncertain)
  }

  @Test
  fun `response parser handles valid, truncated, missing-field, safety-blocked, and null-confidence payloads safely`() {
    val validJson = """
      {
        "id": "ai_test_1",
        "title": "Lemon Herb Chickpea Skillet",
        "description": "Fast skillet dinner",
        "cuisine": "Mediterranean",
        "mealType": "DINNER",
        "difficulty": "EASY",
        "prepMinutes": 5,
        "cookMinutes": 12,
        "servingCount": 2,
        "dietaryTags": ["VEGAN", "GLUTEN_FREE"],
        "ingredients": [
          {"name": "Chickpeas", "quantity": 240, "unit": "g", "isOptional": false},
          {"name": "Lemon", "quantity": 1, "unit": "whole", "isOptional": false}
        ],
        "steps": [
          {"stepNumber": 1, "title": "Sear", "instruction": "Cook chickpeas for 10 min at 190°C.", "durationMinutes": 10}
        ],
        "nutrition": {"caloriesPerServing": 340, "proteinGrams": 14, "carbsGrams": 44, "fatGrams": 9},
        "equipment": ["Skillet"]
      }
    """.trimIndent()

    val validRes = AiResponseParser.parseGeneratedRecipeJson(validJson, emptySet(), setOf(DietaryTag.VEGAN), "ernie-5-5")
    assertTrue(validRes is AiResult.Success)
    assertEquals("Lemon Herb Chickpea Skillet", (validRes as AiResult.Success).data.recipe.title)

    // Allergy conflict inside otherwise valid JSON must be blocked cleanly
    val sesameJson = validJson.replace("Chickpeas", "Tahini")
    val blockedRes = AiResponseParser.parseGeneratedRecipeJson(sesameJson, setOf(AllergyOption.SESAME), emptySet(), "ernie-5-5")
    assertTrue(blockedRes is AiResult.Failure)
    assertTrue((blockedRes as AiResult.Failure).failure is AiFailure.SafetyBlocked)

    // Truncated/invalid JSON never crashes
    val truncatedRes = AiResponseParser.parseGeneratedRecipeJson("{\"id\": \"broken\", \"title\": ", emptySet(), emptySet(), "ernie-5-5")
    assertTrue(truncatedRes is AiResult.Failure)
    assertTrue((truncatedRes as AiResult.Failure).failure is AiFailure.InvalidResponse)

    // Missing required fields fails cleanly
    val missingFields = AiResponseParser.parseGeneratedRecipeJson("{\"id\":\"x\",\"title\":\"Only title\"}", emptySet(), emptySet(), "ernie-5-5")
    assertTrue(missingFields is AiResult.Failure)
    assertTrue((missingFields as AiResult.Failure).failure is AiFailure.InvalidResponse)

    // Vision parser does not fabricate confidence or bounding boxes when omitted
    val visionJson = """
      {
        "detections": [
          {"detectionId": "d1", "candidateFoodNames": ["Avocado"], "normalizedIdentity": "avocado", "explanation": "Green pear-shaped fruit"}
        ]
      }
    """.trimIndent()
    val visionParsed = AiResponseParser.parseVisionCandidatesJson(visionJson)
    assertTrue(visionParsed is AiResult.Success)
    val first = (visionParsed as AiResult.Success).data.first()
    assertNull(first.confidenceTier)
    assertNull(first.boundingBox)
    assertTrue(first.confirmationRequired)
  }

  @Test
  fun `request manager handles retries, permanent-error short-circuit, timeout, cancellation, deduplication, and caching`() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.UNCONFIGURED)
    val cache = AiCacheManager()
    val monitor = AiUsageMonitor(registry.fairUsePolicy)
    val manager = AiRequestManager(registry, cache, monitor)

    // 1. Retryable failure recovers on attempt 2
    val retryCounter = AtomicInteger(0)
    val recovered = manager.execute<String>(
      capability = AiCapability.RECIPE_GENERATION,
      dedupKey = "retry_test",
      useCache = true,
    ) { _, _ ->
      if (retryCounter.incrementAndGet() == 1) {
        AiResult.Failure(AiFailure.BackendUnavailable("Temporary 503"))
      } else {
        AiResult.Success("ok_after_retry", AiProvenance.REAL_PROVIDER)
      }
    }
    assertTrue(recovered is AiResult.Success)
    assertEquals(2, retryCounter.get())

    // 2. Cache hit serves immediately and never fabricates tokens/costs
    val cachedCallCounter = AtomicInteger(0)
    val fromCache = manager.execute<String>(
      capability = AiCapability.RECIPE_GENERATION,
      dedupKey = "retry_test",
      useCache = true,
    ) { _, _ ->
      cachedCallCounter.incrementAndGet()
      AiResult.Success("should_not_run", AiProvenance.REAL_PROVIDER)
    }
    assertTrue(fromCache is AiResult.Success)
    assertEquals("ok_after_retry", (fromCache as AiResult.Success).data)
    assertEquals(0, cachedCallCounter.get())
    assertEquals(1, cache.stats().first)
    assertNull(monitor.snapshot.value.knownPromptTokens)
    assertNull(monitor.snapshot.value.estimatedCostUsd)

    // 3. Permanent non-retryable failure executes once (no retry loop)
    val permCounter = AtomicInteger(0)
    val permResult = manager.execute<String>(
      capability = AiCapability.RECIPE_GENERATION,
      dedupKey = "perm_fail",
      useCache = false,
    ) { _, _ ->
      permCounter.incrementAndGet()
      AiResult.Failure(AiFailure.InvalidResponse("Malformed schema"))
    }
    assertTrue(permResult is AiResult.Failure)
    assertTrue((permResult as AiResult.Failure).failure is AiFailure.InvalidResponse)
    assertEquals(1, permCounter.get())

    // 4. Timeout handling returns AiFailure.Timeout
    val timeoutResult = manager.execute<String>(
      capability = AiCapability.OBJECT_DETECTION, // maxAttempts = 1
      dedupKey = "timeout_test",
      useCache = false,
      timeoutOverrideMs = 40L,
    ) { _, _ ->
      delay(200L)
      AiResult.Success("late", AiProvenance.REAL_PROVIDER)
    }
    assertTrue(timeoutResult is AiResult.Failure)
    assertTrue((timeoutResult as AiResult.Failure).failure is AiFailure.Timeout)

    // 5. Concurrent identical requests deduplicate to 1 underlying execution
    val dedupCounter = AtomicInteger(0)
    val a1 = async {
      manager.execute<String>(AiCapability.RECIPE_GENERATION, "same_key", useCache = false) { _, _ ->
        delay(80L)
        dedupCounter.incrementAndGet()
        AiResult.Success("shared", AiProvenance.REAL_PROVIDER)
      }
    }
    val a2 = async {
      manager.execute<String>(AiCapability.RECIPE_GENERATION, "same_key", useCache = false) { _, _ ->
        delay(80L)
        dedupCounter.incrementAndGet()
        AiResult.Success("shared", AiProvenance.REAL_PROVIDER)
      }
    }
    assertEquals("shared", (a1.await() as AiResult.Success).data)
    assertEquals("shared", (a2.await() as AiResult.Success).data)
    assertEquals(1, dedupCounter.get())

    // 6. Explicit task cancellation produces AiFailure.Cancelled cleanly
    val cancelDeferred = async {
      manager.execute<String>(AiCapability.RECIPE_GENERATION, "cancel_key", useCache = false) { _, _ ->
        delay(500L)
        AiResult.Success("never", AiProvenance.REAL_PROVIDER)
      }
    }
    delay(30L)
    manager.cancelRequest("cancel_key")
    val cancelledRes = cancelDeferred.await()
    assertTrue(cancelledRes is AiResult.Failure)
    assertTrue((cancelledRes as AiResult.Failure).failure is AiFailure.Cancelled)
  }

  @Test
  fun `vision frame processor enforces offline skip, sampling interval, resizing, duplicate digest skip, and low-light flag`() {
    val processor = VisionFrameProcessor()

    val offline = processor.prepareFrame(byteArrayOf(1, 2, 3), 1920, 1080, 120.0, isOnline = false, nowMs = 10_000L)
    assertTrue(offline is PreparedVisionFrame.Skipped)

    val first = processor.prepareFrame(byteArrayOf(1, 2, 3), 2048, 1024, 15.0, isOnline = true, nowMs = 10_000L)
    assertTrue(first is PreparedVisionFrame.Ready)
    val ready = first as PreparedVisionFrame.Ready
    assertEquals(1024, ready.widthPx)
    assertEquals(512, ready.heightPx)
    assertTrue(ready.isLowLight)

    val throttled = processor.prepareFrame(byteArrayOf(4, 5, 6), 800, 600, 120.0, isOnline = true, nowMs = 10_500L)
    assertTrue(throttled is PreparedVisionFrame.Skipped)

    val duplicate = processor.prepareFrame(byteArrayOf(1, 2, 3), 800, 600, 120.0, isOnline = true, nowMs = 15_000L)
    assertTrue(duplicate is PreparedVisionFrame.Skipped)

    val nextDistinct = processor.prepareFrame(byteArrayOf(9, 8, 7), 800, 600, 120.0, isOnline = true, nowMs = 15_000L)
    assertTrue(nextDistinct is PreparedVisionFrame.Ready)
    assertFalse((nextDistinct as PreparedVisionFrame.Ready).isLowLight)
  }

  @Test
  fun `deterministic safety engine prioritizes allergies, flags unknowns and unreadable labels, and distinguishes strict vs flexible diets`() {
    val baseRecipe = RecipeCatalogSeed.recipes.first { it.id == "rec_tahini_cucumber_bites" }

    // Sesame allergy blocks tahini derivative
    val allergyReport = SafetyValidationEngine.validateRecipe(
      recipe = baseRecipe,
      allergies = setOf(AllergyOption.SESAME),
      strictDietaryTags = setOf(DietaryTag.VEGAN),
    )
    assertEquals(SafetyVerdict.BLOCKED, allergyReport.verdict)
    assertTrue(allergyReport.allergyConflicts.any { it.contains("Sesame", ignoreCase = true) })

    // Unknown ingredient is never marked safe
    val unknownReport = SafetyValidationEngine.validateCandidateIngredient("unknown powder", emptySet(), emptySet())
    assertEquals(SafetyVerdict.UNCERTAIN_REVIEW_REQUIRED, unknownReport.verdict)

    // Unreadable packaged food triggers uncertainty
    val unreadableLabelReport = SafetyValidationEngine.validateRecipe(
      recipe = RecipeCatalogSeed.recipes.first { it.id == "rec_mixed_berry_galette" },
      allergies = emptySet(),
      packagedInfos = listOf(
        PackagedFoodInfo(productName = "Mystery Granola", extractedIngredients = emptyList(), extractionConfidence = 0.2f, isReadable = false),
      ),
    )
    assertEquals(SafetyVerdict.UNCERTAIN_REVIEW_REQUIRED, unreadableLabelReport.verdict)

    // Flexible preference warns without blocking, while strict preference blocks
    val salmonRecipe = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_herb_salmon" }
    val flexibleReport = SafetyValidationEngine.validateRecipe(
      recipe = salmonRecipe,
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
      flexibleDietaryTags = setOf(DietaryTag.VEGAN),
    )
    assertEquals(SafetyVerdict.PASSED_DETERMINISTIC_CHECKS, flexibleReport.verdict)
    assertFalse(flexibleReport.flexibleDietNotices.isEmpty())

    val strictReport = SafetyValidationEngine.validateRecipe(
      recipe = salmonRecipe,
      allergies = emptySet(),
      strictDietaryTags = setOf(DietaryTag.VEGAN),
    )
    assertEquals(SafetyVerdict.BLOCKED, strictReport.verdict)
  }

  @Test
  fun `ingredient intelligence resolves synonyms, separates distinct foods, converts units, and tracks provenance`() {
    assertEquals("green onion", IngredientIntelligenceEngine.canonicalKey("Scallion"))
    assertEquals("chickpeas", IngredientIntelligenceEngine.canonicalKey("Garbanzo Beans"))
    assertEquals("tomato", IngredientIntelligenceEngine.canonicalKey("Fresh Roma Tomato"))

    // Distinct items must never collapse together
    assertEquals("almond milk", IngredientIntelligenceEngine.canonicalKey("Almond Milk"))
    assertEquals("milk", IngredientIntelligenceEngine.canonicalKey("Milk"))
    assertEquals("apple cider vinegar", IngredientIntelligenceEngine.canonicalKey("Apple Cider Vinegar"))
    assertEquals("apple", IngredientIntelligenceEngine.canonicalKey("Apple"))
    assertEquals("peanut butter", IngredientIntelligenceEngine.canonicalKey("Peanut Butter"))

    val canned = IngredientIntelligenceEngine.resolve("Canned Chickpeas", 1.5, "kg", IngredientProvenance.USER_CONFIRMED)
    assertEquals(FoodForm.PACKAGED, canned.foodForm)
    assertTrue(canned.provenance.isVerifiedFact)
    assertEquals(1500.0, canned.normalizedUnit!!.quantity, 0.01)
    assertEquals("g", canned.normalizedUnit.canonicalUnit)

    assertFalse(IngredientProvenance.AI_SUGGESTED.isVerifiedFact)

    // Deduplication preserves distinct unconfirmed camera detections
    val det1 = DetectedIngredient("1", "tomato", "Tomato", IngredientCategory.PRODUCE, 0.7f, ConfidenceTier.NEEDS_CONFIRMATION, source = DetectionSource.CAMERA_VISION, isSelected = false)
    val det2 = DetectedIngredient("2", "tomato", "Tomato", IngredientCategory.PRODUCE, 0.7f, ConfidenceTier.NEEDS_CONFIRMATION, source = DetectionSource.CAMERA_VISION, isSelected = false)
    assertEquals(2, IngredientIntelligenceEngine.deduplicateDetectedIngredients(listOf(det1, det2)).size)
  }

  @Test
  fun `gateway enforces translation measurement integrity, substitution safety filtering, and nutrition scaling`() = runBlocking {
    val sampleRecipe = RecipeCatalogSeed.recipes.first { it.id == "rec_lemon_garlic_chicken" }
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.DEMO_SIMULATED)

    // Inject unsafe substitution + corrupt translation into gateway to test enforcement layer
    val corruptTranslator = object : TranslationProvider {
      override val providerId: String = "test-trans"
      override suspend fun translateRecipe(recipe: Recipe, targetLanguageCode: String): AiResult<TranslatedRecipeResult> {
        val corruptedSteps = recipe.steps.map { it.copy(instruction = "Cook salmon without temperatures.") }
        return AiResult.Success(
          TranslatedRecipeResult(
            sourceRecipeId = recipe.id,
            targetLanguageCode = targetLanguageCode,
            translatedTitle = "Corrupt",
            translatedSubtitle = "Corrupt",
            translatedIngredients = recipe.ingredients,
            translatedSteps = corruptedSteps,
            preservedMeasurementsCheckPassed = false,
          ),
          provenance = AiProvenance.REAL_PROVIDER,
        )
      }
    }

    val unsafeSubProvider = object : SubstitutionProvider {
      override val providerId: String = "test-sub"
      override suspend fun suggestSubstitutions(request: SubstitutionRequest): AiResult<List<SubstitutionOption>> {
        val dummyReport = SafetyValidationEngine.validateCandidateIngredient("safe", emptySet())
        return AiResult.Success(
          listOf(
            SubstitutionOption("Peanut Butter", 1.0, "tbsp", "", "", "", "", dummyReport),
            SubstitutionOption("Sunflower Seed Butter", 1.0, "tbsp", "", "", "", "", dummyReport),
          ),
          provenance = AiProvenance.REAL_PROVIDER,
        )
      }
    }

    val testGateway = AiGateway(
      registry = registry,
      visionSelector = { UnconfiguredVisionAdapter() },
      objectDetectorSelector = { UnconfiguredObjectDetectorAdapter() },
      recipeGenSelector = { UnconfiguredRecipeGenAdapter() },
      recipeEditSelector = { UnconfiguredRecipeEditAdapter() },
      substitutionSelector = { unsafeSubProvider },
      translationSelector = { corruptTranslator },
      nutritionSelector = { LocalFallbackNutritionAdapter() },
      foodUnderstandingSelector = { UnconfiguredFoodUnderstandingAdapter() },
      searchSelector = { LocalFallbackSearchIntelligenceAdapter() },
      assistantSelector = { LocalFallbackAssistantAdapter() },
      visualGuidanceSelector = { UnconfiguredVisualGuidanceAdapter() },
    )

    // Corrupt translation missing 200°C temperature must be rejected
    val transRes = testGateway.translateRecipe(sampleRecipe, "es")
    assertTrue(transRes is AiResult.Failure)
    assertTrue((transRes as AiResult.Failure).failure is AiFailure.InvalidResponse)

    // Unsafe Peanut Butter substitution filtered out deterministically
    val subRes = testGateway.suggestSubstitutions(
      SubstitutionRequest("Tahini", 1.0, "tbsp", "Test", "Mix", emptyList(), setOf(AllergyOption.PEANUTS), emptySet()),
    )
    assertTrue(subRes is AiResult.Success)
    val safeOptions = (subRes as AiResult.Success).data
    assertEquals(1, safeOptions.size)
    assertEquals("Sunflower Seed Butter", safeOptions.first().substituteName)

    // Nutrition scaling updates whole recipe calories linearly while flagging partial quantities
    val nutr = AiValidationEngine.recalculateNutritionForServings(
      baseEstimate = sampleRecipe.nutritionEstimate,
      baseServings = sampleRecipe.defaultServings,
      targetServings = 4,
      ingredients = sampleRecipe.ingredients,
    )!!
    assertEquals(sampleRecipe.nutritionEstimate!!.caloriesPerServing * 4, nutr.wholeRecipeCalories)
    assertFalse(nutr.isVerifiedDatabaseFact)
  }

  @Test
  fun `selective recipe editing preserves unaffected steps and rejects invalid step order`() = runBlocking {
    val registry = AiProviderRegistry(initialMode = AiOperatingMode.DEMO_SIMULATED)
    val gateway = ZestoryAiModule.createDefaultGateway(registry)
    val base = RecipeCatalogSeed.recipes.first { it.id == "rec_garlic_basil_pasta" }

    val editRes = gateway.editRecipe(
      request = RecipeEditRequest(
        recipe = base,
        operation = RecipeEditOperation.MAKE_QUICKER,
      ),
      preferences = UserPreferences(),
    )
    assertTrue(editRes is AiResult.Success)
    val success = editRes as AiResult.Success
    assertTrue(success.data.updatedRecipe.cookMinutes < base.cookMinutes)
    assertEquals(base.steps.size, success.data.untouchedStepNumbers.size)

    // Invalid non-sequential steps must be rejected by AiValidationEngine
    val brokenStepsRecipe = base.copy(
      steps = listOf(base.steps.first().copy(stepNumber = 3)),
    )
    val validation = AiValidationEngine.validateGeneratedRecipe(brokenStepsRecipe, emptySet(), emptySet())
    assertFalse(validation.isValid)
    assertTrue(validation.errors.any { it.contains("ordering", ignoreCase = true) })
  }
}
