package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.theme.IrisColors

/**
 * Ergonomic thumb-reachable translucent culling rails on the left & right edges
 * of Single View for tablets/phones without a physical keyboard.
 */
@Composable
fun ThumbCullingLeftRail(
    currentPick: PickFlag,
    onPick: () -> Unit,
    onReject: () -> Unit,
    onTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailActionButton(
            icon = Icons.Rounded.Check,
            contentDescription = "Pick (P)",
            tint = if (currentPick == PickFlag.PICKED) IrisColors.PickedText else IrisColors.PickedGreen,
            containerColor = if (currentPick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.PillBg,
            borderColor = if (currentPick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.BorderSubtle,
            onClick = onPick,
        )
        RailActionButton(
            icon = Icons.Rounded.Close,
            contentDescription = "Scarta (X)",
            tint = if (currentPick == PickFlag.REJECTED) Color.White else IrisColors.RejectedRed,
            containerColor = if (currentPick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.PillBg,
            borderColor = if (currentPick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.BorderSubtle,
            onClick = onReject,
        )
        RailActionButton(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = "Sposta nel cestino (Canc)",
            tint = IrisColors.TextPrimary,
            containerColor = IrisColors.PillBg,
            borderColor = IrisColors.BorderSubtle,
            onClick = onTrash,
        )
    }
}

@Composable
fun ThumbCullingRightRail(
    onCopyToSelected: () -> Unit,
    onShareRaw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailActionButton(
            icon = Icons.AutoMirrored.Rounded.DriveFileMove,
            contentDescription = "Copia in Selezionate/",
            tint = IrisColors.AccentYellow,
            containerColor = IrisColors.PillBg,
            borderColor = IrisColors.BorderSubtle,
            onClick = onCopyToSelected,
        )
        RailActionButton(
            icon = Icons.Rounded.Share,
            contentDescription = "Condividi / Apri RAW",
            tint = IrisColors.TextPrimary,
            containerColor = IrisColors.PillBg,
            borderColor = IrisColors.BorderSubtle,
            onClick = onShareRaw,
        )
    }
}

@Composable
private fun RailActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}
