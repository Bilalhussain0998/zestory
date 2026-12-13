package com.example.core.model

enum class DataMode(val label: String, val subtitle: String) {
  LOCAL_ONLY("Local Only", "All data stays strictly on this device"),
  GUEST("Guest Mode", "Full offline-first features without an account"),
  ACCOUNT_LOCAL("Account (Offline)", "Optional local/account profile active; cloud backend awaiting configuration"),
  ACCOUNT_CLOUD_CONNECTED("Account (Cloud Sync Active)", "Synchronized via configured backend service"),
}

enum class CloudSyncStatus(val label: String) {
  UP_TO_DATE("Up to date"),
  SYNCING("Syncing"),
  WAITING_FOR_CONNECTION("Waiting for connection"),
  CHANGES_PENDING("Changes pending"),
  SYNC_NEEDS_ATTENTION("Sync needs attention"),
  CLOUD_SYNC_UNAVAILABLE("Cloud sync unavailable"),
}

enum class SyncDomain(val label: String, val key: String) {
  INVENTORY("Kitchen Inventory", "inventory"),
  RECIPES("Recipes & Versions", "recipes"),
  SAVED_COLLECTIONS("Saved & Collections", "collections"),
  SHOPPING("Shopping Lists", "shopping"),
  MEAL_PLAN("Meal Plans & Tasks", "meal_plan"),
  COOKING_SESSIONS("Cooking Sessions", "cooking_sessions"),
  PREFERENCES("Cooking & Privacy Preferences", "preferences"),
  HOUSEHOLD("Household Workspaces", "household"),
  FOOD_SAFETY("Food Safety & Waste", "food_safety"),
}

enum class SyncChangeOperationType {
  UPSERT,
  DELETE,
}

enum class SyncChangeState(val label: String) {
  PENDING("Pending"),
  IN_FLIGHT("Syncing"),
  SYNCED("Synced"),
  FAILED("Needs Attention"),
  CONFLICT("Conflict Detected"),
}

data class SyncChangeEntry(
  val operationId: String,
  val domain: SyncDomain,
  val entityId: String,
  val operationType: SyncChangeOperationType,
  val version: Long,
  val updatedAtMillis: Long,
  val deviceId: String,
  val payloadDigest: String,
  val state: SyncChangeState,
  val retryCount: Int = 0,
  val nextRetryAtMillis: Long? = null,
  val lastError: String? = null,
  val workspaceId: String? = null,
)

data class DeletionTombstone(
  val tombstoneId: String,
  val domain: SyncDomain,
  val entityId: String,
  val workspaceId: String? = null,
  val deletedByUserId: String,
  val deletedAtMillis: Long,
  val syncedAtMillis: Long? = null,
  val retentionUntilMillis: Long,
  val canRestore: Boolean = true,
)

data class SyncCheckpoint(
  val domain: SyncDomain,
  val workspaceKey: String,
  val cursorToken: String?,
  val lastSyncedAtMillis: Long?,
  val pendingCount: Int,
  val failedCount: Int,
  val lastStatus: CloudSyncStatus,
  val lastMessage: String,
)

enum class DataConflictResolutionPolicy(val label: String) {
  KEEP_LOCAL("Keep This Device"),
  KEEP_REMOTE("Keep Cloud / Other Device"),
  MERGE_SAFE_FIELDS("Merge Safe Fields + Newest Verified"),
  ASK_USER("Require Confirmation"),
}

data class DataConflictItem(
  val id: String,
  val domain: SyncDomain,
  val entityId: String,
  val entityTitle: String,
  val localVersion: Long,
  val remoteVersion: Long,
  val localModifiedAtMillis: Long,
  val remoteModifiedAtMillis: Long,
  val sourceSummary: String,
  val localSummary: String,
  val remoteSummary: String,
  val isResolved: Boolean = false,
  val appliedPolicy: DataConflictResolutionPolicy? = null,
  val resolvedAtMillis: Long? = null,
  val workspaceId: String? = null,
)

enum class AuthMethod(val label: String) {
  NONE_GUEST("Guest Mode (No Account)"),
  EMAIL_PASSWORD("Email & Password"),
  GOOGLE_SIGN_IN("Google Sign-In"),
}

data class AccountSessionInfo(
  val sessionId: String,
  val userId: String,
  val deviceId: String,
  val deviceName: String,
  val authMethod: AuthMethod,
  val email: String? = null,
  val emailVerified: Boolean = false,
  val isCurrentDevice: Boolean = true,
  val createdAtMillis: Long,
  val lastActiveAtMillis: Long,
  val expiresAtMillis: Long? = null,
  val isRevoked: Boolean = false,
) {
  fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
    expiresAtMillis != null && nowMs > expiresAtMillis
}

enum class GuestAccountMigrationStep(val label: String) {
  NOT_STARTED("Ready to Review"),
  PREVIEWED("Preview Reviewed"),
  IN_PROGRESS("Migrating Batches"),
  VERIFIED("Migration Verified"),
  FAILED("Needs Retry / Recovery"),
}

data class MigrationDuplicateMatch(
  val domain: SyncDomain,
  val localRecordId: String,
  val localTitle: String,
  val matchedTargetId: String?,
  val matchReason: String,
  val preserveSeparateCopy: Boolean = true,
)

data class GuestToAccountMigrationPreview(
  val targetUserId: String,
  val targetEmail: String?,
  val eligibleInventoryCount: Int,
  val eligibleRecipeCount: Int,
  val eligibleCollectionCount: Int,
  val eligibleShoppingListCount: Int,
  val eligibleMealPlanCount: Int,
  val eligibleCookingSessionCount: Int,
  val eligibleFoodSafetyCount: Int,
  val preferencesEligible: Boolean,
  val householdMembershipsCount: Int,
  val duplicateMatches: List<MigrationDuplicateMatch> = emptyList(),
  val totalEligibleRecords: Int = eligibleInventoryCount +
    eligibleRecipeCount +
    eligibleCollectionCount +
    eligibleShoppingListCount +
    eligibleMealPlanCount +
    eligibleCookingSessionCount +
    eligibleFoodSafetyCount +
    (if (preferencesEligible) 1 else 0),
)

data class GuestToAccountMigrationState(
  val migrationId: String,
  val targetUserId: String,
  val step: GuestAccountMigrationStep,
  val totalEligible: Int,
  val processedCount: Int,
  val skippedDuplicates: Int,
  val failedCount: Int,
  val lastBatchCursor: Int,
  val errorMessage: String? = null,
  val verifiedAtMillis: Long? = null,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

data class BackupMetadata(
  val backupId: String,
  val fileName: String,
  val uriOrPath: String,
  val schemaVersion: Int,
  val createdAtMillis: Long,
  val recordCounts: Map<String, Int>,
  val checksumSha256: String,
  val isEncrypted: Boolean,
  val backupLocationType: String, // "Local Device File (SAF)" or "Cloud Storage (Pending)"
  val isVerified: Boolean,
)

enum class BackupCategory(val label: String) {
  INVENTORY("Kitchen Inventory & Storage"),
  RECIPES("Created, Saved Recipes & Collections"),
  SHOPPING("Shopping Lists"),
  MEAL_PLANS("Meal Plans & Prep Tasks"),
  COOKING_SESSIONS("Cooking History & Feedback"),
  FOOD_SAFETY("Freshness, Waste & Leftovers"),
  PREFERENCES("Cooking, Diet & Privacy Preferences"),
}

data class RestorePreviewReport(
  val backupId: String,
  val schemaVersion: Int,
  val isSchemaCompatible: Boolean,
  val isIntegrityChecksumValid: Boolean,
  val isEncrypted: Boolean,
  val createdAtMillis: Long,
  val countsByCategory: Map<BackupCategory, Int>,
  val duplicateRecordCount: Int,
  val newerLocalRecordCount: Int,
  val warnings: List<String> = emptyList(),
)

data class RestoreExecutionResult(
  val succeeded: Boolean,
  val restoredCount: Int,
  val skippedDuplicateCount: Int,
  val preservedNewerLocalCount: Int,
  val message: String,
)

enum class DataExportCategory(val label: String, val description: String) {
  INVENTORY("Inventory & Batches", "Ingredient stock, quantities, storage locations, and recorded expiry dates"),
  RECIPES("Recipes & Saved Collections", "Saved catalog refs, studio recipes, versions, and custom collections"),
  SHOPPING("Shopping Lists", "Active and archived shopping lists with quantities and check state"),
  MEAL_PLANS("Meal Plans & Tasks", "Planned meals, prep sessions, and kitchen reminders"),
  WASTE("Food Waste & Leftovers", "Logged waste events, reasons, and leftover containers"),
  ANALYTICS("Kitchen Analytics", "High-level transparency report across inventory, waste, and planning"),
  PREFERENCES("Preferences", "Cooking, dietary safety, units, and notification preferences (excludes secrets)"),
}

enum class DataExportFormat(val label: String, val extension: String, val mimeType: String) {
  JSON("JSON (Portable Data)", "json", "application/json"),
  CSV("CSV (Spreadsheet)", "csv", "text/csv"),
  PDF("PDF (Readable Summary)", "pdf", "application/pdf"),
}

data class ImportValidationPreview(
  val sourceFormat: DataExportFormat,
  val schemaVersion: Int?,
  val isValid: Boolean,
  val blockingError: String? = null,
  val newInventoryCount: Int = 0,
  val newRecipeCount: Int = 0,
  val newShoppingListCount: Int = 0,
  val newMealPlanCount: Int = 0,
  val duplicateIdsDetected: Int = 0,
  val duplicateCanonicalMatches: Int = 0,
  val warnings: List<String> = emptyList(),
)

data class ImportApplyResult(
  val succeeded: Boolean,
  val importedRecordsCount: Int,
  val skippedDuplicateCount: Int,
  val replacedRecordsCount: Int,
  val message: String,
)

data class DatabaseIntegrityReport(
  val databaseVersion: Int,
  val checkedAtMillis: Long,
  val totalStoredRecords: Int,
  val countsByArea: Map<String, Int>,
  val orphanBatchCount: Int,
  val orphanCollectionRefCount: Int,
  val pendingSyncChangesCount: Int,
  val tombstoneCount: Int,
  val unresolvedConflictCount: Int,
  val integrityPassed: Boolean,
  val summaryMessage: String,
)

data class AccountDeletionPlan(
  val userId: String,
  val email: String?,
  val isRegisteredAccount: Boolean,
  val isBackendConnected: Boolean,
  val ownedHouseholdsRequiringTransfer: List<Household>,
  val pendingSyncChangesCount: Int,
  val localRecordsCount: Int,
  val requiresReauth: Boolean,
  val warnings: List<String>,
)

data class AccountDeletionOutcome(
  val localDataCleared: Boolean,
  val remoteDeletionSubmitted: Boolean,
  val blockedByOwnershipTransfer: Boolean,
  val pendingBackendDeletionContractId: String?,
  val message: String,
)
