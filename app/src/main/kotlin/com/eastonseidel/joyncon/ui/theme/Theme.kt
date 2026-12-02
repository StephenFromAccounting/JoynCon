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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.AppTheme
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

// Status colours per mode.
private val YesDark = Color(0xFF2EE66B)
private val NoDark = Color(0xFFFF4554)
private val YesLight = Color(0xFF1E8E3E)
private val NoLight = Color(0xFFC5221F)

private fun palette(theme: AppTheme, light: Boolean): Palette = when (theme) {
    // Windows 8 Metro: flat squares, Metro blue / red.
    AppTheme.METRO12 -> if (light) Palette(
        Color(0xFF1BA1E2), Color(0xFFFF6A4D), Color(0xFFF2F2F2), Color(0xFFFFFFFF), Color(0xFFEAEAEA), Color(0xFFE0E0E0),
        JoyConColors(Color(0xFF0072C6), Color(0xFFC41400), YesLight, NoLight),
    ) else Palette(
        Color(0xFF0072C6), Color(0xFFE51400), Color(0xFF1D1D1D), Color(0xFF252525), Color(0xFF2E2E2E), Color(0xFF383838),
        JoyConColors(Color(0xFF1BA1E2), Color(0xFFFF6A4D), Color(0xFF60A917), Color(0xFFFF6A4D)),
    )
    // Windows 11: soft accents, Mica-style backgrounds.
    AppTheme.METRO21 -> if (light) Palette(
        Color(0xFF4CC2FF), Color(0xFFFF99A4), Color(0xFFF3F3F3), Color(0xFFFBFBFB), Color(0xFFF0F0F0), Color(0xFFE5E5E5),
        JoyConColors(Color(0xFF0067C0), Color(0xFFC42B1C), YesLight, NoLight),
    ) else Palette(
        Color(0xFF0067C0), Color(0xFFC42B1C), Color(0xFF202020), Color(0xFF2B2B2B), Color(0xFF323232), Color(0xFF3A3A3A),
        JoyConColors(Color(0xFF4CC2FF), Color(0xFFFF99A4), Color(0xFF6CCB5F), Color(0xFFFF99A4)),
    )
    AppTheme.SWITCH_NEON -> if (light) Palette(
        Color(0xFF00C3E3), Color(0xFFFF4554), Color(0xFFF2F2F2), Color(0xFFFFFFFF), Color(0xFFEAEAEA), Color(0xFFE0E0E0),
        JoyConColors(Color(0xFF00789A), Color(0xFFD62839), YesLight, NoLight),
    ) else Palette(
        Color(0xFF00789A), Color(0xFFD62839), Color(0xFF1E1E1E), Color(0xFF262626), Color(0xFF323232), Color(0xFF3C3C3C),
        JoyConColors(Color(0xFF00C3E3), Color(0xFFFF4554), YesDark, NoDark),
    )
    AppTheme.SWITCH_SPLAT -> if (light) Palette(
        Color(0xFF1EDC00), Color(0xFFFF3278), Color(0xFFF5F5F5), Color(0xFFFFFFFF), Color(0xFFECECEC), Color(0xFFE2E2E2),
        JoyConColors(Color(0xFF187A00), Color(0xFFD1205F), YesLight, NoLight),
    ) else Palette(
        Color(0xFF187A00), Color(0xFFD1205F), Color(0xFF111111), Color(0xFF1B1B1B), Color(0xFF262626), Color(0xFF303030),
        JoyConColors(Color(0xFF1EDC00), Color(0xFFFF3278), YesDark, NoDark),
    )
    // Dark = true black for OLED; light = paper white.
    AppTheme.OLED -> if (light) Palette(
        Color(0xFF00C3E3), Color(0xFFFF4554), Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFFF2F2F2), Color(0xFFE8E8E8),
        JoyConColors(Color(0xFF00789A), Color(0xFFD62839), YesLight, NoLight),
    ) else Palette(
        Color(0xFF00789A), Color(0xFFD62839), Color.Black, Color(0xFF0A0A0A), Color(0xFF121212), Color(0xFF1A1A1A),
        JoyConColors(Color(0xFF00C3E3), Color(0xFFFF4554), YesDark, NoDark),
    )
    // The Legend of Zelda: Hylian green, Triforce gold; forest night (dark) or parchment (light).
    AppTheme.HYRULE -> if (light) Palette(
        Color(0xFF5DBB63), Color(0xFFE0B94A), Color(0xFFF3F1E6), Color(0xFFFBF9F0), Color(0xFFEDE9D8), Color(0xFFE3DEC8),
        JoyConColors(Color(0xFF2F7A33), Color(0xFF8C6410), YesLight, NoLight),
    ) else Palette(
        Color(0xFF2F7A33), Color(0xFF8C6410), Color(0xFF0F1A14), Color(0xFF16241B), Color(0xFF1E3125), Color(0xFF263D2E),
        JoyConColors(Color(0xFF5DBB63), Color(0xFFE0B94A), Color(0xFF5DBB63), Color(0xFFD9534F)),
    )
    // Steam client: navy/charcoal, Steam blue and the green "Play" button.
    AppTheme.STEAM -> if (light) Palette(
        Color(0xFF66C0F4), Color(0xFFA4D007), Color(0xFFE9EEF3), Color(0xFFFFFFFF), Color(0xFFDDE6EE), Color(0xFFCFDCE7),
        JoyConColors(Color(0xFF1A73C9), Color(0xFF4C7A1E), YesLight, NoLight),
    ) else Palette(
        Color(0xFF1A73C9), Color(0xFF4C7A1E), Color(0xFF171A21), Color(0xFF1B2838), Color(0xFF2A3F5A), Color(0xFF2F4B66),
        JoyConColors(Color(0xFF66C0F4), Color(0xFFA4D007), Color(0xFFA4D007), Color(0xFFFF5C5C)),
    )
    // Xbox One dashboard: black/graphite tiles, Xbox green; A-green / B-red as the Joy-Con colours.
    AppTheme.XBOX_ONE -> if (light) Palette(
        Color(0xFF6CC24A), Color(0xFFFF6B6B), Color(0xFFF2F2F2), Color(0xFFFFFFFF), Color(0xFFE6E6E6), Color(0xFFDADADA),
        JoyConColors(Color(0xFF107C10), Color(0xFFC50F1F), YesLight, NoLight),
    ) else Palette(
        Color(0xFF107C10), Color(0xFFC50F1F), Color(0xFF101010), Color(0xFF1A1A1A), Color(0xFF262626), Color(0xFF303030),
        JoyConColors(Color(0xFF52B043), Color(0xFFFF5C5C), Color(0xFF52B043), Color(0xFFFF5C5C)),
    )
    // Xbox 360 dashboard: lime green glow and Y-button amber; silver in light mode.
    AppTheme.XBOX_360 -> if (light) Palette(
        Color(0xFF8CD43B), Color(0xFFF6C343), Color(0xFFE8EBE6), Color(0xFFF7F7F7), Color(0xFFE0E4DD), Color(0xFFD4D9CF),
        JoyConColors(Color(0xFF2E7D11), Color(0xFFB35C00), YesLight, NoLight),
    ) else Palette(
        Color(0xFF2E7D11), Color(0xFFB35C00), Color(0xFF0F1A0A), Color(0xFF172612), Color(0xFF1F3318), Color(0xFF28401F),
        JoyConColors(Color(0xFF8CD43B), Color(0xFFF6C343), Color(0xFF8CD43B), Color(0xFFFF6B6B)),
    )
    // PS1: light-grey console, the four logo colours (red / yellow / teal / blue), boxy 90s corners.
    AppTheme.PS1 -> if (light) Palette(
        Color(0xFFF3C300), Color(0xFF4FC3B5), Color(0xFFD6D6D2), Color(0xFFE6E6E2), Color(0xFFCACAC5), Color(0xFFBDBDB8),
        JoyConColors(Color(0xFF2E3192), Color(0xFFB0002A), YesLight, NoLight),
    ) else Palette(
        Color(0xFF2E3192), Color(0xFFB0002A), Color(0xFF1A1A1C), Color(0xFF242427), Color(0xFF2E2E32), Color(0xFF38383C),
        JoyConColors(Color(0xFF8C8FFF), Color(0xFFFF5A6E), YesDark, NoDark),
    )
    // PS2: black console, deep "PS2 blue", hard square edges.
    AppTheme.PS2 -> if (light) Palette(
        Color(0xFF7FB2FF), Color(0xFFB8BCC8), Color(0xFFE4E7EE), Color(0xFFF2F4F8), Color(0xFFD9DDE6), Color(0xFFCDD2DD),
        JoyConColors(Color(0xFF00439C), Color(0xFF3A3F4B), YesLight, NoLight),
    ) else Palette(
        Color(0xFF00439C), Color(0xFF4A4F63), Color(0xFF05070D), Color(0xFF0D1220), Color(0xFF151C30), Color(0xFF1E2740),
        JoyConColors(Color(0xFF4D8BFF), Color(0xFFA9AFC2), YesDark, NoDark),
    )
    // PS3: XMB, piano black with a blue wave (dark) or the silver XMB (light), glossy rounded corners.
    AppTheme.PS3 -> if (light) Palette(
        Color(0xFF8EC5FF), Color(0xFFFF9C9C), Color(0xFFE9ECF1), Color(0xFFF7F8FA), Color(0xFFDDE2E9), Color(0xFFD0D6DF),
        JoyConColors(Color(0xFF1F5FA8), Color(0xFFA8001E), YesLight, NoLight),
    ) else Palette(
        Color(0xFF1F5FA8), Color(0xFFA8001E), Color(0xFF07090F), Color(0xFF12151F), Color(0xFF1C2130), Color(0xFF262C3E),
        JoyConColors(Color(0xFF6FA8FF), Color(0xFFFF5C6C), YesDark, NoDark),
    )
    // PS4: PlayStation blue home screen; DualShock 4 cross-blue / circle-red, small corners.
    AppTheme.PS4 -> if (light) Palette(
        Color(0xFF7BB7FF), Color(0xFFFF9A9E), Color(0xFFE8EEF7), Color(0xFFF7F9FC), Color(0xFFDCE5F2), Color(0xFFCFDBEC),
        JoyConColors(Color(0xFF00439C), Color(0xFFB8323A), YesLight, NoLight),
    ) else Palette(
        Color(0xFF0060C0), Color(0xFFB8323A), Color(0xFF001A4D), Color(0xFF00245F), Color(0xFF0A3175), Color(0xFF143C88),
        JoyConColors(Color(0xFF7BA7D8), Color(0xFFFF7A7E), Color(0xFF3DBA9B), Color(0xFFFF7A7E)),
    )
    // PS5: white / black DualSense two-tone, PS blue accent, big pill corners.
    AppTheme.PS5 -> if (light) Palette(
        Color(0xFF8CC0FF), Color(0xFFD9DBE0), Color(0xFFF5F6F8), Color(0xFFFFFFFF), Color(0xFFECEEF2), Color(0xFFE2E5EA),
        JoyConColors(Color(0xFF0062C9), Color(0xFF4A4A55), YesLight, NoLight),
    ) else Palette(
        Color(0xFF0062C9), Color(0xFF4A4A55), Color(0xFF0D0D0F), Color(0xFF17171B), Color(0xFF212126), Color(0xFF2B2B31),
        JoyConColors(Color(0xFF4DA3FF), Color(0xFFC9CBD2), YesDark, NoDark),
    )
}

// Shapes() takes CornerBasedShape, so "square" is a 0 dp rounded corner (RectangleShape isn't one).
private val Square = RoundedCornerShape(0.dp)
private val SquareShapes = Shapes(extraSmall = Square, small = Square, medium = Square, large = Square, extraLarge = Square)
private val MicaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(4.dp), medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp), extraLarge = RoundedCornerShape(12.dp),
)
private val DefaultShapes = Shapes()
private val SteamShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp), small = RoundedCornerShape(2.dp), medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(4.dp), extraLarge = RoundedCornerShape(6.dp),
)
private fun corners(xs: Int, s: Int, m: Int, l: Int, xl: Int) = Shapes(
    extraSmall = RoundedCornerShape(xs.dp), small = RoundedCornerShape(s.dp), medium = RoundedCornerShape(m.dp),
    large = RoundedCornerShape(l.dp), extraLarge = RoundedCornerShape(xl.dp),
)
private val Ps1Shapes = corners(2, 2, 2, 3, 4)
private val Ps3Shapes = corners(8, 10, 12, 14, 16)
private val Ps4Shapes = corners(3, 4, 4, 6, 8)
private val Ps5Shapes = corners(12, 16, 20, 24, 28)
private val DefaultType = Typography()

/** Metro: thin, large headings like the Windows 8 / 11 start screens. */
private val MetroType = DefaultType.copy(
    headlineLarge = DefaultType.headlineLarge.copy(fontWeight = FontWeight.Light),
    headlineMedium = DefaultType.headlineMedium.copy(fontWeight = FontWeight.Light),
    headlineSmall = DefaultType.headlineSmall.copy(fontWeight = FontWeight.Light),
    titleLarge = DefaultType.titleLarge.copy(fontWeight = FontWeight.Light),
)

private fun flat(c: Color) = Brush.verticalGradient(listOf(c, c))

private fun style(theme: AppTheme, p: Palette, light: Boolean): ThemeStyle = when (theme) {
    AppTheme.METRO12 -> ThemeStyle(true, RectangleShape, p.high, flat(p.bg), light)
    AppTheme.METRO21 -> ThemeStyle(
        false, RoundedCornerShape(4.dp),
        if (light) Color(0xB3FFFFFF) else Color(0x14FFFFFF),
        if (light) Brush.linearGradient(listOf(Color(0xFFE8EEF5), Color(0xFFF3F3F3), Color(0xFFF2ECEF)))
        else Brush.linearGradient(listOf(Color(0xFF1B2733), Color(0xFF202020), Color(0xFF2A2026))),
        light,
    )
    AppTheme.STEAM -> ThemeStyle(
        false, RoundedCornerShape(3.dp), p.high,
        if (light) Brush.verticalGradient(listOf(Color(0xFFF2F6F9), Color(0xFFE2EAF1)))
        else Brush.verticalGradient(listOf(Color(0xFF1B2838), Color(0xFF171A21))),
        light,
    )
    AppTheme.XBOX_ONE -> ThemeStyle(true, RectangleShape, p.high, flat(p.bg), light)
    AppTheme.XBOX_360 -> ThemeStyle(
        false, RoundedCornerShape(50), p.high,
        if (light) Brush.verticalGradient(listOf(Color(0xFFF4F6F2), Color(0xFFDCE5D3)))
        else Brush.radialGradient(listOf(Color(0xFF2A4A16), Color(0xFF0F1A0A))),
        light,
    )
    AppTheme.PS1 -> ThemeStyle(false, RoundedCornerShape(2.dp), p.high, flat(p.bg), light)
    AppTheme.PS2 -> ThemeStyle(
        true, RectangleShape, p.high,
        if (light) Brush.verticalGradient(listOf(Color(0xFFEEF1F7), Color(0xFFD6DCE8)))
        else Brush.radialGradient(listOf(Color(0xFF0A2A66), Color(0xFF05070D))),
        light,
    )
    AppTheme.PS3 -> ThemeStyle(
        false, RoundedCornerShape(50), p.high,
        if (light) Brush.linearGradient(listOf(Color(0xFFF4F6F9), Color(0xFFDCE2EA), Color(0xFFEDEFF3)))
        else Brush.linearGradient(listOf(Color(0xFF07090F), Color(0xFF14284A), Color(0xFF07090F))),
        light,
    )
    AppTheme.PS4 -> ThemeStyle(
        false, RoundedCornerShape(4.dp), p.high,
        if (light) Brush.verticalGradient(listOf(Color(0xFFF2F6FC), Color(0xFFDCE6F4)))
        else Brush.verticalGradient(listOf(Color(0xFF003791), Color(0xFF001A4D))),
        light,
    )
    AppTheme.PS5 -> ThemeStyle(false, RoundedCornerShape(50), p.high, flat(p.bg), light)
    else -> ThemeStyle(false, RoundedCornerShape(50), p.high, flat(p.bg), light)
}

@Composable
fun JoynConTheme(content: @Composable () -> Unit) {
    val theme by AppPrefs.theme.collectAsState()
    val mode by AppPrefs.mode.collectAsState()
    val light = when (mode) {
        ThemeMode.LIGHT -> true
        ThemeMode.DARK -> false
        ThemeMode.SYSTEM -> !isSystemInDarkTheme()
    }
    val p = palette(theme, light)
    val shapes = when (theme) {
        AppTheme.METRO12, AppTheme.XBOX_ONE -> SquareShapes
        AppTheme.METRO21 -> MicaShapes
        AppTheme.STEAM -> SteamShapes
        AppTheme.PS1 -> Ps1Shapes
        AppTheme.PS2 -> SquareShapes
        AppTheme.PS3 -> Ps3Shapes
        AppTheme.PS4 -> Ps4Shapes
        AppTheme.PS5 -> Ps5Shapes
        else -> DefaultShapes
    }
    val type = if (theme == AppTheme.METRO12 || theme == AppTheme.METRO21 || theme == AppTheme.XBOX_ONE) MetroType else DefaultType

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

    CompositionLocalProvider(LocalJoyConColors provides p.jc, LocalThemeStyle provides style(theme, p, light)) {
        MaterialTheme(colorScheme = scheme(p, light), shapes = shapes, typography = type, content = content)
    }
}

/** The two Joy-Con colours of [theme], for the swatches on the Themes screen. */
fun themeSwatch(theme: AppTheme, light: Boolean): Pair<Color, Color> =
    palette(theme, light).jc.let { it.left to it.right }
