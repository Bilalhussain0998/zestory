package com.example.feature.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PurchaseReviewCandidate
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.IngredientCategory
import com.example.core.model.KitchenPermission
import com.example.core.model.Recipe
import com.example.core.model.RecipeCollection
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.ShoppingSortOption
import com.example.core.model.StorageLocation
import com.example.core.planning.KitchenWorkflowCoordinator
import com.example.core.planning.WorkflowExecutionResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SavedTabSection {
  RECIPES,
  SHOPPING,
}

enum class ShoppingItemFilter(val label: String) {
  ALL("All"),
  REMAINING("Remaining"),
  CHECKED("Checked"),
  UNAVAILABLE("Unavailable"),
}

data class SavedUiState(
  val activeSection: SavedTabSection = SavedTabSection.RECIPES,
  val collections: List<RecipeCollection> = emptyList(),
  val selectedCollectionId: String = "col_all_saved",
  val savedRecipes: List<Recipe> = emptyList(),
  val searchQuery: String = "",
  val shoppingLists: List<ShoppingListGroup> = emptyList(),
  val activeShoppingListId: String = ShoppingRepository.DEFAULT_LIST_ID,
  val activeShoppingList: ShoppingListGroup? = null,
  val showArchivedLists: Boolean = false,
  val shoppingItems: List<ShoppingListItem> = emptyList(),
  val filteredShoppingItems: List<ShoppingListItem> = emptyList(),
  val shoppingSearchQuery: String = "",
  val shoppingFilter: ShoppingItemFilter = ShoppingItemFilter.ALL,
  val shoppingCategoryFilter: IngredientCategory? = null,
  val shoppingSortOption: ShoppingSortOption = ShoppingSortOption.CATEGORY,
  val isShoppingMode: Boolean = false,
  val currencySymbol: String = "$",
  val storageLocations: List<StorageLocation> = emptyList(),
  val showPurchaseReviewDialog: Boolean = false,
  val purchaseReviewCandidates: List<PurchaseReviewCandidate> = emptyList(),
  val purchaseStoreName: String = "Local Market",
  val statusMessage: String? = null,
  val activeWorkspaceId: String? = null,
  val activeWorkspaceName: String = "Personal Kitchen",
  val isSharedWorkspace: Boolean = false,
  val canEditShopping: Boolean = true,
  val canApprovePurchases: Boolean = true,
  val currentMember: HouseholdMember? = null,
  val householdMembers: List<HouseholdMember> = emptyList(),
  val availableHouseholds: List<Household> = emptyList(),
)

class SavedViewModel(
  private val recipeRepository: RecipeRepository,
  private val shoppingRepository: ShoppingRepository,
  private val inventoryRepository: InventoryRepository? = null,
  private val userPreferencesRepository: UserPreferencesRepository? = null,
  private val workflowCoordinator: KitchenWorkflowCoordinator? = null,
  private val householdRepository: HouseholdRepository? = null,
) : ViewModel() {

  private val _section = MutableStateFlow(SavedTabSection.RECIPES)
  private val _selectedCollectionId = MutableStateFlow("col_all_saved")
  private val _searchQuery = MutableStateFlow("")
  private val _activeShoppingListId = MutableStateFlow(ShoppingRepository.DEFAULT_LIST_ID)
  private val _shoppingMode = MutableStateFlow(false)
  private val _showArchivedLists = MutableStateFlow(false)
  private val _shoppingSearch = MutableStateFlow("")
  private val _shoppingFilter = MutableStateFlow(ShoppingItemFilter.ALL)
  private val _shoppingCategoryFilter = MutableStateFlow<IngredientCategory?>(null)
  private val _shoppingSort = MutableStateFlow(ShoppingSortOption.CATEGORY)
  private val _showPurchaseReview = MutableStateFlow(false)
  private val _purchaseCandidates = MutableStateFlow<List<PurchaseReviewCandidate>>(emptyList())
  private val _purchaseStoreName = MutableStateFlow("Local Market")
  private val _statusMessage = MutableStateFlow<String?>(null)

  init {
    viewModelScope.launch {
      shoppingRepository.ensureDefaultList()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private val activeShoppingItems = _activeShoppingListId.flatMapLatest { listId ->
    shoppingRepository.observeItems(listId)
  }

  private val prefsFlow = userPreferencesRepository?.preferences ?: flowOf(com.example.core.model.UserPreferences())
  private val storageFlow = inventoryRepository?.storageLocations ?: flowOf(emptyList())
  private val householdsFlow = householdRepository?.households ?: flowOf(emptyList())
  private val membersFlow = householdRepository?.allMembers ?: flowOf(emptyList())

  private data class ShoppingUiControls(
    val activeListId: String,
    val items: List<ShoppingListItem>,
    val shopMode: Boolean,
    val showArchived: Boolean,
    val search: String,
    val filter: ShoppingItemFilter,
    val categoryFilter: IngredientCategory?,
    val sort: ShoppingSortOption,
  )

  private data class ReviewOverlayState(
    val showReview: Boolean,
    val candidates: List<PurchaseReviewCandidate>,
    val storeName: String,
    val statusMsg: String?,
  )

  private val shoppingControlsFlow = combine(
    combine(_activeShoppingListId, activeShoppingItems, _shoppingMode, _showArchivedLists) { lId, items, sm, arch ->
      listOf(lId, items, sm, arch)
    },
    combine(_shoppingSearch, _shoppingFilter, _shoppingCategoryFilter, _shoppingSort) { q, f, cf, s ->
      listOf(q, f, cf, s)
    },
  ) { a, b ->
    @Suppress("UNCHECKED_CAST")
    ShoppingUiControls(
      activeListId = a[0] as String,
      items = a[1] as List<ShoppingListItem>,
      shopMode = a[2] as Boolean,
      showArchived = a[3] as Boolean,
      search = b[0] as String,
      filter = b[1] as ShoppingItemFilter,
      categoryFilter = b[2] as IngredientCategory?,
      sort = b[3] as ShoppingSortOption,
    )
  }

  private val overlayFlow = combine(
    _showPurchaseReview,
    _purchaseCandidates,
    _purchaseStoreName,
    _statusMessage,
  ) { show, cands, store, msg ->
    ReviewOverlayState(show, cands, store, msg)
  }

  val uiState: StateFlow<SavedUiState> = combine(
    combine(_section, _selectedCollectionId, _searchQuery) { sec, colId, query -> Triple(sec, colId, query) },
    combine(recipeRepository.collections, recipeRepository.savedRecipeIds) { c, s -> c to s },
    shoppingRepository.shoppingLists,
    shoppingControlsFlow,
    combine(prefsFlow, storageFlow, overlayFlow, householdsFlow, membersFlow) { p, st, ov, hh, mem ->
      listOf(p, st, ov, hh, mem)
    },
  ) { navState, colPair, lists, shopCtrl, extraList ->
    @Suppress("UNCHECKED_CAST")
    val prefs = extraList[0] as com.example.core.model.UserPreferences
    @Suppress("UNCHECKED_CAST")
    val storages = extraList[1] as List<StorageLocation>
    val overlay = extraList[2] as ReviewOverlayState
    @Suppress("UNCHECKED_CAST")
    val allHouseholds = extraList[3] as List<Household>
    @Suppress("UNCHECKED_CAST")
    val allMembers = extraList[4] as List<HouseholdMember>

    val activeMemberByHh = allMembers.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.associateBy { it.householdId }
    val activeHouseholds = allHouseholds.filter { !it.isDeleted && it.id in activeMemberByHh }
    val validWorkspaceId = prefs.activeWorkspaceId?.takeIf { wid -> activeHouseholds.any { it.id == wid } }
    val activeHousehold = activeHouseholds.firstOrNull { it.id == validWorkspaceId }
    val currentMember = validWorkspaceId?.let { activeMemberByHh[it] }
    val hhMembers = if (validWorkspaceId != null) {
      allMembers.filter { it.householdId == validWorkspaceId && it.membershipStatus == HouseholdMembershipStatus.ACTIVE }
    } else emptyList()
    val canEditShop = if (activeHousehold == null) true else {
      HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.EDIT_SHOPPING).allowed
    }
    val canApprove = if (activeHousehold == null) true else {
      !activeHousehold.requirePurchaseApproval ||
        HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.APPROVE_PURCHASES).allowed
    }

    val collections = colPair.first
    val savedIds = colPair.second
    val allRecipes = recipeRepository.getAllRecipes()
    val selectedCollection = collections.firstOrNull { it.id == navState.second } ?: collections.firstOrNull()
    val visibleIds = selectedCollection?.recipeIds?.toSet() ?: savedIds
    val filteredRecipes = allRecipes
      .filter { it.id in visibleIds }
      .filter {
        navState.third.isBlank() ||
          it.title.contains(navState.third, ignoreCase = true) ||
          it.cuisine.contains(navState.third, ignoreCase = true)
      }

    val workspaceLists = lists.filter {
      HouseholdPermissionEngine.isResourceVisibleInWorkspace(
        resourceWorkspaceId = it.workspaceId,
        isPrivatePersonal = false,
        activeWorkspaceId = validWorkspaceId,
      )
    }
    val visibleLists = if (shopCtrl.showArchived) workspaceLists else workspaceLists.filter { !it.isArchived }
    val activeListGroup = visibleLists.firstOrNull { it.id == shopCtrl.activeListId } ?: visibleLists.firstOrNull()
    val scopedItems = if (activeListGroup != null && activeListGroup.id == shopCtrl.activeListId) {
      shopCtrl.items
    } else emptyList()

    val filteredShopItems = scopedItems
      .filter { item ->
        val q = shopCtrl.search.trim().lowercase()
        val matchesQuery = q.isBlank() ||
          item.name.lowercase().contains(q) ||
          item.notes.lowercase().contains(q) ||
          (item.preferredProduct?.lowercase()?.contains(q) == true) ||
          (item.sourceRecipeTitle?.lowercase()?.contains(q) == true)
        val matchesFilter = when (shopCtrl.filter) {
          ShoppingItemFilter.ALL -> true
          ShoppingItemFilter.REMAINING -> !item.isChecked && !item.isUnavailable
          ShoppingItemFilter.CHECKED -> item.isChecked
          ShoppingItemFilter.UNAVAILABLE -> item.isUnavailable
        }
        val matchesCat = shopCtrl.categoryFilter == null || item.category == shopCtrl.categoryFilter
        matchesQuery && matchesFilter && matchesCat
      }
      .let { list ->
        when (shopCtrl.sort) {
          ShoppingSortOption.CATEGORY -> list.sortedWith(compareBy<ShoppingListItem> { it.isChecked }.thenBy { it.category.displayName }.thenBy { it.sortOrder })
          ShoppingSortOption.MANUAL_ORDER -> list.sortedBy { it.sortOrder }
          ShoppingSortOption.NAME -> list.sortedBy { it.name.lowercase() }
          ShoppingSortOption.PRICE_HIGH -> list.sortedByDescending { it.estimatedPrice ?: -1.0 }
          ShoppingSortOption.UNCHECKED_FIRST -> list.sortedWith(compareBy<ShoppingListItem> { it.isChecked }.thenBy { it.name.lowercase() })
        }
      }

    SavedUiState(
      activeSection = navState.first,
      collections = collections,
      selectedCollectionId = selectedCollection?.id ?: "col_all_saved",
      savedRecipes = filteredRecipes,
      searchQuery = navState.third,
      shoppingLists = visibleLists,
      activeShoppingListId = activeListGroup?.id ?: shopCtrl.activeListId,
      activeShoppingList = activeListGroup,
      showArchivedLists = shopCtrl.showArchived,
      shoppingItems = scopedItems,
      filteredShoppingItems = filteredShopItems,
      shoppingSearchQuery = shopCtrl.search,
      shoppingFilter = shopCtrl.filter,
      shoppingCategoryFilter = shopCtrl.categoryFilter,
      shoppingSortOption = shopCtrl.sort,
      isShoppingMode = shopCtrl.shopMode,
      currencySymbol = prefs.currencySymbol,
      storageLocations = storages,
      showPurchaseReviewDialog = overlay.showReview,
      purchaseReviewCandidates = overlay.candidates,
      purchaseStoreName = overlay.storeName,
      statusMessage = overlay.statusMsg,
      activeWorkspaceId = validWorkspaceId,
      activeWorkspaceName = activeHousehold?.name ?: "Personal Kitchen",
      isSharedWorkspace = activeHousehold != null,
      canEditShopping = canEditShop,
      canApprovePurchases = canApprove,
      currentMember = currentMember,
      householdMembers = hhMembers,
      availableHouseholds = activeHouseholds,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = SavedUiState(),
  )

  fun switchWorkspace(workspaceId: String?) {
    viewModelScope.launch {
      userPreferencesRepository?.setActiveWorkspace(workspaceId)
    }
  }

  fun selectSection(section: SavedTabSection) { _section.value = section }
  fun selectCollection(id: String) { _selectedCollectionId.value = id }
  fun setSearchQuery(query: String) { _searchQuery.value = query }

  fun toggleSave(recipeId: String) {
    viewModelScope.launch { recipeRepository.toggleSaved(recipeId, currentlySaved = true) }
  }

  fun createCollection(
    name: String,
    description: String = "",
    sharedWithHousehold: Boolean = false,
  ) {
    viewModelScope.launch {
      val id = recipeRepository.createCollection(name, description, sharedWithHousehold)
      if (id != null) {
        _selectedCollectionId.value = id
        _statusMessage.value = "Created collection '$name'."
      }
    }
  }

  fun renameCollection(collectionId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isBlank()) return
    viewModelScope.launch {
      recipeRepository.renameCollection(collectionId, clean)
      _statusMessage.value = "Renamed collection to '$clean'."
    }
  }

  fun updateCollectionMetadata(collectionId: String, description: String, sharedWithHousehold: Boolean) {
    viewModelScope.launch {
      recipeRepository.updateCollectionMetadata(collectionId, description, sharedWithHousehold)
      _statusMessage.value = "Updated collection settings."
    }
  }

  fun duplicateCollection(collectionId: String) {
    viewModelScope.launch {
      val copyId = recipeRepository.duplicateCollection(collectionId)
      if (copyId != null) {
        _selectedCollectionId.value = copyId
        _statusMessage.value = "Duplicated collection."
      }
    }
  }

  fun moveCollectionOrder(collectionId: String, moveEarlier: Boolean) {
    val customCols = uiState.value.collections.filter { !it.isDefault }.toMutableList()
    val idx = customCols.indexOfFirst { it.id == collectionId }
    if (idx < 0) return
    val targetIdx = if (moveEarlier) idx - 1 else idx + 1
    if (targetIdx !in customCols.indices) return
    val moved = customCols.removeAt(idx)
    customCols.add(targetIdx, moved)
    viewModelScope.launch {
      recipeRepository.moveCollectionOrder(customCols.map { it.id })
    }
  }

  fun deleteCollection(collectionId: String) {
    viewModelScope.launch {
      recipeRepository.deleteCollection(collectionId)
      if (_selectedCollectionId.value == collectionId) _selectedCollectionId.value = "col_all_saved"
      _statusMessage.value = "Deleted collection."
    }
  }

  fun assignRecipeToCollection(collectionId: String, recipeId: String) {
    viewModelScope.launch {
      recipeRepository.assignRecipeToCollection(collectionId, recipeId)
      _statusMessage.value = "Added recipe to collection."
    }
  }

  fun removeRecipeFromCollection(collectionId: String, recipeId: String) {
    viewModelScope.launch {
      recipeRepository.removeRecipeFromCollection(collectionId, recipeId)
      _statusMessage.value = "Removed recipe from collection."
    }
  }

  fun buildCollectionShareText(collection: RecipeCollection): String {
    val recipes = uiState.value.savedRecipes
    return buildString {
      appendLine("Zestory Collection: ${collection.name}")
      if (collection.description.isNotBlank()) appendLine(collection.description)
      appendLine()
      recipes.forEachIndexed { i, r ->
        appendLine("${i + 1}. ${r.title} (${r.cuisine}, ${r.totalMinutes}m)")
      }
    }.trim()
  }

  // --- Shopping List Intelligence Actions ---

  fun selectShoppingList(listId: String) { _activeShoppingListId.value = listId }
  fun setShowArchivedLists(show: Boolean) { _showArchivedLists.value = show }
  fun setShoppingSearch(query: String) { _shoppingSearch.value = query }
  fun setShoppingFilter(filter: ShoppingItemFilter) { _shoppingFilter.value = filter }
  fun setShoppingCategoryFilter(category: IngredientCategory?) { _shoppingCategoryFilter.value = category }
  fun setShoppingSort(sort: ShoppingSortOption) { _shoppingSort.value = sort }
  fun setShoppingMode(enabled: Boolean) { _shoppingMode.value = enabled }

  fun createShoppingList(
    name: String,
    templateType: String,
    budgetLimit: Double? = null,
    fromTemplateName: String? = null,
  ) {
    if (!uiState.value.canEditShopping) {
      _statusMessage.value = "You have view-only shopping permissions in ${uiState.value.activeWorkspaceName}."
      return
    }
    viewModelScope.launch {
      val prefs = prefsFlow.first()
      val newId = shoppingRepository.createList(
        name = name,
        templateType = templateType,
        budgetLimit = budgetLimit,
        fromTemplateName = fromTemplateName,
        workspaceId = uiState.value.activeWorkspaceId,
        actorUserId = prefs.localUserId,
      )
      if (newId != null) {
        _activeShoppingListId.value = newId
        _statusMessage.value = "Created shopping list '$name'."
      }
    }
  }

  fun renameActiveShoppingList(newName: String) {
    val listId = uiState.value.activeShoppingListId
    viewModelScope.launch {
      shoppingRepository.renameList(listId, newName)
      _statusMessage.value = "Renamed list to '$newName'."
    }
  }

  fun duplicateActiveShoppingList() {
    val active = uiState.value.activeShoppingList ?: return
    viewModelScope.launch {
      val copyId = shoppingRepository.duplicateList(active.id, "${active.name} (Copy)")
      if (copyId != null) {
        _activeShoppingListId.value = copyId
        _statusMessage.value = "Duplicated '${active.name}'."
      }
    }
  }

  fun toggleArchiveActiveShoppingList() {
    val active = uiState.value.activeShoppingList ?: return
    if (active.id == ShoppingRepository.DEFAULT_LIST_ID) {
      _statusMessage.value = "Default Weekly Groceries list stays active."
      return
    }
    viewModelScope.launch {
      shoppingRepository.setListArchived(active.id, !active.isArchived)
      if (!active.isArchived) _activeShoppingListId.value = ShoppingRepository.DEFAULT_LIST_ID
      _statusMessage.value = if (active.isArchived) "Unarchived '${active.name}'." else "Archived '${active.name}'."
    }
  }

  fun deleteActiveShoppingList() {
    val active = uiState.value.activeShoppingList ?: return
    if (active.id == ShoppingRepository.DEFAULT_LIST_ID) {
      _statusMessage.value = "Default list cannot be deleted."
      return
    }
    viewModelScope.launch {
      shoppingRepository.deleteList(active.id)
      _activeShoppingListId.value = ShoppingRepository.DEFAULT_LIST_ID
      _statusMessage.value = "Deleted '${active.name}'."
    }
  }

  fun updateActiveListBudget(budgetText: String, notes: String) {
    val listId = uiState.value.activeShoppingListId
    val budget = budgetText.toDoubleOrNull()?.takeIf { it > 0.0 }
    viewModelScope.launch {
      shoppingRepository.updateListBudgetAndNotes(listId, budget, notes)
      _statusMessage.value = "Updated list budget & notes."
    }
  }

  fun addShoppingItem(
    name: String,
    quantity: String,
    category: IngredientCategory? = null,
    estimatedPrice: Double? = null,
    notes: String = "",
    preferredProduct: String? = null,
  ) {
    if (!uiState.value.canEditShopping) {
      _statusMessage.value = "View-only access: cannot modify shared shopping list."
      return
    }
    viewModelScope.launch {
      val prefs = prefsFlow.first()
      shoppingRepository.addManualItem(
        listId = uiState.value.activeShoppingListId,
        name = name,
        quantity = quantity,
        category = category,
        estimatedPrice = estimatedPrice,
        notes = notes,
        preferredProduct = preferredProduct,
        actorUserId = prefs.localUserId,
        actorName = uiState.value.currentMember?.displayName ?: prefs.preferredName,
      )
    }
  }

  fun assignShoppingItemToMember(item: ShoppingListItem, memberId: String?, memberName: String?) {
    viewModelScope.launch {
      val prefs = prefsFlow.first()
      val outcome = shoppingRepository.assignItemToMember(item, memberId, memberName, prefs.localUserId)
      _statusMessage.value = outcome.message
    }
  }

  fun updateShoppingItemDetails(item: ShoppingListItem) {
    viewModelScope.launch { shoppingRepository.updateItemDetails(item) }
  }

  fun moveShoppingItemOrder(itemId: String, moveUp: Boolean) {
    viewModelScope.launch {
      shoppingRepository.moveItemOrder(uiState.value.activeShoppingListId, itemId, moveUp)
    }
  }

  fun toggleShoppingItem(item: ShoppingListItem) {
    if (!uiState.value.canEditShopping) {
      _statusMessage.value = "View-only access in ${uiState.value.activeWorkspaceName}."
      return
    }
    viewModelScope.launch {
      val prefs = prefsFlow.first()
      val actor = uiState.value.currentMember
      shoppingRepository.toggleChecked(
        item = item,
        actorMemberId = actor?.id ?: prefs.localUserId,
        actorName = actor?.displayName ?: prefs.preferredName,
      )
    }
  }

  fun toggleShoppingItemUnavailable(item: ShoppingListItem) {
    viewModelScope.launch { shoppingRepository.toggleUnavailable(item) }
  }

  fun deleteShoppingItem(itemId: String) {
    viewModelScope.launch { shoppingRepository.deleteItem(itemId) }
  }

  fun clearCheckedItems() {
    viewModelScope.launch { shoppingRepository.clearChecked(uiState.value.activeShoppingListId) }
  }

  // --- Shopping -> Purchase Review -> Confirmed Inventory Receiving ---

  fun openPurchaseReviewFromChecked() {
    val invRepo = inventoryRepository ?: run {
      _statusMessage.value = "Inventory module unavailable."
      return
    }
    val checkedItems = uiState.value.shoppingItems.filter { it.isChecked && !it.isUnavailable }
    if (checkedItems.isEmpty()) {
      _statusMessage.value = "Check at least one purchased item first to review and add to inventory."
      return
    }
    viewModelScope.launch {
      val inv = invRepo.items.first()
      val recentPurchases = invRepo.purchaseRecords.first()
      val cands = shoppingRepository.buildPurchaseReviewCandidates(
        shoppingItems = checkedItems,
        existingInventory = inv,
        recentPurchases = recentPurchases,
      )
      _purchaseCandidates.value = cands
      _showPurchaseReview.value = true
    }
  }

  fun updatePurchaseStoreName(name: String) { _purchaseStoreName.value = name }

  fun updatePurchaseCandidate(
    sourceShoppingItemId: String,
    confirmed: Boolean,
    receivedQtyText: String,
    storageLocationId: String,
    priceText: String,
  ) {
    val qty = receivedQtyText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    val price = priceText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    _purchaseCandidates.value = _purchaseCandidates.value.map { cand ->
      if (cand.sourceShoppingItemId == sourceShoppingItemId) {
        cand.copy(
          lineItem = cand.lineItem.copy(
            isConfirmedReceived = confirmed,
            receivedQuantity = qty,
            storageLocationId = storageLocationId,
            unitPrice = price,
          ),
        )
      } else cand
    }
  }

  fun confirmPurchaseReceivingToInventory(removeConfirmedFromList: Boolean) {
    val coordinator = workflowCoordinator
    val invRepo = inventoryRepository
    val cands = _purchaseCandidates.value
    val store = _purchaseStoreName.value
    val currency = uiState.value.currencySymbol

    viewModelScope.launch {
      if (coordinator != null) {
        when (
          val res = coordinator.confirmShoppingCheckoutToInventory(
            storeName = store,
            currencySymbol = currency,
            candidates = cands,
            removeConfirmedFromShoppingList = removeConfirmedFromList,
          )
        ) {
          is WorkflowExecutionResult.Success -> {
            _showPurchaseReview.value = false
            _purchaseCandidates.value = emptyList()
            _statusMessage.value = res.summary
          }
          is WorkflowExecutionResult.Failed -> {
            _statusMessage.value = res.reason
          }
        }
      } else if (invRepo != null) {
        val confirmed = cands.filter { it.lineItem.isConfirmedReceived }
        val added = invRepo.confirmPurchaseReceiving(
          storeName = store,
          purchaseDateMillis = System.currentTimeMillis(),
          currencySymbol = currency,
          source = com.example.core.model.InventoryInputSource.SHOPPING_RECEIPT,
          lineItems = confirmed.map { it.lineItem },
        )
        if (removeConfirmedFromList) {
          confirmed.forEach { shoppingRepository.deleteItem(it.sourceShoppingItemId) }
        }
        _showPurchaseReview.value = false
        _purchaseCandidates.value = emptyList()
        _statusMessage.value = "Received $added item(s) into Kitchen Inventory."
      }
    }
  }

  fun dismissPurchaseReview() { _showPurchaseReview.value = false }
  fun dismissStatus() { _statusMessage.value = null }

  class Factory(
    private val recipeRepository: RecipeRepository,
    private val shoppingRepository: ShoppingRepository,
    private val inventoryRepository: InventoryRepository? = null,
    private val userPreferencesRepository: UserPreferencesRepository? = null,
    private val workflowCoordinator: KitchenWorkflowCoordinator? = null,
    private val householdRepository: HouseholdRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SavedViewModel(
        recipeRepository = recipeRepository,
        shoppingRepository = shoppingRepository,
        inventoryRepository = inventoryRepository,
        userPreferencesRepository = userPreferencesRepository,
        workflowCoordinator = workflowCoordinator,
        householdRepository = householdRepository,
      ) as T
  }
}
