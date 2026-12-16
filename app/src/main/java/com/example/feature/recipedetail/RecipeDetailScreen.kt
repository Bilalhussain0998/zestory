package com.example.feature.recipedetail

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.components.ZestoryDishVisualShowcase
import com.example.core.designsystem.components.ZestoryFoodImage
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryAnimatedIntCounter
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.LocalAccessibilityPreferences
import com.example.core.designsystem.theme.LocalFoodVisualizationProvider
import com.example.core.designsystem.theme.LocalVisualizationPreferences
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.intelligence.AdaptiveRecommendationEngine
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.RecipeIngredientStockMatch
import com.example.core.inventory.RecipeInventoryCheck
import com.example.core.model.ConvertedMeasurement
import com.example.core.model.DiscoveryFeedbackType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealSlotType
import com.example.core.model.RecipeIngredient
import com.example.core.visualization.ResolvedDishVisual
import com.example.core.visualization.VisualizationTier

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
  viewModel: RecipeDetailViewModel,
  onNavigateBack: () -> Unit,
  onStartCooking: (String) -> Unit,
  onOpenRecipeDetail: (String) -> Unit = {},
  onOpenRecipeEditor: (String) -> Unit = {},
  activeCookingSession: com.example.core.model.CookingSessionState? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val recipe = state.recipe
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val listState = rememberLazyListState()
  val motion = LocalZestoryMotionConfig.current

  val parallaxOffset by remember(motion.allowParallax) {
    derivedStateOf {
      if (motion.allowParallax && listState.firstVisibleItemIndex == 0) {
        listState.firstVisibleItemScrollOffset * 0.35f
      } else 0f
    }
  }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  if (recipe == null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Recipe not found", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onNavigateBack) { Text("Back") }
      }
    }
    return
  }

  var overrideTarget by remember { mutableStateOf<RecipeIngredient?>(null) }
  var showCustomServingsDialog by remember { mutableStateOf(false) }
  var showAiToolsSheet by remember { mutableStateOf(false) }
  var showPlanMealDialog by remember { mutableStateOf(false) }
  var showCollectionDialog by remember { mutableStateOf(false) }
  var showReportDialog by remember { mutableStateOf(false) }
  var showShareExportDialog by remember { mutableStateOf(false) }
  var showStudioExtras by remember { mutableStateOf(false) }
  var interactiveHeroMode by remember(recipe.id) { mutableStateOf(false) }

  val visualizationProvider = LocalFoodVisualizationProvider.current
  val visualizationPrefs = LocalVisualizationPreferences.current
  val accessibilityPrefs = LocalAccessibilityPreferences.current
  val resolvedVisual by androidx.compose.runtime.produceState<ResolvedDishVisual?>(
    initialValue = null,
    recipe,
    visualizationProvider,
    visualizationPrefs,
    accessibilityPrefs,
  ) {
    value = visualizationProvider?.let { provider ->
      runCatching {
        provider.resolveDishVisual(
          recipe = recipe,
          visualizationPreferences = visualizationPrefs,
          accessibilityPreferences = accessibilityPrefs,
        )
      }.getOrNull()
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = { viewModel.addMissingToShoppingList() },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.height(52.dp).testTag("detail_add_shopping_button"),
          ) {
            Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (state.missingIngredients.isNotEmpty()) "Add Missing" else "Shop All")
          }
          val startCookingInteraction = remember { MutableInteractionSource() }
          Button(
            onClick = { onStartCooking(recipe.id) },
            interactionSource = startCookingInteraction,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .weight(1f)
              .height(52.dp)
              .zestoryPressScale(startCookingInteraction)
              .testTag("detail_start_cooking_button"),
          ) {
            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              text = if (activeCookingSession != null && activeCookingSession.recipeId == recipe.id) {
                "Resume Step ${activeCookingSession.currentStepIndex + 1}"
              } else {
                "Start Cooking"
              },
              style = MaterialTheme.typography.titleMedium,
            )
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(bottom = innerPadding.calculateBottomPadding()),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        state = listState,
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 840.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
      ) {
        // Hybrid Hero Visual (2D Photography, Layered 2.5D Depth, or Interactive 3D GLB)
        item {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(290.dp),
          ) {
            val heroResolved = resolvedVisual
            AnimatedContent(
              targetState = interactiveHeroMode && heroResolved != null,
              modifier = Modifier.fillMaxSize(),
              transitionSpec = {
                if (motion.isReducedMotion) {
                  androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                } else {
                  fadeIn(motion.mediumTween()) togetherWith fadeOut(motion.shortTween())
                }
              },
              label = "detailHeroMode",
            ) { isInteractive ->
              if (isInteractive && heroResolved != null) {
                ZestoryDishVisualShowcase(
                  resolvedVisual = heroResolved,
                  showModeBadge = false,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                ZestoryFoodImage(
                  title = recipe.title,
                  imageRes = heroResolved?.imageAsset?.fallbackDrawableRes ?: recipe.imageRes,
                  remoteImageUrl = heroResolved?.imageAsset?.remoteImageUrl,
                  qualityTier = visualizationPrefs.qualityTier,
                  modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = parallaxOffset },
                )
              }
            }
            if (!interactiveHeroMode) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      colors = listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                  ),
              )
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("detail_back_button")) {
                  Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (heroResolved != null && heroResolved.selectedTier != VisualizationTier.PHOTOGRAPHY_2D) {
                  Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                      .clip(RoundedCornerShape(50))
                      .clickable { interactiveHeroMode = !interactiveHeroMode }
                      .testTag("detail_hero_visual_mode_toggle"),
                  ) {
                    Text(
                      text = if (interactiveHeroMode) "Photo" else heroResolved.selectedTier.label,
                      style = MaterialTheme.typography.labelMedium,
                      color = Color.White,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                  }
                }
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                  IconButton(
                    onClick = { showShareExportDialog = true },
                    modifier = Modifier.testTag("detail_share_button"),
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share or export recipe", tint = Color.White)
                  }
                }
                val saveScale by animateFloatAsState(
                  targetValue = if (state.isSaved && !motion.isReducedMotion) 1.15f else 1f,
                  animationSpec = motion.snappySpring(),
                  label = "detailSaveScale",
                )
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                  IconButton(onClick = { viewModel.toggleSave() }, modifier = Modifier.testTag("detail_save_button")) {
                    AnimatedContent(
                      targetState = state.isSaved,
                      transitionSpec = { motion.statusContentTransform() },
                      label = "detailSaveIcon",
                    ) { saved ->
                      Icon(
                        imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (saved) "Remove from saved" else "Save recipe",
                        tint = Color.White,
                        modifier = Modifier.graphicsLayer {
                          scaleX = saveScale
                          scaleY = saveScale
                        },
                      )
                    }
                  }
                }
              }
            }

            if (!interactiveHeroMode) {
              Column(
                modifier = Modifier
                  .align(Alignment.BottomStart)
                  .padding(20.dp),
              ) {
                Text(recipe.title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(
                  text = "${recipe.cuisine} • ${recipe.mealType.label} • Prep ${recipe.prepMinutes}m • Cook ${recipe.cookMinutes}m • Total ${recipe.totalMinutes}m • ${recipe.difficulty.label}",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White.copy(alpha = 0.92f),
                )
              }
            }
          }
        }

        // Allergy / Dietary Safety Banners
        if (state.allergyWarnings.isNotEmpty() || recipe.dietaryTags.any { it.requiresVerificationNotice }) {
          item {
            Column(
              modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (state.allergyWarnings.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ZestoryWarningContainer) {
                  Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning)
                    Spacer(Modifier.width(10.dp))
                    Text(
                      text = "Allergy Alert: ${state.allergyWarnings.joinToString(", ")}. Never assume unverified ingredients are allergy-safe.",
                      style = MaterialTheme.typography.bodySmall,
                      color = ZestoryWarning,
                    )
                  }
                }
              }
              val verificationTags = recipe.dietaryTags.filter { it.requiresVerificationNotice }
              if (verificationTags.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft) {
                  Text(
                    text = "Dietary note (${verificationTags.joinToString { it.label }}): Always verify packaged ingredients and brands before cooking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZestoryForestGreen,
                    modifier = Modifier.padding(12.dp),
                  )
                }
              }
            }
          }
        }

        // Subtitle, Estimated Nutrition, Equipment & AI Alternative button
        item {
          Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(recipe.subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))

            (state.nutritionAnalysis)?.let { nutr ->
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
              ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                  Text(
                    text = "Nutrition estimate / serving: ~${nutr.perServing.caloriesPerServing} kcal • P ${nutr.perServing.proteinGrams}g • C ${nutr.perServing.carbsGrams}g • F ${nutr.perServing.fatGrams}g",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "Whole batch (${nutr.servings} servings): ~${nutr.wholeRecipeCalories} kcal • ${nutr.disclaimer}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
                  )
                }
              }
              Spacer(Modifier.height(10.dp))
            }

            if (recipe.equipment.isNotEmpty()) {
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recipe.equipment.forEach { eq ->
                  AssistChip(onClick = {}, label = { Text(eq) })
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = recipe.sourceAttribution,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                  onClick = { showCollectionDialog = true },
                  modifier = Modifier.testTag("detail_collection_button"),
                ) {
                  Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save to collection", modifier = Modifier.size(18.dp))
                }
                IconButton(
                  onClick = { showReportDialog = true },
                  modifier = Modifier.testTag("detail_report_button"),
                ) {
                  Icon(Icons.Outlined.Flag, contentDescription = "Report recipe issue", modifier = Modifier.size(18.dp))
                }
                TextButton(
                  onClick = { onOpenRecipeEditor(recipe.id) },
                  modifier = Modifier.testTag("detail_edit_recipe_button"),
                ) {
                  Text("Edit")
                }
                TextButton(
                  onClick = { showPlanMealDialog = true },
                  modifier = Modifier.testTag("detail_plan_meal_button"),
                ) {
                  Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Plan")
                }
                TextButton(
                  onClick = { showAiToolsSheet = true },
                  modifier = Modifier.testTag("detail_ai_alternative_button"),
                ) {
                  Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("AI Tools")
                }
              }
            }
            TextButton(
              onClick = { showStudioExtras = !showStudioExtras },
              modifier = Modifier.testTag("detail_toggle_studio_insights_button"),
            ) {
              Text(if (showStudioExtras) "Hide 2.5D Preview & Nutrition Breakdown" else "Show 2.5D Dish Preview & Nutrition Breakdown")
            }
            ZestoryCollapsibleSection(visible = showStudioExtras) {
              Column {
                Spacer(Modifier.height(8.dp))
                state.threeDCapability?.let { cap ->
                  com.example.feature.studio.DishPreview25DCard(
                    recipe = recipe,
                    variants = state.visualVariants,
                    capability = cap,
                    onRegenerateVisuals = { viewModel.requestVisualGuidance() },
                    resolvedVisual = resolvedVisual,
                  )
                  Spacer(Modifier.height(10.dp))
                }
                state.validationBreakdown?.let { breakdown ->
                  com.example.feature.studio.RecipeValidationBreakdownCard(breakdown = breakdown)
                }
              }
            }
          }
        }

        // Serving Size Stepper + Presets (1, 2, 4, 6, 8) + Custom Count
        item {
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp),
          ) {
            Column(modifier = Modifier.padding(14.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column {
                  Text("Servings", style = MaterialTheme.typography.titleMedium)
                  if (state.servings != recipe.defaultServings) {
                    Text(
                      text = "Auto-scaled from original ${recipe.defaultServings} servings",
                      style = MaterialTheme.typography.labelSmall,
                      color = ZestoryForestGreen,
                    )
                  }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                  IconButton(
                    onClick = { viewModel.setServings(state.servings - 1) },
                    modifier = Modifier.testTag("detail_servings_minus"),
                  ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease servings")
                  }
                  ZestoryAnimatedIntCounter(
                    value = state.servings,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                      .clickable { showCustomServingsDialog = true }
                      .padding(horizontal = 8.dp),
                  )
                  IconButton(
                    onClick = { viewModel.setServings(state.servings + 1) },
                    modifier = Modifier.testTag("detail_servings_plus"),
                  ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase servings")
                  }
                }
              }
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 4, 6, 8).forEach { preset ->
                  FilterChip(
                    selected = state.servings == preset,
                    onClick = { viewModel.setServings(preset) },
                    label = { Text("$preset") },
                    modifier = Modifier.testTag("detail_serving_preset_$preset"),
                  )
                }
                FilterChip(
                  selected = state.servings !in listOf(1, 2, 4, 6, 8),
                  onClick = { showCustomServingsDialog = true },
                  label = { Text("Custom") },
                  modifier = Modifier.testTag("detail_serving_custom"),
                )
              }
              state.scalingReport?.scalingWarnings?.takeIf { it.isNotEmpty() }?.let { scaleWarns ->
                Spacer(Modifier.height(8.dp))
                scaleWarns.forEach { warn ->
                  Text("• $warn", style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                }
              }
            }
          }
        }

        // Ingredients Header & Sections (Available vs Missing)
        item {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Ingredients (${recipe.ingredients.size})",
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "Session checklist only (does not alter inventory). Tap an item to override quantity.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            TextButton(
              onClick = { viewModel.openPostCookDeductionPreview() },
              modifier = Modifier.testTag("detail_log_used_stock_button"),
            ) {
              Text("Log Used Stock")
            }
          }
        }

        if (state.availableIngredients.isNotEmpty()) {
          item {
            Text(
              text = "Available Ingredients (${state.availableIngredients.size})",
              style = MaterialTheme.typography.labelLarge,
              color = ZestoryForestGreen,
              modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
          }
          items(state.availableIngredients, key = { "avail_${it.id}" }) { ing ->
            IngredientCheckRow(
              ingredient = ing,
              localizedName = state.localizedIngredientNamesById[ing.id] ?: ing.name,
              convertedMeasurement = state.convertedMeasurementsByIngredientId[ing.id],
              showOriginalUnits = state.showOriginalUnits,
              baseServings = recipe.defaultServings,
              targetServings = state.servings,
              isChecked = ing.id in state.checkedPrepIds,
              manualOverride = state.manualQuantityOverrides[ing.id],
              isAvailable = true,
              inventoryCheck = state.inventoryChecksByIngredientId[ing.id],
              onToggleCheck = { viewModel.togglePrepCheck(ing.id) },
              onEditOverride = { overrideTarget = ing },
              onAddSingleToShopping = null,
            )
          }
        }

        if (state.missingIngredients.isNotEmpty()) {
          item {
            Text(
              text = if (state.availableIngredients.isNotEmpty()) {
                "Missing Ingredients (${state.missingIngredients.size})"
              } else {
                "Ingredients Needed (${state.missingIngredients.size})"
              },
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
          }
          items(state.missingIngredients, key = { "miss_${it.id}" }) { ing ->
            IngredientCheckRow(
              ingredient = ing,
              localizedName = state.localizedIngredientNamesById[ing.id] ?: ing.name,
              convertedMeasurement = state.convertedMeasurementsByIngredientId[ing.id],
              showOriginalUnits = state.showOriginalUnits,
              baseServings = recipe.defaultServings,
              targetServings = state.servings,
              isChecked = ing.id in state.checkedPrepIds,
              manualOverride = state.manualQuantityOverrides[ing.id],
              isAvailable = false,
              inventoryCheck = state.inventoryChecksByIngredientId[ing.id],
              onToggleCheck = { viewModel.togglePrepCheck(ing.id) },
              onEditOverride = { overrideTarget = ing },
              onAddSingleToShopping = { viewModel.addSingleMissingToShoppingList(ing) },
            )
          }
        }

        // Instructions
        item {
          Text(
            text = "Cooking Instructions",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
          )
        }

        items(recipe.steps, key = { "step_${it.stepNumber}" }) { step ->
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 5.dp),
          ) {
            Column(modifier = Modifier.padding(16.dp)) {
              step.imageRes?.let { imgRes ->
                Image(
                  painter = painterResource(id = imgRes),
                  contentDescription = step.title,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.height(12.dp))
              }
              Row(verticalAlignment = Alignment.Top) {
                Surface(shape = CircleShape, color = ZestoryForestGreen) {
                  Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    Text("${step.stepNumber}", style = MaterialTheme.typography.labelLarge, color = Color.White)
                  }
                }
                Spacer(Modifier.width(12.dp))
                val (adaptedText, adaptedNote) = AdaptiveRecommendationEngine.adaptStepForCookingPreference(
                  step = step,
                  detailLevel = state.instructionDetailLevel,
                  targetTempUnit = state.temperatureUnit,
                )
                Column {
                  Text(step.title, style = MaterialTheme.typography.titleMedium)
                  Spacer(Modifier.height(4.dp))
                  Text(adaptedText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  adaptedNote?.let { note ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                      text = "Technique: $note",
                      style = MaterialTheme.typography.labelMedium,
                      color = ZestoryForestGreen,
                    )
                  }
                  val timeBadge = step.suggestedTimerSeconds?.let { "${it / 60} min timer" }
                    ?: step.estimatedMinutes?.let { "~$it min" }
                  timeBadge?.let { label ->
                    Spacer(Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(8.dp), color = ZestoryLeafGreenContainer) {
                      Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = ZestoryForestGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (state.similarRecipes.isNotEmpty()) {
          item {
            Column(
              modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "Similar Recipes You May Like",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp),
              )
              LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                items(state.similarRecipes, key = { "sim_${it.id}" }) { sim ->
                  EditorialRecipeCard(
                    title = sim.title,
                    cuisine = sim.cuisine,
                    cookMinutes = sim.totalMinutes,
                    dietaryLabel = sim.mealType.label,
                    availabilitySummary = "${sim.ingredients.size} ingredients",
                    imageRes = sim.imageRes,
                    isSaved = false,
                    onClick = { onOpenRecipeDetail(sim.id) },
                    onToggleSave = {},
                    compact = true,
                    modifier = Modifier.width(196.dp),
                    testTag = "detail_similar_card_${sim.id}",
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  overrideTarget?.let { target ->
    var customQty by remember(target.id) {
      mutableStateOf(state.manualQuantityOverrides[target.id].orEmpty())
    }
    AlertDialog(
      onDismissRequest = { overrideTarget = null },
      title = { Text("Override Quantity: ${target.name}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val original = RecipeQuantityFormatter.formatScaledQuantity(
            target.baseQuantity,
            recipe.defaultServings,
            recipe.defaultServings,
            target.unit,
          )
          Text(
            text = "Original (${recipe.defaultServings} servings): $original",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = customQty,
            onValueChange = { customQty = it },
            label = { Text("Custom quantity (blank restores auto-scale)") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.overrideIngredientQuantity(target.id, customQty)
            overrideTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Apply") }
      },
      dismissButton = {
        TextButton(onClick = { overrideTarget = null }) { Text("Cancel") }
      },
    )
  }

  if (showCustomServingsDialog) {
    var countInput by remember { mutableStateOf(state.servings.toString()) }
    AlertDialog(
      onDismissRequest = { showCustomServingsDialog = false },
      title = { Text("Custom Serving Count") },
      text = {
        OutlinedTextField(
          value = countInput,
          onValueChange = { countInput = it.filter { ch -> ch.isDigit() } },
          label = { Text("Servings (1–24)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            countInput.toIntOrNull()?.let { viewModel.setServings(it) }
            showCustomServingsDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Apply") }
      },
      dismissButton = {
        TextButton(onClick = { showCustomServingsDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showAiToolsSheet) {
    RecipeAiToolsSheet(
      recipe = recipe,
      operatingMode = state.aiOperatingMode,
      aiToolStatus = state.aiToolStatus,
      substitutions = state.substitutions,
      substitutionTarget = state.substitutionTarget,
      versionHistory = state.versionHistory,
      isTranslatedActive = state.activeTranslation != null,
      translatedLanguageCode = state.activeTranslation?.targetLanguageCode,
      visualGuidance = state.visualGuidance,
      onRequestSubstitutions = { ing -> viewModel.requestSubstitutions(ing) },
      onConfirmSubstitution = { orig, opt -> viewModel.confirmSubstitution(orig, opt) },
      onRequestEdit = { op, from, to, cuisine -> viewModel.requestSelectiveEdit(op, from, to, cuisine) },
      onRestoreVersion = { ver -> viewModel.restoreRecipeVersion(ver) },
      onTranslate = { lang -> viewModel.translateRecipe(lang) },
      onRevertTranslation = { viewModel.revertTranslation() },
      onRequestVisualGuidance = { viewModel.requestVisualGuidance() },
      onDismiss = { showAiToolsSheet = false },
    )
  }
  if (state.showPostCookPreview) {
    AlertDialog(
      onDismissRequest = { viewModel.dismissPostCookDeductionPreview() },
      title = { Text("Confirm Inventory Deductions") },
      text = {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().height(280.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          item {
            Text(
              text = "Review and confirm exact quantities consumed from earliest-expiring packages. Nothing changes unless you confirm.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          items(state.proposedDeductions, key = { it.id }) { ded ->
            var qtyInput by remember(ded.id, ded.suggestedDeductQuantity) {
              mutableStateOf(ded.suggestedDeductQuantity?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty())
            }
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(
                    checked = ded.isSelected,
                    onCheckedChange = { viewModel.toggleProposedDeduction(ded.id) },
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text("${ded.inventoryItemName} (${ded.batchLabel})", style = MaterialTheme.typography.labelLarge)
                    Text(
                      text = "In stock: ${ded.currentQuantity?.let { InventoryUnitAggregator.formatDecimal(it) } ?: "?"} ${ded.unit}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                ded.uncertaintyNote?.let { note ->
                  Text(note, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                }
                OutlinedTextField(
                  value = qtyInput,
                  onValueChange = {
                    qtyInput = it
                    viewModel.updateProposedDeductionQuantity(ded.id, it)
                  },
                  label = { Text("Deduct (${ded.unit.ifBlank { "qty" }})") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmPostCookDeductions() },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("detail_confirm_deduction_button"),
        ) { Text("Confirm Deduction") }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissPostCookDeductionPreview() }) { Text("Cancel") }
      },
    )
  }

  if (showPlanMealDialog) {
    val today = remember { LocalDateHelper.todayKey() }
    val dateChoices = remember(today) { (0..6).map { LocalDateHelper.plusDays(today, it) } }
    var chosenDate by remember { mutableStateOf(today) }
    var chosenSlot by remember { mutableStateOf(MealSlotType.DINNER) }
    AlertDialog(
      onDismissRequest = { showPlanMealDialog = false },
      title = { Text("Add to Meal Plan") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Day", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            dateChoices.forEach { dk ->
              FilterChip(
                selected = chosenDate == dk,
                onClick = { chosenDate = dk },
                label = { Text(LocalDateHelper.formatDisplayDate(dk)) },
              )
            }
          }
          Text("Meal Slot", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MealSlotType.entries.forEach { slot ->
              FilterChip(
                selected = chosenSlot == slot,
                onClick = { chosenSlot = slot },
                label = { Text(slot.label) },
              )
            }
          }
          Text(
            text = "Servings: ${state.servings}",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.scheduleRecipeToMealPlan(chosenDate, chosenSlot, state.servings)
            showPlanMealDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("detail_confirm_plan_meal"),
        ) { Text("Schedule") }
      },
      dismissButton = {
        TextButton(onClick = { showPlanMealDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showCollectionDialog) {
    AlertDialog(
      onDismissRequest = { showCollectionDialog = false },
      title = { Text("Save to Collection") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val custom = state.collections.filter { !it.isDefault }
          if (custom.isEmpty()) {
            Text(
              text = "No custom collections yet — create one in the Saved tab, or save directly to All Saved.",
              style = MaterialTheme.typography.bodySmall,
            )
          } else {
            custom.forEach { col ->
              OutlinedButton(
                onClick = {
                  viewModel.assignToCollection(col.id)
                  showCollectionDialog = false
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
            if (!state.isSaved) viewModel.toggleSave()
            showCollectionDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text(if (state.isSaved) "Saved" else "Save to All Saved") }
      },
      dismissButton = {
        TextButton(onClick = { showCollectionDialog = false }) { Text("Close") }
      },
    )
  }

  if (showReportDialog) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showReportDialog = false },
      title = { Text("Report Recipe Issue") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Issues are logged locally to improve verification.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Details (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          DiscoveryFeedbackType.entries.filter { it.isReport }.forEach { repType ->
            OutlinedButton(
              onClick = {
                viewModel.submitRecipeIssue(repType, note)
                showReportDialog = false
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(repType.label, color = ZestoryWarning)
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showReportDialog = false }) { Text("Close") }
      },
    )
  }

  if (showShareExportDialog) {
    com.example.feature.studio.RecipeShareExportDialog(
      recipe = recipe,
      servings = state.servings,
      nutrition = state.nutritionAnalysis,
      onDismiss = { showShareExportDialog = false },
    )
  }
}

@Composable
private fun IngredientCheckRow(
  ingredient: RecipeIngredient,
  localizedName: String,
  convertedMeasurement: ConvertedMeasurement?,
  showOriginalUnits: Boolean,
  baseServings: Int,
  targetServings: Int,
  isChecked: Boolean,
  manualOverride: String?,
  isAvailable: Boolean,
  inventoryCheck: RecipeInventoryCheck?,
  onToggleCheck: () -> Unit,
  onEditOverride: () -> Unit,
  onAddSingleToShopping: (() -> Unit)?,
) {
  val autoScaledDisplay = RecipeQuantityFormatter.formatScaledQuantity(
    baseQuantity = ingredient.baseQuantity,
    baseServings = baseServings,
    targetServings = targetServings,
    unit = ingredient.unit,
  )
  val originalDisplay = RecipeQuantityFormatter.formatScaledQuantity(
    baseQuantity = ingredient.baseQuantity,
    baseServings = baseServings,
    targetServings = baseServings,
    unit = ingredient.unit,
  )
  val localizedDisplay = convertedMeasurement?.takeIf { it.wasConverted }?.formattedConverted
  val qtyDisplay = manualOverride ?: localizedDisplay ?: autoScaledDisplay

  val motion = LocalZestoryMotionConfig.current
  val rowAlpha by animateFloatAsState(
    targetValue = if (isChecked) 0.65f else 1f,
    animationSpec = motion.shortTween(),
    label = "ingRowAlpha_${ingredient.id}",
  )
  val titleColor by animateColorAsState(
    targetValue = when {
      isChecked -> MaterialTheme.colorScheme.onSurfaceVariant
      isAvailable -> ZestoryForestGreen
      else -> MaterialTheme.colorScheme.onSurface
    },
    animationSpec = motion.shortTween(),
    label = "ingRowColor_${ingredient.id}",
  )

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 4.dp)
      .graphicsLayer { alpha = rowAlpha }
      .clickable(onClick = onEditOverride),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Checkbox(
      checked = isChecked,
      onCheckedChange = { onToggleCheck() },
      colors = CheckboxDefaults.colors(checkedColor = ZestoryForestGreen),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = buildString {
          append(localizedName)
          if (ingredient.isOptional) append(" (optional)")
        },
        style = MaterialTheme.typography.bodyLarge,
        textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
        color = titleColor,
      )
      val subNotes = listOfNotNull(
        ingredient.preparationNote.takeIf { it.isNotBlank() },
        if (manualOverride != null) "Manual override (auto: $autoScaledDisplay)"
        else if (showOriginalUnits && convertedMeasurement != null && convertedMeasurement.wasConverted)
          "Orig: ${convertedMeasurement.formattedOriginal}" +
            (convertedMeasurement.conversionNote?.let { " • $it" }.orEmpty())
        else if (targetServings != baseServings && originalDisplay.isNotBlank()) "Orig: $originalDisplay"
        else null,
        inventoryCheck?.takeIf { it.matchStatus != RecipeIngredientStockMatch.MISSING }?.availableSummary,
      )
      if (subNotes.isNotEmpty()) {
        Text(
          text = subNotes.joinToString(" • "),
          style = MaterialTheme.typography.bodySmall,
          color = if (inventoryCheck?.matchStatus == RecipeIngredientStockMatch.INSUFFICIENT_QUANTITY) {
            ZestoryWarning
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        )
      }
    }
    if (qtyDisplay.isNotBlank()) {
      Text(
        text = qtyDisplay,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (onAddSingleToShopping != null) {
      IconButton(
        onClick = onAddSingleToShopping,
        modifier = Modifier.testTag("detail_add_single_${ingredient.id}"),
      ) {
        Icon(
          imageVector = Icons.Outlined.AddShoppingCart,
          contentDescription = "Add ${ingredient.name} to shopping list",
          tint = ZestoryForestGreen,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
