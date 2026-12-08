package io.github.newtonh725.irismobile.ui.screen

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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvas
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.ExifBottomSheet
import io.github.newtonh725.irismobile.ui.components.ExifCullingPill
import io.github.newtonh725.irismobile.ui.components.ExifSidebarPane
import io.github.newtonh725.irismobile.ui.components.IrisZoomBar
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel
import kotlin.math.roundToInt

@Composable
fun IrisMainScreen(
    state: IrisUiState,
    widthSizeClass: WindowWidthSizeClass,
    onOpenFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onNextPhoto: () -> Unit,
    onPreviousPhoto: () -> Unit,
    onToggleExifPanel: () -> Unit,
    onSetShowExifPanel: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onSingleCanvasTapInFit: () -> Unit,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onRatingTap: (Int) -> Unit,
    onTogglePickFlag: (PickFlag) -> Unit,
    onUndo: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onFilterModeChange: (FilterMode) -> Unit,
    onZoomStateChanged: (Float, Float, Boolean) -> Unit,
    onDismissError: () -> Unit,
) {
    val isExpandedTablet = widthSizeClass == WindowWidthSizeClass.Expanded
    val canvasController = remember { IrisCanvasController() }

    val showTopBar = !state.isEmpty && (!state.isFullscreen || (state.overlaysVisible && state.topBarVisibleInFullscreen))
    val showBottomOverlays = !state.isEmpty && (!state.isFullscreen || state.overlaysVisible)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IrisColors.CanvasBg)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || state.isEmpty) return@onPreviewKeyEvent false
                when {
                    keyEvent.isCtrlPressed && keyEvent.key == Key.Z -> {
                        onUndo()
                        true
                    }
                    keyEvent.key == Key.DirectionRight || keyEvent.key == Key.Spacebar -> {
                        onNextPhoto()
                        true
                    }
                    keyEvent.key == Key.DirectionLeft -> {
                        onPreviousPhoto()
                        true
                    }
                    keyEvent.key == Key.Z -> {
                        canvasController.toggleFitAndOneToOne()
                        true
                    }
                    keyEvent.key == Key.I -> {
                        onToggleExifPanel()
                        true
                    }
                    keyEvent.key == Key.F11 || keyEvent.key == Key.F -> {
                        onToggleFullscreen()
                        true
                    }
                    keyEvent.key == Key.Escape && state.isFullscreen -> {
                        onToggleFullscreen()
                        true
                    }
                    keyEvent.key == Key.P -> {
                        onTogglePickFlag(PickFlag.PICKED)
                        true
                    }
                    keyEvent.key == Key.X -> {
                        onTogglePickFlag(PickFlag.REJECTED)
                        true
                    }
                    keyEvent.key == Key.Zero -> {
                        onRatingTap(0)
                        true
                    }
                    keyEvent.key == Key.One -> {
                        onRatingTap(1)
                        true
                    }
                    keyEvent.key == Key.Two -> {
                        onRatingTap(2)
                        true
                    }
                    keyEvent.key == Key.Three -> {
                        onRatingTap(3)
                        true
                    }
                    keyEvent.key == Key.Four -> {
                        onRatingTap(4)
                        true
                    }
                    keyEvent.key == Key.Five -> {
                        onRatingTap(5)
                        true
                    }
                    else -> false
                }
            },
    ) {
        if (state.isEmpty && !state.isScanning) {
            IrisEmptyState(
                hasAllFilesAccess = state.hasAllFilesAccess,
                onOpenFolder = onOpenFolder,
                onOpenSinglePhoto = onOpenSinglePhoto,
                onRequestAllFilesAccess = onRequestAllFilesAccess,
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Main 2-pane adaptive area
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left/Center Photo Canvas Pane
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                    ) {
                        val paneMaxWidth = maxWidth
                        val isCompactWidth = paneMaxWidth < 600.dp
                        val currentAsset = state.currentAsset
                        val decoded = state.currentPhoto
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
                                    onZoomStateChanged = onZoomStateChanged,
                                )
                            }
                        }

                        if (state.isScanning || state.isDecodingSlow) {
                            CircularProgressIndicator(
                                color = IrisColors.AccentYellow,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(36.dp),
                            )
                        }

                        // Bottom overlays (ExifCullingPill + IrisZoomBar) with anti-collision on compact screens
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showBottomOverlays && currentAsset != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            val assetNonNull = currentAsset
                            if (assetNonNull != null) {
                                if (isCompactWidth) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ExifCullingPill(
                                            asset = assetNonNull,
                                            exif = decoded?.exif,
                                            compact = true,
                                            onRatingTap = onRatingTap,
                                            onTogglePick = onTogglePickFlag,
                                        )
                                        IrisZoomBar(
                                            currentZoom = state.zoomScale,
                                            minZoom = canvasController.minZoom,
                                            maxZoom = canvasController.maxZoom,
                                            isFitMode = state.isFitMode,
                                            showSlider = false,
                                            onZoomChange = { canvasController.setZoomDirect(it) },
                                            onStepZoom = { canvasController.stepZoom(it) },
                                            onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                                        )
                                    }
                                } else {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        ExifCullingPill(
                                            asset = assetNonNull,
                                            exif = decoded?.exif,
                                            compact = false,
                                            onRatingTap = onRatingTap,
                                            onTogglePick = onTogglePickFlag,
                                            modifier = Modifier.align(Alignment.Center),
                                        )
                                        IrisZoomBar(
                                            currentZoom = state.zoomScale,
                                            minZoom = canvasController.minZoom,
                                            maxZoom = canvasController.maxZoom,
                                            isFitMode = state.isFitMode,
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

                    // Tablet right-side fixed 320.dp EXIF/Histogram pane (never covered by TopAppBar)
                    if (isExpandedTablet) {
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
            }

            // Phone / narrow window ModalBottomSheet EXIF inspector
            if (!isExpandedTablet && state.showExifPanel) {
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
                    asset = state.currentAsset,
                    currentIndex = state.currentIndex,
                    totalCount = state.filteredAssets.size,
                    zoomScale = state.zoomScale,
                    isFitMode = state.isFitMode,
                    showExifPanel = state.showExifPanel,
                    isFullscreen = state.isFullscreen,
                    autoHideTopBarFullscreen = state.autoHideTopBarFullscreen,
                    canUndo = state.canUndo,
                    sortOrder = state.sortOrder,
                    filterMode = state.filterMode,
                    storageBackendLabel = state.storageBackendLabel,
                    onOpenFolder = onOpenFolder,
                    onOpenSinglePhoto = onOpenSinglePhoto,
                    onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                    onToggleExifPanel = onToggleExifPanel,
                    onToggleFullscreen = onToggleFullscreen,
                    onSetAutoHideTopBarFullscreen = onSetAutoHideTopBarFullscreen,
                    onUndo = onUndo,
                    onSortOrderChange = onSortOrderChange,
                    onFilterModeChange = onFilterModeChange,
                )
            }
        }

        state.errorMessage?.let { msg ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                containerColor = IrisColors.SurfaceCard,
                contentColor = IrisColors.TextPrimary,
                action = {
                    TextButton(onClick = onDismissError) {
                        Text("OK", color = IrisColors.AccentYellow)
                    }
                },
            ) {
                Text(msg)
            }
        }
    }
}

@Composable
private fun IrisEmptyState(
    hasAllFilesAccess: Boolean,
    onOpenFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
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
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(IrisColors.SurfaceCard)
                    .border(1.dp, IrisColors.BorderSubtle, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = IrisColors.AccentYellow,
                    modifier = Modifier.size(34.dp),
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
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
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

            if (!hasAllFilesAccess) {
                Spacer(Modifier.height(8.dp))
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
        }
    }
}

@Composable
private fun IrisTopAppBarOverlay(
    asset: PhotoAsset?,
    currentIndex: Int,
    totalCount: Int,
    zoomScale: Float,
    isFitMode: Boolean,
    showExifPanel: Boolean,
    isFullscreen: Boolean,
    autoHideTopBarFullscreen: Boolean,
    canUndo: Boolean,
    sortOrder: SortOrder,
    filterMode: FilterMode,
    storageBackendLabel: String?,
    onOpenFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onToggleFitOneToOne: () -> Unit,
    onToggleExifPanel: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onUndo: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onFilterModeChange: (FilterMode) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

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
        // Left cluster: Apri, filename, counter, format badge, zoom pill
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

                Text(
                    text = "${currentIndex + 1} / $totalCount",
                    color = IrisColors.TextSecondary,
                    fontSize = 12.sp,
                )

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

                val zoomLabel = if (isFitMode) "Fit" else "${(zoomScale * 100f).roundToInt()}%"
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isFitMode) IrisColors.PillBg else IrisColors.AccentYellow,
                        )
                        .border(1.dp, IrisColors.BorderSubtle, CircleShape)
                        .clickable(onClick = onToggleFitOneToOne)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = zoomLabel,
                        color = if (isFitMode) IrisColors.TextPrimary else IrisColors.OnAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Right cluster: EXIF toggle, Fullscreen toggle, overflow menu
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = onToggleExifPanel) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Pannello EXIF",
                    tint = if (showExifPanel) IrisColors.AccentYellow else IrisColors.TextPrimary,
                )
            }

            IconButton(onClick = onToggleFullscreen) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = "Schermo intero",
                    tint = if (isFullscreen) IrisColors.AccentYellow else IrisColors.TextPrimary,
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Menu",
                        tint = IrisColors.TextPrimary,
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = IrisColors.SurfaceCard,
                ) {
                    if (storageBackendLabel != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Backend I/O: $storageBackendLabel",
                                    color = IrisColors.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            },
                            onClick = {},
                            enabled = false,
                        )
                        HorizontalDivider(color = IrisColors.BorderSubtle)
                    }
                    DropdownMenuItem(
                        text = { Text("Apri cartella…", color = IrisColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Rounded.FolderOpen, null, tint = IrisColors.TextSecondary)
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Apri singola foto…", color = IrisColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Rounded.PhotoLibrary, null, tint = IrisColors.TextSecondary)
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenSinglePhoto()
                        },
                    )
                    if (canUndo) {
                        DropdownMenuItem(
                            text = { Text("Annulla ultima modifica", color = IrisColors.TextPrimary) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Rounded.Undo, null, tint = IrisColors.AccentYellow)
                            },
                            onClick = {
                                menuExpanded = false
                                onUndo()
                            },
                        )
                    }
                    HorizontalDivider(color = IrisColors.BorderSubtle)
                    DropdownMenuItem(
                        text = { Text("Ordina per nome naturale", color = IrisColors.TextPrimary) },
                        trailingIcon = {
                            if (sortOrder == SortOrder.NATURAL_NAME) {
                                Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onSortOrderChange(SortOrder.NATURAL_NAME)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Ordina per data modifica", color = IrisColors.TextPrimary) },
                        trailingIcon = {
                            if (sortOrder == SortOrder.MODIFIED_TIME) {
                                Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onSortOrderChange(SortOrder.MODIFIED_TIME)
                        },
                    )
                    HorizontalDivider(color = IrisColors.BorderSubtle)
                    DropdownMenuItem(
                        text = { Text("Mostra tutte", color = IrisColors.TextPrimary) },
                        trailingIcon = {
                            if (filterMode == FilterMode.ALL) {
                                Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onFilterModeChange(FilterMode.ALL)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Solo Pick", color = IrisColors.TextPrimary) },
                        trailingIcon = {
                            if (filterMode == FilterMode.PICKED_ONLY) {
                                Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onFilterModeChange(FilterMode.PICKED_ONLY)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Nascondi scartate", color = IrisColors.TextPrimary) },
                        trailingIcon = {
                            if (filterMode == FilterMode.HIDE_REJECTED) {
                                Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onFilterModeChange(FilterMode.HIDE_REJECTED)
                        },
                    )
                    HorizontalDivider(color = IrisColors.BorderSubtle)
                    DropdownMenuItem(
                        text = { Text("Nascondi barra in Fullscreen (5s)", color = IrisColors.TextPrimary) },
                        trailingIcon = {
                            if (autoHideTopBarFullscreen) {
                                Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onSetAutoHideTopBarFullscreen(!autoHideTopBarFullscreen)
                        },
                    )
                }
            }
        }
    }
}
