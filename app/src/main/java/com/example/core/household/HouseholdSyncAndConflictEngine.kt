package com.example.core.household

import com.example.core.model.CollaborationConflict
import com.example.core.model.ConflictResolutionStrategy
import com.example.core.model.ConflictResourceType
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdInvitation
import com.example.core.model.HouseholdMember
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenTask
import com.example.core.model.MealPlanEntry
import com.example.core.model.ShoppingListGroup
import com.example.core.model.SyncOutboxOperation
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID

data class BackendSyncResult(
  val isBackendConfigured: Boolean,
  val syncedCount: Int,
  val failedCount: Int,
  val message: String,
)

/**
 * Clean backend abstraction separating local Room persistence & conflict rules from
 * remote synchronization, email invitation delivery, and push notifications.
 */
interface HouseholdCollaborationBackend {
  val isConfigured: Boolean
  val statusLabel: String

  suspend fun dispatchInvitationEmail(invitation: HouseholdInvitation): Pair<Boolean, String>
  suspend fun syncPendingOperations(
    household: Household,
    operations: List<SyncOutboxOperation>,
  ): BackendSyncResult
}

/**
 * Honest offline-first implementation used while no live Firebase/cloud backend is configured.
 * Persists operations safely in the local outbox without fabricating remote delivery.
 */
class LocalOfflineCollaborationBackend : HouseholdCollaborationBackend {
  override val isConfigured: Boolean = false
  override val statusLabel: String = "Local Offline Mode (Backend sync & push notifications await server setup)"

  override suspend fun dispatchInvitationEmail(invitation: HouseholdInvitation): Pair<Boolean, String> =
    false to "Email delivery awaits backend mail configuration. Use invite code ${invitation.inviteCode} or share link locally."

  override suspend fun syncPendingOperations(
    household: Household,
    operations: List<SyncOutboxOperation>,
  ): BackendSyncResult = BackendSyncResult(
    isBackendConfigured = false,
    syncedCount = 0,
    failedCount = operations.size,
    message = "${operations.size} change(s) remain safely queued locally for future cloud sync.",
  )
}

object HouseholdSyncAndConflictEngine {
  private val moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  fun detectConcurrentConflict(
    householdId: String,
    resourceType: ConflictResourceType,
    resourceId: String,
    resourceTitle: String,
    expectedBaseVersion: Long,
    currentStoredVersion: Long,
    localSummary: String,
    remoteSummary: String,
    remoteEditorName: String,
  ): CollaborationConflict? {
    if (currentStoredVersion <= expectedBaseVersion) return null
    return CollaborationConflict(
      id = "conf_${UUID.randomUUID().toString().take(8)}",
      householdId = householdId,
      resourceType = resourceType,
      resourceId = resourceId,
      resourceTitle = resourceTitle,
      localSummary = localSummary,
      remoteSummary = remoteSummary,
      remoteEditorName = remoteEditorName,
      localVersion = expectedBaseVersion,
      remoteVersion = currentStoredVersion,
      isResolved = false,
      createdAtMillis = System.currentTimeMillis(),
    )
  }

  fun resolutionSummary(
    conflict: CollaborationConflict,
    strategy: ConflictResolutionStrategy,
  ): String = when (strategy) {
    ConflictResolutionStrategy.KEEP_LOCAL -> "Kept local edit (${conflict.localSummary})"
    ConflictResolutionStrategy.KEEP_REMOTE -> "Kept ${conflict.remoteEditorName}'s version (${conflict.remoteSummary})"
    ConflictResolutionStrategy.MERGE_LATEST -> "Merged latest non-conflicting fields (v${conflict.remoteVersion + 1})"
  }

  fun exportHouseholdJson(
    household: Household,
    members: List<HouseholdMember>,
    inventoryItems: List<InventoryItem>,
    shoppingLists: List<ShoppingListGroup>,
    mealPlans: List<MealPlanEntry>,
    tasks: List<KitchenTask>,
    activity: List<HouseholdActivityEntry>,
  ): String {
    val payload = mapOf(
      "schemaVersion" to 1,
      "exportedAtMillis" to System.currentTimeMillis(),
      "household" to mapOf(
        "id" to household.id,
        "name" to household.name,
        "description" to household.description,
        "defaultServings" to household.defaultServings,
        "allowMemberInvites" to household.allowMemberInvites,
        "requirePurchaseApproval" to household.requirePurchaseApproval,
      ),
      "members" to members.map { m ->
        mapOf(
          "id" to m.id,
          "displayName" to m.displayName,
          "role" to m.role.name,
          "status" to m.membershipStatus.name,
          "shareDietaryPreferences" to m.shareDietaryPreferences,
        )
      },
      "sharedInventory" to inventoryItems.filter { it.workspaceId == household.id && !it.isArchived }.map { item ->
        mapOf(
          "id" to item.id,
          "displayName" to item.displayName,
          "category" to item.category.name,
          "batchCount" to item.activeBatches.size,
          "lastModifiedBy" to item.lastModifiedByName,
        )
      },
      "sharedShoppingLists" to shoppingLists.filter { it.workspaceId == household.id && !it.isArchived }.map { list ->
        mapOf(
          "id" to list.id,
          "name" to list.name,
          "itemCount" to list.itemCount,
          "completedCount" to list.completedCount,
        )
      },
      "sharedMealPlans" to mealPlans.filter { it.workspaceId == household.id && !it.isPrivatePersonal }.map { meal ->
        mapOf(
          "id" to meal.id,
          "date" to meal.localDateKey,
          "slot" to meal.slotDisplayName,
          "servings" to meal.servings,
          "assignedCook" to meal.assignedCookMemberName,
        )
      },
      "responsibilities" to tasks.filter { it.workspaceId == household.id }.map { t ->
        mapOf(
          "id" to t.id,
          "title" to t.title,
          "assignedMember" to t.assignedMemberName,
          "approvalStatus" to t.approvalStatus.name,
          "isCompleted" to t.isCompleted,
        )
      },
      "recentActivity" to activity.filter { it.householdId == household.id && !it.isPrivate }.take(30).map { a ->
        mapOf(
          "category" to a.category.name,
          "actor" to a.actorName,
          "title" to a.title,
          "summary" to a.summary,
        )
      },
    )
    return mapAdapter.toJson(payload)
  }
}
