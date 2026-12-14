package com.example.feature.saved

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryScrollToTopButton
import com.example.core.designsystem.motion.zestoryScrollItemMotion
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.HouseholdMember
import com.example.core.model.RecipeCollection
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.ShoppingListItem
import com.example.core.model.ShoppingSortOption

@Composable
fun SavedScreen(
  viewModel: SavedViewModel,
  onOpenRecipeDetail: (String) -> Unit,
  onExploreRecipes: () -> Unit,
  onOpenMealPlanner: () -> Unit = {},
  onOpenHouseholdHub: () -> Unit = {},
  onOpenRecipeStudio: () -> Unit = {},
  onOpenRecipeEditor: (String) -> Unit = {},
  nativeAdManager: com.example.core.ads.NativeAdManager? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val adSlotStates by (nativeAdManager?.slotStates
    ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap<com.example.core.ads.AdPlacement, com.example.core.ads.AdSlotUiState>()) })
    .collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(nativeAdManager, state.activeSection, state.savedRecipes.isNotEmpty()) {
    if (nativeAdManager != null && state.activeSection == SavedTabSection.RECIPES && state.savedRecipes.isNotEmpty()) {
      nativeAdManager.requestAdIfEligible(
        placement = com.example.core.ads.AdPlacement.SAVED_RECIPES,
        currentRoute = com.example.core.navigation.ZestoryRoutes.SAVED,
      )
    }
  }

  var showCreateCollectionDialog by remember { mutableStateOf(false) }
  var editingCollection by remember { mutableStateOf<RecipeCollection?>(null) }
  var showCreateListDialog by remember { mutableStateOf(false) }
  var showManageListDialog by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<ShoppingListItem?>(null) }
  var assignMemberTargetItem by remember { mutableStateOf<ShoppingListItem?>(null) }
  var showAddItemDialog by remember { mutableStateOf(false) }
  var showSortMenu by remember { mutableStateOf(false) }

  LaunchedEffect(state.statusMessage) {
    state.statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissStatus()
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { _ ->
    val listState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        state = listState,
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 760.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Saved & Shopping", style = MaterialTheme.typography.headlineMedium)
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                  onClick = onOpenRecipeStudio,
                  shape = RoundedCornerShape(12.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                  modifier = Modifier.testTag("saved_open_studio_button"),
                ) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Create")
                }
                OutlinedButton(
                  onClick = onOpenMealPlanner,
                  shape = RoundedCornerShape(12.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                  modifier = Modifier.testTag("saved_open_meal_planner_button"),
                ) {
                  Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Plan")
                }
              }
            }
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              SegmentedButton(
                selected = state.activeSection == SavedTabSection.RECIPES,
                onClick = { viewModel.selectSection(SavedTabSection.RECIPES) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("saved_tab_recipes"),
              ) { Text("Saved Recipes") }
              SegmentedButton(
                selected = state.activeSection == SavedTabSection.SHOPPING,
                onClick = { viewModel.selectSection(SavedTabSection.SHOPPING) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("saved_tab_shopping"),
              ) { Text("Shopping Lists") }
            }
          }
        }

        if (state.activeSection == SavedTabSection.RECIPES) {
          item {
            LazyRow(
              contentPadding = PaddingValues(horizontal = 20.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              items(state.collections, key = { it.id }) { collection ->
                FilterChip(
                  selected = collection.id == state.selectedCollectionId,
                  onClick = { viewModel.selectCollection(collection.id) },
                  label = { Text("${collection.name} (${collection.recipeIds.size})") },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZestoryLeafGreenContainer,
                    selectedLabelColor = ZestoryForestGreen,
                  ),
                  modifier = Modifier.testTag("saved_collection_chip_${collection.id}"),
                )
              }
              item {
                OutlinedButton(
                  onClick = { showCreateCollectionDialog = true },
                  shape = RoundedCornerShape(50),
                  contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                  modifier = Modifier.testTag("saved_new_collection_button"),
                ) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("New Collection")
                }
              }
            }
          }

          val activeCustomCollection = state.collections.firstOrNull { it.id == state.selectedCollectionId && !it.isDefault }
          if (activeCustomCollection != null) {
            item {
              Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = ZestoryForestGreenSoft.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(activeCustomCollection.name, style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreen)
                      if (activeCustomCollection.description.isNotBlank()) {
                        Text(activeCustomCollection.description, style = MaterialTheme.typography.bodySmall)
                      }
                      Text(
                        text = if (activeCustomCollection.isSharedWithHousehold) "Shared with household workspace" else "Private personal collection",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Row {
                      IconButton(onClick = { viewModel.moveCollectionOrder(activeCustomCollection.id, moveEarlier = true) }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Move collection earlier", modifier = Modifier.size(18.dp))
                      }
                      IconButton(onClick = { viewModel.moveCollectionOrder(activeCustomCollection.id, moveEarlier = false) }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Move collection later", modifier = Modifier.size(18.dp))
                      }
                      IconButton(
                        onClick = { editingCollection = activeCustomCollection },
                        modifier = Modifier.testTag("saved_edit_collection_button"),
                      ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit collection", modifier = Modifier.size(18.dp))
                      }
                      IconButton(
                        onClick = { viewModel.duplicateCollection(activeCustomCollection.id) },
                        modifier = Modifier.testTag("saved_duplicate_collection_button"),
                      ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate collection", modifier = Modifier.size(18.dp))
                      }
                      IconButton(
                        onClick = {
                          val text = viewModel.buildCollectionShareText(activeCustomCollection)
                          val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, activeCustomCollection.name)
                            putExtra(Intent.EXTRA_TEXT, text)
                          }
                          context.startActivity(Intent.createChooser(intent, "Share Collection"))
                        },
                        modifier = Modifier.testTag("saved_share_collection_button"),
                      ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share collection", modifier = Modifier.size(18.dp))
                      }
                    }
                  }
                }
              }
            }
          }

          item {
            OutlinedTextField(
              value = state.searchQuery,
              onValueChange = { viewModel.setSearchQuery(it) },
              placeholder = { Text("Search saved recipes") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              singleLine = true,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
          }
          if (state.savedRecipes.isEmpty()) {
            item {
              Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
              ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                  Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(40.dp))
                  Spacer(Modifier.height(10.dp))
                  Text("No saved recipes here yet", style = MaterialTheme.typography.titleMedium)
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = "Tap the bookmark icon on any dish to save it for offline cooking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Spacer(Modifier.height(14.dp))
                  Button(
                    onClick = onExploreRecipes,
                    colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                  ) { Text("Explore Recipes") }
                }
              }
            }
          } else {
            item {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${state.savedRecipes.size} saved recipe(s)",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  TextButton(
                    onClick = {
                      com.example.core.intelligence.RecipeExportManager.launchShareSheet(
                        context = context,
                        recipes = state.savedRecipes,
                        format = com.example.core.model.RecipeExportFormat.FORMATTED_TEXT,
                      )
                    },
                    modifier = Modifier.testTag("saved_export_all_text_button"),
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share Text")
                  }
                  TextButton(
                    onClick = {
                      com.example.core.intelligence.RecipeExportManager.launchShareSheet(
                        context = context,
                        recipes = state.savedRecipes,
                        format = com.example.core.model.RecipeExportFormat.PDF_DOCUMENT,
                      )
                    },
                    modifier = Modifier.testTag("saved_export_all_pdf_button"),
                  ) {
                    Text("Export PDF")
                  }
                }
              }
            }
            items(state.savedRecipes, key = { it.id }) { recipe ->
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 20.dp)
                  .animateItem()
                  .zestoryScrollItemMotion(listState, recipe.id),
              ) {
                EditorialRecipeCard(
                  title = recipe.title,
                  cuisine = recipe.cuisine,
                  cookMinutes = recipe.cookMinutes,
                  dietaryLabel = recipe.dietaryTags.firstOrNull()?.label,
                  availabilitySummary = "${recipe.provenanceType.label} • ${recipe.ingredients.size} ingredients",
                  imageRes = recipe.imageRes,
                  isSaved = true,
                  onClick = { onOpenRecipeDetail(recipe.id) },
                  onToggleSave = { viewModel.toggleSave(recipe.id) },
                  testTag = "saved_recipe_card_${recipe.id}",
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                  TextButton(onClick = { onOpenRecipeEditor(recipe.id) }) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit in Studio", style = MaterialTheme.typography.labelSmall)
                  }
                  if (activeCustomCollection != null) {
                    TextButton(onClick = { viewModel.removeRecipeFromCollection(activeCustomCollection.id, recipe.id) }) {
                      Text("Remove from ${activeCustomCollection.name}", style = MaterialTheme.typography.labelSmall)
                    }
                  }
                }
              }
            }
            val savedAdState = adSlotStates[com.example.core.ads.AdPlacement.SAVED_RECIPES]
            if (savedAdState is com.example.core.ads.AdSlotUiState.Loaded) {
              item(key = "ad_slot_saved_recipes") {
                com.example.core.designsystem.components.ZestoryNativeAdSlot(
                  placement = com.example.core.ads.AdPlacement.SAVED_RECIPES,
                  currentRoute = com.example.core.navigation.ZestoryRoutes.SAVED,
                  adManager = nativeAdManager,
                  modifier = Modifier.padding(horizontal = 20.dp),
                )
              }
            }
          }
        } else {
          // ADVANCED SHOPPING LISTS
          item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                item {
                  FilterChip(
                    selected = !state.isSharedWorkspace,
                    onClick = { viewModel.switchWorkspace(null) },
                    label = { Text("Personal") },
                  )
                }
                items(state.availableHouseholds, key = { "shop_ws_${it.id}" }) { hh ->
                  FilterChip(
                    selected = state.activeWorkspaceId == hh.id,
                    onClick = { viewModel.switchWorkspace(hh.id) },
                    label = { Text("${hh.avatarEmoji} ${hh.name}") },
                  )
                }
                item {
                  OutlinedButton(
                    onClick = onOpenHouseholdHub,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Households")
                  }
                }
              }
              if (state.isSharedWorkspace && !state.canEditShopping) {
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = ZestoryWarningContainer,
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) {
                  Text(
                    text = "View-only shopping permissions in ${state.activeWorkspaceName}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZestoryWarning,
                    modifier = Modifier.padding(10.dp),
                  )
                }
              }
              LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                items(state.shoppingLists, key = { it.id }) { list ->
                  FilterChip(
                    selected = list.id == state.activeShoppingListId,
                    onClick = { viewModel.selectShoppingList(list.id) },
                    label = {
                      val suffix = if (list.isArchived) " (Archived)" else ""
                      Text("${list.name}$suffix (${list.completedCount}/${list.itemCount})")
                    },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                    ),
                  )
                }
                if (state.canEditShopping) {
                  item {
                    OutlinedButton(
                      onClick = { showCreateListDialog = true },
                      shape = RoundedCornerShape(50),
                      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                      modifier = Modifier.testTag("shopping_new_list_button"),
                    ) {
                      Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text("New List")
                    }
                  }
                }
                item {
                  FilterChip(
                    selected = state.showArchivedLists,
                    onClick = { viewModel.setShowArchivedLists(!state.showArchivedLists) },
                    label = { Text("Archived") },
                  )
                }
              }
            }
          }

          if (state.shoppingLists.isEmpty()) {
            item {
              Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(20.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(Icons.Outlined.ShoppingCart, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(36.dp))
                  Text("No shopping lists in ${state.activeWorkspaceName}", style = MaterialTheme.typography.titleMedium)
                  Text(
                    text = "Create a shared grocery list for your household or migrate one from your Personal Kitchen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (state.canEditShopping) {
                    Button(
                      onClick = { showCreateListDialog = true },
                      colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                      modifier = Modifier.testTag("shopping_empty_create_list_button"),
                    ) { Text("Create Shared Shopping List") }
                  }
                }
              }
            }
          } else {

          // Progress, Budget & Quick Actions Card
          item {
            val total = state.shoppingItems.size
            val done = state.shoppingItems.count { it.isChecked }
            val activeList = state.activeShoppingList
            val estTotal = activeList?.estimatedTotal ?: 0.0
            val budget = activeList?.budgetLimit

            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text("$done of $total items checked", style = MaterialTheme.typography.titleMedium)
                    Text(
                      text = if (state.isShoppingMode) "Shop Mode: Large Checkboxes" else "Organized by grocery category",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                      onClick = { showManageListDialog = true },
                      modifier = Modifier.testTag("shopping_manage_list_button"),
                    ) {
                      Icon(Icons.Outlined.Tune, contentDescription = "Manage list settings")
                    }
                    Button(
                      onClick = { showAddItemDialog = true },
                      colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                      modifier = Modifier.testTag("shopping_add_item_button"),
                    ) {
                      Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text("Add")
                    }
                  }
                }

                if (total > 0) {
                  val motion = LocalZestoryMotionConfig.current
                  val animatedProgress by animateFloatAsState(
                    targetValue = (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f),
                    animationSpec = motion.spatialSpring(),
                    label = "shoppingProgress",
                  )
                  LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = ZestoryForestGreen,
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                  )
                }

                if (estTotal > 0.0 || budget != null) {
                  val overBudget = budget != null && estTotal > budget
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (overBudget) ZestoryWarningContainer else ZestoryForestGreenSoft,
                  ) {
                    Text(
                      text = buildString {
                        append("Estimated spend: ${state.currencySymbol}${InventoryUnitAggregator.formatDecimal(estTotal)}")
                        budget?.let { b ->
                          append(" / Budget: ${state.currencySymbol}${InventoryUnitAggregator.formatDecimal(b)}")
                          if (overBudget) append(" (Over manual budget)")
                        }
                      },
                      style = MaterialTheme.typography.labelMedium,
                      color = if (overBudget) ZestoryWarning else ZestoryForestGreen,
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                  }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                  OutlinedButton(
                    onClick = { viewModel.setShoppingMode(!state.isShoppingMode) },
                    modifier = Modifier.weight(1f).testTag("shopping_mode_toggle"),
                  ) { Text(if (state.isShoppingMode) "Standard View" else "Shop Mode") }

                  if (done > 0) {
                    Button(
                      onClick = { viewModel.openPurchaseReviewFromChecked() },
                      colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
                      modifier = Modifier.weight(1.2f).testTag("shopping_receive_inventory_button"),
                    ) {
                      Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Add to Stock ($done)")
                    }
                  }
                }

                ZestoryCollapsibleSection(visible = done > 0) {
                  TextButton(onClick = { viewModel.clearCheckedItems() }) {
                    Text("Clear checked items")
                  }
                }
              }
            }
          }

          // Search, Filter & Sort Controls
          item {
            Column(
              modifier = Modifier.padding(horizontal = 20.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                  value = state.shoppingSearchQuery,
                  onValueChange = { viewModel.setShoppingSearch(it) },
                  placeholder = { Text("Search items, brands, notes") },
                  leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f),
                )
                Box {
                  OutlinedButton(onClick = { showSortMenu = true }) {
                    Text(state.shoppingSortOption.label)
                  }
                  DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    ShoppingSortOption.entries.forEach { opt ->
                      DropdownMenuItem(
                        text = { Text(opt.label) },
                        onClick = {
                          viewModel.setShoppingSort(opt)
                          showSortMenu = false
                        },
                      )
                    }
                  }
                }
              }
              LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ShoppingItemFilter.entries, key = { it.name }) { filter ->
                  FilterChip(
                    selected = state.shoppingFilter == filter,
                    onClick = { viewModel.setShoppingFilter(filter) },
                    label = { Text(filter.label) },
                  )
                }
              }
            }
          }

          if (state.filteredShoppingItems.isEmpty()) {
            item {
              Column(
                modifier = Modifier.fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Icon(Icons.Outlined.ShoppingCart, contentDescription = null, tint = ZestoryForestGreen, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                  text = if (state.shoppingItems.isEmpty()) "Your shopping list is empty" else "No matching items",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Add items manually, from Meal Plans, or from Inventory Restocking.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          } else {
            val grouped = state.filteredShoppingItems.groupBy { it.category }
            grouped.forEach { (category, itemsInCategory) ->
              item(key = "cat_${category.name}") {
                Text(
                  text = category.displayName,
                  style = MaterialTheme.typography.labelLarge,
                  color = ZestoryForestGreen,
                  modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                )
              }
              items(itemsInCategory, key = { it.id }) { item ->
                ShoppingListItemCard(
                  item = item,
                  currencySymbol = state.currencySymbol,
                  isShoppingMode = state.isShoppingMode,
                  isManualSort = state.shoppingSortOption == ShoppingSortOption.MANUAL_ORDER,
                  isSharedWorkspace = state.isSharedWorkspace,
                  canEdit = state.canEditShopping,
                  onToggleCheck = { viewModel.toggleShoppingItem(item) },
                  onEdit = { editingItem = item },
                  onAssignMember = { assignMemberTargetItem = item },
                  onMoveUp = { viewModel.moveShoppingItemOrder(item.id, moveUp = true) },
                  onMoveDown = { viewModel.moveShoppingItemOrder(item.id, moveUp = false) },
                  onToggleUnavailable = { viewModel.toggleShoppingItemUnavailable(item) },
                  onDelete = { viewModel.deleteShoppingItem(item.id) },
                  modifier = Modifier
                    .animateItem()
                    .zestoryScrollItemMotion(listState, item.id),
                )
              }
            }
          }
          }
        }
      }

      ZestoryScrollToTopButton(
        listState = listState,
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(end = 18.dp, bottom = 18.dp),
      )
    }
  }

  if (showCreateCollectionDialog) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var sharedWithHousehold by remember { mutableStateOf(false) }
    AlertDialog(
      onDismissRequest = { showCreateCollectionDialog = false },
      title = { Text("New Recipe Collection") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Collection name") }, singleLine = true)
          OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Optional description") }, maxLines = 2)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Share with household", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = sharedWithHousehold, onCheckedChange = { sharedWithHousehold = it }, colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen))
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.createCollection(name, description, sharedWithHousehold); showCreateCollectionDialog = false },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Create") }
      },
      dismissButton = { TextButton(onClick = { showCreateCollectionDialog = false }) { Text("Cancel") } },
    )
  }

  editingCollection?.let { target ->
    var name by remember(target.id) { mutableStateOf(target.name) }
    var description by remember(target.id) { mutableStateOf(target.description) }
    var shared by remember(target.id) { mutableStateOf(target.isSharedWithHousehold) }
    AlertDialog(
      onDismissRequest = { editingCollection = null },
      title = { Text("Manage Collection") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
          OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, maxLines = 2)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Share with household", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = shared, onCheckedChange = { shared = it }, colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen))
          }
          TextButton(
            onClick = {
              viewModel.deleteCollection(target.id)
              editingCollection = null
            },
          ) { Text("Delete Collection", color = ZestoryWarning) }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (name.isNotBlank() && name.trim() != target.name) viewModel.renameCollection(target.id, name)
            viewModel.updateCollectionMetadata(target.id, description, shared)
            editingCollection = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { editingCollection = null }) { Text("Cancel") } },
    )
  }

  if (showCreateListDialog) {
    CreateShoppingListDialog(
      onDismiss = { showCreateListDialog = false },
      onCreate = { n, tpl, budget, fromTpl -> viewModel.createShoppingList(n, tpl, budget, fromTpl) },
    )
  }

  val activeList = state.activeShoppingList
  if (showManageListDialog && activeList != null) {
    ManageShoppingListDialog(
      list = activeList,
      currencySymbol = state.currencySymbol,
      onDismiss = { showManageListDialog = false },
      onRename = { viewModel.renameActiveShoppingList(it) },
      onUpdateBudgetNotes = { b, n -> viewModel.updateActiveListBudget(b, n) },
      onDuplicate = { viewModel.duplicateActiveShoppingList() },
      onToggleArchive = { viewModel.toggleArchiveActiveShoppingList() },
      onDelete = { viewModel.deleteActiveShoppingList() },
    )
  }

  if (showAddItemDialog || editingItem != null) {
    AddOrEditShoppingItemDialog(
      existingItem = editingItem,
      currencySymbol = state.currencySymbol,
      onDismiss = { showAddItemDialog = false; editingItem = null },
      onSaveManual = { n, q, cat, price, notes, pref ->
        viewModel.addShoppingItem(n, q, cat, price, notes, pref)
      },
      onUpdateExisting = { updated -> viewModel.updateShoppingItemDetails(updated) },
    )
  }

  if (state.showPurchaseReviewDialog) {
    PurchaseReviewDialog(
      storeName = state.purchaseStoreName,
      currencySymbol = state.currencySymbol,
      candidates = state.purchaseReviewCandidates,
      storageLocations = state.storageLocations,
      onUpdateStoreName = { viewModel.updatePurchaseStoreName(it) },
      onUpdateCandidate = { id, conf, qty, locId, price ->
        viewModel.updatePurchaseCandidate(id, conf, qty, locId, price)
      },
      onConfirm = { remove -> viewModel.confirmPurchaseReceivingToInventory(remove) },
      onDismiss = { viewModel.dismissPurchaseReview() },
    )
  }

  assignMemberTargetItem?.let { item ->
    AssignShoppingMemberDialog(
      item = item,
      members = state.householdMembers,
      onDismiss = { assignMemberTargetItem = null },
      onAssign = { member ->
        viewModel.assignShoppingItemToMember(item, member?.id, member?.displayName)
        assignMemberTargetItem = null
      },
    )
  }
}

@Composable
private fun ShoppingListItemCard(
  item: ShoppingListItem,
  currencySymbol: String,
  isShoppingMode: Boolean,
  isManualSort: Boolean,
  isSharedWorkspace: Boolean,
  canEdit: Boolean,
  onToggleCheck: () -> Unit,
  onEdit: () -> Unit,
  onAssignMember: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onToggleUnavailable: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showMenu by remember { mutableStateOf(false) }
  val motion = LocalZestoryMotionConfig.current
  val containerColor by animateColorAsState(
    targetValue = if (item.isUnavailable) ZestoryWarningContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
    animationSpec = motion.shortTween(),
    label = "shopItemBg_${item.id}",
  )
  val contentAlpha by animateFloatAsState(
    targetValue = if (item.isChecked && !item.isUnavailable) 0.65f else 1f,
    animationSpec = motion.shortTween(),
    label = "shopItemAlpha_${item.id}",
  )

  Card(
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = containerColor),
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .clickable(enabled = canEdit, onClick = onToggleCheck),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .graphicsLayer { alpha = contentAlpha }
        .padding(horizontal = 12.dp, vertical = if (isShoppingMode) 16.dp else 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Checkbox(
        checked = item.isChecked,
        enabled = canEdit,
        onCheckedChange = { onToggleCheck() },
        colors = CheckboxDefaults.colors(checkedColor = ZestoryForestGreen),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.name,
          style = if (isShoppingMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
          textDecoration = if (item.isChecked || item.isUnavailable) TextDecoration.LineThrough else TextDecoration.None,
        )
        val meta = listOfNotNull(
          item.quantity.takeIf { it.isNotBlank() },
          item.estimatedPrice?.let { "$currencySymbol${InventoryUnitAggregator.formatDecimal(it)}" },
          item.preferredProduct?.let { "Brand: $it" },
          item.sourceRecipeTitle?.let { "Recipe: $it" },
          item.sourceInventoryRef?.let { "Inventory Restock" },
          item.assignedMemberName?.let { "Assigned: $it" },
          item.completedByMemberName?.let { "Done by $it" },
          if (isSharedWorkspace && item.syncStatus != ResourceSyncStatus.LOCAL_ONLY) item.syncStatus.label else null,
          if (item.isUnavailable) "Unavailable at store" else null,
          item.notes.takeIf { it.isNotBlank() },
        ).joinToString(" • ")
        if (meta.isNotBlank()) {
          Text(
            text = meta,
            style = MaterialTheme.typography.bodySmall,
            color = if (item.isUnavailable) ZestoryWarning else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (!isShoppingMode && canEdit) {
        if (isManualSort) {
          IconButton(onClick = onMoveUp) { Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp)) }
          IconButton(onClick = onMoveDown) { Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp)) }
        }
        Box {
          IconButton(onClick = { showMenu = true }) {
            Icon(Icons.Outlined.MoreVert, contentDescription = "Item options")
          }
          DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
              text = { Text("Edit details & category") },
              leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
              onClick = { showMenu = false; onEdit() },
            )
            if (isSharedWorkspace) {
              DropdownMenuItem(
                text = { Text("Assign to member") },
                leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                onClick = { showMenu = false; onAssignMember() },
              )
            }
            DropdownMenuItem(
              text = { Text(if (item.isUnavailable) "Mark Available" else "Mark Unavailable") },
              onClick = { showMenu = false; onToggleUnavailable() },
            )
            DropdownMenuItem(
              text = { Text("Delete item", color = ZestoryWarning) },
              leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ZestoryWarning) },
              onClick = { showMenu = false; onDelete() },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AssignShoppingMemberDialog(
  item: ShoppingListItem,
  members: List<HouseholdMember>,
  onDismiss: () -> Unit,
  onAssign: (HouseholdMember?) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Assign '${item.name}'") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(onClick = { onAssign(null) }, modifier = Modifier.fillMaxWidth()) {
          Text("Unassigned (Any household shopper)")
        }
        members.forEach { member ->
          OutlinedButton(
            onClick = { onAssign(member) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("${member.displayName} (${member.role.label})")
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}
