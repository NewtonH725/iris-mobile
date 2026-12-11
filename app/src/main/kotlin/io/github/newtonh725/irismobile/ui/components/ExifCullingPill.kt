package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.model.ExifInfo
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.theme.IrisColors

/**
 * Floating translucent bottom-center culling + EXIF summary pill:
 * shows `PICK`/`SCARTATA`/`TARGET` badge, 5 tappable rating stars, and synthetic EXIF line.
 */
@Composable
fun ExifCullingPill(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    exif: ExifInfo?,
    compact: Boolean,
    onRatingTap: (Int) -> Unit,
    onTogglePick: (PickFlag) -> Unit,
    onTargetChipClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pick = asset.culling.pick
    val rating = asset.culling.rating
    val exifSummary = exif?.formatExifPill().orEmpty()

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(IrisColors.PillBg)
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (pick) {
                PickFlag.PICKED -> {
                    val label = when {
                        targetStatus.isBackedUp -> "PICK ✓"
                        targetStatus.isPending -> "PICK ⋯"
                        targetStatus.state == TargetSyncState.ERROR -> "PICK !"
                        else -> "PICK"
                    }
                    PickStatusChip(
                        label = label,
                        bg = IrisColors.PickedGreen,
                        fg = IrisColors.PickedText,
                        onClick = { onTogglePick(PickFlag.PICKED) },
                    )
                }
                PickFlag.REJECTED -> {
                    PickStatusChip(
                        label = "SCARTATA",
                        bg = IrisColors.RejectedRed,
                        fg = IrisColors.TextPrimary,
                        onClick = { onTogglePick(PickFlag.REJECTED) },
                    )
                }
                PickFlag.NONE -> {
                    if (targetStatus.isBackedUp) {
                        PickStatusChip(
                            label = "TARGET ✓",
                            bg = IrisColors.PickedGreen,
                            fg = IrisColors.PickedText,
                            onClick = onTargetChipClick,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                for (star in 1..5) {
                    val filled = star <= rating
                    Icon(
                        imageVector = if (filled) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "$star stelle",
                        tint = if (filled) IrisColors.AccentYellow else IrisColors.TextSecondary.copy(alpha = 0.65f),
                        modifier = Modifier
                            .size(if (compact) 18.dp else 20.dp)
                            .clip(CircleShape)
                            .clickable { onRatingTap(star) }
                            .padding(1.dp),
                    )
                }
            }

            if (!compact && exifSummary.isNotBlank()) {
                Text(
                    text = exifSummary,
                    color = IrisColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (compact && exifSummary.isNotBlank()) {
            Text(
                text = exifSummary,
                color = IrisColors.TextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PickStatusChip(
    label: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
        )
    }
}
