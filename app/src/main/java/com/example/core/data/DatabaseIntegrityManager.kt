package com.example.core.data

import androidx.room.withTransaction
import com.example.core.database.ZestoryDatabase
import com.example.core.model.DatabaseIntegrityReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Inspects local Room database health, schema version, record counts, orphan relations,
 * pending sync queues, and unresolved conflicts, with safe non-destructive repair support.
 */
class DatabaseIntegrityManager(
  private val database: ZestoryDatabase,
) {
  suspend fun runIntegrityInspection(nowMs: Long = System.currentTimeMillis()): DatabaseIntegrityReport =
    withContext(Dispatchers.IO) {
      val dao = database.dataManagementDao()
    val inventoryCount = dao.countActiveInventoryEntries()
    val batchesCount = dao.countActiveInventoryBatches()
    val savedCount = dao.countSavedRecipes()
    val createdCount = dao.countCreatedRecipes()
    val shoppingListsCount = dao.countActiveShoppingLists()
    val mealPlansCount = dao.countMealPlans()
    val cookingCount = dao.countCookingSessions()
    val wasteCount = dao.countWasteRecords()
    val householdCount = dao.countHouseholds()

    val orphanBatches = dao.countOrphanBatches()
    val orphanCollectionRefs = dao.countOrphanCollectionRefs()
    val pendingSync = dao.countPendingSync()
    val tombstones = dao.getTombstonesOnce().size
    val unresolvedConflicts = dao.countUnresolvedConflicts()

    val countsByArea = linkedMapOf(
      "Inventory Items" to inventoryCount,
      "Inventory Batches" to batchesCount,
      "Saved Recipes" to savedCount,
      "Studio Recipes" to createdCount,
      "Shopping Lists" to shoppingListsCount,
      "Meal Plans" to mealPlansCount,
      "Cooking Sessions" to cookingCount,
      "Waste Records" to wasteCount,
      "Households" to householdCount,
    )
    val total = countsByArea.values.sum()
    val passed = orphanBatches == 0 && orphanCollectionRefs == 0
    val dbVersion = database.openHelper.readableDatabase.version
    val summary = if (passed) {
      "Database integrity healthy (Schema v$dbVersion • $total active records • 0 orphan links)."
    } else {
      "Detected $orphanBatches orphan batch(es) and $orphanCollectionRefs orphan collection reference(s). Safe cleanup recommended."
    }

    return@withContext DatabaseIntegrityReport(
      databaseVersion = dbVersion,
      checkedAtMillis = nowMs,
      totalStoredRecords = total,
      countsByArea = countsByArea,
      orphanBatchCount = orphanBatches,
      orphanCollectionRefCount = orphanCollectionRefs,
      pendingSyncChangesCount = pendingSync,
      tombstoneCount = tombstones,
      unresolvedConflictCount = unresolvedConflicts,
      integrityPassed = passed,
      summaryMessage = summary,
    )
  }

  /**
   * Cleans up dangling foreign cross-references inside a Room transaction without altering valid user records.
   */
  suspend fun repairOrphanReferencesSafely(): Int {
    var repairedCount = 0
    database.withTransaction {
      val invDao = database.inventoryV2Dao()
      val validEntryIds = invDao.getEntriesOnce().map { it.id }.toSet()
      val entries = invDao.getEntriesOnce()
      // Check batches via observation list or SQL query on openHelper
      val db = database.openHelper.writableDatabase
      val batchCursor = db.query("SELECT id, inventoryItemId FROM inventory_batches")
      val orphanBatchIds = mutableListOf<String>()
      batchCursor.use { c ->
        while (c.moveToNext()) {
          val id = c.getString(0)
          val itemId = c.getString(1)
          if (itemId !in validEntryIds) {
            orphanBatchIds.add(id)
          }
        }
      }
      orphanBatchIds.forEach { bid ->
        invDao.deleteBatch(bid)
        repairedCount++
      }

      val savedDao = database.savedRecipeDao()
      val validColCursor = db.query("SELECT id FROM recipe_collections")
      val validColIds = mutableSetOf<String>()
      validColCursor.use { c ->
        while (c.moveToNext()) validColIds.add(c.getString(0))
      }
      val refCursor = db.query("SELECT collectionId, recipeId FROM collection_recipe_cross_ref")
      val orphanRefs = mutableListOf<Pair<String, String>>()
      refCursor.use { c ->
        while (c.moveToNext()) {
          val cid = c.getString(0)
          val rid = c.getString(1)
          if (cid !in validColIds) orphanRefs.add(cid to rid)
        }
      }
      orphanRefs.forEach { (cid, rid) ->
        savedDao.removeRecipeFromCollection(cid, rid)
        repairedCount++
      }
      entries.size // ensure reference held cleanly
    }
    return repairedCount
  }

  data class StorageFootprintInfo(
    val databaseSizeBytes: Long,
    val freeStorageMb: Long,
    val isLowStorage: Boolean,
  )

  fun inspectStorageFootprint(context: android.content.Context): StorageFootprintInfo {
    val dbPath = context.getDatabasePath("zestory_local.db")
    val walPath = java.io.File("${dbPath.absolutePath}-wal")
    val shmPath = java.io.File("${dbPath.absolutePath}-shm")
    val totalDbBytes = listOf(dbPath, walPath, shmPath).sumOf { if (it.exists()) it.length() else 0L }
    val freeMb = runCatching {
      val stat = android.os.StatFs(context.filesDir.absolutePath)
      (stat.availableBytes / (1024L * 1024L)).coerceAtLeast(0L)
    }.getOrDefault(2048L)
    return StorageFootprintInfo(
      databaseSizeBytes = totalDbBytes,
      freeStorageMb = freeMb,
      isLowStorage = freeMb < com.example.core.common.DeviceCapabilityMonitor.LOW_STORAGE_THRESHOLD_MB,
    )
  }
}
