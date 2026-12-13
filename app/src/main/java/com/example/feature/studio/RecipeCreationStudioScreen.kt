package com.example.feature.studio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.validation.BudgetTier
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryAiThinkingCard
import com.example.core.designsystem.motion.ZestoryAnimatedStatusText
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryError
import com.example.core.designsystem.theme.ZestoryErrorContainer
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.designsystem.theme.LocalAccessibilityPreferences
import com.example.core.designsystem.theme.LocalFoodVisualizationProvider
import com.example.core.designsystem.theme.LocalVisualizationPreferences
import com.example.core.model.DietaryTag
import com.example.core.model.GenerationAttemptStatus
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.MealType
import com.example.core.model.RecipeDifficulty
import com.example.core.model.StudioIngredientAvailability
import com.example.core.visualization.ResolvedDishVisual

private val studioCuisines = listOf(
  "Mediterranean", "Italian", "Mexican", "Asian", "Indian", "Japanese", "Middle Eastern", "American",
)

private val studioEquipmentOptions = listOf(
  "Skillet", "Sheet Pan", "Oven", "Pot", "Air Fryer", "Blender", "Slow Cooker", "Bowl",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeCreationStudioScreen(
  viewModel: RecipeStudioViewModel,
  onBack: () -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onOpenRecipeEditor: (String) -> Unit,
  onStartCooking: (String) -> Unit,
  onOpenShopping: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val state by viewModel.studioState.collectAsStateWithLifecycle()
  var showAdvancedControls by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var showShareDialog by remember { mutableStateOf(false) }
  val motion = LocalZestoryMotionConfig.current
  val visualizationProvider = LocalFoodVisualizationProvider.current
  val visualizationPrefs = LocalVisualizationPreferences.current
  val accessibilityPrefs = LocalAccessibilityPreferences.current
  val studioResolvedVisual by androidx.compose.runtime.produceState<ResolvedDishVisual?>(
    initialValue = null,
    state.generatedResult?.recipe,
    visualizationProvider,
    visualizationPrefs,
    accessibilityPrefs,
  ) {
    val genRecipe = state.generatedResult?.recipe
    value = if (genRecipe != null && visualizationProvider != null) {
      runCatching {
        visualizationProvider.resolveDishVisual(
          recipe = genRecipe,
          visualizationPreferences = visualizationPrefs,
          accessibilityPreferences = accessibilityPrefs,
        )
      }.getOrNull()
    } else null
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("AI Recipe Creation Studio", style = MaterialTheme.typography.titleMedium)
            if (state.draftSavedTimestampMillis != null) {
              Text(
                text = "Offline draft autosaved • ${state.aiOperatingMode.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("studio_back_button")) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(
            onClick = { showHistoryDialog = true },
            modifier = Modifier.testTag("studio_history_button"),
          ) {
            Icon(Icons.Outlined.History, contentDescription = "Generation history")
          }
          TextButton(
            onClick = {
              val id = viewModel.createBlankRecipeDraftAndOpenEditor()
              onOpenRecipeEditor(id)
            },
            modifier = Modifier.testTag("studio_blank_recipe_button"),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Blank")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .testTag("recipe_creation_studio_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Honest AI Operating Mode notice
      item {
        val (bg, fg, txt) = when (state.aiOperatingMode) {
          AiOperatingMode.UNCONFIGURED -> Triple(
            ZestoryWarningContainer,
            ZestoryWarning,
            "AI provider is currently unconfigured. You can craft custom recipes manually, use offline drafts, or enable Demo Simulated Mode in Profile -> AI Settings.",
          )
          AiOperatingMode.DEMO_SIMULATED -> Triple(
            ZestoryForestGreenSoft,
            ZestoryForestGreenDeep,
            "Simulated Demo Mode active — recipes are structured deterministic outputs for local studio testing, not live external AI.",
          )
          AiOperatingMode.CONNECTED -> Triple(
            ZestoryLeafGreenContainer,
            ZestoryForestGreenDeep,
            "Live AI Provider connected. All outputs remain safety-validated and labeled cleanly.",
          )
        }
        Surface(shape = RoundedCornerShape(14.dp), color = bg, modifier = Modifier.fillMaxWidth()) {
          Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Text(txt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
          }
        }
      }

      // 1. Creation Mode Picker (8+ structured modes)
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("1. Creation Mode", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              RecipeGenerationMode.entries.forEach { mode ->
                FilterChip(
                  selected = state.selectedMode == mode,
                  onClick = { viewModel.setMode(mode) },
                  label = { Text(mode.label) },
                  modifier = Modifier.testTag("studio_mode_${mode.name.lowercase()}"),
                )
              }
            }
            Text(
              state.selectedMode.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.selectedMode == RecipeGenerationMode.LEFTOVER_RESCUE && state.leftoverIngredientNames.isEmpty()) {
              Text(
                "Tip: No active leftover batches detected in Food Safety yet — select ingredients below or enter leftovers manually.",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryWarning,
              )
            }
          }
        }
      }

      // 2. Ingredient Understanding & Source Selection
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("2. Ingredients & Understanding", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
              TextButton(
                onClick = viewModel::selectAllInventoryAndLeftovers,
                modifier = Modifier.testTag("studio_use_inventory_button"),
              ) {
                Text("Select Kitchen Stock")
              }
            }

            if (state.leftoverIngredientNames.isNotEmpty()) {
              Text("Active Leftovers (Use First)", style = MaterialTheme.typography.labelMedium, color = ZestoryWarning)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.leftoverIngredientNames.forEach { name ->
                  FilterChip(
                    selected = name in state.selectedIngredients,
                    onClick = { viewModel.toggleIngredient(name) },
                    label = { Text(name) },
                  )
                }
              }
            }

            if (state.inventoryIngredientNames.isNotEmpty()) {
              Text("Kitchen Inventory & Scanned Items", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (state.scannerIngredientNames + state.inventoryIngredientNames).distinct().take(16).forEach { name ->
                  FilterChip(
                    selected = name in state.selectedIngredients,
                    onClick = { viewModel.toggleIngredient(name) },
                    label = { Text(name) },
                  )
                }
              }
            }

            OutlinedTextField(
              value = state.manualIngredientInput,
              onValueChange = viewModel::setManualIngredientInput,
              label = { Text("Add manual ingredients (e.g. 2 tbsp chopped garlic, 1 cup chickpeas)") },
              minLines = 2,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_manual_ingredients_input"),
            )

            if (state.structuredIngredients.isNotEmpty()) {
              Text(
                "Parsed Understanding (${state.structuredIngredients.size} item(s)):",
                style = MaterialTheme.typography.labelMedium,
                color = ZestoryForestGreenDeep,
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.structuredIngredients.take(10).forEach { item ->
                  val badgeColor = when (item.availability) {
                    StudioIngredientAvailability.AVAILABLE_IN_INVENTORY -> ZestoryLeafGreenContainer
                    StudioIngredientAvailability.LEFTOVER_RESCUE -> ZestoryWarningContainer
                    StudioIngredientAvailability.AVAILABLE_IN_STUDIO -> ZestoryForestGreenSoft
                    else -> MaterialTheme.colorScheme.surfaceVariant
                  }
                  Surface(shape = RoundedCornerShape(10.dp), color = badgeColor) {
                    val prep = item.preparationStates.firstOrNull()?.let { " • $it" }.orEmpty()
                    val qtyPart = item.quantity?.let { "${AdaptiveScalingEngineLabel(it, item.rawUnit)} " }.orEmpty()
                    Text(
                      text = "$qtyPart${item.displayName}$prep (${item.ingredientGroup})",
                      style = MaterialTheme.typography.labelSmall,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }

      // 3. Natural Language Idea + Optional & Advanced Preferences
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("3. Dish Idea & Culinary Preferences", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            OutlinedTextField(
              value = state.promptIdea,
              onValueChange = viewModel::setPromptIdea,
              label = { Text("Describe a dish idea, craving, or flavor direction (optional)") },
              placeholder = { Text("e.g. Cozy high-protein one-pan Mediterranean bowl") },
              minLines = 2,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_prompt_input"),
            )

            // Active allergy/diet safety lock summary
            if (state.userPreferences.allergies.isNotEmpty() || state.userPreferences.strictDietaryTags.isNotEmpty()) {
              Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
                Text(
                  text = "Protected Safety Rules: " +
                    (state.userPreferences.allergies.map { "No ${it.label}" } + state.userPreferences.strictDietaryTags.map { it.label })
                      .joinToString(" • "),
                  style = MaterialTheme.typography.labelSmall,
                  color = ZestoryForestGreenDeep,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }

            val chevronRotation by animateFloatAsState(
              targetValue = if (showAdvancedControls) 180f else 0f,
              animationSpec = motion.shortTween(),
              label = "studioAdvancedChevron",
            )
            TextButton(
              onClick = { showAdvancedControls = !showAdvancedControls },
              modifier = Modifier.testTag("studio_toggle_advanced_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
              )
              Spacer(Modifier.width(6.dp))
              Text(if (showAdvancedControls) "Hide Advanced Controls" else "Show Cuisine, Time, Equipment, Servings & Budget")
            }

            ZestoryCollapsibleSection(visible = showAdvancedControls) {
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Cuisine", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                studioCuisines.forEach { c ->
                  FilterChip(
                    selected = state.selectedCuisine == c,
                    onClick = { viewModel.setCuisine(if (state.selectedCuisine == c) null else c) },
                    label = { Text(c) },
                  )
                }
              }

              Text("Meal Type & Difficulty", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MealType.entries.forEach { mt ->
                  FilterChip(
                    selected = state.selectedMealType == mt,
                    onClick = { viewModel.setMealType(if (state.selectedMealType == mt) null else mt) },
                    label = { Text(mt.label) },
                  )
                }
                RecipeDifficulty.entries.forEach { d ->
                  FilterChip(
                    selected = state.selectedDifficulty == d,
                    onClick = { viewModel.setDifficulty(if (state.selectedDifficulty == d) null else d) },
                    label = { Text(d.label) },
                  )
                }
              }

              Text("Cook Time Target & Servings", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(15, 25, 35, 45, 60).forEach { mins ->
                  FilterChip(
                    selected = state.maxCookingMinutes == mins,
                    onClick = { viewModel.setMaxCookingMinutes(if (state.maxCookingMinutes == mins) null else mins) },
                    label = { Text("≤${mins}m") },
                  )
                }
                listOf(1, 2, 4, 6, 8).forEach { s ->
                  FilterChip(
                    selected = state.servingCount == s,
                    onClick = { viewModel.setServingCount(s) },
                    label = { Text("$s serv") },
                  )
                }
              }

              Text("Available Equipment", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                studioEquipmentOptions.forEach { eq ->
                  FilterChip(
                    selected = eq in state.selectedEquipment,
                    onClick = { viewModel.toggleEquipment(eq) },
                    label = { Text(eq) },
                  )
                }
              }

              Text("Instruction Detail Level & Budget", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InstructionDetailLevel.entries.forEach { lvl ->
                  FilterChip(
                    selected = state.instructionDetailLevel == lvl,
                    onClick = { viewModel.setInstructionDetailLevel(lvl) },
                    label = { Text(lvl.label) },
                  )
                }
                BudgetTier.entries.forEach { bt ->
                  FilterChip(
                    selected = state.budgetTier == bt,
                    onClick = { viewModel.setBudgetTier(bt) },
                    label = { Text(bt.label) },
                  )
                }
              }

              OutlinedTextField(
                value = state.budgetLimitText,
                onValueChange = viewModel::setBudgetLimitText,
                label = { Text("Optional budget cap (e.g. 12.00)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )

              Text("Additional Dietary Focus", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                  DietaryTag.HEALTHY, DietaryTag.VEGAN, DietaryTag.VEGETARIAN,
                  DietaryTag.GLUTEN_FREE, DietaryTag.DAIRY_FREE, DietaryTag.KETO,
                  DietaryTag.PESCATARIAN, DietaryTag.HALAL,
                ).forEach { tag ->
                  FilterChip(
                    selected = tag in state.dietaryPreferences,
                    onClick = { viewModel.toggleDietaryPreference(tag) },
                    label = { Text(tag.label) },
                  )
                }
              }
            }
            }
          }
        }
      }

      // 4. Generate / Cancel / Error Recovery Bar
      item {
        val generateInteraction = remember { MutableInteractionSource() }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
              onClick = { viewModel.generateRecipe() },
              enabled = !state.isGenerating,
              interactionSource = generateInteraction,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .zestoryPressScale(generateInteraction, enabled = !state.isGenerating)
                .testTag("studio_generate_button"),
            ) {
              if (state.isGenerating) {
                CircularProgressIndicator(
                  color = MaterialTheme.colorScheme.onPrimary,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Generating...")
              } else {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generate Recipe")
              }
            }
            if (state.isGenerating) {
              OutlinedButton(
                onClick = viewModel::cancelGeneration,
                modifier = Modifier
                  .height(50.dp)
                  .testTag("studio_cancel_button"),
              ) {
                Icon(Icons.Outlined.Close, contentDescription = "Cancel generation")
                Spacer(Modifier.width(4.dp))
                Text("Cancel")
              }
            }
          }

          ZestoryCollapsibleSection(visible = state.isGenerating) {
            ZestoryAiThinkingCard(
              stageLabel = "Creating ${state.selectedMode.label} recipe...",
              detailText = "Validating allergies, equipment, servings (${state.servingCount}), and culinary steps.",
            )
          }

          state.statusMessage?.let {
            ZestoryAnimatedStatusText(
              text = it,
              style = MaterialTheme.typography.labelMedium,
              color = ZestoryForestGreenDeep,
            )
          }

          ZestoryCollapsibleSection(visible = state.errorMessage != null) {
            state.errorMessage?.let { err ->
              Surface(shape = RoundedCornerShape(12.dp), color = ZestoryErrorContainer, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryError, modifier = Modifier.size(18.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = ZestoryError, modifier = Modifier.weight(1f))
                  }
                  if (state.canRetryLastFailure) {
                    OutlinedButton(onClick = viewModel::retryFailedGeneration, modifier = Modifier.testTag("studio_retry_button")) {
                      Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text("Retry Generation")
                    }
                  }
                }
              }
            }
          }
        }
      }

      // 5. Generated Recipe Output & Actions
      val result = state.generatedResult
      if (result != null) {
        val recipe = result.recipe
        item(key = "studio_result_card_${recipe.id}") {
          ZestoryStaggeredEntrance(entranceKey = "studio_generated_${recipe.id}", index = 0) {
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.5.dp, ZestoryForestGreen.copy(alpha = 0.45f)),
            modifier = Modifier.testTag("studio_generated_recipe_card"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Surface(shape = RoundedCornerShape(50), color = ZestoryForestGreenSoft) {
                  Text(
                    text = "${recipe.provenanceType.label} • ${state.generatedProvenance?.label ?: "Studio"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreenDeep,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  )
                }
                Text(
                  text = "${recipe.totalMinutes}m • ${recipe.difficulty.label}",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(recipe.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
              if (recipe.subtitle.isNotBlank()) {
                Text(recipe.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              result.modeLimitationsNote?.let { note ->
                Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
                  Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
              }

              // Quick Regeneration Goal Chips
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                  RecipeRegenerationGoal.GENERATE_ANOTHER,
                  RecipeRegenerationGoal.MAKE_QUICKER,
                  RecipeRegenerationGoal.REDUCE_MISSING,
                  RecipeRegenerationGoal.BUDGET_FRIENDLY,
                  RecipeRegenerationGoal.MAKE_HEALTHIER,
                ).forEach { goal ->
                  OutlinedButton(
                    onClick = { viewModel.generateRecipe(goal) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  ) {
                    Text(goal.label, style = MaterialTheme.typography.labelSmall)
                  }
                }
              }

              // Ingredients availability summary
              if (result.availableIngredientNames.isNotEmpty()) {
                Text(
                  "Available (${result.availableIngredientNames.size}): ${result.availableIngredientNames.joinToString(", ")}",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreenDeep,
                )
              }
              if (result.missingIngredientNames.isNotEmpty()) {
                Text(
                  "Missing / To Buy (${result.missingIngredientNames.size}): ${result.missingIngredientNames.joinToString(", ")}",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryWarning,
                )
              }
              if (state.substitutionSuggestions.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(10.dp), color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
                  Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Safe Ingredient Substitution Ideas (Require Confirmation):", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
                    state.substitutionSuggestions.take(3).forEach { opt ->
                      val inInv = state.inventoryIngredientNames.any {
                        it.contains(opt.substituteName, ignoreCase = true) ||
                          opt.substituteName.contains(it, ignoreCase = true)
                      }
                      val invTag = if (inInv) " [In Your Kitchen]" else ""
                      val qtyPart = opt.replacementQuantity?.let { q ->
                        val fmt = if (q % 1.0 == 0.0) q.toInt().toString() else q.toString()
                        "$fmt ${opt.replacementUnit}".trim()
                      } ?: "matching amount"
                      Text(
                        "• Try ${opt.substituteName}$invTag ($qtyPart): ${opt.tasteImpact}",
                        style = MaterialTheme.typography.bodySmall,
                      )
                    }
                  }
                }
              }

              // Steps preview
              Text("Steps (${recipe.steps.size})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
              recipe.steps.forEach { st ->
                val minTxt = st.estimatedMinutes?.let { " (~${it}m)" }.orEmpty()
                Text(
                  "${st.stepNumber}. ${st.title}$minTxt: ${st.instruction}",
                  style = MaterialTheme.typography.bodySmall,
                )
              }

              // Action Bar
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = viewModel::saveGeneratedRecipeToCollection,
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                  modifier = Modifier.testTag("studio_save_recipe_button"),
                ) {
                  Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Save")
                }
                OutlinedButton(
                  onClick = { onOpenRecipeEditor(recipe.id) },
                  modifier = Modifier.testTag("studio_edit_recipe_button"),
                ) {
                  Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Edit in Studio")
                }
                OutlinedButton(
                  onClick = { onStartCooking(recipe.id) },
                  modifier = Modifier.testTag("studio_cook_button"),
                ) {
                  Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Cook")
                }
                OutlinedButton(
                  onClick = {
                    viewModel.addMissingToShoppingList()
                    onOpenShopping()
                  },
                ) {
                  Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Shop Missing")
                }
                OutlinedButton(onClick = viewModel::scheduleGeneratedRecipeToday) {
                  Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Schedule")
                }
                OutlinedButton(
                  onClick = { showShareDialog = true },
                  modifier = Modifier.testTag("studio_share_export_button"),
                ) {
                  Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Share / PDF")
                }
                TextButton(onClick = { onOpenRecipeDetail(recipe.id) }) {
                  Text("Open Full View")
                }
              }
            }
          }
          }
        }

        // Visual 2D / 2.5D / 3D Dish Preview
        state.threeDCapability?.let { cap ->
          item {
            DishPreview25DCard(
              recipe = recipe,
              variants = state.visualVariants,
              capability = cap,
              onRegenerateVisuals = viewModel::regenerateStudioVisuals,
              resolvedVisual = studioResolvedVisual,
            )
          }
        }

        // Adaptive Scaling & Nutrition
        state.scalingReport?.let { report ->
          item {
            AdaptiveNutritionAndScalingCard(
              scalingReport = report,
              nutrition = state.nutritionAnalysis,
              onSelectServings = viewModel::setServingCount,
            )
          }
        }

        // Validation & Epistemic Breakdown
        state.validationBreakdown?.let { breakdown ->
          item {
            RecipeValidationBreakdownCard(breakdown = breakdown)
          }
        }
      }
    }
  }

  if (showHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showHistoryDialog = false },
      title = { Text("Studio Generation History") },
      text = {
        if (state.generationHistory.isEmpty()) {
          Text("No generation attempts recorded yet. Your drafts autosave automatically offline.")
        } else {
          LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.generationHistory, key = { it.id }) { item ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${item.modeLabel} • ${item.status.label}", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
                  }
                  Text(item.resultRecipeTitle ?: item.promptSummary, style = MaterialTheme.typography.bodySmall)
                  item.errorMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = ZestoryError) }
                  item.partialRecoveryHint?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.resultRecipeId != null && item.status == GenerationAttemptStatus.SUCCEEDED) {
                      TextButton(onClick = {
                        showHistoryDialog = false
                        onOpenRecipeDetail(item.resultRecipeId)
                      }) { Text("Open Recipe") }
                    }
                    if (item.canRetry) {
                      TextButton(onClick = {
                        showHistoryDialog = false
                        viewModel.retryFailedGeneration()
                      }) { Text("Retry") }
                    }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("Close") } },
    )
  }

  val exportRecipe = state.generatedResult?.recipe
  if (showShareDialog && exportRecipe != null) {
    RecipeShareExportDialog(
      recipe = exportRecipe,
      servings = state.servingCount,
      nutrition = state.nutritionAnalysis,
      onDismiss = { showShareDialog = false },
    )
  }
}

private fun AdaptiveScalingEngineLabel(qty: Double, unit: String): String =
  com.example.core.ai.engine.AdaptiveScalingEngine.formatQuantityWithUnit(qty, unit)
