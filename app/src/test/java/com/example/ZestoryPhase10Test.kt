package com.example

import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.BehavioralLearningEngine
import com.example.core.intelligence.GlobalLanguageEngine
import com.example.core.intelligence.MeasurementLocalizationEngine
import com.example.core.intelligence.PersonalizationExportAndConflictEngine
import com.example.core.intelligence.RegionalCookingIntelligence
import com.example.core.intelligence.UnifiedNotificationEngine
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.AllergyOption
import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.BehavioralSignalType
import com.example.core.model.CookingPreferences
import com.example.core.model.CookingSkillLevel
import com.example.core.model.DashboardWidgetConfig
import com.example.core.model.DashboardWidgetType
import com.example.core.model.DateFormatPreference
import com.example.core.model.DietaryTag
import com.example.core.model.InferredPreference
import com.example.core.model.IngredientCategory
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.LanguagePreferences
import com.example.core.model.LocalizationPreferences
import com.example.core.model.MealType
import com.example.core.model.MeasurementSystem
import com.example.core.model.NotificationPriorityLevel
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeMatchResult
import com.example.core.model.RecipeStep
import com.example.core.model.RegionalPreferences
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimeFormatPreference
import com.example.core.model.UnifiedNotificationPreferences
import com.example.core.model.UnifiedNotificationRequest
import com.example.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryPhase10Test {

  private fun sampleRecipe(
    id: String,
    title: String,
    cuisine: String,
    ingredients: List<RecipeIngredient>,
    cookMinutes: Int = 20,
    tags: List<DietaryTag> = emptyList(),
    difficulty: RecipeDifficulty = RecipeDifficulty.EASY,
    steps: List<RecipeStep> = listOf(
      RecipeStep(
        stepNumber = 1,
        title = "Sear & Roast",
        instruction = "Roast at 200°C until golden. Let rest briefly.",
        suggestedTimerSeconds = 600,
        techniqueNote = "Preheat tray for crisp edges.",
      ),
    ),
  ) = Recipe(
    id = id,
    title = title,
    subtitle = "Test subtitle",
    cuisine = cuisine,
    mealType = MealType.DINNER,
    cookMinutes = cookMinutes,
    prepMinutes = 5,
    defaultServings = 2,
    difficulty = difficulty,
    dietaryTags = tags,
    imageRes = 0,
    ingredients = ingredients,
    steps = steps,
  )

  private fun ing(name: String, key: String = name.lowercase(), allergens: Set<AllergyOption> = emptySet()) =
    RecipeIngredient(
      id = "ing_${name.lowercase().replace(" ", "_")}",
      name = name,
      normalizedKey = key,
      baseQuantity = 1.0,
      unit = "cup",
      category = IngredientCategory.OTHER,
      allergenTags = allergens.map { it.label },
    )

  @Test
  fun userPreferences_zeroArgDefaultsRemainBackwardCompatible() {
    val prefs = UserPreferences()
    assertTrue(prefs.personalizationEnabled)
    assertEquals("en", prefs.languagePreferences.languageCode)
    assertEquals("US", prefs.regionalPreferences.countryCode)
    assertEquals(MeasurementSystem.US_CUSTOMARY, prefs.localizationPreferences.measurementSystem)
    assertEquals(1.0f, prefs.accessibilityPreferences.textScaleFactor, 0.001f)
  }

  @Test
  fun dairyFreeStrictDietAndAllergiesAlwaysOverrideBehavioralAndCuisinePreferences() {
    val peanutCurry = sampleRecipe(
      id = "r_peanut",
      title = "Thai Peanut Noodle Bowl",
      cuisine = "Thai",
      ingredients = listOf(ing("Peanut Butter", allergens = setOf(AllergyOption.PEANUTS))),
    )
    val dairyPasta = sampleRecipe(
      id = "r_cream",
      title = "Creamy Parmesan Alfredo",
      cuisine = "Italian",
      ingredients = listOf(ing("Heavy Cream"), ing("Parmesan Cheese", allergens = setOf(AllergyOption.DAIRY))),
    )
    val safeHerbPasta = sampleRecipe(
      id = "r_safe",
      title = "Olive Oil Herb Spaghetti",
      cuisine = "Italian",
      ingredients = listOf(ing("Pasta"), ing("Tomato"), ing("Olive Oil")),
    )

    val dairyReport = SafetyValidationEngine.validateRecipe(
      recipe = dairyPasta,
      allergies = emptySet(),
      strictDietaryTags = setOf(DietaryTag.DAIRY_FREE),
    )
    assertEquals(SafetyVerdict.BLOCKED, dairyReport.verdict)

    // Even if user explicitly likes Thai/Italian and boosts peanut recipe via thumbs-up, strict allergy & DAIRY_FREE filter it out
    val prefs = UserPreferences(
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = setOf(DietaryTag.DAIRY_FREE),
      favoriteCuisines = setOf("Thai", "Italian"),
    )
    val signals = listOf(
      BehavioralSignalRecord("s1", BehavioralSignalType.RECIPE_COOKED, "r_peanut", "Thai Peanut Noodle Bowl", cuisine = "Thai", recordedAtMillis = 1_000_000L),
    )
    val ctx = AdaptiveRecommendationEngine.buildContext(
      preferences = prefs,
      signals = signals,
      feedbackMap = mapOf("r_peanut" to +1),
      nowMs = 1_000_000L,
    )
    val matches = listOf(peanutCurry, dairyPasta, safeHerbPasta).map {
      RecipeMatchResult(it, emptyList(), it.ingredients, availabilityPercent = 50)
    }
    val ranked = AdaptiveRecommendationEngine.rankRecipes(matches, ctx, filterByStrictRules = true)
    assertEquals(listOf("r_safe"), ranked.map { it.matchResult.recipe.id })
  }

  @Test
  fun ranking_appliesExplicitPreferencesThumbsFeedbackAndPantryUrgency() {
    val quickMed = sampleRecipe(
      id = "r_med",
      title = "Lemon Spinach Bowl",
      cuisine = "Mediterranean",
      ingredients = listOf(ing("Spinach"), ing("Lemon")),
      cookMinutes = 15,
    )
    val slowRich = sampleRecipe(
      id = "r_slow",
      title = "Heavy Stew",
      cuisine = "American",
      ingredients = listOf(ing("Potato")),
      cookMinutes = 65,
    )
    val downvoted = sampleRecipe(
      id = "r_down",
      title = "Mediterranean Olive Tart",
      cuisine = "Mediterranean",
      ingredients = listOf(ing("Tomato")),
      cookMinutes = 15,
    )

    val prefs = UserPreferences(
      favoriteCuisines = setOf("Mediterranean"),
      cookingPreferences = CookingPreferences(
        skillLevel = CookingSkillLevel.BEGINNER,
        maxPreferredDurationMinutes = 25,
        preferredIngredients = setOf("Spinach"),
      ),
    )
    val ctx = AdaptiveRecommendationEngine.buildContext(
      preferences = prefs,
      feedbackMap = mapOf("r_down" to -1),
      nowMs = 2_000_000L,
    )
    val matches = listOf(slowRich, downvoted, quickMed).map {
      RecipeMatchResult(it, emptyList(), it.ingredients, availabilityPercent = 25)
    }
    val ranked = AdaptiveRecommendationEngine.rankRecipes(matches, ctx)
    assertEquals("r_med", ranked.first().matchResult.recipe.id)
    assertEquals("r_down", ranked.last().matchResult.recipe.id)
    assertTrue(ranked.last().hasFeedbackDownvote)
  }

  @Test
  fun behavioralLearning_respectsDisableAndSuppressControls() {
    val now = 1_750_000_000_000L
    val signals = listOf(
      BehavioralSignalRecord("1", BehavioralSignalType.RECIPE_COOKED, "r1", "Curry", cuisine = "Indian", mealType = MealType.DINNER, durationMinutes = 20, recordedAtMillis = now),
      BehavioralSignalRecord("2", BehavioralSignalType.RECIPE_SAVED, "r2", "Biryani", cuisine = "Indian", mealType = MealType.DINNER, durationMinutes = 20, recordedAtMillis = now - 1000L),
    )
    val derived = BehavioralLearningEngine.deriveInferredPreferences(signals, emptyList(), PrivacyAndLearningSettings(behavioralLearningEnabled = true), now)
    assertTrue(derived.any { it.domain == "cuisine" && it.key.equals("Indian", ignoreCase = true) })

    val suppressed = derived.map { if (it.domain == "cuisine") it.copy(isSuppressedByUser = true) else it }
    val afterSuppress = BehavioralLearningEngine.deriveInferredPreferences(signals, suppressed, PrivacyAndLearningSettings(behavioralLearningEnabled = true), now)
    assertTrue(afterSuppress.first { it.domain == "cuisine" }.isSuppressedByUser)

    val pinned = listOf(
      InferredPreference("inf_cuisine_indian", "cuisine", "Indian", "Indian", score = 4.0, supportCount = 2, isPinnedByUser = true),
    )
    val whenDisabled = BehavioralLearningEngine.deriveInferredPreferences(signals, pinned, PrivacyAndLearningSettings(behavioralLearningEnabled = false), now)
    assertEquals(1, whenDisabled.size)
    assertTrue(whenDisabled.first().isPinnedByUser)
  }

  @Test
  fun globalLanguageEngine_supportsMultilingualSearchUiStringsAndSafeTranslationFallback() {
    assertEquals("Descubrir Recetas", GlobalLanguageEngine.localizedUiString("discover_recipes", "es"))
    assertEquals("اكتشف الوصفات", GlobalLanguageEngine.localizedUiString("discover_recipes", "ar"))

    val expandedUrdu = GlobalLanguageEngine.expandSearchQueryTerms("پیاز")
    assertTrue("onion" in expandedUrdu)

    val expandedSpanish = GlobalLanguageEngine.expandSearchQueryTerms("ajo")
    assertTrue("garlic" in expandedSpanish)

    val recipe = sampleRecipe("r_lang", "Garlic Tomato Pasta", "Italian", listOf(ing("Tomato"), ing("Garlic")))
    val localized = GlobalLanguageEngine.translateRecipeOffline(recipe, "fr", preserveOriginalTerm = true)
    assertTrue(localized.preservedMeasurementsCheckPassed)
    assertTrue(localized.translatedIngredients.first().name.contains("Tomato"))
    assertTrue(localized.translatedIngredients.first().name.contains("Tomate"))

    val fallback = GlobalLanguageEngine.translateRecipeOffline(recipe, "xx_unsupported")
    assertEquals("en", fallback.targetLanguageCode)
    assertTrue(fallback.substitutionGuidanceNotes.first().contains("English"))
  }

  @Test
  fun measurementLocalization_convertsMetricUsImperialAndPreservesCountUnitsAndTemps() {
    val flourToMetric = MeasurementLocalizationEngine.convertIngredientQuantity(
      quantity = 1.0,
      unit = "cup",
      ingredientName = "All-Purpose Flour",
      targetSystem = MeasurementSystem.METRIC,
    )
    assertTrue(flourToMetric.wasConverted)
    assertTrue(flourToMetric.isApproximate)
    assertEquals("g", flourToMetric.convertedUnit)
    assertTrue(flourToMetric.formattedConverted.contains("120"))

    val countPreserved = MeasurementLocalizationEngine.convertIngredientQuantity(
      quantity = 3.0,
      unit = "cloves",
      ingredientName = "Garlic",
      targetSystem = MeasurementSystem.METRIC,
    )
    assertFalse(countPreserved.wasConverted)
    assertEquals("cloves", countPreserved.convertedUnit)

    val fConverted = MeasurementLocalizationEngine.convertTemperature(200.0, TemperatureUnit.CELSIUS, TemperatureUnit.FAHRENHEIT)
    assertEquals(392.0, fConverted, 0.5)

    val tempInStep = MeasurementLocalizationEngine.localizeTemperaturesInText("Bake at 200°C for 15 minutes", TemperatureUnit.FAHRENHEIT)
    assertTrue(tempInStep.contains("392°F"))

    assertEquals("08:30", MeasurementLocalizationEngine.formatTime(8, 30, TimeFormatPreference.H24))
    assertEquals("8:30 PM", MeasurementLocalizationEngine.formatTime(20, 30, TimeFormatPreference.H12))
    assertEquals("05/12/2026", MeasurementLocalizationEngine.formatDateKey("2026-12-05", DateFormatPreference.DMY))
    assertEquals("€14.50", MeasurementLocalizationEngine.formatCurrency(14.5, LocalizationPreferences(currencySymbol = "€")))
  }

  @Test
  fun regionalAndAdaptiveSteps_workWithoutGpsAndAdjustDetailSafely() {
    val gbTerm = RegionalCookingIntelligence.localizeRegionalIngredientTerm("Fresh Cilantro", "GB")
    assertTrue(gbTerm.contains("coriander"))

    // Opposite hemisphere seasons for month 0 (January -> Northern Winter, Southern Summer)
    val usSeason = RegionalCookingIntelligence.currentSeasonLabel("US", monthZeroBased = 0)
    val auSeason = RegionalCookingIntelligence.currentSeasonLabel("AU", monthZeroBased = 0)
    assertEquals("Winter", usSeason)
    assertEquals("Summer", auSeason)

    val step = RecipeStep(1, "Bake", "Preheat to 200°C. Place tray inside.", suggestedTimerSeconds = 600, techniqueNote = "Middle rack works best.")
    val (concise, conciseNote) = AdaptiveRecommendationEngine.adaptStepForCookingPreference(step, InstructionDetailLevel.CONCISE, TemperatureUnit.FAHRENHEIT)
    assertFalse(concise.contains("Place tray inside."))
    assertEquals(null, conciseNote)

    val (detailed, detailedNote) = AdaptiveRecommendationEngine.adaptStepForCookingPreference(step, InstructionDetailLevel.BEGINNER_DETAILED, TemperatureUnit.FAHRENHEIT)
    assertTrue(detailed.contains("392°F"))
    assertTrue(detailed.contains("10 min"))
    assertNotEquals(null, detailedNote)

    val widgets = listOf(
      DashboardWidgetConfig(DashboardWidgetType.UPCOMING_MEALS, orderIndex = 0),
      DashboardWidgetConfig(DashboardWidgetType.EXPIRING_SOON, orderIndex = 1),
    )
    val reordered = AdaptiveRecommendationEngine.adaptHomeWidgetOrder(widgets, UserPreferences(), expiringCount = 3, upcomingMealsCount = 0, openTasksCount = 0)
    assertEquals(DashboardWidgetType.EXPIRING_SOON, reordered.first().widgetType)
  }

  @Test
  fun unifiedNotificationEngine_respectsQuietHoursSnoozeMuteAndPriority() {
    val prefs = UnifiedNotificationPreferences(
      quietHoursEnabled = true,
      quietStartHour = 22,
      quietEndHour = 7,
      priorityFilter = NotificationPriorityLevel.IMPORTANT_AND_URGENT,
      snoozedCategoriesUntilMillis = mapOf("SHOPPING" to 5_000_000L),
      householdMutedIds = setOf("hh_muted"),
      maxNotificationsPerDay = 5,
    )

    val quietSuppressed = UnifiedNotificationEngine.evaluateDispatch(
      UnifiedNotificationRequest("k1", "MEAL_PREP", NotificationPriorityLevel.IMPORTANT_AND_URGENT, "Prep", "Start prep", currentHourOfDay = 23),
      prefs,
      deliveredCountToday = 0,
      nowMs = 1_000_000L,
    )
    assertFalse(quietSuppressed.shouldDeliver)

    val snoozed = UnifiedNotificationEngine.evaluateDispatch(
      UnifiedNotificationRequest("k2", "SHOPPING", NotificationPriorityLevel.IMPORTANT_AND_URGENT, "Shop", "Buy milk", currentHourOfDay = 12),
      prefs,
      deliveredCountToday = 0,
      nowMs = 1_000_000L,
    )
    assertFalse(snoozed.shouldDeliver)

    val mutedHousehold = UnifiedNotificationEngine.evaluateDispatch(
      UnifiedNotificationRequest("k3", "HOUSEHOLD", NotificationPriorityLevel.IMPORTANT_AND_URGENT, "HH", "Joined", householdId = "hh_muted", currentHourOfDay = 12),
      prefs,
      deliveredCountToday = 0,
      nowMs = 1_000_000L,
    )
    assertFalse(mutedHousehold.shouldDeliver)

    val urgentAllowed = UnifiedNotificationEngine.evaluateDispatch(
      UnifiedNotificationRequest("k4", "EXPIRY", NotificationPriorityLevel.URGENT_ONLY, "Expiry", "Use milk today", currentHourOfDay = 12),
      prefs,
      deliveredCountToday = 1,
      nowMs = 1_000_000L,
    )
    assertTrue(urgentAllowed.shouldDeliver)
  }

  @Test
  fun conflictResolutionAndHouseholdPrivacyAndExport_preserveSafetyRules() {
    val local = UserPreferences(
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = setOf(DietaryTag.HALAL),
      languagePreferences = LanguagePreferences(languageCode = "en"),
      lastModifiedEpochMs = 1_000L,
    )
    val remote = UserPreferences(
      allergies = setOf(AllergyOption.SHELLFISH),
      strictDietaryTags = setOf(DietaryTag.GLUTEN_FREE),
      languagePreferences = LanguagePreferences(languageCode = "es"),
      lastModifiedEpochMs = 2_000L,
    )
    val (merged, conflicts) = PersonalizationExportAndConflictEngine.resolveConflict(
      local,
      remote,
      SyncConflictStrategy.PRESERVE_STRICTEST_SAFETY_AND_LATEST,
      nowMs = 3_000L,
    )
    assertEquals(setOf(AllergyOption.PEANUTS, AllergyOption.SHELLFISH), merged.allergies)
    assertEquals(setOf(DietaryTag.HALAL, DietaryTag.GLUTEN_FREE), merged.strictDietaryTags)
    assertEquals("es", merged.languagePreferences.languageCode)
    assertTrue(conflicts.isNotEmpty())

    val privateUser = UserPreferences(
      allergies = setOf(AllergyOption.DAIRY),
      favoriteCuisines = setOf("Japanese"),
      privacyAndLearningSettings = PrivacyAndLearningSettings(
        shareAllergiesWithHousehold = true,
        shareFlexiblePreferencesWithHousehold = false,
      ),
    )
    val sharedView = PersonalizationExportAndConflictEngine.filterSharedPreferencesForHousehold(privateUser)
    assertEquals(setOf(AllergyOption.DAIRY), sharedView.sharedAllergies)
    assertTrue(sharedView.sharedFavoriteCuisines.isEmpty())

    val export = PersonalizationExportAndConflictEngine.exportPreferences(
      privateUser,
      emptyList(),
      emptyList(),
      nowMs = 4_000L,
    )
    assertTrue(export.jsonPayload.contains("\"schemaVersion\": 10"))
    assertTrue(export.humanReadableSummary.contains("Allergies (1)"))
  }
}
