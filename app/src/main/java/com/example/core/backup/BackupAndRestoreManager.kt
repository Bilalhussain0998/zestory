package com.example.core.backup

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import com.example.core.database.BackupMetadataEntity
import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.CookingSessionEntity
import com.example.core.database.CreatedRecipeEntity
import com.example.core.database.InventoryBatchEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.KitchenTaskEntity
import com.example.core.database.LeftoverRecordEntity
import com.example.core.database.MealPlanEntryEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.database.StorageLocationEntity
import com.example.core.database.WasteRecordEntity
import com.example.core.database.ZestoryDatabase
import com.example.core.model.AllergyOption
import com.example.core.model.BackupCategory
import com.example.core.model.BackupMetadata
import com.example.core.model.DietaryTag
import com.example.core.model.MeasurementSystem
import com.example.core.model.RestoreExecutionResult
import com.example.core.model.RestorePreviewReport
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.first

data class SerializedBackupDocument(
  val backupId: String,
  val schemaVersion: Int,
  val createdAtMillis: Long,
  val checksumSha256: String,
  val isEncrypted: Boolean,
  val rawFileText: String,
  val recordCounts: Map<String, Int>,
)

/**
 * Local-first Backup & Restore engine creating SHA-256 verified, schema-versioned
 * snapshots (optionally encrypted via PBKDF2 + AES-GCM) with SAF read/write and selective
 * transactional Room restore.
 */
class BackupAndRestoreManager(
  private val context: Context?,
  private val database: ZestoryDatabase,
  private val preferencesStore: PreferencesStore,
) {
  private val moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  suspend fun createBackupSnapshot(
    passphrase: String? = null,
    fileName: String = "zestory_backup_${System.currentTimeMillis()}.zestory.json",
    safUri: Uri? = null,
    nowMs: Long = System.currentTimeMillis(),
  ): SerializedBackupDocument {
    val backupId = "bak_${UUID.randomUUID().toString().take(8)}"
    val prefs = preferencesStore.preferencesFlow.first()
    val storageLocations = database.inventoryV2Dao().getStorageLocationsOnce()
    val inventoryEntries = database.inventoryV2Dao().getEntriesOnce()
    val inventoryBatches = database.inventoryV2Dao().observeBatches().first()
    val savedIds = database.savedRecipeDao().observeSavedRecipeIds().first()
    val collections = database.savedRecipeDao().observeCollections().first()
    val collectionRefs = database.savedRecipeDao().observeCollectionRefs().first()
    val createdRecipes = database.culinaryStudioDao().getCreatedRecipesOnce()
    val shoppingLists = database.shoppingDao().observeLists().first()
    val shoppingItems = database.shoppingDao().observeAllItems().first()
    val mealPlans = database.planningDao().getMealPlanEntriesOnce()
    val kitchenTasks = database.planningDao().observeKitchenTasks().first()
    val sessions = database.cookingDao().getSessionsOnce()
    val wasteRecords = database.foodSafetyDao().getWasteRecordsOnce()
    val leftovers = database.foodSafetyDao().getLeftoversOnce()

    val counts = linkedMapOf(
      BackupCategory.INVENTORY.name to inventoryEntries.size,
      BackupCategory.RECIPES.name to (createdRecipes.size + savedIds.size),
      BackupCategory.SHOPPING.name to shoppingLists.size,
      BackupCategory.MEAL_PLANS.name to mealPlans.size,
      BackupCategory.COOKING_SESSIONS.name to sessions.size,
      BackupCategory.FOOD_SAFETY.name to (wasteRecords.size + leftovers.size),
      BackupCategory.PREFERENCES.name to 1,
    )

    val dataMap = mapOf(
      "storageLocations" to storageLocations.map {
        mapOf(
          "id" to it.id, "name" to it.name, "type" to it.type, "parentLocationId" to it.parentLocationId,
          "userCapacityNote" to it.userCapacityNote, "userCapacityMaxItems" to it.userCapacityMaxItems,
          "isDefault" to it.isDefault, "createdAtMillis" to it.createdAtMillis,
        )
      },
      "inventoryEntries" to inventoryEntries.map {
        mapOf(
          "id" to it.id, "canonicalKey" to it.canonicalKey, "displayName" to it.displayName,
          "category" to it.category, "subCategory" to it.subCategory, "customCategoryLabel" to it.customCategoryLabel,
          "tagsJoined" to it.tagsJoined, "minimumStockQuantity" to it.minimumStockQuantity,
          "minimumStockUnit" to it.minimumStockUnit, "preferredRestockQuantity" to it.preferredRestockQuantity,
          "preferredRestockUnit" to it.preferredRestockUnit, "notes" to it.notes,
          "primaryStorageId" to it.primaryStorageId, "isArchived" to it.isArchived,
          "syncState" to it.syncState, "createdAtMillis" to it.createdAtMillis, "updatedAtMillis" to it.updatedAtMillis,
          "workspaceId" to it.workspaceId, "version" to it.version,
        )
      },
      "inventoryBatches" to inventoryBatches.map {
        mapOf(
          "id" to it.id, "inventoryItemId" to it.inventoryItemId, "batchLabel" to it.batchLabel,
          "quantity" to it.quantity, "unit" to it.unit, "storageLocationId" to it.storageLocationId,
          "expiryDateMillis" to it.expiryDateMillis, "isOpened" to it.isOpened,
          "freshnessStatus" to it.freshnessStatus, "source" to it.source,
          "verificationStatus" to it.verificationStatus, "isArchived" to it.isArchived,
          "createdAtMillis" to it.createdAtMillis, "updatedAtMillis" to it.updatedAtMillis,
        )
      },
      "savedRecipeIds" to savedIds,
      "collections" to collections.map {
        mapOf(
          "id" to it.id, "name" to it.name, "isDefault" to it.isDefault,
          "createdAtMillis" to it.createdAtMillis, "description" to it.description,
          "sortOrder" to it.sortOrder, "isCurated" to it.isCurated,
          "isSharedWithHousehold" to it.isSharedWithHousehold, "updatedAtMillis" to it.updatedAtMillis,
        )
      },
      "collectionRefs" to collectionRefs.map { mapOf("collectionId" to it.collectionId, "recipeId" to it.recipeId) },
      "createdRecipes" to createdRecipes.map {
        mapOf(
          "id" to it.id, "title" to it.title, "recipeJson" to it.recipeJson,
          "provenanceType" to it.provenanceType, "originalRecipeId" to it.originalRecipeId,
          "sourceAttribution" to it.sourceAttribution, "isSaved" to it.isSaved,
          "createdAtMillis" to it.createdAtMillis, "updatedAtMillis" to it.updatedAtMillis,
        )
      },
      "shoppingLists" to shoppingLists.map {
        mapOf(
          "id" to it.id, "name" to it.name, "templateType" to it.templateType,
          "createdAtMillis" to it.createdAtMillis, "isArchived" to it.isArchived,
          "isTemplate" to it.isTemplate, "budgetLimit" to it.budgetLimit,
          "notes" to it.notes, "updatedAtMillis" to it.updatedAtMillis, "workspaceId" to it.workspaceId,
          "version" to it.version,
        )
      },
      "shoppingItems" to shoppingItems.map {
        mapOf(
          "id" to it.id, "listId" to it.listId, "name" to it.name,
          "normalizedKey" to it.normalizedKey, "quantity" to it.quantity,
          "category" to it.category, "sourceRecipeTitle" to it.sourceRecipeTitle,
          "isChecked" to it.isChecked, "unit" to it.unit, "notes" to it.notes,
          "updatedAtMillis" to it.updatedAtMillis, "version" to it.version,
        )
      },
      "mealPlans" to mealPlans.map {
        mapOf(
          "id" to it.id, "localDateKey" to it.localDateKey, "slotType" to it.slotType,
          "customSlotLabel" to it.customSlotLabel, "recipeId" to it.recipeId,
          "customMealTitle" to it.customMealTitle, "notes" to it.notes,
          "servings" to it.servings, "status" to it.status, "repeatType" to it.repeatType,
          "isLeftoverReuse" to it.isLeftoverReuse, "sortOrder" to it.sortOrder,
          "createdAtMillis" to it.createdAtMillis, "updatedAtMillis" to it.updatedAtMillis,
          "workspaceId" to it.workspaceId, "version" to it.version,
        )
      },
      "kitchenTasks" to kitchenTasks.map {
        mapOf(
          "id" to it.id, "title" to it.title, "notes" to it.notes, "type" to it.type,
          "priority" to it.priority, "localDateKey" to it.localDateKey,
          "dueAtMillis" to it.dueAtMillis, "recurrenceRule" to it.recurrenceRule,
          "isCompleted" to it.isCompleted, "createdAtMillis" to it.createdAtMillis,
          "updatedAtMillis" to it.updatedAtMillis, "workspaceId" to it.workspaceId,
        )
      },
      "cookingSessions" to sessions.map {
        mapOf(
          "sessionId" to it.sessionId, "recipeId" to it.recipeId, "recipeTitle" to it.recipeTitle,
          "status" to it.status, "currentStepIndex" to it.currentStepIndex,
          "servings" to it.servings, "completedStepsJoined" to it.completedStepsJoined,
          "sessionStartedAtMillis" to it.sessionStartedAtMillis, "lastActiveAtMillis" to it.lastActiveAtMillis,
          "completedAtMillis" to it.completedAtMillis, "postCookNotes" to it.postCookNotes,
        )
      },
      "wasteRecords" to wasteRecords.map {
        mapOf(
          "id" to it.id, "itemName" to it.itemName, "canonicalKey" to it.canonicalKey,
          "category" to it.category, "reason" to it.reason, "disposedQuantity" to it.disposedQuantity,
          "unit" to it.unit, "estimatedFinancialLoss" to it.estimatedFinancialLoss,
          "currencySymbol" to it.currencySymbol, "isFinancialImpactEstimate" to it.isFinancialImpactEstimate,
          "isUserConfirmed" to it.isUserConfirmed, "notes" to it.notes, "recordedAtMillis" to it.recordedAtMillis,
        )
      },
      "leftovers" to leftovers.map {
        mapOf(
          "id" to it.id, "title" to it.title, "preparedAtMillis" to it.preparedAtMillis,
          "storageLocationId" to it.storageLocationId, "storageMethod" to it.storageMethod,
          "containerInfo" to it.containerInfo, "initialServings" to it.initialServings,
          "remainingServings" to it.remainingServings, "unit" to it.unit,
          "isConfirmedConsumed" to it.isConfirmedConsumed, "isConfirmedDiscarded" to it.isConfirmedDiscarded,
          "reheatingHistoryJson" to it.reheatingHistoryJson, "handlingGuidanceNote" to it.handlingGuidanceNote,
          "updatedAtMillis" to it.updatedAtMillis,
        )
      },
      // Sanitized preferences — NO auth tokens, session secrets, or password hashes included
      "preferences" to mapOf(
        "preferredName" to prefs.preferredName,
        "languageCode" to prefs.languagePreferences.languageCode,
        "regionCode" to prefs.regionalPreferences.countryCode,
        "measurementSystem" to prefs.localizationPreferences.measurementSystem.name,
        "allergies" to prefs.allergies.map { it.name },
        "strictDietaryTags" to prefs.strictDietaryTags.map { it.name },
        "flexibleDietaryTags" to prefs.flexibleDietaryTags.map { it.name },
        "favoriteCuisines" to prefs.favoriteCuisines.toList(),
        "lastModifiedEpochMs" to prefs.lastModifiedEpochMs,
      ),
    )

    val canonicalDataJson = mapAdapter.toJson(dataMap)
    val checksum = sha256Hex(canonicalDataJson)
    val useEncryption = !passphrase.isNullOrBlank()

    val envelope = if (useEncryption) {
      val encrypted = encryptPayload(canonicalDataJson, passphrase)
      mapOf(
        "format" to BACKUP_FORMAT_MAGIC,
        "backupId" to backupId,
        "schemaVersion" to CURRENT_BACKUP_SCHEMA_VERSION,
        "createdAtMillis" to nowMs,
        "checksumSha256" to checksum,
        "isEncrypted" to true,
        "recordCounts" to counts,
        "cipherAlgo" to "PBKDF2WithHmacSHA256+AES/GCM/NoPadding",
        "encryptedPayload" to encrypted,
      )
    } else {
      mapOf(
        "format" to BACKUP_FORMAT_MAGIC,
        "backupId" to backupId,
        "schemaVersion" to CURRENT_BACKUP_SCHEMA_VERSION,
        "createdAtMillis" to nowMs,
        "checksumSha256" to checksum,
        "isEncrypted" to false,
        "recordCounts" to counts,
        "data" to dataMap,
      )
    }

    val rawJson = mapAdapter.toJson(envelope)
    val locationDesc = safUri?.toString() ?: "local_memory_snapshot"
    if (safUri != null && context != null) {
      context.contentResolver.openOutputStream(safUri)?.use { out ->
        out.write(rawJson.toByteArray(StandardCharsets.UTF_8))
      }
    }

    database.dataManagementDao().upsertBackupMetadata(
      BackupMetadataEntity(
        backupId = backupId,
        fileName = fileName,
        uriOrPath = locationDesc,
        schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION,
        createdAtMillis = nowMs,
        recordCountsJson = mapAdapter.toJson(counts),
        checksumSha256 = checksum,
        isEncrypted = useEncryption,
        backupLocationType = if (safUri != null) "Local Device File (SAF)" else "Local Verified Snapshot",
        isVerified = true,
      ),
    )

    preferencesStore.updatePreferences { cur ->
      cur.copy(privacyAndLearningSettings = cur.privacyAndLearningSettings.copy(lastBackupAtMillis = nowMs))
    }

    return SerializedBackupDocument(
      backupId = backupId,
      schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION,
      createdAtMillis = nowMs,
      checksumSha256 = checksum,
      isEncrypted = useEncryption,
      rawFileText = rawJson,
      recordCounts = counts,
    )
  }

  fun readSafUriText(uri: Uri): String? {
    val result = com.example.core.security.FileAndImportSecurityValidator.readBoundedUtf8Text(
      context = context,
      uri = uri,
      maxBytes = com.example.core.model.SecurityGovernanceConstants.MAX_BACKUP_BYTES,
      label = "Backup file",
    )
    return when (result) {
      is com.example.core.security.BoundedReadResult.Success -> result.text
      is com.example.core.security.BoundedReadResult.Rejected -> null
    }
  }

  suspend fun inspectBackupForRestore(
    rawText: String,
    passphrase: String? = null,
  ): RestorePreviewReport {
    val sizeErr = com.example.core.security.FileAndImportSecurityValidator.validateRawSize(
      byteCount = rawText.toByteArray(StandardCharsets.UTF_8).size.toLong(),
      maxBytes = com.example.core.model.SecurityGovernanceConstants.MAX_BACKUP_BYTES,
      label = "Backup file",
    )
    if (sizeErr != null) {
      return invalidPreview(sizeErr)
    }
    val root = runCatching { mapAdapter.fromJson(rawText) }.getOrNull()
      ?: return invalidPreview("File is not valid JSON backup data.")
    val magic = root["format"] as? String
    if (magic != BACKUP_FORMAT_MAGIC) {
      return invalidPreview("Unrecognized backup header format.")
    }
    val backupId = (root["backupId"] as? String) ?: "unknown"
    val schemaVersion = (root["schemaVersion"] as? Number)?.toInt() ?: -1
    val createdAtMillis = (root["createdAtMillis"] as? Number)?.toLong() ?: 0L
    val expectedChecksum = (root["checksumSha256"] as? String).orEmpty()
    val isEncrypted = (root["isEncrypted"] as? Boolean) ?: false
    val schemaOk = schemaVersion in 1..CURRENT_BACKUP_SCHEMA_VERSION

    val dataMap: Map<String, Any?>?
    val actualChecksum: String
    val warnings = mutableListOf<String>()

    if (isEncrypted) {
      val encBlob = root["encryptedPayload"] as? String
      if (passphrase.isNullOrBlank()) {
        return RestorePreviewReport(
          backupId = backupId,
          schemaVersion = schemaVersion,
          isSchemaCompatible = schemaOk,
          isIntegrityChecksumValid = false,
          isEncrypted = true,
          createdAtMillis = createdAtMillis,
          countsByCategory = emptyMap(),
          duplicateRecordCount = 0,
          newerLocalRecordCount = 0,
          warnings = listOf("Encrypted backup: enter your backup passphrase to decrypt and verify integrity."),
        )
      }
      val decryptedJson = encBlob?.let { runCatching { decryptPayload(it, passphrase) }.getOrNull() }
      if (decryptedJson == null) {
        return RestorePreviewReport(
          backupId = backupId,
          schemaVersion = schemaVersion,
          isSchemaCompatible = schemaOk,
          isIntegrityChecksumValid = false,
          isEncrypted = true,
          createdAtMillis = createdAtMillis,
          countsByCategory = emptyMap(),
          duplicateRecordCount = 0,
          newerLocalRecordCount = 0,
          warnings = listOf("Incorrect passphrase or tampered encrypted payload."),
        )
      }
      actualChecksum = sha256Hex(decryptedJson)
      dataMap = runCatching { mapAdapter.fromJson(decryptedJson) }.getOrNull()
    } else {
      @Suppress("UNCHECKED_CAST")
      val rawData = root["data"] as? Map<String, Any?>
      val canonical = rawData?.let { mapAdapter.toJson(it) }.orEmpty()
      actualChecksum = sha256Hex(canonical)
      dataMap = rawData
    }

    val checksumOk = expectedChecksum.isNotBlank() && expectedChecksum.equals(actualChecksum, ignoreCase = true)
    if (!checksumOk) {
      warnings.add("SHA-256 checksum mismatch: file may have been edited or corrupted.")
    }
    if (!schemaOk) {
      warnings.add("Backup schema v$schemaVersion exceeds supported version v$CURRENT_BACKUP_SCHEMA_VERSION.")
    }

    val invList = (dataMap?.get("inventoryEntries") as? List<*>).orEmpty()
    val recipeList = (dataMap?.get("createdRecipes") as? List<*>).orEmpty()
    val savedList = (dataMap?.get("savedRecipeIds") as? List<*>).orEmpty()
    val shopList = (dataMap?.get("shoppingLists") as? List<*>).orEmpty()
    val mealList = (dataMap?.get("mealPlans") as? List<*>).orEmpty()
    val sessionList = (dataMap?.get("cookingSessions") as? List<*>).orEmpty()
    val wasteList = (dataMap?.get("wasteRecords") as? List<*>).orEmpty()
    val leftoverList = (dataMap?.get("leftovers") as? List<*>).orEmpty()

    val existingInvById = database.inventoryV2Dao().getEntriesOnce().associateBy { it.id }
    val existingRecipesById = database.culinaryStudioDao().getCreatedRecipesOnce().associateBy { it.id }

    var dupCount = 0
    var newerLocal = 0
    invList.forEach { raw ->
      val m = raw as? Map<*, *> ?: return@forEach
      val id = m["id"] as? String ?: return@forEach
      val bUpdated = (m["updatedAtMillis"] as? Number)?.toLong() ?: 0L
      val existing = existingInvById[id]
      if (existing != null) {
        dupCount++
        if (existing.updatedAtMillis > bUpdated) newerLocal++
      }
    }
    recipeList.forEach { raw ->
      val m = raw as? Map<*, *> ?: return@forEach
      val id = m["id"] as? String ?: return@forEach
      val bUpdated = (m["updatedAtMillis"] as? Number)?.toLong() ?: 0L
      val existing = existingRecipesById[id]
      if (existing != null) {
        dupCount++
        if (existing.updatedAtMillis > bUpdated) newerLocal++
      }
    }
    if (newerLocal > 0) {
      warnings.add("$newerLocal local record(s) are newer than the backup and can be preserved automatically.")
    }

    val counts = linkedMapOf(
      BackupCategory.INVENTORY to invList.size,
      BackupCategory.RECIPES to (recipeList.size + savedList.size),
      BackupCategory.SHOPPING to shopList.size,
      BackupCategory.MEAL_PLANS to mealList.size,
      BackupCategory.COOKING_SESSIONS to sessionList.size,
      BackupCategory.FOOD_SAFETY to (wasteList.size + leftoverList.size),
      BackupCategory.PREFERENCES to if (dataMap?.containsKey("preferences") == true) 1 else 0,
    )

    return RestorePreviewReport(
      backupId = backupId,
      schemaVersion = schemaVersion,
      isSchemaCompatible = schemaOk,
      isIntegrityChecksumValid = checksumOk,
      isEncrypted = isEncrypted,
      createdAtMillis = createdAtMillis,
      countsByCategory = counts,
      duplicateRecordCount = dupCount,
      newerLocalRecordCount = newerLocal,
      warnings = warnings,
    )
  }

  suspend fun restoreFromBackup(
    rawText: String,
    passphrase: String? = null,
    selectedCategories: Set<BackupCategory> = BackupCategory.entries.toSet(),
    preserveNewerLocalRecords: Boolean = true,
  ): RestoreExecutionResult {
    val preview = inspectBackupForRestore(rawText, passphrase)
    if (!preview.isSchemaCompatible) {
      return RestoreExecutionResult(false, 0, 0, 0, "Restore blocked: incompatible schema v${preview.schemaVersion}.")
    }
    if (!preview.isIntegrityChecksumValid) {
      return RestoreExecutionResult(false, 0, 0, 0, preview.warnings.firstOrNull() ?: "Restore blocked: failed integrity checksum verification.")
    }

    val root = mapAdapter.fromJson(rawText) ?: return RestoreExecutionResult(false, 0, 0, 0, "Invalid backup structure.")
    val isEncrypted = (root["isEncrypted"] as? Boolean) ?: false
    @Suppress("UNCHECKED_CAST")
    val dataMap: Map<String, Any?> = if (isEncrypted) {
      val safePassphrase = passphrase?.takeIf { it.isNotBlank() }
        ?: return RestoreExecutionResult(false, 0, 0, 0, "Backup passphrase is required to decrypt this snapshot.")
      val encryptedPayload = root["encryptedPayload"] as? String
        ?: return RestoreExecutionResult(false, 0, 0, 0, "Encrypted backup payload is missing.")
      val dec = runCatching { decryptPayload(encryptedPayload, safePassphrase) }.getOrNull()
        ?: return RestoreExecutionResult(false, 0, 0, 0, "Unable to decrypt backup with the provided passphrase.")
      mapAdapter.fromJson(dec) ?: return RestoreExecutionResult(false, 0, 0, 0, "Unable to decode decrypted backup.")
    } else {
      (root["data"] as? Map<String, Any?>) ?: return RestoreExecutionResult(false, 0, 0, 0, "Backup data payload missing.")
    }

    var restored = 0
    var skippedDup = 0
    var preservedNewer = 0

    database.withTransaction {
      if (BackupCategory.INVENTORY in selectedCategories) {
        val existingEntries = database.inventoryV2Dao().getEntriesOnce().associateBy { it.id }
        (dataMap["storageLocations"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.inventoryV2Dao().upsertStorageLocation(
            StorageLocationEntity(
              id = id,
              name = (m["name"] as? String) ?: "Pantry",
              type = (m["type"] as? String) ?: "PANTRY",
              parentLocationId = m["parentLocationId"] as? String,
              userCapacityNote = (m["userCapacityNote"] as? String).orEmpty(),
              userCapacityMaxItems = (m["userCapacityMaxItems"] as? Number)?.toInt(),
              isDefault = (m["isDefault"] as? Boolean) ?: false,
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            ),
          )
        }
        (dataMap["inventoryEntries"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          val bUpdated = (m["updatedAtMillis"] as? Number)?.toLong() ?: 0L
          val existing = existingEntries[id]
          if (existing != null && preserveNewerLocalRecords && existing.updatedAtMillis > bUpdated) {
            preservedNewer++
            return@forEach
          }
          if (existing != null && existing.updatedAtMillis == bUpdated) {
            skippedDup++
            return@forEach
          }
          database.inventoryV2Dao().upsertEntry(
            InventoryEntryEntity(
              id = id,
              canonicalKey = (m["canonicalKey"] as? String) ?: id,
              displayName = (m["displayName"] as? String) ?: "Ingredient",
              category = (m["category"] as? String) ?: "OTHER",
              subCategory = (m["subCategory"] as? String).orEmpty(),
              customCategoryLabel = (m["customCategoryLabel"] as? String).orEmpty(),
              tagsJoined = (m["tagsJoined"] as? String).orEmpty(),
              minimumStockQuantity = (m["minimumStockQuantity"] as? Number)?.toDouble(),
              minimumStockUnit = (m["minimumStockUnit"] as? String).orEmpty(),
              preferredRestockQuantity = (m["preferredRestockQuantity"] as? Number)?.toDouble(),
              preferredRestockUnit = (m["preferredRestockUnit"] as? String).orEmpty(),
              notes = (m["notes"] as? String).orEmpty(),
              primaryStorageId = (m["primaryStorageId"] as? String) ?: "loc_pantry",
              isArchived = (m["isArchived"] as? Boolean) ?: false,
              syncState = (m["syncState"] as? String) ?: "LOCAL_ONLY",
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              updatedAtMillis = bUpdated.takeIf { it > 0L } ?: System.currentTimeMillis(),
              workspaceId = m["workspaceId"] as? String,
              version = (m["version"] as? Number)?.toLong() ?: 1L,
            ),
          )
          restored++
        }
        (dataMap["inventoryBatches"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          val itemId = m["inventoryItemId"] as? String ?: return@forEach
          database.inventoryV2Dao().upsertBatch(
            InventoryBatchEntity(
              id = id,
              inventoryItemId = itemId,
              productIdentityId = null,
              productBrand = null,
              productName = null,
              barcode = null,
              batchLabel = (m["batchLabel"] as? String) ?: "Batch",
              quantity = (m["quantity"] as? Number)?.toDouble(),
              unit = (m["unit"] as? String).orEmpty(),
              storageLocationId = (m["storageLocationId"] as? String) ?: "loc_pantry",
              purchaseDateMillis = null,
              openingDateMillis = null,
              expiryDateMillis = (m["expiryDateMillis"] as? Number)?.toLong(),
              bestBeforeDateMillis = null,
              expiryDateSource = "NONE_PROVIDED",
              isOpened = (m["isOpened"] as? Boolean) ?: false,
              freshnessStatus = (m["freshnessStatus"] as? String) ?: "UNKNOWN",
              aiVisualObservationNote = null,
              storageGuidanceNote = null,
              source = (m["source"] as? String) ?: "RESTORE",
              verificationStatus = (m["verificationStatus"] as? String) ?: "UNVERIFIED",
              imageUrisJoined = "",
              isMarkedForDisposal = false,
              isArchived = (m["isArchived"] as? Boolean) ?: false,
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            ),
          )
        }
      }

      if (BackupCategory.RECIPES in selectedCategories) {
        val existingRecipes = database.culinaryStudioDao().getCreatedRecipesOnce().associateBy { it.id }
        (dataMap["createdRecipes"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          val bUpdated = (m["updatedAtMillis"] as? Number)?.toLong() ?: 0L
          val existing = existingRecipes[id]
          if (existing != null && preserveNewerLocalRecords && existing.updatedAtMillis > bUpdated) {
            preservedNewer++
            return@forEach
          }
          database.culinaryStudioDao().upsertCreatedRecipe(
            CreatedRecipeEntity(
              id = id,
              title = (m["title"] as? String) ?: "Restored Recipe",
              recipeJson = (m["recipeJson"] as? String) ?: return@forEach,
              provenanceType = (m["provenanceType"] as? String) ?: "USER_CREATED",
              originalRecipeId = m["originalRecipeId"] as? String,
              sourceAttribution = (m["sourceAttribution"] as? String).orEmpty(),
              isSaved = (m["isSaved"] as? Boolean) ?: true,
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              updatedAtMillis = bUpdated.takeIf { it > 0L } ?: System.currentTimeMillis(),
            ),
          )
          restored++
        }
        (dataMap["savedRecipeIds"] as? List<*>)?.forEach { rawId ->
          val rid = rawId as? String ?: return@forEach
          database.savedRecipeDao().insertSaved(SavedRecipeEntity(recipeId = rid))
        }
        (dataMap["collections"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.savedRecipeDao().insertCollection(
            RecipeCollectionEntity(
              id = id,
              name = (m["name"] as? String) ?: "Collection",
              isDefault = (m["isDefault"] as? Boolean) ?: false,
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              description = (m["description"] as? String).orEmpty(),
              sortOrder = (m["sortOrder"] as? Number)?.toInt() ?: 0,
              isCurated = (m["isCurated"] as? Boolean) ?: false,
              isSharedWithHousehold = (m["isSharedWithHousehold"] as? Boolean) ?: false,
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            ),
          )
        }
        (dataMap["collectionRefs"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val cid = m["collectionId"] as? String ?: return@forEach
          val rid = m["recipeId"] as? String ?: return@forEach
          database.savedRecipeDao().addRecipeToCollection(CollectionRecipeCrossRef(cid, rid))
        }
      }

      if (BackupCategory.SHOPPING in selectedCategories) {
        (dataMap["shoppingLists"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.shoppingDao().insertList(
            ShoppingListEntity(
              id = id,
              name = (m["name"] as? String) ?: "Shopping List",
              templateType = (m["templateType"] as? String) ?: "CUSTOM",
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              isArchived = (m["isArchived"] as? Boolean) ?: false,
              isTemplate = (m["isTemplate"] as? Boolean) ?: false,
              budgetLimit = (m["budgetLimit"] as? Number)?.toDouble(),
              notes = (m["notes"] as? String).orEmpty(),
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              workspaceId = m["workspaceId"] as? String,
              version = (m["version"] as? Number)?.toLong() ?: 1L,
            ),
          )
          restored++
        }
        (dataMap["shoppingItems"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          val listId = m["listId"] as? String ?: return@forEach
          database.shoppingDao().upsertItem(
            ShoppingItemEntity(
              id = id,
              listId = listId,
              name = (m["name"] as? String) ?: "Item",
              normalizedKey = (m["normalizedKey"] as? String) ?: id,
              quantity = (m["quantity"] as? String) ?: "1",
              category = (m["category"] as? String) ?: "OTHER",
              sourceRecipeTitle = m["sourceRecipeTitle"] as? String,
              isChecked = (m["isChecked"] as? Boolean) ?: false,
              unit = (m["unit"] as? String).orEmpty(),
              notes = (m["notes"] as? String).orEmpty(),
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              version = (m["version"] as? Number)?.toLong() ?: 1L,
            ),
          )
        }
      }

      if (BackupCategory.MEAL_PLANS in selectedCategories) {
        (dataMap["mealPlans"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.planningDao().upsertMealPlanEntry(
            MealPlanEntryEntity(
              id = id,
              localDateKey = (m["localDateKey"] as? String) ?: "2026-01-01",
              slotType = (m["slotType"] as? String) ?: "DINNER",
              customSlotLabel = (m["customSlotLabel"] as? String).orEmpty(),
              recipeId = m["recipeId"] as? String,
              customMealTitle = m["customMealTitle"] as? String,
              notes = (m["notes"] as? String).orEmpty(),
              servings = (m["servings"] as? Number)?.toInt() ?: 2,
              status = (m["status"] as? String) ?: "PLANNED",
              repeatType = (m["repeatType"] as? String) ?: "NONE",
              parentLeftoverId = null,
              isLeftoverReuse = (m["isLeftoverReuse"] as? Boolean) ?: false,
              estimatedPrepMinutes = null,
              estimatedCookMinutes = null,
              sortOrder = (m["sortOrder"] as? Number)?.toInt() ?: 0,
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              workspaceId = m["workspaceId"] as? String,
              version = (m["version"] as? Number)?.toLong() ?: 1L,
            ),
          )
          restored++
        }
        (dataMap["kitchenTasks"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.planningDao().upsertKitchenTask(
            KitchenTaskEntity(
              id = id,
              title = (m["title"] as? String) ?: "Task",
              notes = (m["notes"] as? String).orEmpty(),
              type = (m["type"] as? String) ?: "PREP",
              priority = (m["priority"] as? String) ?: "NORMAL",
              localDateKey = (m["localDateKey"] as? String) ?: "2026-01-01",
              dueAtMillis = (m["dueAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              reminderMinutesBefore = null,
              recurrenceRule = (m["recurrenceRule"] as? String) ?: "NONE",
              assignedMemberName = null,
              relatedMealPlanId = null,
              relatedShoppingListId = null,
              relatedInventoryItemId = null,
              isCompleted = (m["isCompleted"] as? Boolean) ?: false,
              completedAtMillis = null,
              snoozedUntilMillis = null,
              createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              workspaceId = m["workspaceId"] as? String,
            ),
          )
        }
      }

      if (BackupCategory.COOKING_SESSIONS in selectedCategories) {
        (dataMap["cookingSessions"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val sid = m["sessionId"] as? String ?: return@forEach
          database.cookingDao().upsertSession(
            CookingSessionEntity(
              sessionId = sid,
              recipeId = (m["recipeId"] as? String) ?: "",
              recipeTitle = (m["recipeTitle"] as? String) ?: "Cooking Session",
              status = (m["status"] as? String) ?: "COMPLETED",
              currentStepIndex = (m["currentStepIndex"] as? Number)?.toInt() ?: 0,
              servings = (m["servings"] as? Number)?.toInt() ?: 2,
              completedStepsJoined = (m["completedStepsJoined"] as? String).orEmpty(),
              checkedIngredientsJoined = "",
              checkedEquipmentJoined = "",
              checkedPrepTasksJoined = "",
              stepNotesJson = "{}",
              instructionDetailLevel = "STANDARD",
              highContrastCooking = false,
              cookingTextScale = 1.0f,
              reducedMotion = false,
              keepScreenAwake = true,
              workspaceId = null,
              sessionStartedAtMillis = (m["sessionStartedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              lastActiveAtMillis = (m["lastActiveAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              completedAtMillis = (m["completedAtMillis"] as? Number)?.toLong(),
              actualTotalMinutes = null,
              userRating = null,
              difficultyFeedback = null,
              postCookNotes = (m["postCookNotes"] as? String).orEmpty(),
              recordedModifications = "",
              recordedSubstitutions = "",
              completionPhotoUri = null,
            ),
          )
          restored++
        }
      }

      if (BackupCategory.FOOD_SAFETY in selectedCategories) {
        (dataMap["wasteRecords"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.foodSafetyDao().upsertWasteRecord(
            WasteRecordEntity(
              id = id,
              inventoryItemId = null,
              batchId = null,
              leftoverId = null,
              itemName = (m["itemName"] as? String) ?: "Item",
              canonicalKey = (m["canonicalKey"] as? String) ?: id,
              category = (m["category"] as? String) ?: "OTHER",
              reason = (m["reason"] as? String) ?: "OTHER",
              disposedQuantity = (m["disposedQuantity"] as? Number)?.toDouble(),
              unit = (m["unit"] as? String).orEmpty(),
              estimatedFinancialLoss = (m["estimatedFinancialLoss"] as? Number)?.toDouble(),
              currencySymbol = (m["currencySymbol"] as? String) ?: "$",
              isFinancialImpactEstimate = (m["isFinancialImpactEstimate"] as? Boolean) ?: true,
              isUserConfirmed = (m["isUserConfirmed"] as? Boolean) ?: true,
              notes = (m["notes"] as? String).orEmpty(),
              workspaceId = null,
              recordedByMemberId = null,
              recordedByMemberName = null,
              recordedAtMillis = (m["recordedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            ),
          )
          restored++
        }
        (dataMap["leftovers"] as? List<*>)?.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String ?: return@forEach
          database.foodSafetyDao().upsertLeftover(
            LeftoverRecordEntity(
              id = id,
              title = (m["title"] as? String) ?: "Leftover",
              sourceRecipeId = null,
              sourceRecipeTitle = null,
              sourceMealPlanId = null,
              preparedAtMillis = (m["preparedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              storageLocationId = (m["storageLocationId"] as? String) ?: "loc_fridge",
              storageMethod = (m["storageMethod"] as? String) ?: "REFRIGERATED",
              containerInfo = (m["containerInfo"] as? String).orEmpty(),
              initialServings = (m["initialServings"] as? Number)?.toDouble() ?: 2.0,
              remainingServings = (m["remainingServings"] as? Number)?.toDouble() ?: 1.0,
              unit = (m["unit"] as? String) ?: "servings",
              qualityWindowDaysEstimate = null,
              reviewByMillis = null,
              isConfirmedConsumed = (m["isConfirmedConsumed"] as? Boolean) ?: false,
              isConfirmedDiscarded = (m["isConfirmedDiscarded"] as? Boolean) ?: false,
              reheatingHistoryJson = (m["reheatingHistoryJson"] as? String) ?: "[]",
              handlingGuidanceNote = (m["handlingGuidanceNote"] as? String).orEmpty(),
              workspaceId = null,
              ownerMemberId = null,
              ownerMemberName = null,
              updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            ),
          )
          restored++
        }
      }
    }

    if (BackupCategory.PREFERENCES in selectedCategories) {
      val pm = dataMap["preferences"] as? Map<*, *>
      if (pm != null) {
        val allergies = (pm["allergies"] as? List<*>)?.mapNotNull { a ->
          (a as? String)?.let { runCatching { AllergyOption.valueOf(it) }.getOrNull() }
        }?.toSet() ?: emptySet()
        val strict = (pm["strictDietaryTags"] as? List<*>)?.mapNotNull { d ->
          (d as? String)?.let { runCatching { DietaryTag.valueOf(it) }.getOrNull() }
        }?.toSet() ?: emptySet()
        val flexible = (pm["flexibleDietaryTags"] as? List<*>)?.mapNotNull { d ->
          (d as? String)?.let { runCatching { DietaryTag.valueOf(it) }.getOrNull() }
        }?.toSet() ?: emptySet()
        val cuisines = (pm["favoriteCuisines"] as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val measure = (pm["measurementSystem"] as? String)?.let {
          runCatching { MeasurementSystem.valueOf(it) }.getOrNull()
        } ?: MeasurementSystem.METRIC

        preferencesStore.updatePreferences { cur ->
          cur.copy(
            preferredName = (pm["preferredName"] as? String)?.ifBlank { cur.preferredName } ?: cur.preferredName,
            allergies = cur.allergies + allergies,
            strictDietaryTags = cur.strictDietaryTags + strict,
            flexibleDietaryTags = flexible,
            favoriteCuisines = cuisines,
            measurementSystem = measure,
          )
        }
        restored++
      }
    }

    return RestoreExecutionResult(
      succeeded = true,
      restoredCount = restored,
      skippedDuplicateCount = skippedDup,
      preservedNewerLocalCount = preservedNewer,
      message = "Restored $restored record(s) cleanly ($preservedNewer newer local record(s) preserved, $skippedDup unchanged duplicate(s) skipped).",
    )
  }

  suspend fun getBackupHistory(): List<BackupMetadata> =
    database.dataManagementDao().getBackupHistoryOnce().map { it.toModel(mapAdapter) }

  private fun invalidPreview(reason: String) = RestorePreviewReport(
    backupId = "invalid",
    schemaVersion = -1,
    isSchemaCompatible = false,
    isIntegrityChecksumValid = false,
    isEncrypted = false,
    createdAtMillis = 0L,
    countsByCategory = emptyMap(),
    duplicateRecordCount = 0,
    newerLocalRecordCount = 0,
    warnings = listOf(reason),
  )

  private fun encryptPayload(plaintext: String, passphrase: String): String {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val key = deriveAesKey(passphrase, salt)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
    val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    return listOf(
      Base64.encodeToString(salt, Base64.NO_WRAP),
      Base64.encodeToString(iv, Base64.NO_WRAP),
      Base64.encodeToString(ciphertext, Base64.NO_WRAP),
    ).joinToString(":")
  }

  private fun decryptPayload(encoded: String, passphrase: String): String {
    val parts = encoded.split(":", limit = 3)
    require(parts.size == 3) { "Malformed encrypted payload." }
    val salt = Base64.decode(parts[0], Base64.NO_WRAP)
    val iv = Base64.decode(parts[1], Base64.NO_WRAP)
    val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
    val key = deriveAesKey(passphrase, salt)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
    return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
  }

  private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
    return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
  }

  companion object {
    const val BACKUP_FORMAT_MAGIC = "ZESTORY_BACKUP_V1"
    const val CURRENT_BACKUP_SCHEMA_VERSION = 12
    private const val PBKDF2_ITERATIONS = 12_000

    fun sha256Hex(input: String): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
      return digest.joinToString("") { "%02x".format(it) }
    }
  }
}

fun BackupMetadataEntity.toModel(adapter: com.squareup.moshi.JsonAdapter<Map<String, Any?>>): BackupMetadata {
  val parsedCounts = runCatching {
    adapter.fromJson(recordCountsJson)?.mapValues { (_, v) -> (v as? Number)?.toInt() ?: 0 }
  }.getOrNull().orEmpty()
  return BackupMetadata(
    backupId = backupId,
    fileName = fileName,
    uriOrPath = uriOrPath,
    schemaVersion = schemaVersion,
    createdAtMillis = createdAtMillis,
    recordCounts = parsedCounts,
    checksumSha256 = checksumSha256,
    isEncrypted = isEncrypted,
    backupLocationType = backupLocationType,
    isVerified = isVerified,
  )
}
