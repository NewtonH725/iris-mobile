package io.github.newtonh725.irismobile.ui.state

import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.decoder.DecodedPhoto
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.storage.TrashStats
import io.github.newtonh725.irismobile.updater.ReleaseInfo

enum class ViewMode {
    SINGLE,
    GRID,
}

enum class ActiveDialog {
    NONE,
    GUIDE,
    SHORTCUTS,
    ABOUT,
    SETTINGS,
    EMPTY_TRASH_CONFIRM,
    REMOVE_TARGET_COPY_CONFIRM,
}

enum class SnackbarAction {
    NONE,
    UNDO,
    RETRY_TARGET_COPIES,
}

enum class GestureFeedbackKind {
    PICKED,
    CLEARED,
}

data class GestureFeedback(
    val kind: GestureFeedbackKind,
    val label: String,
    val token: Long,
)

data class SnackbarNotice(
    val message: String,
    val action: SnackbarAction = SnackbarAction.NONE,
) {
    val showUndoAction: Boolean
        get() = action == SnackbarAction.UNDO
}

data class FilterCounts(
    val all: Int = 0,
    val pickedOnly: Int = 0,
    val hideRejected: Int = 0,
    val minRating1: Int = 0,
    val minRating3: Int = 0,
    val rating5: Int = 0,
) {
    fun countFor(mode: FilterMode): Int = when (mode) {
        FilterMode.ALL -> all
        FilterMode.PICKED_ONLY -> pickedOnly
        FilterMode.HIDE_REJECTED -> hideRejected
        FilterMode.MIN_RATING_1 -> minRating1
        FilterMode.MIN_RATING_3 -> minRating3
        FilterMode.RATING_5 -> rating5
    }

    fun updateForAssetChange(oldMeta: CullingMetadata?, newMeta: CullingMetadata?): FilterCounts {
        var dAll = 0
        var dPicked = 0
        var dNotRejected = 0
        var dR1 = 0
        var dR3 = 0
        var dR5 = 0

        if (oldMeta != null) {
            dAll -= 1
            if (oldMeta.pick == PickFlag.PICKED) dPicked -= 1
            if (oldMeta.pick != PickFlag.REJECTED) dNotRejected -= 1
            if (oldMeta.rating >= 1) dR1 -= 1
            if (oldMeta.rating >= 3) dR3 -= 1
            if (oldMeta.rating == 5) dR5 -= 1
        }
        if (newMeta != null) {
            dAll += 1
            if (newMeta.pick == PickFlag.PICKED) dPicked += 1
            if (newMeta.pick != PickFlag.REJECTED) dNotRejected += 1
            if (newMeta.rating >= 1) dR1 += 1
            if (newMeta.rating >= 3) dR3 += 1
            if (newMeta.rating == 5) dR5 += 1
        }

        return copy(
            all = (all + dAll).coerceAtLeast(0),
            pickedOnly = (pickedOnly + dPicked).coerceAtLeast(0),
            hideRejected = (hideRejected + dNotRejected).coerceAtLeast(0),
            minRating1 = (minRating1 + dR1).coerceAtLeast(0),
            minRating3 = (minRating3 + dR3).coerceAtLeast(0),
            rating5 = (rating5 + dR5).coerceAtLeast(0),
        )
    }

    companion object {
        fun from(assets: List<PhotoAsset>): FilterCounts {
            var picked = 0
            var notRejected = 0
            var r1 = 0
            var r3 = 0
            var r5 = 0
            for (a in assets) {
                if (a.culling.pick == PickFlag.PICKED) picked++
                if (a.culling.pick != PickFlag.REJECTED) notRejected++
                if (a.culling.rating >= 1) r1++
                if (a.culling.rating >= 3) r3++
                if (a.culling.rating == 5) r5++
            }
            return FilterCounts(
                all = assets.size,
                pickedOnly = picked,
                hideRejected = notRejected,
                minRating1 = r1,
                minRating3 = r3,
                rating5 = r5,
            )
        }
    }
}

data class IrisUiState(
    val allAssets: List<PhotoAsset> = emptyList(),
    val filteredAssets: List<PhotoAsset> = emptyList(),
    val filterCounts: FilterCounts = FilterCounts(),
    val currentIndex: Int = 0,
    val currentPhoto: DecodedPhoto? = null,
    val viewMode: ViewMode = ViewMode.SINGLE,
    val enteredSingleFromGrid: Boolean = false,
    val folderTitle: String? = null,
    val storageBackendLabel: String? = null,
    val hasAllFilesAccess: Boolean = false,
    val isScanning: Boolean = false,
    val isDecodingSlow: Boolean = false,
    val isBatchRunning: Boolean = false,
    val showExifPanel: Boolean = false,
    val filmstripOpen: Boolean = true,
    val gridThumbSizeDp: Int = IrisConfig.DEFAULT_GRID_THUMB_DP,
    val phoneGridColumns: Int = IrisConfig.DEFAULT_PHONE_GRID_COLUMNS,
    val showCullingPill: Boolean = true,
    val isFullscreen: Boolean = false,
    val overlaysVisible: Boolean = true,
    val topBarVisibleInFullscreen: Boolean = true,
    val autoHideTopBarFullscreen: Boolean = false,
    val checkUpdatesOnStartup: Boolean = true,
    val selectedTargetUri: String? = null,
    val selectedTargetDisplay: String = "Scegli Target…",
    val lastOpenedFolderUri: String? = null,
    val copyIncludeJpg: Boolean = true,
    val autoAdvanceOnPick: Boolean = false,
    val evaluationMode: Boolean = false,
    val gestureFeedback: GestureFeedback? = null,
    val targetSyncByAssetId: Map<Long, TargetAssetStatus> = emptyMap(),
    val targetQueuePendingCount: Int = 0,
    val pendingRemovalAsset: PhotoAsset? = null,
    val pendingRemovalRefs: List<FileRef> = emptyList(),
    val filterMode: FilterMode = FilterMode.ALL,
    val sortOrder: SortOrder = SortOrder.NATURAL_NAME,
    val sortDescending: Boolean = false,
    val canUndo: Boolean = false,
    val activeDialog: ActiveDialog = ActiveDialog.NONE,
    val trashStats: TrashStats = TrashStats(0, 0L),
    val diskCacheSizeBytes: Long = 0L,
    val cacheGeneration: Long = 0L,
    val snackbarNotice: SnackbarNotice? = null,
    val availableUpdate: ReleaseInfo? = null,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val updateDownloadingVersion: String = "",
    val updateStatusText: String = "Download e verifica SHA-256 in corso…",
    val needsInstallPackagesPermission: Boolean = false,
) {
    val anyDialogOpen: Boolean
        get() = activeDialog != ActiveDialog.NONE ||
            availableUpdate != null ||
            isDownloadingUpdate ||
            needsInstallPackagesPermission
    val currentAsset: PhotoAsset?
        get() = filteredAssets.getOrNull(currentIndex)

    val selectedAssetId: Long?
        get() = currentAsset?.id

    val isEmpty: Boolean
        get() = allAssets.isEmpty() && !isScanning

    fun targetStatusFor(assetId: Long): TargetAssetStatus =
        targetSyncByAssetId[assetId] ?: TargetAssetStatus()

    val currentTargetStatus: TargetAssetStatus
        get() = currentAsset?.let { targetStatusFor(it.id) } ?: TargetAssetStatus()

    val failedTargetCount: Int
        get() = targetSyncByAssetId.values.count { it.state == TargetSyncState.ERROR }

    fun formatCounter(): String {
        val totalAll = allAssets.size
        val totalFiltered = filteredAssets.size
        if (totalFiltered == 0) {
            return "0 / $totalAll"
        }
        val pos = currentIndex + 1
        return if (filterMode == FilterMode.ALL) {
            "$pos / $totalFiltered"
        } else {
            "$pos / $totalFiltered (su $totalAll)"
        }
    }
}
