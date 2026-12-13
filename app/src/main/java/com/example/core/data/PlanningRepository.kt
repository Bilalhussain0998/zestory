package com.example.core.data

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.database.KitchenTaskEntity
import com.example.core.database.MealPlanEntryEntity
import com.example.core.database.MealPrepSessionEntity
import com.example.core.database.PlanningDao
import com.example.core.database.WorkflowAuditEntity
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.inventory.ProposedBatchDeduction
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.ExpiryDateSource
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.KitchenWorkflowType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealPrepIngredientAllocation
import com.example.core.model.MealPrepRecipeSelection
import com.example.core.model.MealPrepSession
import com.example.core.model.MealPrepStatus
import com.example.core.model.MealPrepStepItem
import com.example.core.model.MealSlotType
import com.example.core.model.Recipe
import com.example.core.model.RepeatScheduleType
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.TaskApprovalStatus
import com.example.core.model.TaskPriority
import com.example.core.model.TaskRecurrenceRule
import com.example.core.model.WorkflowAuditEntry
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class PlanningRepository(
  private val planningDao: PlanningDao,
  private val householdRepository: HouseholdRepository? = null,
) {
  private val moshi = Moshi.Builder().build()
  private val mapListAdapter = moshi.adapter<List<Map<String, Any?>>>(
    Types.newParameterizedType(
      List::class.java,
      Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    ),
  )

  val mealPlanEntries: Flow<List<MealPlanEntry>> =
    planningDao.observeMealPlanEntries().map { list -> list.map { it.toDomain() } }

  fun observeMealsForWorkspace(workspaceId: String?): Flow<List<MealPlanEntry>> =
    mealPlanEntries.map { list ->
      list.filter { entry ->
        HouseholdPermissionEngine.isResourceVisibleInWorkspace(
          resourceWorkspaceId = entry.workspaceId,
          isPrivatePersonal = entry.isPrivatePersonal,
          activeWorkspaceId = workspaceId,
        )
      }
    }

  val kitchenTasks: Flow<List<KitchenTask>> =
    planningDao.observeKitchenTasks().map { list -> list.map { it.toDomain() } }

  fun observeTasksForWorkspace(workspaceId: String?): Flow<List<KitchenTask>> =
    kitchenTasks.map { list ->
      list.filter { task -> task.workspaceId == workspaceId }
    }

  val mealPrepSessions: Flow<List<MealPrepSession>> =
    planningDao.observeMealPrepSessions().map { list -> list.map { it.toDomain() } }

  val workflowAuditLogs: Flow<List<WorkflowAuditEntry>> =
    planningDao.observeWorkflowAuditLogs().map { list -> list.map { it.toDomain() } }

  // --- Meal Planning Operations ---

  suspend fun scheduleMeal(
    dateKey: String,
    slotType: MealSlotType,
    customSlotLabel: String = "",
    recipe: Recipe? = null,
    customMealTitle: String? = null,
    servings: Int = recipe?.defaultServings ?: 2,
    notes: String = "",
    repeatType: RepeatScheduleType = RepeatScheduleType.NONE,
    repeatOccurrences: Int = 1,
    parentLeftoverId: String? = null,
    isLeftoverReuse: Boolean = false,
    workspaceId: String? = null,
    isPrivatePersonal: Boolean = false,
    assignedCookMemberId: String? = null,
    assignedCookMemberName: String? = null,
    actorUserId: String? = null,
    actorName: String? = null,
  ): List<MealPlanEntry> {
    val effectiveWorkspaceId = if (isPrivatePersonal) null else workspaceId
    if (effectiveWorkspaceId != null && householdRepository != null && actorUserId != null) {
      val check = householdRepository.checkPermission(effectiveWorkspaceId, actorUserId, KitchenPermission.EDIT_MEAL_PLAN)
      if (!check.allowed) return emptyList()
    }
    val now = System.currentTimeMillis()
    val count = if (repeatType == RepeatScheduleType.NONE) 1 else repeatOccurrences.coerceIn(1, 8)
    val syncStatus = if (effectiveWorkspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else ResourceSyncStatus.LOCAL_ONLY
    val created = (0 until count).map { idx ->
      val targetDate = if (idx == 0 || repeatType.intervalDays <= 0) {
        dateKey
      } else {
        LocalDateHelper.plusDays(dateKey, idx * repeatType.intervalDays)
      }
      MealPlanEntry(
        id = "mp_${UUID.randomUUID().toString().take(8)}",
        localDateKey = targetDate,
        slotType = slotType,
        customSlotLabel = customSlotLabel.trim(),
        recipeId = recipe?.id,
        customMealTitle = if (recipe == null) customMealTitle?.trim() else null,
        notes = notes.trim(),
        servings = servings.coerceIn(1, 24),
        status = MealPlanStatus.PLANNED,
        repeatType = repeatType,
        parentLeftoverId = parentLeftoverId,
        isLeftoverReuse = isLeftoverReuse,
        estimatedPrepMinutes = recipe?.prepMinutes,
        estimatedCookMinutes = recipe?.cookMinutes,
        sortOrder = slotType.sortIndex,
        workspaceId = effectiveWorkspaceId,
        isPrivatePersonal = isPrivatePersonal,
        assignedCookMemberId = assignedCookMemberId,
        assignedCookMemberName = assignedCookMemberName,
        lastModifiedByName = actorName,
        syncStatus = syncStatus,
        version = 1L,
        createdAtMillis = now + idx,
        updatedAtMillis = now + idx,
      )
    }
    planningDao.upsertMealPlanEntries(created.map { it.toEntity() })
    if (effectiveWorkspaceId != null && householdRepository != null && created.isNotEmpty()) {
      val title = recipe?.title ?: customMealTitle ?: slotType.label
      householdRepository.logSharedActivity(
        householdId = effectiveWorkspaceId,
        category = HouseholdActivityCategory.MEAL_PLAN,
        actorMemberId = actorUserId ?: "local",
        actorName = actorName ?: "Member",
        title = "Scheduled shared meal",
        summary = "${actorName ?: "Member"} scheduled \"$title\" for $dateKey (${slotType.label}).",
        targetResourceId = created.first().id,
        targetResourceType = "MEAL_PLAN",
      )
    }
    return created
  }

  suspend fun updateMealEntry(entry: MealPlanEntry) {
    planningDao.upsertMealPlanEntry(entry.copy(updatedAtMillis = System.currentTimeMillis()).toEntity())
  }

  suspend fun moveMealEntry(entryId: String, newDateKey: String, newSlotType: MealSlotType) {
    val existing = planningDao.getMealPlanEntryById(entryId) ?: return
    planningDao.upsertMealPlanEntry(
      existing.copy(
        localDateKey = newDateKey,
        slotType = newSlotType.name,
        sortOrder = newSlotType.sortIndex,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun duplicateMealEntry(entryId: String, targetDateKey: String, targetSlotType: MealSlotType? = null): MealPlanEntry? {
    val existing = planningDao.getMealPlanEntryById(entryId)?.toDomain() ?: return null
    val now = System.currentTimeMillis()
    val copy = existing.copy(
      id = "mp_${UUID.randomUUID().toString().take(8)}",
      localDateKey = targetDateKey,
      slotType = targetSlotType ?: existing.slotType,
      status = MealPlanStatus.PLANNED,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
    planningDao.upsertMealPlanEntry(copy.toEntity())
    return copy
  }

  suspend fun replaceMealRecipe(entryId: String, newRecipe: Recipe, keepServings: Boolean = true) {
    val existing = planningDao.getMealPlanEntryById(entryId) ?: return
    planningDao.upsertMealPlanEntry(
      existing.copy(
        recipeId = newRecipe.id,
        customMealTitle = null,
        servings = if (keepServings) existing.servings else newRecipe.defaultServings,
        estimatedPrepMinutes = newRecipe.prepMinutes,
        estimatedCookMinutes = newRecipe.cookMinutes,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun updateMealStatus(entryId: String, status: MealPlanStatus) {
    val existing = planningDao.getMealPlanEntryById(entryId) ?: return
    planningDao.upsertMealPlanEntry(existing.copy(status = status.name, updatedAtMillis = System.currentTimeMillis()))
  }

  suspend fun deleteMealEntry(entryId: String) {
    planningDao.deleteMealPlanEntry(entryId)
  }

  // --- Kitchen Tasks & Reminders ---

  suspend fun addOrUpdateTask(task: KitchenTask): KitchenTask {
    val normalized = task.copy(
      title = task.title.trim(),
      notes = task.notes.trim(),
      syncStatus = if (task.workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else task.syncStatus,
      updatedAtMillis = System.currentTimeMillis(),
    )
    planningDao.upsertKitchenTask(normalized.toEntity())
    return normalized
  }

  suspend fun assignOrReassignTask(
    taskId: String,
    targetMemberId: String?,
    targetMemberName: String?,
    actorUserId: String,
    actorMemberId: String?,
    actorName: String,
  ): HouseholdOperationOutcome<KitchenTask> {
    val existing = planningDao.getKitchenTaskById(taskId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Task not found.")
    val workspaceId = existing.workspaceId
    if (workspaceId != null && householdRepository != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.ASSIGN_TASKS)
      if (!check.allowed) return HouseholdOperationOutcome(false, message = check.reason)
    }
    val updated = existing.copy(
      assignedMemberId = targetMemberId,
      assignedMemberName = targetMemberName,
      assignedByMemberId = actorMemberId,
      approvalStatus = if (targetMemberId != null) TaskApprovalStatus.OPEN else existing.approvalStatus,
      syncStatus = if (workspaceId != null) ResourceSyncStatus.LOCAL_PENDING_SYNC else existing.syncStatus,
      updatedAtMillis = System.currentTimeMillis(),
    )
    planningDao.upsertKitchenTask(updated.toEntity())
    if (workspaceId != null && householdRepository != null && targetMemberName != null) {
      householdRepository.logSharedActivity(
        householdId = workspaceId,
        category = HouseholdActivityCategory.TASK,
        actorMemberId = actorMemberId ?: actorUserId,
        actorName = actorName,
        title = "Assigned kitchen responsibility",
        summary = "$actorName assigned \"${existing.title}\" to $targetMemberName.",
        targetResourceId = existing.id,
        targetResourceType = "TASK",
      )
    }
    return HouseholdOperationOutcome(true, updated, "Assigned \"${existing.title}\" to ${targetMemberName ?: "Unassigned"}.")
  }

  suspend fun acceptAssignedTask(
    taskId: String,
    actorMemberId: String,
    actorName: String,
  ): HouseholdOperationOutcome<KitchenTask> {
    val existing = planningDao.getKitchenTaskById(taskId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Task not found.")
    val updated = existing.copy(
      assignedMemberId = existing.assignedMemberId ?: actorMemberId,
      assignedMemberName = existing.assignedMemberName ?: actorName,
      approvalStatus = TaskApprovalStatus.ACCEPTED,
      updatedAtMillis = System.currentTimeMillis(),
    )
    planningDao.upsertKitchenTask(updated.toEntity())
    return HouseholdOperationOutcome(true, updated, "Accepted \"${existing.title}\".")
  }

  suspend fun verifyCompletedTask(
    taskId: String,
    actorUserId: String,
    verifierName: String,
  ): HouseholdOperationOutcome<KitchenTask> {
    val existing = planningDao.getKitchenTaskById(taskId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Task not found.")
    val workspaceId = existing.workspaceId
    if (workspaceId != null && householdRepository != null) {
      val check = householdRepository.checkPermission(workspaceId, actorUserId, KitchenPermission.VERIFY_TASKS)
      if (!check.allowed) return HouseholdOperationOutcome(false, message = check.reason)
    }
    val now = System.currentTimeMillis()
    val updated = existing.copy(
      isCompleted = true,
      completedAtMillis = existing.completedAtMillis ?: now,
      approvalStatus = TaskApprovalStatus.VERIFIED,
      verifiedByMemberName = verifierName,
      updatedAtMillis = now,
    )
    planningDao.upsertKitchenTask(updated.toEntity())
    if (workspaceId != null && householdRepository != null) {
      householdRepository.logSharedActivity(
        householdId = workspaceId,
        category = HouseholdActivityCategory.TASK,
        actorMemberId = actorUserId,
        actorName = verifierName,
        title = "Verified task completion",
        summary = "$verifierName verified \"${existing.title}\" as complete.",
        targetResourceId = existing.id,
        targetResourceType = "TASK",
      )
    }
    return HouseholdOperationOutcome(true, updated, "Verified \"${existing.title}\".")
  }

  suspend fun toggleTaskCompleted(
    taskId: String,
    actorName: String? = null,
  ): KitchenTask? {
    val entity = planningDao.getKitchenTaskById(taskId) ?: return null
    val task = entity.toDomain()
    val now = System.currentTimeMillis()
    val nextCompleted = !task.isCompleted
    val nextStatus = when {
      !nextCompleted -> if (task.assignedMemberId != null) TaskApprovalStatus.ACCEPTED else TaskApprovalStatus.OPEN
      task.requiresVerification -> TaskApprovalStatus.PENDING_VERIFICATION
      else -> TaskApprovalStatus.COMPLETED
    }
    val updated = task.copy(
      isCompleted = nextCompleted,
      completedAtMillis = if (nextCompleted) now else null,
      approvalStatus = nextStatus,
      updatedAtMillis = now,
    )
    planningDao.upsertKitchenTask(updated.toEntity())
    if (nextCompleted && task.workspaceId != null && householdRepository != null && actorName != null) {
      householdRepository.logSharedActivity(
        householdId = task.workspaceId,
        category = HouseholdActivityCategory.TASK,
        actorMemberId = task.assignedMemberId ?: "local",
        actorName = actorName,
        title = if (task.requiresVerification) "Submitted task for verification" else "Completed household task",
        summary = "$actorName marked \"${task.title}\" as ${nextStatus.label.lowercase()}.",
        targetResourceId = task.id,
        targetResourceType = "TASK",
      )
    }

    // If recurring task was completed, schedule the next occurrence automatically
    if (nextCompleted && task.recurrenceRule != TaskRecurrenceRule.NONE) {
      val nextDateKey = when (task.recurrenceRule) {
        TaskRecurrenceRule.DAILY -> LocalDateHelper.plusDays(task.localDateKey, 1)
        TaskRecurrenceRule.WEEKLY -> LocalDateHelper.plusDays(task.localDateKey, 7)
        TaskRecurrenceRule.MONTHLY -> LocalDateHelper.plusMonths(task.localDateKey, 1)
        TaskRecurrenceRule.NONE -> task.localDateKey
      }
      val nextTask = task.copy(
        id = "task_${UUID.randomUUID().toString().take(8)}",
        localDateKey = nextDateKey,
        dueAtMillis = LocalDateHelper.startOfDayMillis(nextDateKey),
        isCompleted = false,
        completedAtMillis = null,
        approvalStatus = TaskApprovalStatus.OPEN,
        verifiedByMemberName = null,
        snoozedUntilMillis = null,
        createdAtMillis = now,
        updatedAtMillis = now,
      )
      planningDao.upsertKitchenTask(nextTask.toEntity())
    }
    return updated
  }

  suspend fun snoozeTask(taskId: String, durationMillis: Long = 3_600_000L * 4) {
    val existing = planningDao.getKitchenTaskById(taskId) ?: return
    planningDao.upsertKitchenTask(
      existing.copy(
        snoozedUntilMillis = System.currentTimeMillis() + durationMillis,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun deleteTask(taskId: String) {
    planningDao.deleteKitchenTask(taskId)
  }

  // --- Meal Prep & Batch Cooking Sessions ---

  fun buildSessionPlan(
    title: String,
    scheduledDateKey: String,
    selectedRecipes: List<Pair<Recipe, Int>>,
    inventory: List<InventoryItem>,
  ): MealPrepSession {
    val selections = selectedRecipes.map { (r, srv) ->
      MealPrepRecipeSelection(recipeId = r.id, recipeTitle = r.title, servings = srv)
    }

    var offset = 0
    val steps = mutableListOf<MealPrepStepItem>()
    selectedRecipes.forEach { (recipe, _) ->
      recipe.steps.forEach { st ->
        val mins = st.estimatedMinutes ?: 5
        steps.add(
          MealPrepStepItem(
            id = "prepstep_${recipe.id}_${st.stepNumber}",
            title = st.title,
            recipeTitle = recipe.title,
            estimatedMinutes = mins,
            timeOffsetMinutes = offset,
            isCompleted = false,
          ),
        )
        offset += mins
      }
    }

    // Group shared ingredients across selected recipes and propose reservation-only allocations (never consumes stock yet!)
    val groupedByKey = linkedMapOf<String, Pair<String, MutableList<Pair<Double?, String>>>>()
    for ((recipe, srv) in selectedRecipes) {
      val factor = srv.toDouble() / recipe.defaultServings.coerceAtLeast(1)
      for (ing in recipe.ingredients) {
        if (ing.isOptional) continue
        val key = IngredientIntelligenceEngine.canonicalKey(ing.normalizedKey)
        val entry = groupedByKey.getOrPut(key) { ing.name to mutableListOf() }
        entry.second.add(ing.baseQuantity?.times(factor) to ing.unit)
      }
    }

    val invByKey = inventory.filter { !it.isArchived && it.activeBatches.isNotEmpty() }
      .associateBy { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }

    val allocations = groupedByKey.entries.mapIndexed { idx, (key, pair) ->
      val (name, qtyList) = pair
      val firstUnit = qtyList.firstOrNull()?.second.orEmpty()
      val allSameUnit = qtyList.all { it.second.equals(firstUnit, ignoreCase = true) }
      val totalReq = if (allSameUnit && qtyList.all { it.first != null }) {
        ((qtyList.sumOf { it.first ?: 0.0 }) * 100.0).roundToInt() / 100.0
      } else null

      val invItem = invByKey[key]
      val targetBatch = invItem?.activeBatches?.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }?.firstOrNull()
      val batchNorm = targetBatch?.let { IngredientIntelligenceEngine.normalizeUnit(it.quantity, it.unit) }
      val reqNorm = IngredientIntelligenceEngine.normalizeUnit(totalReq, firstUnit)
      val reservable = if (targetBatch?.quantity != null && batchNorm != null && reqNorm != null && batchNorm.family == reqNorm.family && batchNorm.family != "raw") {
        val ratio = batchNorm.quantity / targetBatch.quantity.coerceAtLeast(0.0001)
        ((reqNorm.quantity / ratio).coerceAtMost(targetBatch.quantity) * 100.0).roundToInt() / 100.0
      } else null

      MealPrepIngredientAllocation(
        id = "alloc_${idx}_$key",
        canonicalKey = key,
        ingredientName = name,
        requiredQuantity = totalReq,
        unit = firstUnit,
        inventoryItemId = invItem?.id,
        batchId = targetBatch?.id,
        batchLabel = targetBatch?.batchLabel?.ifBlank { "Package (${targetBatch.unit})" },
        reservedQuantity = reservable,
        isReservedOnly = true, // Reservation ONLY — never reduces inventory until user confirms!
        isConsumptionConfirmed = false,
        note = when {
          invItem == null -> "Need to buy / add"
          reservable == null -> "Reserved check manually (${targetBatch?.quantity?.let { InventoryUnitAggregator.formatDecimal(it) } ?: "?"} ${targetBatch?.unit.orEmpty()})"
          else -> "Reserved ${InventoryUnitAggregator.formatDecimal(reservable)} ${targetBatch?.unit.orEmpty()} (inventory unchanged until cooked)"
        },
      )
    }

    val now = System.currentTimeMillis()
    return MealPrepSession(
      id = "prep_${UUID.randomUUID().toString().take(8)}",
      title = title.ifBlank { "Batch Meal Prep" },
      scheduledDateKey = scheduledDateKey,
      recipeSelections = selections,
      steps = steps,
      allocations = allocations,
      status = MealPrepStatus.DRAFT,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
  }

  suspend fun saveMealPrepSession(session: MealPrepSession) {
    planningDao.upsertMealPrepSession(session.copy(updatedAtMillis = System.currentTimeMillis()).toEntity())
  }

  suspend fun deleteMealPrepSession(sessionId: String) {
    planningDao.deleteMealPrepSession(sessionId)
  }

  suspend fun confirmMealPrepConsumptionAndSaveLeftovers(
    session: MealPrepSession,
    inventoryRepository: InventoryRepository,
    recordLeftoverBatch: Boolean,
    leftoverName: String,
    leftoverQty: Double?,
    leftoverUnit: String,
    leftoverStorageId: String,
    leftoverExpiryMillis: Long?,
    foodSafetyRepository: FoodSafetyRepository? = null,
    leftoverStorageMethod: com.example.core.model.LeftoverStorageMethod =
      if (leftoverStorageId == "loc_freezer") {
        com.example.core.model.LeftoverStorageMethod.FROZEN
      } else {
        com.example.core.model.LeftoverStorageMethod.REFRIGERATED
      },
    leftoverContainerInfo: String = "Shallow airtight container",
    leftoverQualityWindowDays: Int? = 3,
    workspaceId: String? = null,
    ownerMemberId: String? = null,
    ownerName: String? = null,
  ): Pair<Int, Int> {
    var deductedCount = 0
    val updatedAllocs = session.allocations.map { alloc ->
      if (!alloc.isConsumptionConfirmed &&
        alloc.inventoryItemId != null &&
        alloc.batchId != null &&
        alloc.reservedQuantity != null &&
        alloc.reservedQuantity > 0.0
      ) {
        val evt = inventoryRepository.recordConsumptionOrAdjustment(
          itemId = alloc.inventoryItemId,
          batchId = alloc.batchId,
          eventType = InventoryEventType.RECIPE_COOKING,
          quantityToDeduct = alloc.reservedQuantity,
          note = "Meal prep: ${session.title}",
        )
        if (evt != null) {
          deductedCount++
          alloc.copy(isReservedOnly = false, isConsumptionConfirmed = true)
        } else alloc
      } else alloc
    }

    var leftoverAdded = 0
    if (recordLeftoverBatch && leftoverName.isNotBlank()) {
      val savedIds = inventoryRepository.saveStagedCandidates(
        candidates = listOf(
          StagedInventoryCandidate(
            tempId = "leftover_${session.id}",
            displayName = leftoverName.trim(),
            canonicalKey = IngredientIntelligenceEngine.canonicalKey(leftoverName),
            category = InventoryCategory.LEFTOVERS,
            quantity = leftoverQty,
            unit = leftoverUnit.ifBlank { "servings" },
            storageLocationId = leftoverStorageId.ifBlank { "loc_fridge" },
            expiryDateMillis = leftoverExpiryMillis,
            expiryDateSource = if (leftoverExpiryMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
            batchLabel = "Batch Prep Leftover (${session.scheduledDateKey})",
            freshnessStatus = InventoryFreshnessStatus.FRESH_LOOKING,
            source = InventoryInputSource.MANUAL_ENTRY,
            verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
            requiresConfirmation = false,
          ),
        ),
        mergeUnderSameCanonicalItem = false,
        workspaceId = workspaceId,
        actorUserId = ownerMemberId,
        actorName = ownerName,
      )
      leftoverAdded = savedIds.size

      foodSafetyRepository?.saveLeftoverRecord(
        title = leftoverName.trim(),
        sourceRecipeId = session.recipeSelections.firstOrNull()?.recipeId,
        sourceRecipeTitle = session.recipeSelections.joinToString(", ") { it.recipeTitle }.ifBlank { session.title },
        sourceMealPlanId = session.id,
        preparedAtMillis = System.currentTimeMillis(),
        storageLocationId = leftoverStorageId.ifBlank { "loc_fridge" },
        storageMethod = leftoverStorageMethod,
        containerInfo = leftoverContainerInfo,
        servings = leftoverQty ?: 2.0,
        unit = leftoverUnit.ifBlank { "servings" },
        qualityWindowDaysEstimate = leftoverQualityWindowDays,
        workspaceId = workspaceId,
        ownerMemberId = ownerMemberId,
        ownerName = ownerName,
      )
    }

    saveMealPrepSession(
      session.copy(
        allocations = updatedAllocs,
        status = MealPrepStatus.COMPLETED,
        leftoverStorageId = if (recordLeftoverBatch) leftoverStorageId else session.leftoverStorageId,
        leftoverExpiryDateMillis = if (recordLeftoverBatch) leftoverExpiryMillis else session.leftoverExpiryDateMillis,
      ),
    )
    return deductedCount to leftoverAdded
  }

  // --- Workflow Audit Logs ---

  suspend fun recordWorkflowAudit(
    workflowType: KitchenWorkflowType,
    summary: String,
    affectedIds: List<String>,
    canUndo: Boolean,
    undoPayloadJson: String,
  ): WorkflowAuditEntry {
    val entry = WorkflowAuditEntry(
      id = "wf_${UUID.randomUUID().toString().take(8)}",
      workflowType = workflowType,
      summary = summary,
      affectedIdsJson = affectedIds.joinToString(","),
      canUndo = canUndo,
      undoPayloadJson = undoPayloadJson,
      isUndone = false,
      createdAtMillis = System.currentTimeMillis(),
    )
    planningDao.upsertWorkflowAudit(entry.toEntity())
    return entry
  }

  suspend fun markWorkflowUndone(auditId: String) {
    val existing = planningDao.getWorkflowAuditById(auditId) ?: return
    planningDao.upsertWorkflowAudit(existing.copy(isUndone = true))
  }

  // --- Mapping Helpers ---

  private fun MealPlanEntryEntity.toDomain() = MealPlanEntry(
    id = id,
    localDateKey = localDateKey,
    slotType = runCatching { MealSlotType.valueOf(slotType) }.getOrDefault(MealSlotType.DINNER),
    customSlotLabel = customSlotLabel,
    recipeId = recipeId,
    customMealTitle = customMealTitle,
    notes = notes,
    servings = servings,
    status = runCatching { MealPlanStatus.valueOf(status) }.getOrDefault(MealPlanStatus.PLANNED),
    repeatType = runCatching { RepeatScheduleType.valueOf(repeatType) }.getOrDefault(RepeatScheduleType.NONE),
    parentLeftoverId = parentLeftoverId,
    isLeftoverReuse = isLeftoverReuse,
    estimatedPrepMinutes = estimatedPrepMinutes,
    estimatedCookMinutes = estimatedCookMinutes,
    sortOrder = sortOrder,
    workspaceId = workspaceId,
    isPrivatePersonal = isPrivatePersonal,
    assignedCookMemberId = assignedCookMemberId,
    assignedCookMemberName = assignedCookMemberName,
    lastModifiedByName = lastModifiedByName,
    syncStatus = runCatching { ResourceSyncStatus.valueOf(syncStatus) }.getOrDefault(ResourceSyncStatus.LOCAL_ONLY),
    version = version,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun MealPlanEntry.toEntity() = MealPlanEntryEntity(
    id = id,
    localDateKey = localDateKey,
    slotType = slotType.name,
    customSlotLabel = customSlotLabel,
    recipeId = recipeId,
    customMealTitle = customMealTitle,
    notes = notes,
    servings = servings,
    status = status.name,
    repeatType = repeatType.name,
    parentLeftoverId = parentLeftoverId,
    isLeftoverReuse = isLeftoverReuse,
    estimatedPrepMinutes = estimatedPrepMinutes,
    estimatedCookMinutes = estimatedCookMinutes,
    sortOrder = sortOrder,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    workspaceId = workspaceId,
    isPrivatePersonal = isPrivatePersonal,
    assignedCookMemberId = assignedCookMemberId,
    assignedCookMemberName = assignedCookMemberName,
    lastModifiedByName = lastModifiedByName,
    syncStatus = syncStatus.name,
    version = version,
  )

  private fun KitchenTaskEntity.toDomain() = KitchenTask(
    id = id,
    title = title,
    notes = notes,
    type = runCatching { KitchenTaskType.valueOf(type) }.getOrDefault(KitchenTaskType.CUSTOM),
    priority = runCatching { TaskPriority.valueOf(priority) }.getOrDefault(TaskPriority.MEDIUM),
    localDateKey = localDateKey,
    dueAtMillis = dueAtMillis,
    reminderMinutesBefore = reminderMinutesBefore,
    recurrenceRule = runCatching { TaskRecurrenceRule.valueOf(recurrenceRule) }.getOrDefault(TaskRecurrenceRule.NONE),
    assignedMemberName = assignedMemberName,
    assignedMemberId = assignedMemberId,
    assignedByMemberId = assignedByMemberId,
    workspaceId = workspaceId,
    approvalStatus = runCatching { TaskApprovalStatus.valueOf(approvalStatus) }.getOrDefault(TaskApprovalStatus.OPEN),
    requiresVerification = requiresVerification,
    verifiedByMemberName = verifiedByMemberName,
    syncStatus = runCatching { ResourceSyncStatus.valueOf(syncStatus) }.getOrDefault(ResourceSyncStatus.LOCAL_ONLY),
    relatedMealPlanId = relatedMealPlanId,
    relatedShoppingListId = relatedShoppingListId,
    relatedInventoryItemId = relatedInventoryItemId,
    isCompleted = isCompleted,
    completedAtMillis = completedAtMillis,
    snoozedUntilMillis = snoozedUntilMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun KitchenTask.toEntity() = KitchenTaskEntity(
    id = id,
    title = title,
    notes = notes,
    type = type.name,
    priority = priority.name,
    localDateKey = localDateKey,
    dueAtMillis = dueAtMillis,
    reminderMinutesBefore = reminderMinutesBefore,
    recurrenceRule = recurrenceRule.name,
    assignedMemberName = assignedMemberName,
    relatedMealPlanId = relatedMealPlanId,
    relatedShoppingListId = relatedShoppingListId,
    relatedInventoryItemId = relatedInventoryItemId,
    isCompleted = isCompleted,
    completedAtMillis = completedAtMillis,
    snoozedUntilMillis = snoozedUntilMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    assignedMemberId = assignedMemberId,
    assignedByMemberId = assignedByMemberId,
    workspaceId = workspaceId,
    approvalStatus = approvalStatus.name,
    requiresVerification = requiresVerification,
    verifiedByMemberName = verifiedByMemberName,
    syncStatus = syncStatus.name,
  )

  private fun MealPrepSessionEntity.toDomain(): MealPrepSession {
    val selections = runCatching { mapListAdapter.fromJson(recipeSelectionsJson) }.getOrNull().orEmpty().map { m ->
      MealPrepRecipeSelection(
        recipeId = (m["recipeId"] as? String).orEmpty(),
        recipeTitle = (m["recipeTitle"] as? String).orEmpty(),
        servings = (m["servings"] as? Number)?.toInt() ?: 2,
      )
    }
    val steps = runCatching { mapListAdapter.fromJson(stepsJson) }.getOrNull().orEmpty().map { m ->
      MealPrepStepItem(
        id = (m["id"] as? String).orEmpty(),
        title = (m["title"] as? String).orEmpty(),
        recipeTitle = (m["recipeTitle"] as? String).orEmpty(),
        estimatedMinutes = (m["estimatedMinutes"] as? Number)?.toInt() ?: 5,
        timeOffsetMinutes = (m["timeOffsetMinutes"] as? Number)?.toInt() ?: 0,
        isCompleted = (m["isCompleted"] as? Boolean) ?: false,
      )
    }
    val allocs = runCatching { mapListAdapter.fromJson(allocationsJson) }.getOrNull().orEmpty().map { m ->
      MealPrepIngredientAllocation(
        id = (m["id"] as? String).orEmpty(),
        canonicalKey = (m["canonicalKey"] as? String).orEmpty(),
        ingredientName = (m["ingredientName"] as? String).orEmpty(),
        requiredQuantity = (m["requiredQuantity"] as? Number)?.toDouble(),
        unit = (m["unit"] as? String).orEmpty(),
        inventoryItemId = m["inventoryItemId"] as? String,
        batchId = m["batchId"] as? String,
        batchLabel = m["batchLabel"] as? String,
        reservedQuantity = (m["reservedQuantity"] as? Number)?.toDouble(),
        isReservedOnly = (m["isReservedOnly"] as? Boolean) ?: true,
        isConsumptionConfirmed = (m["isConsumptionConfirmed"] as? Boolean) ?: false,
        note = (m["note"] as? String).orEmpty(),
      )
    }
    return MealPrepSession(
      id = id,
      title = title,
      scheduledDateKey = scheduledDateKey,
      recipeSelections = selections,
      steps = steps,
      allocations = allocs,
      preparedBatchSummary = preparedBatchSummary,
      leftoverStorageId = leftoverStorageId,
      leftoverExpiryDateMillis = leftoverExpiryDateMillis,
      leftoverQuantityLabel = leftoverQuantityLabel,
      status = runCatching { MealPrepStatus.valueOf(status) }.getOrDefault(MealPrepStatus.DRAFT),
      createdAtMillis = createdAtMillis,
      updatedAtMillis = updatedAtMillis,
    )
  }

  private fun MealPrepSession.toEntity(): MealPrepSessionEntity {
    val selJson = mapListAdapter.toJson(
      recipeSelections.map {
        mapOf("recipeId" to it.recipeId, "recipeTitle" to it.recipeTitle, "servings" to it.servings)
      },
    )
    val stepsJson = mapListAdapter.toJson(
      steps.map {
        mapOf(
          "id" to it.id,
          "title" to it.title,
          "recipeTitle" to it.recipeTitle,
          "estimatedMinutes" to it.estimatedMinutes,
          "timeOffsetMinutes" to it.timeOffsetMinutes,
          "isCompleted" to it.isCompleted,
        )
      },
    )
    val allocsJson = mapListAdapter.toJson(
      allocations.map {
        mapOf(
          "id" to it.id,
          "canonicalKey" to it.canonicalKey,
          "ingredientName" to it.ingredientName,
          "requiredQuantity" to it.requiredQuantity,
          "unit" to it.unit,
          "inventoryItemId" to it.inventoryItemId,
          "batchId" to it.batchId,
          "batchLabel" to it.batchLabel,
          "reservedQuantity" to it.reservedQuantity,
          "isReservedOnly" to it.isReservedOnly,
          "isConsumptionConfirmed" to it.isConsumptionConfirmed,
          "note" to it.note,
        )
      },
    )
    return MealPrepSessionEntity(
      id = id,
      title = title,
      scheduledDateKey = scheduledDateKey,
      recipeSelectionsJson = selJson,
      stepsJson = stepsJson,
      allocationsJson = allocsJson,
      preparedBatchSummary = preparedBatchSummary,
      leftoverStorageId = leftoverStorageId,
      leftoverExpiryDateMillis = leftoverExpiryDateMillis,
      leftoverQuantityLabel = leftoverQuantityLabel,
      status = status.name,
      createdAtMillis = createdAtMillis,
      updatedAtMillis = updatedAtMillis,
    )
  }

  private fun WorkflowAuditEntity.toDomain() = WorkflowAuditEntry(
    id = id,
    workflowType = runCatching { KitchenWorkflowType.valueOf(workflowType) }
      .getOrDefault(KitchenWorkflowType.MEAL_PLAN_TO_SHOPPING),
    summary = summary,
    affectedIdsJson = affectedIdsJson,
    canUndo = canUndo,
    undoPayloadJson = undoPayloadJson,
    isUndone = isUndone,
    createdAtMillis = createdAtMillis,
  )

  private fun WorkflowAuditEntry.toEntity() = WorkflowAuditEntity(
    id = id,
    workflowType = workflowType.name,
    summary = summary,
    affectedIdsJson = affectedIdsJson,
    canUndo = canUndo,
    undoPayloadJson = undoPayloadJson,
    isUndone = isUndone,
    createdAtMillis = createdAtMillis,
  )
}
