package com.example.feature.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiResult
import com.example.core.ai.validation.StorageAndWasteAdviceRequest
import com.example.core.ai.validation.StorageAndWasteAdviceResult
import com.example.core.data.FoodSafetyRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.inventory.AggregatedStockResult
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryRecipeBridge
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.ExpiryDateSource
import com.example.core.model.FoodSafetyReferenceEntry
import com.example.core.model.FreshnessAssessmentOutput
import com.example.core.model.FreshnessObservationTag
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.StorageLocation
import com.example.core.model.UserPreferences
import com.example.core.model.WasteReason
import com.example.core.safety.FoodFreshnessAssessmentEngine
import com.example.core.safety.FoodSafetyReferenceCatalog
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InventoryDetailUiState(
  val item: InventoryItem? = null,
  val aggregatedStock: AggregatedStockResult = AggregatedStockResult(0.0, "", true, false, "Out of stock"),
  val storageLocations: List<StorageLocation> = emptyList(),
  val itemEvents: List<InventoryEventRecord> = emptyList(),
  val relatedPurchases: List<PurchaseRecord> = emptyList(),
  val relatedRecipes: List<Recipe> = emptyList(),
  val itemConsumptionCount: Int = 0,
  val itemWasteCount: Int = 0,
  val batchAssessments: Map<String, FreshnessAssessmentOutput> = emptyMap(),
  val storageGuidance: FoodSafetyReferenceEntry? = null,
  val regionGuidanceNote: String = "",
  val aiAdvice: StorageAndWasteAdviceResult? = null,
  val isLoadingAiAdvice: Boolean = false,
  val userPreferences: UserPreferences = UserPreferences(),
  val statusMessage: String? = null,
  val lastUndoableEvent: InventoryEventRecord? = null,
)

class InventoryItemDetailViewModel(
  private val itemId: String,
  private val inventoryRepository: InventoryRepository,
  private val recipeRepository: RecipeRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val foodSafetyRepository: FoodSafetyRepository? = null,
  private val aiGateway: AiGateway? = null,
) : ViewModel() {

  private val _statusMessage = MutableStateFlow<String?>(null)
  private val _lastUndoableEvent = MutableStateFlow<InventoryEventRecord?>(null)
  private val _aiAdvice = MutableStateFlow<StorageAndWasteAdviceResult?>(null)
  private val _isLoadingAiAdvice = MutableStateFlow(false)

  val uiState: StateFlow<InventoryDetailUiState> = combine(
    inventoryRepository.items,
    inventoryRepository.storageLocations,
    inventoryRepository.events,
    combine(inventoryRepository.purchaseRecords, userPreferencesRepository.preferences) { p, prefs -> p to prefs },
    combine(_statusMessage, _lastUndoableEvent, _aiAdvice, _isLoadingAiAdvice) { s, u, ai, loading ->
      DetailExtraState(s, u, ai, loading)
    },
  ) { items, locs, events, pPair, extra ->
    val purchases = pPair.first
    val prefs = pPair.second
    val target = items.firstOrNull { it.id == itemId }
    val agg = target?.let { InventoryUnitAggregator.aggregateItemStock(it) }
      ?: AggregatedStockResult(0.0, "", true, false, "Not found")
    val itemEvents = events.filter { it.inventoryItemId == itemId }
    val relatedPurchases = target?.let { t ->
      purchases.filter { p -> p.lineItems.any { it.canonicalKey == t.canonicalKey } }
    }.orEmpty()
    val relatedRecipes = target?.let { t ->
      recipeRepository.getAllRecipes().filter { r ->
        InventoryRecipeBridge.compareRecipeAgainstInventory(r, listOf(t), r.defaultServings)
          .any { it.inventoryItem?.id == t.id }
      }
    }.orEmpty()

    val validEvents = itemEvents.filter { !it.isUndone }
    val consumeCount = validEvents.count {
      it.eventType in setOf(InventoryEventType.RECIPE_COOKING, InventoryEventType.MANUAL_CONSUMPTION, InventoryEventType.HOUSEHOLD_USE)
    }
    val wasteCount = validEvents.count { it.eventType == InventoryEventType.SPOILAGE_DISCARD }

    val locsById = locs.associateBy { it.id }
    val now = System.currentTimeMillis()
    val assessments = target?.batches?.associate { batch ->
      batch.id to FoodFreshnessAssessmentEngine.assessBatch(
        itemName = target.displayName,
        category = target.category,
        batch = batch,
        storageLocation = locsById[batch.storageLocationId],
        alertThresholdDays = prefs.inventoryNotificationPreferences.alertDaysBeforeExpiry,
        nowMs = now,
      )
    }.orEmpty()

    val storageGuidance = target?.let { FoodSafetyReferenceCatalog.referenceForCategory(it.category) }
    val regionNote = FoodSafetyReferenceCatalog.regionGuidanceNote(prefs.regionCode)

    InventoryDetailUiState(
      item = target,
      aggregatedStock = agg,
      storageLocations = locs,
      itemEvents = itemEvents,
      relatedPurchases = relatedPurchases,
      relatedRecipes = relatedRecipes,
      itemConsumptionCount = consumeCount,
      itemWasteCount = wasteCount,
      batchAssessments = assessments,
      storageGuidance = storageGuidance,
      regionGuidanceNote = regionNote,
      aiAdvice = extra.aiAdvice,
      isLoadingAiAdvice = extra.isLoadingAi,
      userPreferences = prefs,
      statusMessage = extra.status,
      lastUndoableEvent = extra.undoable,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = InventoryDetailUiState(),
  )

  fun updateMetadata(
    displayName: String,
    category: InventoryCategory,
    subCategory: String,
    customCategoryLabel: String,
    minStockText: String,
    minStockUnit: String,
    restockQtyText: String,
    restockUnit: String,
    notes: String,
    primaryStorageId: String,
  ) {
    viewModelScope.launch {
      inventoryRepository.updateInventoryItemMetadata(
        itemId = itemId,
        displayName = displayName,
        category = category,
        subCategory = subCategory,
        customCategoryLabel = customCategoryLabel,
        tags = uiState.value.item?.tags.orEmpty(),
        minimumStockQuantity = minStockText.toDoubleOrNull(),
        minimumStockUnit = minStockUnit,
        preferredRestockQuantity = restockQtyText.toDoubleOrNull(),
        preferredRestockUnit = restockUnit,
        notes = notes,
        primaryStorageId = primaryStorageId,
      )
      _statusMessage.value = "Updated item details."
    }
  }

  fun addNewPackageBatch(
    qtyText: String,
    unit: String,
    storageId: String,
    batchLabel: String,
    expiryDaysText: String,
    isOpened: Boolean,
  ) {
    val now = System.currentTimeMillis()
    val expDays = expiryDaysText.toIntOrNull()?.takeIf { it >= 0 }
    val batch = InventoryPackageBatch(
      id = "batch_${UUID.randomUUID().toString().take(10)}",
      inventoryItemId = itemId,
      batchLabel = batchLabel.trim().ifBlank { "Package ${(uiState.value.item?.batches?.size ?: 0) + 1}" },
      quantity = qtyText.toDoubleOrNull(),
      unit = unit.trim(),
      storageLocationId = storageId,
      purchaseDateMillis = now,
      storageDateMillis = now,
      openingDateMillis = if (isOpened) now else null,
      expiryDateMillis = expDays?.let { now + it * 86_400_000L },
      bestBeforeDateMillis = expDays?.let { now + it * 86_400_000L },
      expiryDateSource = if (expDays != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
      bestBeforeDateSource = if (expDays != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
      isOpened = isOpened,
      freshnessStatus = if (isOpened) InventoryFreshnessStatus.USE_SOON else InventoryFreshnessStatus.FRESH_LOOKING,
      source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
    )
    viewModelScope.launch {
      inventoryRepository.saveOrUpdateBatch(batch)
      _statusMessage.value = "Added new package/batch."
    }
  }

  fun toggleBatchOpened(batchId: String, isOpened: Boolean) {
    viewModelScope.launch {
      inventoryRepository.toggleBatchOpened(batchId, isOpened)
    }
  }

  fun moveBatchStorage(batchId: String, storageId: String, storageName: String) {
    viewModelScope.launch {
      inventoryRepository.moveBatchStorage(batchId, storageId, storageName)
      _statusMessage.value = "Moved package to $storageName."
    }
  }

  fun updateBatchFreshness(batch: InventoryPackageBatch, freshness: InventoryFreshnessStatus, expiryDaysText: String?) {
    val now = System.currentTimeMillis()
    val expMillis = expiryDaysText?.toIntOrNull()?.let { now + it * 86_400_000L } ?: batch.expiryDateMillis
    viewModelScope.launch {
      inventoryRepository.saveOrUpdateBatch(
        batch.copy(
          freshnessStatus = freshness,
          expiryDateMillis = expMillis,
          expiryDateSource = if (expiryDaysText?.toIntOrNull() != null) ExpiryDateSource.USER_ENTERED else batch.expiryDateSource,
        ),
      )
      _statusMessage.value = "Updated freshness status."
    }
  }

  fun markBatchPhysicallyInspected(
    batch: InventoryPackageBatch,
    observationTags: List<FreshnessObservationTag>,
    packageConditionNote: String,
  ) {
    val item = uiState.value.item ?: return
    val prefs = uiState.value.userPreferences
    viewModelScope.launch {
      if (foodSafetyRepository != null) {
        foodSafetyRepository.markBatchPhysicallyInspected(
          batchId = batch.id,
          itemId = item.id,
          itemName = item.displayName,
          workspaceId = item.workspaceId,
          actorName = prefs.preferredName,
          observationTags = observationTags,
          packageConditionNote = packageConditionNote.trim(),
        )
      } else {
        inventoryRepository.saveOrUpdateBatch(
          batch.copy(
            lastReviewedAtMillis = System.currentTimeMillis(),
            userObservationTags = observationTags.map { it.name },
            packageConditionNote = packageConditionNote.trim(),
          ),
        )
      }
      _statusMessage.value = "Logged physical inspection for ${batch.batchLabel.ifBlank { item.displayName }}."
    }
  }

  fun logWasteDisposal(
    batch: InventoryPackageBatch,
    reason: WasteReason,
    qtyText: String,
    lossText: String,
    notes: String,
  ) {
    val item = uiState.value.item ?: return
    val prefs = uiState.value.userPreferences
    viewModelScope.launch {
      if (foodSafetyRepository != null) {
        val res = foodSafetyRepository.recordConfirmedWasteDisposal(
          item = item,
          batchId = batch.id,
          itemName = item.displayName,
          category = item.category,
          reason = reason,
          disposedQuantity = qtyText.toDoubleOrNull() ?: batch.quantity,
          unit = batch.unit,
          estimatedFinancialLoss = lossText.toDoubleOrNull(),
          currencySymbol = prefs.currencySymbol,
          notes = notes,
          deductFromBatch = true,
          workspaceId = item.workspaceId,
          actorUserId = prefs.localUserId,
          actorName = prefs.preferredName,
        )
        _statusMessage.value = res.message
      } else {
        inventoryRepository.recordConsumptionOrAdjustment(
          itemId = item.id,
          batchId = batch.id,
          eventType = if (reason == WasteReason.USED_COMPLETELY) InventoryEventType.MANUAL_CONSUMPTION else InventoryEventType.SPOILAGE_DISCARD,
          quantityToDeduct = qtyText.toDoubleOrNull() ?: batch.quantity,
          note = "${reason.label}${if (notes.isNotBlank()) ": $notes" else ""}",
        )
        _statusMessage.value = "Recorded ${reason.label}."
      }
    }
  }

  fun requestAiStorageGuidance() {
    val gateway = aiGateway ?: return
    val item = uiState.value.item ?: return
    val prefs = uiState.value.userPreferences
    val firstBatch = item.activeBatches.firstOrNull()
    val storageName = uiState.value.storageLocations.firstOrNull { it.id == item.primaryStorageId }?.name ?: "Kitchen"
    viewModelScope.launch {
      _isLoadingAiAdvice.value = true
      val outcome = gateway.adviseStorageAndWaste(
        StorageAndWasteAdviceRequest(
          itemName = item.displayName,
          categoryLabel = item.category.label,
          storageLocationName = storageName,
          isOpened = firstBatch?.isOpened == true,
          daysUntilRecordedDate = firstBatch?.let { FreshnessIntelligence.daysUntilExpiry(it) },
          allergies = prefs.allergies,
          strictDietaryTags = prefs.strictDietaryTags,
        ),
      )
      _isLoadingAiAdvice.value = false
      when (outcome) {
        is AiResult.Success -> _aiAdvice.value = outcome.data
        is AiResult.Failure -> _statusMessage.value = outcome.failure.message
      }
    }
  }

  fun consumeFromBatch(batchId: String, qtyText: String, eventType: InventoryEventType) {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first().inventoryNotificationPreferences
      val evt = inventoryRepository.recordConsumptionOrAdjustment(
        itemId = itemId,
        batchId = batchId,
        eventType = eventType,
        quantityToDeduct = qtyText.toDoubleOrNull(),
        prefs = prefs,
      )
      if (evt != null) {
        _lastUndoableEvent.value = evt
        _statusMessage.value = "Recorded ${eventType.label}."
      }
    }
  }

  fun undoLastEvent() {
    val evt = _lastUndoableEvent.value ?: return
    viewModelScope.launch {
      if (inventoryRepository.undoInventoryEvent(evt.id)) {
        _lastUndoableEvent.value = null
        _statusMessage.value = "Undid last update."
      }
    }
  }

  fun markDisposal(batchId: String, marked: Boolean) {
    viewModelScope.launch {
      inventoryRepository.markBatchForDisposal(batchId, marked)
    }
  }

  fun attachImageUri(batch: InventoryPackageBatch, uriString: String) {
    viewModelScope.launch {
      inventoryRepository.saveOrUpdateBatch(batch.copy(imageUris = (batch.imageUris + uriString).distinct()))
      _statusMessage.value = "Attached package photo."
    }
  }

  fun dismissStatus() {
    _statusMessage.value = null
  }

  private data class DetailExtraState(
    val status: String?,
    val undoable: InventoryEventRecord?,
    val aiAdvice: StorageAndWasteAdviceResult?,
    val isLoadingAi: Boolean,
  )

  class Factory(
    private val itemId: String,
    private val inventoryRepository: InventoryRepository,
    private val recipeRepository: RecipeRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val foodSafetyRepository: FoodSafetyRepository? = null,
    private val aiGateway: AiGateway? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      InventoryItemDetailViewModel(
        itemId = itemId,
        inventoryRepository = inventoryRepository,
        recipeRepository = recipeRepository,
        userPreferencesRepository = userPreferencesRepository,
        foodSafetyRepository = foodSafetyRepository,
        aiGateway = aiGateway,
      ) as T
  }
}
