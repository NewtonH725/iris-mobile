package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.model.ExifInfo
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.components.ExifCullingPill
import io.github.newtonh725.irismobile.ui.components.RailActionButton
import io.github.newtonh725.irismobile.ui.components.TargetRailButton
import io.github.newtonh725.irismobile.ui.theme.IrisColors

/**
 * One-hand thumb-zone bottom bar for Portrait Phone Single View:
 * - Row A (optional): compact ExifCullingPill (pick badge + 5 rating stars)
 * - Row B: evenly spaced 48dp touch targets (Pick, Reject, Trash, Target, Share, EXIF)
 */
@Composable
internal fun PhoneCullingBar(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    exif: ExifInfo?,
    showCullingPill: Boolean,
    quickCullMode: Boolean,
    showExifPanel: Boolean,
    onRatingTap: (Int) -> Unit,
    onTogglePick: (PickFlag) -> Unit,
    onTrash: () -> Unit,
    onTargetAction: () -> Unit,
    onShareRaw: () -> Unit,
    onToggleExifPanel: () -> Unit,
    onTargetChipClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(IrisColors.SurfaceCard)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalDivider(color = IrisColors.BorderSubtle)

        if (!quickCullMode && showCullingPill) {
            ExifCullingPill(
                asset = asset,
                targetStatus = targetStatus,
                exif = exif,
                compact = true,
                onRatingTap = onRatingTap,
                onTogglePick = onTogglePick,
                onTargetChipClick = onTargetChipClick,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val pick = asset.culling.pick
            RailActionButton(
                icon = Icons.Rounded.Check,
                contentDescription = "Pick (P)",
                tint = if (pick == PickFlag.PICKED) IrisColors.PickedText else IrisColors.PickedGreen,
                containerColor = if (pick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.PillBg,
                borderColor = if (pick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.BorderSubtle,
                onClick = { onTogglePick(PickFlag.PICKED) },
                buttonSize = 48.dp,
                iconSize = 22.dp,
            )

            RailActionButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Scarta (X)",
                tint = if (pick == PickFlag.REJECTED) Color.White else IrisColors.RejectedRed,
                containerColor = if (pick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.PillBg,
                borderColor = if (pick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.BorderSubtle,
                onClick = { onTogglePick(PickFlag.REJECTED) },
                buttonSize = 48.dp,
                iconSize = 22.dp,
            )

            RailActionButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = "Sposta nel cestino (Canc)",
                tint = IrisColors.TextPrimary,
                containerColor = IrisColors.PillBg,
                borderColor = IrisColors.BorderSubtle,
                onClick = onTrash,
                buttonSize = 48.dp,
                iconSize = 22.dp,
            )

            TargetRailButton(
                targetStatus = targetStatus,
                onTargetAction = onTargetAction,
                buttonSize = 48.dp,
                iconSize = 22.dp,
            )

            RailActionButton(
                icon = Icons.Rounded.Share,
                contentDescription = "Condividi / Apri RAW",
                tint = IrisColors.TextPrimary,
                containerColor = IrisColors.PillBg,
                borderColor = IrisColors.BorderSubtle,
                onClick = onShareRaw,
                buttonSize = 48.dp,
                iconSize = 22.dp,
            )

            if (!quickCullMode) {
                RailActionButton(
                    icon = Icons.Rounded.Info,
                    contentDescription = "Pannello EXIF (I)",
                    tint = if (showExifPanel) IrisColors.OnAccent else IrisColors.TextPrimary,
                    containerColor = if (showExifPanel) IrisColors.AccentYellow else IrisColors.PillBg,
                    borderColor = if (showExifPanel) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                    onClick = onToggleExifPanel,
                    buttonSize = 48.dp,
                    iconSize = 22.dp,
                )
            }
        }
    }
}
