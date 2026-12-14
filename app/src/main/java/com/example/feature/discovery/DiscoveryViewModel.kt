package com.example.feature.discovery

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.KitchenCommandIntent
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.data.DiscoveryRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PersonalizationRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ScannerSessionRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.intelligence.IngredientDiscoveryEngine
import com.example.core.intelligence.LocalRecipeSearchEngine
import com.example.core.intelligence.MultimodalSearchHelper
import com.example.core.intelligence.RegionalCookingIntelligence
import com.example.core.intelligence.TrendingAndRegionalDiscoveryEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.model.AvailabilityFilter
import com.example.core.model.BehavioralSignalType
import com.example.core.model.CuratedDiscoverCollection
import com.example.core.model.DetectedIngredient
import com.example.core.model.DietaryTag
import com.example.core.model.DiscoveryFeedbackRecord
import com.example.core.model.DiscoveryFeedbackType
import com.example.core.model.IngredientDiscoveryGroup
import com.example.core.model.IngredientMatchMode
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.MealType
import com.example.core.model.ParsedSearchIntent
import com.example.core.model.PersonalizationSection
import com.example.core.model.Recipe
import com.example.core.model.RecipeCollection
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeFilter
import com.example.core.model.RecipeMatchResult
import com.example.core.model.RichSearchResult
import com.example.core.model.SearchHistoryEntry
import com.example.core.model.SearchMode
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.SearchSortOption
import com.example.core.model.TrendingRecipeEntry
import com.example.core.model.VisualSearchAnalysis
import com.example.core.network.IngredientIdentityResolver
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

data class DiscoveryAiState(
  val operatingMode: AiOperatingMode = AiOperatingMode.UNCONFIGURED,
  val isGenerating: Boolean = false,
  val statusMessage: String? = null,
  val generatedResult: GeneratedRecipeResult? = null,
  val generatedProvenance: AiProvenance? = null,
  val lastRequest: RecipeGenerationRequest? = null,
  val commandPlan: KitchenCommandPlan? = null,
  val searchHint: String? = null,
)

data class DiscoveryUiState(
  val filter: RecipeFilter = RecipeFilter(),
  val isFilterPanelExpanded: Boolean = false,
  val selectedIngredients: List<DetectedIngredient> = emptyList(),
  val featuredMatch: RecipeMatchResult? = null,
  val hasStrongMatch: Boolean = false,
  val gridMatches: List<RecipeMatchResult> = emptyList(),
  val quickExplore: List<RecipeMatchResult> = emptyList(),
  val healthyExplore: List<RecipeMatchResult> = emptyList(),
  val savedRecipeIds: Set<String> = emptySet(),
  val availableCuisines: List<String> = emptyList(),
  val aiState: DiscoveryAiState = DiscoveryAiState(),
  val recommendationReasonsByRecipeId: Map<String, List<String>> = emptyMap(),
  val feedbackByRecipeId: Map<String, Int> = emptyMap(),
  val personalizedSections: List<PersonalizationSection> = emptyList(),
  val personalizationEnabled: Boolean = true,
  // Phase 11 Search & Hub Extensions
  val isSearchActive: Boolean = false,
  val searchMode: SearchMode = SearchMode.TEXT,
  val sortOption: SearchSortOption = SearchSortOption.RELEVANCE,
  val parsedIntent: ParsedSearchIntent = ParsedSearchIntent("", emptyList(), emptyList()),
  val searchResults: List<RichSearchResult> = emptyList(),
  val visibleSearchLimit: Int = 8,
  val autocompleteSuggestions: List<String> = emptyList(),
  val searchHistory: List<SearchHistoryEntry> = emptyList(),
  val searchPrivacy: SearchPrivacyPreferences = SearchPrivacyPreferences(),
  val trendingEntries: List<TrendingRecipeEntry> = emptyList(),
  val curatedCollections: List<CuratedDiscoverCollection> = emptyList(),
  val recentlyViewedRecipes: List<Recipe> = emptyList(),
  val userCollections: List<RecipeCollection> = emptyList(),
  val hiddenRecipeIds: Set<String> = emptySet(),
  val similarToRecipeTitle: String? = null,
  val discoveryFeedbackRecords: List<DiscoveryFeedbackRecord> = emptyList(),
  // Phase 11 Multimodal & Ingredient Discovery
  val visualSearchAnalysis: VisualSearchAnalysis? = null,
  val isAnalyzingVisual: Boolean = false,
  val selectedDiscoveryIngredients: List<String> = emptyList(),
  val inventoryIngredientNames: List<String> = emptyList(),
  val expiringIngredientNames: List<String> = emptyList(),
  val ingredientMatchMode: IngredientMatchMode = IngredientMatchMode.FLEXIBLE,
  val ingredientMaxMissing: Int? = null,
  val ingredientDiscoveryGroup: IngredientDiscoveryGroup = IngredientDiscoveryGroup(),
  val discoveryStatusMessage: String? = null,
)

class DiscoveryViewModel(
  private val recipeRepository: RecipeRepository,
  private val scannerSessionRepository: ScannerSessionRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val aiGateway: AiGateway = ZestoryAiModule.createDefaultGateway(AiProviderRegistry()),
  private val inventoryRepository: InventoryRepository? = null,
  private val personalizationRepository: PersonalizationRepository? = null,
  private val discoveryRepository: DiscoveryRepository? = null,
) : ViewModel() {

  private val _filter = MutableStateFlow(RecipeFilter())
  private val _isFilterPanelExpanded = MutableStateFlow(false)
  private val _aiState = MutableStateFlow(DiscoveryAiState())
  private val _isSearchActive = MutableStateFlow(false)
  private val _searchMode = MutableStateFlow(SearchMode.TEXT)
  private val _sortOption = MutableStateFlow(SearchSortOption.RELEVANCE)
  private val _visibleLimit = MutableStateFlow(8)
  private val _similarToRecipeId = MutableStateFlow<String?>(null)
  private val _visualSearchAnalysis = MutableStateFlow<VisualSearchAnalysis?>(null)
  private val _isAnalyzingVisual = MutableStateFlow(false)
  private val _selectedDiscoveryIngredients = MutableStateFlow<List<String>>(emptyList())
  private val _ingredientMatchMode = MutableStateFlow(IngredientMatchMode.FLEXIBLE)
  private val _ingredientMaxMissing = MutableStateFlow<Int?>(null)
  private val _discoveryStatus = MutableStateFlow<String?>(null)

  private val inventoryFlow = inventoryRepository?.items ?: flowOf(emptyList())
  private val signalsFlow = personalizationRepository?.behavioralSignals ?: flowOf(emptyList())
  private val inferredFlow = personalizationRepository?.inferredPreferences ?: flowOf(emptyList())
  private val feedbackFlow = personalizationRepository?.recommendationFeedback ?: flowOf(emptyMap())
  private val discoveryFeedbackFlow = discoveryRepository?.feedbackRecords ?: flowOf(emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  private val searchHistoryFlow = userPreferencesRepository.preferences.flatMapLatest { prefs ->
    discoveryRepository?.observeSearchHistory(prefs.localUserId) ?: flowOf(emptyList())
  }

  private val learningBundleFlow = combine(
    signalsFlow,
    inferredFlow,
    feedbackFlow,
    recipeRepository.recentlyViewedRecipes,
    discoveryFeedbackFlow,
  ) { sigs, inf, fb, recent, dfb -> DiscoveryLearningBundle(sigs, inf, fb, recent, dfb) }

  private val searchControlsFlow = combine(
    _isSearchActive,
    _searchMode,
    _sortOption,
    _visibleLimit,
    _similarToRecipeId,
  ) { active, mode, sort, limit, simId ->
    SearchControlsBundle(active, mode, sort, limit, simId)
  }

  private val ingredientControlsFlow = combine(
    _selectedDiscoveryIngredients,
    _ingredientMatchMode,
    _ingredientMaxMissing,
    _visualSearchAnalysis,
    _isAnalyzingVisual,
  ) { ings, mode, maxMiss, vis, visLoading ->
    IngredientSearchBundle(ings, mode, maxMiss, vis, visLoading)
  }

  val uiState: StateFlow<DiscoveryUiState> = combine(
    combine(_filter, _isFilterPanelExpanded, _aiState, _discoveryStatus) { f, p, ai, st ->
      FilterAiStatusBundle(f, p, ai, st)
    },
    combine(scannerSessionRepository.ingredients, userPreferencesRepository.preferences, inventoryFlow) { sc, pr, inv ->
      Triple(sc, pr, inv)
    },
    combine(learningBundleFlow, searchHistoryFlow, recipeRepository.collections) { learn, hist, cols ->
      Triple(learn, hist, cols)
    },
    combine(
      recipeRepository.savedRecipeIds,
      recipeRepository.generatedRecipes,
      aiGateway.registry.operatingMode,
      searchControlsFlow,
    ) { savedIds, _, mode, sCtrl ->
      Quad(savedIds, mode, sCtrl)
    },
    ingredientControlsFlow,
  ) { fBundle, scPrefInv, learnHistCols, extraQuad, ingBundle ->
    val filter = fBundle.filter
    val panelExpanded = fBundle.panelExpanded
    val ingredients = scPrefInv.first
    val prefs = scPrefInv.second
    val inv = scPrefInv.third
    val learning = learnHistCols.first
    val searchHistory = learnHistCols.second
    val userCollections = learnHistCols.third
    val savedIds = extraQuad.savedIds
    val ai = fBundle.ai.copy(operatingMode = extraQuad.mode)
    val sCtrl = extraQuad.searchControls

    val hiddenIds = learning.discoveryFeedback
      .filter { it.actionType == DiscoveryFeedbackType.HIDE || it.actionType == DiscoveryFeedbackType.IRRELEVANT }
      .map { it.recipeId }
      .toSet()
    val differentIds = learning.discoveryFeedback
      .filter { it.actionType == DiscoveryFeedbackType.MORE_DIFFERENT }
      .map { it.recipeId }
      .toSet()

    val selected = ingredients.filter { it.isSelected }
    val activeInv = inv.filter { !it.isArchived && it.activeBatches.isNotEmpty() }
    val inventoryNames = activeInv.map { it.displayName }.distinct().sorted()
    val nowMs = System.currentTimeMillis()
    val expiringNames = activeInv.filter { item ->
      item.activeBatches.any { batch ->
        val st = FreshnessIntelligence.evaluateBatchStatus(batch, nowMs)
        st == InventoryFreshnessStatus.USE_SOON || st == InventoryFreshnessStatus.EXPIRED
      }
    }.map { it.displayName }.distinct()

    val scannerKeys = selected.flatMap {
      LocalRecipeSearchEngine.expandTermWithSynonyms(it.normalizedKey.ifBlank { it.displayName }) +
        LocalRecipeSearchEngine.expandTermWithSynonyms(it.displayName)
    }.toSet()
    val invKeys = activeInv.flatMap {
      LocalRecipeSearchEngine.expandTermWithSynonyms(it.canonicalKey.ifBlank { it.displayName }) +
        LocalRecipeSearchEngine.expandTermWithSynonyms(it.displayName)
    }.toSet()
    val ownedKeys = scannerKeys + invKeys
    val urgentKeys = expiringNames.flatMap { LocalRecipeSearchEngine.expandTermWithSynonyms(it) }.toSet()

    val baseMatched = recipeRepository.matchAndFilterRecipes(
      availableIngredients = ingredients,
      filter = filter.copy(searchQuery = ""),
      allergies = prefs.allergies,
      strictDietaryTags = prefs.strictDietaryTags,
      favoriteCuisines = prefs.favoriteCuisines,
      inventoryItems = inv,
    ).filter { it.recipe.id !in hiddenIds }

    val context = AdaptiveRecommendationEngine.buildContext(
      preferences = prefs,
      inferredPreferences = learning.inferred,
      signals = learning.signals,
      feedbackMap = learning.feedback,
      inventoryItems = inv,
      recentlyViewedIds = learning.recentRecipes.map { it.id },
      nowMs = nowMs,
    )
    val personalizedRanked = AdaptiveRecommendationEngine.rankRecipes(
      matches = baseMatched,
      context = context,
      savedRecipeIds = savedIds,
      filterByStrictRules = prefs.personalizationEnabled,
    )
    val ranked = personalizedRanked.map { it.matchResult }
    val reasonsMap = personalizedRanked.associate { it.matchResult.recipe.id to it.personalizationReasons }
    val sections = AdaptiveRecommendationEngine.buildDiscoverySections(personalizedRanked, context)

    // Phase 11 Search Intelligence
    val parsedIntent = LocalRecipeSearchEngine.parseNaturalLanguageQuery(filter.searchQuery, prefs)
    val engagementCounts = learning.signals
      .filter {
        it.signalType == BehavioralSignalType.RECIPE_VIEWED ||
          it.signalType == BehavioralSignalType.RECIPE_SAVED ||
          it.signalType == BehavioralSignalType.RECIPE_COOKED
      }
      .groupingBy { it.targetKey }
      .eachCount()

    val richResults = LocalRecipeSearchEngine.search(
      recipes = recipeRepository.getAllRecipes(),
      intent = parsedIntent,
      filter = filter,
      sortOption = sCtrl.sort,
      ownedIngredientKeys = ownedKeys,
      urgentInventoryKeys = urgentKeys,
      userPreferences = prefs,
      personalizationContext = context,
      engagementCounts = engagementCounts,
      hiddenRecipeIds = hiddenIds,
      similarToRecipeId = sCtrl.similarToRecipeId,
      differentFromRecipeIds = differentIds,
    )

    val trendingEntries = TrendingAndRegionalDiscoveryEngine.buildTrendingAndEmerging(ranked, learning.signals, nowMs)
    val curatedCollections = TrendingAndRegionalDiscoveryEngine.buildCuratedCollections(ranked, prefs)

    val effectiveIngredientInputs = (ingBundle.selectedIngredients + selected.map { it.displayName }).distinct()
    val ingredientGroup = IngredientDiscoveryEngine.discoverBySelectedIngredients(
      recipes = recipeRepository.getAllRecipes(),
      selectedIngredientInputs = effectiveIngredientInputs,
      matchMode = ingBundle.matchMode,
      maxMissingCount = ingBundle.maxMissing,
      urgentInventoryKeys = urgentKeys,
      userPreferences = prefs,
      hiddenRecipeIds = hiddenIds,
    )

    val autocomplete = LocalRecipeSearchEngine.autocompleteSuggestions(
      partialQuery = filter.searchQuery,
      recipes = recipeRepository.getAllRecipes(),
      recentQueries = searchHistory.map { it.queryText },
    )

    val cuisines = recipeRepository.getAllRecipes().map { it.cuisine }.distinct().sorted()
    val featured = richResults.firstOrNull()?.matchResult ?: ranked.firstOrNull()
    val hasStrong = (selected.isNotEmpty() || inv.isNotEmpty()) && (featured?.availabilityPercent ?: 0) > 0

    DiscoveryUiState(
      filter = filter,
      isFilterPanelExpanded = panelExpanded,
      selectedIngredients = selected,
      featuredMatch = featured,
      hasStrongMatch = hasStrong,
      gridMatches = if (ranked.size > 1) ranked.drop(1) else ranked,
      quickExplore = ranked.filter { DietaryTag.QUICK in it.recipe.dietaryTags }.ifEmpty { ranked },
      healthyExplore = ranked.filter { DietaryTag.HEALTHY in it.recipe.dietaryTags }.ifEmpty { ranked.reversed() },
      savedRecipeIds = savedIds,
      availableCuisines = cuisines,
      aiState = ai,
      recommendationReasonsByRecipeId = reasonsMap,
      feedbackByRecipeId = learning.feedback,
      personalizedSections = sections,
      personalizationEnabled = prefs.personalizationEnabled,
      isSearchActive = sCtrl.active,
      searchMode = sCtrl.mode,
      sortOption = sCtrl.sort,
      parsedIntent = parsedIntent,
      searchResults = richResults,
      visibleSearchLimit = sCtrl.limit,
      autocompleteSuggestions = autocomplete,
      searchHistory = searchHistory,
      searchPrivacy = prefs.searchPrivacyPreferences,
      trendingEntries = trendingEntries,
      curatedCollections = curatedCollections,
      recentlyViewedRecipes = learning.recentRecipes.filter { it.id !in hiddenIds },
      userCollections = userCollections,
      hiddenRecipeIds = hiddenIds,
      similarToRecipeTitle = sCtrl.similarToRecipeId?.let { id -> recipeRepository.getRecipeById(id)?.title },
      discoveryFeedbackRecords = learning.discoveryFeedback,
      visualSearchAnalysis = ingBundle.visualAnalysis,
      isAnalyzingVisual = ingBundle.isAnalyzingVisual,
      selectedDiscoveryIngredients = ingBundle.selectedIngredients,
      inventoryIngredientNames = inventoryNames,
      expiringIngredientNames = expiringNames,
      ingredientMatchMode = ingBundle.matchMode,
      ingredientMaxMissing = ingBundle.maxMissing,
      ingredientDiscoveryGroup = ingredientGroup,
      discoveryStatusMessage = fBundle.statusMessage,
    )
  }.flowOn(Dispatchers.Default)
    .distinctUntilChanged()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = DiscoveryUiState(),
    )

  fun setSearchActive(active: Boolean) {
    _isSearchActive.value = active
  }

  fun selectSearchMode(mode: SearchMode) {
    _searchMode.value = mode
    _isSearchActive.value = true
  }

  fun setSearchSort(sortOption: SearchSortOption) {
    _sortOption.value = sortOption
  }

  fun loadMoreSearchResults() {
    _visibleLimit.value = _visibleLimit.value + 8
  }

  fun setSearchQuery(query: String) {
    _filter.value = _filter.value.copy(searchQuery = query)
    _visibleLimit.value = 8
    if (query.trim().length >= 5) {
      viewModelScope.launch {
        val prefs = userPreferencesRepository.preferences.first()
        val res = aiGateway.interpretSearchQuery(query, prefs)
        val parsed = LocalRecipeSearchEngine.parseNaturalLanguageQuery(
          rawQuery = query,
          userPreferences = prefs,
          aiPlan = (res as? AiResult.Success)?.data,
        )
        _aiState.value = _aiState.value.copy(searchHint = parsed.explanationSummary)
      }
    } else {
      _aiState.value = _aiState.value.copy(searchHint = null)
    }
  }

  fun submitSearch(queryOverride: String? = null, mode: SearchMode = _searchMode.value) {
    val q = (queryOverride ?: _filter.value.searchQuery).trim()
    if (queryOverride != null) {
      setSearchQuery(q)
    }
    _isSearchActive.value = true
    if (q.isBlank()) return
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val count = uiState.value.searchResults.size
      discoveryRepository?.recordSearch(
        queryText = q,
        mode = mode,
        resultCount = count,
        localUserId = prefs.localUserId,
        privacy = prefs.searchPrivacyPreferences,
      )
      personalizationRepository?.recordBehavioralSignal(
        signalType = BehavioralSignalType.SEARCH_QUERY,
        targetKey = q.lowercase(),
        targetLabel = q,
        privacySettings = prefs.privacyAndLearningSettings,
      )
    }
  }

  fun deleteSearchHistory(id: String) {
    viewModelScope.launch { discoveryRepository?.deleteSearchHistoryEntry(id) }
  }

  fun clearSearchHistory() {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      discoveryRepository?.clearSearchHistory(prefs.localUserId)
      _discoveryStatus.value = "Search history cleared."
    }
  }

  fun toggleSearchHistoryPaused(paused: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateSearchPrivacyPreferences { it.copy(searchHistoryPaused = paused) }
    }
  }

  fun toggleVoiceHistoryEnabled(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateSearchPrivacyPreferences { it.copy(voiceSearchHistoryEnabled = enabled) }
    }
  }

  fun toggleImageHistoryEnabled(enabled: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.updateSearchPrivacyPreferences { it.copy(imageSearchHistoryEnabled = enabled) }
    }
  }

  fun findSimilarToRecipe(recipeId: String) {
    _similarToRecipeId.value = recipeId
    _isSearchActive.value = true
    _sortOption.value = SearchSortOption.RELEVANCE
    _discoveryStatus.value = "Showing recipes similar to ${recipeRepository.getRecipeById(recipeId)?.title ?: "selection"}."
  }

  fun clearSimilarFilter() {
    _similarToRecipeId.value = null
  }

  fun submitDiscoveryFeedback(recipeId: String, actionType: DiscoveryFeedbackType, note: String = "") {
    viewModelScope.launch {
      val repo = discoveryRepository ?: return@launch
      repo.recordDiscoveryFeedback(recipeId, actionType, note)
      when (actionType) {
        DiscoveryFeedbackType.MORE_SIMILAR -> {
          _similarToRecipeId.value = recipeId
          _isSearchActive.value = true
        }
        DiscoveryFeedbackType.HIDE, DiscoveryFeedbackType.IRRELEVANT -> {
          _discoveryStatus.value = "Hidden from Discover results."
        }
        DiscoveryFeedbackType.MORE_DIFFERENT -> {
          _discoveryStatus.value = "Prioritizing different cuisines and dish styles."
        }
        else -> {
          _discoveryStatus.value = "Feedback saved locally for review. Allergy safeguards remain active."
        }
      }
    }
  }

  fun unhideRecipe(recipeId: String) {
    viewModelScope.launch {
      discoveryRepository?.removeDiscoveryFeedback(recipeId, DiscoveryFeedbackType.HIDE)
      discoveryRepository?.removeDiscoveryFeedback(recipeId, DiscoveryFeedbackType.IRRELEVANT)
      _discoveryStatus.value = "Restored recipe to Discover."
    }
  }

  // --- Multimodal Search (Voice & Transient Photo Search) ---

  fun applyVoiceTranscript(transcript: String) {
    val clean = transcript.trim()
    if (clean.isBlank()) return
    _searchMode.value = SearchMode.VOICE
    submitSearch(queryOverride = clean, mode = SearchMode.VOICE)
  }

  fun analyzeVisualSearch(context: Context, imageUri: Uri?, hintKeywords: String) {
    viewModelScope.launch {
      _isAnalyzingVisual.value = true
      val prefs = userPreferencesRepository.preferences.first()
      val compressed = if (imageUri != null) {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
          com.example.core.common.ImageCompressionHelper.compressUriToJpeg(context, imageUri)
        }
      } else null

      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
      val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
      val online = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

      val visionLabels = mutableListOf<String>()
      var providerMsg = "Offline visible cue selector — pick a photo online to identify ingredients with AI"
      if (compressed != null) {
        val (bytes, w, h) = compressed
        when (
          val res = aiGateway.recognizeFood(
            imageBytes = bytes,
            widthPx = w,
            heightPx = h,
            averageLuma = 128.0,
            isOnline = online,
            localeCode = prefs.languagePreferences.languageCode,
            forceRefresh = true,
          )
        ) {
          is AiResult.Success -> {
            res.data.items.forEach { item ->
              visionLabels.add(item.candidateFoodNames.firstOrNull() ?: item.normalizedIdentity)
            }
            providerMsg = res.data.disclaimer
          }
          is AiResult.Failure -> {
            providerMsg = res.failure.message
          }
        }
      }
      _visualSearchAnalysis.value = MultimodalSearchHelper.analyzeTransientVisualSearch(
        userHintText = hintKeywords,
        visionIngredientLabels = visionLabels,
        providerStatusMessage = providerMsg,
        retainImages = prefs.searchPrivacyPreferences.retainSearchImages,
      )
      _isAnalyzingVisual.value = false
    }
  }

  fun analyzeVisualCueTags(hintKeywords: String) {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      _visualSearchAnalysis.value = MultimodalSearchHelper.analyzeTransientVisualSearch(
        userHintText = hintKeywords,
        visionIngredientLabels = emptyList(),
        providerStatusMessage = "Local visible cue selection (transient — no photo saved)",
        retainImages = prefs.searchPrivacyPreferences.retainSearchImages,
      )
    }
  }

  fun toggleVisualCandidate(candidateId: String) {
    val current = _visualSearchAnalysis.value ?: return
    _visualSearchAnalysis.value = current.copy(
      candidates = current.candidates.map {
        if (it.id == candidateId) it.copy(isSelected = !it.isSelected) else it
      },
    )
  }

  fun confirmVisualSearchIngredients() {
    val current = _visualSearchAnalysis.value ?: return
    val chosen = current.candidates.filter { it.isSelected }.map { it.canonicalKey }
    if (chosen.isNotEmpty()) {
      val query = chosen.joinToString(" ")
      submitSearch(queryOverride = query, mode = SearchMode.IMAGE)
    }
    _visualSearchAnalysis.value = null
  }

  fun dismissVisualSearch() {
    _visualSearchAnalysis.value = null
  }

  // --- Ingredient-Based Discovery ---

  fun toggleDiscoveryIngredient(name: String) {
    val clean = name.trim()
    if (clean.isBlank()) return
    val current = _selectedDiscoveryIngredients.value
    val exists = current.any { it.equals(clean, ignoreCase = true) }
    _selectedDiscoveryIngredients.value = if (exists) {
      current.filterNot { it.equals(clean, ignoreCase = true) }
    } else {
      current + clean
    }
  }

  fun selectAllExpiringIngredients() {
    val expiring = uiState.value.expiringIngredientNames
    if (expiring.isEmpty()) {
      _discoveryStatus.value = "No expiring inventory items flagged right now."
      return
    }
    _selectedDiscoveryIngredients.value = (_selectedDiscoveryIngredients.value + expiring).distinctBy { it.lowercase() }
  }

  fun clearDiscoveryIngredients() {
    _selectedDiscoveryIngredients.value = emptyList()
  }

  fun setIngredientMatchMode(mode: IngredientMatchMode) {
    _ingredientMatchMode.value = mode
  }

  fun setIngredientMaxMissing(maxMissing: Int?) {
    _ingredientMaxMissing.value = if (_ingredientMaxMissing.value == maxMissing) null else maxMissing
  }

  fun addRecipeToUserCollection(collectionId: String, recipeId: String) {
    viewModelScope.launch {
      recipeRepository.assignRecipeToCollection(collectionId, recipeId)
      _discoveryStatus.value = "Saved to collection."
    }
  }

  fun dismissDiscoveryStatus() {
    _discoveryStatus.value = null
  }

  // --- Existing Phase 4 & 10 Actions Preserved ---

  fun generateRecipe(baseRequest: RecipeGenerationRequest) {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val selectedNames = scannerSessionRepository.ingredients.value.filter { it.isSelected }.map { it.displayName }
      val legacyInv = userPreferencesRepository.inventoryItems.first().map { it.name }
      val v2Inv = inventoryRepository?.items?.first()?.filter { !it.isArchived && it.activeBatches.isNotEmpty() }?.map { it.displayName }.orEmpty()
      val inventory = (v2Inv + legacyInv).distinct()

      val contextSummary = buildString {
        append("Region=${prefs.regionalPreferences.countryCode}; ")
        append("Skill=${prefs.cookingPreferences.skillLevel.label}; ")
        if (prefs.favoriteCuisines.isNotEmpty()) append("Cuisines=${prefs.favoriteCuisines.joinToString()}; ")
        if (prefs.cookingPreferences.preferredIngredients.isNotEmpty()) {
          append("Preferred=${prefs.cookingPreferences.preferredIngredients.joinToString()}; ")
        }
        if (prefs.cookingPreferences.dislikedIngredients.isNotEmpty()) {
          append("Avoid=${prefs.cookingPreferences.dislikedIngredients.joinToString()}; ")
        }
      }.trim()
      val seasonal = RegionalCookingIntelligence.seasonalIngredientsForMonth(prefs.regionalPreferences.countryCode)
        .take(5).joinToString()

      val enriched = baseRequest.copy(
        availableIngredients = selectedNames,
        inventoryItems = inventory,
        allergies = prefs.allergies,
        strictDietaryTags = prefs.strictDietaryTags,
        dietaryPreferences = prefs.flexibleDietaryTags,
        cookingEquipment = baseRequest.cookingEquipment.ifEmpty { prefs.cookingPreferences.availableEquipment.toList() },
        maxCookingMinutes = baseRequest.maxCookingMinutes ?: prefs.cookingPreferences.maxPreferredDurationMinutes,
        seasonalContext = baseRequest.seasonalContext ?: seasonal.takeIf { it.isNotBlank() },
        languageCode = prefs.languagePreferences.languageCode,
        personalizationContextSummary = contextSummary.takeIf { prefs.personalizationEnabled && it.isNotBlank() },
      )
      _aiState.value = _aiState.value.copy(isGenerating = true, statusMessage = null, lastRequest = enriched)
      when (val res = aiGateway.generateRecipe(enriched)) {
        is AiResult.Success -> {
          recipeRepository.registerGeneratedOrEditedRecipe(res.data.recipe)
          _aiState.value = _aiState.value.copy(
            isGenerating = false,
            generatedResult = res.data,
            generatedProvenance = res.provenance,
            statusMessage = null,
          )
        }
        is AiResult.Failure -> {
          _aiState.value = _aiState.value.copy(
            isGenerating = false,
            statusMessage = res.failure.message,
          )
        }
      }
    }
  }

  fun regenerateRecipe(baseRequest: RecipeGenerationRequest, goal: RecipeRegenerationGoal) {
    generateRecipe(baseRequest.copy(regenerationGoal = goal, baseRecipeId = _aiState.value.generatedResult?.recipe?.id))
  }

  fun cancelRecipeGeneration() {
    _aiState.value.lastRequest?.let { aiGateway.cancelRecipeGeneration(it) }
    _aiState.value = _aiState.value.copy(isGenerating = false, statusMessage = "Generation cancelled.")
  }

  fun runKitchenCommand(commandText: String) {
    viewModelScope.launch {
      val selectedNames = scannerSessionRepository.ingredients.value.filter { it.isSelected }.map { it.displayName }
      val legacyInv = userPreferencesRepository.inventoryItems.first().map { it.name }
      val v2Inv = inventoryRepository?.items?.first()?.filter { !it.isArchived && it.activeBatches.isNotEmpty() }?.map { it.displayName }.orEmpty()
      val inventory = (v2Inv + legacyInv).distinct()
      when (val res = aiGateway.planKitchenCommand(commandText, uiState.value.featuredMatch?.recipe, selectedNames, inventory)) {
        is AiResult.Success -> {
          _aiState.value = _aiState.value.copy(commandPlan = res.data, statusMessage = null)
        }
        is AiResult.Failure -> {
          _aiState.value = _aiState.value.copy(statusMessage = res.failure.message)
        }
      }
    }
  }

  fun confirmKitchenCommandPlan(plan: KitchenCommandPlan) {
    when (plan.intent) {
      KitchenCommandIntent.FIND_QUICK_RECIPES -> {
        _filter.value = _filter.value.copy(maxCookMinutes = 20)
        _aiState.value = _aiState.value.copy(commandPlan = null, statusMessage = "Applied ≤ 20m Quick filter.")
      }
      KitchenCommandIntent.ADD_MISSING_TO_SHOPPING_LIST -> {
        _aiState.value = _aiState.value.copy(commandPlan = null, statusMessage = "Open a recipe to preview & add missing items safely.")
      }
      else -> {
        _aiState.value = _aiState.value.copy(commandPlan = null)
      }
    }
  }

  fun toggleFilterPanel() {
    _isFilterPanelExpanded.value = !_isFilterPanelExpanded.value
  }

  fun selectDietaryTag(tag: DietaryTag?) {
    val next = if (_filter.value.dietaryTag == tag) null else tag
    _filter.value = _filter.value.copy(dietaryTag = next)
    if (next != null) recordDiscoverySignal(BehavioralSignalType.FILTER_USED, next.name, next.label)
  }

  fun selectMealType(mealType: MealType?) {
    val next = if (_filter.value.mealType == mealType) null else mealType
    _filter.value = _filter.value.copy(mealType = next)
    if (next != null) recordDiscoverySignal(BehavioralSignalType.FILTER_USED, next.name, next.label, mealType = next)
  }

  fun selectCuisine(cuisine: String?) {
    val next = if (_filter.value.cuisine == cuisine) null else cuisine
    _filter.value = _filter.value.copy(cuisine = next)
    if (next != null) recordDiscoverySignal(BehavioralSignalType.CUISINE_SELECTED, next.lowercase(), next, cuisine = next)
  }

  fun selectMaxCookTime(minutes: Int?) {
    _filter.value = _filter.value.copy(maxCookMinutes = if (_filter.value.maxCookMinutes == minutes) null else minutes)
  }

  fun selectDifficulty(difficulty: RecipeDifficulty?) {
    _filter.value = _filter.value.copy(difficulty = if (_filter.value.difficulty == difficulty) null else difficulty)
  }

  fun selectAvailabilityFilter(availability: AvailabilityFilter) {
    val next = if (_filter.value.availabilityFilter == availability) AvailabilityFilter.ALL else availability
    _filter.value = _filter.value.copy(availabilityFilter = next)
  }

  fun selectMaxMissing(maxMissing: Int?) {
    _filter.value = _filter.value.copy(maxMissingCount = if (_filter.value.maxMissingCount == maxMissing) null else maxMissing)
  }

  fun clearFilters() {
    _filter.value = RecipeFilter(searchQuery = _filter.value.searchQuery)
    _similarToRecipeId.value = null
  }

  fun clearAllSearchAndFilters() {
    _filter.value = RecipeFilter()
    _similarToRecipeId.value = null
    _isSearchActive.value = false
  }

  fun applyTagFromHome(tag: DietaryTag?) {
    _filter.value = RecipeFilter(dietaryTag = tag)
  }

  fun filterByIngredientQuery(ingredientName: String) {
    _filter.value = RecipeFilter(searchQuery = ingredientName.trim())
    _isSearchActive.value = true
  }

  fun toggleSave(recipeId: String, currentlySaved: Boolean) {
    viewModelScope.launch {
      recipeRepository.toggleSaved(recipeId, currentlySaved)
      if (!currentlySaved) {
        val recipe = recipeRepository.getRecipeById(recipeId)
        val prefs = userPreferencesRepository.preferences.first()
        personalizationRepository?.recordBehavioralSignal(
          signalType = BehavioralSignalType.RECIPE_SAVED,
          targetKey = recipeId,
          targetLabel = recipe?.title ?: recipeId,
          cuisine = recipe?.cuisine,
          mealType = recipe?.mealType,
          durationMinutes = recipe?.totalMinutes,
          privacySettings = prefs.privacyAndLearningSettings,
        )
      }
    }
  }

  fun setRecommendationFeedback(recipeId: String, sentiment: Int) {
    viewModelScope.launch {
      val repo = personalizationRepository ?: return@launch
      val current = uiState.value.feedbackByRecipeId[recipeId]
      val prefs = userPreferencesRepository.preferences.first()
      val recipe = recipeRepository.getRecipeById(recipeId)
      if (current == sentiment) {
        repo.clearRecommendationFeedback(recipeId)
      } else {
        val reason = if (sentiment > 0) "User liked recommendation" else "User requested less like this"
        repo.setRecommendationFeedback(recipeId, sentiment, reason)
        repo.recordBehavioralSignal(
          signalType = if (sentiment > 0) BehavioralSignalType.REC_THUMBS_UP else BehavioralSignalType.REC_THUMBS_DOWN,
          targetKey = recipeId,
          targetLabel = recipe?.title ?: recipeId,
          cuisine = recipe?.cuisine,
          mealType = recipe?.mealType,
          durationMinutes = recipe?.totalMinutes,
          isExplicitFeedback = true,
          privacySettings = prefs.privacyAndLearningSettings,
        )
      }
    }
  }

  private fun recordDiscoverySignal(
    type: BehavioralSignalType,
    targetKey: String,
    targetLabel: String,
    cuisine: String? = null,
    mealType: MealType? = null,
  ) {
    val repo = personalizationRepository ?: return
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      repo.recordBehavioralSignal(
        signalType = type,
        targetKey = targetKey,
        targetLabel = targetLabel,
        cuisine = cuisine,
        mealType = mealType,
        privacySettings = prefs.privacyAndLearningSettings,
      )
    }
  }

  private data class DiscoveryLearningBundle(
    val signals: List<com.example.core.model.BehavioralSignalRecord> = emptyList(),
    val inferred: List<com.example.core.model.InferredPreference> = emptyList(),
    val feedback: Map<String, Int> = emptyMap(),
    val recentRecipes: List<Recipe> = emptyList(),
    val discoveryFeedback: List<DiscoveryFeedbackRecord> = emptyList(),
  )

  private data class SearchControlsBundle(
    val active: Boolean,
    val mode: SearchMode,
    val sort: SearchSortOption,
    val limit: Int,
    val similarToRecipeId: String?,
  )

  private data class IngredientSearchBundle(
    val selectedIngredients: List<String>,
    val matchMode: IngredientMatchMode,
    val maxMissing: Int?,
    val visualAnalysis: VisualSearchAnalysis?,
    val isAnalyzingVisual: Boolean,
  )

  private data class FilterAiStatusBundle(
    val filter: RecipeFilter,
    val panelExpanded: Boolean,
    val ai: DiscoveryAiState,
    val statusMessage: String?,
  )

  private data class Quad(
    val savedIds: Set<String>,
    val mode: AiOperatingMode,
    val searchControls: SearchControlsBundle,
  )

  class Factory(
    private val recipeRepository: RecipeRepository,
    private val scannerSessionRepository: ScannerSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiGateway: AiGateway,
    private val inventoryRepository: InventoryRepository? = null,
    private val personalizationRepository: PersonalizationRepository? = null,
    private val discoveryRepository: DiscoveryRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      DiscoveryViewModel(
        recipeRepository = recipeRepository,
        scannerSessionRepository = scannerSessionRepository,
        userPreferencesRepository = userPreferencesRepository,
        aiGateway = aiGateway,
        inventoryRepository = inventoryRepository,
        personalizationRepository = personalizationRepository,
        discoveryRepository = discoveryRepository,
      ) as T
  }
}
