package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Floating bottom-right zoom bar with logarithmic curve `zoom(t) = minZoom * (maxZoom / minZoom)^t`,
 * `1.25x` step buttons, and a `Fit` / `<N>%` toggle chip.
 */
@Composable
fun IrisZoomBar(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    isFitMode: Boolean,
    showSlider: Boolean,
    onZoomChange: (Float) -> Unit,
    onStepZoom: (Float) -> Unit,
    onToggleFitOneToOne: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeMin = minZoom.coerceAtLeast(0.01f)
    val safeMax = maxZoom.coerceAtLeast(safeMin * 1.1f)
    val ratio = safeMax / safeMin
    val logDenom = ln(ratio)
    val sliderT = if (logDenom > 0.0001f) {
        (ln((currentZoom / safeMin).coerceAtLeast(1f)) / logDenom).coerceIn(0f, 1f)
    } else {
        0f
    }

    val chipLabel = if (isFitMode) {
        "Fit"
    } else {
        "${(currentZoom * 100f).roundToInt()}%"
    }
    val canZoomOut = !isFitMode
    val canZoomIn = currentZoom < safeMax * 0.999f

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(IrisColors.PillBg)
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(24.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(
            onClick = { onStepZoom(1f / 1.25f) },
            enabled = canZoomOut,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = "Riduci zoom",
                tint = if (canZoomOut) IrisColors.TextPrimary else IrisColors.TextSecondary.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp),
            )
        }

        if (showSlider) {
            Slider(
                value = sliderT,
                onValueChange = { t ->
                    val zoomed = safeMin * ratio.pow(t.coerceIn(0f, 1f))
                    onZoomChange(zoomed)
                },
                modifier = Modifier
                    .width(120.dp)
                    .height(28.dp),
                colors = SliderDefaults.colors(
                    thumbColor = IrisColors.AccentYellow,
                    activeTrackColor = IrisColors.AccentYellow,
                    inactiveTrackColor = IrisColors.TextSecondary.copy(alpha = 0.28f),
                ),
            )
        }

        IconButton(
            onClick = { onStepZoom(1.25f) },
            enabled = canZoomIn,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Aumenta zoom",
                tint = if (canZoomIn) IrisColors.TextPrimary else IrisColors.TextSecondary.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp),
            )
        }

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (isFitMode) IrisColors.TextPrimary.copy(alpha = 0.12f)
                    else IrisColors.AccentYellow,
                )
                .clickable(onClick = onToggleFitOneToOne)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = chipLabel,
                color = if (isFitMode) IrisColors.TextPrimary else IrisColors.OnAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
