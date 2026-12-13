package com.example.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.AdaptiveCookingPreferences
import com.example.core.model.AllergyOption
import com.example.core.model.CookingPacePreference
import com.example.core.model.CookingPreferences
import com.example.core.model.CookingSkillLevel
import com.example.core.model.DataGovernancePreferences
import com.example.core.model.DateFormatPreference
import com.example.core.model.DietaryTag
import com.example.core.model.HouseholdNotificationPrefs
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.LanguagePreferences
import com.example.core.model.LocalizationPreferences
import com.example.core.model.MealType
import com.example.core.model.MeasurementSystem
import com.example.core.model.NotificationFrequency
import com.example.core.model.NotificationPriorityLevel
import com.example.core.model.PackageSizePreference
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.ProactiveSuggestionFrequency
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RegionalPreferences
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.SecurityGovernanceConstants
import com.example.core.model.ShoppingOrganizationMode
import com.example.core.model.ShoppingPreferences
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimeFormatPreference
import com.example.core.model.UnifiedNotificationPreferences
import com.example.core.model.UserPreferences
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.WeakHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class PreferencesStore(private val context: Context) {
  companion object {
    private val storeLock = Any()
    private val storesByAppContext = WeakHashMap<Context, DataStore<Preferences>>()

    private fun getOrCreateDataStore(context: Context): DataStore<Preferences> {
      val appContext = context.applicationContext ?: context
      return synchronized(storeLock) {
        storesByAppContext.getOrPut(appContext) {
          PreferenceDataStoreFactory.create(
            produceFile = {
              File(appContext.filesDir, "datastore/zestory_prefs.preferences_pb").apply {
                parentFile?.mkdirs()
              }
            },
          )
        }
      }
    }
  }

  private val dataStore: DataStore<Preferences> = getOrCreateDataStore(context)
  private object Keys {
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val PREFERRED_NAME = stringPreferencesKey("preferred_name")
    val LOCAL_USER_ID = stringPreferencesKey("local_user_id")
    val ACCOUNT_EMAIL = stringPreferencesKey("account_email")
    val IS_REGISTERED_ACCOUNT = booleanPreferencesKey("is_registered_account")
    val ACTIVE_WORKSPACE_ID = stringPreferencesKey("active_workspace_id")
    val ALLERGIES = stringSetPreferencesKey("allergies")
    val STRICT_DIETARY = stringSetPreferencesKey("strict_dietary")
    val FLEXIBLE_DIETARY = stringSetPreferencesKey("flexible_dietary")
    val CUSTOM_DIETARY_NOTES = stringSetPreferencesKey("custom_dietary_notes")
    val FAVORITE_CUISINES = stringSetPreferencesKey("favorite_cuisines")
    val LANGUAGE_CODE = stringPreferencesKey("language_code")
    val REGION_CODE = stringPreferencesKey("region_code")
    val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
    val MEASUREMENT_SYSTEM = stringPreferencesKey("measurement_system")
    val PERSONALIZATION_ENABLED = booleanPreferencesKey("personalization_enabled")
    val RETAIN_SCANNER_IMAGES = booleanPreferencesKey("retain_scanner_images")
    val TIMER_SOUND = booleanPreferencesKey("timer_sound")
    val TIMER_VIBRATION = booleanPreferencesKey("timer_vibration")
    val INV_EXPIRY_ALERTS = booleanPreferencesKey("inv_expiry_alerts")
    val INV_LOW_STOCK_ALERTS = booleanPreferencesKey("inv_low_stock_alerts")
    val INV_OPENED_ALERTS = booleanPreferencesKey("inv_opened_alerts")
    val INV_QUIET_HOURS = booleanPreferencesKey("inv_quiet_hours")
    val INV_QUIET_START = intPreferencesKey("inv_quiet_start")
    val INV_QUIET_END = intPreferencesKey("inv_quiet_end")
    val INV_ALERT_DAYS = intPreferencesKey("inv_alert_days")
    val INV_STORAGE_REVIEW_ALERTS = booleanPreferencesKey("inv_storage_review_alerts")
    val INV_LEFTOVER_ALERTS = booleanPreferencesKey("inv_leftover_alerts")
    val HH_NOTIF_INVITES = booleanPreferencesKey("hh_notif_invites")
    val HH_NOTIF_TASKS = booleanPreferencesKey("hh_notif_tasks")
    val HH_NOTIF_DEADLINES = booleanPreferencesKey("hh_notif_deadlines")
    val HH_NOTIF_SHOPPING = booleanPreferencesKey("hh_notif_shopping")
    val HH_NOTIF_PURCHASE = booleanPreferencesKey("hh_notif_purchase")
    val HH_NOTIF_INV = booleanPreferencesKey("hh_notif_inv")
    val HH_NOTIF_FRESH = booleanPreferencesKey("hh_notif_fresh")
    val HH_NOTIF_MEAL = booleanPreferencesKey("hh_notif_meal")
    val HH_NOTIF_QUIET = booleanPreferencesKey("hh_notif_quiet")
    val HH_NOTIF_QSTART = intPreferencesKey("hh_notif_qstart")
    val HH_NOTIF_QEND = intPreferencesKey("hh_notif_qend")
    val HH_NOTIF_FREQ = stringPreferencesKey("hh_notif_freq")

    // Phase 10 Cooking Preferences
    val COOK_PREF_ENABLED = booleanPreferencesKey("cook_pref_enabled")
    val COOK_SKILL_LEVEL = stringPreferencesKey("cook_skill_level")
    val COOK_MEAL_TYPES = stringSetPreferencesKey("cook_meal_types")
    val COOK_MAX_DURATION = intPreferencesKey("cook_max_duration")
    val COOK_DIFFICULTIES = stringSetPreferencesKey("cook_difficulties")
    val COOK_PREF_INGREDIENTS = stringSetPreferencesKey("cook_pref_ingredients")
    val COOK_DISLIKED_INGREDIENTS = stringSetPreferencesKey("cook_disliked_ingredients")
    val COOK_EQUIPMENT = stringSetPreferencesKey("cook_equipment")
    val COOK_SERVING_SIZE = intPreferencesKey("cook_serving_size")
    val COOK_WEEKLY_MEALS = intPreferencesKey("cook_weekly_meals")
    val COOK_MEAL_PREP_HABIT = booleanPreferencesKey("cook_meal_prep_habit")
    val COOK_RECIPE_STYLES = stringSetPreferencesKey("cook_recipe_styles")

    // Phase 10 Language & Region & Localization
    val LANG_MANUAL_OVERRIDE = booleanPreferencesKey("lang_manual_override")
    val LANG_PRESERVE_TERMS = booleanPreferencesKey("lang_preserve_terms")
    val LANG_AUTO_TRANSLATE = booleanPreferencesKey("lang_auto_translate")
    val REG_DISPLAY_NAME = stringPreferencesKey("reg_display_name")
    val REG_CUISINES = stringSetPreferencesKey("reg_cuisines")
    val REG_SEASONAL_ENABLED = booleanPreferencesKey("reg_seasonal_enabled")
    val LOC_TEMP_UNIT = stringPreferencesKey("loc_temp_unit")
    val LOC_TIME_FORMAT = stringPreferencesKey("loc_time_format")
    val LOC_DATE_FORMAT = stringPreferencesKey("loc_date_format")
    val LOC_CURRENCY_CODE = stringPreferencesKey("loc_currency_code")
    val LOC_SHOW_ORIGINAL_UNITS = booleanPreferencesKey("loc_show_original_units")

    // Phase 10 Shopping Preferences
    val SHOP_STORES = stringSetPreferencesKey("shop_stores")
    val SHOP_WEEKLY_BUDGET = doublePreferencesKey("shop_weekly_budget")
    val SHOP_MONTHLY_BUDGET = doublePreferencesKey("shop_monthly_budget")
    val SHOP_BRANDS = stringSetPreferencesKey("shop_brands")
    val SHOP_EXCLUDED = stringSetPreferencesKey("shop_excluded")
    val SHOP_PACKAGE_SIZE = stringPreferencesKey("shop_package_size")
    val SHOP_PREFER_ORGANIC = booleanPreferencesKey("shop_prefer_organic")
    val SHOP_ORG_MODE = stringPreferencesKey("shop_org_mode")

    // Phase 10 Adaptive Cooking
    val ADAPT_INSTRUCTION_DETAIL = stringPreferencesKey("adapt_instruction_detail")
    val ADAPT_COOKING_PACE = stringPreferencesKey("adapt_cooking_pace")
    val ADAPT_VOICE_GUIDANCE = booleanPreferencesKey("adapt_voice_guidance")
    val ADAPT_VISUAL_HINTS = booleanPreferencesKey("adapt_visual_hints")
    val ADAPT_KEEP_SCREEN_AWAKE = booleanPreferencesKey("adapt_keep_screen_awake")

    // Phase 10 Accessibility
    val A11Y_TEXT_SCALE = floatPreferencesKey("a11y_text_scale")
    val A11Y_HIGH_CONTRAST = booleanPreferencesKey("a11y_high_contrast")
    val A11Y_REDUCED_MOTION = booleanPreferencesKey("a11y_reduced_motion")
    val A11Y_LARGER_TARGETS = booleanPreferencesKey("a11y_larger_targets")
    val A11Y_FOCUS_INDICATORS = booleanPreferencesKey("a11y_focus_indicators")
    val A11Y_COLOR_INDEPENDENT = booleanPreferencesKey("a11y_color_independent")
    val A11Y_SCREEN_READER_HINTS = booleanPreferencesKey("a11y_screen_reader_hints")

    // Phase 10 Unified Notifications
    val UNOTIF_MEAL_PREP = booleanPreferencesKey("unotif_meal_prep")
    val UNOTIF_CALENDAR = booleanPreferencesKey("unotif_calendar")
    val UNOTIF_SHOPPING = booleanPreferencesKey("unotif_shopping")
    val UNOTIF_RECIPE_SUGGESTIONS = booleanPreferencesKey("unotif_recipe_suggestions")
    val UNOTIF_INSIGHTS = booleanPreferencesKey("unotif_insights")
    val UNOTIF_PRIORITY = stringPreferencesKey("unotif_priority")
    val UNOTIF_MAX_PER_DAY = intPreferencesKey("unotif_max_per_day")
    val UNOTIF_MUTED_HOUSEHOLDS = stringSetPreferencesKey("unotif_muted_households")
    val UNOTIF_SNOOZED = stringSetPreferencesKey("unotif_snoozed") // category=untilMs

    // Phase 10 Privacy & Learning & Versioning
    val PRIV_BEHAVIORAL_LEARNING = booleanPreferencesKey("priv_behavioral_learning")
    val PRIV_ADAPTIVE_HOME_ORDER = booleanPreferencesKey("priv_adaptive_home_order")
    val PRIV_LOCAL_ONLY = booleanPreferencesKey("priv_local_only")
    val PRIV_CLOUD_SYNC = booleanPreferencesKey("priv_cloud_sync")
    val PRIV_SHARE_ALLERGIES_HH = booleanPreferencesKey("priv_share_allergies_hh")
    val PRIV_SHARE_FLEXIBLE_HH = booleanPreferencesKey("priv_share_flexible_hh")
    val PRIV_CONFLICT_STRATEGY = stringPreferencesKey("priv_conflict_strategy")
    val PREF_LAST_MODIFIED_MS = longPreferencesKey("pref_last_modified_ms")
    val PREF_VERSION = longPreferencesKey("pref_version")

    // Phase 11 & 15 Search Privacy & Command Controls
    val SEARCH_HISTORY_PAUSED = booleanPreferencesKey("search_history_paused")
    val SEARCH_VOICE_HISTORY = booleanPreferencesKey("search_voice_history")
    val SEARCH_IMAGE_HISTORY = booleanPreferencesKey("search_image_history")
    val SEARCH_RETAIN_IMAGES = booleanPreferencesKey("search_retain_images")
    val SEARCH_COMMAND_HISTORY = booleanPreferencesKey("search_command_history")
    val SEARCH_AI_ASSISTED = booleanPreferencesKey("search_ai_assisted")
    val SEARCH_LOCAL_ONLY = booleanPreferencesKey("search_local_only")
    val SEARCH_SUGGESTION_FREQ = stringPreferencesKey("search_suggestion_freq")

    // Phase 14 Sync, Backup & Auth Metadata
    val SYNC_AUTO_ENABLED = booleanPreferencesKey("sync_auto_enabled")
    val SYNC_WIFI_ONLY = booleanPreferencesKey("sync_wifi_only")
    val BACKUP_AUTO_ENABLED = booleanPreferencesKey("backup_auto_enabled")
    val AUTH_EMAIL_VERIFIED = booleanPreferencesKey("auth_email_verified")
    val AUTH_METHOD_NAME = stringPreferencesKey("auth_method_name")
    val LAST_CLOUD_SYNC_MS = longPreferencesKey("last_cloud_sync_ms")
    val LAST_BACKUP_MS = longPreferencesKey("last_backup_ms")

    // Phase 16 Privacy, Consent & Data Governance
    val GOV_POLICY_VERSION = stringPreferencesKey("gov_policy_version")
    val GOV_CAMERA_CONSENT = booleanPreferencesKey("gov_camera_consent")
    val GOV_VOICE_INPUT = booleanPreferencesKey("gov_voice_input")
    val GOV_AI_CLOUD_CONSENT = booleanPreferencesKey("gov_ai_cloud_consent")
    val GOV_OPTIONAL_ANALYTICS = booleanPreferencesKey("gov_optional_analytics")
    val GOV_HIDE_LOCKSCREEN = booleanPreferencesKey("gov_hide_lockscreen")
    val GOV_TEMP_RETENTION_HOURS = intPreferencesKey("gov_temp_retention_hours")
    val GOV_DIAG_RETENTION_DAYS = intPreferencesKey("gov_diag_retention_days")
    val GOV_LAST_TEMP_CLEANUP_MS = longPreferencesKey("gov_last_temp_cleanup_ms")

    // Phase 20 Visualization Preferences
    val VIS_MODE_PREFERENCE = stringPreferencesKey("vis_mode_preference")
    val VIS_QUALITY_TIER = stringPreferencesKey("vis_quality_tier")
    val VIS_DATA_CONSCIOUS = booleanPreferencesKey("vis_data_conscious")
    val VIS_MOTION_PARALLAX = booleanPreferencesKey("vis_motion_parallax")
    val VIS_MAX_CACHE_MB = intPreferencesKey("vis_max_cache_mb")
  }

  private fun mapPrefs(prefs: Preferences): UserPreferences {
    val defaultLocale = Locale.getDefault()
    val langCode = prefs[Keys.LANGUAGE_CODE] ?: defaultLocale.language.ifBlank { "en" }
    val regCode = prefs[Keys.REGION_CODE] ?: defaultLocale.country.ifBlank { "US" }
    val currencySym = prefs[Keys.CURRENCY_SYMBOL] ?: "$"
    val measureSystem = prefs[Keys.MEASUREMENT_SYSTEM]?.let { runCatching { MeasurementSystem.valueOf(it) }.getOrNull() }
      ?: MeasurementSystem.METRIC
    val persEnabled = prefs[Keys.PERSONALIZATION_ENABLED] ?: true
    val timerSound = prefs[Keys.TIMER_SOUND] ?: true
    val timerVib = prefs[Keys.TIMER_VIBRATION] ?: true

    val invNotif = InventoryNotificationPreferences(
      expiryAlertsEnabled = prefs[Keys.INV_EXPIRY_ALERTS] ?: true,
      lowStockAlertsEnabled = prefs[Keys.INV_LOW_STOCK_ALERTS] ?: true,
      openedPackageAlertsEnabled = prefs[Keys.INV_OPENED_ALERTS] ?: true,
      quietHoursEnabled = prefs[Keys.INV_QUIET_HOURS] ?: false,
      quietStartHour = prefs[Keys.INV_QUIET_START] ?: 22,
      quietEndHour = prefs[Keys.INV_QUIET_END] ?: 7,
      alertDaysBeforeExpiry = (prefs[Keys.INV_ALERT_DAYS] ?: 3).coerceIn(1, 30),
      storageReviewAlertsEnabled = prefs[Keys.INV_STORAGE_REVIEW_ALERTS] ?: true,
      leftoverAlertsEnabled = prefs[Keys.INV_LEFTOVER_ALERTS] ?: true,
    )
    val hhNotif = HouseholdNotificationPrefs(
      invitationsEnabled = prefs[Keys.HH_NOTIF_INVITES] ?: true,
      taskAssignmentsEnabled = prefs[Keys.HH_NOTIF_TASKS] ?: true,
      taskDeadlinesEnabled = prefs[Keys.HH_NOTIF_DEADLINES] ?: true,
      shoppingUpdatesEnabled = prefs[Keys.HH_NOTIF_SHOPPING] ?: true,
      purchaseCompletedEnabled = prefs[Keys.HH_NOTIF_PURCHASE] ?: true,
      inventoryChangesEnabled = prefs[Keys.HH_NOTIF_INV] ?: false,
      freshnessAlertsEnabled = prefs[Keys.HH_NOTIF_FRESH] ?: true,
      mealRemindersEnabled = prefs[Keys.HH_NOTIF_MEAL] ?: true,
      quietHoursEnabled = prefs[Keys.HH_NOTIF_QUIET] ?: false,
      quietStartHour = prefs[Keys.HH_NOTIF_QSTART] ?: 22,
      quietEndHour = prefs[Keys.HH_NOTIF_QEND] ?: 7,
      frequency = prefs[Keys.HH_NOTIF_FREQ]?.let { runCatching { NotificationFrequency.valueOf(it) }.getOrNull() }
        ?: NotificationFrequency.REALTIME,
    )

    val snoozedMap = prefs[Keys.UNOTIF_SNOOZED].orEmpty().mapNotNull { entry ->
      val parts = entry.split("=", limit = 2)
      val until = parts.getOrNull(1)?.toLongOrNull()
      if (parts.size == 2 && until != null) parts[0] to until else null
    }.toMap()

    return UserPreferences(
      onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
      preferredName = prefs[Keys.PREFERRED_NAME] ?: "Chef",
      localUserId = prefs[Keys.LOCAL_USER_ID] ?: "user_local_default",
      accountEmail = prefs[Keys.ACCOUNT_EMAIL]?.takeIf { it.isNotBlank() },
      isRegisteredAccount = prefs[Keys.IS_REGISTERED_ACCOUNT] ?: false,
      activeWorkspaceId = prefs[Keys.ACTIVE_WORKSPACE_ID]?.takeIf { it.isNotBlank() },
      allergies = prefs[Keys.ALLERGIES]?.mapNotNull { runCatching { AllergyOption.valueOf(it) }.getOrNull() }?.toSet() ?: emptySet(),
      strictDietaryTags = prefs[Keys.STRICT_DIETARY]?.mapNotNull { runCatching { DietaryTag.valueOf(it) }.getOrNull() }?.toSet() ?: emptySet(),
      flexibleDietaryTags = prefs[Keys.FLEXIBLE_DIETARY]?.mapNotNull { runCatching { DietaryTag.valueOf(it) }.getOrNull() }?.toSet() ?: emptySet(),
      customDietaryNotes = prefs[Keys.CUSTOM_DIETARY_NOTES] ?: emptySet(),
      favoriteCuisines = prefs[Keys.FAVORITE_CUISINES] ?: emptySet(),
      languageCode = langCode,
      regionCode = regCode,
      currencySymbol = currencySym,
      measurementSystem = measureSystem,
      personalizationEnabled = persEnabled,
      retainScannerImages = prefs[Keys.RETAIN_SCANNER_IMAGES] ?: false,
      timerSoundEnabled = timerSound,
      timerVibrationEnabled = timerVib,
      inventoryNotificationPreferences = invNotif,
      householdNotificationPrefs = hhNotif,
      cookingPreferences = CookingPreferences(
        enabled = prefs[Keys.COOK_PREF_ENABLED] ?: true,
        skillLevel = prefs[Keys.COOK_SKILL_LEVEL]?.let { runCatching { CookingSkillLevel.valueOf(it) }.getOrNull() }
          ?: CookingSkillLevel.INTERMEDIATE,
        preferredMealTypes = prefs[Keys.COOK_MEAL_TYPES]?.mapNotNull { runCatching { MealType.valueOf(it) }.getOrNull() }?.toSet()
          ?: emptySet(),
        maxPreferredDurationMinutes = prefs[Keys.COOK_MAX_DURATION]?.takeIf { it > 0 },
        preferredDifficulties = prefs[Keys.COOK_DIFFICULTIES]?.mapNotNull { runCatching { RecipeDifficulty.valueOf(it) }.getOrNull() }?.toSet()
          ?: emptySet(),
        preferredIngredients = prefs[Keys.COOK_PREF_INGREDIENTS] ?: emptySet(),
        dislikedIngredients = prefs[Keys.COOK_DISLIKED_INGREDIENTS] ?: emptySet(),
        availableEquipment = prefs[Keys.COOK_EQUIPMENT] ?: setOf("Skillet", "Pot", "Oven"),
        preferredServingSize = (prefs[Keys.COOK_SERVING_SIZE] ?: 2).coerceIn(1, 24),
        weeklyMealsPerWeek = (prefs[Keys.COOK_WEEKLY_MEALS] ?: 5).coerceIn(1, 21),
        mealPrepHabitEnabled = prefs[Keys.COOK_MEAL_PREP_HABIT] ?: false,
        preferredRecipeStyles = prefs[Keys.COOK_RECIPE_STYLES] ?: emptySet(),
      ),
      languagePreferences = LanguagePreferences(
        languageCode = langCode,
        suggestedDeviceLanguageCode = defaultLocale.language.ifBlank { "en" },
        manualOverrideEnabled = prefs[Keys.LANG_MANUAL_OVERRIDE] ?: false,
        preserveOriginalCulinaryTerms = prefs[Keys.LANG_PRESERVE_TERMS] ?: true,
        autoTranslateRecipes = prefs[Keys.LANG_AUTO_TRANSLATE] ?: false,
      ),
      regionalPreferences = RegionalPreferences(
        countryCode = regCode,
        regionDisplayName = prefs[Keys.REG_DISPLAY_NAME] ?: "United States",
        regionalCuisineInterest = prefs[Keys.REG_CUISINES] ?: emptySet(),
        seasonalAwarenessEnabled = prefs[Keys.REG_SEASONAL_ENABLED] ?: true,
        useManualSelectionOnly = true,
      ),
      localizationPreferences = LocalizationPreferences(
        measurementSystem = measureSystem,
        temperatureUnit = prefs[Keys.LOC_TEMP_UNIT]?.let { runCatching { TemperatureUnit.valueOf(it) }.getOrNull() }
          ?: if (measureSystem == MeasurementSystem.METRIC) TemperatureUnit.CELSIUS else TemperatureUnit.FAHRENHEIT,
        timeFormat = prefs[Keys.LOC_TIME_FORMAT]?.let { runCatching { TimeFormatPreference.valueOf(it) }.getOrNull() }
          ?: TimeFormatPreference.H12,
        dateFormat = prefs[Keys.LOC_DATE_FORMAT]?.let { runCatching { DateFormatPreference.valueOf(it) }.getOrNull() }
          ?: DateFormatPreference.MDY,
        currencyCode = prefs[Keys.LOC_CURRENCY_CODE] ?: "USD",
        currencySymbol = currencySym,
        showOriginalRecipeUnitsAlongside = prefs[Keys.LOC_SHOW_ORIGINAL_UNITS] ?: true,
      ),
      shoppingPreferences = ShoppingPreferences(
        preferredStores = prefs[Keys.SHOP_STORES]?.toList().orEmpty(),
        optionalWeeklyBudget = prefs[Keys.SHOP_WEEKLY_BUDGET]?.takeIf { it > 0.0 },
        optionalMonthlyBudget = prefs[Keys.SHOP_MONTHLY_BUDGET]?.takeIf { it > 0.0 },
        preferredBrands = prefs[Keys.SHOP_BRANDS]?.toList().orEmpty(),
        excludedProducts = prefs[Keys.SHOP_EXCLUDED]?.toList().orEmpty(),
        packageSizePreference = prefs[Keys.SHOP_PACKAGE_SIZE]?.let { runCatching { PackageSizePreference.valueOf(it) }.getOrNull() }
          ?: PackageSizePreference.FLEXIBLE,
        preferOrganicWhenAvailable = prefs[Keys.SHOP_PREFER_ORGANIC] ?: false,
        listOrganizationMode = prefs[Keys.SHOP_ORG_MODE]?.let { runCatching { ShoppingOrganizationMode.valueOf(it) }.getOrNull() }
          ?: ShoppingOrganizationMode.AISLE_CATEGORY,
      ),
      adaptiveCookingPreferences = AdaptiveCookingPreferences(
        instructionDetailLevel = prefs[Keys.ADAPT_INSTRUCTION_DETAIL]?.let { runCatching { InstructionDetailLevel.valueOf(it) }.getOrNull() }
          ?: InstructionDetailLevel.STANDARD,
        cookingPace = prefs[Keys.ADAPT_COOKING_PACE]?.let { runCatching { CookingPacePreference.valueOf(it) }.getOrNull() }
          ?: CookingPacePreference.BALANCED,
        voiceGuidanceEnabled = prefs[Keys.ADAPT_VOICE_GUIDANCE] ?: false,
        showStepVisualHints = prefs[Keys.ADAPT_VISUAL_HINTS] ?: true,
        keepScreenAwakeInCooking = prefs[Keys.ADAPT_KEEP_SCREEN_AWAKE] ?: true,
        timerSoundEnabled = timerSound,
        timerVibrationEnabled = timerVib,
      ),
      accessibilityPreferences = AccessibilityPreferences(
        textScaleFactor = (prefs[Keys.A11Y_TEXT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.35f),
        highContrastEnabled = prefs[Keys.A11Y_HIGH_CONTRAST] ?: false,
        reducedMotionEnabled = prefs[Keys.A11Y_REDUCED_MOTION] ?: false,
        largerTouchTargetsEnabled = prefs[Keys.A11Y_LARGER_TARGETS] ?: false,
        enhancedFocusIndicators = prefs[Keys.A11Y_FOCUS_INDICATORS] ?: false,
        colorIndependentSafetyBadges = prefs[Keys.A11Y_COLOR_INDEPENDENT] ?: true,
        screenReaderContextHintsEnabled = prefs[Keys.A11Y_SCREEN_READER_HINTS] ?: true,
      ),
      unifiedNotificationPreferences = UnifiedNotificationPreferences(
        expiryRemindersEnabled = invNotif.expiryAlertsEnabled,
        lowStockRemindersEnabled = invNotif.lowStockAlertsEnabled,
        mealPrepRemindersEnabled = prefs[Keys.UNOTIF_MEAL_PREP] ?: true,
        calendarTaskRemindersEnabled = prefs[Keys.UNOTIF_CALENDAR] ?: true,
        shoppingListRemindersEnabled = prefs[Keys.UNOTIF_SHOPPING] ?: true,
        householdUpdatesEnabled = hhNotif.invitationsEnabled || hhNotif.taskAssignmentsEnabled || hhNotif.shoppingUpdatesEnabled,
        recipeSuggestionAlertsEnabled = prefs[Keys.UNOTIF_RECIPE_SUGGESTIONS] ?: false,
        kitchenInsightAlertsEnabled = prefs[Keys.UNOTIF_INSIGHTS] ?: true,
        priorityFilter = prefs[Keys.UNOTIF_PRIORITY]?.let { runCatching { NotificationPriorityLevel.valueOf(it) }.getOrNull() }
          ?: NotificationPriorityLevel.ALL,
        maxNotificationsPerDay = (prefs[Keys.UNOTIF_MAX_PER_DAY] ?: 8).coerceIn(1, 50),
        quietHoursEnabled = invNotif.quietHoursEnabled,
        quietStartHour = invNotif.quietStartHour,
        quietEndHour = invNotif.quietEndHour,
        snoozedCategoriesUntilMillis = snoozedMap,
        householdMutedIds = prefs[Keys.UNOTIF_MUTED_HOUSEHOLDS] ?: emptySet(),
      ),
      privacyAndLearningSettings = PrivacyAndLearningSettings(
        behavioralLearningEnabled = prefs[Keys.PRIV_BEHAVIORAL_LEARNING] ?: true,
        personalizedRecommendationsEnabled = persEnabled,
        adaptiveHomeOrderingEnabled = prefs[Keys.PRIV_ADAPTIVE_HOME_ORDER] ?: true,
        localOnlyStorageMode = prefs[Keys.PRIV_LOCAL_ONLY] ?: true,
        cloudSyncEnabled = prefs[Keys.PRIV_CLOUD_SYNC] ?: false,
        shareAllergiesWithHousehold = prefs[Keys.PRIV_SHARE_ALLERGIES_HH] ?: false,
        shareFlexiblePreferencesWithHousehold = prefs[Keys.PRIV_SHARE_FLEXIBLE_HH] ?: false,
        conflictStrategy = prefs[Keys.PRIV_CONFLICT_STRATEGY]?.let { runCatching { SyncConflictStrategy.valueOf(it) }.getOrNull() }
          ?: SyncConflictStrategy.PRESERVE_STRICTEST_SAFETY_AND_LATEST,
        autoSyncEnabled = prefs[Keys.SYNC_AUTO_ENABLED] ?: true,
        wifiOnlySync = prefs[Keys.SYNC_WIFI_ONLY] ?: true,
        autoBackupEnabled = prefs[Keys.BACKUP_AUTO_ENABLED] ?: false,
        emailVerified = prefs[Keys.AUTH_EMAIL_VERIFIED] ?: false,
        authMethodName = prefs[Keys.AUTH_METHOD_NAME] ?: if (prefs[Keys.IS_REGISTERED_ACCOUNT] == true) "EMAIL_PASSWORD" else "NONE_GUEST",
        lastCloudSyncAtMillis = prefs[Keys.LAST_CLOUD_SYNC_MS]?.takeIf { it > 0L },
        lastBackupAtMillis = prefs[Keys.LAST_BACKUP_MS]?.takeIf { it > 0L },
      ),
      searchPrivacyPreferences = SearchPrivacyPreferences(
        searchHistoryPaused = prefs[Keys.SEARCH_HISTORY_PAUSED] ?: false,
        voiceSearchHistoryEnabled = prefs[Keys.SEARCH_VOICE_HISTORY] ?: true,
        imageSearchHistoryEnabled = prefs[Keys.SEARCH_IMAGE_HISTORY] ?: false,
        retainSearchImages = prefs[Keys.SEARCH_RETAIN_IMAGES] ?: false,
        commandHistoryEnabled = prefs[Keys.SEARCH_COMMAND_HISTORY] ?: true,
        aiAssistedSearchEnabled = prefs[Keys.SEARCH_AI_ASSISTED] ?: false,
        localOnlySearchMode = prefs[Keys.SEARCH_LOCAL_ONLY] ?: true,
        proactiveSuggestionFrequency = prefs[Keys.SEARCH_SUGGESTION_FREQ]?.let {
          runCatching { ProactiveSuggestionFrequency.valueOf(it) }.getOrNull()
        } ?: ProactiveSuggestionFrequency.BALANCED,
      ),
      dataGovernancePreferences = DataGovernancePreferences(
        consentPolicyVersion = prefs[Keys.GOV_POLICY_VERSION] ?: SecurityGovernanceConstants.CURRENT_POLICY_VERSION,
        cameraVisionProcessingConsent = prefs[Keys.GOV_CAMERA_CONSENT] ?: true,
        voiceInputEnabled = prefs[Keys.GOV_VOICE_INPUT] ?: true,
        aiCloudProcessingConsent = prefs[Keys.GOV_AI_CLOUD_CONSENT] ?: false,
        optionalAnalyticsEnabled = prefs[Keys.GOV_OPTIONAL_ANALYTICS] ?: false,
        hideSensitiveNotificationsOnLockScreen = prefs[Keys.GOV_HIDE_LOCKSCREEN] ?: true,
        tempFileRetentionHours = (prefs[Keys.GOV_TEMP_RETENTION_HOURS] ?: 24).coerceIn(1, 168),
        diagnosticLogRetentionDays = (prefs[Keys.GOV_DIAG_RETENTION_DAYS] ?: 14).coerceIn(1, 90),
        lastTempCleanupAtMillis = prefs[Keys.GOV_LAST_TEMP_CLEANUP_MS]?.takeIf { it > 0L },
      ),
      visualizationPreferences = com.example.core.visualization.VisualizationPreferences(
        modePreference = prefs[Keys.VIS_MODE_PREFERENCE]?.let {
          runCatching { com.example.core.visualization.VisualizationModePreference.valueOf(it) }.getOrNull()
        } ?: com.example.core.visualization.VisualizationModePreference.AUTO,
        qualityTier = prefs[Keys.VIS_QUALITY_TIER]?.let {
          runCatching { com.example.core.visualization.VisualizationQualityTier.valueOf(it) }.getOrNull()
        } ?: com.example.core.visualization.VisualizationQualityTier.AUTO,
        dataConsciousMediaLoading = prefs[Keys.VIS_DATA_CONSCIOUS] ?: false,
        deviceMotionParallaxEnabled = prefs[Keys.VIS_MOTION_PARALLAX] ?: true,
        maxCacheSizeMb = (prefs[Keys.VIS_MAX_CACHE_MB] ?: 64).coerceIn(8, 256),
      ),
      lastModifiedEpochMs = prefs[Keys.PREF_LAST_MODIFIED_MS] ?: 0L,
      preferenceVersion = prefs[Keys.PREF_VERSION] ?: 1L,
    )
  }

  val preferencesFlow: Flow<UserPreferences> = dataStore.data
    .catch { exception ->
      if (exception is IOException) {
        emit(emptyPreferences())
      } else {
        throw exception
      }
    }
    .map(::mapPrefs)

  suspend fun setOnboardingCompleted(completed: Boolean) {
    dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
  }

  suspend fun clearAllPersonalPreferencesKeepSafety(keepSafetyRules: Boolean) {
    updatePreferences { current ->
      UserPreferences(
        onboardingCompleted = current.onboardingCompleted,
        localUserId = current.localUserId,
        allergies = if (keepSafetyRules) current.allergies else emptySet(),
        strictDietaryTags = if (keepSafetyRules) current.strictDietaryTags else emptySet(),
      )
    }
  }

  suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
    dataStore.edit { prefs ->
      val current = mapPrefs(prefs)
      val nextRaw = transform(current)
      // Keep top-level synced mirrors consistent with Phase 10 nested sections
      val syncedLang = nextRaw.languagePreferences.languageCode.takeIf { it != current.languageCode && it != current.languagePreferences.languageCode }
        ?: nextRaw.languageCode.takeIf { it != current.languageCode }
        ?: nextRaw.languagePreferences.languageCode
      val syncedRegion = nextRaw.regionalPreferences.countryCode.takeIf { it != current.regionCode && it != current.regionalPreferences.countryCode }
        ?: nextRaw.regionCode.takeIf { it != current.regionCode }
        ?: nextRaw.regionalPreferences.countryCode
      val syncedMeasure = nextRaw.localizationPreferences.measurementSystem.takeIf { it != current.measurementSystem && it != current.localizationPreferences.measurementSystem }
        ?: nextRaw.measurementSystem.takeIf { it != current.measurementSystem }
        ?: nextRaw.localizationPreferences.measurementSystem
      val syncedCurrency = nextRaw.localizationPreferences.currencySymbol.takeIf { it != current.currencySymbol && it != current.localizationPreferences.currencySymbol }
        ?: nextRaw.currencySymbol.takeIf { it != current.currencySymbol }
        ?: nextRaw.localizationPreferences.currencySymbol
      val syncedPers = nextRaw.privacyAndLearningSettings.personalizedRecommendationsEnabled.takeIf { it != current.personalizationEnabled && it != current.privacyAndLearningSettings.personalizedRecommendationsEnabled }
        ?: nextRaw.personalizationEnabled.takeIf { it != current.personalizationEnabled }
        ?: nextRaw.privacyAndLearningSettings.personalizedRecommendationsEnabled
      val syncedTimerSound = nextRaw.adaptiveCookingPreferences.timerSoundEnabled.takeIf { it != current.timerSoundEnabled && it != current.adaptiveCookingPreferences.timerSoundEnabled }
        ?: nextRaw.timerSoundEnabled
      val syncedTimerVib = nextRaw.adaptiveCookingPreferences.timerVibrationEnabled.takeIf { it != current.timerVibrationEnabled && it != current.adaptiveCookingPreferences.timerVibrationEnabled }
        ?: nextRaw.timerVibrationEnabled
      val nowMs = System.currentTimeMillis()
      val nextVersion = current.preferenceVersion + 1L

      prefs[Keys.ONBOARDING_COMPLETED] = nextRaw.onboardingCompleted
      prefs[Keys.PREFERRED_NAME] = nextRaw.preferredName
      prefs[Keys.LOCAL_USER_ID] = nextRaw.localUserId
      prefs[Keys.ACCOUNT_EMAIL] = nextRaw.accountEmail.orEmpty()
      prefs[Keys.IS_REGISTERED_ACCOUNT] = nextRaw.isRegisteredAccount
      prefs[Keys.ACTIVE_WORKSPACE_ID] = nextRaw.activeWorkspaceId.orEmpty()
      prefs[Keys.ALLERGIES] = nextRaw.allergies.map { it.name }.toSet()
      prefs[Keys.STRICT_DIETARY] = nextRaw.strictDietaryTags.map { it.name }.toSet()
      prefs[Keys.FLEXIBLE_DIETARY] = nextRaw.flexibleDietaryTags.map { it.name }.toSet()
      prefs[Keys.CUSTOM_DIETARY_NOTES] = nextRaw.customDietaryNotes
      prefs[Keys.FAVORITE_CUISINES] = nextRaw.favoriteCuisines
      prefs[Keys.LANGUAGE_CODE] = syncedLang
      prefs[Keys.REGION_CODE] = syncedRegion
      prefs[Keys.CURRENCY_SYMBOL] = syncedCurrency
      prefs[Keys.MEASUREMENT_SYSTEM] = syncedMeasure.name
      prefs[Keys.PERSONALIZATION_ENABLED] = syncedPers
      prefs[Keys.RETAIN_SCANNER_IMAGES] = nextRaw.retainScannerImages
      prefs[Keys.TIMER_SOUND] = syncedTimerSound
      prefs[Keys.TIMER_VIBRATION] = syncedTimerVib

      val invExpiry = nextRaw.unifiedNotificationPreferences.expiryRemindersEnabled.takeIf {
        it != current.unifiedNotificationPreferences.expiryRemindersEnabled
      } ?: nextRaw.inventoryNotificationPreferences.expiryAlertsEnabled
      val invLow = nextRaw.unifiedNotificationPreferences.lowStockRemindersEnabled.takeIf {
        it != current.unifiedNotificationPreferences.lowStockRemindersEnabled
      } ?: nextRaw.inventoryNotificationPreferences.lowStockAlertsEnabled
      val quietEnabled = nextRaw.unifiedNotificationPreferences.quietHoursEnabled.takeIf {
        it != current.unifiedNotificationPreferences.quietHoursEnabled
      } ?: nextRaw.inventoryNotificationPreferences.quietHoursEnabled
      val quietStart = nextRaw.unifiedNotificationPreferences.quietStartHour.takeIf {
        it != current.unifiedNotificationPreferences.quietStartHour
      } ?: nextRaw.inventoryNotificationPreferences.quietStartHour
      val quietEnd = nextRaw.unifiedNotificationPreferences.quietEndHour.takeIf {
        it != current.unifiedNotificationPreferences.quietEndHour
      } ?: nextRaw.inventoryNotificationPreferences.quietEndHour

      prefs[Keys.INV_EXPIRY_ALERTS] = invExpiry
      prefs[Keys.INV_LOW_STOCK_ALERTS] = invLow
      prefs[Keys.INV_OPENED_ALERTS] = nextRaw.inventoryNotificationPreferences.openedPackageAlertsEnabled
      prefs[Keys.INV_QUIET_HOURS] = quietEnabled
      prefs[Keys.INV_QUIET_START] = quietStart
      prefs[Keys.INV_QUIET_END] = quietEnd
      prefs[Keys.INV_ALERT_DAYS] = nextRaw.inventoryNotificationPreferences.alertDaysBeforeExpiry
      prefs[Keys.INV_STORAGE_REVIEW_ALERTS] = nextRaw.inventoryNotificationPreferences.storageReviewAlertsEnabled
      prefs[Keys.INV_LEFTOVER_ALERTS] = nextRaw.inventoryNotificationPreferences.leftoverAlertsEnabled

      prefs[Keys.HH_NOTIF_INVITES] = nextRaw.householdNotificationPrefs.invitationsEnabled
      prefs[Keys.HH_NOTIF_TASKS] = nextRaw.householdNotificationPrefs.taskAssignmentsEnabled
      prefs[Keys.HH_NOTIF_DEADLINES] = nextRaw.householdNotificationPrefs.taskDeadlinesEnabled
      prefs[Keys.HH_NOTIF_SHOPPING] = nextRaw.householdNotificationPrefs.shoppingUpdatesEnabled
      prefs[Keys.HH_NOTIF_PURCHASE] = nextRaw.householdNotificationPrefs.purchaseCompletedEnabled
      prefs[Keys.HH_NOTIF_INV] = nextRaw.householdNotificationPrefs.inventoryChangesEnabled
      prefs[Keys.HH_NOTIF_FRESH] = nextRaw.householdNotificationPrefs.freshnessAlertsEnabled
      prefs[Keys.HH_NOTIF_MEAL] = nextRaw.householdNotificationPrefs.mealRemindersEnabled
      prefs[Keys.HH_NOTIF_QUIET] = nextRaw.householdNotificationPrefs.quietHoursEnabled
      prefs[Keys.HH_NOTIF_QSTART] = nextRaw.householdNotificationPrefs.quietStartHour
      prefs[Keys.HH_NOTIF_QEND] = nextRaw.householdNotificationPrefs.quietEndHour
      prefs[Keys.HH_NOTIF_FREQ] = nextRaw.householdNotificationPrefs.frequency.name

      prefs[Keys.COOK_PREF_ENABLED] = nextRaw.cookingPreferences.enabled
      prefs[Keys.COOK_SKILL_LEVEL] = nextRaw.cookingPreferences.skillLevel.name
      prefs[Keys.COOK_MEAL_TYPES] = nextRaw.cookingPreferences.preferredMealTypes.map { it.name }.toSet()
      prefs[Keys.COOK_MAX_DURATION] = nextRaw.cookingPreferences.maxPreferredDurationMinutes ?: 0
      prefs[Keys.COOK_DIFFICULTIES] = nextRaw.cookingPreferences.preferredDifficulties.map { it.name }.toSet()
      prefs[Keys.COOK_PREF_INGREDIENTS] = nextRaw.cookingPreferences.preferredIngredients
      prefs[Keys.COOK_DISLIKED_INGREDIENTS] = nextRaw.cookingPreferences.dislikedIngredients
      prefs[Keys.COOK_EQUIPMENT] = nextRaw.cookingPreferences.availableEquipment
      prefs[Keys.COOK_SERVING_SIZE] = nextRaw.cookingPreferences.preferredServingSize
      prefs[Keys.COOK_WEEKLY_MEALS] = nextRaw.cookingPreferences.weeklyMealsPerWeek
      prefs[Keys.COOK_MEAL_PREP_HABIT] = nextRaw.cookingPreferences.mealPrepHabitEnabled
      prefs[Keys.COOK_RECIPE_STYLES] = nextRaw.cookingPreferences.preferredRecipeStyles

      prefs[Keys.LANG_MANUAL_OVERRIDE] = nextRaw.languagePreferences.manualOverrideEnabled
      prefs[Keys.LANG_PRESERVE_TERMS] = nextRaw.languagePreferences.preserveOriginalCulinaryTerms
      prefs[Keys.LANG_AUTO_TRANSLATE] = nextRaw.languagePreferences.autoTranslateRecipes
      prefs[Keys.REG_DISPLAY_NAME] = nextRaw.regionalPreferences.regionDisplayName
      prefs[Keys.REG_CUISINES] = nextRaw.regionalPreferences.regionalCuisineInterest
      prefs[Keys.REG_SEASONAL_ENABLED] = nextRaw.regionalPreferences.seasonalAwarenessEnabled
      prefs[Keys.LOC_TEMP_UNIT] = nextRaw.localizationPreferences.temperatureUnit.name
      prefs[Keys.LOC_TIME_FORMAT] = nextRaw.localizationPreferences.timeFormat.name
      prefs[Keys.LOC_DATE_FORMAT] = nextRaw.localizationPreferences.dateFormat.name
      prefs[Keys.LOC_CURRENCY_CODE] = nextRaw.localizationPreferences.currencyCode
      prefs[Keys.LOC_SHOW_ORIGINAL_UNITS] = nextRaw.localizationPreferences.showOriginalRecipeUnitsAlongside

      prefs[Keys.SHOP_STORES] = nextRaw.shoppingPreferences.preferredStores.toSet()
      prefs[Keys.SHOP_WEEKLY_BUDGET] = nextRaw.shoppingPreferences.optionalWeeklyBudget ?: 0.0
      prefs[Keys.SHOP_MONTHLY_BUDGET] = nextRaw.shoppingPreferences.optionalMonthlyBudget ?: 0.0
      prefs[Keys.SHOP_BRANDS] = nextRaw.shoppingPreferences.preferredBrands.toSet()
      prefs[Keys.SHOP_EXCLUDED] = nextRaw.shoppingPreferences.excludedProducts.toSet()
      prefs[Keys.SHOP_PACKAGE_SIZE] = nextRaw.shoppingPreferences.packageSizePreference.name
      prefs[Keys.SHOP_PREFER_ORGANIC] = nextRaw.shoppingPreferences.preferOrganicWhenAvailable
      prefs[Keys.SHOP_ORG_MODE] = nextRaw.shoppingPreferences.listOrganizationMode.name

      prefs[Keys.ADAPT_INSTRUCTION_DETAIL] = nextRaw.adaptiveCookingPreferences.instructionDetailLevel.name
      prefs[Keys.ADAPT_COOKING_PACE] = nextRaw.adaptiveCookingPreferences.cookingPace.name
      prefs[Keys.ADAPT_VOICE_GUIDANCE] = nextRaw.adaptiveCookingPreferences.voiceGuidanceEnabled
      prefs[Keys.ADAPT_VISUAL_HINTS] = nextRaw.adaptiveCookingPreferences.showStepVisualHints
      prefs[Keys.ADAPT_KEEP_SCREEN_AWAKE] = nextRaw.adaptiveCookingPreferences.keepScreenAwakeInCooking

      prefs[Keys.A11Y_TEXT_SCALE] = nextRaw.accessibilityPreferences.textScaleFactor
      prefs[Keys.A11Y_HIGH_CONTRAST] = nextRaw.accessibilityPreferences.highContrastEnabled
      prefs[Keys.A11Y_REDUCED_MOTION] = nextRaw.accessibilityPreferences.reducedMotionEnabled
      prefs[Keys.A11Y_LARGER_TARGETS] = nextRaw.accessibilityPreferences.largerTouchTargetsEnabled
      prefs[Keys.A11Y_FOCUS_INDICATORS] = nextRaw.accessibilityPreferences.enhancedFocusIndicators
      prefs[Keys.A11Y_COLOR_INDEPENDENT] = nextRaw.accessibilityPreferences.colorIndependentSafetyBadges
      prefs[Keys.A11Y_SCREEN_READER_HINTS] = nextRaw.accessibilityPreferences.screenReaderContextHintsEnabled

      prefs[Keys.UNOTIF_MEAL_PREP] = nextRaw.unifiedNotificationPreferences.mealPrepRemindersEnabled
      prefs[Keys.UNOTIF_CALENDAR] = nextRaw.unifiedNotificationPreferences.calendarTaskRemindersEnabled
      prefs[Keys.UNOTIF_SHOPPING] = nextRaw.unifiedNotificationPreferences.shoppingListRemindersEnabled
      prefs[Keys.UNOTIF_RECIPE_SUGGESTIONS] = nextRaw.unifiedNotificationPreferences.recipeSuggestionAlertsEnabled
      prefs[Keys.UNOTIF_INSIGHTS] = nextRaw.unifiedNotificationPreferences.kitchenInsightAlertsEnabled
      prefs[Keys.UNOTIF_PRIORITY] = nextRaw.unifiedNotificationPreferences.priorityFilter.name
      prefs[Keys.UNOTIF_MAX_PER_DAY] = nextRaw.unifiedNotificationPreferences.maxNotificationsPerDay
      prefs[Keys.UNOTIF_MUTED_HOUSEHOLDS] = nextRaw.unifiedNotificationPreferences.householdMutedIds
      prefs[Keys.UNOTIF_SNOOZED] = nextRaw.unifiedNotificationPreferences.snoozedCategoriesUntilMillis
        .entries.map { "${it.key}=${it.value}" }.toSet()

      prefs[Keys.PRIV_BEHAVIORAL_LEARNING] = nextRaw.privacyAndLearningSettings.behavioralLearningEnabled
      prefs[Keys.PRIV_ADAPTIVE_HOME_ORDER] = nextRaw.privacyAndLearningSettings.adaptiveHomeOrderingEnabled
      prefs[Keys.PRIV_LOCAL_ONLY] = nextRaw.privacyAndLearningSettings.localOnlyStorageMode
      prefs[Keys.PRIV_CLOUD_SYNC] = nextRaw.privacyAndLearningSettings.cloudSyncEnabled
      prefs[Keys.PRIV_SHARE_ALLERGIES_HH] = nextRaw.privacyAndLearningSettings.shareAllergiesWithHousehold
      prefs[Keys.PRIV_SHARE_FLEXIBLE_HH] = nextRaw.privacyAndLearningSettings.shareFlexiblePreferencesWithHousehold
      prefs[Keys.PRIV_CONFLICT_STRATEGY] = nextRaw.privacyAndLearningSettings.conflictStrategy.name
      prefs[Keys.SYNC_AUTO_ENABLED] = nextRaw.privacyAndLearningSettings.autoSyncEnabled
      prefs[Keys.SYNC_WIFI_ONLY] = nextRaw.privacyAndLearningSettings.wifiOnlySync
      prefs[Keys.BACKUP_AUTO_ENABLED] = nextRaw.privacyAndLearningSettings.autoBackupEnabled
      prefs[Keys.AUTH_EMAIL_VERIFIED] = nextRaw.privacyAndLearningSettings.emailVerified
      prefs[Keys.AUTH_METHOD_NAME] = nextRaw.privacyAndLearningSettings.authMethodName
      prefs[Keys.LAST_CLOUD_SYNC_MS] = nextRaw.privacyAndLearningSettings.lastCloudSyncAtMillis ?: 0L
      prefs[Keys.LAST_BACKUP_MS] = nextRaw.privacyAndLearningSettings.lastBackupAtMillis ?: 0L
      prefs[Keys.SEARCH_HISTORY_PAUSED] = nextRaw.searchPrivacyPreferences.searchHistoryPaused
      prefs[Keys.SEARCH_VOICE_HISTORY] = nextRaw.searchPrivacyPreferences.voiceSearchHistoryEnabled
      prefs[Keys.SEARCH_IMAGE_HISTORY] = nextRaw.searchPrivacyPreferences.imageSearchHistoryEnabled
      prefs[Keys.SEARCH_RETAIN_IMAGES] = nextRaw.searchPrivacyPreferences.retainSearchImages
      prefs[Keys.SEARCH_COMMAND_HISTORY] = nextRaw.searchPrivacyPreferences.commandHistoryEnabled
      prefs[Keys.SEARCH_AI_ASSISTED] = nextRaw.searchPrivacyPreferences.aiAssistedSearchEnabled
      prefs[Keys.SEARCH_LOCAL_ONLY] = nextRaw.searchPrivacyPreferences.localOnlySearchMode
      prefs[Keys.SEARCH_SUGGESTION_FREQ] = nextRaw.searchPrivacyPreferences.proactiveSuggestionFrequency.name
      prefs[Keys.GOV_POLICY_VERSION] = nextRaw.dataGovernancePreferences.consentPolicyVersion
      prefs[Keys.GOV_CAMERA_CONSENT] = nextRaw.dataGovernancePreferences.cameraVisionProcessingConsent
      prefs[Keys.GOV_VOICE_INPUT] = nextRaw.dataGovernancePreferences.voiceInputEnabled
      prefs[Keys.GOV_AI_CLOUD_CONSENT] = nextRaw.dataGovernancePreferences.aiCloudProcessingConsent
      prefs[Keys.GOV_OPTIONAL_ANALYTICS] = nextRaw.dataGovernancePreferences.optionalAnalyticsEnabled
      prefs[Keys.GOV_HIDE_LOCKSCREEN] = nextRaw.dataGovernancePreferences.hideSensitiveNotificationsOnLockScreen
      prefs[Keys.GOV_TEMP_RETENTION_HOURS] = nextRaw.dataGovernancePreferences.tempFileRetentionHours
      prefs[Keys.GOV_DIAG_RETENTION_DAYS] = nextRaw.dataGovernancePreferences.diagnosticLogRetentionDays
      prefs[Keys.GOV_LAST_TEMP_CLEANUP_MS] = nextRaw.dataGovernancePreferences.lastTempCleanupAtMillis ?: 0L
      prefs[Keys.VIS_MODE_PREFERENCE] = nextRaw.visualizationPreferences.modePreference.name
      prefs[Keys.VIS_QUALITY_TIER] = nextRaw.visualizationPreferences.qualityTier.name
      prefs[Keys.VIS_DATA_CONSCIOUS] = nextRaw.visualizationPreferences.dataConsciousMediaLoading
      prefs[Keys.VIS_MOTION_PARALLAX] = nextRaw.visualizationPreferences.deviceMotionParallaxEnabled
      prefs[Keys.VIS_MAX_CACHE_MB] = nextRaw.visualizationPreferences.maxCacheSizeMb
      prefs[Keys.PREF_LAST_MODIFIED_MS] = nowMs
      prefs[Keys.PREF_VERSION] = nextVersion
    }
  }
}
