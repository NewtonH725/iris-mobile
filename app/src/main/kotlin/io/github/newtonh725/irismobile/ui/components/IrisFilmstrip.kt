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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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

@Composable
fun IrisFilmstrip(
    visible: Boolean,
    assets: List<PhotoAsset>,
    targetSyncByAssetId: Map<Long, TargetAssetStatus>,
    currentIndex: Int,
    getCachedThumbnail: (Long, Int) -> Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    cacheGeneration: Long = 0L,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(animationSpec = tween(180)) { it } + fadeIn(tween(180)),
        exit = slideOutVertically(animationSpec = tween(180)) { it } + fadeOut(tween(180)),
        modifier = modifier,
    ) {
        val listState = rememberLazyListState()

        LaunchedEffect(currentIndex, assets.size) {
            if (currentIndex in assets.indices) {
                runCatching { listState.animateScrollToItem(currentIndex) }
            }
        }

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 6.dp else 9.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 72.dp else 104.dp)
                .background(IrisColors.CanvasBg.copy(alpha = 0.86f))
                .border(1.dp, IrisColors.BorderSubtle),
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
