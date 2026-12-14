package com.example.feature.recipedetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.AiValidationEngine
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.ai.validation.RecipeEditRequest
import com.example.core.ai.validation.RecipeVersionEntry
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.SubstitutionRequest
import com.example.core.ai.validation.TranslatedRecipeResult
import com.example.core.ai.validation.VisualGuidanceResult
import com.example.core.data.DiscoveryRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ScannerSessionRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.intelligence.GlobalLanguageEngine
import com.example.core.intelligence.MeasurementLocalizationEngine
import com.example.core.intelligence.RegionalCookingIntelligence
import com.example.core.intelligence.TrendingAndRegionalDiscoveryEngine
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.ProposedBatchDeduction
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.inventory.RecipeInventoryCheck
import com.example.core.model.BehavioralSignalType
import com.example.core.model.ConvertedMeasurement
import com.example.core.model.DiscoveryFeedbackType
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealSlotType
import com.example.core.model.MeasurementSystem
import com.example.core.model.Recipe
import com.example.core.model.RecipeCollection
import com.example.core.model.RecipeIngredient
import com.example.core.model.TemperatureUnit
import com.example.core.network.IngredientIdentityResolver
import com.example.core.network.RecipeIntelligenceProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

data class RecipeDetailUiState(
  val recipe: Recipe? = null,
  val isSaved: Boolean = false,
  val servings: Int = 2,
  val availableIngredients: List<RecipeIngredient> = emptyList(),
  val missingIngredients: List<RecipeIngredient> = emptyList(),
  val checkedPrepIds: Set<String> = emptySet(),
  val manualQuantityOverrides: Map<String, String> = emptyMap(),
  val allergyWarnings: List<String> = emptyList(),
  val nutritionAnalysis: NutritionAnalysisResult? = null,
  val statusMessage: String? = null,
  val aiOperatingMode: AiOperatingMode = AiOperatingMode.UNCONFIGURED,
  val aiToolStatus: String? = null,
  val substitutions: List<SubstitutionOption> = emptyList(),
  val substitutionTarget: RecipeIngredient? = null,
  val versionHistory: List<RecipeVersionEntry> = emptyList(),
  val activeTranslation: TranslatedRecipeResult? = null,
  val visualGuidance: VisualGuidanceResult? = null,
  val inventoryChecksByIngredientId: Map<String, RecipeInventoryCheck> = emptyMap(),
  val showPostCookPreview: Boolean = false,
  val proposedDeductions: List<ProposedBatchDeduction> = emptyList(),
  val convertedMeasurementsByIngredientId: Map<String, ConvertedMeasurement> = emptyMap(),
  val localizedIngredientNamesById: Map<String, String> = emptyMap(),
  val instructionDetailLevel: InstructionDetailLevel = InstructionDetailLevel.STANDARD,
  val temperatureUnit: TemperatureUnit = TemperatureUnit.FAHRENHEIT,
  val showOriginalUnits: Boolean = false,
  val activeLanguageCode: String = "en",
  val collections: List<RecipeCollection> = emptyList(),
  val similarRecipes: List<Recipe> = emptyList(),
  val scalingReport: com.example.core.model.ServingScalingReport? = null,
  val validationBreakdown: com.example.core.model.RecipeValidationBreakdown? = null,
  val visualVariants: List<com.example.core.model.RecipeVisualAsset> = emptyList(),
  val threeDCapability: com.example.core.model.ThreeDPreviewCapability? = null,
)

object RecipeQuantityFormatter {
  fun formatScaledQuantity(
    baseQuantity: Double?,
    baseServings: Int,
    targetServings: Int,
    unit: String,
  ): String {
    if (baseQuantity == null) return unit
    val scaled = baseQuantity * (targetServings.toDouble() / baseServings.coerceAtLeast(1))
    val formattedNumber = formatFraction(scaled)
    return if (unit.isBlank()) formattedNumber else "$formattedNumber $unit"
  }

  fun formatFraction(value: Double): String {
    if (value <= 0.0) return "0"
    val whole = floor(value).toInt()
    val frac = value - whole
    val fractions = listOf(
      0.0 to "",
      0.25 to "¼",
      1.0 / 3.0 to "⅓",
      0.5 to "½",
      2.0 / 3.0 to "⅔",
      0.75 to "¾",
      1.0 to "WHOLE_UP",
    )
    val nearest = fractions.minByOrNull { abs(frac - it.first) }
    if (nearest != null && abs(frac - nearest.first) <= 0.08) {
      return when (nearest.second) {
        "" -> whole.toString()
        "WHOLE_UP" -> (whole + 1).toString()
        else -> if (whole == 0) nearest.second else "$whole${nearest.second}"
      }
    }
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
  }
}

class RecipeDetailViewModel(
  private val recipeId: String,
  private val recipeRepository: RecipeRepository,
  private val scannerSessionRepository: ScannerSessionRepository,
  private val shoppingRepository: ShoppingRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val recipeIntelligenceProvider: RecipeIntelligenceProvider,
  private val aiGateway: AiGateway = ZestoryAiModule.createDefaultGateway(AiProviderRegistry()),
  private val inventoryRepository: InventoryRepository? = null,
  private val planningRepository: PlanningRepository? = null,
  private val personalizationRepository: PersonalizationRepository? = null,
  private val discoveryRepository: DiscoveryRepository? = null,
  private val culinaryStudioRepository: com.example.core.data.CulinaryStudioRepository? = null,
) : ViewModel() {

  private val initialRecipe: Recipe? = recipeRepository.getRecipeById(recipeId)
  private val _workingRecipe = MutableStateFlow(initialRecipe)
  private val _servings = MutableStateFlow(initialRecipe?.defaultServings ?: 2)
  private val _checkedPrep = MutableStateFlow<Set<String>>(emptySet())
  private val _overrides = MutableStateFlow<Map<String, String>>(emptyMap())
  private val _statusMessage = MutableStateFlow<String?>(null)
  private val _aiExtras = MutableStateFlow(AiToolsExtras())
  private val _showPostCookPreview = MutableStateFlow(false)
  private val _proposedDeductions = MutableStateFlow<List<ProposedBatchDeduction>>(emptyList())

  init {
    if (initialRecipe != null) {
      _aiExtras.value = AiToolsExtras(
        versionHistory = listOf(
          RecipeVersionEntry(
            versionNumber = 1,
            recipe = initialRecipe,
            changeSummary = "Original version",
            modifiedFields = listOf("initial"),
          ),
        ),
      )
      viewModelScope.launch {
        recipeRepository.recordViewed(initialRecipe.id)
        val prefs = userPreferencesRepository.preferences.first()
        personalizationRepository?.recordBehavioralSignal(
          signalType = BehavioralSignalType.RECIPE_VIEWED,
          targetKey = initialRecipe.id,
          targetLabel = initialRecipe.title,
          cuisine = initialRecipe.cuisine,
          mealType = initialRecipe.mealType,
          durationMinutes = initialRecipe.totalMinutes,
          privacySettings = prefs.privacyAndLearningSettings,
        )
      }
    }
  }

  private val inventoryFlow = inventoryRepository?.items ?: flowOf(emptyList())

  val uiState: StateFlow<RecipeDetailUiState> = combine(
    _workingRecipe,
    combine(recipeRepository.observeIsSaved(recipeId), recipeRepository.collections) { saved, cols -> saved to cols },
    combine(scannerSessionRepository.ingredients, inventoryFlow) { sc, inv -> sc to inv },
    userPreferencesRepository.preferences,
    combine(
      _servings,
      _checkedPrep,
      _overrides,
      _statusMessage,
      combine(_aiExtras, _showPostCookPreview, _proposedDeductions) { ai, showDed, deds -> Triple(ai, showDed, deds) },
    ) { s, p, o, m, triple ->
      UiExtrasTuple(s, p, o, m, triple.first, triple.second, triple.third)
    },
  ) { baseRecipe, savedPair, scAndInv, prefs, extra ->
    val saved = savedPair.first
    val collections = savedPair.second
    val scanned = scAndInv.first
    val inv = scAndInv.second
    val translated = extra.ai.activeTranslation
    val effectiveRecipe = if (baseRecipe != null && translated != null) {
      baseRecipe.copy(
        title = translated.translatedTitle,
        subtitle = translated.translatedSubtitle,
        ingredients = translated.translatedIngredients,
        steps = translated.translatedSteps,
      )
    } else baseRecipe

    val checks = effectiveRecipe?.let {
      InventoryRecipeBridge.compareRecipeAgainstInventory(it, inv, extra.servings)
    }.orEmpty()
    val checksMap = checks.associateBy { it.ingredient.id }

    val scannedKeys = scanned.filter { it.isSelected }.flatMap {
      com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(
        it.normalizedKey.ifBlank { it.displayName },
      ) + com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(it.displayName)
    }.toSet()
    val isIngredientAvailable: (RecipeIngredient) -> Boolean = { ing ->
      val ingExpanded = com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(ing.normalizedKey) +
        com.example.core.intelligence.LocalRecipeSearchEngine.expandTermWithSynonyms(ing.name)
      val inScan = ingExpanded.any { it in scannedKeys }
      val checkMatch = checksMap[ing.id]?.matchStatus
      inScan || checkMatch == RecipeIngredientStockMatch.AVAILABLE_SUFFICIENT || checkMatch == RecipeIngredientStockMatch.AVAILABLE_UNKNOWN_OR_PARTIAL
    }
    val available = effectiveRecipe?.ingredients?.filter(isIngredientAvailable).orEmpty()
    val missing = effectiveRecipe?.ingredients?.filterNot(isIngredientAvailable).orEmpty()
    val warnings = effectiveRecipe?.let { IngredientIdentityResolver.detectAllergyConflicts(it, prefs.allergies) }.orEmpty()
    val nutrition = effectiveRecipe?.let {
      com.example.core.ai.engine.IngredientNutritionReferenceEngine.estimateFromIngredients(
        recipe = it,
        servings = extra.servings,
      )
    }
    val scalingReport = effectiveRecipe?.let {
      com.example.core.ai.engine.AdaptiveScalingEngine.scaleRecipe(it, extra.servings)
    }
    val validationBreakdown = effectiveRecipe?.let {
      com.example.core.ai.validation.RecipeQualityValidator.validate(
        recipe = it,
        allergies = prefs.allergies,
        strictDietaryTags = prefs.strictDietaryTags,
      )
    }
    val visualVariants = effectiveRecipe?.let {
      com.example.core.ai.engine.VisualAssetManager.buildVisualVariantsForRecipe(
        recipe = it,
        isAiGeneratedVisualsAvailable = aiGateway.currentMode != AiOperatingMode.UNCONFIGURED && it.isAiGenerated,
      )
    }.orEmpty()
    val threeDCapability = effectiveRecipe?.let {
      com.example.core.ai.engine.VisualAssetManager.resolveThreeDCapability(null, it)
    }
    val targetMeasurementSystem = prefs.localizationPreferences.measurementSystem
    val langCode = prefs.languagePreferences.languageCode
    val regionCode = prefs.regionalPreferences.countryCode
    val preserveTerm = prefs.languagePreferences.preserveOriginalCulinaryTerms
    val convertedMap = effectiveRecipe?.ingredients?.associate { ing ->
      val factor = extra.servings.toDouble() / effectiveRecipe.defaultServings.coerceAtLeast(1)
      val scaledQty = ing.baseQuantity?.times(factor)
      ing.id to MeasurementLocalizationEngine.convertIngredientQuantity(
        quantity = scaledQty,
        unit = ing.unit,
        ingredientName = ing.name,
        targetSystem = targetMeasurementSystem,
      )
    }.orEmpty()
    val localizedNames = effectiveRecipe?.ingredients?.associate { ing ->
      val langLocalized = GlobalLanguageEngine.localizeIngredientName(ing.name, langCode, preserveTerm)
      val regionalLocalized = RegionalCookingIntelligence.localizeRegionalIngredientTerm(langLocalized, regionCode)
      ing.id to regionalLocalized
    }.orEmpty()

    val similarRecipes = effectiveRecipe?.let { target ->
      TrendingAndRegionalDiscoveryEngine.findSimilarRecipes(
        targetRecipe = target,
        allRecipes = recipeRepository.getAllRecipes(),
        allergies = prefs.allergies,
        strictDietaryTags = prefs.strictDietaryTags,
        limit = 4,
      )
    }.orEmpty()

    RecipeDetailUiState(
      recipe = effectiveRecipe,
      isSaved = saved,
      servings = extra.servings,
      availableIngredients = available,
      missingIngredients = missing,
      checkedPrepIds = extra.checkedPrep,
      manualQuantityOverrides = extra.overrides,
      allergyWarnings = warnings,
      nutritionAnalysis = nutrition,
      statusMessage = extra.statusMessage,
      aiOperatingMode = aiGateway.currentMode,
      aiToolStatus = extra.ai.aiToolStatus,
      substitutions = extra.ai.substitutions,
      substitutionTarget = extra.ai.substitutionTarget,
      versionHistory = extra.ai.versionHistory,
      activeTranslation = translated,
      visualGuidance = extra.ai.visualGuidance,
      inventoryChecksByIngredientId = checksMap,
      showPostCookPreview = extra.showPostCookPreview,
      proposedDeductions = extra.proposedDeductions,
      convertedMeasurementsByIngredientId = convertedMap,
      localizedIngredientNamesById = localizedNames,
      instructionDetailLevel = prefs.adaptiveCookingPreferences.instructionDetailLevel,
      temperatureUnit = prefs.localizationPreferences.temperatureUnit,
      showOriginalUnits = prefs.localizationPreferences.showOriginalRecipeUnitsAlongside,
      activeLanguageCode = langCode,
      collections = collections,
      similarRecipes = similarRecipes,
      scalingReport = scalingReport,
      validationBreakdown = validationBreakdown,
      visualVariants = visualVariants,
      threeDCapability = threeDCapability,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = RecipeDetailUiState(recipe = initialRecipe, servings = initialRecipe?.defaultServings ?: 2),
  )

  fun setServings(count: Int) {
    _servings.value = count.coerceIn(1, 24)
  }

  fun togglePrepCheck(ingredientId: String) {
    val current = _checkedPrep.value
    _checkedPrep.value = if (ingredientId in current) current - ingredientId else current + ingredientId
  }

  fun overrideIngredientQuantity(ingredientId: String, customText: String) {
    _overrides.value = if (customText.isBlank()) {
      _overrides.value - ingredientId
    } else {
      _overrides.value + (ingredientId to customText.trim())
    }
  }

  fun toggleSave() {
    val target = _workingRecipe.value ?: return
    viewModelScope.launch {
      recipeRepository.toggleSaved(target.id, uiState.value.isSaved)
    }
  }

  fun assignToCollection(collectionId: String) {
    val target = _workingRecipe.value ?: return
    viewModelScope.launch {
      recipeRepository.assignRecipeToCollection(collectionId, target.id)
      val colName = uiState.value.collections.firstOrNull { it.id == collectionId }?.name ?: "Collection"
      _statusMessage.value = "Saved to '$colName'."
    }
  }

  fun submitRecipeIssue(type: DiscoveryFeedbackType, note: String) {
    val target = _workingRecipe.value ?: return
    viewModelScope.launch {
      discoveryRepository?.recordDiscoveryFeedback(target.id, type, note)
      _statusMessage.value = "Issue report saved locally (${type.label})."
    }
  }

  fun addSingleMissingToShoppingList(ingredient: RecipeIngredient) {
    val target = _workingRecipe.value ?: return
    viewModelScope.launch {
      val factor = uiState.value.servings.toDouble() / target.defaultServings.coerceAtLeast(1)
      val scaled = ingredient.copy(baseQuantity = ingredient.baseQuantity?.times(factor))
      shoppingRepository.addSingleRecipeIngredient(scaled, target.title)
      _statusMessage.value = "Added ${ingredient.name} to Weekly Groceries."
    }
  }

  fun addMissingToShoppingList() {
    val target = _workingRecipe.value ?: return
    val baseList = uiState.value.missingIngredients.ifEmpty { target.ingredients }
    val factor = uiState.value.servings.toDouble() / target.defaultServings.coerceAtLeast(1)
    val scaledList = baseList.map { ing ->
      ing.copy(baseQuantity = ing.baseQuantity?.times(factor))
    }
    viewModelScope.launch {
      val count = shoppingRepository.addRecipeIngredients(
        ingredients = scaledList,
        recipeTitle = target.title,
      )
      _statusMessage.value = "Added $count ingredient(s) to Weekly Groceries."
    }
  }

  fun requestSubstitutions(ingredient: RecipeIngredient) {
    val target = _workingRecipe.value ?: return
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val legacyInv = userPreferencesRepository.inventoryItems.first().map { it.name }
      val v2Inv = inventoryRepository?.items?.first()?.filter { !it.isArchived && it.activeBatches.isNotEmpty() }?.map { it.displayName }.orEmpty()
      val inv = (v2Inv + legacyInv).distinct()
      when (
        val res = aiGateway.suggestSubstitutions(
          SubstitutionRequest(
            originalIngredient = ingredient.name,
            requiredQuantity = ingredient.baseQuantity,
            unit = ingredient.unit,
            recipeTitle = target.title,
            cookingMethod = target.equipment.firstOrNull().orEmpty(),
            userInventory = inv,
            allergies = prefs.allergies,
            strictDietaryTags = prefs.strictDietaryTags,
          ),
        )
      ) {
        is AiResult.Success -> _aiExtras.value = _aiExtras.value.copy(
          substitutionTarget = ingredient,
          substitutions = res.data,
          aiToolStatus = null,
        )
        is AiResult.Failure -> _aiExtras.value = _aiExtras.value.copy(
          substitutionTarget = ingredient,
          substitutions = emptyList(),
          aiToolStatus = res.failure.message,
        )
      }
    }
  }

  fun confirmSubstitution(original: RecipeIngredient, option: SubstitutionOption) {
    if (!option.isSafeToSuggest) return
    val current = _workingRecipe.value ?: return
    val nextIngs = current.ingredients.map { ing ->
      if (ing.id == original.id) {
        ing.copy(
          name = option.substituteName,
          normalizedKey = AiValidationEngine.normalizeIngredientIdentity(option.substituteName),
          baseQuantity = option.replacementQuantity ?: ing.baseQuantity,
          unit = option.replacementUnit,
        )
      } else ing
    }
    val updated = current.copy(ingredients = nextIngs)
    pushRecipeVersion(updated, "Replaced ${original.name} -> ${option.substituteName}", listOf("ingredients"))
    _aiExtras.value = _aiExtras.value.copy(
      aiToolStatus = "Applied safe substitution: ${option.substituteName}.",
      substitutions = emptyList(),
      substitutionTarget = null,
    )
  }

  fun requestSelectiveEdit(
    operation: RecipeEditOperation,
    targetIngredient: String?,
    replacementIngredient: String?,
    targetCuisine: String?,
  ) {
    val current = _workingRecipe.value ?: return
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      when (
        val res = aiGateway.editRecipe(
          RecipeEditRequest(
            recipe = current,
            operation = operation,
            targetIngredientName = targetIngredient,
            replacementIngredientName = replacementIngredient,
            targetCuisine = targetCuisine,
            targetServings = uiState.value.servings,
          ),
          preferences = prefs,
        )
      ) {
        is AiResult.Success -> {
          pushRecipeVersion(res.data.updatedRecipe, res.data.editSummary, res.data.modifiedFields)
          _aiExtras.value = _aiExtras.value.copy(aiToolStatus = res.data.editSummary)
        }
        is AiResult.Failure -> {
          _aiExtras.value = _aiExtras.value.copy(aiToolStatus = res.failure.message)
        }
      }
    }
  }

  fun restoreRecipeVersion(entry: RecipeVersionEntry) {
    _workingRecipe.value = entry.recipe
    recipeRepository.registerGeneratedOrEditedRecipe(entry.recipe)
    _aiExtras.value = _aiExtras.value.copy(aiToolStatus = "Restored version v${entry.versionNumber}.")
  }

  fun translateRecipe(languageCode: String) {
    val current = _workingRecipe.value ?: return
    viewModelScope.launch {
      when (val res = aiGateway.translateRecipe(current, languageCode)) {
        is AiResult.Success -> _aiExtras.value = _aiExtras.value.copy(
          activeTranslation = res.data,
          aiToolStatus = "Translated to $languageCode (quantities & temperatures preserved).",
        )
        is AiResult.Failure -> _aiExtras.value = _aiExtras.value.copy(aiToolStatus = res.failure.message)
      }
    }
  }

  fun revertTranslation() {
    _aiExtras.value = _aiExtras.value.copy(
      activeTranslation = null,
      aiToolStatus = "Restored original recipe language.",
    )
  }

  fun requestVisualGuidance() {
    val current = _workingRecipe.value ?: return
    viewModelScope.launch {
      when (val res = aiGateway.requestVisualGuidance(current, stepNumber = null)) {
        is AiResult.Success -> _aiExtras.value = _aiExtras.value.copy(visualGuidance = res.data)
        is AiResult.Failure -> _aiExtras.value = _aiExtras.value.copy(aiToolStatus = res.failure.message)
      }
    }
  }

  private fun pushRecipeVersion(updated: Recipe, summary: String, fields: List<String>) {
    _workingRecipe.value = updated
    recipeRepository.registerGeneratedOrEditedRecipe(updated)
    viewModelScope.launch {
      culinaryStudioRepository?.recordVersionSnapshot(updated, summary, fields)
    }
    val history = _aiExtras.value.versionHistory
    val nextVer = (history.maxOfOrNull { it.versionNumber } ?: 1) + 1
    _aiExtras.value = _aiExtras.value.copy(
      versionHistory = history + RecipeVersionEntry(
        versionNumber = nextVer,
        recipe = updated,
        changeSummary = summary,
        modifiedFields = fields,
      ),
    )
  }

  fun openPostCookDeductionPreview() {
    val target = _workingRecipe.value ?: return
    val repo = inventoryRepository ?: run {
      _statusMessage.value = "Kitchen inventory repository is unavailable."
      return
    }
    viewModelScope.launch {
      val items = repo.items.first()
      val proposed = InventoryRecipeBridge.proposePostCookDeductions(target, items, uiState.value.servings)
      if (proposed.isEmpty()) {
        _statusMessage.value = "No matching items currently in Kitchen Inventory to deduct."
      } else {
        _proposedDeductions.value = proposed
        _showPostCookPreview.value = true
      }
    }
  }

  fun dismissPostCookDeductionPreview() {
    _showPostCookPreview.value = false
  }

  fun toggleProposedDeduction(deductionId: String) {
    _proposedDeductions.value = _proposedDeductions.value.map {
      if (it.id == deductionId) it.copy(isSelected = !it.isSelected) else it
    }
  }

  fun updateProposedDeductionQuantity(deductionId: String, qtyText: String) {
    val parsed = qtyText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    _proposedDeductions.value = _proposedDeductions.value.map {
      if (it.id == deductionId) it.copy(suggestedDeductQuantity = parsed, isSelected = parsed != null && parsed > 0.0) else it
    }
  }

  fun confirmPostCookDeductions() {
    val target = _workingRecipe.value ?: return
    val repo = inventoryRepository ?: return
    val list = _proposedDeductions.value
    viewModelScope.launch {
      val count = repo.applyPostCookDeductions(target.id, target.title, list)
      _showPostCookPreview.value = false
      _proposedDeductions.value = emptyList()
      _statusMessage.value = if (count > 0) {
        "Updated $count item(s) in Kitchen Inventory."
      } else {
        "No inventory items were modified."
      }
    }
  }

  fun scheduleRecipeToMealPlan(
    dateKey: String,
    slotType: MealSlotType,
    servings: Int,
  ) {
    val target = _workingRecipe.value ?: return
    val repo = planningRepository ?: run {
      _statusMessage.value = "Meal planning is unavailable."
      return
    }
    viewModelScope.launch {
      repo.scheduleMeal(
        dateKey = dateKey,
        slotType = slotType,
        recipe = target,
        servings = servings.coerceIn(1, 24),
      )
      _statusMessage.value = "Added ${target.title} to ${LocalDateHelper.formatDisplayDate(dateKey)} (${slotType.label})."
    }
  }

  fun dismissStatus() {
    _statusMessage.value = null
  }

  private data class AiToolsExtras(
    val aiToolStatus: String? = null,
    val substitutions: List<SubstitutionOption> = emptyList(),
    val substitutionTarget: RecipeIngredient? = null,
    val versionHistory: List<RecipeVersionEntry> = emptyList(),
    val activeTranslation: TranslatedRecipeResult? = null,
    val visualGuidance: VisualGuidanceResult? = null,
  )

  private data class UiExtrasTuple(
    val servings: Int,
    val checkedPrep: Set<String>,
    val overrides: Map<String, String>,
    val statusMessage: String?,
    val ai: AiToolsExtras,
    val showPostCookPreview: Boolean,
    val proposedDeductions: List<ProposedBatchDeduction>,
  )

  class Factory(
    private val recipeId: String,
    private val recipeRepository: RecipeRepository,
    private val scannerSessionRepository: ScannerSessionRepository,
    private val shoppingRepository: ShoppingRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val recipeIntelligenceProvider: RecipeIntelligenceProvider,
    private val aiGateway: AiGateway,
    private val inventoryRepository: InventoryRepository? = null,
    private val planningRepository: PlanningRepository? = null,
    private val personalizationRepository: PersonalizationRepository? = null,
    private val discoveryRepository: DiscoveryRepository? = null,
    private val culinaryStudioRepository: com.example.core.data.CulinaryStudioRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      RecipeDetailViewModel(
        recipeId = recipeId,
        recipeRepository = recipeRepository,
        scannerSessionRepository = scannerSessionRepository,
        shoppingRepository = shoppingRepository,
        userPreferencesRepository = userPreferencesRepository,
        recipeIntelligenceProvider = recipeIntelligenceProvider,
        aiGateway = aiGateway,
        inventoryRepository = inventoryRepository,
        planningRepository = planningRepository,
        personalizationRepository = personalizationRepository,
        discoveryRepository = discoveryRepository,
        culinaryStudioRepository = culinaryStudioRepository,
      ) as T
  }
}
