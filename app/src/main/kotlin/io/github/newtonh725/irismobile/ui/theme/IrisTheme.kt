package io.github.newtonh725.irismobile.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.newtonh725.irismobile.core.model.AssetKind

object IrisColors {
    // Surfaces
    val CanvasBg = Color(0xFF121212)
    val SurfacePanel = Color(0xFF18181A)
    val GuideSidebarBg = SurfacePanel
    val SurfaceCard = Color(0xFF1E1E22)
    val SurfaceControl = Color(0xFF28282E)
    val SurfaceSubtle = Color(0xFF161618)
    val HistogramBg = Color(0xFF141416)

    // Glass & Scrims
    val OverlayGlass = Color(0xE01C1C1E)
    val PillBg = OverlayGlass
    val OverlayGlassDense = Color(0xF01C1C1E)
    val ScrimTopStart = Color(0xCC121212)
    val ScrimTopMid = Color(0x66121212)
    val ScrimBadge = Color(0xD9121212)

    // Accents & Semantics
    val AccentYellow = Color(0xFFFFC107)
    val AccentHover = Color(0xFFFFB300)
    val AccentPressed = Color(0xFFFFA000)
    val OnAccent = Color(0xFF121212)

    val PickedGreen = Color(0xFF22C55E)
    val PickedText = Color(0xFF052E16)
    val FeedbackPickedBg = Color(0xEE112D1E)

    val TargetCyan = Color(0xFF38BDF8)
    val TargetText = Color(0xFF082F49)

    val RejectedRed = Color(0xFFEF4444)
    val FeedbackRejectedBg = Color(0xEE381215)
    const val RejectedAlpha = 0.45f

    // Unified Format Badges (fg, bg, border)
    val BadgeRawPlusJpgText = Color(0xFF93C5FD)
    val BadgeRawPlusJpgBg = Color(0xE6172554)
    val BadgeRawPlusJpgBorder = Color(0x6660A5FA)

    val BadgeRawText = Color(0xFFFCD34D)
    val BadgeRawBg = Color(0xE63B2A06)
    val BadgeRawBorder = Color(0x66FBBF24)

    val BadgeJpgText = Color(0xFF86EFAC)
    val BadgeJpgBg = Color(0xE60E321E)
    val BadgeJpgBorder = Color(0x664ADE80)

    // Histogram
    val HistRed = Color(0xFFEF4444).copy(alpha = 0.36f)
    val HistGreen = Color(0xFF22C55E).copy(alpha = 0.36f)
    val HistBlue = Color(0xFF3B82F6).copy(alpha = 0.36f)
    val HistLuma = Color(0xFFFFFFFF).copy(alpha = 0.78f)

    // Text & Borders
    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)
    val BorderSubtle = Color(0xFFFFFFFF).copy(alpha = 0.12f)
    val BorderStrong = Color(0xFFFFFFFF).copy(alpha = 0.22f)
}

object IrisTextStyles {
    const val TABULAR_NUMS = "tnum"

    val Counter = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = TABULAR_NUMS,
    )

    val ExifValue = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = TABULAR_NUMS,
    )

    val PillNumeric = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = TABULAR_NUMS,
    )
}

val IrisShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val IrisTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        color = IrisColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = IrisColors.TextPrimary,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = IrisColors.TextPrimary,
    ),
    bodyLarge = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = IrisColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = IrisColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        color = IrisColors.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = IrisTextStyles.TABULAR_NUMS,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = IrisTextStyles.TABULAR_NUMS,
    ),
)

private val IrisDarkColorScheme = darkColorScheme(
    primary = IrisColors.AccentYellow,
    onPrimary = IrisColors.OnAccent,
    secondary = IrisColors.AccentHover,
    onSecondary = IrisColors.OnAccent,
    background = IrisColors.CanvasBg,
    onBackground = IrisColors.TextPrimary,
    surface = IrisColors.SurfaceCard,
    onSurface = IrisColors.TextPrimary,
    surfaceVariant = IrisColors.SurfacePanel,
    onSurfaceVariant = IrisColors.TextSecondary,
    error = IrisColors.RejectedRed,
    onError = Color.White,
    outline = Color(0xFF3F3F46),
)

@Composable
fun IrisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IrisDarkColorScheme,
        typography = IrisTypography,
        shapes = IrisShapes,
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

fun AssetKind.badgeBorderColor(): Color = when (this) {
    AssetKind.RAW_PLUS_JPG -> IrisColors.BadgeRawPlusJpgBorder
    AssetKind.RAW_ONLY -> IrisColors.BadgeRawBorder
    AssetKind.JPG_ONLY -> IrisColors.BadgeJpgBorder
}
