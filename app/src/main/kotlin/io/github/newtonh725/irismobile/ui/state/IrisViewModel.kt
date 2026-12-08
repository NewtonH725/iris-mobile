package io.github.newtonh725.irismobile.ui.state

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.newtonh725.irismobile.BuildConfig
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
import io.github.newtonh725.irismobile.storage.AndroidCullingExecutor
import io.github.newtonh725.irismobile.storage.AndroidPhotoStorage
import io.github.newtonh725.irismobile.storage.ConfigRepository
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.storage.OpenedLocation
import io.github.newtonh725.irismobile.updater.ApkInstaller
import io.github.newtonh725.irismobile.updater.GitHubUpdater
import io.github.newtonh725.irismobile.updater.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class IrisViewModel(application: Application) : AndroidViewModel(application) {
    private val configRepo = ConfigRepository(application)
    private val storage = AndroidPhotoStorage(application, configRepo)
    private val cullingExecutor = AndroidCullingExecutor(application, storage)
    private val decoder = AndroidImageDecoder(application, storage)
    private val cacheManager = ImageCacheManager(decoder)
    private val undoManager = UndoManager(maxSize = 30)
    private val removedAssetsCache = HashMap<Long, PhotoAsset>()

    private var currentTreeUri: Uri? = null
    private var currentPosixDir: File? = null
    private var fullscreenHideJob: Job? = null
    private var topBarHideJob: Job? = null
    private var snackbarDismissJob: Job? = null
    private var startupUpdateCheckDone = false
    private var pendingInstallApkFile: File? = null

    private val _installApkEvents = MutableSharedFlow<File>(extraBufferCapacity = 1)
    val installApkEvents: SharedFlow<File> = _installApkEvents.asSharedFlow()

    private val _uiState = MutableStateFlow(
        IrisUiState(hasAllFilesAccess = storage.isAllFilesAccessGranted()),
    )
    val uiState: StateFlow<IrisUiState> = _uiState.asStateFlow()

    init {
        GitHubUpdater.cleanupResidualUpdates(application.cacheDir)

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
            configRepo.configFlow
                .catch { emit(IrisConfig()) }
                .collect { cfg ->
                    val targetLabel = if (cfg.selectedTargetUri.isNullOrBlank()) {
                        "Selezionate (cartella corrente)"
                    } else {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                storage.resolveTreeDisplayName(Uri.parse(cfg.selectedTargetUri))
                            }.getOrDefault("Selezionate")
                        }
                    }
                _uiState.update {
                    it.copy(
                        showExifPanel = cfg.exifPanelOpen,
                        filmstripOpen = cfg.filmstripOpen,
                        gridThumbSizeDp = cfg.gridThumbSizeDp,
                        checkUpdatesOnStartup = cfg.checkUpdatesOnStartup,
                        selectedTargetUri = cfg.selectedTargetUri,
                        selectedTargetDisplay = targetLabel,
                        autoHideTopBarFullscreen = cfg.autoHideTopBarFullscreen,
                        showThumbCullingRail = cfg.showThumbCullingRail,
                        lastOpenedFolderUri = cfg.lastOpenedFolderUri,
                    )
                }
                if (!startupUpdateCheckDone) {
                    startupUpdateCheckDone = true
                    if (cfg.checkUpdatesOnStartup) {
                        checkForUpdates(manual = false)
                    }
                }
            }
        }
    }

    fun refreshAllFilesAccess() {
        _uiState.update { it.copy(hasAllFilesAccess = storage.isAllFilesAccessGranted()) }
        resumePendingApkInstallIfAllowed()
    }

    // --- GitHub Auto-Updater ---

    fun checkForUpdates(manual: Boolean) {
        viewModelScope.launch {
            when (val res = GitHubUpdater.checkForUpdates(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update { it.copy(availableUpdate = res.release) }
                }
                is UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        showSnackbar("Iris Mobile è aggiornato (v${res.currentVersion})")
                    }
                }
                is UpdateCheckResult.Error -> {
                    if (manual) {
                        showSnackbar(res.message)
                    }
                }
            }
        }
    }

    fun dismissAvailableUpdate() {
        _uiState.update { it.copy(availableUpdate = null) }
    }

    fun dismissUnknownSourcesDialog() {
        pendingInstallApkFile = null
        _uiState.update { it.copy(needsInstallPackagesPermission = false) }
    }

    fun startUpdateDownloadAndInstall() {
        val release = _uiState.value.availableUpdate ?: return
        _uiState.update {
            it.copy(
                availableUpdate = null,
                isDownloadingUpdate = true,
                updateDownloadProgress = 0f,
                updateDownloadingVersion = release.versionName,
            )
        }

        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = GitHubUpdater.downloadAndVerifyApk(
                release = release,
                currentVersion = BuildConfig.VERSION_NAME,
                cacheDir = app.cacheDir,
                onProgress = { progress ->
                    _uiState.update { it.copy(updateDownloadProgress = progress) }
                },
            )
            _uiState.update { it.copy(isDownloadingUpdate = false) }

            result.fold(
                onSuccess = { apkFile ->
                    pendingInstallApkFile = apkFile
                    if (ApkInstaller.canInstallPackages(app)) {
                        pendingInstallApkFile = null
                        _installApkEvents.tryEmit(apkFile)
                    } else {
                        _uiState.update { it.copy(needsInstallPackagesPermission = true) }
                    }
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Errore durante il download dell'aggiornamento")
                },
            )
        }
    }

    private fun resumePendingApkInstallIfAllowed() {
        val apk = pendingInstallApkFile ?: return
        val app = getApplication<Application>()
        if (ApkInstaller.canInstallPackages(app)) {
            pendingInstallApkFile = null
            _uiState.update { it.copy(needsInstallPackagesPermission = false) }
            if (apk.exists()) {
                _installApkEvents.tryEmit(apk)
            }
        }
    }

    fun openFolderTree(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, snackbarNotice = null) }
            try {
                val result = storage.openTree(uri, sortOrder = _uiState.value.sortOrder)
                handleLocationResult(result)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update { it.copy(isScanning = false) }
                showSnackbar(err.message ?: "Errore durante l'apertura della cartella")
            }
        }
    }

    fun reopenLastFolder() {
        val lastUri = _uiState.value.lastOpenedFolderUri ?: return
        openFolderTree(Uri.parse(lastUri))
    }

    fun openSingleFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, snackbarNotice = null) }
            try {
                val result = storage.openSingleFile(uri, sortOrder = _uiState.value.sortOrder)
                handleLocationResult(result)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _uiState.update { it.copy(isScanning = false) }
                showSnackbar(err.message ?: "Errore durante l'apertura del file")
            }
        }
    }

    private fun handleLocationResult(result: Result<OpenedLocation>) {
        result.fold(
            onSuccess = { location ->
                currentTreeUri = location.treeUri
                currentPosixDir = location.posixDir
                undoManager.clear()
                removedAssetsCache.clear()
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
                        filterCounts = FilterCounts.from(location.assets),
                        currentIndex = targetIndex,
                        viewMode = ViewMode.SINGLE,
                        enteredSingleFromGrid = false,
                        folderTitle = location.folderTitle,
                        storageBackendLabel = location.backendLabel,
                        hasAllFilesAccess = storage.isAllFilesAccessGranted(),
                        isScanning = false,
                        canUndo = false,
                    )
                }
                if (location.assets.isEmpty()) {
                    showSnackbar("Nessun file RAW o immagine trovato in ${location.folderTitle}")
                }
                cacheManager.selectPhoto(filtered, targetIndex)
            },
            onFailure = { err ->
                _uiState.update { it.copy(isScanning = false) }
                showSnackbar(err.message ?: "Errore durante l'apertura")
            },
        )
    }

    // --- Navigation & View Mode ---

    fun selectIndex(index: Int) {
        val list = _uiState.value.filteredAssets
        if (list.isEmpty()) return
        val clamped = index.coerceIn(0, list.lastIndex)
        if (clamped == _uiState.value.currentIndex &&
            _uiState.value.currentPhoto?.assetId == list[clamped].id
        ) {
            return
        }
        _uiState.update { it.copy(currentIndex = clamped) }
        if (_uiState.value.viewMode == ViewMode.SINGLE) {
            cacheManager.selectPhoto(list, clamped)
        }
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

    fun firstPhoto() {
        if (_uiState.value.filteredAssets.isNotEmpty()) selectIndex(0)
    }

    fun lastPhoto() {
        val list = _uiState.value.filteredAssets
        if (list.isNotEmpty()) selectIndex(list.lastIndex)
    }

    fun toggleGridView() {
        val state = _uiState.value
        if (state.isEmpty) return
        val nextMode = if (state.viewMode == ViewMode.GRID) ViewMode.SINGLE else ViewMode.GRID
        _uiState.update {
            it.copy(
                viewMode = nextMode,
                enteredSingleFromGrid = if (nextMode == ViewMode.GRID) false else it.enteredSingleFromGrid,
            )
        }
        if (nextMode == ViewMode.SINGLE) {
            cacheManager.selectPhoto(state.filteredAssets, state.currentIndex)
        }
    }

    fun openSingleFromGrid(index: Int) {
        val list = _uiState.value.filteredAssets
        if (list.isEmpty()) return
        val clamped = index.coerceIn(0, list.lastIndex)
        _uiState.update {
            it.copy(
                viewMode = ViewMode.SINGLE,
                enteredSingleFromGrid = true,
                currentIndex = clamped,
            )
        }
        cacheManager.selectPhoto(list, clamped)
    }

    fun handleEscape(): Boolean {
        val state = _uiState.value
        if (state.activeDialog != ActiveDialog.NONE) {
            dismissDialog()
            return true
        }
        if (state.isFullscreen) {
            setFullscreen(false)
            return true
        }
        if (state.viewMode == ViewMode.SINGLE && state.enteredSingleFromGrid) {
            _uiState.update { it.copy(viewMode = ViewMode.GRID, enteredSingleFromGrid = false) }
            return true
        }
        return false
    }

    // --- Thumbnails ---

    fun getCachedThumbnail(assetId: Long, maxEdge: Int): Bitmap? =
        cacheManager.getCachedThumbnail(assetId, maxEdge)

    suspend fun getOrDecodeThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? =
        cacheManager.getOrDecodeThumbnail(asset, maxEdge)

    // --- Toggles & Preferences ---

    fun toggleExifPanel() {
        setShowExifPanel(!_uiState.value.showExifPanel)
    }

    fun setShowExifPanel(show: Boolean) {
        _uiState.update { it.copy(showExifPanel = show) }
        viewModelScope.launch { configRepo.setExifPanelOpen(show) }
        onUserInteraction()
    }

    fun toggleFilmstrip() {
        val next = !_uiState.value.filmstripOpen
        _uiState.update { it.copy(filmstripOpen = next) }
        viewModelScope.launch { configRepo.setFilmstripOpen(next) }
        onUserInteraction()
    }

    fun toggleCullingPill() {
        _uiState.update { it.copy(showCullingPill = !it.showCullingPill) }
    }

    fun setGridThumbSizeDp(sizeDp: Int) {
        val clamped = sizeDp.coerceIn(IrisConfig.MIN_GRID_THUMB_DP, IrisConfig.MAX_GRID_THUMB_DP)
        _uiState.update { it.copy(gridThumbSizeDp = clamped) }
        viewModelScope.launch { configRepo.setGridThumbSizeDp(clamped) }
    }

    fun adjustGridThumbSize(deltaDp: Int) {
        setGridThumbSizeDp(_uiState.value.gridThumbSizeDp + deltaDp)
    }

    fun setAutoHideTopBarFullscreen(enabled: Boolean) {
        _uiState.update { it.copy(autoHideTopBarFullscreen = enabled) }
        viewModelScope.launch {
            configRepo.setAutoHideTopBarFullscreen(enabled)
            if (_uiState.value.isFullscreen && enabled) {
                scheduleFullscreenOverlayAutoHide()
            } else if (!enabled) {
                topBarHideJob?.cancel()
                _uiState.update { it.copy(topBarVisibleInFullscreen = true) }
            }
        }
    }

    fun setShowThumbCullingRail(show: Boolean) {
        _uiState.update { it.copy(showThumbCullingRail = show) }
        viewModelScope.launch { configRepo.setShowThumbCullingRail(show) }
    }

    fun setCheckUpdatesOnStartup(enabled: Boolean) {
        _uiState.update { it.copy(checkUpdatesOnStartup = enabled) }
        viewModelScope.launch { configRepo.setCheckUpdatesOnStartup(enabled) }
    }

    fun setSelectedTargetFolder(uri: Uri) {
        storage.takePersistablePermissionIfPossible(uri, persistPermission = true)
        viewModelScope.launch { configRepo.setSelectedTargetUri(uri.toString()) }
        showSnackbar("Destinazione Selezionate: ${storage.resolveTreeDisplayName(uri)}")
    }

    fun resetSelectedTargetFolder() {
        viewModelScope.launch { configRepo.setSelectedTargetUri(null) }
        showSnackbar("Destinazione Selezionate ripristinata (cartella corrente)")
    }

    // --- Fullscreen ---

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

    // --- Culling & XMP ---

    fun setRating(rating: Int) {
        val asset = _uiState.value.currentAsset ?: return
        val nextRating = if (rating == 0 || asset.culling.rating == rating) 0 else rating.coerceIn(0, 5)
        applyCullingUpdate(asset, asset.culling.copy(rating = nextRating), recordUndo = true)
    }

    fun togglePickFlag(flag: PickFlag) {
        val asset = _uiState.value.currentAsset ?: return
        val nextPick = if (flag == PickFlag.NONE || asset.culling.pick == flag) PickFlag.NONE else flag
        applyCullingUpdate(asset, asset.culling.copy(pick = nextPick), recordUndo = true)
    }

    fun clearPickFlag() {
        val asset = _uiState.value.currentAsset ?: return
        if (asset.culling.pick != PickFlag.NONE) {
            applyCullingUpdate(asset, asset.culling.copy(pick = PickFlag.NONE), recordUndo = true)
        }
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
            val savedXmpRef = cullingExecutor.writeXmpAtomic(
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

    // --- Trash (.iris_trash/) ---

    fun trashCurrentAsset() {
        val asset = _uiState.value.currentAsset ?: return
        removedAssetsCache[asset.id] = asset
        removeAssetsFromLists(setOf(asset.id))

        viewModelScope.launch {
            val result = cullingExecutor.trashAsset(
                asset = asset,
                treeUri = currentTreeUri,
                posixDir = currentPosixDir,
            )
            result.fold(
                onSuccess = { trashAction ->
                    undoManager.push(trashAction)
                    _uiState.update { it.copy(canUndo = undoManager.canUndo) }
                    showSnackbar("Spostata nel cestino (${asset.stem})", showUndoAction = true)
                },
                onFailure = { err ->
                    // Reinsert cleanly if I/O failed
                    removedAssetsCache.remove(asset.id)?.let { restoreAssetIntoLists(it) }
                    showSnackbar(err.message ?: "Impossibile spostare nel cestino")
                },
            )
        }
    }

    fun openEmptyTrashDialog() {
        viewModelScope.launch {
            val stats = cullingExecutor.inspectTrash(currentTreeUri, currentPosixDir)
            _uiState.update {
                it.copy(
                    trashStats = stats,
                    activeDialog = ActiveDialog.EMPTY_TRASH_CONFIRM,
                )
            }
        }
    }

    fun confirmEmptyTrash() {
        dismissDialog()
        viewModelScope.launch {
            val res = cullingExecutor.emptyIrisTrash(currentTreeUri, currentPosixDir)
            res.fold(
                onSuccess = { count ->
                    showSnackbar(
                        if (count == 0) "Cestino .iris_trash già vuoto"
                        else "Eliminati definitivamente $count file da .iris_trash",
                    )
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Errore svuotamento cestino")
                },
            )
        }
    }

    // --- Selezionate/ Single & Batch ---

    fun copyCurrentToSelected() {
        val asset = _uiState.value.currentAsset ?: return
        runSelectedOperation(
            targets = listOf(asset),
            move = false,
            label = "Copiata in Selezionate: ${asset.stem}",
        )
    }

    fun moveCurrentToSelected() {
        val asset = _uiState.value.currentAsset ?: return
        runSelectedOperation(
            targets = listOf(asset),
            move = true,
            label = "Spostata in Selezionate: ${asset.stem}",
        )
    }

    fun batchCopyPicked() {
        val picked = _uiState.value.allAssets.filter { it.culling.pick == PickFlag.PICKED }
        if (picked.isEmpty()) {
            showSnackbar("Nessuna foto marcata Picked")
            return
        }
        runSelectedOperation(picked, move = false, label = "Copia Picked completata")
    }

    fun batchMovePicked() {
        val picked = _uiState.value.allAssets.filter { it.culling.pick == PickFlag.PICKED }
        if (picked.isEmpty()) {
            showSnackbar("Nessuna foto marcata Picked")
            return
        }
        runSelectedOperation(picked, move = true, label = "Spostamento Picked completato")
    }

    fun batchCopyRatingAtLeast3() {
        val rated = _uiState.value.allAssets.filter { it.culling.rating >= 3 }
        if (rated.isEmpty()) {
            showSnackbar("Nessuna foto con valutazione ★ ≥ 3")
            return
        }
        runSelectedOperation(rated, move = false, label = "Copia ★ ≥ 3 completata")
    }

    private fun runSelectedOperation(
        targets: List<PhotoAsset>,
        move: Boolean,
        label: String,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true) }
            val result = cullingExecutor.copyOrMoveAssetsToSelected(
                assetsToProcess = targets,
                move = move,
                selectedTargetUri = _uiState.value.selectedTargetUri,
                treeUri = currentTreeUri,
                posixDir = currentPosixDir,
            )
            _uiState.update { it.copy(isBatchRunning = false) }
            result.fold(
                onSuccess = { op ->
                    for (act in op.undoActions) {
                        if (act is UndoAction.MovedToSelected) {
                            targets.firstOrNull { it.id == act.assetId }?.let {
                                removedAssetsCache[it.id] = it
                            }
                        }
                        undoManager.push(act)
                    }
                    if (op.movedAssetIds.isNotEmpty()) {
                        removeAssetsFromLists(op.movedAssetIds)
                    }
                    _uiState.update { it.copy(canUndo = undoManager.canUndo) }
                    val msg = buildString {
                        append(label)
                        if (targets.size > 1) {
                            append(" (${op.processedAssets} elaborati")
                            if (op.skippedIdentical > 0) append(", ${op.skippedIdentical} identici saltati")
                            append(")")
                        } else if (op.skippedIdentical > 0 && op.processedAssets == 0) {
                            append(" (già presente con stessa dimensione)")
                        }
                    }
                    showSnackbar(msg, showUndoAction = op.undoActions.isNotEmpty())
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Errore operazione Selezionate/")
                },
            )
        }
    }

    // --- Undo (30 levels) ---

    fun undo() {
        val action = undoManager.pop() ?: return
        _uiState.update { it.copy(canUndo = undoManager.canUndo) }

        when (action) {
            is UndoAction.MetadataChange -> {
                val target = _uiState.value.allAssets.firstOrNull { it.id == action.assetId }
                    ?: removedAssetsCache[action.assetId]
                if (target != null) {
                    applyCullingUpdate(target, action.previous, recordUndo = false)
                    showSnackbar("Annullata modifica su ${action.stem}")
                }
            }
            is UndoAction.Trashed,
            is UndoAction.MovedToSelected -> {
                viewModelScope.launch {
                    val res = cullingExecutor.undoFileOperation(action, currentTreeUri, currentPosixDir)
                    res.fold(
                        onSuccess = {
                            val restored = removedAssetsCache.remove(action.assetId)
                            if (restored != null) {
                                restoreAssetIntoLists(restored)
                            }
                            showSnackbar("Ripristinata ${action.stem}")
                        },
                        onFailure = { err ->
                            showSnackbar(err.message ?: "Impossibile annullare lo spostamento")
                        },
                    )
                }
            }
            is UndoAction.CopiedToSelected -> {
                viewModelScope.launch {
                    val res = cullingExecutor.undoFileOperation(action, currentTreeUri, currentPosixDir)
                    res.fold(
                        onSuccess = { showSnackbar("Rimossa copia Selezionate: ${action.stem}") },
                        onFailure = { err -> showSnackbar(err.message ?: "Errore annullamento copia") },
                    )
                }
            }
        }
    }

    // --- Share RAW ---

    fun buildShareRawIntent(): Intent? {
        val asset = _uiState.value.currentAsset ?: return null
        return cullingExecutor.buildShareRawIntent(asset)
    }

    // --- Sort & Filter ---

    fun setSortOrder(order: SortOrder) {
        if (_uiState.value.sortOrder == order) return
        _uiState.update { state ->
            val currentId = state.selectedAssetId
            val sortedAll = sortList(state.allAssets, order)
            val filtered = sortedAll.filter { it.matches(state.filterMode) }
            val newIndex = currentId?.let { id -> filtered.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
            state.copy(
                sortOrder = order,
                allAssets = sortedAll,
                filteredAssets = filtered,
                currentIndex = newIndex,
            )
        }
        val currentState = _uiState.value
        if (currentState.viewMode == ViewMode.SINGLE) {
            cacheManager.selectPhoto(currentState.filteredAssets, currentState.currentIndex)
        }
    }

    fun setFilterMode(mode: FilterMode) {
        if (_uiState.value.filterMode == mode) return
        val currentId = _uiState.value.selectedAssetId
        val newFiltered = _uiState.value.allAssets.filter { it.matches(mode) }
        val newIndex = currentId?.let { id -> newFiltered.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
        _uiState.update {
            it.copy(
                filterMode = mode,
                filteredAssets = newFiltered,
                currentIndex = newIndex,
            )
        }
        if (_uiState.value.viewMode == ViewMode.SINGLE) {
            cacheManager.selectPhoto(newFiltered, newIndex)
        }
    }

    // --- Dialogs, Zoom, Snackbar ---

    fun openDialog(dialog: ActiveDialog) {
        _uiState.update { it.copy(activeDialog = dialog) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.NONE) }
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

    fun dismissSnackbar() {
        snackbarDismissJob?.cancel()
        _uiState.update { it.copy(snackbarNotice = null) }
    }

    fun showSnackbar(message: String, showUndoAction: Boolean = false) {
        snackbarDismissJob?.cancel()
        _uiState.update { it.copy(snackbarNotice = SnackbarNotice(message, showUndoAction)) }
        snackbarDismissJob = viewModelScope.launch {
            delay(SNACKBAR_DURATION_MS)
            _uiState.update { it.copy(snackbarNotice = null) }
        }
    }

    private fun replaceAssetInState(updatedAsset: PhotoAsset) {
        var newFilteredList: List<PhotoAsset> = emptyList()
        var newSelectedIndex = 0
        _uiState.update { state ->
            val prevId = state.selectedAssetId
            val newAll = state.allAssets.map { if (it.id == updatedAsset.id) updatedAsset else it }
            val newFiltered = newAll.filter { it.matches(state.filterMode) }
            val keepIdx = prevId?.let { id -> newFiltered.indexOfFirst { it.id == id } } ?: -1
            val idx = if (newFiltered.isEmpty()) {
                0
            } else if (keepIdx >= 0) {
                keepIdx
            } else {
                state.currentIndex.coerceIn(0, newFiltered.lastIndex)
            }
            newFilteredList = newFiltered
            newSelectedIndex = idx
            state.copy(
                allAssets = newAll,
                filteredAssets = newFiltered,
                filterCounts = FilterCounts.from(newAll),
                currentIndex = idx,
                canUndo = undoManager.canUndo,
            )
        }
        if (_uiState.value.viewMode == ViewMode.SINGLE &&
            _uiState.value.currentPhoto?.assetId != newFilteredList.getOrNull(newSelectedIndex)?.id
        ) {
            cacheManager.selectPhoto(newFilteredList, newSelectedIndex)
        }
    }

    private fun removeAssetsFromLists(assetIds: Set<Long>) {
        var nextFiltered: List<PhotoAsset> = emptyList()
        var nextIdx = 0
        _uiState.update { state ->
            val newAll = state.allAssets.filterNot { it.id in assetIds }
            val newFiltered = newAll.filter { it.matches(state.filterMode) }
            val idx = if (newFiltered.isEmpty()) 0 else state.currentIndex.coerceIn(0, newFiltered.lastIndex)
            nextFiltered = newFiltered
            nextIdx = idx
            state.copy(
                allAssets = newAll,
                filteredAssets = newFiltered,
                filterCounts = FilterCounts.from(newAll),
                currentIndex = idx,
                canUndo = undoManager.canUndo,
            )
        }
        if (_uiState.value.viewMode == ViewMode.SINGLE) {
            cacheManager.selectPhoto(nextFiltered, nextIdx)
        }
    }

    private fun restoreAssetIntoLists(asset: PhotoAsset) {
        var nextFiltered: List<PhotoAsset> = emptyList()
        var nextIdx = 0
        _uiState.update { state ->
            val merged = (state.allAssets.filterNot { it.id == asset.id } + asset)
            val sortedAll = sortList(merged, state.sortOrder)
            val newFiltered = sortedAll.filter { it.matches(state.filterMode) }
            val idx = newFiltered.indexOfFirst { it.id == asset.id }.takeIf { it >= 0 }
                ?: state.currentIndex.coerceIn(0, (newFiltered.size - 1).coerceAtLeast(0))
            nextFiltered = newFiltered
            nextIdx = idx
            state.copy(
                allAssets = sortedAll,
                filteredAssets = newFiltered,
                filterCounts = FilterCounts.from(sortedAll),
                currentIndex = idx,
                canUndo = undoManager.canUndo,
            )
        }
        if (_uiState.value.viewMode == ViewMode.SINGLE) {
            cacheManager.selectPhoto(nextFiltered, nextIdx)
        }
    }

    private fun sortList(list: List<PhotoAsset>, order: SortOrder): List<PhotoAsset> = when (order) {
        SortOrder.NATURAL_NAME -> list.sortedWith { a, b ->
            FolderScanner.naturalCompare(a.stem, b.stem)
        }
        SortOrder.MODIFIED_TIME -> list.sortedWith { a, b ->
            val cmp = a.modifiedTsSeconds.compareTo(b.modifiedTsSeconds)
            if (cmp != 0) cmp else FolderScanner.naturalCompare(a.stem, b.stem)
        }
    }

    override fun onCleared() {
        super.onCleared()
        fullscreenHideJob?.cancel()
        topBarHideJob?.cancel()
        snackbarDismissJob?.cancel()
        cacheManager.dispose()
    }

    private companion object {
        private const val FULLSCREEN_OVERLAY_HIDE_MS = 2_000L
        private const val FULLSCREEN_TOPBAR_HIDE_MS = 5_000L
        private const val SNACKBAR_DURATION_MS = 5_000L
    }
}
