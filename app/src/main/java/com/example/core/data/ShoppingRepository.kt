package com.example.core.data

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.database.ShoppingDao
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.RestockingRecommendation
import com.example.core.inventory.parseQtyAndUnit
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.IngredientCategory
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenPermission
import com.example.core.model.PlannedShoppingCandidate
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.RecipeIngredient
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.network.IngredientIdentityResolver
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class PurchaseReviewCandidate(
  val lineItem: PurchaseLineItem,
  val matchedInventoryName: String?,
  val potentialDuplicatePurchase: Boolean,
  val duplicateReason: String?,
  val sourceShoppingItemId: String,
)

class ShoppingRepository(
  private val shoppingDao: ShoppingDao,
  private val householdRepository: HouseholdRepository? = null,
) {
  companion object {
    const val DEFAULT_LIST_ID = "list_weekly"

    val listTemplates: Map<String, List<Triple<String, String, IngredientCategory>>> = mapOf(
      "Weekly Essentials" to listOf(
        Triple("Eggs", "12 whole", IngredientCategory.MEAT_SEAFOOD),
        Triple("Milk", "1 L", IngredientCategory.DAIRY),
        Triple("Olive Oil", "500 ml", IngredientCategory.PANTRY),
        Triple("Garlic", "4 cloves", IngredientCategory.PRODUCE),
        Triple("Spinach", "200 g", IngredientCategory.PRODUCE),
      ),
      "Quick Restock" to listOf(
        Triple("Bread", "1 loaf", IngredientCategory.BAKERY),
        Triple("Yogurt", "500 g", IngredientCategory.DAIRY),
        Triple("Lemon", "3 whole", IngredientCategory.PRODUCE),
      ),
      "Batch Prep Basics" to listOf(
        Triple("Chicken Breast", "800 g", IngredientCategory.MEAT_SEAFOOD),
        Triple("Quinoa", "500 g", IngredientCategory.PANTRY),
        Triple("Bell Pepper", "4 whole", IngredientCategory.PRODUCE),
      ),
    )
  }

  suspend fun ensureDefaultList() {
    val lists = shoppingDao.observeLists().first()
    if (lists.isEmpty()) {
      shoppingDao.insertList(
        ShoppingListEntity(
          id = DEFAULT_LIST_ID,
          name = "Weekly Groceries",
          templateType = "Weekly",
        ),
      )
    }
  }

  val shoppingLists: Flow<List<ShoppingListGroup>> =
    combine(shoppingDao.observeLists(), shoppingDao.observeAllItems()) { lists, items ->
      val sourceLists = lists.ifEmpty {
        listOf(ShoppingListEntity(DEFAULT_LIST_ID, "Weekly Groceries", "Weekly"))
      }
      sourceLists.map { list ->
        val listItems = items.filter { it.listId == list.id }
        ShoppingListGroup(
          id = list.id,
          name = list.name,
          templateType = list.templateType,
          itemCount = listItems.size,
          completedCount = listItems.count { it.isChecked },
          isArchived = list.isArchived,
          isTemplate = list.isTemplate,
          budgetLimit = list.budgetLimit,
          notes = list.notes,
          estimatedTotal = listItems.mapNotNull { it.estimatedPrice }.sum(),
          updatedAtMillis = list.updatedAtMillis,
          workspaceId = list.workspaceId,
          ownerMemberId = list.ownerMemberId,
          requiresPurchaseApproval = list.requiresPurchaseApproval,
          syncStatus = runCatching { ResourceSyncStatus.valueOf(list.syncStatus) }
            .getOrDefault(ResourceSyncStatus.LOCAL_ONLY),
          version = list.version,
        )
      }
    }

  val allShoppingItems: Flow<List<ShoppingListItem>> =
    shoppingDao.observeAllItems().map { entities ->
      entities.map { entity -> entity.toDomain() }
    }

  fun observeListsForWorkspace(workspaceId: String?): Flow<List<ShoppingListGroup>> =
    shoppingLists.map { lists ->
      lists.filter { list ->
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(
          resourceWorkspaceId = list.workspaceId,
          isPrivatePersonal = false,
          activeWorkspaceId = workspaceId,
        )
      }
    }

  fun observeItems(listId: String): Flow<List<ShoppingListItem>> =
    shoppingDao.observeItemsForList(listId).map { entities ->
      entities.map { entity -> entity.toDomain() }
    }

  suspend fun createList(
    name: String,
    templateType: String,
    budgetLimit: Double? = null,
    notes: String = "",
    fromTemplateName: String? = null,
    workspaceId: String? = null,
    actorUserId: String? = null,
    requiresPurchaseApproval: Boolean = false,
  ): String? {
    val clean = name.trim()
    if (clean.isBlank()) return null
    val actorMember = if (workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_SHOPPING)
      if (!check.allowed) return null
      householdRepository.getCurrentMemberInHousehold(workspaceId, actorUserId)
    } else null
    val id = "list_${UUID.randomUUID().toString().take(8)}"
    val now = System.currentTimeMillis()
    val syncStatus = if (workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else ResourceSyncStatus.LOCAL_ONLY
    shoppingDao.insertList(
      ShoppingListEntity(
        id = id,
        name = clean,
        templateType = templateType,
        createdAtMillis = now,
        budgetLimit = budgetLimit,
        notes = notes.trim(),
        updatedAtMillis = now,
        workspaceId = workspaceId,
        ownerMemberId = actorMember?.id,
        requiresPurchaseApproval = requiresPurchaseApproval,
        syncStatus = syncStatus.name,
        version = 1L,
      ),
    )
    fromTemplateName?.let { tplName ->
      listTemplates[tplName].orEmpty().forEachIndexed { idx, (itemName, qty, cat) ->
        val key = IngredientIntelligenceEngine.canonicalKey(itemName)
        val parsed = parseQtyAndUnit(qty)
        shoppingDao.upsertItem(
          ShoppingItemEntity(
            id = "shop_${key}_${now}_$idx",
            listId = id,
            name = itemName,
            normalizedKey = key,
            quantity = qty,
            category = cat.name,
            sourceRecipeTitle = "Template: $tplName",
            unit = parsed?.second.orEmpty(),
            sortOrder = idx,
            updatedAtMillis = now,
            workspaceId = workspaceId,
            lastModifiedByName = actorMember?.displayName,
            syncStatus = syncStatus.name,
            version = 1L,
          ),
        )
      }
    }
    if (workspaceId != null && householdRepository != null && actorMember != null) {
      householdRepository.logSharedActivity(
        householdId = workspaceId,
        category = HouseholdActivityCategory.SHOPPING,
        actorMemberId = actorMember.id,
        actorName = actorMember.displayName,
        title = "Created shared shopping list",
        summary = "${actorMember.displayName} created \"$clean\".",
        targetResourceId = id,
        targetResourceType = "SHOPPING_LIST",
      )
      householdRepository.enqueueOutboxOperation(
        householdId = workspaceId,
        operationKey = "shop_list_create_$id",
        resourceType = "SHOPPING_LIST",
        resourceId = id,
        summary = "Create shopping list $clean",
      )
    }
    return id
  }

  suspend fun renameList(listId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isNotBlank()) {
      shoppingDao.renameList(listId, clean)
    }
  }

  suspend fun duplicateList(sourceListId: String, newName: String): String? {
    val source = shoppingDao.getListById(sourceListId) ?: return null
    val cleanName = newName.trim().ifBlank { "${source.name} (Copy)" }
    val newId = "list_${UUID.randomUUID().toString().take(8)}"
    val now = System.currentTimeMillis()
    val sourceItems = shoppingDao.getItemsForListOnce(sourceListId)
    val copiedItems = sourceItems.mapIndexed { idx, item ->
      item.copy(
        id = "shop_${item.normalizedKey}_${now}_$idx",
        listId = newId,
        isChecked = false,
        isUnavailable = false,
        updatedAtMillis = now,
      )
    }
    shoppingDao.duplicateListWithItems(
      newList = source.copy(
        id = newId,
        name = cleanName,
        isArchived = false,
        createdAtMillis = now,
        updatedAtMillis = now,
      ),
      copiedItems = copiedItems,
    )
    return newId
  }

  suspend fun setListArchived(listId: String, archived: Boolean) {
    if (listId == DEFAULT_LIST_ID && archived) return
    shoppingDao.setListArchived(listId, archived)
  }

  suspend fun deleteList(listId: String) {
    if (listId == DEFAULT_LIST_ID) return
    shoppingDao.deleteListWithItems(listId)
  }

  suspend fun updateListBudgetAndNotes(listId: String, budgetLimit: Double?, notes: String) {
    shoppingDao.updateListDetails(listId, budgetLimit?.takeIf { it > 0.0 }, notes.trim())
  }

  suspend fun addSingleRecipeIngredient(
    ingredient: RecipeIngredient,
    recipeTitle: String,
    listId: String = DEFAULT_LIST_ID,
  ): Int = addRecipeIngredients(listId = listId, ingredients = listOf(ingredient), recipeTitle = recipeTitle)

  suspend fun addRecipeIngredients(
    listId: String = DEFAULT_LIST_ID,
    ingredients: List<RecipeIngredient>,
    recipeTitle: String,
    sourceMealPlanId: String? = null,
  ): Int {
    ensureDefaultList()
    var addedOrMerged = 0
    val now = System.currentTimeMillis()
    val existingOrderBase = shoppingDao.getItemsForListOnce(listId).maxOfOrNull { it.sortOrder } ?: 0

    for (ing in ingredients) {
      val key = IngredientIntelligenceEngine.canonicalKey(ing.normalizedKey).ifBlank {
        IngredientIdentityResolver.normalizeKey(ing.name)
      }
      val qtyText = formatQtyAndUnit(ing.baseQuantity, ing.unit)
      upsertSmartMergedItem(
        listId = listId,
        key = key,
        displayName = ing.name,
        quantityText = qtyText,
        unit = ing.unit,
        category = ing.category,
        recipeTitle = recipeTitle,
        inventoryRef = null,
        mealPlanId = sourceMealPlanId,
        sortOrder = existingOrderBase + addedOrMerged + 1,
        now = now + addedOrMerged,
      )
      addedOrMerged++
    }
    return addedOrMerged
  }

  suspend fun addPlannedCandidates(
    listId: String = DEFAULT_LIST_ID,
    candidates: List<PlannedShoppingCandidate>,
  ): Int {
    ensureDefaultList()
    var count = 0
    val now = System.currentTimeMillis()
    val existingOrderBase = shoppingDao.getItemsForListOnce(listId).maxOfOrNull { it.sortOrder } ?: 0

    for (cand in candidates.filter { it.isSelectedForList }) {
      val qtyText = if (cand.shortfallQuantity != null && cand.shortfallQuantity > 0.0) {
        formatQtyAndUnit(cand.shortfallQuantity, cand.requiredUnit)
      } else {
        cand.shortfallDisplay
      }
      val recipeRef = cand.sourceRecipeTitles.distinct().joinToString(", ").ifBlank { null }
      val mealPlanRef = cand.sourceMealPlanIds.distinct().joinToString(",").ifBlank { null }
      upsertSmartMergedItem(
        listId = listId,
        key = cand.canonicalKey,
        displayName = cand.displayName,
        quantityText = qtyText,
        unit = cand.requiredUnit,
        category = cand.category,
        recipeTitle = recipeRef,
        inventoryRef = null,
        mealPlanId = mealPlanRef,
        notes = cand.uncertaintyWarning.orEmpty(),
        sortOrder = existingOrderBase + count + 1,
        now = now + count,
      )
      count++
    }
    return count
  }

  suspend fun addRestockingRecommendation(
    rec: RestockingRecommendation,
    listId: String = DEFAULT_LIST_ID,
  ): Int {
    ensureDefaultList()
    val qtyText = formatQtyAndUnit(rec.suggestedBuyQuantity, rec.suggestedUnit)
    val now = System.currentTimeMillis()
    val existingOrderBase = shoppingDao.getItemsForListOnce(listId).maxOfOrNull { it.sortOrder } ?: 0
    upsertSmartMergedItem(
      listId = listId,
      key = IngredientIntelligenceEngine.canonicalKey(rec.canonicalKey),
      displayName = rec.displayName,
      quantityText = qtyText,
      unit = rec.suggestedUnit,
      category = rec.category.toRecipeCategory(),
      recipeTitle = null,
      inventoryRef = "Restock:${rec.itemId}",
      mealPlanId = null,
      notes = rec.reason,
      sortOrder = existingOrderBase + 1,
      now = now,
    )
    return 1
  }

  private suspend fun upsertSmartMergedItem(
    listId: String,
    key: String,
    displayName: String,
    quantityText: String,
    unit: String,
    category: IngredientCategory,
    recipeTitle: String?,
    inventoryRef: String?,
    mealPlanId: String?,
    notes: String = "",
    sortOrder: Int = 0,
    now: Long = System.currentTimeMillis(),
  ) {
    val matches = shoppingDao.findAllByKeyInList(listId, key)
    val incomingParsed = parseQtyAndUnit(quantityText)
    val incomingUnitNorm = incomingParsed?.let { IngredientIntelligenceEngine.normalizeUnit(it.first, it.second) }

    val compatibleMatch = matches.firstOrNull { existing ->
      if (existing.isChecked) return@firstOrNull false
      if (existing.quantity.isBlank() || quantityText.isBlank()) return@firstOrNull true
      val existingParsed = parseQtyAndUnit(existing.quantity) ?: return@firstOrNull false
      val existingNorm = IngredientIntelligenceEngine.normalizeUnit(existingParsed.first, existingParsed.second)
      existingNorm != null && incomingUnitNorm != null &&
        existingNorm.family == incomingUnitNorm.family &&
        (existingNorm.family != "raw" || existingNorm.canonicalUnit == incomingUnitNorm.canonicalUnit)
    }

    if (compatibleMatch != null) {
      val mergedQty = mergeCompatibleQuantities(compatibleMatch.quantity, quantityText)
      val mergedSource = joinDistinctRefs(compatibleMatch.sourceRecipeTitle, recipeTitle)
      val mergedInvRef = joinDistinctRefs(compatibleMatch.sourceInventoryRef, inventoryRef)
      val mergedPlanRef = joinDistinctRefs(compatibleMatch.sourceMealPlanId, mealPlanId)
      val mergedNotes = joinDistinctRefs(compatibleMatch.notes, notes)
      shoppingDao.updateItem(
        compatibleMatch.copy(
          quantity = mergedQty,
          sourceRecipeTitle = mergedSource,
          sourceInventoryRef = mergedInvRef,
          sourceMealPlanId = mergedPlanRef,
          notes = mergedNotes.orEmpty(),
          isChecked = false,
          updatedAtMillis = now,
        ),
      )
    } else {
      shoppingDao.upsertItem(
        ShoppingItemEntity(
          id = "shop_${key}_${UUID.randomUUID().toString().take(8)}",
          listId = listId,
          name = displayName.trim().replaceFirstChar { it.uppercase() },
          normalizedKey = key,
          quantity = quantityText.trim(),
          category = category.name,
          sourceRecipeTitle = recipeTitle,
          sourceInventoryRef = inventoryRef,
          sourceMealPlanId = mealPlanId,
          unit = unit.ifBlank { incomingParsed?.second.orEmpty() },
          notes = notes.trim(),
          sortOrder = sortOrder,
          updatedAtMillis = now,
        ),
      )
    }
  }

  private fun joinDistinctRefs(existing: String?, incoming: String?): String? {
    val joined = listOfNotNull(existing, incoming)
      .flatMap { it.split(",") }
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .distinct()
      .joinToString(", ")
    return joined.ifBlank { null }
  }

  /**
   * Merges quantities numerically ONLY when units belong to a compatible family
   * (e.g. g + kg, tbsp + tsp, ml + L, cloves + cloves).
   * Keeps incompatible units separated cleanly without corrupting measurements.
   */
  internal fun mergeCompatibleQuantities(existing: String, incoming: String): String {
    if (existing.isBlank()) return incoming
    if (incoming.isBlank()) return existing
    val parsedA = parseQtyUnit(existing)
    val parsedB = parseQtyUnit(incoming)
    if (parsedA != null && parsedB != null) {
      val normA = IngredientIntelligenceEngine.normalizeUnit(parsedA.first, parsedA.second)
      val normB = IngredientIntelligenceEngine.normalizeUnit(parsedB.first, parsedB.second)
      if (normA != null && normB != null && normA.family == normB.family) {
        if (normA.family == "raw" && normA.canonicalUnit != normB.canonicalUnit) {
          return if (existing == incoming) existing else "$existing + $incoming"
        }
        val sameSimpleUnit = normA.canonicalUnit == normB.canonicalUnit &&
          normalizeUnit(parsedA.second) == normalizeUnit(parsedB.second)
        if (sameSimpleUnit) {
          return formatQtyAndUnit(parsedA.first + parsedB.first, parsedA.second)
        }
        if (normA.family == "mass") {
          val sumG = normA.quantity + normB.quantity
          return if (sumG >= 1000.0) formatQtyAndUnit(sumG / 1000.0, "kg") else formatQtyAndUnit(sumG, "g")
        }
        if (normA.family == "volume") {
          val sumMl = normA.quantity + normB.quantity
          return if (sumMl >= 1000.0) formatQtyAndUnit(sumMl / 1000.0, "L") else formatQtyAndUnit(sumMl, parsedA.second.ifBlank { "ml" }.let {
            if (normalizeUnit(parsedA.second) == normalizeUnit(parsedB.second)) parsedA.second else "ml"
          })
        }
        if (normA.family == "count" && normA.canonicalUnit == normB.canonicalUnit) {
          return formatQtyAndUnit(parsedA.first + parsedB.first, parsedA.second)
        }
      }
    }
    return if (existing == incoming) existing else "$existing + $incoming"
  }

  private fun parseQtyUnit(text: String): Pair<Double, String>? {
    val match = Regex("^([0-9]+(?:\\.[0-9]+)?)\\s*(.*)$").find(text.trim()) ?: return null
    val num = match.groupValues[1].toDoubleOrNull() ?: return null
    val unit = match.groupValues[2].trim()
    return num to unit
  }

  private fun normalizeUnit(unit: String): String {
    val u = unit.trim().lowercase()
    return when {
      u in listOf("g", "gram", "grams") -> "g"
      u in listOf("ml", "milliliter", "milliliters") -> "ml"
      u in listOf("tbsp", "tablespoon", "tablespoons") -> "tbsp"
      u in listOf("tsp", "teaspoon", "teaspoons") -> "tsp"
      u in listOf("clove", "cloves") -> "cloves"
      u in listOf("slice", "slices") -> "slices"
      u in listOf("whole", "piece", "pieces") -> "whole"
      else -> u
    }
  }

  private fun formatQtyAndUnit(qty: Double?, unit: String): String = buildString {
    if (qty != null) {
      val rounded = (qty * 100.0).roundToInt() / 100.0
      val numText = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
      append(numText)
    }
    if (unit.isNotBlank()) {
      if (isNotEmpty()) append(" ")
      append(unit)
    }
  }

  suspend fun addManualItem(
    listId: String,
    name: String,
    quantity: String,
    category: IngredientCategory? = null,
    estimatedPrice: Double? = null,
    notes: String = "",
    preferredProduct: String? = null,
    actorUserId: String? = null,
    actorName: String? = null,
  ) {
    ensureDefaultList()
    val clean = name.trim()
    if (clean.isBlank()) return
    val targetList = shoppingDao.getListById(listId)
    val workspaceId = targetList?.workspaceId
    if (workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_SHOPPING)
      if (!check.allowed) return
    }
    val key = IngredientIntelligenceEngine.canonicalKey(clean).ifBlank {
      IngredientIdentityResolver.normalizeKey(clean)
    }
    val existingOrderBase = shoppingDao.getItemsForListOnce(listId).maxOfOrNull { it.sortOrder } ?: 0
    val resolvedCategory = category ?: IngredientIdentityResolver.inferCategory(clean)
    val parsed = parseQtyAndUnit(quantity.trim())
    val matches = shoppingDao.findAllByKeyInList(listId, key)
    val incomingNorm = parsed?.let { IngredientIntelligenceEngine.normalizeUnit(it.first, it.second) }
    val syncStatus = if (workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else ResourceSyncStatus.LOCAL_ONLY

    val compatible = matches.firstOrNull { existing ->
      if (existing.isChecked) return@firstOrNull false
      if (existing.quantity.isBlank() || quantity.isBlank()) return@firstOrNull true
      val existingParsed = parseQtyAndUnit(existing.quantity) ?: return@firstOrNull false
      val existingNorm = IngredientIntelligenceEngine.normalizeUnit(existingParsed.first, existingParsed.second)
      existingNorm != null && incomingNorm != null && existingNorm.family == incomingNorm.family &&
        (existingNorm.family != "raw" || existingNorm.canonicalUnit == incomingNorm.canonicalUnit)
    }

    if (compatible != null) {
      val nextQty = mergeCompatibleQuantities(compatible.quantity, quantity.trim())
      shoppingDao.updateItem(
        compatible.copy(
          quantity = nextQty,
          estimatedPrice = estimatedPrice ?: compatible.estimatedPrice,
          notes = joinDistinctRefs(compatible.notes, notes).orEmpty(),
          preferredProduct = preferredProduct?.takeIf { it.isNotBlank() } ?: compatible.preferredProduct,
          isChecked = false,
          lastModifiedByName = actorName ?: compatible.lastModifiedByName,
          syncStatus = syncStatus.name,
          version = compatible.version + 1L,
          updatedAtMillis = System.currentTimeMillis(),
        ),
      )
    } else {
      val itemId = "shop_${key}_${UUID.randomUUID().toString().take(8)}"
      shoppingDao.upsertItem(
        ShoppingItemEntity(
          id = itemId,
          listId = listId,
          name = clean.replaceFirstChar { it.uppercase() },
          normalizedKey = key,
          quantity = quantity.trim(),
          category = resolvedCategory.name,
          sourceRecipeTitle = null,
          estimatedPrice = estimatedPrice,
          notes = notes.trim(),
          preferredProduct = preferredProduct?.trim()?.takeIf { it.isNotBlank() },
          unit = parsed?.second.orEmpty(),
          sortOrder = existingOrderBase + 1,
          workspaceId = workspaceId,
          lastModifiedByName = actorName,
          syncStatus = syncStatus.name,
          version = 1L,
        ),
      )
      if (workspaceId != null && householdRepository != null) {
        householdRepository.enqueueOutboxOperation(
          householdId = workspaceId,
          operationKey = "shop_add_$itemId",
          resourceType = "SHOPPING_ITEM",
          resourceId = itemId,
          summary = "Add $clean to ${targetList.name}",
        )
      }
    }
  }

  suspend fun assignItemToMember(
    item: ShoppingListItem,
    memberId: String?,
    memberName: String?,
    actorUserId: String? = null,
  ): HouseholdOperationOutcome<ShoppingListItem> {
    val workspaceId = item.workspaceId
    if (workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_SHOPPING)
      if (!check.allowed) return HouseholdOperationOutcome(false, message = check.reason)
    }
    val updated = item.copy(
      assignedMemberId = memberId,
      assignedMemberName = memberName,
      syncStatus = if (workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else item.syncStatus,
      version = item.version + 1L,
      updatedAtMillis = System.currentTimeMillis(),
    )
    shoppingDao.upsertItem(updated.toEntity())
    if (workspaceId != null && householdRepository != null && memberName != null) {
      householdRepository.logSharedActivity(
        householdId = workspaceId,
        category = HouseholdActivityCategory.SHOPPING,
        actorMemberId = actorUserId ?: "local",
        actorName = actorUserId ?: "Member",
        title = "Assigned shopping item",
        summary = "Assigned ${item.name} to $memberName.",
        targetResourceId = item.id,
        targetResourceType = "SHOPPING_ITEM",
      )
    }
    return HouseholdOperationOutcome(true, updated, "Assigned ${item.name}.")
  }

  suspend fun updateItemDetails(updated: ShoppingListItem) {
    val cleanName = updated.name.trim().ifBlank { return }
    val key = IngredientIntelligenceEngine.canonicalKey(cleanName).ifBlank { updated.normalizedKey }
    val parsed = parseQtyAndUnit(updated.quantity)
    shoppingDao.upsertItem(
      updated.copy(
        name = cleanName,
        normalizedKey = key,
        unit = updated.unit.ifBlank { parsed?.second.orEmpty() },
        syncStatus = if (updated.workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else updated.syncStatus,
        version = updated.version + 1L,
        updatedAtMillis = System.currentTimeMillis(),
      ).toEntity(),
    )
  }

  suspend fun moveItemOrder(listId: String, itemId: String, moveUp: Boolean) {
    val items = shoppingDao.getItemsForListOnce(listId).sortedBy { it.sortOrder }.toMutableList()
    val index = items.indexOfFirst { it.id == itemId }
    if (index < 0) return
    val targetIndex = if (moveUp) index - 1 else index + 1
    if (targetIndex !in items.indices) return
    val swapped = items[index]
    items[index] = items[targetIndex]
    items[targetIndex] = swapped
    val now = System.currentTimeMillis()
    val reindexed = items.mapIndexed { idx, entity ->
      entity.copy(sortOrder = idx, updatedAtMillis = now)
    }
    shoppingDao.upsertItems(reindexed)
  }

  suspend fun toggleChecked(
    item: ShoppingListItem,
    actorMemberId: String? = null,
    actorName: String? = null,
  ) {
    val nextChecked = !item.isChecked
    val updated = item.copy(
      isChecked = nextChecked,
      completedByMemberId = if (nextChecked) actorMemberId else null,
      completedByMemberName = if (nextChecked) actorName else null,
      lastModifiedByName = actorName ?: item.lastModifiedByName,
      syncStatus = if (item.workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else item.syncStatus,
      version = item.version + 1L,
      updatedAtMillis = System.currentTimeMillis(),
    )
    shoppingDao.upsertItem(updated.toEntity())
    if (item.workspaceId != null && householdRepository != null && nextChecked && actorName != null) {
      householdRepository.logSharedActivity(
        householdId = item.workspaceId,
        category = HouseholdActivityCategory.SHOPPING,
        actorMemberId = actorMemberId ?: "local",
        actorName = actorName,
        title = "Purchased item checked",
        summary = "$actorName marked ${item.name} as purchased.",
        targetResourceId = item.id,
        targetResourceType = "SHOPPING_ITEM",
      )
    }
  }

  suspend fun toggleUnavailable(item: ShoppingListItem) {
    shoppingDao.upsertItem(
      item.copy(
        isUnavailable = !item.isUnavailable,
        updatedAtMillis = System.currentTimeMillis(),
      ).toEntity(),
    )
  }

  suspend fun deleteItem(itemId: String) {
    shoppingDao.deleteItem(itemId)
  }

  suspend fun clearChecked(listId: String) {
    shoppingDao.clearCheckedInList(listId)
  }

  /**
   * Builds staged PurchaseReviewCandidate items from checked (or selected) shopping list items,
   * detecting matching canonical inventory entries and potential duplicate recent purchases.
   */
  fun buildPurchaseReviewCandidates(
    shoppingItems: List<ShoppingListItem>,
    existingInventory: List<InventoryItem>,
    recentPurchases: List<PurchaseRecord>,
    defaultStorageId: String = "loc_pantry",
    nowMs: Long = System.currentTimeMillis(),
  ): List<PurchaseReviewCandidate> {
    val invByKey = existingInventory.filter { !it.isArchived }.associateBy { it.canonicalKey }
    val recentPurchaseKeys = recentPurchases
      .filter { nowMs - it.purchaseDateMillis <= 2 * 86_400_000L }
      .flatMap { it.lineItems }
      .filter { it.isConfirmedReceived }
      .associateBy { it.canonicalKey }

    return shoppingItems
      .filter { it.isChecked && !it.isUnavailable }
      .map { item ->
        val key = IngredientIntelligenceEngine.canonicalKey(item.name).ifBlank { item.normalizedKey }
        val parsed = parseQtyAndUnit(item.quantity)
        val matchedInv = invByKey[key]
        val dupLine = recentPurchaseKeys[key]
        val defaultStorage = matchedInv?.primaryStorageId ?: inferDefaultStorage(item.category, defaultStorageId)

        PurchaseReviewCandidate(
          lineItem = PurchaseLineItem(
            id = "pur_line_${item.id}",
            canonicalKey = key,
            displayName = item.name,
            category = InventoryCategory.fromIngredientCategory(item.category, key),
            expectedQuantity = parsed?.first,
            receivedQuantity = parsed?.first,
            unit = item.unit.ifBlank { parsed?.second.orEmpty() },
            unitPrice = item.estimatedPrice,
            storageLocationId = defaultStorage,
            isConfirmedReceived = true,
            discrepancyNote = item.notes.takeIf { it.isNotBlank() },
          ),
          matchedInventoryName = matchedInv?.let {
            "${it.displayName} (${InventoryUnitAggregator.aggregateItemStock(it).displaySummary})"
          },
          potentialDuplicatePurchase = dupLine != null,
          duplicateReason = dupLine?.let {
            "Logged in another recent purchase (${it.receivedQuantity ?: it.expectedQuantity ?: ""} ${it.unit})"
          },
          sourceShoppingItemId = item.id,
        )
      }
  }

  private fun inferDefaultStorage(category: IngredientCategory, fallback: String): String = when (category) {
    IngredientCategory.PRODUCE, IngredientCategory.DAIRY, IngredientCategory.MEAT_SEAFOOD, IngredientCategory.BEVERAGES -> "loc_fridge"
    IngredientCategory.FROZEN -> "loc_freezer"
    else -> fallback
  }

  private fun ShoppingItemEntity.toDomain() = ShoppingListItem(
    id = id,
    listId = listId,
    name = name,
    normalizedKey = normalizedKey,
    quantity = quantity,
    category = runCatching { IngredientCategory.valueOf(category) }.getOrDefault(IngredientCategory.OTHER),
    sourceRecipeTitle = sourceRecipeTitle,
    isChecked = isChecked,
    estimatedPrice = estimatedPrice,
    isPriceVerified = isPriceVerified,
    notes = notes,
    preferredProduct = preferredProduct,
    unit = unit,
    sortOrder = sortOrder,
    sourceInventoryRef = sourceInventoryRef,
    sourceMealPlanId = sourceMealPlanId,
    isUnavailable = isUnavailable,
    updatedAtMillis = updatedAtMillis,
    workspaceId = workspaceId,
    assignedMemberId = assignedMemberId,
    assignedMemberName = assignedMemberName,
    completedByMemberId = completedByMemberId,
    completedByMemberName = completedByMemberName,
    lastModifiedByName = lastModifiedByName,
    syncStatus = runCatching { ResourceSyncStatus.valueOf(syncStatus) }.getOrDefault(ResourceSyncStatus.LOCAL_ONLY),
    version = version,
  )

  private fun ShoppingListItem.toEntity() = ShoppingItemEntity(
    id = id,
    listId = listId,
    name = name,
    normalizedKey = normalizedKey,
    quantity = quantity,
    category = category.name,
    sourceRecipeTitle = sourceRecipeTitle,
    isChecked = isChecked,
    estimatedPrice = estimatedPrice,
    isPriceVerified = isPriceVerified,
    updatedAtMillis = updatedAtMillis,
    notes = notes,
    preferredProduct = preferredProduct,
    unit = unit,
    sortOrder = sortOrder,
    sourceInventoryRef = sourceInventoryRef,
    sourceMealPlanId = sourceMealPlanId,
    isUnavailable = isUnavailable,
    workspaceId = workspaceId,
    assignedMemberId = assignedMemberId,
    assignedMemberName = assignedMemberName,
    completedByMemberId = completedByMemberId,
    completedByMemberName = completedByMemberName,
    lastModifiedByName = lastModifiedByName,
    syncStatus = syncStatus.name,
    version = version,
  )
}
