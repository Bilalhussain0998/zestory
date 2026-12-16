package com.example.feature.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.engine.VisualAssetManager
import com.example.core.ai.validation.BudgetTier
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryError
import com.example.core.designsystem.theme.ZestoryErrorContainer
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.DietaryTag
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.StudioIngredientAvailability
import com.example.core.visualization.ResolvedDishVisual

private val chatStudioCuisines = listOf(
  "Mediterranean", "Italian", "Mexican", "Asian", "Indian", "Japanese", "Middle Eastern", "American",
)

private val chatStudioEquipmentOptions = listOf(
  "Skillet", "Sheet Pan", "Oven", "Pot", "Air Fryer", "Blender", "Slow Cooker", "Bowl",
)

private enum class ChefRecipeBubbleTab(val label: String) {
  RECIPE("Recipe"),
  VISUAL_3D("3D / 2.5D"),
  NUTRITION("Nutrition & Scale"),
  SAFETY("Safety Check"),
}

@Composable
fun UserChatBubble(
  message: StudioChatMessage,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.End,
  ) {
    Surface(
      shape = RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
      color = ZestoryForestGreen,
      modifier = Modifier.fillMaxWidth(0.84f),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = message.text,
          style = MaterialTheme.typography.bodyMedium,
          color = ZestoryWarmIvory,
        )
        message.contextSummary?.let { ctx ->
          Text(
            text = ctx,
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryWarmIvory.copy(alpha = 0.8f),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChefChatBubble(
  message: StudioChatMessage,
  isLatestRecipeMessage: Boolean,
  isGenerating: Boolean,
  starterPrompts: List<StudioChatStarterPrompt>,
  inventoryIngredientNames: List<String>,
  resolvedVisual: ResolvedDishVisual?,
  onSelectStarter: (StudioChatStarterPrompt) -> Unit,
  onSelectRefinementGoal: (RecipeRegenerationGoal) -> Unit,
  onRetry: () -> Unit,
  onSelectServings: (Int) -> Unit,
  onRegenerateVisuals: () -> Unit,
  onSaveRecipe: (Recipe) -> Unit,
  onEditRecipe: (String) -> Unit,
  onStartCooking: (String) -> Unit,
  onShopMissing: (GeneratedRecipeResult) -> Unit,
  onScheduleToday: (Recipe) -> Unit,
  onShareRecipe: (Recipe) -> Unit,
  onOpenFullRecipe: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val generated = message.generatedResult
  var selectedTab by remember(message.id) { mutableStateOf(ChefRecipeBubbleTab.RECIPE) }

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.Start,
  ) {
    Card(
      shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
      colors = CardDefaults.cardColors(
        containerColor = if (message.isError) ZestoryErrorContainer else MaterialTheme.colorScheme.surface,
      ),
      border = BorderStroke(
        width = if (generated != null && isLatestRecipeMessage) 1.4.dp else 1.dp,
        color = when {
          message.isError -> ZestoryError.copy(alpha = 0.55f)
          generated != null && isLatestRecipeMessage -> ZestoryForestGreen.copy(alpha = 0.45f)
          else -> ZestoryWarmOutline
        },
      ),
      modifier = Modifier.fillMaxWidth(0.95f),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Chef Header Tag
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
              shape = RoundedCornerShape(50),
              color = if (message.isError) ZestoryError.copy(alpha = 0.14f) else ZestoryForestGreenSoft,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              ) {
                Icon(
                  imageVector = if (message.isError) Icons.Outlined.WarningAmber else Icons.Outlined.AutoAwesome,
                  contentDescription = null,
                  tint = if (message.isError) ZestoryError else ZestoryForestGreenDeep,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                  text = if (message.isError) "Chef Notice" else "AI Chef",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = if (message.isError) ZestoryError else ZestoryForestGreenDeep,
                )
              }
            }
            message.provenance?.let { prov ->
              Text(
                text = prov.label,
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryMutedText,
              )
            }
          }
          generated?.let { res ->
            Text(
              text = "${res.recipe.totalMinutes}m • ${res.recipe.difficulty.label}",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryForestGreenDeep,
              fontWeight = FontWeight.Medium,
            )
          }
        }

        // Conversational Chef Text
        Text(
          text = message.text,
          style = MaterialTheme.typography.bodyMedium,
          color = if (message.isError) ZestoryError else ZestoryCharcoal,
        )

        // Welcome Guide + Quick Starter Prompts
        if (message.isWelcome) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = ZestoryForestGreenSoft.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "How to chat with Chef:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ZestoryForestGreenDeep,
              )
              Text("1. Type a craving or ingredients below (e.g. \"Quick spicy chicken pasta\")", style = MaterialTheme.typography.bodySmall)
              Text("2. Optional: tap Kitchen & Filters to pick fridge stock, time, or diet", style = MaterialTheme.typography.bodySmall)
              Text("3. Refine the dish in chat anytime (\"make it healthier\", \"quicker\")", style = MaterialTheme.typography.bodySmall)
            }
          }
          Text(
            text = "Quick starters — tap to try:",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = ZestoryForestGreenDeep,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            starterPrompts.forEach { starter ->
              SuggestionChip(
                onClick = { if (!isGenerating) onSelectStarter(starter) },
                enabled = !isGenerating,
                icon = {
                  Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZestoryForestGreen)
                },
                label = { Text(starter.label) },
                modifier = Modifier.testTag("studio_starter_${starter.id}"),
              )
            }
          }
        }

        // Error Recovery Button
        if (message.isError && message.canRetry) {
          OutlinedButton(
            onClick = onRetry,
            enabled = !isGenerating,
            modifier = Modifier.testTag("studio_retry_button"),
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Retry Request")
          }
        }

        // Embedded Interactive Recipe Result Card
        if (generated != null) {
          val recipe = generated.recipe
          ZestoryStaggeredEntrance(entranceKey = "chat_recipe_${message.id}", index = 0) {
            Column(
              modifier = if (isLatestRecipeMessage) Modifier.testTag("studio_generated_recipe_card") else Modifier,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              HorizontalDivider(color = ZestoryWarmOutline.copy(alpha = 0.6f))
              Text(
                text = recipe.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ZestoryCharcoal,
              )
              if (recipe.subtitle.isNotBlank()) {
                Text(
                  text = recipe.subtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryMutedText,
                )
              }

              generated.modeLimitationsNote?.let { note ->
                Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
                  Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
              }

              // Compact Interactive Section Switcher inside Bubble
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                ChefRecipeBubbleTab.entries.forEach { tab ->
                  val icon = when (tab) {
                    ChefRecipeBubbleTab.RECIPE -> Icons.Outlined.RestaurantMenu
                    ChefRecipeBubbleTab.VISUAL_3D -> Icons.Outlined.ViewInAr
                    ChefRecipeBubbleTab.NUTRITION -> Icons.Outlined.AutoAwesome
                    ChefRecipeBubbleTab.SAFETY -> Icons.Outlined.VerifiedUser
                  }
                  FilterChip(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(tab.label) },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreenDeep,
                    ),
                    modifier = Modifier.testTag("studio_bubble_tab_${tab.name.lowercase()}"),
                  )
                }
              }

              when (selectedTab) {
                ChefRecipeBubbleTab.RECIPE -> {
                  if (generated.availableIngredientNames.isNotEmpty()) {
                    Text(
                      "In Your Kitchen (${generated.availableIngredientNames.size}): ${generated.availableIngredientNames.joinToString(", ")}",
                      style = MaterialTheme.typography.bodySmall,
                      color = ZestoryForestGreenDeep,
                    )
                  }
                  if (generated.missingIngredientNames.isNotEmpty()) {
                    Text(
                      "Need to Buy (${generated.missingIngredientNames.size}): ${generated.missingIngredientNames.joinToString(", ")}",
                      style = MaterialTheme.typography.bodySmall,
                      color = ZestoryWarning,
                    )
                  }
                  if (message.substitutions.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(10.dp), color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
                      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                          "Smart Swap Ideas:",
                          style = MaterialTheme.typography.labelMedium,
                          color = ZestoryForestGreenDeep,
                          fontWeight = FontWeight.SemiBold,
                        )
                        message.substitutions.take(3).forEach { opt ->
                          val inInv = inventoryIngredientNames.any {
                            it.contains(opt.substituteName, ignoreCase = true) || opt.substituteName.contains(it, ignoreCase = true)
                          }
                          val invTag = if (inInv) " [In Kitchen]" else ""
                          val qtyPart = opt.replacementQuantity?.let { q ->
                            val fmt = if (q % 1.0 == 0.0) q.toInt().toString() else q.toString()
                            "$fmt ${opt.replacementUnit}".trim()
                          } ?: "matching amount"
                          Text("• ${opt.substituteName}$invTag ($qtyPart) — ${opt.tasteImpact}", style = MaterialTheme.typography.bodySmall)
                        }
                      }
                    }
                  }
                  Text("Ingredients (${recipe.ingredients.size})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
                  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    recipe.ingredients.forEach { ing ->
                      val qtyTxt = ing.baseQuantity?.let {
                        AdaptiveScalingEngine.formatQuantityWithUnit(it, ing.unit) + " "
                      }.orEmpty()
                      val prep = ing.preparationNote.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                      Text("• $qtyTxt${ing.name}$prep", style = MaterialTheme.typography.bodySmall)
                    }
                  }
                  Text("Steps (${recipe.steps.size})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
                  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recipe.steps.forEach { st ->
                      val minTxt = st.estimatedMinutes?.let { " (~${it}m)" }.orEmpty()
                      Text(
                        "${st.stepNumber}. ${st.title}$minTxt: ${st.instruction}",
                        style = MaterialTheme.typography.bodySmall,
                      )
                    }
                  }
                }

                ChefRecipeBubbleTab.VISUAL_3D -> {
                  val context = LocalContext.current
                  val cap = message.threeDCapability ?: remember(recipe.id) {
                    VisualAssetManager.resolveThreeDCapability(context, recipe)
                  }
                  val variants = message.visualVariants.ifEmpty {
                    remember(recipe.id) {
                      VisualAssetManager.buildVisualVariantsForRecipe(
                        recipe = recipe,
                        isAiGeneratedVisualsAvailable = true,
                      )
                    }
                  }
                  DishPreview25DCard(
                    recipe = recipe,
                    variants = variants,
                    capability = cap,
                    onRegenerateVisuals = onRegenerateVisuals,
                    resolvedVisual = resolvedVisual,
                  )
                }

                ChefRecipeBubbleTab.NUTRITION -> {
                  message.scalingReport?.let { report ->
                    AdaptiveNutritionAndScalingCard(
                      scalingReport = report,
                      nutrition = message.nutritionAnalysis,
                      onSelectServings = onSelectServings,
                    )
                  }
                }

                ChefRecipeBubbleTab.SAFETY -> {
                  message.validationBreakdown?.let { breakdown ->
                    RecipeValidationBreakdownCard(breakdown = breakdown)
                  }
                }
              }

              // Action Bar
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = { onSaveRecipe(recipe) },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                  modifier = if (isLatestRecipeMessage) Modifier.testTag("studio_save_recipe_button") else Modifier,
                ) {
                  Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Save")
                }
                OutlinedButton(
                  onClick = { onStartCooking(recipe.id) },
                  modifier = if (isLatestRecipeMessage) Modifier.testTag("studio_cook_button") else Modifier,
                ) {
                  Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Cook")
                }
                OutlinedButton(
                  onClick = { onEditRecipe(recipe.id) },
                  modifier = if (isLatestRecipeMessage) Modifier.testTag("studio_edit_recipe_button") else Modifier,
                ) {
                  Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Edit")
                }
                OutlinedButton(onClick = { onShopMissing(generated) }) {
                  Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Shop")
                }
                OutlinedButton(onClick = { onScheduleToday(recipe) }) {
                  Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Schedule")
                }
                OutlinedButton(
                  onClick = { onShareRecipe(recipe) },
                  modifier = if (isLatestRecipeMessage) Modifier.testTag("studio_share_export_button") else Modifier,
                ) {
                  Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Share")
                }
                TextButton(onClick = { onOpenFullRecipe(recipe.id) }) {
                  Text("Full View")
                }
              }

              // Follow-up Conversation Tweak Chips (for the latest recipe turn)
              if (isLatestRecipeMessage) {
                Text(
                  "Ask Chef to tweak this dish:",
                  style = MaterialTheme.typography.labelMedium,
                  color = ZestoryForestGreenDeep,
                  fontWeight = FontWeight.SemiBold,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  listOf(
                    RecipeRegenerationGoal.MAKE_QUICKER,
                    RecipeRegenerationGoal.REDUCE_MISSING,
                    RecipeRegenerationGoal.BUDGET_FRIENDLY,
                    RecipeRegenerationGoal.MAKE_HEALTHIER,
                    RecipeRegenerationGoal.GENERATE_ANOTHER,
                  ).forEach { goal ->
                    AssistChip(
                      onClick = { if (!isGenerating) onSelectRefinementGoal(goal) },
                      enabled = !isGenerating,
                      label = { Text(goal.label, style = MaterialTheme.typography.labelSmall) },
                      modifier = Modifier.testTag("studio_followup_${goal.name.lowercase()}"),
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudioKitchenFiltersSheet(
  state: StudioUiState,
  onSelectMode: (RecipeGenerationMode) -> Unit,
  onToggleIngredient: (String) -> Unit,
  onSelectAllKitchenStock: () -> Unit,
  onManualIngredientsChange: (String) -> Unit,
  onSelectCuisine: (String?) -> Unit,
  onSelectMealType: (MealType?) -> Unit,
  onSelectDifficulty: (RecipeDifficulty?) -> Unit,
  onSelectMaxMinutes: (Int?) -> Unit,
  onSelectServings: (Int) -> Unit,
  onToggleEquipment: (String) -> Unit,
  onSelectInstructionDetail: (InstructionDetailLevel) -> Unit,
  onSelectBudgetTier: (BudgetTier) -> Unit,
  onBudgetLimitChange: (String) -> Unit,
  onToggleDietaryTag: (DietaryTag) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      contentPadding = PaddingValues(bottom = 24.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Kitchen Stock & Preferences", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
              "Everything selected here shapes Chef's next reply automatically.",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryMutedText,
            )
          }
          TextButton(onClick = onDismiss) { Text("Done") }
        }
      }

      if (state.userPreferences.allergies.isNotEmpty() || state.userPreferences.strictDietaryTags.isNotEmpty()) {
        item {
          Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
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
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Cooking Style / Mode", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RecipeGenerationMode.entries.forEach { mode ->
              FilterChip(
                selected = state.selectedMode == mode,
                onClick = { onSelectMode(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("studio_mode_${mode.name.lowercase()}"),
              )
            }
          }
          Text(state.selectedMode.description, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
        }
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Your Kitchen Ingredients", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            TextButton(
              onClick = onSelectAllKitchenStock,
              modifier = Modifier.testTag("studio_use_inventory_button"),
            ) {
              Text("Select All Stock")
            }
          }
          if (state.leftoverIngredientNames.isNotEmpty()) {
            Text("Leftovers (Use First)", style = MaterialTheme.typography.labelMedium, color = ZestoryWarning)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              state.leftoverIngredientNames.forEach { name ->
                FilterChip(
                  selected = name in state.selectedIngredients,
                  onClick = { onToggleIngredient(name) },
                  label = { Text(name) },
                )
              }
            }
          }
          if (state.scannerIngredientNames.isNotEmpty() || state.inventoryIngredientNames.isNotEmpty()) {
            Text("Pantry & Scanned Items", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              (state.scannerIngredientNames + state.inventoryIngredientNames).distinct().take(18).forEach { name ->
                FilterChip(
                  selected = name in state.selectedIngredients,
                  onClick = { onToggleIngredient(name) },
                  label = { Text(name) },
                )
              }
            }
          }
          OutlinedTextField(
            value = state.manualIngredientInput,
            onValueChange = onManualIngredientsChange,
            label = { Text("Add extra ingredients (e.g. 2 eggs, spinach, garlic)") },
            minLines = 2,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("studio_manual_ingredients_input"),
          )
          if (state.structuredIngredients.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              state.structuredIngredients.take(10).forEach { item ->
                val badgeColor = when (item.availability) {
                  StudioIngredientAvailability.AVAILABLE_IN_INVENTORY -> ZestoryLeafGreenContainer
                  StudioIngredientAvailability.LEFTOVER_RESCUE -> ZestoryWarningContainer
                  StudioIngredientAvailability.AVAILABLE_IN_STUDIO -> ZestoryForestGreenSoft
                  else -> MaterialTheme.colorScheme.surfaceVariant
                }
                Surface(shape = RoundedCornerShape(10.dp), color = badgeColor) {
                  val qtyPart = item.quantity?.let { "${AdaptiveScalingEngine.formatQuantityWithUnit(it, item.rawUnit)} " }.orEmpty()
                  Text(
                    text = "$qtyPart${item.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
            }
          }
        }
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Cuisine & Meal", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            chatStudioCuisines.forEach { c ->
              FilterChip(
                selected = state.selectedCuisine == c,
                onClick = { onSelectCuisine(if (state.selectedCuisine == c) null else c) },
                label = { Text(c) },
              )
            }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MealType.entries.forEach { mt ->
              FilterChip(
                selected = state.selectedMealType == mt,
                onClick = { onSelectMealType(if (state.selectedMealType == mt) null else mt) },
                label = { Text(mt.label) },
              )
            }
            RecipeDifficulty.entries.forEach { d ->
              FilterChip(
                selected = state.selectedDifficulty == d,
                onClick = { onSelectDifficulty(if (state.selectedDifficulty == d) null else d) },
                label = { Text(d.label) },
              )
            }
          }
        }
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Time & Servings", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(15, 25, 35, 45, 60).forEach { mins ->
              FilterChip(
                selected = state.maxCookingMinutes == mins,
                onClick = { onSelectMaxMinutes(if (state.maxCookingMinutes == mins) null else mins) },
                label = { Text("≤${mins}m") },
              )
            }
            listOf(1, 2, 4, 6, 8).forEach { s ->
              FilterChip(
                selected = state.servingCount == s,
                onClick = { onSelectServings(s) },
                label = { Text("$s serv") },
              )
            }
          }
        }
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Equipment & Dietary Focus", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            chatStudioEquipmentOptions.forEach { eq ->
              FilterChip(
                selected = eq in state.selectedEquipment,
                onClick = { onToggleEquipment(eq) },
                label = { Text(eq) },
              )
            }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            InstructionDetailLevel.entries.forEach { lvl ->
              FilterChip(
                selected = state.instructionDetailLevel == lvl,
                onClick = { onSelectInstructionDetail(lvl) },
                label = { Text(lvl.label) },
              )
            }
            BudgetTier.entries.forEach { bt ->
              FilterChip(
                selected = state.budgetTier == bt,
                onClick = { onSelectBudgetTier(bt) },
                label = { Text(bt.label) },
              )
            }
          }
          OutlinedTextField(
            value = state.budgetLimitText,
            onValueChange = onBudgetLimitChange,
            label = { Text("Optional budget cap (e.g. 12.00)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
              DietaryTag.HEALTHY, DietaryTag.VEGAN, DietaryTag.VEGETARIAN,
              DietaryTag.GLUTEN_FREE, DietaryTag.DAIRY_FREE, DietaryTag.KETO,
              DietaryTag.PESCATARIAN, DietaryTag.HALAL,
            ).forEach { tag ->
              FilterChip(
                selected = tag in state.dietaryPreferences,
                onClick = { onToggleDietaryTag(tag) },
                label = { Text(tag.label) },
              )
            }
          }
        }
      }
    }
  }
}
