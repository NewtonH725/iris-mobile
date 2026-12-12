package io.github.newtonh725.irismobile.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

private const val THUMB_DECODE_EDGE = AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE
private const val FLING_DEBOUNCE_MS = 80L

@Composable
fun IrisGridView(
    assets: List<PhotoAsset>,
    targetSyncByAssetId: Map<Long, TargetAssetStatus>,
    selectedIndex: Int,
    thumbSizeDp: Int,
    contentTopPaddingDp: Int,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadDiskCachedThumbnail: suspend (PhotoAsset, Int) -> Bitmap? = { _, _ -> null },
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    cacheGeneration: Long = 0L,
    onSelectIndex: (Int) -> Unit,
    onOpenSingle: (Int) -> Unit,
    onRequestRemoveFromTarget: (Long) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    fixedColumns: Int? = null,
    onTogglePickForAsset: ((Long, PickFlag) -> Unit)? = null,
    onClearPickForAsset: ((Long) -> Unit)? = null,
    onSetRatingForAsset: ((Long, Int) -> Unit)? = null,
    onCopyAssetToSelected: ((Long) -> Unit)? = null,
    onMoveAssetToSelected: ((Long) -> Unit)? = null,
    onShareAsset: ((Long) -> Unit)? = null,
    onTrashAsset: ((Long) -> Unit)? = null,
) {
    val gridState = rememberLazyGridState()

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

    val spacing = if (compact) 4.dp else 10.dp
    val horizontalPad = if (compact) 4.dp else 12.dp
    val hideFilename = compact && (fixedColumns ?: 0) >= 4

    LazyVerticalGrid(
        columns = if (fixedColumns != null) {
            GridCells.Fixed(fixedColumns.coerceAtLeast(1))
        } else {
            GridCells.Adaptive(minSize = thumbSizeDp.dp)
        },
        state = gridState,
        contentPadding = PaddingValues(
            start = horizontalPad,
            end = horizontalPad,
            top = contentTopPaddingDp.dp,
            bottom = if (compact) 12.dp else 24.dp,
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
                hideFilename = hideFilename,
                cacheGeneration = cacheGeneration,
                isScrollInProgress = { gridState.isScrollInProgress },
                getCachedThumbnail = getCachedThumbnail,
                loadDiskCachedThumbnail = loadDiskCachedThumbnail,
                loadThumbnail = loadThumbnail,
                onClick = { onSelectIndex(index) },
                onDoubleClick = { onOpenSingle(index) },
                onBadgeRemoveTargetClick = { onRequestRemoveFromTarget(asset.id) },
                onTogglePick = onTogglePickForAsset?.let { cb -> { flag -> onSelectIndex(index); cb(asset.id, flag) } },
                onClearPick = onClearPickForAsset?.let { cb -> { onSelectIndex(index); cb(asset.id) } },
                onSetRating = onSetRatingForAsset?.let { cb -> { r -> onSelectIndex(index); cb(asset.id, r) } },
                onCopyToSelected = onCopyAssetToSelected?.let { cb -> { onSelectIndex(index); cb(asset.id) } },
                onMoveToSelected = onMoveAssetToSelected?.let { cb -> { onSelectIndex(index); cb(asset.id) } },
                onShare = onShareAsset?.let { cb -> { onSelectIndex(index); cb(asset.id) } },
                onTrash = onTrashAsset?.let { cb -> { onSelectIndex(index); cb(asset.id) } },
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
    hideFilename: Boolean,
    cacheGeneration: Long,
    isScrollInProgress: () -> Boolean,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadDiskCachedThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onBadgeRemoveTargetClick: () -> Unit,
    onTogglePick: ((PickFlag) -> Unit)?,
    onClearPick: (() -> Unit)?,
    onSetRating: ((Int) -> Unit)?,
    onCopyToSelected: (() -> Unit)?,
    onMoveToSelected: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onTrash: (() -> Unit)?,
) {
    var thumbBitmap by remember(asset.id, cacheGeneration) {
        mutableStateOf(getCachedThumbnail(asset.id, THUMB_DECODE_EDGE))
    }
    var contextMenuExpanded by remember { mutableStateOf(false) }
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

    val isRejected = asset.culling.pick == PickFlag.REJECTED
    val statusBorderColor = when {
        asset.culling.pick == PickFlag.REJECTED -> IrisColors.RejectedRed
        asset.culling.pick == PickFlag.PICKED || targetStatus.isBackedUp -> IrisColors.PickedGreen
        else -> IrisColors.BorderSubtle
    }
    val cardRadius = if (compact) 6.dp else 10.dp
    val outerRadius = if (compact) 8.dp else 12.dp
    val outerModifier = if (selected) {
        Modifier
            .border(2.dp, IrisColors.AccentYellow, RoundedCornerShape(outerRadius))
            .padding(2.dp)
    } else {
        Modifier
    }

    Box(modifier = outerModifier) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(cardRadius))
                .background(IrisColors.SurfaceCard)
                .border(if (compact) 1.5.dp else 2.dp, statusBorderColor, RoundedCornerShape(cardRadius))
                .combinedClickable(
                    onClick = onClick,
                    onDoubleClick = onDoubleClick,
                    onLongClick = {
                        onClick()
                        contextMenuExpanded = true
                    },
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
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (isRejected) IrisColors.RejectedAlpha else 1f),
                    )
                } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = IrisColors.TextSecondary.copy(alpha = 0.35f),
                    modifier = Modifier.size(28.dp),
                )
            }

            // Top-left pick/reject/target indicator
            if (asset.culling.pick != PickFlag.NONE || targetStatus.state != TargetSyncState.NOT_COPIED) {
                val badgeModifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8121212))
                    .let { base ->
                        if (targetStatus.isBackedUp) {
                            base.clickable(onClick = onBadgeRemoveTargetClick)
                        } else {
                            base
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)

                Row(
                    modifier = badgeModifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (asset.culling.pick != PickFlag.NONE) {
                        val symbol = if (asset.culling.pick == PickFlag.PICKED) "●" else "✕"
                        val fg = if (asset.culling.pick == PickFlag.PICKED) {
                            IrisColors.PickedGreen
                        } else {
                            IrisColors.RejectedRed
                        }
                        Text(
                            text = symbol,
                            color = fg,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    when (targetStatus.state) {
                        TargetSyncState.COPIED -> {
                            Text(
                                text = "✓",
                                color = IrisColors.PickedGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        TargetSyncState.QUEUED,
                        TargetSyncState.COPYING -> {
                            CircularProgressIndicator(
                                color = IrisColors.AccentYellow,
                                strokeWidth = 1.5.dp,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                        TargetSyncState.ERROR -> {
                            Text(
                                text = "!",
                                color = IrisColors.RejectedRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        TargetSyncState.NOT_COPIED -> Unit
                    }
                }
            }

            // Top-right format badge
            val (badgeFg, badgeBg) = asset.kind.badgeColors()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB8121212))
                    .background(badgeBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = asset.kind.badgeLabel(),
                    color = badgeFg,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Card footer: truncated stem on left + yellow stars on right (hidden if 0)
        if (!hideFilename || asset.culling.rating > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = if (compact) 4.dp else 6.dp),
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
                if (asset.culling.rating > 0) {
                    if (!hideFilename) Spacer(Modifier.width(6.dp))
                    Text(
                        text = "★".repeat(asset.culling.rating),
                        color = IrisColors.AccentYellow,
                        fontSize = if (compact) 9.sp else 10.sp,
                    )
                }
            }
        }
        }

        DropdownMenu(
            expanded = contextMenuExpanded,
            onDismissRequest = { contextMenuExpanded = false },
            containerColor = IrisColors.SurfaceCard,
        ) {
            DropdownMenuItem(
                text = { Text("Apri vista singola", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.Photo, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    contextMenuExpanded = false
                    onDoubleClick()
                },
            )
            if (onTogglePick != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (asset.culling.pick == PickFlag.PICKED) "Rimuovi Pick (P)" else "Pick (P)",
                            color = IrisColors.PickedGreen,
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Check, null, tint = IrisColors.PickedGreen) },
                    onClick = {
                        contextMenuExpanded = false
                        onTogglePick(PickFlag.PICKED)
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            if (asset.culling.pick == PickFlag.REJECTED) "Rimuovi Scartata (X)" else "Scarta (X)",
                            color = IrisColors.RejectedRed,
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Close, null, tint = IrisColors.RejectedRed) },
                    onClick = {
                        contextMenuExpanded = false
                        onTogglePick(PickFlag.REJECTED)
                    },
                )
            }
            if (onClearPick != null && asset.culling.pick != PickFlag.NONE) {
                DropdownMenuItem(
                    text = { Text("Rimuovi flag (U)", color = IrisColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null, tint = IrisColors.TextSecondary) },
                    onClick = {
                        contextMenuExpanded = false
                        onClearPick()
                    },
                )
            }
            if (onSetRating != null) {
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for (star in 1..5) {
                                val filled = star <= asset.culling.rating
                                Icon(
                                    imageVector = if (filled) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "$star stelle",
                                    tint = if (filled) IrisColors.AccentYellow else IrisColors.TextSecondary,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clickable {
                                            contextMenuExpanded = false
                                            onSetRating(star)
                                        },
                                )
                            }
                        }
                    },
                    onClick = {
                        contextMenuExpanded = false
                        onSetRating(0)
                    },
                )
            }
            HorizontalDivider(color = IrisColors.BorderSubtle)
            if (onCopyToSelected != null) {
                DropdownMenuItem(
                    text = { Text("Copia in Selezionate (Shift+C)", color = IrisColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.FileCopy, null, tint = IrisColors.TextSecondary) },
                    onClick = {
                        contextMenuExpanded = false
                        onCopyToSelected()
                    },
                )
            }
            if (onMoveToSelected != null) {
                DropdownMenuItem(
                    text = { Text("Sposta in Selezionate (Shift+M)", color = IrisColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, tint = IrisColors.TextSecondary) },
                    onClick = {
                        contextMenuExpanded = false
                        onMoveToSelected()
                    },
                )
            }
            if (targetStatus.isBackedUp) {
                DropdownMenuItem(
                    text = { Text("Rimuovi copia da Target (Shift+Canc)", color = IrisColors.RejectedRed) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null, tint = IrisColors.RejectedRed) },
                    onClick = {
                        contextMenuExpanded = false
                        onBadgeRemoveTargetClick()
                    },
                )
            }
            if (onShare != null) {
                DropdownMenuItem(
                    text = { Text("Apri / Condividi RAW", color = IrisColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.Share, null, tint = IrisColors.TextSecondary) },
                    onClick = {
                        contextMenuExpanded = false
                        onShare()
                    },
                )
            }
            if (onTrash != null) {
                DropdownMenuItem(
                    text = { Text("Sposta nel cestino (Canc)", color = IrisColors.RejectedRed) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = IrisColors.RejectedRed) },
                    onClick = {
                        contextMenuExpanded = false
                        onTrash()
                    },
                )
            }
        }
    }
}
