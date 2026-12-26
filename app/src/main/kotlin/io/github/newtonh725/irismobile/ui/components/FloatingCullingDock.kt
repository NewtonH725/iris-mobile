package io.github.newtonh725.irismobile.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.adaptive.LocalIrisLayout
import io.github.newtonh725.irismobile.ui.state.GestureFeedback
import io.github.newtonh725.irismobile.ui.state.GestureFeedbackKind
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles
import kotlinx.coroutines.delay

/**
 * Unified floating expandable culling dock shared by Phone and Tablet Single View.
 * Automatically compacts on narrow screens (`< 380dp`) so all 6 actions and the 0..5 star strip
 * fit comfortably without horizontal clipping.
 */
@Composable
fun FloatingCullingDock(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onRatingTap: (Int) -> Unit,
    onTogglePick: (PickFlag) -> Unit,
    onTargetAction: () -> Unit,
    onTrash: () -> Unit,
    modifier: Modifier = Modifier,
    onStarStripOpenChange: (Boolean) -> Unit = {},
) {
    var starStripOpen by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    val latestOnStarStripOpenChange by rememberUpdatedState(onStarStripOpenChange)

    val layoutWidth = LocalIrisLayout.current.widthDp
    val ultraCompact = layoutWidth < 380f

    fun setStarOpen(open: Boolean) {
        starStripOpen = open
        latestOnStarStripOpenChange(open)
    }

    fun bumpTimer() {
        interactionNonce++
    }

    // Auto-collapse when switching photos
    LaunchedEffect(asset.id) {
        setStarOpen(false)
        if (expanded) {
            onExpandedChange(false)
        }
    }

    // Close star micro-strip whenever dock collapses
    LaunchedEffect(expanded) {
        if (!expanded) {
            setStarOpen(false)
        }
    }

    // Auto-collapse after 3.5 seconds of inactivity on the dock or star strip
    LaunchedEffect(expanded, interactionNonce) {
        if (expanded) {
            delay(DOCK_AUTO_COLLAPSE_MS)
            setStarOpen(false)
            onExpandedChange(false)
        }
    }

    Column(
        modifier = modifier.animateContentSize(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(
            visible = expanded && starStripOpen,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            CompactStarStrip(
                currentRating = asset.culling.rating,
                ultraCompact = ultraCompact,
                onSelectRating = { rating ->
                    onRatingTap(rating)
                    setStarOpen(false)
                    bumpTimer()
                },
            )
        }

        if (!expanded) {
            CompactDockPill(
                asset = asset,
                targetStatus = targetStatus,
                onClick = {
                    bumpTimer()
                    onExpandedChange(true)
                },
            )
        } else {
            ExpandedDockCapsule(
                asset = asset,
                targetStatus = targetStatus,
                starStripOpen = starStripOpen,
                ultraCompact = ultraCompact,
                onTogglePick = {
                    bumpTimer()
                    onTogglePick(PickFlag.PICKED)
                },
                onToggleStarStrip = {
                    bumpTimer()
                    setStarOpen(!starStripOpen)
                },
                onToggleReject = {
                    bumpTimer()
                    onTogglePick(PickFlag.REJECTED)
                },
                onTargetAction = {
                    bumpTimer()
                    onTargetAction()
                },
                onTrash = {
                    bumpTimer()
                    setStarOpen(false)
                    onExpandedChange(false)
                    onTrash()
                },
                onCollapse = {
                    setStarOpen(false)
                    onExpandedChange(false)
                },
            )
        }
    }
}

@Composable
private fun CompactDockPill(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    onClick: () -> Unit,
) {
    val pick = asset.culling.pick
    val rating = asset.culling.rating

    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .background(IrisColors.OverlayGlass)
            .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.85f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        when (pick) {
            PickFlag.PICKED -> Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Picked",
                tint = IrisColors.PickedGreen,
                modifier = Modifier.size(14.dp),
            )
            PickFlag.REJECTED -> Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Scartata",
                tint = IrisColors.RejectedRed,
                modifier = Modifier.size(14.dp),
            )
            PickFlag.NONE -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(IrisColors.TextSecondary.copy(alpha = 0.45f)),
            )
        }

        Icon(
            imageVector = if (rating > 0) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = "Apri barra culling",
            tint = if (rating > 0) IrisColors.AccentYellow else IrisColors.TextSecondary,
            modifier = Modifier.size(16.dp),
        )

        if (rating > 0) {
            Text(
                text = rating.toString(),
                color = IrisColors.AccentYellow,
                style = IrisTextStyles.PillNumeric,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        when (targetStatus.state) {
            TargetSyncState.COPIED -> Icon(
                imageVector = Icons.Rounded.CloudDone,
                contentDescription = "In Target",
                tint = IrisColors.TargetCyan,
                modifier = Modifier.size(14.dp),
            )
            TargetSyncState.QUEUED,
            TargetSyncState.COPYING -> CircularProgressIndicator(
                color = IrisColors.TargetCyan,
                strokeWidth = 1.6.dp,
                modifier = Modifier.size(11.dp),
            )
            TargetSyncState.ERROR -> Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Errore Target",
                tint = IrisColors.RejectedRed,
                modifier = Modifier.size(14.dp),
            )
            TargetSyncState.NOT_COPIED -> Unit
        }

        Icon(
            imageVector = Icons.Rounded.KeyboardArrowUp,
            contentDescription = null,
            tint = IrisColors.TextSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ExpandedDockCapsule(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    starStripOpen: Boolean,
    ultraCompact: Boolean,
    onTogglePick: () -> Unit,
    onToggleStarStrip: () -> Unit,
    onToggleReject: () -> Unit,
    onTargetAction: () -> Unit,
    onTrash: () -> Unit,
    onCollapse: () -> Unit,
) {
    val pick = asset.culling.pick
    val rating = asset.culling.rating
    val actionSize = if (ultraCompact) 40.dp else 44.dp
    val spacing = if (ultraCompact) 4.dp else 6.dp

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(28.dp))
            .background(IrisColors.OverlayGlassDense)
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(28.dp))
            .padding(horizontal = if (ultraCompact) 6.dp else 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        // 1. Pick
        DockIconAction(
            icon = Icons.Rounded.Check,
            contentDescription = "Pick (P)",
            tint = if (pick == PickFlag.PICKED) IrisColors.PickedText else IrisColors.PickedGreen,
            containerColor = if (pick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.SurfaceControl,
            borderColor = if (pick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.BorderSubtle,
            buttonSize = actionSize,
            onClick = onTogglePick,
        )

        // 2. Compact Star Selector trigger (★ or ★ 3)
        Row(
            modifier = Modifier
                .heightIn(min = actionSize)
                .widthIn(min = if (ultraCompact) 44.dp else 48.dp)
                .clip(CircleShape)
                .background(
                    when {
                        starStripOpen -> IrisColors.AccentYellow.copy(alpha = 0.24f)
                        rating > 0 -> IrisColors.AccentYellow.copy(alpha = 0.16f)
                        else -> IrisColors.SurfaceControl
                    },
                )
                .border(
                    1.dp,
                    if (starStripOpen || rating > 0) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                    CircleShape,
                )
                .clickable(onClick = onToggleStarStrip)
                .padding(horizontal = if (ultraCompact) 9.dp else 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (rating > 0) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = "Valutazione stelle",
                tint = if (rating > 0 || starStripOpen) IrisColors.AccentYellow else IrisColors.TextPrimary,
                modifier = Modifier.size(if (ultraCompact) 18.dp else 20.dp),
            )
            if (rating > 0) {
                Text(
                    text = rating.toString(),
                    color = IrisColors.AccentYellow,
                    style = IrisTextStyles.PillNumeric,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 3. Scarta
        DockIconAction(
            icon = Icons.Rounded.Close,
            contentDescription = "Scarta (X)",
            tint = if (pick == PickFlag.REJECTED) Color.White else IrisColors.RejectedRed,
            containerColor = if (pick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.SurfaceControl,
            borderColor = if (pick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.BorderSubtle,
            buttonSize = actionSize,
            onClick = onToggleReject,
        )

        // 4. Target / Selezionate
        DockTargetAction(
            targetStatus = targetStatus,
            buttonSize = actionSize,
            onClick = onTargetAction,
        )

        // 5. Cestino (.iris_trash/)
        DockIconAction(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = "Sposta nel cestino (Canc)",
            tint = IrisColors.TextPrimary,
            containerColor = IrisColors.SurfaceControl,
            borderColor = IrisColors.BorderSubtle,
            buttonSize = actionSize,
            onClick = onTrash,
        )

        // Collapse button
        DockIconAction(
            icon = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Comprimi barra",
            tint = IrisColors.TextSecondary,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            buttonSize = actionSize,
            onClick = onCollapse,
        )
    }
}

@Composable
private fun CompactStarStrip(
    currentRating: Int,
    ultraCompact: Boolean,
    onSelectRating: (Int) -> Unit,
) {
    val itemMinW = if (ultraCompact) 38.dp else 42.dp
    val itemMinH = if (ultraCompact) 40.dp else 44.dp
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(IrisColors.OverlayGlassDense)
            .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (value in 0..5) {
            val active = value == currentRating
            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = itemMinW, minHeight = itemMinH)
                    .clip(CircleShape)
                    .background(if (active) IrisColors.AccentYellow else IrisColors.SurfaceControl)
                    .border(
                        1.dp,
                        if (active) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                        CircleShape,
                    )
                    .clickable { onSelectRating(value) }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (value > 0) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = if (active) IrisColors.OnAccent else IrisColors.AccentYellow,
                        modifier = Modifier.size(12.dp),
                    )
                }
                Text(
                    text = value.toString(),
                    color = if (active) IrisColors.OnAccent else IrisColors.TextPrimary,
                    style = IrisTextStyles.PillNumeric,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun DockTargetAction(
    targetStatus: TargetAssetStatus,
    buttonSize: Dp,
    onClick: () -> Unit,
) {
    when (targetStatus.state) {
        TargetSyncState.COPIED -> {
            DockIconAction(
                icon = Icons.Rounded.CloudDone,
                contentDescription = "In Target (tocca per rimuovere copia)",
                tint = IrisColors.TargetText,
                containerColor = IrisColors.TargetCyan,
                borderColor = IrisColors.TargetCyan,
                buttonSize = buttonSize,
                onClick = onClick,
            )
        }
        TargetSyncState.QUEUED,
        TargetSyncState.COPYING -> {
            Box(
                modifier = Modifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(IrisColors.SurfaceControl)
                    .border(1.dp, IrisColors.TargetCyan, CircleShape)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = IrisColors.TargetCyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        TargetSyncState.ERROR -> {
            DockIconAction(
                icon = Icons.Rounded.ErrorOutline,
                contentDescription = "Errore copia Target (tocca per riprovare)",
                tint = IrisColors.RejectedRed,
                containerColor = IrisColors.SurfaceControl,
                borderColor = IrisColors.RejectedRed,
                buttonSize = buttonSize,
                onClick = onClick,
            )
        }
        TargetSyncState.NOT_COPIED -> {
            DockIconAction(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = "Copia in Target",
                tint = IrisColors.AccentYellow,
                containerColor = IrisColors.SurfaceControl,
                borderColor = IrisColors.BorderSubtle,
                buttonSize = buttonSize,
                onClick = onClick,
            )
        }
    }
}

@Composable
private fun DockIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    borderColor: Color,
    buttonSize: Dp = 44.dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Transient center-screen pill badge shown for 700 ms after Swipe Up (Pick) / Swipe Down (Reject).
 */
@Composable
fun GestureFeedbackBadge(
    feedback: GestureFeedback?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn() + scaleIn(initialScale = 0.88f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
        modifier = modifier,
    ) {
        if (feedback != null) {
            val (bg, fg, border, icon) = when (feedback.kind) {
                GestureFeedbackKind.PICKED -> FeedbackVisual(
                    bg = IrisColors.FeedbackPickedBg,
                    fg = IrisColors.PickedGreen,
                    border = IrisColors.PickedGreen,
                    icon = Icons.Rounded.Check,
                )
                GestureFeedbackKind.REJECTED -> FeedbackVisual(
                    bg = IrisColors.FeedbackRejectedBg,
                    fg = IrisColors.RejectedRed,
                    border = IrisColors.RejectedRed,
                    icon = Icons.Rounded.Close,
                )
                GestureFeedbackKind.CLEARED -> FeedbackVisual(
                    bg = IrisColors.OverlayGlassDense,
                    fg = IrisColors.TextPrimary,
                    border = IrisColors.BorderSubtle,
                    icon = Icons.Rounded.RemoveCircleOutline,
                )
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.5.dp, border, CircleShape)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = feedback.label.removePrefix("✓ ").removePrefix("✕ "),
                    color = fg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
                )
            }
        }
    }
}

private data class FeedbackVisual(
    val bg: Color,
    val fg: Color,
    val border: Color,
    val icon: ImageVector,
)

private const val DOCK_AUTO_COLLAPSE_MS = 3_500L
