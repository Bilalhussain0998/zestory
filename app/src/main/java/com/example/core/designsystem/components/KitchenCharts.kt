package com.example.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryError
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenDark
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestorySuccess
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.designsystem.theme.ZestoryWarmSurfaceVariant
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.model.AnalyticsSeriesPoint
import com.example.core.model.DataCompletenessLevel
import com.example.core.model.MetricNature
import com.example.core.model.TransparentMetric
import kotlin.math.max
import kotlin.math.roundToInt

private val chartPalette = listOf(
  ZestoryForestGreen,
  ZestoryLeafGreenDark,
  ZestoryWarning,
  Color(0xFF3E7CB1),
  Color(0xFF7B5EA7),
  ZestoryError,
)

@Composable
fun ZestoryLineChart(
  title: String,
  points: List<AnalyticsSeriesPoint>,
  primaryLegend: String,
  secondaryLegend: String? = null,
  unitLabel: String = "",
  emptyMessage: String = "Not enough recorded points in this date range yet.",
  modifier: Modifier = Modifier,
) {
  val semanticSummary = if (points.isEmpty()) {
    "$title: $emptyMessage"
  } else {
    "$title: ${points.joinToString { it.accessibleDescription }}"
  }
  Column(
    modifier = modifier
      .fillMaxWidth()
      .semantics { contentDescription = semanticSummary },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      if (unitLabel.isNotBlank()) {
        Text(unitLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    Spacer(Modifier.height(6.dp))
    if (points.isEmpty() || points.all { it.value == 0f && (it.secondaryValue ?: 0f) == 0f }) {
      ChartEmptyState(emptyMessage)
      return@Column
    }

    val motion = LocalZestoryMotionConfig.current
    val revealProgress = remember(points.size, motion.isReducedMotion) {
      Animatable(if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) 1f else 0f)
    }
    LaunchedEffect(points.size, motion.chartRevealDurationMs, motion.isReducedMotion) {
      if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) {
        revealProgress.snapTo(1f)
      } else {
        revealProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = motion.chartRevealDurationMs, easing = motion.easingEmphasized),
        )
      }
    }

    val maxVal = max(
      1f,
      points.maxOf { max(it.value, it.secondaryValue ?: 0f) },
    )

    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(132.dp)
        .padding(vertical = 6.dp),
    ) {
      val leftPad = 12.dp.toPx()
      val rightPad = 12.dp.toPx()
      val topPad = 10.dp.toPx()
      val bottomPad = 12.dp.toPx()
      val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
      val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
      val revealFraction = revealProgress.value.coerceIn(0f, 1f)

      // Subtle baseline guides
      for (i in 0..2) {
        val y = topPad + plotH * (i / 2f)
        drawLine(
          color = ZestoryWarmOutline.copy(alpha = 0.55f),
          start = Offset(leftPad, y),
          end = Offset(leftPad + plotW, y),
          strokeWidth = 1.dp.toPx(),
        )
      }

      val stepX = if (points.size <= 1) 0f else plotW / (points.size - 1)
      val primaryPath = Path()
      val secondaryPath = Path()
      var hasSecondary = false

      points.forEachIndexed { index, pt ->
        val x = if (points.size == 1) leftPad + plotW / 2f else leftPad + index * stepX
        val y1 = topPad + plotH * (1f - (pt.value / maxVal).coerceIn(0f, 1f))
        if (index == 0) primaryPath.moveTo(x, y1) else primaryPath.lineTo(x, y1)

        pt.secondaryValue?.let { sec ->
          hasSecondary = true
          val y2 = topPad + plotH * (1f - (sec / maxVal).coerceIn(0f, 1f))
          if (index == 0) secondaryPath.moveTo(x, y2) else secondaryPath.lineTo(x, y2)
        }
      }

      val revealRight = leftPad + (plotW + rightPad) * revealFraction
      clipRect(left = 0f, top = 0f, right = revealRight.coerceAtLeast(leftPad), bottom = size.height) {
        if (points.size > 1) {
          drawPath(
            path = primaryPath,
            color = ZestoryForestGreen,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          if (hasSecondary) {
            drawPath(
              path = secondaryPath,
              color = ZestoryLeafGreenDark,
              style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
          }
        }

        points.forEachIndexed { index, pt ->
          val x = if (points.size == 1) leftPad + plotW / 2f else leftPad + index * stepX
          val y1 = topPad + plotH * (1f - (pt.value / maxVal).coerceIn(0f, 1f))
          drawCircle(color = ZestoryForestGreen, radius = 4.dp.toPx() * revealFraction, center = Offset(x, y1))
          pt.secondaryValue?.let { sec ->
            val y2 = topPad + plotH * (1f - (sec / maxVal).coerceIn(0f, 1f))
            drawCircle(color = ZestoryLeafGreenDark, radius = 3.5.dp.toPx() * revealFraction, center = Offset(x, y2))
          }
        }
      }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      points.forEach { pt ->
        Text(
          text = pt.label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
      LegendDotLabel(ZestoryForestGreen, primaryLegend)
      if (secondaryLegend != null) {
        LegendDotLabel(ZestoryLeafGreenDark, secondaryLegend)
      }
    }
  }
}

@Composable
fun ZestoryBarChart(
  title: String,
  points: List<AnalyticsSeriesPoint>,
  unitLabel: String = "",
  emptyMessage: String = "No recorded items to chart in this filter.",
  modifier: Modifier = Modifier,
) {
  val semanticSummary = if (points.isEmpty()) "$title: $emptyMessage" else "$title: ${points.joinToString { it.accessibleDescription }}"
  Column(
    modifier = modifier
      .fillMaxWidth()
      .semantics { contentDescription = semanticSummary },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      if (unitLabel.isNotBlank()) {
        Text(unitLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    Spacer(Modifier.height(6.dp))
    if (points.isEmpty() || points.all { it.value <= 0f }) {
      ChartEmptyState(emptyMessage)
      return@Column
    }

    val motion = LocalZestoryMotionConfig.current
    val revealProgress = remember(points.size, motion.isReducedMotion) {
      Animatable(if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) 1f else 0f)
    }
    LaunchedEffect(points.size, motion.chartRevealDurationMs, motion.isReducedMotion) {
      if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) {
        revealProgress.snapTo(1f)
      } else {
        revealProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = motion.chartRevealDurationMs, easing = motion.easingEmphasized),
        )
      }
    }

    val maxVal = max(1f, points.maxOf { it.value })
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(124.dp)
        .padding(top = 6.dp, bottom = 4.dp),
    ) {
      val slotW = size.width / points.size
      val barW = (slotW * 0.56f).coerceIn(10.dp.toPx(), 40.dp.toPx())
      val baselineY = size.height - 4.dp.toPx()
      val scaleFactor = revealProgress.value.coerceIn(0f, 1f)
      drawLine(
        color = ZestoryWarmOutline,
        start = Offset(0f, baselineY),
        end = Offset(size.width, baselineY),
        strokeWidth = 1.dp.toPx(),
      )
      points.forEachIndexed { index, pt ->
        val h = ((pt.value / maxVal).coerceIn(0f, 1f)) * (baselineY - 6.dp.toPx()) * scaleFactor
        val left = index * slotW + (slotW - barW) / 2f
        val top = baselineY - h
        val color = chartPalette[index % chartPalette.size]
        drawRoundRect(
          color = color,
          topLeft = Offset(left, top),
          size = Size(barW, h.coerceAtLeast(3.dp.toPx())),
          cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        )
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
      points.forEach { pt ->
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
          Text(
            text = if (pt.value % 1f == 0f) pt.value.toInt().toString() else String.format("%.1f", pt.value),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = pt.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
fun ZestoryDonutChart(
  title: String,
  points: List<AnalyticsSeriesPoint>,
  emptyMessage: String = "No breakdown data available.",
  modifier: Modifier = Modifier,
) {
  val total = points.sumOf { it.value.toDouble() }.toFloat()
  val semanticSummary = if (points.isEmpty() || total <= 0f) "$title: $emptyMessage" else "$title: ${points.joinToString { it.accessibleDescription }}"
  Column(
    modifier = modifier
      .fillMaxWidth()
      .semantics { contentDescription = semanticSummary },
  ) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    if (points.isEmpty() || total <= 0f) {
      ChartEmptyState(emptyMessage)
      return@Column
    }

    val motion = LocalZestoryMotionConfig.current
    val sweepProgress = remember(points.size, total, motion.isReducedMotion) {
      Animatable(if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) 1f else 0f)
    }
    LaunchedEffect(points.size, total, motion.chartRevealDurationMs, motion.isReducedMotion) {
      if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) {
        sweepProgress.snapTo(1f)
      } else {
        sweepProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = motion.chartRevealDurationMs, easing = motion.easingEmphasized),
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
        Canvas(modifier = Modifier.size(104.dp)) {
          val strokeWidth = 18.dp.toPx()
          val progress = sweepProgress.value.coerceIn(0f, 1f)
          var startAngle = -90f
          points.forEachIndexed { idx, pt ->
            val sweep = ((pt.value / total) * 360f) * progress
            if (sweep > 0.5f) {
              drawArc(
                color = chartPalette[idx % chartPalette.size],
                startAngle = startAngle,
                sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
              )
            }
            startAngle += (pt.value / total) * 360f * progress
          }
        }
        Text(
          text = total.roundToInt().toString(),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        points.take(5).forEachIndexed { idx, pt ->
          val pct = ((pt.value / total) * 100f).roundToInt()
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(chartPalette[idx % chartPalette.size]),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = pt.label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = "${pt.value.roundToInt()} ($pct%)",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
fun ZestorySparkline(
  points: List<AnalyticsSeriesPoint>,
  color: Color = ZestoryForestGreen,
  modifier: Modifier = Modifier,
) {
  if (points.size < 2 || points.all { it.value == 0f }) return
  val motion = LocalZestoryMotionConfig.current
  val reveal = remember(points.size, motion.isReducedMotion) {
    Animatable(if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) 1f else 0f)
  }
  LaunchedEffect(points.size, motion.chartRevealDurationMs, motion.isReducedMotion) {
    if (motion.isReducedMotion || motion.chartRevealDurationMs <= 0) reveal.snapTo(1f)
    else reveal.animateTo(1f, tween(durationMillis = motion.chartRevealDurationMs, easing = motion.easingEmphasized))
  }
  val maxVal = max(1f, points.maxOf { it.value })
  Canvas(
    modifier = modifier
      .height(32.dp)
      .semantics { contentDescription = "Trend sparkline across ${points.size} periods" },
  ) {
    val stepX = size.width / (points.size - 1).coerceAtLeast(1)
    val path = Path()
    points.forEachIndexed { idx, pt ->
      val x = idx * stepX
      val y = size.height * (1f - (pt.value / maxVal).coerceIn(0f, 1f))
      if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    clipRect(left = 0f, top = 0f, right = size.width * reveal.value.coerceIn(0f, 1f), bottom = size.height) {
      drawPath(
        path = path,
        color = color,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
      )
    }
  }
}

@Composable
fun ZestoryProgressBar(
  label: String,
  progressFraction: Float,
  detailText: String,
  barColor: Color = ZestoryForestGreen,
  modifier: Modifier = Modifier,
) {
  val motion = LocalZestoryMotionConfig.current
  val clamped = progressFraction.coerceIn(0f, 1f)
  val animatedClamped by animateFloatAsState(
    targetValue = clamped,
    animationSpec = motion.spatialSpring(),
    label = "zestoryProgressBar",
  )
  Column(
    modifier = modifier
      .fillMaxWidth()
      .semantics { contentDescription = "$label: $detailText" },
  ) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
      Text(detailText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(4.dp))
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(8.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(ZestoryWarmSurfaceVariant),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth(animatedClamped)
          .height(8.dp)
          .clip(RoundedCornerShape(4.dp))
          .background(barColor),
      )
    }
  }
}

@Composable
fun <T> TransparentMetricCard(
  metric: TransparentMetric<T>,
  onInspect: (TransparentMetric<T>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val natureBg = when (metric.nature) {
    MetricNature.MEASURED -> ZestoryForestGreenSoft
    MetricNature.CALCULATED -> Color(0xFFEDF7E0)
    MetricNature.ESTIMATED -> Color(0xFFFFF4E0)
    MetricNature.UNAVAILABLE -> ZestoryWarmSurfaceVariant
  }
  val natureText = when (metric.nature) {
    MetricNature.MEASURED -> ZestoryForestGreen
    MetricNature.CALCULATED -> ZestoryLeafGreenDark
    MetricNature.ESTIMATED -> ZestoryWarning
    MetricNature.UNAVAILABLE -> ZestoryMutedText
  }

  val interaction = remember { MutableInteractionSource() }
  Card(
    modifier = modifier
      .zestoryPressScale(interaction)
      .testTag("metric_card_${metric.id}")
      .clickable(
        interactionSource = interaction,
        indication = androidx.compose.material3.ripple(),
      ) { onInspect(metric) },
    colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
    border = androidx.compose.foundation.BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(color = natureBg, shape = RoundedCornerShape(8.dp)) {
          Text(
            text = metric.nature.badgeText,
            style = MaterialTheme.typography.labelSmall,
            color = natureText,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        Icon(
          imageVector = Icons.Outlined.Info,
          contentDescription = "Inspect calculation for ${metric.label}",
          tint = ZestoryMutedText,
          modifier = Modifier.size(16.dp),
        )
      }
      Text(
        text = metric.displayValue,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = ZestoryCharcoal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = metric.label,
        style = MaterialTheme.typography.labelMedium,
        color = ZestoryMutedText,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (metric.completeness != DataCompletenessLevel.COMPLETE) {
        Text(
          text = metric.completeness.label + if (metric.excludedRecordCount > 0) " (${metric.excludedRecordCount} excluded)" else "",
          style = MaterialTheme.typography.labelSmall,
          color = ZestoryWarning,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun MetricTransparencyDialog(
  metric: TransparentMetric<*>,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(metric.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Value: ${metric.displayValue} (${metric.nature.badgeText})", fontWeight = FontWeight.SemiBold)
        Text("Data Completeness: ${metric.completeness.label}", style = MaterialTheme.typography.bodySmall)
        Text("Source: ${metric.sourceDescription}", style = MaterialTheme.typography.bodySmall)
        Text("Formula / Rule: ${metric.calculationMethod}", style = MaterialTheme.typography.bodySmall)
        Text("Window: ${metric.dateRangeLabel}", style = MaterialTheme.typography.bodySmall)
        Text("Inclusion / Exclusion: ${metric.inclusionExclusionRules}", style = MaterialTheme.typography.bodySmall)
        metric.assumptionsNote?.let {
          Text("Note: $it", style = MaterialTheme.typography.bodySmall, color = ZestoryWarning)
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
  )
}

@Composable
private fun LegendDotLabel(color: Color, label: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun ChartEmptyState(message: String) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = ZestoryWarmSurfaceVariant.copy(alpha = 0.65f),
    shape = RoundedCornerShape(12.dp),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(14.dp),
    )
  }
}
