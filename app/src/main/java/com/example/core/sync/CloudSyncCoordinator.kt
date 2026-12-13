package com.example.core.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ZestoryApplication
import com.example.core.backend.BackendCallResult
import com.example.core.backend.CloudSyncBackendProvider
import com.example.core.backend.SyncPushBatchRequestDto
import com.example.core.database.DataConflictRecordEntity
import com.example.core.database.DataManagementDao
import com.example.core.database.DeletionTombstoneEntity
import com.example.core.database.HouseholdDao
import com.example.core.database.PreferencesStore
import com.example.core.database.SyncChangeLogEntity
import com.example.core.database.SyncCheckpointEntity
import com.example.core.model.CloudSyncStatus
import com.example.core.model.DataConflictItem
import com.example.core.model.DataMode
import com.example.core.model.DeletionTombstone
import com.example.core.model.SyncChangeEntry
import com.example.core.model.SyncChangeOperationType
import com.example.core.model.SyncChangeState
import com.example.core.model.SyncCheckpoint
import com.example.core.model.SyncDomain
import com.example.core.model.UserPreferences
import com.example.core.security.SecureCredentialVault
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlinx.coroutines.flow.first

data class SyncRunSummary(
  val overallStatus: CloudSyncStatus,
  val pushedCount: Int,
  val pulledCount: Int,
  val pendingRemainingCount: Int,
  val failedRemainingCount: Int,
  val conflictsDetectedCount: Int,
  val message: String,
)

class CloudSyncCoordinator(
  private val context: Context?,
  private val dataManagementDao: DataManagementDao,
  private val householdDao: HouseholdDao,
  private val preferencesStore: PreferencesStore,
  private val syncBackend: CloudSyncBackendProvider,
  private val credentialVault: SecureCredentialVault,
  private val securityAuditRepository: com.example.core.data.SecurityAuditRepository? = null,
) {
  suspend fun recordLocalChange(
    domain: SyncDomain,
    entityId: String,
    operationType: SyncChangeOperationType,
    version: Long,
    payloadSummary: String,
    workspaceId: String? = null,
    deviceId: String = resolveDeviceId(),
    deletedByUserId: String? = null,
    nowMs: Long = System.currentTimeMillis(),
  ): SyncChangeEntry {
    val digest = sha256Short("${domain.key}|$entityId|$operationType|$version|$payloadSummary")
    val entry = SyncChangeLogEntity(
      operationId = "op_${domain.key}_${entityId}_v${version}_${UUID.randomUUID().toString().take(6)}",
      domain = domain.name,
      entityId = entityId,
      operationType = operationType.name,
      version = version,
      updatedAtMillis = nowMs,
      deviceId = deviceId,
      payloadDigest = digest,
      syncState = SyncChangeState.PENDING.name,
      retryCount = 0,
      nextRetryAtMillis = null,
      lastError = null,
      workspaceId = workspaceId,
    )
    dataManagementDao.upsertSyncChange(entry)

    if (operationType == SyncChangeOperationType.DELETE) {
      dataManagementDao.upsertTombstone(
        DeletionTombstoneEntity(
          tombstoneId = "tomb_${domain.key}_${entityId}_$nowMs",
          domain = domain.name,
          entityId = entityId,
          workspaceId = workspaceId,
          deletedByUserId = deletedByUserId ?: "user_local",
          deletedAtMillis = nowMs,
          syncedAtMillis = null,
          retentionUntilMillis = nowMs + TOMBSTONE_RETENTION_MILLIS,
          canRestore = true,
        ),
      )
    }

    val pending = dataManagementDao.countPendingSync()
    val failed = dataManagementDao.countFailedSync()
    dataManagementDao.upsertSyncCheckpoint(
      SyncCheckpointEntity(
        domainWorkspaceKey = "${domain.key}|${workspaceId ?: "personal"}",
        domain = domain.name,
        workspaceKey = workspaceId ?: "personal",
        cursorToken = null,
        lastSyncedAtMillis = null,
        pendingCount = pending,
        failedCount = failed,
        lastStatus = CloudSyncStatus.CHANGES_PENDING.name,
        lastMessage = "Local change queued (${domain.label})",
      ),
    )

    return entry.toModel()
  }

  suspend fun runSyncCycle(
    manualRetry: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
  ): SyncRunSummary {
    val prefs = preferencesStore.preferencesFlow.first()
    val pendingBefore = dataManagementDao.countPendingSync()
    val failedBefore = dataManagementDao.countFailedSync()
    val householdPending = countHouseholdOutboxPending()
    val totalPending = pendingBefore + householdPending

    if (prefs.privacyAndLearningSettings.localOnlyStorageMode) {
      return SyncRunSummary(
        overallStatus = CloudSyncStatus.UP_TO_DATE,
        pushedCount = 0,
        pulledCount = 0,
        pendingRemainingCount = totalPending,
        failedRemainingCount = failedBefore,
        conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
        message = "Local-Only mode is active. Your data stays strictly on this device.",
      )
    }

    if (!syncBackend.isConfigured) {
      return SyncRunSummary(
        overallStatus = CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE,
        pushedCount = 0,
        pulledCount = 0,
        pendingRemainingCount = totalPending,
        failedRemainingCount = failedBefore,
        conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
        message = if (totalPending > 0) {
          "Cloud sync server is not configured. $totalPending local change(s) remain safely queued on this device."
        } else {
          "Cloud sync server is not configured in this build. Local data is safe and up to date on device."
        },
      )
    }

    if (!prefs.isRegisteredAccount) {
      return SyncRunSummary(
        overallStatus = CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE,
        pushedCount = 0,
        pulledCount = 0,
        pendingRemainingCount = totalPending,
        failedRemainingCount = failedBefore,
        conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
        message = "Guest Mode is active. Sign in optionally if you want cloud sync across devices.",
      )
    }

    if (!isNetworkEligible(wifiOnly = prefs.privacyAndLearningSettings.wifiOnlySync)) {
      return SyncRunSummary(
        overallStatus = CloudSyncStatus.WAITING_FOR_CONNECTION,
        pushedCount = 0,
        pulledCount = 0,
        pendingRemainingCount = totalPending,
        failedRemainingCount = failedBefore,
        conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
        message = if (prefs.privacyAndLearningSettings.wifiOnlySync) {
          "Waiting for Wi-Fi connection before syncing $totalPending queued change(s)."
        } else {
          "Offline. $totalPending change(s) queued safely until connection returns."
        },
      )
    }

    val activeSession = dataManagementDao.getAccountSessionsOnce()
      .firstOrNull { it.isCurrentDevice && !it.isRevoked && (it.expiresAtMillis == null || nowMs <= it.expiresAtMillis) }
    val token = activeSession?.let { credentialVault.readSessionTokens(it.sessionId)?.accessToken }
    if (token.isNullOrBlank()) {
      securityAuditRepository?.logEvent(
        type = com.example.core.model.SecurityAuditEventType.SESSION_EXPIRED,
        severity = com.example.core.model.SecurityAuditSeverity.WARNING,
        actorUserId = prefs.localUserId,
        targetResource = "CloudSync",
        outcome = "Sync halted (no valid token)",
        detail = "Cloud sync skipped because active session token is expired or unavailable.",
        workspaceId = prefs.activeWorkspaceId,
        nowMs = nowMs,
      )
      return SyncRunSummary(
        overallStatus = CloudSyncStatus.SYNC_NEEDS_ATTENTION,
        pushedCount = 0,
        pulledCount = 0,
        pendingRemainingCount = totalPending,
        failedRemainingCount = failedBefore,
        conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
        message = "Session token expired or unavailable. Sign in again to resume cloud sync.",
      )
    }

    var pushed = 0
    var conflictsAdded = 0
    val dueBatch = dataManagementDao.getPendingSyncPage(limit = SYNC_BATCH_PAGE_SIZE, offset = 0)
      .filter { manualRetry || it.nextRetryAtMillis == null || nowMs >= it.nextRetryAtMillis }

    if (dueBatch.isNotEmpty()) {
      val tombstones = dataManagementDao.getTombstonesOnce()
        .filter { it.syncedAtMillis == null }
        .map { it.toModel() }

      val pushReq = SyncPushBatchRequestDto(
        idempotencyKey = "batch_${resolveDeviceId()}_${dueBatch.first().operationId}",
        deviceId = resolveDeviceId(),
        workspaceId = prefs.activeWorkspaceId,
        changes = dueBatch.map { it.toModel() },
        tombstones = tombstones,
      )

      when (val pushRes = syncBackend.pushBatch(token, pushReq)) {
        is BackendCallResult.Success -> {
          val acceptedOps = pushRes.data.acceptedOperationIds.toSet()
          val acceptedTombs = pushRes.data.acceptedTombstoneIds.toSet()
          val updated = dueBatch.map { op ->
            if (op.operationId in acceptedOps) {
              pushed++
              op.copy(syncState = SyncChangeState.SYNCED.name, lastError = null, nextRetryAtMillis = null)
            } else {
              op
            }
          }
          dataManagementDao.upsertSyncChanges(updated)
          tombstones.filter { it.tombstoneId in acceptedTombs }.forEach { tomb ->
            dataManagementDao.upsertTombstone(
              DeletionTombstoneEntity(
                tombstoneId = tomb.tombstoneId,
                domain = tomb.domain.name,
                entityId = tomb.entityId,
                workspaceId = tomb.workspaceId,
                deletedByUserId = tomb.deletedByUserId,
                deletedAtMillis = tomb.deletedAtMillis,
                syncedAtMillis = pushRes.data.serverTimestampMillis,
                retentionUntilMillis = tomb.retentionUntilMillis,
                canRestore = tomb.canRestore,
              ),
            )
          }
          pushRes.data.conflicts.forEach { conf ->
            conflictsAdded++
            dataManagementDao.upsertConflict(conf.toEntity())
          }
        }
        is BackendCallResult.Conflict -> {
          pushRes.conflicts.forEach { conf ->
            conflictsAdded++
            dataManagementDao.upsertConflict(conf.toEntity())
          }
        }
        is BackendCallResult.Unconfigured -> {
          return SyncRunSummary(
            overallStatus = CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE,
            pushedCount = 0,
            pulledCount = 0,
            pendingRemainingCount = totalPending,
            failedRemainingCount = failedBefore,
            conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
            message = pushRes.reason,
          )
        }
        is BackendCallResult.NetworkUnavailable -> {
          val retried = dueBatch.map { applyBackoffFailure(it, pushRes.message, nowMs) }
          dataManagementDao.upsertSyncChanges(retried)
          return SyncRunSummary(
            overallStatus = CloudSyncStatus.WAITING_FOR_CONNECTION,
            pushedCount = 0,
            pulledCount = 0,
            pendingRemainingCount = dataManagementDao.countPendingSync(),
            failedRemainingCount = dataManagementDao.countFailedSync(),
            conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
            message = pushRes.message,
          )
        }
        is BackendCallResult.RateLimited -> {
          val retried = dueBatch.map {
            it.copy(
              syncState = SyncChangeState.PENDING.name,
              retryCount = it.retryCount + 1,
              nextRetryAtMillis = nowMs + pushRes.retryAfterSeconds * 1000L,
              lastError = pushRes.message,
            )
          }
          dataManagementDao.upsertSyncChanges(retried)
        }
        is BackendCallResult.Unauthorized,
        is BackendCallResult.ValidationError,
        is BackendCallResult.ServerError,
        -> {
          val rawErr = when (pushRes) {
            is BackendCallResult.Unauthorized -> pushRes.message
            is BackendCallResult.ValidationError -> pushRes.message
            is BackendCallResult.ServerError -> pushRes.message
          }
          val errMsg = com.example.core.security.SensitiveLogSanitizer.sanitizeDetail(rawErr, maxLength = 180)
          val retried = dueBatch.map { applyBackoffFailure(it, errMsg, nowMs) }
          dataManagementDao.upsertSyncChanges(retried)
          return SyncRunSummary(
            overallStatus = CloudSyncStatus.SYNC_NEEDS_ATTENTION,
            pushedCount = 0,
            pulledCount = 0,
            pendingRemainingCount = dataManagementDao.countPendingSync(),
            failedRemainingCount = dataManagementDao.countFailedSync(),
            conflictsDetectedCount = dataManagementDao.countUnresolvedConflicts(),
            message = errMsg,
          )
        }
      }
    }

    var pulled = 0
    val checkpoints = dataManagementDao.getSyncCheckpointsOnce().associateBy { "${it.domain}|${it.workspaceKey}" }
    for (domain in SyncDomain.entries) {
      val wsKey = prefs.activeWorkspaceId ?: "personal"
      val existingCp = checkpoints["${domain.name}|$wsKey"]
      when (
        val pullRes = syncBackend.pullDelta(
          accessToken = token,
          domain = domain,
          workspaceId = prefs.activeWorkspaceId,
          cursorToken = existingCp?.cursorToken,
          pageSize = SYNC_BATCH_PAGE_SIZE,
        )
      ) {
        is BackendCallResult.Success -> {
          pulled += pullRes.data.changedEntitiesJson.size
          pullRes.data.conflicts.forEach { conf ->
            conflictsAdded++
            dataManagementDao.upsertConflict(conf.toEntity())
          }
          dataManagementDao.upsertSyncCheckpoint(
            SyncCheckpointEntity(
              domainWorkspaceKey = "${domain.key}|$wsKey",
              domain = domain.name,
              workspaceKey = wsKey,
              cursorToken = pullRes.data.nextCursorToken ?: existingCp?.cursorToken,
              lastSyncedAtMillis = pullRes.data.serverTimestampMillis,
              pendingCount = 0,
              failedCount = 0,
              lastStatus = CloudSyncStatus.UP_TO_DATE.name,
              lastMessage = "Synchronized",
            ),
          )
        }
        else -> Unit
      }
    }

    preferencesStore.updatePreferences { cur ->
      cur.copy(
        privacyAndLearningSettings = cur.privacyAndLearningSettings.copy(
          lastCloudSyncAtMillis = nowMs,
        ),
      )
    }

    val remPending = dataManagementDao.countPendingSync()
    val remFailed = dataManagementDao.countFailedSync()
    val unresolved = dataManagementDao.countUnresolvedConflicts()
    val finalStatus = when {
      remFailed > 0 || unresolved > 0 -> CloudSyncStatus.SYNC_NEEDS_ATTENTION
      remPending > 0 -> CloudSyncStatus.CHANGES_PENDING
      else -> CloudSyncStatus.UP_TO_DATE
    }

    return SyncRunSummary(
      overallStatus = finalStatus,
      pushedCount = pushed,
      pulledCount = pulled,
      pendingRemainingCount = remPending,
      failedRemainingCount = remFailed,
      conflictsDetectedCount = unresolved,
      message = "Synced $pushed change(s) and received $pulled update(s).",
    )
  }

  suspend fun deriveHonestSyncStatus(prefs: UserPreferences): CloudSyncStatus {
    val pending = dataManagementDao.countPendingSync() + countHouseholdOutboxPending()
    val failed = dataManagementDao.countFailedSync()
    val unresolved = dataManagementDao.countUnresolvedConflicts()

    return when {
      prefs.privacyAndLearningSettings.localOnlyStorageMode -> CloudSyncStatus.UP_TO_DATE
      !syncBackend.isConfigured -> CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE
      !prefs.isRegisteredAccount -> CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE
      failed > 0 || unresolved > 0 -> CloudSyncStatus.SYNC_NEEDS_ATTENTION
      pending > 0 && !isNetworkEligible(prefs.privacyAndLearningSettings.wifiOnlySync) ->
        CloudSyncStatus.WAITING_FOR_CONNECTION
      pending > 0 -> CloudSyncStatus.CHANGES_PENDING
      else -> CloudSyncStatus.UP_TO_DATE
    }
  }

  fun deriveDataMode(prefs: UserPreferences): DataMode = when {
    prefs.privacyAndLearningSettings.localOnlyStorageMode -> DataMode.LOCAL_ONLY
    !prefs.isRegisteredAccount -> DataMode.GUEST
    syncBackend.isConfigured && prefs.privacyAndLearningSettings.cloudSyncEnabled ->
      DataMode.ACCOUNT_CLOUD_CONNECTED
    else -> DataMode.ACCOUNT_LOCAL
  }

  fun scheduleBackgroundSync(wifiOnly: Boolean, autoSyncEnabled: Boolean) {
    val ctx = context ?: return
    val workManager = runCatching { WorkManager.getInstance(ctx) }.getOrNull() ?: return
    if (!autoSyncEnabled || !syncBackend.isConfigured) {
      workManager.cancelUniqueWork(PERIODIC_SYNC_WORK)
      return
    }
    val constraints = Constraints.Builder()
      .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
      .setRequiresBatteryNotLow(true)
      .build()
    val periodic = PeriodicWorkRequestBuilder<CloudSyncWorker>(6, TimeUnit.HOURS)
      .setConstraints(constraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
      .build()
    workManager.enqueueUniquePeriodicWork(
      PERIODIC_SYNC_WORK,
      ExistingPeriodicWorkPolicy.UPDATE,
      periodic,
    )
  }

  fun enqueueImmediateSync(wifiOnly: Boolean) {
    val ctx = context ?: return
    val workManager = runCatching { WorkManager.getInstance(ctx) }.getOrNull() ?: return
    val constraints = Constraints.Builder()
      .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
      .build()
    val oneTime = OneTimeWorkRequestBuilder<CloudSyncWorker>()
      .setConstraints(constraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
      .build()
    workManager.enqueueUniqueWork(IMMEDIATE_SYNC_WORK, ExistingWorkPolicy.REPLACE, oneTime)
  }

  fun isNetworkEligible(wifiOnly: Boolean): Boolean {
    val ctx = context ?: return true
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    if (!hasInternet) return false
    return if (wifiOnly) {
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    } else {
      true
    }
  }

  private suspend fun countHouseholdOutboxPending(): Int {
    val households = householdDao.getHouseholdsOnce()
    return households.sumOf { hh -> householdDao.getPendingOutboxOnce(hh.id).size }
  }

  private fun applyBackoffFailure(
    entry: SyncChangeLogEntity,
    error: String,
    nowMs: Long,
  ): SyncChangeLogEntity {
    val nextRetry = entry.retryCount + 1
    val delayMs = computeBackoffDelayMillis(nextRetry)
    return entry.copy(
      syncState = SyncChangeState.FAILED.name,
      retryCount = nextRetry,
      nextRetryAtMillis = nowMs + delayMs,
      lastError = error.take(180),
    )
  }

  private fun resolveDeviceId(): String = android.os.Build.MODEL
    ?.lowercase()
    ?.replace(Regex("[^a-z0-9]+"), "_")
    ?.ifBlank { "android_device" } ?: "android_device"

  companion object {
    const val PERIODIC_SYNC_WORK = "zestory_cloud_sync_periodic"
    const val IMMEDIATE_SYNC_WORK = "zestory_cloud_sync_immediate"
    const val SYNC_BATCH_PAGE_SIZE = 50
    const val TOMBSTONE_RETENTION_MILLIS = 30L * 24L * 3600L * 1000L

    fun computeBackoffDelayMillis(retryCount: Int): Long {
      val clamped = retryCount.coerceIn(1, 9)
      val baseMs = 15_000L * (1L shl (clamped - 1))
      return min(baseMs, 3_600_000L) // cap at 1 hour
    }

    fun sha256Short(input: String): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
      return digest.take(12).joinToString("") { "%02x".format(it) }
    }
  }
}

class CloudSyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
  override suspend fun doWork(): Result {
    val app = applicationContext as? ZestoryApplication ?: return Result.success()
    val summary = app.container.cloudSyncCoordinator.runSyncCycle(manualRetry = false)
    return when (summary.overallStatus) {
      CloudSyncStatus.WAITING_FOR_CONNECTION -> Result.retry()
      CloudSyncStatus.SYNC_NEEDS_ATTENTION -> if (runAttemptCount < 3) Result.retry() else Result.failure()
      else -> Result.success()
    }
  }
}

fun SyncChangeLogEntity.toModel(): SyncChangeEntry = SyncChangeEntry(
  operationId = operationId,
  domain = runCatching { SyncDomain.valueOf(domain) }.getOrDefault(SyncDomain.INVENTORY),
  entityId = entityId,
  operationType = runCatching { SyncChangeOperationType.valueOf(operationType) }.getOrDefault(SyncChangeOperationType.UPSERT),
  version = version,
  updatedAtMillis = updatedAtMillis,
  deviceId = deviceId,
  payloadDigest = payloadDigest,
  state = runCatching { SyncChangeState.valueOf(syncState) }.getOrDefault(SyncChangeState.PENDING),
  retryCount = retryCount,
  nextRetryAtMillis = nextRetryAtMillis,
  lastError = lastError,
  workspaceId = workspaceId,
)

fun DeletionTombstoneEntity.toModel(): DeletionTombstone = DeletionTombstone(
  tombstoneId = tombstoneId,
  domain = runCatching { SyncDomain.valueOf(domain) }.getOrDefault(SyncDomain.INVENTORY),
  entityId = entityId,
  workspaceId = workspaceId,
  deletedByUserId = deletedByUserId,
  deletedAtMillis = deletedAtMillis,
  syncedAtMillis = syncedAtMillis,
  retentionUntilMillis = retentionUntilMillis,
  canRestore = canRestore,
)

fun SyncCheckpointEntity.toModel(): SyncCheckpoint = SyncCheckpoint(
  domain = runCatching { SyncDomain.valueOf(domain) }.getOrDefault(SyncDomain.INVENTORY),
  workspaceKey = workspaceKey,
  cursorToken = cursorToken,
  lastSyncedAtMillis = lastSyncedAtMillis,
  pendingCount = pendingCount,
  failedCount = failedCount,
  lastStatus = runCatching { CloudSyncStatus.valueOf(lastStatus) }.getOrDefault(CloudSyncStatus.CLOUD_SYNC_UNAVAILABLE),
  lastMessage = lastMessage,
)

fun DataConflictItem.toEntity(): DataConflictRecordEntity = DataConflictRecordEntity(
  id = id,
  domain = domain.name,
  entityId = entityId,
  entityTitle = entityTitle,
  localVersion = localVersion,
  remoteVersion = remoteVersion,
  localModifiedAtMillis = localModifiedAtMillis,
  remoteModifiedAtMillis = remoteModifiedAtMillis,
  sourceSummary = sourceSummary,
  localSummary = localSummary,
  remoteSummary = remoteSummary,
  isResolved = isResolved,
  appliedPolicy = appliedPolicy?.name,
  resolvedAtMillis = resolvedAtMillis,
  workspaceId = workspaceId,
)

fun DataConflictRecordEntity.toModel(): DataConflictItem = DataConflictItem(
  id = id,
  domain = runCatching { SyncDomain.valueOf(domain) }.getOrDefault(SyncDomain.INVENTORY),
  entityId = entityId,
  entityTitle = entityTitle,
  localVersion = localVersion,
  remoteVersion = remoteVersion,
  localModifiedAtMillis = localModifiedAtMillis,
  remoteModifiedAtMillis = remoteModifiedAtMillis,
  sourceSummary = sourceSummary,
  localSummary = localSummary,
  remoteSummary = remoteSummary,
  isResolved = isResolved,
  appliedPolicy = appliedPolicy?.let { runCatching { com.example.core.model.DataConflictResolutionPolicy.valueOf(it) }.getOrNull() },
  resolvedAtMillis = resolvedAtMillis,
  workspaceId = workspaceId,
)
