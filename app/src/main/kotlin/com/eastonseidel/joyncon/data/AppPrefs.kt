package com.eastonseidel.joyncon.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AppTheme(val label: String) {
    SWITCH_NEON("Switch Neon (blue / red)"),
    SWITCH_SPLAT("Switch Splat (green / pink)"),
}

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

    private var prefs: SharedPreferences? = null

    private val _theme = MutableStateFlow(AppTheme.SWITCH_NEON)
    val theme: StateFlow<AppTheme> = _theme

    private val _engine = MutableStateFlow(Engine.ROOT)
    val engine: StateFlow<Engine> = _engine

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        _theme.value = AppTheme.values().firstOrNull { it.name == p.getString(KEY_THEME, null) } ?: AppTheme.SWITCH_NEON
        _engine.value = Engine.values().firstOrNull { it.name == p.getString(KEY_ENGINE, null) } ?: Engine.ROOT
    }

    fun setTheme(theme: AppTheme) {
        _theme.value = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }

    fun setEngine(engine: Engine) {
        _engine.value = engine
        prefs?.edit()?.putString(KEY_ENGINE, engine.name)?.apply()
    }
}
