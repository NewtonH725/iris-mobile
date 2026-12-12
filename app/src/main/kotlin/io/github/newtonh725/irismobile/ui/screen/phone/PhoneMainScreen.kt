package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.canvas.IrisPhotoPager
import io.github.newtonh725.irismobile.ui.components.ExifBottomSheet
import io.github.newtonh725.irismobile.ui.components.ExifCullingPill
import io.github.newtonh725.irismobile.ui.components.IrisFilmstrip
import io.github.newtonh725.irismobile.ui.components.IrisGridView
import io.github.newtonh725.irismobile.ui.components.IrisZoomBar
import io.github.newtonh725.irismobile.ui.components.ThumbCullingLeftRail
import io.github.newtonh725.irismobile.ui.components.ThumbCullingRightRail
import io.github.newtonh725.irismobile.ui.screen.IrisScreenCallbacks
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors

/**
 * Dedicated Smartphone layout (sw < 600dp):
 * - Portrait: stacked chrome (top bar, full-bleed canvas/grid, compact filmstrip, thumb-zone bottom bar)
 * - Landscape: full-bleed canvas/grid with overlay top bar, safeDrawing side rails, and compact pill
 */
@Composable
fun BoxScope.PhoneMainScreen(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
) {
    val showTopBar = !state.isFullscreen || state.topBarVisibleInFullscreen
    val showBottomOverlays = !state.isFullscreen || state.overlaysVisible
    val currentAsset = state.currentAsset
    val decoded = state.currentPhoto

    if (!profile.isLandscape) {
        // Portrait: stacked column so nothing floats over the photo
        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = showTopBar) {
                PhoneTopBar(
                    state = state,
                    canvasController = canvasController,
                    callbacks = callbacks,
                    overlay = false,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                PhoneWorkspaceContent(
                    state = state,
                    callbacks = callbacks,
                    canvasController = canvasController,
                    gridTopPaddingDp = 8,
                )
            }

            IrisFilmstrip(
                visible = !state.quickCullMode && state.viewMode == ViewMode.SINGLE && state.filmstripOpen && showBottomOverlays,
                assets = state.filteredAssets,
                targetSyncByAssetId = state.targetSyncByAssetId,
                currentIndex = state.currentIndex,
                getCachedThumbnail = callbacks.getCachedThumbnail,
                loadThumbnail = callbacks.loadThumbnail,
                onSelectIndex = callbacks.onSelectIndex,
                compact = true,
                cacheGeneration = state.cacheGeneration,
            )

            AnimatedVisibility(
                visible = state.viewMode == ViewMode.SINGLE &&
                    state.showThumbCullingRail &&
                    showBottomOverlays &&
                    currentAsset != null,
            ) {
                if (currentAsset != null) {
                    PhoneCullingBar(
                        asset = currentAsset,
                        targetStatus = state.targetStatusFor(currentAsset.id),
                        exif = decoded?.exif,
                        showCullingPill = state.showCullingPill,
                        quickCullMode = state.quickCullMode,
                        showExifPanel = state.showExifPanel,
                        onRatingTap = callbacks.onRatingTap,
                        onTogglePick = callbacks.onTogglePickFlag,
                        onTrash = callbacks.onTrashCurrent,
                        onTargetAction = callbacks.onTargetActionForCurrent,
                        onShareRaw = callbacks.onShareRaw,
                        onToggleExifPanel = callbacks.onToggleExifPanel,
                        onTargetChipClick = { callbacks.onRequestRemoveTargetCopy(currentAsset.id) },
                    )
                }
            }
        }
    } else {
        // Landscape: maximize image with edge rails + overlay top bar
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    PhoneWorkspaceContent(
                        state = state,
                        callbacks = callbacks,
                        canvasController = canvasController,
                        gridTopPaddingDp = if (showTopBar) 68 else 8,
                    )

                    if (state.viewMode == ViewMode.SINGLE && currentAsset != null) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.showThumbCullingRail && showBottomOverlays,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(start = 12.dp),
                        ) {
                            ThumbCullingLeftRail(
                                currentPick = currentAsset.culling.pick,
                                onPick = { callbacks.onTogglePickFlag(PickFlag.PICKED) },
                                onReject = { callbacks.onTogglePickFlag(PickFlag.REJECTED) },
                                onTrash = callbacks.onTrashCurrent,
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.showThumbCullingRail && showBottomOverlays,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(end = 12.dp),
                        ) {
                            ThumbCullingRightRail(
                                targetStatus = state.currentTargetStatus,
                                onTargetAction = callbacks.onTargetActionForCurrent,
                                onShareRaw = callbacks.onShareRaw,
                                onToggleExifPanel = if (!state.quickCullMode) callbacks.onToggleExifPanel else null,
                                showExifPanel = state.showExifPanel,
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = !state.quickCullMode && showBottomOverlays && state.showCullingPill,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(bottom = 10.dp),
                        ) {
                            ExifCullingPill(
                                asset = currentAsset,
                                targetStatus = state.targetStatusFor(currentAsset.id),
                                exif = decoded?.exif,
                                compact = true,
                                onRatingTap = callbacks.onRatingTap,
                                onTogglePick = callbacks.onTogglePickFlag,
                                onTargetChipClick = { callbacks.onRequestRemoveTargetCopy(currentAsset.id) },
                            )
                        }

                        if (profile.widthDp >= 720f) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !state.quickCullMode && showBottomOverlays,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .windowInsetsPadding(WindowInsets.safeDrawing)
                                    .padding(end = 12.dp, bottom = 10.dp),
                            ) {
                                IrisZoomBar(
                                    currentZoom = canvasController.scale,
                                    minZoom = canvasController.minZoom,
                                    maxZoom = canvasController.maxZoom,
                                    isFitMode = canvasController.isFitMode,
                                    showSlider = false,
                                    onZoomChange = {
                                        canvasController.setZoomDirect(it)
                                        callbacks.onUserInteraction()
                                    },
                                    onStepZoom = {
                                        canvasController.stepZoom(it)
                                        callbacks.onUserInteraction()
                                    },
                                    onToggleFitOneToOne = {
                                        canvasController.toggleFitAndOneToOne()
                                        callbacks.onUserInteraction()
                                    },
                                )
                            }
                        }
                    }
                }

                IrisFilmstrip(
                    visible = !state.quickCullMode && state.viewMode == ViewMode.SINGLE && state.filmstripOpen && showBottomOverlays,
                    assets = state.filteredAssets,
                    targetSyncByAssetId = state.targetSyncByAssetId,
                    currentIndex = state.currentIndex,
                    getCachedThumbnail = callbacks.getCachedThumbnail,
                    loadThumbnail = callbacks.loadThumbnail,
                    onSelectIndex = callbacks.onSelectIndex,
                    compact = true,
                    cacheGeneration = state.cacheGeneration,
                )
            }

            AnimatedVisibility(
                visible = showTopBar,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                PhoneTopBar(
                    state = state,
                    canvasController = canvasController,
                    callbacks = callbacks,
                    overlay = true,
                )
            }
        }
    }

    if (state.isFullscreen && !showTopBar && (profile.isLandscape || state.viewMode == ViewMode.GRID)) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 6.dp)
                .clip(CircleShape)
                .background(IrisColors.PillBg)
                .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                .clickable(onClick = callbacks.onUserInteraction)
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Mostra barra superiore",
                tint = IrisColors.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }

    if (!state.quickCullMode && state.showExifPanel) {
        ExifBottomSheet(
            asset = currentAsset,
            decodedPhoto = decoded,
            onDismiss = { callbacks.onSetShowExifPanel(false) },
        )
    }
}

@Composable
private fun BoxScope.PhoneWorkspaceContent(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    gridTopPaddingDp: Int,
) {
    val decoded = state.currentPhoto

    when (state.viewMode) {
        ViewMode.GRID -> {
            IrisGridView(
                assets = state.filteredAssets,
                targetSyncByAssetId = state.targetSyncByAssetId,
                selectedIndex = state.currentIndex,
                thumbSizeDp = state.gridThumbSizeDp,
                contentTopPaddingDp = gridTopPaddingDp,
                getCachedThumbnail = callbacks.getCachedThumbnail,
                loadDiskCachedThumbnail = callbacks.loadDiskCachedThumbnail,
                loadThumbnail = callbacks.loadThumbnail,
                cacheGeneration = state.cacheGeneration,
                onSelectIndex = callbacks.onSelectIndex,
                onOpenSingle = callbacks.onOpenSingleFromGrid,
                onRequestRemoveFromTarget = callbacks.onRequestRemoveTargetCopy,
                compact = true,
                fixedColumns = state.phoneGridColumns,
                onTogglePickForAsset = callbacks.onTogglePickFlagForAsset,
                onClearPickForAsset = callbacks.onClearPickFlagForAsset,
                onSetRatingForAsset = callbacks.onSetRatingForAsset,
                onCopyAssetToSelected = callbacks.onCopyAssetToSelected,
                onMoveAssetToSelected = callbacks.onMoveAssetToSelected,
                onShareAsset = callbacks.onShareRawForAsset,
                onTrashAsset = callbacks.onTrashAssetById,
            )
        }

        ViewMode.SINGLE -> {
            if (state.filteredAssets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(onClick = callbacks.onSingleCanvasTapInFit),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Nessuna foto corrisponde al filtro attivo",
                        color = IrisColors.TextSecondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                IrisPhotoPager(
                    assets = state.filteredAssets,
                    currentIndex = state.currentIndex,
                    currentPhoto = decoded,
                    canvasController = canvasController,
                    getCachedFullPhoto = callbacks.getCachedFullPhoto,
                    loadPagePhoto = callbacks.loadPagePhoto,
                    getCachedThumbnail = callbacks.getCachedThumbnail,
                    loadDiskCachedThumbnail = callbacks.loadDiskCachedThumbnail,
                    cacheGeneration = state.cacheGeneration,
                    onPageChanged = callbacks.onPagerPageChanged,
                    onPageSettled = callbacks.onPagerPageSettled,
                    onSingleTapInFit = callbacks.onSingleCanvasTapInFit,
                    onUserInteraction = callbacks.onUserInteraction,
                )
            }
        }
    }

    if (state.isScanning || state.isDecodingSlow || state.isBatchRunning) {
        val statusLabel = when {
            state.isScanning -> "Scansione…"
            state.isBatchRunning -> "Elaborazione…"
            else -> "Decodifica…"
        }
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(CircleShape)
                .background(IrisColors.PillBg)
                .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                color = IrisColors.AccentYellow,
                strokeWidth = 2.2.dp,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = statusLabel,
                color = IrisColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
