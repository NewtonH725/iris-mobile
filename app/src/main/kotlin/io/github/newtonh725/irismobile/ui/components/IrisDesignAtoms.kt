package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles
import io.github.newtonh725.irismobile.ui.theme.badgeBorderColor
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel

/**
 * Unified format badge (`RAW+JPG`, `RAW`, `JPG`) shared across TopBar, Grid, Filmstrip, and EXIF.
 */
@Composable
fun IrisFormatBadge(
    kind: AssetKind,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val (fg, bg) = kind.badgeColors()
    val borderColor = kind.badgeBorderColor()
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .padding(
                horizontal = if (compact) 5.dp else 7.dp,
                vertical = if (compact) 1.5.dp else 2.5.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = kind.badgeLabel(),
            color = fg,
            fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp,
        )
    }
}

/**
 * Unified vector status pill showing Pick/Reject flag (`Check`/`Close`) and Target sync
 * (`CloudDone` cyan, progress spinner, or error). Keeps a 44.dp touch target when clickable.
 */
@Composable
fun IrisStatusBadges(
    pick: PickFlag,
    targetStatus: TargetAssetStatus,
    compact: Boolean = false,
    onTargetClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (pick == PickFlag.NONE && targetStatus.state == TargetSyncState.NOT_COPIED) return

    val canTapTarget = onTargetClick != null && targetStatus.isBackedUp
    val iconSize = if (compact) 10.dp else 12.dp

    Box(
        modifier = modifier.let { base ->
            if (canTapTarget) {
                base
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clickable(onClick = onTargetClick)
            } else {
                base
            }
        },
        contentAlignment = Alignment.TopStart,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(IrisColors.ScrimBadge)
                .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            when (pick) {
                PickFlag.PICKED -> {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Picked",
                        tint = IrisColors.PickedGreen,
                        modifier = Modifier.size(iconSize),
                    )
                }
                PickFlag.REJECTED -> {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Scartata",
                        tint = IrisColors.RejectedRed,
                        modifier = Modifier.size(iconSize),
                    )
                }
                PickFlag.NONE -> Unit
            }

            when (targetStatus.state) {
                TargetSyncState.COPIED -> {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = "In Target",
                        tint = IrisColors.TargetCyan,
                        modifier = Modifier.size(iconSize),
                    )
                }
                TargetSyncState.QUEUED,
                TargetSyncState.COPYING -> {
                    CircularProgressIndicator(
                        color = IrisColors.AccentYellow,
                        strokeWidth = 1.4.dp,
                        modifier = Modifier.size(if (compact) 8.dp else 10.dp),
                    )
                }
                TargetSyncState.ERROR -> {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = "Errore Target",
                        tint = IrisColors.RejectedRed,
                        modifier = Modifier.size(iconSize),
                    )
                }
                TargetSyncState.NOT_COPIED -> Unit
            }
        }
    }
}

/**
 * Vector star rating indicator. In [ultraCompact] mode renders a single star + tabular digit (`★4`)
 * so dense phone grids/filmstrips never clip or crowd the thumbnail.
 */
@Composable
fun IrisStarRatingBadge(
    rating: Int,
    ultraCompact: Boolean = false,
    withScrim: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (rating <= 0) return

    val content: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (ultraCompact) 2.dp else 1.dp),
        ) {
            if (ultraCompact) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "$rating stelle",
                    tint = IrisColors.AccentYellow,
                    modifier = Modifier.size(11.dp),
                )
                Text(
                    text = rating.toString(),
                    color = IrisColors.AccentYellow,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    style = IrisTextStyles.PillNumeric,
                )
            } else {
                repeat(rating.coerceIn(1, 5)) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = IrisColors.AccentYellow,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
    }

    if (withScrim) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(6.dp))
                .background(IrisColors.ScrimBadge)
                .padding(horizontal = 5.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/**
 * Draws the status border and, when [selected] is true, an outer yellow selection ring
 * without changing card layout bounds or shrinking the selected thumbnail.
 */
fun Modifier.irisCardOutline(
    selected: Boolean,
    statusColor: Color,
    cornerRadius: Dp,
    statusWidth: Dp = 1.5.dp,
): Modifier = drawWithContent {
    drawContent()
    val radiusPx = cornerRadius.toPx()
    val statusStroke = statusWidth.toPx()
    drawRoundRect(
        color = statusColor,
        cornerRadius = CornerRadius(radiusPx, radiusPx),
        style = Stroke(width = statusStroke),
    )
    if (selected) {
        val activeStroke = 2.2.dp.toPx()
        drawRoundRect(
            color = IrisColors.AccentYellow,
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = activeStroke),
        )
    }
}
