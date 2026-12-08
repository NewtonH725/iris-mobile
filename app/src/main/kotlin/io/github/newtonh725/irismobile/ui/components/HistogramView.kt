package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.core.histogram.RgbHistogram
import io.github.newtonh725.irismobile.ui.theme.IrisColors

/**
 * 110.dp RGB + Rec.709 luminance histogram view with 4-stop vertical grid (`1/4`, `2/4`, `3/4`).
 */
@Composable
fun HistogramView(
    histogram: RgbHistogram?,
    modifier: Modifier = Modifier,
) {
    val normalized = remember(histogram) { histogram?.normalized() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(IrisColors.HistogramBg)
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(10.dp)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val gridColor = Color.White.copy(alpha = 0.08f)
            for (stop in 1..3) {
                val x = w * (stop / 4f)
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            val norm = normalized ?: return@Canvas
            val stepX = w / 255f

            fun drawFilledChannel(bins: FloatArray, color: Color) {
                val path = Path().apply {
                    moveTo(0f, h)
                    for (i in 0 until 256) {
                        val x = i * stepX
                        val y = (1f - bins[i].coerceIn(0f, 1f)) * (h - 2f) + 2f
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(path = path, color = color)
            }

            drawFilledChannel(norm.r, IrisColors.HistRed)
            drawFilledChannel(norm.g, IrisColors.HistGreen)
            drawFilledChannel(norm.b, IrisColors.HistBlue)

            val lumaPath = Path().apply {
                for (i in 0 until 256) {
                    val x = i * stepX
                    val y = (1f - norm.luma[i].coerceIn(0f, 1f)) * (h - 2f) + 2f
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(
                path = lumaPath,
                color = IrisColors.HistLuma,
                style = Stroke(
                    width = 1.25.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
