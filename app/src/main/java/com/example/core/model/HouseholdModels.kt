package com.example.core.model

enum class WorkspaceOwnership(val badgeLabel: String) {
  PERSONAL("Personal"),
  SHARED("Shared"),
}

sealed interface KitchenWorkspaceScope {
  val workspaceId: String?
  val displayName: String
  val ownership: WorkspaceOwnership

  data object Personal : KitchenWorkspaceScope {
    override val workspaceId: String? = null
    override val displayName: String = "Personal Kitchen"
    override val ownership: WorkspaceOwnership = WorkspaceOwnership.PERSONAL
  }

  data class HouseholdSpace(
    val householdId: String,
    override val displayName: String,
    val memberRole: HouseholdRole,
  ) : KitchenWorkspaceScope {
    override val workspaceId: String = householdId
    override val ownership: WorkspaceOwnership = WorkspaceOwnership.SHARED
  }
}

enum class ResourceSyncStatus(val label: String) {
  LOCAL_ONLY("Local Only"),
  LOCAL_PENDING_SYNC("Local • Queued for Sync"),
  SYNCED("Synchronized"),
  CONFLICT("Sync Conflict"),
}

enum class HouseholdRole(
  val label: String,
  val hierarchyRank: Int,
  val inheritsFrom: HouseholdRole? = null,
) {
  LIMITED_MEMBER("Limited Member", 1, null),
  MEMBER("Member", 2, LIMITED_MEMBER),
  ADMINISTRATOR("Administrator", 3, MEMBER),
  OWNER("Owner", 4, ADMINISTRATOR),
  CUSTOM("Custom Role", 2, LIMITED_MEMBER),
}

enum class KitchenPermission(val label: String, val category: String) {
  VIEW_INVENTORY("View Shared Inventory", "Inventory"),
  EDIT_INVENTORY("Add & Edit Shared Inventory", "Inventory"),
  RESOLVE_CONFLICTS("Resolve Inventory/Sync Conflicts", "Inventory"),
  VIEW_SHOPPING("View Shared Shopping Lists", "Shopping"),
  EDIT_SHOPPING("Edit Shared Shopping Lists", "Shopping"),
  APPROVE_PURCHASES("Approve Purchase Receiving -> Stock", "Shopping"),
  VIEW_MEAL_PLAN("View Shared Meal Calendar", "Meal Planning"),
  EDIT_MEAL_PLAN("Edit Shared Meal Plans", "Meal Planning"),
  VIEW_TASKS("View Household Responsibilities", "Responsibilities"),
  COMPLETE_TASKS("Complete Assigned Tasks", "Responsibilities"),
  ASSIGN_TASKS("Assign & Reassign Tasks", "Responsibilities"),
  VERIFY_TASKS("Verify Completed Tasks", "Responsibilities"),
  VIEW_ACTIVITY("View Household Activity Hub", "Hub & Admin"),
  INVITE_MEMBERS("Create & Manage Invitations", "Hub & Admin"),
  MANAGE_MEMBERS("Edit Member Roles & Remove Members", "Hub & Admin"),
  MANAGE_SETTINGS("Manage Household Settings", "Hub & Admin"),
  EXPORT_DATA("Export Household Data", "Hub & Admin"),
  TRANSFER_OWNERSHIP("Transfer Household Ownership", "Owner Only"),
  DELETE_HOUSEHOLD("Delete Household", "Owner Only"),
}

data class PermissionCheckResult(
  val allowed: Boolean,
  val permission: KitchenPermission,
  val reason: String,
)

enum class HouseholdMembershipStatus(val label: String) {
  ACTIVE("Active"),
  LEFT("Left Household"),
  REMOVED("Removed"),
}

data class Household(
  val id: String,
  val name: String,
  val description: String = "",
  val avatarEmoji: String = "🏡",
  val profileImageUri: String? = null,
  val ownerMemberId: String,
  val defaultServings: Int = 4,
  val shareMemberAllergiesSafely: Boolean = true,
  val allowMemberInvites: Boolean = false,
  val requirePurchaseApproval: Boolean = false,
  val isDeleted: Boolean = false,
  val syncStatus: ResourceSyncStatus = ResourceSyncStatus.LOCAL_ONLY,
  val version: Long = 1L,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class HouseholdMember(
  val id: String,
  val householdId: String,
  val userId: String,
  val displayName: String,
  val email: String? = null,
  val avatarColorHex: String = "#174D35",
  val role: HouseholdRole = HouseholdRole.MEMBER,
  val grantedPermissions: Set<KitchenPermission> = emptySet(),
  val revokedPermissions: Set<KitchenPermission> = emptySet(),
  val isGuestAccount: Boolean = true,
  val isCurrentLocalUser: Boolean = false,
  val membershipStatus: HouseholdMembershipStatus = HouseholdMembershipStatus.ACTIVE,
  val shareDietaryPreferences: Boolean = false,
  val sharedAllergies: Set<AllergyOption> = emptySet(),
  val sharedStrictDiets: Set<DietaryTag> = emptySet(),
  val joinedAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class InvitationChannel(val label: String) {
  INVITE_CODE("Invite Code"),
  SHARE_LINK("Share Link"),
  EMAIL("Email (Backend Required)"),
}

enum class InvitationStatus(val label: String) {
  PENDING("Pending"),
  ACCEPTED("Accepted"),
  DECLINED("Declined"),
  EXPIRED("Expired"),
  REVOKED("Revoked"),
  CANCELLED("Cancelled"),
}

data class HouseholdInvitation(
  val id: String,
  val householdId: String,
  val householdName: String,
  val invitedByMemberId: String,
  val invitedByName: String,
  val targetEmail: String? = null,
  val inviteCode: String,
  val shareLinkUri: String,
  val assignedRole: HouseholdRole = HouseholdRole.MEMBER,
  val channel: InvitationChannel = InvitationChannel.INVITE_CODE,
  val status: InvitationStatus = InvitationStatus.PENDING,
  val isBackendDispatched: Boolean = false,
  val acceptedByMemberId: String? = null,
  val expiresAtMillis: Long,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class HouseholdActivityCategory(val label: String) {
  INVENTORY("Inventory"),
  SHOPPING("Shopping"),
  PURCHASE("Purchases"),
  MEAL_PLAN("Meal Plan"),
  TASK("Tasks"),
  FRESHNESS("Freshness"),
  MEMBERSHIP("Members & Admin"),
}

data class HouseholdActivityEntry(
  val id: String,
  val householdId: String,
  val category: HouseholdActivityCategory,
  val actorMemberId: String,
  val actorName: String,
  val title: String,
  val summary: String,
  val targetResourceId: String? = null,
  val targetResourceType: String? = null,
  val isRead: Boolean = false,
  val isPrivate: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class NotificationFrequency(val label: String, val minIntervalMillis: Long) {
  REALTIME("Immediate", 0L),
  HOURLY_DIGEST("Hourly Digest", 3_600_000L),
  DAILY_SUMMARY("Daily Summary", 86_400_000L),
}

enum class HouseholdNotificationCategory(val label: String) {
  INVITATION("Invitations"),
  TASK_ASSIGNED("Assigned Tasks"),
  TASK_DEADLINE("Task Deadlines"),
  SHOPPING_UPDATE("Shopping Updates"),
  PURCHASE_COMPLETED("Completed Purchases"),
  INVENTORY_CHANGE("Inventory Changes"),
  FRESHNESS_ALERT("Freshness Alerts"),
  MEAL_REMINDER("Meal Prep Reminders"),
}

data class HouseholdNotificationPrefs(
  val invitationsEnabled: Boolean = true,
  val taskAssignmentsEnabled: Boolean = true,
  val taskDeadlinesEnabled: Boolean = true,
  val shoppingUpdatesEnabled: Boolean = true,
  val purchaseCompletedEnabled: Boolean = true,
  val inventoryChangesEnabled: Boolean = false,
  val freshnessAlertsEnabled: Boolean = true,
  val mealRemindersEnabled: Boolean = true,
  val quietHoursEnabled: Boolean = false,
  val quietStartHour: Int = 22,
  val quietEndHour: Int = 7,
  val frequency: NotificationFrequency = NotificationFrequency.REALTIME,
)

data class HouseholdNotificationItem(
  val id: String,
  val householdId: String,
  val dedupKey: String,
  val category: HouseholdNotificationCategory,
  val title: String,
  val message: String,
  val targetResourceId: String? = null,
  val isRead: Boolean = false,
  val isDispatchedToSystemPush: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class TaskApprovalStatus(val label: String) {
  OPEN("Open"),
  ACCEPTED("Accepted"),
  PENDING_VERIFICATION("Awaiting Verification"),
  VERIFIED("Verified Done"),
  COMPLETED("Completed"),
}

enum class ConflictResourceType(val label: String) {
  INVENTORY_ITEM("Inventory Item"),
  SHOPPING_ITEM("Shopping Item"),
  MEAL_PLAN("Meal Plan Entry"),
}

enum class ConflictResolutionStrategy(val label: String) {
  KEEP_LOCAL("Keep Local"),
  KEEP_REMOTE("Keep Member/Remote"),
  MERGE_LATEST("Merge Safe Fields"),
}

data class CollaborationConflict(
  val id: String,
  val householdId: String,
  val resourceType: ConflictResourceType,
  val resourceId: String,
  val resourceTitle: String,
  val localSummary: String,
  val remoteSummary: String,
  val remoteEditorName: String,
  val localVersion: Long,
  val remoteVersion: Long,
  val isResolved: Boolean = false,
  val resolutionLabel: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class SyncOutboxStatus(val label: String) {
  QUEUED("Queued Offline"),
  RETRYING("Retrying"),
  SYNCED("Synced"),
  FAILED("Failed"),
}

data class SyncOutboxOperation(
  val id: String,
  val householdId: String,
  val operationKey: String,
  val resourceType: String,
  val resourceId: String,
  val summary: String,
  val status: SyncOutboxStatus = SyncOutboxStatus.QUEUED,
  val retryCount: Int = 0,
  val lastError: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class HouseholdSuggestionType(val label: String) {
  SHARED_INVENTORY_MEAL("Shared Meal Idea"),
  PURCHASE_CONSOLIDATION("Shopping Consolidation"),
  FOOD_WASTE_REDUCTION("Reduce Household Waste"),
  INVENTORY_INCONSISTENCY("Inventory Check"),
  UPCOMING_PREP("Upcoming Prep Duty"),
}

data class HouseholdSuggestion(
  val id: String,
  val householdId: String,
  val type: HouseholdSuggestionType,
  val title: String,
  val explanation: String,
  val actionLabel: String,
  val relatedRecipeId: String? = null,
  val relatedItemId: String? = null,
  val isAiBacked: Boolean = false,
  val isEstimate: Boolean = true,
  val requiresApproval: Boolean = true,
)

enum class GuestMigrationResourceType(val label: String) {
  INVENTORY_ITEM("Inventory Item"),
  SHOPPING_LIST("Shopping List"),
  MEAL_PLAN("Meal Plan Entry"),
  SAVED_RECIPE("Saved Recipe Reference"),
}

data class GuestMigrationCandidate(
  val id: String,
  val resourceType: GuestMigrationResourceType,
  val title: String,
  val detail: String,
  val duplicateInHousehold: Boolean = false,
  val duplicateReason: String? = null,
  val isSelected: Boolean = !duplicateInHousehold,
)

data class GuestMigrationPreview(
  val targetHouseholdId: String,
  val targetHouseholdName: String,
  val candidates: List<GuestMigrationCandidate>,
)

data class GuestMigrationResult(
  val succeeded: Boolean,
  val migratedInventoryCount: Int = 0,
  val migratedShoppingListCount: Int = 0,
  val migratedMealPlanCount: Int = 0,
  val migratedRecipeCount: Int = 0,
  val message: String,
)
