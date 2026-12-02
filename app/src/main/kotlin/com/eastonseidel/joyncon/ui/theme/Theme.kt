package com.eastonseidel.joyncon.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.AppTheme

/** Joy-Con half colours plus the yes/no light colours for the active theme. */
data class JoyConColors(val left: Color, val right: Color, val yes: Color, val no: Color)

// Official-ish Joy-Con colours.
private val NeonBlue = Color(0xFF00C3E3)
private val NeonRed = Color(0xFFFF4554)
private val NeonGreen = Color(0xFF1EDC00)
private val NeonPink = Color(0xFFFF3278)
private val LightOn = Color(0xFF2EE66B)
private val LightOff = Color(0xFFFF4554)

val LocalJoyConColors = staticCompositionLocalOf { JoyConColors(NeonBlue, NeonRed, LightOn, LightOff) }

/** Dark scheme with white text everywhere; every surface/container slot set so no default purple tint leaks in. */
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
        surfaceTint = left,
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

private val SwitchNeon = scheme(NeonBlue, NeonRed, Color(0xFF1E1E1E), Color(0xFF262626), Color(0xFF323232), Color(0xFF3C3C3C))
private val SwitchSplat = scheme(NeonGreen, NeonPink, Color(0xFF111111), Color(0xFF1B1B1B), Color(0xFF262626), Color(0xFF303030))

@Composable
fun JoynConTheme(content: @Composable () -> Unit) {
    val theme by AppPrefs.theme.collectAsState()
    val colors = when (theme) {
        AppTheme.SWITCH_NEON -> SwitchNeon
        AppTheme.SWITCH_SPLAT -> SwitchSplat
    }
    val joyCon = when (theme) {
        AppTheme.SWITCH_NEON -> JoyConColors(NeonBlue, NeonRed, LightOn, LightOff)
        AppTheme.SWITCH_SPLAT -> JoyConColors(NeonGreen, NeonPink, LightOn, LightOff)
    }
    CompositionLocalProvider(LocalJoyConColors provides joyCon) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
