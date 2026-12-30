package io.github.newtonh725.irismobile.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.IrisTextStyles

@Composable
fun SettingsDialog(
    storageBackendLabel: String?,
    autoAdvanceOnPick: Boolean,
    copyIncludeJpg: Boolean,
    autoHideTopBarFullscreen: Boolean,
    checkUpdatesOnStartup: Boolean,
    diskCacheSizeBytes: Long,
    onToggleAutoAdvance: () -> Unit,
    onToggleCopyIncludeJpg: () -> Unit,
    onSetAutoHideTopBarFullscreen: (Boolean) -> Unit,
    onSetCheckUpdatesOnStartup: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onEmptyTrash: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = IrisColors.SurfaceCard,
            tonalElevation = 8.dp,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(16.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(IrisColors.SurfacePanel)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Impostazioni & Manutenzione",
                            color = IrisColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Preferenze culling, schermo e cache",
                            color = IrisColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Chiudi impostazioni",
                            tint = IrisColors.TextSecondary,
                        )
                    }
                }

                HorizontalDivider(color = IrisColors.BorderSubtle)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SettingsSectionTitle("Flusso Backup & Target")
                    SettingsSwitchRow(
                        title = "Auto-Advance dopo Backup",
                        subtitle = "Passa automaticamente allo scatto successivo dopo il backup (Shift+A)",
                        checked = autoAdvanceOnPick,
                        onCheckedChange = { onToggleAutoAdvance() },
                    )
                    SettingsSwitchRow(
                        title = "Copia anche JPG abbinato",
                        subtitle = "Include il JPEG affiancato quando copi/sposti verso Target",
                        checked = copyIncludeJpg,
                        onCheckedChange = { onToggleCopyIncludeJpg() },
                    )

                    HorizontalDivider(color = IrisColors.BorderSubtle)

                    SettingsSectionTitle("Schermo & Aggiornamenti")
                    SettingsSwitchRow(
                        title = "Nascondi barra superiore in Fullscreen",
                        subtitle = "Dissolve la Top Bar dopo 5s di inattività in modalità schermo intero",
                        checked = autoHideTopBarFullscreen,
                        onCheckedChange = onSetAutoHideTopBarFullscreen,
                    )
                    SettingsSwitchRow(
                        title = "Controlla aggiornamenti all'avvio",
                        subtitle = "Verifica nuove release GitHub all'apertura dell'app",
                        checked = checkUpdatesOnStartup,
                        onCheckedChange = onSetCheckUpdatesOnStartup,
                    )

                    HorizontalDivider(color = IrisColors.BorderSubtle)

                    SettingsSectionTitle("Archiviazione & Manutenzione")
                    if (storageBackendLabel != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(IrisColors.SurfacePanel)
                                .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = IrisColors.AccentYellow,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Backend I/O attivo",
                                color = IrisColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = storageBackendLabel,
                                color = IrisColors.TextPrimary,
                                style = IrisTextStyles.PillNumeric,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    SettingsActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        iconTint = IrisColors.AccentYellow,
                        title = "Pulisci cache miniature",
                        subtitle = "Anteprime su disco · ${formatDiskCacheSizeForSettings(diskCacheSizeBytes)}",
                        titleColor = IrisColors.TextPrimary,
                        onClick = {
                            onDismiss()
                            onClearCache()
                        },
                    )

                    SettingsActionRow(
                        icon = Icons.Rounded.DeleteForever,
                        iconTint = IrisColors.RejectedRed,
                        title = "Svuota cestino (.iris_trash)",
                        subtitle = "Elimina definitivamente i file spostati nel cestino della cartella",
                        titleColor = IrisColors.RejectedRed,
                        onClick = {
                            onDismiss()
                            onEmptyTrash()
                        },
                    )
                }

                HorizontalDivider(color = IrisColors.BorderSubtle)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(IrisColors.SurfacePanel)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Chiudi", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        color = IrisColors.AccentYellow,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = IrisColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = IrisColors.TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = IrisColors.OnAccent,
                checkedTrackColor = IrisColors.AccentYellow,
                uncheckedThumbColor = IrisColors.TextSecondary,
                uncheckedTrackColor = IrisColors.SurfaceControl,
                uncheckedBorderColor = IrisColors.BorderSubtle,
            ),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    titleColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(IrisColors.SurfacePanel)
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = IrisColors.TextSecondary,
                fontSize = 11.sp,
                style = IrisTextStyles.PillNumeric,
            )
        }
    }
}

private fun formatDiskCacheSizeForSettings(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 100.0) {
        "${mb.toInt()} MB"
    } else {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
