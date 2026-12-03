package com.eastonseidel.joyncon.ui

import android.content.Context
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.engine.EngineKind
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.service.MergeForegroundService
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Connect / Disconnect for both engines. Every step that can go wrong comes back as a plain message. */
object EngineControl {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun start(context: Context): String {
        val kind = Engine.resolve()
        if (kind == EngineKind.ROOT) {
            if (RootState.granted.value != true) return RootLauncher.ROOT_DENIED
        } else {
            ShizukuHelper.refreshState()
            when (ShizukuHelper.state.value) {
                ShizukuState.NOT_INSTALLED -> {
                    ShizukuHelper.openPlayStore(context)
                    return "No root on this phone, and Shizuku isn't installed. Install Shizuku, start it with Wireless debugging, then tap Connect again."
                }
                ShizukuState.NOT_RUNNING -> {
                    ShizukuHelper.openShizukuApp(context)
                    return "Shizuku isn't running. In Shizuku tap Start (Wireless debugging), then come back and tap Connect."
                }
                ShizukuState.RUNNING_NO_PERMISSION, ShizukuState.RUNNING_DENIED -> {
                    ShizukuHelper.requestPermission()
                    return "Allow JoynCon in the Shizuku prompt, then tap Connect again."
                }
                ShizukuState.READY -> Unit
            }
        }

        AppPrefs.setMergeEnabled(true)
        MergeForegroundService.ensureRunning(context)

        // First start can take a few seconds (Shizuku bridge or root daemon).
        repeat(48) {
            delay(250)
            if (Engine.status.value.uinputActive) return "Merging with ${kind.label}. Games now see one controller."
        }
        val s = Engine.status.value
        val c = ConnectionState.state.value
        return when {
            !c.leftSeen || !c.rightSeen -> "${kind.label} ready. Waiting for both Joy-Cons: pair " +
                listOfNotNull("Left".takeIf { !c.leftSeen }, "Right".takeIf { !c.rightSeen }).joinToString(" and ") +
                " in Bluetooth settings. The merge starts by itself."
            !s.bound && kind == EngineKind.ROOT -> "The root engine didn't start. Open Setup > Diagnostics (it shows the daemon's output)." +
                (s.lastError?.let { "\n$it" } ?: "")
            !s.bound -> "The Shizuku bridge didn't start. Open Setup > Diagnostics, or restart Shizuku and try again." +
                (s.lastError?.let { "\n$it" } ?: "")
            else -> "Both Joy-Cons are connected but the merge didn't start." +
                (s.lastError?.let { "\n$it" } ?: "") + "\nOpen Setup > Diagnostics for the reason."
        }
    }

    fun stop(context: Context): String {
        AppPrefs.setMergeEnabled(false)
        scope.launch { Engine.stopMerge() }
        // With "Keep running" on, the service stays (notification shows "tap Connect to merge").
        if (!AppPrefs.keepAlive.value) {
            context.stopService(android.content.Intent(context, MergeForegroundService::class.java))
        }
        return "Disconnected. The Joy-Cons work as two separate controllers again."
    }
}
