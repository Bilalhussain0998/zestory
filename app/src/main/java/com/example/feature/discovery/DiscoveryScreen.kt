package com.example.feature.discovery

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryScrollToTopButton
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryCarouselItemMotion
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.motion.zestoryScrollItemMotion
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.AvailabilityFilter
import com.example.core.model.DietaryTag
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeMatchResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoveryScreen(
  viewModel: DiscoveryViewModel,
  onOpenRecipeDetail: (String) -> Unit,
  onEditIngredients: () -> Unit,
  onOpenIngredientDiscovery: () -> Unit = {},
  onOpenFullStudio: () -> Unit = {},
  onOpenCommandCenter: () -> Unit = {},
  listState: LazyListState = rememberLazyListState(),
  nativeAdManager: com.example.core.ads.NativeAdManager? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val adSlotStates by (nativeAdManager?.slotStates
    ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap<com.example.core.ads.AdPlacement, com.example.core.ads.AdSlotUiState>()) })
    .collectAsStateWithLifecycle()
  val context = LocalContext.current
  var showAiStudio by remember { mutableStateOf(false) }
  var showVoiceSheet by remember { mutableStateOf(false) }
  var showPhotoSheet by remember { mutableStateOf(false) }
  var showHistorySheet by remember { mutableStateOf(false) }
  var feedbackTargetRecipe by remember { mutableStateOf<Recipe?>(null) }
  var collectionPickerRecipe by remember { mutableStateOf<Recipe?>(null) }

  val showSearchWorkspace = state.isSearchActive ||
    state.filter.searchQuery.isNotBlank() ||
    state.similarToRecipeTitle != null

  androidx.compose.runtime.LaunchedEffect(nativeAdManager, showSearchWorkspace) {
    if (nativeAdManager != null && !showSearchWorkspace) {
      nativeAdManager.requestAdIfEligible(
        placement = com.example.core.ads.AdPlacement.DISCOVER_FEED,
        currentRoute = com.example.core.navigation.ZestoryRoutes.DISCOVER,
      )
      nativeAdManager.requestAdIfEligible(
        placement = com.example.core.ads.AdPlacement.RECIPE_BROWSING,
        currentRoute = com.example.core.navigation.ZestoryRoutes.DISCOVER,
      )
    }
  }

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    val gridColumns = if (maxWidth >= 680.dp) 3 else 2
    LazyColumn(
      state = listState,
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 920.dp),
      contentPadding = PaddingValues(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      // Top Summary, Multimodal Search Bar, Category Strip & Expandable Filter Panel
      item {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Discover Recipes",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.semantics { heading() },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = onOpenCommandCenter,
                modifier = Modifier.testTag("discover_command_center_button"),
              ) {
                Icon(Icons.Outlined.Search, contentDescription = "Open Global Command Center", tint = ZestoryForestGreen)
              }
              IconButton(
                onClick = { showHistorySheet = true },
                modifier = Modifier.testTag("discover_history_button"),
              ) {
                Icon(Icons.Outlined.History, contentDescription = "Search history and privacy")
              }
              val aiStudioInteraction = remember { MutableInteractionSource() }
              Surface(
                shape = RoundedCornerShape(50),
                color = ZestoryLeafGreenContainer,
                modifier = Modifier
                  .zestoryPressScale(aiStudioInteraction)
                  .clip(RoundedCornerShape(50))
                  .clickable(interactionSource = aiStudioInteraction, indication = androidx.compose.material3.ripple()) { showAiStudio = true }
                  .testTag("discover_ai_studio_button"),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                  Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ZestoryForestGreenDeep, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("AI Studio", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
                }
              }
              TextButton(
                onClick = onOpenFullStudio,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("discover_full_studio_button"),
              ) {
                Text("Create", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreen)
              }
            }
          }
          Spacer(Modifier.height(10.dp))

          // Reviewed Ingredient Summary Banner + Edit Ingredients CTA
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = ZestoryForestGreenSoft,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (state.selectedIngredients.isEmpty()) {
                    "No active ingredients selected"
                  } else {
                    "${state.selectedIngredients.size} ingredient(s) ready"
                  },
                  style = MaterialTheme.typography.titleSmall,
                  color = ZestoryForestGreenDeep,
                )
                Text(
                  text = if (state.selectedIngredients.isEmpty()) {
                    "Add ingredients to rank recipes by what you have."
                  } else {
                    state.selectedIngredients.joinToString(", ") { it.displayName }
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              TextButton(
                onClick = onEditIngredients,
                modifier = Modifier.testTag("discover_edit_ingredients_button"),
              ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.selectedIngredients.isEmpty()) "Add" else "Edit")
              }
            }
          }

          Spacer(Modifier.height(12.dp))

          // Multimodal Search + Expandable Filter Toggle
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = state.filter.searchQuery,
              onValueChange = {
                viewModel.setSearchQuery(it)
                if (it.isNotBlank()) viewModel.setSearchActive(true)
              },
              placeholder = { Text("Search recipes, aloo, no oven...") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  if (state.filter.searchQuery.isNotBlank()) {
                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                      Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                    }
                  }
                  IconButton(
                    onClick = { showVoiceSheet = true },
                    modifier = Modifier.testTag("discover_voice_button"),
                  ) {
                    Icon(Icons.Outlined.Mic, contentDescription = "Voice search", tint = ZestoryForestGreen)
                  }
                  IconButton(
                    onClick = { showPhotoSheet = true },
                    modifier = Modifier.testTag("discover_photo_button"),
                  ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = "Photo search", tint = ZestoryForestGreen)
                  }
                }
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
              keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
              shape = RoundedCornerShape(16.dp),
              colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
              ),
              modifier = Modifier
                .weight(1f)
                .testTag("discover_search_input"),
            )
            val motion = LocalZestoryMotionConfig.current
            val filterInteraction = remember { MutableInteractionSource() }
            val filterBg by animateColorAsState(
              targetValue = if (state.isFilterPanelExpanded) ZestoryLeafGreen else ZestoryForestGreen,
              animationSpec = motion.shortTween(),
              label = "discoverFilterBg",
            )
            val filterIconTint by animateColorAsState(
              targetValue = if (state.isFilterPanelExpanded) ZestoryForestGreenDeep else Color.White,
              animationSpec = motion.shortTween(),
              label = "discoverFilterTint",
            )
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = filterBg,
              modifier = Modifier
                .size(54.dp)
                .zestoryPressScale(filterInteraction)
                .clip(RoundedCornerShape(16.dp))
                .clickable(interactionSource = filterInteraction, indication = androidx.compose.material3.ripple()) {
                  viewModel.toggleFilterPanel()
                }
                .testTag("discover_filter_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Outlined.FilterList,
                  contentDescription = "Toggle filters",
                  tint = filterIconTint,
                )
              }
            }
          }

          state.aiState.searchHint?.let { hint ->
            Spacer(Modifier.height(6.dp))
            Text(
              text = hint,
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreen,
            )
          }

          ZestoryCollapsibleSection(visible = state.discoveryStatusMessage != null) {
            state.discoveryStatusMessage?.let { msg ->
              Column {
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryLeafGreenContainer) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(msg, style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.dismissDiscoveryStatus() }) { Text("Dismiss") }
                  }
                }
              }
            }
          }

          ZestoryCollapsibleSection(visible = state.hiddenRecipeIds.isNotEmpty()) {
            Column {
              Spacer(Modifier.height(6.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${state.hiddenRecipeIds.size} hidden recipe(s) excluded from Discover",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { state.hiddenRecipeIds.forEach { viewModel.unhideRecipe(it) } }) {
                  Text("Restore Hidden")
                }
              }
            }
          }

          Spacer(Modifier.height(10.dp))

          // Category Chips: Quick Meals, Healthy, Popular, Desserts, Breakfast, Lunch, Dinner, Snacks
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "chip_search_mode") {
              FilterChip(
                selected = showSearchWorkspace,
                onClick = { viewModel.setSearchActive(!showSearchWorkspace) },
                label = { Text("Search Workspace") },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ZestoryLeafGreenContainer,
                  selectedLabelColor = ZestoryForestGreenDeep,
                ),
                modifier = Modifier.testTag("discover_chip_search_workspace"),
              )
            }
            val quickTags = listOf(DietaryTag.QUICK, DietaryTag.HEALTHY, DietaryTag.POPULAR, DietaryTag.DESSERT)
            items(quickTags, key = { "tag_${it.name}" }) { tag ->
              FilterChip(
                selected = state.filter.dietaryTag == tag,
                onClick = { viewModel.selectDietaryTag(tag) },
                label = { Text(tag.label) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ZestoryLeafGreenContainer,
                  selectedLabelColor = ZestoryForestGreenDeep,
                ),
                modifier = Modifier.testTag("discover_chip_${tag.name}"),
              )
            }
            val mealChips = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK)
            items(mealChips, key = { "meal_${it.name}" }) { meal ->
              FilterChip(
                selected = state.filter.mealType == meal,
                onClick = { viewModel.selectMealType(meal) },
                label = { Text(meal.label) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ZestoryLeafGreenContainer,
                  selectedLabelColor = ZestoryForestGreenDeep,
                ),
                modifier = Modifier.testTag("discover_meal_chip_${meal.name}"),
              )
            }
          }

          // Expandable Multi-Filter Panel
          ZestoryCollapsibleSection(visible = state.isFilterPanelExpanded) {
            Card(
              shape = RoundedCornerShape(20.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .testTag("discover_filter_panel"),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Smart Filters", style = MaterialTheme.typography.titleMedium)
                  TextButton(onClick = { viewModel.clearFilters() }) {
                    Text("Reset All")
                  }
                }

                Text("Cuisine", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  state.availableCuisines.forEach { cuisine ->
                    FilterChip(
                      selected = state.filter.cuisine == cuisine,
                      onClick = { viewModel.selectCuisine(cuisine) },
                      label = { Text(cuisine) },
                    )
                  }
                }

                Text("Total Time", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  listOf(20, 30, 50).forEach { mins ->
                    FilterChip(
                      selected = state.filter.maxCookMinutes == mins,
                      onClick = { viewModel.selectMaxCookTime(mins) },
                      label = { Text("≤ ${mins}m") },
                    )
                  }
                }

                Text("Dietary Preferences", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  listOf(DietaryTag.VEGETARIAN, DietaryTag.VEGAN, DietaryTag.GLUTEN_FREE, DietaryTag.PESCATARIAN, DietaryTag.KETO).forEach { tag ->
                    FilterChip(
                      selected = state.filter.dietaryTag == tag,
                      onClick = { viewModel.selectDietaryTag(tag) },
                      label = { Text(tag.label) },
                    )
                  }
                }

                Text("Difficulty", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  RecipeDifficulty.entries.forEach { diff ->
                    FilterChip(
                      selected = state.filter.difficulty == diff,
                      onClick = { viewModel.selectDifficulty(diff) },
                      label = { Text(diff.label) },
                    )
                  }
                }

                Text("Ingredient Availability", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  AvailabilityFilter.entries.filter { it != AvailabilityFilter.ALL }.forEach { avail ->
                    FilterChip(
                      selected = state.filter.availabilityFilter == avail,
                      onClick = { viewModel.selectAvailabilityFilter(avail) },
                      label = { Text(avail.label) },
                    )
                  }
                }

                Text("Missing Ingredient Tolerance", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  listOf(0 to "0 missing", 2 to "≤ 2 missing", 4 to "≤ 4 missing").forEach { (count, label) ->
                    FilterChip(
                      selected = state.filter.maxMissingCount == count,
                      onClick = { viewModel.selectMaxMissing(count) },
                      label = { Text(label) },
                    )
                  }
                }
              }
            }
          }

          // Active Applied Filters Row
          val hasActiveFilters = state.filter.cuisine != null ||
            state.filter.mealType != null ||
            state.filter.maxCookMinutes != null ||
            state.filter.dietaryTag != null ||
            state.filter.difficulty != null ||
            state.filter.availabilityFilter != AvailabilityFilter.ALL ||
            state.filter.maxMissingCount != null

          ZestoryCollapsibleSection(visible = hasActiveFilters) {
            Column {
              Spacer(Modifier.height(8.dp))
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                state.filter.cuisine?.let { c ->
                  FilterChip(selected = true, onClick = { viewModel.selectCuisine(c) }, label = { Text("$c ×") })
                }
                state.filter.mealType?.let { m ->
                  FilterChip(selected = true, onClick = { viewModel.selectMealType(m) }, label = { Text("${m.label} ×") })
                }
                state.filter.dietaryTag?.let { d ->
                  FilterChip(selected = true, onClick = { viewModel.selectDietaryTag(d) }, label = { Text("${d.label} ×") })
                }
                state.filter.maxCookMinutes?.let { mins ->
                  FilterChip(selected = true, onClick = { viewModel.selectMaxCookTime(mins) }, label = { Text("≤ ${mins}m ×") })
                }
                state.filter.difficulty?.let { diff ->
                  FilterChip(selected = true, onClick = { viewModel.selectDifficulty(diff) }, label = { Text("${diff.label} ×") })
                }
                if (state.filter.availabilityFilter != AvailabilityFilter.ALL) {
                  FilterChip(
                    selected = true,
                    onClick = { viewModel.selectAvailabilityFilter(state.filter.availabilityFilter) },
                    label = { Text("${state.filter.availabilityFilter.label} ×") },
                  )
                }
                state.filter.maxMissingCount?.let { miss ->
                  FilterChip(selected = true, onClick = { viewModel.selectMaxMissing(miss) }, label = { Text("≤ $miss missing ×") })
                }
                TextButton(onClick = { viewModel.clearFilters() }) {
                  Text("Reset all")
                }
              }
            }
          }
        }
      }

      if (showSearchWorkspace) {
        item {
          ActiveSearchWorkspaceSection(
            state = state,
            onSelectSuggestion = { sug -> viewModel.submitSearch(sug) },
            onSelectHistory = { hist -> viewModel.submitSearch(hist.queryText, hist.mode) },
            onSelectSort = { opt -> viewModel.setSearchSort(opt) },
            onClearSimilar = { viewModel.clearSimilarFilter() },
            onOpenRecipeDetail = onOpenRecipeDetail,
            onToggleSave = { id, isSaved -> viewModel.toggleSave(id, isSaved) },
            onOpenFeedback = { recipe -> feedbackTargetRecipe = recipe },
            onAddToCollection = { recipe -> collectionPickerRecipe = recipe },
            onLoadMore = { viewModel.loadMoreSearchResults() },
            onClearAll = { viewModel.clearAllSearchAndFilters() },
          )
        }
      } else if (state.featuredMatch == null) {
        item {
          ZestoryStaggeredEntrance(entranceKey = "discover_empty_state", index = 0) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text("No matching recipes", style = MaterialTheme.typography.titleLarge)
              Spacer(Modifier.height(6.dp))
              Text(
                text = "Try adjusting your filters or missing-ingredient tolerance.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(Modifier.height(12.dp))
              TextButton(onClick = { viewModel.clearFilters() }) {
                Text("Clear Filters")
              }
            }
          }
        }
      } else {
        // Ingredient-Based Discovery Entry CTA
        item(key = "discover_ingredient_entry") {
          IngredientDiscoveryEntryCard(
            inventoryCount = state.inventoryIngredientNames.size,
            expiringNames = state.expiringIngredientNames,
            onOpenIngredientDiscovery = onOpenIngredientDiscovery,
            modifier = Modifier
              .padding(horizontal = 20.dp)
              .zestoryScrollItemMotion(listState, "discover_ingredient_entry"),
          )
        }

        // 1. Featured Best Ingredient Match
        state.featuredMatch?.let { featured ->
          item(key = "discover_featured") {
            FeaturedMatchCard(
              match = featured,
              hasActiveIngredients = state.selectedIngredients.isNotEmpty(),
              hasStrongMatch = state.hasStrongMatch,
              personalizationReason = state.recommendationReasonsByRecipeId[featured.recipe.id]?.firstOrNull(),
              feedbackSentiment = state.feedbackByRecipeId[featured.recipe.id] ?: 0,
              onFeedback = { sentiment -> viewModel.setRecommendationFeedback(featured.recipe.id, sentiment) },
              onOpenFeedbackSheet = { feedbackTargetRecipe = featured.recipe },
              onViewRecipe = { onOpenRecipeDetail(featured.recipe.id) },
              modifier = Modifier
                .padding(horizontal = 20.dp)
                .zestoryScrollItemMotion(listState, "discover_featured"),
            )
          }
        }

        // 2. Trending & Unexplored Picks (Honest local provenance)
        if (state.trendingEntries.isNotEmpty()) {
          item(key = "discover_trending") {
            Box(modifier = Modifier.zestoryScrollItemMotion(listState, "discover_trending")) {
              TrendingAndEmergingSection(
                entries = state.trendingEntries,
                savedIds = state.savedRecipeIds,
                onOpenRecipeDetail = onOpenRecipeDetail,
                onToggleSave = { id, saved -> viewModel.toggleSave(id, saved) },
              )
            }
          }
        }

        // 3. Popular Cuisines Quick Strip
        item {
          PopularCuisinesStrip(
            cuisines = state.availableCuisines,
            selectedCuisine = state.filter.cuisine,
            onSelectCuisine = { viewModel.selectCuisine(it) },
          )
        }

        // Native Ad Placement 1: Editorial Feed Strip (collapsed to 0 height unless loaded)
        val discoverFeedAd = adSlotStates[com.example.core.ads.AdPlacement.DISCOVER_FEED]
        if (discoverFeedAd is com.example.core.ads.AdSlotUiState.Loaded) {
          item(key = "ad_slot_discover_feed") {
            com.example.core.designsystem.components.ZestoryNativeAdSlot(
              placement = com.example.core.ads.AdPlacement.DISCOVER_FEED,
              currentRoute = com.example.core.navigation.ZestoryRoutes.DISCOVER,
              adManager = nativeAdManager,
              modifier = Modifier.padding(horizontal = 20.dp),
            )
          }
        }

        // 4. Two-column Recommended Recipe Grid
        item(key = "discover_recommended_grid") {
          Column(
            modifier = Modifier
              .padding(horizontal = 20.dp)
              .zestoryScrollItemMotion(listState, "discover_recommended_grid"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (state.personalizationEnabled) "Recommended For You" else "Recommended Recipes",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
              )
              if (state.personalizationEnabled) {
                Text(
                  text = "Safety & Diet First",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryForestGreen,
                )
              }
            }
            Spacer(Modifier.height(12.dp))
            val rows = state.gridMatches.chunked(gridColumns)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
              rows.forEach { rowItems ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  rowItems.forEach { match ->
                    val topReason = state.recommendationReasonsByRecipeId[match.recipe.id]?.firstOrNull()
                    val summary = when {
                      state.selectedIngredients.isNotEmpty() ->
                        "${match.availableRequiredCount}/${match.requiredCount} required (${match.availabilityPercent}%)"
                      topReason != null && state.personalizationEnabled -> topReason
                      else -> "${match.recipe.mealType.label} • ${match.recipe.totalMinutes}m"
                    }
                    EditorialRecipeCard(
                      title = match.recipe.title,
                      cuisine = match.recipe.cuisine,
                      cookMinutes = match.recipe.totalMinutes,
                      dietaryLabel = match.recipe.dietaryTags.firstOrNull()?.label,
                      availabilitySummary = summary,
                      imageRes = match.recipe.imageRes,
                      isSaved = match.recipe.id in state.savedRecipeIds,
                      onClick = { onOpenRecipeDetail(match.recipe.id) },
                      onToggleSave = { viewModel.toggleSave(match.recipe.id, match.recipe.id in state.savedRecipeIds) },
                      compact = true,
                      modifier = Modifier.weight(1f),
                      testTag = "discover_grid_card_${match.recipe.id}",
                    )
                  }
                  repeat((gridColumns - rowItems.size).coerceAtLeast(0)) {
                    Spacer(Modifier.weight(1f))
                  }
                }
              }
            }
          }
        }

        // 5. Curated Discover Collections (Seasonal, Weeknight, Beginner, Healthy, No-Oven, Regional)
        items(state.curatedCollections, key = { it.id }) { collection ->
          Box(
            modifier = Modifier
              .animateItem()
              .zestoryScrollItemMotion(listState, collection.id),
          ) {
            CuratedCollectionStrip(
              collection = collection,
              savedIds = state.savedRecipeIds,
              onOpenRecipeDetail = onOpenRecipeDetail,
              onToggleSave = { id, saved -> viewModel.toggleSave(id, saved) },
            )
          }
        }

        // Native Ad Placement 2: Between Curated Recipe Browsing and Recently Explored (zero height when failed/disabled)
        val recipeBrowsingAd = adSlotStates[com.example.core.ads.AdPlacement.RECIPE_BROWSING]
        if (state.curatedCollections.isNotEmpty() && recipeBrowsingAd is com.example.core.ads.AdSlotUiState.Loaded) {
          item(key = "ad_slot_recipe_browsing") {
            com.example.core.designsystem.components.ZestoryNativeAdSlot(
              placement = com.example.core.ads.AdPlacement.RECIPE_BROWSING,
              currentRoute = com.example.core.navigation.ZestoryRoutes.DISCOVER,
              adManager = nativeAdManager,
              modifier = Modifier.padding(horizontal = 20.dp),
            )
          }
        }

        // 6. Recently Explored
        if (state.recentlyViewedRecipes.isNotEmpty()) {
          item(key = "discover_recent_explored") {
            Box(modifier = Modifier.zestoryScrollItemMotion(listState, "discover_recent_explored")) {
              RecentlyExploredStrip(
                recipes = state.recentlyViewedRecipes,
                savedIds = state.savedRecipeIds,
                onOpenRecipeDetail = onOpenRecipeDetail,
                onToggleSave = { id, saved -> viewModel.toggleSave(id, saved) },
              )
            }
          }
        }

        // 7. More to Explore — Quick & Fresh
        item(key = "discover_quick_fresh") {
          val quickExploreRowState = rememberLazyListState()
          Column(
            modifier = Modifier.zestoryScrollItemMotion(listState, "discover_quick_fresh"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "More to Explore — Quick & Fresh",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() },
            )
            LazyRow(
              state = quickExploreRowState,
              contentPadding = PaddingValues(horizontal = 20.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              items(state.quickExplore, key = { "quick_${it.recipe.id}" }) { match ->
                EditorialRecipeCard(
                  title = match.recipe.title,
                  cuisine = match.recipe.cuisine,
                  cookMinutes = match.recipe.totalMinutes,
                  dietaryLabel = match.recipe.mealType.label,
                  availabilitySummary = if (state.selectedIngredients.isNotEmpty()) "${match.missingIngredients.size} missing" else null,
                  imageRes = match.recipe.imageRes,
                  isSaved = match.recipe.id in state.savedRecipeIds,
                  onClick = { onOpenRecipeDetail(match.recipe.id) },
                  onToggleSave = { viewModel.toggleSave(match.recipe.id, match.recipe.id in state.savedRecipeIds) },
                  compact = true,
                  modifier = Modifier
                    .width(204.dp)
                    .zestoryCarouselItemMotion(quickExploreRowState, "quick_${match.recipe.id}"),
                  testTag = "discover_explore_card_${match.recipe.id}",
                )
              }
            }
          }
        }
      }
    }

    ZestoryScrollToTopButton(
      listState = listState,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 18.dp, bottom = 18.dp),
    )
  }

  if (showAiStudio) {
    AiRecipeStudioSheet(
      operatingMode = state.aiState.operatingMode,
      isGenerating = state.aiState.isGenerating,
      aiStatusMessage = state.aiState.statusMessage,
      generatedResult = state.aiState.generatedResult,
      generatedProvenance = state.aiState.generatedProvenance,
      commandPlan = state.aiState.commandPlan,
      availableCuisines = state.availableCuisines,
      onGenerate = { req -> viewModel.generateRecipe(req) },
      onRegenerate = { req, goal -> viewModel.regenerateRecipe(req, goal) },
      onCancelGeneration = { viewModel.cancelRecipeGeneration() },
      onRunKitchenCommand = { cmd -> viewModel.runKitchenCommand(cmd) },
      onConfirmCommandPlan = { plan -> viewModel.confirmKitchenCommandPlan(plan) },
      onOpenGeneratedRecipe = { recipeId ->
        showAiStudio = false
        onOpenRecipeDetail(recipeId)
      },
      onOpenFullStudio = onOpenFullStudio,
      onDismiss = { showAiStudio = false },
    )
  }

  if (showVoiceSheet) {
    VoiceSearchModalSheet(
      initialQuery = state.filter.searchQuery,
      languageCode = "en",
      onApplyTranscript = { transcript -> viewModel.applyVoiceTranscript(transcript) },
      onDismiss = { showVoiceSheet = false },
    )
  }

  if (showPhotoSheet) {
    PhotoSearchModalSheet(
      visualAnalysis = state.visualSearchAnalysis,
      isAnalyzing = state.isAnalyzingVisual,
      onAnalyzePhotoUri = { uri, hint -> viewModel.analyzeVisualSearch(context, uri, hint) },
      onAnalyzeCueText = { hint -> viewModel.analyzeVisualCueTags(hint) },
      onToggleCandidate = { candId -> viewModel.toggleVisualCandidate(candId) },
      onConfirmVisualSearch = { viewModel.confirmVisualSearchIngredients() },
      onDismiss = {
        viewModel.dismissVisualSearch()
        showPhotoSheet = false
      },
    )
  }

  if (showHistorySheet) {
    SearchPrivacyAndHistorySheet(
      history = state.searchHistory,
      privacy = state.searchPrivacy,
      onToggleHistoryPaused = { viewModel.toggleSearchHistoryPaused(it) },
      onToggleVoiceHistory = { viewModel.toggleVoiceHistoryEnabled(it) },
      onToggleImageHistory = { viewModel.toggleImageHistoryEnabled(it) },
      onSelectHistoryQuery = { entry -> viewModel.submitSearch(entry.queryText, entry.mode) },
      onDeleteHistoryEntry = { viewModel.deleteSearchHistory(it) },
      onClearAllHistory = { viewModel.clearSearchHistory() },
      onDismiss = { showHistorySheet = false },
    )
  }

  feedbackTargetRecipe?.let { target ->
    DiscoveryFeedbackSheet(
      recipeTitle = target.title,
      onSubmitFeedback = { action, note -> viewModel.submitDiscoveryFeedback(target.id, action, note) },
      onDismiss = { feedbackTargetRecipe = null },
    )
  }

  collectionPickerRecipe?.let { target ->
    AddToCollectionPickerDialog(
      recipeTitle = target.title,
      collections = state.userCollections,
      onPickCollection = { colId -> viewModel.addRecipeToUserCollection(colId, target.id) },
      onDismiss = { collectionPickerRecipe = null },
    )
  }
}

@Composable
private fun FeaturedMatchCard(
  match: RecipeMatchResult,
  hasActiveIngredients: Boolean,
  hasStrongMatch: Boolean,
  personalizationReason: String?,
  feedbackSentiment: Int,
  onFeedback: (Int) -> Unit,
  onOpenFeedbackSheet: () -> Unit,
  onViewRecipe: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val motion = LocalZestoryMotionConfig.current
  val cardInteraction = remember { MutableInteractionSource() }
  val ctaInteraction = remember { MutableInteractionSource() }
  Card(
    modifier = modifier
      .fillMaxWidth()
      .zestoryPressScale(cardInteraction)
      .clip(RoundedCornerShape(24.dp))
      .clickable(
        interactionSource = cardInteraction,
        indication = androidx.compose.material3.ripple(),
        onClick = onViewRecipe,
      )
      .testTag("discover_featured_card"),
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(200.dp),
      ) {
        Image(
          painter = painterResource(id = match.recipe.imageRes),
          contentDescription = match.recipe.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
              ),
            ),
        )
        Surface(
          shape = RoundedCornerShape(50),
          color = ZestoryLeafGreen,
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(14.dp),
        ) {
          Text(
            text = when {
              hasStrongMatch -> "Best Ingredient Match • ${match.availabilityPercent}%"
              hasActiveIngredients -> "Flexible Pick • 0% Exact Match"
              else -> "Featured ${match.recipe.mealType.label}"
            },
            style = MaterialTheme.typography.labelMedium,
            color = ZestoryForestGreenDeep,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
        Column(
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(16.dp),
        ) {
          Text(
            text = match.recipe.title,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
          )
          Text(
            text = "${match.recipe.cuisine} • Total ${match.recipe.totalMinutes}m • ${match.recipe.difficulty.label}",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.9f),
          )
        }
      }

      Column(modifier = Modifier.padding(16.dp)) {
        if (hasActiveIngredients) {
          Text(
            text = "${match.availableRequiredCount} of ${match.requiredCount} required ingredients available",
            style = MaterialTheme.typography.labelLarge,
            color = ZestoryForestGreen,
          )
          if (match.hasUncertainIngredientInput) {
            Text(
              text = "Estimate — includes unconfirmed scanned items.",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryWarning,
            )
          }
          if (match.missingIngredients.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
              text = "Missing: ${match.missingIngredients.joinToString { it.name }}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          Text(
            text = match.recipe.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        personalizationReason?.let { reason ->
          Spacer(Modifier.height(6.dp))
          Text(
            text = "Why suggested: $reason",
            style = MaterialTheme.typography.labelMedium,
            color = ZestoryForestGreen,
          )
        }

        if (match.allergyWarnings.isNotEmpty()) {
          Spacer(Modifier.height(8.dp))
          Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
              Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = match.allergyWarnings.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryWarning,
              )
            }
          }
        }

        Spacer(Modifier.height(12.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Button(
            onClick = onViewRecipe,
            interactionSource = ctaInteraction,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .zestoryPressScale(ctaInteraction)
              .testTag("discover_featured_view_button"),
          ) {
            Text("View Recipe")
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          val upScale by animateFloatAsState(
            targetValue = if (feedbackSentiment > 0 && !motion.isReducedMotion) 1.12f else 1f,
            animationSpec = motion.snappySpring(),
            label = "discoverThumbUpScale",
          )
          val upTint by animateColorAsState(
            targetValue = if (feedbackSentiment > 0) ZestoryForestGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = motion.shortTween(),
            label = "discoverThumbUpTint",
          )
          IconButton(
            onClick = { onFeedback(+1) },
            modifier = Modifier.testTag("discover_featured_thumbs_up"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ThumbUp,
              contentDescription = "More recipes like this",
              tint = upTint,
              modifier = Modifier.graphicsLayer { scaleX = upScale; scaleY = upScale },
            )
          }
          val downScale by animateFloatAsState(
            targetValue = if (feedbackSentiment < 0 && !motion.isReducedMotion) 1.12f else 1f,
            animationSpec = motion.snappySpring(),
            label = "discoverThumbDownScale",
          )
          val downTint by animateColorAsState(
            targetValue = if (feedbackSentiment < 0) ZestoryWarning else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = motion.shortTween(),
            label = "discoverThumbDownTint",
          )
          IconButton(
            onClick = { onFeedback(-1) },
            modifier = Modifier.testTag("discover_featured_thumbs_down"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ThumbDown,
              contentDescription = "Fewer recipes like this",
              tint = downTint,
              modifier = Modifier.graphicsLayer { scaleX = downScale; scaleY = downScale },
            )
          }
          IconButton(
            onClick = onOpenFeedbackSheet,
            modifier = Modifier.testTag("discover_featured_more_feedback"),
          ) {
            Icon(
              imageVector = Icons.Outlined.MoreVert,
              contentDescription = "More discovery actions",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
