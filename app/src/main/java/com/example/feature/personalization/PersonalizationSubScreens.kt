package com.example.feature.personalization

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.intelligence.GlobalLanguageEngine
import com.example.core.intelligence.MeasurementLocalizationEngine
import com.example.core.intelligence.RegionalCookingIntelligence
import com.example.core.model.AllergyOption
import com.example.core.model.CookingPacePreference
import com.example.core.model.CookingSkillLevel
import com.example.core.model.DateFormatPreference
import com.example.core.model.DietaryTag
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.MealType
import com.example.core.model.MeasurementSystem
import com.example.core.model.NotificationPriorityLevel
import com.example.core.model.PackageSizePreference
import com.example.core.model.RecipeDifficulty
import com.example.core.model.ShoppingOrganizationMode
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimeFormatPreference
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookingPreferencesScreen(
  viewModel: PersonalizationViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val prefs = state.preferences
  val cook = prefs.cookingPreferences
  val adapt = prefs.adaptiveCookingPreferences
  val shop = prefs.shoppingPreferences

  var preferredIngInput by remember { mutableStateOf("") }
  var dislikedIngInput by remember { mutableStateOf("") }
  var customDietInput by remember { mutableStateOf("") }
  var storeInput by remember { mutableStateOf("") }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = { Text("Cooking, Diet & Shopping") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Strict Safety vs Flexible Diets
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Allergies (Highest Priority)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllergyOption.entries.forEach { a ->
                  FilterChip(
                    selected = a in prefs.allergies,
                    onClick = { viewModel.toggleAllergy(a) },
                    label = { Text(a.label) },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryWarningContainer,
                      selectedLabelColor = ZestoryWarning,
                    ),
                  )
                }
              }
              Text("Strict Dietary Requirements", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                  DietaryTag.VEGETARIAN,
                  DietaryTag.VEGAN,
                  DietaryTag.PESCATARIAN,
                  DietaryTag.GLUTEN_FREE,
                  DietaryTag.DAIRY_FREE,
                  DietaryTag.HALAL,
                  DietaryTag.KETO,
                ).forEach { tag ->
                  FilterChip(
                    selected = tag in prefs.strictDietaryTags,
                    onClick = { viewModel.toggleStrictDietary(tag) },
                    label = { Text(tag.label) },
                  )
                }
              }
              Text("Flexible Preferences", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DietaryTag.HEALTHY, DietaryTag.QUICK, DietaryTag.VEGETARIAN, DietaryTag.KETO).forEach { tag ->
                  FilterChip(
                    selected = tag in prefs.flexibleDietaryTags,
                    onClick = { viewModel.toggleFlexibleDietary(tag) },
                    label = { Text(tag.label) },
                  )
                }
              }
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                  value = customDietInput,
                  onValueChange = { customDietInput = it },
                  label = { Text("Custom dietary note (e.g. Low sodium)") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                Button(
                  onClick = {
                    viewModel.addCustomDietaryNote(customDietInput)
                    customDietInput = ""
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                ) { Text("Add") }
              }
              if (prefs.customDietaryNotes.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  prefs.customDietaryNotes.forEach { note ->
                    FilterChip(
                      selected = true,
                      onClick = { viewModel.removeCustomDietaryNote(note) },
                      label = { Text("$note ×") },
                    )
                  }
                }
              }
            }
          }
        }

        // Cooking Profile & Instruction Mode
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              ToggleSettingRow(
                title = "Use Cooking Preferences",
                subtitle = "Disable anytime to browse neutral recipe rankings",
                checked = cook.enabled,
                onCheckedChange = { viewModel.setCookingPrefsEnabled(it) },
                testTag = "cook_pref_enabled_switch",
              )
              Text("Skill Level", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CookingSkillLevel.entries.forEach { level ->
                  FilterChip(
                    selected = cook.skillLevel == level,
                    onClick = { viewModel.setCookingSkillLevel(level) },
                    label = { Text(level.label) },
                  )
                }
              }
              Text("Guided Cooking Instruction Detail", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InstructionDetailLevel.entries.forEach { detail ->
                  FilterChip(
                    selected = adapt.instructionDetailLevel == detail,
                    onClick = { viewModel.updateAdaptiveCooking { it.copy(instructionDetailLevel = detail) } },
                    label = { Text(detail.label) },
                  )
                }
              }
              Text("Favorite Cuisines", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Italian", "Mediterranean", "Asian", "Mexican", "Indian", "American", "French", "Middle Eastern").forEach { c ->
                  FilterChip(
                    selected = c in prefs.favoriteCuisines,
                    onClick = { viewModel.toggleFavoriteCuisine(c) },
                    label = { Text(c) },
                  )
                }
              }
              Text("Max Preferred Cooking Duration", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "Any", 15 to "≤ 15m", 25 to "≤ 25m", 40 to "≤ 40m", 60 to "≤ 60m").forEach { (mins, lbl) ->
                  FilterChip(
                    selected = cook.maxPreferredDurationMinutes == mins,
                    onClick = { viewModel.setMaxCookingDuration(mins) },
                    label = { Text(lbl) },
                  )
                }
              }
              Text("Kitchen Equipment", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Skillet", "Pot", "Oven", "Air Fryer", "Blender", "Slow Cooker", "Instant Pot").forEach { eq ->
                  FilterChip(
                    selected = eq in cook.availableEquipment,
                    onClick = { viewModel.toggleEquipment(eq) },
                    label = { Text(eq) },
                  )
                }
              }
              Text("Preferred / Disliked Ingredients", style = MaterialTheme.typography.labelLarge)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                  value = preferredIngInput,
                  onValueChange = { preferredIngInput = it },
                  label = { Text("Like ingredient") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = {
                  viewModel.addPreferredIngredient(preferredIngInput)
                  preferredIngInput = ""
                }) { Text("Like") }
              }
              if (cook.preferredIngredients.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  cook.preferredIngredients.forEach { ing ->
                    FilterChip(
                      selected = true,
                      onClick = { viewModel.removePreferredIngredient(ing) },
                      label = { Text("♥ $ing ×") },
                    )
                  }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                  value = dislikedIngInput,
                  onValueChange = { dislikedIngInput = it },
                  label = { Text("Avoid/dislike ingredient") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = {
                  viewModel.addDislikedIngredient(dislikedIngInput)
                  dislikedIngInput = ""
                }) { Text("Dislike") }
              }
              if (cook.dislikedIngredients.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  cook.dislikedIngredients.forEach { ing ->
                    FilterChip(
                      selected = true,
                      onClick = { viewModel.removeDislikedIngredient(ing) },
                      label = { Text("✕ $ing ×") },
                    )
                  }
                }
              }
              Text("Preferred Meal Types & Difficulty", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MealType.entries.forEach { mt ->
                  FilterChip(
                    selected = mt in cook.preferredMealTypes,
                    onClick = { viewModel.togglePreferredMealType(mt) },
                    label = { Text(mt.label) },
                  )
                }
              }
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecipeDifficulty.entries.forEach { diff ->
                  FilterChip(
                    selected = diff in cook.preferredDifficulties,
                    onClick = { viewModel.togglePreferredDifficulty(diff) },
                    label = { Text(diff.label) },
                  )
                }
              }
              Text("Cooking Pace & Servings (${cook.preferredServingSize} servings)", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CookingPacePreference.entries.forEach { pace ->
                  FilterChip(
                    selected = adapt.cookingPace == pace,
                    onClick = { viewModel.updateAdaptiveCooking { it.copy(cookingPace = pace) } },
                    label = { Text(pace.label) },
                  )
                }
                listOf(1, 2, 4, 6).forEach { s ->
                  FilterChip(
                    selected = cook.preferredServingSize == s,
                    onClick = { viewModel.setPreferredServings(s) },
                    label = { Text("$s srv") },
                  )
                }
              }
              ToggleSettingRow(
                title = "Meal Prep Habit Mode",
                subtitle = "Surface batch-friendly & make-ahead suggestions",
                checked = cook.mealPrepHabitEnabled,
                onCheckedChange = { viewModel.setMealPrepHabit(it) },
              )
            }
          }
        }

        // Shopping Preferences
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Shopping & Budget Preferences", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                  value = storeInput,
                  onValueChange = { storeInput = it },
                  label = { Text("Add preferred store") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = {
                  val clean = storeInput.trim()
                  if (clean.isNotBlank()) {
                    viewModel.updateShoppingPrefs { it.copy(preferredStores = (it.preferredStores + clean).distinct()) }
                    storeInput = ""
                  }
                }) { Text("Add") }
              }
              if (shop.preferredStores.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  shop.preferredStores.forEach { store ->
                    FilterChip(
                      selected = true,
                      onClick = { viewModel.updateShoppingPrefs { it.copy(preferredStores = it.preferredStores - store) } },
                      label = { Text("$store ×") },
                    )
                  }
                }
              }
              Text("List Organization", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShoppingOrganizationMode.entries.forEach { mode ->
                  FilterChip(
                    selected = shop.listOrganizationMode == mode,
                    onClick = { viewModel.updateShoppingPrefs { it.copy(listOrganizationMode = mode) } },
                    label = { Text(mode.label) },
                  )
                }
              }
              Text("Package Size Preference", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PackageSizePreference.entries.forEach { pkg ->
                  FilterChip(
                    selected = shop.packageSizePreference == pkg,
                    onClick = { viewModel.updateShoppingPrefs { it.copy(packageSizePreference = pkg) } },
                    label = { Text(pkg.label) },
                  )
                }
              }
              ToggleSettingRow(
                title = "Prefer Organic When Available",
                subtitle = "Advisory shopping tag only — no fabricated store prices",
                checked = shop.preferOrganicWhenAvailable,
                onCheckedChange = { org -> viewModel.updateShoppingPrefs { it.copy(preferOrganicWhenAvailable = org) } },
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LanguageRegionUnitsScreen(
  viewModel: PersonalizationViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val prefs = state.preferences
  val lang = prefs.languagePreferences
  val reg = prefs.regionalPreferences
  val loc = prefs.localizationPreferences

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Language, Region & Units") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Language Card
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("App & Recipe Language", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Text(
                text = "Suggested from device: ${lang.suggestedDeviceLanguageCode.uppercase()}. Choosing a language never changes your region or unit preferences unexpectedly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GlobalLanguageEngine.supportedLanguages.forEach { sl ->
                  FilterChip(
                    selected = lang.languageCode.equals(sl.code, ignoreCase = true),
                    onClick = { viewModel.selectLanguage(sl.code) },
                    label = { Text("${sl.nativeName} (${sl.code.uppercase()})") },
                    modifier = Modifier.testTag("lang_chip_${sl.code}"),
                  )
                }
              }
              ToggleSettingRow(
                title = "Preserve Original Culinary Terms",
                subtitle = "Shows original ingredient name alongside localized terms",
                checked = lang.preserveOriginalCulinaryTerms,
                onCheckedChange = { viewModel.togglePreserveOriginalTerms(it) },
              )
              ToggleSettingRow(
                title = "Auto-Localize Recipes on Open",
                subtitle = "Uses offline dictionary fallback when live AI translation is offline",
                checked = lang.autoTranslateRecipes,
                onCheckedChange = { viewModel.toggleAutoTranslate(it) },
              )
            }
          }
        }

        // Region & Seasons Card (Manual — Zero GPS)
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Region & Seasonal Produce (No GPS Required)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Text(
                text = "Selected: ${reg.regionDisplayName} (${RegionalCookingIntelligence.currentSeasonLabel(reg.countryCode)})",
                style = MaterialTheme.typography.bodySmall,
                color = ZestoryForestGreen,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RegionalCookingIntelligence.supportedRegions.forEach { rp ->
                  FilterChip(
                    selected = reg.countryCode.equals(rp.countryCode, ignoreCase = true),
                    onClick = { viewModel.selectRegion(rp.countryCode, applyRecommendedUnits = false) },
                    label = { Text("${rp.displayName} (${rp.currencySymbol})") },
                    modifier = Modifier.testTag("region_chip_${rp.countryCode}"),
                  )
                }
              }
              OutlinedButton(
                onClick = { viewModel.selectRegion(reg.countryCode, applyRecommendedUnits = true) },
              ) {
                Text("Apply ${reg.regionDisplayName} Default Units & Currency")
              }
              ToggleSettingRow(
                title = "Seasonal Produce Highlights",
                subtitle = "In-season now: ${state.seasonalProduce.joinToString(", ")}",
                checked = reg.seasonalAwarenessEnabled,
                onCheckedChange = { viewModel.toggleSeasonalAwareness(it) },
              )
            }
          }
        }

        // Measurement, Density Preview, Temp, Time, Date
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Measurements, Temperature & Formats", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MeasurementSystem.entries.forEach { sys ->
                  FilterChip(
                    selected = loc.measurementSystem == sys,
                    onClick = { viewModel.updateLocalization { it.copy(measurementSystem = sys) } },
                    label = { Text(sys.label) },
                    modifier = Modifier.testTag("unit_sys_${sys.name}"),
                  )
                }
              }
              state.densityPreviewSample?.let { sample ->
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
                  Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                      text = "Conversion Preview (1 cup flour): ${sample.formattedConverted}" +
                        if (sample.isApproximate) " (Approx.)" else "",
                      style = MaterialTheme.typography.labelLarge,
                      color = ZestoryForestGreen,
                    )
                    sample.conversionNote?.let { note ->
                      Text(note, style = MaterialTheme.typography.labelSmall)
                    }
                  }
                }
              }
              ToggleSettingRow(
                title = "Show Original Recipe Units Alongside",
                subtitle = "Preserves author's exact quantity next to converted amounts",
                checked = loc.showOriginalRecipeUnitsAlongside,
                onCheckedChange = { show -> viewModel.updateLocalization { it.copy(showOriginalRecipeUnitsAlongside = show) } },
              )
              Text("Oven & Cooking Temperature", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TemperatureUnit.entries.forEach { unit ->
                  FilterChip(
                    selected = loc.temperatureUnit == unit,
                    onClick = { viewModel.updateLocalization { it.copy(temperatureUnit = unit) } },
                    label = { Text(unit.label) },
                  )
                }
              }
              Text("Time & Date Formats", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeFormatPreference.entries.forEach { tf ->
                  FilterChip(
                    selected = loc.timeFormat == tf,
                    onClick = { viewModel.updateLocalization { it.copy(timeFormat = tf) } },
                    label = { Text("${tf.label} (${MeasurementLocalizationEngine.formatTime(18, 30, tf)})") },
                  )
                }
                DateFormatPreference.entries.forEach { df ->
                  FilterChip(
                    selected = loc.dateFormat == df,
                    onClick = { viewModel.updateLocalization { it.copy(dateFormat = df) } },
                    label = { Text(df.label) },
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccessibilitySettingsScreen(
  viewModel: PersonalizationViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val a11y = state.preferences.accessibilityPreferences

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = { Text("Accessibility & Display") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).testTag("a11y_settings_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                text = "Text Size Scale: ${(a11y.textScaleFactor * 100).roundToInt()}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Slider(
                value = a11y.textScaleFactor,
                onValueChange = { scale ->
                  val snapped = (scale * 20).roundToInt() / 20f
                  viewModel.updateAccessibility { it.copy(textScaleFactor = snapped) }
                },
                valueRange = 0.85f..1.35f,
                colors = SliderDefaults.colors(thumbColor = ZestoryForestGreen, activeTrackColor = ZestoryForestGreen),
                modifier = Modifier.testTag("a11y_text_scale_slider"),
              )
              Text(
                text = "Live Preview: Fresh herbs & garlic sauté cleanly without cutting off text.",
                style = MaterialTheme.typography.bodyLarge,
              )
            }
          }
        }

        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              ToggleSettingRow(
                title = "High-Contrast Theme",
                subtitle = "Increases contrast across surfaces, borders, and safety alerts",
                checked = a11y.highContrastEnabled,
                onCheckedChange = { hc -> viewModel.updateAccessibility { it.copy(highContrastEnabled = hc) } },
                testTag = "a11y_high_contrast_switch",
              )
              ToggleSettingRow(
                title = "Reduced Motion",
                subtitle = "Minimizes animated transitions across screens",
                checked = a11y.reducedMotionEnabled,
                onCheckedChange = { rm -> viewModel.updateAccessibility { it.copy(reducedMotionEnabled = rm) } },
                testTag = "a11y_reduced_motion_switch",
              )
              ToggleSettingRow(
                title = "Larger Touch Targets",
                subtitle = "Expands minimum control hit zones to 56dp+",
                checked = a11y.largerTouchTargetsEnabled,
                onCheckedChange = { lt -> viewModel.updateAccessibility { it.copy(largerTouchTargetsEnabled = lt) } },
                testTag = "a11y_larger_targets_switch",
              )
              ToggleSettingRow(
                title = "Color-Independent Safety Badges",
                subtitle = "Always pair allergy/expiry colors with explicit text & icons",
                checked = a11y.colorIndependentSafetyBadges,
                onCheckedChange = { ci -> viewModel.updateAccessibility { it.copy(colorIndependentSafetyBadges = ci) } },
              )
              ToggleSettingRow(
                title = "Screen Reader Detail Hints",
                subtitle = "Adds descriptive announcements for actions and nutrition estimates",
                checked = a11y.screenReaderContextHintsEnabled,
                onCheckedChange = { sr -> viewModel.updateAccessibility { it.copy(screenReaderContextHintsEnabled = sr) } },
              )
            }
          }
        }

        item {
          val vis = state.preferences.visualizationPreferences
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            modifier = Modifier.testTag("visualization_settings_card"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Text("Dish Visualization & Media Quality", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Text(
                text = "Presentation Mode",
                style = MaterialTheme.typography.labelLarge,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.example.core.visualization.VisualizationModePreference.entries.forEach { mode ->
                  FilterChip(
                    selected = vis.modePreference == mode,
                    onClick = { viewModel.updateVisualization { it.copy(modePreference = mode) } },
                    label = { Text(mode.label) },
                    modifier = Modifier.testTag("vis_mode_${mode.name.lowercase()}"),
                  )
                }
              }
              Text(
                text = vis.modePreference.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "Media Quality Tier",
                style = MaterialTheme.typography.labelLarge,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.example.core.visualization.VisualizationQualityTier.entries.forEach { q ->
                  FilterChip(
                    selected = vis.qualityTier == q,
                    onClick = { viewModel.updateVisualization { it.copy(qualityTier = q) } },
                    label = { Text(q.label) },
                    modifier = Modifier.testTag("vis_quality_${q.name.lowercase()}"),
                  )
                }
              }
              ToggleSettingRow(
                title = "Data-Conscious Media Loading",
                subtitle = "Defers large 3D downloads & reduces prefetch resolution on metered mobile data",
                checked = vis.dataConsciousMediaLoading,
                onCheckedChange = { dc -> viewModel.updateVisualization { it.copy(dataConsciousMediaLoading = dc) } },
                testTag = "vis_data_conscious_switch",
              )
              ToggleSettingRow(
                title = "Device Motion Parallax (2.5D)",
                subtitle = if (a11y.reducedMotionEnabled) {
                  "Paused automatically while Reduced Motion is enabled"
                } else {
                  "Subtle tilt response on curated 2.5D dish presentations"
                },
                checked = vis.deviceMotionParallaxEnabled && !a11y.reducedMotionEnabled,
                onCheckedChange = { mp -> viewModel.updateVisualization { it.copy(deviceMotionParallaxEnabled = mp) } },
                testTag = "vis_motion_parallax_switch",
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NotificationCenterScreen(
  viewModel: PersonalizationViewModel,
  onNavigateBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val notifs = state.preferences.unifiedNotificationPreferences

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Notification Controls & Log") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Category Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              ToggleSettingRow("Expiry & Freshness Alerts", "Warn before recorded Use-By dates", notifs.expiryRemindersEnabled, { v ->
                viewModel.updateNotifications { it.copy(expiryRemindersEnabled = v) }
              })
              ToggleSettingRow("Low Stock Reminders", "Notify when minimum pantry levels drop", notifs.lowStockRemindersEnabled, { v ->
                viewModel.updateNotifications { it.copy(lowStockRemindersEnabled = v) }
              })
              ToggleSettingRow("Meal Prep & Calendar Reminders", "Scheduled meals and prep sessions", notifs.mealPrepRemindersEnabled, { v ->
                viewModel.updateNotifications { it.copy(mealPrepRemindersEnabled = v, calendarTaskRemindersEnabled = v) }
              })
              ToggleSettingRow("Shopping List Reminders", "Pending grocery items for active plans", notifs.shoppingListRemindersEnabled, { v ->
                viewModel.updateNotifications { it.copy(shoppingListRemindersEnabled = v) }
              })
              ToggleSettingRow("Household Collaboration Alerts", "Invites, assignments, shared updates", notifs.householdUpdatesEnabled, { v ->
                viewModel.updateNotifications { it.copy(householdUpdatesEnabled = v) }
              })
              ToggleSettingRow("Daily Quiet Hours (${notifs.quietStartHour}:00–${notifs.quietEndHour}:00)", "Suppress non-urgent notifications overnight", notifs.quietHoursEnabled, { v ->
                viewModel.updateNotifications { it.copy(quietHoursEnabled = v) }
              }, testTag = "notif_quiet_hours_switch")

              Text("Minimum Priority Level", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NotificationPriorityLevel.entries.forEach { lvl ->
                  FilterChip(
                    selected = notifs.priorityFilter == lvl,
                    onClick = { viewModel.updateNotifications { it.copy(priorityFilter = lvl) } },
                    label = { Text(lvl.label) },
                  )
                }
              }
              Text("Quick Snooze 24h", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("SHOPPING", "RECIPE_SUGGESTION", "HOUSEHOLD").forEach { cat ->
                  OutlinedButton(onClick = { viewModel.snoozeNotificationCategory(cat, 24) }) {
                    Text("Snooze $cat")
                  }
                }
              }
              if (state.households.isNotEmpty()) {
                Text("Per-Household Mutes", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  state.households.forEach { hh ->
                    val muted = hh.id in notifs.householdMutedIds
                    FilterChip(
                      selected = muted,
                      onClick = { viewModel.toggleHouseholdMute(hh.id) },
                      label = { Text("${hh.name}: ${if (muted) "Muted" else "Active"}") },
                    )
                  }
                }
              }
              Button(
                onClick = { viewModel.testNotificationDispatch("SHOPPING", NotificationPriorityLevel.IMPORTANT_AND_URGENT) },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().testTag("notif_test_dispatch_button"),
              ) {
                Text("Test Dispatch Rules Now")
              }
            }
          }
        }

        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Notification Evaluation History (${state.notificationHistory.size})", style = MaterialTheme.typography.titleSmall)
            if (state.notificationHistory.isNotEmpty()) {
              TextButton(onClick = { viewModel.clearNotificationHistory() }) { Text("Clear") }
            }
          }
        }
        items(state.notificationHistory, key = { it.id }) { entry ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (entry.wasSuppressedBySettings) ZestoryWarningContainer.copy(alpha = 0.65f) else ZestoryLeafGreenContainer.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp)) {
              Text(entry.title, style = MaterialTheme.typography.labelLarge)
              Text(
                text = if (entry.wasSuppressedBySettings) "Suppressed: ${entry.suppressionReason}" else "Delivered (${entry.category})",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }
      }
    }
  }
}
