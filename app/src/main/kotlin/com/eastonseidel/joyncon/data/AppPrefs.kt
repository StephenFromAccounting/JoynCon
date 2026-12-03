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

/** Which engine runs the merge. */
enum class EngineMode(val label: String) {
    AUTO("Auto: root if this phone has it, otherwise Shizuku"),
    ROOT("Root only (Magisk / KernelSU)"),
    SHIZUKU("Shizuku only (no root)"),
}

/** Light or dark version of the chosen theme. */
enum class ThemeMode(val label: String) { DARK("Dark"), LIGHT("Light"), SYSTEM("Follow phone") }


/**
 * Small UI preferences (theme, light/dark). Kept in SharedPreferences, read synchronously at startup, so
 * the first frame already has the right theme. Changing a value only updates a StateFlow: the
 * activity is never recreated, so no screen or wizard state is lost when the theme changes.
 */
object AppPrefs {
    private const val FILE = "joyncon_ui"
    private const val KEY_THEME = "theme"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_ENGINE = "engine_mode"
    private const val KEY_KEEP_ALIVE = "keep_alive"
    private const val KEY_MERGE = "merge_enabled"

    private var prefs: SharedPreferences? = null

    private val _theme = MutableStateFlow(AppTheme.METRO12)
    val theme: StateFlow<AppTheme> = _theme

    private val _mode = MutableStateFlow(ThemeMode.DARK)
    val mode: StateFlow<ThemeMode> = _mode

    private val _engineMode = MutableStateFlow(EngineMode.AUTO)
    val engineMode: StateFlow<EngineMode> = _engineMode

    /** Keep the service (and its notification) running all the time, so Android doesn't kill JoynCon. */
    private val _keepAlive = MutableStateFlow(true)
    val keepAlive: StateFlow<Boolean> = _keepAlive

    /** Connect was tapped (and not Disconnect): merge whenever both Joy-Cons are there, even after a reboot. */
    private val _mergeEnabled = MutableStateFlow(false)
    val mergeEnabled: StateFlow<Boolean> = _mergeEnabled


    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        _theme.value = AppTheme.values().firstOrNull { it.name == p.getString(KEY_THEME, null) } ?: AppTheme.METRO12
        _mode.value = ThemeMode.values().firstOrNull { it.name == p.getString(KEY_MODE, null) } ?: ThemeMode.DARK
        _engineMode.value = EngineMode.values().firstOrNull { it.name == p.getString(KEY_ENGINE, null) } ?: EngineMode.AUTO
        _keepAlive.value = p.getBoolean(KEY_KEEP_ALIVE, true)
        _mergeEnabled.value = p.getBoolean(KEY_MERGE, false)
    }

    fun setTheme(theme: AppTheme) {
        _theme.value = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }

    fun setMode(mode: ThemeMode) {
        _mode.value = mode
        prefs?.edit()?.putString(KEY_MODE, mode.name)?.apply()
    }


    fun setEngineMode(mode: EngineMode) {
        _engineMode.value = mode
        prefs?.edit()?.putString(KEY_ENGINE, mode.name)?.apply()
    }

    fun setKeepAlive(on: Boolean) {
        _keepAlive.value = on
        prefs?.edit()?.putBoolean(KEY_KEEP_ALIVE, on)?.apply()
    }

    fun setMergeEnabled(on: Boolean) {
        _mergeEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_MERGE, on)?.apply()
    }
}
