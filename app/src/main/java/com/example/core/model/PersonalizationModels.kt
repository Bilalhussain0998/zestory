package com.example.core.model

enum class CookingSkillLevel(val label: String, val defaultDetail: InstructionDetailLevel) {
  BEGINNER("Beginner", InstructionDetailLevel.BEGINNER_DETAILED),
  INTERMEDIATE("Intermediate", InstructionDetailLevel.STANDARD),
  ADVANCED("Advanced", InstructionDetailLevel.CONCISE),
}

enum class InstructionDetailLevel(val label: String, val description: String) {
  BEGINNER_DETAILED("Beginner Detailed", "Step-by-step technique tips, safety reminders, and timing cues"),
  STANDARD("Standard", "Clear balanced cooking instructions"),
  CONCISE("Concise", "Compact pro-style prep & heat cues"),
}

enum class CookingPacePreference(val label: String) {
  RELAXED("Relaxed"),
  BALANCED("Balanced"),
  FAST_EFFICIENT("Fast & Efficient"),
}

enum class TemperatureUnit(val label: String, val symbol: String) {
  CELSIUS("Celsius (°C)", "°C"),
  FAHRENHEIT("Fahrenheit (°F)", "°F"),
}

enum class TimeFormatPreference(val label: String) {
  H12("12-hour"),
  H24("24-hour"),
}

enum class DateFormatPreference(val label: String) {
  MDY("MM/DD/YYYY"),
  DMY("DD/MM/YYYY"),
  YMD("YYYY-MM-DD"),
}

enum class ShoppingOrganizationMode(val label: String) {
  AISLE_CATEGORY("By Store Category"),
  ALPHABETICAL("Alphabetical"),
  RECIPE_GROUP("By Source Recipe"),
}

enum class PackageSizePreference(val label: String) {
  SMALL("Smaller Packs"),
  STANDARD("Standard"),
  BULK("Family / Bulk"),
  FLEXIBLE("Flexible"),
}

enum class NotificationPriorityLevel(val label: String) {
  ALL("All Alerts"),
  IMPORTANT_AND_URGENT("Important & Urgent"),
  URGENT_ONLY("Urgent Safety / Expiry Only"),
}

enum class SyncConflictStrategy(val label: String) {
  PRESERVE_STRICTEST_SAFETY_AND_LATEST("Preserve Safest + Latest Verified"),
  PREFER_LOCAL("Prefer This Device"),
  PREFER_REMOTE("Prefer Cloud Snapshot"),
}

data class CookingPreferences(
  val enabled: Boolean = true,
  val skillLevel: CookingSkillLevel = CookingSkillLevel.INTERMEDIATE,
  val preferredMealTypes: Set<MealType> = emptySet(),
  val maxPreferredDurationMinutes: Int? = null,
  val preferredDifficulties: Set<RecipeDifficulty> = emptySet(),
  val preferredIngredients: Set<String> = emptySet(),
  val dislikedIngredients: Set<String> = emptySet(),
  val availableEquipment: Set<String> = setOf("Skillet", "Pot", "Oven"),
  val preferredServingSize: Int = 2,
  val weeklyMealsPerWeek: Int = 5,
  val mealPrepHabitEnabled: Boolean = false,
  val preferredRecipeStyles: Set<String> = emptySet(), // e.g., "One-Pot", "Sheet Pan", "High-Protein", "Fresh & Light"
)

data class LanguagePreferences(
  val languageCode: String = "en",
  val suggestedDeviceLanguageCode: String = "en",
  val manualOverrideEnabled: Boolean = false,
  val preserveOriginalCulinaryTerms: Boolean = true,
  val autoTranslateRecipes: Boolean = false,
)

data class RegionalPreferences(
  val countryCode: String = "US",
  val regionDisplayName: String = "United States",
  val regionalCuisineInterest: Set<String> = emptySet(),
  val seasonalAwarenessEnabled: Boolean = true,
  val useManualSelectionOnly: Boolean = true,
)

data class LocalizationPreferences(
  val measurementSystem: MeasurementSystem = MeasurementSystem.US_CUSTOMARY,
  val temperatureUnit: TemperatureUnit = TemperatureUnit.FAHRENHEIT,
  val timeFormat: TimeFormatPreference = TimeFormatPreference.H12,
  val dateFormat: DateFormatPreference = DateFormatPreference.MDY,
  val currencyCode: String = "USD",
  val currencySymbol: String = "$",
  val showOriginalRecipeUnitsAlongside: Boolean = true,
)

data class ShoppingPreferences(
  val preferredStores: List<String> = emptyList(),
  val optionalWeeklyBudget: Double? = null,
  val optionalMonthlyBudget: Double? = null,
  val preferredBrands: List<String> = emptyList(),
  val excludedProducts: List<String> = emptyList(),
  val packageSizePreference: PackageSizePreference = PackageSizePreference.FLEXIBLE,
  val preferOrganicWhenAvailable: Boolean = false,
  val listOrganizationMode: ShoppingOrganizationMode = ShoppingOrganizationMode.AISLE_CATEGORY,
)

data class AdaptiveCookingPreferences(
  val instructionDetailLevel: InstructionDetailLevel = InstructionDetailLevel.STANDARD,
  val cookingPace: CookingPacePreference = CookingPacePreference.BALANCED,
  val voiceGuidanceEnabled: Boolean = false,
  val showStepVisualHints: Boolean = true,
  val keepScreenAwakeInCooking: Boolean = true,
  val timerSoundEnabled: Boolean = true,
  val timerVibrationEnabled: Boolean = true,
)

data class AccessibilityPreferences(
  val textScaleFactor: Float = 1.0f, // 0.85f .. 1.35f
  val highContrastEnabled: Boolean = false,
  val reducedMotionEnabled: Boolean = false,
  val largerTouchTargetsEnabled: Boolean = false,
  val enhancedFocusIndicators: Boolean = false,
  val colorIndependentSafetyBadges: Boolean = true,
  val screenReaderContextHintsEnabled: Boolean = true,
)

data class UnifiedNotificationPreferences(
  val expiryRemindersEnabled: Boolean = true,
  val lowStockRemindersEnabled: Boolean = true,
  val mealPrepRemindersEnabled: Boolean = true,
  val calendarTaskRemindersEnabled: Boolean = true,
  val shoppingListRemindersEnabled: Boolean = true,
  val householdUpdatesEnabled: Boolean = true,
  val recipeSuggestionAlertsEnabled: Boolean = false,
  val kitchenInsightAlertsEnabled: Boolean = true,
  val priorityFilter: NotificationPriorityLevel = NotificationPriorityLevel.ALL,
  val maxNotificationsPerDay: Int = 8,
  val quietHoursEnabled: Boolean = false,
  val quietStartHour: Int = 22,
  val quietEndHour: Int = 7,
  val snoozedCategoriesUntilMillis: Map<String, Long> = emptyMap(),
  val householdMutedIds: Set<String> = emptySet(),
)

data class PrivacyAndLearningSettings(
  val behavioralLearningEnabled: Boolean = true,
  val personalizedRecommendationsEnabled: Boolean = true,
  val adaptiveHomeOrderingEnabled: Boolean = true,
  val localOnlyStorageMode: Boolean = true,
  val cloudSyncEnabled: Boolean = false,
  val shareAllergiesWithHousehold: Boolean = false,
  val shareFlexiblePreferencesWithHousehold: Boolean = false,
  val conflictStrategy: SyncConflictStrategy = SyncConflictStrategy.PRESERVE_STRICTEST_SAFETY_AND_LATEST,
  val autoSyncEnabled: Boolean = true,
  val wifiOnlySync: Boolean = true,
  val autoBackupEnabled: Boolean = false,
  val emailVerified: Boolean = false,
  val authMethodName: String = "NONE_GUEST",
  val lastCloudSyncAtMillis: Long? = null,
  val lastBackupAtMillis: Long? = null,
)

enum class BehavioralSignalType(val label: String, val defaultWeight: Double) {
  RECIPE_VIEWED("Recipe Viewed", 0.35),
  RECIPE_SAVED("Recipe Saved", 0.85),
  RECIPE_COOKED("Recipe Cooked", 1.1),
  SEARCH_QUERY("Search Query", 0.3),
  FILTER_USED("Filter Applied", 0.4),
  CUISINE_SELECTED("Cuisine Selected", 0.45),
  REC_THUMBS_UP("Liked Suggestion", 1.0),
  REC_THUMBS_DOWN("Less Like This", -1.1),
  INGREDIENT_USED("Ingredient Used", 0.4),
  INSIGHT_FEEDBACK("Insight Feedback", 0.5),
}

data class BehavioralSignalRecord(
  val id: String,
  val signalType: BehavioralSignalType,
  val targetKey: String,
  val targetLabel: String,
  val cuisine: String? = null,
  val mealType: MealType? = null,
  val durationMinutes: Int? = null,
  val weight: Double = signalType.defaultWeight,
  val isExplicitFeedback: Boolean = false,
  val recordedAtMillis: Long = System.currentTimeMillis(),
)

data class InferredPreference(
  val id: String,
  val domain: String, // "cuisine", "meal_type", "ingredient", "duration", "avoid_ingredient"
  val key: String,
  val displayLabel: String,
  val score: Double,
  val supportCount: Int,
  val isSuppressedByUser: Boolean = false,
  val isPinnedByUser: Boolean = false,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class PersonalizationContext(
  val contextHash: String,
  val preferences: UserPreferences,
  val effectiveAllergies: Set<AllergyOption>,
  val effectiveStrictDiets: Set<DietaryTag>,
  val effectiveLanguageCode: String,
  val effectiveRegionCode: String,
  val inferredCuisineAffinity: Map<String, Double>,
  val inferredIngredientAffinity: Map<String, Double>,
  val suppressedRecipeIds: Set<String>,
  val boostedRecipeIds: Set<String>,
  val preferredMaxDurationMinutes: Int?,
  val seasonalKeywords: List<String>,
  val activeInventoryKeys: Set<String>,
  val urgentExpiryKeys: Set<String>,
  val recentlyCookedOrShownIds: Set<String>,
  val generatedAtMillis: Long = System.currentTimeMillis(),
)

data class RankedRecipeRecommendation(
  val matchResult: RecipeMatchResult,
  val score: Double,
  val personalizationReasons: List<String>,
  val usedSignals: List<String>,
  val isDiscoveryDiversified: Boolean = false,
  val hasFeedbackDownvote: Boolean = false,
)

data class PersonalizationSection(
  val id: String,
  val title: String,
  val subtitle: String,
  val items: List<RankedRecipeRecommendation>,
)

data class ConvertedMeasurement(
  val originalQuantity: Double?,
  val originalUnit: String,
  val convertedQuantity: Double?,
  val convertedUnit: String,
  val formattedConverted: String,
  val formattedOriginal: String,
  val isApproximate: Boolean,
  val conversionNote: String? = null,
  val wasConverted: Boolean,
)

data class NotificationHistoryRecord(
  val id: String,
  val dedupKey: String,
  val category: String,
  val priority: String,
  val title: String,
  val message: String,
  val wasSuppressedBySettings: Boolean,
  val suppressionReason: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class UnifiedNotificationRequest(
  val dedupKey: String,
  val category: String,
  val priority: NotificationPriorityLevel,
  val title: String,
  val message: String,
  val householdId: String? = null,
  val currentHourOfDay: Int? = null,
)

data class NotificationDispatchDecision(
  val shouldDeliver: Boolean,
  val suppressionReason: String? = null,
)

data class PersonalizationConflictRecord(
  val id: String,
  val fieldPath: String,
  val localSummary: String,
  val remoteSummary: String,
  val resolvedSummary: String,
  val strategyApplied: SyncConflictStrategy,
  val resolvedAtMillis: Long = System.currentTimeMillis(),
)

data class PersonalizedPreferenceExport(
  val exportedAtMillis: Long,
  val schemaVersion: Int = 10,
  val storageModeLabel: String,
  val jsonPayload: String,
  val humanReadableSummary: String,
)
