package com.example.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryLeafGreen

/**
 * Approved Zestory brand mark:
 * - Deep forest-green rounded square (#174D35)
 * - White stylized letter Z
 * - White chef hat above the Z
 * - Small fresh-green leaf (#8BCB45) integrated beside the Z
 */
@Composable
fun ZestoryBrandMark(
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
  cornerRadius: Dp = 12.dp,
) {
  Box(
    modifier = modifier
      .size(size)
      .clip(RoundedCornerShape(cornerRadius))
      .background(ZestoryForestGreen)
      .semantics { contentDescription = "Zestory logo" },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(size * 0.76f)) {
      val w = this.size.width
      val h = this.size.height

      // 1. White Chef Hat perched above the Z
      val hatCrown = Path().apply {
        moveTo(w * 0.30f, h * 0.31f)
        cubicTo(w * 0.20f, h * 0.31f, w * 0.19f, h * 0.16f, w * 0.33f, h * 0.16f)
        cubicTo(w * 0.37f, h * 0.05f, w * 0.63f, h * 0.05f, w * 0.67f, h * 0.16f)
        cubicTo(w * 0.81f, h * 0.16f, w * 0.80f, h * 0.31f, w * 0.70f, h * 0.31f)
        close()
      }
      drawPath(hatCrown, color = Color.White)
      drawRoundRect(
        color = Color.White,
        topLeft = Offset(w * 0.32f, h * 0.30f),
        size = Size(w * 0.36f, h * 0.08f),
        cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
      )

      // 2. White stylized geometric Z
      val zPath = Path().apply {
        moveTo(w * 0.24f, h * 0.45f)
        lineTo(w * 0.72f, h * 0.45f)
        lineTo(w * 0.24f, h * 0.88f)
        lineTo(w * 0.72f, h * 0.88f)
      }
      drawPath(
        path = zPath,
        color = Color.White,
        style = Stroke(
          width = w * 0.125f,
          cap = StrokeCap.Round,
          join = StrokeJoin.Round,
        ),
      )

      // 3. Small fresh-green leaf (#8BCB45) beside the right side of the Z
      val leafPath = Path().apply {
        moveTo(w * 0.66f, h * 0.76f)
        cubicTo(w * 0.62f, h * 0.59f, w * 0.77f, h * 0.50f, w * 0.88f, h * 0.53f)
        cubicTo(w * 0.89f, h * 0.67f, w * 0.79f, h * 0.77f, w * 0.66f, h * 0.76f)
        close()
      }
      drawPath(leafPath, color = ZestoryLeafGreen)
      drawLine(
        color = ZestoryForestGreen,
        start = Offset(w * 0.67f, h * 0.75f),
        end = Offset(w * 0.82f, h * 0.59f),
        strokeWidth = w * 0.028f,
        cap = StrokeCap.Round,
      )
    }
  }
}
