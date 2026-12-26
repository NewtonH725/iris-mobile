package io.github.newtonh725.irismobile.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.R
import io.github.newtonh725.irismobile.core.exif.ExifSanitizer
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.storage.TrashStats
import io.github.newtonh725.irismobile.ui.dialogs.AboutDialog
import io.github.newtonh725.irismobile.ui.dialogs.GuideDialog
import io.github.newtonh725.irismobile.ui.dialogs.SettingsDialog
import io.github.newtonh725.irismobile.ui.dialogs.ShortcutsDialog
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.FilterCounts
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles

@Composable
fun FilterMenuButton(
    filterMode: FilterMode,
    counts: FilterCounts,
    onSelectFilter: (FilterMode) -> Unit,
    compact: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    val isActive = filterMode != FilterMode.ALL
    val items = listOf(
        FilterMode.ALL to "Tutte",
        FilterMode.PICKED_ONLY to "Solo Picked",
        FilterMode.HIDE_REJECTED to "Nascondi Scartate",
        FilterMode.MIN_RATING_1 to "★ ≥ 1",
        FilterMode.MIN_RATING_3 to "★ ≥ 3",
        FilterMode.RATING_5 to "★ = 5",
    )
    val activeLabel = items.firstOrNull { it.first == filterMode }?.second ?: "Tutte"

    Box {
        if (compact) {
            IconButton(onClick = { expanded = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_funnel_symbolic),
                    contentDescription = "Filtra foto",
                    tint = if (isActive) IrisColors.AccentYellow else IrisColors.TextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(CircleShape)
                    .clickable { expanded = true },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isActive) IrisColors.AccentYellow.copy(alpha = 0.16f) else IrisColors.OverlayGlass)
                        .border(
                            1.dp,
                            if (isActive) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                            CircleShape,
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_funnel_symbolic),
                        contentDescription = "Filtra foto",
                        tint = if (isActive) IrisColors.AccentYellow else IrisColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = activeLabel,
                        color = if (isActive) IrisColors.AccentYellow else IrisColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = IrisColors.SurfaceCard,
        ) {
            for ((mode, label) in items) {
                val count = counts.countFor(mode)
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, color = IrisColors.TextPrimary)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = count.toString(),
                                color = if (mode == filterMode) IrisColors.AccentYellow else IrisColors.TextSecondary,
                                style = IrisTextStyles.PillNumeric,
                                fontSize = 12.sp,
                            )
                        }
                    },
                    trailingIcon = {
                        if (mode == filterMode) {
                            Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectFilter(mode)
                    },
                )
            }
        }
    }
}

private enum class OverflowMenuPage {
    MAIN,
    TARGET_ACTIONS,
}

@Composable
fun OverflowMenuButton(
    storageBackendLabel: String?,
    canUndo: Boolean,
    hasCurrentAsset: Boolean,
    sortOrder: SortOrder,
    quickCullMode: Boolean,
    selectedTargetDisplay: String,
    hasCustomTarget: Boolean,
    isCurrentBackedUp: Boolean,
    copyIncludeJpg: Boolean,
    failedTargetCount: Int,
    onOpenSinglePhoto: () -> Unit,
    onSelectTargetFolder: () -> Unit,
    onUseLocalSelectedFolder: () -> Unit,
    onResetSelectedFolder: () -> Unit,
    onToggleCopyIncludeJpg: () -> Unit,
    onCopyCurrent: () -> Unit,
    onMoveCurrent: () -> Unit,
    onRequestRemoveCurrentFromTarget: () -> Unit,
    onRetryFailedTargetCopies: () -> Unit,
    onBatchCopyPicked: () -> Unit,
    onBatchMovePicked: () -> Unit,
    onBatchCopyRating3Plus: () -> Unit,
    onShareRaw: () -> Unit,
    onUndo: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onToggleQuickCullMode: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
    isPhone: Boolean = false,
    isFullscreen: Boolean = false,
    filmstripOpen: Boolean = true,
    viewMode: ViewMode = ViewMode.SINGLE,
    phoneGridColumns: Int = 3,
    showExifPanel: Boolean = false,
    showGridSizeSlider: Boolean = false,
    gridThumbSizeDp: Int = 210,
    onToggleFullscreen: () -> Unit = {},
    onToggleFilmstrip: () -> Unit = {},
    onSetPhoneGridColumns: (Int) -> Unit = {},
    onToggleExifPanel: () -> Unit = {},
    onSetGridThumbSize: (Int) -> Unit = {},
    onRefreshDiskCacheSize: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    var menuPage by remember { mutableStateOf(OverflowMenuPage.MAIN) }
    val hasHardwareKeyboard = LocalConfiguration.current.keyboard != Configuration.KEYBOARD_NOKEYS

    Box {
        IconButton(onClick = {
            onRefreshDiskCacheSize()
            menuPage = OverflowMenuPage.MAIN
            expanded = true
        }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Menu opzioni",
                tint = IrisColors.TextPrimary,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                menuPage = OverflowMenuPage.MAIN
            },
            containerColor = IrisColors.SurfaceCard,
        ) {
            if (menuPage == OverflowMenuPage.TARGET_ACTIONS) {
                DropdownMenuItem(
                    text = { Text("Torna al menu", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = IrisColors.AccentYellow) },
                    onClick = { menuPage = OverflowMenuPage.MAIN },
                )
                HorizontalDivider(color = IrisColors.BorderSubtle)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text("Cartella Target:", color = IrisColors.TextSecondary, fontSize = 11.sp)
                            Text(
                                text = selectedTargetDisplay,
                                color = IrisColors.AccentYellow,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectTargetFolder()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Usa Selezionate/ in cartella corrente", color = IrisColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, tint = IrisColors.TextSecondary) },
                    onClick = {
                        expanded = false
                        onUseLocalSelectedFolder()
                    },
                )
                if (hasCustomTarget) {
                    DropdownMenuItem(
                        text = { Text("Chiedi Target alla prossima selezione", color = IrisColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.Restore, null, tint = IrisColors.TextSecondary) },
                        onClick = {
                            expanded = false
                            onResetSelectedFolder()
                        },
                    )
                }
                HorizontalDivider(color = IrisColors.BorderSubtle)
                DropdownMenuItem(
                    text = { Text("Copia anche JPG abbinato", color = IrisColors.TextPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (copyIncludeJpg) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (copyIncludeJpg) IrisColors.AccentYellow else IrisColors.TextSecondary,
                        )
                    },
                    onClick = onToggleCopyIncludeJpg,
                )
                if (isCurrentBackedUp) {
                    DropdownMenuItem(
                        text = { MenuItemLabel("Rimuovi copia da Target", "Shift+Canc", hasHardwareKeyboard, IrisColors.RejectedRed) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null, tint = IrisColors.RejectedRed) },
                        onClick = {
                            expanded = false
                            onRequestRemoveCurrentFromTarget()
                        },
                    )
                }
                if (failedTargetCount > 0) {
                    DropdownMenuItem(
                        text = { Text("Riprova copie fallite ($failedTargetCount)", color = IrisColors.AccentYellow) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null, tint = IrisColors.AccentYellow) },
                        onClick = {
                            expanded = false
                            onRetryFailedTargetCopies()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { MenuItemLabel("Copia corrente", "Shift+C", hasHardwareKeyboard) },
                    leadingIcon = { Icon(Icons.Rounded.FileCopy, null, tint = IrisColors.TextSecondary) },
                    enabled = hasCurrentAsset,
                    onClick = {
                        expanded = false
                        onCopyCurrent()
                    },
                )
                DropdownMenuItem(
                    text = { MenuItemLabel("Sposta corrente", "Shift+M", hasHardwareKeyboard) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, tint = IrisColors.TextSecondary) },
                    enabled = hasCurrentAsset,
                    onClick = {
                        expanded = false
                        onMoveCurrent()
                    },
                )
                HorizontalDivider(color = IrisColors.BorderSubtle)
                DropdownMenuItem(
                    text = { Text("Copia tutte le Picked", color = IrisColors.PickedGreen) },
                    onClick = {
                        expanded = false
                        onBatchCopyPicked()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Sposta tutte le Picked", color = IrisColors.PickedGreen) },
                    onClick = {
                        expanded = false
                        onBatchMovePicked()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Copia foto con ★ ≥ 3", color = IrisColors.AccentYellow) },
                    onClick = {
                        expanded = false
                        onBatchCopyRating3Plus()
                    },
                )
                return@DropdownMenu
            }

            if (canUndo && isPhone) {
                DropdownMenuItem(
                    text = { MenuItemLabel("Annulla", "Ctrl+Z", hasHardwareKeyboard) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Undo, null, tint = IrisColors.AccentYellow) },
                    onClick = {
                        expanded = false
                        onUndo()
                    },
                )
                HorizontalDivider(color = IrisColors.BorderSubtle)
            }

            // Section 1: File, EXIF, Share & Target
            DropdownMenuItem(
                text = { MenuItemLabel("Ispeziona singolo file…", "Ctrl+Shift+O", hasHardwareKeyboard) },
                leadingIcon = { Icon(Icons.Rounded.ImageSearch, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenSinglePhoto()
                },
            )
            if (isPhone && !quickCullMode) {
                DropdownMenuItem(
                    text = { MenuItemLabel("EXIF & Istogramma", "I", hasHardwareKeyboard) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = if (showExifPanel) IrisColors.AccentYellow else IrisColors.TextSecondary,
                        )
                    },
                    trailingIcon = {
                        if (showExifPanel) {
                            Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                        }
                    },
                    onClick = {
                        expanded = false
                        onToggleExifPanel()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Apri / Condividi RAW", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.Share, null, tint = IrisColors.TextSecondary) },
                enabled = hasCurrentAsset,
                onClick = {
                    expanded = false
                    onShareRaw()
                },
            )
            DropdownMenuItem(
                text = { Text("Seleziona cartella SELEZIONATE…", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, tint = IrisColors.AccentYellow) },
                onClick = {
                    expanded = false
                    onSelectTargetFolder()
                },
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Azioni batch & Target", color = IrisColors.TextPrimary)
                        Text(
                            text = selectedTargetDisplay,
                            color = IrisColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, tint = IrisColors.AccentYellow) },
                trailingIcon = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = IrisColors.TextSecondary) },
                onClick = { menuPage = OverflowMenuPage.TARGET_ACTIONS },
            )

            HorizontalDivider(color = IrisColors.BorderSubtle)

            // Section 2: View & Sort
            DropdownMenuItem(
                text = { MenuItemLabel("Modalità Quick Cull", "Q", hasHardwareKeyboard) },
                leadingIcon = {
                    Icon(
                        imageVector = if (quickCullMode) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (quickCullMode) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                onClick = {
                    expanded = false
                    onToggleQuickCullMode()
                },
            )
            if (viewMode == ViewMode.SINGLE && !quickCullMode) {
                DropdownMenuItem(
                    text = { MenuItemLabel("Mostra Filmstrip", "B", hasHardwareKeyboard) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ViewCarousel,
                            contentDescription = null,
                            tint = if (filmstripOpen) IrisColors.AccentYellow else IrisColors.TextSecondary,
                        )
                    },
                    trailingIcon = {
                        if (filmstripOpen) {
                            Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                        }
                    },
                    onClick = {
                        expanded = false
                        onToggleFilmstrip()
                    },
                )
            }
            DropdownMenuItem(
                text = { MenuItemLabel("Schermo intero", "F11", hasHardwareKeyboard) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = null,
                        tint = if (isFullscreen) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                trailingIcon = {
                    if (isFullscreen) {
                        Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                    }
                },
                onClick = {
                    expanded = false
                    onToggleFullscreen()
                },
            )

            if (viewMode == ViewMode.GRID && !showGridSizeSlider) {
                if (isPhone) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Colonne", color = IrisColors.TextSecondary, fontSize = 12.sp)
                        Spacer(Modifier.width(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (cols in 2..5) {
                                val active = phoneGridColumns == cols
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 34.dp, minHeight = 32.dp)
                                        .clip(CircleShape)
                                        .background(if (active) IrisColors.AccentYellow else IrisColors.SurfaceControl)
                                        .border(
                                            1.dp,
                                            if (active) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                                            CircleShape,
                                        )
                                        .clickable {
                                            expanded = false
                                            onSetPhoneGridColumns(cols)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = cols.toString(),
                                        color = if (active) IrisColors.OnAccent else IrisColors.TextPrimary,
                                        style = IrisTextStyles.PillNumeric,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    for ((label, sizeDp) in listOf(
                        "Griglia: Miniature piccole" to 160,
                        "Griglia: Miniature medie" to 210,
                        "Griglia: Miniature grandi" to 280,
                    )) {
                        DropdownMenuItem(
                            text = { Text(label, color = IrisColors.TextPrimary) },
                            trailingIcon = {
                                if (kotlin.math.abs(gridThumbSizeDp - sizeDp) <= 20) {
                                    Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                                }
                            },
                            onClick = {
                                expanded = false
                                onSetGridThumbSize(sizeDp)
                            },
                        )
                    }
                }
            }

            DropdownMenuItem(
                text = { Text("Ordina per nome naturale", color = IrisColors.TextPrimary) },
                trailingIcon = {
                    if (sortOrder == SortOrder.NATURAL_NAME) {
                        Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                    }
                },
                onClick = {
                    expanded = false
                    onSortOrderChange(SortOrder.NATURAL_NAME)
                },
            )
            DropdownMenuItem(
                text = { Text("Ordina per data modifica", color = IrisColors.TextPrimary) },
                trailingIcon = {
                    if (sortOrder == SortOrder.MODIFIED_TIME) {
                        Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                    }
                },
                onClick = {
                    expanded = false
                    onSortOrderChange(SortOrder.MODIFIED_TIME)
                },
            )

            HorizontalDivider(color = IrisColors.BorderSubtle)

            // Section 3: Settings & Help
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Impostazioni & Manutenzione…", color = IrisColors.TextPrimary)
                        if (storageBackendLabel != null) {
                            Text(
                                text = "I/O: $storageBackendLabel · Cache & Cestino",
                                color = IrisColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                },
                leadingIcon = { Icon(Icons.Rounded.Tune, null, tint = IrisColors.AccentYellow) },
                onClick = {
                    expanded = false
                    onRefreshDiskCacheSize()
                    onOpenDialog(ActiveDialog.SETTINGS)
                },
            )
            DropdownMenuItem(
                text = { MenuItemLabel("Guida", "F1", hasHardwareKeyboard) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenDialog(ActiveDialog.GUIDE)
                },
            )
            DropdownMenuItem(
                text = { MenuItemLabel("Scorciatoie & Gesti", "?", hasHardwareKeyboard) },
                leadingIcon = { Icon(Icons.Rounded.Keyboard, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenDialog(ActiveDialog.SHORTCUTS)
                },
            )
            DropdownMenuItem(
                text = { Text("Controlla aggiornamenti", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onCheckForUpdates()
                },
            )
            DropdownMenuItem(
                text = { Text("Informazioni su Iris", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.Info, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenDialog(ActiveDialog.ABOUT)
                },
            )
        }
    }
}

@Composable
private fun MenuItemLabel(
    label: String,
    shortcut: String,
    showShortcut: Boolean,
    color: androidx.compose.ui.graphics.Color = IrisColors.TextPrimary,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = color,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (showShortcut) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(IrisColors.SurfaceControl)
                    .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = shortcut,
                    color = IrisColors.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun IrisDialogs(
    state: IrisUiState,
    onDismiss: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
    onConfirmRemoveTargetCopy: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onToggleCopyIncludeJpg: () -> Unit,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onEmptyTrash: () -> Unit,
) {
    val activeDialog = state.activeDialog
    val trashStats: TrashStats = state.trashStats
    val pendingRemovalAsset: PhotoAsset? = state.pendingRemovalAsset
    val pendingRemovalRefs: List<FileRef> = state.pendingRemovalRefs

    when (activeDialog) {
        ActiveDialog.NONE -> Unit

        ActiveDialog.EMPTY_TRASH_CONFIRM -> {
            val sizeText = ExifSanitizer.formatFileSize(trashStats.totalBytes)
            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(16.dp),
                containerColor = IrisColors.SurfaceCard,
                titleContentColor = IrisColors.TextPrimary,
                textContentColor = IrisColors.TextSecondary,
                title = { Text("Svuota cestino (.iris_trash)", fontWeight = FontWeight.SemiBold) },
                text = {
                    Text(
                        if (trashStats.fileCount == 0) {
                            "La cartella .iris_trash/ non contiene file da eliminare."
                        } else {
                            "Stai per eliminare definitivamente ${trashStats.fileCount} file ($sizeText) da .iris_trash/. Questa operazione non è annullabile."
                        },
                    )
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Annulla", color = IrisColors.TextPrimary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = onConfirmEmptyTrash,
                        enabled = trashStats.fileCount > 0,
                        colors = ButtonDefaults.textButtonColors(contentColor = IrisColors.RejectedRed),
                    ) {
                        Text("Elimina definitivamente", fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        }

        ActiveDialog.REMOVE_TARGET_COPY_CONFIRM -> {
            val fileListText = pendingRemovalRefs.joinToString("\n") { "• ${it.name}" }
            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(16.dp),
                containerColor = IrisColors.SurfaceCard,
                titleContentColor = IrisColors.TextPrimary,
                textContentColor = IrisColors.TextSecondary,
                title = {
                    Text(
                        text = "Rimuovere la copia da Target?",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Verranno rimossi dalla cartella Target i seguenti file di ${pendingRemovalAsset?.stem ?: "questa foto"}:",
                            fontSize = 13.sp,
                        )
                        if (fileListText.isNotEmpty()) {
                            Text(
                                text = fileListText,
                                color = IrisColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Text(
                            text = "I file originali nella cartella sorgente resteranno intatti.",
                            fontSize = 12.sp,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Annulla", color = IrisColors.TextPrimary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = onConfirmRemoveTargetCopy,
                        colors = ButtonDefaults.textButtonColors(contentColor = IrisColors.RejectedRed),
                    ) {
                        Text("Rimuovi copia", fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        }

        ActiveDialog.SETTINGS -> SettingsDialog(
            storageBackendLabel = state.storageBackendLabel,
            autoAdvanceOnPick = state.autoAdvanceOnPick,
            copyIncludeJpg = state.copyIncludeJpg,
            autoHideTopBarFullscreen = state.autoHideTopBarFullscreen,
            checkUpdatesOnStartup = state.checkUpdatesOnStartup,
            diskCacheSizeBytes = state.diskCacheSizeBytes,
            onToggleAutoAdvance = onToggleAutoAdvance,
            onToggleCopyIncludeJpg = onToggleCopyIncludeJpg,
            onSetAutoHideTopBarFullscreen = onSetAutoHideTopBarFullscreen,
            onSetCheckUpdatesOnStartup = onSetCheckUpdatesOnStartup,
            onClearCache = onClearCache,
            onEmptyTrash = onEmptyTrash,
            onDismiss = onDismiss,
        )

        ActiveDialog.GUIDE -> GuideDialog(onDismiss = onDismiss)
        ActiveDialog.SHORTCUTS -> ShortcutsDialog(onDismiss = onDismiss)
        ActiveDialog.ABOUT -> AboutDialog(onDismiss = onDismiss)
    }
}
