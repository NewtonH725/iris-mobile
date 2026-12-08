package io.github.newtonh725.irismobile.ui.state

import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.decoder.DecodedPhoto

data class IrisUiState(
    val allAssets: List<PhotoAsset> = emptyList(),
    val filteredAssets: List<PhotoAsset> = emptyList(),
    val currentIndex: Int = 0,
    val currentPhoto: DecodedPhoto? = null,
    val folderTitle: String? = null,
    val storageBackendLabel: String? = null,
    val hasAllFilesAccess: Boolean = false,
    val isScanning: Boolean = false,
    val isDecodingSlow: Boolean = false,
    val showExifPanel: Boolean = false,
    val isFullscreen: Boolean = false,
    val overlaysVisible: Boolean = true,
    val topBarVisibleInFullscreen: Boolean = true,
    val autoHideTopBarFullscreen: Boolean = true,
    val filterMode: FilterMode = FilterMode.ALL,
    val sortOrder: SortOrder = SortOrder.NATURAL_NAME,
    val zoomScale: Float = 1f,
    val fitScale: Float = 1f,
    val isFitMode: Boolean = true,
    val canUndo: Boolean = false,
    val errorMessage: String? = null,
) {
    val currentAsset: PhotoAsset?
        get() = filteredAssets.getOrNull(currentIndex)

    val isEmpty: Boolean
        get() = filteredAssets.isEmpty() && !isScanning
}
