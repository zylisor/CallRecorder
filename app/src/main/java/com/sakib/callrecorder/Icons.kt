package com.sakib.callrecorder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class Ico { BACK, CHEVRON, SEARCH, GEAR, STAR, STAR_OUTLINE, IN_ARROW, OUT_ARROW }

/** Icons are drawn with shapes, so they look the same on every phone font. */
@Composable
fun AppIcon(kind: Ico, color: Color, iconSize: Dp = 24.dp) {
    Canvas(modifier = Modifier.size(iconSize)) {
        val w = this.size.width
        val c = w / 2f
        val sw = w * 0.09f
        when (kind) {
            Ico.BACK -> {
                drawLine(color = color, start = Offset(w * 0.18f, c), end = Offset(w * 0.86f, c),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.18f, c), end = Offset(w * 0.46f, c - w * 0.28f),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.18f, c), end = Offset(w * 0.46f, c + w * 0.28f),
                    strokeWidth = sw, cap = StrokeCap.Round)
            }
            Ico.CHEVRON -> {
                drawLine(color = color, start = Offset(w * 0.35f, w * 0.2f), end = Offset(w * 0.65f, c),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.65f, c), end = Offset(w * 0.35f, w * 0.8f),
                    strokeWidth = sw, cap = StrokeCap.Round)
            }
            Ico.SEARCH -> {
                drawCircle(color = color, radius = w * 0.28f, center = Offset(w * 0.42f, w * 0.42f),
                    style = Stroke(width = sw))
                drawLine(color = color, start = Offset(w * 0.63f, w * 0.63f), end = Offset(w * 0.86f, w * 0.86f),
                    strokeWidth = sw, cap = StrokeCap.Round)
            }
            Ico.GEAR -> {
                drawCircle(color = color, radius = w * 0.26f, center = Offset(c, c), style = Stroke(width = sw))
                for (k in 0 until 8) {
                    val a = (k * PI / 4.0).toFloat()
                    val x1 = c + cos(a) * w * 0.34f
                    val y1 = c + sin(a) * w * 0.34f
                    val x2 = c + cos(a) * w * 0.46f
                    val y2 = c + sin(a) * w * 0.46f
                    drawLine(color = color, start = Offset(x1, y1), end = Offset(x2, y2),
                        strokeWidth = w * 0.13f, cap = StrokeCap.Round)
                }
            }
            Ico.STAR, Ico.STAR_OUTLINE -> {
                val path = Path()
                for (i in 0 until 10) {
                    val a = (-PI / 2.0 + i * PI / 5.0).toFloat()
                    val r = if (i % 2 == 0) w * 0.46f else w * 0.19f
                    val x = c + cos(a) * r
                    val y = c + sin(a) * r
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                if (kind == Ico.STAR) {
                    drawPath(path = path, color = color, style = Fill)
                } else {
                    drawPath(path = path, color = color, style = Stroke(width = sw * 0.8f))
                }
            }
            Ico.IN_ARROW -> {
                drawLine(color = color, start = Offset(w * 0.78f, w * 0.22f), end = Offset(w * 0.24f, w * 0.76f),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.24f, w * 0.76f), end = Offset(w * 0.24f, w * 0.42f),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.24f, w * 0.76f), end = Offset(w * 0.58f, w * 0.76f),
                    strokeWidth = sw, cap = StrokeCap.Round)
            }
            Ico.OUT_ARROW -> {
                drawLine(color = color, start = Offset(w * 0.22f, w * 0.78f), end = Offset(w * 0.76f, w * 0.24f),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.76f, w * 0.24f), end = Offset(w * 0.42f, w * 0.24f),
                    strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.76f, w * 0.24f), end = Offset(w * 0.76f, w * 0.58f),
                    strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
    }
}
