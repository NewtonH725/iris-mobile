package io.github.newtonh725.irismobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.exif.ExifSanitizer
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.decoder.DecodedPhoto
import io.github.newtonh725.irismobile.ui.theme.IrisColors
import io.github.newtonh725.irismobile.ui.theme.badgeColors
import io.github.newtonh725.irismobile.ui.theme.badgeLabel

/**
 * Right-hand fixed 320.dp inspector pane for tablets (`Expanded` width).
 */
@Composable
fun ExifSidebarPane(
    asset: PhotoAsset?,
    decodedPhoto: DecodedPhoto?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(320.dp)
            .fillMaxHeight()
            .background(IrisColors.GuideSidebarBg)
            .border(width = 1.dp, color = IrisColors.BorderSubtle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Informazioni & Istogramma",
                color = IrisColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Chiudi pannello EXIF",
                    tint = IrisColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        ExifInspectorContent(
            asset = asset,
            decodedPhoto = decodedPhoto,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        )
    }
}

/**
 * Dark modal bottom sheet inspector for phones and narrow windows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExifBottomSheet(
    asset: PhotoAsset?,
    decodedPhoto: DecodedPhoto?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = IrisColors.GuideSidebarBg,
        contentColor = IrisColors.TextPrimary,
    ) {
        ExifInspectorContent(
            asset = asset,
            decodedPhoto = decodedPhoto,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
        )
    }
}

@Composable
private fun ExifInspectorContent(
    asset: PhotoAsset?,
    decodedPhoto: DecodedPhoto?,
    modifier: Modifier = Modifier,
) {
    val exif = decodedPhoto?.exif
    SelectionContainer {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Section 1: RGB Histogram
            SectionTitle("Istogramma RGB")
            HistogramView(histogram = decodedPhoto?.histogram)

            HorizontalDivider(color = IrisColors.BorderSubtle)

            // Section 2: Exposure & Optics
            SectionTitle("Esposizione & Ottica")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExifRow("Fotocamera", exif?.cameraModel ?: "—")
                ExifRow("Obiettivo", exif?.lensModel ?: "—")
                ExifRow(
                    "Lunghezza focale",
                    ExifSanitizer.formatFocalLength(exif?.focalLengthMm, exif?.focalLength35mm) ?: "—",
                )
                ExifRow("Tempo di scatto", exif?.shutterSpeed ?: "—")
                ExifRow("Diaframma", ExifSanitizer.formatAperture(exif?.aperture) ?: "—")
                ExifRow("ISO", exif?.iso?.toString() ?: "—")
            }

            HorizontalDivider(color = IrisColors.BorderSubtle)

            // Section 3: File & Color
            SectionTitle("File & Colore")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "File",
                        color = IrisColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = asset?.rawRef?.name ?: asset?.jpgRef?.name ?: asset?.stem ?: "—",
                            color = IrisColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (asset != null) {
                            val (fg, bg) = asset.kind.badgeColors()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(bg)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = asset.kind.badgeLabel(),
                                    color = fg,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                ExifRow("Profilo colore", exif?.colorProfile ?: "—")
                ExifRow(
                    "Risoluzione",
                    if (decodedPhoto != null && decodedPhoto.width > 0 && decodedPhoto.height > 0) {
                        "${decodedPhoto.width} × ${decodedPhoto.height} px"
                    } else {
                        "—"
                    },
                )
                ExifRow(
                    "Dimensione",
                    if (asset != null) ExifSanitizer.formatFileSize(asset.fileSizeBytes) else "—",
                )
                ExifRow("Data scatto", exif?.dateTaken ?: "—")
                ExifRow("Sorgente decodifica", decodedPhoto?.sourceLabel ?: "—")
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = IrisColors.AccentYellow,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.5.sp,
    )
}

@Composable
private fun ExifRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = IrisColors.TextSecondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = IrisColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
