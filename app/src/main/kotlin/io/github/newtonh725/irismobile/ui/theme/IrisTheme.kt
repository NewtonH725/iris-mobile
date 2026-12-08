package io.github.newtonh725.irismobile.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.newtonh725.irismobile.core.model.AssetKind

object IrisColors {
    val CanvasBg = Color(0xFF121212)
    val SurfaceCard = Color(0xFF1C1C1E)
    val GuideSidebarBg = Color(0xFF18181A)
    val HistogramBg = Color(0xFF141416)

    val AccentYellow = Color(0xFFFFC107)
    val AccentHover = Color(0xFFFFB300)
    val AccentPressed = Color(0xFFFFA000)
    val OnAccent = Color(0xFF121212)

    val PickedGreen = Color(0xFF22C55E)
    val PickedText = Color(0xFF052E16)
    val RejectedRed = Color(0xFFEF4444)
    const val RejectedAlpha = 0.45f

    val BadgeRawPlusJpgText = Color(0xFF93C5FD)
    val BadgeRawPlusJpgBg = Color(0xFF3B82F6).copy(alpha = 0.24f)
    val BadgeRawText = Color(0xFFFFC107)
    val BadgeRawBg = Color(0xFFFFC107).copy(alpha = 0.20f)
    val BadgeJpgText = Color(0xFF86EFAC)
    val BadgeJpgBg = Color(0xFF22C55E).copy(alpha = 0.20f)

    val HistRed = Color(0xFFEF4444).copy(alpha = 0.36f)
    val HistGreen = Color(0xFF22C55E).copy(alpha = 0.36f)
    val HistBlue = Color(0xFF3B82F6).copy(alpha = 0.36f)
    val HistLuma = Color(0xFFFFFFFF).copy(alpha = 0.78f)

    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val BorderSubtle = Color(0xFFFFFFFF).copy(alpha = 0.10f)
    val PillBg = Color(0xFF1C1C1E).copy(alpha = 0.88f)
}

private val IrisDarkColorScheme = darkColorScheme(
    primary = IrisColors.AccentYellow,
    onPrimary = IrisColors.OnAccent,
    secondary = IrisColors.AccentHover,
    onSecondary = IrisColors.OnAccent,
    background = IrisColors.CanvasBg,
    onBackground = IrisColors.TextPrimary,
    surface = IrisColors.SurfaceCard,
    onSurface = IrisColors.TextPrimary,
    surfaceVariant = IrisColors.GuideSidebarBg,
    onSurfaceVariant = IrisColors.TextSecondary,
    error = IrisColors.RejectedRed,
    onError = Color.White,
    outline = Color(0xFF3F3F46),
)

@Composable
fun IrisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IrisDarkColorScheme,
        content = content,
    )
}

fun AssetKind.badgeLabel(): String = when (this) {
    AssetKind.RAW_PLUS_JPG -> "RAW+JPG"
    AssetKind.RAW_ONLY -> "RAW"
    AssetKind.JPG_ONLY -> "JPG"
}

fun AssetKind.badgeColors(): Pair<Color, Color> = when (this) {
    AssetKind.RAW_PLUS_JPG -> IrisColors.BadgeRawPlusJpgText to IrisColors.BadgeRawPlusJpgBg
    AssetKind.RAW_ONLY -> IrisColors.BadgeRawText to IrisColors.BadgeRawBg
    AssetKind.JPG_ONLY -> IrisColors.BadgeJpgText to IrisColors.BadgeJpgBg
}
