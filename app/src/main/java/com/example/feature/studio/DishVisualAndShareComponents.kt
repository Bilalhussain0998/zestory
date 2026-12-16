package com.example.feature.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.designsystem.theme.ZestoryError
import com.example.core.designsystem.theme.ZestoryErrorContainer
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestorySuccess
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.designsystem.components.ZestoryDishVisualShowcase
import com.example.core.intelligence.RecipeExportManager
import com.example.core.model.Recipe
import com.example.core.model.RecipeExportFormat
import com.example.core.model.RecipeValidationBreakdown
import com.example.core.model.RecipeVisualAsset
import com.example.core.model.ServingScalingReport
import com.example.core.model.ThreeDPreviewCapability
import com.example.core.model.VisualFallbackMode
import com.example.core.visualization.ResolvedDishVisual
import com.example.core.visualization.VisualizationTier

/**
 * Hybrid 2D / 2.5D / 3D Dish Visual & Variant Viewer.
 * Clearly distinguishes AI concepts, catalog reference photography, layered 2.5D depth,
 * and validated GLB/glTF 3D dish assets without fabricating missing models.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DishPreview25DCard(
  recipe: Recipe,
  variants: List<RecipeVisualAsset>,
  capability: ThreeDPreviewCapability,
  onRegenerateVisuals: () -> Unit,
  modifier: Modifier = Modifier,
  resolvedVisual: ResolvedDishVisual? = null,
) {
  var selectedIdx by remember(variants) { mutableIntStateOf(0) }
  var preferredTier by remember(resolvedVisual?.recipeId) { mutableStateOf<VisualizationTier?>(null) }
  var rotationYDeg by remember { mutableFloatStateOf(0f) }
  var rotationXDeg by remember { mutableFloatStateOf(0f) }
  val activeAsset = variants.getOrNull(selectedIdx)
  val drawableRes = activeAsset?.fallbackDrawableRes?.takeIf { it != 0 }
    ?: recipe.imageRes.takeIf { it != 0 }
    ?: R.drawable.img_dish_harvest_bowl

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("dish_25d_preview_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ZestoryWarmOutline),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Outlined.ViewInAr, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(18.dp))
          Text(
            text = when (capability.activeFallbackMode) {
              VisualFallbackMode.GLB_ASSET_REFERENCE -> "3D Asset & 2.5D Preview"
              VisualFallbackMode.INTERACTIVE_2_5D_TURNTABLE -> "Interactive 2.5D Dish Preview"
              VisualFallbackMode.STATIC_CATALOG_IMAGE -> "Dish Visual Preview"
            },
            style = MaterialTheme.typography.titleSmall,
            color = ZestoryForestGreenDeep,
          )
        }
        TextButton(
          onClick = {
            rotationXDeg = 0f
            rotationYDeg = 0f
            onRegenerateVisuals()
          },
          modifier = Modifier.testTag("regenerate_visuals_button"),
        ) {
          Icon(Icons.Outlined.Refresh, contentDescription = "Regenerate dish visual variants", modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Refresh Visuals")
        }
      }

      val reducedMotionActive =
        com.example.core.designsystem.theme.LocalAccessibilityPreferences.current.reducedMotionEnabled ||
          com.example.core.designsystem.theme.LocalPerformanceProfile.current.reduceComplexAnimations
      var useInteractiveTilt by remember(resolvedVisual?.recipeId) { mutableStateOf(false) }

      if (resolvedVisual != null && selectedIdx == 0) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val can25D = resolvedVisual.layeredAsset?.hasValidatedSegmentation == true && !reducedMotionActive
          val can3D = !resolvedVisual.cachedLocalGlbPath.isNullOrBlank()
          FilterChip(
            selected = preferredTier == null && !useInteractiveTilt,
            onClick = {
              useInteractiveTilt = false
              preferredTier = null
            },
            label = { Text("Auto (${resolvedVisual.selectedTier.label})") },
            modifier = Modifier.testTag("visual_tier_auto_chip"),
          )
          FilterChip(
            selected = useInteractiveTilt || (can25D && preferredTier == VisualizationTier.LAYERED_2_5D),
            onClick = {
              if (can25D) {
                useInteractiveTilt = false
                preferredTier = VisualizationTier.LAYERED_2_5D
              } else {
                useInteractiveTilt = true
              }
            },
            label = { Text("2.5D Tilt") },
            modifier = Modifier.testTag("visual_tier_25d_chip"),
          )
          FilterChip(
            selected = !useInteractiveTilt && preferredTier == VisualizationTier.PHOTOGRAPHY_2D,
            onClick = {
              useInteractiveTilt = false
              preferredTier = VisualizationTier.PHOTOGRAPHY_2D
            },
            label = { Text("2D Photo") },
            modifier = Modifier.testTag("visual_tier_2d_chip"),
          )
          if (can3D) {
            FilterChip(
              selected = !useInteractiveTilt && preferredTier == VisualizationTier.INTERACTIVE_3D,
              onClick = {
                useInteractiveTilt = false
                preferredTier = VisualizationTier.INTERACTIVE_3D
              },
              label = { Text("3D Model") },
              modifier = Modifier.testTag("visual_tier_3d_chip"),
            )
          }
        }
      }

      if (resolvedVisual != null && selectedIdx == 0 && !useInteractiveTilt) {
        ZestoryDishVisualShowcase(
          resolvedVisual = resolvedVisual,
          preferredTierOverride = preferredTier,
          showModeBadge = true,
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp),
        )
      } else {
        // Interactive 2.5D drag-tilt showcase
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
              detectDragGestures { change, dragAmount ->
                change.consume()
                rotationYDeg = (rotationYDeg + dragAmount.x * 0.16f).coerceIn(-18f, 18f)
                rotationXDeg = (rotationXDeg - dragAmount.y * 0.12f).coerceIn(-12f, 12f)
              }
            }
            .graphicsLayer {
              rotationY = rotationYDeg
              rotationX = rotationXDeg
              cameraDistance = 14f * density
              shadowElevation = 12f
            },
        ) {
          Image(
            painter = painterResource(id = drawableRes),
            contentDescription = activeAsset?.promptUsed ?: recipe.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(
                Brush.verticalGradient(
                  colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f)),
                  startY = 120f,
                ),
              ),
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp)
              .align(Alignment.TopStart),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Surface(
              shape = RoundedCornerShape(50),
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            ) {
              Text(
                text = when {
                  activeAsset?.isAiGeneratedConcept == true -> "AI Concept Visual"
                  activeAsset?.isVerifiedRealPhoto == true -> "Catalog Reference Photo"
                  else -> "Representative Concept"
                },
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreenDeep,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
            Surface(
              shape = RoundedCornerShape(50),
              color = Color.Black.copy(alpha = 0.58f),
            ) {
              Text(
                text = "Drag to tilt 2.5D",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
          Column(
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(12.dp),
          ) {
            Text(
              text = activeAsset?.assetType?.label ?: "Dish Presentation",
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
              fontWeight = FontWeight.SemiBold,
            )
            activeAsset?.promptUsed?.let {
              Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 2,
              )
            }
          }
        }
      }

      if (variants.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          variants.forEachIndexed { idx, v ->
            FilterChip(
              selected = idx == selectedIdx,
              onClick = { selectedIdx = idx },
              label = { Text(v.assetType.label.substringBefore(" ")) },
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = ZestoryForestGreenSoft,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = resolvedVisual?.provenance?.let { prov ->
            "${prov.provenanceLabel} (v${prov.version}) • ${prov.fallbackReason ?: resolvedVisual.capabilitySummary.statusReason}"
          } ?: capability.statusMessage,
          style = MaterialTheme.typography.bodySmall,
          color = ZestoryForestGreenDeep,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
      }

      if (activeAsset != null && (!activeAsset.isConsistentWithRecipe || activeAsset.validationNotes.isNotEmpty())) {
        activeAsset.validationNotes.take(2).forEach { note ->
          Text(
            text = "• $note",
            style = MaterialTheme.typography.bodySmall,
            color = if (activeAsset.isConsistentWithRecipe) MaterialTheme.colorScheme.onSurfaceVariant else ZestoryError,
          )
        }
      }
    }
  }
}

/**
 * Epistemic transparency & structural validation summary card.
 * Clearly separates validated structural checks, AI suggestions, estimates, and unverified facts.
 */
@Composable
fun RecipeValidationBreakdownCard(
  breakdown: RecipeValidationBreakdown,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("recipe_validation_breakdown_card"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (breakdown.isStructurallyValid && breakdown.isSafetyCleared) {
        MaterialTheme.colorScheme.surface
      } else {
        ZestoryErrorContainer
      },
    ),
    border = BorderStroke(
      1.dp,
      if (breakdown.isStructurallyValid && breakdown.isSafetyCleared) ZestoryWarmOutline else ZestoryError,
    ),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
          imageVector = if (breakdown.isStructurallyValid && breakdown.isSafetyCleared) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
          contentDescription = null,
          tint = if (breakdown.isStructurallyValid && breakdown.isSafetyCleared) ZestorySuccess else ZestoryError,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = if (breakdown.isStructurallyValid && breakdown.isSafetyCleared) {
            "Culinary Validation & Epistemic Summary"
          } else {
            "Validation Issues Found (${breakdown.blockingErrors.size})"
          },
          style = MaterialTheme.typography.titleSmall,
        )
      }

      breakdown.blockingErrors.forEach { err ->
        Text("• Blocking: $err", style = MaterialTheme.typography.bodySmall, color = ZestoryError)
      }
      breakdown.warnings.forEach { warn ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
          Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(15.dp))
          Text(warn, style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
        }
      }

      if (breakdown.validatedStructuralFacts.isNotEmpty()) {
        Text("Verified Structural Checks", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
        breakdown.validatedStructuralFacts.forEach {
          Text("✓ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
      }
      if (breakdown.aiCulinarySuggestions.isNotEmpty()) {
        Text("Culinary Suggestions (Optional)", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
        breakdown.aiCulinarySuggestions.take(4).forEach {
          Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (breakdown.estimatedValues.isNotEmpty()) {
        Text("Estimated Figures", style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
        breakdown.estimatedValues.forEach {
          Text("≈ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = ZestoryWarningContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Info, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(breakdown.testingDisclaimer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            breakdown.unverifiedInformation.take(2).forEach { info ->
              Text("• $info", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
    }
  }
}

/**
 * Interactive Serving Scaling & Ingredient-Level Nutrition Card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdaptiveNutritionAndScalingCard(
  scalingReport: ServingScalingReport,
  nutrition: NutritionAnalysisResult?,
  onSelectServings: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("adaptive_scaling_nutrition_card"),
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
        Text("Adaptive Servings & Nutrition", style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
        Row(verticalAlignment = Alignment.CenterVertically) {
          OutlinedButton(
            onClick = { onSelectServings((scalingReport.targetServings - 1).coerceAtLeast(1)) },
            modifier = Modifier.size(34.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
          ) { Text("-") }
          Text(
            text = " ${scalingReport.targetServings} ",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 6.dp),
          )
          OutlinedButton(
            onClick = { onSelectServings((scalingReport.targetServings + 1).coerceAtMost(24)) },
            modifier = Modifier.size(34.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
          ) { Text("+") }
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AdaptiveScalingEngine.servingPresets.forEach { preset ->
          FilterChip(
            selected = scalingReport.targetServings == preset,
            onClick = { onSelectServings(preset) },
            label = { Text("$preset serv") },
          )
        }
      }

      if (scalingReport.scalingWarnings.isNotEmpty()) {
        Surface(shape = RoundedCornerShape(10.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            scalingReport.scalingWarnings.forEach { w ->
              Text("• $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
          }
        }
      }

      if (scalingReport.lines.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Scaled Quantities (Original base: ${scalingReport.baseServings} servings preserved):",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          scalingReport.lines.take(8).forEach { line ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(line.ingredientName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              Text(
                text = line.formattedScaled + if (line.formattedOriginal.isNotBlank() && line.targetChangedFromBase(scalingReport)) " (base ${line.formattedOriginal})" else "",
                style = MaterialTheme.typography.bodySmall,
                color = ZestoryForestGreenDeep,
                fontWeight = FontWeight.Medium,
              )
            }
          }
        }
      }

      if (nutrition != null) {
        Surface(shape = RoundedCornerShape(12.dp), color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Estimated Nutrition", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreenDeep)
              Text(
                "Coverage: ${nutrition.referenceCoveragePercent}%",
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryForestGreenDeep,
              )
            }
            Text(
              "Per Serving: ~${nutrition.perServing.caloriesPerServing} kcal • P ${nutrition.perServing.proteinGrams}g • C ${nutrition.perServing.carbsGrams}g • F ${nutrition.perServing.fatGrams}g",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              "Whole Recipe (${nutrition.servings} servings): ~${nutrition.wholeRecipeCalories} kcal" +
                listOfNotNull(
                  nutrition.fiberGramsPerServing?.let { "Fiber ${it}g" },
                  nutrition.sugarGramsPerServing?.let { "Sugar ${it}g" },
                  nutrition.sodiumMgPerServing?.let { "Sodium ${it}mg" },
                ).joinToString(" • ").let { if (it.isNotBlank()) " | $it / serv" else "" },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (nutrition.micronutrientsSummary.isNotEmpty()) {
              Text(
                "Key Micronutrients / serv: " + nutrition.micronutrientsSummary.entries.joinToString(" • ") { "${it.key} ${it.value}" },
                style = MaterialTheme.typography.bodySmall,
                color = ZestoryForestGreenDeep,
              )
            }
            if (nutrition.unverifiedIngredients.isNotEmpty() || nutrition.missingQuantityIngredients.isNotEmpty()) {
              Text(
                "Unmatched or quantity-missing ingredients excluded from exact sum: " +
                  (nutrition.unverifiedIngredients + nutrition.missingQuantityIngredients).joinToString(", "),
                style = MaterialTheme.typography.labelSmall,
                color = ZestoryWarning,
              )
            }
            Text(
              nutrition.disclaimer,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

private fun com.example.core.model.ServingScalingLine.targetChangedFromBase(report: ServingScalingReport): Boolean =
  report.baseServings != report.targetServings

/**
 * Multi-format Share & Export Dialog (Formatted Text, Recipe Card PNG, PDF).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeShareExportDialog(
  recipe: Recipe,
  servings: Int,
  nutrition: NutritionAnalysisResult?,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var selectedFormat by remember { mutableStateOf(RecipeExportFormat.FORMATTED_TEXT) }
  var exportMessage by remember { mutableStateOf<String?>(null) }
  val previewText = remember(recipe, servings, nutrition) {
    RecipeExportManager.formatRecipeText(recipe, servings, nutrition)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Share & Export Recipe") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Provenance: ${recipe.provenanceType.label} • Scaled to $servings servings",
          style = MaterialTheme.typography.labelMedium,
          color = ZestoryForestGreenDeep,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          RecipeExportFormat.entries.forEach { fmt ->
            FilterChip(
              selected = selectedFormat == fmt,
              onClick = { selectedFormat = fmt },
              label = { Text(fmt.label) },
              modifier = Modifier.testTag("export_format_${fmt.name.lowercase()}"),
            )
          }
        }
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = 210.dp),
        ) {
          Text(
            text = previewText,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
              .padding(10.dp)
              .verticalScroll(rememberScrollState()),
          )
        }
        exportMessage?.let {
          Text(it, style = MaterialTheme.typography.labelMedium, color = ZestoryForestGreenDeep)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val ok = RecipeExportManager.launchShareSheet(
            context = context,
            recipes = listOf(recipe),
            servingsForSingle = servings,
            nutritionForSingle = nutrition,
            format = selectedFormat,
          )
          exportMessage = if (ok) "Share sheet opened for ${selectedFormat.label}." else "Could not open share sheet on this device."
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("confirm_share_export_button"),
      ) {
        Icon(
          imageVector = if (selectedFormat == RecipeExportFormat.PDF_DOCUMENT) Icons.Outlined.PictureAsPdf else Icons.Outlined.Share,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Share ${selectedFormat.extension.uppercase()}")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}
