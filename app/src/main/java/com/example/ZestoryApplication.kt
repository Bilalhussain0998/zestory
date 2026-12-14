package com.example

import android.app.Application
import androidx.room.Room
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.gateway.ZestoryAiModule
import com.example.core.ai.providers.BackendGatewayClientFactory
import com.example.core.backend.AdaptiveHouseholdCollaborationBackend
import com.example.core.backend.AdaptiveInventorySyncProvider
import com.example.core.backend.BackendHttpClientFactory
import com.example.core.backend.HttpAuthBackendProvider
import com.example.core.backend.HttpCloudBackupBackendProvider
import com.example.core.backend.HttpCloudSyncBackendProvider
import com.example.core.common.DeviceCapabilityMonitor
import com.example.core.data.DashboardRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ScannerSessionRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.database.PreferencesStore
import com.example.core.database.ZestoryDatabase
import com.example.core.household.HouseholdCollaborationBackend
import com.example.core.inventory.InventorySyncProvider
import com.example.core.inventory.MultiSourceInventoryAdapters
import com.example.core.network.FoodVisionProvider
import com.example.core.network.HttpFoodVisionProvider
import com.example.core.network.HttpRecipeIntelligenceProvider
import com.example.core.network.RecipeIntelligenceProvider
import com.example.core.planning.KitchenWorkflowCoordinator
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class ZestoryAppContainer(application: Application) {
  private val containerExceptionHandler = CoroutineExceptionHandler { _, _ -> }
  private val containerIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + containerExceptionHandler)
  val deviceCapabilityMonitor: DeviceCapabilityMonitor by lazy {
    DeviceCapabilityMonitor(application)
  }
  val database: ZestoryDatabase by lazy {
    Room.databaseBuilder(
      application,
      ZestoryDatabase::class.java,
      "zestory_local.db",
    )
      .addMigrations(
        ZestoryDatabase.MIGRATION_1_2,
        ZestoryDatabase.MIGRATION_2_3,
        ZestoryDatabase.MIGRATION_3_4,
        ZestoryDatabase.MIGRATION_4_5,
        ZestoryDatabase.MIGRATION_5_6,
        ZestoryDatabase.MIGRATION_6_7,
        ZestoryDatabase.MIGRATION_7_8,
        ZestoryDatabase.MIGRATION_8_9,
        ZestoryDatabase.MIGRATION_9_10,
        ZestoryDatabase.MIGRATION_10_11,
        ZestoryDatabase.MIGRATION_11_12,
        ZestoryDatabase.MIGRATION_12_13,
        ZestoryDatabase.MIGRATION_13_14,
        ZestoryDatabase.MIGRATION_14_15,
      )
      .fallbackToDestructiveMigrationOnDowngrade(true)
      .build()
  }

  val discoveryRepository: com.example.core.data.DiscoveryRepository by lazy {
    com.example.core.data.DiscoveryRepository(discoveryDao = database.discoveryDao())
  }

  val dashboardRepository: DashboardRepository by lazy {
    DashboardRepository(dashboardDao = database.dashboardDao())
  }

  val personalizationRepository: com.example.core.data.PersonalizationRepository by lazy {
    com.example.core.data.PersonalizationRepository(dao = database.personalizationDao())
  }

  val preferencesStore: PreferencesStore by lazy {
    PreferencesStore(application)
  }

  val aiProviderRegistry: AiProviderRegistry by lazy {
    AiProviderRegistry()
  }

  @Volatile
  private var latestGovernancePrefs: com.example.core.model.DataGovernancePreferences =
    com.example.core.model.DataGovernancePreferences(aiCloudProcessingConsent = true)

  private val currentAccessTokenProvider: () -> String? = {
    runCatching {
      runBlocking(Dispatchers.IO) { dataManagementRepository.getActiveAccessToken() }
    }.getOrNull()
  }

  private val refreshAccessTokenHandler: () -> String? = {
    runCatching {
      runBlocking(Dispatchers.IO) { dataManagementRepository.refreshActiveSessionAndGetToken() }
    }.getOrNull()
  }

  val aiGateway: AiGateway by lazy {
    ZestoryAiModule.createDefaultGateway(
      registry = aiProviderRegistry,
      accessTokenProvider = currentAccessTokenProvider,
      onRefreshToken = refreshAccessTokenHandler,
    ).also { gw ->
      gw.attachPrivacyGate { capability ->
        val gov = latestGovernancePrefs
        when {
          !gov.aiCloudProcessingConsent -> com.example.core.ai.validation.AiFailure.ProviderUnavailable(
            "Optional Cloud AI Processing is turned off in Consent Management. Local deterministic intelligence remains active.",
          )
          (capability == com.example.core.ai.config.AiCapability.FOOD_RECOGNITION ||
            capability == com.example.core.ai.config.AiCapability.FRESHNESS_UNDERSTANDING) &&
            !gov.cameraVisionProcessingConsent -> com.example.core.ai.validation.AiFailure.ProviderUnavailable(
            "Camera & Image Processing consent is disabled. Enable it in Consent Management or use manual entry.",
          )
          else -> null
        }
      }
    }
  }

  val recipeRepository: RecipeRepository by lazy {
    RecipeRepository(
      savedRecipeDao = database.savedRecipeDao(),
      recentlyViewedDao = database.recentlyViewedDao(),
    )
  }

  val culinaryStudioRepository: com.example.core.data.CulinaryStudioRepository by lazy {
    com.example.core.data.CulinaryStudioRepository(
      dao = database.culinaryStudioDao(),
      recipeRepository = recipeRepository,
    )
  }

  val householdCollaborationBackend: HouseholdCollaborationBackend by lazy {
    AdaptiveHouseholdCollaborationBackend(
      accessTokenProvider = currentAccessTokenProvider,
      serviceProvider = {
        BackendHttpClientFactory.createServiceOrNull(
          accessTokenProvider = currentAccessTokenProvider,
          onRefreshToken = refreshAccessTokenHandler,
        )
      },
    )
  }

  val householdRepository: HouseholdRepository by lazy {
    HouseholdRepository(
      householdDao = database.householdDao(),
      inventoryV2Dao = database.inventoryV2Dao(),
      shoppingDao = database.shoppingDao(),
      planningDao = database.planningDao(),
      savedRecipeDao = database.savedRecipeDao(),
      backend = householdCollaborationBackend,
    )
  }

  val inventoryRepository: InventoryRepository by lazy {
    InventoryRepository(
      dao = database.inventoryV2Dao(),
      householdRepository = householdRepository,
    )
  }

  val foodSafetyRepository: com.example.core.data.FoodSafetyRepository by lazy {
    com.example.core.data.FoodSafetyRepository(
      foodSafetyDao = database.foodSafetyDao(),
      inventoryRepository = inventoryRepository,
      householdRepository = householdRepository,
    )
  }

  val multiSourceInventoryAdapters: MultiSourceInventoryAdapters by lazy {
    MultiSourceInventoryAdapters(aiGateway = aiGateway)
  }

  val inventorySyncProvider: InventorySyncProvider by lazy {
    AdaptiveInventorySyncProvider()
  }

  val scannerSessionRepository: ScannerSessionRepository by lazy {
    ScannerSessionRepository(scannerSessionDao = database.scannerSessionDao())
  }

  val shoppingRepository: ShoppingRepository by lazy {
    ShoppingRepository(
      shoppingDao = database.shoppingDao(),
      householdRepository = householdRepository,
    )
  }

  val planningRepository: PlanningRepository by lazy {
    PlanningRepository(
      planningDao = database.planningDao(),
      householdRepository = householdRepository,
    )
  }

  val kitchenWorkflowCoordinator: KitchenWorkflowCoordinator by lazy {
    KitchenWorkflowCoordinator(
      planningRepository = planningRepository,
      shoppingRepository = shoppingRepository,
      inventoryRepository = inventoryRepository,
      recipeRepository = recipeRepository,
    )
  }

  val userPreferencesRepository: UserPreferencesRepository by lazy {
    UserPreferencesRepository(
      preferencesStore = preferencesStore,
      inventoryDao = database.inventoryDao(),
    )
  }

  val cookingSessionRepository: com.example.core.data.CookingSessionRepository by lazy {
    com.example.core.data.CookingSessionRepository(
      cookingDao = database.cookingDao(),
      inventoryRepository = inventoryRepository,
      foodSafetyRepository = foodSafetyRepository,
      planningRepository = planningRepository,
      householdRepository = householdRepository,
      personalizationRepository = personalizationRepository,
      culinaryStudioRepository = culinaryStudioRepository,
    )
  }

  val cookingTimerController: com.example.core.cooking.CookingTimerController by lazy {
    com.example.core.cooking.CookingTimerController(appContext = application).also { ctrl ->
      ctrl.attachPersistenceListener { updatedTimers ->
        val grouped = updatedTimers.groupBy { it.sessionId }
        containerIoScope.launch {
          grouped.forEach { (sid, list) ->
            runCatching { cookingSessionRepository.saveSessionTimers(sid, list) }
          }
        }
      }
    }
  }

  val foodVisionProvider: FoodVisionProvider by lazy {
    HttpFoodVisionProvider {
      BackendGatewayClientFactory(
        accessTokenProvider = currentAccessTokenProvider,
        onRefreshToken = refreshAccessTokenHandler,
      ).createOrNull()
    }
  }

  val recipeIntelligenceProvider: RecipeIntelligenceProvider by lazy {
    HttpRecipeIntelligenceProvider {
      BackendGatewayClientFactory(
        accessTokenProvider = currentAccessTokenProvider,
        onRefreshToken = refreshAccessTokenHandler,
      ).createOrNull()
    }
  }

  val secureCredentialVault: com.example.core.security.SecureCredentialVault by lazy {
    com.example.core.security.AndroidKeystoreCredentialVault(application)
  }

  val authBackendProvider: com.example.core.backend.AuthBackendProvider by lazy {
    HttpAuthBackendProvider {
      BackendHttpClientFactory.createServiceOrNull(accessTokenProvider = currentAccessTokenProvider)
    }
  }

  val cloudSyncBackendProvider: com.example.core.backend.CloudSyncBackendProvider by lazy {
    HttpCloudSyncBackendProvider {
      BackendHttpClientFactory.createServiceOrNull(
        accessTokenProvider = currentAccessTokenProvider,
        onRefreshToken = refreshAccessTokenHandler,
      )
    }
  }

  val cloudBackupBackendProvider: com.example.core.backend.CloudBackupBackendProvider by lazy {
    HttpCloudBackupBackendProvider {
      BackendHttpClientFactory.createServiceOrNull(
        accessTokenProvider = currentAccessTokenProvider,
        onRefreshToken = refreshAccessTokenHandler,
      )
    }
  }

  val securityAuditRepository: com.example.core.data.SecurityAuditRepository by lazy {
    com.example.core.data.SecurityAuditRepository(
      context = application,
      database = database,
      preferencesStore = preferencesStore,
      credentialVault = secureCredentialVault,
    )
  }

  val cloudSyncCoordinator: com.example.core.sync.CloudSyncCoordinator by lazy {
    com.example.core.sync.CloudSyncCoordinator(
      context = application,
      dataManagementDao = database.dataManagementDao(),
      householdDao = database.householdDao(),
      preferencesStore = preferencesStore,
      syncBackend = cloudSyncBackendProvider,
      credentialVault = secureCredentialVault,
      securityAuditRepository = securityAuditRepository,
    )
  }

  val databaseIntegrityManager: com.example.core.data.DatabaseIntegrityManager by lazy {
    com.example.core.data.DatabaseIntegrityManager(database = database)
  }

  val guestToAccountMigrationManager: com.example.core.data.GuestToAccountMigrationManager by lazy {
    com.example.core.data.GuestToAccountMigrationManager(
      database = database,
      preferencesStore = preferencesStore,
      syncCoordinator = cloudSyncCoordinator,
    )
  }

  val backupAndRestoreManager: com.example.core.backup.BackupAndRestoreManager by lazy {
    com.example.core.backup.BackupAndRestoreManager(
      context = application,
      database = database,
      preferencesStore = preferencesStore,
    )
  }

  val dataExportImportManager: com.example.core.backup.DataExportImportManager by lazy {
    com.example.core.backup.DataExportImportManager(
      context = application,
      database = database,
      preferencesStore = preferencesStore,
    )
  }

  val dataManagementRepository: com.example.core.data.DataManagementRepository by lazy {
    com.example.core.data.DataManagementRepository(
      database = database,
      preferencesStore = preferencesStore,
      householdRepository = householdRepository,
      syncCoordinator = cloudSyncCoordinator,
      integrityManager = databaseIntegrityManager,
      migrationManager = guestToAccountMigrationManager,
      backupManager = backupAndRestoreManager,
      exportImportManager = dataExportImportManager,
      credentialVault = secureCredentialVault,
      authBackend = authBackendProvider,
      cloudSyncBackend = cloudSyncBackendProvider,
      cloudBackupBackend = cloudBackupBackendProvider,
      securityAuditRepository = securityAuditRepository,
    )
  }

  val googleAuthController: com.example.core.firebase.GoogleAuthController by lazy {
    com.example.core.firebase.GoogleAuthController(appContext = application)
  }

  val firestoreKitchenRepository: com.example.core.firebase.FirestoreKitchenRepository by lazy {
    com.example.core.firebase.FirestoreKitchenRepository(appContext = application)
  }

  val commandCenterRepository: com.example.core.data.CommandCenterRepository by lazy {
    com.example.core.data.CommandCenterRepository(dao = database.commandCenterDao())
  }

  val workflowOrchestrationEngine: com.example.core.intelligence.WorkflowOrchestrationEngine by lazy {
    com.example.core.intelligence.WorkflowOrchestrationEngine(
      commandCenterRepository = commandCenterRepository,
      inventoryRepository = inventoryRepository,
      shoppingRepository = shoppingRepository,
      planningRepository = planningRepository,
      recipeRepository = recipeRepository,
      householdRepository = householdRepository,
      userPreferencesRepository = userPreferencesRepository,
      kitchenWorkflowCoordinator = kitchenWorkflowCoordinator,
      securityAuditRepository = securityAuditRepository,
    )
  }

  val adConfigProvider: com.example.core.ads.AdMobConfigProvider by lazy {
    com.example.core.ads.AdMobConfigProvider(context = application)
  }

  val adConsentManager: com.example.core.ads.AdConsentManager by lazy {
    com.example.core.ads.AdConsentManager(context = application)
  }

  val adAnalyticsTracker: com.example.core.ads.AdAnalyticsTracker by lazy {
    com.example.core.ads.AdAnalyticsTracker()
  }

  val adFrequencyPolicyEngine: com.example.core.ads.AdFrequencyPolicyEngine by lazy {
    com.example.core.ads.AdFrequencyPolicyEngine(
      networkChecker = com.example.core.ads.AndroidNetworkAvailabilityChecker(application),
    )
  }

  val adSdkInitializer: com.example.core.ads.AdSdkInitializer by lazy {
    com.example.core.ads.AdSdkInitializer()
  }

  val nativeAdManager: com.example.core.ads.NativeAdManager by lazy {
    com.example.core.ads.NativeAdManager(
      appContext = application,
      configProvider = adConfigProvider,
      consentManager = adConsentManager,
      sdkInitializer = adSdkInitializer,
      frequencyPolicy = adFrequencyPolicyEngine,
      analyticsTracker = adAnalyticsTracker,
    )
  }

  val adRemoteConfigSyncCoordinator: com.example.core.ads.AdRemoteConfigSyncCoordinator by lazy {
    com.example.core.ads.AdRemoteConfigSyncCoordinator(
      configProvider = adConfigProvider,
      serviceProvider = {
        BackendHttpClientFactory.createServiceOrNull(
          accessTokenProvider = currentAccessTokenProvider,
          onRefreshToken = refreshAccessTokenHandler,
        )
      },
    )
  }

  val visualizationCapabilityDetector: com.example.core.visualization.VisualizationCapabilityDetector by lazy {
    com.example.core.visualization.AndroidVisualizationCapabilityDetector(
      context = application,
      deviceCapabilityMonitor = deviceCapabilityMonitor,
    )
  }

  val visualizationCacheManager: com.example.core.visualization.VisualizationCacheManager by lazy {
    com.example.core.visualization.DiskVisualizationCacheManager(
      context = application,
      deviceCapabilityMonitor = deviceCapabilityMonitor,
    )
  }

  val foodAssetRepository: com.example.core.visualization.FoodAssetRepository by lazy {
    com.example.core.visualization.CuratedFoodAssetRepository(
      remoteServiceProvider = {
        BackendHttpClientFactory.createServiceOrNull(
          accessTokenProvider = currentAccessTokenProvider,
          onRefreshToken = refreshAccessTokenHandler,
        )
      },
    )
  }

  val foodVisualizationEngine: com.example.core.visualization.FoodVisualizationEngine by lazy {
    com.example.core.visualization.FoodVisualizationEngine(
      context = application,
      capabilityDetector = visualizationCapabilityDetector,
      assetRepository = foodAssetRepository,
      cacheManager = visualizationCacheManager,
      deviceCapabilityMonitor = deviceCapabilityMonitor,
    )
  }

  fun syncGovernanceSnapshot(gov: com.example.core.model.DataGovernancePreferences) {
    latestGovernancePrefs = gov
    cookingTimerController.hideSensitiveDetailsOnLockScreen = gov.hideSensitiveNotificationsOnLockScreen
  }

  fun shutdown() {
    containerIoScope.cancel()
    cookingTimerController.shutdown()
    nativeAdManager.shutdown()
    adSdkInitializer.shutdown()
    adRemoteConfigSyncCoordinator.shutdown()
  }
}

class ZestoryApplication : Application(), ImageLoaderFactory {
  lateinit var container: ZestoryAppContainer
    private set

  private val applicationExceptionHandler = CoroutineExceptionHandler { _, _ -> }
  private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + applicationExceptionHandler)

  override fun newImageLoader(): ImageLoader {
    val profile = if (::container.isInitialized) {
      container.deviceCapabilityMonitor.refreshProfile()
    } else {
      DeviceCapabilityMonitor(this).refreshProfile()
    }
    val cacheDir = cacheDir.resolve("zestory_image_cache")
    return ImageLoader.Builder(this)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(profile.coilMemoryCachePercent)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir)
          .maxSizeBytes(profile.coilDiskCacheMb * 1024L * 1024L)
          .build()
      }
      .allowRgb565(profile.preferRgb565)
      .crossfade(!profile.reduceComplexAnimations)
      .respectCacheHeaders(false)
      .build()
  }

  override fun onCreate() {
    super.onCreate()
    if (!com.example.core.common.AppConfig.isBackendConfigured) {
      com.example.core.common.AppConfig.configure(
        baseUrl = com.example.core.common.AppConfig.PRODUCTION_BACKEND_URL,
        environment = com.example.core.common.BackendEnvironment.PRODUCTION,
      )
    }
    container = ZestoryAppContainer(this)
    com.example.core.cooking.CookingNotificationHelper.ensureChannel(this)
    applicationScope.launch {
      runCatching { container.securityAuditRepository.syncAndEnsureConsentRecords() }
      runCatching { container.securityAuditRepository.runRetentionCleanup() }
      runCatching { container.culinaryStudioRepository.hydratePersistedRecipesIntoCatalog() }
      runCatching { container.commandCenterRepository.recoverInterruptedWorkflowsOnStartup() }
      runCatching {
        if (container.foodAssetRepository.syncRemoteCatalogIfAvailable().isSuccess) {
          val activeVersions = container.foodAssetRepository.getAllCatalogEntries()
            .associate { it.assetId to it.version }
          container.visualizationCacheManager.invalidateStaleVersions(activeVersions)
        }
      }
      runCatching {
        val pendingTimers = container.cookingSessionRepository.loadPendingTimers()
        if (pendingTimers.isNotEmpty()) {
          container.cookingTimerController.restoreTimers(pendingTimers)
        }
      }
      runCatching {
        container.securityAuditRepository.governancePreferences.collect { gov ->
          container.syncGovernanceSnapshot(gov)
        }
      }
    }
  }

  override fun onTerminate() {
    applicationScope.cancel()
    if (::container.isInitialized) {
      container.shutdown()
    }
    super.onTerminate()
  }
}
