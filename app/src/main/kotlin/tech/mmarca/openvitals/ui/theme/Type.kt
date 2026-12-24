package tech.mmarca.openvitals.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import tech.mmarca.openwatch.core.ui.R as CoreUiR

/**
 * Sofia Sans: open, slightly narrow letters, so a long translated label fits a half-width tile.
 * It covers Latin, Cyrillic and Greek; any other script falls back to the system font.
 */
internal val HavenFontFamily = FontFamily(
    Font(CoreUiR.font.sofia_sans_regular, FontWeight.Normal),
    Font(CoreUiR.font.sofia_sans_medium, FontWeight.Medium),
    Font(CoreUiR.font.sofia_sans_semibold, FontWeight.SemiBold),
    Font(CoreUiR.font.sofia_sans_bold, FontWeight.Bold),
)

/**
 * Every style claims its full line-height box, as Flutter's `Text` does.
 * Compose trims a lone line to its glyphs, which made every stacked-text
 * card ~9dp shorter than the design. Applied, with the font, through one helper.
 */
private val FullLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun TextStyle.withFullLineHeight(): TextStyle = copy(
    fontFamily = HavenFontFamily,
    lineHeightStyle = FullLineHeight,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
    ).withFullLineHeight(),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        fontFeatureSettings = "tnum",
    ).withFullLineHeight(),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ).withFullLineHeight(),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ).withFullLineHeight(),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ).withFullLineHeight(),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ).withFullLineHeight(),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ).withFullLineHeight(),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ).withFullLineHeight(),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ).withFullLineHeight(),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ).withFullLineHeight(),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ).withFullLineHeight(),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ).withFullLineHeight(),
)
