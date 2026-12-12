package io.github.newtonh725.irismobile.ui.screen

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.decoder.DecodedPhoto
import io.github.newtonh725.irismobile.ui.state.ActiveDialog

/**
 * Shared immutable callback bundle passed from MainActivity through IrisMainScreen
 * to both TabletMainScreen and PhoneMainScreen.
 */
@Immutable
data class IrisScreenCallbacks(
    val getCachedFullPhoto: (Long) -> DecodedPhoto?,
    val loadPagePhoto: suspend (PhotoAsset) -> DecodedPhoto?,
    val getCachedThumbnail: (Long, Int) -> Bitmap?,
    val loadDiskCachedThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    val loadThumbnail: suspend (PhotoAsset, Int) -> Bitmap?,
    val onOpenFolder: () -> Unit,
    val onReopenLastFolder: () -> Unit,
    val onOpenSinglePhoto: () -> Unit,
    val onSelectTargetFolder: () -> Unit,
    val onUseLocalSelectedFolder: () -> Unit,
    val onResetSelectedFolder: () -> Unit,
    val onRequestAllFilesAccess: () -> Unit,
    val onSelectIndex: (Int) -> Unit,
    val onPagerPageChanged: (Int) -> Unit,
    val onPagerPageSettled: (Int) -> Unit,
    val onOpenSingleFromGrid: (Int) -> Unit,
    val onNextPhoto: () -> Unit,
    val onPreviousPhoto: () -> Unit,
    val onFirstPhoto: () -> Unit,
    val onLastPhoto: () -> Unit,
    val onToggleGridView: () -> Unit,
    val onToggleFilmstrip: () -> Unit,
    val onToggleCullingPill: () -> Unit,
    val onSetGridThumbSize: (Int) -> Unit,
    val onAdjustGridThumbSize: (Int) -> Unit,
    val onSetPhoneGridColumns: (Int) -> Unit,
    val onAdjustPhoneGridColumns: (Int) -> Unit,
    val onToggleExifPanel: () -> Unit,
    val onSetShowExifPanel: (Boolean) -> Unit,
    val onToggleFullscreen: () -> Unit,
    val onSingleCanvasTapInFit: () -> Unit,
    val onUserInteraction: () -> Unit,
    val onHandleEscape: () -> Boolean,
    val onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    val onSetShowThumbCullingRail: (Boolean) -> Unit,
    val onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    val onToggleCopyIncludeJpg: () -> Unit,
    val onToggleAutoAdvance: () -> Unit,
    val onToggleQuickCullMode: () -> Unit,
    val onRatingTap: (Int) -> Unit,
    val onTogglePickFlag: (PickFlag) -> Unit,
    val onClearPickFlag: () -> Unit,
    val onTrashCurrent: () -> Unit,
    val onSetRatingForAsset: (Long, Int) -> Unit,
    val onTogglePickFlagForAsset: (Long, PickFlag) -> Unit,
    val onClearPickFlagForAsset: (Long) -> Unit,
    val onTrashAssetById: (Long) -> Unit,
    val onCopyAssetToSelected: (Long) -> Unit,
    val onMoveAssetToSelected: (Long) -> Unit,
    val onShareRawForAsset: (Long) -> Unit,
    val onRequestEmptyTrash: () -> Unit,
    val onConfirmEmptyTrash: () -> Unit,
    val onClearCache: () -> Unit,
    val onRefreshDiskCacheSize: () -> Unit,
    val onTargetActionForCurrent: () -> Unit,
    val onRequestRemoveTargetCopy: (Long) -> Unit,
    val onConfirmRemoveTargetCopy: () -> Unit,
    val onRetryFailedTargetCopies: () -> Unit,
    val onCopyCurrentToSelected: () -> Unit,
    val onMoveCurrentToSelected: () -> Unit,
    val onBatchCopyPicked: () -> Unit,
    val onBatchMovePicked: () -> Unit,
    val onBatchCopyRating3Plus: () -> Unit,
    val onShareRaw: () -> Unit,
    val onUndo: () -> Unit,
    val onSortOrderChange: (SortOrder) -> Unit,
    val onFilterModeChange: (FilterMode) -> Unit,
    val onOpenDialog: (ActiveDialog) -> Unit,
    val onDismissDialog: () -> Unit,
    val onDismissSnackbar: () -> Unit,
    val onCheckForUpdates: () -> Unit,
    val onDismissAvailableUpdate: () -> Unit,
    val onInstallUpdateNow: () -> Unit,
    val onOpenUnknownSourcesSettings: () -> Unit,
    val onDismissUnknownSourcesDialog: () -> Unit,
)
