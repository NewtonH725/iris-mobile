package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.components.IrisFilmstripMetrics
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode

internal object PhoneLayoutMetrics {
    fun snackbarBottomPadding(state: IrisUiState, profile: IrisLayoutProfile): Dp {
        if (state.isEmpty) return 20.dp
        val showBottomOverlays = !state.isFullscreen || state.overlaysVisible
        if (!showBottomOverlays) return 20.dp
        if (state.viewMode != ViewMode.SINGLE) return 20.dp

        val dockBase = when {
            state.quickCullMode -> 14.dp
            state.filmstripOpen -> {
                val stripH = if (profile.isPhone) {
                    IrisFilmstripMetrics.STRIP_PHONE_HEIGHT
                } else {
                    IrisFilmstripMetrics.STRIP_TABLET_HEIGHT
                }
                stripH + IrisFilmstripMetrics.HANDLE_OPEN_HEIGHT + 10.dp
            }
            else -> IrisFilmstripMetrics.HANDLE_CLOSED_HEIGHT + 10.dp
        }
        return dockBase + 60.dp
    }
}
