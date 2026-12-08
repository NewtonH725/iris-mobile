package io.github.newtonh725.irismobile

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.newtonh725.irismobile.ui.screen.IrisMainScreen
import io.github.newtonh725.irismobile.ui.state.IrisViewModel
import io.github.newtonh725.irismobile.ui.theme.IrisTheme

class MainActivity : ComponentActivity() {
    private val viewModel: IrisViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val windowSizeClass = calculateWindowSizeClass(this)

            val folderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                if (uri != null) {
                    viewModel.openFolderTree(uri)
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

            IrisTheme {
                IrisMainScreen(
                    state = state,
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    onOpenFolder = { folderPicker.launch(null) },
                    onOpenSinglePhoto = { filePicker.launch(arrayOf("image/*", "*/*")) },
                    onRequestAllFilesAccess = { openAllFilesAccessSettings() },
                    onNextPhoto = viewModel::nextPhoto,
                    onPreviousPhoto = viewModel::previousPhoto,
                    onToggleExifPanel = viewModel::toggleExifPanel,
                    onSetShowExifPanel = viewModel::setShowExifPanel,
                    onToggleFullscreen = viewModel::toggleFullscreen,
                    onSingleCanvasTapInFit = viewModel::onSingleCanvasTapInFit,
                    onSetAutoHideTopBarFullscreen = viewModel::setAutoHideTopBarFullscreen,
                    onRatingTap = viewModel::setRating,
                    onTogglePickFlag = viewModel::togglePickFlag,
                    onUndo = viewModel::undo,
                    onSortOrderChange = viewModel::setSortOrder,
                    onFilterModeChange = viewModel::setFilterMode,
                    onZoomStateChanged = viewModel::updateZoomState,
                    onDismissError = viewModel::clearError,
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
            viewModel.openSingleFile(uri)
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
            Uri.parse("package:$packageName"),
        )
        runCatching { startActivity(packageIntent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }
}
