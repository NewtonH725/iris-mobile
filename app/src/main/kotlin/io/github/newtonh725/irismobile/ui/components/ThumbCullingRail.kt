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
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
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
    targetStatus: TargetAssetStatus,
    onTargetAction: () -> Unit,
    onShareRaw: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleExifPanel: (() -> Unit)? = null,
    showExifPanel: Boolean = false,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TargetRailButton(
            targetStatus = targetStatus,
            onTargetAction = onTargetAction,
        )
        RailActionButton(
            icon = Icons.Rounded.Share,
            contentDescription = "Condividi / Apri RAW",
            tint = IrisColors.TextPrimary,
            containerColor = IrisColors.PillBg,
            borderColor = IrisColors.BorderSubtle,
            onClick = onShareRaw,
        )
        if (onToggleExifPanel != null) {
            RailActionButton(
                icon = Icons.Rounded.Info,
                contentDescription = "Pannello EXIF (I)",
                tint = if (showExifPanel) IrisColors.OnAccent else IrisColors.TextPrimary,
                containerColor = if (showExifPanel) IrisColors.AccentYellow else IrisColors.PillBg,
                borderColor = if (showExifPanel) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                onClick = onToggleExifPanel,
            )
        }
    }
}

@Composable
internal fun TargetRailButton(
    targetStatus: TargetAssetStatus,
    onTargetAction: () -> Unit,
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 22.dp,
) {
    when (targetStatus.state) {
        TargetSyncState.COPIED -> {
            RailActionButton(
                icon = Icons.Rounded.CloudDone,
                contentDescription = "In Target ✓ (tocca per rimuovere copia)",
                tint = IrisColors.PickedText,
                containerColor = IrisColors.PickedGreen,
                borderColor = IrisColors.PickedGreen,
                onClick = onTargetAction,
                buttonSize = buttonSize,
                iconSize = iconSize,
            )
        }
        TargetSyncState.QUEUED,
        TargetSyncState.COPYING -> {
            Box(
                modifier = Modifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(IrisColors.PillBg)
                    .border(1.dp, IrisColors.AccentYellow, CircleShape)
                    .clickable(onClick = onTargetAction)
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = IrisColors.AccentYellow,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(iconSize - 2.dp),
                )
            }
        }
        TargetSyncState.ERROR -> {
            RailActionButton(
                icon = Icons.Rounded.ErrorOutline,
                contentDescription = "Errore copia Target (tocca per riprovare)",
                tint = IrisColors.RejectedRed,
                containerColor = IrisColors.PillBg,
                borderColor = IrisColors.RejectedRed,
                onClick = onTargetAction,
                buttonSize = buttonSize,
                iconSize = iconSize,
            )
        }
        TargetSyncState.NOT_COPIED -> {
            RailActionButton(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = "Copia in Target",
                tint = IrisColors.AccentYellow,
                containerColor = IrisColors.PillBg,
                borderColor = IrisColors.BorderSubtle,
                onClick = onTargetAction,
                buttonSize = buttonSize,
                iconSize = iconSize,
            )
        }
    }
}

@Composable
internal fun RailActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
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
            modifier = Modifier.size(iconSize),
        )
    }
}
