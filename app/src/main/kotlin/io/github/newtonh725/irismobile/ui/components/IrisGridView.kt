package io.github.newtonh725.irismobile.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles
import kotlinx.coroutines.delay

private const val THUMB_DECODE_EDGE = AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE
private const val FLING_DEBOUNCE_MS = 80L

@Composable
fun IrisGridView(
    assets: List<PhotoAsset>,
    targetSyncByAssetId: Map<Long, TargetAssetStatus>,
    selectedIndex: Int,
    thumbSizeDp: Int,
    showTopBar: Boolean,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    onSelectIndex: (Int) -> Unit,
    onOpenSingle: (Int) -> Unit,
    onRequestRemoveFromTarget: (Long) -> Unit,
    modifier: Modifier = Modifier,
    loadDiskCachedThumbnail: suspend (PhotoAsset, Int) -> Bitmap? = { _, _ -> null },
    cacheGeneration: Long = 0L,
    compact: Boolean = false,
    evaluationMode: Boolean = false,
    fixedColumns: Int? = null,
    onBackupAsset: (Long) -> Unit = {},
) {
    val gridState = rememberLazyGridState()
    val layoutDirection = LocalLayoutDirection.current
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()

    LaunchedEffect(selectedIndex, assets.size, assets.firstOrNull()?.id) {
        if (selectedIndex in assets.indices) {
            val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
            if (!visible) {
                runCatching { gridState.scrollToItem(selectedIndex) }
            }
        }
    }

    if (assets.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Nessuna foto corrisponde al filtro attivo",
                color = IrisColors.TextSecondary,
                fontSize = 14.sp,
            )
        }
        return
    }

    val spacing = if (compact) 6.dp else 10.dp
    val horizontalPad = if (compact) 6.dp else 12.dp
    val hideFilename = compact && (fixedColumns ?: 0) >= 4
    val ultraCompactRating = compact && (fixedColumns ?: 3) >= 4

    val topPadding = safeInsets.calculateTopPadding() + if (showTopBar) 56.dp else 12.dp
    val bottomPadding = safeInsets.calculateBottomPadding() + if (compact) 16.dp else 24.dp
    val startPadding = safeInsets.calculateStartPadding(layoutDirection) + horizontalPad
    val endPadding = safeInsets.calculateEndPadding(layoutDirection) + horizontalPad

    LazyVerticalGrid(
        columns = if (fixedColumns != null) {
            GridCells.Fixed(fixedColumns.coerceAtLeast(1))
        } else {
            GridCells.Adaptive(minSize = thumbSizeDp.dp)
        },
        state = gridState,
        contentPadding = PaddingValues(
            start = startPadding,
            end = endPadding,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        modifier = modifier.fillMaxSize(),
    ) {
        itemsIndexed(
            items = assets,
            key = { _, item -> item.id },
        ) { index, asset ->
            val targetStatus = targetSyncByAssetId[asset.id] ?: TargetAssetStatus()
            IrisGridCard(
                asset = asset,
                targetStatus = targetStatus,
                selected = (index == selectedIndex),
                compact = compact,
                evaluationMode = evaluationMode,
                hideFilename = hideFilename,
                ultraCompactRating = ultraCompactRating,
                cacheGeneration = cacheGeneration,
                isScrollInProgress = { gridState.isScrollInProgress },
                getCachedThumbnail = getCachedThumbnail,
                loadDiskCachedThumbnail = loadDiskCachedThumbnail,
                loadThumbnail = loadThumbnail,
                onClick = {
                    if (compact) {
                        onOpenSingle(index)
                    } else {
                        onSelectIndex(index)
                    }
                },
                onDoubleClick = if (compact) null else ({ onOpenSingle(index) }),
                onBadgeRemoveTargetClick = { onRequestRemoveFromTarget(asset.id) },
                onBackupAsset = {
                    onSelectIndex(index)
                    onBackupAsset(asset.id)
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IrisGridCard(
    asset: PhotoAsset,
    targetStatus: TargetAssetStatus,
    selected: Boolean,
    compact: Boolean,
    evaluationMode: Boolean,
    hideFilename: Boolean,
    ultraCompactRating: Boolean,
    cacheGeneration: Long,
    isScrollInProgress: () -> Boolean,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadDiskCachedThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    onClick: () -> Unit,
    onDoubleClick: (() -> Unit)?,
    onBadgeRemoveTargetClick: () -> Unit,
    onBackupAsset: () -> Unit,
) {
    var thumbBitmap by remember(asset.id, cacheGeneration) {
        mutableStateOf(getCachedThumbnail(asset.id, THUMB_DECODE_EDGE))
    }
    val latestIsScrollInProgress by rememberUpdatedState(isScrollInProgress)

    LaunchedEffect(asset.id, cacheGeneration) {
        if (thumbBitmap == null) {
            val diskHit = loadDiskCachedThumbnail(asset, THUMB_DECODE_EDGE)
            if (diskHit != null) {
                thumbBitmap = diskHit
            } else {
                if (latestIsScrollInProgress()) {
                    while (latestIsScrollInProgress()) {
                        delay(40L)
                    }
                    delay(FLING_DEBOUNCE_MS)
                }
                thumbBitmap = loadThumbnail(asset, THUMB_DECODE_EDGE)
            }
        }
    }

    val statusBorderColor = if (targetStatus.isBackedUp) {
        IrisColors.PickedGreen
    } else {
        IrisColors.BorderSubtle
    }
    val cardRadius = if (compact) 8.dp else 10.dp

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(cardRadius))
            .background(IrisColors.SurfaceCard)
            .irisCardOutline(
                selected = selected,
                statusColor = statusBorderColor,
                cornerRadius = cardRadius,
                statusWidth = if (compact) 1.5.dp else 2.dp,
            )
            .combinedClickable(
                onClick = onClick,
                onDoubleClick = onDoubleClick,
                onLongClick = onBackupAsset,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .background(IrisColors.CanvasBg),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = thumbBitmap
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = asset.stem,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = IrisColors.TextSecondary.copy(alpha = 0.35f),
                    modifier = Modifier.size(26.dp),
                )
            }

            // Top-left target backup indicator
            IrisStatusBadges(
                targetStatus = targetStatus,
                compact = compact,
                onTargetClick = if (targetStatus.isBackedUp) onBadgeRemoveTargetClick else null,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(if (compact) 4.dp else 6.dp),
            )

            // Top-right unified format badge
            IrisFormatBadge(
                kind = asset.kind,
                compact = true,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(if (compact) 4.dp else 6.dp),
            )
        }

        // Card footer: truncated stem on left + vector stars on right (when evaluationMode is on)
        val showStars = evaluationMode && asset.culling.rating > 0
        if (!hideFilename || showStars) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (compact) 6.dp else 8.dp,
                        vertical = if (compact) 4.dp else 6.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (!hideFilename) {
                    Text(
                        text = asset.stem,
                        color = IrisColors.TextPrimary,
                        fontSize = if (compact) 10.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showStars) {
                    if (!hideFilename) Spacer(Modifier.width(6.dp))
                    IrisStarRatingBadge(
                        rating = asset.culling.rating,
                        ultraCompact = ultraCompactRating,
                    )
                }
            }
        }
    }
}
