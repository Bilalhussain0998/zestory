package com.example.feature.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.designsystem.components.ZestoryBrandMark
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.model.DietaryTag
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

private data class OnboardingPageData(
  val title: String,
  val description: String,
  @DrawableRes val imageRes: Int,
  val stepBadge: String,
)

private val onboardingPages = listOf(
  OnboardingPageData(
    title = "What's in your kitchen?",
    description = "Scan your ingredients and discover meals you can make.",
    imageRes = R.drawable.img_hero_kitchen,
    stepBadge = "Scan",
  ),
  OnboardingPageData(
    title = "Smart food recognition",
    description = "Select detected ingredients and add anything manually.",
    imageRes = R.drawable.img_dish_harvest_bowl,
    stepBadge = "Review",
  ),
  OnboardingPageData(
    title = "Discover your next meal",
    description = "Explore dishes, visualize meals, and create AI-powered recipes.",
    imageRes = R.drawable.img_dish_herb_salmon,
    stepBadge = "Cook",
  ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
  viewModel: OnboardingViewModel,
  onNavigateToHome: () -> Unit,
) {
  val pagerState = rememberPagerState(pageCount = { onboardingPages.size })
  val coroutineScope = rememberCoroutineScope()
  val selectedPrefs by viewModel.selectedQuickPreferences.collectAsStateWithLifecycle()
  val motion = LocalZestoryMotionConfig.current
  val reducedMotion = motion.isReducedMotion

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 580.dp)
          .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Top Brand Row + Skip
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            ZestoryBrandMark(size = 38.dp, cornerRadius = 10.dp)
            Spacer(Modifier.width(10.dp))
            Column {
              Text(
                text = "Zestory",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
              )
              Text(
                text = "Scan. Discover. Cook.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          TextButton(
            onClick = { viewModel.skipOnboarding(onNavigateToHome) },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("onboarding_skip_button"),
          ) {
            Text(
              text = "Skip",
              style = MaterialTheme.typography.labelLarge,
              color = ZestoryForestGreen,
            )
          }
        }

        Spacer(Modifier.height(16.dp))

        HorizontalPager(
          state = pagerState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) { pageIndex ->
          val page = onboardingPages[pageIndex]
          val scrollState = rememberScrollState()
          val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
            .coerceIn(-1f, 1f)
          val absOffset = pageOffset.absoluteValue
          Column(
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(scrollState)
              .graphicsLayer {
                if (!motion.isReducedMotion) {
                  alpha = (1f - absOffset * 0.28f).coerceIn(0.65f, 1f)
                }
              },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(28.dp)),
            ) {
              Image(
                painter = painterResource(id = page.imageRes),
                contentDescription = page.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .fillMaxSize()
                  .graphicsLayer {
                    if (motion.allowParallax) {
                      scaleX = 1.06f - absOffset * 0.04f
                      scaleY = 1.06f - absOffset * 0.04f
                      translationX = pageOffset * 42f
                    }
                  },
              )
              Surface(
                shape = RoundedCornerShape(50),
                color = ZestoryForestGreen.copy(alpha = 0.92f),
                modifier = Modifier
                  .align(Alignment.TopStart)
                  .padding(14.dp)
                  .graphicsLayer {
                    if (motion.allowParallax) {
                      translationX = pageOffset * -18f
                    }
                  },
              ) {
                Text(
                  text = page.stepBadge,
                  style = MaterialTheme.typography.labelMedium,
                  color = Color.White,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
              }
            }

            Spacer(Modifier.height(28.dp))

            Text(
              text = page.title,
              style = MaterialTheme.typography.headlineLarge,
              color = MaterialTheme.colorScheme.onBackground,
              textAlign = TextAlign.Center,
              modifier = Modifier
                .semantics { heading() }
                .graphicsLayer {
                  if (motion.allowParallax) {
                    translationX = pageOffset * 20f
                  }
                },
            )
            Spacer(Modifier.height(12.dp))
            Text(
              text = page.description,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )

            // Optional cooking preferences on screen 3 (never compulsory, never asks for camera permission)
            if (pageIndex == onboardingPages.lastIndex) {
              Spacer(Modifier.height(20.dp))
              Text(
                text = "Optional cooking preferences (you can skip or change anytime)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              Spacer(Modifier.height(10.dp))
              val quickTags = listOf(
                DietaryTag.QUICK,
                DietaryTag.HEALTHY,
                DietaryTag.VEGETARIAN,
                DietaryTag.VEGAN,
                DietaryTag.GLUTEN_FREE,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                quickTags.forEach { tag ->
                  val selected = tag in selectedPrefs
                  FilterChip(
                    selected = selected,
                    onClick = { viewModel.togglePreference(tag) },
                    label = { Text(tag.label) },
                    leadingIcon = if (selected) {
                      {
                        Icon(
                          imageVector = Icons.Outlined.Check,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ZestoryLeafGreenContainer,
                      selectedLabelColor = ZestoryForestGreen,
                      selectedLeadingIconColor = ZestoryForestGreen,
                    ),
                    modifier = Modifier.testTag("onboarding_pref_${tag.name}"),
                  )
                }
              }
            }
          }
        }

        // Page Indicators
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .semantics {
              contentDescription = "Page ${pagerState.currentPage + 1} of ${onboardingPages.size}"
            }
            .padding(vertical = 16.dp),
        ) {
          repeat(onboardingPages.size) { idx ->
            val active = pagerState.currentPage == idx
            val pillWidth by animateDpAsState(
              targetValue = if (active) 24.dp else 8.dp,
              animationSpec = motion.snappySpring(),
              label = "onboardingDotW_$idx",
            )
            val pillColor by animateColorAsState(
              targetValue = if (active) ZestoryForestGreen else ZestoryLeafGreen.copy(alpha = 0.4f),
              animationSpec = motion.shortTween(),
              label = "onboardingDotColor_$idx",
            )
            Box(
              modifier = Modifier
                .height(8.dp)
                .width(pillWidth)
                .clip(CircleShape)
                .background(pillColor),
            )
          }
        }

        // Primary Action Button
        val isLastPage = pagerState.currentPage == onboardingPages.lastIndex
        val ctaInteraction = remember { MutableInteractionSource() }
        Button(
          onClick = {
            if (isLastPage) {
              viewModel.finishOnboarding(onNavigateToHome)
            } else {
              val next = pagerState.currentPage + 1
              coroutineScope.launch {
                if (reducedMotion) pagerState.scrollToPage(next) else pagerState.animateScrollToPage(next)
              }
            }
          },
          interactionSource = ctaInteraction,
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .zestoryPressScale(ctaInteraction)
            .testTag(if (isLastPage) "onboarding_get_started_button" else "onboarding_next_button"),
          shape = RoundedCornerShape(16.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = ZestoryForestGreen,
            contentColor = Color.White,
          ),
        ) {
          AnimatedContent(
            targetState = isLastPage,
            transitionSpec = { motion.statusContentTransform() },
            label = "onboardingCtaLabel",
          ) { last ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = if (last) "Get Started" else "Next",
                style = MaterialTheme.typography.titleMedium,
              )
              Spacer(Modifier.width(8.dp))
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
        Spacer(Modifier.height(8.dp))
      }
    }
  }
}
