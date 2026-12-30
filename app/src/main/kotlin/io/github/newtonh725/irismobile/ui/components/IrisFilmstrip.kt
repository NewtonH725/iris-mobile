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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.adaptive.LocalIrisLayout
import io.github.newtonh725.irismobile.ui.theme.IrisColors

private const val FILMSTRIP_THUMB_EDGE = AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE

object IrisFilmstripMetrics {
    val HANDLE_OPEN_HEIGHT = 20.dp
    val HANDLE_CLOSED_HEIGHT = 22.dp
    val STRIP_PHONE_HEIGHT = 72.dp
    val STRIP_PHONE_LANDSCAPE_HEIGHT = 56.dp
    val STRIP_TABLET_HEIGHT = 104.dp

    fun stripHeightFor(profile: IrisLayoutProfile): Dp = when {
        profile.isPhoneLandscape -> STRIP_PHONE_LANDSCAPE_HEIGHT
        profile.isPhone -> STRIP_PHONE_HEIGHT
        else -> STRIP_TABLET_HEIGHT
    }
}

/**
 * Collapsible Filmstrip with integrated top drag/tap handle when open, and a discrete
 * bottom tab handle (with enlarged touch target) when closed.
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
    sortDescending: Boolean = false,
    onToggleSortDirection: () -> Unit = {},
    compact: Boolean = false,
    evaluationMode: Boolean = false,
    cacheGeneration: Long = 0L,
) {
    if (!showContainer) return

    val profile = LocalIrisLayout.current
    val stripHeight = IrisFilmstripMetrics.stripHeightFor(profile)
    val dragThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
    val latestOnSetExpanded by rememberUpdatedState(onSetExpanded)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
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
                    .background(IrisColors.SurfacePanel.copy(alpha = 0.90f)),
            ) {
                HorizontalDivider(color = IrisColors.BorderSubtle)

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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stripHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .width(44.dp)
                            .fillMaxHeight()
                            .clickable(onClick = onToggleSortDirection)
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = if (sortDescending) {
                                    "Inverti ordine (Z-A attivo)"
                                } else {
                                    "Inverti ordine (A-Z attivo)"
                                }
                            },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val tint = if (sortDescending) IrisColors.AccentYellow else IrisColors.TextPrimary
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(if (compact) 18.dp else 20.dp),
                        )
                        Text(
                            text = if (sortDescending) "Z-A" else "A-Z",
                            color = tint,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    VerticalDivider(color = IrisColors.BorderSubtle)

                    LazyRow(
                        state = listState,
                        contentPadding = PaddingValues(
                            horizontal = if (compact) 8.dp else 12.dp,
                            vertical = if (compact) 4.dp else 8.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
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
                                evaluationMode = evaluationMode,
                                isLandscapeCompact = profile.isPhoneLandscape,
                                getCachedThumbnail = getCachedThumbnail,
                                loadThumbnail = loadThumbnail,
                                cacheGeneration = cacheGeneration,
                                onClick = { onSelectIndex(index) },
                            )
                        }
                    }
                }
            }
        }

        // Discrete bottom tab handle when closed: 40.dp hit-box wrapping 22.dp visual tab
        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .filmstripHandleGestures(
                        dragDirectionSign = -1f,
                        dragThresholdPx = dragThresholdPx,
                        actionLabel = "Mostra Filmstrip (B)",
                        onTrigger = { latestOnSetExpanded(true) },
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Row(
                    modifier = Modifier
                        .height(IrisFilmstripMetrics.HANDLE_CLOSED_HEIGHT)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(IrisColors.OverlayGlass)
                        .border(
                            1.dp,
                            IrisColors.BorderSubtle,
                            RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                        )
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = IrisColors.TextSecondary,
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
    evaluationMode: Boolean,
    isLandscapeCompact: Boolean,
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

    val statusBorderColor = if (targetStatus.isBackedUp) {
        IrisColors.PickedGreen
    } else {
        IrisColors.BorderSubtle
    }
    val cardWidth = when {
        isLandscapeCompact -> 64.dp
        compact -> 76.dp
        else -> 116.dp
    }
    val cardHeight = when {
        isLandscapeCompact -> 46.dp
        compact -> 56.dp
        else -> 86.dp
    }
    val cornerRadius = if (compact) 8.dp else 10.dp

    Box(
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(IrisColors.CanvasBg)
            .irisCardOutline(
                selected = active,
                statusColor = statusBorderColor,
                cornerRadius = cornerRadius,
                statusWidth = 1.5.dp,
            )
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
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoCamera,
                contentDescription = null,
                tint = IrisColors.TextSecondary.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp),
            )
        }

        IrisStatusBadges(
            targetStatus = targetStatus,
            compact = true,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(4.dp),
        )

        IrisFormatBadge(
            kind = asset.kind,
            compact = true,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp),
        )

        if (evaluationMode) {
            IrisStarRatingBadge(
                rating = asset.culling.rating,
                ultraCompact = compact,
                withScrim = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp),
            )
        }
    }
}
