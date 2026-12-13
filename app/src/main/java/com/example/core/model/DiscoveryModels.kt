package com.example.core.model

enum class SearchMode(val label: String) {
  TEXT("Text"),
  VOICE("Voice"),
  IMAGE("Photo"),
  INGREDIENT("Ingredients"),
}

enum class SearchSortOption(val label: String) {
  RELEVANCE("Relevance"),
  SHORTEST_TIME("Shortest Time"),
  BEST_MATCH("Best Match"),
  LOCAL_ENGAGEMENT("Local Activity"),
  NEWEST("Newest"),
}

enum class TrendScope(val label: String) {
  LOCAL_ENGAGEMENT("Your Kitchen Activity"),
  EMERGING("Less Explored Picks"),
  SEASONAL("Seasonal Focus"),
  REGIONAL("Regional Picks"),
  GLOBAL_PROVENANCE_UNAVAILABLE("Global Trends Offline"),
}

enum class DiscoveryFeedbackType(val label: String, val isReport: Boolean = false) {
  HIDE("Hide Recipe"),
  IRRELEVANT("Not Relevant"),
  MORE_SIMILAR("Show Similar Dishes"),
  MORE_DIFFERENT("Show Something Different"),
  REPORT_INGREDIENT("Report Wrong Ingredient Info", isReport = true),
  REPORT_DIETARY("Report Incorrect Dietary Label", isReport = true),
  REPORT_DUPLICATE("Report Duplicate or Quality Issue", isReport = true),
}

enum class IngredientMatchMode(val label: String) {
  FLEXIBLE("Flexible Match"),
  EXACT_ONLY("Exact Ingredients Only"),
}

enum class ProactiveSuggestionFrequency(val label: String) {
  OFF("Off"),
  LOW("Minimal"),
  BALANCED("Balanced"),
  HIGH("Proactive"),
}

data class SearchPrivacyPreferences(
  val searchHistoryPaused: Boolean = false,
  val voiceSearchHistoryEnabled: Boolean = true,
  val imageSearchHistoryEnabled: Boolean = false,
  val retainSearchImages: Boolean = false,
  val commandHistoryEnabled: Boolean = true,
  val aiAssistedSearchEnabled: Boolean = false,
  val localOnlySearchMode: Boolean = true,
  val proactiveSuggestionFrequency: ProactiveSuggestionFrequency = ProactiveSuggestionFrequency.BALANCED,
)

data class ParsedSearchIntent(
  val rawQuery: String,
  val normalizedTokens: List<String>,
  val expandedTerms: List<String>,
  val inferredIngredients: List<String> = emptyList(),
  val excludedTerms: List<String> = emptyList(),
  val excludedEquipment: List<String> = emptyList(),
  val inferredCuisine: String? = null,
  val inferredMealType: MealType? = null,
  val inferredMaxMinutes: Int? = null,
  val inferredDietaryTag: DietaryTag? = null,
  val prioritizeUrgentInventory: Boolean = false,
  val explanationSummary: String = "",
  val queryReformulations: List<String> = emptyList(),
  val isOfflineLocalParse: Boolean = true,
)

data class RichSearchResult(
  val matchResult: RecipeMatchResult,
  val relevanceScore: Double,
  val matchExplanations: List<String>,
  val matchedSynonyms: List<String> = emptyList(),
  val localEngagementCount: Int = 0,
  val hasEquipmentConflict: Boolean = false,
)

data class TrendingRecipeEntry(
  val matchResult: RecipeMatchResult,
  val scope: TrendScope,
  val badgeLabel: String,
  val activityScore: Double,
  val interactionCount: Int,
  val isLiveGlobalTrend: Boolean = false,
  val provenanceNote: String,
)

data class CuratedDiscoverCollection(
  val id: String,
  val title: String,
  val subtitle: String,
  val categoryTag: String,
  val recipes: List<RecipeMatchResult>,
  val isPersonalized: Boolean = false,
  val provenanceNote: String = "Local catalog curation",
)

data class SearchHistoryEntry(
  val id: String,
  val queryText: String,
  val mode: SearchMode,
  val resultCount: Int,
  val localUserId: String,
  val searchedAtMillis: Long,
)

data class DiscoveryFeedbackRecord(
  val id: String,
  val recipeId: String,
  val actionType: DiscoveryFeedbackType,
  val note: String = "",
  val createdAtMillis: Long,
)

data class VisualSearchCandidate(
  val id: String,
  val label: String,
  val canonicalKey: String,
  val confidence: Float,
  val isSelected: Boolean = true,
  val isUncertain: Boolean = true,
)

data class VisualSearchAnalysis(
  val candidates: List<VisualSearchCandidate>,
  val suggestedDishStyleQuery: String?,
  val providerUsedLabel: String,
  val isUncertainNotice: String,
  val imageRetainedOnDisk: Boolean = false,
)

data class IngredientDiscoveryGroup(
  val fullyAvailable: List<RichSearchResult> = emptyList(),
  val partiallyAvailable: List<RichSearchResult> = emptyList(),
  val needsExtraIngredients: List<RichSearchResult> = emptyList(),
)
