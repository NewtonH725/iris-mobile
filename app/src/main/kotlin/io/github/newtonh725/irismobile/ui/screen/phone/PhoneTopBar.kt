package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.FilterMenuButton
import io.github.newtonh725.irismobile.ui.components.OverflowMenuButton
import io.github.newtonh725.irismobile.ui.components.SelectedActionsMenuButton
import io.github.newtonh725.irismobile.ui.screen.IrisScreenCallbacks
import io.github.newtonh725.irismobile.ui.screen.TopBarZoomPill
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel

@Composable
internal fun PhoneTopBar(
    state: IrisUiState,
    canvasController: IrisCanvasController,
    callbacks: IrisScreenCallbacks,
    overlay: Boolean,
    modifier: Modifier = Modifier,
) {
    val asset = state.currentAsset
    val bgModifier = if (overlay) {
        Modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xE6121212),
                    Color(0x99121212),
                    Color.Transparent,
                ),
            ),
        )
    } else {
        Modifier.background(Color(0xE6121212))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(bgModifier)
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = callbacks.onOpenFolder) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = "Apri cartella",
                tint = IrisColors.TextPrimary,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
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
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = state.formatCounter(),
                    color = IrisColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                )

                if (asset != null) {
                    val (fg, bg) = asset.kind.badgeColors()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(bg)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = asset.kind.badgeLabel(),
                            color = fg,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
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
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = if (state.selectedTargetUri == null) "Target…" else state.selectedTargetDisplay,
                            color = if (state.selectedTargetUri != null) IrisColors.PickedGreen else IrisColors.AccentYellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(IrisColors.AccentYellow)
                            .clickable(onClick = callbacks.onToggleQuickCullMode)
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "Quick",
                            color = IrisColors.OnAccent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (asset != null && state.viewMode == ViewMode.SINGLE && !state.quickCullMode) {
                    TopBarZoomPill(
                        controller = canvasController,
                        onToggleFitOneToOne = { canvasController.toggleFitAndOneToOne() },
                    )
                }

                if (state.targetQueuePendingCount > 0) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(IrisColors.PillBg)
                            .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.6f), CircleShape)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        CircularProgressIndicator(
                            color = IrisColors.AccentYellow,
                            strokeWidth = 1.5.dp,
                            modifier = Modifier.size(9.dp),
                        )
                        Text(
                            text = "Coda: ${state.targetQueuePendingCount}",
                            color = IrisColors.AccentYellow,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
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

            OverflowMenuButton(
                storageBackendLabel = state.storageBackendLabel,
                canUndo = state.canUndo,
                hasCurrentAsset = asset != null,
                sortOrder = state.sortOrder,
                autoHideTopBarFullscreen = state.autoHideTopBarFullscreen,
                showThumbCullingRail = state.showThumbCullingRail,
                quickCullMode = state.quickCullMode,
                checkUpdatesOnStartup = state.checkUpdatesOnStartup,
                onOpenFolder = callbacks.onOpenFolder,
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
                isPhone = true,
                autoAdvanceOnPick = state.autoAdvanceOnPick,
                isFullscreen = state.isFullscreen,
                filmstripOpen = state.filmstripOpen,
                viewMode = state.viewMode,
                phoneGridColumns = state.phoneGridColumns,
                showExifOption = true,
                showExifPanel = state.showExifPanel,
                onToggleAutoAdvance = callbacks.onToggleAutoAdvance,
                onToggleFullscreen = callbacks.onToggleFullscreen,
                onToggleFilmstrip = callbacks.onToggleFilmstrip,
                onSetPhoneGridColumns = callbacks.onSetPhoneGridColumns,
                onToggleExifPanel = callbacks.onToggleExifPanel,
                diskCacheSizeBytes = state.diskCacheSizeBytes,
                onClearCache = callbacks.onClearCache,
                onRefreshDiskCacheSize = callbacks.onRefreshDiskCacheSize,
            )
        }
    }
}
