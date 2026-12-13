package com.example.feature.household

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.gateway.AiGateway
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.household.HouseholdIntelligenceEngine
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.household.HouseholdSyncAndConflictEngine
import com.example.core.model.CollaborationConflict
import com.example.core.model.ConflictResolutionStrategy
import com.example.core.model.GuestMigrationPreview
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdInvitation
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdNotificationItem
import com.example.core.model.HouseholdNotificationPrefs
import com.example.core.model.HouseholdRole
import com.example.core.model.HouseholdSuggestion
import com.example.core.model.HouseholdSuggestionType
import com.example.core.model.InventoryItem
import com.example.core.model.InvitationChannel
import com.example.core.model.InvitationStatus
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.KitchenTaskType
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealSlotType
import com.example.core.model.ShoppingListGroup
import com.example.core.model.SyncOutboxOperation
import com.example.core.model.TaskPriority
import com.example.core.model.UserPreferences
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HouseholdWorkspaceTab(val label: String) {
  OVERVIEW("Overview"),
  MEMBERS("Members"),
  ACTIVITY("Activity"),
  TASKS("Tasks"),
  SMART_SYNC("Smart & Sync"),
}

data class HouseholdWorkspaceUiState(
  val activeTab: HouseholdWorkspaceTab = HouseholdWorkspaceTab.OVERVIEW,
  val preferences: UserPreferences = UserPreferences(),
  val joinedHouseholds: List<Household> = emptyList(),
  val selectedHousehold: Household? = null,
  val currentMember: HouseholdMember? = null,
  val effectivePermissions: Set<KitchenPermission> = emptySet(),
  val members: List<HouseholdMember> = emptyList(),
  val invitations: List<HouseholdInvitation> = emptyList(),
  val pendingIncomingInvitations: List<HouseholdInvitation> = emptyList(),
  val activityFeed: List<HouseholdActivityEntry> = emptyList(),
  val activityCategoryFilter: HouseholdActivityCategory? = null,
  val activityMemberFilterId: String? = null,
  val activityUnreadOnly: Boolean = false,
  val notifications: List<HouseholdNotificationItem> = emptyList(),
  val unreadNotificationsCount: Int = 0,
  val tasks: List<KitchenTask> = emptyList(),
  val conflicts: List<CollaborationConflict> = emptyList(),
  val outboxOperations: List<SyncOutboxOperation> = emptyList(),
  val suggestions: List<HouseholdSuggestion> = emptyList(),
  val combinedDietarySafetyNote: String = "No household dietary constraints shared yet.",
  val isBackendConfigured: Boolean = false,
  val backendStatusLabel: String = "Local Offline Mode",
  val sharedInventoryCount: Int = 0,
  val sharedShoppingListCount: Int = 0,
  val sharedMealPlanCount: Int = 0,
  val migrationPreview: GuestMigrationPreview? = null,
  val exportedJson: String? = null,
  val statusMessage: String? = null,
) {
  fun hasPermission(permission: KitchenPermission): Boolean = permission in effectivePermissions
}

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdViewModel(
  private val householdRepository: HouseholdRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val inventoryRepository: InventoryRepository,
  private val shoppingRepository: ShoppingRepository,
  private val planningRepository: PlanningRepository,
  private val aiGateway: AiGateway,
  private val isBackendConfigured: Boolean = false,
  private val backendStatusLabel: String = "Local Offline Mode (Cloud sync, email & push await backend setup)",
  initialTab: HouseholdWorkspaceTab = HouseholdWorkspaceTab.OVERVIEW,
) : ViewModel() {

  private val _activeTab = MutableStateFlow(initialTab)
  private val _selectedHouseholdId = MutableStateFlow<String?>(null)
  private val _activityCategoryFilter = MutableStateFlow<HouseholdActivityCategory?>(null)
  private val _activityMemberFilterId = MutableStateFlow<String?>(null)
  private val _activityUnreadOnly = MutableStateFlow(false)
  private val _dismissedSuggestionIds = MutableStateFlow<Set<String>>(emptySet())
  private val _migrationPreview = MutableStateFlow<GuestMigrationPreview?>(null)
  private val _exportedJson = MutableStateFlow<String?>(null)
  private val _statusMessage = MutableStateFlow<String?>(null)

  private val targetHouseholdIdFlow = combine(
    householdRepository.households,
    householdRepository.allMembers,
    userPreferencesRepository.preferences,
    _selectedHouseholdId,
  ) { households, members, prefs, manualSelectedId ->
    val activeMemberHhIds = members.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) &&
        it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.map { it.householdId }.toSet()
    val joined = households.filter { !it.isDeleted && it.id in activeMemberHhIds }
    when {
      manualSelectedId != null && joined.any { it.id == manualSelectedId } -> manualSelectedId
      prefs.activeWorkspaceId != null && joined.any { it.id == prefs.activeWorkspaceId } -> prefs.activeWorkspaceId
      else -> joined.firstOrNull()?.id
    }
  }

  private val selectedHhActivityFlow = targetHouseholdIdFlow.flatMapLatest { hhId ->
    if (hhId == null) flowOf(emptyList()) else householdRepository.observeActivity(hhId)
  }

  private val selectedHhConflictsFlow = targetHouseholdIdFlow.flatMapLatest { hhId ->
    if (hhId == null) flowOf(emptyList()) else householdRepository.observeConflicts(hhId)
  }

  private val selectedHhOutboxFlow = targetHouseholdIdFlow.flatMapLatest { hhId ->
    if (hhId == null) flowOf(emptyList()) else householdRepository.observeOutbox(hhId)
  }

  private val coreHhFlow = combine(
    householdRepository.households,
    householdRepository.allMembers,
    householdRepository.allInvitations,
    householdRepository.allNotifications,
    userPreferencesRepository.preferences,
  ) { h, m, inv, n, p -> listOf(h, m, inv, n, p) }

  private val hhDetailsFlow = combine(
    targetHouseholdIdFlow,
    selectedHhActivityFlow,
    selectedHhConflictsFlow,
    selectedHhOutboxFlow,
  ) { id, act, conf, out -> listOf(id, act, conf, out) }

  private val workspaceResourcesFlow = combine(
    inventoryRepository.items,
    shoppingRepository.shoppingLists,
    planningRepository.mealPlanEntries,
    planningRepository.kitchenTasks,
  ) { inv, shop, meals, tasks -> listOf(inv, shop, meals, tasks) }

  private val uiControlsFlow = combine(
    combine(_activeTab, _activityCategoryFilter, _activityMemberFilterId, _activityUnreadOnly) { t, c, m, u ->
      listOf(t, c, m, u)
    },
    combine(_dismissedSuggestionIds, _migrationPreview, _exportedJson, _statusMessage) { d, mp, ej, sm ->
      listOf(d, mp, ej, sm)
    },
  ) { a, b -> a + b }

  @Suppress("UNCHECKED_CAST")
  val uiState: StateFlow<HouseholdWorkspaceUiState> = combine(
    coreHhFlow,
    hhDetailsFlow,
    workspaceResourcesFlow,
    uiControlsFlow,
  ) { core, details, res, ctrl ->
    val allHouseholds = core[0] as List<Household>
    val allMembers = core[1] as List<HouseholdMember>
    val allInvitations = core[2] as List<HouseholdInvitation>
    val allNotifications = core[3] as List<HouseholdNotificationItem>
    val prefs = core[4] as UserPreferences

    val selectedHhId = details[0] as String?
    val rawActivity = details[1] as List<HouseholdActivityEntry>
    val conflicts = details[2] as List<CollaborationConflict>
    val outbox = details[3] as List<SyncOutboxOperation>

    val allInvItems = res[0] as List<InventoryItem>
    val allShopLists = res[1] as List<ShoppingListGroup>
    val allMeals = res[2] as List<MealPlanEntry>
    val allTasks = res[3] as List<KitchenTask>

    val tab = ctrl[0] as HouseholdWorkspaceTab
    val catFilter = ctrl[1] as HouseholdActivityCategory?
    val memberFilterId = ctrl[2] as String?
    val unreadOnly = ctrl[3] as Boolean
    val dismissedSugs = ctrl[4] as Set<String>
    val migrationPreview = ctrl[5] as GuestMigrationPreview?
    val exportedJson = ctrl[6] as String?
    val statusMsg = ctrl[7] as String?

    val myMemberHhIds = allMembers.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) &&
        it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.map { it.householdId }.toSet()
    val joinedHouseholds = allHouseholds.filter { !it.isDeleted && it.id in myMemberHhIds }
    val selectedHh = joinedHouseholds.firstOrNull { it.id == selectedHhId }
    val hhMembers = if (selectedHh != null) {
      allMembers.filter { it.householdId == selectedHh.id }
    } else emptyList()
    val activeMembers = hhMembers.filter { it.membershipStatus == HouseholdMembershipStatus.ACTIVE }
    val currentMember = activeMembers.firstOrNull {
      it.userId == prefs.localUserId || it.isCurrentLocalUser
    }
    val effectivePermissions = HouseholdPermissionEngine.effectivePermissions(currentMember, selectedHh)

    val hhInvitations = if (selectedHh != null) {
      allInvitations.filter { it.householdId == selectedHh.id }
    } else emptyList()

    val pendingIncoming = allInvitations.filter { inv ->
      inv.status == InvitationStatus.PENDING &&
        inv.householdId !in myMemberHhIds &&
        inv.expiresAtMillis > System.currentTimeMillis()
    }

    val filteredActivity = rawActivity.filter { entry ->
      !entry.isPrivate &&
        (catFilter == null || entry.category == catFilter) &&
        (memberFilterId == null || entry.actorMemberId == memberFilterId) &&
        (!unreadOnly || !entry.isRead)
    }

    val hhNotifications = if (selectedHh != null) {
      allNotifications.filter { it.householdId == selectedHh.id }
    } else allNotifications

    val hhTasks = if (selectedHh != null) {
      allTasks.filter { it.workspaceId == selectedHh.id }
    } else emptyList()

    val sharedInv = if (selectedHh != null) {
      allInvItems.filter { it.workspaceId == selectedHh.id && !it.isArchived }
    } else emptyList()
    val sharedShop = if (selectedHh != null) {
      allShopLists.filter { it.workspaceId == selectedHh.id && !it.isArchived }
    } else emptyList()
    val sharedMeals = if (selectedHh != null) {
      allMeals.filter { it.workspaceId == selectedHh.id && !it.isPrivatePersonal }
    } else emptyList()

    val suggestions = if (selectedHh != null) {
      HouseholdIntelligenceEngine.buildSuggestions(
        household = selectedHh,
        members = activeMembers,
        sharedInventory = sharedInv,
        sharedShoppingItems = emptyList(),
        sharedMealPlans = sharedMeals,
        recentActivity = rawActivity,
        aiGateway = aiGateway,
      ).filterNot { it.id in dismissedSugs }
    } else emptyList()

    val safetyProfile = if (selectedHh != null) {
      HouseholdIntelligenceEngine.combineSafeDietaryConstraints(selectedHh, activeMembers)
    } else null
    val safetyNote = when {
      safetyProfile == null -> "Join or create a household to view shared allergy protection."
      safetyProfile.contributingMemberCount == 0 -> "No members have opted in to sharing dietary constraints."
      else -> buildString {
        append("${safetyProfile.contributingMemberCount} member(s) opted in")
        if (safetyProfile.allergies.isNotEmpty()) {
          append(" • Allergies: ${safetyProfile.allergies.joinToString { it.label }}")
        }
        if (safetyProfile.strictDiets.isNotEmpty()) {
          append(" • Diets: ${safetyProfile.strictDiets.joinToString { it.label }}")
        }
      }
    }

    HouseholdWorkspaceUiState(
      activeTab = tab,
      preferences = prefs,
      joinedHouseholds = joinedHouseholds,
      selectedHousehold = selectedHh,
      currentMember = currentMember,
      effectivePermissions = effectivePermissions,
      members = hhMembers,
      invitations = hhInvitations,
      pendingIncomingInvitations = pendingIncoming,
      activityFeed = filteredActivity,
      activityCategoryFilter = catFilter,
      activityMemberFilterId = memberFilterId,
      activityUnreadOnly = unreadOnly,
      notifications = hhNotifications,
      unreadNotificationsCount = hhNotifications.count { !it.isRead },
      tasks = hhTasks,
      conflicts = conflicts,
      outboxOperations = outbox,
      suggestions = suggestions,
      combinedDietarySafetyNote = safetyNote,
      isBackendConfigured = isBackendConfigured,
      backendStatusLabel = backendStatusLabel,
      sharedInventoryCount = sharedInv.size,
      sharedShoppingListCount = sharedShop.size,
      sharedMealPlanCount = sharedMeals.size,
      migrationPreview = migrationPreview,
      exportedJson = exportedJson,
      statusMessage = statusMsg,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = HouseholdWorkspaceUiState(),
  )

  fun selectTab(tab: HouseholdWorkspaceTab) {
    _activeTab.value = tab
  }

  fun selectHousehold(householdId: String) {
    _selectedHouseholdId.value = householdId
  }

  fun switchActiveWorkspace(workspaceId: String?) {
    viewModelScope.launch {
      userPreferencesRepository.setActiveWorkspace(workspaceId)
      if (workspaceId != null) _selectedHouseholdId.value = workspaceId
      _statusMessage.value = if (workspaceId == null) {
        "Switched to Personal Kitchen workspace."
      } else {
        val hh = uiState.value.joinedHouseholds.firstOrNull { it.id == workspaceId }
        "Active workspace set to ${hh?.name ?: "Household"}."
      }
    }
  }

  fun createHousehold(
    name: String,
    description: String,
    avatarEmoji: String,
    defaultServings: Int,
    shareDietarySafely: Boolean,
  ) {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val outcome = householdRepository.createHousehold(
        name = name,
        description = description,
        avatarEmoji = avatarEmoji,
        defaultServings = defaultServings,
        userPrefs = prefs,
        shareCurrentDietarySafely = shareDietarySafely,
      )
      outcome.data?.let { created ->
        _selectedHouseholdId.value = created.id
        userPreferencesRepository.setActiveWorkspace(created.id)
      }
      _statusMessage.value = outcome.message
    }
  }

  fun joinByInviteCode(codeOrLink: String) {
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val outcome = householdRepository.acceptInvitationByCode(codeOrLink, prefs)
      outcome.data?.let { member ->
        _selectedHouseholdId.value = member.householdId
        userPreferencesRepository.setActiveWorkspace(member.householdId)
      }
      _statusMessage.value = outcome.message
    }
  }

  fun declineInvitation(invitationId: String) {
    viewModelScope.launch {
      val outcome = householdRepository.declineInvitation(invitationId)
      _statusMessage.value = outcome.message
    }
  }

  fun updateHouseholdSettings(
    name: String,
    description: String,
    avatarEmoji: String,
    defaultServings: Int,
    shareAllergiesSafely: Boolean,
    allowMemberInvites: Boolean,
    requirePurchaseApproval: Boolean,
  ) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.updateHouseholdSettings(
        householdId = hh.id,
        actorUserId = prefs.localUserId,
        name = name,
        description = description,
        avatarEmoji = avatarEmoji,
        profileImageUri = hh.profileImageUri,
        defaultServings = defaultServings,
        shareMemberAllergiesSafely = shareAllergiesSafely,
        allowMemberInvites = allowMemberInvites,
        requirePurchaseApproval = requirePurchaseApproval,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun createInvitation(
    targetEmail: String?,
    role: HouseholdRole,
    channel: InvitationChannel,
    expiresDays: Int = 7,
  ) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.createInvitation(
        householdId = hh.id,
        actorUserId = prefs.localUserId,
        targetEmail = targetEmail,
        assignedRole = role,
        channel = channel,
        expiresInDays = expiresDays,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun revokeOrCancelInvitation(invitationId: String, revoke: Boolean) {
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.revokeOrCancelInvitation(invitationId, prefs.localUserId, revoke)
      _statusMessage.value = outcome.message
    }
  }

  fun renewInvitation(invitationId: String) {
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.renewInvitation(invitationId, prefs.localUserId)
      _statusMessage.value = outcome.message
    }
  }

  fun addLocalMemberPreview(displayName: String, role: HouseholdRole, email: String?) {
    val hh = uiState.value.selectedHousehold ?: return
    viewModelScope.launch {
      val outcome = householdRepository.addSimulatedOrInvitedMemberLocally(
        householdId = hh.id,
        displayName = displayName,
        role = role,
        email = email,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun updateMemberRoleAndOverrides(
    targetMemberId: String,
    role: HouseholdRole,
    granted: Set<KitchenPermission>,
    revoked: Set<KitchenPermission>,
  ) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.updateMemberRoleAndPermissions(
        householdId = hh.id,
        actorUserId = prefs.localUserId,
        targetMemberId = targetMemberId,
        newRole = role,
        grantedPermissions = granted,
        revokedPermissions = revoked,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun removeMember(targetMemberId: String) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.removeMember(hh.id, prefs.localUserId, targetMemberId)
      _statusMessage.value = outcome.message
    }
  }

  fun updateMyDietarySharing(share: Boolean) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.updateMyDietarySharingInHousehold(
        householdId = hh.id,
        localUserId = prefs.localUserId,
        shareDietaryPreferences = share,
        allergies = prefs.allergies,
        strictDiets = prefs.strictDietaryTags,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun leaveSelectedHousehold() {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.leaveHousehold(hh.id, prefs.localUserId)
      if (outcome.success && prefs.activeWorkspaceId == hh.id) {
        userPreferencesRepository.setActiveWorkspace(null)
      }
      _statusMessage.value = outcome.message
    }
  }

  fun transferOwnership(newOwnerMemberId: String) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.transferOwnership(hh.id, prefs.localUserId, newOwnerMemberId)
      _statusMessage.value = outcome.message
    }
  }

  fun deleteSelectedHousehold(typedName: String) {
    val hh = uiState.value.selectedHousehold ?: return
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.deleteHouseholdWithOwnerConfirmation(
        householdId = hh.id,
        actorUserId = prefs.localUserId,
        typedConfirmationName = typedName,
      )
      if (outcome.success && prefs.activeWorkspaceId == hh.id) {
        userPreferencesRepository.setActiveWorkspace(null)
      }
      _statusMessage.value = outcome.message
    }
  }

  // --- Activity & Notifications ---

  fun setActivityCategoryFilter(category: HouseholdActivityCategory?) {
    _activityCategoryFilter.value = if (_activityCategoryFilter.value == category) null else category
  }

  fun setActivityMemberFilter(memberId: String?) {
    _activityMemberFilterId.value = if (_activityMemberFilterId.value == memberId) null else memberId
  }

  fun toggleActivityUnreadOnly() {
    _activityUnreadOnly.value = !_activityUnreadOnly.value
  }

  fun markActivityRead(entryId: String) {
    viewModelScope.launch { householdRepository.markActivityRead(entryId) }
  }

  fun markAllActivityRead() {
    val hh = uiState.value.selectedHousehold ?: return
    viewModelScope.launch { householdRepository.markAllActivityRead(hh.id) }
  }

  fun markNotificationRead(id: String) {
    viewModelScope.launch { householdRepository.markNotificationRead(id) }
  }

  fun updateNotificationPrefs(transform: (HouseholdNotificationPrefs) -> HouseholdNotificationPrefs) {
    viewModelScope.launch {
      userPreferencesRepository.updateHouseholdNotificationPrefs(transform)
      _statusMessage.value = "Updated household notification preferences."
    }
  }

  // --- Responsibilities / Tasks ---

  fun createAndAssignTask(
    title: String,
    type: KitchenTaskType,
    priority: TaskPriority,
    dateKey: String,
    memberId: String?,
    memberName: String?,
    requiresVerification: Boolean,
  ) {
    val hh = uiState.value.selectedHousehold ?: return
    val state = uiState.value
    if (title.isBlank()) return
    if (memberId != null && !state.hasPermission(KitchenPermission.ASSIGN_TASKS)) {
      _statusMessage.value = "Assigning tasks requires Administrator or Owner permission."
      return
    }
    viewModelScope.launch {
      planningRepository.addOrUpdateTask(
        KitchenTask(
          id = "task_${UUID.randomUUID().toString().take(8)}",
          title = title.trim(),
          type = type,
          priority = priority,
          localDateKey = dateKey,
          dueAtMillis = LocalDateHelper.startOfDayMillis(dateKey),
          assignedMemberId = memberId,
          assignedMemberName = memberName,
          assignedByMemberId = if (memberId != null) state.currentMember?.id else null,
          workspaceId = hh.id,
          requiresVerification = requiresVerification,
        ),
      )
      _statusMessage.value = "Added household task '$title'."
    }
  }

  fun assignTask(taskId: String, memberId: String?, memberName: String?) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = planningRepository.assignOrReassignTask(
        taskId = taskId,
        targetMemberId = memberId,
        targetMemberName = memberName,
        actorUserId = state.preferences.localUserId,
        actorMemberId = state.currentMember?.id,
        actorName = state.currentMember?.displayName ?: state.preferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun acceptTask(taskId: String) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = planningRepository.acceptAssignedTask(
        taskId = taskId,
        actorMemberId = state.currentMember?.id ?: state.preferences.localUserId,
        actorName = state.currentMember?.displayName ?: state.preferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  fun toggleTaskCompleted(taskId: String) {
    val state = uiState.value
    viewModelScope.launch {
      planningRepository.toggleTaskCompleted(
        taskId = taskId,
        actorName = state.currentMember?.displayName ?: state.preferences.preferredName,
      )
    }
  }

  fun verifyTask(taskId: String) {
    val state = uiState.value
    viewModelScope.launch {
      val outcome = planningRepository.verifyCompletedTask(
        taskId = taskId,
        actorUserId = state.preferences.localUserId,
        verifierName = state.currentMember?.displayName ?: state.preferences.preferredName,
      )
      _statusMessage.value = outcome.message
    }
  }

  // --- Conflicts, Outbox, Migration, Export & Suggestions ---

  fun resolveConflict(conflictId: String, strategy: ConflictResolutionStrategy) {
    val prefs = uiState.value.preferences
    viewModelScope.launch {
      val outcome = householdRepository.resolveConflict(conflictId, prefs.localUserId, strategy)
      _statusMessage.value = outcome.message
    }
  }

  fun retryOutbox() {
    val hh = uiState.value.selectedHousehold ?: return
    viewModelScope.launch {
      val res = householdRepository.retryPendingOutbox(hh.id)
      _statusMessage.value = res.message
    }
  }

  fun openMigrationPreview() {
    val hh = uiState.value.selectedHousehold ?: return
    viewModelScope.launch {
      _migrationPreview.value = householdRepository.buildGuestMigrationPreview(hh.id)
    }
  }

  fun toggleMigrationCandidate(candidateId: String) {
    val cur = _migrationPreview.value ?: return
    _migrationPreview.value = cur.copy(
      candidates = cur.candidates.map { c ->
        if (c.id == candidateId) c.copy(isSelected = !c.isSelected) else c
      },
    )
  }

  fun executeMigration() {
    val preview = _migrationPreview.value ?: return
    val prefs = uiState.value.preferences
    val selectedIds = preview.candidates.filter { it.isSelected }.map { it.id }.toSet()
    viewModelScope.launch {
      val res = householdRepository.executeGuestMigration(
        targetHouseholdId = preview.targetHouseholdId,
        actorUserId = prefs.localUserId,
        selectedCandidateIds = selectedIds,
      )
      if (res.succeeded) {
        _migrationPreview.value = null
      }
      _statusMessage.value = res.message
    }
  }

  fun dismissMigrationPreview() {
    _migrationPreview.value = null
  }

  fun exportHouseholdJson() {
    val state = uiState.value
    val hh = state.selectedHousehold ?: return
    if (!state.hasPermission(KitchenPermission.EXPORT_DATA)) {
      _statusMessage.value = "Exporting household data requires Administrator or Owner permission."
      return
    }
    viewModelScope.launch {
      val inv = inventoryRepository.items.first()
      val shop = shoppingRepository.shoppingLists.first()
      val meals = planningRepository.mealPlanEntries.first()
      _exportedJson.value = HouseholdSyncAndConflictEngine.exportHouseholdJson(
        household = hh,
        members = state.members,
        inventoryItems = inv,
        shoppingLists = shop,
        mealPlans = meals,
        tasks = state.tasks,
        activity = state.activityFeed,
      )
    }
  }

  fun dismissExportedJson() {
    _exportedJson.value = null
  }

  fun approveSuggestion(suggestion: HouseholdSuggestion) {
    val state = uiState.value
    val hh = state.selectedHousehold ?: return
    viewModelScope.launch {
      when (suggestion.type) {
        HouseholdSuggestionType.SHARED_INVENTORY_MEAL -> {
          val recipeId = suggestion.relatedRecipeId
          planningRepository.scheduleMeal(
            dateKey = LocalDateHelper.todayKey(),
            slotType = MealSlotType.DINNER,
            recipe = null,
            customMealTitle = suggestion.title.substringAfter(": ").ifBlank { suggestion.title },
            servings = hh.defaultServings,
            notes = "Approved from Household Smart Insight ($recipeId)",
            workspaceId = hh.id,
            actorUserId = state.preferences.localUserId,
            actorName = state.currentMember?.displayName ?: state.preferences.preferredName,
          )
          _statusMessage.value = "Added '${suggestion.title}' to ${hh.name}'s meal plan."
        }
        HouseholdSuggestionType.INVENTORY_INCONSISTENCY -> {
          planningRepository.addOrUpdateTask(
            KitchenTask(
              id = "task_${UUID.randomUUID().toString().take(8)}",
              title = "Verify shared stock: ${suggestion.title}",
              type = KitchenTaskType.INVENTORY_REVIEW,
              priority = TaskPriority.MEDIUM,
              localDateKey = LocalDateHelper.todayKey(),
              workspaceId = hh.id,
              relatedInventoryItemId = suggestion.relatedItemId,
            ),
          )
          _statusMessage.value = "Created shared inventory verification task."
        }
        HouseholdSuggestionType.FOOD_WASTE_REDUCTION -> {
          planningRepository.addOrUpdateTask(
            KitchenTask(
              id = "task_${UUID.randomUUID().toString().take(8)}",
              title = "Use expiring shared stock",
              notes = suggestion.explanation,
              type = KitchenTaskType.EXPIRY_FOLLOWUP,
              priority = TaskPriority.HIGH,
              localDateKey = LocalDateHelper.todayKey(),
              workspaceId = hh.id,
              relatedInventoryItemId = suggestion.relatedItemId,
            ),
          )
          _statusMessage.value = "Created priority Use-First kitchen task."
        }
        else -> {
          _activeTab.value = HouseholdWorkspaceTab.TASKS
          _statusMessage.value = "Opened Household Tasks to review action."
        }
      }
      _dismissedSuggestionIds.value = _dismissedSuggestionIds.value + suggestion.id
    }
  }

  fun dismissSuggestion(id: String) {
    _dismissedSuggestionIds.value = _dismissedSuggestionIds.value + id
  }

  fun dismissStatus() {
    _statusMessage.value = null
  }

  class Factory(
    private val householdRepository: HouseholdRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val inventoryRepository: InventoryRepository,
    private val shoppingRepository: ShoppingRepository,
    private val planningRepository: PlanningRepository,
    private val aiGateway: AiGateway,
    private val isBackendConfigured: Boolean = false,
    private val backendStatusLabel: String = "Local Offline Mode",
    private val initialTab: HouseholdWorkspaceTab = HouseholdWorkspaceTab.OVERVIEW,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      HouseholdViewModel(
        householdRepository = householdRepository,
        userPreferencesRepository = userPreferencesRepository,
        inventoryRepository = inventoryRepository,
        shoppingRepository = shoppingRepository,
        planningRepository = planningRepository,
        aiGateway = aiGateway,
        isBackendConfigured = isBackendConfigured,
        backendStatusLabel = backendStatusLabel,
        initialTab = initialTab,
      ) as T
  }
}
