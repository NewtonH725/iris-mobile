package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.ExifBottomSheet
import io.github.newtonh725.irismobile.ui.screen.FullscreenTopRevealOverlay
import io.github.newtonh725.irismobile.ui.screen.IrisScreenCallbacks
import io.github.newtonh725.irismobile.ui.screen.IrisTopBar
import io.github.newtonh725.irismobile.ui.screen.IrisUnifiedWorkspace
import io.github.newtonh725.irismobile.ui.state.IrisUiState

/**
 * Smartphone layout (`sw < 600dp`):
 * Shares the unified full-bleed `IrisUnifiedWorkspace`, minimal `IrisTopBar`,
 * adaptive `IrisFilmstrip`, `FloatingCullingDock`, and `ExifBottomSheet`.
 */
@Composable
fun BoxScope.PhoneMainScreen(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
    canvasController: IrisCanvasController,
    profile: IrisLayoutProfile,
    dockExpanded: Boolean,
    onDockExpandedChange: (Boolean) -> Unit,
    onStarStripOpenChange: (Boolean) -> Unit,
) {
    val showTopBar = !state.isFullscreen || state.topBarVisibleInFullscreen

    Box(modifier = Modifier.fillMaxSize()) {
        IrisUnifiedWorkspace(
            state = state,
            callbacks = callbacks,
            canvasController = canvasController,
            profile = profile,
            showTabletNavArrows = false,
            dockExpanded = dockExpanded,
            onDockExpandedChange = onDockExpandedChange,
            onStarStripOpenChange = onStarStripOpenChange,
        )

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

    if (!state.quickCullMode && state.showExifPanel) {
        ExifBottomSheet(
            asset = state.currentAsset,
            decodedPhoto = state.currentPhoto,
            onDismiss = { callbacks.onSetShowExifPanel(false) },
        )
    }
}
