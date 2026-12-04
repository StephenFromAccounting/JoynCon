package com.eastonseidel.joyncon.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.ThemeMode

/** Joy-Con half colours plus the yes/no status colours for the active theme + mode. */
data class JoyConColors(val left: Color, val right: Color, val yes: Color, val no: Color)

/** Non-colour look of a theme: corner style, card fill, window background. */
data class ThemeStyle(
    val square: Boolean,
    val buttonShape: Shape,
    /** Card fill. Translucent for Mica so the background tint shows through. */
    val cardColor: Color,
    /** Window background; a gradient for Mica, a flat colour otherwise. */
    val background: Brush,
    val isLight: Boolean,
)

val LocalJoyConColors = staticCompositionLocalOf {
    JoyConColors(Color(0xFF00C3E3), Color(0xFFFF4554), Color(0xFF2EE66B), Color(0xFFFF4554))
}
val LocalThemeStyle = staticCompositionLocalOf {
    ThemeStyle(false, RoundedCornerShape(50), Color(0xFF3C3C3C), Brush.verticalGradient(listOf(Color(0xFF1E1E1E), Color(0xFF1E1E1E))), false)
}

private val TextOnDark = Color.White
private val TextOnLight = Color(0xFF1A1A1A)

/**
 * One palette per theme and mode. [btnL]/[btnR] are button fills, chosen (and contrast-checked) so the
 * button text is readable: >= 4.5:1 with white in dark mode, >= 5:1 with #1A1A1A in light mode.
 * [jc] are the Joy-Con / status icon colours, >= 3:1 against that mode's background.
 */
private class Palette(
    val btnL: Color, val btnR: Color,
    val bg: Color, val surface: Color, val high: Color, val highest: Color,
    val jc: JoyConColors,
)

private fun scheme(p: Palette, light: Boolean): ColorScheme {
    val text = if (light) TextOnLight else TextOnDark
    val outline = if (light) Color(0xFF6E6E6E) else Color(0xFF8A8A8A)
    val outlineVariant = if (light) Color(0xFFC4C4C4) else Color(0xFF4A4A4A)
    val error = if (light) Color(0xFFB3261E) else Color(0xFFFF6B6B)
    val errorContainer = if (light) Color(0xFFF9DEDC) else Color(0xFF8C1D1D)
    // Every slot is set: text colour follows the mode, no default purple tint leaks in.
    return if (light) {
        lightColorScheme(
            primary = p.btnL, onPrimary = text, primaryContainer = p.btnL, onPrimaryContainer = text,
            secondary = p.btnR, onSecondary = text, secondaryContainer = p.btnR, onSecondaryContainer = text,
            tertiary = p.btnR, onTertiary = text,
            background = p.bg, onBackground = text, surface = p.surface, onSurface = text,
            surfaceVariant = p.high, onSurfaceVariant = text, surfaceTint = Color.Transparent,
            surfaceBright = p.surface, surfaceDim = p.highest,
            surfaceContainerLowest = Color.White, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
            surfaceContainerHigh = p.high, surfaceContainerHighest = p.highest,
            inverseSurface = Color(0xFF2B2B2B), inverseOnSurface = Color.White,
            outline = outline, outlineVariant = outlineVariant,
            error = error, onError = Color.White, errorContainer = errorContainer, onErrorContainer = text,
        )
    } else {
        darkColorScheme(
            primary = p.btnL, onPrimary = text, primaryContainer = p.btnL, onPrimaryContainer = text,
            secondary = p.btnR, onSecondary = text, secondaryContainer = p.btnR, onSecondaryContainer = text,
            tertiary = p.btnR, onTertiary = text,
            background = p.bg, onBackground = text, surface = p.surface, onSurface = text,
            surfaceVariant = p.high, onSurfaceVariant = text, surfaceTint = Color.Transparent,
            surfaceBright = p.highest, surfaceDim = p.bg,
            surfaceContainerLowest = p.bg, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
            surfaceContainerHigh = p.high, surfaceContainerHighest = p.highest,
            inverseSurface = Color.White, inverseOnSurface = p.bg,
            outline = outline, outlineVariant = outlineVariant,
            error = error, onError = Color.White, errorContainer = errorContainer, onErrorContainer = text,
        )
    }
}

/**
 * The only theme: Greyscale. Black, white and shades of grey, nothing else. Status is shown by the icon
 * (tick / cross) as well as the shade, so it still reads without colour.
 */
private fun palette(light: Boolean): Palette = if (light) Palette(
    btnL = Color(0xFFBDBDBD), btnR = Color(0xFFD6D6D6),
    bg = Color(0xFFF5F5F5), surface = Color(0xFFFFFFFF), high = Color(0xFFEBEBEB), highest = Color(0xFFE0E0E0),
    jc = JoyConColors(left = Color(0xFF424242), right = Color(0xFF757575), yes = Color(0xFF111111), no = Color(0xFF9E9E9E)),
) else Palette(
    btnL = Color(0xFF4A4A4A), btnR = Color(0xFF5E5E5E),
    bg = Color(0xFF000000), surface = Color(0xFF121212), high = Color(0xFF1E1E1E), highest = Color(0xFF2A2A2A),
    jc = JoyConColors(left = Color(0xFFE0E0E0), right = Color(0xFFBDBDBD), yes = Color(0xFFFFFFFF), no = Color(0xFF707070)),
)

private fun flat(c: Color) = Brush.verticalGradient(listOf(c, c))

@Composable
fun JoynConTheme(content: @Composable () -> Unit) {
    val mode by AppPrefs.mode.collectAsState()
    val light = when (mode) {
        ThemeMode.LIGHT -> true
        ThemeMode.DARK -> false
        ThemeMode.SYSTEM -> !isSystemInDarkTheme()
    }
    val p = palette(light)
    val shapes = Shapes()
    val type = Typography()

    // Status / navigation bar icons: dark icons on light themes, light icons on dark themes.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }

    CompositionLocalProvider(
        LocalJoyConColors provides p.jc,
        LocalThemeStyle provides ThemeStyle(false, RoundedCornerShape(50), p.high, flat(p.bg), light),
    ) {
        MaterialTheme(colorScheme = scheme(p, light), shapes = shapes, typography = type, content = content)
    }
}

