package com.example.feature.personalization

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.data.DiscoveryRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.HouseholdSharedPreferenceView
import com.example.core.intelligence.MeasurementLocalizationEngine
import com.example.core.intelligence.PersonalizationExportAndConflictEngine
import com.example.core.intelligence.RegionalCookingIntelligence
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.AdaptiveCookingPreferences
import com.example.core.model.AllergyOption
import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.CookingPacePreference
import com.example.core.model.CookingPreferences
import com.example.core.model.CookingSkillLevel
import com.example.core.model.ConvertedMeasurement
import com.example.core.model.DateFormatPreference
import com.example.core.model.DietaryTag
import com.example.core.model.Household
import com.example.core.model.InferredPreference
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.LanguagePreferences
import com.example.core.model.LocalizationPreferences
import com.example.core.model.MealType
import com.example.core.model.MeasurementSystem
import com.example.core.model.NotificationHistoryRecord
import com.example.core.model.NotificationPriorityLevel
import com.example.core.model.PackageSizePreference
import com.example.core.model.PersonalizationConflictRecord
import com.example.core.model.PersonalizationContext
import com.example.core.model.PersonalizedPreferenceExport
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RegionalPreferences
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.ShoppingOrganizationMode
import com.example.core.model.ShoppingPreferences
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimeFormatPreference
import com.example.core.model.UnifiedNotificationPreferences
import com.example.core.model.UnifiedNotificationRequest
import com.example.core.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PersonalizationUiState(
  val preferences: UserPreferences = UserPreferences(),
  val context: PersonalizationContext? = null,
  val behavioralSignals: List<BehavioralSignalRecord> = emptyList(),
  val inferredPreferences: List<InferredPreference> = emptyList(),
  val feedbackMap: Map<String, Int> = emptyMap(),
  val notificationHistory: List<NotificationHistoryRecord> = emptyList(),
  val conflictHistory: List<PersonalizationConflictRecord> = emptyList(),
  val households: List<Household> = emptyList(),
  val householdSharedView: HouseholdSharedPreferenceView? = null,
  val seasonalProduce: List<String> = emptyList(),
  val densityPreviewSample: ConvertedMeasurement? = null,
  val latestExport: PersonalizedPreferenceExport? = null,
  val searchHistoryCount: Int = 0,
  val statusMessage: String? = null,
)

class PersonalizationViewModel(
  private val userPreferencesRepository: UserPreferencesRepository,
  private val personalizationRepository: PersonalizationRepository,
  private val inventoryRepository: InventoryRepository? = null,
  private val householdRepository: HouseholdRepository? = null,
  private val recipeRepository: RecipeRepository? = null,
  private val discoveryRepository: DiscoveryRepository? = null,
) : ViewModel() {

  private val _latestExport = MutableStateFlow<PersonalizedPreferenceExport?>(null)
  private val _statusMessage = MutableStateFlow<String?>(null)

  private val invFlow = inventoryRepository?.items ?: flowOf(emptyList())
  private val hhFlow = householdRepository?.households ?: flowOf(emptyList())
  private val recentFlow = recipeRepository?.recentlyViewedRecipes ?: flowOf(emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  private val searchHistoryFlow = userPreferencesRepository.preferences.flatMapLatest { prefs ->
    discoveryRepository?.observeSearchHistory(prefs.localUserId) ?: flowOf(emptyList())
  }

  val uiState: StateFlow<PersonalizationUiState> = combine(
    userPreferencesRepository.preferences,
    personalizationRepository.behavioralSignals,
    personalizationRepository.inferredPreferences,
    combine(
      personalizationRepository.recommendationFeedback,
      personalizationRepository.notificationHistory,
      personalizationRepository.conflictHistory,
    ) { fb, nh, ch -> Triple(fb, nh, ch) },
    combine(invFlow, hhFlow, recentFlow, _latestExport, _statusMessage, searchHistoryFlow) { arr ->
      @Suppress("UNCHECKED_CAST")
      ExtraStreams(
        inv = arr[0] as List<com.example.core.model.InventoryItem>,
        households = arr[1] as List<Household>,
        recentIds = (arr[2] as List<com.example.core.model.Recipe>).map { it.id },
        latestExport = arr[3] as PersonalizedPreferenceExport?,
        statusMessage = arr[4] as String?,
        searchHistoryCount = (arr[5] as List<*>).size,
      )
    },
  ) { prefs, signals, inferred, triples, extra ->
    val ctx = AdaptiveRecommendationEngine.buildContext(
      preferences = prefs,
      inferredPreferences = inferred,
      signals = signals,
      feedbackMap = triples.first,
      inventoryItems = extra.inv,
      recentlyViewedIds = extra.recentIds,
    )
    val seasonal = RegionalCookingIntelligence.seasonalIngredientsForMonth(prefs.regionalPreferences.countryCode)
    val densitySample = MeasurementLocalizationEngine.convertIngredientQuantity(
      quantity = 1.0,
      unit = "cup",
      ingredientName = "All-purpose flour",
      targetSystem = prefs.localizationPreferences.measurementSystem,
    )
    PersonalizationUiState(
      preferences = prefs,
      context = ctx,
      behavioralSignals = signals,
      inferredPreferences = inferred,
      feedbackMap = triples.first,
      notificationHistory = triples.second,
      conflictHistory = triples.third,
      households = extra.households.filter { !it.isDeleted },
      householdSharedView = PersonalizationExportAndConflictEngine.filterSharedPreferencesForHousehold(prefs),
      seasonalProduce = seasonal,
      densityPreviewSample = densitySample,
      latestExport = extra.latestExport,
      searchHistoryCount = extra.searchHistoryCount,
      statusMessage = extra.statusMessage,
    )
  }.flowOn(Dispatchers.Default)
    .distinctUntilChanged()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = PersonalizationUiState(),
    )

  fun dismissStatus() {
    _statusMessage.value = null
  }

  // --- Allergies & Dietary ---
  fun toggleAllergy(allergy: AllergyOption) {
    viewModelScope.launch { userPreferencesRepository.toggleAllergy(allergy) }
  }

  fun toggleStrictDietary(tag: DietaryTag) {
    viewModelScope.launch { userPreferencesRepository.toggleStrictDietary(tag) }
  }

  fun toggleFlexibleDietary(tag: DietaryTag) {
    viewModelScope.launch { userPreferencesRepository.toggleFlexibleDietary(tag) }
  }

  fun addCustomDietaryNote(note: String) {
    viewModelScope.launch { userPreferencesRepository.addCustomDietaryNote(note) }
  }

  fun removeCustomDietaryNote(note: String) {
    viewModelScope.launch { userPreferencesRepository.removeCustomDietaryNote(note) }
  }

  // --- Cooking Preferences ---
  fun setCookingPrefsEnabled(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { it.copy(enabled = enabled) }
    }
  }

  fun setCookingSkillLevel(level: CookingSkillLevel) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { it.copy(skillLevel = level) }
      userPreferencesRepository.updateAdaptiveCookingPreferences { it.copy(instructionDetailLevel = level.defaultDetail) }
    }
  }

  fun toggleFavoriteCuisine(cuisine: String) {
    viewModelScope.launch { userPreferencesRepository.toggleFavoriteCuisine(cuisine) }
  }

  fun togglePreferredMealType(mealType: MealType) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp ->
        val next = if (mealType in cp.preferredMealTypes) cp.preferredMealTypes - mealType else cp.preferredMealTypes + mealType
        cp.copy(preferredMealTypes = next)
      }
    }
  }

  fun setMaxCookingDuration(minutes: Int?) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { it.copy(maxPreferredDurationMinutes = minutes) }
    }
  }

  fun togglePreferredDifficulty(diff: RecipeDifficulty) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp ->
        val next = if (diff in cp.preferredDifficulties) cp.preferredDifficulties - diff else cp.preferredDifficulties + diff
        cp.copy(preferredDifficulties = next)
      }
    }
  }

  fun addPreferredIngredient(name: String) {
    val clean = name.trim()
    if (clean.isBlank()) return
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp ->
        cp.copy(
          preferredIngredients = cp.preferredIngredients + clean,
          dislikedIngredients = cp.dislikedIngredients - clean,
        )
      }
    }
  }

  fun removePreferredIngredient(name: String) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp -> cp.copy(preferredIngredients = cp.preferredIngredients - name) }
    }
  }

  fun addDislikedIngredient(name: String) {
    val clean = name.trim()
    if (clean.isBlank()) return
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp ->
        cp.copy(
          dislikedIngredients = cp.dislikedIngredients + clean,
          preferredIngredients = cp.preferredIngredients - clean,
        )
      }
    }
  }

  fun removeDislikedIngredient(name: String) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp -> cp.copy(dislikedIngredients = cp.dislikedIngredients - name) }
    }
  }

  fun toggleEquipment(equipment: String) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp ->
        val next = if (equipment in cp.availableEquipment) cp.availableEquipment - equipment else cp.availableEquipment + equipment
        cp.copy(availableEquipment = next)
      }
    }
  }

  fun toggleRecipeStyle(style: String) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { cp ->
        val next = if (style in cp.preferredRecipeStyles) cp.preferredRecipeStyles - style else cp.preferredRecipeStyles + style
        cp.copy(preferredRecipeStyles = next)
      }
    }
  }

  fun setPreferredServings(count: Int) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { it.copy(preferredServingSize = count.coerceIn(1, 16)) }
    }
  }

  fun setMealPrepHabit(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateCookingPreferences { it.copy(mealPrepHabitEnabled = enabled) }
    }
  }

  fun updateAdaptiveCooking(transform: (AdaptiveCookingPreferences) -> AdaptiveCookingPreferences) {
    viewModelScope.launch { userPreferencesRepository.updateAdaptiveCookingPreferences(transform) }
  }

  // --- Shopping Preferences ---
  fun updateShoppingPrefs(transform: (ShoppingPreferences) -> ShoppingPreferences) {
    viewModelScope.launch { userPreferencesRepository.updateShoppingPreferences(transform) }
  }

  // --- Language, Region & Localization ---
  fun selectLanguage(code: String) {
    viewModelScope.launch {
      userPreferencesRepository.updateLanguagePreferences { lp ->
        lp.copy(languageCode = code, manualOverrideEnabled = true)
      }
      _statusMessage.value = "Display language updated (${code.uppercase()}). Region settings kept independent."
    }
  }

  fun togglePreserveOriginalTerms(preserve: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateLanguagePreferences { it.copy(preserveOriginalCulinaryTerms = preserve) }
    }
  }

  fun toggleAutoTranslate(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateLanguagePreferences { it.copy(autoTranslateRecipes = enabled) }
    }
  }

  fun selectRegion(countryCode: String, applyRecommendedUnits: Boolean = false) {
    val profile = RegionalCookingIntelligence.regionForCode(countryCode)
    viewModelScope.launch {
      userPreferencesRepository.updateRegionalPreferences { rp ->
        rp.copy(
          countryCode = profile.countryCode,
          regionDisplayName = profile.displayName,
          regionalCuisineInterest = profile.regionalCuisines.toSet(),
        )
      }
      if (applyRecommendedUnits) {
        userPreferencesRepository.updateLocalizationPreferences { lp ->
          lp.copy(
            measurementSystem = profile.defaultMeasurementSystem,
            temperatureUnit = profile.defaultTemperatureUnit,
            timeFormat = profile.defaultTimeFormat,
            dateFormat = profile.defaultDateFormat,
            currencyCode = profile.currencyCode,
            currencySymbol = profile.currencySymbol,
          )
        }
      }
      _statusMessage.value = "Region set to ${profile.displayName} (manual selection — no GPS used)."
    }
  }

  fun toggleSeasonalAwareness(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateRegionalPreferences { it.copy(seasonalAwarenessEnabled = enabled) }
    }
  }

  fun updateLocalization(transform: (LocalizationPreferences) -> LocalizationPreferences) {
    viewModelScope.launch { userPreferencesRepository.updateLocalizationPreferences(transform) }
  }

  // --- Accessibility & Visualization ---
  fun updateAccessibility(transform: (AccessibilityPreferences) -> AccessibilityPreferences) {
    viewModelScope.launch { userPreferencesRepository.updateAccessibilityPreferences(transform) }
  }

  fun updateVisualization(
    transform: (com.example.core.visualization.VisualizationPreferences) -> com.example.core.visualization.VisualizationPreferences,
  ) {
    viewModelScope.launch { userPreferencesRepository.updateVisualizationPreferences(transform) }
  }

  // --- Notifications ---
  fun updateNotifications(transform: (UnifiedNotificationPreferences) -> UnifiedNotificationPreferences) {
    viewModelScope.launch { userPreferencesRepository.updateUnifiedNotificationPreferences(transform) }
  }

  fun snoozeNotificationCategory(category: String, hours: Int = 24) {
    val until = System.currentTimeMillis() + hours * 3_600_000L
    viewModelScope.launch {
      userPreferencesRepository.updateUnifiedNotificationPreferences { np ->
        np.copy(snoozedCategoriesUntilMillis = np.snoozedCategoriesUntilMillis + (category.uppercase() to until))
      }
      _statusMessage.value = "Snoozed $category alerts for ${hours}h."
    }
  }

  fun toggleHouseholdMute(householdId: String) {
    viewModelScope.launch {
      userPreferencesRepository.updateUnifiedNotificationPreferences { np ->
        val next = if (householdId in np.householdMutedIds) np.householdMutedIds - householdId else np.householdMutedIds + householdId
        np.copy(householdMutedIds = next)
      }
    }
  }

  fun testNotificationDispatch(category: String, priority: NotificationPriorityLevel) {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val req = UnifiedNotificationRequest(
        dedupKey = "preview_${category}_${System.currentTimeMillis()}",
        category = category,
        priority = priority,
        title = "Sample ${category.lowercase().replaceFirstChar { it.uppercase() }} Reminder",
        message = "Tested against your quiet hours, priority threshold, and snooze rules.",
      )
      val decision = personalizationRepository.evaluateAndLogNotification(req, prefs.unifiedNotificationPreferences)
      _statusMessage.value = if (decision.shouldDeliver) {
        "Notification delivered & recorded in history."
      } else {
        "Notification suppressed: ${decision.suppressionReason}"
      }
    }
  }

  fun clearNotificationHistory() {
    viewModelScope.launch { personalizationRepository.clearNotificationHistory() }
  }

  // --- Behavioral Learning, Privacy, Export & Conflict Resolution ---
  fun updatePrivacy(transform: (PrivacyAndLearningSettings) -> PrivacyAndLearningSettings) {
    viewModelScope.launch {
      userPreferencesRepository.updatePrivacyAndLearningSettings(transform)
      val nextPriv = userPreferencesRepository.preferences.first().privacyAndLearningSettings
      personalizationRepository.recomputeInferredPreferences(nextPriv)
    }
  }

  fun toggleInferredSuppressed(id: String, suppressed: Boolean) {
    viewModelScope.launch { personalizationRepository.setInferredSuppressed(id, suppressed) }
  }

  fun toggleInferredPinned(id: String, pinned: Boolean) {
    viewModelScope.launch { personalizationRepository.setInferredPinned(id, pinned) }
  }

  fun deleteInferred(id: String) {
    viewModelScope.launch { personalizationRepository.deleteInferredPreference(id) }
  }

  fun deleteSignal(id: String) {
    viewModelScope.launch { personalizationRepository.deleteBehavioralSignal(id) }
  }

  fun clearLearningHistory() {
    viewModelScope.launch {
      personalizationRepository.clearAllLearningData()
      _statusMessage.value = "Cleared behavioral learning signals & recommendation feedback."
    }
  }

  fun updateSearchPrivacy(transform: (SearchPrivacyPreferences) -> SearchPrivacyPreferences) {
    viewModelScope.launch {
      userPreferencesRepository.updateSearchPrivacyPreferences(transform)
    }
  }

  fun clearSearchHistory() {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      discoveryRepository?.clearSearchHistory(prefs.localUserId)
      _statusMessage.value = "Cleared local search history."
    }
  }

  fun resetPersonalPreferences(keepSafetyRules: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.resetPreferences(keepSafetyRules)
      personalizationRepository.clearAllLearningData()
      _statusMessage.value = if (keepSafetyRules) {
        "Reset personal preferences while preserving allergy & strict dietary rules."
      } else {
        "Reset all preferences and safety rules."
      }
    }
  }

  fun exportPreferencesSnapshot() {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val (signals, inferred) = personalizationRepository.snapshotForExport()
      _latestExport.value = PersonalizationExportAndConflictEngine.exportPreferences(prefs, signals, inferred)
      _statusMessage.value = "Generated offline JSON & summary preference export."
    }
  }

  fun simulateSafeConflictResolution() {
    viewModelScope.launch {
      val local = userPreferencesRepository.preferences.first()
      val simulatedRemote = local.copy(
        allergies = local.allergies + AllergyOption.PEANUTS,
        languagePreferences = local.languagePreferences.copy(languageCode = "es"),
        lastModifiedEpochMs = local.lastModifiedEpochMs + 1000L,
        preferenceVersion = local.preferenceVersion + 1L,
      )
      val (resolved, conflicts) = PersonalizationExportAndConflictEngine.resolveConflict(
        local = local,
        remote = simulatedRemote,
        strategy = local.privacyAndLearningSettings.conflictStrategy,
      )
      userPreferencesRepository.replacePreferencesDirectly { resolved }
      conflicts.forEach { personalizationRepository.recordConflict(it) }
      _statusMessage.value = if (conflicts.isEmpty()) {
        "No conflicts detected between snapshots."
      } else {
        "Resolved ${conflicts.size} conflict(s) preserving allergy & dietary safety."
      }
    }
  }

  private data class ExtraStreams(
    val inv: List<com.example.core.model.InventoryItem>,
    val households: List<Household>,
    val recentIds: List<String>,
    val latestExport: PersonalizedPreferenceExport?,
    val statusMessage: String?,
    val searchHistoryCount: Int = 0,
  )

  class Factory(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val personalizationRepository: PersonalizationRepository,
    private val inventoryRepository: InventoryRepository? = null,
    private val householdRepository: HouseholdRepository? = null,
    private val recipeRepository: RecipeRepository? = null,
    private val discoveryRepository: DiscoveryRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      PersonalizationViewModel(
        userPreferencesRepository = userPreferencesRepository,
        personalizationRepository = personalizationRepository,
        inventoryRepository = inventoryRepository,
        householdRepository = householdRepository,
        recipeRepository = recipeRepository,
        discoveryRepository = discoveryRepository,
      ) as T
  }
}
