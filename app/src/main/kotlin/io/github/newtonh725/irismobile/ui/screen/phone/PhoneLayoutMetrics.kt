package io.github.newtonh725.irismobile.ui.screen.phone

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode

internal object PhoneLayoutMetrics {
    fun snackbarBottomPadding(state: IrisUiState, profile: IrisLayoutProfile): Dp {
        if (state.isEmpty) return 20.dp
        val showBottomOverlays = !state.isFullscreen || state.overlaysVisible
        if (!showBottomOverlays) return 20.dp

        var offset = 16.dp
        if (state.viewMode == ViewMode.SINGLE) {
            if (!state.quickCullMode && state.filmstripOpen) {
                offset += 78.dp
            }
            if (!profile.isLandscape && state.showThumbCullingRail && state.currentAsset != null) {
                offset += if (!state.quickCullMode && state.showCullingPill) 104.dp else 64.dp
            } else if (profile.isLandscape && !state.quickCullMode && state.showCullingPill && state.currentAsset != null) {
                offset += 52.dp
            }
        }
        return offset
    }
}
