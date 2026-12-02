package com.eastonseidel.joyncon.ui

import android.content.Context
import android.content.Intent
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.service.MergeForegroundService
import com.eastonseidel.joyncon.shizuku.BridgeClient

/** Start/stop for both engines. Starting one always stops the other so they never fight over the Joy-Cons. */
object EngineControl {

    suspend fun startRoot(context: Context): String {
        stopShizuku(context)
        val out = RootLauncher.start(context)
        RootState.refresh()
        return out
    }

    suspend fun stopRoot(): String {
        val out = RootLauncher.stop()
        RootState.refresh()
        return out
    }

    suspend fun startShizuku(context: Context) {
        if (RootState.running.value) stopRoot()
        context.startForegroundService(Intent(context, MergeForegroundService::class.java))
    }

    fun stopShizuku(context: Context) {
        context.stopService(Intent(context, MergeForegroundService::class.java))
        BridgeClient.unbind()
    }
}
