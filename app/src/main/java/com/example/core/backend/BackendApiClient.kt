package com.example.core.backend

import com.example.core.common.AppConfig
import com.example.core.model.AccountSessionInfo
import com.example.core.model.AuthMethod
import com.example.core.model.BackupMetadata
import com.example.core.model.DataConflictItem
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.DeletionTombstone
import com.example.core.model.SyncChangeEntry
import com.example.core.model.SyncChangeOperationType
import com.example.core.model.SyncChangeState
import com.example.core.model.SyncDomain
import com.example.core.security.SensitiveLogSanitizer
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

@JsonClass(generateAdapter = true)
data class SignUpApiRequestDto(
  val email: String,
  val passwordPlaintext: String,
  val displayName: String,
  val deviceId: String,
  val deviceName: String,
)

@JsonClass(generateAdapter = true)
data class LoginApiRequestDto(
  val email: String,
  val passwordPlaintext: String,
  val deviceId: String,
  val deviceName: String,
)

@JsonClass(generateAdapter = true)
data class GoogleLoginApiRequestDto(
  val googleIdToken: String,
  val deviceId: String,
  val deviceName: String,
)

@JsonClass(generateAdapter = true)
data class RefreshTokenApiRequestDto(
  val refreshToken: String,
  val deviceId: String,
)

@JsonClass(generateAdapter = true)
data class EmailActionApiRequestDto(val email: String)

@JsonClass(generateAdapter = true)
data class LogoutApiRequestDto(val sessionId: String)

@JsonClass(generateAdapter = true)
data class DeleteAccountApiRequestDto(val reauthVerificationToken: String)

@JsonClass(generateAdapter = true)
data class AccountSessionWireDto(
  val sessionId: String,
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
) {
  fun toDomain(): AccountSessionInfo = AccountSessionInfo(
    sessionId = sessionId,
    userId = userId,
    deviceId = deviceId,
    deviceName = deviceName,
    authMethod = runCatching { AuthMethod.valueOf(authMethod) }.getOrDefault(AuthMethod.EMAIL_PASSWORD),
    email = email,
    emailVerified = emailVerified,
    isCurrentDevice = isCurrentDevice,
    createdAtMillis = createdAtMillis,
    lastActiveAtMillis = lastActiveAtMillis,
    expiresAtMillis = expiresAtMillis,
    isRevoked = isRevoked,
  )
}

@JsonClass(generateAdapter = true)
data class AuthSessionWireDto(
  val userId: String,
  val email: String?,
  val displayName: String,
  val authMethod: String,
  val emailVerified: Boolean,
  val sessionInfo: AccountSessionWireDto,
  val accessToken: String,
  val refreshToken: String,
) {
  fun toDomain(): AuthBackendResponseDto = AuthBackendResponseDto(
    userId = userId,
    email = email,
    displayName = displayName,
    authMethod = runCatching { AuthMethod.valueOf(authMethod) }.getOrDefault(AuthMethod.EMAIL_PASSWORD),
    emailVerified = emailVerified,
    sessionInfo = sessionInfo.toDomain(),
    accessToken = accessToken,
    refreshToken = refreshToken,
  )
}

@JsonClass(generateAdapter = true)
data class AccountDeletionReceiptWireDto(
  val contractId: String,
  val status: String,
  val submittedAtMillis: Long,
  val retentionGracePeriodHours: Int,
)

@JsonClass(generateAdapter = true)
data class SyncChangeWireDto(
  val operationId: String,
  val domain: String,
  val entityId: String,
  val operationType: String,
  val version: Long,
  val updatedAtMillis: Long,
  val deviceId: String,
  val payloadDigest: String,
  val workspaceId: String?,
)

@JsonClass(generateAdapter = true)
data class DeletionTombstoneWireDto(
  val tombstoneId: String,
  val domain: String,
  val entityId: String,
  val workspaceId: String?,
  val deletedByUserId: String,
  val deletedAtMillis: Long,
  val retentionUntilMillis: Long,
  val canRestore: Boolean = true,
  val syncedAtMillis: Long? = null,
) {
  fun toDomain(): DeletionTombstone = DeletionTombstone(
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
}

@JsonClass(generateAdapter = true)
data class SyncConflictWireDto(
  val id: String,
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
) {
  fun toDomain(): DataConflictItem = DataConflictItem(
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
    appliedPolicy = appliedPolicy?.let { runCatching { DataConflictResolutionPolicy.valueOf(it) }.getOrNull() },
    resolvedAtMillis = resolvedAtMillis,
    workspaceId = workspaceId,
  )
}

@JsonClass(generateAdapter = true)
data class SyncPushBatchWireRequestDto(
  val idempotencyKey: String,
  val deviceId: String,
  val workspaceId: String?,
  val changes: List<SyncChangeWireDto>,
  val tombstones: List<DeletionTombstoneWireDto>,
)

@JsonClass(generateAdapter = true)
data class SyncPushBatchWireResponseDto(
  val acceptedOperationIds: List<String>,
  val acceptedTombstoneIds: List<String>,
  val serverTimestampMillis: Long,
  val conflicts: List<SyncConflictWireDto>,
  val nextCursorToken: String?,
)

@JsonClass(generateAdapter = true)
data class SyncPullDeltaWireResponseDto(
  val domain: String,
  val nextCursorToken: String?,
  val hasMore: Boolean,
  val changedEntitiesJson: List<String>,
  val tombstones: List<DeletionTombstoneWireDto>,
  val conflicts: List<SyncConflictWireDto>,
  val serverTimestampMillis: Long,
)

@JsonClass(generateAdapter = true)
data class ResolveConflictWireRequestDto(val policy: String)

@JsonClass(generateAdapter = true)
data class RequestBackupTargetWireDto(
  val fileName: String,
  val schemaVersion: Int,
  val checksumSha256: String,
  val isEncrypted: Boolean,
  val recordCounts: Map<String, Int>,
)

@JsonClass(generateAdapter = true)
data class SignedBackupUploadTargetWireDto(
  val backupId: String,
  val uploadUrl: String,
  val storageObjectKey: String,
  val expiresAtMillis: Long,
)

@JsonClass(generateAdapter = true)
data class BackupMetadataWireDto(
  val backupId: String,
  val fileName: String,
  val uriOrPath: String,
  val schemaVersion: Int,
  val createdAtMillis: Long,
  val recordCounts: Map<String, Int>,
  val checksumSha256: String,
  val isEncrypted: Boolean,
  val backupLocationType: String,
  val isVerified: Boolean,
) {
  fun toDomain(): BackupMetadata = BackupMetadata(
    backupId = backupId,
    fileName = fileName,
    uriOrPath = uriOrPath,
    schemaVersion = schemaVersion,
    createdAtMillis = createdAtMillis,
    recordCounts = recordCounts,
    checksumSha256 = checksumSha256,
    isEncrypted = isEncrypted,
    backupLocationType = backupLocationType,
    isVerified = isVerified,
  )
}

@JsonClass(generateAdapter = true)
data class HouseholdSyncOperationWireDto(
  val operationKey: String,
  val resourceType: String,
  val resourceId: String,
  val summary: String,
)

@JsonClass(generateAdapter = true)
data class HouseholdSyncRequestWireDto(
  val operations: List<HouseholdSyncOperationWireDto>,
)

@JsonClass(generateAdapter = true)
data class HouseholdSyncResponseWireDto(
  val isBackendConfigured: Boolean,
  val syncedCount: Int,
  val failedCount: Int,
  val message: String,
)

interface ZestoryBackendApiService {
  @POST("v1/auth/signup")
  suspend fun signUp(@Body body: SignUpApiRequestDto): AuthSessionWireDto

  @POST("v1/auth/login")
  suspend fun login(@Body body: LoginApiRequestDto): AuthSessionWireDto

  @POST("v1/auth/google")
  suspend fun googleSignIn(@Body body: GoogleLoginApiRequestDto): AuthSessionWireDto

  @POST("v1/auth/refresh")
  suspend fun refreshSession(@Body body: RefreshTokenApiRequestDto): AuthSessionWireDto

  @POST("v1/auth/verify-email")
  suspend fun requestEmailVerification(@Body body: EmailActionApiRequestDto): Boolean

  @POST("v1/auth/password-reset")
  suspend fun requestPasswordReset(@Body body: EmailActionApiRequestDto): Boolean

  @GET("v1/auth/sessions")
  suspend fun listSessions(@Header("Authorization") bearer: String): List<AccountSessionWireDto>

  @DELETE("v1/auth/sessions/{sessionId}")
  suspend fun revokeSession(
    @Header("Authorization") bearer: String,
    @Path("sessionId") sessionId: String,
  ): Boolean

  @POST("v1/auth/logout")
  suspend fun logout(
    @Header("Authorization") bearer: String,
    @Body body: LogoutApiRequestDto,
  ): Boolean

  @DELETE("v1/account")
  suspend fun deleteAccount(
    @Header("Authorization") bearer: String,
    @Body body: DeleteAccountApiRequestDto,
  ): AccountDeletionReceiptWireDto

  @POST("v1/sync/push")
  suspend fun pushSyncBatch(
    @Header("Authorization") bearer: String,
    @Body body: SyncPushBatchWireRequestDto,
  ): SyncPushBatchWireResponseDto

  @GET("v1/sync/pull")
  suspend fun pullSyncDelta(
    @Header("Authorization") bearer: String,
    @Query("domain") domain: String,
    @Query("workspaceId") workspaceId: String?,
    @Query("cursor") cursor: String?,
    @Query("limit") limit: Int,
  ): SyncPullDeltaWireResponseDto

  @POST("v1/sync/conflicts/{conflictId}/resolve")
  suspend fun resolveConflict(
    @Header("Authorization") bearer: String,
    @Path("conflictId") conflictId: String,
    @Body body: ResolveConflictWireRequestDto,
  ): Boolean

  @POST("v1/backups/upload-target")
  suspend fun requestBackupUploadTarget(
    @Header("Authorization") bearer: String,
    @Body body: RequestBackupTargetWireDto,
  ): SignedBackupUploadTargetWireDto

  @PUT
  suspend fun uploadBackupBlob(
    @Url uploadUrl: String,
    @Header("X-Checksum-Sha256") checksumSha256: String,
    @Body body: RequestBody,
  ): BackupMetadataWireDto

  @GET("v1/backups")
  suspend fun listBackups(@Header("Authorization") bearer: String): List<BackupMetadataWireDto>

  @GET("v1/backups/{backupId}/download")
  suspend fun downloadBackup(
    @Header("Authorization") bearer: String,
    @Path("backupId") backupId: String,
  ): okhttp3.ResponseBody

  @POST("v1/households/{householdId}/sync")
  suspend fun syncHouseholdOperations(
    @Header("Authorization") bearer: String,
    @Path("householdId") householdId: String,
    @Body body: HouseholdSyncRequestWireDto,
  ): HouseholdSyncResponseWireDto

  @GET("v1/config/monetization")
  suspend fun getMonetizationConfig(): com.example.core.ads.MonetizationRemoteConfigWireDto

  @GET("v1/media/visual-catalog")
  suspend fun getVisualCatalog(): com.example.core.visualization.VisualCatalogResponseWireDto
}

class CorrelationAndAuthInterceptor(
  private val accessTokenProvider: (() -> String?)? = null,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val req = chain.request()
    val builder = req.newBuilder()
      .header("X-Correlation-Id", req.header("X-Correlation-Id") ?: "corr_${UUID.randomUUID()}")
      .header("X-Request-Id", req.header("X-Request-Id") ?: "req_${UUID.randomUUID()}")
      .header("X-App-Version", AppConfig.APP_VERSION)

    val configuredHost = AppConfig.effectiveBaseUrl.takeIf { it.isNotBlank() }?.let { raw ->
      runCatching { java.net.URI(raw).host?.lowercase() }.getOrNull()
    }
    val isFirstPartyHost = configuredHost != null && req.url.host.equals(configuredHost, ignoreCase = true)

    if (isFirstPartyHost && req.header("Authorization").isNullOrBlank()) {
      val token = accessTokenProvider?.invoke()
      if (!token.isNullOrBlank()) {
        builder.header("Authorization", "Bearer $token")
      }
    }
    return chain.proceed(builder.build())
  }
}

class TokenRefreshAuthenticator(
  private val onRefreshToken: () -> String?,
) : Authenticator {
  override fun authenticate(route: Route?, response: Response): Request? {
    // Prevent infinite retry loops after one refresh attempt
    if (responseCount(response) >= 2) return null
    val path = response.request.url.encodedPath
    if (path.contains("/auth/login") || path.contains("/auth/signup") || path.contains("/auth/refresh")) {
      return null
    }
    val newAccessToken = onRefreshToken() ?: return null
    return response.request.newBuilder()
      .header("Authorization", "Bearer $newAccessToken")
      .build()
  }

  private fun responseCount(response: Response): Int {
    var result = 1
    var prior = response.priorResponse
    while (prior != null) {
      result++
      prior = prior.priorResponse
    }
    return result
  }
}

object BackendHttpClientFactory {
  private val moshi: Moshi = Moshi.Builder()
    .addLast(KotlinJsonAdapterFactory())
    .build()

  private val errorMapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  fun buildOkHttpClient(
    accessTokenProvider: (() -> String?)? = null,
    onRefreshToken: (() -> String?)? = null,
    enableRedactedLogging: Boolean = false,
  ): OkHttpClient {
    val builder = OkHttpClient.Builder()
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(45, TimeUnit.SECONDS)
      .writeTimeout(45, TimeUnit.SECONDS)
      .followRedirects(false)
      .followSslRedirects(false)
      .addInterceptor(CorrelationAndAuthInterceptor(accessTokenProvider))

    if (onRefreshToken != null) {
      builder.authenticator(TokenRefreshAuthenticator(onRefreshToken))
    }

    if (enableRedactedLogging) {
      val logger = HttpLoggingInterceptor.Logger { msg ->
        println("[ZestoryBackendHttp] ${SensitiveLogSanitizer.sanitizeDetail(msg, 220)}")
      }
      builder.addInterceptor(
        HttpLoggingInterceptor(logger).apply {
          level = HttpLoggingInterceptor.Level.BASIC
          redactHeader("Authorization")
          redactHeader("Cookie")
          redactHeader("X-API-Key")
        },
      )
    }
    return builder.build()
  }

  fun createServiceOrNull(
    baseUrlOverride: String? = null,
    accessTokenProvider: (() -> String?)? = null,
    onRefreshToken: (() -> String?)? = null,
  ): ZestoryBackendApiService? {
    val resolvedUrl = (baseUrlOverride?.trim()?.takeIf { it.isNotBlank() }?.let {
      if (it.endsWith("/")) it else "$it/"
    }) ?: AppConfig.effectiveBaseUrl
    if (resolvedUrl.isBlank()) return null

    val client = buildOkHttpClient(
      accessTokenProvider = accessTokenProvider,
      onRefreshToken = onRefreshToken,
    )
    return Retrofit.Builder()
      .baseUrl(resolvedUrl)
      .client(client)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(ZestoryBackendApiService::class.java)
  }

  fun <T> mapThrowable(t: Throwable): BackendCallResult<T> = when (t) {
    is HttpException -> {
      val rawErrorBody = runCatching { t.response()?.errorBody()?.string() }.getOrNull()
      val parsed = rawErrorBody?.let { runCatching { errorMapAdapter.fromJson(it) }.getOrNull() }
      val serverCode = (parsed?.get("code") as? String) ?: "HTTP_${t.code()}"
      val serverMessage = SensitiveLogSanitizer.sanitizeDetail(
        (parsed?.get("message") as? String) ?: t.message(),
        maxLength = 180,
      ).ifBlank { "Backend request failed (${t.code()})." }

      when (t.code()) {
        401, 403 -> BackendCallResult.Unauthorized(serverMessage)
        409 -> BackendCallResult.Conflict(emptyList(), serverMessage)
        400, 422 -> BackendCallResult.ValidationError(serverCode, serverMessage)
        429 -> {
          val retryAfter = t.response()?.headers()?.get("Retry-After")?.toIntOrNull() ?: 30
          BackendCallResult.RateLimited(retryAfterSeconds = retryAfter, message = serverMessage)
        }
        else -> BackendCallResult.ServerError(t.code(), serverMessage)
      }
    }
    is IOException -> BackendCallResult.NetworkUnavailable(
      SensitiveLogSanitizer.sanitizeErrorMessage(t, "Unable to reach Zestory backend server."),
    )
    else -> BackendCallResult.ServerError(500, SensitiveLogSanitizer.sanitizeErrorMessage(t))
  }
}
