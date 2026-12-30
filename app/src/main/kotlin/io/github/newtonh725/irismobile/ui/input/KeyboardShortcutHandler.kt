package io.github.newtonh725.irismobile.ui.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode

interface IrisShortcutActions {
    fun nextPhoto()
    fun previousPhoto()
    fun firstPhoto()
    fun lastPhoto()
    fun openSinglePhoto()
    fun openFolder()
    fun toggleGridView()
    fun openSingleFromCurrentGrid()
    fun toggleFilmstrip()
    fun toggleZoomFitOneToOne()
    fun toggleExifPanel()
    fun toggleCullingPill()
    fun toggleFullscreen()
    fun handleEscape(): Boolean
    fun adjustGridThumbSize(deltaDp: Int)
    fun backupCurrentAsset()
    fun removeCurrentBackup()
    fun setRating(rating: Int)
    fun trashCurrentAsset()
    fun requestRemoveCurrentFromTarget()
    fun toggleAutoAdvance()
    fun copyCurrentToSelected()
    fun moveCurrentToSelected()
    fun undo()
    fun openGuide()
    fun openShortcuts()
}

/**
 * Full Iris Desktop v1.4.0 keyboard shortcut dispatcher for physical keyboards on tablets.
 * Ignores events when a dialog is open (except `Esc`) or when `Alt` is held.
 */
fun handleIrisKeyEvent(
    event: KeyEvent,
    state: IrisUiState,
    actions: IrisShortcutActions,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.isAltPressed) return false

    if (state.anyDialogOpen) {
        return if (event.key == Key.Escape && state.activeDialog != ActiveDialog.NONE) {
            actions.handleEscape()
        } else {
            false
        }
    }

    val ctrl = event.isCtrlPressed
    val shift = event.isShiftPressed
    val isQuestionChar = event.nativeKeyEvent.unicodeChar == '?'.code

    // Global open/help shortcuts work even in empty state
    when {
        ctrl && shift && event.key == Key.O -> {
            actions.openSinglePhoto()
            return true
        }
        ctrl && event.key == Key.O -> {
            actions.openFolder()
            return true
        }
        event.key == Key.F1 -> {
            actions.openGuide()
            return true
        }
        isQuestionChar || (shift && event.key == Key.Slash) || (ctrl && event.key == Key.Slash) -> {
            actions.openShortcuts()
            return true
        }
    }

    if (state.isEmpty) return false

    return when {
        ctrl && event.key == Key.Z -> {
            actions.undo()
            true
        }
        ctrl && (event.key == Key.Plus || event.key == Key.Equals || event.key == Key.NumPadAdd) -> {
            if (state.viewMode == ViewMode.GRID) {
                actions.adjustGridThumbSize(24)
                true
            } else {
                false
            }
        }
        ctrl && (event.key == Key.Minus || event.key == Key.NumPadSubtract) -> {
            if (state.viewMode == ViewMode.GRID) {
                actions.adjustGridThumbSize(-24)
                true
            } else {
                false
            }
        }
        shift && event.key == Key.C -> {
            actions.copyCurrentToSelected()
            true
        }
        shift && event.key == Key.M -> {
            actions.moveCurrentToSelected()
            true
        }
        shift && event.key == Key.A -> {
            actions.toggleAutoAdvance()
            true
        }
        shift && event.key == Key.Delete -> {
            actions.requestRemoveCurrentFromTarget()
            true
        }
        event.key == Key.Spacebar -> {
            actions.backupCurrentAsset()
            true
        }
        event.key == Key.Backspace -> {
            actions.removeCurrentBackup()
            true
        }
        event.key == Key.DirectionRight || event.key == Key.PageDown -> {
            actions.nextPhoto()
            true
        }
        event.key == Key.DirectionLeft || event.key == Key.PageUp -> {
            actions.previousPhoto()
            true
        }
        event.key == Key.MoveHome -> {
            actions.firstPhoto()
            true
        }
        event.key == Key.MoveEnd -> {
            actions.lastPhoto()
            true
        }
        event.key == Key.G -> {
            actions.toggleGridView()
            true
        }
        event.key == Key.B -> {
            actions.toggleFilmstrip()
            true
        }
        event.key == Key.Z -> {
            if (state.viewMode == ViewMode.SINGLE) {
                actions.toggleZoomFitOneToOne()
                true
            } else {
                false
            }
        }
        event.key == Key.I -> {
            actions.toggleExifPanel()
            true
        }
        event.key == Key.Tab -> {
            actions.toggleCullingPill()
            true
        }
        event.key == Key.F11 || event.key == Key.F -> {
            actions.toggleFullscreen()
            true
        }
        event.key == Key.Escape -> {
            actions.handleEscape()
        }
        event.key == Key.Enter || event.key == Key.NumPadEnter -> {
            if (state.viewMode == ViewMode.GRID) {
                actions.openSingleFromCurrentGrid()
                true
            } else {
                false
            }
        }
        event.key == Key.Zero || event.key == Key.NumPad0 -> {
            if (state.evaluationMode) {
                actions.setRating(0)
                true
            } else {
                false
            }
        }
        event.key == Key.One || event.key == Key.NumPad1 -> {
            if (state.evaluationMode) {
                actions.setRating(1)
                true
            } else {
                false
            }
        }
        event.key == Key.Two || event.key == Key.NumPad2 -> {
            if (state.evaluationMode) {
                actions.setRating(2)
                true
            } else {
                false
            }
        }
        event.key == Key.Three || event.key == Key.NumPad3 -> {
            if (state.evaluationMode) {
                actions.setRating(3)
                true
            } else {
                false
            }
        }
        event.key == Key.Four || event.key == Key.NumPad4 -> {
            if (state.evaluationMode) {
                actions.setRating(4)
                true
            } else {
                false
            }
        }
        event.key == Key.Five || event.key == Key.NumPad5 -> {
            if (state.evaluationMode) {
                actions.setRating(5)
                true
            } else {
                false
            }
        }
        event.key == Key.Delete -> {
            actions.trashCurrentAsset()
            true
        }
        else -> false
    }
}
