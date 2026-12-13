package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "waste_records")
data class WasteRecordEntity(
  @PrimaryKey val id: String,
  val inventoryItemId: String?,
  val batchId: String?,
  val leftoverId: String?,
  val itemName: String,
  val canonicalKey: String,
  val category: String,
  val reason: String,
  val disposedQuantity: Double?,
  val unit: String,
  val estimatedFinancialLoss: Double?,
  val currencySymbol: String,
  val isFinancialImpactEstimate: Boolean,
  val isUserConfirmed: Boolean,
  val notes: String,
  val workspaceId: String?,
  val recordedByMemberId: String?,
  val recordedByMemberName: String?,
  val recordedAtMillis: Long,
)

@Entity(tableName = "leftover_records")
data class LeftoverRecordEntity(
  @PrimaryKey val id: String,
  val title: String,
  val sourceRecipeId: String?,
  val sourceRecipeTitle: String?,
  val sourceMealPlanId: String?,
  val preparedAtMillis: Long,
  val storageLocationId: String,
  val storageMethod: String,
  val containerInfo: String,
  val initialServings: Double,
  val remainingServings: Double,
  val unit: String,
  val qualityWindowDaysEstimate: Int?,
  val reviewByMillis: Long?,
  val isConfirmedConsumed: Boolean,
  val isConfirmedDiscarded: Boolean,
  val reheatingHistoryJson: String,
  val handlingGuidanceNote: String,
  val workspaceId: String?,
  val ownerMemberId: String?,
  val ownerMemberName: String?,
  val updatedAtMillis: Long,
)

@Entity(tableName = "recall_verifications")
data class RecallVerificationEntity(
  @PrimaryKey val id: String,
  val inventoryItemId: String,
  val batchId: String,
  val itemDisplayName: String,
  val recallId: String,
  val recallTitle: String,
  val recallReason: String,
  val sourceAttribution: String,
  val status: String,
  val matchConfidence: String,
  val lastCheckedAtMillis: Long,
  val verifiedByMemberName: String?,
  val notes: String,
)

@Entity(tableName = "food_safety_audit_logs")
data class FoodSafetyAuditEntity(
  @PrimaryKey val id: String,
  val actionType: String,
  val targetItemId: String?,
  val targetBatchId: String?,
  val summary: String,
  val actorMemberName: String?,
  val workspaceId: String?,
  val createdAtMillis: Long,
)

@Dao
interface FoodSafetyDao {
  @Query("SELECT * FROM waste_records ORDER BY recordedAtMillis DESC")
  fun observeWasteRecords(): Flow<List<WasteRecordEntity>>

  @Query("SELECT * FROM waste_records ORDER BY recordedAtMillis DESC")
  suspend fun getWasteRecordsOnce(): List<WasteRecordEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWasteRecord(record: WasteRecordEntity)

  @Query("DELETE FROM waste_records WHERE id = :id")
  suspend fun deleteWasteRecord(id: String)

  @Query("SELECT * FROM leftover_records ORDER BY updatedAtMillis DESC")
  fun observeLeftovers(): Flow<List<LeftoverRecordEntity>>

  @Query("SELECT * FROM leftover_records ORDER BY updatedAtMillis DESC")
  suspend fun getLeftoversOnce(): List<LeftoverRecordEntity>

  @Query("SELECT * FROM leftover_records WHERE id = :id LIMIT 1")
  suspend fun getLeftoverById(id: String): LeftoverRecordEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertLeftover(record: LeftoverRecordEntity)

  @Query("DELETE FROM leftover_records WHERE id = :id")
  suspend fun deleteLeftover(id: String)

  @Query("SELECT * FROM recall_verifications ORDER BY lastCheckedAtMillis DESC")
  fun observeRecallVerifications(): Flow<List<RecallVerificationEntity>>

  @Query("SELECT * FROM recall_verifications ORDER BY lastCheckedAtMillis DESC")
  suspend fun getRecallVerificationsOnce(): List<RecallVerificationEntity>

  @Query("SELECT * FROM recall_verifications WHERE batchId = :batchId AND recallId = :recallId LIMIT 1")
  suspend fun findRecallVerification(batchId: String, recallId: String): RecallVerificationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertRecallVerification(record: RecallVerificationEntity)

  @Query("SELECT * FROM food_safety_audit_logs ORDER BY createdAtMillis DESC LIMIT 100")
  fun observeSafetyAuditLogs(): Flow<List<FoodSafetyAuditEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSafetyAudit(entry: FoodSafetyAuditEntity)
}
