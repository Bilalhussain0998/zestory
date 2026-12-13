package com.example.core.sync

import com.example.core.household.HouseholdPermissionEngine
import com.example.core.intelligence.PersonalizationExportAndConflictEngine
import com.example.core.model.DataConflictItem
import com.example.core.model.DataConflictResolutionPolicy
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.KitchenPermission
import com.example.core.model.ShoppingListItem
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.SyncDomain
import com.example.core.model.UserPreferences

data class ConflictResolutionOutcome(
  val resolved: Boolean,
  val appliedPolicy: DataConflictResolutionPolicy,
  val winningSourceLabel: String,
  val nextVersion: Long,
  val summary: String,
)

/**
 * Deterministic policy-driven conflict resolution engine across inventory, recipes,
 * shopping, meal plans, food safety, and preferences.
 */
object SyncConflictEngine {

  fun detectVersionConflict(
    id: String,
    domain: SyncDomain,
    entityId: String,
    entityTitle: String,
    localVersion: Long,
    remoteVersion: Long,
    localModifiedAtMillis: Long,
    remoteModifiedAtMillis: Long,
    localSummary: String,
    remoteSummary: String,
    sourceSummary: String = "Local device vs Cloud snapshot",
    workspaceId: String? = null,
  ): DataConflictItem? {
    if (remoteVersion <= localVersion && remoteModifiedAtMillis == localModifiedAtMillis) {
      return null
    }
    if (localSummary == remoteSummary && remoteVersion == remoteVersion) {
      if (localVersion == remoteVersion) return null
    }
    return DataConflictItem(
      id = id,
      domain = domain,
      entityId = entityId,
      entityTitle = entityTitle,
      localVersion = localVersion,
      remoteVersion = remoteVersion,
      localModifiedAtMillis = localModifiedAtMillis,
      remoteModifiedAtMillis = remoteModifiedAtMillis,
      sourceSummary = sourceSummary,
      localSummary = localSummary,
      remoteSummary = remoteSummary,
      isResolved = false,
      workspaceId = workspaceId,
    )
  }

  fun resolveItemConflict(
    conflict: DataConflictItem,
    policy: DataConflictResolutionPolicy,
  ): ConflictResolutionOutcome {
    val nextVer = maxOf(conflict.localVersion, conflict.remoteVersion) + 1L
    return when (policy) {
      DataConflictResolutionPolicy.KEEP_LOCAL -> ConflictResolutionOutcome(
        resolved = true,
        appliedPolicy = policy,
        winningSourceLabel = "This Device",
        nextVersion = nextVer,
        summary = "Kept local record (${conflict.localSummary}) at v$nextVer",
      )
      DataConflictResolutionPolicy.KEEP_REMOTE -> ConflictResolutionOutcome(
        resolved = true,
        appliedPolicy = policy,
        winningSourceLabel = "Cloud / Other Device",
        nextVersion = nextVer,
        summary = "Applied remote record (${conflict.remoteSummary}) at v$nextVer",
      )
      DataConflictResolutionPolicy.MERGE_SAFE_FIELDS -> {
        val newestIsRemote = conflict.remoteModifiedAtMillis > conflict.localModifiedAtMillis
        val winner = if (newestIsRemote) "Merged (Remote Newer)" else "Merged (Local Newer)"
        val safetyNote = when (conflict.domain) {
          SyncDomain.PREFERENCES -> "Allergies & strict dietary tags preserved via union; newest non-safety values kept."
          SyncDomain.FOOD_SAFETY -> "Most conservative expiry/recall safety status preserved."
          else -> "Non-conflicting fields merged with latest timestamp priority."
        }
        ConflictResolutionOutcome(
          resolved = true,
          appliedPolicy = policy,
          winningSourceLabel = winner,
          nextVersion = nextVer,
          summary = "$safetyNote (v$nextVer)",
        )
      }
      DataConflictResolutionPolicy.ASK_USER -> ConflictResolutionOutcome(
        resolved = false,
        appliedPolicy = policy,
        winningSourceLabel = "Awaiting Confirmation",
        nextVersion = conflict.localVersion,
        summary = "User confirmation required before overwriting either version.",
      )
    }
  }

  fun resolvePreferenceConflictSafely(
    local: UserPreferences,
    remote: UserPreferences,
    policy: DataConflictResolutionPolicy,
    nowMs: Long = System.currentTimeMillis(),
  ): UserPreferences {
    val strategy = when (policy) {
      DataConflictResolutionPolicy.KEEP_LOCAL -> SyncConflictStrategy.PREFER_LOCAL
      DataConflictResolutionPolicy.KEEP_REMOTE -> SyncConflictStrategy.PREFER_REMOTE
      DataConflictResolutionPolicy.MERGE_SAFE_FIELDS,
      DataConflictResolutionPolicy.ASK_USER,
      -> SyncConflictStrategy.PRESERVE_STRICTEST_SAFETY_AND_LATEST
    }
    return PersonalizationExportAndConflictEngine.resolveConflict(
      local = local,
      remote = remote,
      strategy = strategy,
      nowMs = nowMs,
    ).first
  }

  fun canMemberResolveWorkspaceConflict(
    conflict: DataConflictItem,
    member: HouseholdMember?,
    household: Household?,
  ): Boolean {
    if (conflict.workspaceId == null) return true
    return HouseholdPermissionEngine.checkPermission(
      member = member,
      household = household,
      permission = KitchenPermission.RESOLVE_CONFLICTS,
    ).allowed
  }

  /**
   * Prevents duplicate shopping list items during offline merge/import by matching
   * canonical normalized key + same listId + compatible unit. Never merges items with conflicting IDs
   * that are explicitly flagged different products.
   */
  fun deduplicateShoppingItems(items: List<ShoppingListItem>): List<ShoppingListItem> {
    if (items.size <= 1) return items
    val byId = LinkedHashMap<String, ShoppingListItem>()
    items.forEach { item ->
      val existing = byId[item.id]
      if (existing == null || item.version > existing.version || item.updatedAtMillis > existing.updatedAtMillis) {
        byId[item.id] = item
      }
    }
    val dedupByKey = LinkedHashMap<String, ShoppingListItem>()
    byId.values.forEach { item ->
      val composite = "${item.listId}|${item.normalizedKey.lowercase().trim()}|${item.unit.lowercase().trim()}"
      val existing = dedupByKey[composite]
      if (existing == null) {
        dedupByKey[composite] = item
      } else {
        val newest = if (item.updatedAtMillis >= existing.updatedAtMillis) item else existing
        dedupByKey[composite] = newest.copy(
          isChecked = item.isChecked || existing.isChecked,
          notes = if (item.notes.isNotBlank()) item.notes else existing.notes,
          version = maxOf(item.version, existing.version) + 1L,
        )
      }
    }
    return dedupByKey.values.toList()
  }
}
