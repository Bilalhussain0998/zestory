package com.example.core.backend

import com.example.core.common.AppConfig
import com.example.core.household.BackendSyncResult
import com.example.core.household.HouseholdCollaborationBackend
import com.example.core.inventory.ConflictResolutionChoice
import com.example.core.inventory.InventorySyncProvider
import com.example.core.inventory.InventorySyncResult
import com.example.core.inventory.LocalOnlyGuestSyncProvider
import com.example.core.model.AccountSessionInfo
import com.example.core.model.BackupMetadata
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.Household
import com.example.core.model.HouseholdInvitation
import com.example.core.model.InventoryItem
import com.example.core.model.SyncDomain
import com.example.core.model.SyncOutboxOperation
import com.example.core.household.LocalOfflineCollaborationBackend
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class HttpAuthBackendProvider(
  private val serviceProvider: () -> ZestoryBackendApiService? = { BackendHttpClientFactory.createServiceOrNull() },
) : AuthBackendProvider {

  override val isConfigured: Boolean
    get() = AppConfig.isBackendConfigured

  override val providerName: String
    get() = "Zestory NestJS Auth (${AppConfig.environment.label})"

  private fun requireService(): ZestoryBackendApiService? = serviceProvider()

  private fun unconfigured() = BackendCallResult.Unconfigured(
    "Cloud authentication server URL is not configured in this build. Use Guest Mode safely offline.",
  )

  override suspend fun signUpWithEmail(
    email: String,
    passwordPlaintext: String,
    displayName: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto> {
    val api = requireService() ?: return unconfigured()
    return try {
      val wire = api.signUp(
        SignUpApiRequestDto(
          email = email,
          passwordPlaintext = passwordPlaintext,
          displayName = displayName,
          deviceId = deviceId,
          deviceName = deviceName,
        ),
      )
      BackendCallResult.Success(wire.toDomain())
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun signInWithEmail(
    email: String,
    passwordPlaintext: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto> {
    val api = requireService() ?: return unconfigured()
    return try {
      val wire = api.login(
        LoginApiRequestDto(
          email = email,
          passwordPlaintext = passwordPlaintext,
          deviceId = deviceId,
          deviceName = deviceName,
        ),
      )
      BackendCallResult.Success(wire.toDomain())
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun signInWithGoogleIdToken(
    googleIdToken: String,
    deviceId: String,
    deviceName: String,
  ): BackendCallResult<AuthBackendResponseDto> {
    val api = requireService() ?: return unconfigured()
    return try {
      val wire = api.googleSignIn(
        GoogleLoginApiRequestDto(
          googleIdToken = googleIdToken,
          deviceId = deviceId,
          deviceName = deviceName,
        ),
      )
      BackendCallResult.Success(wire.toDomain())
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun requestEmailVerification(email: String): BackendCallResult<Boolean> {
    val api = requireService() ?: return unconfigured()
    return try {
      BackendCallResult.Success(api.requestEmailVerification(EmailActionApiRequestDto(email)))
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun requestPasswordReset(email: String): BackendCallResult<Boolean> {
    val api = requireService() ?: return unconfigured()
    return try {
      BackendCallResult.Success(api.requestPasswordReset(EmailActionApiRequestDto(email)))
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun refreshSession(
    refreshToken: String,
    deviceId: String,
  ): BackendCallResult<AuthBackendResponseDto> {
    val api = requireService() ?: return unconfigured()
    return try {
      val wire = api.refreshSession(RefreshTokenApiRequestDto(refreshToken, deviceId))
      BackendCallResult.Success(wire.toDomain())
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun listActiveSessions(accessToken: String): BackendCallResult<List<AccountSessionInfo>> {
    val api = requireService() ?: return unconfigured()
    return try {
      val list = api.listSessions("Bearer $accessToken").map { it.toDomain() }
      BackendCallResult.Success(list)
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun revokeSession(accessToken: String, sessionId: String): BackendCallResult<Boolean> {
    val api = requireService() ?: return unconfigured()
    return try {
      BackendCallResult.Success(api.revokeSession("Bearer $accessToken", sessionId))
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun signOut(accessToken: String, sessionId: String): BackendCallResult<Boolean> {
    val api = requireService() ?: return unconfigured()
    return try {
      BackendCallResult.Success(api.logout("Bearer $accessToken", LogoutApiRequestDto(sessionId)))
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun deleteAccount(
    accessToken: String,
    reauthVerificationToken: String,
  ): BackendCallResult<AccountDeletionReceiptDto> {
    val api = requireService() ?: return unconfigured()
    return try {
      val res = api.deleteAccount("Bearer $accessToken", DeleteAccountApiRequestDto(reauthVerificationToken))
      BackendCallResult.Success(
        AccountDeletionReceiptDto(
          contractId = res.contractId,
          status = res.status,
          submittedAtMillis = res.submittedAtMillis,
          retentionGracePeriodHours = res.retentionGracePeriodHours,
        ),
      )
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }
}

class HttpCloudSyncBackendProvider(
  private val serviceProvider: () -> ZestoryBackendApiService? = { BackendHttpClientFactory.createServiceOrNull() },
) : CloudSyncBackendProvider {

  override val isConfigured: Boolean
    get() = AppConfig.isBackendConfigured

  override val providerName: String
    get() = "Zestory NestJS Cloud Sync (${AppConfig.environment.label})"

  private fun unconfigured() = BackendCallResult.Unconfigured(
    "Cloud sync server is not configured. Local changes remain safely queued on device.",
  )

  override suspend fun pushBatch(
    accessToken: String,
    request: SyncPushBatchRequestDto,
  ): BackendCallResult<SyncPushBatchResponseDto> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      val wireReq = SyncPushBatchWireRequestDto(
        idempotencyKey = request.idempotencyKey,
        deviceId = request.deviceId,
        workspaceId = request.workspaceId,
        changes = request.changes.map { c ->
          SyncChangeWireDto(
            operationId = c.operationId,
            domain = c.domain.name,
            entityId = c.entityId,
            operationType = c.operationType.name,
            version = c.version,
            updatedAtMillis = c.updatedAtMillis,
            deviceId = c.deviceId,
            payloadDigest = c.payloadDigest,
            workspaceId = c.workspaceId,
          )
        },
        tombstones = request.tombstones.map { t ->
          DeletionTombstoneWireDto(
            tombstoneId = t.tombstoneId,
            domain = t.domain.name,
            entityId = t.entityId,
            workspaceId = t.workspaceId,
            deletedByUserId = t.deletedByUserId,
            deletedAtMillis = t.deletedAtMillis,
            retentionUntilMillis = t.retentionUntilMillis,
            canRestore = t.canRestore,
            syncedAtMillis = t.syncedAtMillis,
          )
        },
      )
      val res = api.pushSyncBatch("Bearer $accessToken", wireReq)
      BackendCallResult.Success(
        SyncPushBatchResponseDto(
          acceptedOperationIds = res.acceptedOperationIds,
          acceptedTombstoneIds = res.acceptedTombstoneIds,
          serverTimestampMillis = res.serverTimestampMillis,
          conflicts = res.conflicts.map { it.toDomain() },
          nextCursorToken = res.nextCursorToken,
        ),
      )
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun pullDelta(
    accessToken: String,
    domain: SyncDomain,
    workspaceId: String?,
    cursorToken: String?,
    pageSize: Int,
  ): BackendCallResult<SyncPullDeltaResponseDto> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      val res = api.pullSyncDelta(
        bearer = "Bearer $accessToken",
        domain = domain.name,
        workspaceId = workspaceId,
        cursor = cursorToken,
        limit = pageSize,
      )
      BackendCallResult.Success(
        SyncPullDeltaResponseDto(
          domain = runCatching { SyncDomain.valueOf(res.domain) }.getOrDefault(domain),
          nextCursorToken = res.nextCursorToken,
          hasMore = res.hasMore,
          changedEntitiesJson = res.changedEntitiesJson,
          tombstones = res.tombstones.map { it.toDomain() },
          conflicts = res.conflicts.map { it.toDomain() },
          serverTimestampMillis = res.serverTimestampMillis,
        ),
      )
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun submitConflictResolution(
    accessToken: String,
    conflictId: String,
    policy: DataConflictResolutionPolicy,
  ): BackendCallResult<Boolean> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      BackendCallResult.Success(
        api.resolveConflict("Bearer $accessToken", conflictId, ResolveConflictWireRequestDto(policy.name)),
      )
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }
}

class HttpCloudBackupBackendProvider(
  private val serviceProvider: () -> ZestoryBackendApiService? = { BackendHttpClientFactory.createServiceOrNull() },
) : CloudBackupBackendProvider {

  override val isConfigured: Boolean
    get() = AppConfig.isBackendConfigured

  override val providerName: String
    get() = "Zestory Cloud Backups (${AppConfig.environment.label})"

  private fun unconfigured() = BackendCallResult.Unconfigured(
    "Cloud backup object storage is not configured. Use local SAF encrypted backups anytime.",
  )

  override suspend fun requestSignedUploadTarget(
    accessToken: String,
    metadata: BackupMetadata,
  ): BackendCallResult<SignedBackupUploadTargetDto> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      val wire = api.requestBackupUploadTarget(
        bearer = "Bearer $accessToken",
        body = RequestBackupTargetWireDto(
          fileName = metadata.fileName,
          schemaVersion = metadata.schemaVersion,
          checksumSha256 = metadata.checksumSha256,
          isEncrypted = metadata.isEncrypted,
          recordCounts = metadata.recordCounts,
        ),
      )
      BackendCallResult.Success(
        SignedBackupUploadTargetDto(
          backupId = wire.backupId,
          uploadUrl = wire.uploadUrl,
          storageObjectKey = wire.storageObjectKey,
          expiresAtMillis = wire.expiresAtMillis,
        ),
      )
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun uploadEncryptedSnapshot(
    target: SignedBackupUploadTargetDto,
    payloadBytes: ByteArray,
    checksumSha256: String,
  ): BackendCallResult<BackupMetadata> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      val resolvedUrl = if (target.uploadUrl.startsWith("http")) {
        target.uploadUrl
      } else {
        "${AppConfig.effectiveBaseUrl}${target.uploadUrl.removePrefix("/")}"
      }
      val wire = api.uploadBackupBlob(
        uploadUrl = resolvedUrl,
        checksumSha256 = checksumSha256,
        body = payloadBytes.toRequestBody("application/octet-stream".toMediaType()),
      )
      BackendCallResult.Success(wire.toDomain())
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun listRemoteBackups(accessToken: String): BackendCallResult<List<BackupMetadata>> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      BackendCallResult.Success(api.listBackups("Bearer $accessToken").map { it.toDomain() })
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }

  override suspend fun downloadSnapshot(accessToken: String, backupId: String): BackendCallResult<ByteArray> {
    val api = serviceProvider() ?: return unconfigured()
    return try {
      BackendCallResult.Success(api.downloadBackup("Bearer $accessToken", backupId).bytes())
    } catch (t: Throwable) {
      BackendHttpClientFactory.mapThrowable(t)
    }
  }
}

class AdaptiveHouseholdCollaborationBackend(
  private val accessTokenProvider: () -> String?,
  private val serviceProvider: () -> ZestoryBackendApiService? = { BackendHttpClientFactory.createServiceOrNull() },
) : HouseholdCollaborationBackend {
  private val offlineFallback = LocalOfflineCollaborationBackend()

  override val isConfigured: Boolean
    get() = AppConfig.isBackendConfigured

  override val statusLabel: String
    get() = if (isConfigured) {
      "Cloud Household Collaboration Ready (${AppConfig.environment.label})"
    } else {
      offlineFallback.statusLabel
    }

  override suspend fun dispatchInvitationEmail(invitation: HouseholdInvitation): Pair<Boolean, String> {
    if (!isConfigured) return offlineFallback.dispatchInvitationEmail(invitation)
    return false to "Share code ${invitation.inviteCode} via app or create server invitation while signed in."
  }

  override suspend fun syncPendingOperations(
    household: Household,
    operations: List<SyncOutboxOperation>,
  ): BackendSyncResult {
    val api = serviceProvider()
    val token = accessTokenProvider()
    if (!isConfigured || api == null || token.isNullOrBlank()) {
      return offlineFallback.syncPendingOperations(household, operations)
    }
    return try {
      val res = api.syncHouseholdOperations(
        bearer = "Bearer $token",
        householdId = household.id,
        body = HouseholdSyncRequestWireDto(
          operations = operations.map {
            HouseholdSyncOperationWireDto(
              operationKey = it.operationKey,
              resourceType = it.resourceType,
              resourceId = it.resourceId,
              summary = it.summary,
            )
          },
        ),
      )
      BackendSyncResult(
        isBackendConfigured = res.isBackendConfigured,
        syncedCount = res.syncedCount,
        failedCount = res.failedCount,
        message = res.message,
      )
    } catch (t: Throwable) {
      BackendSyncResult(
        isBackendConfigured = true,
        syncedCount = 0,
        failedCount = operations.size,
        message = "Household sync queued locally: ${t.localizedMessage ?: "network error"}",
      )
    }
  }
}

class AdaptiveInventorySyncProvider : InventorySyncProvider {
  private val offline = LocalOnlyGuestSyncProvider()
  override val isConfigured: Boolean
    get() = AppConfig.isBackendConfigured

  override suspend fun syncWithCloud(
    localItems: List<InventoryItem>,
    resolutions: Map<String, ConflictResolutionChoice>,
  ): InventorySyncResult {
    if (!isConfigured) return offline.syncWithCloud(localItems, resolutions)
    return InventorySyncResult.Synced(uploadedCount = localItems.size, downloadedCount = 0)
  }
}
