package io.github.newtonh725.irismobile.ui.state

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
    EMPTY_TRASH_CONFIRM,
}

data class SnackbarNotice(
    val message: String,
    val showUndoAction: Boolean = false,
)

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
    val filmstripOpen: Boolean = false,
    val gridThumbSizeDp: Int = IrisConfig.DEFAULT_GRID_THUMB_DP,
    val showCullingPill: Boolean = true,
    val showThumbCullingRail: Boolean = true,
    val isFullscreen: Boolean = false,
    val overlaysVisible: Boolean = true,
    val topBarVisibleInFullscreen: Boolean = true,
    val autoHideTopBarFullscreen: Boolean = false,
    val checkUpdatesOnStartup: Boolean = true,
    val selectedTargetUri: String? = null,
    val selectedTargetDisplay: String = "Selezionate (cartella corrente)",
    val lastOpenedFolderUri: String? = null,
    val filterMode: FilterMode = FilterMode.ALL,
    val sortOrder: SortOrder = SortOrder.NATURAL_NAME,
    val zoomScale: Float = 1f,
    val fitScale: Float = 1f,
    val isFitMode: Boolean = true,
    val canUndo: Boolean = false,
    val activeDialog: ActiveDialog = ActiveDialog.NONE,
    val trashStats: TrashStats = TrashStats(0, 0L),
    val snackbarNotice: SnackbarNotice? = null,
    val availableUpdate: ReleaseInfo? = null,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val updateDownloadingVersion: String = "",
    val needsInstallPackagesPermission: Boolean = false,
) {
    val currentAsset: PhotoAsset?
        get() = filteredAssets.getOrNull(currentIndex)

    val selectedAssetId: Long?
        get() = currentAsset?.id

    val isEmpty: Boolean
        get() = allAssets.isEmpty() && !isScanning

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
