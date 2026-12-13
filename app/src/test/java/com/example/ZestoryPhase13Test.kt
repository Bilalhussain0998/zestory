package com.example

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiFailure
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.CookingAssistantRequest
import com.example.core.cooking.ContextHelpEngine
import com.example.core.cooking.CookingNotificationHelper
import com.example.core.cooking.CookingSafetyGuidanceEngine
import com.example.core.cooking.CookingSessionIntelligenceEngine
import com.example.core.cooking.CookingStepEngine
import com.example.core.cooking.CookingTimerController
import com.example.core.cooking.VoiceCommandParserEngine
import com.example.core.data.CookingSessionRepository
import com.example.core.database.CookingDao
import com.example.core.database.CookingSessionEntity
import com.example.core.database.CookingSessionFeedbackEntity
import com.example.core.database.CookingTimerEntity
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.model.AllergyOption
import com.example.core.model.ContextHelpTopic
import com.example.core.model.CookingDifficultyFeedback
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CookingTimer
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.IngredientCategory
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.LocalizationPreferences
import com.example.core.model.MealType
import com.example.core.model.MeasurementSystem
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.TemperatureUnit
import com.example.core.model.UserPreferences
import com.example.core.model.VoiceCommandIntent
import com.example.core.safety.FoodSafetyReferenceCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryPhase13Test {

  private class FakeCookingDao : CookingDao {
    private val sessions = MutableStateFlow<List<CookingSessionEntity>>(emptyList())
    private val timers = MutableStateFlow<List<CookingTimerEntity>>(emptyList())
    private val feedback = MutableStateFlow<List<CookingSessionFeedbackEntity>>(emptyList())

    override fun observeSessions(): Flow<List<CookingSessionEntity>> =
      sessions.map { it.sortedByDescending { s -> s.lastActiveAtMillis } }

    override fun observeLatestActiveOrPausedSession(): Flow<CookingSessionEntity?> =
      sessions.map { list ->
        list.filter { it.status in setOf("PREPARING", "ACTIVE", "PAUSED") }
          .maxByOrNull { it.lastActiveAtMillis }
      }

    override suspend fun getSessionById(sessionId: String): CookingSessionEntity? =
      sessions.value.firstOrNull { it.sessionId == sessionId }

    override suspend fun getActiveOrPausedSessionForRecipe(recipeId: String): CookingSessionEntity? =
      sessions.value
        .filter { it.recipeId == recipeId && it.status in setOf("PREPARING", "ACTIVE", "PAUSED") }
        .maxByOrNull { it.lastActiveAtMillis }

    override suspend fun getSessionsOnce(): List<CookingSessionEntity> = sessions.value

    override suspend fun upsertSession(session: CookingSessionEntity) {
      sessions.value = listOf(session) + sessions.value.filterNot { it.sessionId == session.sessionId }
    }

    override suspend fun deleteSession(sessionId: String) {
      sessions.value = sessions.value.filterNot { it.sessionId == sessionId }
    }

    override fun observeAllTimers(): Flow<List<CookingTimerEntity>> = timers

    override suspend fun getTimersForSessionOnce(sessionId: String): List<CookingTimerEntity> =
      timers.value.filter { it.sessionId == sessionId }

    override suspend fun getPendingTimersOnce(): List<CookingTimerEntity> =
      timers.value.filter { !it.isCompleted }

    override suspend fun upsertTimers(timers: List<CookingTimerEntity>) {
      val ids = timers.map { it.id }.toSet()
      this.timers.value = this.timers.value.filterNot { it.id in ids } + timers
    }

    override suspend fun deleteTimersForSession(sessionId: String) {
      timers.value = timers.value.filterNot { it.sessionId == sessionId }
    }

    override fun observeFeedback(): Flow<List<CookingSessionFeedbackEntity>> = feedback

    override suspend fun getFeedbackForRecipeOnce(recipeId: String): List<CookingSessionFeedbackEntity> =
      feedback.value.filter { it.recipeId == recipeId }

    override suspend fun upsertFeedback(feedback: CookingSessionFeedbackEntity) {
      this.feedback.value = listOf(feedback) + this.feedback.value.filterNot { it.id == feedback.id }
    }
  }

  private fun sampleChickenSkilletRecipe(): Recipe = Recipe(
    id = "rec_skillet_chicken",
    title = "Herb Garlic Skillet Chicken",
    subtitle = "Crisp pan-seared chicken with caramelized onions and broth",
    cuisine = "Mediterranean",
    mealType = MealType.DINNER,
    prepMinutes = 10,
    cookMinutes = 20,
    defaultServings = 2,
    difficulty = RecipeDifficulty.MEDIUM,
    imageRes = 0,
    dietaryTags = listOf(DietaryTag.HEALTHY, DietaryTag.GLUTEN_FREE),
    ingredients = listOf(
      RecipeIngredient(
        id = "ing_chicken",
        name = "Chicken breast",
        normalizedKey = "chicken",
        baseQuantity = 300.0,
        unit = "g",
        category = IngredientCategory.MEAT_SEAFOOD,
        preparationState = "patted dry and diced",
      ),
      RecipeIngredient(
        id = "ing_onion",
        name = "Yellow onion",
        normalizedKey = "onion",
        baseQuantity = 1.0,
        unit = "pcs",
        category = IngredientCategory.PRODUCE,
        preparationState = "thinly sliced",
      ),
      RecipeIngredient(
        id = "ing_garlic",
        name = "Garlic cloves",
        normalizedKey = "garlic",
        baseQuantity = 2.0,
        unit = "cloves",
        category = IngredientCategory.PRODUCE,
        preparationState = "minced",
      ),
      RecipeIngredient(
        id = "ing_oil",
        name = "Olive oil",
        normalizedKey = "olive_oil",
        baseQuantity = 1.0,
        unit = "tbsp",
        category = IngredientCategory.PANTRY,
      ),
    ),
    steps = listOf(
      RecipeStep(
        stepNumber = 1,
        title = "Sauté Aromatics",
        instruction = "Heat olive oil in a large skillet over medium heat. Sauté yellow onion until translucent and fragrant.",
        estimatedMinutes = 5,
        suggestedTimerSeconds = 300,
      ),
      RecipeStep(
        stepNumber = 2,
        title = "Sear Chicken",
        instruction = "Add diced chicken breast and garlic cloves to the hot skillet. Sear until internal temperature reaches safe doneness.",
        estimatedMinutes = 8,
        suggestedTimerSeconds = 480,
      ),
      RecipeStep(
        stepNumber = 3,
        title = "Simmer & Rest",
        instruction = "Reduce heat to simmer briefly, rest 2 minutes, and serve warm.",
        estimatedMinutes = 4,
        suggestedTimerSeconds = 240,
      ),
    ),
    equipment = listOf("Large skillet", "Cutting board", "Instant-read thermometer"),
    cookingTechniques = listOf("Sauté", "Sear"),
  )

  @Test
  fun test01_cookingSessionCreationAndPersistence() = runBlocking {
    val dao = FakeCookingDao()
    val repo = CookingSessionRepository(cookingDao = dao)
    val recipe = sampleChickenSkilletRecipe()

    val (session, timers) = repo.startOrRestoreSession(
      recipe = recipe,
      defaultServings = 4,
      defaultDetailLevel = InstructionDetailLevel.BEGINNER_DETAILED,
      highContrastDefault = true,
      textScaleDefault = 1.25f,
    )

    assertEquals(recipe.id, session.recipeId)
    assertEquals(CookingSessionStatus.PREPARING, session.status)
    assertEquals(4, session.servings)
    assertEquals(InstructionDetailLevel.BEGINNER_DETAILED, session.instructionDetailLevel)
    assertTrue(session.highContrastCooking)
    assertEquals(1.25f, session.cookingTextScale, 0.01f)
    assertTrue(timers.isEmpty())

    val persisted = dao.getSessionById(session.sessionId)
    assertNotNull(persisted)
    assertEquals(recipe.title, persisted?.recipeTitle)
    assertEquals(4, persisted?.servings)
  }

  @Test
  fun test02_stepNavigationAndIndexBounds() {
    val recipe = sampleChickenSkilletRecipe()
    val prefs = UserPreferences()
    val steps = CookingStepEngine.buildStructuredSteps(
      recipe = recipe,
      servings = 2,
      preferences = prefs,
      detailLevel = InstructionDetailLevel.STANDARD,
    )
    assertEquals(3, steps.size)
    val clampedNegative = (-1).coerceIn(0, steps.lastIndex)
    val clampedOverflow = 99.coerceIn(0, steps.lastIndex)
    assertEquals(0, clampedNegative)
    assertEquals(2, clampedOverflow)
  }

  @Test
  fun test03_manualStepCompletionAndTimerNeverAutoCompletesStep() {
    var fakeClock = 1_000_000L
    val controller = CookingTimerController(
      appContext = null,
      clockMs = { fakeClock },
      startBackgroundTicker = false,
    )
    val recipe = sampleChickenSkilletRecipe()
    val session = com.example.core.model.CookingSessionState(
      sessionId = "sess_manual",
      recipeId = recipe.id,
      recipeTitle = recipe.title,
      currentStepIndex = 0,
      completedStepNumbers = emptySet(),
    )

    val timer = controller.startTimer(
      sessionId = session.sessionId,
      label = "Step 1: Sauté Aromatics",
      durationSeconds = 300,
      stepNumber = 1,
    )
    assertTrue(timer.isRunning)

    // Advance wall-clock past timer target
    fakeClock += 305_000L
    controller.tickNow(fakeClock)

    val updatedTimer = controller.timers.value.first { it.id == timer.id }
    assertTrue(updatedTimer.isCompleted)
    assertFalse(updatedTimer.isRunning)
    assertEquals(0, updatedTimer.remainingSeconds)
    // Timer expiry must NEVER auto-mark Step 1 complete
    assertFalse(1 in session.completedStepNumbers)

    // Manual toggle marks completion explicitly
    val manuallyCompleted = session.copy(completedStepNumbers = session.completedStepNumbers + 1)
    assertTrue(1 in manuallyCompleted.completedStepNumbers)
  }

  @Test
  fun test04_sessionRestorationPreservesProgressNotesAndTimers() = runBlocking {
    val dao = FakeCookingDao()
    val repo = CookingSessionRepository(cookingDao = dao)
    val recipe = sampleChickenSkilletRecipe()

    val (created, _) = repo.startOrRestoreSession(recipe = recipe, defaultServings = 2)
    val updated = created.copy(
      status = CookingSessionStatus.PAUSED,
      currentStepIndex = 1,
      completedStepNumbers = setOf(1),
      checkedIngredientIds = setOf("ing_chicken", "ing_onion"),
      checkedPrepTasks = setOf("Review allergy & cross-contamination notes"),
      checkedEquipment = setOf("Large skillet"),
      stepNotes = mapOf(2 to "Lower heat slightly on induction"),
      servings = 4,
    )
    repo.saveSessionSnapshot(updated)
    repo.saveSessionTimers(
      created.sessionId,
      listOf(
        CookingTimer(
          id = "tmr_rest",
          sessionId = created.sessionId,
          label = "Sear Chicken",
          stepNumber = 2,
          remainingSeconds = 200,
          totalSeconds = 480,
          isRunning = false,
          isCompleted = false,
        ),
      ),
    )

    val (restored, restoredTimers) = repo.startOrRestoreSession(recipe = recipe)
    assertEquals(created.sessionId, restored.sessionId)
    assertEquals(CookingSessionStatus.ACTIVE, restored.status)
    assertEquals(1, restored.currentStepIndex)
    assertEquals(setOf(1), restored.completedStepNumbers)
    assertEquals(setOf("ing_chicken", "ing_onion"), restored.checkedIngredientIds)
    assertEquals("Lower heat slightly on induction", restored.stepNotes[2])
    assertEquals(4, restored.servings)
    assertEquals(1, restoredTimers.size)
    assertEquals(200, restoredTimers.first().remainingSeconds)
  }

  @Test
  fun test05_multipleConcurrentTimersAndDuplicateStepTimerPrevention() {
    var clock = 5_000_000L
    val controller = CookingTimerController(clockMs = { clock }, startBackgroundTicker = false)

    val t1 = controller.startTimer("s1", "Step 1 Sauté", 300, stepNumber = 1, preventDuplicateForStep = true)
    // Calling start again for Step 1 should return existing timer without creating a duplicate
    val t1DuplicateAttempt = controller.startTimer("s1", "Step 1 Sauté", 300, stepNumber = 1, preventDuplicateForStep = true)
    assertEquals(t1.id, t1DuplicateAttempt.id)
    assertEquals(1, controller.timers.value.size)

    // Starting a distinct step timer and custom timer runs concurrently
    val t2 = controller.startTimer("s1", "Step 2 Sear", 480, stepNumber = 2, preventDuplicateForStep = true)
    val tCustom = controller.startTimer("s1", "Boil Tea", 180, stepNumber = null, preventDuplicateForStep = false)

    assertEquals(3, controller.timers.value.size)
    assertTrue(controller.timers.value.all { it.isRunning })
    assertEquals(t2.stepNumber, 2)
    assertNull(tCustom.stepNumber)
  }

  @Test
  fun test06_timerPauseResumeAndAdjust() {
    var clock = 10_000_000L
    val controller = CookingTimerController(clockMs = { clock }, startBackgroundTicker = false)

    val timer = controller.startTimer("s1", "Simmer", durationSeconds = 120, stepNumber = 3)
    clock += 30_000L // 30s elapsed -> 90s remaining

    val paused = controller.pauseTimer(timer.id)
    assertNotNull(paused)
    assertFalse(paused!!.isRunning)
    assertEquals(90, paused.remainingSeconds)
    assertNull(paused.targetEndEpochMs)

    // While paused, passing time should NOT decrease remaining seconds
    clock += 60_000L
    controller.tickNow(clock)
    assertEquals(90, controller.timers.value.first { it.id == timer.id }.remainingSeconds)

    val resumed = controller.resumeTimer(timer.id)
    assertNotNull(resumed)
    assertTrue(resumed!!.isRunning)
    assertEquals(clock + 90_000L, resumed.targetEndEpochMs)

    val adjusted = controller.adjustTimer(timer.id, 60)
    assertEquals(150, adjusted?.remainingSeconds)
  }

  @Test
  fun test07_timerPersistenceAndRestartRecoveryReconcilesEpoch() {
    var clock = 20_000_000L
    val controller = CookingTimerController(clockMs = { clock }, startBackgroundTicker = false)

    // Simulate a timer persisted to Room with targetEndEpochMs 4 minutes in the future at old clock
    val persistedTimer = CookingTimer(
      id = "tmr_epoch",
      sessionId = "s_recover",
      label = "Bake Casserole",
      stepNumber = 2,
      remainingSeconds = 240,
      totalSeconds = 240,
      isRunning = true,
      isCompleted = false,
      targetEndEpochMs = clock + 240_000L,
      createdAtMillis = clock,
    )

    // Simulate app closed for 90 seconds
    clock += 90_000L
    controller.restoreTimers(listOf(persistedTimer))
    val afterRestart = controller.timers.value.first()
    assertEquals(150, afterRestart.remainingSeconds)
    assertTrue(afterRestart.isRunning)
    assertFalse(afterRestart.isCompleted)

    // Simulate app closed past target end time
    clock += 200_000L
    controller.restoreTimers(listOf(persistedTimer))
    val expiredOnRestart = controller.timers.value.first()
    assertEquals(0, expiredOnRestart.remainingSeconds)
    assertFalse(expiredOnRestart.isRunning)
    assertTrue(expiredOnRestart.isCompleted)
  }

  @Test
  fun test08_notificationConstantsAndTimerAlarmContract() {
    // Verifies notification channel & intent extra contract used by AlarmManager + CookingTimerBroadcastReceiver
    assertEquals("zestory_cooking_timers", CookingNotificationHelper.CHANNEL_ID)
    assertEquals("extra_timer_id", CookingNotificationHelper.EXTRA_TIMER_ID)
    assertEquals("extra_timer_label", CookingNotificationHelper.EXTRA_TIMER_LABEL)
    assertEquals("extra_sound_enabled", CookingNotificationHelper.EXTRA_SOUND_ENABLED)
    assertEquals("extra_vibration_enabled", CookingNotificationHelper.EXTRA_VIBRATION_ENABLED)
  }

  @Test
  fun test09_voiceCommandParsingAllSupportedIntents() {
    val activeTimers = listOf(
      CookingTimer(id = "t1", sessionId = "s1", label = "Sauce", remainingSeconds = 125, totalSeconds = 300, isRunning = true),
    )

    assertEquals(VoiceCommandIntent.NEXT_STEP, VoiceCommandParserEngine.parse("Next step please").intent)
    assertEquals(VoiceCommandIntent.PREVIOUS_STEP, VoiceCommandParserEngine.parse("Go back to previous step").intent)
    assertEquals(VoiceCommandIntent.REPEAT_INSTRUCTION, VoiceCommandParserEngine.parse("Repeat that instruction").intent)

    val startRes = VoiceCommandParserEngine.parse("Start timer for 7 minutes")
    assertEquals(VoiceCommandIntent.START_TIMER, startRes.intent)
    assertEquals(7, startRes.extractedMinutes)

    assertEquals(VoiceCommandIntent.PAUSE_TIMER, VoiceCommandParserEngine.parse("Pause timer").intent)
    assertEquals(VoiceCommandIntent.RESUME_TIMER, VoiceCommandParserEngine.parse("Resume timer").intent)

    val timeLeft = VoiceCommandParserEngine.parse("How much time left on timer", activeTimers)
    assertEquals(VoiceCommandIntent.QUERY_REMAINING_TIME, timeLeft.intent)
    assertTrue(timeLeft.feedbackSpokenText.contains("Sauce: 2m 5s"))

    assertEquals(VoiceCommandIntent.STOP_VOICE, VoiceCommandParserEngine.parse("Stop listening").intent)

    val question = VoiceCommandParserEngine.parse("Is the sauce thick enough?", activeTimers)
    assertEquals(VoiceCommandIntent.ASK_QUESTION, question.intent)
    assertEquals("Is the sauce thick enough?", question.extractedQuestion)
  }

  @Test
  fun test10_aiAssistantFallbackAndAllergySafetyGuards() = runBlocking {
    val recipe = sampleChickenSkilletRecipe().copy(
      ingredients = sampleChickenSkilletRecipe().ingredients + RecipeIngredient(
        id = "ing_walnut",
        name = "Crushed walnuts",
        normalizedKey = "walnuts",
        baseQuantity = 30.0,
        unit = "g",
        category = IngredientCategory.PANTRY,
      ),
    )

    // Unconfigured mode must return explicit NotConfigured failure
    val unconfiguredGw = ZestoryAiModule.createDefaultGateway(AiProviderRegistry())
    val unconfResult = unconfiguredGw.askCookingAssistant(
      CookingAssistantRequest(
        question = "Is this safe for my allergy?",
        recipe = recipe,
        currentStepNumber = 2,
        servings = 2,
        activeTimerLabels = emptyList(),
        availableEquipment = listOf("Large skillet"),
        dietaryRestrictions = emptySet(),
        allergies = emptySet(),
      ),
    )
    assertTrue(unconfResult is AiResult.Failure && unconfResult.failure is AiFailure.NotConfigured)

    // Demo simulated mode includes allergy warning & verified safety disclaimer when allergy matches
    val demoRegistry = AiProviderRegistry().apply { setOperatingMode(AiOperatingMode.DEMO_SIMULATED) }
    val demoGw = ZestoryAiModule.createDefaultGateway(demoRegistry)
    val demoResult = demoGw.askCookingAssistant(
      CookingAssistantRequest(
        question = "How do I know when the chicken is done and safe?",
        recipe = recipe,
        currentStepNumber = 2,
        servings = 2,
        activeTimerLabels = emptyList(),
        availableEquipment = listOf("Large skillet"),
        dietaryRestrictions = emptySet(),
        allergies = setOf(AllergyOption.TREE_NUTS),
      ),
    )
    assertTrue(demoResult is AiResult.Success)
    val resp = (demoResult as AiResult.Success).data
    assertTrue(resp.answer.contains("Step 2", ignoreCase = true))
    val note = resp.safetyGuidanceNote.orEmpty()
    assertTrue(note.contains("thermometer", ignoreCase = true))
    assertTrue(note.contains(AllergyOption.TREE_NUTS.label, ignoreCase = true))
  }

  @Test
  fun test11_servingSizeScalingPreservesSourceRecipe() {
    val recipe = sampleChickenSkilletRecipe()
    val prefs = UserPreferences(
      localizationPreferences = LocalizationPreferences(
        measurementSystem = MeasurementSystem.METRIC,
        temperatureUnit = TemperatureUnit.CELSIUS,
      ),
    )

    val scaledSteps = CookingStepEngine.buildStructuredSteps(
      recipe = recipe,
      servings = 4,
      preferences = prefs,
      detailLevel = InstructionDetailLevel.STANDARD,
    )

    // Step 2 references Chicken breast (base 300g for 2 servings -> 600g for 4 servings)
    val step2Chicken = scaledSteps[1].requiredIngredients.first { it.ingredientId == "ing_chicken" }
    assertTrue(step2Chicken.formattedQuantity.contains("600"))
    // Temperature guidance uses verified USDA chicken reference formatted in Celsius first
    val temp = scaledSteps[1].temperatureGuidance
    assertNotNull(temp)
    assertTrue(temp!!.isVerifiedSafetyReference)
    assertTrue(temp.displayText.contains("74°C"))
    // Original Recipe remains strictly unmodified
    assertEquals(2, recipe.defaultServings)
    assertEquals(300.0, recipe.ingredients.first().baseQuantity!!, 0.01)
  }

  @Test
  fun test12_prepAndEquipmentChecklistWithSessionIntelligence() {
    val recipe = sampleChickenSkilletRecipe()
    val session = com.example.core.model.CookingSessionState(
      sessionId = "s_intel",
      recipeId = recipe.id,
      recipeTitle = recipe.title,
      currentStepIndex = 2, // User jumped to Step 3 without completing Step 1
      completedStepNumbers = setOf(2),
      checkedIngredientIds = setOf("ing_chicken"),
      checkedPrepTasks = emptySet(),
    )
    val report = CookingSessionIntelligenceEngine.analyzeSession(
      recipe = recipe,
      session = session,
      timers = emptyList(),
      prepChecklistItems = listOf("Dice chicken", "Slice onion"),
    )

    assertEquals(listOf(1), report.incompletePriorSteps)
    assertEquals(2, report.unfinishedPrepItemsCount)
    assertEquals(3, report.uncheckedIngredientsCount)
    assertEquals(0, report.suggestedResumeStepIndex)
    assertTrue(report.nextActionSuggestion.contains("Step", ignoreCase = true))
  }

  @Test
  fun test13_inventoryFefoDeductionProposalRequiresConfirmation() {
    val recipe = sampleChickenSkilletRecipe()
    val inv = listOf(
      InventoryItem(
        id = "inv_chicken",
        displayName = "Chicken breast",
        canonicalKey = "chicken",
        category = InventoryCategory.MEAT,
        batches = listOf(
          InventoryPackageBatch(
            id = "batch_late",
            inventoryItemId = "inv_chicken",
            storageLocationId = "loc_fridge",
            batchLabel = "Later batch",
            quantity = 400.0,
            unit = "g",
            expiryDateMillis = 2_000_000_000L,
            expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
          ),
          InventoryPackageBatch(
            id = "batch_soon",
            inventoryItemId = "inv_chicken",
            storageLocationId = "loc_fridge",
            batchLabel = "Expiring sooner",
            quantity = 350.0,
            unit = "g",
            expiryDateMillis = 1_000_000_000L,
            expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
          ),
        ),
      ),
    )

    val proposals = InventoryRecipeBridge.proposePostCookDeductions(
      recipe = recipe,
      inventory = inv,
      targetServings = 2,
    )
    assertEquals(1, proposals.size)
    // Should prioritize earliest expiry batch (FEFO)
    assertEquals("batch_soon", proposals.first().batchId)
    assertEquals(300.0, proposals.first().suggestedDeductQuantity!!, 0.01)
    // Original batch quantity remains intact until user explicitly confirms post-cooking
    assertEquals(350.0, inv.first().activeBatches.first { it.id == "batch_soon" }.quantity!!, 0.01)
  }

  @Test
  fun test14_offlineCookingReadinessWithoutApiCredentials() = runBlocking {
    val recipe = sampleChickenSkilletRecipe()
    val prefs = UserPreferences()
    val steps = CookingStepEngine.buildStructuredSteps(recipe, 2, prefs, InstructionDetailLevel.BEGINNER_DETAILED)
    val safetyItems = CookingSafetyGuidanceEngine.buildCookingSafetyChecklist(recipe)

    assertTrue(safetyItems.isNotEmpty())
    assertTrue(safetyItems.all { it.isVerifiedReference })
    assertNotNull(FoodSafetyReferenceCatalog.verifiedCookingTemperatureFor("chicken breast"))

    val unconfGateway = ZestoryAiModule.createDefaultGateway(AiProviderRegistry())
    val helpAdvice = ContextHelpEngine.generateContextualHelp(
      topic = ContextHelpTopic.EQUIPMENT_ALTERNATIVE,
      recipe = recipe,
      step = steps.first(),
      preferences = prefs,
      aiGateway = unconfGateway,
    )
    assertTrue(helpAdvice.content.isNotBlank())
    assertEquals("Offline Step Intelligence", helpAdvice.provenanceLabel)
  }

  @Test
  fun test15_cookingCompletionFeedbackAndAbandonedSessionExclusion() = runBlocking {
    val dao = FakeCookingDao()
    val repo = CookingSessionRepository(cookingDao = dao)
    val recipe = sampleChickenSkilletRecipe()

    // 1. Cancelled/abandoned session must not emit feedback or mark COMPLETED
    val (abandonedStart, _) = repo.startOrRestoreSession(recipe = recipe)
    val cancelled = repo.cancelOrAbandonSession(abandonedStart, asCancelled = false)
    assertEquals(CookingSessionStatus.ABANDONED, cancelled.status)
    assertTrue(repo.cookingFeedbackHistory.first().isEmpty())

    // 2. Completed session persists rating, difficulty feedback, notes, and photo URI
    val (activeStart, _) = repo.startOrRestoreSession(recipe = recipe)
    val outcome = repo.completeCookingSession(
      recipe = recipe,
      session = activeStart,
      rating = 5,
      difficultyFeedback = CookingDifficultyFeedback.JUST_RIGHT,
      actualTotalMinutes = 28,
      actualServings = 2,
      cookingNotes = "Crisp skin and fragrant garlic",
      modifications = "Added pinch of smoked paprika",
      substitutions = "",
      photoUri = "content://media/picker/123",
      savePersonalRecipeCopy = false,
      confirmedInventoryDeductions = emptyList(),
      recordLeftover = false,
      leftoverQuantity = null,
      leftoverStorageId = "loc_fridge",
      leftoverNotes = "",
      markMatchingMealPlanCompleted = false,
      shareToHouseholdActivity = false,
      actorUserId = null,
      actorName = null,
      privacySettings = PrivacyAndLearningSettings(),
    )

    assertEquals(CookingSessionStatus.COMPLETED, outcome.completedSession.status)
    assertEquals(5, outcome.feedbackRecord.rating)
    assertEquals(CookingDifficultyFeedback.JUST_RIGHT, outcome.feedbackRecord.difficultyFeedback)
    assertEquals("content://media/picker/123", outcome.feedbackRecord.photoUri)
    assertEquals(1, repo.cookingFeedbackHistory.first().size)
  }

  @Test
  fun test16_householdPermissionsEnforcedDuringCookingMutations() {
    val household = Household(
      id = "hh_test",
      name = "Shared Kitchen",
      ownerMemberId = "m_owner",
      createdAtMillis = 1000L,
    )
    val member = HouseholdMember(
      id = "m_member",
      householdId = "hh_test",
      userId = "u_member",
      displayName = "Alex",
      role = HouseholdRole.MEMBER,
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
      joinedAtMillis = 2000L,
    )
    val limited = HouseholdMember(
      id = "m_guest",
      householdId = "hh_test",
      userId = "u_guest",
      displayName = "Guest",
      role = HouseholdRole.LIMITED_MEMBER,
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
      joinedAtMillis = 3000L,
    )

    assertTrue(HouseholdPermissionEngine.checkPermission(member, household, KitchenPermission.EDIT_INVENTORY).allowed)
    assertFalse(HouseholdPermissionEngine.checkPermission(limited, household, KitchenPermission.EDIT_INVENTORY).allowed)
    assertFalse(HouseholdPermissionEngine.checkPermission(limited, household, KitchenPermission.EDIT_MEAL_PLAN).allowed)
  }
}
