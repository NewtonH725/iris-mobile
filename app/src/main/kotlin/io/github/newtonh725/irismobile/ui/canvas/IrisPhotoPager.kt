package io.github.newtonh725.irismobile.ui.canvas

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.decoder.DecodedPhoto
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Shared 1:1 horizontal photo pager used by both Tablet and Phone Single View.
 * Uses [HorizontalPager] with `beyondViewportPageCount = 1`, `16.dp` gallery spacing,
 * responsive 25% positional snap + non-bouncy spring, per-page LRU lookup, and deferred
 * settled-page hydration for EXIF/histogram and off-page zoom reset.
 */
@Composable
fun IrisPhotoPager(
    assets: List<PhotoAsset>,
    currentIndex: Int,
    currentPhoto: DecodedPhoto?,
    canvasController: IrisCanvasController,
    getCachedFullPhoto: (Long) -> DecodedPhoto?,
    loadPagePhoto: suspend (PhotoAsset) -> DecodedPhoto?,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    onPageChanged: (Int) -> Unit,
    onPageSettled: (Int) -> Unit,
    onSingleTapInFit: () -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (assets.isEmpty()) return

    val safeIndex = currentIndex.coerceIn(0, assets.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeIndex,
        pageCount = { assets.size },
    )

    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapPositionalThreshold = 0.25f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
    )

    val latestAssets by rememberUpdatedState(assets)
    val latestCurrentIndex by rememberUpdatedState(safeIndex)
    val latestOnPageChanged by rememberUpdatedState(onPageChanged)
    val latestOnPageSettled by rememberUpdatedState(onPageSettled)

    // Tracks pages emitted by the pager itself so rapid flings never trigger backward scrollToPage.
    val recentPagerPages = remember { mutableListOf<Int>() }
    // Guards against feedback loops during programmatic scrollToPage / animateScrollToPage.
    var pendingProgrammaticPage by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(safeIndex, assets.size) {
        val target = safeIndex.coerceIn(0, (assets.size - 1).coerceAtLeast(0))
        val activeAsset = assets.getOrNull(target)
        if (activeAsset != null) {
            canvasController.bindActiveAsset(activeAsset.id)
        }
        val recentIdx = recentPagerPages.indexOf(target)
        if (recentIdx >= 0) {
            repeat(recentIdx + 1) { recentPagerPages.removeAt(0) }
            return@LaunchedEffect
        }
        if (pagerState.currentPage != target) {
            pendingProgrammaticPage = target
            try {
                if (abs(target - pagerState.currentPage) == 1 && !pagerState.isScrollInProgress) {
                    pagerState.animateScrollToPage(
                        page = target,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                } else {
                    pagerState.scrollToPage(target)
                }
            } finally {
                if (pagerState.currentPage == target) {
                    pendingProgrammaticPage = null
                }
            }
        } else {
            pendingProgrammaticPage = null
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                val list = latestAssets
                val targetAsset = list.getOrNull(page) ?: return@collect
                canvasController.bindActiveAsset(targetAsset.id)

                val expected = pendingProgrammaticPage
                if (expected != null) {
                    if (page == expected) {
                        pendingProgrammaticPage = null
                    }
                    return@collect
                }

                if (page != latestCurrentIndex) {
                    if (recentPagerPages.size >= 8) {
                        recentPagerPages.removeAt(0)
                    }
                    recentPagerPages.add(page)
                    latestOnPageChanged(page)
                }
            }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val asset = latestAssets.getOrNull(settled) ?: return@collect
                canvasController.onSettledAsset(asset.id)
                latestOnPageSettled(settled)
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        pageSpacing = 16.dp,
        key = { index -> assets[index].id },
        flingBehavior = flingBehavior,
        userScrollEnabled = !canvasController.isHoldZoomActive,
        modifier = modifier.fillMaxSize(),
    ) { pageIndex ->
        val asset = assets[pageIndex]
        val pageController = remember(asset.id, canvasController) {
            canvasController.forAsset(asset.id)
        }

        var asyncDecoded by remember(asset.id) { mutableStateOf<DecodedPhoto?>(null) }
        val directOrCached = currentPhoto?.takeIf { it.assetId == asset.id && !it.bitmap.isRecycled }
            ?: asyncDecoded?.takeIf { !it.bitmap.isRecycled }
            ?: getCachedFullPhoto(asset.id)

        LaunchedEffect(asset.id, directOrCached == null) {
            if (directOrCached == null) {
                val loaded = loadPagePhoto(asset)
                if (loaded != null && !loaded.bitmap.isRecycled) {
                    asyncDecoded = loaded
                }
            }
        }

        val isRejected = asset.culling.pick == PickFlag.REJECTED
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isRejected) IrisColors.RejectedAlpha else 1f),
            contentAlignment = Alignment.Center,
        ) {
            if (directOrCached != null) {
                IrisCanvas(
                    assetId = directOrCached.assetId,
                    bitmap = directOrCached.bitmap,
                    controller = pageController,
                    onSingleTapInFit = onSingleTapInFit,
                    isPagerScrolling = { pagerState.isScrollInProgress },
                    onUserInteraction = onUserInteraction,
                )
            } else {
                // Instant thumbnail placeholder while full-res preview decodes on rapid swipes
                val thumb = remember(asset.id) {
                    getCachedThumbnail(asset.id, AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE)
                }
                if (thumb != null && !thumb.isRecycled && thumb.width > 0 && thumb.height > 0) {
                    val thumbImg = remember(thumb) { thumb.asImageBitmap() }
                    val tapSource = remember { MutableInteractionSource() }
                    Image(
                        bitmap = thumbImg,
                        contentDescription = asset.stem,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = tapSource,
                                indication = null,
                                onClick = onSingleTapInFit,
                            ),
                    )
                }
            }
        }
    }
}
