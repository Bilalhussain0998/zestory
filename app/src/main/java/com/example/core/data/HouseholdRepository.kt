package com.example.core.data

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.database.CollaborationConflictEntity
import com.example.core.database.HouseholdActivityEntity
import com.example.core.database.HouseholdDao
import com.example.core.database.HouseholdEntity
import com.example.core.database.HouseholdInvitationEntity
import com.example.core.database.HouseholdMemberEntity
import com.example.core.database.HouseholdNotificationEntity
import com.example.core.database.InventoryV2Dao
import com.example.core.database.PlanningDao
import com.example.core.database.SavedRecipeDao
import com.example.core.database.ShoppingDao
import com.example.core.database.SyncOutboxEntity
import com.example.core.household.BackendSyncResult
import com.example.core.household.HouseholdCollaborationBackend
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.household.HouseholdSyncAndConflictEngine
import com.example.core.household.LocalOfflineCollaborationBackend
import com.example.core.model.AllergyOption
import com.example.core.model.CollaborationConflict
import com.example.core.model.ConflictResolutionStrategy
import com.example.core.model.ConflictResourceType
import com.example.core.model.DietaryTag
import com.example.core.model.GuestMigrationCandidate
import com.example.core.model.GuestMigrationPreview
import com.example.core.model.GuestMigrationResourceType
import com.example.core.model.GuestMigrationResult
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdInvitation
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdNotificationCategory
import com.example.core.model.HouseholdNotificationItem
import com.example.core.model.HouseholdNotificationPrefs
import com.example.core.model.HouseholdRole
import com.example.core.model.InvitationChannel
import com.example.core.model.InvitationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.PermissionCheckResult
import com.example.core.model.ResourceSyncStatus
import com.example.core.model.SyncOutboxOperation
import com.example.core.model.SyncOutboxStatus
import com.example.core.model.UserPreferences
import java.util.Calendar
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class HouseholdOperationOutcome<T>(
  val success: Boolean,
  val data: T? = null,
  val message: String,
)

class HouseholdRepository(
  private val householdDao: HouseholdDao,
  private val inventoryV2Dao: InventoryV2Dao? = null,
  private val shoppingDao: ShoppingDao? = null,
  private val planningDao: PlanningDao? = null,
  private val savedRecipeDao: SavedRecipeDao? = null,
  private val backend: HouseholdCollaborationBackend = LocalOfflineCollaborationBackend(),
) {
  val households: Flow<List<Household>> =
    householdDao.observeHouseholds().map { list -> list.map { it.toDomain() } }

  val allMembers: Flow<List<HouseholdMember>> =
    householdDao.observeAllMembers().map { list -> list.map { it.toDomain() } }

  val allInvitations: Flow<List<HouseholdInvitation>> =
    householdDao.observeAllInvitations().map { list -> list.map { it.toDomain() } }

  val allNotifications: Flow<List<HouseholdNotificationItem>> =
    householdDao.observeAllNotifications().map { list -> list.map { it.toDomain() } }

  val allOutboxOperations: Flow<List<SyncOutboxOperation>> =
    householdDao.observeAllOutbox().map { list -> list.map { it.toDomain() } }

  fun observeMembers(householdId: String): Flow<List<HouseholdMember>> =
    householdDao.observeMembers(householdId).map { list -> list.map { it.toDomain() } }

  fun observeInvitations(householdId: String): Flow<List<HouseholdInvitation>> =
    householdDao.observeInvitationsForHousehold(householdId).map { list -> list.map { it.toDomain() } }

  fun observeActivity(householdId: String): Flow<List<HouseholdActivityEntry>> =
    householdDao.observeActivityForHousehold(householdId).map { list -> list.map { it.toDomain() } }

  fun observeNotifications(householdId: String): Flow<List<HouseholdNotificationItem>> =
    householdDao.observeNotificationsForHousehold(householdId).map { list -> list.map { it.toDomain() } }

  fun observeConflicts(householdId: String): Flow<List<CollaborationConflict>> =
    householdDao.observeConflicts(householdId).map { list -> list.map { it.toDomain() } }

  fun observeOutbox(householdId: String): Flow<List<SyncOutboxOperation>> =
    householdDao.observeOutboxForHousehold(householdId).map { list -> list.map { it.toDomain() } }

  suspend fun getCurrentMemberInHousehold(householdId: String, localUserId: String): HouseholdMember? {
    val active = householdDao.getMembersOnce(householdId)
      .map { it.toDomain() }
      .filter { it.membershipStatus == HouseholdMembershipStatus.ACTIVE }
    return active.firstOrNull { it.userId == localUserId }
      ?: active.firstOrNull { it.isCurrentLocalUser && (localUserId.isBlank() || localUserId == "local") }
  }

  suspend fun checkPermission(
    householdId: String,
    localUserId: String,
    permission: KitchenPermission,
  ): PermissionCheckResult {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
    val member = getCurrentMemberInHousehold(householdId, localUserId)
    return HouseholdPermissionEngine.checkPermission(member, household, permission)
  }

  // --- Household Lifecycle ---

  suspend fun createHousehold(
    name: String,
    description: String = "",
    avatarEmoji: String = "🏡",
    profileImageUri: String? = null,
    defaultServings: Int = 4,
    userPrefs: UserPreferences,
    shareCurrentDietarySafely: Boolean = true,
  ): HouseholdOperationOutcome<Household> {
    val cleanName = name.trim()
    if (cleanName.isBlank()) {
      return HouseholdOperationOutcome(false, message = "Household name is required.")
    }
    val now = System.currentTimeMillis()
    val householdId = "hh_${UUID.randomUUID().toString().take(8)}"
    val ownerMemberId = "mem_${UUID.randomUUID().toString().take(8)}"

    val household = Household(
      id = householdId,
      name = cleanName,
      description = description.trim(),
      avatarEmoji = avatarEmoji.ifBlank { "🏡" },
      profileImageUri = profileImageUri,
      ownerMemberId = ownerMemberId,
      defaultServings = defaultServings.coerceIn(1, 20),
      shareMemberAllergiesSafely = true,
      allowMemberInvites = false,
      requirePurchaseApproval = false,
      syncStatus = if (backend.isConfigured) ResourceSyncStatus.SYNCED else ResourceSyncStatus.LOCAL_PENDING_SYNC,
      version = 1L,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
    val ownerMember = HouseholdMember(
      id = ownerMemberId,
      householdId = householdId,
      userId = userPrefs.localUserId,
      displayName = userPrefs.preferredName.ifBlank { "Kitchen Owner" },
      email = userPrefs.accountEmail,
      avatarColorHex = "#174D35",
      role = HouseholdRole.OWNER,
      isGuestAccount = !userPrefs.isRegisteredAccount,
      isCurrentLocalUser = true,
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
      shareDietaryPreferences = shareCurrentDietarySafely,
      sharedAllergies = if (shareCurrentDietarySafely) userPrefs.allergies else emptySet(),
      sharedStrictDiets = if (shareCurrentDietarySafely) userPrefs.strictDietaryTags else emptySet(),
      joinedAtMillis = now,
      updatedAtMillis = now,
    )

    householdDao.upsertHousehold(household.toEntity())
    householdDao.upsertMember(ownerMember.toEntity())
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = ownerMember,
      title = "Created household",
      summary = "${ownerMember.displayName} set up $cleanName (${household.defaultServings} servings default).",
      targetResourceId = householdId,
      targetResourceType = "HOUSEHOLD",
    )
    enqueueOutboxOperation(
      householdId = householdId,
      operationKey = "hh_create_$householdId",
      resourceType = "HOUSEHOLD",
      resourceId = householdId,
      summary = "Create household $cleanName",
    )
    return HouseholdOperationOutcome(true, household, "Created $cleanName.")
  }

  suspend fun updateHouseholdSettings(
    householdId: String,
    actorUserId: String,
    name: String,
    description: String,
    avatarEmoji: String,
    profileImageUri: String?,
    defaultServings: Int,
    shareMemberAllergiesSafely: Boolean,
    allowMemberInvites: Boolean,
    requirePurchaseApproval: Boolean,
  ): HouseholdOperationOutcome<Household> {
    val existing = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, existing, KitchenPermission.MANAGE_SETTINGS)
    if (!check.allowed || actor == null) {
      return HouseholdOperationOutcome(false, message = check.reason)
    }
    val cleanName = name.trim().ifBlank { existing.name }
    val updated = existing.copy(
      name = cleanName,
      description = description.trim(),
      avatarEmoji = avatarEmoji.ifBlank { existing.avatarEmoji },
      profileImageUri = profileImageUri,
      defaultServings = defaultServings.coerceIn(1, 20),
      shareMemberAllergiesSafely = shareMemberAllergiesSafely,
      allowMemberInvites = allowMemberInvites,
      requirePurchaseApproval = requirePurchaseApproval,
      syncStatus = if (backend.isConfigured) ResourceSyncStatus.SYNCED else ResourceSyncStatus.LOCAL_PENDING_SYNC,
      version = existing.version + 1L,
      updatedAtMillis = System.currentTimeMillis(),
    )
    householdDao.upsertHousehold(updated.toEntity())
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = actor,
      title = "Updated household settings",
      summary = "${actor.displayName} updated settings for ${updated.name}.",
      targetResourceId = householdId,
      targetResourceType = "HOUSEHOLD",
    )
    enqueueOutboxOperation(
      householdId = householdId,
      operationKey = "hh_settings_${householdId}_${updated.version}",
      resourceType = "HOUSEHOLD",
      resourceId = householdId,
      summary = "Update settings for ${updated.name}",
    )
    return HouseholdOperationOutcome(true, updated, "Household settings saved.")
  }

  suspend fun addSimulatedOrInvitedMemberLocally(
    householdId: String,
    displayName: String,
    role: HouseholdRole = HouseholdRole.MEMBER,
    email: String? = null,
    sharedAllergies: Set<AllergyOption> = emptySet(),
    sharedStrictDiets: Set<DietaryTag> = emptySet(),
    shareDietaryPreferences: Boolean = false,
  ): HouseholdOperationOutcome<HouseholdMember> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val cleanName = displayName.trim()
    if (cleanName.isBlank()) return HouseholdOperationOutcome(false, message = "Member name is required.")
    val cleanEmail = email?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    val existingMembers = householdDao.getMembersOnce(householdId).map { it.toDomain() }
    if (cleanEmail != null && existingMembers.any { it.membershipStatus == HouseholdMembershipStatus.ACTIVE && it.email?.lowercase() == cleanEmail }) {
      return HouseholdOperationOutcome(false, message = "A member with email $cleanEmail is already active in ${household.name}.")
    }
    val effectiveRole = if (role == HouseholdRole.OWNER) HouseholdRole.ADMINISTRATOR else role
    val now = System.currentTimeMillis()
    val member = HouseholdMember(
      id = "mem_${UUID.randomUUID().toString().take(8)}",
      householdId = householdId,
      userId = "user_${UUID.randomUUID().toString().take(8)}",
      displayName = cleanName,
      email = cleanEmail,
      avatarColorHex = listOf("#174D35", "#2B6CB0", "#B7791F", "#744210", "#4A5568")[existingMembers.size % 5],
      role = effectiveRole,
      isGuestAccount = cleanEmail == null,
      isCurrentLocalUser = false,
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
      shareDietaryPreferences = shareDietaryPreferences,
      sharedAllergies = if (shareDietaryPreferences) sharedAllergies else emptySet(),
      sharedStrictDiets = if (shareDietaryPreferences) sharedStrictDiets else emptySet(),
      joinedAtMillis = now,
      updatedAtMillis = now,
    )
    householdDao.upsertMember(member.toEntity())
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = member,
      title = "Member joined",
      summary = "${member.displayName} joined ${household.name} as ${effectiveRole.label}.",
      targetResourceId = member.id,
      targetResourceType = "MEMBER",
    )
    return HouseholdOperationOutcome(true, member, "Added ${member.displayName} to ${household.name}.")
  }

  // --- Invitations ---

  suspend fun createInvitation(
    householdId: String,
    actorUserId: String,
    targetEmail: String?,
    assignedRole: HouseholdRole,
    channel: InvitationChannel,
    expiresInDays: Int = 7,
  ): HouseholdOperationOutcome<HouseholdInvitation> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.INVITE_MEMBERS)
    if (!check.allowed || actor == null) {
      return HouseholdOperationOutcome(false, message = check.reason)
    }
    val normalizedEmail = targetEmail?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    if (channel == InvitationChannel.EMAIL && (normalizedEmail == null || !normalizedEmail.contains("@"))) {
      return HouseholdOperationOutcome(false, message = "Enter a valid email address for email invitations.")
    }
    val existingMembers = householdDao.getMembersOnce(householdId).map { it.toDomain() }
    if (normalizedEmail != null && existingMembers.any {
        it.membershipStatus == HouseholdMembershipStatus.ACTIVE && it.email?.lowercase() == normalizedEmail
      }
    ) {
      return HouseholdOperationOutcome(false, message = "$normalizedEmail is already an active member.")
    }
    val existingInvites = householdDao.getInvitationsForHouseholdOnce(householdId).map { it.toDomain() }
    val now = System.currentTimeMillis()
    if (normalizedEmail != null && existingInvites.any {
        it.targetEmail?.lowercase() == normalizedEmail &&
          it.status == InvitationStatus.PENDING &&
          it.expiresAtMillis > now
      }
    ) {
      return HouseholdOperationOutcome(false, message = "A pending invitation for $normalizedEmail already exists.")
    }

    val safeRole = if (assignedRole == HouseholdRole.OWNER) HouseholdRole.ADMINISTRATOR else assignedRole
    val inviteCode = "ZES-" + UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
    val invitation = HouseholdInvitation(
      id = "inv_${UUID.randomUUID().toString().take(8)}",
      householdId = householdId,
      householdName = household.name,
      invitedByMemberId = actor.id,
      invitedByName = actor.displayName,
      targetEmail = normalizedEmail,
      inviteCode = inviteCode,
      shareLinkUri = "zestory://household/join?code=$inviteCode",
      assignedRole = safeRole,
      channel = channel,
      status = InvitationStatus.PENDING,
      isBackendDispatched = false,
      expiresAtMillis = now + expiresInDays.coerceIn(1, 30) * 86_400_000L,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
    val (dispatched, dispatchNote) = if (channel == InvitationChannel.EMAIL) {
      backend.dispatchInvitationEmail(invitation)
    } else {
      false to "Share code $inviteCode or link locally."
    }
    val stored = invitation.copy(isBackendDispatched = dispatched)
    householdDao.upsertInvitation(stored.toEntity())
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = actor,
      title = "Invitation created",
      summary = "${actor.displayName} created ${channel.label} invite ($inviteCode) for ${safeRole.label}.",
      targetResourceId = stored.id,
      targetResourceType = "INVITATION",
    )
    return HouseholdOperationOutcome(true, stored, dispatchNote)
  }

  suspend fun acceptInvitationByCode(
    inviteCodeOrLink: String,
    joiningUserPrefs: UserPreferences,
    notificationPrefs: HouseholdNotificationPrefs = joiningUserPrefs.householdNotificationPrefs,
    nowMillis: Long = System.currentTimeMillis(),
  ): HouseholdOperationOutcome<HouseholdMember> {
    val cleanCode = inviteCodeOrLink.trim()
      .substringAfter("code=", inviteCodeOrLink.trim())
      .trim()
      .uppercase()
    if (cleanCode.isBlank()) {
      return HouseholdOperationOutcome(false, message = "Enter a valid invite code or link.")
    }
    val invEntity = householdDao.findInvitationByCode(cleanCode)
      ?: return HouseholdOperationOutcome(false, message = "No invitation found for code $cleanCode.")
    val inv = invEntity.toDomain()

    if (inv.status == InvitationStatus.REVOKED || inv.status == InvitationStatus.CANCELLED || inv.status == InvitationStatus.DECLINED) {
      return HouseholdOperationOutcome(false, message = "This invitation was ${inv.status.label.lowercase()}.")
    }
    if (inv.status == InvitationStatus.ACCEPTED) {
      return HouseholdOperationOutcome(false, message = "This invitation has already been accepted.")
    }
    if (inv.expiresAtMillis <= nowMillis || inv.status == InvitationStatus.EXPIRED) {
      householdDao.upsertInvitation(inv.copy(status = InvitationStatus.EXPIRED, updatedAtMillis = nowMillis).toEntity())
      return HouseholdOperationOutcome(false, message = "This invitation has expired.")
    }
    val household = householdDao.getHouseholdById(inv.householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Target household no longer exists.")

    val existingMember = householdDao.findMemberByUserInHousehold(household.id, joiningUserPrefs.localUserId)?.toDomain()
    if (existingMember != null && existingMember.membershipStatus == HouseholdMembershipStatus.ACTIVE) {
      return HouseholdOperationOutcome(false, message = "You are already an active member of ${household.name}.")
    }

    val safeRole = if (inv.assignedRole == HouseholdRole.OWNER) HouseholdRole.ADMINISTRATOR else inv.assignedRole
    val member = HouseholdMember(
      id = existingMember?.id ?: "mem_${UUID.randomUUID().toString().take(8)}",
      householdId = household.id,
      userId = joiningUserPrefs.localUserId,
      displayName = joiningUserPrefs.preferredName.ifBlank { "Member" },
      email = joiningUserPrefs.accountEmail,
      avatarColorHex = "#2B6CB0",
      role = safeRole,
      isGuestAccount = !joiningUserPrefs.isRegisteredAccount,
      isCurrentLocalUser = true,
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
      shareDietaryPreferences = false,
      joinedAtMillis = nowMillis,
      updatedAtMillis = nowMillis,
    )
    householdDao.upsertMember(member.toEntity())
    householdDao.upsertInvitation(
      inv.copy(
        status = InvitationStatus.ACCEPTED,
        acceptedByMemberId = member.id,
        updatedAtMillis = nowMillis,
      ).toEntity(),
    )
    recordActivityInternal(
      householdId = household.id,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = member,
      title = "Joined via invite",
      summary = "${member.displayName} accepted invitation $cleanCode as ${safeRole.label}.",
      targetResourceId = inv.id,
      targetResourceType = "INVITATION",
    )
    createNotificationIfAllowed(
      householdId = household.id,
      dedupKey = "inv_accept_${inv.id}",
      category = HouseholdNotificationCategory.INVITATION,
      title = "${member.displayName} joined ${household.name}",
      message = "Joined with ${safeRole.label} access.",
      prefs = notificationPrefs,
      nowMillis = nowMillis,
    )
    return HouseholdOperationOutcome(true, member, "Joined ${household.name} as ${safeRole.label}.")
  }

  suspend fun declineInvitation(invitationId: String): HouseholdOperationOutcome<HouseholdInvitation> {
    val inv = householdDao.getInvitationById(invitationId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Invitation not found.")
    val updated = inv.copy(status = InvitationStatus.DECLINED, updatedAtMillis = System.currentTimeMillis())
    householdDao.upsertInvitation(updated.toEntity())
    return HouseholdOperationOutcome(true, updated, "Invitation declined.")
  }

  suspend fun revokeOrCancelInvitation(
    invitationId: String,
    actorUserId: String,
    revoke: Boolean = true,
  ): HouseholdOperationOutcome<HouseholdInvitation> {
    val inv = householdDao.getInvitationById(invitationId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Invitation not found.")
    val household = householdDao.getHouseholdById(inv.householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(inv.householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.INVITE_MEMBERS)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    val nextStatus = if (revoke) InvitationStatus.REVOKED else InvitationStatus.CANCELLED
    val updated = inv.copy(status = nextStatus, updatedAtMillis = System.currentTimeMillis())
    householdDao.upsertInvitation(updated.toEntity())
    recordActivityInternal(
      householdId = inv.householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = actor,
      title = "Invitation ${nextStatus.label.lowercase()}",
      summary = "${actor.displayName} ${nextStatus.label.lowercase()} invite ${inv.inviteCode}.",
      targetResourceId = inv.id,
      targetResourceType = "INVITATION",
    )
    return HouseholdOperationOutcome(true, updated, "Invitation ${nextStatus.label.lowercase()}.")
  }

  suspend fun renewInvitation(
    invitationId: String,
    actorUserId: String,
    extraDays: Int = 7,
  ): HouseholdOperationOutcome<HouseholdInvitation> {
    val inv = householdDao.getInvitationById(invitationId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Invitation not found.")
    val household = householdDao.getHouseholdById(inv.householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(inv.householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.INVITE_MEMBERS)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    val now = System.currentTimeMillis()
    val updated = inv.copy(
      status = InvitationStatus.PENDING,
      expiresAtMillis = now + extraDays.coerceIn(1, 30) * 86_400_000L,
      updatedAtMillis = now,
    )
    householdDao.upsertInvitation(updated.toEntity())
    return HouseholdOperationOutcome(true, updated, "Renewed invitation ${inv.inviteCode} for $extraDays days.")
  }

  // --- Member Roles, Permissions, Removal, Leave, Ownership Transfer, Delete ---

  suspend fun updateMemberRoleAndPermissions(
    householdId: String,
    actorUserId: String,
    targetMemberId: String,
    newRole: HouseholdRole,
    grantedPermissions: Set<KitchenPermission> = emptySet(),
    revokedPermissions: Set<KitchenPermission> = emptySet(),
  ): HouseholdOperationOutcome<HouseholdMember> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.MANAGE_MEMBERS)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    val target = householdDao.getMemberById(targetMemberId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Member not found.")
    if (target.id == household.ownerMemberId) {
      return HouseholdOperationOutcome(false, message = "Transfer ownership first before changing the Owner's role.")
    }
    if (newRole == HouseholdRole.OWNER) {
      return HouseholdOperationOutcome(false, message = "Use Transfer Ownership to assign a new Owner.")
    }
    val updated = target.copy(
      role = newRole,
      grantedPermissions = grantedPermissions,
      revokedPermissions = revokedPermissions,
      updatedAtMillis = System.currentTimeMillis(),
    )
    householdDao.upsertMember(updated.toEntity())
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = actor,
      title = "Updated member role",
      summary = "${actor.displayName} set ${target.displayName} to ${newRole.label}.",
      targetResourceId = target.id,
      targetResourceType = "MEMBER",
    )
    return HouseholdOperationOutcome(true, updated, "Updated ${target.displayName} (${newRole.label}).")
  }

  suspend fun updateMyDietarySharingInHousehold(
    householdId: String,
    localUserId: String,
    shareDietaryPreferences: Boolean,
    allergies: Set<AllergyOption>,
    strictDiets: Set<DietaryTag>,
  ): HouseholdOperationOutcome<HouseholdMember> {
    val member = getCurrentMemberInHousehold(householdId, localUserId)
      ?: return HouseholdOperationOutcome(false, message = "Membership not found.")
    val updated = member.copy(
      shareDietaryPreferences = shareDietaryPreferences,
      sharedAllergies = if (shareDietaryPreferences) allergies else emptySet(),
      sharedStrictDiets = if (shareDietaryPreferences) strictDiets else emptySet(),
      updatedAtMillis = System.currentTimeMillis(),
    )
    householdDao.upsertMember(updated.toEntity())
    return HouseholdOperationOutcome(
      true,
      updated,
      if (shareDietaryPreferences) "Allergy safety sharing enabled for this household." else "Dietary profile kept private.",
    )
  }

  suspend fun removeMember(
    householdId: String,
    actorUserId: String,
    targetMemberId: String,
  ): HouseholdOperationOutcome<Unit> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.MANAGE_MEMBERS)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    val target = householdDao.getMemberById(targetMemberId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Member not found.")
    if (target.id == household.ownerMemberId) {
      return HouseholdOperationOutcome(false, message = "Cannot remove the household Owner.")
    }
    if (target.role == HouseholdRole.ADMINISTRATOR && actor.role != HouseholdRole.OWNER) {
      return HouseholdOperationOutcome(false, message = "Only the household Owner can remove an Administrator.")
    }
    val now = System.currentTimeMillis()
    householdDao.upsertMember(
      target.copy(
        membershipStatus = HouseholdMembershipStatus.REMOVED,
        grantedPermissions = emptySet(),
        revokedPermissions = KitchenPermission.entries.toSet(),
        updatedAtMillis = now,
      ).toEntity(),
    )
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = actor,
      title = "Member removed",
      summary = "${actor.displayName} removed ${target.displayName}; past activity attribution preserved.",
      targetResourceId = target.id,
      targetResourceType = "MEMBER",
    )
    return HouseholdOperationOutcome(true, Unit, "${target.displayName} removed and access revoked.")
  }

  suspend fun leaveHousehold(
    householdId: String,
    localUserId: String,
  ): HouseholdOperationOutcome<Unit> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val member = getCurrentMemberInHousehold(householdId, localUserId)
      ?: return HouseholdOperationOutcome(false, message = "Active membership not found.")
    if (member.role == HouseholdRole.OWNER && household.ownerMemberId == member.id) {
      val otherActive = householdDao.getMembersOnce(householdId).count {
        it.id != member.id && it.membershipStatus == HouseholdMembershipStatus.ACTIVE.name
      }
      if (otherActive > 0) {
        return HouseholdOperationOutcome(
          false,
          message = "Transfer household ownership to another member before leaving ${household.name}.",
        )
      }
    }
    householdDao.upsertMember(
      member.copy(
        membershipStatus = HouseholdMembershipStatus.LEFT,
        updatedAtMillis = System.currentTimeMillis(),
      ).toEntity(),
    )
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = member,
      title = "Member left household",
      summary = "${member.displayName} left ${household.name}; prior contributions remain attributed.",
      targetResourceId = member.id,
      targetResourceType = "MEMBER",
    )
    return HouseholdOperationOutcome(true, Unit, "Left ${household.name}.")
  }

  suspend fun transferOwnership(
    householdId: String,
    actorUserId: String,
    newOwnerMemberId: String,
  ): HouseholdOperationOutcome<Unit> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.TRANSFER_OWNERSHIP)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    val candidate = householdDao.getMemberById(newOwnerMemberId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Target member not found.")
    if (candidate.householdId != householdId || candidate.membershipStatus != HouseholdMembershipStatus.ACTIVE) {
      return HouseholdOperationOutcome(false, message = "Ownership can only be transferred to an active member.")
    }
    if (candidate.id == actor.id) {
      return HouseholdOperationOutcome(false, message = "You are already the household Owner.")
    }
    val now = System.currentTimeMillis()
    householdDao.transferHouseholdOwnership(
      householdId = householdId,
      previousOwnerMemberId = actor.id,
      newOwnerMemberId = candidate.id,
      nowMillis = now,
    )
    recordActivityInternal(
      householdId = householdId,
      category = HouseholdActivityCategory.MEMBERSHIP,
      actor = actor,
      title = "Ownership transferred",
      summary = "${actor.displayName} transferred Owner role of ${household.name} to ${candidate.displayName}.",
      targetResourceId = candidate.id,
      targetResourceType = "HOUSEHOLD",
    )
    return HouseholdOperationOutcome(true, Unit, "Ownership transferred to ${candidate.displayName}.")
  }

  suspend fun deleteHouseholdWithOwnerConfirmation(
    householdId: String,
    actorUserId: String,
    typedConfirmationName: String,
  ): HouseholdOperationOutcome<Unit> {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return HouseholdOperationOutcome(false, message = "Household not found.")
    val actor = getCurrentMemberInHousehold(householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.DELETE_HOUSEHOLD)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    if (!typedConfirmationName.trim().equals(household.name.trim(), ignoreCase = true)) {
      return HouseholdOperationOutcome(
        false,
        message = "Type the exact household name \"${household.name}\" to confirm deletion.",
      )
    }
    householdDao.markHouseholdDeleted(householdId, System.currentTimeMillis())
    return HouseholdOperationOutcome(true, Unit, "${household.name} deleted. Your personal kitchen data remains untouched.")
  }

  // --- Activity & Notifications ---

  suspend fun logSharedActivity(
    householdId: String,
    category: HouseholdActivityCategory,
    actorMemberId: String,
    actorName: String,
    title: String,
    summary: String,
    targetResourceId: String? = null,
    targetResourceType: String? = null,
    isPrivate: Boolean = false,
  ) {
    householdDao.insertActivity(
      HouseholdActivityEntity(
        id = "act_${UUID.randomUUID().toString().take(10)}",
        householdId = householdId,
        category = category.name,
        actorMemberId = actorMemberId,
        actorName = actorName,
        title = title,
        summary = summary,
        targetResourceId = targetResourceId,
        targetResourceType = targetResourceType,
        isRead = false,
        isPrivate = isPrivate,
        createdAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  private suspend fun recordActivityInternal(
    householdId: String,
    category: HouseholdActivityCategory,
    actor: HouseholdMember,
    title: String,
    summary: String,
    targetResourceId: String? = null,
    targetResourceType: String? = null,
  ) {
    logSharedActivity(
      householdId = householdId,
      category = category,
      actorMemberId = actor.id,
      actorName = actor.displayName,
      title = title,
      summary = summary,
      targetResourceId = targetResourceId,
      targetResourceType = targetResourceType,
      isPrivate = false,
    )
  }

  suspend fun markActivityRead(entryId: String) {
    householdDao.markActivityRead(entryId)
  }

  suspend fun markAllActivityRead(householdId: String) {
    householdDao.markAllActivityRead(householdId)
  }

  fun isCategoryEnabled(category: HouseholdNotificationCategory, prefs: HouseholdNotificationPrefs): Boolean = when (category) {
    HouseholdNotificationCategory.INVITATION -> prefs.invitationsEnabled
    HouseholdNotificationCategory.TASK_ASSIGNED -> prefs.taskAssignmentsEnabled
    HouseholdNotificationCategory.TASK_DEADLINE -> prefs.taskDeadlinesEnabled
    HouseholdNotificationCategory.SHOPPING_UPDATE -> prefs.shoppingUpdatesEnabled
    HouseholdNotificationCategory.PURCHASE_COMPLETED -> prefs.purchaseCompletedEnabled
    HouseholdNotificationCategory.INVENTORY_CHANGE -> prefs.inventoryChangesEnabled
    HouseholdNotificationCategory.FRESHNESS_ALERT -> prefs.freshnessAlertsEnabled
    HouseholdNotificationCategory.MEAL_REMINDER -> prefs.mealRemindersEnabled
  }

  fun isWithinQuietHours(prefs: HouseholdNotificationPrefs, nowMillis: Long): Boolean {
    if (!prefs.quietHoursEnabled) return false
    val hour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
    return if (prefs.quietStartHour <= prefs.quietEndHour) {
      hour in prefs.quietStartHour until prefs.quietEndHour
    } else {
      hour >= prefs.quietStartHour || hour < prefs.quietEndHour
    }
  }

  suspend fun createNotificationIfAllowed(
    householdId: String,
    dedupKey: String,
    category: HouseholdNotificationCategory,
    title: String,
    message: String,
    prefs: HouseholdNotificationPrefs,
    targetResourceId: String? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): HouseholdNotificationItem? {
    if (!isCategoryEnabled(category, prefs)) return null
    if (isWithinQuietHours(prefs, nowMillis)) return null

    val previous = householdDao.findLatestNotificationByDedup(dedupKey)
    val dedupWindow = maxOf(600_000L, prefs.frequency.minIntervalMillis)
    if (previous != null && (nowMillis - previous.createdAtMillis) < dedupWindow) {
      return null
    }
    val item = HouseholdNotificationItem(
      id = "hnotif_${UUID.randomUUID().toString().take(8)}",
      householdId = householdId,
      dedupKey = dedupKey,
      category = category,
      title = title,
      message = message,
      targetResourceId = targetResourceId,
      isRead = false,
      isDispatchedToSystemPush = false,
      createdAtMillis = nowMillis,
    )
    householdDao.insertNotification(item.toEntity())
    return item
  }

  suspend fun markNotificationRead(notificationId: String) {
    householdDao.markNotificationRead(notificationId)
  }

  // --- Conflicts & Sync Outbox ---

  suspend fun recordConflict(conflict: CollaborationConflict) {
    householdDao.upsertConflict(conflict.toEntity())
  }

  suspend fun resolveConflict(
    conflictId: String,
    actorUserId: String,
    strategy: ConflictResolutionStrategy,
  ): HouseholdOperationOutcome<CollaborationConflict> {
    val entity = householdDao.getConflictById(conflictId)
      ?: return HouseholdOperationOutcome(false, message = "Conflict record not found.")
    val conflict = entity.toDomain()
    val household = householdDao.getHouseholdById(conflict.householdId)?.toDomain()
    val actor = getCurrentMemberInHousehold(conflict.householdId, actorUserId)
    val check = HouseholdPermissionEngine.checkPermission(actor, household, KitchenPermission.RESOLVE_CONFLICTS)
    if (!check.allowed || actor == null) return HouseholdOperationOutcome(false, message = check.reason)

    val resolutionText = HouseholdSyncAndConflictEngine.resolutionSummary(conflict, strategy)
    val resolved = conflict.copy(
      isResolved = true,
      resolutionLabel = resolutionText,
    )
    householdDao.upsertConflict(resolved.toEntity())
    recordActivityInternal(
      householdId = conflict.householdId,
      category = HouseholdActivityCategory.INVENTORY,
      actor = actor,
      title = "Resolved collaboration conflict",
      summary = "${actor.displayName} resolved conflict on ${conflict.resourceTitle}: $resolutionText.",
      targetResourceId = conflict.resourceId,
      targetResourceType = conflict.resourceType.name,
    )
    return HouseholdOperationOutcome(true, resolved, resolutionText)
  }

  suspend fun enqueueOutboxOperation(
    householdId: String,
    operationKey: String,
    resourceType: String,
    resourceId: String,
    summary: String,
  ): SyncOutboxOperation {
    val existing = householdDao.findOutboxByOperationKey(operationKey)
    if (existing != null) return existing.toDomain()
    val now = System.currentTimeMillis()
    val op = SyncOutboxOperation(
      id = "sync_${UUID.randomUUID().toString().take(8)}",
      householdId = householdId,
      operationKey = operationKey,
      resourceType = resourceType,
      resourceId = resourceId,
      summary = summary,
      status = SyncOutboxStatus.QUEUED,
      retryCount = 0,
      lastError = null,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
    householdDao.upsertOutboxOp(op.toEntity())
    return op
  }

  suspend fun retryPendingOutbox(householdId: String): BackendSyncResult {
    val household = householdDao.getHouseholdById(householdId)?.toDomain()
      ?: return BackendSyncResult(false, 0, 0, "Household not found.")
    val pending = householdDao.getPendingOutboxOnce(householdId).map { it.toDomain() }
    if (pending.isEmpty()) {
      return BackendSyncResult(backend.isConfigured, 0, 0, "No pending offline edits in outbox.")
    }
    val result = backend.syncPendingOperations(household, pending)
    val now = System.currentTimeMillis()
    pending.forEach { op ->
      val updated = if (result.isBackendConfigured) {
        op.copy(status = SyncOutboxStatus.SYNCED, updatedAtMillis = now, lastError = null)
      } else {
        op.copy(
          status = SyncOutboxStatus.QUEUED,
          retryCount = op.retryCount + 1,
          lastError = "Offline / backend unconfigured",
          updatedAtMillis = now,
        )
      }
      householdDao.upsertOutboxOp(updated.toEntity())
    }
    return result
  }

  // --- Guest-to-Household Migration Preview & Selective Execution ---

  suspend fun buildGuestMigrationPreview(targetHouseholdId: String): GuestMigrationPreview? {
    val household = householdDao.getHouseholdById(targetHouseholdId)?.toDomain() ?: return null
    val candidates = mutableListOf<GuestMigrationCandidate>()

    val allEntries = inventoryV2Dao?.getEntriesOnce().orEmpty()
    val personalEntries = allEntries.filter { it.workspaceId == null && !it.isArchived }
    val sharedInventoryKeys = allEntries.filter { it.workspaceId == targetHouseholdId && !it.isArchived }
      .map { it.canonicalKey }.toSet()

    personalEntries.forEach { entry ->
      val dup = entry.canonicalKey in sharedInventoryKeys
      candidates.add(
        GuestMigrationCandidate(
          id = "mig_inv:${entry.id}",
          resourceType = GuestMigrationResourceType.INVENTORY_ITEM,
          title = entry.displayName,
          detail = "Category: ${entry.category}",
          duplicateInHousehold = dup,
          duplicateReason = if (dup) "${entry.displayName} already exists in ${household.name}" else null,
          isSelected = !dup,
        ),
      )
    }

    val allLists = shoppingDao?.observeLists()?.first().orEmpty()
    val personalLists = allLists.filter { it.workspaceId == null && !it.isArchived }
    val sharedListNames = allLists.filter { it.workspaceId == targetHouseholdId && !it.isArchived }
      .map { it.name.trim().lowercase() }.toSet()

    personalLists.forEach { list ->
      val dup = list.name.trim().lowercase() in sharedListNames
      candidates.add(
        GuestMigrationCandidate(
          id = "mig_shop:${list.id}",
          resourceType = GuestMigrationResourceType.SHOPPING_LIST,
          title = list.name,
          detail = "Template: ${list.templateType}",
          duplicateInHousehold = dup,
          duplicateReason = if (dup) "A list named \"${list.name}\" already exists in ${household.name}" else null,
          isSelected = !dup,
        ),
      )
    }

    val allMeals = planningDao?.getMealPlanEntriesOnce().orEmpty()
    val personalMeals = allMeals.filter { it.workspaceId == null && !it.isPrivatePersonal }
    val sharedMealSignatures = allMeals.filter { it.workspaceId == targetHouseholdId }
      .map { "${it.localDateKey}:${it.slotType}:${it.recipeId ?: it.customMealTitle}" }.toSet()

    personalMeals.forEach { meal ->
      val sig = "${meal.localDateKey}:${meal.slotType}:${meal.recipeId ?: meal.customMealTitle}"
      val dup = sig in sharedMealSignatures
      candidates.add(
        GuestMigrationCandidate(
          id = "mig_meal:${meal.id}",
          resourceType = GuestMigrationResourceType.MEAL_PLAN,
          title = meal.customMealTitle ?: meal.recipeId ?: meal.slotType,
          detail = "${meal.localDateKey} (${meal.slotType})",
          duplicateInHousehold = dup,
          duplicateReason = if (dup) "Similar meal slot already scheduled in ${household.name}" else null,
          isSelected = !dup,
        ),
      )
    }

    val savedIds = savedRecipeDao?.observeSavedRecipeIds()?.first().orEmpty()
    savedIds.take(10).forEach { recipeId ->
      candidates.add(
        GuestMigrationCandidate(
          id = "mig_rec:$recipeId",
          resourceType = GuestMigrationResourceType.SAVED_RECIPE,
          title = "Saved Recipe ($recipeId)",
          detail = "Share reference in household activity",
          duplicateInHousehold = false,
          isSelected = false,
        ),
      )
    }

    return GuestMigrationPreview(
      targetHouseholdId = household.id,
      targetHouseholdName = household.name,
      candidates = candidates,
    )
  }

  /**
   * Copies selected personal guest items into the target household safely while preserving
   * the user's original personal items untouched (non-destructive migration).
   */
  suspend fun executeGuestMigration(
    targetHouseholdId: String,
    actorUserId: String,
    selectedCandidateIds: Set<String>,
  ): GuestMigrationResult {
    val household = householdDao.getHouseholdById(targetHouseholdId)?.toDomain()
      ?: return GuestMigrationResult(false, message = "Target household not found.")
    val actor = getCurrentMemberInHousehold(targetHouseholdId, actorUserId)
      ?: return GuestMigrationResult(false, message = "You must be an active member of ${household.name}.")

    if (selectedCandidateIds.isEmpty()) {
      return GuestMigrationResult(false, message = "Select at least one personal item to copy into ${household.name}.")
    }

    var invCount = 0
    var shopCount = 0
    var mealCount = 0
    var recCount = 0
    val now = System.currentTimeMillis()

    selectedCandidateIds.forEach { cid ->
      when {
        cid.startsWith("mig_inv:") && inventoryV2Dao != null -> {
          val sourceId = cid.removePrefix("mig_inv:")
          val src = inventoryV2Dao.getEntryById(sourceId)
          if (src != null) {
            val newId = "inv_hh_${UUID.randomUUID().toString().take(8)}"
            inventoryV2Dao.upsertEntry(
              src.copy(
                id = newId,
                workspaceId = targetHouseholdId,
                lastModifiedByMemberId = actor.id,
                lastModifiedByName = actor.displayName,
                syncState = "PENDING_SYNC",
                version = 1L,
                updatedAtMillis = now,
              ),
            )
            val srcBatches = inventoryV2Dao.getBatchesForItem(src.id)
            srcBatches.filter { !it.isArchived }.forEach { b ->
              inventoryV2Dao.upsertBatch(
                b.copy(
                  id = "batch_hh_${UUID.randomUUID().toString().take(8)}",
                  inventoryItemId = newId,
                  updatedAtMillis = now,
                ),
              )
            }
            invCount++
          }
        }
        cid.startsWith("mig_shop:") && shoppingDao != null -> {
          val sourceListId = cid.removePrefix("mig_shop:")
          val srcList = shoppingDao.getListById(sourceListId)
          if (srcList != null) {
            val newListId = "list_hh_${UUID.randomUUID().toString().take(8)}"
            val srcItems = shoppingDao.getItemsForListOnce(sourceListId)
            val copiedItems = srcItems.map { item ->
              item.copy(
                id = "shop_hh_${UUID.randomUUID().toString().take(8)}",
                listId = newListId,
                workspaceId = targetHouseholdId,
                lastModifiedByName = actor.displayName,
                syncStatus = ResourceSyncStatus.LOCAL_PENDING_SYNC.name,
                updatedAtMillis = now,
              )
            }
            shoppingDao.duplicateListWithItems(
              newList = srcList.copy(
                id = newListId,
                workspaceId = targetHouseholdId,
                ownerMemberId = actor.id,
                syncStatus = ResourceSyncStatus.LOCAL_PENDING_SYNC.name,
                createdAtMillis = now,
                updatedAtMillis = now,
              ),
              copiedItems = copiedItems,
            )
            shopCount++
          }
        }
        cid.startsWith("mig_meal:") && planningDao != null -> {
          val sourceMealId = cid.removePrefix("mig_meal:")
          val srcMeal = planningDao.getMealPlanEntryById(sourceMealId)
          if (srcMeal != null && !srcMeal.isPrivatePersonal) {
            planningDao.upsertMealPlanEntry(
              srcMeal.copy(
                id = "mp_hh_${UUID.randomUUID().toString().take(8)}",
                workspaceId = targetHouseholdId,
                isPrivatePersonal = false,
                lastModifiedByName = actor.displayName,
                syncStatus = ResourceSyncStatus.LOCAL_PENDING_SYNC.name,
                createdAtMillis = now,
                updatedAtMillis = now,
              ),
            )
            mealCount++
          }
        }
        cid.startsWith("mig_rec:") -> {
          val recipeId = cid.removePrefix("mig_rec:")
          recordActivityInternal(
            householdId = targetHouseholdId,
            category = HouseholdActivityCategory.MEAL_PLAN,
            actor = actor,
            title = "Shared saved recipe",
            summary = "${actor.displayName} shared recipe reference ($recipeId) with ${household.name}.",
            targetResourceId = recipeId,
            targetResourceType = "RECIPE",
          )
          recCount++
        }
      }
    }

    val total = invCount + shopCount + mealCount + recCount
    if (total > 0) {
      recordActivityInternal(
        householdId = targetHouseholdId,
        category = HouseholdActivityCategory.MEMBERSHIP,
        actor = actor,
        title = "Copied personal items to household",
        summary = "${actor.displayName} copied $invCount inventory, $shopCount shopping list(s), $mealCount meal(s), and $recCount recipe(s) into ${household.name}. Personal data was preserved.",
        targetResourceId = targetHouseholdId,
        targetResourceType = "MIGRATION",
      )
    }

    return GuestMigrationResult(
      succeeded = true,
      migratedInventoryCount = invCount,
      migratedShoppingListCount = shopCount,
      migratedMealPlanCount = mealCount,
      migratedRecipeCount = recCount,
      message = "Copied $total item(s) into ${household.name}. Your personal kitchen records remain intact.",
    )
  }

  // --- Mappers ---

  private fun HouseholdEntity.toDomain() = Household(
    id = id,
    name = name,
    description = description,
    avatarEmoji = avatarEmoji,
    profileImageUri = profileImageUri,
    ownerMemberId = ownerMemberId,
    defaultServings = defaultServings,
    shareMemberAllergiesSafely = shareMemberAllergiesSafely,
    allowMemberInvites = allowMemberInvites,
    requirePurchaseApproval = requirePurchaseApproval,
    isDeleted = isDeleted,
    syncStatus = runCatching { ResourceSyncStatus.valueOf(syncStatus) }.getOrDefault(ResourceSyncStatus.LOCAL_ONLY),
    version = version,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun Household.toEntity() = HouseholdEntity(
    id = id,
    name = name,
    description = description,
    avatarEmoji = avatarEmoji,
    profileImageUri = profileImageUri,
    ownerMemberId = ownerMemberId,
    defaultServings = defaultServings,
    shareMemberAllergiesSafely = shareMemberAllergiesSafely,
    allowMemberInvites = allowMemberInvites,
    requirePurchaseApproval = requirePurchaseApproval,
    isDeleted = isDeleted,
    syncStatus = syncStatus.name,
    version = version,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun HouseholdMemberEntity.toDomain() = HouseholdMember(
    id = id,
    householdId = householdId,
    userId = userId,
    displayName = displayName,
    email = email,
    avatarColorHex = avatarColorHex,
    role = runCatching { HouseholdRole.valueOf(role) }.getOrDefault(HouseholdRole.MEMBER),
    grantedPermissions = grantedPermissionsJoined.split(",")
      .mapNotNull { runCatching { KitchenPermission.valueOf(it.trim()) }.getOrNull() }.toSet(),
    revokedPermissions = revokedPermissionsJoined.split(",")
      .mapNotNull { runCatching { KitchenPermission.valueOf(it.trim()) }.getOrNull() }.toSet(),
    isGuestAccount = isGuestAccount,
    isCurrentLocalUser = isCurrentLocalUser,
    membershipStatus = runCatching { HouseholdMembershipStatus.valueOf(membershipStatus) }
      .getOrDefault(HouseholdMembershipStatus.ACTIVE),
    shareDietaryPreferences = shareDietaryPreferences,
    sharedAllergies = sharedAllergiesJoined.split(",")
      .mapNotNull { runCatching { AllergyOption.valueOf(it.trim()) }.getOrNull() }.toSet(),
    sharedStrictDiets = sharedStrictDietsJoined.split(",")
      .mapNotNull { runCatching { DietaryTag.valueOf(it.trim()) }.getOrNull() }.toSet(),
    joinedAtMillis = joinedAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun HouseholdMember.toEntity() = HouseholdMemberEntity(
    id = id,
    householdId = householdId,
    userId = userId,
    displayName = displayName,
    email = email,
    avatarColorHex = avatarColorHex,
    role = role.name,
    grantedPermissionsJoined = grantedPermissions.joinToString(",") { it.name },
    revokedPermissionsJoined = revokedPermissions.joinToString(",") { it.name },
    isGuestAccount = isGuestAccount,
    isCurrentLocalUser = isCurrentLocalUser,
    membershipStatus = membershipStatus.name,
    shareDietaryPreferences = shareDietaryPreferences,
    sharedAllergiesJoined = sharedAllergies.joinToString(",") { it.name },
    sharedStrictDietsJoined = sharedStrictDiets.joinToString(",") { it.name },
    joinedAtMillis = joinedAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun HouseholdInvitationEntity.toDomain() = HouseholdInvitation(
    id = id,
    householdId = householdId,
    householdName = householdName,
    invitedByMemberId = invitedByMemberId,
    invitedByName = invitedByName,
    targetEmail = targetEmail,
    inviteCode = inviteCode,
    shareLinkUri = shareLinkUri,
    assignedRole = runCatching { HouseholdRole.valueOf(assignedRole) }.getOrDefault(HouseholdRole.MEMBER),
    channel = runCatching { InvitationChannel.valueOf(channel) }.getOrDefault(InvitationChannel.INVITE_CODE),
    status = runCatching { InvitationStatus.valueOf(status) }.getOrDefault(InvitationStatus.PENDING),
    isBackendDispatched = isBackendDispatched,
    acceptedByMemberId = acceptedByMemberId,
    expiresAtMillis = expiresAtMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun HouseholdInvitation.toEntity() = HouseholdInvitationEntity(
    id = id,
    householdId = householdId,
    householdName = householdName,
    invitedByMemberId = invitedByMemberId,
    invitedByName = invitedByName,
    targetEmail = targetEmail,
    inviteCode = inviteCode,
    shareLinkUri = shareLinkUri,
    assignedRole = assignedRole.name,
    channel = channel.name,
    status = status.name,
    isBackendDispatched = isBackendDispatched,
    acceptedByMemberId = acceptedByMemberId,
    expiresAtMillis = expiresAtMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun HouseholdActivityEntity.toDomain() = HouseholdActivityEntry(
    id = id,
    householdId = householdId,
    category = runCatching { HouseholdActivityCategory.valueOf(category) }.getOrDefault(HouseholdActivityCategory.MEMBERSHIP),
    actorMemberId = actorMemberId,
    actorName = actorName,
    title = title,
    summary = summary,
    targetResourceId = targetResourceId,
    targetResourceType = targetResourceType,
    isRead = isRead,
    isPrivate = isPrivate,
    createdAtMillis = createdAtMillis,
  )

  private fun HouseholdNotificationEntity.toDomain() = HouseholdNotificationItem(
    id = id,
    householdId = householdId,
    dedupKey = dedupKey,
    category = runCatching { HouseholdNotificationCategory.valueOf(category) }
      .getOrDefault(HouseholdNotificationCategory.INVITATION),
    title = title,
    message = message,
    targetResourceId = targetResourceId,
    isRead = isRead,
    isDispatchedToSystemPush = isDispatchedToSystemPush,
    createdAtMillis = createdAtMillis,
  )

  private fun HouseholdNotificationItem.toEntity() = HouseholdNotificationEntity(
    id = id,
    householdId = householdId,
    dedupKey = dedupKey,
    category = category.name,
    title = title,
    message = message,
    targetResourceId = targetResourceId,
    isRead = isRead,
    isDispatchedToSystemPush = isDispatchedToSystemPush,
    createdAtMillis = createdAtMillis,
  )

  private fun CollaborationConflictEntity.toDomain() = CollaborationConflict(
    id = id,
    householdId = householdId,
    resourceType = runCatching { ConflictResourceType.valueOf(resourceType) }
      .getOrDefault(ConflictResourceType.INVENTORY_ITEM),
    resourceId = resourceId,
    resourceTitle = resourceTitle,
    localSummary = localSummary,
    remoteSummary = remoteSummary,
    remoteEditorName = remoteEditorName,
    localVersion = localVersion,
    remoteVersion = remoteVersion,
    isResolved = isResolved,
    resolutionLabel = resolutionLabel,
    createdAtMillis = createdAtMillis,
  )

  private fun CollaborationConflict.toEntity() = CollaborationConflictEntity(
    id = id,
    householdId = householdId,
    resourceType = resourceType.name,
    resourceId = resourceId,
    resourceTitle = resourceTitle,
    localSummary = localSummary,
    remoteSummary = remoteSummary,
    remoteEditorName = remoteEditorName,
    localVersion = localVersion,
    remoteVersion = remoteVersion,
    isResolved = isResolved,
    resolutionLabel = resolutionLabel,
    createdAtMillis = createdAtMillis,
  )

  private fun SyncOutboxEntity.toDomain() = SyncOutboxOperation(
    id = id,
    householdId = householdId,
    operationKey = operationKey,
    resourceType = resourceType,
    resourceId = resourceId,
    summary = summary,
    status = runCatching { SyncOutboxStatus.valueOf(status) }.getOrDefault(SyncOutboxStatus.QUEUED),
    retryCount = retryCount,
    lastError = lastError,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )

  private fun SyncOutboxOperation.toEntity() = SyncOutboxEntity(
    id = id,
    householdId = householdId,
    operationKey = operationKey,
    resourceType = resourceType,
    resourceId = resourceId,
    summary = summary,
    status = status.name,
    retryCount = retryCount,
    lastError = lastError,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
  )
}
