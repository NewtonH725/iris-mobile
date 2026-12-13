package io.github.newtonh725.irismobile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.GridView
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
import io.github.newtonh725.irismobile.ui.components.OverflowMenuButton
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel
import kotlin.math.roundToInt

/**
 * Unified minimal translucent Top Bar shared by Phone and Tablet.
 * Left: Open folder icon, truncated filename · counter, format badge (plus zoom pill when zoomed).
 * Right: Grid size slider (only >= 840dp in Grid View), Grid/Single toggle (G), Filter, Overflow (⋮).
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

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xB8121212),
                        Color(0x61121212),
                        Color.Transparent,
                    ),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = if (profile.isPhone) 4.dp else 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left cluster: FolderOpen, filename · counter, format badge
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(onClick = callbacks.onOpenFolder) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = "Apri cartella",
                    tint = IrisColors.TextPrimary,
                )
            }

            val titleName = when {
                asset != null -> asset.rawRef?.name ?: asset.jpgRef?.name ?: asset.stem
                state.allAssets.isNotEmpty() -> "Nessuna foto per il filtro"
                else -> null
            }
            val titleWithCounter = if (titleName != null) {
                "$titleName · ${state.formatCounter()}"
            } else {
                state.formatCounter()
            }

            Text(
                text = titleWithCounter,
                color = if (asset != null) IrisColors.TextPrimary else IrisColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )

            if (asset != null) {
                val (fg, bg) = asset.kind.badgeColors()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(bg)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = asset.kind.badgeLabel(),
                        color = fg,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (asset != null &&
                state.viewMode == ViewMode.SINGLE &&
                !state.quickCullMode &&
                !canvasController.isFitMode
            ) {
                TopBarZoomPill(
                    controller = canvasController,
                    onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                )
            }

            if (state.quickCullMode) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IrisColors.AccentYellow)
                        .clickable(onClick = callbacks.onToggleQuickCullMode)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Quick",
                        color = IrisColors.OnAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (state.targetQueuePendingCount > 0) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IrisColors.PillBg)
                        .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    CircularProgressIndicator(
                        color = IrisColors.AccentYellow,
                        strokeWidth = 1.5.dp,
                        modifier = Modifier.size(9.dp),
                    )
                    Text(
                        text = "${state.targetQueuePendingCount}",
                        color = IrisColors.AccentYellow,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Right cluster: Grid slider (>= 840dp in Grid), Grid/Single (G), Filter, Overflow (⋮)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.viewMode == ViewMode.GRID && profile.showGridSizeSlider) {
                Slider(
                    value = state.gridThumbSizeDp.toFloat(),
                    onValueChange = { callbacks.onSetGridThumbSize(it.roundToInt()) },
                    valueRange = IrisConfig.MIN_GRID_THUMB_DP.toFloat()..IrisConfig.MAX_GRID_THUMB_DP.toFloat(),
                    modifier = Modifier
                        .width(104.dp)
                        .height(28.dp)
                        .padding(end = 4.dp),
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

            FilterMenuButton(
                filterMode = state.filterMode,
                counts = state.filterCounts,
                onSelectFilter = callbacks.onFilterModeChange,
                compact = true,
            )

            OverflowMenuButton(
                storageBackendLabel = state.storageBackendLabel,
                canUndo = state.canUndo,
                hasCurrentAsset = asset != null,
                sortOrder = state.sortOrder,
                autoHideTopBarFullscreen = state.autoHideTopBarFullscreen,
                quickCullMode = state.quickCullMode,
                checkUpdatesOnStartup = state.checkUpdatesOnStartup,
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
                onEmptyTrash = callbacks.onRequestEmptyTrash,
                onUndo = callbacks.onUndo,
                onSortOrderChange = callbacks.onSortOrderChange,
                onSetAutoHideTopBarFullscreen = callbacks.onSetAutoHideTopBarFullscreen,
                onToggleQuickCullMode = callbacks.onToggleQuickCullMode,
                onSetCheckUpdatesOnStartup = callbacks.onSetCheckUpdatesOnStartup,
                onCheckForUpdates = callbacks.onCheckForUpdates,
                onOpenDialog = callbacks.onOpenDialog,
                isPhone = profile.isPhone,
                autoAdvanceOnPick = state.autoAdvanceOnPick,
                isFullscreen = state.isFullscreen,
                filmstripOpen = state.filmstripOpen,
                viewMode = state.viewMode,
                phoneGridColumns = state.phoneGridColumns,
                showExifPanel = state.showExifPanel,
                showGridSizeSlider = profile.showGridSizeSlider,
                gridThumbSizeDp = state.gridThumbSizeDp,
                onToggleAutoAdvance = callbacks.onToggleAutoAdvance,
                onToggleFullscreen = callbacks.onToggleFullscreen,
                onToggleFilmstrip = callbacks.onToggleFilmstrip,
                onSetPhoneGridColumns = callbacks.onSetPhoneGridColumns,
                onToggleExifPanel = callbacks.onToggleExifPanel,
                onSetGridThumbSize = callbacks.onSetGridThumbSize,
                diskCacheSizeBytes = state.diskCacheSizeBytes,
                onClearCache = callbacks.onClearCache,
                onRefreshDiskCacheSize = callbacks.onRefreshDiskCacheSize,
            )
        }
    }
}
