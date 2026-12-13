package com.example.feature.discovery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.IngredientMatchMode
import com.example.core.model.RichSearchResult

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IngredientDiscoveryScreen(
  viewModel: DiscoveryViewModel,
  onNavigateBack: () -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
) {
  BackHandler(onBack = onNavigateBack)
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var customIngredientText by remember { mutableStateOf("") }

  val effectiveSelected = (state.selectedDiscoveryIngredients + state.selectedIngredients.map { it.displayName }).distinct()
  val stapleSuggestions = remember(state.inventoryIngredientNames) {
    val staples = listOf("Tomato", "Garlic", "Lemon", "Spinach", "Eggs", "Chicken", "Salmon", "Avocado", "Quinoa", "Chickpeas", "Pasta", "Cucumber", "Mixed Berries")
    (state.inventoryIngredientNames + staples).distinctBy { it.lowercase() }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = { Text("Ingredient Discovery") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("ingredient_discovery_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          if (state.selectedDiscoveryIngredients.isNotEmpty()) {
            TextButton(
              onClick = { viewModel.clearDiscoveryIngredients() },
              modifier = Modifier.testTag("ingredient_discovery_clear"),
            ) {
              Text("Clear")
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Kitchen, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(8.dp))
                Text("What Ingredients Do You Have?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              }
              Text(
                text = "Pick ingredients from your kitchen or type items manually (e.g. Aloo, Spinach, Eggs). Expiring stock gets priority ranking.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedTextField(
                  value = customIngredientText,
                  onValueChange = { customIngredientText = it },
                  placeholder = { Text("Add ingredient (e.g. garlic, aloo)") },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f).testTag("ingredient_discovery_custom_input"),
                )
                Button(
                  onClick = {
                    if (customIngredientText.isNotBlank()) {
                      customIngredientText.split(",").forEach { part ->
                        if (part.isNotBlank()) viewModel.toggleDiscoveryIngredient(part.trim())
                      }
                      customIngredientText = ""
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.testTag("ingredient_discovery_custom_add_button"),
                ) {
                  Icon(Icons.Outlined.Add, contentDescription = "Add ingredient", modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Add")
                }
              }

              if (state.expiringIngredientNames.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ZestoryWarningContainer.copy(alpha = 0.6f)) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                      Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(18.dp))
                      Spacer(Modifier.width(8.dp))
                      Column {
                        Text("Use-First Expiring Stock (${state.expiringIngredientNames.size})", style = MaterialTheme.typography.labelLarge, color = ZestoryWarning)
                        Text(
                          text = state.expiringIngredientNames.joinToString(", "),
                          style = MaterialTheme.typography.bodySmall,
                        )
                      }
                    }
                    OutlinedButton(
                      onClick = { viewModel.selectAllExpiringIngredients() },
                      modifier = Modifier.testTag("ingredient_discovery_select_expiring"),
                    ) {
                      Text("Use First")
                    }
                  }
                }
              }

              if (effectiveSelected.isNotEmpty()) {
                Text("Active Selection (${effectiveSelected.size})", style = MaterialTheme.typography.labelLarge, color = ZestoryForestGreen)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  effectiveSelected.forEach { ing ->
                    FilterChip(
                      selected = true,
                      onClick = { viewModel.toggleDiscoveryIngredient(ing) },
                      label = { Text(ing) },
                      trailingIcon = { Icon(Icons.Outlined.Clear, contentDescription = "Remove $ing", modifier = Modifier.size(14.dp)) },
                      colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ZestoryLeafGreenContainer,
                        selectedLabelColor = ZestoryForestGreenDeep,
                      ),
                    )
                  }
                }
              }

              Text("Quick Kitchen & Pantry Picks", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stapleSuggestions.forEach { name ->
                  val isPicked = effectiveSelected.any { it.equals(name, ignoreCase = true) }
                  val isExpiring = state.expiringIngredientNames.any { it.equals(name, ignoreCase = true) }
                  FilterChip(
                    selected = isPicked,
                    onClick = { viewModel.toggleDiscoveryIngredient(name) },
                    leadingIcon = if (isPicked) {
                      { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    } else null,
                    label = {
                      Text(if (isExpiring) "$name (Use First)" else name)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreenDeep,
                    ),
                    modifier = Modifier.testTag("ing_pick_${name.lowercase().replace(" ", "_")}"),
                  )
                }
              }

              Text("Matching Mode", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IngredientMatchMode.entries.forEach { mode ->
                  FilterChip(
                    selected = state.ingredientMatchMode == mode,
                    onClick = { viewModel.setIngredientMatchMode(mode) },
                    label = { Text(mode.label) },
                    modifier = Modifier.testTag("ingredient_mode_${mode.name}"),
                  )
                }
              }

              Text("Missing Ingredient Tolerance", style = MaterialTheme.typography.labelLarge)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "Any", 0 to "0 missing", 2 to "≤ 2 missing", 4 to "≤ 4 missing").forEach { (tol, label) ->
                  FilterChip(
                    selected = state.ingredientMaxMissing == tol,
                    onClick = { viewModel.setIngredientMaxMissing(tol) },
                    label = { Text(label) },
                  )
                }
              }
            }
          }
        }

        val group = state.ingredientDiscoveryGroup
        val totalFound = group.fullyAvailable.size + group.partiallyAvailable.size + group.needsExtraIngredients.size

        if (totalFound == 0) {
          item {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = ZestoryForestGreenSoft,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text("No recipes fit this exact combination", style = MaterialTheme.typography.titleMedium, color = ZestoryForestGreenDeep)
                Text(
                  text = "Try switching to Flexible Match or allowing a few extra pantry items.",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZestoryForestGreen,
                )
                if (state.ingredientMatchMode == IngredientMatchMode.EXACT_ONLY) {
                  TextButton(onClick = { viewModel.setIngredientMatchMode(IngredientMatchMode.FLEXIBLE) }) {
                    Text("Switch to Flexible Match")
                  }
                }
              }
            }
          }
        } else {
          if (group.fullyAvailable.isNotEmpty()) {
            item {
              IngredientGroupHeader(
                title = "Ready to Cook (${group.fullyAvailable.size})",
                subtitle = "100% of required ingredients selected",
              )
            }
            items(group.fullyAvailable, key = { "full_${it.matchResult.recipe.id}" }) { result ->
              IngredientMatchRichCard(
                result = result,
                isSaved = result.matchResult.recipe.id in state.savedRecipeIds,
                onClick = { onOpenRecipeDetail(result.matchResult.recipe.id) },
                onToggleSave = { viewModel.toggleSave(result.matchResult.recipe.id, result.matchResult.recipe.id in state.savedRecipeIds) },
              )
            }
          }

          if (group.partiallyAvailable.isNotEmpty()) {
            item {
              IngredientGroupHeader(
                title = "Almost Ready — 1–2 Missing (${group.partiallyAvailable.size})",
                subtitle = "Great flexible matches from your ingredients",
              )
            }
            items(group.partiallyAvailable, key = { "part_${it.matchResult.recipe.id}" }) { result ->
              IngredientMatchRichCard(
                result = result,
                isSaved = result.matchResult.recipe.id in state.savedRecipeIds,
                onClick = { onOpenRecipeDetail(result.matchResult.recipe.id) },
                onToggleSave = { viewModel.toggleSave(result.matchResult.recipe.id, result.matchResult.recipe.id in state.savedRecipeIds) },
              )
            }
          }

          if (group.needsExtraIngredients.isNotEmpty()) {
            item {
              IngredientGroupHeader(
                title = "Needs Extra Ingredients (${group.needsExtraIngredients.size})",
                subtitle = "Matches some of your selection; review missing items inside",
              )
            }
            items(group.needsExtraIngredients, key = { "extra_${it.matchResult.recipe.id}" }) { result ->
              IngredientMatchRichCard(
                result = result,
                isSaved = result.matchResult.recipe.id in state.savedRecipeIds,
                onClick = { onOpenRecipeDetail(result.matchResult.recipe.id) },
                onToggleSave = { viewModel.toggleSave(result.matchResult.recipe.id, result.matchResult.recipe.id in state.savedRecipeIds) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun IngredientGroupHeader(title: String, subtitle: String) {
  Column {
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun IngredientMatchRichCard(
  result: RichSearchResult,
  isSaved: Boolean,
  onClick: () -> Unit,
  onToggleSave: () -> Unit,
) {
  val match = result.matchResult
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val summary = "${match.availableRequiredCount}/${match.requiredCount} required (${match.availabilityPercent}%)" +
      if (match.missingIngredients.isNotEmpty()) " • Missing: ${match.missingIngredients.take(3).joinToString { it.name }}" else ""
    EditorialRecipeCard(
      title = match.recipe.title,
      cuisine = match.recipe.cuisine,
      cookMinutes = match.recipe.totalMinutes,
      dietaryLabel = match.recipe.dietaryTags.firstOrNull()?.label,
      availabilitySummary = summary,
      imageRes = match.recipe.imageRes,
      isSaved = isSaved,
      onClick = onClick,
      onToggleSave = onToggleSave,
      testTag = "ingredient_discovery_card_${match.recipe.id}",
    )
    if (result.matchExplanations.isNotEmpty()) {
      Text(
        text = result.matchExplanations.joinToString(" • "),
        style = MaterialTheme.typography.labelSmall,
        color = ZestoryForestGreen,
        modifier = Modifier.padding(horizontal = 6.dp),
      )
    }
    if (match.allergyWarnings.isNotEmpty()) {
      Text(
        text = "Allergy notice: ${match.allergyWarnings.joinToString()}",
        style = MaterialTheme.typography.labelSmall,
        color = ZestoryWarning,
        modifier = Modifier.padding(horizontal = 6.dp),
      )
    }
  }
}
