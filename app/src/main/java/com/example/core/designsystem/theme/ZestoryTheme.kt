package com.example.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.common.AdaptivePerformanceProfile
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryMotionConfig
import com.example.core.model.AccessibilityPreferences
import com.example.core.visualization.FoodVisualizationProvider
import com.example.core.visualization.VisualizationPreferences

val ZestoryShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class ZestorySpacing(
  val xxs: Dp = 4.dp,
  val xs: Dp = 8.dp,
  val sm: Dp = 12.dp,
  val md: Dp = 16.dp,
  val lg: Dp = 24.dp,
  val xl: Dp = 32.dp,
)

val LocalZestorySpacing = staticCompositionLocalOf { ZestorySpacing() }
val LocalAccessibilityPreferences = staticCompositionLocalOf { AccessibilityPreferences() }
val LocalMinTouchTargetDp = staticCompositionLocalOf { 48.dp }
val LocalPerformanceProfile = staticCompositionLocalOf { AdaptivePerformanceProfile() }
val LocalVisualizationPreferences = staticCompositionLocalOf { VisualizationPreferences() }
val LocalFoodVisualizationProvider = staticCompositionLocalOf<FoodVisualizationProvider?> { null }

private val ZestoryLightColorScheme = lightColorScheme(
  primary = ZestoryForestGreen,
  onPrimary = Color.White,
  primaryContainer = ZestoryForestGreenSoft,
  onPrimaryContainer = ZestoryForestGreenDeep,
  secondary = ZestoryLeafGreen,
  onSecondary = ZestoryCharcoal,
  secondaryContainer = ZestoryLeafGreenContainer,
  onSecondaryContainer = ZestoryForestGreenDeep,
  tertiary = ZestoryLeafGreenDark,
  onTertiary = Color.White,
  background = ZestoryWarmIvory,
  onBackground = ZestoryCharcoal,
  surface = ZestoryWarmSurface,
  onSurface = ZestoryCharcoal,
  surfaceVariant = ZestoryWarmSurfaceVariant,
  onSurfaceVariant = ZestoryMutedText,
  outline = ZestoryWarmOutline,
  outlineVariant = ZestoryWarmSurfaceVariant,
  error = ZestoryError,
  onError = Color.White,
  errorContainer = ZestoryErrorContainer,
  onErrorContainer = ZestoryError,
)

private val ZestoryHighContrastLightColorScheme = lightColorScheme(
  primary = Color(0xFF0A2E1E),
  onPrimary = Color.White,
  primaryContainer = Color(0xFFD6EAE0),
  onPrimaryContainer = Color(0xFF061E13),
  secondary = Color(0xFF3E700B),
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFDFF2C9),
  onSecondaryContainer = Color(0xFF0A2E1E),
  tertiary = Color(0xFF14422C),
  onTertiary = Color.White,
  background = Color(0xFFFFFFFF),
  onBackground = Color(0xFF0D110D),
  surface = Color(0xFFFFFFFF),
  onSurface = Color(0xFF0D110D),
  surfaceVariant = Color(0xFFE6E3D8),
  onSurfaceVariant = Color(0xFF232B23),
  outline = Color(0xFF2D3A2F),
  outlineVariant = Color(0xFF5A655A),
  error = Color(0xFF8C0E0A),
  onError = Color.White,
  errorContainer = Color(0xFFFCEAE8),
  onErrorContainer = Color(0xFF8C0E0A),
)

private val ZestoryDarkColorScheme = darkColorScheme(
  primary = ZestoryLeafGreen,
  onPrimary = ZestoryForestGreenDeep,
  primaryContainer = ZestoryForestGreen,
  onPrimaryContainer = Color.White,
  secondary = ZestoryLeafGreen,
  onSecondary = ZestoryCharcoal,
  secondaryContainer = ZestoryForestGreenDeep,
  onSecondaryContainer = ZestoryLeafGreenContainer,
  background = ZestoryDarkBackground,
  onBackground = ZestoryDarkText,
  surface = ZestoryDarkSurface,
  onSurface = ZestoryDarkText,
  surfaceVariant = ZestoryDarkSurfaceVariant,
  onSurfaceVariant = ZestoryDarkMutedText,
  outline = Color(0xFF3A473E),
  error = Color(0xFFF2B8B5),
  onError = Color(0xFF601410),
)

private val ZestoryHighContrastDarkColorScheme = darkColorScheme(
  primary = Color(0xFFB4F170),
  onPrimary = Color(0xFF051A0F),
  primaryContainer = Color(0xFF1D5D40),
  onPrimaryContainer = Color.White,
  secondary = Color(0xFFB4F170),
  onSecondary = Color(0xFF051A0F),
  background = Color(0xFF050806),
  onBackground = Color(0xFFFFFFFF),
  surface = Color(0xFF0E1410),
  onSurface = Color(0xFFFFFFFF),
  surfaceVariant = Color(0xFF1E2A22),
  onSurfaceVariant = Color(0xFFE8EFE8),
  outline = Color(0xFF9EB3A2),
  error = Color(0xFFFFB4AB),
  onError = Color(0xFF370604),
)

private fun TextStyle.scaleBy(factor: Float): TextStyle =
  copy(
    fontSize = fontSize * factor,
    lineHeight = lineHeight * factor,
  )

fun scaledZestoryTypography(scaleFactor: Float): Typography {
  val safe = scaleFactor.coerceIn(0.85f, 1.35f)
  if (safe == 1.0f) return ZestoryTypography
  return Typography(
    displayLarge = ZestoryTypography.displayLarge.scaleBy(safe),
    headlineLarge = ZestoryTypography.headlineLarge.scaleBy(safe),
    headlineMedium = ZestoryTypography.headlineMedium.scaleBy(safe),
    headlineSmall = ZestoryTypography.headlineSmall.scaleBy(safe),
    titleLarge = ZestoryTypography.titleLarge.scaleBy(safe),
    titleMedium = ZestoryTypography.titleMedium.scaleBy(safe),
    titleSmall = ZestoryTypography.titleSmall.scaleBy(safe),
    bodyLarge = ZestoryTypography.bodyLarge.scaleBy(safe),
    bodyMedium = ZestoryTypography.bodyMedium.scaleBy(safe),
    bodySmall = ZestoryTypography.bodySmall.scaleBy(safe),
    labelLarge = ZestoryTypography.labelLarge.scaleBy(safe),
    labelMedium = ZestoryTypography.labelMedium.scaleBy(safe),
    labelSmall = ZestoryTypography.labelSmall.scaleBy(safe),
  )
}

@Composable
fun ZestoryTheme(
  darkTheme: Boolean = false,
  accessibilityPreferences: AccessibilityPreferences = AccessibilityPreferences(),
  performanceProfile: AdaptivePerformanceProfile = AdaptivePerformanceProfile(),
  visualizationPreferences: VisualizationPreferences = VisualizationPreferences(),
  foodVisualizationProvider: FoodVisualizationProvider? = null,
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
    darkTheme && accessibilityPreferences.highContrastEnabled -> ZestoryHighContrastDarkColorScheme
    darkTheme -> ZestoryDarkColorScheme
    accessibilityPreferences.highContrastEnabled -> ZestoryHighContrastLightColorScheme
    else -> ZestoryLightColorScheme
  }
  val typography = scaledZestoryTypography(accessibilityPreferences.textScaleFactor)
  val minTouch = if (accessibilityPreferences.largerTouchTargetsEnabled) 56.dp else 48.dp
  val motionConfig = ZestoryMotionConfig.from(accessibilityPreferences, performanceProfile)

  CompositionLocalProvider(
    LocalZestorySpacing provides ZestorySpacing(),
    LocalAccessibilityPreferences provides accessibilityPreferences,
    LocalMinTouchTargetDp provides minTouch,
    LocalPerformanceProfile provides performanceProfile,
    LocalZestoryMotionConfig provides motionConfig,
    LocalVisualizationPreferences provides visualizationPreferences,
    LocalFoodVisualizationProvider provides foodVisualizationProvider,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = typography,
      shapes = ZestoryShapes,
      content = content,
    )
  }
}
