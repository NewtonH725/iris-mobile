package io.github.newtonh725.irismobile.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import io.github.newtonh725.irismobile.BuildConfig
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.updater.ReleaseInfo

@Composable
fun UpdateAvailableDialog(
    release: ReleaseInfo,
    onDismiss: () -> Unit,
    onInstallNow: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = IrisColors.SurfaceCard,
        titleContentColor = IrisColors.TextPrimary,
        textContentColor = IrisColors.TextSecondary,
        title = {
            Text(
                text = "Aggiornamento disponibile — v${release.versionName}",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME} → v${release.versionName}",
                    color = IrisColors.AccentYellow,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                SelectionContainer {
                    Text(
                        text = release.releaseNotes,
                        color = IrisColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Più tardi", color = IrisColors.TextPrimary)
            }
        },
        confirmButton = {
            Button(
                onClick = onInstallNow,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = IrisColors.AccentYellow,
                    contentColor = IrisColors.OnAccent,
                ),
            ) {
                Text("Installa ora", fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
fun UpdateDownloadProgressDialog(
    progress: Float,
    versionName: String,
    statusText: String = "Download e verifica SHA-256 in corso…",
) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        shape = RoundedCornerShape(16.dp),
        containerColor = IrisColors.SurfaceCard,
        titleContentColor = IrisColors.TextPrimary,
        textContentColor = IrisColors.TextSecondary,
        title = {
            Text(
                text = "Aggiornamento v$versionName",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = statusText,
                    fontSize = 13.sp,
                    color = IrisColors.TextSecondary,
                )
                if (progress >= 0f) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        color = IrisColors.AccentYellow,
                        trackColor = IrisColors.CanvasBg,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(
                        color = IrisColors.AccentYellow,
                        trackColor = IrisColors.CanvasBg,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
fun UnknownAppSourcesPermissionDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = IrisColors.SurfaceCard,
        titleContentColor = IrisColors.TextPrimary,
        textContentColor = IrisColors.TextSecondary,
        title = { Text("Consenti installazione aggiornamenti", fontWeight = FontWeight.SemiBold) },
        text = {
            Text(
                "Per completare l'aggiornamento in-app, abilita 'Consenti da questa fonte' per Iris Mobile nelle impostazioni Android.",
                fontSize = 13.sp,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla", color = IrisColors.TextPrimary)
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = IrisColors.AccentYellow,
                    contentColor = IrisColors.OnAccent,
                ),
            ) {
                Text("Apri impostazioni", fontWeight = FontWeight.SemiBold)
            }
        },
    )
}
