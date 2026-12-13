package com.example.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderConfig
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.config.ProviderConfigStatus
import com.example.core.ai.config.ProviderObservabilityRecord
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.gateway.AiUsageSnapshot
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.database.InventoryItemEntity
import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag
import com.example.core.model.Household
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.InvitationStatus
import com.example.core.model.MeasurementSystem
import com.example.core.model.UserPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
  val preferences: UserPreferences = UserPreferences(),
  val inventoryItems: List<InventoryItemEntity> = emptyList(),
  val v2InventoryCount: Int = 0,
  val aiOperatingMode: AiOperatingMode = AiOperatingMode.UNCONFIGURED,
  val aiProviderConfigs: List<AiProviderConfig> = emptyList(),
  val aiObservability: Map<String, ProviderObservabilityRecord> = emptyMap(),
  val aiUsageSnapshot: AiUsageSnapshot = AiUsageSnapshot(),
  val activeHouseholds: List<Household> = emptyList(),
  val activeWorkspaceName: String = "Personal Kitchen",
  val isSharedWorkspace: Boolean = false,
  val pendingInvitesCount: Int = 0,
  val unreadNotificationsCount: Int = 0,
)

class ProfileViewModel(
  private val userPreferencesRepository: UserPreferencesRepository,
  private val aiGateway: AiGateway = ZestoryAiModule.createDefaultGateway(AiProviderRegistry()),
  private val inventoryRepository: InventoryRepository? = null,
  private val householdRepository: HouseholdRepository? = null,
) : ViewModel() {

  private val registry = aiGateway.registry
  private val v2ItemsFlow = inventoryRepository?.items ?: flowOf(emptyList())
  private val householdsFlow = householdRepository?.households ?: flowOf(emptyList())
  private val membersFlow = householdRepository?.allMembers ?: flowOf(emptyList())
  private val invitesFlow = householdRepository?.allInvitations ?: flowOf(emptyList())
  private val notifsFlow = householdRepository?.allNotifications ?: flowOf(emptyList())

  @Suppress("UNCHECKED_CAST")
  val uiState: StateFlow<ProfileUiState> = combine(
    userPreferencesRepository.preferences,
    combine(userPreferencesRepository.inventoryItems, v2ItemsFlow) { leg, v2 -> leg to v2 },
    registry.operatingMode,
    registry.providerConfigs,
    combine(
      registry.observability,
      aiGateway.usageMonitor.snapshot,
      combine(householdsFlow, membersFlow, invitesFlow, notifsFlow) { h, m, inv, n -> listOf(h, m, inv, n) },
    ) { obs, usage, hhList -> Triple(obs, usage, hhList) },
  ) { prefs, invPair, mode, configs, metrics ->
    val hhList = metrics.third[0] as List<Household>
    val memList = metrics.third[1] as List<com.example.core.model.HouseholdMember>
    val invList = metrics.third[2] as List<com.example.core.model.HouseholdInvitation>
    val notifList = metrics.third[3] as List<com.example.core.model.HouseholdNotificationItem>

    val activeMemHhIds = memList.filter {
      (it.userId == prefs.localUserId || it.isCurrentLocalUser) && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
    }.map { it.householdId }.toSet()
    val myHouseholds = hhList.filter { !it.isDeleted && it.id in activeMemHhIds }
    val activeHh = myHouseholds.firstOrNull { it.id == prefs.activeWorkspaceId }

    ProfileUiState(
      preferences = prefs,
      inventoryItems = invPair.first,
      v2InventoryCount = invPair.second.count { !it.isArchived },
      aiOperatingMode = mode,
      aiProviderConfigs = configs,
      aiObservability = metrics.first,
      aiUsageSnapshot = metrics.second,
      activeHouseholds = myHouseholds,
      activeWorkspaceName = activeHh?.name ?: "Personal Kitchen",
      isSharedWorkspace = activeHh != null,
      pendingInvitesCount = invList.count { it.status == InvitationStatus.PENDING },
      unreadNotificationsCount = notifList.count { !it.isRead },
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = ProfileUiState(),
  )

  fun statusForProvider(config: AiProviderConfig): ProviderConfigStatus =
    registry.statusForProvider(config)

  fun setAiOperatingMode(mode: AiOperatingMode) {
    registry.setOperatingMode(mode)
  }

  fun switchWorkspace(workspaceId: String?) {
    viewModelScope.launch { userPreferencesRepository.setActiveWorkspace(workspaceId) }
  }

  fun registerLocalAccount(name: String, email: String) {
    viewModelScope.launch { userPreferencesRepository.registerOptionalGuestAccount(name, email) }
  }

  fun updateName(name: String) {
    viewModelScope.launch { userPreferencesRepository.updatePreferredName(name) }
  }

  fun toggleAllergy(allergy: AllergyOption) {
    viewModelScope.launch { userPreferencesRepository.toggleAllergy(allergy) }
  }

  fun toggleStrictDietary(tag: DietaryTag) {
    viewModelScope.launch { userPreferencesRepository.toggleStrictDietary(tag) }
  }

  fun toggleMeasurementSystem() {
    val current = uiState.value.preferences
    val next = if (current.measurementSystem == MeasurementSystem.METRIC) {
      MeasurementSystem.IMPERIAL
    } else {
      MeasurementSystem.METRIC
    }
    viewModelScope.launch {
      userPreferencesRepository.updateRegionAndUnits(
        languageCode = current.languageCode,
        regionCode = current.regionCode,
        currency = current.currencySymbol,
        system = next,
      )
    }
  }

  fun togglePersonalization(enabled: Boolean) {
    viewModelScope.launch { userPreferencesRepository.togglePersonalization(enabled) }
  }

  fun addInventoryItem(name: String, storage: String, qty: String) {
    viewModelScope.launch { userPreferencesRepository.addInventoryItem(name, storage, qty) }
  }

  fun removeInventoryItem(id: String) {
    viewModelScope.launch { userPreferencesRepository.deleteInventoryItem(id) }
  }

  fun replayOnboarding(onDone: () -> Unit) {
    viewModelScope.launch {
      userPreferencesRepository.resetOnboarding()
      onDone()
    }
  }

  class Factory(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiGateway: AiGateway,
    private val inventoryRepository: InventoryRepository? = null,
    private val householdRepository: HouseholdRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ProfileViewModel(userPreferencesRepository, aiGateway, inventoryRepository, householdRepository) as T
  }
}
