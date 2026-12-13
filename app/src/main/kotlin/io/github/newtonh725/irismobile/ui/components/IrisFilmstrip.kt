package io.github.newtonh725.irismobile.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel

private const val FILMSTRIP_THUMB_EDGE = AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE

object IrisFilmstripMetrics {
    val HANDLE_OPEN_HEIGHT = 20.dp
    val HANDLE_CLOSED_HEIGHT = 22.dp
    val STRIP_PHONE_HEIGHT = 72.dp
    val STRIP_TABLET_HEIGHT = 104.dp
}

/**
 * Collapsible Filmstrip with integrated top drag/tap handle when open, and a discrete
 * bottom tab handle when closed. Open by default and persistent via ConfigRepository.
 */
@Composable
fun IrisFilmstrip(
    showContainer: Boolean,
    expanded: Boolean,
    assets: List<PhotoAsset>,
    targetSyncByAssetId: Map<Long, TargetAssetStatus>,
    currentIndex: Int,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    onSelectIndex: (Int) -> Unit,
    onSetExpanded: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    cacheGeneration: Long = 0L,
) {
    if (!showContainer) return

    val dragThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
    val latestOnSetExpanded by rememberUpdatedState(onSetExpanded)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically(animationSpec = tween(180)) { it } + fadeIn(tween(180)),
            exit = slideOutVertically(animationSpec = tween(180)) { it } + fadeOut(tween(180)),
        ) {
            val listState = rememberLazyListState()

            LaunchedEffect(currentIndex, assets.size) {
                if (currentIndex in assets.indices) {
                    runCatching { listState.animateScrollToItem(currentIndex) }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IrisColors.CanvasBg.copy(alpha = 0.88f))
                    .border(1.dp, IrisColors.BorderSubtle),
            ) {
                // Integrated 20.dp handle bar: tap or swipe down to collapse
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IrisFilmstripMetrics.HANDLE_OPEN_HEIGHT)
                        .filmstripHandleGestures(
                            dragDirectionSign = 1f,
                            dragThresholdPx = dragThresholdPx,
                            actionLabel = "Nascondi Filmstrip (B)",
                            onTrigger = { latestOnSetExpanded(false) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.35f)),
                    )
                }

                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(
                        horizontal = if (compact) 8.dp else 12.dp,
                        vertical = if (compact) 6.dp else 8.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(
                            if (compact) IrisFilmstripMetrics.STRIP_PHONE_HEIGHT
                            else IrisFilmstripMetrics.STRIP_TABLET_HEIGHT,
                        ),
                ) {
                    itemsIndexed(
                        items = assets,
                        key = { _, item -> item.id },
                    ) { index, asset ->
                        val targetStatus = targetSyncByAssetId[asset.id] ?: TargetAssetStatus()
                        FilmstripCard(
                            asset = asset,
                            targetStatus = targetStatus,
                            active = (index == currentIndex),
                            compact = compact,
                            getCachedThumbnail = getCachedThumbnail,
                            loadThumbnail = loadThumbnail,
                            cacheGeneration = cacheGeneration,
                            onClick = { onSelectIndex(index) },
                        )
                    }
                }
            }
        }

        // Discrete bottom tab handle when closed: tap or swipe up to reopen
        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IrisFilmstripMetrics.HANDLE_CLOSED_HEIGHT)
                    .filmstripHandleGestures(
                        dragDirectionSign = -1f,
                        dragThresholdPx = dragThresholdPx,
                        actionLabel = "Mostra Filmstrip (B)",
                        onTrigger = { latestOnSetExpanded(true) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .height(IrisFilmstripMetrics.HANDLE_CLOSED_HEIGHT)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(Color(0xB81C1C1E))
                        .border(
                            1.dp,
                            IrisColors.BorderSubtle,
                            RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                        )
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun Modifier.filmstripHandleGestures(
    dragDirectionSign: Float,
    dragThresholdPx: Float,
    actionLabel: String,
    onTrigger: () -> Unit,
): Modifier = this
    .semantics(mergeDescendants = true) {
        role = Role.Button
        contentDescription = actionLabel
        onClick(label = actionLabel) {
            onTrigger()
            true
        }
    }
    .pointerInput(dragDirectionSign, dragThresholdPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var triggered = false
            var cumulativeY = 0f
            var movedBeyondSlop = false
            val touchSlop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (!triggered && !movedBeyondSlop) {
                        change.consume()
                        onTrigger()
                    }
                    break
                }
                cumulativeY += (change.position.y - change.previousPosition.y)
                if ((change.position - down.position).getDistance() > touchSlop) {
                    movedBeyondSlop = true
                }
                if (!triggered && cumulativeY * dragDirectionSign >= dragThresholdPx) {
                    triggered = true
                    change.consume()
                    onTrigger()
                } else if (movedBeyondSlop) {
                    change.consume()
                }
            }
        }
    }

@Composable
private fun FilmstripCard(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    active: Boolean,
    compact: Boolean,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    cacheGeneration: Long,
    onClick: () -> Unit,
) {
    var thumb by remember(asset.id, cacheGeneration) {
        mutableStateOf(getCachedThumbnail(asset.id, FILMSTRIP_THUMB_EDGE))
    }

    LaunchedEffect(asset.id, cacheGeneration) {
        if (thumb == null) {
            thumb = loadThumbnail(asset, FILMSTRIP_THUMB_EDGE)
        }
    }

    val isRejected = asset.culling.pick == PickFlag.REJECTED
    val statusBorderColor = when {
        asset.culling.pick == PickFlag.REJECTED -> IrisColors.RejectedRed
        asset.culling.pick == PickFlag.PICKED || targetStatus.isBackedUp -> IrisColors.PickedGreen
        else -> IrisColors.BorderSubtle
    }
    val outerModifier = if (active) {
        Modifier
            .border(2.dp, IrisColors.AccentYellow, RoundedCornerShape(10.dp))
            .padding(2.dp)
    } else {
        Modifier
    }

    Box(
        modifier = outerModifier
            .size(
                width = if (compact) 76.dp else 116.dp,
                height = if (compact) 56.dp else 86.dp,
            )
            .clip(RoundedCornerShape(8.dp))
            .background(IrisColors.CanvasBg)
            .border(1.5.dp, statusBorderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = thumb
        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
            val img = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = asset.stem,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isRejected) IrisColors.RejectedAlpha else 1f),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoCamera,
                contentDescription = null,
                tint = IrisColors.TextSecondary.copy(alpha = 0.35f),
                modifier = Modifier.size(22.dp),
            )
        }

        if (asset.culling.pick != PickFlag.NONE || targetStatus.state != TargetSyncState.NOT_COPIED) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8121212))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (asset.culling.pick != PickFlag.NONE) {
                    val symbol = if (asset.culling.pick == PickFlag.PICKED) "●" else "✕"
                    val fg = if (asset.culling.pick == PickFlag.PICKED) {
                        IrisColors.PickedGreen
                    } else {
                        IrisColors.RejectedRed
                    }
                    Text(text = symbol, color = fg, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                when (targetStatus.state) {
                    TargetSyncState.COPIED -> {
                        Text(text = "✓", color = IrisColors.PickedGreen, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    TargetSyncState.QUEUED,
                    TargetSyncState.COPYING -> {
                        CircularProgressIndicator(
                            color = IrisColors.AccentYellow,
                            strokeWidth = 1.2.dp,
                            modifier = Modifier.size(8.dp),
                        )
                    }
                    TargetSyncState.ERROR -> {
                        Text(text = "!", color = IrisColors.RejectedRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    TargetSyncState.NOT_COPIED -> Unit
                }
            }
        }

        val (badgeFg, badgeBg) = asset.kind.badgeColors()
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xB8121212))
                .background(badgeBg)
                .padding(horizontal = 4.dp, vertical = 1.dp),
        ) {
            Text(
                text = asset.kind.badgeLabel(),
                color = badgeFg,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        if (asset.culling.rating > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xB8121212))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "★".repeat(asset.culling.rating),
                    color = IrisColors.AccentYellow,
                    fontSize = 9.sp,
                )
            }
        }
    }
}
