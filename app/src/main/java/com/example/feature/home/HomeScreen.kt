package com.example.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.components.ZestoryBrandMark
import com.example.core.designsystem.motion.ZestoryScrollToTopButton
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryCarouselItemMotion
import com.example.core.designsystem.motion.zestoryParallaxHeader
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.motion.zestoryScrollItemMotion
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.DietaryTag

private data class DiscoverCategoryChip(
  val label: String,
  val tag: DietaryTag?,
  val icon: ImageVector,
)

private val homeDiscoverCategories = listOf(
  DiscoverCategoryChip("Quick Meals", DietaryTag.QUICK, Icons.Outlined.FlashOn),
  DiscoverCategoryChip("Healthy", DietaryTag.HEALTHY, Icons.Outlined.Eco),
  DiscoverCategoryChip("Popular", DietaryTag.POPULAR, Icons.Outlined.LocalFireDepartment),
  DiscoverCategoryChip("Desserts", DietaryTag.DESSERT, Icons.Outlined.Cake),
  DiscoverCategoryChip("See All", null, Icons.Outlined.AutoAwesome),
)

@Composable
fun HomeScreen(
  viewModel: HomeViewModel,
  onOpenScanner: () -> Unit,
  onOpenManualEntry: () -> Unit,
  onOpenDiscoverWithTag: (DietaryTag?) -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onOpenProfile: () -> Unit,
  onOpenInventoryWorkspace: () -> Unit = {},
  onOpenAddInventory: () -> Unit = {},
  onOpenPlanning: (String) -> Unit = {},
  onOpenHouseholdHub: () -> Unit = {},
  onOpenFoodSafety: (String) -> Unit = {},
  onOpenAnalyticsHub: () -> Unit = {},
  onOpenCustomizeDashboard: () -> Unit = {},
  onOpenAssistant: () -> Unit = {},
  onOpenPersonalizationHub: () -> Unit = {},
  onOpenRecipeStudio: () -> Unit = {},
  onOpenCommandCenter: () -> Unit = {},
  onNavigateRoute: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val listState = rememberLazyListState()

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      state = listState,
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 860.dp),
      contentPadding = PaddingValues(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      // 1. Header
      item(key = "home_header") {
        ZestoryStaggeredEntrance(entranceKey = "home_header", index = 0) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f),
            ) {
              ZestoryBrandMark(size = 46.dp, cornerRadius = 13.dp)
              Spacer(Modifier.width(12.dp))
              Column {
                Text(
                  text = "${state.greeting}, ${state.userName}",
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                  text = "${state.activeWorkspaceName} • ${state.stagePreset.label}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            val profileInteraction = remember { MutableInteractionSource() }
            Surface(
              shape = CircleShape,
              color = ZestoryForestGreenSoft,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .zestoryPressScale(profileInteraction)
                .clip(CircleShape)
                .clickable(
                  interactionSource = profileInteraction,
                  indication = androidx.compose.material3.ripple(),
                  onClick = onOpenProfile,
                )
                .testTag("home_profile_avatar"),
            ) {
              Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Outlined.Person,
                  contentDescription = "Open Profile",
                  tint = ZestoryForestGreen,
                )
              }
            }
          }
        }
      }

      // 1b. Workspace Switcher & Household Collaboration Pill Strip
      item {
        ZestoryStaggeredEntrance(entranceKey = "home_workspace_strip", index = 1) {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            items(state.availableWorkspaces, key = { it.workspaceId ?: "personal" }) { scope ->
              val selected = state.activeWorkspaceId == scope.workspaceId
              FilterChip(
                selected = selected,
                onClick = { viewModel.switchWorkspace(scope.workspaceId) },
                label = { Text(scope.displayName) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ZestoryLeafGreenContainer,
                  selectedLabelColor = ZestoryForestGreen,
                ),
                modifier = Modifier.testTag("home_workspace_${scope.workspaceId ?: "personal"}"),
              )
            }
            item {
              OutlinedButton(
                onClick = onOpenHouseholdHub,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("home_open_household_hub"),
              ) {
                Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                  text = if (state.unreadHouseholdNotifications > 0) {
                    "Households (${state.unreadHouseholdNotifications})"
                  } else {
                    "Households"
                  },
                )
              }
            }
          }
        }
      }

      // 1c. Kitchen Intelligence Quick Bar (Analytics Hub, Customize, Assistant, Refresh)
      item {
        ZestoryStaggeredEntrance(entranceKey = "home_intel_bar", index = 2) {
          Card(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = ZestoryForestGreenSoft),
          ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Kitchen Intelligence",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = ZestoryForestGreen,
                )
                Text(
                  text = if (state.isOfflineMode) "Offline local analytics • ${state.visibleWidgets.size} active widgets" else "${state.visibleWidgets.size} active widgets",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryMutedText,
                )
              }
              IconButton(
                onClick = { viewModel.refreshDashboard() },
                modifier = Modifier.testTag("home_refresh_dashboard_button"),
              ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh dashboard", tint = ZestoryForestGreen)
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onOpenCommandCenter,
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("home_open_command_center_button"),
              ) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Command Center")
              }
              OutlinedButton(
                onClick = onOpenAnalyticsHub,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("home_open_analytics_hub_button"),
              ) {
                Icon(Icons.Outlined.Analytics, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
                Spacer(Modifier.width(6.dp))
                Text("Analytics Hub", color = ZestoryForestGreen)
              }
              OutlinedButton(
                onClick = onOpenCustomizeDashboard,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("home_customize_dashboard_button"),
              ) {
                Icon(Icons.Outlined.DashboardCustomize, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
                Spacer(Modifier.width(6.dp))
                Text("Customize", color = ZestoryForestGreen)
              }
              OutlinedButton(
                onClick = onOpenAssistant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("home_open_assistant_button"),
              ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
                Spacer(Modifier.width(6.dp))
                Text("Assistant", color = ZestoryForestGreen)
              }
              OutlinedButton(
                onClick = onOpenPersonalizationHub,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("home_open_personalization_button"),
              ) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
                Spacer(Modifier.width(6.dp))
                Text("Personalize", color = ZestoryForestGreen)
              }
              OutlinedButton(
                onClick = onOpenRecipeStudio,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("home_open_recipe_studio_button"),
              ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
                Spacer(Modifier.width(6.dp))
                Text("Recipe Studio", color = ZestoryForestGreen)
              }
            }
          }
        }
        }
      }

      // 2. Hero Scan Card
      item(key = "home_hero_scan") {
        ZestoryStaggeredEntrance(
          entranceKey = "home_hero_scan",
          index = 3,
          modifier = Modifier.zestoryScrollItemMotion(listState, "home_hero_scan"),
        ) {
          Card(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
          ) {
            Column {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(168.dp)
                  .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)),
              ) {
                com.example.core.designsystem.components.ZestoryFoodImage(
                  title = "Fresh kitchen ingredients ready to scan",
                  imageRes = R.drawable.img_hero_kitchen,
                  modifier = Modifier
                    .fillMaxSize()
                    .zestoryParallaxHeader(listState = listState, heroItemIndex = 3, factor = 0.28f, maxShiftPx = 44f),
                )
                Box(
                  modifier = Modifier
                    .fillMaxSize()
                    .background(
                      Brush.verticalGradient(
                        colors = listOf(
                          Color.Transparent,
                          ZestoryForestGreenDeep.copy(alpha = 0.72f),
                        ),
                      ),
                    ),
                )
                Column(
                  modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp),
                ) {
                  Text(
                    text = "What's in your kitchen?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                  )
                }
              }

              Column(modifier = Modifier.padding(18.dp)) {
                Text(
                  text = "Scan your ingredients and discover delicious meals you can make right now.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                val scanBtnInteraction = remember { MutableInteractionSource() }
                Button(
                  onClick = onOpenScanner,
                  interactionSource = scanBtnInteraction,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .zestoryPressScale(scanBtnInteraction)
                    .testTag("home_scan_food_button"),
                  shape = RoundedCornerShape(14.dp),
                  colors = ButtonDefaults.buttonColors(
                    containerColor = ZestoryForestGreen,
                    contentColor = Color.White,
                  ),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                  )
                  Spacer(Modifier.width(10.dp))
                  Text(
                    text = "Scan Your Food",
                    style = MaterialTheme.typography.titleMedium,
                  )
                }
                Spacer(Modifier.height(10.dp))
                val manualBtnInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                  onClick = onOpenManualEntry,
                  interactionSource = manualBtnInteraction,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .zestoryPressScale(manualBtnInteraction)
                    .testTag("home_manual_ingredients_button"),
                  shape = RoundedCornerShape(14.dp),
                  border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.35f)),
                  colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ZestoryForestGreen,
                  ),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AddCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "Add Ingredients Manually",
                    style = MaterialTheme.typography.labelLarge,
                  )
                }
              }
            }
          }
        }
      }

      // 3. Configurable Dashboard Widgets (ordered, toggled, resized & persisted per workspace)
      items(state.visibleWidgets, key = { it.widgetType.name }) { widgetCfg ->
        Box(
          modifier = Modifier
            .animateItem()
            .zestoryScrollItemMotion(listState, widgetCfg.widgetType.name),
        ) {
          HomeDashboardWidgetCard(
            config = widgetCfg,
            state = state,
            onToggleCollapse = { viewModel.toggleWidgetCollapsed(widgetCfg.widgetType) },
            onDismissInsight = { key -> viewModel.dismissInsight(key) },
            onSnoozeInsight = { key -> viewModel.snoozeInsight(key) },
            onRateInsight = { key, useful -> viewModel.markInsightHelpful(key, useful) },
            onOpenRoute = onNavigateRoute,
            onOpenRecipeDetail = onOpenRecipeDetail,
            onOpenInventoryWorkspace = onOpenInventoryWorkspace,
            onOpenAddInventory = onOpenAddInventory,
            onOpenPlanning = onOpenPlanning,
            onOpenFoodSafety = onOpenFoodSafety,
            onOpenHouseholdHub = onOpenHouseholdHub,
            onOpenDiscover = onOpenDiscoverWithTag,
            onShowMoreActivity = { viewModel.showMoreActivity() },
          )
        }
      }

      // 4. Discover Recipes Categories
      item(key = "home_discover_cats") {
        ZestoryStaggeredEntrance(
          entranceKey = "home_discover_cats",
          index = 4,
          modifier = Modifier.zestoryScrollItemMotion(listState, "home_discover_cats"),
        ) {
          Column {
            Text(
              text = "Discover Recipes",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() },
            )
            Spacer(Modifier.height(12.dp))
            LazyRow(
              contentPadding = PaddingValues(horizontal = 20.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(homeDiscoverCategories, key = { it.label }) { item ->
                val chipInteraction = remember(item.label) { MutableInteractionSource() }
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.surface,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .zestoryPressScale(chipInteraction)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(
                      interactionSource = chipInteraction,
                      indication = androidx.compose.material3.ripple(),
                    ) { onOpenDiscoverWithTag(item.tag) }
                    .testTag("home_discover_chip_${item.label}"),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                  ) {
                    Icon(
                      imageVector = item.icon,
                      contentDescription = null,
                      tint = if (item.tag == null) ZestoryLeafGreen else ZestoryForestGreen,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                      text = item.label,
                      style = MaterialTheme.typography.labelLarge,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                }
              }
            }
          }
        }
      }

      // 5. Recommended For You
      item(key = "home_recommended") {
        val recommendedRowState = rememberLazyListState()
        Column(modifier = Modifier.zestoryScrollItemMotion(listState, "home_recommended")) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = "Recommended For You",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
              )
              if (!com.example.core.common.AppConfig.isBackendConfigured) {
                Surface(
                  shape = RoundedCornerShape(50),
                  color = ZestoryForestGreenSoft,
                ) {
                  Text(
                    text = "Sample Catalog",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }
            TextButton(onClick = { onOpenDiscoverWithTag(null) }) {
              Text(
                text = "Explore",
                style = MaterialTheme.typography.labelLarge,
                color = ZestoryForestGreen,
              )
            }
          }
          Spacer(Modifier.height(8.dp))
          LazyRow(
            state = recommendedRowState,
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            items(state.recommendedRecipes, key = { it.id }) { recipe ->
              val warnings = state.allergyWarningsByRecipeId[recipe.id].orEmpty()
              Column(
                modifier = Modifier
                  .width(248.dp)
                  .zestoryCarouselItemMotion(recommendedRowState, recipe.id),
              ) {
                EditorialRecipeCard(
                  title = recipe.title,
                  cuisine = recipe.cuisine,
                  cookMinutes = recipe.cookMinutes,
                  dietaryLabel = recipe.dietaryTags.firstOrNull()?.label,
                  availabilitySummary = if (warnings.isNotEmpty()) null else recipe.difficulty.label,
                  imageRes = recipe.imageRes,
                  isSaved = recipe.id in state.savedRecipeIds,
                  onClick = { onOpenRecipeDetail(recipe.id) },
                  onToggleSave = { viewModel.toggleSave(recipe.id, recipe.id in state.savedRecipeIds) },
                  testTag = "home_recommended_card_${recipe.id}",
                )
                if (warnings.isNotEmpty()) {
                  Spacer(Modifier.height(6.dp))
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ZestoryWarningContainer,
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = ZestoryWarning,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(Modifier.width(6.dp))
                      Text(
                        text = warnings.first(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ZestoryWarning,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      // 6. Recently Viewed (hidden completely when empty)
      if (state.recentlyViewedRecipes.isNotEmpty()) {
        item(key = "home_recent") {
          val recentRowState = rememberLazyListState()
          Column(modifier = Modifier.zestoryScrollItemMotion(listState, "home_recent")) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Recently Viewed",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
              )
              TextButton(
                onClick = { viewModel.clearRecentlyViewed() },
                modifier = Modifier.testTag("home_clear_history_button"),
              ) {
                Text(
                  text = "Clear",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(
              state = recentRowState,
              contentPadding = PaddingValues(horizontal = 20.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              items(state.recentlyViewedRecipes, key = { "recent_${it.id}" }) { recipe ->
                EditorialRecipeCard(
                  title = recipe.title,
                  cuisine = recipe.cuisine,
                  cookMinutes = recipe.cookMinutes,
                  dietaryLabel = null,
                  availabilitySummary = null,
                  imageRes = recipe.imageRes,
                  isSaved = recipe.id in state.savedRecipeIds,
                  onClick = { onOpenRecipeDetail(recipe.id) },
                  onToggleSave = { viewModel.toggleSave(recipe.id, recipe.id in state.savedRecipeIds) },
                  compact = true,
                  modifier = Modifier
                    .width(196.dp)
                    .zestoryCarouselItemMotion(recentRowState, "recent_${recipe.id}"),
                  testTag = "home_recent_card_${recipe.id}",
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
}
