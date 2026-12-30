package io.github.newtonh725.irismobile.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.ui.theme.IrisColors

private data class ShortcutEntry(
    val keys: String,
    val description: String,
)

private data class ShortcutGroup(
    val title: String,
    val entries: List<ShortcutEntry>,
)

private val SHORTCUT_GROUPS = listOf(
    ShortcutGroup(
        title = "Navigazione",
        entries = listOf(
            ShortcutEntry("→ / ←", "Foto successiva / precedente"),
            ShortcutEntry("PagGiù / PagSu", "Foto successiva / precedente"),
            ShortcutEntry("Home / Fine", "Prima / Ultima foto"),
            ShortcutEntry("Ctrl+O / Ctrl+Shift+O", "Apri cartella / Ispeziona singolo file"),
        ),
    ),
    ShortcutGroup(
        title = "Zoom & Vista",
        entries = listOf(
            ShortcutEntry("G", "Griglia ↔ Vista Singola"),
            ShortcutEntry("B", "Mostra / Nascondi Filmstrip"),
            ShortcutEntry("Z", "Alterna Zoom Fit ↔ 100%"),
            ShortcutEntry("I", "Pannello EXIF & Istogramma"),
            ShortcutEntry("Tab", "Mostra / Nascondi Dock Culling"),
            ShortcutEntry("F11 / F", "Schermo intero borderless"),
            ShortcutEntry("Esc", "Esci Fullscreen / Torna in Griglia"),
            ShortcutEntry("Ctrl++ / Ctrl+-", "Dimensione miniature griglia"),
        ),
    ),
    ShortcutGroup(
        title = "Backup & Valutazione",
        entries = listOf(
            ShortcutEntry("Spazio", "Backup foto nella cartella Target"),
            ShortcutEntry("Backspace", "Rimuovi backup dalla cartella Target"),
            ShortcutEntry("1..5 / 0", "Stelle 1..5 / Azzera (solo Modalità valutativa)"),
            ShortcutEntry("Canc", "Sposta coppia in .iris_trash/"),
            ShortcutEntry("Shift+Canc", "Rimuovi copia da Target (con conferma)"),
            ShortcutEntry("Shift+C / Shift+M", "Copia / Sposta in Selezionate/"),
            ShortcutEntry("Shift+A", "Auto-Advance dopo Backup"),
            ShortcutEntry("Ctrl+Z", "Annulla (fino a 30 livelli)"),
            ShortcutEntry("F1 / ?", "Guida / Scorciatoie"),
        ),
    ),
    ShortcutGroup(
        title = "Gesti Touch & Stilo",
        entries = listOf(
            ShortcutEntry("Hold 160 ms", "Lente 100% temporanea (trascina per pan)"),
            ShortcutEntry("Doppio tap", "Alterna Fit ↔ 100% sul punto toccato"),
            ShortcutEntry("Pinch 2 dita", "Zoom continuo con snap 100% e Fit"),
            ShortcutEntry("Swipe orizzontale", "Cambia foto 1:1 (Fit o bordo zoom)"),
            ShortcutEntry("Swipe Su / Giù (Fit)", "Backup in Target / Rimuovi backup"),
            ShortcutEntry("Dock Flottante", "Valutazione stelle 0..5 (Modalità valutativa)"),
            ShortcutEntry("Handle Filmstrip", "Swipe giù/su o tap per aprire/chiudere"),
            ShortcutEntry("Pressione lunga Griglia", "Esegui backup o rimuovilo se già presente"),
            ShortcutEntry("Rotella / Hover", "Zoom 1.15x / Ancoraggio stilo per Z"),
        ),
    ),
)

@Composable
fun ShortcutsDialog(
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = IrisColors.SurfaceCard,
        titleContentColor = IrisColors.TextPrimary,
        title = {
            Text(
                text = "Scorciatoie & Gesti",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SHORTCUT_GROUPS.forEachIndexed { idx, group ->
                    if (idx > 0) {
                        HorizontalDivider(color = IrisColors.BorderSubtle)
                    }
                    Text(
                        text = group.title,
                        color = IrisColors.AccentYellow,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        group.entries.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(IrisColors.AccentYellow.copy(alpha = 0.14f))
                                        .border(
                                            1.dp,
                                            IrisColors.AccentYellow.copy(alpha = 0.55f),
                                            RoundedCornerShape(6.dp),
                                        )
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = entry.keys,
                                        color = IrisColors.AccentYellow,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = entry.description,
                                    color = IrisColors.TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Chiudi", color = IrisColors.AccentYellow, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}
