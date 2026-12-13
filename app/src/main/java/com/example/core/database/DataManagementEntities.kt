package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
  tableName = "sync_change_log",
  indices = [Index(name = "index_sync_change_log_state_updated", value = ["syncState", "updatedAtMillis"])],
)
data class SyncChangeLogEntity(
  @PrimaryKey val operationId: String,
  val domain: String,
  val entityId: String,
  val operationType: String,
  val version: Long,
  val updatedAtMillis: Long,
  val deviceId: String,
  val payloadDigest: String,
  val syncState: String,
  val retryCount: Int,
  val nextRetryAtMillis: Long?,
  val lastError: String?,
  val workspaceId: String?,
)

@Entity(tableName = "deletion_tombstones")
data class DeletionTombstoneEntity(
  @PrimaryKey val tombstoneId: String,
  val domain: String,
  val entityId: String,
  val workspaceId: String?,
  val deletedByUserId: String,
  val deletedAtMillis: Long,
  val syncedAtMillis: Long?,
  val retentionUntilMillis: Long,
  val canRestore: Boolean,
)

@Entity(tableName = "sync_checkpoints")
data class SyncCheckpointEntity(
  @PrimaryKey val domainWorkspaceKey: String,
  val domain: String,
  val workspaceKey: String,
  val cursorToken: String?,
  val lastSyncedAtMillis: Long?,
  val pendingCount: Int,
  val failedCount: Int,
  val lastStatus: String,
  val lastMessage: String,
)

@Entity(tableName = "data_conflict_records")
data class DataConflictRecordEntity(
  @PrimaryKey val id: String,
  val domain: String,
  val entityId: String,
  val entityTitle: String,
  val localVersion: Long,
  val remoteVersion: Long,
  val localModifiedAtMillis: Long,
  val remoteModifiedAtMillis: Long,
  val sourceSummary: String,
  val localSummary: String,
  val remoteSummary: String,
  val isResolved: Boolean,
  val appliedPolicy: String?,
  val resolvedAtMillis: Long?,
  val workspaceId: String?,
)

@Entity(tableName = "account_sessions")
data class AccountSessionEntity(
  @PrimaryKey val sessionId: String,
  val userId: String,
  val deviceId: String,
  val deviceName: String,
  val authMethod: String,
  val email: String?,
  val emailVerified: Boolean,
  val isCurrentDevice: Boolean,
  val createdAtMillis: Long,
  val lastActiveAtMillis: Long,
  val expiresAtMillis: Long?,
  val isRevoked: Boolean,
)

@Entity(tableName = "backup_metadata")
data class BackupMetadataEntity(
  @PrimaryKey val backupId: String,
  val fileName: String,
  val uriOrPath: String,
  val schemaVersion: Int,
  val createdAtMillis: Long,
  val recordCountsJson: String,
  val checksumSha256: String,
  val isEncrypted: Boolean,
  val backupLocationType: String,
  val isVerified: Boolean,
)

@Entity(tableName = "migration_run_logs")
data class MigrationRunLogEntity(
  @PrimaryKey val migrationId: String,
  val targetUserId: String,
  val step: String,
  val totalEligible: Int,
  val processedCount: Int,
  val skippedDuplicates: Int,
  val failedCount: Int,
  val lastBatchCursor: Int,
  val errorMessage: String?,
  val verifiedAtMillis: Long?,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

@Dao
interface DataManagementDao {
  @Query("SELECT * FROM sync_change_log ORDER BY updatedAtMillis DESC")
  fun observeSyncChangeLog(): Flow<List<SyncChangeLogEntity>>

  @Query("SELECT * FROM sync_change_log WHERE syncState IN ('PENDING', 'FAILED') ORDER BY updatedAtMillis ASC LIMIT :limit OFFSET :offset")
  suspend fun getPendingSyncPage(limit: Int, offset: Int): List<SyncChangeLogEntity>

  @Query("SELECT COUNT(*) FROM sync_change_log WHERE syncState IN ('PENDING', 'IN_FLIGHT')")
  suspend fun countPendingSync(): Int

  @Query("SELECT COUNT(*) FROM sync_change_log WHERE syncState = 'FAILED'")
  suspend fun countFailedSync(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSyncChange(entry: SyncChangeLogEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSyncChanges(entries: List<SyncChangeLogEntity>)

  @Query("DELETE FROM sync_change_log WHERE syncState = 'SYNCED' AND updatedAtMillis < :beforeMillis")
  suspend fun pruneSyncedChangesOlderThan(beforeMillis: Long)

  @Query("SELECT * FROM deletion_tombstones ORDER BY deletedAtMillis DESC")
  fun observeTombstones(): Flow<List<DeletionTombstoneEntity>>

  @Query("SELECT * FROM deletion_tombstones")
  suspend fun getTombstonesOnce(): List<DeletionTombstoneEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTombstone(tombstone: DeletionTombstoneEntity)

  @Query("DELETE FROM deletion_tombstones WHERE tombstoneId = :tombstoneId")
  suspend fun deleteTombstone(tombstoneId: String)

  @Query("SELECT * FROM sync_checkpoints")
  fun observeSyncCheckpoints(): Flow<List<SyncCheckpointEntity>>

  @Query("SELECT * FROM sync_checkpoints")
  suspend fun getSyncCheckpointsOnce(): List<SyncCheckpointEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSyncCheckpoint(checkpoint: SyncCheckpointEntity)

  @Query("SELECT * FROM data_conflict_records ORDER BY isResolved ASC, localModifiedAtMillis DESC")
  fun observeConflicts(): Flow<List<DataConflictRecordEntity>>

  @Query("SELECT * FROM data_conflict_records WHERE id = :id LIMIT 1")
  suspend fun getConflictById(id: String): DataConflictRecordEntity?

  @Query("SELECT COUNT(*) FROM data_conflict_records WHERE isResolved = 0")
  suspend fun countUnresolvedConflicts(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConflict(conflict: DataConflictRecordEntity)

  @Query("SELECT * FROM account_sessions ORDER BY isCurrentDevice DESC, lastActiveAtMillis DESC")
  fun observeAccountSessions(): Flow<List<AccountSessionEntity>>

  @Query("SELECT * FROM account_sessions")
  suspend fun getAccountSessionsOnce(): List<AccountSessionEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAccountSession(session: AccountSessionEntity)

  @Query("UPDATE account_sessions SET isRevoked = 1 WHERE sessionId = :sessionId")
  suspend fun revokeAccountSession(sessionId: String)

  @Query("DELETE FROM account_sessions")
  suspend fun clearAllAccountSessions()

  @Query("SELECT * FROM backup_metadata ORDER BY createdAtMillis DESC")
  fun observeBackupHistory(): Flow<List<BackupMetadataEntity>>

  @Query("SELECT * FROM backup_metadata ORDER BY createdAtMillis DESC")
  suspend fun getBackupHistoryOnce(): List<BackupMetadataEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBackupMetadata(meta: BackupMetadataEntity)

  @Query("SELECT * FROM migration_run_logs ORDER BY updatedAtMillis DESC")
  fun observeMigrationLogs(): Flow<List<MigrationRunLogEntity>>

  @Query("SELECT * FROM migration_run_logs ORDER BY updatedAtMillis DESC LIMIT 1")
  suspend fun getLatestMigrationLog(): MigrationRunLogEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMigrationLog(log: MigrationRunLogEntity)

  // Lightweight aggregate integrity inspection queries
  @Query("SELECT COUNT(*) FROM inventory_entries WHERE isArchived = 0")
  suspend fun countActiveInventoryEntries(): Int

  @Query("SELECT COUNT(*) FROM inventory_batches WHERE isArchived = 0")
  suspend fun countActiveInventoryBatches(): Int

  @Query("SELECT COUNT(*) FROM inventory_batches b WHERE NOT EXISTS (SELECT 1 FROM inventory_entries e WHERE e.id = b.inventoryItemId)")
  suspend fun countOrphanBatches(): Int

  @Query("SELECT COUNT(*) FROM collection_recipe_cross_ref c WHERE NOT EXISTS (SELECT 1 FROM recipe_collections r WHERE r.id = c.collectionId)")
  suspend fun countOrphanCollectionRefs(): Int

  @Query("SELECT COUNT(*) FROM saved_recipes")
  suspend fun countSavedRecipes(): Int

  @Query("SELECT COUNT(*) FROM created_recipes")
  suspend fun countCreatedRecipes(): Int

  @Query("SELECT COUNT(*) FROM shopping_lists WHERE isArchived = 0")
  suspend fun countActiveShoppingLists(): Int

  @Query("SELECT COUNT(*) FROM meal_plan_entries")
  suspend fun countMealPlans(): Int

  @Query("SELECT COUNT(*) FROM cooking_sessions")
  suspend fun countCookingSessions(): Int

  @Query("SELECT COUNT(*) FROM waste_records")
  suspend fun countWasteRecords(): Int

  @Query("SELECT COUNT(*) FROM households WHERE isDeleted = 0")
  suspend fun countHouseholds(): Int
}
