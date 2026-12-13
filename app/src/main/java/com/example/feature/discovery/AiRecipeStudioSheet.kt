package com.example.feature.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.BudgetTier
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.KitchenCommandPlan
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeGenerationRequest
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.designsystem.motion.ZestoryAiThinkingCard
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.MealType
import com.example.core.model.RecipeDifficulty

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiRecipeStudioSheet(
  operatingMode: AiOperatingMode,
  isGenerating: Boolean,
  aiStatusMessage: String?,
  generatedResult: GeneratedRecipeResult?,
  generatedProvenance: AiProvenance?,
  commandPlan: KitchenCommandPlan?,
  availableCuisines: List<String>,
  onGenerate: (RecipeGenerationRequest) -> Unit,
  onRegenerate: (RecipeGenerationRequest, RecipeRegenerationGoal) -> Unit,
  onCancelGeneration: () -> Unit,
  onRunKitchenCommand: (String) -> Unit,
  onConfirmCommandPlan: (KitchenCommandPlan) -> Unit,
  onOpenGeneratedRecipe: (String) -> Unit,
  onOpenFullStudio: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  var selectedMode by remember { mutableStateOf(RecipeGenerationMode.QUICK) }
  var selectedCuisine by remember { mutableStateOf<String?>(null) }
  var selectedMealType by remember { mutableStateOf<MealType?>(null) }
  var selectedMaxMinutes by remember { mutableStateOf<Int?>(null) }
  var selectedDifficulty by remember { mutableStateOf<RecipeDifficulty?>(null) }
  var selectedBudget by remember { mutableStateOf(BudgetTier.MODERATE) }
  var selectedServings by remember { mutableIntStateOf(2) }
  var missingTolerance by remember { mutableIntStateOf(2) }
  var cookingMethod by remember { mutableStateOf("") }
  var dishName by remember { mutableStateOf("") }
  var kitchenCommand by remember { mutableStateOf("") }

  fun buildRequest() = RecipeGenerationRequest(
    mode = selectedMode,
    cuisine = selectedCuisine,
    mealType = selectedMealType,
    maxCookingMinutes = selectedMaxMinutes,
    difficulty = selectedDifficulty,
    servingCount = selectedServings,
    missingIngredientTolerance = missingTolerance,
    cookingMethod = cookingMethod.ifBlank { null },
    budget = selectedBudget,
    requestedDishName = dishName.ifBlank { null },
  )

  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("AI Recipe Studio", style = MaterialTheme.typography.titleLarge)
            Text(
              text = "Provider Mode: ${operatingMode.label} • Free access",
              style = MaterialTheme.typography.bodySmall,
              color = if (operatingMode == AiOperatingMode.DEMO_SIMULATED) ZestoryForestGreen else ZestoryWarning,
            )
          }
          Row {
            TextButton(
              onClick = {
                onDismiss()
                onOpenFullStudio()
              },
              modifier = Modifier.testTag("ai_studio_open_full_button"),
            ) { Text("Full Studio") }
            TextButton(onClick = onDismiss) { Text("Close") }
          }
        }
      }

      // Generation Modes
      item {
        Text("Generation Mode", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          RecipeGenerationMode.entries.forEach { mode ->
            FilterChip(
              selected = selectedMode == mode,
              onClick = { selectedMode = mode },
              label = { Text(mode.label) },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = ZestoryLeafGreenContainer,
                selectedLabelColor = ZestoryForestGreenDeep,
              ),
              modifier = Modifier.testTag("ai_studio_mode_${mode.name}"),
            )
          }
        }
        Spacer(Modifier.height(4.dp))
        Text(
          text = selectedMode.description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      item(key = "ai_sheet_specific_dish") {
        ZestoryCollapsibleSection(visible = selectedMode == RecipeGenerationMode.SPECIFIC_DISH) {
          OutlinedTextField(
            value = dishName,
            onValueChange = { dishName = it },
            label = { Text("Dish name to adapt") },
            placeholder = { Text("e.g. Shakshuka, Stir-Fry, Tacos") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ai_studio_dish_input"),
          )
        }
      }

      item(key = "ai_sheet_advanced_controls") {
        ZestoryCollapsibleSection(visible = selectedMode == RecipeGenerationMode.ADVANCED) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cuisine", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              availableCuisines.forEach { c ->
                FilterChip(
                  selected = selectedCuisine == c,
                  onClick = { selectedCuisine = if (selectedCuisine == c) null else c },
                  label = { Text(c) },
                )
              }
            }
            Text("Max Time & Difficulty", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(15, 25, 40).forEach { mins ->
                FilterChip(
                  selected = selectedMaxMinutes == mins,
                  onClick = { selectedMaxMinutes = if (selectedMaxMinutes == mins) null else mins },
                  label = { Text("≤ ${mins}m") },
                )
              }
              RecipeDifficulty.entries.forEach { diff ->
                FilterChip(
                  selected = selectedDifficulty == diff,
                  onClick = { selectedDifficulty = if (selectedDifficulty == diff) null else diff },
                  label = { Text(diff.label) },
                )
              }
            }
            Text("Meal Type & Budget", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MealType.entries.forEach { meal ->
                FilterChip(
                  selected = selectedMealType == meal,
                  onClick = { selectedMealType = if (selectedMealType == meal) null else meal },
                  label = { Text(meal.label) },
                )
              }
              BudgetTier.entries.forEach { tier ->
                FilterChip(
                  selected = selectedBudget == tier,
                  onClick = { selectedBudget = tier },
                  label = { Text(tier.label) },
                )
              }
            }
            OutlinedTextField(
              value = cookingMethod,
              onValueChange = { cookingMethod = it },
              label = { Text("Preferred method / equipment (optional)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }

      // Generate / Cancel Row
      item {
        val generateInteraction = remember { MutableInteractionSource() }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          Button(
            onClick = { onGenerate(buildRequest()) },
            enabled = !isGenerating,
            interactionSource = generateInteraction,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
            modifier = Modifier
              .weight(1f)
              .zestoryPressScale(generateInteraction, enabled = !isGenerating)
              .testTag("ai_studio_generate_button"),
          ) {
            if (isGenerating) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
              Spacer(Modifier.width(8.dp))
              Text("Generating...")
            } else {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text("Generate Recipe")
            }
          }
          if (isGenerating) {
            OutlinedButton(onClick = onCancelGeneration) {
              Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Cancel")
            }
          }
        }
      }

      item(key = "ai_sheet_thinking_stage") {
        ZestoryCollapsibleSection(visible = isGenerating) {
          ZestoryAiThinkingCard(
            stageLabel = "Crafting ${selectedMode.label} recipe...",
            detailText = "Checking allergy locks, available ingredients, and cooking steps.",
          )
        }
      }

      // Honest Status / Error / Unconfigured Notice
      item(key = "ai_sheet_status_notice") {
        ZestoryCollapsibleSection(visible = aiStatusMessage != null) {
          aiStatusMessage?.let { msg ->
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
              Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
              }
            }
          }
        }
      }

      // Generated Result Preview + 8 Regeneration Actions
      item(key = "ai_sheet_generated_result") {
        ZestoryCollapsibleSection(visible = generatedResult != null) {
          generatedResult?.let { res ->
            ZestoryStaggeredEntrance(entranceKey = "ai_sheet_result_${res.recipe.id}", index = 0) {
              Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = ZestoryForestGreenSoft),
                border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.4f)),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text(
                    text = generatedProvenance?.label ?: res.recipe.sourceAttribution,
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
                  )
                  Text(res.recipe.title, style = MaterialTheme.typography.titleMedium, color = ZestoryForestGreenDeep)
                  Text(res.recipe.subtitle, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen)
                  Text(
                    text = "Available: ${res.availableIngredientNames.size} • Missing: ${res.missingIngredientNames.size} • ${res.safetyReport.verdict.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreenDeep,
                  )
                  Button(
                    onClick = { onOpenGeneratedRecipe(res.recipe.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().testTag("ai_studio_open_result_button"),
                  ) {
                    Text("Open Generated Recipe")
                  }
                  Text("Refine or Regenerate:", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecipeRegenerationGoal.entries.forEach { goal ->
                      OutlinedButton(
                        onClick = { onRegenerate(buildRequest(), goal) },
                        modifier = Modifier.testTag("ai_studio_regen_${goal.name}"),
                      ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(goal.label, style = MaterialTheme.typography.labelSmall)
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Natural-Language Kitchen Assistant Command Planner
      item {
        Card(
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Kitchen Command Assistant", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
              value = kitchenCommand,
              onValueChange = { kitchenCommand = it },
              label = { Text("Ask e.g. \"Find recipes in 20 minutes\" or \"Use first\"") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("ai_studio_command_input"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { onRunKitchenCommand(kitchenCommand) },
                enabled = kitchenCommand.isNotBlank(),
                modifier = Modifier.testTag("ai_studio_command_run"),
              ) { Text("Plan Action") }
              TextButton(onClick = {
                kitchenCommand = "Find recipes I can make in 20 minutes"
                onRunKitchenCommand(kitchenCommand)
              }) { Text("Try ≤20m") }
            }
            ZestoryCollapsibleSection(visible = commandPlan != null) {
              commandPlan?.let { plan ->
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryLeafGreenContainer) {
                  Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(plan.summary, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreenDeep)
                    plan.guidanceItems.forEach { line ->
                      Text("• $line", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreenDeep)
                    }
                    if (plan.proposedActions.isNotEmpty()) {
                      Button(
                        onClick = { onConfirmCommandPlan(plan) },
                        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                        modifier = Modifier.testTag("ai_studio_command_confirm"),
                      ) {
                        Text(if (plan.requiresConfirmation) "Confirm Action" else "Apply Filter")
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
