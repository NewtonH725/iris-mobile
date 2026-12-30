package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.components.IrisFilmstripMetrics
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode

internal object PhoneLayoutMetrics {
    fun snackbarBottomPadding(
        state: IrisUiState,
        profile: IrisLayoutProfile,
        dockExpanded: Boolean = false,
        starStripOpen: Boolean = false,
    ): Dp {
        if (state.isEmpty) return 20.dp
        val showBottomOverlays = !state.isFullscreen || state.overlaysVisible
        if (!showBottomOverlays) return 20.dp
        if (state.viewMode != ViewMode.SINGLE) return 20.dp

        val isSinglePhotoSession = state.allAssets.size == 1 && !state.isScanning
        val dockBase = when {
            isSinglePhotoSession -> 14.dp
            state.filmstripOpen -> {
                val stripH = IrisFilmstripMetrics.stripHeightFor(profile)
                stripH + IrisFilmstripMetrics.HANDLE_OPEN_HEIGHT + 10.dp
            }
            else -> IrisFilmstripMetrics.HANDLE_CLOSED_HEIGHT + 10.dp
        }
        val extraDockHeight = when {
            !state.evaluationMode -> 0.dp
            dockExpanded && starStripOpen -> 114.dp
            else -> 60.dp
        }
        return dockBase + extraDockHeight
    }
}
