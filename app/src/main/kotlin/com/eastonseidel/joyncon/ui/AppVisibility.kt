package com.eastonseidel.joyncon.ui

import com.eastonseidel.joyncon.shizuku.BridgeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** True while JoynCon's screen is visible. Set by MainActivity.onStart/onStop. */
object AppVisibility {
    @Volatile
    var foreground: Boolean = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Lifts the guided-setup capture lock on an app-wide scope, so it still runs while a screen is being torn down. */
    fun releaseCaptureAsync() {
        scope.launch { BridgeClient.setCaptureOnly(false) }
    }
}
