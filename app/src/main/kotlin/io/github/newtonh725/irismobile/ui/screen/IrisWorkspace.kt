package io.github.newtonh725.irismobile.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.canvas.IrisPhotoPager
import io.github.newtonh725.irismobile.ui.components.FloatingCullingDock
import io.github.newtonh725.irismobile.ui.components.GestureFeedbackBadge
import io.github.newtonh725.irismobile.ui.components.IrisFilmstrip
import io.github.newtonh725.irismobile.ui.components.IrisFilmstripMetrics
import io.github.newtonh725.irismobile.ui.components.IrisGridView
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles

/**
 * Shared full-bleed Grid + Single View workspace used identically by Phone and Tablet.
 * Combines `IrisPhotoPager` (with Swipe Up/Down culling), `IrisFilmstrip` (open by default,
 * auto-hidden for single-file sessions), `FloatingCullingDock` (animated offset above filmstrip),
 * quick EXIF summary chip, and transient `GestureFeedbackBadge`.
 */
@Composable
internal fun IrisUnifiedWorkspace(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
    showTabletNavArrows: Boolean,
    dockExpanded: Boolean,
    onDockExpandedChange: (Boolean) -> Unit,
    onStarStripOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showTopBar = !state.isFullscreen || state.topBarVisibleInFullscreen
    val showBottomOverlays = !state.isFullscreen || state.overlaysVisible
    val currentAsset = state.currentAsset
    val decoded = state.currentPhoto
    val isSinglePhotoSession = state.allAssets.size <= 1 && !state.isScanning

    Box(modifier = modifier.fillMaxSize()) {
        when (state.viewMode) {
            ViewMode.GRID -> {
                IrisGridView(
                    assets = state.filteredAssets,
                    targetSyncByAssetId = state.targetSyncByAssetId,
                    selectedIndex = state.currentIndex,
                    thumbSizeDp = state.gridThumbSizeDp,
                    showTopBar = showTopBar,
                    getCachedThumbnail = callbacks.getCachedThumbnail,
                    loadDiskCachedThumbnail = callbacks.loadDiskCachedThumbnail,
                    loadThumbnail = callbacks.loadThumbnail,
                    cacheGeneration = state.cacheGeneration,
                    onSelectIndex = callbacks.onSelectIndex,
                    onOpenSingle = callbacks.onOpenSingleFromGrid,
                    onRequestRemoveFromTarget = callbacks.onRequestRemoveTargetCopy,
                    compact = profile.isPhone,
                    evaluationMode = state.evaluationMode,
                    fixedColumns = if (profile.isPhone) state.phoneGridColumns else null,
                    onBackupAsset = callbacks.onBackupAsset,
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
                        onSingleTapInFit = {
                            if (dockExpanded) {
                                onDockExpandedChange(false)
                            } else {
                                callbacks.onSingleCanvasTapInFit()
                            }
                        },
                        onSwipeUpBackup = callbacks.onVerticalSwipeBackup,
                        onSwipeDownRemoveBackup = callbacks.onVerticalSwipeRemoveBackup,
                        onUserInteraction = callbacks.onUserInteraction,
                    )

                    if (showTabletNavArrows) {
                        val hasPrev = state.currentIndex > 0
                        val hasNext = state.currentIndex + 1 < state.filteredAssets.size
                        AnimatedVisibility(
                            visible = state.filteredAssets.size > 1 && showBottomOverlays && hasPrev,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                .padding(start = 10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = callbacks.onPreviousPhoto),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(IrisColors.OverlayGlass)
                                        .border(1.dp, IrisColors.BorderSubtle, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronLeft,
                                        contentDescription = "Foto precedente",
                                        tint = IrisColors.TextPrimary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = state.filteredAssets.size > 1 && showBottomOverlays && hasNext,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                .padding(end = 10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = callbacks.onNextPhoto),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(IrisColors.OverlayGlass)
                                        .border(1.dp, IrisColors.BorderSubtle, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Foto successiva",
                                        tint = IrisColors.TextPrimary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Top green backup badge when filmstrip is hidden in Single View
                    val filmstripContainerShown = showBottomOverlays && !isSinglePhotoSession
                    val filmstripVisible = filmstripContainerShown && state.filmstripOpen
                    val currentTargetStatus = currentAsset?.let { state.targetStatusFor(it.id) }
                    AnimatedVisibility(
                        visible = !filmstripVisible &&
                            currentAsset != null &&
                            currentTargetStatus != null &&
                            (currentTargetStatus.isBackedUp || currentTargetStatus.isPending),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = if (showTopBar) 56.dp else 8.dp),
                    ) {
                        if (currentTargetStatus != null) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(IrisColors.FeedbackPickedBg)
                                    .border(1.dp, IrisColors.PickedGreen, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (currentTargetStatus.isPending) {
                                    CircularProgressIndicator(
                                        color = IrisColors.PickedGreen,
                                        strokeWidth = 1.6.dp,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = "Backup…",
                                        color = IrisColors.PickedGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDone,
                                        contentDescription = "Backup eseguito",
                                        tint = IrisColors.PickedGreen,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "Backup",
                                        color = IrisColors.PickedGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    // Collapsible Filmstrip with top/bottom drag+tap handle (auto-hidden on single file)
                    IrisFilmstrip(
                        showContainer = filmstripContainerShown,
                        expanded = state.filmstripOpen,
                        assets = state.filteredAssets,
                        targetSyncByAssetId = state.targetSyncByAssetId,
                        currentIndex = state.currentIndex,
                        getCachedThumbnail = callbacks.getCachedThumbnail,
                        loadThumbnail = callbacks.loadThumbnail,
                        onSelectIndex = callbacks.onSelectIndex,
                        onSetExpanded = callbacks.onSetFilmstripOpen,
                        sortDescending = state.sortDescending,
                        onToggleSortDirection = callbacks.onToggleSortDirection,
                        compact = profile.isPhone,
                        evaluationMode = state.evaluationMode,
                        cacheGeneration = state.cacheGeneration,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // Unified Floating Expandable Culling Dock (visible in evaluationMode)
                    val targetDockBottom = when {
                        isSinglePhotoSession -> 14.dp
                        state.filmstripOpen -> {
                            val stripH = IrisFilmstripMetrics.stripHeightFor(profile)
                            stripH + IrisFilmstripMetrics.HANDLE_OPEN_HEIGHT + 10.dp
                        }
                        else -> IrisFilmstripMetrics.HANDLE_CLOSED_HEIGHT + 10.dp
                    }
                    val dockBottomOffset by animateDpAsState(
                        targetValue = targetDockBottom,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "dockBottomOffset",
                    )
                    // On Phone: center when expanded so all 6 controls breathe.
                    // On Tablet: stay right-anchored (1f) and expand in-place leftward.
                    val dockHorizontalBias by animateFloatAsState(
                        targetValue = if (profile.isPhone && dockExpanded) 0f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "dockHorizontalBias",
                    )

                    // Quick EXIF summary chip on bottom-left (Single View, when EXIF panel is closed)
                    val exifSummary = decoded?.exif?.formatExifPill().orEmpty()
                    val showQuickExifChip = showBottomOverlays &&
                        !(profile.useExifSidebar && state.showExifPanel) &&
                        !(profile.isPhone && state.evaluationMode && dockExpanded) &&
                        exifSummary.isNotBlank()

                    AnimatedVisibility(
                        visible = showQuickExifChip,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(start = 14.dp, bottom = dockBottomOffset),
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = callbacks.onToggleExifPanel),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = if (profile.isPhone) 200.dp else 360.dp)
                                    .clip(CircleShape)
                                    .background(IrisColors.OverlayGlass)
                                    .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "Apri EXIF",
                                    tint = IrisColors.AccentYellow,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = exifSummary,
                                    color = IrisColors.TextPrimary,
                                    style = IrisTextStyles.PillNumeric,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = state.evaluationMode && state.showCullingPill && showBottomOverlays && currentAsset != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(horizontal = 14.dp)
                            .padding(bottom = dockBottomOffset),
                    ) {
                        if (currentAsset != null) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                FloatingCullingDock(
                                    asset = currentAsset,
                                    targetStatus = state.targetStatusFor(currentAsset.id),
                                    expanded = dockExpanded,
                                    onExpandedChange = onDockExpandedChange,
                                    onStarStripOpenChange = onStarStripOpenChange,
                                    onRatingTap = callbacks.onRatingTap,
                                    onTargetAction = callbacks.onTargetActionForCurrent,
                                    onTrash = callbacks.onTrashCurrent,
                                    modifier = Modifier.align(
                                        BiasAlignment(horizontalBias = dockHorizontalBias, verticalBias = 1f),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Transient backup/removal feedback badge (shared by Single View & Grid View)
        GestureFeedbackBadge(
            feedback = state.gestureFeedback,
            modifier = Modifier.align(Alignment.Center),
        )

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
                    .background(IrisColors.OverlayGlassDense)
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
}

@Composable
internal fun BoxScope.FullscreenTopRevealOverlay(
    state: IrisUiState,
    showTopBar: Boolean,
    onReveal: () -> Unit,
) {
    if (state.isFullscreen && !showTopBar) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(24.dp)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Enter ||
                                event.type == PointerEventType.Move ||
                                event.type == PointerEventType.Press
                            ) {
                                onReveal()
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
                    .heightIn(min = 44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onReveal)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IrisColors.OverlayGlass)
                        .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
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
}
