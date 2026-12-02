package com.eastonseidel.joyncon.ui

/** True while JoynCon's screen is visible. Set by MainActivity.onStart/onStop. */
object AppVisibility {
    @Volatile
    var foreground: Boolean = false
}
