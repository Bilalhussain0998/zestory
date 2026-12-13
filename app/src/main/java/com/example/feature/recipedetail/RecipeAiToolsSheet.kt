package com.example.feature.recipedetail

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.validation.RecipeEditOperation
import com.example.core.ai.validation.RecipeVersionEntry
import com.example.core.ai.validation.SubstitutionOption
import com.example.core.ai.validation.VisualGuidanceResult
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.Recipe
import com.example.core.model.RecipeIngredient

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeAiToolsSheet(
  recipe: Recipe,
  operatingMode: AiOperatingMode,
  aiToolStatus: String?,
  substitutions: List<SubstitutionOption>,
  substitutionTarget: RecipeIngredient?,
  versionHistory: List<RecipeVersionEntry>,
  isTranslatedActive: Boolean,
  translatedLanguageCode: String?,
  visualGuidance: VisualGuidanceResult?,
  onRequestSubstitutions: (RecipeIngredient) -> Unit,
  onConfirmSubstitution: (RecipeIngredient, SubstitutionOption) -> Unit,
  onRequestEdit: (RecipeEditOperation, String?, String?, String?) -> Unit,
  onRestoreVersion: (RecipeVersionEntry) -> Unit,
  onTranslate: (String) -> Unit,
  onRevertTranslation: () -> Unit,
  onRequestVisualGuidance: () -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedSection by remember { mutableStateOf("EDIT") } // EDIT, SUBSTITUTE, TRANSLATE, VISUAL
  var targetCuisine by remember { mutableStateOf("Mediterranean") }
  var replaceFrom by remember { mutableStateOf(recipe.ingredients.firstOrNull()?.name.orEmpty()) }
  var replaceTo by remember { mutableStateOf("") }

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
            Text("AI Recipe Tools", style = MaterialTheme.typography.titleLarge)
            Text(
              text = "Mode: ${operatingMode.label}",
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryForestGreen,
            )
          }
          TextButton(onClick = onDismiss) { Text("Close") }
        }
      }

      item {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = selectedSection == "EDIT",
            onClick = { selectedSection = "EDIT" },
            leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("Edit & Versions") },
            modifier = Modifier.testTag("recipe_ai_tab_edit"),
          )
          FilterChip(
            selected = selectedSection == "SUBSTITUTE",
            onClick = { selectedSection = "SUBSTITUTE" },
            leadingIcon = { Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("Substitutions") },
            modifier = Modifier.testTag("recipe_ai_tab_sub"),
          )
          FilterChip(
            selected = selectedSection == "TRANSLATE",
            onClick = { selectedSection = "TRANSLATE" },
            leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("Translate") },
            modifier = Modifier.testTag("recipe_ai_tab_translate"),
          )
          FilterChip(
            selected = selectedSection == "VISUAL",
            onClick = {
              selectedSection = "VISUAL"
              onRequestVisualGuidance()
            },
            leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("Visuals") },
            modifier = Modifier.testTag("recipe_ai_tab_visual"),
          )
        }
      }

      aiToolStatus?.let { msg ->
        item {
          Surface(shape = RoundedCornerShape(12.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(msg, style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
            }
          }
        }
      }

      when (selectedSection) {
        "EDIT" -> {
          item {
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Selective Recipe Editing", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  OutlinedButton(onClick = { onRequestEdit(RecipeEditOperation.MAKE_QUICKER, null, null, null) }) {
                    Text("Make Quicker")
                  }
                  OutlinedButton(onClick = { onRequestEdit(RecipeEditOperation.MAKE_BUDGET_FRIENDLY, null, null, null) }) {
                    Text("Budget-Friendly")
                  }
                  OutlinedButton(onClick = { onRequestEdit(RecipeEditOperation.ADAPT_TO_EQUIPMENT, null, null, null) }) {
                    Text("Adapt Equipment")
                  }
                  OutlinedButton(onClick = { onRequestEdit(RecipeEditOperation.CHANGE_CUISINE, null, null, targetCuisine) }) {
                    Text("Twist Cuisine")
                  }
                }
                OutlinedTextField(
                  value = replaceFrom,
                  onValueChange = { replaceFrom = it },
                  label = { Text("Ingredient to replace") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = replaceTo,
                  onValueChange = { replaceTo = it },
                  label = { Text("Replacement ingredient") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                Button(
                  onClick = { onRequestEdit(RecipeEditOperation.REPLACE_INGREDIENT, replaceFrom, replaceTo, null) },
                  enabled = replaceFrom.isNotBlank() && replaceTo.isNotBlank(),
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  modifier = Modifier.fillMaxWidth(),
                ) { Text("Selective Replace") }
              }
            }
          }
          if (versionHistory.isNotEmpty()) {
            item {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.History, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Version History (${versionHistory.size})", style = MaterialTheme.typography.titleSmall)
              }
            }
            items(versionHistory, key = { "ver_${it.versionNumber}" }) { ver ->
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = ZestoryForestGreenSoft,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text("v${ver.versionNumber}: ${ver.changeSummary}", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreenDeep)
                    Text("Modified: ${ver.modifiedFields.joinToString()}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
                  }
                  TextButton(onClick = { onRestoreVersion(ver) }) { Text("Restore") }
                }
              }
            }
          }
        }
        "SUBSTITUTE" -> {
          item {
            Text("Tap an ingredient to preview safe substitutions:", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              recipe.ingredients.forEach { ing ->
                FilterChip(
                  selected = substitutionTarget?.id == ing.id,
                  onClick = { onRequestSubstitutions(ing) },
                  label = { Text(ing.name) },
                )
              }
            }
          }
          items(substitutions, key = { it.substituteName }) { opt ->
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${opt.substituteName} (${opt.safetyReport.verdict.label})", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
                val qtyStr = opt.replacementQuantity?.let { "$it ${opt.replacementUnit}" } ?: opt.replacementUnit
                if (qtyStr.isNotBlank()) {
                  Text("Suggested amount: $qtyStr", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreen)
                }
                Text("Taste: ${opt.tasteImpact} • Texture: ${opt.textureImpact}", style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreenDeep)
                Text(opt.limitations, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                substitutionTarget?.let { orig ->
                  Button(
                    onClick = { onConfirmSubstitution(orig, opt) },
                    enabled = opt.isSafeToSuggest,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  ) { Text("Confirm & Apply Swap") }
                }
              }
            }
          }
        }
        "TRANSLATE" -> {
          item {
            Text("Translate recipe while preserving quantities, units & cooking temperatures:", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("es" to "Spanish", "fr" to "French", "ur" to "Urdu", "ar" to "Arabic").forEach { (code, name) ->
                FilterChip(
                  selected = translatedLanguageCode == code && isTranslatedActive,
                  onClick = { onTranslate(code) },
                  label = { Text(name) },
                )
              }
            }
            if (isTranslatedActive) {
              Spacer(Modifier.height(8.dp))
              OutlinedButton(onClick = onRevertTranslation) {
                Text("Restore Original Language")
              }
            }
          }
        }
        "VISUAL" -> {
          item {
            Surface(shape = RoundedCornerShape(14.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Visual Guidance Architecture", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
                Text(
                  text = visualGuidance?.statusMessage ?: "Visual generation request decoupled from ERNIE 5.5 text generation.",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                )
                visualGuidance?.promptUsed?.let { prompt ->
                  Text("Prompt key: $prompt", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
