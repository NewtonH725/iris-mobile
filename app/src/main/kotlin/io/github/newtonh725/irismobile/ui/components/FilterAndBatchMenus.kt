package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.exif.ExifSanitizer
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.storage.TrashStats
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.FilterCounts
import io.github.newtonh725.irismobile.ui.theme.IrisColors

@Composable
fun FilterMenuButton(
    filterMode: FilterMode,
    counts: FilterCounts,
    onSelectFilter: (FilterMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val isActive = filterMode != FilterMode.ALL

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Rounded.FilterAlt,
                contentDescription = "Filtra foto",
                tint = if (isActive) IrisColors.AccentYellow else IrisColors.TextPrimary,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = IrisColors.SurfaceCard,
        ) {
            val items = listOf(
                FilterMode.ALL to "Tutte",
                FilterMode.PICKED_ONLY to "Solo Picked",
                FilterMode.HIDE_REJECTED to "Nascondi Scartate",
                FilterMode.MIN_RATING_1 to "★ ≥ 1",
                FilterMode.MIN_RATING_3 to "★ ≥ 3",
                FilterMode.RATING_5 to "★ = 5",
            )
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
    onCopyCurrent: () -> Unit,
    onMoveCurrent: () -> Unit,
    onBatchCopyPicked: () -> Unit,
    onBatchMovePicked: () -> Unit,
    onBatchCopyRating3Plus: () -> Unit,
    onPickSelectedFolder: () -> Unit,
    onResetSelectedFolder: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Rounded.DriveFileMove,
                contentDescription = "Azioni Selezionate/",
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
                        Text("Destinazione:", color = IrisColors.TextSecondary, fontSize = 11.sp)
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
            if (hasCustomTarget) {
                DropdownMenuItem(
                    text = { Text("Ripristina predefinita", color = IrisColors.TextPrimary) },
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
                leadingIcon = { Icon(Icons.Rounded.DriveFileMove, null, tint = IrisColors.TextSecondary) },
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
    onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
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
                leadingIcon = { Icon(Icons.Rounded.DriveFileMove, null, tint = IrisColors.TextSecondary) },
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
                    onSetAutoHideTopBarFullscreen(!autoHideTopBarFullscreen)
                },
            )
            DropdownMenuItem(
                text = { Text("Mostra barra culling touch", color = IrisColors.TextPrimary) },
                leadingIcon = {
                    Icon(
                        imageVector = if (showThumbCullingRail) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (showThumbCullingRail) IrisColors.AccentYellow else IrisColors.TextSecondary,
                    )
                },
                onClick = {
                    onSetShowThumbCullingRail(!showThumbCullingRail)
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
    onDismiss: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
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

        ActiveDialog.GUIDE -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = IrisColors.SurfaceCard,
                titleContentColor = IrisColors.TextPrimary,
                textContentColor = IrisColors.TextSecondary,
                title = { Text("Guida rapida — Iris Mobile", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("• Storage Ibrido: lettura POSIX istantanea con Accesso a tutti i file, oppure SAF su schede SD/USB-C.")
                        Text("• Zero-demosaic: anteprime istantanee estratte da RAF, CR3 e TIFF/IFD, con fallback Android 12+.")
                        Text("• Zoom 100%: tieni premuto 160 ms (con pan al trascinamento) o doppio tap per 1:1 reale.")
                        Text("• Culling non distruttivo: stelle e Pick/Scarta salvati atomicamente nei sidecar .xmp compatibili Lightroom/digiKam.")
                        Text("• Cestino sicuro: Canc sposta la coppia RAW+JPG+XMP in .iris_trash/ con Annulla per 30 livelli.")
                        Text("• Selezionate/: copia o sposta singoli scatti o batch Picked / ★ ≥ 3 evitando duplicati per dimensione byte.")
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Chiudi", color = IrisColors.AccentYellow)
                    }
                },
            )
        }

        ActiveDialog.SHORTCUTS -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = IrisColors.SurfaceCard,
                titleContentColor = IrisColors.TextPrimary,
                textContentColor = IrisColors.TextSecondary,
                title = { Text("Scorciatoie da tastiera", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ShortcutLine("→ / PagGiù / Spazio", "Foto successiva")
                        ShortcutLine("← / PagSu", "Foto precedente")
                        ShortcutLine("Home / Fine", "Prima / Ultima foto")
                        ShortcutLine("Ctrl+O / Ctrl+Shift+O", "Apri foto / Apri cartella")
                        ShortcutLine("G", "Vista Griglia ↔ Singola")
                        ShortcutLine("B", "Mostra / Nascondi Filmstrip")
                        ShortcutLine("Z", "Zoom Fit ↔ 100%")
                        ShortcutLine("I", "Pannello EXIF & Istogramma")
                        ShortcutLine("Tab", "Mostra / Nascondi pillola info")
                        ShortcutLine("F11 / F", "Schermo intero")
                        ShortcutLine("Esc", "Esci Fullscreen / Torna in Griglia")
                        ShortcutLine("Ctrl++ / Ctrl+-", "Dimensione miniature griglia")
                        ShortcutLine("P / X / U", "Pick / Scarta / Rimuovi flag")
                        ShortcutLine("1..5 / 0", "Valutazione stelle / Azzera")
                        ShortcutLine("Canc", "Sposta coppia in .iris_trash/")
                        ShortcutLine("Shift+C / Shift+M", "Copia / Sposta in Selezionate/")
                        ShortcutLine("Ctrl+Z", "Annulla (fino a 30 livelli)")
                        ShortcutLine("F1 / ?", "Guida / Scorciatoie")
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Chiudi", color = IrisColors.AccentYellow)
                    }
                },
            )
        }

        ActiveDialog.ABOUT -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = IrisColors.SurfaceCard,
                titleContentColor = IrisColors.TextPrimary,
                textContentColor = IrisColors.TextSecondary,
                title = { Text("Informazioni su Iris", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Iris Mobile v0.1.0", color = IrisColors.TextPrimary, fontWeight = FontWeight.Medium)
                        Text("Visualizzatore RAW ad alte prestazioni e culling tool 100% Pure Kotlin.")
                        Spacer(Modifier.height(4.dp))
                        Text("Repository: NewtonH725/iris-mobile", fontSize = 12.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Chiudi", color = IrisColors.AccentYellow)
                    }
                },
            )
        }
    }
}

@Composable
private fun ShortcutLine(keys: String, desc: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(keys, color = IrisColors.AccentYellow, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(12.dp))
        Text(desc, color = IrisColors.TextPrimary, fontSize = 12.sp)
    }
}
