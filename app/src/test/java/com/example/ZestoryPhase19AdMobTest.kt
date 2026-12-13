package com.example

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.core.ads.AdAnalyticsTracker
import com.example.core.ads.AdBuildIdentifiers
import com.example.core.ads.AdConsentManager
import com.example.core.ads.AdConsentState
import com.example.core.ads.AdEnvironmentMode
import com.example.core.ads.AdErrorCategory
import com.example.core.ads.AdFrequencyPolicyEngine
import com.example.core.ads.AdHandle
import com.example.core.ads.AdLoadOutcome
import com.example.core.ads.AdMobConfigProvider
import com.example.core.ads.AdPlacement
import com.example.core.ads.AdRemoteConfigSyncCoordinator
import com.example.core.ads.AdSdkInitStatus
import com.example.core.ads.AdSdkInitializer
import com.example.core.ads.AdSlotUiState
import com.example.core.ads.ConsentPlatformClient
import com.example.core.ads.ConsentPlatformResult
import com.example.core.ads.GoogleUmpConsentClient
import com.example.core.ads.MobileAdsSdkGateway
import com.example.core.ads.MonetizationRemoteConfigWireDto
import com.example.core.ads.NativeAdLoaderGateway
import com.example.core.ads.NativeAdManager
import com.example.core.ads.ProhibitedAdWorkflows
import com.example.core.common.AppConfig
import com.example.core.designsystem.components.ZestoryNativeAdSlot
import com.example.core.designsystem.theme.ZestoryTheme
import com.example.core.navigation.ZestoryRoutes
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZestoryPhase19AdMobTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    AppConfig.resetToDefaults()
  }

  private class FakeAdHandle(
    override val placement: AdPlacement,
    override val adUnitId: String,
    override val headline: String = "Fresh Herb Knife Set",
    override val body: String? = "Precision kitchen tools for everyday prep.",
    override val callToAction: String? = "Explore Collection",
    override val advertiser: String? = "Culinary Guild",
    override val loadedAtMillis: Long = 10_000L,
    override val isTestAd: Boolean = true,
  ) : AdHandle {
    var destroyedCount: Int = 0
      private set

    override fun destroy() {
      destroyedCount++
    }
  }

  private class FakeConsentClient(
    var nextGather: ConsentPlatformResult = ConsentPlatformResult(
      canRequestAds = true,
      personalizedAdsAllowed = true,
      isPrivacyOptionsRequired = false,
      statusLabel = "Consent active",
    ),
    var nextPrivacyUpdate: ConsentPlatformResult = ConsentPlatformResult(
      canRequestAds = true,
      personalizedAdsAllowed = false,
      isPrivacyOptionsRequired = true,
      statusLabel = "Limited privacy mode active (Non-personalized ads)",
    ),
    var cached: AdConsentState? = null,
  ) : ConsentPlatformClient {
    var gatherCalls = 0
    var privacyCalls = 0

    override suspend fun gatherConsent(activity: Activity): ConsentPlatformResult {
      gatherCalls++
      return nextGather
    }

    override suspend fun showPrivacyOptions(activity: Activity): ConsentPlatformResult {
      privacyCalls++
      return nextPrivacyUpdate
    }

    override fun currentCachedState(context: Context): AdConsentState? = cached
  }

  private class FakeNativeLoader(
    var onLoad: suspend (
      placement: AdPlacement,
      adUnitId: String,
      personalizedAdsAllowed: Boolean,
      onImpression: () -> Unit,
    ) -> AdLoadOutcome,
  ) : NativeAdLoaderGateway {
    var calls = 0
    var lastPersonalizedFlag: Boolean? = null

    override suspend fun loadNativeAd(
      context: Context?,
      placement: AdPlacement,
      adUnitId: String,
      personalizedAdsAllowed: Boolean,
      isTestMode: Boolean,
      onImpressionRecorded: () -> Unit,
    ): AdLoadOutcome {
      calls++
      lastPersonalizedFlag = personalizedAdsAllowed
      return onLoad(placement, adUnitId, personalizedAdsAllowed, onImpressionRecorded)
    }
  }

  @Test
  fun debugConfigEnforcesOfficialGoogleTestIdsAndRejectsProductionOverride() {
    val provider = AdMobConfigProvider(
      context = context,
      isDebugBuild = true,
      buildIdentifiers = AdBuildIdentifiers(
        appId = "ca-app-pub-1234567890123456~1234567890",
        nativeDiscoverId = "ca-app-pub-1234567890123456/1111111111",
        nativeBrowsingId = "ca-app-pub-1234567890123456/2222222222",
        nativeSavedId = "ca-app-pub-1234567890123456/3333333333",
        nativeExploreId = "",
      ),
    )

    val policy = provider.currentPolicy
    assertEquals(AdEnvironmentMode.DEVELOPMENT_TEST, policy.environmentMode)
    assertEquals(AdMobConfigProvider.OFFICIAL_TEST_APP_ID, policy.appId)
    assertEquals(
      AdMobConfigProvider.OFFICIAL_TEST_NATIVE_AD_UNIT_ID,
      policy.adUnitIdFor(AdPlacement.DISCOVER_FEED),
    )
    assertFalse(policy.isPlacementEnabled(AdPlacement.FUTURE_EXPLORE_STRIP))
  }

  @Test
  fun productionConfigRequiresValidIdsAndNeverFallsBackToTestIds() {
    val unconfiguredRelease = AdMobConfigProvider(
      context = null,
      isDebugBuild = false,
      buildIdentifiers = AdBuildIdentifiers("", "", "", "", ""),
    )
    assertEquals(AdEnvironmentMode.PRODUCTION, unconfiguredRelease.currentPolicy.environmentMode)
    assertEquals("", unconfiguredRelease.currentPolicy.appId)
    assertFalse(unconfiguredRelease.currentPolicy.isPlacementEnabled(AdPlacement.DISCOVER_FEED))
    assertTrue(unconfiguredRelease.currentPolicy.missingConfigurationWarnings.isNotEmpty())

    val testIdInRelease = AdMobConfigProvider(
      context = null,
      isDebugBuild = false,
      buildIdentifiers = AdBuildIdentifiers(
        appId = "ca-app-pub-9876543210987654~1111111111",
        nativeDiscoverId = AdMobConfigProvider.OFFICIAL_TEST_NATIVE_AD_UNIT_ID,
        nativeBrowsingId = "ca-app-pub-9876543210987654/2222222222",
        nativeSavedId = "invalid-unit-id",
        nativeExploreId = "",
      ),
    )
    val relPolicy = testIdInRelease.currentPolicy
    assertFalse(relPolicy.isPlacementEnabled(AdPlacement.DISCOVER_FEED))
    assertTrue(relPolicy.isPlacementEnabled(AdPlacement.RECIPE_BROWSING))
    assertFalse(relPolicy.isPlacementEnabled(AdPlacement.SAVED_RECIPES))
    assertTrue(relPolicy.missingConfigurationWarnings.any { it.contains("Rejected Google test ad unit ID") })
  }

  @Test
  fun remoteConfigAppliesVersionGatesAndPersistsCacheSafely() {
    val provider = AdMobConfigProvider(
      context = context,
      isDebugBuild = true,
    )
    provider.clearRemoteConfigForReset()
    val updated = provider.applyRemoteConfig(
      MonetizationRemoteConfigWireDto(
        configVersion = 7,
        minSupportedAppVersion = "2.0.0",
        adsEnabled = true,
        enabledPlacements = listOf("discover_feed"),
        minCooldownSecondsPerPlacement = 120,
        globalMinIntervalSeconds = 30,
        maxRequestsPerSession = 5,
      ),
    )
    assertEquals(7, updated.configVersion)
    assertFalse(provider.isAppVersionSupported(updated))
    assertTrue(AdPlacement.DISCOVER_FEED in updated.enabledPlacements)
    assertFalse(AdPlacement.SAVED_RECIPES in updated.enabledPlacements)
    provider.clearRemoteConfigForReset()
  }

  @Test
  fun sdkInitializerGuaranteesSingleInitAndGracefulFailure() = runTest {
    val initCount = AtomicInteger(0)
    val configProvider = AdMobConfigProvider(context = null, isDebugBuild = true)
    val consented = AdConsentState(consentFlowCompleted = true, canRequestAds = true, personalizedAdsAllowed = true)

    val failingInit = AdSdkInitializer(
      sdkGateway = MobileAdsSdkGateway {
        initCount.incrementAndGet()
        error("GMS missing")
      },
      ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )
    assertFalse(failingInit.ensureInitializedBlocking(context, configProvider, consented))
    assertEquals(AdSdkInitStatus.FAILED_SAFE, failingInit.status.value)
    // Subsequent call does not re-trigger SDK init
    assertFalse(failingInit.ensureInitializedBlocking(context, configProvider, consented))
    assertEquals(1, initCount.get())

    val okCount = AtomicInteger(0)
    val okInit = AdSdkInitializer(
      sdkGateway = MobileAdsSdkGateway {
        okCount.incrementAndGet()
        true
      },
      ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )
    assertTrue(okInit.ensureInitializedBlocking(context, configProvider, consented))
    assertTrue(okInit.ensureInitializedBlocking(context, configProvider, consented))
    assertEquals(1, okCount.get())
  }

  @Test
  fun umpConsentLifecycleHandlesEeaPersonalizedNonPersonalizedPrivacyOptionsAndBlocks() = runTest {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val client = FakeConsentClient(
      nextGather = ConsentPlatformResult(
        canRequestAds = false,
        personalizedAdsAllowed = false,
        isPrivacyOptionsRequired = true,
        statusLabel = "Consent required",
      ),
    )
    val consentManager = AdConsentManager(context = null, client = client)

    val blockedState = consentManager.refreshConsentOnLaunch(activity)
    assertFalse(blockedState.canRequestAds)
    assertTrue(blockedState.isPrivacyOptionsRequired)

    // User opens Privacy Options and chooses non-personalized ads
    val updated = consentManager.openPrivacyOptionsForm(activity)
    assertTrue(updated.canRequestAds)
    assertFalse(updated.personalizedAdsAllowed)
    assertEquals(1, client.privacyCalls)

    // Verify IAB TCF v2 NPA parsing logic
    assertFalse(GoogleUmpConsentClient.isPersonalizedConsentGrantedFromTcf("1000000000"))
    assertFalse(GoogleUmpConsentClient.isPersonalizedConsentGrantedFromTcf("0111000000"))
    assertTrue(GoogleUmpConsentClient.isPersonalizedConsentGrantedFromTcf("1011000000"))
    assertTrue(GoogleUmpConsentClient.isPersonalizedConsentGrantedFromTcf(null))
  }

  @Test
  fun adManagerEnforcesConsentNpaCachingCooldownsAndDestroysOnCleanup() = runTest {
    var nowMs = 1_000_000L
    val configProvider = AdMobConfigProvider(context = null, isDebugBuild = true)
    val consentManager = AdConsentManager(context = null)
    val analytics = AdAnalyticsTracker { nowMs }
    val policyEngine = AdFrequencyPolicyEngine(networkChecker = { true }, clock = { nowMs })
    val sdkInit = AdSdkInitializer(
      sdkGateway = MobileAdsSdkGateway { true },
      ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )
    sdkInit.ensureInitializedBlocking(
      context,
      configProvider,
      AdConsentState(consentFlowCompleted = true, canRequestAds = true),
    )

    val createdHandles = mutableListOf<FakeAdHandle>()
    var impressionTrigger: (() -> Unit)? = null
    val loader = FakeNativeLoader { placement, adUnitId, _, onImpression ->
      impressionTrigger = onImpression
      val h = FakeAdHandle(placement = placement, adUnitId = adUnitId, loadedAtMillis = nowMs)
      createdHandles += h
      AdLoadOutcome.Success(h)
    }

    val manager = NativeAdManager(
      appContext = context,
      configProvider = configProvider,
      consentManager = consentManager,
      sdkInitializer = sdkInit,
      frequencyPolicy = policyEngine,
      analyticsTracker = analytics,
      loaderGateway = loader,
      clock = { nowMs },
    )

    // 1. Blocked before consent
    val beforeConsent = manager.loadAdIfEligibleSuspend(AdPlacement.DISCOVER_FEED, ZestoryRoutes.DISCOVER)
    assertTrue(beforeConsent is AdSlotUiState.Unavailable)
    assertEquals(AdErrorCategory.CONSENT_BLOCKED, (beforeConsent as AdSlotUiState.Unavailable).category)
    assertEquals(0, loader.calls)

    // 2. Grant consent without personalization -> requests NPA (personalizedAdsAllowed = false)
    consentManager.updateStateForTesting(
      AdConsentState(consentFlowCompleted = true, canRequestAds = true, personalizedAdsAllowed = false),
    )
    val loadedState = manager.loadAdIfEligibleSuspend(AdPlacement.DISCOVER_FEED, ZestoryRoutes.DISCOVER)
    assertTrue(loadedState is AdSlotUiState.Loaded)
    assertTrue((loadedState as AdSlotUiState.Loaded).isNonPersonalized)
    assertEquals(false, loader.lastPersonalizedFlag)
    assertEquals(1, loader.calls)
    assertEquals(0, analytics.snapshot.value.totalImpressions)

    // Real impression callback updates analytics
    impressionTrigger?.invoke()
    assertEquals(1, analytics.snapshot.value.totalImpressions)

    // 3. Repeated screen visit / recomposition within TTL reuses cached handle without duplicate requests
    nowMs += 5_000L
    val cachedState = manager.loadAdIfEligibleSuspend(AdPlacement.DISCOVER_FEED, ZestoryRoutes.DISCOVER)
    assertTrue(cachedState is AdSlotUiState.Loaded)
    assertEquals(1, loader.calls)

    // 4. Global interval blocks immediate request on another placement
    val throttledBrowsing = manager.loadAdIfEligibleSuspend(AdPlacement.RECIPE_BROWSING, ZestoryRoutes.DISCOVER)
    assertTrue(throttledBrowsing is AdSlotUiState.Unavailable)
    assertEquals(AdErrorCategory.THROTTLED, (throttledBrowsing as AdSlotUiState.Unavailable).category)

    // 5. After global interval elapses, second placement loads cleanly
    nowMs += 25_000L
    val browsingLoaded = manager.loadAdIfEligibleSuspend(AdPlacement.RECIPE_BROWSING, ZestoryRoutes.DISCOVER)
    assertTrue(browsingLoaded is AdSlotUiState.Loaded)
    assertEquals(2, loader.calls)

    // 6. Shutdown destroys all NativeAdHandles cleanly
    manager.shutdown()
    assertEquals(2, createdHandles.size)
    assertTrue(createdHandles.all { it.destroyedCount == 1 })
  }

  @Test
  fun adLoadFailureTimeoutAndOfflineNetworkCollapseGracefully() = runTest {
    var online = false
    var nowMs = 5_000_000L
    val configProvider = AdMobConfigProvider(context = null, isDebugBuild = true)
    configProvider.applyRemoteConfig(
      MonetizationRemoteConfigWireDto(
        minCooldownSecondsPerPlacement = 15,
        globalMinIntervalSeconds = 5,
        maxRetryCountPerPlacement = 1,
      ),
    )
    val consentManager = AdConsentManager(context = null).apply {
      updateStateForTesting(AdConsentState(consentFlowCompleted = true, canRequestAds = true, personalizedAdsAllowed = true))
    }
    val analytics = AdAnalyticsTracker { nowMs }
    val policyEngine = AdFrequencyPolicyEngine(networkChecker = { online }, clock = { nowMs })
    val sdkInit = AdSdkInitializer(
      sdkGateway = MobileAdsSdkGateway { true },
      ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )
    sdkInit.ensureInitializedBlocking(context, configProvider, consentManager.current)

    val loader = FakeNativeLoader { _, _, _, _ ->
      AdLoadOutcome.Failure(AdErrorCategory.NO_FILL, "No ad fill")
    }
    val manager = NativeAdManager(
      appContext = context,
      configProvider = configProvider,
      consentManager = consentManager,
      sdkInitializer = sdkInit,
      frequencyPolicy = policyEngine,
      analyticsTracker = analytics,
      loaderGateway = loader,
      clock = { nowMs },
    )

    // Offline skipped without network call
    val offline = manager.loadAdIfEligibleSuspend(AdPlacement.SAVED_RECIPES, ZestoryRoutes.SAVED)
    assertEquals(AdErrorCategory.NETWORK_UNAVAILABLE, (offline as AdSlotUiState.Unavailable).category)
    assertEquals(0, loader.calls)

    // Online -> fails NO_FILL cleanly
    online = true
    val fail1 = manager.loadAdIfEligibleSuspend(AdPlacement.SAVED_RECIPES, ZestoryRoutes.SAVED)
    assertEquals(AdErrorCategory.NO_FILL, (fail1 as AdSlotUiState.Unavailable).category)
    assertEquals(1, loader.calls)
    assertEquals(1, analytics.snapshot.value.totalFailures)

    // Test timeout mapping
    loader.onLoad = { _, _, _, _ ->
      delay(20_000L)
      AdLoadOutcome.Failure(AdErrorCategory.TIMEOUT, "timeout")
    }
    nowMs += 30_000L
    val timeoutRes = manager.loadAdIfEligibleSuspend(AdPlacement.DISCOVER_FEED, ZestoryRoutes.DISCOVER)
    assertEquals(AdErrorCategory.TIMEOUT, (timeoutRes as AdSlotUiState.Unavailable).category)
    manager.shutdown()
  }

  @Test
  fun prohibitedWorkflowsBlockAdsOnScannerCookingSafetyAuthAndConsent() {
    val prohibited = listOf(
      ZestoryRoutes.SCAN,
      ZestoryRoutes.INGREDIENT_REVIEW,
      ZestoryRoutes.guidedCooking("recipe_1"),
      ZestoryRoutes.foodSafetyWorkspace("OVERVIEW"),
      ZestoryRoutes.ACCOUNT_MANAGEMENT,
      ZestoryRoutes.CONSENT_MANAGEMENT,
      ZestoryRoutes.BACKUP_AND_RESTORE,
      ZestoryRoutes.RECIPE_DETAIL,
      "ai_generation",
      "timer_overlay",
    )
    for (route in prohibited) {
      for (placement in AdPlacement.entries) {
        assertFalse(
          "Expected $placement to be blocked on $route",
          ProhibitedAdWorkflows.isPlacementAllowedInRoute(route, placement),
        )
      }
    }
    assertTrue(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.DISCOVER, AdPlacement.DISCOVER_FEED))
    assertTrue(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.DISCOVER, AdPlacement.RECIPE_BROWSING))
    assertFalse(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.DISCOVER, AdPlacement.SAVED_RECIPES))
    assertTrue(ProhibitedAdWorkflows.isPlacementAllowedInRoute(ZestoryRoutes.SAVED, AdPlacement.SAVED_RECIPES))
  }

  @Test
  fun composeNativeAdSlotRendersAdDisclosureAndCollapsesCleanlyWhenProhibitedOrFailed() {
    var nowMs = 9_000_000L
    val configProvider = AdMobConfigProvider(context = null, isDebugBuild = true)
    val consentManager = AdConsentManager(context = null).apply {
      updateStateForTesting(AdConsentState(consentFlowCompleted = true, canRequestAds = true, personalizedAdsAllowed = true))
    }
    val analytics = AdAnalyticsTracker { nowMs }
    val policyEngine = AdFrequencyPolicyEngine(networkChecker = { true }, clock = { nowMs })
    val sdkInit = AdSdkInitializer(
      sdkGateway = MobileAdsSdkGateway { true },
      ioDispatcher = UnconfinedTestDispatcher(),
    )
    kotlinx.coroutines.runBlocking {
      sdkInit.ensureInitializedBlocking(context, configProvider, consentManager.current)
    }

    val loader = FakeNativeLoader { placement, adUnitId, _, _ ->
      AdLoadOutcome.Success(FakeAdHandle(placement = placement, adUnitId = adUnitId))
    }
    val manager = NativeAdManager(
      appContext = context,
      configProvider = configProvider,
      consentManager = consentManager,
      sdkInitializer = sdkInit,
      frequencyPolicy = policyEngine,
      analyticsTracker = analytics,
      loaderGateway = loader,
      clock = { nowMs },
    )

    val triggerRecomposition = mutableIntStateOf(0)
    composeRule.setContent {
      ZestoryTheme {
        val tick = remember { triggerRecomposition }
        if (tick.intValue >= 0) {
          ZestoryNativeAdSlot(
            placement = AdPlacement.DISCOVER_FEED,
            currentRoute = ZestoryRoutes.DISCOVER,
            adManager = manager,
          )
          // Prohibited route slot MUST stay completely empty
          ZestoryNativeAdSlot(
            placement = AdPlacement.SAVED_RECIPES,
            currentRoute = ZestoryRoutes.SCAN,
            adManager = manager,
          )
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("native_ad_slot_discover_feed").assertIsDisplayed()
    composeRule.onNodeWithTag("native_ad_badge_discover_feed").assertIsDisplayed()
    composeRule.onNodeWithText("Ad").assertIsDisplayed()
    composeRule.onNodeWithText("Fresh Herb Knife Set").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithTag("native_ad_slot_saved_recipes").fetchSemanticsNodes().isEmpty())

    // Triggering Compose recomposition must NOT issue another ad request
    triggerRecomposition.intValue = 1
    composeRule.waitForIdle()
    triggerRecomposition.intValue = 2
    composeRule.waitForIdle()
    assertEquals(1, loader.calls)
    manager.shutdown()
  }

  @Test
  fun remoteConfigCoordinatorDegradesSilentlyWhenBackendUnconfigured() = runTest {
    AppConfig.resetToDefaults()
    val provider = AdMobConfigProvider(context = null, isDebugBuild = true)
    val coordinator = AdRemoteConfigSyncCoordinator(
      configProvider = provider,
      serviceProvider = { null },
      ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )
    assertFalse(coordinator.refreshNow())
  }
}
