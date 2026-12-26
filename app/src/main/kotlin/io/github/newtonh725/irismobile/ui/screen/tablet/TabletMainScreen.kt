package io.github.newtonh725.irismobile.ui.screen.tablet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.ExifBottomSheet
import io.github.newtonh725.irismobile.ui.components.ExifSidebarPane
import io.github.newtonh725.irismobile.ui.screen.FullscreenTopRevealOverlay
import io.github.newtonh725.irismobile.ui.screen.IrisScreenCallbacks
import io.github.newtonh725.irismobile.ui.screen.IrisTopBar
import io.github.newtonh725.irismobile.ui.screen.IrisUnifiedWorkspace
import io.github.newtonh725.irismobile.ui.state.IrisUiState

/**
 * Tablet / large-screen layout (`sw >= 600dp`):
 * Shares the unified `IrisUnifiedWorkspace` and minimal `IrisTopBar`, adding the fixed 320.dp
 * 2-pane `ExifSidebarPane` when `useExifSidebar == true` (`>= 840dp`), floating `<` / `>` chevrons
 * for mouse/stylus navigation, and Top Bar grid size slider when `showGridSizeSlider == true`.
 */
@Composable
fun BoxScope.TabletMainScreen(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
    dockExpanded: Boolean,
    onDockExpandedChange: (Boolean) -> Unit,
    onStarStripOpenChange: (Boolean) -> Unit,
) {
    val showTopBar = !state.isFullscreen || state.topBarVisibleInFullscreen

    Row(modifier = Modifier.fillMaxSize()) {
        IrisUnifiedWorkspace(
            state = state,
            callbacks = callbacks,
            canvasController = canvasController,
            profile = profile,
            showTabletNavArrows = true,
            dockExpanded = dockExpanded,
            onDockExpandedChange = onDockExpandedChange,
            onStarStripOpenChange = onStarStripOpenChange,
            modifier = Modifier
                .weight(1f)
                .fillMaxSize(),
        )

        if (profile.useExifSidebar && !state.quickCullMode) {
            AnimatedVisibility(
                visible = state.showExifPanel,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                ExifSidebarPane(
                    asset = state.currentAsset,
                    decodedPhoto = state.currentPhoto,
                    topBarVisible = showTopBar,
                    onClose = { callbacks.onSetShowExifPanel(false) },
                )
            }
        }
    }

    if (!profile.useExifSidebar && !state.quickCullMode && state.showExifPanel) {
        ExifBottomSheet(
            asset = state.currentAsset,
            decodedPhoto = state.currentPhoto,
            onDismiss = { callbacks.onSetShowExifPanel(false) },
        )
    }

    AnimatedVisibility(
        visible = showTopBar,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        IrisTopBar(
            state = state,
            canvasController = canvasController,
            profile = profile,
            callbacks = callbacks,
        )
    }

    FullscreenTopRevealOverlay(
        state = state,
        showTopBar = showTopBar,
        onReveal = callbacks.onUserInteraction,
    )
}
