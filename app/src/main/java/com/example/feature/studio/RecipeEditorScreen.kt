package com.example.feature.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.designsystem.theme.ZestoryError
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.MealType
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeEditorScreen(
  recipeId: String,
  viewModel: RecipeStudioViewModel,
  onBack: () -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
) {
  BackHandler(onBack = onBack)
  LaunchedEffect(recipeId) {
    viewModel.loadRecipeForEditing(recipeId)
  }

  val state by viewModel.editorState.collectAsStateWithLifecycle()
  val recipe = state.recipe

  var showVersionDialog by remember { mutableStateOf(false) }
  var showShareDialog by remember { mutableStateOf(false) }
  var showSelectiveInputDialog by remember { mutableStateOf<RecipeEditOperation?>(null) }
  var editingIngredientIndex by remember { mutableStateOf<Int?>(null) }
  var editingStepIndex by remember { mutableStateOf<Int?>(null) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Recipe Editing Studio", style = MaterialTheme.typography.titleMedium)
            if (recipe != null) {
              Text(
                text = "${recipe.provenanceType.label} • ${state.versionHistory.size} version(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(
            onClick = viewModel::undoEdit,
            enabled = state.canUndo,
            modifier = Modifier.testTag("editor_undo_button"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo edit")
          }
          IconButton(
            onClick = viewModel::redoEdit,
            enabled = state.canRedo,
            modifier = Modifier.testTag("editor_redo_button"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo edit")
          }
          IconButton(
            onClick = { showVersionDialog = true },
            modifier = Modifier.testTag("editor_history_button"),
          ) {
            Icon(Icons.Outlined.History, contentDescription = "Version history & diff")
          }
          if (recipe != null) {
            IconButton(onClick = { showShareDialog = true }) {
              Icon(Icons.Outlined.Share, contentDescription = "Share or export")
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    if (recipe == null) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text("Loading recipe into studio...")
      }
      return@Scaffold
    }

    var titleField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.title) }
    var subtitleField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.subtitle) }
    var cuisineField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.cuisine) }
    var mealTypeField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.mealType) }
    var prepField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.prepMinutes.toString()) }
    var cookField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.cookMinutes.toString()) }
    var servingsField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.defaultServings.toString()) }
    var difficultyField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.difficulty) }
    var equipmentField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.equipment.joinToString(", ")) }
    var storageField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.storageGuidance.orEmpty()) }
    var servingNotesField by remember(recipe.id, recipe.lastModifiedAtMillis) { mutableStateOf(recipe.servingSuggestions.joinToString(", ")) }

    var newIngredientLine by remember { mutableStateOf("") }
    var newStepTitle by remember { mutableStateOf("") }
    var newStepInstruction by remember { mutableStateOf("") }
    var newStepMinutes by remember { mutableStateOf("5") }

    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .testTag("recipe_editor_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (state.isFromCatalogReadOnlyOrigin) {
        item {
          Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
            Text(
              "Curated Catalog Recipe: Saving changes creates a personalized copy so the original catalog entry stays intact.",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreenDeep,
              modifier = Modifier.padding(12.dp),
            )
          }
        }
      }

      state.statusMessage?.let { msg ->
        item {
          Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
            Text(msg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(10.dp))
          }
        }
      }

      // 1. Selective AI Section Regeneration (Preview Diff Before Applying)
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
              Text("Selective AI Section Regeneration", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            }
            Text(
              "Regenerate only the section you choose. Proposed changes preview side-by-side before replacing.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.isRunningSelectiveEdit) {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              listOf(
                RecipeEditOperation.REGENERATE_TITLE,
                RecipeEditOperation.REPLACE_INGREDIENT,
                RecipeEditOperation.REWRITE_STEP,
                RecipeEditOperation.SIMPLIFY_INSTRUCTIONS,
                RecipeEditOperation.REDUCE_PREP_TIME,
                RecipeEditOperation.SUGGEST_TECHNIQUE,
                RecipeEditOperation.CHANGE_CUISINE,
                RecipeEditOperation.ADJUST_SERVING_SUGGESTION,
              ).forEach { op ->
                FilterChip(
                  selected = false,
                  onClick = {
                    when (op) {
                      RecipeEditOperation.REPLACE_INGREDIENT,
                      RecipeEditOperation.REWRITE_STEP,
                      RecipeEditOperation.CHANGE_CUISINE -> showSelectiveInputDialog = op
                      else -> viewModel.requestSelectiveAiRegeneration(op)
                    }
                  },
                  label = { Text(op.label) },
                  modifier = Modifier.testTag("editor_regen_${op.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      // 2. Basic Metadata Card
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Recipe Metadata & Notes", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            OutlinedTextField(
              value = titleField,
              onValueChange = { titleField = it },
              label = { Text("Title") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_title_input"),
            )
            OutlinedTextField(
              value = subtitleField,
              onValueChange = { subtitleField = it },
              label = { Text("Description / Subtitle") },
              minLines = 2,
              modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = cuisineField,
                onValueChange = { cuisineField = it },
                label = { Text("Cuisine") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = servingsField,
                onValueChange = { servingsField = it },
                label = { Text("Servings") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(0.6f),
              )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = prepField,
                onValueChange = { prepField = it },
                label = { Text("Prep (m)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = cookField,
                onValueChange = { cookField = it },
                label = { Text("Cook (m)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              MealType.entries.forEach { mt ->
                FilterChip(selected = mealTypeField == mt, onClick = { mealTypeField = mt }, label = { Text(mt.label) })
              }
              RecipeDifficulty.entries.forEach { df ->
                FilterChip(selected = difficultyField == df, onClick = { difficultyField = df }, label = { Text(df.label) })
              }
            }
            OutlinedTextField(
              value = equipmentField,
              onValueChange = { equipmentField = it },
              label = { Text("Equipment (comma separated)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = storageField,
              onValueChange = { storageField = it },
              label = { Text("Storage Guidance") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = servingNotesField,
              onValueChange = { servingNotesField = it },
              label = { Text("Serving Suggestions (comma separated)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            Button(
              onClick = {
                viewModel.updateBasicMetadata(
                  title = titleField,
                  subtitle = subtitleField,
                  cuisine = cuisineField,
                  mealType = mealTypeField,
                  prepMinutes = prepField.toIntOrNull() ?: recipe.prepMinutes,
                  cookMinutes = cookField.toIntOrNull() ?: recipe.cookMinutes,
                  servings = servingsField.toIntOrNull() ?: recipe.defaultServings,
                  difficulty = difficultyField,
                  equipmentCsv = equipmentField,
                  storageGuidance = storageField,
                  servingSuggestionsCsv = servingNotesField,
                )
              },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier.testTag("editor_apply_metadata_button"),
            ) {
              Text("Apply Details")
            }
          }
        }
      }

      // 3. Ingredients Editor
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ingredients (${recipe.ingredients.size})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = newIngredientLine,
                onValueChange = { newIngredientLine = it },
                label = { Text("Add (e.g. 2 tbsp chopped basil)") },
                singleLine = true,
                modifier = Modifier
                  .weight(1f)
                  .testTag("editor_add_ingredient_input"),
              )
              Button(
                onClick = {
                  viewModel.addIngredientLine(newIngredientLine)
                  newIngredientLine = ""
                },
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
                modifier = Modifier.testTag("editor_add_ingredient_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = "Add ingredient")
              }
            }
            recipe.ingredients.forEachIndexed { idx, ing ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    val qty = com.example.core.ai.engine.AdaptiveScalingEngine.formatQuantityWithUnit(ing.baseQuantity, ing.unit)
                    Text(
                      text = "${qty.ifBlank { "to taste" }} ${ing.name}" + if (ing.isOptional) " (Optional)" else "",
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Medium,
                    )
                    Text(
                      text = "${ing.ingredientGroup}" + if (ing.preparationNote.isNotBlank()) " • ${ing.preparationNote}" else "",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = { editingIngredientIndex = idx }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit ${ing.name}", modifier = Modifier.size(18.dp))
                  }
                  IconButton(
                    onClick = { viewModel.removeIngredientAt(idx) },
                    enabled = recipe.ingredients.size > 1,
                  ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${ing.name}", tint = ZestoryError, modifier = Modifier.size(18.dp))
                  }
                }
              }
            }
          }
        }
      }

      // 4. Steps Editor
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ZestoryWarmOutline),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cooking Instructions (${recipe.steps.size})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
            recipe.steps.forEachIndexed { idx, step ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                      text = "${step.stepNumber}. ${step.title}" + (step.estimatedMinutes?.let { " (~${it}m)" }.orEmpty()),
                      style = MaterialTheme.typography.titleSmall,
                      modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.moveStep(idx, idx - 1) }, enabled = idx > 0) {
                      Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move step up", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { viewModel.moveStep(idx, idx + 1) }, enabled = idx < recipe.steps.lastIndex) {
                      Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move step down", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { editingStepIndex = idx }) {
                      Icon(Icons.Outlined.Edit, contentDescription = "Edit step", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { viewModel.removeStepAt(idx) }, enabled = recipe.steps.size > 1) {
                      Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete step", tint = ZestoryError, modifier = Modifier.size(16.dp))
                    }
                  }
                  Text(step.instruction, style = MaterialTheme.typography.bodySmall)
                }
              }
            }

            OutlinedTextField(
              value = newStepTitle,
              onValueChange = { newStepTitle = it },
              label = { Text("New Step Title") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = newStepInstruction,
                onValueChange = { newStepInstruction = it },
                label = { Text("Step instruction") },
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = newStepMinutes,
                onValueChange = { newStepMinutes = it },
                label = { Text("Min") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.width(72.dp),
              )
            }
            OutlinedButton(
              onClick = {
                viewModel.addStep(newStepTitle, newStepInstruction, newStepMinutes.toIntOrNull(), null)
                newStepTitle = ""
                newStepInstruction = ""
              },
              modifier = Modifier.testTag("editor_add_step_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Add Step")
            }
          }
        }
      }

      // 5. Validation, Scaling & Save Actions
      state.validationBreakdown?.let { breakdown ->
        item { RecipeValidationBreakdownCard(breakdown = breakdown) }
      }
      state.scalingReport?.let { rep ->
        item {
          AdaptiveNutritionAndScalingCard(
            scalingReport = rep,
            nutrition = state.nutritionAnalysis,
            onSelectServings = { newServings ->
              viewModel.updateBasicMetadata(
                title = titleField,
                subtitle = subtitleField,
                cuisine = cuisineField,
                mealType = mealTypeField,
                prepMinutes = prepField.toIntOrNull() ?: recipe.prepMinutes,
                cookMinutes = cookField.toIntOrNull() ?: recipe.cookMinutes,
                servings = newServings,
                difficulty = difficultyField,
                equipmentCsv = equipmentField,
                storageGuidance = storageField,
                servingSuggestionsCsv = servingNotesField,
              )
            },
          )
        }
      }

      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = viewModel::requestSaveRecipe,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
            modifier = Modifier
              .weight(1f)
              .height(50.dp)
              .testTag("editor_save_button"),
          ) {
            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (state.isFromCatalogReadOnlyOrigin) "Save as New Recipe" else "Save Changes")
          }
          OutlinedButton(
            onClick = viewModel::saveAsNewCopy,
            modifier = Modifier
              .height(50.dp)
              .testTag("editor_save_copy_button"),
          ) {
            Text("Save Copy")
          }
        }
        state.lastSavedRecipeId?.let { savedId ->
          Spacer(Modifier.height(8.dp))
          TextButton(onClick = { onOpenRecipeDetail(savedId) }) {
            Text("Open Saved Recipe Detail")
          }
        }
      }
    }
  }

  // Selective AI Input Dialog (Target Ingredient / Step / Cuisine)
  showSelectiveInputDialog?.let { op ->
    var fieldA by remember(op) {
      mutableStateOf(
        when (op) {
          RecipeEditOperation.REPLACE_INGREDIENT -> recipe?.ingredients?.firstOrNull()?.name.orEmpty()
          RecipeEditOperation.REWRITE_STEP -> "1"
          RecipeEditOperation.CHANGE_CUISINE -> "Mediterranean"
          else -> ""
        },
      )
    }
    var fieldB by remember(op) { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showSelectiveInputDialog = null },
      title = { Text(op.label) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          when (op) {
            RecipeEditOperation.REPLACE_INGREDIENT -> {
              OutlinedTextField(value = fieldA, onValueChange = { fieldA = it }, label = { Text("Ingredient to replace") })
              OutlinedTextField(value = fieldB, onValueChange = { fieldB = it }, label = { Text("Preferred replacement (optional)") })
            }
            RecipeEditOperation.REWRITE_STEP -> {
              OutlinedTextField(
                value = fieldA,
                onValueChange = { fieldA = it },
                label = { Text("Step number (1..${recipe?.steps?.size ?: 1})") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              )
              OutlinedTextField(value = fieldB, onValueChange = { fieldB = it }, label = { Text("Rewrite note (e.g. crispier texture)") })
            }
            RecipeEditOperation.CHANGE_CUISINE -> {
              OutlinedTextField(value = fieldA, onValueChange = { fieldA = it }, label = { Text("Target cuisine") })
            }
            else -> Unit
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            when (op) {
              RecipeEditOperation.REPLACE_INGREDIENT -> viewModel.requestSelectiveAiRegeneration(
                operation = op,
                targetIngredientName = fieldA,
                replacementName = fieldB.ifBlank { null },
              )
              RecipeEditOperation.REWRITE_STEP -> viewModel.requestSelectiveAiRegeneration(
                operation = op,
                targetStepNumber = fieldA.toIntOrNull() ?: 1,
                instructionNotes = fieldB.ifBlank { null },
              )
              RecipeEditOperation.CHANGE_CUISINE -> viewModel.requestSelectiveAiRegeneration(
                operation = op,
                targetCuisine = fieldA,
              )
              else -> Unit
            }
            showSelectiveInputDialog = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Preview Changes") }
      },
      dismissButton = { TextButton(onClick = { showSelectiveInputDialog = null }) { Text("Cancel") } },
    )
  }

  // Selective AI Proposed Diff Preview Dialog (Requires Confirmation Before Mutating)
  state.pendingSelectiveEdit?.let { preview ->
    AlertDialog(
      onDismissRequest = viewModel::dismissPendingSelectiveEdit,
      title = { Text("Preview Proposed Changes") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(preview.editSummary, style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
          Text("Modified Sections: ${preview.modifiedFields.joinToString(", ")}", style = MaterialTheme.typography.labelMedium)
          Text("New Title: ${preview.updatedRecipe.title}", style = MaterialTheme.typography.bodySmall)
          Text(
            "Steps (${preview.updatedRecipe.steps.size}): " +
              (preview.updatedRecipe.steps.firstOrNull()?.instruction?.take(120) ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::applyPendingSelectiveEdit,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("confirm_selective_edit_button"),
        ) { Text("Apply Change") }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissPendingSelectiveEdit) { Text("Discard") }
      },
    )
  }

  // Overwrite Confirmation Dialog
  if (state.showOverwriteConfirmDialog) {
    AlertDialog(
      onDismissRequest = viewModel::dismissOverwriteConfirmDialog,
      title = { Text("Save Changes to Recipe?") },
      text = {
        Text("Do you want to overwrite your existing saved recipe with a new version snapshot, or save this as a separate recipe copy?")
      },
      confirmButton = {
        Button(
          onClick = viewModel::confirmOverwriteSave,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("confirm_overwrite_save_button"),
        ) { Text("Overwrite Original") }
      },
      dismissButton = {
        Row {
          TextButton(onClick = viewModel::saveAsNewCopy) { Text("Save as Copy") }
          TextButton(onClick = viewModel::dismissOverwriteConfirmDialog) { Text("Cancel") }
        }
      },
    )
  }

  // Version History & Comparison Dialog
  if (showVersionDialog) {
    AlertDialog(
      onDismissRequest = {
        viewModel.clearVersionDiff()
        showVersionDialog = false
      },
      title = { Text("Recipe Version History") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          state.versionDiff?.let { diff ->
            Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Diff: v${diff.fromVersion} vs Current Working Copy", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
                diff.diffLines.forEach { line -> Text("• $line", style = MaterialTheme.typography.bodySmall) }
              }
            }
          }
          LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(
              count = state.versionHistory.size,
              key = { idx -> "ver_${state.versionHistory[idx].versionNumber}" },
            ) { idx ->
              val ver = state.versionHistory[idx]
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Text("v${ver.versionNumber}: ${ver.changeSummary}", style = MaterialTheme.typography.labelLarge)
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { viewModel.compareWithPreviousVersion(ver) }) { Text("Compare") }
                    TextButton(onClick = {
                      viewModel.restoreVersion(ver)
                      showVersionDialog = false
                    }) { Text("Restore") }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          viewModel.clearVersionDiff()
          showVersionDialog = false
        }) { Text("Close") }
      },
    )
  }

  // Ingredient inline edit dialog
  val ingIdx = editingIngredientIndex
  val targetIng = recipe?.ingredients?.getOrNull(ingIdx ?: -1)
  if (ingIdx != null && targetIng != null) {
    var name by remember(targetIng) { mutableStateOf(targetIng.name) }
    var qty by remember(targetIng) { mutableStateOf(targetIng.baseQuantity?.toString().orEmpty()) }
    var unit by remember(targetIng) { mutableStateOf(targetIng.unit) }
    var prep by remember(targetIng) { mutableStateOf(targetIng.preparationNote) }
    var group by remember(targetIng) { mutableStateOf(targetIng.ingredientGroup) }
    var optional by remember(targetIng) { mutableStateOf(targetIng.isOptional) }

    AlertDialog(
      onDismissRequest = { editingIngredientIndex = null },
      title = { Text("Edit Ingredient") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = qty,
              onValueChange = { qty = it },
              label = { Text("Quantity") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit") }, modifier = Modifier.weight(1f))
          }
          OutlinedTextField(value = prep, onValueChange = { prep = it }, label = { Text("Preparation note (e.g. diced)") })
          OutlinedTextField(value = group, onValueChange = { group = it }, label = { Text("Group (e.g. Sauce)") })
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = optional, onCheckedChange = { optional = it })
            Text("Optional ingredient")
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateIngredientAt(
              ingIdx,
              targetIng.copy(
                name = name.ifBlank { targetIng.name },
                baseQuantity = qty.toDoubleOrNull(),
                unit = unit.trim(),
                preparationNote = prep.trim(),
                preparationState = prep.trim(),
                ingredientGroup = group.ifBlank { "Main" },
                isOptional = optional,
              ),
            )
            editingIngredientIndex = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Update") }
      },
      dismissButton = { TextButton(onClick = { editingIngredientIndex = null }) { Text("Cancel") } },
    )
  }

  // Step inline edit dialog
  val stIdx = editingStepIndex
  val targetStep = recipe?.steps?.getOrNull(stIdx ?: -1)
  if (stIdx != null && targetStep != null) {
    var stTitle by remember(targetStep) { mutableStateOf(targetStep.title) }
    var stInst by remember(targetStep) { mutableStateOf(targetStep.instruction) }
    var stMin by remember(targetStep) { mutableStateOf(targetStep.estimatedMinutes?.toString().orEmpty()) }
    var stTech by remember(targetStep) { mutableStateOf(targetStep.techniqueNote.orEmpty()) }

    AlertDialog(
      onDismissRequest = { editingStepIndex = null },
      title = { Text("Edit Step ${targetStep.stepNumber}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = stTitle, onValueChange = { stTitle = it }, label = { Text("Step title") })
          OutlinedTextField(value = stInst, onValueChange = { stInst = it }, label = { Text("Instruction") }, minLines = 3)
          OutlinedTextField(
            value = stMin,
            onValueChange = { stMin = it },
            label = { Text("Estimated minutes") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          )
          OutlinedTextField(value = stTech, onValueChange = { stTech = it }, label = { Text("Technique note (optional)") })
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateStepAt(stIdx, stTitle, stInst, stMin.toIntOrNull(), stTech)
            editingStepIndex = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Update") }
      },
      dismissButton = { TextButton(onClick = { editingStepIndex = null }) { Text("Cancel") } },
    )
  }

  if (showShareDialog && recipe != null) {
    RecipeShareExportDialog(
      recipe = recipe,
      servings = recipe.defaultServings,
      nutrition = state.nutritionAnalysis,
      onDismiss = { showShareDialog = false },
    )
  }
}
