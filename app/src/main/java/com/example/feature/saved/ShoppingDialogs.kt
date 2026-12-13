package com.example.feature.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.data.PurchaseReviewCandidate
import com.example.core.data.ShoppingRepository
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.IngredientCategory
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation

@Composable
fun CreateShoppingListDialog(
  onDismiss: () -> Unit,
  onCreate: (name: String, templateType: String, budget: Double?, fromTemplate: String?) -> Unit,
) {
  var listName by remember { mutableStateOf("") }
  var budgetText by remember { mutableStateOf("") }
  var selectedTemplate by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create Shopping List") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = listName,
          onValueChange = { listName = it },
          label = { Text("List name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("shopping_create_list_name"),
        )
        OutlinedTextField(
          value = budgetText,
          onValueChange = { budgetText = it },
          label = { Text("Optional budget limit") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("Start from template (optional)", style = MaterialTheme.typography.labelMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          item {
            FilterChip(
              selected = selectedTemplate == null,
              onClick = { selectedTemplate = null },
              label = { Text("Blank") },
            )
          }
          items(ShoppingRepository.listTemplates.keys.toList(), key = { it }) { tpl ->
            FilterChip(
              selected = selectedTemplate == tpl,
              onClick = {
                selectedTemplate = tpl
                if (listName.isBlank()) listName = tpl
              },
              label = { Text(tpl) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onCreate(
            listName.ifBlank { selectedTemplate ?: "Groceries" },
            selectedTemplate ?: "Custom",
            budgetText.toDoubleOrNull()?.takeIf { it > 0.0 },
            selectedTemplate,
          )
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("shopping_confirm_create_list"),
      ) { Text("Create") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun ManageShoppingListDialog(
  list: ShoppingListGroup,
  currencySymbol: String,
  onDismiss: () -> Unit,
  onRename: (String) -> Unit,
  onUpdateBudgetNotes: (String, String) -> Unit,
  onDuplicate: () -> Unit,
  onToggleArchive: () -> Unit,
  onDelete: () -> Unit,
) {
  var name by remember(list.id) { mutableStateOf(list.name) }
  var budget by remember(list.id) { mutableStateOf(list.budgetLimit?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty()) }
  var notes by remember(list.id) { mutableStateOf(list.notes) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Manage List: ${list.name}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("List name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = budget,
          onValueChange = { budget = it },
          label = { Text("Manual budget ($currencySymbol)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("List notes") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = { onDuplicate(); onDismiss() }) { Text("Duplicate") }
          if (list.id != ShoppingRepository.DEFAULT_LIST_ID) {
            TextButton(onClick = { onToggleArchive(); onDismiss() }) {
              Text(if (list.isArchived) "Unarchive" else "Archive")
            }
            TextButton(onClick = { onDelete(); onDismiss() }) {
              Text("Delete", color = ZestoryWarning)
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (name.trim() != list.name) onRename(name)
          onUpdateBudgetNotes(budget, notes)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
      ) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddOrEditShoppingItemDialog(
  existingItem: ShoppingListItem?,
  currencySymbol: String,
  onDismiss: () -> Unit,
  onSaveManual: (name: String, qty: String, cat: IngredientCategory, price: Double?, notes: String, preferredProduct: String?) -> Unit,
  onUpdateExisting: (ShoppingListItem) -> Unit,
) {
  var name by remember(existingItem?.id) { mutableStateOf(existingItem?.name.orEmpty()) }
  var quantity by remember(existingItem?.id) { mutableStateOf(existingItem?.quantity.orEmpty()) }
  var category by remember(existingItem?.id) { mutableStateOf(existingItem?.category ?: IngredientCategory.PRODUCE) }
  var priceText by remember(existingItem?.id) { mutableStateOf(existingItem?.estimatedPrice?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty()) }
  var preferredProduct by remember(existingItem?.id) { mutableStateOf(existingItem?.preferredProduct.orEmpty()) }
  var notes by remember(existingItem?.id) { mutableStateOf(existingItem?.notes.orEmpty()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (existingItem == null) "Add Shopping Item" else "Edit Shopping Item") },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().height(310.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Item name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("shopping_item_name_input"),
          )
        }
        item {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = quantity,
              onValueChange = { quantity = it },
              label = { Text("Qty & unit (e.g. 500 g)") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("shopping_item_qty_input"),
            )
            OutlinedTextField(
              value = priceText,
              onValueChange = { priceText = it },
              label = { Text("Est. $currencySymbol") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(0.7f),
            )
          }
        }
        item {
          OutlinedTextField(
            value = preferredProduct,
            onValueChange = { preferredProduct = it },
            label = { Text("Preferred brand / product (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        item {
          OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (e.g. organic, ripe)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        item {
          Text("Category", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IngredientCategory.entries.forEach { cat ->
              FilterChip(
                selected = category == cat,
                onClick = { category = cat },
                label = { Text(cat.displayName) },
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val parsedPrice = priceText.toDoubleOrNull()?.takeIf { it >= 0.0 }
          if (existingItem == null) {
            onSaveManual(name, quantity, category, parsedPrice, notes, preferredProduct.takeIf { it.isNotBlank() })
          } else {
            onUpdateExisting(
              existingItem.copy(
                name = name,
                quantity = quantity,
                category = category,
                estimatedPrice = parsedPrice,
                notes = notes,
                preferredProduct = preferredProduct.takeIf { it.isNotBlank() },
              ),
            )
          }
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("shopping_item_save_button"),
      ) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun PurchaseReviewDialog(
  storeName: String,
  currencySymbol: String,
  candidates: List<PurchaseReviewCandidate>,
  storageLocations: List<StorageLocation>,
  onUpdateStoreName: (String) -> Unit,
  onUpdateCandidate: (itemId: String, confirmed: Boolean, qtyText: String, storageId: String, priceText: String) -> Unit,
  onConfirm: (removeConfirmedFromList: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var removeConfirmed by remember { mutableStateOf(true) }
  val locations = storageLocations.ifEmpty {
    listOf(
      StorageLocation("loc_fridge", "Refrigerator", com.example.core.model.StorageLocationType.REFRIGERATOR),
      StorageLocation("loc_freezer", "Freezer", com.example.core.model.StorageLocationType.FREEZER),
      StorageLocation("loc_pantry", "Pantry", com.example.core.model.StorageLocationType.PANTRY),
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Confirm Purchased Items -> Inventory") },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().height(340.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item {
          OutlinedTextField(
            value = storeName,
            onValueChange = onUpdateStoreName,
            label = { Text("Store / Vendor Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        items(candidates, key = { it.sourceShoppingItemId }) { cand ->
          var qtyText by remember(cand.sourceShoppingItemId) {
            mutableStateOf(cand.lineItem.receivedQuantity?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty())
          }
          var priceText by remember(cand.sourceShoppingItemId) {
            mutableStateOf(cand.lineItem.unitPrice?.let { InventoryUnitAggregator.formatDecimal(it) }.orEmpty())
          }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                  checked = cand.lineItem.isConfirmedReceived,
                  onCheckedChange = { checked ->
                    onUpdateCandidate(cand.sourceShoppingItemId, checked, qtyText, cand.lineItem.storageLocationId, priceText)
                  },
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(cand.lineItem.displayName, style = MaterialTheme.typography.titleSmall)
                  cand.matchedInventoryName?.let { matched ->
                    Text("Matches in stock: $matched", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
                  }
                  cand.duplicateReason?.let { dup ->
                    Text("Notice: $dup", style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                  }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                  value = qtyText,
                  onValueChange = {
                    qtyText = it
                    onUpdateCandidate(cand.sourceShoppingItemId, cand.lineItem.isConfirmedReceived, it, cand.lineItem.storageLocationId, priceText)
                  },
                  label = { Text("Qty (${cand.lineItem.unit.ifBlank { "pkg" }})") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                  value = priceText,
                  onValueChange = {
                    priceText = it
                    onUpdateCandidate(cand.sourceShoppingItemId, cand.lineItem.isConfirmedReceived, qtyText, cand.lineItem.storageLocationId, it)
                  },
                  label = { Text("Price ($currencySymbol)") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  singleLine = true,
                  modifier = Modifier.weight(0.75f),
                )
              }
              LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(locations, key = { it.id }) { loc ->
                  FilterChip(
                    selected = cand.lineItem.storageLocationId == loc.id,
                    onClick = {
                      onUpdateCandidate(cand.sourceShoppingItemId, cand.lineItem.isConfirmedReceived, qtyText, loc.id, priceText)
                    },
                    label = { Text(loc.name) },
                  )
                }
              }
            }
          }
        }
        item {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Clear confirmed items from shopping list", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = removeConfirmed, onCheckedChange = { removeConfirmed = it })
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(removeConfirmed) },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier.testTag("shopping_confirm_receive_button"),
      ) { Text("Add to Inventory") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
