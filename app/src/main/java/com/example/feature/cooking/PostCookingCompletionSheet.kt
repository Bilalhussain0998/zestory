package com.example.feature.cooking

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.ProposedBatchDeduction
import com.example.core.model.CookingDifficultyFeedback
import com.example.core.model.Recipe

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PostCookingCompletionSheet(
  recipe: Recipe,
  defaultServings: Int,
  sessionElapsedMinutes: Int,
  proposedDeductions: List<ProposedBatchDeduction>,
  hasActiveHousehold: Boolean,
  onToggleDeduction: (String) -> Unit,
  onUpdateDeductionQty: (String, String) -> Unit,
  onCompleteCooking: (
    rating: Int,
    difficulty: CookingDifficultyFeedback,
    actualMinutes: Int?,
    actualServings: Int,
    notes: String,
    modifications: String,
    substitutions: String,
    photoUri: String?,
    savePersonalCopy: Boolean,
    recordLeftover: Boolean,
    leftoverQty: Double?,
    leftoverStorageId: String,
    leftoverNotes: String,
    markMealPlanComplete: Boolean,
    shareToHousehold: Boolean,
  ) -> Unit,
  onDismissWithoutCompleting: () -> Unit,
) {
  var rating by remember { mutableIntStateOf(5) }
  var difficulty by remember { mutableStateOf(CookingDifficultyFeedback.JUST_RIGHT) }
  var actualMinutesText by remember { mutableStateOf(sessionElapsedMinutes.coerceAtLeast(1).toString()) }
  var actualServingsText by remember { mutableStateOf(defaultServings.toString()) }
  var notes by remember { mutableStateOf("") }
  var modifications by remember { mutableStateOf("") }
  var substitutions by remember { mutableStateOf("") }
  var photoUri by remember { mutableStateOf<String?>(null) }
  var savePersonalCopy by remember { mutableStateOf(false) }
  var recordLeftover by remember { mutableStateOf(false) }
  var leftoverQtyText by remember { mutableStateOf("2") }
  var leftoverStorageId by remember { mutableStateOf("loc_fridge") }
  var leftoverNotes by remember { mutableStateOf("Shallow airtight container") }
  var markMealPlanComplete by remember { mutableStateOf(true) }
  var shareToHousehold by remember { mutableStateOf(hasActiveHousehold) }

  // Zero-permission Android Photo Picker per Google Play Photo/Video policy
  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    photoUri = uri?.toString()
  }

  ModalBottomSheet(onDismissRequest = onDismissWithoutCompleting) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        androidx.compose.material3.Surface(
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.size(64.dp),
        ) {
          com.example.core.designsystem.components.ZestoryFoodImage(
            title = recipe.title,
            imageRes = recipe.imageRes,
            remoteImageUrl = photoUri,
            qualityTier = com.example.core.visualization.VisualizationQualityTier.LOW,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text("Complete Cooking Session", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          Text(
            "Review ingredients consumed, log feedback, or save your kitchen tweaks for \"${recipe.title}\".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      val motion = LocalZestoryMotionConfig.current

      // Star Rating
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Rating:", style = MaterialTheme.typography.titleSmall)
        (1..5).forEach { star ->
          val isSelected = star <= rating
          val starScale by animateFloatAsState(
            targetValue = if (isSelected && !motion.isReducedMotion) 1.08f else 0.96f,
            animationSpec = motion.snappySpring(),
            label = "starScale_$star",
          )
          val starTint by animateColorAsState(
            targetValue = if (isSelected) ZestoryForestGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = motion.shortTween(),
            label = "starTint_$star",
          )
          IconButton(onClick = { rating = star }) {
            Icon(
              imageVector = if (isSelected) Icons.Filled.Star else Icons.Outlined.StarBorder,
              contentDescription = "Rate $star stars",
              tint = starTint,
              modifier = Modifier.graphicsLayer {
                scaleX = starScale
                scaleY = starScale
              },
            )
          }
        }
      }

      // Difficulty Feedback
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CookingDifficultyFeedback.entries.forEach { fb ->
          FilterChip(
            selected = difficulty == fb,
            onClick = { difficulty = fb },
            label = { Text(fb.label) },
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = actualMinutesText,
          onValueChange = { actualMinutesText = it },
          label = { Text("Actual Mins") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = actualServingsText,
          onValueChange = { actualServingsText = it },
          label = { Text("Servings") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }

      OutlinedTextField(
        value = notes,
        onValueChange = { notes = it },
        label = { Text("Cooking Notes (flavor, texture, timing)") },
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = modifications,
        onValueChange = { modifications = it },
        label = { Text("Modifications Made (optional)") },
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = substitutions,
        onValueChange = { substitutions = it },
        label = { Text("Substitutions Used (optional)") },
        modifier = Modifier.fillMaxWidth(),
      )

      // Optional Meal Photo via Photo Picker
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
          },
          modifier = Modifier.testTag("cooking_attach_photo_button"),
        ) {
          Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(if (photoUri == null) "Attach Dish Photo" else "Photo Selected")
        }
      }

      // Inventory Consumption Confirmation
      if (proposedDeductions.isNotEmpty()) {
        Text("Confirm Inventory Usage (FEFO)", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
        proposedDeductions.forEach { ded ->
          var qtyInput by remember(ded.id, ded.suggestedDeductQuantity) {
            mutableStateOf(ded.suggestedDeductQuantity?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty())
          }
          Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                  checked = ded.isSelected,
                  onCheckedChange = { onToggleDeduction(ded.id) },
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text("${ded.inventoryItemName} (${ded.batchLabel})", style = MaterialTheme.typography.titleSmall)
                  Text(
                    "Stock: ${ded.currentQuantity?.let { InventoryUnitAggregator.formatDecimal(it) } ?: "?"} ${ded.unit}",
                    style = MaterialTheme.typography.bodySmall,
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
                  onUpdateDeductionQty(ded.id, it)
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

      // Toggles: Leftovers, Personal Copy, Meal Plan, Household Activity
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Save Leftovers to Kitchen & Food Safety", style = MaterialTheme.typography.bodyMedium)
        Switch(checked = recordLeftover, onCheckedChange = { recordLeftover = it })
      }
      ZestoryCollapsibleSection(visible = recordLeftover) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = leftoverQtyText,
              onValueChange = { leftoverQtyText = it },
              label = { Text("Leftover Servings") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilterChip(
                selected = leftoverStorageId == "loc_fridge",
                onClick = { leftoverStorageId = "loc_fridge" },
                label = { Text("Fridge") },
              )
              FilterChip(
                selected = leftoverStorageId == "loc_freezer",
                onClick = { leftoverStorageId = "loc_freezer" },
                label = { Text("Freezer") },
              )
            }
          }
          OutlinedTextField(
            value = leftoverNotes,
            onValueChange = { leftoverNotes = it },
            label = { Text("Container / cooling notes") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Save as Personal Improved Copy", style = MaterialTheme.typography.bodyMedium)
        Switch(checked = savePersonalCopy, onCheckedChange = { savePersonalCopy = it })
      }

      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Mark Matching Today's Meal Plan Cooked", style = MaterialTheme.typography.bodyMedium)
        Switch(checked = markMealPlanComplete, onCheckedChange = { markMealPlanComplete = it })
      }

      if (hasActiveHousehold) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Share Completion to Household Activity", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = shareToHousehold, onCheckedChange = { shareToHousehold = it })
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        val finishInteraction = remember { MutableInteractionSource() }
        OutlinedButton(
          onClick = onDismissWithoutCompleting,
          modifier = Modifier.weight(1f).testTag("cooking_skip_deduct_button"),
        ) { Text("Keep Cooking") }
        Button(
          onClick = {
            onCompleteCooking(
              rating,
              difficulty,
              actualMinutesText.toIntOrNull(),
              actualServingsText.toIntOrNull()?.coerceIn(1, 24) ?: defaultServings,
              notes,
              modifications,
              substitutions,
              photoUri,
              savePersonalCopy,
              recordLeftover,
              leftoverQtyText.toDoubleOrNull(),
              leftoverStorageId,
              leftoverNotes,
              markMealPlanComplete,
              shareToHousehold,
            )
          },
          interactionSource = finishInteraction,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          modifier = Modifier
            .weight(1f)
            .zestoryPressScale(finishInteraction)
            .testTag("cooking_confirm_deduct_button"),
        ) { Text("Finish & Save") }
      }
      Spacer(Modifier.height(14.dp))
    }
  }
}
