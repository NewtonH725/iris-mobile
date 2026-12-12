package io.github.newtonh725.irismobile.ui.screen.tablet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.canvas.IrisPhotoPager
import io.github.newtonh725.irismobile.ui.components.ExifBottomSheet
import io.github.newtonh725.irismobile.ui.components.ExifCullingPill
import io.github.newtonh725.irismobile.ui.components.ExifSidebarPane
import io.github.newtonh725.irismobile.ui.components.FilterMenuButton
import io.github.newtonh725.irismobile.ui.components.IrisFilmstrip
import io.github.newtonh725.irismobile.ui.components.IrisGridView
import io.github.newtonh725.irismobile.ui.components.IrisZoomBar
import io.github.newtonh725.irismobile.ui.components.OverflowMenuButton
import io.github.newtonh725.irismobile.ui.components.SelectedActionsMenuButton
import io.github.newtonh725.irismobile.ui.components.ThumbCullingLeftRail
import io.github.newtonh725.irismobile.ui.components.ThumbCullingRightRail
import io.github.newtonh725.irismobile.ui.screen.IrisScreenCallbacks
import io.github.newtonh725.irismobile.ui.screen.TopBarZoomPill
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel
import kotlin.math.roundToInt

/**
 * Dedicated Tablet / large-screen layout (sw >= 600dp).
 * Preserves the full-featured desktop-grade workspace: floating gradient top bar,
 * edge thumb-culling rails, bottom EXIF+zoom pill, optional filmstrip, and 320dp EXIF sidebar.
 */
@Composable
fun BoxScope.TabletMainScreen(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
) {
    val useExifSidebar = profile.useExifSidebar
    val showGridSizeSlider = profile.showGridSizeSlider
    val showTopBar = !state.isFullscreen || state.topBarVisibleInFullscreen
    val showBottomOverlays = !state.isFullscreen || state.overlaysVisible

    Row(modifier = Modifier.fillMaxSize()) {
        // Left/Center Photo Workspace (Canvas/Grid + Filmstrip)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize(),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val paneMaxWidth = maxWidth
                val stackBottomControls = paneMaxWidth < 760.dp
                val isCompactPill = paneMaxWidth < 600.dp
                val currentAsset = state.currentAsset
                val decoded = state.currentPhoto

                when (state.viewMode) {
                    ViewMode.GRID -> {
                        IrisGridView(
                            assets = state.filteredAssets,
                            targetSyncByAssetId = state.targetSyncByAssetId,
                            selectedIndex = state.currentIndex,
                            thumbSizeDp = state.gridThumbSizeDp,
                            contentTopPaddingDp = if (showTopBar) 80 else 16,
                            getCachedThumbnail = callbacks.getCachedThumbnail,
                            loadDiskCachedThumbnail = callbacks.loadDiskCachedThumbnail,
                            loadThumbnail = callbacks.loadThumbnail,
                            cacheGeneration = state.cacheGeneration,
                            onSelectIndex = callbacks.onSelectIndex,
                            onOpenSingle = callbacks.onOpenSingleFromGrid,
                            onRequestRemoveFromTarget = callbacks.onRequestRemoveTargetCopy,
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

                            // Thumb-reachable culling rails on Single View edges
                            androidx.compose.animation.AnimatedVisibility(
                                visible = state.showThumbCullingRail && showBottomOverlays && currentAsset != null,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 12.dp),
                            ) {
                                if (currentAsset != null) {
                                    ThumbCullingLeftRail(
                                        currentPick = currentAsset.culling.pick,
                                        onPick = { callbacks.onTogglePickFlag(PickFlag.PICKED) },
                                        onReject = { callbacks.onTogglePickFlag(PickFlag.REJECTED) },
                                        onTrash = callbacks.onTrashCurrent,
                                    )
                                }
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = state.showThumbCullingRail && showBottomOverlays && currentAsset != null,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 12.dp),
                            ) {
                                ThumbCullingRightRail(
                                    targetStatus = state.currentTargetStatus,
                                    onTargetAction = callbacks.onTargetActionForCurrent,
                                    onShareRaw = callbacks.onShareRaw,
                                )
                            }

                            // Floating < / > navigation buttons (Desktop parity, mouse/stylus/touch accessible)
                            val hasPrev = state.currentIndex > 0
                            val hasNext = state.currentIndex + 1 < state.filteredAssets.size
                            androidx.compose.animation.AnimatedVisibility(
                                visible = state.filteredAssets.size > 1 && showBottomOverlays && hasPrev,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = if (state.showThumbCullingRail) 66.dp else 14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(IrisColors.PillBg)
                                        .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                                        .clickable(onClick = callbacks.onPreviousPhoto),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronLeft,
                                        contentDescription = "Foto precedente",
                                        tint = IrisColors.TextPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = state.filteredAssets.size > 1 && showBottomOverlays && hasNext,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = if (state.showThumbCullingRail) 66.dp else 14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(IrisColors.PillBg)
                                        .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                                        .clickable(onClick = callbacks.onNextPhoto),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Foto successiva",
                                        tint = IrisColors.TextPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            // Bottom overlays (ExifCullingPill + IrisZoomBar) — hidden in Quick Cull mode
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !state.quickCullMode && showBottomOverlays && currentAsset != null,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.safeDrawing)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                val assetNonNull = currentAsset
                                if (assetNonNull != null) {
                                    val currentTargetStatus = state.targetStatusFor(assetNonNull.id)
                                    if (stackBottomControls) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (state.showCullingPill) {
                                                ExifCullingPill(
                                                    asset = assetNonNull,
                                                    targetStatus = currentTargetStatus,
                                                    exif = decoded?.exif,
                                                    compact = isCompactPill,
                                                    onRatingTap = callbacks.onRatingTap,
                                                    onTogglePick = callbacks.onTogglePickFlag,
                                                    onTargetChipClick = { callbacks.onRequestRemoveTargetCopy(assetNonNull.id) },
                                                )
                                            }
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
                                    } else {
                                        Box(modifier = Modifier.fillMaxWidth()) {
                                            if (state.showCullingPill) {
                                                ExifCullingPill(
                                                    asset = assetNonNull,
                                                    targetStatus = currentTargetStatus,
                                                    exif = decoded?.exif,
                                                    compact = false,
                                                    onRatingTap = callbacks.onRatingTap,
                                                    onTogglePick = callbacks.onTogglePickFlag,
                                                    onTargetChipClick = { callbacks.onRequestRemoveTargetCopy(assetNonNull.id) },
                                                    modifier = Modifier.align(Alignment.Center),
                                                )
                                            }
                                            IrisZoomBar(
                                                currentZoom = canvasController.scale,
                                                minZoom = canvasController.minZoom,
                                                maxZoom = canvasController.maxZoom,
                                                isFitMode = canvasController.isFitMode,
                                                showSlider = paneMaxWidth >= 840.dp,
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
                                                modifier = Modifier.align(Alignment.CenterEnd),
                                            )
                                        }
                                    }
                                }
                            }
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
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = IrisColors.AccentYellow,
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = statusLabel,
                            color = IrisColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Horizontal Filmstrip (animated 180ms slide at bottom of Single View)
            IrisFilmstrip(
                visible = !state.quickCullMode && state.viewMode == ViewMode.SINGLE && state.filmstripOpen && showBottomOverlays,
                assets = state.filteredAssets,
                targetSyncByAssetId = state.targetSyncByAssetId,
                currentIndex = state.currentIndex,
                getCachedThumbnail = callbacks.getCachedThumbnail,
                loadThumbnail = callbacks.loadThumbnail,
                onSelectIndex = callbacks.onSelectIndex,
                cacheGeneration = state.cacheGeneration,
            )
        }

        // Tablet right-side fixed 320.dp EXIF/Histogram pane (never covered by TopAppBar)
        if (useExifSidebar && !state.quickCullMode) {
            AnimatedVisibility(
                visible = state.showExifPanel,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                ExifSidebarPane(
                    asset = state.currentAsset,
                    decodedPhoto = state.currentPhoto,
                    onClose = { callbacks.onSetShowExifPanel(false) },
                    modifier = Modifier
                        .padding(top = if (showTopBar) 76.dp else 0.dp),
                )
            }
        }
    }

    // Narrow tablet / foldable window ModalBottomSheet EXIF inspector
    if (!useExifSidebar && !state.quickCullMode && state.showExifPanel) {
        ExifBottomSheet(
            asset = state.currentAsset,
            decodedPhoto = state.currentPhoto,
            onDismiss = { callbacks.onSetShowExifPanel(false) },
        )
    }

    // TopAppBar gradient overlay
    AnimatedVisibility(
        visible = showTopBar,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        TabletTopAppBarOverlay(
            state = state,
            canvasController = canvasController,
            showGridSizeSlider = showGridSizeSlider,
            callbacks = callbacks,
        )
    }

    // Top-edge reveal zone for mouse hover / touch when TopAppBar is auto-hidden in fullscreen
    if (state.isFullscreen && !showTopBar) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(16.dp)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Enter ||
                                event.type == PointerEventType.Move ||
                                event.type == PointerEventType.Press
                            ) {
                                callbacks.onUserInteraction()
                            }
                        }
                    }
                },
        )
        if (state.viewMode == ViewMode.GRID) {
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
    }
}

@Composable
private fun TabletTopAppBarOverlay(
    state: IrisUiState,
    canvasController: IrisCanvasController,
    showGridSizeSlider: Boolean,
    callbacks: IrisScreenCallbacks,
) {
    val asset = state.currentAsset

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xE6121212),
                        Color(0x99121212),
                        Color.Transparent,
                    ),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left cluster: Apri, filename, counter, badge, zoom pill, queue & quick chips
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(IrisColors.PillBg)
                    .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                    .clickable(onClick = callbacks.onOpenFolder)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = "Apri cartella",
                    tint = IrisColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Apri cartella",
                    color = IrisColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }

            if (state.quickCullMode) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IrisColors.PillBg)
                        .border(
                            1.dp,
                            if (state.selectedTargetUri != null) IrisColors.PickedGreen else IrisColors.AccentYellow,
                            CircleShape,
                        )
                        .clickable(onClick = callbacks.onSelectTargetFolder)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = if (state.selectedTargetUri == null) "Target…" else "Target: ${state.selectedTargetDisplay}",
                        color = if (state.selectedTargetUri != null) IrisColors.PickedGreen else IrisColors.AccentYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val titleText = when {
                asset != null -> asset.rawRef?.name ?: asset.jpgRef?.name ?: asset.stem
                state.allAssets.isNotEmpty() -> "Nessuna foto per il filtro"
                else -> null
            }
            if (titleText != null) {
                Text(
                    text = titleText,
                    color = if (asset != null) IrisColors.TextPrimary else IrisColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }

            Text(
                text = state.formatCounter(),
                color = IrisColors.TextSecondary,
                fontSize = 12.sp,
            )

            if (asset != null) {
                val (fg, bg) = asset.kind.badgeColors()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(bg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = asset.kind.badgeLabel(),
                        color = fg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (state.viewMode == ViewMode.SINGLE && !state.quickCullMode) {
                    TopBarZoomPill(
                        controller = canvasController,
                        onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                    )
                }
            }

            if (state.targetQueuePendingCount > 0) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IrisColors.PillBg)
                        .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CircularProgressIndicator(
                        color = IrisColors.AccentYellow,
                        strokeWidth = 1.5.dp,
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        text = "Coda: ${state.targetQueuePendingCount}",
                        color = IrisColors.AccentYellow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Right cluster: Auto, Quick, Grid slider (in Grid), Grid/Single, Filmstrip, Filter, Selected, EXIF, Fullscreen, Overflow
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (state.autoAdvanceOnPick) IrisColors.AccentYellow else IrisColors.PillBg)
                    .border(
                        1.dp,
                        if (state.autoAdvanceOnPick) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                        CircleShape,
                    )
                    .clickable(onClick = callbacks.onToggleAutoAdvance)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Auto",
                    color = if (state.autoAdvanceOnPick) IrisColors.OnAccent else IrisColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (state.quickCullMode) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .clip(CircleShape)
                        .background(IrisColors.AccentYellow)
                        .clickable(onClick = callbacks.onToggleQuickCullMode)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Quick",
                        color = IrisColors.OnAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (state.viewMode == ViewMode.GRID && showGridSizeSlider) {
                Slider(
                    value = state.gridThumbSizeDp.toFloat(),
                    onValueChange = { callbacks.onSetGridThumbSize(it.roundToInt()) },
                    valueRange = IrisConfig.MIN_GRID_THUMB_DP.toFloat()..IrisConfig.MAX_GRID_THUMB_DP.toFloat(),
                    modifier = Modifier
                        .width(110.dp)
                        .height(28.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = IrisColors.AccentYellow,
                        activeTrackColor = IrisColors.AccentYellow,
                        inactiveTrackColor = IrisColors.TextSecondary.copy(alpha = 0.28f),
                    ),
                )
            }

            IconButton(onClick = callbacks.onToggleGridView) {
                Icon(
                    imageVector = if (state.viewMode == ViewMode.GRID) Icons.Rounded.Photo else Icons.Rounded.GridView,
                    contentDescription = "Griglia / Singola (G)",
                    tint = if (state.viewMode == ViewMode.GRID) IrisColors.AccentYellow else IrisColors.TextPrimary,
                )
            }

            if (state.viewMode == ViewMode.SINGLE && !state.quickCullMode) {
                IconButton(onClick = callbacks.onToggleFilmstrip) {
                    Icon(
                        imageVector = Icons.Rounded.ViewCarousel,
                        contentDescription = "Filmstrip (B)",
                        tint = if (state.filmstripOpen) IrisColors.AccentYellow else IrisColors.TextPrimary,
                    )
                }
            }

            FilterMenuButton(
                filterMode = state.filterMode,
                counts = state.filterCounts,
                onSelectFilter = callbacks.onFilterModeChange,
                compact = false,
            )

            SelectedActionsMenuButton(
                selectedTargetDisplay = state.selectedTargetDisplay,
                hasCustomTarget = state.selectedTargetUri != null,
                hasCurrentAsset = asset != null,
                isCurrentBackedUp = state.currentTargetStatus.isBackedUp,
                copyIncludeJpg = state.copyIncludeJpg,
                autoAdvanceOnPick = state.autoAdvanceOnPick,
                failedTargetCount = state.failedTargetCount,
                onCopyCurrent = callbacks.onCopyCurrentToSelected,
                onMoveCurrent = callbacks.onMoveCurrentToSelected,
                onRequestRemoveCurrentFromTarget = {
                    state.currentAsset?.let { callbacks.onRequestRemoveTargetCopy(it.id) }
                },
                onRetryFailedTargetCopies = callbacks.onRetryFailedTargetCopies,
                onToggleCopyIncludeJpg = callbacks.onToggleCopyIncludeJpg,
                onToggleAutoAdvance = callbacks.onToggleAutoAdvance,
                onBatchCopyPicked = callbacks.onBatchCopyPicked,
                onBatchMovePicked = callbacks.onBatchMovePicked,
                onBatchCopyRating3Plus = callbacks.onBatchCopyRating3Plus,
                onPickSelectedFolder = callbacks.onSelectTargetFolder,
                onUseLocalSelectedFolder = callbacks.onUseLocalSelectedFolder,
                onResetSelectedFolder = callbacks.onResetSelectedFolder,
            )

            if (!state.quickCullMode) {
                IconButton(onClick = callbacks.onToggleExifPanel) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Pannello EXIF (I)",
                        tint = if (state.showExifPanel) IrisColors.AccentYellow else IrisColors.TextPrimary,
                    )
                }
            }

            IconButton(onClick = callbacks.onToggleFullscreen) {
                Icon(
                    imageVector = if (state.isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = "Schermo intero (F11)",
                    tint = if (state.isFullscreen) IrisColors.AccentYellow else IrisColors.TextPrimary,
                )
            }

            OverflowMenuButton(
                storageBackendLabel = state.storageBackendLabel,
                canUndo = state.canUndo,
                hasCurrentAsset = asset != null,
                sortOrder = state.sortOrder,
                autoHideTopBarFullscreen = state.autoHideTopBarFullscreen,
                showThumbCullingRail = state.showThumbCullingRail,
                quickCullMode = state.quickCullMode,
                checkUpdatesOnStartup = state.checkUpdatesOnStartup,
                onOpenSinglePhoto = callbacks.onOpenSinglePhoto,
                onSelectTargetFolder = callbacks.onSelectTargetFolder,
                onShareRaw = callbacks.onShareRaw,
                onEmptyTrash = callbacks.onRequestEmptyTrash,
                onUndo = callbacks.onUndo,
                onSortOrderChange = callbacks.onSortOrderChange,
                onSetAutoHideTopBarFullscreen = callbacks.onSetAutoHideTopBarFullscreen,
                onSetShowThumbCullingRail = callbacks.onSetShowThumbCullingRail,
                onToggleQuickCullMode = callbacks.onToggleQuickCullMode,
                onSetCheckUpdatesOnStartup = callbacks.onSetCheckUpdatesOnStartup,
                onCheckForUpdates = callbacks.onCheckForUpdates,
                onOpenDialog = callbacks.onOpenDialog,
                viewMode = state.viewMode,
                showTabletGridSizeOption = !showGridSizeSlider,
                gridThumbSizeDp = state.gridThumbSizeDp,
                onSetGridThumbSize = callbacks.onSetGridThumbSize,
                diskCacheSizeBytes = state.diskCacheSizeBytes,
                onClearCache = callbacks.onClearCache,
                onRefreshDiskCacheSize = callbacks.onRefreshDiskCacheSize,
            )
        }
    }
}
