package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.designsystem.components.ZestoryBrandMark
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryTheme
import com.example.core.model.AccessibilityPreferences
import com.example.core.navigation.ZestoryRoutes
import com.example.core.navigation.ZestoryTopLevelDestination
import com.example.feature.analytics.DashboardCustomizationScreen
import com.example.feature.analytics.KitchenAnalyticsScreen
import com.example.feature.analytics.KitchenAnalyticsViewModel
import com.example.feature.analytics.KitchenAssistantScreen
import com.example.feature.commandcenter.BackgroundActivityScreen
import com.example.feature.commandcenter.CommandCenterScreen
import com.example.feature.commandcenter.CommandCenterViewModel
import com.example.feature.commandcenter.WorkflowMonitorScreen
import com.example.feature.cooking.CookingScreen
import com.example.feature.cooking.CookingViewModel
import com.example.feature.cooking.KitchenCompanionBar
import com.example.feature.datamanagement.AccountManagementScreen
import com.example.feature.datamanagement.BackupAndRestoreScreen
import com.example.feature.datamanagement.DataExportImportScreen
import com.example.feature.datamanagement.DataManagementViewModel
import com.example.feature.datamanagement.SyncAndDataScreen
import com.example.feature.discovery.DiscoveryScreen
import com.example.feature.discovery.DiscoveryViewModel
import com.example.feature.discovery.IngredientDiscoveryScreen
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeViewModel
import com.example.feature.household.HouseholdViewModel
import com.example.feature.household.HouseholdWorkspaceScreen
import com.example.feature.household.HouseholdWorkspaceTab
import com.example.feature.ingredientreview.IngredientReviewScreen
import com.example.feature.ingredientreview.IngredientReviewViewModel
import com.example.feature.inventory.AddInventoryScreen
import com.example.feature.inventory.AddInventoryViewModel
import com.example.feature.inventory.InventoryItemDetailScreen
import com.example.feature.inventory.InventoryItemDetailViewModel
import com.example.feature.inventory.InventoryViewModel
import com.example.feature.inventory.InventoryWorkspaceScreen
import com.example.feature.onboarding.OnboardingScreen
import com.example.feature.security.ConsentManagementScreen
import com.example.feature.security.PrivacyDashboardScreen
import com.example.feature.security.SecurityCenterScreen
import com.example.feature.security.SecurityPrivacyViewModel
import com.example.feature.onboarding.OnboardingViewModel
import com.example.feature.personalization.AccessibilitySettingsScreen
import com.example.feature.personalization.CookingPreferencesScreen
import com.example.feature.personalization.LanguageRegionUnitsScreen
import com.example.feature.personalization.NotificationCenterScreen
import com.example.feature.personalization.PersonalizationHubScreen
import com.example.feature.personalization.PersonalizationViewModel
import com.example.feature.planning.PlanningViewModel
import com.example.feature.planning.PlanningWorkspaceScreen
import com.example.feature.planning.PlanningWorkspaceTab
import com.example.feature.profile.ProfileScreen
import com.example.feature.profile.ProfileViewModel
import com.example.feature.recipedetail.RecipeDetailScreen
import com.example.feature.recipedetail.RecipeDetailViewModel
import com.example.feature.safety.FoodSafetyViewModel
import com.example.feature.safety.FoodSafetyWorkspaceScreen
import com.example.feature.safety.FoodSafetyWorkspaceTab
import com.example.feature.saved.SavedScreen
import com.example.feature.saved.SavedViewModel
import com.example.feature.scanner.ScannerScreen
import com.example.feature.scanner.ScannerViewModel
import com.example.feature.studio.RecipeCreationStudioScreen
import com.example.feature.studio.RecipeEditorScreen
import com.example.feature.studio.RecipeStudioViewModel

class MainActivity : ComponentActivity() {
  private var appContainer: ZestoryAppContainer? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as? ZestoryApplication)?.container ?: ZestoryAppContainer(application)
    appContainer = container
    setContent {
      androidx.compose.runtime.LaunchedEffect(container) {
        container.adRemoteConfigSyncCoordinator.refreshInBackgroundOnce()
        val consent = container.adConsentManager.refreshConsentOnLaunch(this@MainActivity)
        if (consent.canRequestAds) {
          container.adSdkInitializer.ensureInitializedAsync(
            context = applicationContext,
            configProvider = container.adConfigProvider,
            consentState = consent,
          )
        }
        container.nativeAdManager.onConsentOrConfigUpdated()
      }

      val prefs by container.userPreferencesRepository.preferences
        .collectAsStateWithLifecycle(initialValue = null)
      val performanceProfile by container.deviceCapabilityMonitor.profile
        .collectAsStateWithLifecycle()
      ZestoryTheme(
        accessibilityPreferences = prefs?.accessibilityPreferences ?: AccessibilityPreferences(),
        performanceProfile = performanceProfile,
        visualizationPreferences = prefs?.visualizationPreferences
          ?: com.example.core.visualization.VisualizationPreferences(),
        foodVisualizationProvider = container.foodVisualizationEngine,
      ) {
        val loadedPrefs = prefs
        if (loadedPrefs == null) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
          ) {
            ZestoryBrandMark(size = 72.dp)
          }
        } else {
          ZestoryAppRoot(
            container = container,
            initialOnboardingCompleted = loadedPrefs.onboardingCompleted,
          )
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    appContainer?.deviceCapabilityMonitor?.refreshProfile()
  }
}

@Composable
fun ZestoryAppRoot(
  container: ZestoryAppContainer,
  initialOnboardingCompleted: Boolean,
) {
  var onboardingCompletedState by remember(initialOnboardingCompleted) {
    mutableStateOf(initialOnboardingCompleted)
  }

  if (!onboardingCompletedState) {
    val onboardingVm: OnboardingViewModel = viewModel(
      factory = OnboardingViewModel.Factory(container.userPreferencesRepository),
    )
    OnboardingScreen(
      viewModel = onboardingVm,
      onNavigateToHome = { onboardingCompletedState = true },
    )
    return
  }

  ZestoryMainShell(container = container)
}

@Composable
private fun ZestoryMainShell(container: ZestoryAppContainer) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = backStackEntry?.destination
  val currentRoute = currentDestination?.route

  // Shared ViewModels to preserve Discovery search/filters/scroll and Scanner session seamlessly
  val discoveryViewModel: DiscoveryViewModel = viewModel(
    factory = DiscoveryViewModel.Factory(
      recipeRepository = container.recipeRepository,
      scannerSessionRepository = container.scannerSessionRepository,
      userPreferencesRepository = container.userPreferencesRepository,
      aiGateway = container.aiGateway,
      inventoryRepository = container.inventoryRepository,
      personalizationRepository = container.personalizationRepository,
      discoveryRepository = container.discoveryRepository,
    ),
  )
  val personalizationViewModel: PersonalizationViewModel = viewModel(
    factory = PersonalizationViewModel.Factory(
      userPreferencesRepository = container.userPreferencesRepository,
      personalizationRepository = container.personalizationRepository,
      inventoryRepository = container.inventoryRepository,
      householdRepository = container.householdRepository,
      recipeRepository = container.recipeRepository,
      discoveryRepository = container.discoveryRepository,
    ),
  )
  val analyticsViewModel: KitchenAnalyticsViewModel = viewModel(
    factory = KitchenAnalyticsViewModel.Factory(
      userPreferencesRepository = container.userPreferencesRepository,
      inventoryRepository = container.inventoryRepository,
      shoppingRepository = container.shoppingRepository,
      planningRepository = container.planningRepository,
      foodSafetyRepository = container.foodSafetyRepository,
      householdRepository = container.householdRepository,
      recipeRepository = container.recipeRepository,
      dashboardRepository = container.dashboardRepository,
      aiGateway = container.aiGateway,
    ),
  )
  val studioViewModel: RecipeStudioViewModel = viewModel(
    factory = RecipeStudioViewModel.Factory(
      application = androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application,
      aiGateway = container.aiGateway,
      recipeRepository = container.recipeRepository,
      culinaryStudioRepository = container.culinaryStudioRepository,
      inventoryRepository = container.inventoryRepository,
      foodSafetyRepository = container.foodSafetyRepository,
      scannerSessionRepository = container.scannerSessionRepository,
      shoppingRepository = container.shoppingRepository,
      planningRepository = container.planningRepository,
      userPreferencesRepository = container.userPreferencesRepository,
      personalizationRepository = container.personalizationRepository,
      foodVisualizationProvider = container.foodVisualizationEngine,
    ),
  )
  val dataManagementViewModel: DataManagementViewModel = viewModel(
    factory = DataManagementViewModel.Factory(
      repository = container.dataManagementRepository,
      householdRepository = container.householdRepository,
      googleAuthController = container.googleAuthController,
      firestoreKitchenRepository = container.firestoreKitchenRepository,
      recipeRepository = container.recipeRepository,
      inventoryRepository = container.inventoryRepository,
    ),
  )
  val dataMgmtState by dataManagementViewModel.uiState.collectAsStateWithLifecycle()
  val hostContext = androidx.compose.ui.platform.LocalContext.current
  val commandCenterViewModel: CommandCenterViewModel = viewModel(
    factory = CommandCenterViewModel.Factory(
      commandCenterRepository = container.commandCenterRepository,
      workflowEngine = container.workflowOrchestrationEngine,
      userPreferencesRepository = container.userPreferencesRepository,
      inventoryRepository = container.inventoryRepository,
      shoppingRepository = container.shoppingRepository,
      planningRepository = container.planningRepository,
      recipeRepository = container.recipeRepository,
      cookingSessionRepository = container.cookingSessionRepository,
      cookingTimerController = container.cookingTimerController,
      foodSafetyRepository = container.foodSafetyRepository,
      householdRepository = container.householdRepository,
      personalizationRepository = container.personalizationRepository,
      dataManagementRepository = container.dataManagementRepository,
      aiGateway = container.aiGateway,
    ),
  )
  val securityPrivacyViewModel: SecurityPrivacyViewModel = viewModel(
    factory = SecurityPrivacyViewModel.Factory(
      securityAuditRepository = container.securityAuditRepository,
      dataManagementRepository = container.dataManagementRepository,
      userPreferencesRepository = container.userPreferencesRepository,
      aiProviderRegistry = container.aiProviderRegistry,
      adConsentManager = container.adConsentManager,
      adConfigProvider = container.adConfigProvider,
      adAnalyticsTracker = container.adAnalyticsTracker,
      adSdkInitializer = container.adSdkInitializer,
      nativeAdManager = container.nativeAdManager,
    ),
  )
  val governanceState by container.securityAuditRepository.governancePreferences.collectAsStateWithLifecycle(
    initialValue = com.example.core.model.DataGovernancePreferences(),
  )
  val discoveryListState = rememberLazyListState()
  val activeCookingSession by container.cookingSessionRepository.activeOrPausedSession.collectAsStateWithLifecycle(initialValue = null)
  val activeCookingTimers by container.cookingTimerController.timers.collectAsStateWithLifecycle()
  val recentCookingSessions by container.cookingSessionRepository.recentSessions.collectAsStateWithLifecycle(initialValue = emptyList())

  val showPrimaryNav = currentRoute in setOf(
    ZestoryRoutes.HOME,
    ZestoryRoutes.DISCOVER,
    ZestoryRoutes.SAVED,
    ZestoryRoutes.PROFILE,
  )

  val navigateTopLevel: (String) -> Unit = { route ->
    if (route == ZestoryRoutes.SCAN) {
      navController.navigate(ZestoryRoutes.SCAN) {
        launchSingleTop = true
      }
    } else {
      navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
          saveState = true
        }
        launchSingleTop = true
        restoreState = true
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 680.dp

    Row(modifier = Modifier.fillMaxSize()) {
      if (showPrimaryNav && useNavigationRail) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxHeight().statusBarsPadding(),
        ) {
          ZestoryTopLevelDestination.entries.forEach { dest ->
            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
            NavigationRailItem(
              selected = selected,
              onClick = { navigateTopLevel(dest.route) },
              icon = {
                Icon(
                  imageVector = destinationIcon(dest, selected),
                  contentDescription = dest.label,
                  tint = if (dest.isProminentScan) ZestoryForestGreen else LocalContentColorOrDefault(selected),
                )
              },
              label = { Text(dest.label) },
            )
          }
        }
      }

      Scaffold(
        modifier = Modifier.weight(1f),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          if (showPrimaryNav) {
            Column(modifier = Modifier.fillMaxWidth()) {
              KitchenCompanionBar(
                activeSession = activeCookingSession,
                activeTimers = activeCookingTimers,
                recentSessions = recentCookingSessions,
                onResumeSession = { recipeId -> navController.navigate(ZestoryRoutes.guidedCooking(recipeId)) },
                onToggleTimer = { timerId -> container.cookingTimerController.toggleTimerRunning(timerId) },
                onOpenCookingAssistant = { navController.navigate(ZestoryRoutes.KITCHEN_ASSISTANT) },
                modifier = if (useNavigationRail) Modifier.navigationBarsPadding() else Modifier,
              )
              if (!useNavigationRail) {
                ZestoryBottomBar(
                  currentRoute = currentRoute,
                  onSelectDestination = navigateTopLevel,
                )
              }
            }
          }
        },
      ) { innerPadding ->
        val topLevelModifier = if (showPrimaryNav) {
          Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = innerPadding.calculateBottomPadding())
        } else {
          Modifier.fillMaxSize()
        }

        val motionConfig = LocalZestoryMotionConfig.current
        val topLevelRouteSet = remember {
          setOf(ZestoryRoutes.HOME, ZestoryRoutes.DISCOVER, ZestoryRoutes.SAVED, ZestoryRoutes.PROFILE)
        }
        val modalRouteSet = remember {
          setOf(
            ZestoryRoutes.SCAN,
            ZestoryRoutes.ONBOARDING,
            ZestoryRoutes.RECIPE_STUDIO,
            ZestoryRoutes.GUIDED_COOKING,
          )
        }

        NavHost(
          navController = navController,
          startDestination = ZestoryRoutes.HOME,
          modifier = topLevelModifier,
          enterTransition = {
            val targetRoute = targetState.destination.route
            val initialRoute = initialState.destination.route
            when {
              targetRoute in topLevelRouteSet && initialRoute in topLevelRouteSet -> motionConfig.topLevelEnter()
              targetRoute in modalRouteSet -> motionConfig.modalEnter()
              else -> motionConfig.detailEnter()
            }
          },
          exitTransition = {
            val targetRoute = targetState.destination.route
            val initialRoute = initialState.destination.route
            when {
              targetRoute in topLevelRouteSet && initialRoute in topLevelRouteSet -> motionConfig.topLevelExit()
              targetRoute in modalRouteSet -> motionConfig.modalExit()
              else -> motionConfig.detailExit()
            }
          },
          popEnterTransition = {
            val initialRoute = initialState.destination.route
            val targetRoute = targetState.destination.route
            when {
              targetRoute in topLevelRouteSet && initialRoute in topLevelRouteSet -> motionConfig.topLevelEnter()
              initialRoute in modalRouteSet -> motionConfig.modalPopEnter()
              else -> motionConfig.detailPopEnter()
            }
          },
          popExitTransition = {
            val initialRoute = initialState.destination.route
            val targetRoute = targetState.destination.route
            when {
              targetRoute in topLevelRouteSet && initialRoute in topLevelRouteSet -> motionConfig.topLevelExit()
              initialRoute in modalRouteSet -> motionConfig.modalPopExit()
              else -> motionConfig.detailPopExit()
            }
          },
        ) {
          composable(ZestoryRoutes.ONBOARDING) {
            val vm: OnboardingViewModel = viewModel(
              factory = OnboardingViewModel.Factory(container.userPreferencesRepository),
            )
            OnboardingScreen(
              viewModel = vm,
              onNavigateToHome = {
                navController.navigate(ZestoryRoutes.HOME) {
                  popUpTo(ZestoryRoutes.ONBOARDING) { inclusive = true }
                }
              },
            )
          }

          composable(ZestoryRoutes.HOME) {
            val vm: HomeViewModel = viewModel(
              factory = HomeViewModel.Factory(
                recipeRepository = container.recipeRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                inventoryRepository = container.inventoryRepository,
                householdRepository = container.householdRepository,
                shoppingRepository = container.shoppingRepository,
                planningRepository = container.planningRepository,
                foodSafetyRepository = container.foodSafetyRepository,
                dashboardRepository = container.dashboardRepository,
                personalizationRepository = container.personalizationRepository,
              ),
            )
            HomeScreen(
              viewModel = vm,
              onOpenScanner = { navController.navigate(ZestoryRoutes.SCAN) },
              onOpenManualEntry = { navController.navigate(ZestoryRoutes.INGREDIENT_REVIEW) },
              onOpenDiscoverWithTag = { tag ->
                discoveryViewModel.applyTagFromHome(tag)
                navigateTopLevel(ZestoryRoutes.DISCOVER)
              },
              onOpenRecipeDetail = { recipeId ->
                navController.navigate(ZestoryRoutes.recipeDetail(recipeId))
              },
              onOpenProfile = { navigateTopLevel(ZestoryRoutes.PROFILE) },
              onOpenInventoryWorkspace = { navController.navigate(ZestoryRoutes.INVENTORY_WORKSPACE) },
              onOpenAddInventory = { navController.navigate(ZestoryRoutes.INVENTORY_ADD) },
              onOpenPlanning = { tab -> navController.navigate(ZestoryRoutes.planningWorkspace(tab)) },
              onOpenHouseholdHub = { navController.navigate(ZestoryRoutes.householdWorkspace()) },
              onOpenFoodSafety = { tab -> navController.navigate(ZestoryRoutes.foodSafetyWorkspace(tab)) },
              onOpenAnalyticsHub = { navController.navigate(ZestoryRoutes.KITCHEN_ANALYTICS) },
              onOpenCustomizeDashboard = { navController.navigate(ZestoryRoutes.DASHBOARD_CUSTOMIZE) },
              onOpenAssistant = { navController.navigate(ZestoryRoutes.KITCHEN_ASSISTANT) },
              onOpenPersonalizationHub = { navController.navigate(ZestoryRoutes.PERSONALIZATION_HUB) },
              onOpenRecipeStudio = { navController.navigate(ZestoryRoutes.RECIPE_STUDIO) },
              onOpenCommandCenter = { navController.navigate(ZestoryRoutes.COMMAND_CENTER) },
              onNavigateRoute = { route ->
                when (route) {
                  ZestoryRoutes.HOME, ZestoryRoutes.DISCOVER, ZestoryRoutes.SAVED, ZestoryRoutes.PROFILE -> navigateTopLevel(route)
                  else -> navController.navigate(route)
                }
              },
            )
          }

          composable(ZestoryRoutes.DISCOVER) {
            DiscoveryScreen(
              viewModel = discoveryViewModel,
              listState = discoveryListState,
              nativeAdManager = container.nativeAdManager,
              onOpenRecipeDetail = { recipeId ->
                navController.navigate(ZestoryRoutes.recipeDetail(recipeId))
              },
              onEditIngredients = {
                navController.navigate(ZestoryRoutes.INGREDIENT_REVIEW)
              },
              onOpenIngredientDiscovery = {
                navController.navigate(ZestoryRoutes.INGREDIENT_DISCOVERY)
              },
              onOpenFullStudio = {
                navController.navigate(ZestoryRoutes.RECIPE_STUDIO)
              },
              onOpenCommandCenter = {
                navController.navigate(ZestoryRoutes.COMMAND_CENTER)
              },
            )
          }

          composable(ZestoryRoutes.INGREDIENT_DISCOVERY) {
            IngredientDiscoveryScreen(
              viewModel = discoveryViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenRecipeDetail = { recipeId ->
                navController.navigate(ZestoryRoutes.recipeDetail(recipeId))
              },
            )
          }

          composable(ZestoryRoutes.SCAN) {
            val vm: ScannerViewModel = viewModel(
              factory = ScannerViewModel.Factory(
                container.scannerSessionRepository,
                container.foodVisionProvider,
                container.aiGateway,
                container.deviceCapabilityMonitor,
                container.securityAuditRepository,
              ),
            )
            ScannerScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onContinueToReview = { navController.navigate(ZestoryRoutes.INGREDIENT_REVIEW) },
              cameraConsentEnabled = governanceState.cameraVisionProcessingConsent,
            )
          }

          composable(ZestoryRoutes.INGREDIENT_REVIEW) {
            val vm: IngredientReviewViewModel = viewModel(
              factory = IngredientReviewViewModel.Factory(container.scannerSessionRepository),
            )
            IngredientReviewScreen(
              viewModel = vm,
              onNavigateBackToScanner = { navController.popBackStack() },
              onFindRecipes = {
                navController.navigate(ZestoryRoutes.DISCOVER) {
                  popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                  }
                  launchSingleTop = true
                }
              },
            )
          }

          composable(ZestoryRoutes.SAVED) {
            val vm: SavedViewModel = viewModel(
              factory = SavedViewModel.Factory(
                recipeRepository = container.recipeRepository,
                shoppingRepository = container.shoppingRepository,
                inventoryRepository = container.inventoryRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                workflowCoordinator = container.kitchenWorkflowCoordinator,
                householdRepository = container.householdRepository,
              ),
            )
            SavedScreen(
              viewModel = vm,
              nativeAdManager = container.nativeAdManager,
              onOpenRecipeDetail = { recipeId ->
                navController.navigate(ZestoryRoutes.recipeDetail(recipeId))
              },
              onExploreRecipes = { navigateTopLevel(ZestoryRoutes.DISCOVER) },
              onOpenMealPlanner = { navController.navigate(ZestoryRoutes.planningWorkspace("MEAL_PLAN")) },
              onOpenHouseholdHub = { navController.navigate(ZestoryRoutes.householdWorkspace()) },
              onOpenRecipeStudio = { navController.navigate(ZestoryRoutes.RECIPE_STUDIO) },
              onOpenRecipeEditor = { id -> navController.navigate(ZestoryRoutes.recipeEditor(id)) },
            )
          }

          composable(ZestoryRoutes.PROFILE) {
            val vm: ProfileViewModel = viewModel(
              factory = ProfileViewModel.Factory(
                container.userPreferencesRepository,
                container.aiGateway,
                container.inventoryRepository,
                container.householdRepository,
              ),
            )
            ProfileScreen(
              viewModel = vm,
              onReplayOnboarding = {
                navController.navigate(ZestoryRoutes.ONBOARDING) {
                  popUpTo(ZestoryRoutes.HOME) { inclusive = true }
                }
              },
              onOpenInventoryWorkspace = { navController.navigate(ZestoryRoutes.INVENTORY_WORKSPACE) },
              onOpenHouseholdHub = { navController.navigate(ZestoryRoutes.householdWorkspace()) },
              onOpenPersonalizationHub = { navController.navigate(ZestoryRoutes.PERSONALIZATION_HUB) },
              onOpenCookingPrefs = { navController.navigate(ZestoryRoutes.COOKING_PREFERENCES) },
              onOpenLanguageRegionUnits = { navController.navigate(ZestoryRoutes.LANGUAGE_REGION_UNITS) },
              onOpenAccessibility = { navController.navigate(ZestoryRoutes.ACCESSIBILITY_SETTINGS) },
              onOpenNotificationCenter = { navController.navigate(ZestoryRoutes.NOTIFICATION_CENTER) },
              onOpenSyncAndData = { navController.navigate(ZestoryRoutes.SYNC_AND_DATA) },
              onOpenAccountManagement = { navController.navigate(ZestoryRoutes.ACCOUNT_MANAGEMENT) },
              onOpenBackupAndRestore = { navController.navigate(ZestoryRoutes.BACKUP_AND_RESTORE) },
              onOpenDataExportImport = { navController.navigate(ZestoryRoutes.DATA_EXPORT_IMPORT) },
              onOpenCommandCenter = { navController.navigate(ZestoryRoutes.COMMAND_CENTER) },
              onOpenWorkflowMonitor = { navController.navigate(ZestoryRoutes.WORKFLOW_MONITOR) },
              onOpenBackgroundActivity = { navController.navigate(ZestoryRoutes.BACKGROUND_ACTIVITY) },
              onOpenPrivacyDashboard = { navController.navigate(ZestoryRoutes.PRIVACY_DASHBOARD) },
              onOpenConsentManagement = { navController.navigate(ZestoryRoutes.CONSENT_MANAGEMENT) },
              onOpenSecurityCenter = { navController.navigate(ZestoryRoutes.SECURITY_CENTER) },
              isGoogleSignedIn = dataMgmtState.isGoogleSignedIn,
              googleEmail = dataMgmtState.googleEmail,
              onContinueWithGoogle = { dataManagementViewModel.continueWithGoogle(hostContext) },
              isAuthBusy = dataMgmtState.isBusy,
              authStatusMessage = dataMgmtState.statusBannerMessage,
              onDismissAuthStatus = { dataManagementViewModel.clearBanner() },
              onSyncCloudNow = { dataManagementViewModel.syncKitchenToFirestore() },
            )
          }

          composable(
            route = ZestoryRoutes.RECIPE_DETAIL,
            arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
          ) { entry ->
            val recipeId = entry.arguments?.getString("recipeId").orEmpty()
            val vm: RecipeDetailViewModel = viewModel(
              key = "detail_$recipeId",
              factory = RecipeDetailViewModel.Factory(
                recipeId = recipeId,
                recipeRepository = container.recipeRepository,
                scannerSessionRepository = container.scannerSessionRepository,
                shoppingRepository = container.shoppingRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                recipeIntelligenceProvider = container.recipeIntelligenceProvider,
                aiGateway = container.aiGateway,
                inventoryRepository = container.inventoryRepository,
                planningRepository = container.planningRepository,
                personalizationRepository = container.personalizationRepository,
                discoveryRepository = container.discoveryRepository,
                culinaryStudioRepository = container.culinaryStudioRepository,
              ),
            )
            RecipeDetailScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onStartCooking = { id -> navController.navigate(ZestoryRoutes.guidedCooking(id)) },
              onOpenRecipeDetail = { similarId -> navController.navigate(ZestoryRoutes.recipeDetail(similarId)) },
              onOpenRecipeEditor = { editId -> navController.navigate(ZestoryRoutes.recipeEditor(editId)) },
              activeCookingSession = activeCookingSession?.takeIf { it.recipeId == recipeId },
            )
          }

          composable(ZestoryRoutes.RECIPE_STUDIO) {
            RecipeCreationStudioScreen(
              viewModel = studioViewModel,
              onBack = { navController.popBackStack() },
              onOpenRecipeDetail = { id -> navController.navigate(ZestoryRoutes.recipeDetail(id)) },
              onOpenRecipeEditor = { id -> navController.navigate(ZestoryRoutes.recipeEditor(id)) },
              onStartCooking = { id -> navController.navigate(ZestoryRoutes.guidedCooking(id)) },
              onOpenShopping = { navigateTopLevel(ZestoryRoutes.SAVED) },
            )
          }

          composable(
            route = ZestoryRoutes.RECIPE_EDITOR,
            arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
          ) { entry ->
            val recipeId = entry.arguments?.getString("recipeId").orEmpty()
            RecipeEditorScreen(
              recipeId = recipeId,
              viewModel = studioViewModel,
              onBack = { navController.popBackStack() },
              onOpenRecipeDetail = { id -> navController.navigate(ZestoryRoutes.recipeDetail(id)) },
            )
          }

          composable(
            route = ZestoryRoutes.GUIDED_COOKING,
            arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
          ) { entry ->
            val recipeId = entry.arguments?.getString("recipeId").orEmpty()
            val vm: CookingViewModel = viewModel(
              key = "cooking_$recipeId",
              factory = CookingViewModel.Factory(
                recipeId = recipeId,
                recipeRepository = container.recipeRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                aiGateway = container.aiGateway,
                inventoryRepository = container.inventoryRepository,
                personalizationRepository = container.personalizationRepository,
                cookingSessionRepository = container.cookingSessionRepository,
                timerController = container.cookingTimerController,
                foodSafetyRepository = container.foodSafetyRepository,
                planningRepository = container.planningRepository,
                householdRepository = container.householdRepository,
                culinaryStudioRepository = container.culinaryStudioRepository,
              ),
            )
            CookingScreen(
              viewModel = vm,
              onExitCooking = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.INVENTORY_WORKSPACE) {
            val vm: InventoryViewModel = viewModel(
              factory = InventoryViewModel.Factory(
                inventoryRepository = container.inventoryRepository,
                recipeRepository = container.recipeRepository,
                shoppingRepository = container.shoppingRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                adapters = container.multiSourceInventoryAdapters,
                syncProvider = container.inventorySyncProvider,
                householdRepository = container.householdRepository,
              ),
            )
            InventoryWorkspaceScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onOpenAddInventory = { navController.navigate(ZestoryRoutes.INVENTORY_ADD) },
              onOpenItemDetail = { itemId -> navController.navigate(ZestoryRoutes.inventoryDetail(itemId)) },
              onFindRecipesForIngredient = { ingName ->
                discoveryViewModel.filterByIngredientQuery(ingName)
                navigateTopLevel(ZestoryRoutes.DISCOVER)
              },
              onScheduleUseFirstMeal = {
                navController.navigate(ZestoryRoutes.planningWorkspace("MEAL_PLAN"))
              },
              onOpenHouseholdHub = { navController.navigate(ZestoryRoutes.householdWorkspace()) },
              onOpenFoodSafety = { tab -> navController.navigate(ZestoryRoutes.foodSafetyWorkspace(tab)) },
            )
          }

          composable(ZestoryRoutes.INVENTORY_ADD) {
            val vm: AddInventoryViewModel = viewModel(
              factory = AddInventoryViewModel.Factory(
                inventoryRepository = container.inventoryRepository,
                shoppingRepository = container.shoppingRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                adapters = container.multiSourceInventoryAdapters,
              ),
            )
            AddInventoryScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(
            route = ZestoryRoutes.INVENTORY_DETAIL,
            arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
          ) { entry ->
            val itemId = entry.arguments?.getString("itemId").orEmpty()
            val vm: InventoryItemDetailViewModel = viewModel(
              key = "inv_detail_$itemId",
              factory = InventoryItemDetailViewModel.Factory(
                itemId = itemId,
                inventoryRepository = container.inventoryRepository,
                recipeRepository = container.recipeRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                foodSafetyRepository = container.foodSafetyRepository,
                aiGateway = container.aiGateway,
              ),
            )
            InventoryItemDetailScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onOpenRecipeDetail = { recipeId -> navController.navigate(ZestoryRoutes.recipeDetail(recipeId)) },
            )
          }

          composable(
            route = ZestoryRoutes.PLANNING_WORKSPACE,
            arguments = listOf(navArgument("tab") { type = NavType.StringType }),
          ) { entry ->
            val tabArg = entry.arguments?.getString("tab").orEmpty()
            val initialTab = PlanningWorkspaceTab.entries.firstOrNull { it.name == tabArg } ?: PlanningWorkspaceTab.MEAL_PLAN
            val vm: PlanningViewModel = viewModel(
              key = "planning_$tabArg",
              factory = PlanningViewModel.Factory(
                planningRepository = container.planningRepository,
                recipeRepository = container.recipeRepository,
                inventoryRepository = container.inventoryRepository,
                shoppingRepository = container.shoppingRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                aiGateway = container.aiGateway,
                workflowCoordinator = container.kitchenWorkflowCoordinator,
                initialTab = initialTab,
                householdRepository = container.householdRepository,
                foodSafetyRepository = container.foodSafetyRepository,
              ),
            )
            PlanningWorkspaceScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onOpenRecipeDetail = { recipeId -> navController.navigate(ZestoryRoutes.recipeDetail(recipeId)) },
              onOpenHouseholdHub = { navController.navigate(ZestoryRoutes.householdWorkspace()) },
            )
          }

          composable(
            route = ZestoryRoutes.HOUSEHOLD_WORKSPACE,
            arguments = listOf(navArgument("tab") { type = NavType.StringType }),
          ) { entry ->
            val tabArg = entry.arguments?.getString("tab").orEmpty()
            val initialTab = HouseholdWorkspaceTab.entries.firstOrNull { it.name == tabArg } ?: HouseholdWorkspaceTab.OVERVIEW
            val vm: HouseholdViewModel = viewModel(
              key = "household_$tabArg",
              factory = HouseholdViewModel.Factory(
                householdRepository = container.householdRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                inventoryRepository = container.inventoryRepository,
                shoppingRepository = container.shoppingRepository,
                planningRepository = container.planningRepository,
                aiGateway = container.aiGateway,
                isBackendConfigured = container.householdCollaborationBackend.isConfigured,
                backendStatusLabel = container.householdCollaborationBackend.statusLabel,
                initialTab = initialTab,
              ),
            )
            HouseholdWorkspaceScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onOpenInventory = { navController.navigate(ZestoryRoutes.INVENTORY_WORKSPACE) },
              onOpenShopping = { navigateTopLevel(ZestoryRoutes.SAVED) },
              onOpenPlanning = { navController.navigate(ZestoryRoutes.planningWorkspace("MEAL_PLAN")) },
            )
          }

          composable(
            route = ZestoryRoutes.FOOD_SAFETY_WORKSPACE,
            arguments = listOf(navArgument("tab") { type = NavType.StringType }),
          ) { entry ->
            val tabArg = entry.arguments?.getString("tab").orEmpty()
            val initialTab = FoodSafetyWorkspaceTab.entries.firstOrNull { it.name == tabArg } ?: FoodSafetyWorkspaceTab.OVERVIEW
            val vm: FoodSafetyViewModel = viewModel(
              key = "food_safety_$tabArg",
              factory = FoodSafetyViewModel.Factory(
                inventoryRepository = container.inventoryRepository,
                foodSafetyRepository = container.foodSafetyRepository,
                recipeRepository = container.recipeRepository,
                userPreferencesRepository = container.userPreferencesRepository,
                aiGateway = container.aiGateway,
                initialTab = initialTab,
                householdRepository = container.householdRepository,
              ),
            )
            FoodSafetyWorkspaceScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onOpenItemDetail = { itemId -> navController.navigate(ZestoryRoutes.inventoryDetail(itemId)) },
              onOpenRecipeDetail = { recipeId -> navController.navigate(ZestoryRoutes.recipeDetail(recipeId)) },
              onFindRecipesForIngredient = { ingName ->
                discoveryViewModel.filterByIngredientQuery(ingName)
                navigateTopLevel(ZestoryRoutes.DISCOVER)
              },
              onOpenMealPlanner = { navController.navigate(ZestoryRoutes.planningWorkspace("MEAL_PLAN")) },
            )
          }

          composable(ZestoryRoutes.KITCHEN_ANALYTICS) {
            KitchenAnalyticsScreen(
              viewModel = analyticsViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenCustomizeDashboard = { navController.navigate(ZestoryRoutes.DASHBOARD_CUSTOMIZE) },
              onOpenAssistant = { navController.navigate(ZestoryRoutes.KITCHEN_ASSISTANT) },
            )
          }

          composable(ZestoryRoutes.DASHBOARD_CUSTOMIZE) {
            DashboardCustomizationScreen(
              viewModel = analyticsViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.KITCHEN_ASSISTANT) {
            KitchenAssistantScreen(
              viewModel = analyticsViewModel,
              onNavigateBack = { navController.popBackStack() },
              onNavigateRoute = { route -> navController.navigate(route) },
              onOpenCommandCenter = { navController.navigate(ZestoryRoutes.COMMAND_CENTER) },
            )
          }

          composable(ZestoryRoutes.PERSONALIZATION_HUB) {
            PersonalizationHubScreen(
              viewModel = personalizationViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenCookingPrefs = { navController.navigate(ZestoryRoutes.COOKING_PREFERENCES) },
              onOpenLanguageRegionUnits = { navController.navigate(ZestoryRoutes.LANGUAGE_REGION_UNITS) },
              onOpenAccessibility = { navController.navigate(ZestoryRoutes.ACCESSIBILITY_SETTINGS) },
              onOpenNotificationCenter = { navController.navigate(ZestoryRoutes.NOTIFICATION_CENTER) },
            )
          }

          composable(ZestoryRoutes.COOKING_PREFERENCES) {
            CookingPreferencesScreen(
              viewModel = personalizationViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.LANGUAGE_REGION_UNITS) {
            LanguageRegionUnitsScreen(
              viewModel = personalizationViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.ACCESSIBILITY_SETTINGS) {
            AccessibilitySettingsScreen(
              viewModel = personalizationViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.NOTIFICATION_CENTER) {
            NotificationCenterScreen(
              viewModel = personalizationViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.SYNC_AND_DATA) {
            SyncAndDataScreen(
              viewModel = dataManagementViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenAccountManagement = { navController.navigate(ZestoryRoutes.ACCOUNT_MANAGEMENT) },
              onOpenBackupAndRestore = { navController.navigate(ZestoryRoutes.BACKUP_AND_RESTORE) },
              onOpenExportImport = { navController.navigate(ZestoryRoutes.DATA_EXPORT_IMPORT) },
            )
          }

          composable(ZestoryRoutes.ACCOUNT_MANAGEMENT) {
            AccountManagementScreen(
              viewModel = dataManagementViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenHouseholdHub = { navController.navigate(ZestoryRoutes.householdWorkspace()) },
            )
          }

          composable(ZestoryRoutes.BACKUP_AND_RESTORE) {
            BackupAndRestoreScreen(
              viewModel = dataManagementViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.DATA_EXPORT_IMPORT) {
            DataExportImportScreen(
              viewModel = dataManagementViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.COMMAND_CENTER) {
            CommandCenterScreen(
              viewModel = commandCenterViewModel,
              onNavigateBack = { navController.popBackStack() },
              onNavigateRoute = { route ->
                when (route) {
                  ZestoryRoutes.HOME, ZestoryRoutes.DISCOVER, ZestoryRoutes.SAVED, ZestoryRoutes.PROFILE -> navigateTopLevel(route)
                  else -> navController.navigate(route)
                }
              },
              onOpenWorkflowMonitor = { navController.navigate(ZestoryRoutes.WORKFLOW_MONITOR) },
              onOpenBackgroundActivity = { navController.navigate(ZestoryRoutes.BACKGROUND_ACTIVITY) },
            )
          }

          composable(ZestoryRoutes.WORKFLOW_MONITOR) {
            WorkflowMonitorScreen(
              viewModel = commandCenterViewModel,
              onNavigateBack = { navController.popBackStack() },
              onNavigateRoute = { route ->
                when (route) {
                  ZestoryRoutes.HOME, ZestoryRoutes.DISCOVER, ZestoryRoutes.SAVED, ZestoryRoutes.PROFILE -> navigateTopLevel(route)
                  else -> navController.navigate(route)
                }
              },
            )
          }

          composable(ZestoryRoutes.BACKGROUND_ACTIVITY) {
            BackgroundActivityScreen(
              viewModel = commandCenterViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenWorkflowMonitor = { navController.navigate(ZestoryRoutes.WORKFLOW_MONITOR) },
              onNavigateRoute = { route ->
                when (route) {
                  ZestoryRoutes.HOME, ZestoryRoutes.DISCOVER, ZestoryRoutes.SAVED, ZestoryRoutes.PROFILE -> navigateTopLevel(route)
                  else -> navController.navigate(route)
                }
              },
            )
          }

          composable(ZestoryRoutes.PRIVACY_DASHBOARD) {
            PrivacyDashboardScreen(
              viewModel = securityPrivacyViewModel,
              onNavigateBack = { navController.popBackStack() },
              onOpenConsentManagement = { navController.navigate(ZestoryRoutes.CONSENT_MANAGEMENT) },
              onOpenSecurityCenter = { navController.navigate(ZestoryRoutes.SECURITY_CENTER) },
              onOpenExportImport = { navController.navigate(ZestoryRoutes.DATA_EXPORT_IMPORT) },
              onOpenAccountManagement = { navController.navigate(ZestoryRoutes.ACCOUNT_MANAGEMENT) },
            )
          }

          composable(ZestoryRoutes.CONSENT_MANAGEMENT) {
            ConsentManagementScreen(
              viewModel = securityPrivacyViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable(ZestoryRoutes.SECURITY_CENTER) {
            SecurityCenterScreen(
              viewModel = securityPrivacyViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun ZestoryBottomBar(
  currentRoute: String?,
  onSelectDestination: (String) -> Unit,
) {
  val motion = LocalZestoryMotionConfig.current
  Surface(
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 10.dp,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .height(74.dp)
        .padding(horizontal = 8.dp),
      horizontalArrangement = Arrangement.SpaceAround,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ZestoryTopLevelDestination.entries.forEach { dest ->
        val selected = currentRoute == dest.route
        val interactionSource = remember(dest.route) { MutableInteractionSource() }
        if (dest.isProminentScan) {
          val scanScale by animateFloatAsState(
            targetValue = if (selected) motion.navBarScaleFactor else 1f,
            animationSpec = motion.snappySpring(),
            label = "bottomBarScanScale",
          )
          val ringColor by animateColorAsState(
            targetValue = if (selected) ZestoryLeafGreen else ZestoryLeafGreen.copy(alpha = 0.35f),
            animationSpec = motion.shortTween(),
            label = "bottomBarScanRing",
          )
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .zestoryPressScale(interactionSource, pressedScale = if (motion.isReducedMotion) 1f else 0.92f)
              .semantics(mergeDescendants = true) {
                stateDescription = if (selected) "Selected" else "Not selected"
              }
              .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = false, radius = 32.dp),
                role = Role.Tab,
              ) { onSelectDestination(dest.route) }
              .testTag("bottom_nav_scan"),
          ) {
            Box(
              modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                  scaleX = scanScale
                  scaleY = scanScale
                }
                .shadow(if (selected) 8.dp else 4.dp, CircleShape)
                .clip(CircleShape)
                .background(ZestoryForestGreen)
                .border(BorderStroke(1.5.dp, ringColor), CircleShape),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.CameraAlt,
                contentDescription = dest.label,
                tint = ZestoryLeafGreen,
                modifier = Modifier.size(24.dp),
              )
            }
          }
        } else {
          val iconScale by animateFloatAsState(
            targetValue = if (selected) motion.navBarScaleFactor else 1f,
            animationSpec = motion.snappySpring(),
            label = "bottomBarTabScale_${dest.route}",
          )
          val itemTint by animateColorAsState(
            targetValue = if (selected) ZestoryForestGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = motion.shortTween(),
            label = "bottomBarTabTint_${dest.route}",
          )
          val pillWidth by animateDpAsState(
            targetValue = if (selected) 36.dp else 0.dp,
            animationSpec = motion.snappySpring(),
            label = "bottomBarPillWidth_${dest.route}",
          )
          val pillColor by animateColorAsState(
            targetValue = if (selected) ZestoryLeafGreenContainer else Color.Transparent,
            animationSpec = motion.shortTween(),
            label = "bottomBarPillColor_${dest.route}",
          )

          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .zestoryPressScale(interactionSource)
              .semantics(mergeDescendants = true) {
                stateDescription = if (selected) "Selected" else "Not selected"
              }
              .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = false, radius = 34.dp),
                role = Role.Tab,
              ) { onSelectDestination(dest.route) }
              .testTag("bottom_nav_${dest.route}"),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .height(28.dp)
                .width(if (pillWidth > 22.dp) pillWidth else 28.dp)
                .clip(RoundedCornerShape(50))
                .background(pillColor),
            ) {
              AnimatedContent(
                targetState = selected,
                transitionSpec = {
                  if (motion.isReducedMotion) {
                    androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                  } else {
                    fadeIn(motion.shortTween()) togetherWith fadeOut(motion.shortTween())
                  }
                },
                label = "bottomBarIcon_${dest.route}",
              ) { isSelected ->
                Icon(
                  imageVector = destinationIcon(dest, isSelected),
                  contentDescription = null,
                  tint = itemTint,
                  modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                      scaleX = iconScale
                      scaleY = iconScale
                    },
                )
              }
            }
            Text(
              text = dest.label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              color = itemTint,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun LocalContentColorOrDefault(selected: Boolean): Color =
  if (selected) ZestoryForestGreen else MaterialTheme.colorScheme.onSurfaceVariant

private fun destinationIcon(dest: ZestoryTopLevelDestination, selected: Boolean) = when (dest) {
  ZestoryTopLevelDestination.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
  ZestoryTopLevelDestination.DISCOVER -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
  ZestoryTopLevelDestination.SCAN -> Icons.Outlined.CameraAlt
  ZestoryTopLevelDestination.SAVED -> if (selected) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder
  ZestoryTopLevelDestination.PROFILE -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
}
