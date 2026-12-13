package com.example

import android.os.Looper
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 34])
class ZestoryStartupAndMigrationTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun freshInstallLaunchOnboardingAndNavigateMainAndSecurityScreensWithoutCrash() {
    val threadExceptions = CopyOnWriteArrayList<Throwable>()
    val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, t -> threadExceptions.add(t) }
    try {
      composeRule.waitForIdle()

      composeRule.waitUntil(timeoutMillis = 10_000) {
        composeRule.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty() ||
          composeRule.onAllNodesWithTag("home_scan_food_button").fetchSemanticsNodes().isNotEmpty()
      }
      if (composeRule.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty()) {
        composeRule.onNodeWithTag("onboarding_skip_button").performClick()
      }

      composeRule.waitUntil(timeoutMillis = 10_000) {
        composeRule.onAllNodesWithTag("home_scan_food_button").fetchSemanticsNodes().isNotEmpty()
      }

      composeRule.onNodeWithTag("bottom_nav_discover").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("bottom_nav_saved").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("bottom_nav_profile").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("profile_list")
        .performScrollToNode(hasTestTag("profile_open_privacy_dashboard_button"))
      composeRule.onNodeWithTag("profile_open_privacy_dashboard_button").performClick()
      composeRule.waitForIdle()

      composeRule.waitUntil(timeoutMillis = 5_000) {
        composeRule.onAllNodesWithTag("privacy_open_consents_btn").fetchSemanticsNodes().isNotEmpty()
      }
      composeRule.onNodeWithTag("privacy_open_consents_btn").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("consent_mgmt_back").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("privacy_dashboard_list")
        .performScrollToNode(hasTestTag("privacy_open_security_btn"))
      composeRule.onNodeWithTag("privacy_open_security_btn").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("security_center_back").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("privacy_dashboard_back").performClick()
      composeRule.waitForIdle()

      composeRule.onNodeWithTag("bottom_nav_home").performClick()
      composeRule.waitForIdle()

      assertTrue("Uncaught exceptions: $threadExceptions", threadExceptions.isEmpty())
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(prevHandler)
    }
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 34])
class ZestoryReturningLaunchTest {

  @Test
  fun returningUserLaunchDirectlyToHomeWithoutCrash() {
    val threadExceptions = CopyOnWriteArrayList<Throwable>()
    val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, t -> threadExceptions.add(t) }
    try {
      val app = ApplicationProvider.getApplicationContext<ZestoryApplication>()
      runBlocking {
        app.container.preferencesStore.setOnboardingCompleted(true)
      }
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        scenario.onActivity { activity ->
          assertNotNull(activity)
        }
      }
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      app.onTerminate()
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      assertTrue("Uncaught exceptions: $threadExceptions", threadExceptions.isEmpty())
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(prevHandler)
    }
  }
}
