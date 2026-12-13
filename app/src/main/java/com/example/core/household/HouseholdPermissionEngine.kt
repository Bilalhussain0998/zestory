package com.example.core.household

import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.KitchenPermission
import com.example.core.model.PermissionCheckResult

/**
 * Deterministic, hierarchical Role-Based Access Control (RBAC) engine.
 * Enforces permission inheritance, per-member grants/revokes, owner-exclusive controls,
 * and strict Personal vs Household workspace isolation.
 */
object HouseholdPermissionEngine {
  private val limitedMemberPermissions: Set<KitchenPermission> = setOf(
    KitchenPermission.VIEW_INVENTORY,
    KitchenPermission.VIEW_SHOPPING,
    KitchenPermission.VIEW_MEAL_PLAN,
    KitchenPermission.VIEW_TASKS,
    KitchenPermission.COMPLETE_TASKS,
    KitchenPermission.VIEW_ACTIVITY,
  )

  private val memberDirectPermissions: Set<KitchenPermission> = setOf(
    KitchenPermission.EDIT_INVENTORY,
    KitchenPermission.EDIT_SHOPPING,
    KitchenPermission.EDIT_MEAL_PLAN,
  )

  private val adminDirectPermissions: Set<KitchenPermission> = setOf(
    KitchenPermission.RESOLVE_CONFLICTS,
    KitchenPermission.APPROVE_PURCHASES,
    KitchenPermission.ASSIGN_TASKS,
    KitchenPermission.VERIFY_TASKS,
    KitchenPermission.INVITE_MEMBERS,
    KitchenPermission.MANAGE_MEMBERS,
    KitchenPermission.MANAGE_SETTINGS,
    KitchenPermission.EXPORT_DATA,
  )

  private val ownerExclusivePermissions: Set<KitchenPermission> = setOf(
    KitchenPermission.TRANSFER_OWNERSHIP,
    KitchenPermission.DELETE_HOUSEHOLD,
  )

  fun basePermissionsForRole(role: HouseholdRole): Set<KitchenPermission> = when (role) {
    HouseholdRole.LIMITED_MEMBER -> limitedMemberPermissions
    HouseholdRole.CUSTOM -> limitedMemberPermissions
    HouseholdRole.MEMBER -> limitedMemberPermissions + memberDirectPermissions
    HouseholdRole.ADMINISTRATOR -> limitedMemberPermissions + memberDirectPermissions + adminDirectPermissions
    HouseholdRole.OWNER -> KitchenPermission.entries.toSet()
  }

  fun effectivePermissions(
    member: HouseholdMember?,
    household: Household?,
  ): Set<KitchenPermission> {
    if (member == null || household == null || household.isDeleted) return emptySet()
    if (member.membershipStatus != HouseholdMembershipStatus.ACTIVE) return emptySet()
    if (member.householdId != household.id) return emptySet()

    val isVerifiedOwner = member.role == HouseholdRole.OWNER && household.ownerMemberId == member.id
    if (isVerifiedOwner) {
      return KitchenPermission.entries.toSet()
    }

    val inherited = basePermissionsForRole(
      if (member.role == HouseholdRole.OWNER) HouseholdRole.ADMINISTRATOR else member.role,
    ).toMutableSet()

    if (household.allowMemberInvites && member.role == HouseholdRole.MEMBER) {
      inherited.add(KitchenPermission.INVITE_MEMBERS)
    }

    inherited.addAll(member.grantedPermissions.filterNot { it in ownerExclusivePermissions })
    inherited.removeAll(member.revokedPermissions)
    inherited.removeAll(ownerExclusivePermissions)
    return inherited
  }

  fun checkPermission(
    member: HouseholdMember?,
    household: Household?,
    permission: KitchenPermission,
  ): PermissionCheckResult {
    if (household == null || household.isDeleted) {
      return PermissionCheckResult(
        allowed = false,
        permission = permission,
        reason = "Household workspace does not exist or has been deleted.",
      )
    }
    if (member == null || member.householdId != household.id) {
      return PermissionCheckResult(
        allowed = false,
        permission = permission,
        reason = "You are not a member of ${household.name}.",
      )
    }
    if (member.membershipStatus != HouseholdMembershipStatus.ACTIVE) {
      return PermissionCheckResult(
        allowed = false,
        permission = permission,
        reason = "Membership status is ${member.membershipStatus.label}; access has been revoked.",
      )
    }
    if (permission in ownerExclusivePermissions &&
      (member.role != HouseholdRole.OWNER || household.ownerMemberId != member.id)
    ) {
      return PermissionCheckResult(
        allowed = false,
        permission = permission,
        reason = "Only the verified household Owner can perform ${permission.label}.",
      )
    }
    val granted = permission in effectivePermissions(member, household)
    return if (granted) {
      PermissionCheckResult(
        allowed = true,
        permission = permission,
        reason = "Allowed (${member.role.label}).",
      )
    } else {
      PermissionCheckResult(
        allowed = false,
        permission = permission,
        reason = "Permission required: ${permission.label} (current role: ${member.role.label}).",
      )
    }
  }

  fun isResourceVisibleInWorkspace(
    resourceWorkspaceId: String?,
    isPrivatePersonal: Boolean,
    activeWorkspaceId: String?,
  ): Boolean {
    return if (activeWorkspaceId == null) {
      resourceWorkspaceId == null
    } else {
      resourceWorkspaceId == activeWorkspaceId && !isPrivatePersonal
    }
  }
}
