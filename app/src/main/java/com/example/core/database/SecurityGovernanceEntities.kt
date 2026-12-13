package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "consent_records")
data class ConsentRecordEntity(
  @PrimaryKey val category: String,
  val isGranted: Boolean,
  val policyVersion: String,
  val purposeSummary: String,
  val decidedAtMillis: Long,
  val isOptional: Boolean,
  val updatedByUserId: String,
)

@Entity(
  tableName = "security_audit_events",
  indices = [Index(name = "index_security_audit_created_diag", value = ["createdAtMillis", "isDiagnosticOnly"])],
)
data class SecurityAuditEventEntity(
  @PrimaryKey val eventId: String,
  val eventType: String,
  val severity: String,
  val actorUserId: String,
  val workspaceId: String?,
  val targetResource: String,
  val outcome: String,
  val sanitizedDetail: String,
  val createdAtMillis: Long,
  val isDiagnosticOnly: Boolean,
)

@Entity(
  tableName = "reauth_challenges",
  indices = [Index(name = "index_reauth_challenges_actor_op", value = ["actorUserId", "operationType"])],
)
data class ReauthChallengeEntity(
  @PrimaryKey val tokenId: String,
  val actorUserId: String,
  val operationType: String,
  val issuedAtMillis: Long,
  val expiresAtMillis: Long,
  val verificationMethod: String,
)

@Dao
interface SecurityGovernanceDao {
  @Query("SELECT * FROM consent_records ORDER BY isOptional ASC, category ASC")
  fun observeConsentRecords(): Flow<List<ConsentRecordEntity>>

  @Query("SELECT * FROM consent_records")
  suspend fun getConsentRecordsOnce(): List<ConsentRecordEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConsentRecord(entity: ConsentRecordEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConsentRecords(entities: List<ConsentRecordEntity>)

  @Query("DELETE FROM consent_records")
  suspend fun clearConsentRecords()

  @Query("SELECT * FROM security_audit_events ORDER BY createdAtMillis DESC LIMIT 200")
  fun observeAuditEvents(): Flow<List<SecurityAuditEventEntity>>

  @Query("SELECT * FROM security_audit_events ORDER BY createdAtMillis DESC")
  suspend fun getAuditEventsOnce(): List<SecurityAuditEventEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAuditEvent(entity: SecurityAuditEventEntity)

  @Query("DELETE FROM security_audit_events WHERE createdAtMillis < :cutoffMillis AND isDiagnosticOnly = 1")
  suspend fun pruneExpiredDiagnosticLogs(cutoffMillis: Long): Int

  @Query("DELETE FROM security_audit_events WHERE isDiagnosticOnly = 1")
  suspend fun clearDiagnosticEvents(): Int

  @Query("DELETE FROM security_audit_events")
  suspend fun clearAllAuditEvents()

  @Query("SELECT * FROM reauth_challenges WHERE actorUserId = :actorUserId AND operationType = :operationType ORDER BY issuedAtMillis DESC LIMIT 1")
  suspend fun getLatestReauthToken(actorUserId: String, operationType: String): ReauthChallengeEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertReauthToken(entity: ReauthChallengeEntity)

  @Query("DELETE FROM reauth_challenges WHERE expiresAtMillis < :nowMillis OR actorUserId = :actorUserId")
  suspend fun pruneReauthTokens(nowMillis: Long, actorUserId: String)
}
