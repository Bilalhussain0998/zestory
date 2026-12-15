package com.example.feature.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.config.AiOperatingMode
import com.example.core.designsystem.motion.ZestoryAiThinkingCard
import com.example.core.designsystem.motion.ZestoryAnimatedStatusText
import com.example.core.designsystem.theme.LocalAccessibilityPreferences
import com.example.core.designsystem.theme.LocalFoodVisualizationProvider
import com.example.core.designsystem.theme.LocalVisualizationPreferences
import com.example.core.designsystem.theme.ZestoryError
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.GenerationAttemptStatus
import com.example.core.model.Recipe
import com.example.core.visualization.ResolvedDishVisual

@OptIn(ExperimentalMaterial3Api::class)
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
  var showKitchenFiltersSheet by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var shareDialogRecipe by remember { mutableStateOf<Recipe?>(null) }

  val listState = rememberLazyListState()
  val starterPrompts = remember(
    state.selectedIngredients,
    state.inventoryIngredientNames,
    state.leftoverIngredientNames,
  ) {
    viewModel.starterPromptsForCurrentKitchen()
  }

  val visualizationProvider = LocalFoodVisualizationProvider.current
  val visualizationPrefs = LocalVisualizationPreferences.current
  val accessibilityPrefs = LocalAccessibilityPreferences.current
  val activeRecipe = state.generatedResult?.recipe
  val studioResolvedVisual by produceState<ResolvedDishVisual?>(
    initialValue = null,
    activeRecipe,
    visualizationProvider,
    visualizationPrefs,
    accessibilityPrefs,
  ) {
    value = if (activeRecipe != null && visualizationProvider != null) {
      runCatching {
        visualizationProvider.resolveDishVisual(
          recipe = activeRecipe,
          visualizationPreferences = visualizationPrefs,
          accessibilityPreferences = accessibilityPrefs,
        )
      }.getOrNull()
    } else null
  }

  val density = LocalDensity.current
  val isImeVisible = WindowInsets.ime.getBottom(density) > 0

  LaunchedEffect(state.chatMessages.size, state.isGenerating, state.statusMessage, state.aiOperatingMode, isImeVisible) {
    val itemCount =
      (if (state.aiOperatingMode == AiOperatingMode.UNCONFIGURED) 1 else 0) +
        (if (state.statusMessage != null) 1 else 0) +
        state.chatMessages.size +
        (if (state.isGenerating) 1 else 0)
    if (itemCount > 0) {
      listState.animateScrollToItem(itemCount - 1)
    }
  }

  val latestRecipeMessageId = remember(state.chatMessages) {
    state.chatMessages.lastOrNull { it.generatedResult != null }?.id
  }

  val activeFilterCount = remember(
    state.selectedIngredients,
    state.structuredIngredients,
    state.selectedCuisine,
    state.selectedMealType,
    state.maxCookingMinutes,
    state.selectedDifficulty,
    state.selectedEquipment,
    state.dietaryPreferences,
  ) {
    val ingCount = state.structuredIngredients.size.coerceAtLeast(state.selectedIngredients.size)
    val prefsCount = listOfNotNull(
      state.selectedCuisine,
      state.selectedMealType,
      state.maxCookingMinutes,
      state.selectedDifficulty,
    ).size + state.selectedEquipment.size + state.dietaryPreferences.size
    ingCount + prefsCount
  }

  Scaffold(
    containerColor = ZestoryWarmIvory,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = "AI Chef Chat",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            val statusSub = when (state.aiOperatingMode) {
              AiOperatingMode.CONNECTED -> "${state.servingCount} servings • Personalized Kitchen Chef"
              AiOperatingMode.DEMO_SIMULATED -> "Demo Mode • ${state.servingCount} servings"
              AiOperatingMode.UNCONFIGURED -> "Manual Studio • ${state.servingCount} servings"
            }
            Text(
              text = statusSub,
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("studio_back_button")) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(
            onClick = viewModel::startNewChat,
            modifier = Modifier.testTag("studio_new_chat_button"),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = "Start new AI Chef chat")
          }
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
            Text("Blank")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = ZestoryWarmIvory),
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
      LazyColumn(
        state = listState,
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .testTag("recipe_creation_studio_screen"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (state.aiOperatingMode == AiOperatingMode.UNCONFIGURED) {
          item(key = "unconfigured_banner") {
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
              Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(18.dp))
                Text(
                  "AI provider is currently unconfigured. Enable Demo Mode in Profile -> AI Settings or tap Blank to craft manually.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }

        state.statusMessage?.let { status ->
          item(key = "studio_status_pill") {
            Surface(shape = RoundedCornerShape(50), color = ZestoryLeafGreenContainer.copy(alpha = 0.65f)) {
              ZestoryAnimatedStatusText(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreenDeep,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
              )
            }
          }
        }

        items(state.chatMessages, key = { it.id }) { msg ->
          when (msg.role) {
            StudioChatRole.USER -> UserChatBubble(message = msg)
            StudioChatRole.CHEF -> {
              val isLatest = msg.id == latestRecipeMessageId
              ChefChatBubble(
                message = msg,
                isLatestRecipeMessage = isLatest,
                isGenerating = state.isGenerating,
                starterPrompts = starterPrompts,
                inventoryIngredientNames = state.inventoryIngredientNames,
                resolvedVisual = if (isLatest) studioResolvedVisual else null,
                onSelectStarter = { starter ->
                  viewModel.sendChatMessage(rawText = starter.promptText, overrideMode = starter.mode)
                },
                onSelectRefinementGoal = { goal ->
                  viewModel.sendChatMessage(regenerationGoal = goal)
                },
                onRetry = viewModel::retryFailedGeneration,
                onSelectServings = viewModel::setServingCount,
                onRegenerateVisuals = viewModel::regenerateStudioVisuals,
                onSaveRecipe = viewModel::saveGeneratedRecipeToCollection,
                onEditRecipe = onOpenRecipeEditor,
                onStartCooking = onStartCooking,
                onShopMissing = { res ->
                  viewModel.addMissingToShoppingList(res)
                  onOpenShopping()
                },
                onScheduleToday = viewModel::scheduleGeneratedRecipeToday,
                onShareRecipe = { recipe -> shareDialogRecipe = recipe },
                onOpenFullRecipe = onOpenRecipeDetail,
              )
            }
          }
        }

        if (state.isGenerating) {
          item(key = "chef_thinking_bubble") {
            ZestoryAiThinkingCard(
              stageLabel = "Chef is cooking up your ${state.selectedMode.label.lowercase()} idea...",
              detailText = "Checking your kitchen stock, allergy locks, steps, nutrition, and 3D dish preview.",
            )
          }
        }
      }

      Surface(
        color = ZestoryWarmSurface,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("studio_chat_composer_bar"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          // Context Quick-Access Strip (Kitchen Stock, Mode, & Status)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilterChip(
              selected = activeFilterCount > 0,
              onClick = { showKitchenFiltersSheet = true },
              leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = {
                val badge = if (activeFilterCount > 0) " ($activeFilterCount)" else ""
                Text("Kitchen & Filters$badge")
              },
              modifier = Modifier.testTag("studio_toggle_advanced_button"),
            )
            FilterChip(
              selected = false,
              onClick = { showKitchenFiltersSheet = true },
              leadingIcon = { Icon(Icons.Outlined.RestaurantMenu, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text("Mode: ${state.selectedMode.label}") },
            )
            state.selectedCuisine?.let { cuisine ->
              FilterChip(
                selected = true,
                onClick = { viewModel.setCuisine(null) },
                trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = "Clear cuisine", modifier = Modifier.size(14.dp)) },
                label = { Text(cuisine) },
              )
            }
            state.maxCookingMinutes?.let { mins ->
              FilterChip(
                selected = true,
                onClick = { viewModel.setMaxCookingMinutes(null) },
                trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = "Clear time limit", modifier = Modifier.size(14.dp)) },
                label = { Text("≤${mins}m") },
              )
            }
          }

          // Chat Composer Input Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = state.chatComposerText,
              onValueChange = viewModel::setChatComposerText,
              placeholder = { Text("Ask Chef what to cook, ingredients, or tweak...") },
              singleLine = false,
              maxLines = 3,
              shape = RoundedCornerShape(24.dp),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ZestoryForestGreen,
                unfocusedBorderColor = ZestoryWarmOutline,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
              ),
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
              keyboardActions = KeyboardActions(
                onSend = {
                  if (!state.isGenerating) {
                    viewModel.sendChatMessage()
                  }
                },
              ),
              modifier = Modifier
                .weight(1f)
                .testTag("studio_prompt_input"),
            )

            if (state.isGenerating) {
              FilledIconButton(
                onClick = viewModel::cancelGeneration,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                  containerColor = ZestoryError.copy(alpha = 0.16f),
                  contentColor = ZestoryError,
                ),
                modifier = Modifier
                  .size(48.dp)
                  .testTag("studio_cancel_button"),
              ) {
                Icon(Icons.Outlined.Stop, contentDescription = "Stop generating")
              }
            } else {
              FilledIconButton(
                onClick = { viewModel.sendChatMessage() },
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                  containerColor = ZestoryForestGreen,
                  contentColor = ZestoryWarmIvory,
                ),
                modifier = Modifier
                  .size(48.dp)
                  .testTag("studio_generate_button"),
              ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message to AI Chef")
              }
            }
          }
        }
      }
    }
  }

  if (showKitchenFiltersSheet) {
    StudioKitchenFiltersSheet(
      state = state,
      onSelectMode = viewModel::setMode,
      onToggleIngredient = viewModel::toggleIngredient,
      onSelectAllKitchenStock = viewModel::selectAllInventoryAndLeftovers,
      onManualIngredientsChange = viewModel::setManualIngredientInput,
      onSelectCuisine = viewModel::setCuisine,
      onSelectMealType = viewModel::setMealType,
      onSelectDifficulty = viewModel::setDifficulty,
      onSelectMaxMinutes = viewModel::setMaxCookingMinutes,
      onSelectServings = viewModel::setServingCount,
      onToggleEquipment = viewModel::toggleEquipment,
      onSelectInstructionDetail = viewModel::setInstructionDetailLevel,
      onSelectBudgetTier = viewModel::setBudgetTier,
      onBudgetLimitChange = viewModel::setBudgetLimitText,
      onToggleDietaryTag = viewModel::toggleDietaryPreference,
      onDismiss = { showKitchenFiltersSheet = false },
    )
  }

  if (showHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showHistoryDialog = false },
      title = { Text("AI Chef History") },
      text = {
        if (state.generationHistory.isEmpty()) {
          Text("No recipes generated yet. Ask Chef anything in chat to get started!")
        } else {
          LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.generationHistory, key = { it.id }) { item ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Text("${item.modeLabel} • ${item.status.label}", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
                  Text(item.resultRecipeTitle ?: item.promptSummary, style = MaterialTheme.typography.bodySmall)
                  item.errorMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = ZestoryError) }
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

  val exportRecipe = shareDialogRecipe
  if (exportRecipe != null) {
    RecipeShareExportDialog(
      recipe = exportRecipe,
      servings = state.servingCount,
      nutrition = state.nutritionAnalysis,
      onDismiss = { shareDialogRecipe = null },
    )
  }
}
