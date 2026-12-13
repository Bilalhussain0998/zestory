package com.example.core.model

enum class ConsentCategory(
  val title: String,
  val isOptional: Boolean,
  val purposeSummary: String,
  val details: String,
) {
  ESSENTIAL_APP_FUNCTIONALITY(
    title = "Essential App Functionality",
    isOptional = false,
    purposeSummary = "Required local storage for your kitchen inventory, recipes, meal plans, and allergy safety rules.",
    details = "Stays on your device unless you explicitly opt into cloud sync or create an export. Cannot be turned off while using Zestory.",
  ),
  CAMERA_AND_IMAGE_PROCESSING(
    title = "Camera & Image Processing",
    isOptional = true,
    purposeSummary = "Lets you scan ingredients with CameraX or analyze photos you explicitly pick with Android Photo Picker.",
    details = "Camera frames are processed ephemerally and are not saved permanently by default. External vision analysis only runs if you enable AI Processing and a vision provider is connected.",
  ),
  VOICE_INPUT(
    title = "Voice Input",
    isOptional = true,
    purposeSummary = "Allows hands-free voice commands in Guided Cooking and Discover when you tap the microphone.",
    details = "Microphone access only starts when you explicitly tap Speak and stops immediately when you cancel, finish, or leave the screen.",
  ),
  AI_PROCESSING(
    title = "Optional Cloud AI Processing",
    isOptional = true,
    purposeSummary = "Allows sending minimized culinary inputs (ingredient names, recipe context, or selected food photos) to configured AI services such as NVIDIA Nemotron or ERNIE 5.5.",
    details = "No passwords, auth tokens, or unrelated household records are sent. When disabled or unconfigured, Zestory uses local deterministic intelligence only. Live provider retention and training terms must be reviewed with the operator before live deployment.",
  ),
  PERSONALIZATION(
    title = "Personalization & Behavioral Learning",
    isOptional = true,
    purposeSummary = "Learns your preferred cuisines, cooking times, and recipe feedback locally to tailor discovery and home suggestions.",
    details = "Allergy and strict dietary filters always override learned preferences. Behavioral signals can be cleared at any time.",
  ),
  ANALYTICS_AND_DIAGNOSTICS(
    title = "Analytics & Diagnostics",
    isOptional = true,
    purposeSummary = "Controls optional anonymized feature usage insights, separate from essential local error & security diagnostics.",
    details = "Essential local security diagnostics never include passwords, auth tokens, camera frames, or private recipe contents.",
  ),
  NOTIFICATIONS(
    title = "Notifications & Lock-Screen Privacy",
    isOptional = true,
    purposeSummary = "Controls cooking timer alerts, expiry reminders, and whether details are hidden on your lock screen.",
    details = "Sensitive recipe names, household updates, and account alerts are hidden on the lock screen by default.",
  ),
  HOUSEHOLD_SHARING(
    title = "Household Sharing",
    isOptional = true,
    purposeSummary = "Controls whether your dietary preferences or activity are shared inside active household workspaces.",
    details = "Personal recipes, unshared collections, and personal inventory stay isolated from household members.",
  ),
  DATA_RETENTION(
    title = "Data Retention & Temporary Cleanup",
    isOptional = true,
    purposeSummary = "Controls how long temporary export files, cached AI results, and diagnostic audit logs are kept on this device.",
    details = "Your saved recipes, inventory, and meal plans are never deleted automatically by temporary retention cleanup.",
  ),
}

data class ConsentRecord(
  val category: ConsentCategory,
  val isGranted: Boolean,
  val policyVersion: String,
  val purposeSummary: String,
  val decidedAtMillis: Long,
  val isOptional: Boolean,
  val updatedByUserId: String,
)

enum class ProtectedResourceType(val label: String) {
  INDIVIDUAL_INVENTORY("Personal Kitchen Inventory"),
  PRIVATE_RECIPES("Private Recipes"),
  SAVED_COLLECTIONS("Saved Collections"),
  SHOPPING_LISTS("Shopping Lists"),
  MEAL_PLANS("Meal Plans"),
  CALENDAR_RECORDS("Kitchen Calendar"),
  HOUSEHOLD_INVENTORY("Household Inventory"),
  HOUSEHOLD_TASKS("Household Tasks"),
  SHARED_COOKING_INFO("Shared Cooking Info"),
  ACCOUNT_MANAGEMENT("Account & Sessions"),
  DATA_EXPORT_AND_DELETION("Data Export & Account Deletion"),
}

enum class ResourceActionType(val label: String) {
  READ("Read"),
  CREATE("Create"),
  UPDATE("Update"),
  DELETE("Delete"),
  EXPORT("Export"),
  SHARE("Share"),
}

enum class ActorIdentityTier(val label: String) {
  GUEST("Guest Mode"),
  ACCOUNT_OWNER("Account Owner"),
  HOUSEHOLD_OWNER("Household Owner"),
  HOUSEHOLD_ADMIN("Household Administrator"),
  HOUSEHOLD_MEMBER("Household Member"),
  HOUSEHOLD_LIMITED_MEMBER("Limited Member"),
}

data class ActorAccessContext(
  val actorUserId: String,
  val isRegisteredAccount: Boolean,
  val hasValidSession: Boolean,
  val activeWorkspaceId: String?,
  val activeHousehold: Household? = null,
  val currentMember: HouseholdMember? = null,
)

data class ResourceTargetDescriptor(
  val resourceType: ProtectedResourceType,
  val ownerUserId: String? = null,
  val workspaceId: String? = null,
  val isPrivatePersonal: Boolean = false,
  val isSharedWithHousehold: Boolean = false,
)

data class AuthorizationDecision(
  val allowed: Boolean,
  val actorTier: ActorIdentityTier,
  val reason: String,
  val requiresReauth: Boolean = false,
  val requiresConfirmation: Boolean = false,
)

enum class SensitiveOperationType(
  val label: String,
  val requiresExplicitConfirmation: Boolean,
  val requiresRecentReauthForAccount: Boolean,
) {
  DELETE_ACCOUNT("Delete Account & Data", true, true),
  WIPE_LOCAL_DATA("Wipe All Local Device Data", true, true),
  TRANSFER_HOUSEHOLD_OWNERSHIP("Transfer Household Ownership", true, true),
  DELETE_HOUSEHOLD("Delete Household Workspace", true, true),
  EXPORT_HOUSEHOLD_DATA("Export Household Workspace Data", true, false),
  IMPORT_OR_RESTORE_BACKUP("Import or Restore Data Snapshot", true, false),
  REVOKE_OTHER_SESSIONS("Revoke Active Sessions", true, false),
  BULK_DELETE_RECORDS("Bulk Delete Records", true, false),
}

data class ReauthVerificationToken(
  val tokenId: String,
  val actorUserId: String,
  val operationType: SensitiveOperationType,
  val issuedAtMillis: Long,
  val expiresAtMillis: Long,
  val verificationMethod: String,
) {
  fun isValid(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs <= expiresAtMillis
}

enum class AndroidPermissionType(
  val manifestPermission: String?,
  val displayName: String,
  val featurePurpose: String,
  val manualAlternative: String,
) {
  CAMERA(
    manifestPermission = "android.permission.CAMERA",
    displayName = "Camera",
    featurePurpose = "Used only while the Ingredient Scanner or Take Photo search is open.",
    manualAlternative = "Add ingredients manually, use Demo Sample Mode, or pick an existing photo via Android Photo Picker.",
  ),
  MICROPHONE(
    manifestPermission = "android.permission.RECORD_AUDIO",
    displayName = "Microphone",
    featurePurpose = "Used only when you explicitly tap Speak during Guided Cooking or Voice Search.",
    manualAlternative = "Type voice commands or search queries manually in the text field.",
  ),
  NOTIFICATIONS(
    manifestPermission = "android.permission.POST_NOTIFICATIONS",
    displayName = "Notifications",
    featurePurpose = "Alerts you when cooking timers complete or optional reminders fire.",
    manualAlternative = "View active countdown timers directly inside Guided Cooking.",
  ),
  PHOTO_PICKER(
    manifestPermission = null,
    displayName = "Android Photo Picker",
    featurePurpose = "Lets you choose single food photos without granting broad gallery storage permissions.",
    manualAlternative = "No permission dialog is required — Android handles photo access per selected image.",
  ),
}

enum class PermissionSystemStatus(val label: String, val isGranted: Boolean) {
  GRANTED("Allowed in Android", true),
  NOT_REQUESTED("Not yet requested", false),
  DENIED_CAN_ASK("Denied (can ask again)", false),
  PERMANENTLY_DENIED("Disabled in Android Settings", false),
  ZERO_PERMISSION_PICKER("Zero-permission Android Photo Picker", true),
}

data class AuditedPermissionState(
  val type: AndroidPermissionType,
  val status: PermissionSystemStatus,
)

enum class SecurityAuditEventType(val label: String) {
  AUTH_FAILURE("Authentication Failed"),
  AUTH_SUCCESS("Session Authenticated"),
  SESSION_EXPIRED("Session Expired"),
  SESSION_REFRESH_REQUESTED("Session Refresh Requested"),
  SESSION_REVOKED("Session Revoked"),
  AUTHORIZATION_DENIED("Authorization Denied"),
  SENSITIVE_ACTION_CONFIRMED("Sensitive Action Verified"),
  HOUSEHOLD_PERMISSION_CHANGED("Household Permission Changed"),
  CONSENT_UPDATED("Privacy Consent Updated"),
  CONSENT_POLICY_UPGRADED("Privacy Policy Version Updated"),
  BACKUP_OUTCOME("Backup Outcome"),
  RESTORE_OUTCOME("Restore Outcome"),
  IMPORT_VALIDATION_REJECTED("Import Validation Blocked"),
  DATA_DELETION_REQUESTED("Data Deletion Executed"),
  WORKFLOW_SECURITY_BLOCK("Workflow Security Block"),
  AI_PRIVACY_GATE_BLOCKED("AI Processing Blocked by Consent"),
  TEMP_FILES_CLEANED("Temporary Files Cleaned"),
}

enum class SecurityAuditSeverity(val label: String) {
  INFO("Info"),
  WARNING("Warning"),
  HIGH("Security Alert"),
}

data class SecurityAuditEvent(
  val eventId: String,
  val eventType: SecurityAuditEventType,
  val severity: SecurityAuditSeverity,
  val actorUserId: String,
  val workspaceId: String?,
  val targetResource: String,
  val outcome: String,
  val sanitizedDetail: String,
  val createdAtMillis: Long,
  val isDiagnosticOnly: Boolean = false,
)

data class AiProviderPrivacyDisclosure(
  val providerId: String,
  val displayName: String,
  val processingLocation: String,
  val dataTypesSent: List<String>,
  val neverSentTypes: List<String>,
  val isConsentGranted: Boolean,
  val isProviderConfigured: Boolean,
  val retentionAndTrainingNotice: String,
)

data class DataGovernancePreferences(
  val consentPolicyVersion: String = SecurityGovernanceConstants.CURRENT_POLICY_VERSION,
  val cameraVisionProcessingConsent: Boolean = true,
  val voiceInputEnabled: Boolean = true,
  val aiCloudProcessingConsent: Boolean = false,
  val optionalAnalyticsEnabled: Boolean = false,
  val hideSensitiveNotificationsOnLockScreen: Boolean = true,
  val tempFileRetentionHours: Int = 24,
  val diagnosticLogRetentionDays: Int = 14,
  val lastTempCleanupAtMillis: Long? = null,
)

data class PrivacyDashboardSummary(
  val accountStatusLabel: String,
  val isGuestMode: Boolean,
  val isKeystoreVaultActive: Boolean,
  val localRecordsCount: Int,
  val cloudSyncStatusLabel: String,
  val aiModeLabel: String,
  val aiCloudConsentGranted: Boolean,
  val personalizationEnabled: Boolean,
  val optionalAnalyticsEnabled: Boolean,
  val householdSharingSummary: String,
  val systemPermissions: List<AuditedPermissionState>,
  val lockScreenPrivacyEnabled: Boolean,
  val tempCacheBytes: Long,
  val auditEventsCount: Int,
  val policyVersion: String,
)

object SecurityGovernanceConstants {
  const val CURRENT_POLICY_VERSION = "2026.1"
  const val MAX_IMPORT_BYTES = 10 * 1024 * 1024 // 10 MB safety ceiling
  const val MAX_BACKUP_BYTES = 15 * 1024 * 1024 // 15 MB safety ceiling
  const val DEFAULT_REAUTH_TTL_MS = 5 * 60 * 1000L // 5 minutes
  const val EXPORTS_DIR_NAME = "exports"
  const val TEMP_SCAN_DIR_NAME = "temp_scan"
}
