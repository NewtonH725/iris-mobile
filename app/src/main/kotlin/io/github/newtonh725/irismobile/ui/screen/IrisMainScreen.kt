package io.github.newtonh725.irismobile.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.ui.res.painterResource
import io.github.newtonh725.irismobile.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvas
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.ExifBottomSheet
import io.github.newtonh725.irismobile.ui.components.ExifCullingPill
import io.github.newtonh725.irismobile.ui.components.ExifSidebarPane
import io.github.newtonh725.irismobile.ui.components.FilterMenuButton
import io.github.newtonh725.irismobile.ui.components.IrisDialogs
import io.github.newtonh725.irismobile.ui.components.IrisFilmstrip
import io.github.newtonh725.irismobile.ui.components.IrisGridView
import io.github.newtonh725.irismobile.ui.components.IrisZoomBar
import io.github.newtonh725.irismobile.ui.components.OverflowMenuButton
import io.github.newtonh725.irismobile.ui.components.SelectedActionsMenuButton
import io.github.newtonh725.irismobile.ui.components.ThumbCullingLeftRail
import io.github.newtonh725.irismobile.ui.components.ThumbCullingRightRail
import io.github.newtonh725.irismobile.ui.dialogs.UnknownAppSourcesPermissionDialog
import io.github.newtonh725.irismobile.ui.dialogs.UpdateAvailableDialog
import io.github.newtonh725.irismobile.ui.dialogs.UpdateDownloadProgressDialog
import io.github.newtonh725.irismobile.ui.input.IrisShortcutActions
import io.github.newtonh725.irismobile.ui.input.handleIrisKeyEvent
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.SnackbarAction
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel
import kotlin.math.roundToInt

@Composable
fun IrisMainScreen(
    state: IrisUiState,
    widthSizeClass: WindowWidthSizeClass,
    getCachedThumbnail: (Long, Int) -> android.graphics.Bitmap?,
    loadThumbnail: suspend (PhotoAsset, Int) -> android.graphics.Bitmap?,
    onOpenFolder: () -> Unit,
    onReopenLastFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onSelectTargetFolder: () -> Unit,
    onUseLocalSelectedFolder: () -> Unit,
    onResetSelectedFolder: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onOpenSingleFromGrid: (Int) -> Unit,
    onNextPhoto: () -> Unit,
    onPreviousPhoto: () -> Unit,
    onFirstPhoto: () -> Unit,
    onLastPhoto: () -> Unit,
    onToggleGridView: () -> Unit,
    onToggleFilmstrip: () -> Unit,
    onToggleCullingPill: () -> Unit,
    onSetGridThumbSize: (Int) -> Unit,
    onAdjustGridThumbSize: (Int) -> Unit,
    onToggleExifPanel: () -> Unit,
    onSetShowExifPanel: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onSingleCanvasTapInFit: () -> Unit,
    onHandleEscape: () -> Boolean,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onSetShowThumbCullingRail: (Boolean) -> Unit,
    onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    onToggleCopyIncludeJpg: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onToggleQuickCullMode: () -> Unit,
    onRatingTap: (Int) -> Unit,
    onTogglePickFlag: (PickFlag) -> Unit,
    onClearPickFlag: () -> Unit,
    onTrashCurrent: () -> Unit,
    onRequestEmptyTrash: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
    onTargetActionForCurrent: () -> Unit,
    onRequestRemoveTargetCopy: (Long) -> Unit,
    onConfirmRemoveTargetCopy: () -> Unit,
    onRetryFailedTargetCopies: () -> Unit,
    onCopyCurrentToSelected: () -> Unit,
    onMoveCurrentToSelected: () -> Unit,
    onBatchCopyPicked: () -> Unit,
    onBatchMovePicked: () -> Unit,
    onBatchCopyRating3Plus: () -> Unit,
    onShareRaw: () -> Unit,
    onUndo: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onFilterModeChange: (FilterMode) -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
    onDismissDialog: () -> Unit,
    onDismissSnackbar: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDismissAvailableUpdate: () -> Unit,
    onInstallUpdateNow: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onDismissUnknownSourcesDialog: () -> Unit,
) {
    val isExpandedTablet = widthSizeClass == WindowWidthSizeClass.Expanded
    val canvasController = remember { IrisCanvasController() }

    val showTopBar = !state.isEmpty && (!state.isFullscreen || (state.overlaysVisible && state.topBarVisibleInFullscreen))
    val showBottomOverlays = !state.isEmpty && (!state.isFullscreen || state.overlaysVisible)

    BackHandler(
        enabled = state.activeDialog != ActiveDialog.NONE ||
            state.isFullscreen ||
            (state.viewMode == ViewMode.SINGLE && state.enteredSingleFromGrid),
    ) {
        onHandleEscape()
    }

    val shortcutActions = remember(state.currentIndex) {
        object : IrisShortcutActions {
            override fun nextPhoto() = onNextPhoto()
            override fun previousPhoto() = onPreviousPhoto()
            override fun firstPhoto() = onFirstPhoto()
            override fun lastPhoto() = onLastPhoto()
            override fun openSinglePhoto() = onOpenSinglePhoto()
            override fun openFolder() = onOpenFolder()
            override fun toggleGridView() = onToggleGridView()
            override fun openSingleFromCurrentGrid() = onOpenSingleFromGrid(state.currentIndex)
            override fun toggleFilmstrip() = onToggleFilmstrip()
            override fun toggleZoomFitOneToOne() = canvasController.toggleFitAndOneToOne()
            override fun toggleExifPanel() = onToggleExifPanel()
            override fun toggleCullingPill() = onToggleCullingPill()
            override fun toggleFullscreen() = onToggleFullscreen()
            override fun handleEscape(): Boolean = onHandleEscape()
            override fun adjustGridThumbSize(deltaDp: Int) = onAdjustGridThumbSize(deltaDp)
            override fun togglePickFlag(flag: PickFlag) = onTogglePickFlag(flag)
            override fun clearPickFlag() = onClearPickFlag()
            override fun setRating(rating: Int) = onRatingTap(rating)
            override fun trashCurrentAsset() = onTrashCurrent()
            override fun requestRemoveCurrentFromTarget() {
                state.currentAsset?.let { asset ->
                    if (state.targetStatusFor(asset.id).isBackedUp) {
                        onRequestRemoveTargetCopy(asset.id)
                    }
                }
            }
            override fun toggleQuickCullMode() = onToggleQuickCullMode()
            override fun toggleAutoAdvance() = onToggleAutoAdvance()
            override fun copyCurrentToSelected() = onCopyCurrentToSelected()
            override fun moveCurrentToSelected() = onMoveCurrentToSelected()
            override fun undo() = onUndo()
            override fun openGuide() = onOpenDialog(ActiveDialog.GUIDE)
            override fun openShortcuts() = onOpenDialog(ActiveDialog.SHORTCUTS)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IrisColors.CanvasBg)
            .onPreviewKeyEvent { keyEvent ->
                handleIrisKeyEvent(keyEvent, state, shortcutActions)
            },
    ) {
        if (state.isEmpty) {
            IrisEmptyState(
                hasAllFilesAccess = state.hasAllFilesAccess,
                hasLastFolder = state.lastOpenedFolderUri != null,
                onOpenFolder = onOpenFolder,
                onReopenLastFolder = onReopenLastFolder,
                onOpenSinglePhoto = onOpenSinglePhoto,
                onRequestAllFilesAccess = onRequestAllFilesAccess,
                onOpenGuide = { onOpenDialog(ActiveDialog.GUIDE) },
                onCheckForUpdates = onCheckForUpdates,
                onOpenAbout = { onOpenDialog(ActiveDialog.ABOUT) },
            )
        } else {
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
                        val isCompactWidth = paneMaxWidth < 600.dp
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
                                    getCachedThumbnail = getCachedThumbnail,
                                    loadThumbnail = loadThumbnail,
                                    onSelectIndex = onSelectIndex,
                                    onOpenSingle = onOpenSingleFromGrid,
                                    onRequestRemoveFromTarget = onRequestRemoveTargetCopy,
                                )
                            }

                            ViewMode.SINGLE -> {
                                if (state.filteredAssets.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Nessuna foto corrisponde al filtro attivo",
                                            color = IrisColors.TextSecondary,
                                            fontSize = 14.sp,
                                        )
                                    }
                                } else {
                                    val isRejected = currentAsset?.culling?.pick == PickFlag.REJECTED
                                    if (decoded != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .alpha(if (isRejected) IrisColors.RejectedAlpha else 1f),
                                        ) {
                                            IrisCanvas(
                                                assetId = decoded.assetId,
                                                bitmap = decoded.bitmap,
                                                controller = canvasController,
                                                onNextPhoto = onNextPhoto,
                                                onPreviousPhoto = onPreviousPhoto,
                                                onSingleTapInFit = onSingleCanvasTapInFit,
                                            )
                                        }
                                    }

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
                                                onPick = { onTogglePickFlag(PickFlag.PICKED) },
                                                onReject = { onTogglePickFlag(PickFlag.REJECTED) },
                                                onTrash = onTrashCurrent,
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
                                            onTargetAction = onTargetActionForCurrent,
                                            onShareRaw = onShareRaw,
                                        )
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
                                            if (isCompactWidth) {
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
                                                            compact = true,
                                                            onRatingTap = onRatingTap,
                                                            onTogglePick = onTogglePickFlag,
                                                            onTargetChipClick = { onRequestRemoveTargetCopy(assetNonNull.id) },
                                                        )
                                                    }
                                                    IrisZoomBar(
                                                        currentZoom = canvasController.scale,
                                                        minZoom = canvasController.minZoom,
                                                        maxZoom = canvasController.maxZoom,
                                                        isFitMode = canvasController.isFitMode,
                                                        showSlider = false,
                                                        onZoomChange = { canvasController.setZoomDirect(it) },
                                                        onStepZoom = { canvasController.stepZoom(it) },
                                                        onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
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
                                                            onRatingTap = onRatingTap,
                                                            onTogglePick = onTogglePickFlag,
                                                            onTargetChipClick = { onRequestRemoveTargetCopy(assetNonNull.id) },
                                                            modifier = Modifier.align(Alignment.Center),
                                                        )
                                                    }
                                                    IrisZoomBar(
                                                        currentZoom = canvasController.scale,
                                                        minZoom = canvasController.minZoom,
                                                        maxZoom = canvasController.maxZoom,
                                                        isFitMode = canvasController.isFitMode,
                                                        showSlider = paneMaxWidth >= 840.dp,
                                                        onZoomChange = { canvasController.setZoomDirect(it) },
                                                        onStepZoom = { canvasController.stepZoom(it) },
                                                        onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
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
                            CircularProgressIndicator(
                                color = IrisColors.AccentYellow,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(36.dp),
                            )
                        }
                    }

                    // Horizontal Filmstrip (animated 180ms slide at bottom of Single View)
                    IrisFilmstrip(
                        visible = !state.quickCullMode && state.viewMode == ViewMode.SINGLE && state.filmstripOpen && showBottomOverlays,
                        assets = state.filteredAssets,
                        targetSyncByAssetId = state.targetSyncByAssetId,
                        currentIndex = state.currentIndex,
                        getCachedThumbnail = getCachedThumbnail,
                        loadThumbnail = loadThumbnail,
                        onSelectIndex = onSelectIndex,
                    )
                }

                // Tablet right-side fixed 320.dp EXIF/Histogram pane (never covered by TopAppBar)
                if (isExpandedTablet && !state.quickCullMode) {
                    AnimatedVisibility(
                        visible = state.showExifPanel,
                        enter = expandHorizontally() + fadeIn(),
                        exit = shrinkHorizontally() + fadeOut(),
                    ) {
                        ExifSidebarPane(
                            asset = state.currentAsset,
                            decodedPhoto = state.currentPhoto,
                            onClose = { onSetShowExifPanel(false) },
                            modifier = Modifier
                                .padding(top = if (showTopBar) 76.dp else 0.dp),
                        )
                    }
                }
            }

            // Phone / narrow window ModalBottomSheet EXIF inspector
            if (!isExpandedTablet && !state.quickCullMode && state.showExifPanel) {
                ExifBottomSheet(
                    asset = state.currentAsset,
                    decodedPhoto = state.currentPhoto,
                    onDismiss = { onSetShowExifPanel(false) },
                )
            }

            // TopAppBar gradient overlay
            AnimatedVisibility(
                visible = showTopBar,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                IrisTopAppBarOverlay(
                    state = state,
                    canvasController = canvasController,
                    isExpandedTablet = isExpandedTablet,
                    onOpenFolder = onOpenFolder,
                    onOpenSinglePhoto = onOpenSinglePhoto,
                    onSelectTargetFolder = onSelectTargetFolder,
                    onUseLocalSelectedFolder = onUseLocalSelectedFolder,
                    onResetSelectedFolder = onResetSelectedFolder,
                    onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                    onSetGridThumbSize = onSetGridThumbSize,
                    onToggleGridView = onToggleGridView,
                    onToggleFilmstrip = onToggleFilmstrip,
                    onFilterModeChange = onFilterModeChange,
                    onCopyCurrentToSelected = onCopyCurrentToSelected,
                    onMoveCurrentToSelected = onMoveCurrentToSelected,
                    onRequestRemoveCurrentFromTarget = {
                        state.currentAsset?.let { onRequestRemoveTargetCopy(it.id) }
                    },
                    onRetryFailedTargetCopies = onRetryFailedTargetCopies,
                    onToggleCopyIncludeJpg = onToggleCopyIncludeJpg,
                    onToggleAutoAdvance = onToggleAutoAdvance,
                    onToggleQuickCullMode = onToggleQuickCullMode,
                    onBatchCopyPicked = onBatchCopyPicked,
                    onBatchMovePicked = onBatchMovePicked,
                    onBatchCopyRating3Plus = onBatchCopyRating3Plus,
                    onToggleExifPanel = onToggleExifPanel,
                    onToggleFullscreen = onToggleFullscreen,
                    onShareRaw = onShareRaw,
                    onEmptyTrash = onRequestEmptyTrash,
                    onUndo = onUndo,
                    onSortOrderChange = onSortOrderChange,
                    onSetAutoHideTopBarFullscreen = onSetAutoHideTopBarFullscreen,
                    onSetShowThumbCullingRail = onSetShowThumbCullingRail,
                    onSetCheckUpdatesOnStartup = onSetCheckUpdatesOnStartup,
                    onCheckForUpdates = onCheckForUpdates,
                    onOpenDialog = onOpenDialog,
                )
            }
        }

        IrisDialogs(
            activeDialog = state.activeDialog,
            trashStats = state.trashStats,
            pendingRemovalAsset = state.pendingRemovalAsset,
            pendingRemovalRefs = state.pendingRemovalRefs,
            onDismiss = onDismissDialog,
            onConfirmEmptyTrash = onConfirmEmptyTrash,
            onConfirmRemoveTargetCopy = onConfirmRemoveTargetCopy,
        )

        state.availableUpdate?.let { release ->
            UpdateAvailableDialog(
                release = release,
                onDismiss = onDismissAvailableUpdate,
                onInstallNow = onInstallUpdateNow,
            )
        }

        if (state.isDownloadingUpdate) {
            UpdateDownloadProgressDialog(
                progress = state.updateDownloadProgress,
                versionName = state.updateDownloadingVersion,
            )
        }

        if (state.needsInstallPackagesPermission) {
            UnknownAppSourcesPermissionDialog(
                onDismiss = onDismissUnknownSourcesDialog,
                onOpenSettings = onOpenUnknownSourcesSettings,
            )
        }

        state.snackbarNotice?.let { notice ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = if (!state.quickCullMode && state.filmstripOpen && state.viewMode == ViewMode.SINGLE) 114.dp else 20.dp),
                containerColor = IrisColors.SurfaceCard,
                contentColor = IrisColors.TextPrimary,
                action = {
                    when (notice.action) {
                        SnackbarAction.UNDO -> {
                            TextButton(
                                onClick = {
                                    onDismissSnackbar()
                                    onUndo()
                                },
                            ) {
                                Text("Annulla", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        SnackbarAction.RETRY_TARGET_COPIES -> {
                            TextButton(
                                onClick = {
                                    onDismissSnackbar()
                                    onRetryFailedTargetCopies()
                                },
                            ) {
                                Text("Riprova", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        SnackbarAction.NONE -> {
                            TextButton(onClick = onDismissSnackbar) {
                                Text("OK", color = IrisColors.AccentYellow)
                            }
                        }
                    }
                },
            ) {
                Text(notice.message, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun IrisEmptyState(
    hasAllFilesAccess: Boolean,
    hasLastFolder: Boolean,
    onOpenFolder: () -> Unit,
    onReopenLastFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenGuide: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(IrisColors.SurfaceCard)
                    .border(1.dp, IrisColors.BorderSubtle, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Iris",
                    modifier = Modifier.size(80.dp),
                )
            }

            Text(
                text = "Iris",
                color = IrisColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "Visualizzatore RAW veloce zero-demosaic per tablet e smartphone",
                color = IrisColors.TextSecondary,
                fontSize = 14.sp,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onOpenFolder,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IrisColors.AccentYellow,
                        contentColor = IrisColors.OnAccent,
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Apri cartella", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onOpenSinglePhoto,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = IrisColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Apri foto", color = IrisColors.TextPrimary)
                }
            }

            if (hasLastFolder) {
                TextButton(onClick = onReopenLastFolder) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = IrisColors.AccentYellow,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Riapri ultima cartella", color = IrisColors.AccentYellow)
                }
            }

            if (!hasAllFilesAccess) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(IrisColors.SurfaceCard)
                        .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = IrisColors.AccentYellow,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Abilita Accesso a tutti i file per lettura POSIX istantanea su RAW da 100 MB.",
                        color = IrisColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = onRequestAllFilesAccess) {
                        Text("Abilita", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenGuide) {
                    Text("Guida", color = IrisColors.TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = onCheckForUpdates) {
                    Text("Aggiornamenti", color = IrisColors.TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = onOpenAbout) {
                    Text("Info", color = IrisColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun IrisTopAppBarOverlay(
    state: IrisUiState,
    canvasController: IrisCanvasController,
    isExpandedTablet: Boolean,
    onOpenFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onSelectTargetFolder: () -> Unit,
    onUseLocalSelectedFolder: () -> Unit,
    onResetSelectedFolder: () -> Unit,
    onToggleFitOneToOne: () -> Unit,
    onSetGridThumbSize: (Int) -> Unit,
    onToggleGridView: () -> Unit,
    onToggleFilmstrip: () -> Unit,
    onFilterModeChange: (FilterMode) -> Unit,
    onCopyCurrentToSelected: () -> Unit,
    onMoveCurrentToSelected: () -> Unit,
    onRequestRemoveCurrentFromTarget: () -> Unit,
    onRetryFailedTargetCopies: () -> Unit,
    onToggleCopyIncludeJpg: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onToggleQuickCullMode: () -> Unit,
    onBatchCopyPicked: () -> Unit,
    onBatchMovePicked: () -> Unit,
    onBatchCopyRating3Plus: () -> Unit,
    onToggleExifPanel: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onShareRaw: () -> Unit,
    onEmptyTrash: () -> Unit,
    onUndo: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onSetShowThumbCullingRail: (Boolean) -> Unit,
    onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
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
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(IrisColors.PillBg)
                    .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                    .clickable(onClick = onOpenFolder)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "Apri",
                    color = IrisColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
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
                        .clickable(onClick = onSelectTargetFolder)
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

            if (asset != null) {
                Text(
                    text = asset.rawRef?.name ?: asset.jpgRef?.name ?: asset.stem,
                    color = IrisColors.TextPrimary,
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
                        onToggleFitOneToOne = onToggleFitOneToOne,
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
                    .clickable(onClick = onToggleAutoAdvance)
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
                        .clickable(onClick = onToggleQuickCullMode)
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

            if (state.viewMode == ViewMode.GRID && isExpandedTablet) {
                Slider(
                    value = state.gridThumbSizeDp.toFloat(),
                    onValueChange = { onSetGridThumbSize(it.roundToInt()) },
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

            IconButton(onClick = onToggleGridView) {
                Icon(
                    imageVector = if (state.viewMode == ViewMode.GRID) Icons.Rounded.Photo else Icons.Rounded.GridView,
                    contentDescription = "Griglia / Singola (G)",
                    tint = if (state.viewMode == ViewMode.GRID) IrisColors.AccentYellow else IrisColors.TextPrimary,
                )
            }

            if (state.viewMode == ViewMode.SINGLE && !state.quickCullMode) {
                IconButton(onClick = onToggleFilmstrip) {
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
                onSelectFilter = onFilterModeChange,
            )

            SelectedActionsMenuButton(
                selectedTargetDisplay = state.selectedTargetDisplay,
                hasCustomTarget = state.selectedTargetUri != null,
                hasCurrentAsset = asset != null,
                isCurrentBackedUp = state.currentTargetStatus.isBackedUp,
                copyIncludeJpg = state.copyIncludeJpg,
                autoAdvanceOnPick = state.autoAdvanceOnPick,
                failedTargetCount = state.failedTargetCount,
                onCopyCurrent = onCopyCurrentToSelected,
                onMoveCurrent = onMoveCurrentToSelected,
                onRequestRemoveCurrentFromTarget = onRequestRemoveCurrentFromTarget,
                onRetryFailedTargetCopies = onRetryFailedTargetCopies,
                onToggleCopyIncludeJpg = onToggleCopyIncludeJpg,
                onToggleAutoAdvance = onToggleAutoAdvance,
                onBatchCopyPicked = onBatchCopyPicked,
                onBatchMovePicked = onBatchMovePicked,
                onBatchCopyRating3Plus = onBatchCopyRating3Plus,
                onPickSelectedFolder = onSelectTargetFolder,
                onUseLocalSelectedFolder = onUseLocalSelectedFolder,
                onResetSelectedFolder = onResetSelectedFolder,
            )

            if (!state.quickCullMode) {
                IconButton(onClick = onToggleExifPanel) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Pannello EXIF (I)",
                        tint = if (state.showExifPanel) IrisColors.AccentYellow else IrisColors.TextPrimary,
                    )
                }
            }

            IconButton(onClick = onToggleFullscreen) {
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
                onOpenFolder = onOpenFolder,
                onOpenSinglePhoto = onOpenSinglePhoto,
                onSelectTargetFolder = onSelectTargetFolder,
                onShareRaw = onShareRaw,
                onEmptyTrash = onEmptyTrash,
                onUndo = onUndo,
                onSortOrderChange = onSortOrderChange,
                onSetAutoHideTopBarFullscreen = onSetAutoHideTopBarFullscreen,
                onSetShowThumbCullingRail = onSetShowThumbCullingRail,
                onToggleQuickCullMode = onToggleQuickCullMode,
                onSetCheckUpdatesOnStartup = onSetCheckUpdatesOnStartup,
                onCheckForUpdates = onCheckForUpdates,
                onOpenDialog = onOpenDialog,
            )
        }
    }
}

@Composable
private fun TopBarZoomPill(
    controller: IrisCanvasController,
    onToggleFitOneToOne: () -> Unit,
) {
    val isFit = controller.isFitMode
    val zoomLabel = if (isFit) "Fit" else "${(controller.scale * 100f).roundToInt()}%"
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isFit) IrisColors.PillBg else IrisColors.AccentYellow)
            .border(1.dp, IrisColors.BorderSubtle, CircleShape)
            .clickable(onClick = onToggleFitOneToOne)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(
            text = zoomLabel,
            color = if (isFit) IrisColors.TextPrimary else IrisColors.OnAccent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
