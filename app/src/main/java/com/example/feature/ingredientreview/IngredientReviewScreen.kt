package com.example.feature.ingredientreview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.IngredientCategory

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IngredientReviewScreen(
  viewModel: IngredientReviewViewModel,
  onNavigateBackToScanner: () -> Unit,
  onFindRecipes: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var editingTarget by remember { mutableStateOf<DetectedIngredient?>(null) }
  var showAddDialog by remember { mutableStateOf(false) }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Review Ingredients", style = MaterialTheme.typography.titleLarge)
            Text(
              text = "${state.selectedIngredients.size} ready for matching",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(
            onClick = onNavigateBackToScanner,
            modifier = Modifier.testTag("review_back_button"),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to scanner")
          }
        },
        actions = {
          TextButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.testTag("review_add_manual_button"),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
    bottomBar = {
      Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
          contentAlignment = Alignment.Center,
        ) {
          Button(
            onClick = onFindRecipes,
            enabled = state.selectedIngredients.isNotEmpty(),
            modifier = Modifier
              .widthIn(max = 600.dp)
              .fillMaxWidth()
              .height(54.dp)
              .testTag("review_find_recipes_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = ZestoryForestGreen,
              contentColor = Color.White,
            ),
          ) {
            Icon(Icons.Outlined.RestaurantMenu, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Find Recipes", style = MaterialTheme.typography.titleMedium)
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (state.selectedIngredients.isEmpty()) {
          item {
            Card(
              shape = RoundedCornerShape(20.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text("No ingredients selected yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                  text = "Add ingredients manually or return to the scanner to select detected foods.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedButton(onClick = { showAddDialog = true }) {
                  Text("Add Ingredient")
                }
              }
            }
          }
        }

        items(state.selectedIngredients, key = { it.id }) { item ->
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .size(46.dp)
                  .clip(CircleShape)
                  .background(ZestoryForestGreenSoft),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = item.displayName.take(1).uppercase(),
                  style = MaterialTheme.typography.titleMedium,
                  color = ZestoryForestGreen,
                )
              }
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = item.displayName,
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                val qtySummary = listOf(item.quantity, item.unit).filter { it.isNotBlank() }.joinToString(" ")
                Text(
                  text = buildString {
                    append(item.category.displayName)
                    if (qtySummary.isNotBlank()) append(" • $qtySummary")
                    if (item.source == DetectionSource.DEMO_SAMPLE) append(" • Demo Sample")
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.source != DetectionSource.MANUAL_ENTRY) {
                  Text(
                    text = item.freshness.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = ZestoryForestGreen,
                  )
                }
              }
              IconButton(
                onClick = { editingTarget = item },
                modifier = Modifier.testTag("review_edit_${item.normalizedKey}"),
              ) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit ${item.displayName}")
              }
              IconButton(
                onClick = { viewModel.removeIngredient(item.id) },
                modifier = Modifier.testTag("review_remove_${item.normalizedKey}"),
              ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${item.displayName}")
              }
            }
          }
        }

        // Uncertain Matches awaiting user confirmation
        if (state.needsConfirmationItems.isNotEmpty()) {
          item {
            Spacer(Modifier.height(6.dp))
            Text(
              text = "Uncertain Matches — Tap to Confirm",
              style = MaterialTheme.typography.titleMedium,
              color = ZestoryWarning,
            )
          }
          items(state.needsConfirmationItems, key = { "uncertain_${it.id}" }) { item ->
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = ZestoryWarningContainer),
            ) {
              Column(modifier = Modifier.padding(14.dp)) {
                Text(item.displayName, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  item.possibleMatches.forEach { option ->
                    AssistChip(
                      onClick = { viewModel.confirmMatch(item.id, option) },
                      label = { Text("Confirm: $option") },
                    )
                  }
                  AssistChip(
                    onClick = { viewModel.dismissUncertainMatch(item.id) },
                    label = { Text("None of these") },
                  )
                }
              }
            }
          }
        }

        // Packaged Food Label Extraction section (separate from product identity)
        if (state.packagedItems.isNotEmpty()) {
          item {
            Spacer(Modifier.height(6.dp))
            Text(
              text = "Packaged Food Label Extraction",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground,
            )
          }
          items(state.packagedItems, key = { "pkg_${it.id}" }) { item ->
            val pkg = item.packagedFoodInfo ?: return@items
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            ) {
              Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ZestoryForestGreen)
                Spacer(Modifier.width(12.dp))
                Column {
                  Text(
                    text = pkg.productName ?: item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                  )
                  Text(
                    text = "Extracted label (${(pkg.extractionConfidence * 100).toInt()}% confidence): ${pkg.extractedIngredients.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        // Restore recently removed detections
        if (state.recentlyRemoved.isNotEmpty()) {
          item {
            Spacer(Modifier.height(6.dp))
            Text(
              text = "Recently Removed",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              state.recentlyRemoved.forEach { removed ->
                Surface(
                  shape = RoundedCornerShape(50),
                  color = ZestoryLeafGreenContainer,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    TextButton(
                      onClick = { viewModel.restoreRemoved(removed.id) },
                      contentPadding = PaddingValues(0.dp),
                    ) {
                      Text("Restore ${removed.displayName}", color = ZestoryForestGreen)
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

  // Edit Name & Optional Quantity (blank by default, never required)
  editingTarget?.let { target ->
    var nameText by remember(target.id) { mutableStateOf(target.displayName) }
    var qtyText by remember(target.id) { mutableStateOf(target.quantity) }
    var unitText by remember(target.id) { mutableStateOf(target.unit) }
    AlertDialog(
      onDismissRequest = { editingTarget = null },
      title = { Text("Edit Ingredient") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = nameText,
            onValueChange = { nameText = it },
            label = { Text("Ingredient name") },
            singleLine = true,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = qtyText,
              onValueChange = { qtyText = it },
              label = { Text("Quantity (optional)") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = unitText,
              onValueChange = { unitText = it },
              label = { Text("Unit (optional)") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateIngredient(target.id, nameText, qtyText, unitText)
            editingTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { editingTarget = null }) { Text("Cancel") }
      },
    )
  }

  if (showAddDialog) {
    var nameText by remember { mutableStateOf("") }
    var qtyText by remember { mutableStateOf("") }
    var unitText by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddDialog = false },
      title = { Text("Add Ingredient") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = nameText,
            onValueChange = { nameText = it },
            label = { Text("Ingredient name") },
            singleLine = true,
            modifier = Modifier.testTag("review_add_name_input"),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = qtyText,
              onValueChange = { qtyText = it },
              label = { Text("Qty (optional)") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = unitText,
              onValueChange = { unitText = it },
              label = { Text("Unit (optional)") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (nameText.isNotBlank()) {
              viewModel.addManual(nameText, qtyText, unitText)
            }
            showAddDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
          modifier = Modifier.testTag("review_add_confirm_button"),
        ) { Text("Add") }
      },
      dismissButton = {
        TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
      },
    )
  }
}
