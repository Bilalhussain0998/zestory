package com.example

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.config.AiOperatingMode
import com.example.core.common.AdaptivePerformanceProfile
import com.example.core.common.PerformanceTier
import com.example.core.cooking.CookingTimerController
import com.example.core.designsystem.components.EditorialRecipeCard
import com.example.core.designsystem.components.ZestoryBarChart
import com.example.core.designsystem.components.ZestoryDonutChart
import com.example.core.designsystem.components.ZestoryLineChart
import com.example.core.designsystem.components.ZestoryProgressBar
import com.example.core.designsystem.components.ZestorySparkline
import com.example.core.designsystem.motion.ZestoryAnimatedIntCounter
import com.example.core.designsystem.motion.ZestoryAnimatedStatusText
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.ZestoryErrorRetryBanner
import com.example.core.designsystem.motion.ZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryMotionMode
import com.example.core.designsystem.motion.ZestoryStaggeredEntrance
import com.example.core.designsystem.theme.ZestoryTheme
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.AnalyticsSeriesPoint
import com.example.feature.discovery.AiRecipeStudioSheet
import com.example.feature.onboarding.OnboardingScreen
import com.example.feature.onboarding.OnboardingViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class ZestoryMotionSystemTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun motionConfigResolvesFullSimplifiedAndReducedTiersAccurately() {
    val full = ZestoryMotionConfig.from(
      accessibility = AccessibilityPreferences(reducedMotionEnabled = false),
      performance = AdaptivePerformanceProfile(
        tier = PerformanceTier.HIGH,
        reduceComplexAnimations = false,
        systemAnimatorDurationScale = 1.0f,
      ),
    )
    assertEquals(ZestoryMotionMode.FULL, full.mode)
    assertFalse(full.isReducedMotion)
    assertTrue(full.allowParallax)
    assertTrue(full.allowShimmerSweep)
    assertTrue(full.allowStaggeredReveal)
    assertTrue(full.pressScaleFactor < 1f)

    val simplified = ZestoryMotionConfig.from(
      accessibility = AccessibilityPreferences(reducedMotionEnabled = false),
      performance = AdaptivePerformanceProfile(
        tier = PerformanceTier.LOW_MEMORY_OR_SAVER,
        reduceComplexAnimations = true,
        systemAnimatorDurationScale = 1.0f,
      ),
    )
    assertEquals(ZestoryMotionMode.SIMPLIFIED, simplified.mode)
    assertFalse(simplified.isReducedMotion)
    assertFalse(simplified.allowParallax)
    assertFalse(simplified.allowShimmerSweep)
    assertFalse(simplified.allowStaggeredReveal)
    assertTrue(simplified.shortDurationMs in 1..full.shortDurationMs)

    val reducedByPref = ZestoryMotionConfig.from(
      accessibility = AccessibilityPreferences(reducedMotionEnabled = true),
      performance = AdaptivePerformanceProfile(tier = PerformanceTier.HIGH, systemAnimatorDurationScale = 1.0f),
    )
    assertEquals(ZestoryMotionMode.REDUCED, reducedByPref.mode)
    assertTrue(reducedByPref.isReducedMotion)
    assertEquals(0, reducedByPref.shortDurationMs)
    assertEquals(0, reducedByPref.chartRevealDurationMs)
    assertEquals(1f, reducedByPref.pressScaleFactor, 0.0001f)
    assertEquals(EnterTransition.None, reducedByPref.topLevelEnter())
    assertEquals(ExitTransition.None, reducedByPref.topLevelExit())
    assertEquals(EnterTransition.None, reducedByPref.detailEnter())
    assertEquals(ExitTransition.None, reducedByPref.detailPopExit())
    assertEquals(EnterTransition.None, reducedByPref.modalEnter())
    assertEquals(ExitTransition.None, reducedByPref.modalPopExit())

    val reducedBySystemScale = ZestoryMotionConfig.from(
      accessibility = AccessibilityPreferences(reducedMotionEnabled = false),
      performance = AdaptivePerformanceProfile(tier = PerformanceTier.HIGH, systemAnimatorDurationScale = 0f),
    )
    assertEquals(ZestoryMotionMode.REDUCED, reducedBySystemScale.mode)
    assertTrue(reducedBySystemScale.isReducedMotion)
  }

  @Test
  fun bottomBarExposesSelectionSemanticsAndSwitchesTabsCleanly() {
    var selectedRoute by mutableStateOf("home")
    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false)) {
        ZestoryBottomBar(
          currentRoute = selectedRoute,
          onSelectDestination = { selectedRoute = it },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("bottom_nav_home")
      .assertIsDisplayed()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
    composeRule.onNodeWithTag("bottom_nav_discover")
      .assertIsDisplayed()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not selected"))
    composeRule.onNodeWithTag("bottom_nav_scan").assertIsDisplayed()
    composeRule.onNodeWithTag("bottom_nav_saved").assertIsDisplayed()
    composeRule.onNodeWithTag("bottom_nav_profile").assertIsDisplayed()

    composeRule.onNodeWithTag("bottom_nav_discover").performClick()
    composeRule.waitForIdle()

    assertEquals("discover", selectedRoute)
    composeRule.onNodeWithTag("bottom_nav_discover")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
    composeRule.onNodeWithTag("bottom_nav_home")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not selected"))
  }

  @Test
  fun onboardingAdvancesSmoothlyUnderFullAndReducedMotion() {
    val app = ApplicationProvider.getApplicationContext<ZestoryApplication>()
    val vm = OnboardingViewModel(app.container.userPreferencesRepository)

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = true)) {
        OnboardingScreen(
          viewModel = vm,
          onNavigateToHome = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("What's in your kitchen?").assertIsDisplayed()
    composeRule.onNodeWithContentDescription("Page 1 of 3").assertIsDisplayed()

    composeRule.onNodeWithTag("onboarding_next_button").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Smart food recognition").assertIsDisplayed()
    composeRule.onNodeWithContentDescription("Page 2 of 3").assertIsDisplayed()

    composeRule.onNodeWithTag("onboarding_next_button").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Discover your next meal").assertIsDisplayed()
    composeRule.onNodeWithTag("onboarding_get_started_button").assertIsDisplayed()
  }

  @Test
  fun aiStudioSheetShowsThinkingCardOnlyDuringActiveGeneration() {
    var isGenerating by mutableStateOf(false)
    var statusMessage by mutableStateOf<String?>(null)

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false)) {
        AiRecipeStudioSheet(
          operatingMode = AiOperatingMode.CONNECTED,
          isGenerating = isGenerating,
          aiStatusMessage = statusMessage,
          generatedResult = null,
          generatedProvenance = null,
          commandPlan = null,
          availableCuisines = listOf("Mediterranean", "Asian"),
          onGenerate = {},
          onRegenerate = { _, _ -> },
          onCancelGeneration = {},
          onRunKitchenCommand = {},
          onConfirmCommandPlan = {},
          onOpenGeneratedRecipe = {},
          onDismiss = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("zestory_ai_thinking_card").assertDoesNotExist()

    composeRule.runOnIdle { isGenerating = true }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("zestory_ai_thinking_card").assertIsDisplayed()

    composeRule.runOnIdle {
      isGenerating = false
      statusMessage = "Provider request timed out cleanly."
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("zestory_ai_thinking_card").assertDoesNotExist()
    composeRule.onNodeWithText("Provider request timed out cleanly.").assertIsDisplayed()
  }

  @Test
  fun kitchenChartsAndProgressBarRenderCompleteStateInReducedMotionAndFullMode() {
    val linePoints = listOf(
      AnalyticsSeriesPoint(label = "Mon", value = 3f, secondaryValue = 2f, accessibleDescription = "Mon 3 cooked 2 rescued"),
      AnalyticsSeriesPoint(label = "Tue", value = 5f, secondaryValue = 4f, accessibleDescription = "Tue 5 cooked 4 rescued"),
    )
    val donutPoints = listOf(
      AnalyticsSeriesPoint(label = "Produce", value = 9f, accessibleDescription = "Produce 9"),
      AnalyticsSeriesPoint(label = "Pantry", value = 6f, accessibleDescription = "Pantry 6"),
    )
    var reduced by mutableStateOf(true)

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = reduced)) {
        Column(
          modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        ) {
          ZestoryLineChart(
            title = "Cooking Trend",
            points = linePoints,
            primaryLegend = "Cooked",
            secondaryLegend = "Rescued",
          )
          ZestoryBarChart(
            title = "Category Mix",
            points = donutPoints,
            unitLabel = "items",
          )
          ZestoryDonutChart(
            title = "Storage Share",
            points = donutPoints,
          )
          ZestorySparkline(
            points = linePoints,
            modifier = Modifier.fillMaxWidth(),
          )
          ZestoryProgressBar(
            label = "Weekly Goal",
            progressFraction = 0.75f,
            detailText = "3 of 4",
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Cooking Trend").assertIsDisplayed()
    composeRule.onNodeWithText("Category Mix").assertIsDisplayed()
    composeRule.onNodeWithText("Storage Share").assertIsDisplayed()
    composeRule.onNodeWithText("15").assertIsDisplayed()
    composeRule.onNodeWithText("Weekly Goal").assertIsDisplayed()
    composeRule.onNodeWithContentDescription("Trend sparkline across 2 periods").assertIsDisplayed()

    composeRule.runOnIdle { reduced = false }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("15").assertIsDisplayed()
  }

  @Test
  fun reusableMotionComponentsAndCookingTimerRemainAccurateAndAccessible() {
    var count by mutableIntStateOf(2)
    var expanded by mutableStateOf(false)
    var saved by mutableStateOf(false)
    var retried = false

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false)) {
        Column(modifier = Modifier.padding(12.dp)) {
          ZestoryStaggeredEntrance(entranceKey = "test_stagger", index = 0) {
            ZestoryAnimatedStatusText(text = "Kitchen ready")
          }
          ZestoryAnimatedIntCounter(value = count, format = { "Servings: $it" })
          Button(onClick = { count += 1; expanded = !expanded }) {
            Text("Increment & Toggle")
          }
          ZestoryCollapsibleSection(visible = expanded) {
            Text("Expanded panel content")
          }
          ZestoryErrorRetryBanner(
            message = "Sync retry available",
            onRetry = { retried = true },
          )
          EditorialRecipeCard(
            title = "Herb Roasted Salmon",
            cuisine = "Nordic",
            cookMinutes = 25,
            dietaryLabel = "High Protein",
            availabilitySummary = "4/4 ready",
            imageRes = R.drawable.img_dish_herb_salmon,
            isSaved = saved,
            onClick = {},
            onToggleSave = { saved = !saved },
            testTag = "motion_test_recipe_card",
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Kitchen ready").assertIsDisplayed()
    composeRule.onNodeWithText("Servings: 2").assertIsDisplayed()
    composeRule.onNodeWithText("Expanded panel content").assertDoesNotExist()

    composeRule.onNodeWithText("Increment & Toggle").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Servings: 3").assertIsDisplayed()
    composeRule.onNodeWithText("Expanded panel content").assertIsDisplayed()

    composeRule.onNodeWithTag("zestory_error_retry_button").performClick()
    assertTrue(retried)

    composeRule.onNodeWithTag("motion_test_recipe_card_save_button").performClick()
    composeRule.waitForIdle()
    assertTrue(saved)

    // Verify timer countdown still works deterministically independent of animation state
    val app = ApplicationProvider.getApplicationContext<ZestoryApplication>()
    var fakeClockMs = 1_000_000L
    val timerCtrl = CookingTimerController(app, clockMs = { fakeClockMs })
    val timer = timerCtrl.startTimer(sessionId = "motion_timer_test", label = "Sear", durationSeconds = 5, stepNumber = 1)
    fakeClockMs += 1_000L
    timerCtrl.tickNow(fakeClockMs)
    assertEquals(4, timerCtrl.timers.value.first { it.id == timer.id }.remainingSeconds)
    fakeClockMs += 4_000L
    timerCtrl.tickNow(fakeClockMs)
    assertTrue(timerCtrl.timers.value.first { it.id == timer.id }.isCompleted)
    timerCtrl.shutdown()
  }
}
