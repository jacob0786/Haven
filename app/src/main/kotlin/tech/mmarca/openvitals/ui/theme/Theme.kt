package tech.mmarca.openvitals.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import tech.mmarca.openvitals.domain.preferences.AppThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = HarbourLight,
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0E4A42),
    onPrimaryContainer = Color(0xFFB9E6DD),
    secondary = Color(0xFFB2CCC6),
    onSecondary = Color(0xFF1D3531),
    secondaryContainer = Color(0xFF2B423E),
    onSecondaryContainer = Color(0xFFCEE8E2),
    tertiary = LanternLight,
    onTertiary = Color(0xFF442B00),
    tertiaryContainer = Color(0xFF5E3F05),
    onTertiaryContainer = Color(0xFFFFDDB0),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onError = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6),
    // background == surface, as M3 prescribes; a darker value made every card float.
    background = GroundDark,
    onBackground = Color(0xFFE1EAE8),
    surface = GroundDark,
    onSurface = Color(0xFFE1EAE8),
    surfaceVariant = Color(0xFF364441),
    onSurfaceVariant = Color(0xFFB7C9C5),
    outline = Color(0xFF82938F),
    outlineVariant = Color(0xFF364441),
    surfaceContainerLowest = Color(0xFF0A100F),
    surfaceContainerLow = Color(0xFF141E1C),
    surfaceContainer = CardDark,
    surfaceContainerHigh = Color(0xFF24302E),
    surfaceContainerHighest = Color(0xFF2F3C39),
)

/** White cards on a tinted ground, so a card reads as a thing and an accent keeps its contrast. */
private val LightColorScheme = lightColorScheme(
    primary = HarbourDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9E6DD),
    onPrimaryContainer = Color(0xFF0B3B36),
    secondary = Color(0xFF48605B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E6E1),
    onSecondaryContainer = Color(0xFF16302B),
    tertiary = LanternDeep,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB0),
    onTertiaryContainer = Color(0xFF2A1800),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onError = Color.White,
    onErrorContainer = Color(0xFF410002),
    background = GroundLight,
    onBackground = Color(0xFF101E1C),
    surface = GroundLight,
    onSurface = Color(0xFF101E1C),
    surfaceVariant = Color(0xFFD9E4E1),
    onSurfaceVariant = Color(0xFF3F4F4C),
    outline = Color(0xFF6A7C78),
    outlineVariant = Color(0xFFC3D1CE),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7FAF9),
    surfaceContainer = CardLight,
    surfaceContainerHigh = Color(0xFFE5EDEB),
    surfaceContainerHighest = Color(0xFFDBE6E3),
)

/** The shape scale, one name per [Radii] step. `medium` is the 12dp card corner. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radii.xs),
    small = RoundedCornerShape(Radii.sm),
    medium = RoundedCornerShape(Radii.md),
    large = RoundedCornerShape(Radii.lg),
    extraLarge = RoundedCornerShape(Radii.xl),
)

@Composable
fun OpenVitalsTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemInDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemInDarkTheme
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK,
        AppThemeMode.AMOLED -> true
    }
    val colorScheme = when {
        themeMode == AppThemeMode.AMOLED -> {
            val baseColorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                dynamicDarkColorScheme(LocalContext.current)
            } else {
                DarkColorScheme
            }
            baseColorScheme.toAmoledColorScheme()
        }
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    // Resolved once, so every screen reads the same answer.
    val reducedMotion = !animatorsEnabled()

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

private fun ColorScheme.toAmoledColorScheme(): ColorScheme =
    copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF030303),
        surfaceContainer = Color(0xFF080808),
        surfaceContainerHigh = Color(0xFF101010),
        surfaceContainerHighest = Color(0xFF181818),
        surfaceVariant = Color(0xFF242424),
        outlineVariant = Color(0xFF3A3A3A),
    )

/** Whether the running scheme is the AMOLED one, told from its defining property. */
@Composable
fun isAmoledColorScheme(): Boolean {
    val colorScheme = MaterialTheme.colorScheme
    return colorScheme.background == Color.Black && colorScheme.surface == Color.Black
}

@Composable
fun accentSurfaceContainerColor(
    accentColor: Color,
    amoledAlpha: Float = 0.10f,
    fallback: Color? = null,
): Color =
    if (isAmoledColorScheme()) {
        accentColor.copy(alpha = amoledAlpha).compositeOver(Color.Black)
    } else {
        fallback ?: MaterialTheme.colorScheme.surfaceContainer
    }
