package com.eastonseidel.joyncon.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AppTheme(val label: String) {
    METRO12("Metro12 (Windows 8, square)"),
    METRO21("Metro21 (Windows 11, Mica)"),
    SWITCH_NEON("Switch Neon (blue / red)"),
    SWITCH_SPLAT("Switch Splat (green / pink)"),
    OLED("OLED Black"),
    HYRULE("Hyrule (Zelda)"),
    STEAM("Steam"),
    XBOX_ONE("Xbox One"),
    XBOX_360("Xbox 360"),
    PS1("PlayStation (PS1)"),
    PS2("PlayStation 2"),
    PS3("PlayStation 3"),
    PS4("PlayStation 4"),
    PS5("PlayStation 5"),
}

/** Light or dark version of the chosen theme. */
enum class ThemeMode(val label: String) { DARK("Dark"), LIGHT("Light"), SYSTEM("Follow phone") }

/** Which engine "Connect" drives. */
enum class Engine(val label: String) { ROOT("ROOT"), SHIZUKU("SHIZUKU") }

/**
 * Small UI preferences (theme, engine). Kept in SharedPreferences, read synchronously at startup, so
 * the first frame already has the right theme. Changing a value only updates a StateFlow: the
 * activity is never recreated, so no screen or wizard state is lost when the theme changes.
 */
object AppPrefs {
    private const val FILE = "joyncon_ui"
    private const val KEY_THEME = "theme"
    private const val KEY_ENGINE = "engine"
    private const val KEY_MODE = "theme_mode"

    private var prefs: SharedPreferences? = null

    private val _theme = MutableStateFlow(AppTheme.METRO12)
    val theme: StateFlow<AppTheme> = _theme

    private val _mode = MutableStateFlow(ThemeMode.DARK)
    val mode: StateFlow<ThemeMode> = _mode

    private val _engine = MutableStateFlow(Engine.ROOT)
    val engine: StateFlow<Engine> = _engine

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        _theme.value = AppTheme.values().firstOrNull { it.name == p.getString(KEY_THEME, null) } ?: AppTheme.METRO12
        _mode.value = ThemeMode.values().firstOrNull { it.name == p.getString(KEY_MODE, null) } ?: ThemeMode.DARK
        _engine.value = Engine.values().firstOrNull { it.name == p.getString(KEY_ENGINE, null) } ?: Engine.ROOT
    }

    fun setTheme(theme: AppTheme) {
        _theme.value = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }

    fun setMode(mode: ThemeMode) {
        _mode.value = mode
        prefs?.edit()?.putString(KEY_MODE, mode.name)?.apply()
    }

    fun setEngine(engine: Engine) {
        _engine.value = engine
        prefs?.edit()?.putString(KEY_ENGINE, engine.name)?.apply()
    }
}
