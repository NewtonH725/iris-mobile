package io.github.newtonh725.irismobile.ui.state

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.newtonh725.irismobile.BuildConfig
import io.github.newtonh725.irismobile.core.culling.TargetAssetStatus
import io.github.newtonh725.irismobile.core.culling.TargetBackupMatcher
import io.github.newtonh725.irismobile.core.culling.TargetSyncState
import io.github.newtonh725.irismobile.core.culling.UndoAction
import io.github.newtonh725.irismobile.core.culling.UndoManager
import io.github.newtonh725.irismobile.core.exif.ExifSanitizer
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.core.scanner.FolderScanner
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.decoder.DiskThumbnailCache
import io.github.newtonh725.irismobile.decoder.ImageCacheManager
import io.github.newtonh725.irismobile.storage.AndroidCullingExecutor
import io.github.newtonh725.irismobile.storage.AndroidPhotoStorage
import io.github.newtonh725.irismobile.storage.ConfigRepository
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.storage.OpenedLocation
import io.github.newtonh725.irismobile.storage.TargetSyncQueue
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class IrisViewModel(application: Application) : AndroidViewModel(application) {
    private val configRepo = ConfigRepository(application)
    private val storage = AndroidPhotoStorage(application, configRepo)
    private val cullingExecutor = AndroidCullingExecutor(application, storage)
    private val ioQueue = TargetSyncQueue(cullingExecutor)
    private val decoder = AndroidImageDecoder(application, storage)
    private val diskCache = DiskThumbnailCache(application)
    private val cacheManager = ImageCacheManager(
        decoder = decoder,
        diskCache = diskCache,
        onDiskCacheUpdated = { scheduleDiskCacheSizeRefresh() },
    )
    private val undoManager = UndoManager(maxSize = 30)
    private val removedAssetsCache = HashMap<Long, PhotoAsset>()
    private val userModifiedAssetIds = HashSet<Long>()

    private var currentTreeUri: Uri? = null
    private var currentPosixDir: File? = null
    private var fullscreenHideJob: Job? = null
    private var topBarHideJob: Job? = null
    private var snackbarDismissJob: Job? = null
    private var gestureFeedbackJob: Job? = null
    private var gestureFeedbackSeq: Long = 0L
    private var targetScanJob: Job? = null
    private var xmpHydrationJob: Job? = null
    private var diskCacheSizeJob: Job? = null
    private var pendingDirectCopyAssetId: Long? = null
    private var pendingDirectCopyShouldAutoAdvance: Boolean = false
    private var startupUpdateCheckDone = false
    private var pendingInstallApkFile: File? = null

    private val _installApkEvents = MutableSharedFlow<File>(extraBufferCapacity = 1)
    val installApkEvents: SharedFlow<File> = _installApkEvents.asSharedFlow()

    private val _requestTargetFolderPickerEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requestTargetFolderPickerEvents: SharedFlow<Unit> = _requestTargetFolderPickerEvents.asSharedFlow()

    private val _uiState = MutableStateFlow(
        IrisUiState(hasAllFilesAccess = storage.isAllFilesAccessGranted()),
    )
    val uiState: StateFlow<IrisUiState> = _uiState.asStateFlow()

    init {
        GitHubUpdater.cleanupResidualUpdates(application.cacheDir)
        refreshDiskCacheSize()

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
            cacheManager.decodeErrors.collect { errMsg ->
                showSnackbar(errMsg)
            }
        }
        viewModelScope.launch {
            ioQueue.pendingCopyCount.collect { count ->
                _uiState.update { it.copy(targetQueuePendingCount = count) }
            }
        }
        viewModelScope.launch {
            configRepo.configFlow
                .catch { emit(IrisConfig()) }
                .collect { cfg ->
                    val targetLabel = when (cfg.selectedTargetUri) {
                        null -> "Scegli Target…"
                        IrisConfig.LOCAL_SELEZIONATE_SENTINEL -> "Selezionate (cartella corrente)"
                        else -> withContext(Dispatchers.IO) {
                            runCatching {
                                storage.resolveTreeDisplayName(Uri.parse(cfg.selectedTargetUri))
                            }.getOrDefault("Target")
                        }
                    }
                    _uiState.update {
                        it.copy(
                            showExifPanel = cfg.exifPanelOpen,
                            filmstripOpen = cfg.filmstripOpen,
                            gridThumbSizeDp = cfg.gridThumbSizeDp,
                            phoneGridColumns = cfg.phoneGridColumns,
                            checkUpdatesOnStartup = cfg.checkUpdatesOnStartup,
                            selectedTargetUri = cfg.selectedTargetUri,
                            selectedTargetDisplay = targetLabel,
                            autoHideTopBarFullscreen = cfg.autoHideTopBarFullscreen,
                            lastOpenedFolderUri = cfg.lastOpenedFolderUri,
                            copyIncludeJpg = cfg.copyIncludeJpg,
                            autoAdvanceOnPick = cfg.autoAdvanceOnPick,
                            quickCullMode = cfg.quickCullMode,
                        )
                    }
                    cacheManager.setExtendedMetadataEnabled(
                        enabled = cfg.exifPanelOpen && !cfg.quickCullMode,
                        currentAsset = _uiState.value.currentAsset,
                    )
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
                updateStatusText = "Connessione al rilascio GitHub…",
            )
        }

        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = GitHubUpdater.downloadAndVerifyApk(
                release = release,
                currentVersion = BuildConfig.VERSION_NAME,
                cacheDir = app.cacheDir,
                onProgress = { progress ->
                    val status = when {
                        progress < 0f -> "Download in corso…"
                        progress >= 0.99f -> "Verifica checksum SHA-256…"
                        else -> "Download in corso… ${(progress * 100).toInt()}%"
                    }
                    _uiState.update {
                        it.copy(
                            updateDownloadProgress = progress,
                            updateStatusText = status,
                        )
                    }
                },
            )
            _uiState.update { it.copy(isDownloadingUpdate = false) }

            result.fold(
                onSuccess = { apkFile ->
                    val sigCheck = withContext(Dispatchers.IO) {
                        ApkInstaller.verifyApkPackageAndSignature(app, apkFile)
                    }
                    if (sigCheck.isFailure) {
                        withContext(Dispatchers.IO) { runCatching { apkFile.delete() } }
                        showSnackbar(
                            sigCheck.exceptionOrNull()?.message
                                ?: "Verifica firma APK fallita: aggiornamento annullato",
                        )
                        return@fold
                    }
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
                val result = storage.openTree(
                    treeUri = uri,
                    sortOrder = _uiState.value.sortOrder,
                    selectedTargetUri = _uiState.value.selectedTargetUri,
                )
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
                ioQueue.clearAllPending()
                xmpHydrationJob?.cancel()
                targetScanJob?.cancel()
                pendingDirectCopyAssetId = null
                userModifiedAssetIds.clear()
                undoManager.clear()
                removedAssetsCache.clear()
                cacheManager.clear()

                val filter = _uiState.value.filterMode
                val filtered = if (filter == FilterMode.ALL) {
                    location.assets
                } else {
                    location.assets.filter { it.matches(filter) }
                }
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
                        targetSyncByAssetId = emptyMap(),
                        pendingRemovalAsset = null,
                        pendingRemovalRefs = emptyList(),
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
                    showSnackbar("Nessun file RAW o immagine trovato in ${location.folderTitle} o nelle sottocartelle")
                }
                cacheManager.selectPhoto(filtered, targetIndex)

                if (location.needsBackgroundXmpHydration) {
                    hydrateXmpInBackground(location.assets)
                }
                refreshTargetBackupStatuses()
            },
            onFailure = { err ->
                _uiState.update { it.copy(isScanning = false) }
                showSnackbar(err.message ?: "Errore durante l'apertura")
            },
        )
    }

    private fun hydrateXmpInBackground(initialAssets: List<PhotoAsset>) {
        xmpHydrationJob?.cancel()
        val withXmp = initialAssets.filter { it.xmpRef != null }
        if (withXmp.isEmpty()) return

        xmpHydrationJob = viewModelScope.launch {
            for (batch in withXmp.chunked(XMP_HYDRATION_BATCH_SIZE)) {
                if (!isActive) break
                val loadedMap = storage.readXmpBatch(batch)
                if (!isActive || loadedMap.isEmpty()) continue
                _uiState.update { state ->
                    val updatedAll = state.allAssets.map { asset ->
                        if (asset.id in userModifiedAssetIds) {
                            asset
                        } else {
                            val meta = loadedMap[asset.id]
                            if (meta != null && meta != asset.culling) asset.copy(culling = meta) else asset
                        }
                    }
                    val updatedFiltered = if (state.filterMode == FilterMode.ALL) {
                        updatedAll
                    } else {
                        updatedAll.filter { it.matches(state.filterMode) }
                    }
                    val prevId = state.selectedAssetId
                    val nextIdx = prevId?.let { id -> updatedFiltered.indexOfFirst { it.id == id } }
                        ?.takeIf { it >= 0 }
                        ?: state.currentIndex.coerceIn(0, (updatedFiltered.size - 1).coerceAtLeast(0))
                    state.copy(
                        allAssets = updatedAll,
                        filteredAssets = updatedFiltered,
                        filterCounts = FilterCounts.from(updatedAll),
                        currentIndex = nextIdx,
                    )
                }
            }
        }
    }

    private fun refreshTargetBackupStatuses(overrideTargetUri: String? = _uiState.value.selectedTargetUri) {
        targetScanJob?.cancel()
        val assets = _uiState.value.allAssets
        if (assets.isEmpty() || overrideTargetUri.isNullOrBlank()) {
            _uiState.update { state ->
                val pendingOnly = state.targetSyncByAssetId.filterValues { it.isPending }
                state.copy(targetSyncByAssetId = pendingOnly)
            }
            return
        }

        targetScanJob = viewModelScope.launch {
            val entries = cullingExecutor.listTargetEntries(
                selectedTargetUri = overrideTargetUri,
                treeUri = currentTreeUri,
                posixDir = currentPosixDir,
            )
            val matched = TargetBackupMatcher.matchAssetsAgainstTarget(assets, entries)
            _uiState.update { state ->
                val merged = HashMap<Long, TargetAssetStatus>(matched.size + 4)
                merged.putAll(matched)
                for ((id, status) in state.targetSyncByAssetId) {
                    if (status.isPending) {
                        merged[id] = status
                    }
                }
                state.copy(targetSyncByAssetId = merged)
            }
        }
    }

    // --- Navigation & View Mode ---

    fun selectIndex(index: Int, deferExtendedMetadata: Boolean = false) {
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
            cacheManager.selectPhoto(list, clamped, deferExtendedMetadata = deferExtendedMetadata)
        }
        onUserInteraction()
    }

    fun onPagerPageChanged(index: Int) {
        selectIndex(index, deferExtendedMetadata = true)
    }

    fun onPagerPageSettled(index: Int) {
        val asset = _uiState.value.filteredAssets.getOrNull(index) ?: return
        cacheManager.hydrateExtendedMetadataIfNeeded(asset)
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
        onUserInteraction()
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
        onUserInteraction()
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

    // --- Thumbnails & Pager Previews ---

    fun getCachedFullPhoto(assetId: Long): io.github.newtonh725.irismobile.decoder.DecodedPhoto? =
        cacheManager.getCachedFull(assetId)

    suspend fun getOrDecodeFullPreview(asset: PhotoAsset): io.github.newtonh725.irismobile.decoder.DecodedPhoto? =
        cacheManager.getOrDecodeFullPreview(asset)

    fun getCachedThumbnail(assetId: Long, maxEdge: Int): Bitmap? =
        cacheManager.getCachedThumbnail(assetId, maxEdge)

    suspend fun getDiskCachedThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? =
        cacheManager.getDiskCachedThumbnail(asset, maxEdge)

    suspend fun getOrDecodeThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? =
        cacheManager.getOrDecodeThumbnail(asset, maxEdge)

    fun refreshDiskCacheSize() {
        diskCacheSizeJob?.cancel()
        diskCacheSizeJob = viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { diskCache.totalSizeBytes() }
            _uiState.update { it.copy(diskCacheSizeBytes = bytes) }
        }
    }

    private fun scheduleDiskCacheSizeRefresh() {
        diskCacheSizeJob?.cancel()
        diskCacheSizeJob = viewModelScope.launch {
            delay(500L)
            val bytes = withContext(Dispatchers.IO) { diskCache.totalSizeBytes() }
            _uiState.update { it.copy(diskCacheSizeBytes = bytes) }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                cacheManager.clear()
                diskCache.clearAll()
            }
            _uiState.update {
                it.copy(
                    diskCacheSizeBytes = 0L,
                    cacheGeneration = it.cacheGeneration + 1L,
                )
            }
            val state = _uiState.value
            if (!state.isEmpty && state.viewMode == ViewMode.SINGLE && state.filteredAssets.isNotEmpty()) {
                cacheManager.selectPhoto(state.filteredAssets, state.currentIndex)
            }
            if (result.freedBytes > 0L) {
                val formatted = ExifSanitizer.formatFileSize(result.freedBytes)
                showSnackbar("Cache svuotata ($formatted liberati)")
            } else {
                showSnackbar("Cache già vuota")
            }
        }
    }

    // --- Toggles & Preferences ---

    fun toggleExifPanel() {
        setShowExifPanel(!_uiState.value.showExifPanel)
    }

    fun setShowExifPanel(show: Boolean) {
        _uiState.update { it.copy(showExifPanel = show) }
        cacheManager.setExtendedMetadataEnabled(
            enabled = show && !_uiState.value.quickCullMode,
            currentAsset = _uiState.value.currentAsset,
        )
        viewModelScope.launch { configRepo.setExifPanelOpen(show) }
        onUserInteraction()
    }

    fun toggleFilmstrip() {
        setFilmstripOpen(!_uiState.value.filmstripOpen)
    }

    fun setFilmstripOpen(open: Boolean) {
        if (_uiState.value.filmstripOpen == open) return
        _uiState.update { it.copy(filmstripOpen = open) }
        viewModelScope.launch { configRepo.setFilmstripOpen(open) }
        onUserInteraction()
    }

    fun toggleCullingPill() {
        _uiState.update { it.copy(showCullingPill = !it.showCullingPill) }
        onUserInteraction()
    }

    fun setGridThumbSizeDp(sizeDp: Int) {
        val clamped = sizeDp.coerceIn(IrisConfig.MIN_GRID_THUMB_DP, IrisConfig.MAX_GRID_THUMB_DP)
        _uiState.update { it.copy(gridThumbSizeDp = clamped) }
        viewModelScope.launch { configRepo.setGridThumbSizeDp(clamped) }
    }

    fun adjustGridThumbSize(deltaDp: Int) {
        setGridThumbSizeDp(_uiState.value.gridThumbSizeDp + deltaDp)
    }

    fun setPhoneGridColumns(columns: Int) {
        val clamped = columns.coerceIn(IrisConfig.MIN_PHONE_GRID_COLUMNS, IrisConfig.MAX_PHONE_GRID_COLUMNS)
        _uiState.update { it.copy(phoneGridColumns = clamped) }
        viewModelScope.launch { configRepo.setPhoneGridColumns(clamped) }
    }

    fun adjustPhoneGridColumns(delta: Int) {
        setPhoneGridColumns(_uiState.value.phoneGridColumns + delta)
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

    fun setCheckUpdatesOnStartup(enabled: Boolean) {
        _uiState.update { it.copy(checkUpdatesOnStartup = enabled) }
        viewModelScope.launch { configRepo.setCheckUpdatesOnStartup(enabled) }
    }

    fun setSelectedTargetFolder(uri: Uri) {
        storage.takePersistablePermissionIfPossible(uri, persistPermission = true)
        val uriString = uri.toString()
        pruneSafGrants(targetUriOverride = uriString)
        val displayName = storage.resolveTreeDisplayName(uri)
        _uiState.update {
            it.copy(
                selectedTargetUri = uriString,
                selectedTargetDisplay = displayName,
            )
        }
        viewModelScope.launch { configRepo.setSelectedTargetUri(uriString) }
        refreshTargetBackupStatuses(overrideTargetUri = uriString)

        val pendingId = pendingDirectCopyAssetId
        val shouldAdvance = pendingDirectCopyShouldAutoAdvance
        pendingDirectCopyAssetId = null
        pendingDirectCopyShouldAutoAdvance = false
        if (pendingId != null) {
            val asset = _uiState.value.allAssets.firstOrNull { it.id == pendingId }
            if (asset != null) {
                enqueueDirectCopyToTarget(
                    asset = asset,
                    targetUriOverride = uriString,
                    previousMeta = asset.culling.copy(pick = PickFlag.NONE),
                    updatedMeta = asset.culling,
                    recordCombinedUndo = true,
                )
                if (shouldAdvance && _uiState.value.viewMode == ViewMode.SINGLE &&
                    _uiState.value.currentAsset?.id == asset.id
                ) {
                    nextPhoto()
                }
            }
        } else {
            showSnackbar("Cartella Target: $displayName")
        }
    }

    fun useLocalSelectedFolder() {
        val sentinel = IrisConfig.LOCAL_SELEZIONATE_SENTINEL
        pruneSafGrants(targetUriOverride = sentinel)
        _uiState.update {
            it.copy(
                selectedTargetUri = sentinel,
                selectedTargetDisplay = "Selezionate (cartella corrente)",
            )
        }
        viewModelScope.launch { configRepo.setSelectedTargetUri(sentinel) }
        refreshTargetBackupStatuses(overrideTargetUri = sentinel)
        showSnackbar("Cartella Target: Selezionate (cartella corrente)")
    }

    fun resetSelectedTargetFolder() {
        pendingDirectCopyAssetId = null
        pendingDirectCopyShouldAutoAdvance = false
        pruneSafGrants(targetUriOverride = null)
        viewModelScope.launch { configRepo.setSelectedTargetUri(null) }
        refreshTargetBackupStatuses(overrideTargetUri = null)
        showSnackbar("Cartella Target azzerata: verrà chiesta alla prossima selezione")
    }

    private fun pruneSafGrants(targetUriOverride: String? = _uiState.value.selectedTargetUri) {
        val keepUris = buildSet {
            currentTreeUri?.takeIf { it.scheme == "content" }?.let(::add)
            _uiState.value.lastOpenedFolderUri
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?.takeIf { it.scheme == "content" }
                ?.let(::add)
            targetUriOverride
                ?.takeIf { it.isNotBlank() && it != IrisConfig.LOCAL_SELEZIONATE_SENTINEL }
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?.takeIf { it.scheme == "content" }
                ?.let(::add)
        }
        storage.prunePersistedUriPermissions(keepUris)
    }

    fun onTargetFolderPickCancelled() {
        if (pendingDirectCopyAssetId != null) {
            pendingDirectCopyAssetId = null
            pendingDirectCopyShouldAutoAdvance = false
            showSnackbar("Seleziona una cartella Target per copiare automaticamente la foto")
        }
    }

    fun toggleCopyIncludeJpg() {
        val next = !_uiState.value.copyIncludeJpg
        _uiState.update { it.copy(copyIncludeJpg = next) }
        viewModelScope.launch { configRepo.setCopyIncludeJpg(next) }
        showSnackbar(if (next) "Copia Target: RAW + JPG + XMP" else "Copia Target: solo RAW + XMP")
    }

    fun toggleAutoAdvanceOnPick() {
        val next = !_uiState.value.autoAdvanceOnPick
        _uiState.update { it.copy(autoAdvanceOnPick = next) }
        viewModelScope.launch { configRepo.setAutoAdvanceOnPick(next) }
        showSnackbar(if (next) "Auto-Advance attivo" else "Auto-Advance disattivato")
    }

    fun toggleQuickCullMode() {
        val next = !_uiState.value.quickCullMode
        _uiState.update { it.copy(quickCullMode = next) }
        cacheManager.setExtendedMetadataEnabled(
            enabled = _uiState.value.showExifPanel && !next,
            currentAsset = _uiState.value.currentAsset,
        )
        viewModelScope.launch { configRepo.setQuickCullMode(next) }
        showSnackbar(if (next) "Modalità Quick Cull attiva" else "Modalità Quick Cull disattivata")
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
        val state = _uiState.value
        if (state.isFullscreen) {
            val anyHidden = !state.overlaysVisible || (state.autoHideTopBarFullscreen && !state.topBarVisibleInFullscreen)
            val nextVisible = if (anyHidden) true else false
            _uiState.update {
                it.copy(
                    overlaysVisible = nextVisible,
                    topBarVisibleInFullscreen = if (it.autoHideTopBarFullscreen) nextVisible else true,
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
        setRatingForAsset(asset.id, rating)
    }

    fun setRatingForAsset(assetId: Long, rating: Int) {
        val asset = _uiState.value.allAssets.firstOrNull { it.id == assetId } ?: return
        val nextRating = if (rating == 0 || asset.culling.rating == rating) 0 else rating.coerceIn(0, 5)
        applyCullingUpdate(asset, asset.culling.copy(rating = nextRating), recordUndo = true)
        onUserInteraction()
    }

    fun togglePickFlag(flag: PickFlag) {
        val asset = _uiState.value.currentAsset ?: return
        togglePickFlagForAsset(asset.id, flag)
    }

    fun triggerVerticalCullGesture(assetId: Long, flag: PickFlag) {
        val asset = _uiState.value.allAssets.firstOrNull { it.id == assetId } ?: return
        val nextPick = if (flag == PickFlag.NONE || asset.culling.pick == flag) PickFlag.NONE else flag
        togglePickFlagForAsset(asset.id, flag)
        val feedback = when (nextPick) {
            PickFlag.PICKED -> GestureFeedback(
                kind = GestureFeedbackKind.PICKED,
                label = "✓ Picked",
                token = ++gestureFeedbackSeq,
            )
            PickFlag.REJECTED -> GestureFeedback(
                kind = GestureFeedbackKind.REJECTED,
                label = "✕ Scartata",
                token = ++gestureFeedbackSeq,
            )
            PickFlag.NONE -> GestureFeedback(
                kind = GestureFeedbackKind.CLEARED,
                label = if (flag == PickFlag.PICKED) "Pick rimosso" else "Scarto rimosso",
                token = ++gestureFeedbackSeq,
            )
        }
        gestureFeedbackJob?.cancel()
        _uiState.update { it.copy(gestureFeedback = feedback) }
        gestureFeedbackJob = viewModelScope.launch {
            delay(GESTURE_FEEDBACK_MS)
            _uiState.update { current ->
                if (current.gestureFeedback?.token == feedback.token) {
                    current.copy(gestureFeedback = null)
                } else {
                    current
                }
            }
        }
    }

    fun togglePickFlagForAsset(assetId: Long, flag: PickFlag) {
        val state = _uiState.value
        val asset = state.allAssets.firstOrNull { it.id == assetId } ?: return
        val nextPick = if (flag == PickFlag.NONE || asset.culling.pick == flag) PickFlag.NONE else flag
        val updatedMeta = asset.culling.copy(pick = nextPick)

        if (flag == PickFlag.PICKED && nextPick == PickFlag.PICKED) {
            val targetStatus = state.targetStatusFor(asset.id)
            val targetUri = state.selectedTargetUri

            if (targetUri.isNullOrBlank()) {
                applyCullingUpdate(asset, updatedMeta, recordUndo = true)
                pendingDirectCopyAssetId = asset.id
                pendingDirectCopyShouldAutoAdvance = state.autoAdvanceOnPick
                _requestTargetFolderPickerEvents.tryEmit(Unit)
                onUserInteraction()
                return
            }

            if (targetStatus.state != TargetSyncState.COPIED && !targetStatus.isPending) {
                val updatedAsset = applyCullingUpdate(asset, updatedMeta, recordUndo = false)
                enqueueDirectCopyToTarget(
                    asset = updatedAsset,
                    targetUriOverride = targetUri,
                    previousMeta = asset.culling,
                    updatedMeta = updatedMeta,
                    recordCombinedUndo = true,
                )
            } else {
                applyCullingUpdate(asset, updatedMeta, recordUndo = true)
            }

            if (state.autoAdvanceOnPick && state.viewMode == ViewMode.SINGLE && state.currentAsset?.id == asset.id) {
                nextPhoto()
            }
            onUserInteraction()
            return
        }

        if (flag == PickFlag.PICKED && nextPick == PickFlag.NONE) {
            val targetStatus = state.targetStatusFor(asset.id)
            if (targetStatus.isPending) {
                ioQueue.cancelPendingOrRunningCopy(asset.id)
                updateTargetStatus(asset.id, null)
            }
            applyCullingUpdate(asset, updatedMeta, recordUndo = true)
            onUserInteraction()
            return
        }

        applyCullingUpdate(asset, updatedMeta, recordUndo = true)
        onUserInteraction()
    }

    fun clearPickFlag() {
        val asset = _uiState.value.currentAsset ?: return
        clearPickFlagForAsset(asset.id)
    }

    fun clearPickFlagForAsset(assetId: Long) {
        val asset = _uiState.value.allAssets.firstOrNull { it.id == assetId } ?: return
        if (asset.culling.pick != PickFlag.NONE) {
            if (_uiState.value.targetStatusFor(asset.id).isPending) {
                ioQueue.cancelPendingOrRunningCopy(asset.id)
                updateTargetStatus(asset.id, null)
            }
            applyCullingUpdate(asset, asset.culling.copy(pick = PickFlag.NONE), recordUndo = true)
        }
        onUserInteraction()
    }

    fun onTargetActionForCurrent() {
        val state = _uiState.value
        val asset = state.currentAsset ?: return
        val status = state.targetStatusFor(asset.id)
        when (status.state) {
            TargetSyncState.COPIED -> requestRemoveTargetCopy(asset.id)
            TargetSyncState.QUEUED,
            TargetSyncState.COPYING -> {
                ioQueue.cancelPendingOrRunningCopy(asset.id)
                updateTargetStatus(asset.id, null)
                showSnackbar("Copia annullata (${asset.stem})")
            }
            TargetSyncState.NOT_COPIED,
            TargetSyncState.ERROR -> {
                val targetUri = state.selectedTargetUri
                val updatedAsset = if (asset.culling.pick != PickFlag.PICKED) {
                    applyCullingUpdate(asset, asset.culling.copy(pick = PickFlag.PICKED), recordUndo = false)
                } else {
                    asset
                }
                if (targetUri.isNullOrBlank()) {
                    pendingDirectCopyAssetId = updatedAsset.id
                    pendingDirectCopyShouldAutoAdvance = false
                    _requestTargetFolderPickerEvents.tryEmit(Unit)
                } else {
                    enqueueDirectCopyToTarget(
                        asset = updatedAsset,
                        targetUriOverride = targetUri,
                        previousMeta = asset.culling,
                        updatedMeta = updatedAsset.culling,
                        recordCombinedUndo = updatedAsset.culling != asset.culling,
                    )
                }
            }
        }
    }

    fun requestRemoveTargetCopy(assetId: Long) {
        val state = _uiState.value
        val asset = state.allAssets.firstOrNull { it.id == assetId } ?: return
        val status = state.targetStatusFor(assetId)
        if (!status.isBackedUp || status.targetRefs.isEmpty()) {
            showSnackbar("Nessuna copia verificata trovata in Target")
            return
        }
        _uiState.update {
            it.copy(
                pendingRemovalAsset = asset,
                pendingRemovalRefs = status.targetRefs,
                activeDialog = ActiveDialog.REMOVE_TARGET_COPY_CONFIRM,
            )
        }
    }

    fun confirmRemoveTargetCopy() {
        val state = _uiState.value
        val asset = state.pendingRemovalAsset ?: run {
            dismissDialog()
            return
        }
        val refs = state.pendingRemovalRefs
        _uiState.update {
            it.copy(
                activeDialog = ActiveDialog.NONE,
                pendingRemovalAsset = null,
                pendingRemovalRefs = emptyList(),
            )
        }
        if (refs.isEmpty()) return

        updateTargetStatus(asset.id, null)
        undoManager.push(
            UndoAction.RemovedFromTarget(
                assetId = asset.id,
                stem = asset.stem,
                removedRefs = refs,
            ),
        )
        _uiState.update { it.copy(canUndo = undoManager.canUndo) }

        ioQueue.enqueueRemoveFromTarget(refs) { res ->
            res.onFailure { err ->
                showSnackbar(err.message ?: "Impossibile rimuovere la copia da Target")
            }
        }
        showSnackbar("Rimossa copia da Target (${asset.stem})", action = SnackbarAction.UNDO)
    }

    fun retryFailedTargetCopies() {
        val state = _uiState.value
        val targetUri = state.selectedTargetUri
        if (targetUri.isNullOrBlank()) {
            _requestTargetFolderPickerEvents.tryEmit(Unit)
            return
        }
        val failedIds = state.targetSyncByAssetId
            .filterValues { it.state == TargetSyncState.ERROR }
            .keys
        if (failedIds.isEmpty()) return
        for (id in failedIds) {
            val asset = state.allAssets.firstOrNull { it.id == id } ?: continue
            enqueueDirectCopyToTarget(
                asset = asset,
                targetUriOverride = targetUri,
                previousMeta = asset.culling,
                updatedMeta = asset.culling,
                recordCombinedUndo = false,
            )
        }
    }

    private fun enqueueDirectCopyToTarget(
        asset: PhotoAsset,
        targetUriOverride: String,
        previousMeta: CullingMetadata,
        updatedMeta: CullingMetadata,
        recordCombinedUndo: Boolean,
    ) {
        updateTargetStatus(asset.id, TargetAssetStatus(state = TargetSyncState.QUEUED))
        ioQueue.enqueueCopy(
            asset = asset,
            includeJpg = _uiState.value.copyIncludeJpg,
            latestMetadata = updatedMeta,
            selectedTargetUri = targetUriOverride,
            treeUri = currentTreeUri,
            posixDir = currentPosixDir,
            onCopyingStarted = { id ->
                updateTargetStatus(id, TargetAssetStatus(state = TargetSyncState.COPYING))
            },
            onSuccess = { id, refs ->
                updateTargetStatus(
                    id,
                    TargetAssetStatus(
                        state = TargetSyncState.COPIED,
                        targetRefs = refs,
                    ),
                )
                if (recordCombinedUndo) {
                    undoManager.push(
                        UndoAction.DirectPickAndCopy(
                            assetId = id,
                            stem = asset.stem,
                            previousMeta = previousMeta,
                            updatedMeta = updatedMeta,
                            copiedRefs = refs,
                        ),
                    )
                    _uiState.update { it.copy(canUndo = undoManager.canUndo) }
                } else {
                    undoManager.push(
                        UndoAction.CopiedToSelected(
                            assetId = id,
                            stem = asset.stem,
                            copiedRefs = refs,
                        ),
                    )
                    _uiState.update { it.copy(canUndo = undoManager.canUndo) }
                }
            },
            onError = { id, msg ->
                updateTargetStatus(
                    id,
                    TargetAssetStatus(
                        state = TargetSyncState.ERROR,
                        errorMessage = msg,
                    ),
                )
                showSnackbar(
                    message = "Errore copia ${asset.stem}: $msg",
                    action = SnackbarAction.RETRY_TARGET_COPIES,
                )
            },
        )
    }

    private fun updateTargetStatus(assetId: Long, status: TargetAssetStatus?) {
        _uiState.update { state ->
            val nextMap = HashMap(state.targetSyncByAssetId)
            if (status == null || status.state == TargetSyncState.NOT_COPIED) {
                nextMap.remove(assetId)
            } else {
                nextMap[assetId] = status
            }
            state.copy(targetSyncByAssetId = nextMap)
        }
    }

    private fun applyCullingUpdate(
        asset: PhotoAsset,
        updatedMeta: CullingMetadata,
        recordUndo: Boolean,
    ): PhotoAsset {
        if (asset.culling == updatedMeta) return asset
        userModifiedAssetIds.add(asset.id)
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

        val updatedAsset = asset.copy(culling = updatedMeta)
        replaceAssetInState(updatedAsset)

        val currentStatus = _uiState.value.targetStatusFor(asset.id)
        val targetRefsForSync = if (currentStatus.isBackedUp) currentStatus.targetRefs else null

        ioQueue.enqueueXmpWrite(
            asset = asset,
            updatedMeta = updatedMeta,
            treeUri = currentTreeUri,
            posixDir = currentPosixDir,
            selectedTargetUri = _uiState.value.selectedTargetUri,
            targetRefsForSync = targetRefsForSync,
            onSourceXmpWritten = { id, savedXmpRef ->
                val latest = _uiState.value.allAssets.firstOrNull { it.id == id }
                if (latest != null && latest.xmpRef != savedXmpRef) {
                    replaceAssetInState(latest.copy(xmpRef = savedXmpRef))
                }
            },
            onTargetXmpSynced = { id, targetXmpRef ->
                val latestStatus = _uiState.value.targetStatusFor(id)
                if (latestStatus.isBackedUp) {
                    val updatedRefs = latestStatus.targetRefs
                        .filterNot { it.name.endsWith(".xmp", ignoreCase = true) } + targetXmpRef
                    updateTargetStatus(id, latestStatus.copy(targetRefs = updatedRefs))
                }
            },
            onSourceXmpFailed = { _, msg ->
                showSnackbar(msg)
            },
        )
        return updatedAsset
    }

    // --- Trash (.iris_trash/) ---

    fun trashCurrentAsset() {
        val asset = _uiState.value.currentAsset ?: return
        trashAssetById(asset.id)
    }

    fun trashAssetById(assetId: Long) {
        val asset = _uiState.value.allAssets.firstOrNull { it.id == assetId } ?: return
        onUserInteraction()
        removedAssetsCache[asset.id] = asset
        if (_uiState.value.targetStatusFor(asset.id).isPending) {
            updateTargetStatus(asset.id, null)
        }
        removeAssetsFromLists(setOf(asset.id))

        ioQueue.enqueueTrash(
            asset = asset,
            treeUri = currentTreeUri,
            posixDir = currentPosixDir,
        ) { result ->
            result.fold(
                onSuccess = { trashAction ->
                    undoManager.push(trashAction)
                    _uiState.update { it.copy(canUndo = undoManager.canUndo) }
                    showSnackbar("Spostata nel cestino (${asset.stem})", action = SnackbarAction.UNDO)
                },
                onFailure = { err ->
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
        copyAssetToSelected(asset.id)
    }

    fun copyAssetToSelected(assetId: Long) {
        val asset = _uiState.value.allAssets.firstOrNull { it.id == assetId } ?: return
        onUserInteraction()
        runSelectedOperation(
            targets = listOf(asset),
            move = false,
            label = "Copiata in Selezionate: ${asset.stem}",
        )
    }

    fun moveCurrentToSelected() {
        val asset = _uiState.value.currentAsset ?: return
        moveAssetToSelected(asset.id)
    }

    fun moveAssetToSelected(assetId: Long) {
        val asset = _uiState.value.allAssets.firstOrNull { it.id == assetId } ?: return
        onUserInteraction()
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
        val showSpinner = targets.size > 1
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isBatchRunning = true) }
            }
            val result = cullingExecutor.copyOrMoveAssetsToSelected(
                assetsToProcess = targets,
                move = move,
                selectedTargetUri = _uiState.value.selectedTargetUri,
                treeUri = currentTreeUri,
                posixDir = currentPosixDir,
            )
            if (showSpinner) {
                _uiState.update { it.copy(isBatchRunning = false) }
            }
            result.fold(
                onSuccess = { op ->
                    for (act in op.undoActions) {
                        when (act) {
                            is UndoAction.MovedToSelected -> {
                                targets.firstOrNull { it.id == act.assetId }?.let {
                                    removedAssetsCache[it.id] = it
                                }
                            }
                            is UndoAction.CopiedToSelected -> {
                                updateTargetStatus(
                                    act.assetId,
                                    TargetAssetStatus(
                                        state = TargetSyncState.COPIED,
                                        targetRefs = act.copiedRefs,
                                    ),
                                )
                            }
                            else -> Unit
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
                    showSnackbar(
                        message = msg,
                        action = if (op.undoActions.isNotEmpty()) SnackbarAction.UNDO else SnackbarAction.NONE,
                    )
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
            is UndoAction.DirectPickAndCopy -> {
                val target = _uiState.value.allAssets.firstOrNull { it.id == action.assetId }
                    ?: removedAssetsCache[action.assetId]
                if (target != null) {
                    applyCullingUpdate(target, action.previousMeta, recordUndo = false)
                }
                ioQueue.cancelPendingOrRunningCopy(action.assetId)
                updateTargetStatus(action.assetId, null)
                if (action.copiedRefs.isNotEmpty()) {
                    ioQueue.enqueueUndoFileOperation(action, currentTreeUri, currentPosixDir) { res ->
                        res.onFailure { err ->
                            showSnackbar(err.message ?: "Errore annullamento copia Target")
                        }
                    }
                }
                showSnackbar("Annullata selezione e copia Target: ${action.stem}")
            }
            is UndoAction.RemovedFromTarget -> {
                val target = _uiState.value.allAssets.firstOrNull { it.id == action.assetId }
                val targetUri = _uiState.value.selectedTargetUri
                if (target != null && !targetUri.isNullOrBlank()) {
                    enqueueDirectCopyToTarget(
                        asset = target,
                        targetUriOverride = targetUri,
                        previousMeta = target.culling,
                        updatedMeta = target.culling,
                        recordCombinedUndo = false,
                    )
                    showSnackbar("Ripristino copia in Target: ${action.stem}")
                } else {
                    showSnackbar("Impossibile ripristinare la copia: sorgente o Target non disponibile")
                }
            }
            is UndoAction.Trashed,
            is UndoAction.MovedToSelected -> {
                ioQueue.enqueueUndoFileOperation(action, currentTreeUri, currentPosixDir) { res ->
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
                updateTargetStatus(action.assetId, null)
                ioQueue.enqueueUndoFileOperation(action, currentTreeUri, currentPosixDir) { res ->
                    res.fold(
                        onSuccess = { showSnackbar("Rimossa copia Selezionate: ${action.stem}") },
                        onFailure = { err -> showSnackbar(err.message ?: "Errore annullamento copia") },
                    )
                }
            }
        }
    }

    // --- Share RAW ---

    fun buildShareRawIntent(assetId: Long? = null): Intent? {
        val asset = if (assetId != null) {
            _uiState.value.allAssets.firstOrNull { it.id == assetId }
        } else {
            _uiState.value.currentAsset
        } ?: return null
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
        _uiState.update {
            it.copy(
                activeDialog = ActiveDialog.NONE,
                pendingRemovalAsset = null,
                pendingRemovalRefs = emptyList(),
            )
        }
    }

    fun dismissSnackbar() {
        snackbarDismissJob?.cancel()
        _uiState.update { it.copy(snackbarNotice = null) }
    }

    fun showSnackbar(
        message: String,
        action: SnackbarAction = SnackbarAction.NONE,
    ) {
        snackbarDismissJob?.cancel()
        _uiState.update { it.copy(snackbarNotice = SnackbarNotice(message, action)) }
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
            var oldMeta: CullingMetadata? = null
            val newAll = ArrayList<PhotoAsset>(state.allAssets.size)
            for (item in state.allAssets) {
                if (item.id == updatedAsset.id) {
                    oldMeta = item.culling
                    newAll.add(updatedAsset)
                } else {
                    newAll.add(item)
                }
            }
            val newFiltered = if (state.filterMode == FilterMode.ALL) {
                newAll
            } else {
                newAll.filter { it.matches(state.filterMode) }
            }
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
            val nextCounts = if (oldMeta != null && oldMeta != updatedAsset.culling) {
                state.filterCounts.updateForAssetChange(oldMeta, updatedAsset.culling)
            } else {
                state.filterCounts
            }
            state.copy(
                allAssets = newAll,
                filteredAssets = newFiltered,
                filterCounts = nextCounts,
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
            var nextCounts = state.filterCounts
            val newAll = ArrayList<PhotoAsset>(state.allAssets.size)
            for (item in state.allAssets) {
                if (item.id in assetIds) {
                    nextCounts = nextCounts.updateForAssetChange(item.culling, null)
                } else {
                    newAll.add(item)
                }
            }
            val newFiltered = if (state.filterMode == FilterMode.ALL) {
                newAll
            } else {
                newAll.filter { it.matches(state.filterMode) }
            }
            val idx = if (newFiltered.isEmpty()) 0 else state.currentIndex.coerceIn(0, newFiltered.lastIndex)
            nextFiltered = newFiltered
            nextIdx = idx
            state.copy(
                allAssets = newAll,
                filteredAssets = newFiltered,
                filterCounts = nextCounts,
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

    private fun sortList(list: List<PhotoAsset>, order: SortOrder): List<PhotoAsset> =
        list.sortedWith { a, b -> FolderScanner.compareAssets(a, b, order) }

    override fun onCleared() {
        super.onCleared()
        fullscreenHideJob?.cancel()
        topBarHideJob?.cancel()
        snackbarDismissJob?.cancel()
        gestureFeedbackJob?.cancel()
        targetScanJob?.cancel()
        xmpHydrationJob?.cancel()
        diskCacheSizeJob?.cancel()
        ioQueue.dispose()
        cacheManager.dispose()
    }

    private companion object {
        private const val FULLSCREEN_OVERLAY_HIDE_MS = 2_000L
        private const val FULLSCREEN_TOPBAR_HIDE_MS = 5_000L
        private const val SNACKBAR_DURATION_MS = 5_000L
        private const val GESTURE_FEEDBACK_MS = 700L
        private const val XMP_HYDRATION_BATCH_SIZE = 50
    }
}
