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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.state.GestureFeedback
import io.github.newtonh725.irismobile.ui.state.GestureFeedbackKind
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import kotlinx.coroutines.delay

/**
 * Unified floating expandable culling dock shared by Phone and Tablet Single View.
 * - Compact state (default): translucent pill showing Pick/Reject dot + Star rating (+ Target sync).
 * - Expanded state (on tap): 5 vital actions (Pick, Compact 0..5 Star Selector, Reject, Target, Trash)
 *   plus collapse button, auto-collapsing after 3.5 s of inactivity, on photo change, or photo tap.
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
) {
    var starStripOpen by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    fun bumpTimer() {
        interactionNonce++
    }

    // Auto-collapse when switching photos
    LaunchedEffect(asset.id) {
        starStripOpen = false
        if (expanded) {
            onExpandedChange(false)
        }
    }

    // Close star micro-strip whenever dock collapses
    LaunchedEffect(expanded) {
        if (!expanded) {
            starStripOpen = false
        }
    }

    // Auto-collapse after 3.5 seconds of inactivity on the dock or star strip
    LaunchedEffect(expanded, interactionNonce) {
        if (expanded) {
            delay(DOCK_AUTO_COLLAPSE_MS)
            starStripOpen = false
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
                onSelectRating = { rating ->
                    onRatingTap(rating)
                    starStripOpen = false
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
                onTogglePick = {
                    bumpTimer()
                    onTogglePick(PickFlag.PICKED)
                },
                onToggleStarStrip = {
                    bumpTimer()
                    starStripOpen = !starStripOpen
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
                    onExpandedChange(false)
                    onTrash()
                },
                onCollapse = {
                    starStripOpen = false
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
            .background(Color(0xE01C1C1E))
            .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.85f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val dotColor = when (pick) {
            PickFlag.PICKED -> IrisColors.PickedGreen
            PickFlag.REJECTED -> IrisColors.RejectedRed
            PickFlag.NONE -> IrisColors.TextSecondary.copy(alpha = 0.45f)
        }
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor),
        )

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
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        when (targetStatus.state) {
            TargetSyncState.COPIED -> {
                Text(
                    text = "✓",
                    color = IrisColors.PickedGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            TargetSyncState.QUEUED,
            TargetSyncState.COPYING -> {
                CircularProgressIndicator(
                    color = IrisColors.AccentYellow,
                    strokeWidth = 1.6.dp,
                    modifier = Modifier.size(11.dp),
                )
            }
            TargetSyncState.ERROR -> {
                Text(
                    text = "!",
                    color = IrisColors.RejectedRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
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
    onTogglePick: () -> Unit,
    onToggleStarStrip: () -> Unit,
    onToggleReject: () -> Unit,
    onTargetAction: () -> Unit,
    onTrash: () -> Unit,
    onCollapse: () -> Unit,
) {
    val pick = asset.culling.pick
    val rating = asset.culling.rating

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xEB1C1C1E))
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(28.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1. Pick
        DockIconAction(
            icon = Icons.Rounded.Check,
            contentDescription = "Pick (P)",
            tint = if (pick == PickFlag.PICKED) IrisColors.PickedText else IrisColors.PickedGreen,
            containerColor = if (pick == PickFlag.PICKED) IrisColors.PickedGreen else Color(0xFF262629),
            borderColor = if (pick == PickFlag.PICKED) IrisColors.PickedGreen else IrisColors.BorderSubtle,
            onClick = onTogglePick,
        )

        // 2. Compact Star Selector trigger (★ or ★ 3)
        Row(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .widthIn(min = 48.dp)
                .clip(CircleShape)
                .background(
                    when {
                        starStripOpen -> IrisColors.AccentYellow.copy(alpha = 0.24f)
                        rating > 0 -> IrisColors.AccentYellow.copy(alpha = 0.16f)
                        else -> Color(0xFF262629)
                    },
                )
                .border(
                    1.dp,
                    if (starStripOpen || rating > 0) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                    CircleShape,
                )
                .clickable(onClick = onToggleStarStrip)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (rating > 0) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = "Valutazione stelle",
                tint = if (rating > 0 || starStripOpen) IrisColors.AccentYellow else IrisColors.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
            if (rating > 0) {
                Text(
                    text = rating.toString(),
                    color = IrisColors.AccentYellow,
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
            containerColor = if (pick == PickFlag.REJECTED) IrisColors.RejectedRed else Color(0xFF262629),
            borderColor = if (pick == PickFlag.REJECTED) IrisColors.RejectedRed else IrisColors.BorderSubtle,
            onClick = onToggleReject,
        )

        // 4. Target / Selezionate
        DockTargetAction(
            targetStatus = targetStatus,
            onClick = onTargetAction,
        )

        // 5. Cestino (.iris_trash/)
        DockIconAction(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = "Sposta nel cestino (Canc)",
            tint = IrisColors.TextPrimary,
            containerColor = Color(0xFF262629),
            borderColor = IrisColors.BorderSubtle,
            onClick = onTrash,
        )

        // Collapse button
        DockIconAction(
            icon = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Comprimi barra",
            tint = IrisColors.TextSecondary,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            onClick = onCollapse,
        )
    }
}

@Composable
private fun CompactStarStrip(
    currentRating: Int,
    onSelectRating: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF01C1C1E))
            .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (value in 0..5) {
            val active = value == currentRating
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 42.dp, minHeight = 44.dp)
                    .clip(CircleShape)
                    .background(if (active) IrisColors.AccentYellow else Color(0xFF262629))
                    .border(
                        1.dp,
                        if (active) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                        CircleShape,
                    )
                    .clickable { onSelectRating(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (value == 0) "0" else "★$value",
                    color = if (active) IrisColors.OnAccent else IrisColors.TextPrimary,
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
    onClick: () -> Unit,
) {
    when (targetStatus.state) {
        TargetSyncState.COPIED -> {
            DockIconAction(
                icon = Icons.Rounded.CloudDone,
                contentDescription = "In Target ✓ (tocca per rimuovere copia)",
                tint = IrisColors.PickedText,
                containerColor = IrisColors.PickedGreen,
                borderColor = IrisColors.PickedGreen,
                onClick = onClick,
            )
        }
        TargetSyncState.QUEUED,
        TargetSyncState.COPYING -> {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF262629))
                    .border(1.dp, IrisColors.AccentYellow, CircleShape)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = IrisColors.AccentYellow,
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
                containerColor = Color(0xFF262629),
                borderColor = IrisColors.RejectedRed,
                onClick = onClick,
            )
        }
        TargetSyncState.NOT_COPIED -> {
            DockIconAction(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = "Copia in Target",
                tint = IrisColors.AccentYellow,
                containerColor = Color(0xFF262629),
                borderColor = IrisColors.BorderSubtle,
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
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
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
            val (bg, fg, border) = when (feedback.kind) {
                GestureFeedbackKind.PICKED -> Triple(
                    Color(0xE6143321),
                    IrisColors.PickedGreen,
                    IrisColors.PickedGreen,
                )
                GestureFeedbackKind.REJECTED -> Triple(
                    Color(0xE63B1214),
                    IrisColors.RejectedRed,
                    IrisColors.RejectedRed,
                )
                GestureFeedbackKind.CLEARED -> Triple(
                    Color(0xE61C1C1E),
                    IrisColors.TextPrimary,
                    IrisColors.BorderSubtle,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.5.dp, border, CircleShape)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = feedback.label,
                    color = fg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
                )
            }
        }
    }
}

private const val DOCK_AUTO_COLLAPSE_MS = 3_500L
