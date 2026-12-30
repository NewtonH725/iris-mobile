package io.github.newtonh725.irismobile.ui.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.newtonh725.irismobile.ui.theme.IrisColors

private data class GuideCallout(
    val number: Int,
    val title: String,
    val detail: String,
)

private data class GuideSection(
    val title: String,
    val summary: String,
    val badges: List<String>,
    val callouts: List<GuideCallout>,
)

private val GUIDE_SECTIONS = listOf(
    GuideSection(
        title = "Panoramica & Navigazione",
        summary = "Iris Mobile scansiona ricorsivamente cartelle e sottocartelle, unisce le coppie RAW + JPG + XMP per ogni directory e decodifica istantaneamente le anteprime integrate senza demosaicizzazione lenta.",
        badges = listOf("→ / ←", "Swipe 1:1", "G Griglia", "Handle Filmstrip", "B Filmstrip"),
        callouts = listOf(
            GuideCallout(1, "Scansione Ricorsiva & Esclusione Target", "Quando apri una cartella esplora automaticamente le sottocartelle (escludendo cartelle nascoste e la cartella Target attiva) e accoppia RAW+JPG+XMP per directory."),
            GuideCallout(2, "Vista Singola & Griglia", "Scorri lateralmente 1:1 tra gli scatti, usa G o l'icona griglia per passare alla Griglia adattiva. Su smartphone un tap apre subito lo scatto; tieni premuta una miniatura per il menu culling rapido."),
            GuideCallout(3, "Filmstrip Aperta di Default con Handle", "La Filmstrip parte aperta in basso (72 dp su smartphone, 56 dp in landscape, 104 dp su tablet). Trascina verso il basso la maniglia (o premi B) per chiuderla lasciando una linguetta discreta; tocca o trascina su per riaprirla."),
        ),
    ),
    GuideSection(
        title = "Zoom, Pan & Fuoco 100%",
        summary = "Verifica la nitidezza reale al pixel con scala fisica 1:1 calibrata sullo schermo e rendering nitido senza sfocature oltre il 200%.",
        badges = listOf("Hold 160ms", "Doppio Tap", "Pinch Snap", "Z", "Pillola Zoom TopBar"),
        callouts = listOf(
            GuideCallout(1, "Lente 100% Press-and-Hold", "Tieni premuto per 160 ms in modalità Fit: entra istantaneamente al 100% sotto al dito, trascina per ispezionare il fuoco e rilascia per tornare a Fit."),
            GuideCallout(2, "Doppio Tap & Tasto Z", "Alterna Fit ↔ 100% ancorato al punto toccato (o al cursore di stilo/mouse con Z)."),
            GuideCallout(3, "Pinch Magnetico & Pillola Zoom", "Pinch con snap magnetico a 100% (±4%) e Fit (±5%), più pillola zoom interattiva nella barra superiore quando sei zoommato."),
        ),
    ),
    GuideSection(
        title = "Backup & Modalità Valutativa (.xmp)",
        summary = "Di default ogni scatto viene copiato nella cartella Target senza generare file sidecar; attivando la Modalità valutativa dal menu vengono abilitate le stelle 0..5 e la scrittura atomica .xmp.",
        badges = listOf("Swipe Su Backup", "Swipe Giù Rimuovi", "1..5 Stelle", "Canc → .iris_trash", "Ctrl+Z Undo 30"),
        callouts = listOf(
            GuideCallout(1, "Sidecar .xmp su Modalità Valutativa", "Quando la Modalità valutativa è attiva, aggiorna xmp:Rating via file temporaneo + fsync + rename e associa il file .xmp al backup in Target."),
            GuideCallout(2, "Cestino Sicuro .iris_trash/", "Canc o l'icona cestino non eliminano mai definitivamente: spostano l'intera coppia RAW+JPG+XMP in .iris_trash/ con Snackbar Annulla."),
            GuideCallout(3, "Undo a 30 Livelli", "Ctrl+Z ripristina metadati, foto cestinate o file copiati/rimossi in Target."),
        ),
    ),
    GuideSection(
        title = "Filtra & Azioni Target",
        summary = "In Modalità valutativa puoi filtrare per stelle (★ ≥ 1, ★ ≥ 3, ★ = 5) ed esportare singoli file o batch verso la cartella Target.",
        badges = listOf("Filtri Stelle", "Shift+C Copia", "Shift+M Sposta", "Batch ★ ≥ 3", "Anti-Duplicati"),
        callouts = listOf(
            GuideCallout(1, "Filtri con Contatori Live", "Tutte, ★ ≥ 1, ★ ≥ 3 e ★ = 5 con contatore in tempo reale (visibili in Modalità valutativa)."),
            GuideCallout(2, "Azioni Batch", "Copia foto con ★ ≥ 3 indipendentemente dal filtro attivo quando la Modalità valutativa è attiva."),
            GuideCallout(3, "Collisioni & Dedup", "Se il file esiste in destinazione con identica dimensione in byte viene saltato; altrimenti genera _1.._9999 senza mai sovrascrivere."),
        ),
    ),
    GuideSection(
        title = "Cartella, USB-C & Schermo Intero",
        summary = "Gerarchia ibrida: Apri cartella (Ctrl+O) come azione primaria per il culling e Ispeziona singolo file (Ctrl+Shift+O) per controllo rapido. Storage ad alte prestazioni POSIX, SAF USB-C/SD e Drag & Drop su tablet.",
        badges = listOf("Apri Cartella", "Singolo File", "POSIX / SAF USB-C", "F11 Fullscreen", "Condividi RAW"),
        callouts = listOf(
            GuideCallout(1, "Apri Cartella vs Ispeziona Singolo File", "Usa Apri cartella (Ctrl+O) per il culling completo su memoria interna POSIX o lettori USB-C/SD SAF; usa Ispeziona singolo file (Ctrl+Shift+O o voce nel menu) per aprire al volo un singolo scatto."),
            GuideCallout(2, "Schermo Intero Borderless", "F11 nasconde le barre Android e dissolve i controlli flottanti dopo 2s; se attivi l'opzione nel menu, la barra superiore si nasconde dopo 5s (tap o hover in alto per richiamarla)."),
            GuideCallout(3, "Apri RAW in Editor Esterni", "Invia direttamente il file .RAF / .DNG originale a Lightroom Mobile o altri editor tramite FileProvider."),
        ),
    ),
    GuideSection(
        title = "Pannello EXIF & Istogramma",
        summary = "Layout adattivo 2-pane su tablet con istogramma RGB Rec.709 live e dati tecnici copiabili.",
        badges = listOf("I Pannello EXIF", "Rec.709 RGB+Luma", "Anti-Spike 1..254", "ICC APP2", "Copia Valori"),
        callouts = listOf(
            GuideCallout(1, "2-Pane Tablet vs BottomSheet Phone", "Su tablet (≥ 840 dp) apre una colonna laterale da 320 dp affiancata all'immagine; su smartphone apre un pannello dal basso."),
            GuideCallout(2, "Istogramma Rec.709 Live", "Griglia a 4 stop con canali R/G/B e luminanza normalizzati sui bin interni 1..254 per evitare picchi di clipping."),
            GuideCallout(3, "EXIF Sanificati & ICC", "Pulisce stringhe spurie di lenti terze parti e rileva profili Display P3, Adobe RGB, ProPhoto RGB o sRGB."),
        ),
    ),
    GuideSection(
        title = "Scorciatoie & Gesti Touch",
        summary = "Progettato per il backup rapido a una mano tramite gesti verticali e pressione lunga in griglia, oppure alla massima velocità con tastiera fisica e stilo.",
        badges = listOf("Swipe Su Backup", "Swipe Giù Rimuovi", "Hold Griglia", "Spazio / Backspace", "Frecce ← →"),
        callouts = listOf(
            GuideCallout(1, "Backup Gesture-First (Modalità Fit)", "Scorri verso l'alto per copiare il RAW nella cartella Target e verso il basso per rimuovere il backup (se presente), senza interferire con zoom o pan."),
            GuideCallout(2, "Pressione Lunga in Griglia & Dock Valutativa", "In griglia la pressione prolungata su una foto esegue il backup in Target (o lo rimuove se già presente). Attivando la Modalità valutativa appare il dock per le stelle 0..5."),
            GuideCallout(3, "Tastiera, Stilo & Mouse", "Usa Spazio per backup, Backspace per rimuovere backup, Frecce ←/→ per navigare, 1..5 in Modalità valutativa, G, B, Z, I, F11, Canc e Ctrl+Z."),
        ),
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideDialog(
    onDismiss: () -> Unit,
) {
    var selectedSection by remember { mutableIntStateOf(0) }
    val section = GUIDE_SECTIONS[selectedSection]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 900.dp)
                .heightIn(max = 640.dp),
        ) {
            val isWide = maxWidth >= 660.dp

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = IrisColors.SurfaceCard,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(IrisColors.GuideSidebarBg)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "Guida Interattiva — Iris Mobile",
                                color = IrisColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Documentazione offline completa",
                                color = IrisColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Chiudi", tint = IrisColors.TextSecondary)
                        }
                    }

                    HorizontalDivider(color = IrisColors.BorderSubtle)

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(min = 380.dp, max = 490.dp),
                        ) {
                            // Left Sidebar
                            Column(
                                modifier = Modifier
                                    .width(240.dp)
                                    .fillMaxHeight()
                                    .background(IrisColors.GuideSidebarBg)
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                GUIDE_SECTIONS.forEachIndexed { index, item ->
                                    val active = index == selectedSection
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (active) IrisColors.AccentYellow.copy(alpha = 0.16f)
                                                else Color.Transparent,
                                            )
                                            .clickable { selectedSection = index }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (active) IrisColors.AccentYellow
                                                    else IrisColors.TextSecondary.copy(alpha = 0.2f),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "${index + 1}",
                                                color = if (active) IrisColors.OnAccent else IrisColors.TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Text(
                                            text = item.title,
                                            color = if (active) IrisColors.AccentYellow else IrisColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }

                            // Right Illustrated Content
                            GuideContentPane(
                                sectionIndex = selectedSection,
                                section = section,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(Color(0xFF161618))
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                            )
                        }
                    } else {
                        // Compact Phone Layout: top scrollable section pills + content
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(IrisColors.GuideSidebarBg)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GUIDE_SECTIONS.forEachIndexed { index, item ->
                                val active = index == selectedSection
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) IrisColors.AccentYellow else IrisColors.SurfaceCard)
                                        .clickable { selectedSection = index }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = "${index + 1}. ${item.title}",
                                        color = if (active) IrisColors.OnAccent else IrisColors.TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }

                        GuideContentPane(
                            sectionIndex = selectedSection,
                            section = section,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 420.dp)
                                .background(Color(0xFF161618))
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                        )
                    }

                    HorizontalDivider(color = IrisColors.BorderSubtle)

                    // Footer: Precedente / N / 7 / Successiva
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(IrisColors.GuideSidebarBg)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(
                            onClick = { if (selectedSection > 0) selectedSection-- },
                            enabled = selectedSection > 0,
                        ) {
                            Text(
                                "Precedente",
                                color = if (selectedSection > 0) IrisColors.TextPrimary else IrisColors.TextSecondary.copy(alpha = 0.4f),
                            )
                        }

                        Text(
                            text = "${selectedSection + 1} / ${GUIDE_SECTIONS.size}",
                            color = IrisColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )

                        Button(
                            onClick = {
                                if (selectedSection + 1 < GUIDE_SECTIONS.size) {
                                    selectedSection++
                                } else {
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IrisColors.AccentYellow,
                                contentColor = IrisColors.OnAccent,
                            ),
                            shape = CircleShape,
                        ) {
                            Text(
                                text = if (selectedSection + 1 < GUIDE_SECTIONS.size) "Successiva" else "Fine",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuideContentPane(
    sectionIndex: Int,
    section: GuideSection,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = section.title,
            color = IrisColors.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )

        Text(
            text = section.summary,
            color = IrisColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )

        // Vector schematic diagram specific to each of the 7 sections
        GuideSectionDiagram(sectionIndex = sectionIndex)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            section.badges.forEach { badge ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(IrisColors.SurfaceCard)
                        .border(1.dp, IrisColors.AccentYellow.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = badge,
                        color = IrisColors.AccentYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            section.callouts.forEach { callout ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(IrisColors.SurfaceCard)
                        .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(IrisColors.AccentYellow),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = callout.number.toString(),
                            color = IrisColors.OnAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = callout.title,
                            color = IrisColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = callout.detail,
                            color = IrisColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideSectionDiagram(sectionIndex: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(IrisColors.HistogramBg)
            .border(1.dp, IrisColors.BorderSubtle, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (sectionIndex) {
                0 -> {
                    // RAW + JPG + XMP paired card + filmstrip
                    val boxW = w * 0.24f
                    val topH = h * 0.65f
                    drawRoundRect(
                        color = Color(0xFF28282E),
                        topLeft = Offset(w * 0.06f, h * 0.08f),
                        size = Size(boxW, topH),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    drawRoundRect(
                        color = IrisColors.AccentYellow,
                        topLeft = Offset(w * 0.06f, h * 0.08f),
                        size = Size(boxW, topH),
                        cornerRadius = CornerRadius(12f, 12f),
                        style = Stroke(width = 3f),
                    )
                    drawRoundRect(
                        color = Color(0xFF3B82F6).copy(alpha = 0.28f),
                        topLeft = Offset(w * 0.36f, h * 0.14f),
                        size = Size(w * 0.56f, h * 0.54f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    // Filmstrip blocks at bottom
                    for (i in 0..5) {
                        val fx = w * 0.08f + i * (w * 0.145f)
                        drawRoundRect(
                            color = if (i == 2) IrisColors.AccentYellow else Color(0xFF2A2A30),
                            topLeft = Offset(fx, h * 0.80f),
                            size = Size(w * 0.12f, h * 0.16f),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                    }
                }
                1 -> {
                    // 1:1 Loupe focus ring + logarithmic curve
                    drawRoundRect(
                        color = Color(0xFF222228),
                        topLeft = Offset(w * 0.06f, h * 0.10f),
                        size = Size(w * 0.42f, h * 0.80f),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                    drawCircle(
                        color = IrisColors.AccentYellow,
                        radius = h * 0.26f,
                        center = Offset(w * 0.27f, h * 0.50f),
                        style = Stroke(width = 3.5f),
                    )
                    // Log curve on right
                    val path = Path().apply {
                        moveTo(w * 0.56f, h * 0.82f)
                        cubicTo(w * 0.70f, h * 0.78f, w * 0.80f, h * 0.42f, w * 0.94f, h * 0.18f)
                    }
                    drawPath(path, color = IrisColors.AccentYellow, style = Stroke(width = 4f))
                }
                2 -> {
                    // Picked green, Rejected red, and .xmp box
                    drawRoundRect(
                        color = IrisColors.PickedGreen.copy(alpha = 0.25f),
                        topLeft = Offset(w * 0.06f, h * 0.16f),
                        size = Size(w * 0.25f, h * 0.68f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    drawRoundRect(
                        color = IrisColors.PickedGreen,
                        topLeft = Offset(w * 0.06f, h * 0.16f),
                        size = Size(w * 0.25f, h * 0.68f),
                        cornerRadius = CornerRadius(12f, 12f),
                        style = Stroke(width = 3f),
                    )
                    drawRoundRect(
                        color = IrisColors.RejectedRed.copy(alpha = 0.25f),
                        topLeft = Offset(w * 0.37f, h * 0.16f),
                        size = Size(w * 0.25f, h * 0.68f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    drawRoundRect(
                        color = IrisColors.AccentYellow.copy(alpha = 0.25f),
                        topLeft = Offset(w * 0.68f, h * 0.16f),
                        size = Size(w * 0.25f, h * 0.68f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                }
                3 -> {
                    // Filter funnel -> Selected folder target
                    for (i in 0..3) {
                        val barW = w * (0.28f - i * 0.04f)
                        drawRoundRect(
                            color = if (i == 0) IrisColors.AccentYellow else Color(0xFF34343C),
                            topLeft = Offset(w * 0.08f, h * (0.14f + i * 0.20f)),
                            size = Size(barW, h * 0.12f),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                    }
                    drawRoundRect(
                        color = IrisColors.PickedGreen.copy(alpha = 0.25f),
                        topLeft = Offset(w * 0.56f, h * 0.18f),
                        size = Size(w * 0.36f, h * 0.64f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                }
                4 -> {
                    // POSIX & USB-C -> Borderless tablet canvas
                    drawRoundRect(
                        color = Color(0xFF28282E),
                        topLeft = Offset(w * 0.08f, h * 0.14f),
                        size = Size(w * 0.84f, h * 0.72f),
                        cornerRadius = CornerRadius(14f, 14f),
                        style = Stroke(width = 3f),
                    )
                    drawRect(
                        color = IrisColors.AccentYellow.copy(alpha = 0.22f),
                        topLeft = Offset(w * 0.12f, h * 0.20f),
                        size = Size(w * 0.76f, h * 0.60f),
                    )
                }
                5 -> {
                    // 2-pane Canvas + Histogram 4-stop grid
                    drawRoundRect(
                        color = Color(0xFF26262C),
                        topLeft = Offset(w * 0.06f, h * 0.12f),
                        size = Size(w * 0.52f, h * 0.76f),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                    drawRoundRect(
                        color = Color(0xFF1C1C20),
                        topLeft = Offset(w * 0.62f, h * 0.12f),
                        size = Size(w * 0.32f, h * 0.76f),
                        cornerRadius = CornerRadius(10f, 10f),
                        style = Stroke(width = 2.5f),
                    )
                    val histPath = Path().apply {
                        moveTo(w * 0.64f, h * 0.80f)
                        cubicTo(w * 0.70f, h * 0.30f, w * 0.82f, h * 0.25f, w * 0.92f, h * 0.80f)
                        close()
                    }
                    drawPath(histPath, color = IrisColors.HistBlue)
                    drawPath(histPath, color = IrisColors.HistLuma, style = Stroke(width = 2.5f))
                }
                else -> {
                    // Gesture-First vertical swipes + Floating Expandable Culling Dock + 0..5 star strip
                    drawRoundRect(
                        color = Color(0xFF222228),
                        topLeft = Offset(w * 0.14f, h * 0.10f),
                        size = Size(w * 0.72f, h * 0.62f),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                    // Upward Pick arrow & Downward Reject arrow
                    drawCircle(
                        color = IrisColors.PickedGreen.copy(alpha = 0.25f),
                        radius = 16f,
                        center = Offset(w * 0.34f, h * 0.36f),
                    )
                    drawCircle(
                        color = IrisColors.PickedGreen,
                        radius = 16f,
                        center = Offset(w * 0.34f, h * 0.36f),
                        style = Stroke(width = 2.5f),
                    )
                    drawCircle(
                        color = IrisColors.RejectedRed.copy(alpha = 0.25f),
                        radius = 16f,
                        center = Offset(w * 0.66f, h * 0.46f),
                    )
                    drawCircle(
                        color = IrisColors.RejectedRed,
                        radius = 16f,
                        center = Offset(w * 0.66f, h * 0.46f),
                        style = Stroke(width = 2.5f),
                    )
                    // Floating dock capsule at bottom
                    drawRoundRect(
                        color = IrisColors.SurfaceControl,
                        topLeft = Offset(w * 0.24f, h * 0.78f),
                        size = Size(w * 0.52f, h * 0.18f),
                        cornerRadius = CornerRadius(18f, 18f),
                    )
                    drawRoundRect(
                        color = IrisColors.AccentYellow,
                        topLeft = Offset(w * 0.24f, h * 0.78f),
                        size = Size(w * 0.52f, h * 0.18f),
                        cornerRadius = CornerRadius(18f, 18f),
                        style = Stroke(width = 2f),
                    )
                }
            }
        }
    }
}
