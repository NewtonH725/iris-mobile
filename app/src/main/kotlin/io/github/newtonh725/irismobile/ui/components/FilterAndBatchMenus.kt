package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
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
import io.github.newtonh725.irismobile.ui.dialogs.ShortcutsDialog
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.FilterCounts
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.ui.theme.IrisColors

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
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isActive) IrisColors.AccentYellow.copy(alpha = 0.16f) else IrisColors.PillBg)
                    .border(
                        1.dp,
                        if (isActive) IrisColors.AccentYellow else IrisColors.BorderSubtle,
                        CircleShape,
                    )
                    .clickable { expanded = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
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
                    fontSize = 11.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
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
                        ) {
                            Text(label, color = IrisColors.TextPrimary)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = count.toString(),
                                color = if (mode == filterMode) IrisColors.AccentYellow else IrisColors.TextSecondary,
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

@Composable
fun SelectedActionsMenuButton(
    selectedTargetDisplay: String,
    hasCustomTarget: Boolean,
    hasCurrentAsset: Boolean,
    isCurrentBackedUp: Boolean,
    copyIncludeJpg: Boolean,
    autoAdvanceOnPick: Boolean,
    failedTargetCount: Int,
    onCopyCurrent: () -> Unit,
    onMoveCurrent: () -> Unit,
    onRequestRemoveCurrentFromTarget: () -> Unit,
    onRetryFailedTargetCopies: () -> Unit,
    onToggleCopyIncludeJpg: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onBatchCopyPicked: () -> Unit,
    onBatchMovePicked: () -> Unit,
    onBatchCopyRating3Plus: () -> Unit,
    onPickSelectedFolder: () -> Unit,
    onUseLocalSelectedFolder: () -> Unit,
    onResetSelectedFolder: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = "Azioni Target / Selezionate",
                tint = IrisColors.AccentYellow,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = IrisColors.SurfaceCard,
        ) {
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
                    onPickSelectedFolder()
                },
            )
            DropdownMenuItem(
                text = { Text("Usa Selezionate/ in cartella corrente", color = IrisColors.TextPrimary) },
                leadingIcon = {
                    Icon(Icons.Rounded.FolderOpen, null, tint = IrisColors.TextSecondary)
                },
                onClick = {
                    expanded = false
                    onUseLocalSelectedFolder()
                },
            )
            if (hasCustomTarget) {
                DropdownMenuItem(
                    text = { Text("Chiedi Target alla prossima selezione", color = IrisColors.TextPrimary) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Restore, null, tint = IrisColors.TextSecondary)
                    },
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
            DropdownMenuItem(
                text = { Text("Auto-Advance dopo Pick (Shift+A)", color = IrisColors.TextPrimary) },
                leadingIcon = {
                    Icon(
                        imageVector = if (autoAdvanceOnPick) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (autoAdvanceOnPick) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                onClick = onToggleAutoAdvance,
            )
            HorizontalDivider(color = IrisColors.BorderSubtle)
            if (isCurrentBackedUp) {
                DropdownMenuItem(
                    text = { Text("Rimuovi copia da Target (Shift+Canc)", color = IrisColors.RejectedRed) },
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
                text = { Text("Copia corrente (Shift+C)", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.FileCopy, null, tint = IrisColors.TextSecondary) },
                enabled = hasCurrentAsset,
                onClick = {
                    expanded = false
                    onCopyCurrent()
                },
            )
            DropdownMenuItem(
                text = { Text("Sposta corrente (Shift+M)", color = IrisColors.TextPrimary) },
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
        }
    }
}

@Composable
fun OverflowMenuButton(
    storageBackendLabel: String?,
    canUndo: Boolean,
    hasCurrentAsset: Boolean,
    sortOrder: SortOrder,
    autoHideTopBarFullscreen: Boolean,
    showThumbCullingRail: Boolean,
    quickCullMode: Boolean,
    checkUpdatesOnStartup: Boolean,
    onOpenFolder: () -> Unit,
    onOpenSinglePhoto: () -> Unit,
    onSelectTargetFolder: () -> Unit,
    onShareRaw: () -> Unit,
    onEmptyTrash: () -> Unit,
    onUndo: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onSetShowThumbCullingRail: (Boolean) -> Unit,
    onToggleQuickCullMode: () -> Unit,
    onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
    isPhone: Boolean = false,
    autoAdvanceOnPick: Boolean = false,
    isFullscreen: Boolean = false,
    filmstripOpen: Boolean = false,
    viewMode: ViewMode = ViewMode.SINGLE,
    phoneGridColumns: Int = 3,
    showExifOption: Boolean = false,
    showExifPanel: Boolean = false,
    showTabletGridSizeOption: Boolean = false,
    gridThumbSizeDp: Int = 210,
    onToggleAutoAdvance: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onToggleFilmstrip: () -> Unit = {},
    onSetPhoneGridColumns: (Int) -> Unit = {},
    onToggleExifPanel: () -> Unit = {},
    onSetGridThumbSize: (Int) -> Unit = {},
    diskCacheSizeBytes: Long = 0L,
    onClearCache: () -> Unit = {},
    onRefreshDiskCacheSize: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = {
            onRefreshDiskCacheSize()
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
            onDismissRequest = { expanded = false },
            containerColor = IrisColors.SurfaceCard,
        ) {
            if (storageBackendLabel != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            "Backend I/O: $storageBackendLabel",
                            color = IrisColors.TextSecondary,
                            fontSize = 11.sp,
                        )
                    },
                    onClick = {},
                    enabled = false,
                )
                HorizontalDivider(color = IrisColors.BorderSubtle)
            } else if (showTabletGridSizeOption && viewMode == ViewMode.GRID) {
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
                HorizontalDivider(color = IrisColors.BorderSubtle)
            }

            if (isPhone) {
                DropdownMenuItem(
                    text = { Text("Avanzamento automatico", color = IrisColors.TextPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (autoAdvanceOnPick) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (autoAdvanceOnPick) IrisColors.AccentYellow else IrisColors.TextSecondary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onToggleAutoAdvance()
                    },
                )
                if (showExifOption && !quickCullMode) {
                    DropdownMenuItem(
                        text = { Text("Informazioni EXIF & Istogramma", color = IrisColors.TextPrimary) },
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
                if (viewMode == ViewMode.SINGLE && !quickCullMode) {
                    DropdownMenuItem(
                        text = { Text("Filmstrip", color = IrisColors.TextPrimary) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (filmstripOpen) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (filmstripOpen) IrisColors.AccentYellow else IrisColors.TextSecondary,
                            )
                        },
                        onClick = {
                            expanded = false
                            onToggleFilmstrip()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Schermo intero", color = IrisColors.TextPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (isFullscreen) IrisColors.AccentYellow else IrisColors.TextSecondary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onToggleFullscreen()
                    },
                )
                if (viewMode == ViewMode.GRID) {
                    HorizontalDivider(color = IrisColors.BorderSubtle)
                    for (cols in 2..5) {
                        DropdownMenuItem(
                            text = { Text("Colonne griglia: $cols", color = IrisColors.TextPrimary) },
                            trailingIcon = {
                                if (phoneGridColumns == cols) {
                                    Icon(Icons.Rounded.Check, null, tint = IrisColors.AccentYellow)
                                }
                            },
                            onClick = {
                                expanded = false
                                onSetPhoneGridColumns(cols)
                            },
                        )
                    }
                }
                HorizontalDivider(color = IrisColors.BorderSubtle)
            } else if (showTabletGridSizeOption && viewMode == ViewMode.GRID) {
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
                HorizontalDivider(color = IrisColors.BorderSubtle)
            }

            // Section 1: Folders, Share, Trash
            DropdownMenuItem(
                text = { Text("Apri cartella…", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenFolder()
                },
            )
            DropdownMenuItem(
                text = { Text("Apri foto…", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenSinglePhoto()
                },
            )
            DropdownMenuItem(
                text = { Text("Seleziona cartella SELEZIONATE…", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onSelectTargetFolder()
                },
            )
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
                text = { Text("Svuota cestino (.iris_trash)", color = IrisColors.RejectedRed) },
                leadingIcon = { Icon(Icons.Rounded.DeleteForever, null, tint = IrisColors.RejectedRed) },
                onClick = {
                    expanded = false
                    onEmptyTrash()
                },
            )

            DropdownMenuItem(
                text = {
                    Column {
                        Text("Pulisci cache", color = IrisColors.TextPrimary)
                        if (diskCacheSizeBytes > 0L) {
                            Text(
                                text = "Anteprime cartelle · ${formatDiskCacheSize(diskCacheSizeBytes)}",
                                color = IrisColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                leadingIcon = { Icon(Icons.Outlined.CleaningServices, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onClearCache()
                },
            )

            HorizontalDivider(color = IrisColors.BorderSubtle)

            // Section 2: Undo & Sort
            if (canUndo) {
                DropdownMenuItem(
                    text = { Text("Annulla (Ctrl+Z)", color = IrisColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Undo, null, tint = IrisColors.AccentYellow) },
                    onClick = {
                        expanded = false
                        onUndo()
                    },
                )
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

            // Section 3: Preferences
            DropdownMenuItem(
                text = { Text("Nascondi barra superiore in Fullscreen", color = IrisColors.TextPrimary) },
                leadingIcon = {
                    Icon(
                        imageVector = if (autoHideTopBarFullscreen) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (autoHideTopBarFullscreen) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                onClick = {
                    expanded = false
                    onSetAutoHideTopBarFullscreen(!autoHideTopBarFullscreen)
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (isPhone) "Barra azioni culling" else "Mostra barra culling touch",
                        color = IrisColors.TextPrimary,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (showThumbCullingRail) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (showThumbCullingRail) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                onClick = {
                    expanded = false
                    onSetShowThumbCullingRail(!showThumbCullingRail)
                },
            )
            DropdownMenuItem(
                text = { Text("Modalità Quick Cull (Q)", color = IrisColors.TextPrimary) },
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
            DropdownMenuItem(
                text = { Text("Controlla aggiornamenti all'avvio", color = IrisColors.TextPrimary) },
                leadingIcon = {
                    Icon(
                        imageVector = if (checkUpdatesOnStartup) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (checkUpdatesOnStartup) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                onClick = {
                    expanded = false
                    onSetCheckUpdatesOnStartup(!checkUpdatesOnStartup)
                },
            )

            HorizontalDivider(color = IrisColors.BorderSubtle)

            // Section 4: Help & Info
            DropdownMenuItem(
                text = { Text("Guida", color = IrisColors.TextPrimary) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = IrisColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onOpenDialog(ActiveDialog.GUIDE)
                },
            )
            DropdownMenuItem(
                text = { Text("Scorciatoie da tastiera", color = IrisColors.TextPrimary) },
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
fun IrisDialogs(
    activeDialog: ActiveDialog,
    trashStats: TrashStats,
    pendingRemovalAsset: PhotoAsset?,
    pendingRemovalRefs: List<FileRef>,
    onDismiss: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
    onConfirmRemoveTargetCopy: () -> Unit,
) {
    when (activeDialog) {
        ActiveDialog.NONE -> Unit

        ActiveDialog.EMPTY_TRASH_CONFIRM -> {
            val sizeText = ExifSanitizer.formatFileSize(trashStats.totalBytes)
            AlertDialog(
                onDismissRequest = onDismiss,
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

        ActiveDialog.GUIDE -> GuideDialog(onDismiss = onDismiss)
        ActiveDialog.SHORTCUTS -> ShortcutsDialog(onDismiss = onDismiss)
        ActiveDialog.ABOUT -> AboutDialog(onDismiss = onDismiss)
    }
}

private fun formatDiskCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 100.0) {
        "${mb.toInt()} MB"
    } else {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
