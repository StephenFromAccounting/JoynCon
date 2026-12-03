package com.eastonseidel.joyncon.ui

import android.content.Context
import android.content.Intent
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.service.MergeForegroundService
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import kotlinx.coroutines.delay

/** Connect / Disconnect. Every step that can go wrong comes back as a plain message for the screen. */
object EngineControl {

    suspend fun start(context: Context): String {
        ShizukuHelper.refreshState()
        when (ShizukuHelper.state.value) {
            ShizukuState.NOT_INSTALLED -> {
                ShizukuHelper.openPlayStore(context)
                return "Shizuku isn't installed. Install it, start it with Wireless debugging, then tap Connect again."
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

        context.startForegroundService(Intent(context, MergeForegroundService::class.java))

        // Wait for the bridge (first start can take a few seconds) and the merge.
        repeat(40) {
            delay(250)
            val s = BridgeClient.status.value
            if (s.uinputActive) return "Merging. Games now see one controller."
        }
        val s = BridgeClient.status.value
        val c = ConnectionState.state.value
        return when {
            !s.bound -> "The Shizuku bridge didn't start. Open Setup > Diagnostics, or restart Shizuku and try again." +
                (s.lastError?.let { "\n$it" } ?: "")
            !c.leftSeen || !c.rightSeen -> "Bridge ready. Waiting for both Joy-Cons: pair " +
                listOfNotNull("Left".takeIf { !c.leftSeen }, "Right".takeIf { !c.rightSeen }).joinToString(" and ") +
                " in Bluetooth settings. The merge starts by itself."
            else -> "Both Joy-Cons are connected but the merge didn't start." +
                (s.lastError?.let { "\n$it" } ?: "") + "\nOpen Setup > Diagnostics for the reason."
        }
    }

    fun stop(context: Context): String {
        context.stopService(Intent(context, MergeForegroundService::class.java))
        BridgeClient.stopMerge()
        BridgeClient.unbind()
        return "Disconnected. The Joy-Cons work as two separate controllers again."
    }
}
