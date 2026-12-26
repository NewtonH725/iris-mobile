package io.github.newtonh725.irismobile.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.R
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.ui.adaptive.IrisFormFactor
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.adaptive.LocalIrisLayout
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.components.IrisDialogs
import io.github.newtonh725.irismobile.ui.dialogs.UnknownAppSourcesPermissionDialog
import io.github.newtonh725.irismobile.ui.dialogs.UpdateAvailableDialog
import io.github.newtonh725.irismobile.ui.dialogs.UpdateDownloadProgressDialog
import io.github.newtonh725.irismobile.ui.input.IrisShortcutActions
import io.github.newtonh725.irismobile.ui.input.handleIrisKeyEvent
import io.github.newtonh725.irismobile.ui.screen.phone.PhoneLayoutMetrics
import io.github.newtonh725.irismobile.ui.screen.phone.PhoneMainScreen
import io.github.newtonh725.irismobile.ui.screen.tablet.TabletMainScreen
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.SnackbarAction
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors

@Composable
fun IrisMainScreen(
    state: IrisUiState,
    callbacks: IrisScreenCallbacks,
) {
    val canvasController = remember { IrisCanvasController() }
    var dockExpanded by remember { mutableStateOf(false) }
    var dockStarStripOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.currentAsset?.id, state.viewMode) {
        dockExpanded = false
        dockStarStripOpen = false
    }

    BackHandler(
        enabled = state.activeDialog != ActiveDialog.NONE ||
            state.isFullscreen ||
            (state.viewMode == ViewMode.SINGLE && state.enteredSingleFromGrid),
    ) {
        callbacks.onHandleEscape()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(IrisColors.CanvasBg),
    ) {
        val profile = remember(maxWidth, maxHeight) {
            IrisLayoutProfile.resolve(maxWidth.value, maxHeight.value)
        }

        val shortcutActions = remember(state.currentIndex, profile.isPhone, callbacks) {
            object : IrisShortcutActions {
                override fun nextPhoto() = callbacks.onNextPhoto()
                override fun previousPhoto() = callbacks.onPreviousPhoto()
                override fun firstPhoto() = callbacks.onFirstPhoto()
                override fun lastPhoto() = callbacks.onLastPhoto()
                override fun openSinglePhoto() = callbacks.onOpenSinglePhoto()
                override fun openFolder() = callbacks.onOpenFolder()
                override fun toggleGridView() = callbacks.onToggleGridView()
                override fun openSingleFromCurrentGrid() = callbacks.onOpenSingleFromGrid(state.currentIndex)
                override fun toggleFilmstrip() = callbacks.onToggleFilmstrip()
                override fun toggleZoomFitOneToOne() = canvasController.toggleFitAndOneToOne()
                override fun toggleExifPanel() = callbacks.onToggleExifPanel()
                override fun toggleCullingPill() = callbacks.onToggleCullingPill()
                override fun toggleFullscreen() = callbacks.onToggleFullscreen()
                override fun handleEscape(): Boolean = callbacks.onHandleEscape()
                override fun adjustGridThumbSize(deltaDp: Int) {
                    if (profile.isPhone) {
                        callbacks.onAdjustPhoneGridColumns(if (deltaDp > 0) -1 else 1)
                    } else {
                        callbacks.onAdjustGridThumbSize(deltaDp)
                    }
                }
                override fun togglePickFlag(flag: PickFlag) = callbacks.onTogglePickFlag(flag)
                override fun clearPickFlag() = callbacks.onClearPickFlag()
                override fun setRating(rating: Int) = callbacks.onRatingTap(rating)
                override fun trashCurrentAsset() = callbacks.onTrashCurrent()
                override fun requestRemoveCurrentFromTarget() {
                    state.currentAsset?.let { asset ->
                        if (state.targetStatusFor(asset.id).isBackedUp) {
                            callbacks.onRequestRemoveTargetCopy(asset.id)
                        }
                    }
                }
                override fun toggleQuickCullMode() = callbacks.onToggleQuickCullMode()
                override fun toggleAutoAdvance() = callbacks.onToggleAutoAdvance()
                override fun copyCurrentToSelected() = callbacks.onCopyCurrentToSelected()
                override fun moveCurrentToSelected() = callbacks.onMoveCurrentToSelected()
                override fun undo() = callbacks.onUndo()
                override fun openGuide() = callbacks.onOpenDialog(ActiveDialog.GUIDE)
                override fun openShortcuts() = callbacks.onOpenDialog(ActiveDialog.SHORTCUTS)
            }
        }

        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(state.isEmpty, state.viewMode, state.anyDialogOpen) {
            if (!state.anyDialogOpen) {
                runCatching { focusRequester.requestFocus() }
            }
        }

        CompositionLocalProvider(LocalIrisLayout provides profile) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { keyEvent ->
                        handleIrisKeyEvent(keyEvent, state, shortcutActions)
                    },
            ) {
                if (state.isEmpty) {
                    IrisEmptyState(
                        isPhone = profile.isPhone,
                        hasAllFilesAccess = state.hasAllFilesAccess,
                        hasLastFolder = state.lastOpenedFolderUri != null,
                        onOpenFolder = callbacks.onOpenFolder,
                        onReopenLastFolder = callbacks.onReopenLastFolder,
                        onOpenSinglePhoto = callbacks.onOpenSinglePhoto,
                        onRequestAllFilesAccess = callbacks.onRequestAllFilesAccess,
                        onOpenGuide = { callbacks.onOpenDialog(ActiveDialog.GUIDE) },
                        onCheckForUpdates = callbacks.onCheckForUpdates,
                        onOpenAbout = { callbacks.onOpenDialog(ActiveDialog.ABOUT) },
                    )
                } else {
                    when (profile.formFactor) {
                        IrisFormFactor.TABLET -> TabletMainScreen(
                            state = state,
                            callbacks = callbacks,
                            canvasController = canvasController,
                            profile = profile,
                            dockExpanded = dockExpanded,
                            onDockExpandedChange = {
                                dockExpanded = it
                                if (!it) dockStarStripOpen = false
                            },
                            onStarStripOpenChange = { dockStarStripOpen = it },
                        )
                        IrisFormFactor.PHONE -> PhoneMainScreen(
                            state = state,
                            callbacks = callbacks,
                            canvasController = canvasController,
                            profile = profile,
                            dockExpanded = dockExpanded,
                            onDockExpandedChange = {
                                dockExpanded = it
                                if (!it) dockStarStripOpen = false
                            },
                            onStarStripOpenChange = { dockStarStripOpen = it },
                        )
                    }
                }

                IrisDialogs(
                    state = state,
                    onDismiss = callbacks.onDismissDialog,
                    onConfirmEmptyTrash = callbacks.onConfirmEmptyTrash,
                    onConfirmRemoveTargetCopy = callbacks.onConfirmRemoveTargetCopy,
                    onToggleAutoAdvance = callbacks.onToggleAutoAdvance,
                    onToggleCopyIncludeJpg = callbacks.onToggleCopyIncludeJpg,
                    onSetAutoHideTopBarFullscreen = callbacks.onSetAutoHideTopBarFullscreen,
                    onSetCheckUpdatesOnStartup = callbacks.onSetCheckUpdatesOnStartup,
                    onClearCache = callbacks.onClearCache,
                    onEmptyTrash = callbacks.onRequestEmptyTrash,
                )

                state.availableUpdate?.let { release ->
                    UpdateAvailableDialog(
                        release = release,
                        onDismiss = callbacks.onDismissAvailableUpdate,
                        onInstallNow = callbacks.onInstallUpdateNow,
                    )
                }

                if (state.isDownloadingUpdate) {
                    UpdateDownloadProgressDialog(
                        progress = state.updateDownloadProgress,
                        versionName = state.updateDownloadingVersion,
                        statusText = state.updateStatusText,
                    )
                }

                if (state.needsInstallPackagesPermission) {
                    UnknownAppSourcesPermissionDialog(
                        onDismiss = callbacks.onDismissUnknownSourcesDialog,
                        onOpenSettings = callbacks.onOpenUnknownSourcesSettings,
                    )
                }

                state.snackbarNotice?.let { notice ->
                    val snackbarBottom = PhoneLayoutMetrics.snackbarBottomPadding(
                        state = state,
                        profile = profile,
                        dockExpanded = dockExpanded,
                        starStripOpen = dockStarStripOpen,
                    )
                    val sidebarReserveEnd = if (
                        profile.useExifSidebar &&
                        state.showExifPanel &&
                        !state.quickCullMode &&
                        !state.isEmpty
                    ) {
                        336.dp
                    } else {
                        16.dp
                    }
                    Snackbar(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                            )
                            .padding(start = 16.dp, end = sidebarReserveEnd, bottom = snackbarBottom)
                            .widthIn(max = 520.dp),
                        shape = RoundedCornerShape(12.dp),
                        containerColor = IrisColors.SurfaceCard,
                        contentColor = IrisColors.TextPrimary,
                        action = {
                            when (notice.action) {
                                SnackbarAction.UNDO -> {
                                    TextButton(
                                        onClick = {
                                            callbacks.onDismissSnackbar()
                                            callbacks.onUndo()
                                        },
                                    ) {
                                        Text("Annulla", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                SnackbarAction.RETRY_TARGET_COPIES -> {
                                    TextButton(
                                        onClick = {
                                            callbacks.onDismissSnackbar()
                                            callbacks.onRetryFailedTargetCopies()
                                        },
                                    ) {
                                        Text("Riprova", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                SnackbarAction.NONE -> {
                                    TextButton(onClick = callbacks.onDismissSnackbar) {
                                        Text("OK", color = IrisColors.AccentYellow)
                                    }
                                }
                            }
                        },
                    ) {
                        Text(notice.message, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun IrisEmptyState(
    isPhone: Boolean,
    hasAllFilesAccess: Boolean,
    hasLastFolder: Boolean,
    onOpenFolder: () -> Unit,
    onReopenLastFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenGuide: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(IrisColors.SurfaceCard)
                    .border(1.dp, IrisColors.BorderSubtle, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Iris",
                    modifier = Modifier.size(80.dp),
                )
            }

            Text(
                text = "Iris",
                color = IrisColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "Visualizzatore RAW veloce zero-demosaic per tablet e smartphone",
                color = IrisColors.TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )

            Column(
                modifier = if (isPhone) Modifier.widthIn(max = 360.dp).fillMaxWidth() else Modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onOpenFolder,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IrisColors.AccentYellow,
                        contentColor = IrisColors.OnAccent,
                    ),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                    modifier = if (isPhone) Modifier.fillMaxWidth() else Modifier.widthIn(min = 220.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Apri cartella", fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSinglePhoto)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ImageSearch,
                        contentDescription = null,
                        tint = IrisColors.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Ispeziona singolo file",
                        style = MaterialTheme.typography.bodyMedium,
                        color = IrisColors.TextSecondary,
                        textDecoration = TextDecoration.Underline,
                    )
                }
            }

            if (hasLastFolder) {
                TextButton(
                    onClick = onReopenLastFolder,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = IrisColors.AccentYellow,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Riapri ultima cartella", color = IrisColors.AccentYellow)
                }
            }

            if (!hasAllFilesAccess) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(IrisColors.SurfaceCard)
                        .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = IrisColors.AccentYellow,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Abilita Accesso a tutti i file per lettura POSIX istantanea su RAW da 100 MB.",
                        color = IrisColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(
                        onClick = onRequestAllFilesAccess,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Abilita", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenGuide, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Guida", color = IrisColors.TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = onCheckForUpdates, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Aggiornamenti", color = IrisColors.TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = onOpenAbout, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Info", color = IrisColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}
