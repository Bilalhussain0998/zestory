package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "households")
data class HouseholdEntity(
  @PrimaryKey val id: String,
  val name: String,
  val description: String,
  val avatarEmoji: String,
  val profileImageUri: String?,
  val ownerMemberId: String,
  val defaultServings: Int,
  val shareMemberAllergiesSafely: Boolean,
  val allowMemberInvites: Boolean,
  val requirePurchaseApproval: Boolean,
  val isDeleted: Boolean,
  val syncStatus: String,
  val version: Long,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

@Entity(
  tableName = "household_members",
  indices = [Index(name = "index_household_members_hh_user", value = ["householdId", "userId"])],
)
data class HouseholdMemberEntity(
  @PrimaryKey val id: String,
  val householdId: String,
  val userId: String,
  val displayName: String,
  val email: String?,
  val avatarColorHex: String,
  val role: String,
  val grantedPermissionsJoined: String,
  val revokedPermissionsJoined: String,
  val isGuestAccount: Boolean,
  val isCurrentLocalUser: Boolean,
  val membershipStatus: String,
  val shareDietaryPreferences: Boolean,
  val sharedAllergiesJoined: String,
  val sharedStrictDietsJoined: String,
  val joinedAtMillis: Long,
  val updatedAtMillis: Long,
)

@Entity(
  tableName = "household_invitations",
  indices = [
    Index(name = "index_household_invitations_hh", value = ["householdId"]),
    Index(name = "index_household_invitations_code", value = ["inviteCode"]),
  ],
)
data class HouseholdInvitationEntity(
  @PrimaryKey val id: String,
  val householdId: String,
  val householdName: String,
  val invitedByMemberId: String,
  val invitedByName: String,
  val targetEmail: String?,
  val inviteCode: String,
  val shareLinkUri: String,
  val assignedRole: String,
  val channel: String,
  val status: String,
  val isBackendDispatched: Boolean,
  val acceptedByMemberId: String?,
  val expiresAtMillis: Long,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

@Entity(
  tableName = "household_activity",
  indices = [Index(name = "index_household_activity_hh_created", value = ["householdId", "createdAtMillis"])],
)
data class HouseholdActivityEntity(
  @PrimaryKey val id: String,
  val householdId: String,
  val category: String,
  val actorMemberId: String,
  val actorName: String,
  val title: String,
  val summary: String,
  val targetResourceId: String?,
  val targetResourceType: String?,
  val isRead: Boolean,
  val isPrivate: Boolean,
  val createdAtMillis: Long,
)

@Entity(
  tableName = "household_notifications",
  indices = [
    Index(name = "index_household_notifications_hh_created", value = ["householdId", "createdAtMillis"]),
    Index(name = "index_household_notifications_dedup", value = ["dedupKey"]),
  ],
)
data class HouseholdNotificationEntity(
  @PrimaryKey val id: String,
  val householdId: String,
  val dedupKey: String,
  val category: String,
  val title: String,
  val message: String,
  val targetResourceId: String?,
  val isRead: Boolean,
  val isDispatchedToSystemPush: Boolean,
  val createdAtMillis: Long,
)

@Entity(
  tableName = "collaboration_conflicts",
  indices = [Index(name = "index_collaboration_conflicts_hh_resolved", value = ["householdId", "isResolved"])],
)
data class CollaborationConflictEntity(
  @PrimaryKey val id: String,
  val householdId: String,
  val resourceType: String,
  val resourceId: String,
  val resourceTitle: String,
  val localSummary: String,
  val remoteSummary: String,
  val remoteEditorName: String,
  val localVersion: Long,
  val remoteVersion: Long,
  val isResolved: Boolean,
  val resolutionLabel: String?,
  val createdAtMillis: Long,
)

@Entity(
  tableName = "sync_outbox_ops",
  indices = [
    Index(name = "index_sync_outbox_hh_status", value = ["householdId", "status"]),
    Index(name = "index_sync_outbox_opKey", value = ["operationKey"]),
  ],
)
data class SyncOutboxEntity(
  @PrimaryKey val id: String,
  val householdId: String,
  val operationKey: String,
  val resourceType: String,
  val resourceId: String,
  val summary: String,
  val status: String,
  val retryCount: Int,
  val lastError: String?,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)
