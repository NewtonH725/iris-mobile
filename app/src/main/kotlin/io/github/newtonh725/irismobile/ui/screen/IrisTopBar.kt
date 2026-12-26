package io.github.newtonh725.irismobile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Photo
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.FilterMenuButton
import io.github.newtonh725.irismobile.ui.components.IrisFormatBadge
import io.github.newtonh725.irismobile.ui.components.OverflowMenuButton
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles
import kotlin.math.roundToInt

/**
 * Unified minimal translucent Top Bar shared by Phone and Tablet.
 * Left: Open folder, truncated filename/folder + non-truncating tabular counter, unified format badge.
 * Right: Tablet Grid slider (`>= 600dp`), Undo/EXIF quick actions (Tablet), Grid/Single toggle,
 * Filter (pill on Tablet, icon on Phone), Overflow (⋮).
 */
@Composable
internal fun IrisTopBar(
    state: IrisUiState,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
    callbacks: IrisScreenCallbacks,
    modifier: Modifier = Modifier,
) {
    val asset = state.currentAsset
    val isZoomedInSingle = asset != null &&
        state.viewMode == ViewMode.SINGLE &&
        !state.quickCullMode &&
        !canvasController.isFitMode

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        IrisColors.ScrimTopStart,
                        IrisColors.ScrimTopMid,
                        Color.Transparent,
                    ),
                ),
            )
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = if (profile.isPhone) 4.dp else 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left cluster: FolderOpen, filename/folder (1f) + fixed counter, format badge, pills
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(onClick = callbacks.onOpenFolder) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = "Apri cartella",
                    tint = IrisColors.TextPrimary,
                )
            }

            val rawAssetName = when {
                asset != null -> {
                    val base = asset.rawRef?.name ?: asset.jpgRef?.name ?: asset.stem
                    if (profile.isTablet && asset.relativeParent.isNotBlank()) {
                        "${asset.relativeParent}/$base"
                    } else {
                        base
                    }
                }
                state.allAssets.isNotEmpty() -> "Nessuna foto per il filtro"
                else -> null
            }

            val primaryTitle = if (state.viewMode == ViewMode.GRID) {
                state.folderTitle ?: rawAssetName
            } else {
                rawAssetName
            }

            if (primaryTitle != null) {
                Text(
                    text = primaryTitle,
                    color = if (asset != null || state.viewMode == ViewMode.GRID) IrisColors.TextPrimary else IrisColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }

            Text(
                text = if (primaryTitle != null) "· ${state.formatCounter()}" else state.formatCounter(),
                color = IrisColors.TextSecondary,
                style = IrisTextStyles.Counter,
                maxLines = 1,
                softWrap = false,
            )

            val showFormatBadge = !(state.viewMode == ViewMode.GRID && state.folderTitle != null && profile.isPhone) &&
                !(profile.isPhone && isZoomedInSingle && state.quickCullMode)
            val formatAsset = asset?.takeIf { showFormatBadge }
            if (formatAsset != null) {
                IrisFormatBadge(kind = formatAsset.kind, compact = profile.isPhone)
            }

            if (isZoomedInSingle) {
                TopBarZoomPill(
                    controller = canvasController,
                    onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                )
            }

            if (state.quickCullMode) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = callbacks.onToggleQuickCullMode),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(IrisColors.AccentYellow)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Quick",
                            color = IrisColors.OnAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (state.targetQueuePendingCount > 0) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IrisColors.OverlayGlass)
                        .border(1.dp, IrisColors.TargetCyan.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CircularProgressIndicator(
                        color = IrisColors.TargetCyan,
                        strokeWidth = 1.5.dp,
                        modifier = Modifier.size(9.dp),
                    )
                    Text(
                        text = "${state.targetQueuePendingCount}",
                        color = IrisColors.TargetCyan,
                        style = IrisTextStyles.PillNumeric,
                        fontSize = 10.sp,
                    )
                }
            }
        }

        // Right cluster
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (profile.isPhone) 0.dp else 4.dp),
        ) {
            if (state.viewMode == ViewMode.GRID && profile.showGridSizeSlider) {
                Slider(
                    value = state.gridThumbSizeDp.toFloat(),
                    onValueChange = { callbacks.onSetGridThumbSize(it.roundToInt()) },
                    valueRange = IrisConfig.MIN_GRID_THUMB_DP.toFloat()..IrisConfig.MAX_GRID_THUMB_DP.toFloat(),
                    modifier = Modifier
                        .width(if (profile.widthDp >= 840f) 116.dp else 88.dp)
                        .height(32.dp)
                        .padding(end = 4.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = IrisColors.AccentYellow,
                        activeTrackColor = IrisColors.AccentYellow,
                        inactiveTrackColor = IrisColors.TextSecondary.copy(alpha = 0.28f),
                    ),
                )
            }

            if (profile.isTablet && state.canUndo) {
                IconButton(onClick = callbacks.onUndo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Annulla (Ctrl+Z)",
                        tint = IrisColors.AccentYellow,
                    )
                }
            }

            if (profile.isTablet && !state.quickCullMode) {
                IconButton(onClick = callbacks.onToggleExifPanel) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "EXIF & Istogramma (I)",
                        tint = if (state.showExifPanel) IrisColors.AccentYellow else IrisColors.TextPrimary,
                    )
                }
            }

            IconButton(onClick = callbacks.onToggleGridView) {
                Icon(
                    imageVector = if (state.viewMode == ViewMode.GRID) Icons.Rounded.Photo else Icons.Rounded.GridView,
                    contentDescription = "Griglia / Singola (G)",
                    tint = if (state.viewMode == ViewMode.GRID) IrisColors.AccentYellow else IrisColors.TextPrimary,
                )
            }

            FilterMenuButton(
                filterMode = state.filterMode,
                counts = state.filterCounts,
                onSelectFilter = callbacks.onFilterModeChange,
                compact = profile.isPhone,
            )

            OverflowMenuButton(
                storageBackendLabel = state.storageBackendLabel,
                canUndo = state.canUndo,
                hasCurrentAsset = asset != null,
                sortOrder = state.sortOrder,
                quickCullMode = state.quickCullMode,
                selectedTargetDisplay = state.selectedTargetDisplay,
                hasCustomTarget = state.selectedTargetUri != null,
                isCurrentBackedUp = state.currentTargetStatus.isBackedUp,
                copyIncludeJpg = state.copyIncludeJpg,
                failedTargetCount = state.failedTargetCount,
                onOpenSinglePhoto = callbacks.onOpenSinglePhoto,
                onSelectTargetFolder = callbacks.onSelectTargetFolder,
                onUseLocalSelectedFolder = callbacks.onUseLocalSelectedFolder,
                onResetSelectedFolder = callbacks.onResetSelectedFolder,
                onToggleCopyIncludeJpg = callbacks.onToggleCopyIncludeJpg,
                onCopyCurrent = callbacks.onCopyCurrentToSelected,
                onMoveCurrent = callbacks.onMoveCurrentToSelected,
                onRequestRemoveCurrentFromTarget = {
                    state.currentAsset?.let { callbacks.onRequestRemoveTargetCopy(it.id) }
                },
                onRetryFailedTargetCopies = callbacks.onRetryFailedTargetCopies,
                onBatchCopyPicked = callbacks.onBatchCopyPicked,
                onBatchMovePicked = callbacks.onBatchMovePicked,
                onBatchCopyRating3Plus = callbacks.onBatchCopyRating3Plus,
                onShareRaw = callbacks.onShareRaw,
                onUndo = callbacks.onUndo,
                onSortOrderChange = callbacks.onSortOrderChange,
                onToggleQuickCullMode = callbacks.onToggleQuickCullMode,
                onCheckForUpdates = callbacks.onCheckForUpdates,
                onOpenDialog = callbacks.onOpenDialog,
                isPhone = profile.isPhone,
                isFullscreen = state.isFullscreen,
                filmstripOpen = state.filmstripOpen,
                viewMode = state.viewMode,
                phoneGridColumns = state.phoneGridColumns,
                showExifPanel = state.showExifPanel,
                showGridSizeSlider = profile.showGridSizeSlider,
                gridThumbSizeDp = state.gridThumbSizeDp,
                onToggleFullscreen = callbacks.onToggleFullscreen,
                onToggleFilmstrip = callbacks.onToggleFilmstrip,
                onSetPhoneGridColumns = callbacks.onSetPhoneGridColumns,
                onToggleExifPanel = callbacks.onToggleExifPanel,
                onSetGridThumbSize = callbacks.onSetGridThumbSize,
                onRefreshDiskCacheSize = callbacks.onRefreshDiskCacheSize,
            )
        }
    }
}
