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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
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

/**
 * Shared full-bleed Grid + Single View workspace used identically by Phone and Tablet.
 * Combines `IrisPhotoPager` (with Swipe Up/Down culling), `IrisFilmstrip` (open by default,
 * collapsible via handle), `FloatingCullingDock` (animated offset above filmstrip/handle),
 * and transient `GestureFeedbackBadge`.
 */
@Composable
internal fun IrisUnifiedWorkspace(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
    showTabletNavArrows: Boolean,
    modifier: Modifier = Modifier,
) {
    val showTopBar = !state.isFullscreen || state.topBarVisibleInFullscreen
    val showBottomOverlays = !state.isFullscreen || state.overlaysVisible
    val currentAsset = state.currentAsset
    val decoded = state.currentPhoto
    var dockExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        when (state.viewMode) {
            ViewMode.GRID -> {
                IrisGridView(
                    assets = state.filteredAssets,
                    targetSyncByAssetId = state.targetSyncByAssetId,
                    selectedIndex = state.currentIndex,
                    thumbSizeDp = state.gridThumbSizeDp,
                    contentTopPaddingDp = if (showTopBar) 64 else 12,
                    getCachedThumbnail = callbacks.getCachedThumbnail,
                    loadDiskCachedThumbnail = callbacks.loadDiskCachedThumbnail,
                    loadThumbnail = callbacks.loadThumbnail,
                    cacheGeneration = state.cacheGeneration,
                    onSelectIndex = callbacks.onSelectIndex,
                    onOpenSingle = callbacks.onOpenSingleFromGrid,
                    onRequestRemoveFromTarget = callbacks.onRequestRemoveTargetCopy,
                    compact = profile.isPhone,
                    fixedColumns = if (profile.isPhone) state.phoneGridColumns else null,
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
                        onSingleTapInFit = {
                            if (dockExpanded) {
                                dockExpanded = false
                            } else {
                                callbacks.onSingleCanvasTapInFit()
                            }
                        },
                        onSwipeUpPick = callbacks.onVerticalSwipePick,
                        onSwipeDownReject = callbacks.onVerticalSwipeReject,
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
                                .padding(start = 14.dp),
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

                        AnimatedVisibility(
                            visible = state.filteredAssets.size > 1 && showBottomOverlays && hasNext,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 14.dp),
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
                    }

                    // Transient vertical-swipe feedback badge (700 ms auto-dismiss)
                    GestureFeedbackBadge(
                        feedback = state.gestureFeedback,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    // Collapsible Filmstrip with top/bottom drag+tap handle
                    IrisFilmstrip(
                        showContainer = !state.quickCullMode && showBottomOverlays,
                        expanded = state.filmstripOpen,
                        assets = state.filteredAssets,
                        targetSyncByAssetId = state.targetSyncByAssetId,
                        currentIndex = state.currentIndex,
                        getCachedThumbnail = callbacks.getCachedThumbnail,
                        loadThumbnail = callbacks.loadThumbnail,
                        onSelectIndex = callbacks.onSelectIndex,
                        onSetExpanded = callbacks.onSetFilmstripOpen,
                        compact = profile.isPhone,
                        cacheGeneration = state.cacheGeneration,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // Unified Floating Expandable Culling Dock
                    val targetDockBottom = when {
                        state.quickCullMode -> 14.dp
                        state.filmstripOpen -> {
                            val stripH = if (profile.isPhone) {
                                IrisFilmstripMetrics.STRIP_PHONE_HEIGHT
                            } else {
                                IrisFilmstripMetrics.STRIP_TABLET_HEIGHT
                            }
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
                    val dockHorizontalBias by animateFloatAsState(
                        targetValue = if (dockExpanded) 0f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "dockHorizontalBias",
                    )

                    AnimatedVisibility(
                        visible = state.showCullingPill && showBottomOverlays && currentAsset != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(horizontal = 14.dp)
                            .padding(bottom = dockBottomOffset),
                    ) {
                        if (currentAsset != null) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                FloatingCullingDock(
                                    asset = currentAsset,
                                    targetStatus = state.targetStatusFor(currentAsset.id),
                                    expanded = dockExpanded,
                                    onExpandedChange = { dockExpanded = it },
                                    onRatingTap = callbacks.onRatingTap,
                                    onTogglePick = callbacks.onTogglePickFlag,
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
                .height(16.dp)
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
                    .padding(top = 6.dp)
                    .clip(CircleShape)
                    .background(IrisColors.PillBg)
                    .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                    .clickable(onClick = onReveal)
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
