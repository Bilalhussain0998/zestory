package com.example.core.data

import com.example.core.database.InventoryDao
import com.example.core.database.InventoryItemEntity
import com.example.core.database.PreferencesStore
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.AdaptiveCookingPreferences
import com.example.core.model.AllergyOption
import com.example.core.model.CookingPreferences
import com.example.core.model.DataGovernancePreferences
import com.example.core.model.DietaryTag
import com.example.core.model.FreshnessObservation
import com.example.core.model.LanguagePreferences
import com.example.core.model.LocalizationPreferences
import com.example.core.model.MeasurementSystem
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.RegionalPreferences
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.ShoppingPreferences
import com.example.core.model.UnifiedNotificationPreferences
import com.example.core.model.UserPreferences
import com.example.core.network.IngredientIdentityResolver
import kotlinx.coroutines.flow.Flow

class UserPreferencesRepository(
  private val preferencesStore: PreferencesStore,
  private val inventoryDao: InventoryDao,
) {
  val preferences: Flow<UserPreferences> = preferencesStore.preferencesFlow
  val inventoryItems: Flow<List<InventoryItemEntity>> = inventoryDao.observeInventory()

  suspend fun completeOnboarding() {
    preferencesStore.setOnboardingCompleted(true)
  }

  suspend fun resetOnboarding() {
    preferencesStore.setOnboardingCompleted(false)
  }

  suspend fun updatePreferredName(name: String) {
    preferencesStore.updatePreferences { it.copy(preferredName = name.trim().ifBlank { "Chef" }) }
  }

  suspend fun toggleAllergy(allergy: AllergyOption) {
    preferencesStore.updatePreferences { prefs ->
      val next = if (allergy in prefs.allergies) prefs.allergies - allergy else prefs.allergies + allergy
      prefs.copy(allergies = next)
    }
  }

  suspend fun toggleStrictDietary(tag: DietaryTag) {
    preferencesStore.updatePreferences { prefs ->
      val nextStrict = if (tag in prefs.strictDietaryTags) prefs.strictDietaryTags - tag else prefs.strictDietaryTags + tag
      // Ensure a tag is not simultaneously strict and flexible
      val nextFlex = prefs.flexibleDietaryTags - nextStrict
      prefs.copy(strictDietaryTags = nextStrict, flexibleDietaryTags = nextFlex)
    }
  }

  suspend fun toggleFlexibleDietary(tag: DietaryTag) {
    preferencesStore.updatePreferences { prefs ->
      if (tag in prefs.strictDietaryTags) return@updatePreferences prefs
      val next = if (tag in prefs.flexibleDietaryTags) prefs.flexibleDietaryTags - tag else prefs.flexibleDietaryTags + tag
      prefs.copy(flexibleDietaryTags = next)
    }
  }

  suspend fun addCustomDietaryNote(note: String) {
    val clean = note.trim()
    if (clean.isBlank()) return
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(customDietaryNotes = prefs.customDietaryNotes + clean)
    }
  }

  suspend fun removeCustomDietaryNote(note: String) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(customDietaryNotes = prefs.customDietaryNotes - note)
    }
  }

  suspend fun toggleFavoriteCuisine(cuisine: String) {
    preferencesStore.updatePreferences { prefs ->
      val next = if (cuisine in prefs.favoriteCuisines) prefs.favoriteCuisines - cuisine else prefs.favoriteCuisines + cuisine
      prefs.copy(favoriteCuisines = next)
    }
  }

  suspend fun updateRegionAndUnits(languageCode: String, regionCode: String, currency: String, system: MeasurementSystem) {
    preferencesStore.updatePreferences {
      it.copy(
        languageCode = languageCode,
        regionCode = regionCode,
        currencySymbol = currency,
        measurementSystem = system,
        languagePreferences = it.languagePreferences.copy(languageCode = languageCode),
        regionalPreferences = it.regionalPreferences.copy(countryCode = regionCode),
        localizationPreferences = it.localizationPreferences.copy(
          measurementSystem = system,
          currencySymbol = currency,
        ),
      )
    }
  }

  suspend fun togglePersonalization(enabled: Boolean) {
    preferencesStore.updatePreferences {
      it.copy(
        personalizationEnabled = enabled,
        privacyAndLearningSettings = it.privacyAndLearningSettings.copy(personalizedRecommendationsEnabled = enabled),
      )
    }
  }

  suspend fun setRetainScannerImages(retain: Boolean) {
    preferencesStore.updatePreferences { it.copy(retainScannerImages = retain) }
  }

  suspend fun updateCookingPreferences(transform: (CookingPreferences) -> CookingPreferences) {
    preferencesStore.updatePreferences { it.copy(cookingPreferences = transform(it.cookingPreferences)) }
  }

  suspend fun updateLanguagePreferences(transform: (LanguagePreferences) -> LanguagePreferences) {
    preferencesStore.updatePreferences {
      val next = transform(it.languagePreferences)
      it.copy(languageCode = next.languageCode, languagePreferences = next)
    }
  }

  suspend fun updateRegionalPreferences(transform: (RegionalPreferences) -> RegionalPreferences) {
    preferencesStore.updatePreferences {
      val next = transform(it.regionalPreferences)
      it.copy(regionCode = next.countryCode, regionalPreferences = next)
    }
  }

  suspend fun updateLocalizationPreferences(transform: (LocalizationPreferences) -> LocalizationPreferences) {
    preferencesStore.updatePreferences {
      val next = transform(it.localizationPreferences)
      it.copy(
        measurementSystem = next.measurementSystem,
        currencySymbol = next.currencySymbol,
        localizationPreferences = next,
      )
    }
  }

  suspend fun updateShoppingPreferences(transform: (ShoppingPreferences) -> ShoppingPreferences) {
    preferencesStore.updatePreferences { it.copy(shoppingPreferences = transform(it.shoppingPreferences)) }
  }

  suspend fun updateAdaptiveCookingPreferences(transform: (AdaptiveCookingPreferences) -> AdaptiveCookingPreferences) {
    preferencesStore.updatePreferences {
      val next = transform(it.adaptiveCookingPreferences)
      it.copy(
        timerSoundEnabled = next.timerSoundEnabled,
        timerVibrationEnabled = next.timerVibrationEnabled,
        adaptiveCookingPreferences = next,
      )
    }
  }

  suspend fun updateAccessibilityPreferences(transform: (AccessibilityPreferences) -> AccessibilityPreferences) {
    preferencesStore.updatePreferences { it.copy(accessibilityPreferences = transform(it.accessibilityPreferences)) }
  }

  suspend fun updateUnifiedNotificationPreferences(transform: (UnifiedNotificationPreferences) -> UnifiedNotificationPreferences) {
    preferencesStore.updatePreferences {
      val next = transform(it.unifiedNotificationPreferences)
      it.copy(
        unifiedNotificationPreferences = next,
        inventoryNotificationPreferences = it.inventoryNotificationPreferences.copy(
          expiryAlertsEnabled = next.expiryRemindersEnabled,
          lowStockAlertsEnabled = next.lowStockRemindersEnabled,
          quietHoursEnabled = next.quietHoursEnabled,
          quietStartHour = next.quietStartHour,
          quietEndHour = next.quietEndHour,
        ),
      )
    }
  }

  suspend fun updatePrivacyAndLearningSettings(transform: (PrivacyAndLearningSettings) -> PrivacyAndLearningSettings) {
    preferencesStore.updatePreferences {
      val next = transform(it.privacyAndLearningSettings)
      it.copy(
        personalizationEnabled = next.personalizedRecommendationsEnabled,
        privacyAndLearningSettings = next,
      )
    }
  }

  suspend fun updateSearchPrivacyPreferences(transform: (SearchPrivacyPreferences) -> SearchPrivacyPreferences) {
    preferencesStore.updatePreferences {
      it.copy(searchPrivacyPreferences = transform(it.searchPrivacyPreferences))
    }
  }

  suspend fun updateDataGovernancePreferences(transform: (DataGovernancePreferences) -> DataGovernancePreferences) {
    preferencesStore.updatePreferences {
      it.copy(dataGovernancePreferences = transform(it.dataGovernancePreferences))
    }
  }

  suspend fun updateVisualizationPreferences(
    transform: (com.example.core.visualization.VisualizationPreferences) -> com.example.core.visualization.VisualizationPreferences,
  ) {
    preferencesStore.updatePreferences {
      it.copy(visualizationPreferences = transform(it.visualizationPreferences))
    }
  }

  suspend fun resetSecurityDefaults() {
    preferencesStore.updatePreferences {
      it.copy(dataGovernancePreferences = DataGovernancePreferences())
    }
  }

  suspend fun resetPreferences(keepSafetyRules: Boolean = true) {
    preferencesStore.clearAllPersonalPreferencesKeepSafety(keepSafetyRules)
  }

  suspend fun replacePreferencesDirectly(transform: (UserPreferences) -> UserPreferences) {
    preferencesStore.updatePreferences(transform)
  }

  suspend fun addInventoryItem(name: String, storageLocation: String, quantityLabel: String) {
    val clean = name.trim()
    if (clean.isBlank()) return
    val key = IngredientIdentityResolver.normalizeKey(clean)
    inventoryDao.upsertInventoryItem(
      InventoryItemEntity(
        id = "inv_${key}_${System.currentTimeMillis()}",
        name = clean.replaceFirstChar { it.uppercase() },
        normalizedKey = key,
        category = IngredientIdentityResolver.inferCategory(clean).name,
        quantityLabel = quantityLabel.trim(),
        storageLocation = storageLocation,
        lifecycleState = "Stored",
        freshnessObservation = FreshnessObservation.FRESH_LOOKING.label,
      ),
    )
  }

  suspend fun deleteInventoryItem(id: String) {
    inventoryDao.deleteInventoryItem(id)
  }

  suspend fun updateInventoryNotificationPreferences(
    transform: (com.example.core.model.InventoryNotificationPreferences) -> com.example.core.model.InventoryNotificationPreferences,
  ) {
    preferencesStore.updatePreferences { prefs ->
      val nextInv = transform(prefs.inventoryNotificationPreferences)
      prefs.copy(
        inventoryNotificationPreferences = nextInv,
        unifiedNotificationPreferences = prefs.unifiedNotificationPreferences.copy(
          expiryRemindersEnabled = nextInv.expiryAlertsEnabled,
          lowStockRemindersEnabled = nextInv.lowStockAlertsEnabled,
          quietHoursEnabled = nextInv.quietHoursEnabled,
          quietStartHour = nextInv.quietStartHour,
          quietEndHour = nextInv.quietEndHour,
        ),
      )
    }
  }

  suspend fun setActiveWorkspace(workspaceId: String?) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(activeWorkspaceId = workspaceId?.takeIf { it.isNotBlank() })
    }
  }

  suspend fun registerOptionalGuestAccount(displayName: String, email: String) {
    val cleanName = displayName.trim().ifBlank { "Chef" }
    val cleanEmail = email.trim().lowercase().takeIf { it.contains("@") }
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        preferredName = cleanName,
        accountEmail = cleanEmail ?: prefs.accountEmail,
        isRegisteredAccount = cleanEmail != null,
      )
    }
  }

  suspend fun updateHouseholdNotificationPrefs(
    transform: (com.example.core.model.HouseholdNotificationPrefs) -> com.example.core.model.HouseholdNotificationPrefs,
  ) {
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(householdNotificationPrefs = transform(prefs.householdNotificationPrefs))
    }
  }
}
