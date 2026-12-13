package com.example.core.data

import com.example.core.database.CookingDao
import com.example.core.database.CookingSessionEntity
import com.example.core.database.CookingSessionFeedbackEntity
import com.example.core.database.CookingTimerEntity
import com.example.core.inventory.ProposedBatchDeduction
import com.example.core.model.BehavioralSignalType
import com.example.core.model.CookingDifficultyFeedback
import com.example.core.model.CookingFeedbackRecord
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CookingTimer
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.InstructionDetailLevel
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.LeftoverStorageMethod
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanStatus
import com.example.core.model.PrivacyAndLearningSettings
import com.example.core.model.Recipe
import com.example.core.model.RecipeProvenanceType
import com.example.core.inventory.StagedInventoryCandidate
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class CompleteCookingOutcome(
  val completedSession: CookingSessionState,
  val feedbackRecord: CookingFeedbackRecord,
  val deductedInventoryCount: Int,
  val savedLeftoverCount: Int,
  val updatedMealPlanCount: Int,
  val savedPersonalRecipeId: String?,
  val loggedToHousehold: Boolean,
  val statusMessage: String,
)

class CookingSessionRepository(
  private val cookingDao: CookingDao,
  private val inventoryRepository: InventoryRepository? = null,
  private val foodSafetyRepository: FoodSafetyRepository? = null,
  private val planningRepository: PlanningRepository? = null,
  private val householdRepository: HouseholdRepository? = null,
  private val personalizationRepository: PersonalizationRepository? = null,
  private val culinaryStudioRepository: CulinaryStudioRepository? = null,
) {
  private val moshi = Moshi.Builder().build()
  private val stepNotesAdapter = moshi.adapter<Map<String, String>>(
    Types.newParameterizedType(Map::class.java, String::class.java, String::class.java),
  )

  val recentSessions: Flow<List<CookingSessionState>> =
    cookingDao.observeSessions().map { list -> list.map { it.toDomain() } }

  val activeOrPausedSession: Flow<CookingSessionState?> =
    cookingDao.observeLatestActiveOrPausedSession().map { it?.toDomain() }

  val cookingFeedbackHistory: Flow<List<CookingFeedbackRecord>> =
    cookingDao.observeFeedback().map { list -> list.map { it.toDomain() } }

  suspend fun startOrRestoreSession(
    recipe: Recipe,
    defaultServings: Int = recipe.defaultServings,
    defaultDetailLevel: InstructionDetailLevel = InstructionDetailLevel.STANDARD,
    highContrastDefault: Boolean = false,
    textScaleDefault: Float = 1.0f,
    reducedMotionDefault: Boolean = false,
    workspaceId: String? = null,
  ): Pair<CookingSessionState, List<CookingTimer>> {
    val existing = cookingDao.getActiveOrPausedSessionForRecipe(recipe.id)?.toDomain()
    if (existing != null) {
      val resumed = existing.copy(
        status = if (existing.status == CookingSessionStatus.PAUSED) CookingSessionStatus.ACTIVE else existing.status,
        lastActiveAtMillis = System.currentTimeMillis(),
      )
      cookingDao.upsertSession(resumed.toEntity())
      val restoredTimers = cookingDao.getTimersForSessionOnce(resumed.sessionId).map { it.toDomain() }
      return resumed to restoredTimers
    }

    val now = System.currentTimeMillis()
    val created = CookingSessionState(
      sessionId = "cook_${UUID.randomUUID().toString().take(8)}",
      recipeId = recipe.id,
      recipeTitle = recipe.title,
      status = CookingSessionStatus.PREPARING,
      currentStepIndex = 0,
      servings = defaultServings.coerceIn(1, 24),
      instructionDetailLevel = defaultDetailLevel,
      highContrastCooking = highContrastDefault,
      cookingTextScale = textScaleDefault,
      reducedMotion = reducedMotionDefault,
      keepScreenAwake = true,
      workspaceId = workspaceId,
      sessionStartedAtMillis = now,
      lastActiveAtMillis = now,
    )
    cookingDao.upsertSession(created.toEntity())
    return created to emptyList()
  }

  suspend fun saveSessionSnapshot(session: CookingSessionState) {
    cookingDao.upsertSession(session.copy(lastActiveAtMillis = System.currentTimeMillis()).toEntity())
  }

  suspend fun saveSessionTimers(sessionId: String, timers: List<CookingTimer>) {
    cookingDao.deleteTimersForSession(sessionId)
    val entities = timers.filter { it.sessionId == sessionId }.map { it.toEntity() }
    if (entities.isNotEmpty()) {
      cookingDao.upsertTimers(entities)
    }
  }

  suspend fun loadPendingTimers(): List<CookingTimer> =
    cookingDao.getPendingTimersOnce().map { it.toDomain() }

  suspend fun pauseSession(session: CookingSessionState): CookingSessionState {
    val paused = session.copy(
      status = CookingSessionStatus.PAUSED,
      lastActiveAtMillis = System.currentTimeMillis(),
    )
    cookingDao.upsertSession(paused.toEntity())
    return paused
  }

  suspend fun resumeSession(session: CookingSessionState): CookingSessionState {
    val active = session.copy(
      status = CookingSessionStatus.ACTIVE,
      lastActiveAtMillis = System.currentTimeMillis(),
    )
    cookingDao.upsertSession(active.toEntity())
    return active
  }

  suspend fun cancelOrAbandonSession(
    session: CookingSessionState,
    asCancelled: Boolean = true,
  ): CookingSessionState {
    val updated = session.copy(
      status = if (asCancelled) CookingSessionStatus.CANCELLED else CookingSessionStatus.ABANDONED,
      lastActiveAtMillis = System.currentTimeMillis(),
    )
    cookingDao.upsertSession(updated.toEntity())
    cookingDao.deleteTimersForSession(session.sessionId)
    // Intentionally does NOT count as RECIPE_COOKED for unfinished/abandoned sessions
    return updated
  }

  suspend fun completeCookingSession(
    recipe: Recipe,
    session: CookingSessionState,
    rating: Int,
    difficultyFeedback: CookingDifficultyFeedback,
    actualTotalMinutes: Int?,
    actualServings: Int,
    cookingNotes: String,
    modifications: String,
    substitutions: String,
    photoUri: String?,
    savePersonalRecipeCopy: Boolean,
    confirmedInventoryDeductions: List<ProposedBatchDeduction>,
    recordLeftover: Boolean,
    leftoverQuantity: Double?,
    leftoverStorageId: String,
    leftoverNotes: String,
    markMatchingMealPlanCompleted: Boolean,
    shareToHouseholdActivity: Boolean,
    actorUserId: String?,
    actorName: String?,
    privacySettings: PrivacyAndLearningSettings,
  ): CompleteCookingOutcome {
    val now = System.currentTimeMillis()
    val safeRating = rating.coerceIn(1, 5)

    // 1. Optional Personal Recipe Improvement Copy
    var savedRecipeId: String? = null
    if (savePersonalRecipeCopy && culinaryStudioRepository != null) {
      val updatedNotesStep = if (cookingNotes.isNotBlank() || modifications.isNotBlank()) {
        val appended = buildString {
          if (modifications.isNotBlank()) append("Modifications: $modifications. ")
          if (substitutions.isNotBlank()) append("Substitutions: $substitutions. ")
          if (cookingNotes.isNotBlank()) append("Notes: $cookingNotes")
        }.trim()
        val lastIdx = recipe.steps.lastIndex
        recipe.steps.mapIndexed { idx, st ->
          if (idx == lastIdx) st.copy(techniqueNote = appended) else st
        }
      } else recipe.steps

      val copy = recipe.copy(
        id = "user_cooked_${UUID.randomUUID().toString().take(8)}",
        title = "${recipe.title} (My Kitchen Version)",
        defaultServings = actualServings.coerceIn(1, 24),
        steps = updatedNotesStep,
        isAiGenerated = false,
        isDevelopmentSample = false,
        provenanceType = RecipeProvenanceType.EDITED_EXISTING,
        originalRecipeId = recipe.id,
        sourceAttribution = "Improved from Guided Cooking",
        lastModifiedAtMillis = now,
      )
      culinaryStudioRepository.saveCreatedOrUpdatedRecipe(
        recipe = copy,
        saveToBookmarkedSavedList = true,
        changeSummary = "Saved improvements from cooking session",
        modifiedFields = listOf("cooking_notes", "servings"),
      )
      savedRecipeId = copy.id
    }

    // 2. User-confirmed Inventory Deductions (checking household permission if shared workspace)
    var deductedCount = 0
    val selectedDeductions = confirmedInventoryDeductions.filter {
      it.isSelected && it.suggestedDeductQuantity != null && it.suggestedDeductQuantity > 0.0
    }
    if (selectedDeductions.isNotEmpty() && inventoryRepository != null) {
      val canMutateInv = if (session.workspaceId != null && householdRepository != null && actorUserId != null) {
        householdRepository.checkPermission(session.workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY).allowed
      } else true
      if (canMutateInv) {
        inventoryRepository.applyPostCookDeductions(recipe.id, recipe.title, selectedDeductions)
        deductedCount = selectedDeductions.size
      }
    }

    // 3. Optional Leftover Recording
    var leftoverSaved = 0
    if (recordLeftover && leftoverQuantity != null && leftoverQuantity > 0.0) {
      val canMutateInv = if (session.workspaceId != null && householdRepository != null && actorUserId != null) {
        householdRepository.checkPermission(session.workspaceId, actorUserId, KitchenPermission.EDIT_INVENTORY).allowed
      } else true
      if (canMutateInv && inventoryRepository != null) {
        val invIds = inventoryRepository.saveStagedCandidates(
          candidates = listOf(
            StagedInventoryCandidate(
              tempId = "cook_left_${session.sessionId}",
              displayName = "${recipe.title} Leftovers",
              canonicalKey = "leftover_${recipe.id}",
              category = InventoryCategory.LEFTOVERS,
              quantity = leftoverQuantity,
              unit = "servings",
              storageLocationId = leftoverStorageId.ifBlank { "loc_fridge" },
              expiryDateMillis = null,
              expiryDateSource = ExpiryDateSource.NONE_PROVIDED,
              batchLabel = "Cooked ${LocalDateHelper.todayKey()}",
              freshnessStatus = InventoryFreshnessStatus.FRESH_LOOKING,
              source = InventoryInputSource.MANUAL_ENTRY,
              verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
              requiresConfirmation = false,
            ),
          ),
          mergeUnderSameCanonicalItem = false,
          workspaceId = session.workspaceId,
          actorUserId = actorUserId,
          actorName = actorName,
        )
        leftoverSaved = invIds.size
      }
      foodSafetyRepository?.saveLeftoverRecord(
        title = "${recipe.title} Leftovers",
        sourceRecipeId = recipe.id,
        sourceRecipeTitle = recipe.title,
        sourceMealPlanId = null,
        preparedAtMillis = now,
        storageLocationId = leftoverStorageId.ifBlank { "loc_fridge" },
        storageMethod = if (leftoverStorageId == "loc_freezer") LeftoverStorageMethod.FROZEN else LeftoverStorageMethod.REFRIGERATED,
        containerInfo = leftoverNotes.ifBlank { "Shallow airtight container" },
        servings = leftoverQuantity,
        unit = "servings",
        qualityWindowDaysEstimate = 3,
        workspaceId = session.workspaceId,
        ownerMemberId = actorUserId,
        ownerName = actorName,
      )
    }

    // 4. Optional Meal Plan Status Update
    var mealPlansUpdated = 0
    if (markMatchingMealPlanCompleted && planningRepository != null) {
      val today = LocalDateHelper.todayKey()
      val entries = planningRepository.mealPlanEntries.first()
      val matches = entries.filter {
        it.localDateKey == today &&
          it.recipeId == recipe.id &&
          it.status == MealPlanStatus.PLANNED
      }
      matches.forEach { entry ->
        planningRepository.updateMealStatus(entry.id, MealPlanStatus.COMPLETED)
        mealPlansUpdated++
      }
    }

    // 5. Persist Completed Session + Post-Cook Feedback Record
    val completedSession = session.copy(
      status = CookingSessionStatus.COMPLETED,
      completedAtMillis = now,
      lastActiveAtMillis = now,
      actualTotalMinutes = actualTotalMinutes,
      servings = actualServings,
      userRating = safeRating,
      difficultyFeedback = difficultyFeedback,
      postCookNotes = cookingNotes.trim(),
      recordedModifications = modifications.trim(),
      recordedSubstitutions = substitutions.trim(),
      completionPhotoUri = photoUri,
    )
    cookingDao.upsertSession(completedSession.toEntity())
    cookingDao.deleteTimersForSession(session.sessionId)

    val feedback = CookingFeedbackRecord(
      id = "cfb_${UUID.randomUUID().toString().take(8)}",
      sessionId = session.sessionId,
      recipeId = recipe.id,
      recipeTitle = recipe.title,
      rating = safeRating,
      difficultyFeedback = difficultyFeedback,
      actualTotalMinutes = actualTotalMinutes,
      actualServings = actualServings,
      cookingNotes = cookingNotes.trim(),
      modifications = modifications.trim(),
      substitutions = substitutions.trim(),
      photoUri = photoUri,
      savedPersonalImprovementRecipeId = savedRecipeId,
      createdAtMillis = now,
    )
    cookingDao.upsertFeedback(feedback.toEntity())

    // 6. Explicit Feedback to Personalization Learning Engine
    if (personalizationRepository != null) {
      personalizationRepository.recordBehavioralSignal(
        signalType = BehavioralSignalType.RECIPE_COOKED,
        targetKey = recipe.id,
        targetLabel = recipe.title,
        cuisine = recipe.cuisine,
        mealType = recipe.mealType,
        durationMinutes = actualTotalMinutes ?: recipe.totalMinutes,
        privacySettings = privacySettings,
      )
      if (safeRating >= 4) {
        personalizationRepository.setRecommendationFeedback(
          recipeId = recipe.id,
          sentiment = 1,
          note = "Rated $safeRating/5 in Guided Cooking (${difficultyFeedback.label})",
        )
      } else if (safeRating <= 2) {
        personalizationRepository.setRecommendationFeedback(
          recipeId = recipe.id,
          sentiment = -1,
          note = "Rated $safeRating/5 in Guided Cooking (${difficultyFeedback.label})",
        )
      }
    }

    // 7. Authorized Household Activity Log
    var loggedHousehold = false
    if (shareToHouseholdActivity && session.workspaceId != null && householdRepository != null) {
      val perm = if (actorUserId != null) {
        householdRepository.checkPermission(session.workspaceId, actorUserId, KitchenPermission.EDIT_MEAL_PLAN).allowed
      } else true
      if (perm) {
        householdRepository.logSharedActivity(
          householdId = session.workspaceId,
          category = HouseholdActivityCategory.MEAL_PLAN,
          actorMemberId = actorUserId ?: "local",
          actorName = actorName ?: "Member",
          title = "Completed cooking recipe",
          summary = "${actorName ?: "Member"} finished cooking \"${recipe.title}\" (${actualServings} servings, rated $safeRating/5).",
          targetResourceId = recipe.id,
          targetResourceType = "RECIPE",
        )
        loggedHousehold = true
      }
    }

    val summary = buildString {
      append("Completed \"${recipe.title}\" ($safeRating/5).")
      if (deductedCount > 0) append(" Deducted $deductedCount pantry item(s).")
      if (leftoverSaved > 0) append(" Saved leftover record.")
      if (mealPlansUpdated > 0) append(" Updated today's meal plan.")
    }

    return CompleteCookingOutcome(
      completedSession = completedSession,
      feedbackRecord = feedback,
      deductedInventoryCount = deductedCount,
      savedLeftoverCount = leftoverSaved,
      updatedMealPlanCount = mealPlansUpdated,
      savedPersonalRecipeId = savedRecipeId,
      loggedToHousehold = loggedHousehold,
      statusMessage = summary,
    )
  }

  private fun CookingSessionEntity.toDomain(): CookingSessionState {
    val notesMapRaw = runCatching { stepNotesAdapter.fromJson(stepNotesJson) }.getOrNull().orEmpty()
    val notesIntMap = notesMapRaw.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }.toMap()
    return CookingSessionState(
      sessionId = sessionId,
      recipeId = recipeId,
      recipeTitle = recipeTitle,
      status = runCatching { CookingSessionStatus.valueOf(status) }.getOrDefault(CookingSessionStatus.ACTIVE),
      currentStepIndex = currentStepIndex,
      servings = servings,
      completedStepNumbers = completedStepsJoined.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet(),
      checkedIngredientIds = checkedIngredientsJoined.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
      checkedEquipment = checkedEquipmentJoined.split("||").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
      checkedPrepTasks = checkedPrepTasksJoined.split("||").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
      stepNotes = notesIntMap,
      instructionDetailLevel = runCatching { InstructionDetailLevel.valueOf(instructionDetailLevel) }
        .getOrDefault(InstructionDetailLevel.STANDARD),
      highContrastCooking = highContrastCooking,
      cookingTextScale = cookingTextScale,
      reducedMotion = reducedMotion,
      keepScreenAwake = keepScreenAwake,
      workspaceId = workspaceId,
      sessionStartedAtMillis = sessionStartedAtMillis,
      lastActiveAtMillis = lastActiveAtMillis,
      completedAtMillis = completedAtMillis,
      actualTotalMinutes = actualTotalMinutes,
      userRating = userRating,
      difficultyFeedback = difficultyFeedback?.let {
        runCatching { CookingDifficultyFeedback.valueOf(it) }.getOrNull()
      },
      postCookNotes = postCookNotes,
      recordedModifications = recordedModifications,
      recordedSubstitutions = recordedSubstitutions,
      completionPhotoUri = completionPhotoUri,
    )
  }

  private fun CookingSessionState.toEntity() = CookingSessionEntity(
    sessionId = sessionId,
    recipeId = recipeId,
    recipeTitle = recipeTitle,
    status = status.name,
    currentStepIndex = currentStepIndex,
    servings = servings,
    completedStepsJoined = completedStepNumbers.sorted().joinToString(","),
    checkedIngredientsJoined = checkedIngredientIds.joinToString(","),
    checkedEquipmentJoined = checkedEquipment.joinToString("||"),
    checkedPrepTasksJoined = checkedPrepTasks.joinToString("||"),
    stepNotesJson = stepNotesAdapter.toJson(stepNotes.mapKeys { it.key.toString() }),
    instructionDetailLevel = instructionDetailLevel.name,
    highContrastCooking = highContrastCooking,
    cookingTextScale = cookingTextScale,
    reducedMotion = reducedMotion,
    keepScreenAwake = keepScreenAwake,
    workspaceId = workspaceId,
    sessionStartedAtMillis = sessionStartedAtMillis,
    lastActiveAtMillis = lastActiveAtMillis,
    completedAtMillis = completedAtMillis,
    actualTotalMinutes = actualTotalMinutes,
    userRating = userRating,
    difficultyFeedback = difficultyFeedback?.name,
    postCookNotes = postCookNotes,
    recordedModifications = recordedModifications,
    recordedSubstitutions = recordedSubstitutions,
    completionPhotoUri = completionPhotoUri,
  )

  private fun CookingTimerEntity.toDomain() = CookingTimer(
    id = id,
    sessionId = sessionId,
    label = label,
    stepNumber = stepNumber,
    stepTitle = stepTitle,
    remainingSeconds = remainingSeconds,
    totalSeconds = totalSeconds,
    isRunning = isRunning,
    isCompleted = isCompleted,
    targetEndEpochMs = targetEndEpochMs,
    createdAtMillis = createdAtMillis,
    completedAtMillis = completedAtMillis,
  )

  private fun CookingTimer.toEntity() = CookingTimerEntity(
    id = id,
    sessionId = sessionId,
    label = label,
    stepNumber = stepNumber,
    stepTitle = stepTitle,
    remainingSeconds = remainingSeconds,
    totalSeconds = totalSeconds,
    isRunning = isRunning,
    isCompleted = isCompleted,
    targetEndEpochMs = targetEndEpochMs,
    createdAtMillis = createdAtMillis,
    completedAtMillis = completedAtMillis,
  )

  private fun CookingSessionFeedbackEntity.toDomain() = CookingFeedbackRecord(
    id = id,
    sessionId = sessionId,
    recipeId = recipeId,
    recipeTitle = recipeTitle,
    rating = rating,
    difficultyFeedback = runCatching { CookingDifficultyFeedback.valueOf(difficultyFeedback) }
      .getOrDefault(CookingDifficultyFeedback.JUST_RIGHT),
    actualTotalMinutes = actualTotalMinutes,
    actualServings = actualServings,
    cookingNotes = cookingNotes,
    modifications = modifications,
    substitutions = substitutions,
    photoUri = photoUri,
    savedPersonalImprovementRecipeId = savedPersonalImprovementRecipeId,
    createdAtMillis = createdAtMillis,
  )

  private fun CookingFeedbackRecord.toEntity() = CookingSessionFeedbackEntity(
    id = id,
    sessionId = sessionId,
    recipeId = recipeId,
    recipeTitle = recipeTitle,
    rating = rating,
    difficultyFeedback = difficultyFeedback.name,
    actualTotalMinutes = actualTotalMinutes,
    actualServings = actualServings,
    cookingNotes = cookingNotes,
    modifications = modifications,
    substitutions = substitutions,
    photoUri = photoUri,
    savedPersonalImprovementRecipeId = savedPersonalImprovementRecipeId,
    createdAtMillis = createdAtMillis,
  )
}
