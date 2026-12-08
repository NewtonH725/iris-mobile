package io.github.newtonh725.irismobile.ui.state

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.newtonh725.irismobile.core.culling.UndoAction
import io.github.newtonh725.irismobile.core.culling.UndoManager
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.core.scanner.FolderScanner
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.decoder.ImageCacheManager
import io.github.newtonh725.irismobile.storage.AndroidPhotoStorage
import io.github.newtonh725.irismobile.storage.OpenedLocation
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class IrisViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = AndroidPhotoStorage(application)
    private val decoder = AndroidImageDecoder(application, storage)
    private val cacheManager = ImageCacheManager(decoder)
    private val undoManager = UndoManager(maxSize = 30)

    private var currentTreeUri: Uri? = null
    private var currentPosixDir: File? = null
    private var fullscreenHideJob: Job? = null
    private var topBarHideJob: Job? = null

    private val _uiState = MutableStateFlow(
        IrisUiState(hasAllFilesAccess = storage.isAllFilesAccessGranted()),
    )
    val uiState: StateFlow<IrisUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            cacheManager.currentPhoto.collect { photo ->
                _uiState.update { it.copy(currentPhoto = photo) }
            }
        }
        viewModelScope.launch {
            cacheManager.isDecodingSlow.collect { slow ->
                _uiState.update { it.copy(isDecodingSlow = slow) }
            }
        }
        viewModelScope.launch {
            storage.autoHideTopBarFullscreenFlow.collect { enabled ->
                _uiState.update { it.copy(autoHideTopBarFullscreen = enabled) }
            }
        }
    }

    fun refreshAllFilesAccess() {
        _uiState.update { it.copy(hasAllFilesAccess = storage.isAllFilesAccessGranted()) }
    }

    fun openFolderTree(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, errorMessage = null) }
            val result = storage.openTree(uri, sortOrder = _uiState.value.sortOrder)
            handleLocationResult(result)
        }
    }

    fun openSingleFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, errorMessage = null) }
            val result = storage.openSingleFile(uri, sortOrder = _uiState.value.sortOrder)
            handleLocationResult(result)
        }
    }

    private fun handleLocationResult(result: Result<OpenedLocation>) {
        result.fold(
            onSuccess = { location ->
                currentTreeUri = location.treeUri
                currentPosixDir = location.posixDir
                undoManager.clear()
                cacheManager.clear()

                val filter = _uiState.value.filterMode
                val filtered = location.assets.filter { it.matches(filter) }
                val targetAssetId = location.assets.getOrNull(location.initialIndex)?.id
                val targetIndex = if (targetAssetId != null) {
                    filtered.indexOfFirst { it.id == targetAssetId }.coerceAtLeast(0)
                } else {
                    0
                }

                _uiState.update {
                    it.copy(
                        allAssets = location.assets,
                        filteredAssets = filtered,
                        currentIndex = targetIndex,
                        folderTitle = location.folderTitle,
                        storageBackendLabel = location.backendLabel,
                        hasAllFilesAccess = storage.isAllFilesAccessGranted(),
                        isScanning = false,
                        canUndo = false,
                        errorMessage = if (location.assets.isEmpty()) {
                            "Nessun file RAW o immagine trovato in ${location.folderTitle}"
                        } else {
                            null
                        },
                    )
                }
                cacheManager.selectPhoto(filtered, targetIndex)
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = err.message ?: "Errore durante l'apertura",
                    )
                }
            },
        )
    }

    fun selectIndex(index: Int) {
        val list = _uiState.value.filteredAssets
        if (list.isEmpty()) return
        val clamped = index.coerceIn(0, list.lastIndex)
        if (clamped == _uiState.value.currentIndex && _uiState.value.currentPhoto?.assetId == list[clamped].id) {
            return
        }
        _uiState.update { it.copy(currentIndex = clamped) }
        cacheManager.selectPhoto(list, clamped)
        onUserInteraction()
    }

    fun nextPhoto() {
        val state = _uiState.value
        if (state.currentIndex + 1 < state.filteredAssets.size) {
            selectIndex(state.currentIndex + 1)
        }
    }

    fun previousPhoto() {
        val state = _uiState.value
        if (state.currentIndex > 0) {
            selectIndex(state.currentIndex - 1)
        }
    }

    fun toggleExifPanel() {
        _uiState.update { it.copy(showExifPanel = !it.showExifPanel) }
        onUserInteraction()
    }

    fun setShowExifPanel(show: Boolean) {
        _uiState.update { it.copy(showExifPanel = show) }
    }

    fun toggleFullscreen() {
        setFullscreen(!_uiState.value.isFullscreen)
    }

    fun setFullscreen(enabled: Boolean) {
        fullscreenHideJob?.cancel()
        topBarHideJob?.cancel()
        _uiState.update {
            it.copy(
                isFullscreen = enabled,
                overlaysVisible = true,
                topBarVisibleInFullscreen = true,
            )
        }
        if (enabled) {
            scheduleFullscreenOverlayAutoHide()
        }
    }

    fun onSingleCanvasTapInFit() {
        if (_uiState.value.isFullscreen) {
            val nextVisible = !_uiState.value.overlaysVisible
            _uiState.update {
                it.copy(
                    overlaysVisible = nextVisible,
                    topBarVisibleInFullscreen = nextVisible,
                )
            }
            if (nextVisible) {
                scheduleFullscreenOverlayAutoHide()
            } else {
                fullscreenHideJob?.cancel()
                topBarHideJob?.cancel()
            }
        }
    }

    fun onUserInteraction() {
        if (!_uiState.value.isFullscreen) return
        _uiState.update {
            it.copy(
                overlaysVisible = true,
                topBarVisibleInFullscreen = true,
            )
        }
        scheduleFullscreenOverlayAutoHide()
    }

    private fun scheduleFullscreenOverlayAutoHide() {
        fullscreenHideJob?.cancel()
        topBarHideJob?.cancel()
        fullscreenHideJob = viewModelScope.launch {
            delay(FULLSCREEN_OVERLAY_HIDE_MS)
            _uiState.update { it.copy(overlaysVisible = false) }
        }
        if (_uiState.value.autoHideTopBarFullscreen) {
            topBarHideJob = viewModelScope.launch {
                delay(FULLSCREEN_TOPBAR_HIDE_MS)
                _uiState.update { it.copy(topBarVisibleInFullscreen = false) }
            }
        }
    }

    fun setAutoHideTopBarFullscreen(enabled: Boolean) {
        viewModelScope.launch {
            storage.setAutoHideTopBarFullscreen(enabled)
            if (_uiState.value.isFullscreen && enabled) {
                scheduleFullscreenOverlayAutoHide()
            } else if (!enabled) {
                topBarHideJob?.cancel()
                _uiState.update { it.copy(topBarVisibleInFullscreen = true) }
            }
        }
    }

    fun setRating(rating: Int) {
        val asset = _uiState.value.currentAsset ?: return
        val nextRating = if (asset.culling.rating == rating) 0 else rating.coerceIn(0, 5)
        applyCullingUpdate(asset, asset.culling.copy(rating = nextRating), recordUndo = true)
    }

    fun togglePickFlag(flag: PickFlag) {
        val asset = _uiState.value.currentAsset ?: return
        val nextPick = if (asset.culling.pick == flag) PickFlag.NONE else flag
        applyCullingUpdate(asset, asset.culling.copy(pick = nextPick), recordUndo = true)
    }

    fun undo() {
        val action = undoManager.pop() ?: return
        when (action) {
            is UndoAction.MetadataChange -> {
                val target = _uiState.value.allAssets.firstOrNull { it.id == action.assetId } ?: return
                applyCullingUpdate(target, action.previous, recordUndo = false)
            }
            is UndoAction.Trashed,
            is UndoAction.CopiedToSelected,
            is UndoAction.MovedToSelected -> Unit // Handled in Phase 3 culling actions
        }
        _uiState.update { it.copy(canUndo = undoManager.canUndo) }
    }

    private fun applyCullingUpdate(
        asset: PhotoAsset,
        updatedMeta: CullingMetadata,
        recordUndo: Boolean,
    ) {
        if (asset.culling == updatedMeta) return
        if (recordUndo) {
            undoManager.push(
                UndoAction.MetadataChange(
                    assetId = asset.id,
                    stem = asset.stem,
                    previous = asset.culling,
                    updated = updatedMeta,
                ),
            )
        }

        replaceAssetInState(asset.copy(culling = updatedMeta))

        viewModelScope.launch {
            val savedXmpRef = storage.writeXmpMetadata(
                asset = asset,
                updated = updatedMeta,
                treeUri = currentTreeUri,
                posixDir = currentPosixDir,
            )
            if (savedXmpRef != null) {
                val latest = _uiState.value.allAssets.firstOrNull { it.id == asset.id }
                if (latest != null && latest.xmpRef != savedXmpRef) {
                    replaceAssetInState(latest.copy(xmpRef = savedXmpRef))
                }
            }
        }
    }

    private fun replaceAssetInState(updatedAsset: PhotoAsset) {
        _uiState.update { state ->
            val newAll = state.allAssets.map { if (it.id == updatedAsset.id) updatedAsset else it }
            val newFiltered = newAll.filter { it.matches(state.filterMode) }
            val newIndex = if (newFiltered.isEmpty()) {
                0
            } else {
                val keepIdx = newFiltered.indexOfFirst { it.id == updatedAsset.id }
                if (keepIdx >= 0) keepIdx else state.currentIndex.coerceIn(0, newFiltered.lastIndex)
            }
            state.copy(
                allAssets = newAll,
                filteredAssets = newFiltered,
                currentIndex = newIndex,
                canUndo = undoManager.canUndo,
            )
        }
    }

    fun setSortOrder(order: SortOrder) {
        if (_uiState.value.sortOrder == order) return
        _uiState.update { state ->
            val currentId = state.currentAsset?.id
            val sortedAll = when (order) {
                SortOrder.NATURAL_NAME -> state.allAssets.sortedWith { a, b ->
                    FolderScanner.naturalCompare(a.stem, b.stem)
                }
                SortOrder.MODIFIED_TIME -> state.allAssets.sortedWith { a, b ->
                    val cmp = a.modifiedTsSeconds.compareTo(b.modifiedTsSeconds)
                    if (cmp != 0) cmp else FolderScanner.naturalCompare(a.stem, b.stem)
                }
            }
            val filtered = sortedAll.filter { it.matches(state.filterMode) }
            val newIndex = currentId?.let { id -> filtered.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
            state.copy(
                sortOrder = order,
                allAssets = sortedAll,
                filteredAssets = filtered,
                currentIndex = newIndex,
            )
        }
    }

    fun setFilterMode(mode: FilterMode) {
        if (_uiState.value.filterMode == mode) return
        val currentId = _uiState.value.currentAsset?.id
        val newFiltered = _uiState.value.allAssets.filter { it.matches(mode) }
        val newIndex = currentId?.let { id -> newFiltered.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
        _uiState.update {
            it.copy(
                filterMode = mode,
                filteredAssets = newFiltered,
                currentIndex = newIndex,
            )
        }
        cacheManager.selectPhoto(newFiltered, newIndex)
    }

    fun updateZoomState(scale: Float, fitScale: Float, isFitMode: Boolean) {
        _uiState.update {
            it.copy(
                zoomScale = scale,
                fitScale = fitScale,
                isFitMode = isFitMode,
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        fullscreenHideJob?.cancel()
        topBarHideJob?.cancel()
        cacheManager.dispose()
    }

    private companion object {
        private const val FULLSCREEN_OVERLAY_HIDE_MS = 2_000L
        private const val FULLSCREEN_TOPBAR_HIDE_MS = 5_000L
    }
}
