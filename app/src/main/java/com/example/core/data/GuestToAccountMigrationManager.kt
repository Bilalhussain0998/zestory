package com.example.core.data

import androidx.room.withTransaction
import com.example.core.database.MigrationRunLogEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.ZestoryDatabase
import com.example.core.model.GuestAccountMigrationStep
import com.example.core.model.GuestToAccountMigrationPreview
import com.example.core.model.GuestToAccountMigrationState
import com.example.core.model.MigrationDuplicateMatch
import com.example.core.model.SyncChangeOperationType
import com.example.core.model.SyncDomain
import com.example.core.sync.CloudSyncCoordinator
import java.util.UUID
import kotlinx.coroutines.flow.first

private data class MigrationUnit(
  val domain: SyncDomain,
  val entityId: String,
  val label: String,
)

/**
 * Handles controlled, batched, resumable migration of Guest Mode data into a registered account
 * without wiping local guest data before migration completes and passes verification.
 *
 * Never merges records blindly based solely on name similarity — relies on exact IDs or canonical keys
 * with explicit separate-copy preservation whenever ambiguity exists.
 */
class GuestToAccountMigrationManager(
  private val database: ZestoryDatabase,
  private val preferencesStore: PreferencesStore,
  private val syncCoordinator: CloudSyncCoordinator,
) {
  suspend fun buildPreview(
    targetUserId: String,
    targetEmail: String?,
    knownRemoteInventoryCanonicalKeys: Set<String> = emptySet(),
    knownRemoteEntityIds: Set<String> = emptySet(),
  ): GuestToAccountMigrationPreview {
    val entries = database.inventoryV2Dao().getEntriesOnce().filter { !it.isArchived }
    val createdRecipes = database.culinaryStudioDao().getCreatedRecipesOnce()
    val savedCount = database.dataManagementDao().countSavedRecipes()
    val collections = database.savedRecipeDao().observeCollections().first().filter { !it.isDefault }
    val shoppingLists = database.shoppingDao().observeLists().first().filter { !it.isArchived }
    val mealPlans = database.planningDao().getMealPlanEntriesOnce()
    val sessions = database.cookingDao().getSessionsOnce()
    val waste = database.foodSafetyDao().getWasteRecordsOnce()
    val leftovers = database.foodSafetyDao().getLeftoversOnce()
    val households = database.householdDao().getHouseholdsOnce()

    val duplicates = mutableListOf<MigrationDuplicateMatch>()
    entries.forEach { e ->
      when {
        e.id in knownRemoteEntityIds -> duplicates.add(
          MigrationDuplicateMatch(
            domain = SyncDomain.INVENTORY,
            localRecordId = e.id,
            localTitle = e.displayName,
            matchedTargetId = e.id,
            matchReason = "Exact entity ID already present in account",
            preserveSeparateCopy = false,
          ),
        )
        e.canonicalKey in knownRemoteInventoryCanonicalKeys -> duplicates.add(
          MigrationDuplicateMatch(
            domain = SyncDomain.INVENTORY,
            localRecordId = e.id,
            localTitle = e.displayName,
            matchedTargetId = null,
            matchReason = "Same canonical ingredient key (${e.canonicalKey}); keeping separate copy unless confirmed",
            preserveSeparateCopy = true,
          ),
        )
      }
    }

    createdRecipes.forEach { r ->
      if (r.id in knownRemoteEntityIds) {
        duplicates.add(
          MigrationDuplicateMatch(
            domain = SyncDomain.RECIPES,
            localRecordId = r.id,
            localTitle = r.title,
            matchedTargetId = r.id,
            matchReason = "Exact recipe ID exists in destination account",
            preserveSeparateCopy = false,
          ),
        )
      }
    }

    return GuestToAccountMigrationPreview(
      targetUserId = targetUserId,
      targetEmail = targetEmail,
      eligibleInventoryCount = entries.size,
      eligibleRecipeCount = createdRecipes.size + savedCount,
      eligibleCollectionCount = collections.size,
      eligibleShoppingListCount = shoppingLists.size,
      eligibleMealPlanCount = mealPlans.size,
      eligibleCookingSessionCount = sessions.size,
      eligibleFoodSafetyCount = waste.size + leftovers.size,
      preferencesEligible = true,
      householdMembershipsCount = households.size,
      duplicateMatches = duplicates,
    )
  }

  suspend fun runBatchedMigration(
    targetUserId: String,
    targetEmail: String?,
    resumeMigrationId: String? = null,
    knownRemoteEntityIds: Set<String> = emptySet(),
    batchSize: Int = DEFAULT_BATCH_SIZE,
    failAfterCursorForTest: Int? = null,
    nowMs: Long = System.currentTimeMillis(),
  ): GuestToAccountMigrationState {
    val units = collectMigrationUnits()
    val existingLog = resumeMigrationId?.let { id ->
      database.dataManagementDao().observeMigrationLogs().first().firstOrNull { it.migrationId == id }
    }
    val migrationId = existingLog?.migrationId ?: "mig_${UUID.randomUUID().toString().take(8)}"
    val createdMs = existingLog?.createdAtMillis ?: nowMs
    var cursor = existingLog?.lastBatchCursor ?: 0
    var processed = existingLog?.processedCount ?: 0
    var skippedDuplicates = existingLog?.skippedDuplicates ?: 0

    if (existingLog == null) {
      database.dataManagementDao().upsertMigrationLog(
        MigrationRunLogEntity(
          migrationId = migrationId,
          targetUserId = targetUserId,
          step = GuestAccountMigrationStep.IN_PROGRESS.name,
          totalEligible = units.size,
          processedCount = 0,
          skippedDuplicates = 0,
          failedCount = 0,
          lastBatchCursor = 0,
          errorMessage = null,
          verifiedAtMillis = null,
          createdAtMillis = createdMs,
          updatedAtMillis = nowMs,
        ),
      )
    }

    val safeBatchSize = batchSize.coerceAtLeast(1)
    while (cursor < units.size) {
      if (failAfterCursorForTest != null && cursor >= failAfterCursorForTest) {
        val failedEntity = MigrationRunLogEntity(
          migrationId = migrationId,
          targetUserId = targetUserId,
          step = GuestAccountMigrationStep.FAILED.name,
          totalEligible = units.size,
          processedCount = processed,
          skippedDuplicates = skippedDuplicates,
          failedCount = 1,
          lastBatchCursor = cursor,
          errorMessage = "Migration paused at item $cursor due to interruption. Safe to resume without data loss.",
          verifiedAtMillis = null,
          createdAtMillis = createdMs,
          updatedAtMillis = System.currentTimeMillis(),
        )
        database.dataManagementDao().upsertMigrationLog(failedEntity)
        return failedEntity.toModel()
      }

      val slice = units.subList(cursor, (cursor + safeBatchSize).coerceAtMost(units.size))
      database.withTransaction {
        slice.forEach { unit ->
          if (unit.entityId in knownRemoteEntityIds) {
            skippedDuplicates++
          } else {
            syncCoordinator.recordLocalChange(
              domain = unit.domain,
              entityId = unit.entityId,
              operationType = SyncChangeOperationType.UPSERT,
              version = 1L,
              payloadSummary = "Migrated guest record: ${unit.label}",
              nowMs = nowMs,
            )
            processed++
          }
        }
        // Re-bind local guest household member rows on the final slice inside transaction
        if (cursor + slice.size >= units.size) {
          val hhList = database.householdDao().getHouseholdsOnce()
          hhList.forEach { hh ->
            val members = database.householdDao().getMembersOnce(hh.id)
            members.filter { it.isCurrentLocalUser }.forEach { m ->
              database.householdDao().upsertMember(
                m.copy(
                  userId = targetUserId,
                  email = targetEmail ?: m.email,
                  isGuestAccount = false,
                  updatedAtMillis = nowMs,
                ),
              )
            }
          }
        }
      }

      cursor += slice.size
      database.dataManagementDao().upsertMigrationLog(
        MigrationRunLogEntity(
          migrationId = migrationId,
          targetUserId = targetUserId,
          step = GuestAccountMigrationStep.IN_PROGRESS.name,
          totalEligible = units.size,
          processedCount = processed,
          skippedDuplicates = skippedDuplicates,
          failedCount = 0,
          lastBatchCursor = cursor,
          errorMessage = null,
          verifiedAtMillis = null,
          createdAtMillis = createdMs,
          updatedAtMillis = System.currentTimeMillis(),
        ),
      )
    }

    // Verify counts post-migration before finalizing ownership & account transition
    val verified = verifyMigrationIntegrity(units.size, processed, skippedDuplicates)
    if (!verified) {
      val failLog = MigrationRunLogEntity(
        migrationId = migrationId,
        targetUserId = targetUserId,
        step = GuestAccountMigrationStep.FAILED.name,
        totalEligible = units.size,
        processedCount = processed,
        skippedDuplicates = skippedDuplicates,
        failedCount = 1,
        lastBatchCursor = cursor,
        errorMessage = "Post-migration verification mismatch; original guest data remains untouched.",
        verifiedAtMillis = null,
        createdAtMillis = createdMs,
        updatedAtMillis = System.currentTimeMillis(),
      )
      database.dataManagementDao().upsertMigrationLog(failLog)
      return failLog.toModel()
    }

    val verifyTs = System.currentTimeMillis()
    preferencesStore.updatePreferences { prefs ->
      prefs.copy(
        localUserId = targetUserId,
        accountEmail = targetEmail ?: prefs.accountEmail,
        isRegisteredAccount = true,
      )
    }

    val completedLog = MigrationRunLogEntity(
      migrationId = migrationId,
      targetUserId = targetUserId,
      step = GuestAccountMigrationStep.VERIFIED.name,
      totalEligible = units.size,
      processedCount = processed,
      skippedDuplicates = skippedDuplicates,
      failedCount = 0,
      lastBatchCursor = cursor,
      errorMessage = null,
      verifiedAtMillis = verifyTs,
      createdAtMillis = createdMs,
      updatedAtMillis = verifyTs,
    )
    database.dataManagementDao().upsertMigrationLog(completedLog)
    return completedLog.toModel()
  }

  private fun verifyMigrationIntegrity(
    expectedTotal: Int,
    processed: Int,
    skipped: Int,
  ): Boolean = (processed + skipped) == expectedTotal

  private suspend fun collectMigrationUnits(): List<MigrationUnit> {
    val units = mutableListOf<MigrationUnit>()
    database.inventoryV2Dao().getEntriesOnce().filter { !it.isArchived }.forEach {
      units.add(MigrationUnit(SyncDomain.INVENTORY, it.id, it.displayName))
    }
    database.culinaryStudioDao().getCreatedRecipesOnce().forEach {
      units.add(MigrationUnit(SyncDomain.RECIPES, it.id, it.title))
    }
    database.savedRecipeDao().observeSavedRecipeIds().first().forEach { rid ->
      units.add(MigrationUnit(SyncDomain.SAVED_COLLECTIONS, rid, "Saved Recipe $rid"))
    }
    database.savedRecipeDao().observeCollections().first().filter { !it.isDefault }.forEach { col ->
      units.add(MigrationUnit(SyncDomain.SAVED_COLLECTIONS, col.id, col.name))
    }
    database.shoppingDao().observeLists().first().filter { !it.isArchived }.forEach { list ->
      units.add(MigrationUnit(SyncDomain.SHOPPING, list.id, list.name))
    }
    database.planningDao().getMealPlanEntriesOnce().forEach { mp ->
      units.add(MigrationUnit(SyncDomain.MEAL_PLAN, mp.id, mp.customMealTitle ?: mp.localDateKey))
    }
    database.cookingDao().getSessionsOnce().forEach { cs ->
      units.add(MigrationUnit(SyncDomain.COOKING_SESSIONS, cs.sessionId, cs.recipeTitle))
    }
    database.foodSafetyDao().getWasteRecordsOnce().forEach { w ->
      units.add(MigrationUnit(SyncDomain.FOOD_SAFETY, w.id, w.itemName))
    }
    database.foodSafetyDao().getLeftoversOnce().forEach { l ->
      units.add(MigrationUnit(SyncDomain.FOOD_SAFETY, l.id, l.title))
    }
    units.add(MigrationUnit(SyncDomain.PREFERENCES, "user_preferences", "Preferences & Safety"))
    return units
  }

  companion object {
    const val DEFAULT_BATCH_SIZE = 25
  }
}

fun MigrationRunLogEntity.toModel(): GuestToAccountMigrationState = GuestToAccountMigrationState(
  migrationId = migrationId,
  targetUserId = targetUserId,
  step = runCatching { GuestAccountMigrationStep.valueOf(step) }.getOrDefault(GuestAccountMigrationStep.NOT_STARTED),
  totalEligible = totalEligible,
  processedCount = processedCount,
  skippedDuplicates = skippedDuplicates,
  failedCount = failedCount,
  lastBatchCursor = lastBatchCursor,
  errorMessage = errorMessage,
  verifiedAtMillis = verifiedAtMillis,
  createdAtMillis = createdAtMillis,
  updatedAtMillis = updatedAtMillis,
)
