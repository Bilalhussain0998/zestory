package com.example.feature.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.motion.zestoryCarouselItemMotion
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.model.CuratedDiscoverCollection
import com.example.core.model.Recipe
import com.example.core.model.RecipeCollection
import com.example.core.model.RichSearchResult
import com.example.core.model.SearchHistoryEntry
import com.example.core.model.SearchSortOption
import com.example.core.model.TrendingRecipeEntry

@Composable
fun IngredientDiscoveryEntryCard(
  inventoryCount: Int,
  expiringNames: List<String>,
  onOpenIngredientDiscovery: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = ZestoryLeafGreenContainer.copy(alpha = 0.5f)),
    border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.25f)),
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onOpenIngredientDiscovery)
      .testTag("discover_ingredient_discovery_card"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreen) {
        Icon(
          imageVector = Icons.Outlined.Kitchen,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.padding(10.dp).size(22.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Search by Ingredients & Expiring Stock", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ZestoryForestGreenDeep)
        Text(
          text = when {
            expiringNames.isNotEmpty() -> "${expiringNames.size} item(s) need attention soon (${expiringNames.take(2).joinToString()})"
            inventoryCount > 0 -> "$inventoryCount kitchen item(s) available for flexible or exact matching"
            else -> "Pick ingredients on hand & filter by missing tolerance"
          },
          style = MaterialTheme.typography.bodySmall,
          color = ZestoryForestGreen,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open Ingredient Discovery", tint = ZestoryForestGreenDeep)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActiveSearchWorkspaceSection(
  state: DiscoveryUiState,
  onSelectSuggestion: (String) -> Unit,
  onSelectHistory: (SearchHistoryEntry) -> Unit,
  onSelectSort: (SearchSortOption) -> Unit,
  onClearSimilar: () -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onToggleSave: (String, Boolean) -> Unit,
  onOpenFeedback: (Recipe) -> Unit,
  onAddToCollection: (Recipe) -> Unit,
  onLoadMore: () -> Unit,
  onClearAll: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    state.similarToRecipeTitle?.let { simTitle ->
      Surface(shape = RoundedCornerShape(12.dp), color = ZestoryLeafGreenContainer) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Similar to: $simTitle", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
          TextButton(onClick = onClearSimilar) { Text("Clear") }
        }
      }
    }

    if (state.filter.searchQuery.isNotBlank()) {
      Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft) {
        Text(
          text = state.parsedIntent.explanationSummary,
          style = MaterialTheme.typography.labelMedium,
          color = ZestoryForestGreenDeep,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }
    }

    // Autocomplete & Recent Searches
    if (state.autocompleteSuggestions.isNotEmpty() && state.filter.searchQuery.length < 3) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Suggestions & Quick Prompts", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          state.autocompleteSuggestions.take(6).forEach { sug ->
            FilterChip(
              selected = false,
              onClick = { onSelectSuggestion(sug) },
              label = { Text(sug, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
        }
      }
    }

    if (state.searchHistory.isNotEmpty() && state.filter.searchQuery.isBlank()) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
          Spacer(Modifier.width(6.dp))
          Text("Recent Searches", style = MaterialTheme.typography.labelLarge)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(state.searchHistory.take(6), key = { it.id }) { hist ->
            FilterChip(
              selected = false,
              onClick = { onSelectHistory(hist) },
              label = { Text("${hist.queryText} (${hist.mode.label})") },
            )
          }
        }
      }
    }

    // Sort Options
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(SearchSortOption.entries, key = { it.name }) { opt ->
        FilterChip(
          selected = state.sortOption == opt,
          onClick = { onSelectSort(opt) },
          label = { Text(opt.label) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ZestoryLeafGreenContainer,
            selectedLabelColor = ZestoryForestGreenDeep,
          ),
          modifier = Modifier.testTag("discover_sort_${opt.name}"),
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${state.searchResults.size} matching recipe(s)",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      TextButton(onClick = onClearAll, modifier = Modifier.testTag("discover_close_search_mode")) {
        Text("Back to Hub")
      }
    }

    if (state.searchResults.isEmpty()) {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("No recipes matched '${state.filter.searchQuery}'", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Only verified recipes safe for your allergies & strict dietary rules are shown. Try a simpler ingredient, synonym, or adjust filters.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (state.parsedIntent.queryReformulations.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              state.parsedIntent.queryReformulations.forEach { hint ->
                OutlinedButton(onClick = {
                  val extracted = hint.substringAfter("'").substringBefore("'").ifBlank { "" }
                  onSelectSuggestion(extracted.ifBlank { "Quick dinner" })
                }) {
                  Text(hint)
                }
              }
            }
          }
        }
      }
    } else {
      val visible = state.searchResults.take(state.visibleSearchLimit)
      visible.forEach { result ->
        SearchRichResultCard(
          result = result,
          isSaved = result.matchResult.recipe.id in state.savedRecipeIds,
          onOpenDetail = { onOpenRecipeDetail(result.matchResult.recipe.id) },
          onToggleSave = { onToggleSave(result.matchResult.recipe.id, result.matchResult.recipe.id in state.savedRecipeIds) },
          onOpenFeedback = { onOpenFeedback(result.matchResult.recipe) },
          onAddToCollection = { onAddToCollection(result.matchResult.recipe) },
        )
      }
      if (state.searchResults.size > state.visibleSearchLimit) {
        OutlinedButton(
          onClick = onLoadMore,
          modifier = Modifier.fillMaxWidth().testTag("discover_search_load_more"),
        ) {
          Text("Load More (${state.searchResults.size - state.visibleSearchLimit} remaining)")
        }
      }
    }
  }
}

@Composable
private fun SearchRichResultCard(
  result: RichSearchResult,
  isSaved: Boolean,
  onOpenDetail: () -> Unit,
  onToggleSave: () -> Unit,
  onOpenFeedback: () -> Unit,
  onAddToCollection: () -> Unit,
) {
  val recipe = result.matchResult.recipe
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val availNote = if (result.matchResult.availableRequiredCount > 0) {
      "${result.matchResult.availableRequiredCount}/${result.matchResult.requiredCount} ready (${result.matchResult.availabilityPercent}%)"
    } else {
      "${recipe.mealType.label} • ${recipe.difficulty.label}"
    }
    EditorialRecipeCard(
      title = recipe.title,
      cuisine = recipe.cuisine,
      cookMinutes = recipe.totalMinutes,
      dietaryLabel = recipe.dietaryTags.firstOrNull()?.label,
      availabilitySummary = availNote,
      imageRes = recipe.imageRes,
      isSaved = isSaved,
      onClick = onOpenDetail,
      onToggleSave = onToggleSave,
      testTag = "discover_search_card_${recipe.id}",
    )
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = result.matchExplanations.joinToString(" • ").ifBlank { recipe.subtitle },
        style = MaterialTheme.typography.labelSmall,
        color = ZestoryForestGreen,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Row {
        IconButton(onClick = onAddToCollection, modifier = Modifier.size(34.dp)) {
          Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save to collection", modifier = Modifier.size(18.dp))
        }
        IconButton(
          onClick = onOpenFeedback,
          modifier = Modifier.size(34.dp).testTag("discover_feedback_btn_${recipe.id}"),
        ) {
          Icon(Icons.Outlined.MoreVert, contentDescription = "Discovery feedback", modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}

@Composable
fun TrendingAndEmergingSection(
  entries: List<TrendingRecipeEntry>,
  savedIds: Set<String>,
  onOpenRecipeDetail: (String) -> Unit,
  onToggleSave: (String, Boolean) -> Unit,
) {
  if (entries.isEmpty()) return
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text("Trending & Unexplored", style = MaterialTheme.typography.titleLarge)
      }
    }
    Text(
      text = "Local kitchen activity & catalog picks • No global trend server connected",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 20.dp),
    )
    val rowState = rememberLazyListState()
    LazyRow(
      state = rowState,
      contentPadding = PaddingValues(horizontal = 20.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      items(entries, key = { "trend_${it.matchResult.recipe.id}" }) { entry ->
        EditorialRecipeCard(
          title = entry.matchResult.recipe.title,
          cuisine = entry.matchResult.recipe.cuisine,
          cookMinutes = entry.matchResult.recipe.totalMinutes,
          dietaryLabel = entry.badgeLabel,
          availabilitySummary = entry.scope.label,
          imageRes = entry.matchResult.recipe.imageRes,
          isSaved = entry.matchResult.recipe.id in savedIds,
          onClick = { onOpenRecipeDetail(entry.matchResult.recipe.id) },
          onToggleSave = { onToggleSave(entry.matchResult.recipe.id, entry.matchResult.recipe.id in savedIds) },
          compact = true,
          modifier = Modifier
            .width(210.dp)
            .zestoryCarouselItemMotion(rowState, "trend_${entry.matchResult.recipe.id}"),
          testTag = "discover_trending_card_${entry.matchResult.recipe.id}",
        )
      }
    }
  }
}

@Composable
fun CuratedCollectionStrip(
  collection: CuratedDiscoverCollection,
  savedIds: Set<String>,
  onOpenRecipeDetail: (String) -> Unit,
  onToggleSave: (String, Boolean) -> Unit,
) {
  if (collection.recipes.isEmpty()) return
  val rowState = rememberLazyListState()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
      Text(collection.title, style = MaterialTheme.typography.titleLarge)
      Text(
        text = "${collection.subtitle} • ${collection.provenanceNote}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    LazyRow(
      state = rowState,
      contentPadding = PaddingValues(horizontal = 20.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      items(collection.recipes, key = { "${collection.id}_${it.recipe.id}" }) { match ->
        EditorialRecipeCard(
          title = match.recipe.title,
          cuisine = match.recipe.cuisine,
          cookMinutes = match.recipe.totalMinutes,
          dietaryLabel = match.recipe.dietaryTags.firstOrNull()?.label,
          availabilitySummary = if (match.availableRequiredCount > 0) "${match.availabilityPercent}% stock" else match.recipe.difficulty.label,
          imageRes = match.recipe.imageRes,
          isSaved = match.recipe.id in savedIds,
          onClick = { onOpenRecipeDetail(match.recipe.id) },
          onToggleSave = { onToggleSave(match.recipe.id, match.recipe.id in savedIds) },
          compact = true,
          modifier = Modifier
            .width(204.dp)
            .zestoryCarouselItemMotion(rowState, "${collection.id}_${match.recipe.id}"),
          testTag = "discover_${collection.id}_${match.recipe.id}",
        )
      }
    }
  }
}

@Composable
fun RecentlyExploredStrip(
  recipes: List<Recipe>,
  savedIds: Set<String>,
  onOpenRecipeDetail: (String) -> Unit,
  onToggleSave: (String, Boolean) -> Unit,
) {
  if (recipes.isEmpty()) return
  val rowState = rememberLazyListState()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = "Recently Explored",
      style = MaterialTheme.typography.titleLarge,
      modifier = Modifier.padding(horizontal = 20.dp),
    )
    LazyRow(
      state = rowState,
      contentPadding = PaddingValues(horizontal = 20.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      items(recipes, key = { "recent_${it.id}" }) { recipe ->
        EditorialRecipeCard(
          title = recipe.title,
          cuisine = recipe.cuisine,
          cookMinutes = recipe.totalMinutes,
          dietaryLabel = recipe.mealType.label,
          availabilitySummary = "${recipe.ingredients.size} ingredients",
          imageRes = recipe.imageRes,
          isSaved = recipe.id in savedIds,
          onClick = { onOpenRecipeDetail(recipe.id) },
          onToggleSave = { onToggleSave(recipe.id, recipe.id in savedIds) },
          compact = true,
          modifier = Modifier
            .width(196.dp)
            .zestoryCarouselItemMotion(rowState, "recent_${recipe.id}"),
          testTag = "discover_recent_card_${recipe.id}",
        )
      }
    }
  }
}

@Composable
fun PopularCuisinesStrip(
  cuisines: List<String>,
  selectedCuisine: String?,
  onSelectCuisine: (String) -> Unit,
) {
  if (cuisines.isEmpty()) return
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Outlined.Public, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(6.dp))
      Text("Explore by Cuisine", style = MaterialTheme.typography.titleMedium)
    }
    LazyRow(
      contentPadding = PaddingValues(horizontal = 20.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(cuisines, key = { "cuisine_strip_$it" }) { cuisine ->
        FilterChip(
          selected = selectedCuisine == cuisine,
          onClick = { onSelectCuisine(cuisine) },
          label = { Text(cuisine) },
        )
      }
    }
  }
}

@Composable
fun AddToCollectionPickerDialog(
  recipeTitle: String,
  collections: List<RecipeCollection>,
  onPickCollection: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Save '$recipeTitle' to Collection") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val custom = collections.filter { !it.isDefault }
        if (custom.isEmpty()) {
          Text(
            text = "Create custom collections in the Saved tab anytime. Saving to All Saved.",
            style = MaterialTheme.typography.bodySmall,
          )
        } else {
          custom.forEach { col ->
            OutlinedButton(
              onClick = {
                onPickCollection(col.id)
                onDismiss()
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("${col.name} (${col.recipeIds.size})")
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onPickCollection("col_all_saved")
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("All Saved") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}
