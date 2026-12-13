package com.example.core.data

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.database.FoodSafetyAuditEntity
import com.example.core.database.FoodSafetyDao
import com.example.core.database.LeftoverRecordEntity
import com.example.core.database.RecallVerificationEntity
import com.example.core.database.WasteRecordEntity
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.FoodSafetyAuditEntry
import com.example.core.model.FoodWasteRecord
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenPermission
import com.example.core.model.LeftoverRecord
import com.example.core.model.LeftoverStorageMethod
import com.example.core.model.RecallMatchConfidence
import com.example.core.model.RecallStatus
import com.example.core.model.RecallVerificationRecord
import com.example.core.model.ReheatingLogEntry
import com.example.core.model.WasteReason
import com.example.core.safety.FoodRecallMatchingEngine
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FoodSafetyRepository(
  private val foodSafetyDao: FoodSafetyDao,
  private val inventoryRepository: InventoryRepository,
  private val householdRepository: HouseholdRepository? = null,
) {
  private val moshi = Moshi.Builder().build()
  private val mapListAdapter = moshi.adapter<List<Map<String, Any?>>>(
    Types.newParameterizedType(
      List::class.java,
      Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    ),
  )

  val wasteRecords: Flow<List<FoodWasteRecord>> =
    foodSafetyDao.observeWasteRecords().map { list -> list.map { it.toDomain() } }

  fun observeWasteRecordsForWorkspace(workspaceId: String?): Flow<List<FoodWasteRecord>> =
    wasteRecords.map { list ->
      list.filter {
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(
          resourceWorkspaceId = it.workspaceId,
          isPrivatePersonal = false,
          activeWorkspaceId = workspaceId,
        )
      }
    }

  val leftovers: Flow<List<LeftoverRecord>> =
    foodSafetyDao.observeLeftovers().map { list -> list.map { it.toDomain() } }

  fun observeLeftoversForWorkspace(workspaceId: String?): Flow<List<LeftoverRecord>> =
    leftovers.map { list ->
      list.filter {
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(
          resourceWorkspaceId = it.workspaceId,
          isPrivatePersonal = false,
          activeWorkspaceId = workspaceId,
        )
      }
    }

  val recallVerifications: Flow<List<RecallVerificationRecord>> =
    foodSafetyDao.observeRecallVerifications().map { list -> list.map { it.toDomain() } }

  val safetyAuditLogs: Flow<List<FoodSafetyAuditEntry>> =
    foodSafetyDao.observeSafetyAuditLogs().map { list -> list.map { it.toDomain() } }

  suspend fun recordConfirmedWasteDisposal(
    item: InventoryItem?,
    batchId: String?,
    itemName: String,
    category: InventoryCategory,
    reason: WasteReason,
    disposedQuantity: Double?,
    unit: String,
    estimatedFinancialLoss: Double? = null,
    currencySymbol: String = "$",
    notes: String = "",
    deductFromBatch: Boolean = true,
    workspaceId: String? = item?.workspaceId,
    actorUserId: String? = null,
    actorName: String? = null,
  ): HouseholdOperationOutcome<FoodWasteRecord> {
    if (workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY)
      if (!check.allowed) {
        return HouseholdOperationOutcome(false, message = check.reason)
      }
    }
    val now = System.currentTimeMillis()
    val rec = FoodWasteRecord(
      id = "waste_${UUID.randomUUID().toString().take(8)}",
      inventoryItemId = item?.id,
      batchId = batchId,
      leftoverId = null,
      itemName = itemName.trim().ifBlank { item?.displayName ?: "Food Item" },
      canonicalKey = IngredientIntelligenceEngine.canonicalKey(itemName.ifBlank { item?.canonicalKey.orEmpty() }),
      category = category,
      reason = reason,
      disposedQuantity = disposedQuantity,
      unit = unit.trim(),
      estimatedFinancialLoss = estimatedFinancialLoss?.takeIf { it > 0.0 },
      currencySymbol = currencySymbol,
      isFinancialImpactEstimate = true,
      isUserConfirmed = true,
      notes = notes.trim(),
      workspaceId = workspaceId,
      recordedByMemberId = actorUserId,
      recordedByMemberName = actorName,
      recordedAtMillis = now,
    )
    foodSafetyDao.upsertWasteRecord(rec.toEntity())

    if (deductFromBatch && item != null && batchId != null && reason != WasteReason.DONATED) {
      val evtType = if (reason == WasteReason.USED_COMPLETELY) InventoryEventType.MANUAL_CONSUMPTION else InventoryEventType.SPOILAGE_DISCARD
      inventoryRepository.recordConsumptionOrAdjustment(
        itemId = item.id,
        batchId = batchId,
        eventType = evtType,
        quantityToDeduct = disposedQuantity,
        note = "${reason.label}${if (notes.isNotBlank()) ": $notes" else ""}",
      )
    }

    logAudit(
      actionType = "WASTE_RECORDED",
      targetItemId = item?.id,
      targetBatchId = batchId,
      summary = "${actorName ?: "User"} recorded ${rec.reason.label} for ${rec.itemName}.",
      actorName = actorName,
      workspaceId = workspaceId,
    )

    if (workspaceId != null && householdRepository != null) {
      householdRepository.logSharedActivity(
        householdId = workspaceId,
        category = HouseholdActivityCategory.INVENTORY,
        actorMemberId = actorUserId ?: "local",
        actorName = actorName ?: "Member",
        title = "Logged waste / disposal",
        summary = "${actorName ?: "Member"} recorded ${rec.reason.label} for ${rec.itemName}.",
        targetResourceId = rec.id,
        targetResourceType = "WASTE_RECORD",
      )
    }
    return HouseholdOperationOutcome(true, rec, "Recorded ${rec.reason.label} for ${rec.itemName}.")
  }

  suspend fun saveLeftoverRecord(
    title: String,
    sourceRecipeId: String? = null,
    sourceRecipeTitle: String? = null,
    sourceMealPlanId: String? = null,
    preparedAtMillis: Long = System.currentTimeMillis(),
    storageLocationId: String = "loc_fridge",
    storageMethod: LeftoverStorageMethod = LeftoverStorageMethod.REFRIGERATED,
    containerInfo: String = "Shallow airtight container",
    servings: Double = 2.0,
    unit: String = "servings",
    qualityWindowDaysEstimate: Int? = 3,
    workspaceId: String? = null,
    ownerMemberId: String? = null,
    ownerName: String? = null,
  ): LeftoverRecord {
    val cleanTitle = title.trim().ifBlank { "Prepared Leftovers" }
    val safeServings = servings.coerceAtLeast(0.5)
    val reviewMillis = qualityWindowDaysEstimate?.takeIf { it > 0 }?.let { preparedAtMillis + it * 86_400_000L }
    val record = LeftoverRecord(
      id = "lo_${UUID.randomUUID().toString().take(8)}",
      title = cleanTitle,
      sourceRecipeId = sourceRecipeId,
      sourceRecipeTitle = sourceRecipeTitle,
      sourceMealPlanId = sourceMealPlanId,
      preparedAtMillis = preparedAtMillis,
      storageLocationId = storageLocationId,
      storageMethod = storageMethod,
      containerInfo = containerInfo.trim().ifBlank { "Shallow covered container" },
      initialServings = safeServings,
      remainingServings = safeServings,
      unit = unit.trim().ifBlank { "servings" },
      qualityWindowDaysEstimate = qualityWindowDaysEstimate,
      reviewByMillis = reviewMillis,
      workspaceId = workspaceId,
      ownerMemberId = ownerMemberId,
      ownerMemberName = ownerName,
    )
    foodSafetyDao.upsertLeftover(record.toEntity())
    logAudit(
      actionType = "LEFTOVER_LOGGED",
      summary = "Logged leftover \"$cleanTitle\" (${record.storageMethod.label}, ${record.containerInfo}).",
      actorName = ownerName,
      workspaceId = workspaceId,
    )
    return record
  }

  suspend fun logLeftoverReheatingAndServe(
    leftoverId: String,
    servingsUsed: Double,
    reheatingMethod: String,
    temperatureConfirmed: Boolean,
    notes: String = "",
    actorName: String? = null,
  ): LeftoverRecord? {
    val existing = foodSafetyDao.getLeftoverById(leftoverId)?.toDomain() ?: return null
    val used = servingsUsed.coerceAtLeast(0.0).coerceAtMost(existing.remainingServings)
    val remaining = (existing.remainingServings - used).coerceAtLeast(0.0)
    val nextEntry = ReheatingLogEntry(
      timestampMillis = System.currentTimeMillis(),
      method = reheatingMethod.trim().ifBlank { "Stovetop / Microwave" },
      temperatureConfirmed = temperatureConfirmed,
      notes = notes.trim(),
    )
    val updated = existing.copy(
      remainingServings = remaining,
      isConfirmedConsumed = remaining <= 0.0,
      reheatingHistory = existing.reheatingHistory + nextEntry,
      updatedAtMillis = System.currentTimeMillis(),
    )
    foodSafetyDao.upsertLeftover(updated.toEntity())
    logAudit(
      actionType = "LEFTOVER_REHEATED",
      summary = "Logged reheating (${nextEntry.method}${if (temperatureConfirmed) ", steaming hot confirmed" else ""}) on \"${existing.title}\".",
      actorName = actorName,
      workspaceId = existing.workspaceId,
    )
    return updated
  }

  suspend fun discardLeftoverWithReason(
    leftoverId: String,
    reason: WasteReason,
    notes: String = "",
    actorUserId: String? = null,
    actorName: String? = null,
  ): HouseholdOperationOutcome<FoodWasteRecord> {
    val existing = foodSafetyDao.getLeftoverById(leftoverId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Leftover record not found.")
    if (existing.workspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(existing.workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY)
      if (!check.allowed) return HouseholdOperationOutcome(false, message = check.reason)
    }
    val updated = existing.copy(
      remainingServings = 0.0,
      isConfirmedDiscarded = true,
      updatedAtMillis = System.currentTimeMillis(),
    )
    foodSafetyDao.upsertLeftover(updated.toEntity())

    val waste = FoodWasteRecord(
      id = "waste_${UUID.randomUUID().toString().take(8)}",
      leftoverId = existing.id,
      itemName = existing.title,
      canonicalKey = IngredientIntelligenceEngine.canonicalKey(existing.title),
      category = InventoryCategory.LEFTOVERS,
      reason = reason,
      disposedQuantity = existing.remainingServings,
      unit = existing.unit,
      notes = notes.trim(),
      workspaceId = existing.workspaceId,
      recordedByMemberId = actorUserId,
      recordedByMemberName = actorName,
    )
    foodSafetyDao.upsertWasteRecord(waste.toEntity())
    logAudit(
      actionType = "LEFTOVER_DISCARDED",
      summary = "Confirmed disposal of leftover \"${existing.title}\" (${reason.label}).",
      actorName = actorName,
      workspaceId = existing.workspaceId,
    )
    return HouseholdOperationOutcome(true, waste, "Confirmed disposal for \"${existing.title}\".")
  }

  suspend fun runRecallCheck(
    inventory: List<InventoryItem>,
    mode: AiOperatingMode,
    regionCode: String,
  ): Pair<String, List<RecallVerificationRecord>> {
    val provider = FoodRecallMatchingEngine.recallProviderForMode(mode)
    val notices = provider.fetchActiveRecallNotices(regionCode)
    val existing = foodSafetyDao.getRecallVerificationsOnce().map { it.toDomain() }
    val matches = FoodRecallMatchingEngine.evaluateInventoryAgainstNotices(
      inventory = inventory,
      notices = notices,
      existingVerifications = existing,
    )
    matches.forEach { rec ->
      val prev = foodSafetyDao.findRecallVerification(rec.batchId, rec.recallId)
      if (prev == null) {
        foodSafetyDao.upsertRecallVerification(rec.toEntity())
      }
    }
    return provider.statusMessage to matches
  }

  suspend fun updateRecallVerificationStatus(
    record: RecallVerificationRecord,
    newStatus: RecallStatus,
    memberName: String?,
    notes: String = "",
  ) {
    val updated = record.copy(
      status = newStatus,
      verifiedByMemberName = memberName,
      notes = notes.ifBlank { record.notes },
      lastCheckedAtMillis = System.currentTimeMillis(),
    )
    foodSafetyDao.upsertRecallVerification(updated.toEntity())
    logAudit(
      actionType = "RECALL_VERIFIED",
      targetItemId = record.inventoryItemId,
      targetBatchId = record.batchId,
      summary = "${memberName ?: "User"} marked recall verification for ${record.itemDisplayName} as ${newStatus.label}.",
      actorName = memberName,
    )
  }

  suspend fun markBatchPhysicallyInspected(
    batchId: String,
    itemId: String,
    itemName: String,
    workspaceId: String?,
    actorName: String?,
    observationTags: List<com.example.core.model.FreshnessObservationTag> = emptyList(),
    packageConditionNote: String? = null,
    updatedFreshnessStatus: com.example.core.model.InventoryFreshnessStatus? = null,
  ) {
    val now = System.currentTimeMillis()
    inventoryRepository.getBatchByIdOnce(batchId)?.let { existingBatch ->
      val nextTags = if (observationTags.isNotEmpty()) observationTags.map { it.name } else existingBatch.userObservationTags
      val hasCritical = observationTags.any {
        it in setOf(
          com.example.core.model.FreshnessObservationTag.UNUSUAL_ODOR,
          com.example.core.model.FreshnessObservationTag.MOLD_OR_SLIME,
          com.example.core.model.FreshnessObservationTag.BULGING_OR_COMPROMISED_PACK,
        )
      }
      val nextFreshness = updatedFreshnessStatus ?: when {
        hasCritical -> com.example.core.model.InventoryFreshnessStatus.POSSIBLE_SPOILAGE
        existingBatch.freshnessStatus == com.example.core.model.InventoryFreshnessStatus.POSSIBLE_SPOILAGE ->
          com.example.core.model.InventoryFreshnessStatus.USE_SOON
        else -> existingBatch.freshnessStatus
      }
      inventoryRepository.saveOrUpdateBatch(
        existingBatch.copy(
          lastReviewedAtMillis = now,
          userObservationTags = nextTags,
          packageConditionNote = packageConditionNote ?: existingBatch.packageConditionNote,
          freshnessStatus = nextFreshness,
        ),
      )
    }
    logAudit(
      actionType = "BATCH_INSPECTED",
      targetItemId = itemId,
      targetBatchId = batchId,
      summary = "${actorName ?: "User"} physically inspected $itemName${if (observationTags.isNotEmpty()) " (${observationTags.joinToString { it.label }})" else ""}.",
      actorName = actorName,
      workspaceId = workspaceId,
    )
  }

  suspend fun logAudit(
    actionType: String,
    summary: String,
    targetItemId: String? = null,
    targetBatchId: String? = null,
    actorName: String? = null,
    workspaceId: String? = null,
  ) {
    foodSafetyDao.insertSafetyAudit(
      FoodSafetyAuditEntity(
        id = "fsa_${UUID.randomUUID().toString().take(8)}",
        actionType = actionType,
        targetItemId = targetItemId,
        targetBatchId = targetBatchId,
        summary = summary,
        actorMemberName = actorName,
        workspaceId = workspaceId,
        createdAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  // --- Mappers ---

  private fun WasteRecordEntity.toDomain() = FoodWasteRecord(
    id = id,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    leftoverId = leftoverId,
    itemName = itemName,
    canonicalKey = canonicalKey,
    category = runCatching { InventoryCategory.valueOf(category) }.getOrDefault(InventoryCategory.OTHER),
    reason = runCatching { WasteReason.valueOf(reason) }.getOrDefault(WasteReason.OTHER),
    disposedQuantity = disposedQuantity,
    unit = unit,
    estimatedFinancialLoss = estimatedFinancialLoss,
    currencySymbol = currencySymbol,
    isFinancialImpactEstimate = isFinancialImpactEstimate,
    isUserConfirmed = isUserConfirmed,
    notes = notes,
    workspaceId = workspaceId,
    recordedByMemberId = recordedByMemberId,
    recordedByMemberName = recordedByMemberName,
    recordedAtMillis = recordedAtMillis,
  )

  private fun FoodWasteRecord.toEntity() = WasteRecordEntity(
    id = id,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    leftoverId = leftoverId,
    itemName = itemName,
    canonicalKey = canonicalKey,
    category = category.name,
    reason = reason.name,
    disposedQuantity = disposedQuantity,
    unit = unit,
    estimatedFinancialLoss = estimatedFinancialLoss,
    currencySymbol = currencySymbol,
    isFinancialImpactEstimate = isFinancialImpactEstimate,
    isUserConfirmed = isUserConfirmed,
    notes = notes,
    workspaceId = workspaceId,
    recordedByMemberId = recordedByMemberId,
    recordedByMemberName = recordedByMemberName,
    recordedAtMillis = recordedAtMillis,
  )

  private fun LeftoverRecordEntity.toDomain(): LeftoverRecord {
    val history = runCatching { mapListAdapter.fromJson(reheatingHistoryJson) }.getOrNull().orEmpty().map { m ->
      ReheatingLogEntry(
        timestampMillis = (m["timestampMillis"] as? Number)?.toLong() ?: 0L,
        method = (m["method"] as? String).orEmpty(),
        temperatureConfirmed = (m["temperatureConfirmed"] as? Boolean) ?: false,
        notes = (m["notes"] as? String).orEmpty(),
      )
    }
    return LeftoverRecord(
      id = id,
      title = title,
      sourceRecipeId = sourceRecipeId,
      sourceRecipeTitle = sourceRecipeTitle,
      sourceMealPlanId = sourceMealPlanId,
      preparedAtMillis = preparedAtMillis,
      storageLocationId = storageLocationId,
      storageMethod = runCatching { LeftoverStorageMethod.valueOf(storageMethod) }.getOrDefault(LeftoverStorageMethod.REFRIGERATED),
      containerInfo = containerInfo,
      initialServings = initialServings,
      remainingServings = remainingServings,
      unit = unit,
      qualityWindowDaysEstimate = qualityWindowDaysEstimate,
      reviewByMillis = reviewByMillis,
      isConfirmedConsumed = isConfirmedConsumed,
      isConfirmedDiscarded = isConfirmedDiscarded,
      reheatingHistory = history,
      handlingGuidanceNote = handlingGuidanceNote,
      workspaceId = workspaceId,
      ownerMemberId = ownerMemberId,
      ownerMemberName = ownerMemberName,
      updatedAtMillis = updatedAtMillis,
    )
  }

  private fun LeftoverRecord.toEntity(): LeftoverRecordEntity {
    val json = mapListAdapter.toJson(
      reheatingHistory.map {
        mapOf(
          "timestampMillis" to it.timestampMillis,
          "method" to it.method,
          "temperatureConfirmed" to it.temperatureConfirmed,
          "notes" to it.notes,
        )
      },
    )
    return LeftoverRecordEntity(
      id = id,
      title = title,
      sourceRecipeId = sourceRecipeId,
      sourceRecipeTitle = sourceRecipeTitle,
      sourceMealPlanId = sourceMealPlanId,
      preparedAtMillis = preparedAtMillis,
      storageLocationId = storageLocationId,
      storageMethod = storageMethod.name,
      containerInfo = containerInfo,
      initialServings = initialServings,
      remainingServings = remainingServings,
      unit = unit,
      qualityWindowDaysEstimate = qualityWindowDaysEstimate,
      reviewByMillis = reviewByMillis,
      isConfirmedConsumed = isConfirmedConsumed,
      isConfirmedDiscarded = isConfirmedDiscarded,
      reheatingHistoryJson = json,
      handlingGuidanceNote = handlingGuidanceNote,
      workspaceId = workspaceId,
      ownerMemberId = ownerMemberId,
      ownerMemberName = ownerMemberName,
      updatedAtMillis = updatedAtMillis,
    )
  }

  private fun RecallVerificationEntity.toDomain() = RecallVerificationRecord(
    id = id,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    itemDisplayName = itemDisplayName,
    recallId = recallId,
    recallTitle = recallTitle,
    recallReason = recallReason,
    sourceAttribution = sourceAttribution,
    status = runCatching { RecallStatus.valueOf(status) }.getOrDefault(RecallStatus.POTENTIAL_MATCH_NEEDS_REVIEW),
    matchConfidence = runCatching { RecallMatchConfidence.valueOf(matchConfidence) }.getOrDefault(RecallMatchConfidence.NONE),
    lastCheckedAtMillis = lastCheckedAtMillis,
    verifiedByMemberName = verifiedByMemberName,
    notes = notes,
  )

  private fun RecallVerificationRecord.toEntity() = RecallVerificationEntity(
    id = id,
    inventoryItemId = inventoryItemId,
    batchId = batchId,
    itemDisplayName = itemDisplayName,
    recallId = recallId,
    recallTitle = recallTitle,
    recallReason = recallReason,
    sourceAttribution = sourceAttribution,
    status = status.name,
    matchConfidence = matchConfidence.name,
    lastCheckedAtMillis = lastCheckedAtMillis,
    verifiedByMemberName = verifiedByMemberName,
    notes = notes,
  )

  private fun FoodSafetyAuditEntity.toDomain() = FoodSafetyAuditEntry(
    id = id,
    actionType = actionType,
    targetItemId = targetItemId,
    targetBatchId = targetBatchId,
    summary = summary,
    actorMemberName = actorMemberName,
    workspaceId = workspaceId,
    createdAtMillis = createdAtMillis,
  )
}
