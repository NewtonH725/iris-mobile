package io.github.newtonh725.irismobile

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.DragEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.newtonh725.irismobile.ui.screen.IrisMainScreen
import io.github.newtonh725.irismobile.ui.screen.IrisScreenCallbacks
import io.github.newtonh725.irismobile.ui.state.IrisViewModel
import io.github.newtonh725.irismobile.ui.theme.IrisTheme
import io.github.newtonh725.irismobile.updater.ApkInstaller
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: IrisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)
        setupDragAndDrop()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            val folderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                if (uri != null) {
                    viewModel.openFolderTree(uri)
                }
            }

            val selectedFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                if (uri != null) {
                    viewModel.setSelectedTargetFolder(uri)
                } else {
                    viewModel.onTargetFolderPickCancelled()
                }
            }

            val filePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    viewModel.openSingleFile(uri)
                }
            }

            LaunchedEffect(state.isFullscreen) {
                applyFullscreenSystemBars(state.isFullscreen)
            }

            LaunchedEffect(Unit) {
                viewModel.installApkEvents.collect { apkFile ->
                    launchApkInstall(apkFile)
                }
            }

            LaunchedEffect(Unit) {
                viewModel.requestTargetFolderPickerEvents.collect {
                    selectedFolderPicker.launch(null)
                }
            }

            val callbacks = remember(folderPicker, selectedFolderPicker, filePicker) {
                IrisScreenCallbacks(
                    getCachedFullPhoto = viewModel::getCachedFullPhoto,
                    loadPagePhoto = viewModel::getOrDecodeFullPreview,
                    getCachedThumbnail = viewModel::getCachedThumbnail,
                    loadDiskCachedThumbnail = viewModel::getDiskCachedThumbnail,
                    loadThumbnail = viewModel::getOrDecodeThumbnail,
                    onOpenFolder = { folderPicker.launch(null) },
                    onReopenLastFolder = viewModel::reopenLastFolder,
                    onOpenSinglePhoto = { filePicker.launch(arrayOf("image/*", "*/*")) },
                    onSelectTargetFolder = { selectedFolderPicker.launch(null) },
                    onUseLocalSelectedFolder = viewModel::useLocalSelectedFolder,
                    onResetSelectedFolder = viewModel::resetSelectedTargetFolder,
                    onRequestAllFilesAccess = { openAllFilesAccessSettings() },
                    onSelectIndex = { idx -> viewModel.selectIndex(idx) },
                    onPagerPageChanged = viewModel::onPagerPageChanged,
                    onPagerPageSettled = viewModel::onPagerPageSettled,
                    onOpenSingleFromGrid = viewModel::openSingleFromGrid,
                    onNextPhoto = viewModel::nextPhoto,
                    onPreviousPhoto = viewModel::previousPhoto,
                    onFirstPhoto = viewModel::firstPhoto,
                    onLastPhoto = viewModel::lastPhoto,
                    onToggleGridView = viewModel::toggleGridView,
                    onToggleFilmstrip = viewModel::toggleFilmstrip,
                    onSetFilmstripOpen = viewModel::setFilmstripOpen,
                    onToggleCullingPill = viewModel::toggleCullingPill,
                    onSetGridThumbSize = viewModel::setGridThumbSizeDp,
                    onAdjustGridThumbSize = viewModel::adjustGridThumbSize,
                    onSetPhoneGridColumns = viewModel::setPhoneGridColumns,
                    onAdjustPhoneGridColumns = viewModel::adjustPhoneGridColumns,
                    onToggleExifPanel = viewModel::toggleExifPanel,
                    onSetShowExifPanel = viewModel::setShowExifPanel,
                    onToggleFullscreen = viewModel::toggleFullscreen,
                    onSingleCanvasTapInFit = viewModel::onSingleCanvasTapInFit,
                    onUserInteraction = viewModel::onUserInteraction,
                    onHandleEscape = viewModel::handleEscape,
                    onSetAutoHideTopBarFullscreen = viewModel::setAutoHideTopBarFullscreen,
                    onSetCheckUpdatesOnStartup = viewModel::setCheckUpdatesOnStartup,
                    onToggleCopyIncludeJpg = viewModel::toggleCopyIncludeJpg,
                    onToggleAutoAdvance = viewModel::toggleAutoAdvanceOnPick,
                    onToggleEvaluationMode = viewModel::toggleEvaluationMode,
                    onBackupAsset = viewModel::toggleGridBackupForAsset,
                    onBackupCurrent = viewModel::backupCurrentAsset,
                    onRemoveCurrentBackup = viewModel::removeCurrentBackup,
                    onRatingTap = viewModel::setRating,
                    onVerticalSwipeBackup = viewModel::backupAssetToTarget,
                    onVerticalSwipeRemoveBackup = viewModel::removeBackupFromTarget,
                    onTrashCurrent = viewModel::trashCurrentAsset,
                    onRequestEmptyTrash = viewModel::openEmptyTrashDialog,
                    onConfirmEmptyTrash = viewModel::confirmEmptyTrash,
                    onClearCache = viewModel::clearCache,
                    onRefreshDiskCacheSize = viewModel::refreshDiskCacheSize,
                    onTargetActionForCurrent = viewModel::onTargetActionForCurrent,
                    onRequestRemoveTargetCopy = viewModel::requestRemoveTargetCopy,
                    onConfirmRemoveTargetCopy = viewModel::confirmRemoveTargetCopy,
                    onRetryFailedTargetCopies = viewModel::retryFailedTargetCopies,
                    onCopyCurrentToSelected = viewModel::copyCurrentToSelected,
                    onMoveCurrentToSelected = viewModel::moveCurrentToSelected,
                    onBatchCopyRating3Plus = viewModel::batchCopyRatingAtLeast3,
                    onShareRaw = { shareCurrentRaw() },
                    onUndo = viewModel::undo,
                    onSortOrderChange = viewModel::setSortOrder,
                    onToggleSortDirection = viewModel::toggleSortDirection,
                    onFilterModeChange = viewModel::setFilterMode,
                    onOpenDialog = viewModel::openDialog,
                    onDismissDialog = viewModel::dismissDialog,
                    onDismissSnackbar = viewModel::dismissSnackbar,
                    onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                    onDismissAvailableUpdate = viewModel::dismissAvailableUpdate,
                    onInstallUpdateNow = viewModel::startUpdateDownloadAndInstall,
                    onOpenUnknownSourcesSettings = { openUnknownSourcesSettings() },
                    onDismissUnknownSourcesDialog = viewModel::dismissUnknownSourcesDialog,
                )
            }

            IrisTheme {
                IrisMainScreen(
                    state = state,
                    callbacks = callbacks,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAllFilesAccess()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            if (!isSafeIncomingUri(uri)) {
                viewModel.showSnackbar("URI non valido o non consentito")
                return
            }
            viewModel.openSingleFile(uri)
        }
    }

    private fun isSafeIncomingUri(uri: Uri): Boolean {
        return when (uri.scheme?.lowercase()) {
            "content" -> true
            "file" -> {
                val rawPath = uri.path ?: return false
                val canonical = runCatching { File(rawPath).canonicalPath }.getOrNull() ?: return false
                val privateRoots = listOfNotNull(
                    runCatching { File(applicationInfo.dataDir).canonicalPath }.getOrNull(),
                    runCatching { cacheDir.canonicalPath }.getOrNull(),
                    runCatching { filesDir.canonicalPath }.getOrNull(),
                )
                privateRoots.none { root ->
                    canonical == root || canonical.startsWith("$root/")
                }
            }
            else -> false
        }
    }

    private fun setupDragAndDrop() {
        window.decorView.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> {
                    event.clipDescription != null
                }
                DragEvent.ACTION_DROP -> {
                    val item = event.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                    val uri = item?.uri ?: return@setOnDragListener false
                    runCatching { requestDragAndDropPermissions(event) }
                    if (DocumentsContract.isTreeUri(uri)) {
                        viewModel.openFolderTree(uri)
                    } else {
                        viewModel.openSingleFile(uri)
                    }
                    true
                }
                else -> true
            }
        }
    }

    private fun shareCurrentRaw() {
        val shareIntent = viewModel.buildShareRawIntent(null)
        if (shareIntent == null) {
            viewModel.showSnackbar("Nessun file condivisibile per questo scatto")
            return
        }
        runCatching { startActivity(shareIntent) }.onFailure {
            viewModel.showSnackbar("Nessuna app disponibile per aprire il file RAW")
        }
    }

    private fun applyFullscreenSystemBars(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun openAllFilesAccessSettings() {
        val packageIntent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            "package:$packageName".toUri(),
        )
        runCatching { startActivity(packageIntent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }

    private fun openUnknownSourcesSettings() {
        runCatching { startActivity(ApkInstaller.buildUnknownSourcesSettingsIntent(this)) }.onFailure {
            viewModel.showSnackbar("Apri manualmente Impostazioni → Installa app sconosciute")
        }
    }

    private fun launchApkInstall(apkFile: File) {
        val intent = ApkInstaller.buildInstallApkIntent(this, apkFile)
        if (intent == null) {
            viewModel.showSnackbar("APK di aggiornamento non trovato")
            return
        }
        runCatching { startActivity(intent) }.onFailure {
            viewModel.showSnackbar("Impossibile avviare il programma di installazione Android")
        }
    }
}
