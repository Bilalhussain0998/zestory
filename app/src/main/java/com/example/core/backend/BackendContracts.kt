package com.example.core.backend

import com.example.core.model.AccountSessionInfo
import com.example.core.model.AuthMethod
import com.example.core.model.BackupMetadata
import com.example.core.model.DataConflictItem
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.DeletionTombstone
import com.example.core.model.SyncChangeEntry
import com.example.core.model.SyncDomain

/**
 * Provider-independent backend result envelope aligned with production NestJS + TypeScript
 * API responses. Unconfigured deployments cleanly return [Unconfigured] rather than
 * simulating remote persistence or fabricating tokens.
 */
sealed interface BackendCallResult<out T> {
  data class Success<T>(val data: T) : BackendCallResult<T>
  data class Unconfigured(val reason: String) : BackendCallResult<Nothing>
  data class NetworkUnavailable(val message: String) : BackendCallResult<Nothing>
  data class Unauthorized(val message: String) : BackendCallResult<Nothing>
  data class RateLimited(val retryAfterSeconds: Int, val message: String) : BackendCallResult<Nothing>
  data class Conflict(val conflicts: List<DataConflictItem>, val message: String) : BackendCallResult<Nothing>
  data class ValidationError(val code: String, val message: String) : BackendCallResult<Nothing>
  data class ServerError(val statusCode: Int, val message: String) : BackendCallResult<Nothing>
}

data class AuthBackendResponseDto(
  val userId: String,
  val email: String?,
  val displayName: String,
  val authMethod: AuthMethod,
  val emailVerified: Boolean,
  val sessionInfo: AccountSessionInfo,
  val accessToken: String,
  val refreshToken: String,
)

data class AccountDeletionReceiptDto(
  val contractId: String,
  val status: String,
  val submittedAtMillis: Long,
  val retentionGracePeriodHours: Int,
)

data class SyncPushBatchRequestDto(
  val idempotencyKey: String,
  val deviceId: String,
  val workspaceId: String?,
  val changes: List<SyncChangeEntry>,
  val tombstones: List<DeletionTombstone>,
)

data class SyncPushBatchResponseDto(
  val acceptedOperationIds: List<String>,
  val acceptedTombstoneIds: List<String>,
  val serverTimestampMillis: Long,
  val conflicts: List<DataConflictItem>,
  val nextCursorToken: String?,
)

data class SyncPullDeltaResponseDto(
  val domain: SyncDomain,
  val nextCursorToken: String?,
  val hasMore: Boolean,
  val changedEntitiesJson: List<String>,
  val tombstones: List<DeletionTombstone>,
  val conflicts: List<DataConflictItem>,
  val serverTimestampMillis: Long,
)

data class SignedBackupUploadTargetDto(
  val backupId: String,
  val uploadUrl: String,
  val storageObjectKey: String,
  val expiresAtMillis: Long,
)

interface AuthBackendProvider {
  val isConfigured: Boolean
  val providerName: String

  suspend fun signUpWithEmail(
    email: String,
    passwordPlaintext: String,
    displayName: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto>

  suspend fun signInWithEmail(
    email: String,
    passwordPlaintext: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto>

  suspend fun signInWithGoogleIdToken(
    googleIdToken: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto>

  suspend fun requestEmailVerification(email: String): BackendCallResult<Boolean>

  suspend fun requestPasswordReset(email: String): BackendCallResult<Boolean>

  suspend fun refreshSession(refreshToken: String, deviceId: String): BackendCallResult<AuthBackendResponseDto>

  suspend fun listActiveSessions(accessToken: String): BackendCallResult<List<AccountSessionInfo>>

  suspend fun revokeSession(accessToken: String, sessionId: String): BackendCallResult<Boolean>

  suspend fun signOut(accessToken: String, sessionId: String): BackendCallResult<Boolean>

  suspend fun deleteAccount(
    accessToken: String,
    reauthVerificationToken: String,
  ): BackendCallResult<AccountDeletionReceiptDto>
}

interface CloudSyncBackendProvider {
  val isConfigured: Boolean
  val providerName: String

  suspend fun pushBatch(
    accessToken: String,
    request: SyncPushBatchRequestDto,
  ): BackendCallResult<SyncPushBatchResponseDto>

  suspend fun pullDelta(
    accessToken: String,
    domain: SyncDomain,
    workspaceId: String?,
    cursorToken: String?,
    pageSize: Int = 50,
  ): BackendCallResult<SyncPullDeltaResponseDto>

  suspend fun submitConflictResolution(
    accessToken: String,
    conflictId: String,
    policy: DataConflictResolutionPolicy,
  ): BackendCallResult<Boolean>
}

interface CloudBackupBackendProvider {
  val isConfigured: Boolean
  val providerName: String

  suspend fun requestSignedUploadTarget(
    accessToken: String,
    metadata: BackupMetadata,
  ): BackendCallResult<SignedBackupUploadTargetDto>

  suspend fun uploadEncryptedSnapshot(
    target: SignedBackupUploadTargetDto,
    payloadBytes: ByteArray,
    checksumSha256: String,
  ): BackendCallResult<BackupMetadata>

  suspend fun listRemoteBackups(accessToken: String): BackendCallResult<List<BackupMetadata>>

  suspend fun downloadSnapshot(accessToken: String, backupId: String): BackendCallResult<ByteArray>
}

class UnconfiguredAuthBackendProvider : AuthBackendProvider {
  override val isConfigured: Boolean = false
  override val providerName: String = "Unconfigured (Local-First Mode)"

  private fun unconfigured(): BackendCallResult.Unconfigured = BackendCallResult.Unconfigured(
    "Cloud authentication service is not configured in this build. Use Guest Mode or local account preferences safely offline.",
  )

  override suspend fun signUpWithEmail(
    email: String,
    passwordPlaintext: String,
    displayName: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto> = unconfigured()

  override suspend fun signInWithEmail(
    email: String,
    passwordPlaintext: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto> = unconfigured()

  override suspend fun signInWithGoogleIdToken(
    googleIdToken: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto> = unconfigured()

  override suspend fun requestEmailVerification(email: String): BackendCallResult<Boolean> = unconfigured()
  override suspend fun requestPasswordReset(email: String): BackendCallResult<Boolean> = unconfigured()
  override suspend fun refreshSession(refreshToken: String, deviceId: String): BackendCallResult<AuthBackendResponseDto> = unconfigured()
  override suspend fun listActiveSessions(accessToken: String): BackendCallResult<List<AccountSessionInfo>> = unconfigured()
  override suspend fun revokeSession(accessToken: String, sessionId: String): BackendCallResult<Boolean> = unconfigured()
  override suspend fun signOut(accessToken: String, sessionId: String): BackendCallResult<Boolean> = unconfigured()
  override suspend fun deleteAccount(
    accessToken: String,
    reauthVerificationToken: String,
  ): BackendCallResult<AccountDeletionReceiptDto> = unconfigured()
}

class UnconfiguredCloudSyncBackendProvider : CloudSyncBackendProvider {
  override val isConfigured: Boolean = false
  override val providerName: String = "Unconfigured (Local Outbox Only)"

  private fun unconfigured(): BackendCallResult.Unconfigured = BackendCallResult.Unconfigured(
    "Cloud sync server is not configured. Local changes remain safely queued on this device.",
  )

  override suspend fun pushBatch(
    accessToken: String,
    request: SyncPushBatchRequestDto,
  ): BackendCallResult<SyncPushBatchResponseDto> = unconfigured()

  override suspend fun pullDelta(
    accessToken: String,
    domain: SyncDomain,
    workspaceId: String?,
    cursorToken: String?,
    pageSize: Int,
  ): BackendCallResult<SyncPullDeltaResponseDto> = unconfigured()

  override suspend fun submitConflictResolution(
    accessToken: String,
    conflictId: String,
    policy: DataConflictResolutionPolicy,
  ): BackendCallResult<Boolean> = unconfigured()
}

class UnconfiguredCloudBackupBackendProvider : CloudBackupBackendProvider {
  override val isConfigured: Boolean = false
  override val providerName: String = "Unconfigured (Local SAF Backups Only)"

  private fun unconfigured(): BackendCallResult.Unconfigured = BackendCallResult.Unconfigured(
    "Cloud backup object storage is not configured. Create encrypted or JSON backups directly to your device via Android Storage Access Framework.",
  )

  override suspend fun requestSignedUploadTarget(
    accessToken: String,
    metadata: BackupMetadata,
  ): BackendCallResult<SignedBackupUploadTargetDto> = unconfigured()

  override suspend fun uploadEncryptedSnapshot(
    target: SignedBackupUploadTargetDto,
    payloadBytes: ByteArray,
    checksumSha256: String,
  ): BackendCallResult<BackupMetadata> = unconfigured()

  override suspend fun listRemoteBackups(accessToken: String): BackendCallResult<List<BackupMetadata>> = unconfigured()

  override suspend fun downloadSnapshot(accessToken: String, backupId: String): BackendCallResult<ByteArray> = unconfigured()
}
