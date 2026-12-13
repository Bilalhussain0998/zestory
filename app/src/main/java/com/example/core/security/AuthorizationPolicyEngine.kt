package com.example.core.security

import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.ActorAccessContext
import com.example.core.model.ActorIdentityTier
import com.example.core.model.AuthorizationDecision
import com.example.core.model.HouseholdRole
import com.example.core.model.KitchenPermission
import com.example.core.model.ProtectedResourceType
import com.example.core.model.ResourceActionType
import com.example.core.model.ResourceTargetDescriptor

/**
 * Centralized authorization policy engine across all Zestory data domains.
 * Enforces Guest Mode local ownership, Personal vs. Household isolation,
 * Household RBAC via [HouseholdPermissionEngine], and session validity checks.
 */
object AuthorizationPolicyEngine {

  fun resolveActorTier(context: ActorAccessContext): ActorIdentityTier {
    val hh = context.activeHousehold
    val member = context.currentMember
    if (context.activeWorkspaceId != null && hh != null && member != null && member.householdId == hh.id) {
      return when {
        member.role == HouseholdRole.OWNER && hh.ownerMemberId == member.id -> ActorIdentityTier.HOUSEHOLD_OWNER
        member.role == HouseholdRole.ADMINISTRATOR -> ActorIdentityTier.HOUSEHOLD_ADMIN
        member.role == HouseholdRole.MEMBER -> ActorIdentityTier.HOUSEHOLD_MEMBER
        else -> ActorIdentityTier.HOUSEHOLD_LIMITED_MEMBER
      }
    }
    return if (context.isRegisteredAccount) ActorIdentityTier.ACCOUNT_OWNER else ActorIdentityTier.GUEST
  }

  fun evaluate(
    context: ActorAccessContext,
    target: ResourceTargetDescriptor,
    action: ResourceActionType,
  ): AuthorizationDecision {
    val tier = resolveActorTier(context)

    // 1. Registered account sessions attempting account/remote mutations must hold an active valid session.
    if (context.isRegisteredAccount && !context.hasValidSession &&
      (target.resourceType == ProtectedResourceType.ACCOUNT_MANAGEMENT ||
        action == ResourceActionType.SHARE)
    ) {
      return AuthorizationDecision(
        allowed = false,
        actorTier = tier,
        reason = "Your account session has expired or was revoked. Re-authenticate before performing ${action.label.lowercase()} on ${target.resourceType.label}.",
        requiresReauth = true,
      )
    }

    // 2. Enforce private personal ownership isolation before anything else.
    if (target.isPrivatePersonal) {
      if (target.ownerUserId != null && target.ownerUserId != context.actorUserId) {
        return AuthorizationDecision(
          allowed = false,
          actorTier = tier,
          reason = "Access denied: private personal ${target.resourceType.label} belongs to another user.",
        )
      }
      // Even inside a household workspace, private personal resources are never readable or modifiable by household context checks unless the owner acts.
      return AuthorizationDecision(
        allowed = true,
        actorTier = tier,
        reason = "Allowed for personal resource owner (${tier.label}).",
        requiresConfirmation = action == ResourceActionType.DELETE || action == ResourceActionType.EXPORT,
      )
    }

    // 3. Household-scoped resources or workspace sharing actions.
    val isHouseholdDomain = target.workspaceId != null ||
      target.resourceType in setOf(
        ProtectedResourceType.HOUSEHOLD_INVENTORY,
        ProtectedResourceType.HOUSEHOLD_TASKS,
        ProtectedResourceType.SHARED_COOKING_INFO,
      )

    if (isHouseholdDomain) {
      val hh = context.activeHousehold
      val member = context.currentMember
      if (hh == null || member == null || (target.workspaceId != null && target.workspaceId != hh.id)) {
        return AuthorizationDecision(
          allowed = false,
          actorTier = tier,
          reason = "Access denied: active membership in the target household workspace is required.",
        )
      }
      val mappedPermission = mapToKitchenPermission(target.resourceType, action)
      if (mappedPermission != null) {
        val check = HouseholdPermissionEngine.checkPermission(member, hh, mappedPermission)
        if (!check.allowed) {
          return AuthorizationDecision(
            allowed = false,
            actorTier = tier,
            reason = check.reason,
          )
        }
      }
      return AuthorizationDecision(
        allowed = true,
        actorTier = tier,
        reason = "Allowed (${tier.label}) in ${hh.name}.",
        requiresConfirmation = action == ResourceActionType.DELETE || action == ResourceActionType.EXPORT,
      )
    }

    // 4. Individual/local device domains (Guest Mode remains fully supported locally).
    if (target.ownerUserId != null && target.ownerUserId != context.actorUserId) {
      return AuthorizationDecision(
        allowed = false,
        actorTier = tier,
        reason = "Access denied: resource owner mismatch.",
      )
    }

    val requiresConfirm = target.resourceType == ProtectedResourceType.DATA_EXPORT_AND_DELETION &&
      (action == ResourceActionType.DELETE || action == ResourceActionType.EXPORT)
    val requiresReauth = context.isRegisteredAccount &&
      target.resourceType == ProtectedResourceType.DATA_EXPORT_AND_DELETION &&
      action == ResourceActionType.DELETE

    return AuthorizationDecision(
      allowed = true,
      actorTier = tier,
      reason = "Allowed locally for ${tier.label}.",
      requiresReauth = requiresReauth,
      requiresConfirmation = requiresConfirm,
    )
  }

  private fun mapToKitchenPermission(
    resourceType: ProtectedResourceType,
    action: ResourceActionType,
  ): KitchenPermission? = when (resourceType) {
    ProtectedResourceType.HOUSEHOLD_INVENTORY,
    ProtectedResourceType.INDIVIDUAL_INVENTORY -> when (action) {
      ResourceActionType.READ -> KitchenPermission.VIEW_INVENTORY
      ResourceActionType.EXPORT -> KitchenPermission.EXPORT_DATA
      ResourceActionType.CREATE, ResourceActionType.UPDATE, ResourceActionType.DELETE, ResourceActionType.SHARE ->
        KitchenPermission.EDIT_INVENTORY
    }
    ProtectedResourceType.SHOPPING_LISTS -> when (action) {
      ResourceActionType.READ -> KitchenPermission.VIEW_SHOPPING
      ResourceActionType.EXPORT -> KitchenPermission.EXPORT_DATA
      ResourceActionType.CREATE, ResourceActionType.UPDATE, ResourceActionType.DELETE, ResourceActionType.SHARE ->
        KitchenPermission.EDIT_SHOPPING
    }
    ProtectedResourceType.MEAL_PLANS,
    ProtectedResourceType.CALENDAR_RECORDS -> when (action) {
      ResourceActionType.READ -> KitchenPermission.VIEW_MEAL_PLAN
      ResourceActionType.EXPORT -> KitchenPermission.EXPORT_DATA
      ResourceActionType.CREATE, ResourceActionType.UPDATE, ResourceActionType.DELETE, ResourceActionType.SHARE ->
        KitchenPermission.EDIT_MEAL_PLAN
    }
    ProtectedResourceType.HOUSEHOLD_TASKS -> when (action) {
      ResourceActionType.READ -> KitchenPermission.VIEW_TASKS
      ResourceActionType.UPDATE -> KitchenPermission.COMPLETE_TASKS
      ResourceActionType.CREATE, ResourceActionType.DELETE -> KitchenPermission.ASSIGN_TASKS
      ResourceActionType.EXPORT -> KitchenPermission.EXPORT_DATA
      ResourceActionType.SHARE -> KitchenPermission.VIEW_TASKS
    }
    ProtectedResourceType.SHARED_COOKING_INFO,
    ProtectedResourceType.PRIVATE_RECIPES,
    ProtectedResourceType.SAVED_COLLECTIONS -> when (action) {
      ResourceActionType.EXPORT -> KitchenPermission.EXPORT_DATA
      else -> KitchenPermission.VIEW_ACTIVITY
    }
    ProtectedResourceType.DATA_EXPORT_AND_DELETION -> when (action) {
      ResourceActionType.DELETE -> KitchenPermission.DELETE_HOUSEHOLD
      else -> KitchenPermission.EXPORT_DATA
    }
    ProtectedResourceType.ACCOUNT_MANAGEMENT -> KitchenPermission.MANAGE_MEMBERS
  }
}
