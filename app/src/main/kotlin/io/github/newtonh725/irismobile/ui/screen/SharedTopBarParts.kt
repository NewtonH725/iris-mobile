package io.github.newtonh725.irismobile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles
import kotlin.math.roundToInt

@Composable
internal fun TopBarZoomPill(
    controller: IrisCanvasController,
    onToggleFitOneToOne: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFit = controller.isFitMode
    val zoomLabel = if (isFit) "Fit" else "${(controller.scale * 100f).roundToInt()}%"
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .clickable(onClick = onToggleFitOneToOne),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isFit) IrisColors.OverlayGlass else IrisColors.AccentYellow)
                .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = zoomLabel,
                color = if (isFit) IrisColors.TextPrimary else IrisColors.OnAccent,
                style = IrisTextStyles.PillNumeric,
            )
        }
    }
}
