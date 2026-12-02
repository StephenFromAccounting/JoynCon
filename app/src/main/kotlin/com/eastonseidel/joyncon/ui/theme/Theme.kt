package com.eastonseidel.joyncon.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.AppTheme

/** Joy-Con half colours plus the yes/no status colours for the active theme. */
data class JoyConColors(val left: Color, val right: Color, val yes: Color, val no: Color)

/** Non-colour look of a theme: corner style, card fill, window background. */
data class ThemeStyle(
    val square: Boolean,
    val buttonShape: Shape,
    /** Card fill. Translucent for Mica so the background tint shows through. */
    val cardColor: Color,
    /** Window background; a gradient for Mica, a flat colour otherwise. */
    val background: Brush,
)

private val LightOn = Color(0xFF2EE66B)
private val LightOff = Color(0xFFFF4554)

val LocalJoyConColors = staticCompositionLocalOf { JoyConColors(Color(0xFF00C3E3), Color(0xFFFF4554), LightOn, LightOff) }
val LocalThemeStyle = staticCompositionLocalOf {
    ThemeStyle(false, RoundedCornerShape(50), Color(0xFF3C3C3C), Brush.verticalGradient(listOf(Color(0xFF1E1E1E), Color(0xFF1E1E1E))))
}

/** Dark scheme with white text everywhere. [left]/[right] are button fills, picked for >= 4.5:1 contrast with white; every surface slot is set so no default purple tint leaks in. */
private fun scheme(left: Color, right: Color, bg: Color, surface: Color, high: Color, highest: Color): ColorScheme =
    darkColorScheme(
        primary = left,
        onPrimary = Color.White,
        primaryContainer = left,
        onPrimaryContainer = Color.White,
        secondary = right,
        onSecondary = Color.White,
        secondaryContainer = right,
        onSecondaryContainer = Color.White,
        tertiary = right,
        onTertiary = Color.White,
        background = bg,
        onBackground = Color.White,
        surface = surface,
        onSurface = Color.White,
        surfaceVariant = high,
        onSurfaceVariant = Color.White,
        surfaceTint = Color.Transparent,
        surfaceBright = highest,
        surfaceDim = bg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = high,
        surfaceContainerHighest = highest,
        inverseSurface = Color.White,
        inverseOnSurface = bg,
        outline = Color(0xFF8A8A8A),
        outlineVariant = Color(0xFF4A4A4A),
        error = Color(0xFFFF6B6B),
        onError = Color.White,
        errorContainer = Color(0xFF8C1D1D),
        onErrorContainer = Color.White,
    )

private fun flat(c: Color) = Brush.verticalGradient(listOf(c, c))

private class ThemeSpec(val colors: ColorScheme, val joyCon: JoyConColors, val style: ThemeStyle, val shapes: Shapes, val typography: Typography)

// Shapes() takes CornerBasedShape, so "square" is a 0 dp rounded corner (RectangleShape isn't one).
private val Square = RoundedCornerShape(0.dp)
private val SquareShapes = Shapes(extraSmall = Square, small = Square, medium = Square, large = Square, extraLarge = Square)
private val MicaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(4.dp), medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp), extraLarge = RoundedCornerShape(12.dp),
)
private val DefaultShapes = Shapes()
private val DefaultType = Typography()

/** Metro: thin, large headings like the Windows 8 / 11 start screens. */
private val MetroType = DefaultType.copy(
    headlineLarge = DefaultType.headlineLarge.copy(fontWeight = FontWeight.Light),
    headlineMedium = DefaultType.headlineMedium.copy(fontWeight = FontWeight.Light),
    headlineSmall = DefaultType.headlineSmall.copy(fontWeight = FontWeight.Light),
    titleLarge = DefaultType.titleLarge.copy(fontWeight = FontWeight.Light),
)

private fun spec(theme: AppTheme): ThemeSpec = when (theme) {
    // Windows 8 Metro: flat squares, Metro blue / red tiles on charcoal.
    AppTheme.METRO12 -> {
        val l = Color(0xFF1BA1E2); val r = Color(0xFFE51400); val bg = Color(0xFF1D1D1D)
        ThemeSpec(
            scheme(Color(0xFF0072C6), r, bg, Color(0xFF252525), Color(0xFF2E2E2E), Color(0xFF383838)),
            JoyConColors(l, r, Color(0xFF60A917), r),
            ThemeStyle(true, RectangleShape, Color(0xFF2E2E2E), flat(bg)),
            SquareShapes, MetroType,
        )
    }
    // Windows 11: small radii, translucent cards over a tinted gradient (Mica-style).
    AppTheme.METRO21 -> {
        val l = Color(0xFF0067C0); val r = Color(0xFFC42B1C); val bg = Color(0xFF202020)
        ThemeSpec(
            scheme(l, r, bg, Color(0xFF2B2B2B), Color(0xFF323232), Color(0xFF3A3A3A)),
            JoyConColors(Color(0xFF4CC2FF), Color(0xFFFF99A4), Color(0xFF6CCB5F), Color(0xFFFF99A4)),
            ThemeStyle(
                false, RoundedCornerShape(4.dp), Color(0x14FFFFFF),
                Brush.linearGradient(listOf(Color(0xFF1B2733), Color(0xFF202020), Color(0xFF2A2026))),
            ),
            MicaShapes, MetroType,
        )
    }
    AppTheme.SWITCH_NEON -> {
        val l = Color(0xFF00C3E3); val r = Color(0xFFFF4554); val bg = Color(0xFF1E1E1E)
        ThemeSpec(
            scheme(Color(0xFF00789A), Color(0xFFD62839), bg, Color(0xFF262626), Color(0xFF323232), Color(0xFF3C3C3C)),
            JoyConColors(l, r, LightOn, LightOff),
            ThemeStyle(false, RoundedCornerShape(50), Color(0xFF323232), flat(bg)),
            DefaultShapes, DefaultType,
        )
    }
    AppTheme.SWITCH_SPLAT -> {
        val l = Color(0xFF1EDC00); val r = Color(0xFFFF3278); val bg = Color(0xFF111111)
        ThemeSpec(
            scheme(Color(0xFF187A00), Color(0xFFD1205F), bg, Color(0xFF1B1B1B), Color(0xFF262626), Color(0xFF303030)),
            JoyConColors(l, r, LightOn, LightOff),
            ThemeStyle(false, RoundedCornerShape(50), Color(0xFF262626), flat(bg)),
            DefaultShapes, DefaultType,
        )
    }
    // True black for OLED panels (black pixels are switched off).
    AppTheme.OLED -> {
        val l = Color(0xFF00C3E3); val r = Color(0xFFFF4554); val bg = Color.Black
        ThemeSpec(
            scheme(Color(0xFF00789A), Color(0xFFD62839), bg, Color(0xFF0A0A0A), Color(0xFF121212), Color(0xFF1A1A1A)),
            JoyConColors(l, r, LightOn, LightOff),
            ThemeStyle(false, RoundedCornerShape(50), Color(0xFF121212), flat(bg)),
            DefaultShapes, DefaultType,
        )
    }
    // The Legend of Zelda: Hylian green, Triforce gold, deep forest background.
    AppTheme.HYRULE -> {
        val l = Color(0xFF3E8E41); val r = Color(0xFFB8892B); val bg = Color(0xFF0F1A14)
        ThemeSpec(
            scheme(Color(0xFF2F7A33), Color(0xFF8C6410), bg, Color(0xFF16241B), Color(0xFF1E3125), Color(0xFF263D2E)),
            JoyConColors(Color(0xFF5DBB63), Color(0xFFE0B94A), Color(0xFF5DBB63), Color(0xFFD9534F)),
            ThemeStyle(false, RoundedCornerShape(50), Color(0xFF1E3125), flat(bg)),
            DefaultShapes, DefaultType,
        )
    }
}

@Composable
fun JoynConTheme(content: @Composable () -> Unit) {
    val theme by AppPrefs.theme.collectAsState()
    val s = spec(theme)
    CompositionLocalProvider(LocalJoyConColors provides s.joyCon, LocalThemeStyle provides s.style) {
        MaterialTheme(colorScheme = s.colors, shapes = s.shapes, typography = s.typography, content = content)
    }
}
