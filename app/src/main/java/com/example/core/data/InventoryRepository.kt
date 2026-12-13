package com.example.core.data

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.database.AutomationExecutionLogEntity
import com.example.core.database.InventoryAlertEntity
import com.example.core.database.InventoryAutomationRuleEntity
import com.example.core.database.InventoryBatchEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.InventoryEventEntity
import com.example.core.database.InventorySavedViewEntity
import com.example.core.database.InventoryV2Dao
import com.example.core.database.ProductIdentityEntity
import com.example.core.database.PurchaseRecordEntity
import com.example.core.database.StorageLocationEntity
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryAlertAndAutomationEngine
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.ProposedBatchDeduction
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.household.HouseholdSyncAndConflictEngine
import com.example.core.model.AutomationActionType
import com.example.core.model.AutomationExecutionLog
import com.example.core.model.AutomationTriggerType
import com.example.core.model.CollaborationConflict
import com.example.core.model.ConflictResourceType
import com.example.core.model.ExpiryDateSource
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.InventoryAlert
import com.example.core.model.InventoryAlertPriority
import com.example.core.model.InventoryAlertType
import com.example.core.model.InventoryAutomationRule
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFilterState
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.InventorySavedView
import com.example.core.model.InventorySortOption
import com.example.core.model.InventorySyncState
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.ProductIdentity
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.StorageLocation
import com.example.core.model.StorageLocationType
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class BulkOperationSummary(
  val operationLabel: String,
  val succeededIds: List<String>,
  val failedIds: List<String>,
  val previousSnapshots: Map<String, Pair<InventoryCategory, String>> = emptyMap(),
)

class InventoryRepository(
  private val dao: InventoryV2Dao,
  private val householdRepository: HouseholdRepository? = null,
) {
  private val moshi: Moshi = Moshi.Builder().build()
  private val stringListAdapter = moshi.adapter<List<String>>(
    Types.newParameterizedType(List::class.java, String::class.java),
  )
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )
  private val mapListAdapter = moshi.adapter<List<Map<String, Any?>>>(
    Types.newParameterizedType(
      List::class.java,
      Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    ),
  )

  val storageLocations: Flow<List<StorageLocation>> = dao.observeStorageLocations().map { list ->
    if (list.isEmpty()) defaultStorageLocations() else list.map { it.toDomain() }
  }

  val products: Flow<List<ProductIdentity>> = dao.observeProducts().map { list ->
    list.map { it.toDomain() }
  }

  val items: Flow<List<InventoryItem>> = combine(
    dao.observeEntries(),
    dao.observeBatches(),
  ) { entries, batches ->
    val groupedBatches = batches.groupBy { it.inventoryItemId }
    entries.map { entry ->
      val itemBatches = groupedBatches[entry.id].orEmpty().map { it.toDomain() }
      entry.toDomain(itemBatches)
    }
  }

  fun observeItemsForWorkspace(workspaceId: String?): Flow<List<InventoryItem>> =
    items.map { list ->
      list.filter { item ->
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(
          resourceWorkspaceId = item.workspaceId,
          isPrivatePersonal = false,
          activeWorkspaceId = workspaceId,
        )
      }
    }

  val events: Flow<List<InventoryEventRecord>> = dao.observeEvents().map { list ->
    list.map { it.toDomain() }
  }

  val purchaseRecords: Flow<List<PurchaseRecord>> = dao.observePurchaseRecords().map { list ->
    list.map { it.toDomain() }
  }

  val alerts: Flow<List<InventoryAlert>> = dao.observeAlerts().map { list ->
    list.map { it.toDomain() }
  }

  val automationRules: Flow<List<InventoryAutomationRule>> = dao.observeAutomationRules().map { list ->
    if (list.isEmpty()) InventoryAlertAndAutomationEngine.defaultRules() else list.map { it.toDomain() }
  }

  val automationLogs: Flow<List<AutomationExecutionLog>> = dao.observeAutomationLogs().map { list ->
    list.map { it.toDomain() }
  }

  val savedViews: Flow<List<InventorySavedView>> = dao.observeSavedViews().map { list ->
    list.map { it.toDomain() }
  }

  suspend fun ensureDefaultsInitialized() {
    if (dao.getStorageLocationsOnce().isEmpty()) {
      defaultStorageLocations().forEach { dao.upsertStorageLocation(it.toEntity()) }
    }
    if (dao.getAutomationRulesOnce().isEmpty()) {
      InventoryAlertAndAutomationEngine.defaultRules().forEach { dao.upsertAutomationRule(it.toEntity()) }
    }
  }

  suspend fun findPotentialDuplicate(displayName: String, workspaceId: String? = null): InventoryItem? {
    val key = IngredientIntelligenceEngine.canonicalKey(displayName)
    if (key.isBlank()) return null
    val entry = dao.getEntriesOnce().firstOrNull {
      it.canonicalKey == key && !it.isArchived && it.workspaceId == workspaceId
    } ?: return null
    val batches = dao.getBatchesForItem(entry.id).map { it.toDomain() }
    return entry.toDomain(batches)
  }

  suspend fun checkAndSaveStagedCandidates(
    candidates: List<StagedInventoryCandidate>,
    mergeUnderSameCanonicalItem: Boolean = true,
    workspaceId: String? = null,
    actorUserId: String? = null,
    actorName: String? = null,
  ): HouseholdOperationOutcome<List<String>> {
    if (workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY)
      if (!check.allowed) {
        return HouseholdOperationOutcome(false, emptyList(), check.reason)
      }
    }
    val ids = saveStagedCandidates(
      candidates = candidates,
      mergeUnderSameCanonicalItem = mergeUnderSameCanonicalItem,
      workspaceId = workspaceId,
      actorUserId = actorUserId,
      actorName = actorName,
    )
    return HouseholdOperationOutcome(true, ids, "Saved ${ids.size} item(s).")
  }

  suspend fun saveStagedCandidates(
    candidates: List<StagedInventoryCandidate>,
    mergeUnderSameCanonicalItem: Boolean = true,
    workspaceId: String? = null,
    actorUserId: String? = null,
    actorName: String? = null,
  ): List<String> {
    ensureDefaultsInitialized()
    val actorMember = if (workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY)
      if (!check.allowed) return emptyList()
      householdRepository.getCurrentMemberInHousehold(workspaceId, actorUserId)
    } else null
    val resolvedActorName = actorName ?: actorMember?.displayName
    val savedItemIds = mutableListOf<String>()
    val now = System.currentTimeMillis()

    for (cand in candidates.filter { it.isSelectedForSave && it.displayName.isNotBlank() }) {
      val key = cand.canonicalKey.ifBlank { IngredientIntelligenceEngine.canonicalKey(cand.displayName) }
      var productIdentityId: String? = null
      cand.productIdentity?.let { prod ->
        dao.upsertProduct(prod.toEntity())
        productIdentityId = prod.productId
      }

      val existingEntry = if (mergeUnderSameCanonicalItem) {
        dao.getEntriesOnce().firstOrNull { !it.isArchived && it.canonicalKey == key && it.workspaceId == workspaceId }
      } else null
      val itemId: String = if (existingEntry != null) {
        dao.upsertEntry(
          existingEntry.copy(
            lastModifiedByMemberId = actorMember?.id ?: existingEntry.lastModifiedByMemberId,
            lastModifiedByName = resolvedActorName ?: existingEntry.lastModifiedByName,
            syncState = if (workspaceId != null) InventorySyncState.PENDING_SYNC.name else existingEntry.syncState,
            version = existingEntry.version + 1L,
            updatedAtMillis = now,
          ),
        )
        existingEntry.id
      } else {
        val newId = "inv_${key}_${UUID.randomUUID().toString().take(8)}"
        dao.upsertEntry(
          InventoryEntryEntity(
            id = newId,
            canonicalKey = key,
            displayName = cand.displayName.trim().replaceFirstChar { it.uppercase() },
            category = cand.category.name,
            subCategory = cand.subCategory.trim(),
            customCategoryLabel = "",
            tagsJoined = "",
            minimumStockQuantity = null,
            minimumStockUnit = cand.unit,
            preferredRestockQuantity = null,
            preferredRestockUnit = cand.unit,
            notes = "",
            primaryStorageId = cand.storageLocationId,
            isArchived = false,
            syncState = if (workspaceId != null) InventorySyncState.PENDING_SYNC.name else InventorySyncState.LOCAL_ONLY.name,
            createdAtMillis = now,
            updatedAtMillis = now,
            workspaceId = workspaceId,
            lastModifiedByMemberId = actorMember?.id,
            lastModifiedByName = resolvedActorName,
            version = 1L,
          ),
        )
        newId
      }

      val batchId = "batch_${UUID.randomUUID().toString().take(10)}"
      val batchEntity = InventoryBatchEntity(
        id = batchId,
        inventoryItemId = itemId,
        productIdentityId = productIdentityId,
        productBrand = cand.productIdentity?.brand,
        productName = cand.productIdentity?.productName,
        barcode = cand.barcode,
        batchLabel = cand.batchLabel.ifBlank {
          if (cand.expiryDateMillis != null) "Batch ${batchId.takeLast(4)}" else ""
        },
        quantity = cand.quantity,
        unit = cand.unit,
        storageLocationId = cand.storageLocationId,
        purchaseDateMillis = cand.purchaseDateMillis,
        openingDateMillis = cand.openingDateMillis,
        expiryDateMillis = cand.expiryDateMillis,
        bestBeforeDateMillis = cand.bestBeforeDateMillis,
        expiryDateSource = cand.expiryDateSource.name,
        isOpened = cand.isOpened,
        freshnessStatus = cand.freshnessStatus.name,
        aiVisualObservationNote = cand.confidenceNote,
        storageGuidanceNote = cand.storageGuidanceNote,
        source = cand.source.name,
        verificationStatus = cand.verificationStatus.name,
        imageUrisJoined = "",
        isMarkedForDisposal = false,
        isArchived = false,
        createdAtMillis = now,
        updatedAtMillis = now,
        storageDateMillis = cand.storageDateMillis ?: now,
        useByDateMillis = cand.useByDateMillis,
        useByDateSource = cand.useByDateSource.name,
        bestBeforeDateSource = cand.bestBeforeDateSource.name,
        dateConfidenceName = when {
          cand.useByDateSource == ExpiryDateSource.PRINTED_LABEL || cand.expiryDateSource == ExpiryDateSource.PRINTED_LABEL -> "HIGH_PRINTED_VERIFIED"
          cand.useByDateSource == ExpiryDateSource.USER_ENTERED || cand.expiryDateSource == ExpiryDateSource.USER_ENTERED -> "USER_CONFIRMED"
          cand.useByDateSource == ExpiryDateSource.AI_EXTRACTED || cand.expiryDateSource == ExpiryDateSource.AI_EXTRACTED -> "AI_EXTRACTED_UNCONFIRMED"
          cand.estimatedFreshnessWindowDays != null || cand.expiryDateSource == ExpiryDateSource.ESTIMATED_GUIDANCE -> "ESTIMATED_GUIDANCE"
          else -> "MISSING_OR_UNCERTAIN"
        },
        packageConditionNote = cand.packageConditionNote,
        storageConditionNote = cand.storageConditionNote,
        estimatedFreshnessWindowDays = cand.estimatedFreshnessWindowDays,
        retainAttachedPhotos = cand.retainAttachedPhotos,
      )
      dao.upsertBatch(batchEntity)

      val actorTag = resolvedActorName?.let { " by $it" }.orEmpty()
      dao.upsertEvent(
        InventoryEventEntity(
          id = "evt_${UUID.randomUUID().toString().take(10)}",
          inventoryItemId = itemId,
          batchId = batchId,
          canonicalKey = key,
          itemDisplayName = cand.displayName,
          eventType = InventoryEventType.ADDED.name,
          quantityDelta = cand.quantity,
          unit = cand.unit,
          previousQuantity = 0.0,
          newQuantity = cand.quantity,
          note = "Added via ${cand.source.label}$actorTag",
          relatedRecipeId = null,
          relatedRecipeTitle = null,
          isUndone = false,
          createdAtMillis = now,
        ),
      )
      if (workspaceId != null && householdRepository != null) {
        householdRepository.logSharedActivity(
          householdId = workspaceId,
          category = HouseholdActivityCategory.INVENTORY,
          actorMemberId = actorMember?.id ?: "local",
          actorName = resolvedActorName ?: "Member",
          title = "Updated shared inventory",
          summary = "${resolvedActorName ?: "Member"} added ${cand.displayName} to shared kitchen stock.",
          targetResourceId = itemId,
          targetResourceType = "INVENTORY_ITEM",
        )
        householdRepository.enqueueOutboxOperation(
          householdId = workspaceId,
          operationKey = "inv_add_${itemId}_$batchId",
          resourceType = "INVENTORY_ITEM",
          resourceId = itemId,
          summary = "Add ${cand.displayName}",
        )
      }
      savedItemIds.add(itemId)
    }
    return savedItemIds
  }

  suspend fun updateSharedItemWithConflictCheck(
    itemId: String,
    expectedBaseVersion: Long,
    newNotes: String,
    newMinimumStockQuantity: Double?,
    actorUserId: String,
    simulatedRemoteEditorName: String = "Another Household Member",
  ): HouseholdOperationOutcome<InventoryItem> {
    val existing = dao.getEntryById(itemId)
      ?: return HouseholdOperationOutcome(false, message = "Inventory item not found.")
    val workspaceId = existing.workspaceId
    if (workspaceId != null && householdRepository != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY)
      if (!check.allowed) return HouseholdOperationOutcome(false, message = check.reason)

      val conflict = HouseholdSyncAndConflictEngine.detectConcurrentConflict(
        householdId = workspaceId,
        resourceType = ConflictResourceType.INVENTORY_ITEM,
        resourceId = existing.id,
        resourceTitle = existing.displayName,
        expectedBaseVersion = expectedBaseVersion,
        currentStoredVersion = existing.version,
        localSummary = "Min stock ${newMinimumStockQuantity ?: "unset"}, notes: ${newNotes.take(40)}",
        remoteSummary = "Min stock ${existing.minimumStockQuantity ?: "unset"}, notes: ${existing.notes.take(40)}",
        remoteEditorName = existing.lastModifiedByName ?: simulatedRemoteEditorName,
      )
      if (conflict != null) {
        dao.upsertEntry(existing.copy(syncState = InventorySyncState.CONFLICT.name))
        householdRepository.recordConflict(conflict)
        householdRepository.logSharedActivity(
          householdId = workspaceId,
          category = HouseholdActivityCategory.INVENTORY,
          actorMemberId = actorUserId,
          actorName = existing.lastModifiedByName ?: "Member",
          title = "Sync Conflict detected",
          summary = "Concurrent edit conflict on ${existing.displayName} (local v$expectedBaseVersion vs remote v${existing.version}).",
          targetResourceId = existing.id,
          targetResourceType = "CONFLICT",
        )
        return HouseholdOperationOutcome(
          success = false,
          message = "Concurrent edit conflict detected on ${existing.displayName}. Open Conflict Resolution to choose which change to keep.",
        )
      }
    }

    val actorMember = if (workspaceId != null && householdRepository != null) {
      householdRepository.getCurrentMemberInHousehold(workspaceId, actorUserId)
    } else null
    val updated = existing.copy(
      notes = newNotes.trim(),
      minimumStockQuantity = newMinimumStockQuantity,
      lastModifiedByMemberId = actorMember?.id ?: existing.lastModifiedByMemberId,
      lastModifiedByName = actorMember?.displayName ?: existing.lastModifiedByName,
      syncState = if (workspaceId != null) InventorySyncState.PENDING_SYNC.name else existing.syncState,
      version = existing.version + 1L,
      updatedAtMillis = System.currentTimeMillis(),
    )
    dao.upsertEntry(updated)
    val batches = dao.getBatchesForItem(itemId).map { it.toDomain() }
    return HouseholdOperationOutcome(true, updated.toDomain(batches), "Saved changes.")
  }

  suspend fun saveProductIdentity(product: ProductIdentity) {
    dao.upsertProduct(product.toEntity())
  }

  suspend fun findProductByBarcode(barcode: String): ProductIdentity? =
    dao.findProductByBarcode(barcode.trim())?.toDomain()

  suspend fun updateInventoryItemMetadata(
    itemId: String,
    displayName: String,
    category: InventoryCategory,
    subCategory: String,
    customCategoryLabel: String,
    tags: List<String>,
    minimumStockQuantity: Double?,
    minimumStockUnit: String,
    preferredRestockQuantity: Double?,
    preferredRestockUnit: String,
    notes: String,
    primaryStorageId: String,
  ) {
    val existing = dao.getEntryById(itemId) ?: return
    val cleanName = displayName.trim().ifBlank { existing.displayName }
    dao.upsertEntry(
      existing.copy(
        displayName = cleanName,
        canonicalKey = IngredientIntelligenceEngine.canonicalKey(cleanName),
        category = category.name,
        subCategory = subCategory.trim(),
        customCategoryLabel = customCategoryLabel.trim(),
        tagsJoined = tags.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(","),
        minimumStockQuantity = minimumStockQuantity,
        minimumStockUnit = minimumStockUnit.trim(),
        preferredRestockQuantity = preferredRestockQuantity,
        preferredRestockUnit = preferredRestockUnit.trim(),
        notes = notes.trim(),
        primaryStorageId = primaryStorageId,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun getBatchByIdOnce(batchId: String): InventoryPackageBatch? =
    dao.getBatchById(batchId)?.toDomain()

  suspend fun saveOrUpdateBatch(batch: InventoryPackageBatch) {
    val now = System.currentTimeMillis()
    dao.upsertBatch(batch.copy(updatedAtMillis = now).toEntity())
    dao.getEntryById(batch.inventoryItemId)?.let { entry ->
      dao.upsertEntry(entry.copy(updatedAtMillis = now))
    }
  }

  suspend fun toggleBatchOpened(batchId: String, isOpened: Boolean) {
    val batch = dao.getBatchById(batchId) ?: return
    val now = System.currentTimeMillis()
    val updated = batch.copy(
      isOpened = isOpened,
      openingDateMillis = if (isOpened && batch.openingDateMillis == null) now else batch.openingDateMillis,
      updatedAtMillis = now,
    )
    dao.upsertBatch(updated)
    if (isOpened) {
      val entry = dao.getEntryById(batch.inventoryItemId)
      dao.upsertEvent(
        InventoryEventEntity(
          id = "evt_${UUID.randomUUID().toString().take(10)}",
          inventoryItemId = batch.inventoryItemId,
          batchId = batch.id,
          canonicalKey = entry?.canonicalKey.orEmpty(),
          itemDisplayName = entry?.displayName ?: "Item",
          eventType = InventoryEventType.OPENED_PACKAGE.name,
          quantityDelta = null,
          unit = batch.unit,
          previousQuantity = batch.quantity,
          newQuantity = batch.quantity,
          note = "Marked package as opened",
          relatedRecipeId = null,
          relatedRecipeTitle = null,
          isUndone = false,
          createdAtMillis = now,
        ),
      )
    }
  }

  suspend fun moveBatchStorage(batchId: String, newStorageLocationId: String, storageName: String) {
    val batch = dao.getBatchById(batchId) ?: return
    val now = System.currentTimeMillis()
    dao.upsertBatch(batch.copy(storageLocationId = newStorageLocationId, updatedAtMillis = now))
    val entry = dao.getEntryById(batch.inventoryItemId)
    if (entry != null) {
      dao.upsertEntry(entry.copy(primaryStorageId = newStorageLocationId, updatedAtMillis = now))
      dao.upsertEvent(
        InventoryEventEntity(
          id = "evt_${UUID.randomUUID().toString().take(10)}",
          inventoryItemId = entry.id,
          batchId = batchId,
          canonicalKey = entry.canonicalKey,
          itemDisplayName = entry.displayName,
          eventType = InventoryEventType.MOVED_STORAGE.name,
          quantityDelta = null,
          unit = batch.unit,
          previousQuantity = batch.quantity,
          newQuantity = batch.quantity,
          note = "Moved to $storageName",
          relatedRecipeId = null,
          relatedRecipeTitle = null,
          isUndone = false,
          createdAtMillis = now,
        ),
      )
    }
  }

  suspend fun markBatchForDisposal(batchId: String, marked: Boolean) {
    val batch = dao.getBatchById(batchId) ?: return
    dao.upsertBatch(batch.copy(isMarkedForDisposal = marked, updatedAtMillis = System.currentTimeMillis()))
  }

  suspend fun recordConsumptionOrAdjustment(
    itemId: String,
    batchId: String?,
    eventType: InventoryEventType,
    quantityToDeduct: Double?,
    note: String = "",
    relatedRecipeId: String? = null,
    relatedRecipeTitle: String? = null,
    prefs: InventoryNotificationPreferences = InventoryNotificationPreferences(),
  ): InventoryEventRecord? {
    val entry = dao.getEntryById(itemId) ?: return null
    val targetBatch = if (batchId != null) {
      dao.getBatchById(batchId)
    } else {
      dao.getBatchesForItem(itemId).firstOrNull { !it.isArchived }
    } ?: return null

    val now = System.currentTimeMillis()
    val prevQty = targetBatch.quantity
    val deducted = quantityToDeduct?.coerceAtLeast(0.0)
    val newQty = if (prevQty != null && deducted != null) {
      (prevQty - deducted).coerceAtLeast(0.0)
    } else if (eventType == InventoryEventType.SPOILAGE_DISCARD && deducted == null) {
      0.0
    } else {
      prevQty
    }
    val archivedByConsume = (newQty != null && newQty <= 0.0) ||
      (eventType == InventoryEventType.SPOILAGE_DISCARD && deducted == null)

    dao.upsertBatch(
      targetBatch.copy(
        quantity = newQty,
        isArchived = archivedByConsume,
        freshnessStatus = if (eventType == InventoryEventType.SPOILAGE_DISCARD) {
          InventoryFreshnessStatus.POSSIBLE_SPOILAGE.name
        } else targetBatch.freshnessStatus,
        updatedAtMillis = now,
      ),
    )
    dao.upsertEntry(entry.copy(updatedAtMillis = now))

    val eventEntity = InventoryEventEntity(
      id = "evt_${UUID.randomUUID().toString().take(10)}",
      inventoryItemId = itemId,
      batchId = targetBatch.id,
      canonicalKey = entry.canonicalKey,
      itemDisplayName = entry.displayName,
      eventType = eventType.name,
      quantityDelta = deducted?.let { -it },
      unit = targetBatch.unit,
      previousQuantity = prevQty,
      newQuantity = newQty,
      note = note.ifBlank { eventType.label },
      relatedRecipeId = relatedRecipeId,
      relatedRecipeTitle = relatedRecipeTitle,
      isUndone = false,
      createdAtMillis = now,
    )
    dao.upsertEvent(eventEntity)

    refreshAlertsAndRunLowRiskAutomation(prefs)
    return eventEntity.toDomain()
  }

  suspend fun undoInventoryEvent(eventId: String): Boolean {
    val event = dao.getEventById(eventId) ?: return false
    if (event.isUndone) return false
    val batchId = event.batchId ?: return false
    val batch = dao.getBatchById(batchId) ?: return false
    val now = System.currentTimeMillis()

    dao.upsertBatch(
      batch.copy(
        quantity = event.previousQuantity,
        isArchived = false,
        updatedAtMillis = now,
      ),
    )
    dao.upsertEvent(event.copy(isUndone = true))
    dao.upsertEvent(
      InventoryEventEntity(
        id = "evt_${UUID.randomUUID().toString().take(10)}",
        inventoryItemId = event.inventoryItemId,
        batchId = batchId,
        canonicalKey = event.canonicalKey,
        itemDisplayName = event.itemDisplayName,
        eventType = InventoryEventType.UNDO_REVERT.name,
        quantityDelta = event.quantityDelta?.let { -it },
        unit = event.unit,
        previousQuantity = event.newQuantity,
        newQuantity = event.previousQuantity,
        note = "Undid: ${event.note}",
        relatedRecipeId = event.relatedRecipeId,
        relatedRecipeTitle = event.relatedRecipeTitle,
        isUndone = false,
        createdAtMillis = now,
      ),
    )
    return true
  }

  suspend fun applyPostCookDeductions(
    recipeId: String,
    recipeTitle: String,
    deductions: List<ProposedBatchDeduction>,
  ): Int {
    var count = 0
    for (ded in deductions.filter { it.isSelected && it.suggestedDeductQuantity != null && it.suggestedDeductQuantity > 0.0 }) {
      val evt = recordConsumptionOrAdjustment(
        itemId = ded.inventoryItemId,
        batchId = ded.batchId,
        eventType = InventoryEventType.RECIPE_COOKING,
        quantityToDeduct = ded.suggestedDeductQuantity,
        note = "Cooked $recipeTitle",
        relatedRecipeId = recipeId,
        relatedRecipeTitle = recipeTitle,
      )
      if (evt != null) count++
    }
    if (count > 0) {
      logAutomationExecution(
        ruleId = "rule_recipe_deduct_confirm",
        ruleName = "Post-Cook Deduction Review",
        summary = "User confirmed $count stock deduction(s) for $recipeTitle.",
        wasAutoExecuted = false,
        requiredConfirmation = true,
      )
    }
    return count
  }

  suspend fun confirmPurchaseReceiving(
    storeName: String,
    purchaseDateMillis: Long,
    currencySymbol: String,
    source: InventoryInputSource,
    lineItems: List<PurchaseLineItem>,
    notes: String = "",
  ): Int {
    val recordId = "pur_${UUID.randomUUID().toString().take(10)}"
    val totalPaid = lineItems.filter { it.isConfirmedReceived }.mapNotNull { it.unitPrice }.takeIf { it.isNotEmpty() }?.sum()
    val record = PurchaseRecord(
      id = recordId,
      storeName = storeName.ifBlank { "Local Store" },
      purchaseDateMillis = purchaseDateMillis,
      currencySymbol = currencySymbol,
      totalPaid = totalPaid,
      source = source,
      lineItems = lineItems,
      notes = notes,
    )
    dao.upsertPurchaseRecord(record.toEntity())

    // Only add items explicitly confirmed as received! Never mark unconfirmed items as received.
    val confirmedCandidates = lineItems.filter { it.isConfirmedReceived }.mapIndexed { idx, line ->
      StagedInventoryCandidate(
        tempId = "rcv_${recordId}_$idx",
        displayName = line.displayName,
        canonicalKey = line.canonicalKey,
        category = line.category,
        quantity = line.receivedQuantity ?: line.expectedQuantity,
        unit = line.unit,
        storageLocationId = line.storageLocationId,
        purchaseDateMillis = purchaseDateMillis,
        expiryDateMillis = line.expiryDateMillis,
        expiryDateSource = if (line.expiryDateMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
        batchLabel = line.batchLabel,
        barcode = line.barcode,
        source = source,
        verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        requiresConfirmation = false,
      )
    }
    return saveStagedCandidates(confirmedCandidates).size
  }

  // --- Storage Locations ---

  suspend fun addOrUpdateStorageLocation(
    name: String,
    type: StorageLocationType,
    parentLocationId: String? = null,
    userCapacityNote: String = "",
    userCapacityMaxItems: Int? = null,
    existingId: String? = null,
  ) {
    val clean = name.trim()
    if (clean.isBlank()) return
    val id = existingId ?: "loc_${UUID.randomUUID().toString().take(8)}"
    dao.upsertStorageLocation(
      StorageLocationEntity(
        id = id,
        name = clean,
        type = type.name,
        parentLocationId = parentLocationId,
        userCapacityNote = userCapacityNote.trim(),
        userCapacityMaxItems = userCapacityMaxItems?.takeIf { it > 0 },
        isDefault = existingId in listOf("loc_fridge", "loc_freezer", "loc_pantry"),
        createdAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun deleteCustomStorageLocation(locationId: String, fallbackStorageId: String = "loc_pantry") {
    val entries = dao.getEntriesOnce()
    for (entry in entries) {
      val batches = dao.getBatchesForItem(entry.id)
      batches.filter { it.storageLocationId == locationId }.forEach { b ->
        dao.upsertBatch(b.copy(storageLocationId = fallbackStorageId))
      }
      if (entry.primaryStorageId == locationId) {
        dao.upsertEntry(entry.copy(primaryStorageId = fallbackStorageId))
      }
    }
    dao.deleteCustomStorageLocation(locationId)
  }

  // --- Bulk Management ---

  suspend fun bulkUpdateCategory(itemIds: Set<String>, newCategory: InventoryCategory): BulkOperationSummary {
    val prev = mutableMapOf<String, Pair<InventoryCategory, String>>()
    val ok = mutableListOf<String>()
    val fail = mutableListOf<String>()
    val now = System.currentTimeMillis()
    for (id in itemIds) {
      val entry = dao.getEntryById(id)
      if (entry == null) {
        fail.add(id)
        continue
      }
      val oldCat = runCatching { InventoryCategory.valueOf(entry.category) }.getOrDefault(InventoryCategory.OTHER)
      prev[id] = oldCat to entry.primaryStorageId
      dao.upsertEntry(entry.copy(category = newCategory.name, updatedAtMillis = now))
      ok.add(id)
    }
    return BulkOperationSummary("Change Category -> ${newCategory.label}", ok, fail, prev)
  }

  suspend fun bulkMoveStorage(itemIds: Set<String>, targetStorageId: String): BulkOperationSummary {
    val prev = mutableMapOf<String, Pair<InventoryCategory, String>>()
    val ok = mutableListOf<String>()
    val fail = mutableListOf<String>()
    val now = System.currentTimeMillis()
    for (id in itemIds) {
      val entry = dao.getEntryById(id)
      if (entry == null) {
        fail.add(id)
        continue
      }
      val oldCat = runCatching { InventoryCategory.valueOf(entry.category) }.getOrDefault(InventoryCategory.OTHER)
      prev[id] = oldCat to entry.primaryStorageId
      dao.upsertEntry(entry.copy(primaryStorageId = targetStorageId, updatedAtMillis = now))
      dao.getBatchesForItem(id).forEach { b ->
        dao.upsertBatch(b.copy(storageLocationId = targetStorageId, updatedAtMillis = now))
      }
      ok.add(id)
    }
    return BulkOperationSummary("Move Storage", ok, fail, prev)
  }

  suspend fun bulkSetArchived(itemIds: Set<String>, archived: Boolean): BulkOperationSummary {
    val ok = mutableListOf<String>()
    val fail = mutableListOf<String>()
    val now = System.currentTimeMillis()
    for (id in itemIds) {
      val entry = dao.getEntryById(id)
      if (entry == null) {
        fail.add(id)
        continue
      }
      dao.upsertEntry(entry.copy(isArchived = archived, updatedAtMillis = now))
      dao.getBatchesForItem(id).forEach { b ->
        dao.upsertBatch(b.copy(isArchived = archived, updatedAtMillis = now))
      }
      ok.add(id)
    }
    return BulkOperationSummary(if (archived) "Archive" else "Restore", ok, fail)
  }

  suspend fun bulkDelete(itemIds: Set<String>): BulkOperationSummary {
    val ok = mutableListOf<String>()
    val fail = mutableListOf<String>()
    for (id in itemIds) {
      val entry = dao.getEntryById(id)
      if (entry == null) {
        fail.add(id)
        continue
      }
      dao.deleteBatchesForItem(id)
      dao.deleteEntry(id)
      ok.add(id)
    }
    return BulkOperationSummary("Delete Items", ok, fail)
  }

  suspend fun undoBulkCategoryAndStorage(summary: BulkOperationSummary) {
    val now = System.currentTimeMillis()
    for ((id, oldPair) in summary.previousSnapshots) {
      val entry = dao.getEntryById(id) ?: continue
      dao.upsertEntry(
        entry.copy(
          category = oldPair.first.name,
          primaryStorageId = oldPair.second,
          updatedAtMillis = now,
        ),
      )
      dao.getBatchesForItem(id).forEach { b ->
        dao.upsertBatch(b.copy(storageLocationId = oldPair.second, updatedAtMillis = now))
      }
    }
  }

  // --- Saved Filter Views ---

  suspend fun saveCustomView(name: String, filter: InventoryFilterState) {
    val clean = name.trim()
    if (clean.isBlank()) return
    val map = mapOf(
      "searchQuery" to filter.searchQuery,
      "category" to filter.category?.name,
      "storageLocationId" to filter.storageLocationId,
      "freshnessStatus" to filter.freshnessStatus?.name,
      "lowStockOnly" to filter.lowStockOnly,
      "openedOnly" to filter.openedOnly,
      "batchCodeQuery" to filter.batchCodeQuery,
      "purchasedWithinDays" to filter.purchasedWithinDays,
      "includeArchived" to filter.includeArchived,
      "sortOption" to filter.sortOption.name,
    )
    dao.upsertSavedView(
      InventorySavedViewEntity(
        id = "view_${UUID.randomUUID().toString().take(8)}",
        name = clean,
        filterJson = mapAdapter.toJson(map),
      ),
    )
  }

  suspend fun deleteSavedView(id: String) {
    dao.deleteSavedView(id)
  }

  // --- Alerts & Automation ---

  suspend fun refreshAlertsAndRunLowRiskAutomation(
    prefs: InventoryNotificationPreferences = InventoryNotificationPreferences(),
  ) {
    ensureDefaultsInitialized()
    val allItems = items.first()
    val existingAlerts = alerts.first()
    val locs = storageLocations.first()
    val nextAlerts = InventoryAlertAndAutomationEngine.evaluateAlerts(
      inventory = allItems,
      existingAlerts = existingAlerts,
      prefs = prefs,
      storageLocations = locs,
    )
    nextAlerts.forEach { dao.upsertAlert(it.toEntity()) }

    val rules = automationRules.first()
    val expiryRule = rules.firstOrNull { it.triggerType == AutomationTriggerType.EXPIRY_APPROACHING }
    if (expiryRule != null && expiryRule.autoRunEnabled && !expiryRule.isPaused) {
      val urgentCount = nextAlerts.count { it.type == InventoryAlertType.EXPIRY_APPROACHING }
      if (urgentCount > 0) {
        logAutomationExecution(
          ruleId = expiryRule.id,
          ruleName = expiryRule.name,
          summary = "Generated/refreshed $urgentCount expiry reminder(s).",
          wasAutoExecuted = true,
          requiredConfirmation = false,
        )
      }
    }
  }

  suspend fun snoozeAlert(alertId: String, durationMillis: Long = 86_400_000L) {
    val all = dao.observeAlerts().first()
    val target = all.firstOrNull { it.id == alertId } ?: return
    dao.upsertAlert(target.copy(snoozedUntilMillis = System.currentTimeMillis() + durationMillis))
  }

  suspend fun dismissAlert(alertId: String) {
    val all = dao.observeAlerts().first()
    val target = all.firstOrNull { it.id == alertId } ?: return
    dao.upsertAlert(target.copy(isDismissed = true))
  }

  suspend fun markAlertReviewed(alertId: String) {
    val all = dao.observeAlerts().first()
    val target = all.firstOrNull { it.id == alertId } ?: return
    val now = System.currentTimeMillis()
    dao.upsertAlert(target.copy(lastReviewedAtMillis = now, isDismissed = true))
    target.batchId?.let { batchId ->
      dao.getBatchById(batchId)?.let { batch ->
        dao.upsertBatch(batch.copy(lastReviewedAtMillis = now, updatedAtMillis = now))
      }
    }
  }

  suspend fun updateAutomationRule(rule: InventoryAutomationRule) {
    dao.upsertAutomationRule(rule.toEntity())
  }

  private suspend fun logAutomationExecution(
    ruleId: String,
    ruleName: String,
    summary: String,
    wasAutoExecuted: Boolean,
    requiredConfirmation: Boolean,
  ) {
    dao.insertAutomationLog(
      AutomationExecutionLogEntity(
        id = "alog_${UUID.randomUUID().toString().take(8)}",
        ruleId = ruleId,
        ruleName = ruleName,
        summary = summary,
        wasAutoExecuted = wasAutoExecuted,
        requiredConfirmation = requiredConfirmation,
        executedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  // --- Backup Export / Restore / Guest Deletion ---

  suspend fun exportInventoryJson(): String {
    val allItems = items.first()
    val payload = mapOf(
      "schemaVersion" to 3,
      "exportedAtMillis" to System.currentTimeMillis(),
      "items" to allItems.map { item ->
        mapOf(
          "displayName" to item.displayName,
          "canonicalKey" to item.canonicalKey,
          "category" to item.category.name,
          "subCategory" to item.subCategory,
          "primaryStorageId" to item.primaryStorageId,
          "minimumStockQuantity" to item.minimumStockQuantity,
          "minimumStockUnit" to item.minimumStockUnit,
          "notes" to item.notes,
          "batches" to item.batches.map { b ->
            mapOf(
              "batchLabel" to b.batchLabel,
              "quantity" to b.quantity,
              "unit" to b.unit,
              "storageLocationId" to b.storageLocationId,
              "purchaseDateMillis" to b.purchaseDateMillis,
              "expiryDateMillis" to b.expiryDateMillis,
              "expiryDateSource" to b.expiryDateSource.name,
              "isOpened" to b.isOpened,
              "freshnessStatus" to b.freshnessStatus.name,
            )
          },
        )
      },
    )
    return mapAdapter.toJson(payload)
  }

  suspend fun importInventoryJson(rawJson: String): Int {
    val parsed = runCatching { mapAdapter.fromJson(rawJson.trim()) }.getOrNull() ?: return 0
    val rawItems = parsed["items"] as? List<*> ?: return 0
    val staged = mutableListOf<StagedInventoryCandidate>()
    rawItems.forEachIndexed { idx, entry ->
      val m = entry as? Map<*, *> ?: return@forEachIndexed
      val name = (m["displayName"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
      val cat = runCatching { InventoryCategory.valueOf((m["category"] as? String).orEmpty()) }
        .getOrDefault(InventoryCategory.OTHER)
      val batches = m["batches"] as? List<*>
      if (batches.isNullOrEmpty()) {
        staged.add(
          StagedInventoryCandidate(
            tempId = "imp_$idx",
            displayName = name,
            canonicalKey = (m["canonicalKey"] as? String)?.ifBlank { null } ?: IngredientIntelligenceEngine.canonicalKey(name),
            category = cat,
            subCategory = (m["subCategory"] as? String).orEmpty(),
            quantity = null,
            storageLocationId = (m["primaryStorageId"] as? String) ?: "loc_pantry",
            source = InventoryInputSource.BULK_ENTRY,
            verificationStatus = InventoryVerificationStatus.PARTIALLY_VERIFIED,
            requiresConfirmation = false,
          ),
        )
      } else {
        batches.forEachIndexed { bIdx, bRaw ->
          val bm = bRaw as? Map<*, *> ?: return@forEachIndexed
          staged.add(
            StagedInventoryCandidate(
              tempId = "imp_${idx}_$bIdx",
              displayName = name,
              canonicalKey = (m["canonicalKey"] as? String)?.ifBlank { null } ?: IngredientIntelligenceEngine.canonicalKey(name),
              category = cat,
              subCategory = (m["subCategory"] as? String).orEmpty(),
              quantity = (bm["quantity"] as? Number)?.toDouble(),
              unit = (bm["unit"] as? String).orEmpty(),
              storageLocationId = (bm["storageLocationId"] as? String) ?: "loc_pantry",
              purchaseDateMillis = (bm["purchaseDateMillis"] as? Number)?.toLong(),
              expiryDateMillis = (bm["expiryDateMillis"] as? Number)?.toLong(),
              expiryDateSource = runCatching { ExpiryDateSource.valueOf((bm["expiryDateSource"] as? String).orEmpty()) }
                .getOrDefault(ExpiryDateSource.NONE_PROVIDED),
              isOpened = (bm["isOpened"] as? Boolean) ?: false,
              freshnessStatus = runCatching { InventoryFreshnessStatus.valueOf((bm["freshnessStatus"] as? String).orEmpty()) }
                .getOrDefault(InventoryFreshnessStatus.UNABLE_TO_ASSESS),
              batchLabel = (bm["batchLabel"] as? String).orEmpty(),
              source = InventoryInputSource.BULK_ENTRY,
              verificationStatus = InventoryVerificationStatus.PARTIALLY_VERIFIED,
              requiresConfirmation = false,
            ),
          )
        }
      }
    }
    return saveStagedCandidates(staged).size
  }

  suspend fun clearAllInventoryData() {
    dao.clearAllBatches()
    dao.clearAllEntries()
    dao.clearAllEvents()
    dao.clearAllPurchases()
    dao.clearAllAlerts()
  }

  // --- Mappers ---

  private fun defaultStorageLocations(): List<StorageLocation> = listOf(
    StorageLocation("loc_fridge", "Refrigerator", StorageLocationType.REFRIGERATOR, isDefault = true),
    StorageLocation("loc_freezer", "Freezer", StorageLocationType.FREEZER, isDefault = true),
    StorageLocation("loc_pantry", "Pantry", StorageLocationType.PANTRY, isDefault = true),
  )

  private fun StorageLocationEntity.toDomain() = StorageLocation(
    id = id,
    name = name,
    type = runCatching { StorageLocationType.valueOf(type) }.getOrDefault(StorageLocationType.OTHER),
    parentLocationId = parentLocationId,
    userCapacityNote = userCapacityNote,
    userCapacityMaxItems = userCapacityMaxItems,
    isDefault = isDefault,
    createdAtMillis = createdAtMillis,
  )

  private fun StorageLocation.toEntity() = StorageLocationEntity(
    id = id,
    name = name,
    type = type.name,
    parentLocationId = parentLocationId,
    userCapacityNote = userCapacityNote,
    userCapacityMaxItems = userCapacityMaxItems,
    isDefault = isDefault,
    createdAtMillis = createdAtMillis,
  )

  private fun ProductIdentityEntity.toDomain() = ProductIdentity(
    productId = productId,
    barcode = barcode,
    brand = brand,
    productName = productName,
    packageSizeLabel = packageSizeLabel,
    ingredientsList = runCatching { stringListAdapter.fromJson(ingredientsJson) }.getOrNull().orEmpty(),
    allergenTags = runCatching { stringListAdapter.fromJson(allergenTagsJson) }.getOrNull().orEmpty(),
    nutritionSummary = nutritionSummary,
    imageUrl = imageUrl,
    regionCode = regionCode,
    dataSource = dataSource,
    verificationStatus = runCatching { InventoryVerificationStatus.valueOf(verificationStatus) }
      .getOrDefault(InventoryVerificationStatus.PARTIALLY_VERIFIED),
  )

  private fun ProductIdentity.toEntity() = ProductIdentityEntity(
    productId = productId,
    barcode = barcode,
    brand = brand,
    productName = productName,
    packageSizeLabel = packageSizeLabel,
    ingredientsJson = stringListAdapter.toJson(ingredientsList),
    allergenTagsJson = stringListAdapter.toJson(allergenTags),
    nutritionSummary = nutritionSummary,
    imageUrl = imageUrl,
    regionCode = regionCode,
    dataSource = dataSource,
    verificationStatus = verificationStatus.name,
  )

  private fun InventoryEntryEntity.toDomain(batches: List<InventoryPackageBatch>) = InventoryItem(
    id = id,
    canonicalKey = canonicalKey,
    displayName = displayName,
    category = runCatching { InventoryCategory.valueOf(category) }.getOrDefault(InventoryCategory.OTHER),
    subCategory = subCategory,
    customCategoryLabel = customCategoryLabel,
    tags = tagsJoined.split(",").map { it.trim() }.filter { it.isNotBlank() },
    minimumStockQuantity = minimumStockQuantity,
    minimumStockUnit = minimumStockUnit,
    preferredRestockQuantity = preferredRestockQuantity,
    preferredRestockUnit = preferredRestockUnit,
    notes = notes,
    primaryStorageId = primaryStorageId,
    batches = batches,
    isArchived = isArchived,
    syncState = runCatching { InventorySyncState.valueOf(syncState) }.getOrDefault(InventorySyncState.LOCAL_ONLY),
    workspaceId = workspaceId,
    lastModifiedByMemberId = lastModifiedByMemberId,
    lastModifiedByName = lastModifiedByName,
    version = version,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun InventoryBatchEntity.toDomain() = InventoryPackageBatch(
    id = id,
    inventoryItemId = inventoryItemId,
    productIdentityId = productIdentityId,
    productBrand = productBrand,
    productName = productName,
    barcode = barcode,
    batchLabel = batchLabel,
    quantity = quantity,
    unit = unit,
    storageLocationId = storageLocationId,
    purchaseDateMillis = purchaseDateMillis,
    openingDateMillis = openingDateMillis,
    expiryDateMillis = expiryDateMillis,
    bestBeforeDateMillis = bestBeforeDateMillis,
    expiryDateSource = runCatching { ExpiryDateSource.valueOf(expiryDateSource) }.getOrDefault(ExpiryDateSource.NONE_PROVIDED),
    isOpened = isOpened,
    freshnessStatus = runCatching { InventoryFreshnessStatus.valueOf(freshnessStatus) }
      .getOrDefault(InventoryFreshnessStatus.UNABLE_TO_ASSESS),
    aiVisualObservationNote = aiVisualObservationNote,
    storageGuidanceNote = storageGuidanceNote,
    source = runCatching { InventoryInputSource.valueOf(source) }.getOrDefault(InventoryInputSource.MANUAL_ENTRY),
    verificationStatus = runCatching { InventoryVerificationStatus.valueOf(verificationStatus) }
      .getOrDefault(InventoryVerificationStatus.USER_CONFIRMED),
    imageUris = imageUrisJoined.split("|").filter { it.isNotBlank() },
    isMarkedForDisposal = isMarkedForDisposal,
    isArchived = isArchived,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    storageDateMillis = storageDateMillis,
    useByDateMillis = useByDateMillis,
    useByDateSource = runCatching { ExpiryDateSource.valueOf(useByDateSource) }.getOrDefault(ExpiryDateSource.NONE_PROVIDED),
    bestBeforeDateSource = runCatching { ExpiryDateSource.valueOf(bestBeforeDateSource) }.getOrDefault(ExpiryDateSource.NONE_PROVIDED),
    dateConfidenceName = dateConfidenceName,
    packageConditionNote = packageConditionNote,
    storageConditionNote = storageConditionNote,
    userObservationTags = userObservationTagsJoined.split("|").filter { it.isNotBlank() },
    lastReviewedAtMillis = lastReviewedAtMillis,
    estimatedFreshnessWindowDays = estimatedFreshnessWindowDays,
    retainAttachedPhotos = retainAttachedPhotos,
  )

  private fun InventoryPackageBatch.toEntity() = InventoryBatchEntity(
    id = id,
    inventoryItemId = inventoryItemId,
    productIdentityId = productIdentityId,
    productBrand = productBrand,
    productName = productName,
    barcode = barcode,
    batchLabel = batchLabel,
    quantity = quantity,
    unit = unit,
    storageLocationId = storageLocationId,
    purchaseDateMillis = purchaseDateMillis,
    openingDateMillis = openingDateMillis,
    expiryDateMillis = expiryDateMillis,
    bestBeforeDateMillis = bestBeforeDateMillis,
    expiryDateSource = expiryDateSource.name,
    isOpened = isOpened,
    freshnessStatus = freshnessStatus.name,
    aiVisualObservationNote = aiVisualObservationNote,
    storageGuidanceNote = storageGuidanceNote,
    source = source.name,
    verificationStatus = verificationStatus.name,
    imageUrisJoined = imageUris.joinToString("|"),
    isMarkedForDisposal = isMarkedForDisposal,
    isArchived = isArchived,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    storageDateMillis = storageDateMillis,
    useByDateMillis = useByDateMillis,
    useByDateSource = useByDateSource.name,
    bestBeforeDateSource = bestBeforeDateSource.name,
    dateConfidenceName = dateConfidenceName,
    packageConditionNote = packageConditionNote,
    storageConditionNote = storageConditionNote,
    userObservationTagsJoined = userObservationTags.joinToString("|"),
    lastReviewedAtMillis = lastReviewedAtMillis,
    estimatedFreshnessWindowDays = estimatedFreshnessWindowDays,
    retainAttachedPhotos = retainAttachedPhotos,
  )

  private fun InventoryEventEntity.toDomain() = InventoryEventRecord(
    id = id,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    canonicalKey = canonicalKey,
    itemDisplayName = itemDisplayName,
    eventType = runCatching { InventoryEventType.valueOf(eventType) }.getOrDefault(InventoryEventType.ADJUSTMENT),
    quantityDelta = quantityDelta,
    unit = unit,
    previousQuantity = previousQuantity,
    newQuantity = newQuantity,
    note = note,
    relatedRecipeId = relatedRecipeId,
    relatedRecipeTitle = relatedRecipeTitle,
    isUndone = isUndone,
    createdAtMillis = createdAtMillis,
  )

  private fun PurchaseRecord.toEntity(): PurchaseRecordEntity {
    val lines = lineItems.map { li ->
      mapOf(
        "id" to li.id,
        "canonicalKey" to li.canonicalKey,
        "displayName" to li.displayName,
        "category" to li.category.name,
        "expectedQuantity" to li.expectedQuantity,
        "receivedQuantity" to li.receivedQuantity,
        "unit" to li.unit,
        "unitPrice" to li.unitPrice,
        "batchLabel" to li.batchLabel,
        "barcode" to li.barcode,
        "expiryDateMillis" to li.expiryDateMillis,
        "storageLocationId" to li.storageLocationId,
        "isConfirmedReceived" to li.isConfirmedReceived,
        "discrepancyNote" to li.discrepancyNote,
      )
    }
    return PurchaseRecordEntity(
      id = id,
      storeName = storeName,
      purchaseDateMillis = purchaseDateMillis,
      currencySymbol = currencySymbol,
      totalPaid = totalPaid,
      source = source.name,
      lineItemsJson = mapListAdapter.toJson(lines),
      notes = notes,
      createdAtMillis = createdAtMillis,
    )
  }

  private fun PurchaseRecordEntity.toDomain(): PurchaseRecord {
    val parsedLines = runCatching { mapListAdapter.fromJson(lineItemsJson) }.getOrNull().orEmpty().mapIndexed { idx, m ->
      PurchaseLineItem(
        id = (m["id"] as? String) ?: "line_$idx",
        canonicalKey = (m["canonicalKey"] as? String).orEmpty(),
        displayName = (m["displayName"] as? String).orEmpty(),
        category = runCatching { InventoryCategory.valueOf((m["category"] as? String).orEmpty()) }
          .getOrDefault(InventoryCategory.OTHER),
        expectedQuantity = (m["expectedQuantity"] as? Number)?.toDouble(),
        receivedQuantity = (m["receivedQuantity"] as? Number)?.toDouble(),
        unit = (m["unit"] as? String).orEmpty(),
        unitPrice = (m["unitPrice"] as? Number)?.toDouble(),
        batchLabel = (m["batchLabel"] as? String).orEmpty(),
        barcode = m["barcode"] as? String,
        expiryDateMillis = (m["expiryDateMillis"] as? Number)?.toLong(),
        storageLocationId = (m["storageLocationId"] as? String) ?: "loc_pantry",
        isConfirmedReceived = (m["isConfirmedReceived"] as? Boolean) ?: false,
        discrepancyNote = m["discrepancyNote"] as? String,
      )
    }
    return PurchaseRecord(
      id = id,
      storeName = storeName,
      purchaseDateMillis = purchaseDateMillis,
      currencySymbol = currencySymbol,
      totalPaid = totalPaid,
      source = runCatching { InventoryInputSource.valueOf(source) }.getOrDefault(InventoryInputSource.MANUAL_ENTRY),
      lineItems = parsedLines,
      notes = notes,
      createdAtMillis = createdAtMillis,
    )
  }

  private fun InventoryAlertEntity.toDomain() = InventoryAlert(
    id = id,
    dedupKey = dedupKey,
    type = runCatching { InventoryAlertType.valueOf(type) }.getOrDefault(InventoryAlertType.LOW_STOCK),
    priority = runCatching { InventoryAlertPriority.valueOf(priority) }.getOrDefault(InventoryAlertPriority.MEDIUM),
    title = title,
    message = message,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    snoozedUntilMillis = snoozedUntilMillis,
    isDismissed = isDismissed,
    createdAtMillis = createdAtMillis,
    workspaceId = workspaceId,
    lastReviewedAtMillis = lastReviewedAtMillis,
  )

  private fun InventoryAlert.toEntity() = InventoryAlertEntity(
    id = id,
    dedupKey = dedupKey,
    type = type.name,
    priority = priority.name,
    title = title,
    message = message,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    snoozedUntilMillis = snoozedUntilMillis,
    isDismissed = isDismissed,
    createdAtMillis = createdAtMillis,
    workspaceId = workspaceId,
    lastReviewedAtMillis = lastReviewedAtMillis,
  )

  private fun InventoryAutomationRuleEntity.toDomain() = InventoryAutomationRule(
    id = id,
    name = name,
    triggerType = runCatching { AutomationTriggerType.valueOf(triggerType) }.getOrDefault(AutomationTriggerType.LOW_STOCK),
    actionType = runCatching { AutomationActionType.valueOf(actionType) }.getOrDefault(AutomationActionType.CREATE_REMINDER),
    autoRunEnabled = autoRunEnabled,
    isPaused = isPaused,
    thresholdDaysOrPercent = thresholdDaysOrPercent,
  )

  private fun InventoryAutomationRule.toEntity() = InventoryAutomationRuleEntity(
    id = id,
    name = name,
    triggerType = triggerType.name,
    actionType = actionType.name,
    autoRunEnabled = autoRunEnabled,
    isPaused = isPaused,
    thresholdDaysOrPercent = thresholdDaysOrPercent,
  )

  private fun AutomationExecutionLogEntity.toDomain() = AutomationExecutionLog(
    id = id,
    ruleId = ruleId,
    ruleName = ruleName,
    summary = summary,
    wasAutoExecuted = wasAutoExecuted,
    requiredConfirmation = requiredConfirmation,
    executedAtMillis = executedAtMillis,
  )

  private fun InventorySavedViewEntity.toDomain(): InventorySavedView {
    val m = runCatching { mapAdapter.fromJson(filterJson) }.getOrNull().orEmpty()
    return InventorySavedView(
      id = id,
      name = name,
      filter = InventoryFilterState(
        searchQuery = (m["searchQuery"] as? String).orEmpty(),
        category = (m["category"] as? String)?.let { runCatching { InventoryCategory.valueOf(it) }.getOrNull() },
        storageLocationId = m["storageLocationId"] as? String,
        freshnessStatus = (m["freshnessStatus"] as? String)?.let { runCatching { InventoryFreshnessStatus.valueOf(it) }.getOrNull() },
        lowStockOnly = (m["lowStockOnly"] as? Boolean) ?: false,
        openedOnly = m["openedOnly"] as? Boolean,
        batchCodeQuery = (m["batchCodeQuery"] as? String).orEmpty(),
        purchasedWithinDays = (m["purchasedWithinDays"] as? Number)?.toInt(),
        includeArchived = (m["includeArchived"] as? Boolean) ?: false,
        sortOption = runCatching { InventorySortOption.valueOf((m["sortOption"] as? String).orEmpty()) }
          .getOrDefault(InventorySortOption.NAME),
      ),
    )
  }
}
