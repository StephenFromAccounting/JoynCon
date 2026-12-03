package com.eastonseidel.joyncon.engine

import android.content.Context
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.EngineMode
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.shizuku.BridgeStatus
import com.eastonseidel.joyncon.shizuku.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The engine actually in use right now. */
enum class EngineKind(val label: String) { ROOT("ROOT"), SHIZUKU("SHIZUKU") }

/**
 * One front door for the UI and the service, whichever engine runs the merge:
 *  - ROOT:    [RootLauncher] runs the native engine as its own root process. No Shizuku, no bridge.
 *  - SHIZUKU: [BridgeClient] binds the Shizuku user-service ("bridge"). Without root this is the only
 *             way to get shell's input/uhid groups, so here the bridge is required.
 * The function names match [BridgeClient] so screens don't care which one is active.
 * Functions that touch su or the bridge block: call them off the main thread.
 */
object Engine {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _kind = MutableStateFlow<EngineKind?>(null)
    val kind: StateFlow<EngineKind?> = _kind

    private val _status = MutableStateFlow(BridgeStatus())
    /** Same shape as the Shizuku bridge status; for root it's built from the daemon's status file. */
    val status: StateFlow<BridgeStatus> = _status

    private var rootPoller: Job? = null

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        scope.launch {
            BridgeClient.status.collect { if (_kind.value != EngineKind.ROOT) _status.value = it }
        }
        // No su here: the app process can start in the background (boot, Shizuku provider), where
        // Magisk can't show its prompt and may record a denial. MainActivity resolves on resume.
    }

    /** Called from the foreground (MainActivity.onResume), so Magisk's prompt can show. */
    fun resolveAsync() { scope.launch { resolve() } }

    val label: String get() = _kind.value?.label ?: "ENGINE"

    /** Picks the engine for the current setting. AUTO costs one su round-trip (Magisk asks once). */
    suspend fun resolve(): EngineKind = withContext(Dispatchers.IO) {
        val k = when (AppPrefs.engineMode.value) {
            EngineMode.SHIZUKU -> EngineKind.SHIZUKU
            EngineMode.ROOT -> { RootState.refreshBlocking(); EngineKind.ROOT }
            EngineMode.AUTO -> {
                RootState.refreshBlocking()
                if (RootState.granted.value == true) EngineKind.ROOT else EngineKind.SHIZUKU
            }
        }
        setKind(k)
        k
    }

    @Synchronized
    private fun setKind(k: EngineKind) {
        val old = _kind.value
        if (old == k) return
        // Never let both engines hold the Joy-Cons.
        when (old) {
            EngineKind.ROOT -> { rootPoller?.cancel(); rootPoller = null; RootLauncher.stop() }
            EngineKind.SHIZUKU -> { BridgeClient.stopMerge(); BridgeClient.unbind() }
            null -> Unit
        }
        _kind.value = k
        if (k == EngineKind.ROOT) {
            _status.value = BridgeStatus()
            rootPoller = scope.launch {
                while (isActive) {
                    pollRoot()
                    delay(700)
                }
            }
        } else {
            _status.value = BridgeClient.status.value
        }
    }

    private fun pollRoot() {
        val json = RootLauncher.readStatus()
        if (json == null) {
            _status.value = BridgeStatus(bound = false, lastError = _status.value.lastError)
            return
        }
        _status.value = runCatching {
            val o = JSONObject(json)
            fun dev(role: String): DeviceStatus {
                val d = o.optJSONObject(role) ?: return DeviceStatus()
                val grabbed = d.optBoolean("grabbed", false)
                return DeviceStatus(connected = grabbed, grabbed = grabbed, name = d.optString("name", ""), rawCodesJson = d.optString("rawCodes", "[]"))
            }
            BridgeStatus(
                bound = true,
                uinputActive = o.optBoolean("uinputActive", false),
                left = dev("left"),
                right = dev("right"),
                lastError = o.optString("detail", "").ifBlank { null },
            )
        }.getOrElse { BridgeStatus(bound = true, lastError = "bad status from root daemon: ${it.message}") }
    }

    private val isRoot get() = _kind.value == EngineKind.ROOT

    // ---- Same API as BridgeClient --------------------------------------------------------------

    val isBound: Boolean get() = if (isRoot) _status.value.bound else BridgeClient.isBound

    fun bind(context: Context) { if (!isRoot) BridgeClient.bind(context) }

    fun attachIfRunning(context: Context) { if (!isRoot) BridgeClient.attachIfRunning(context) }

    fun unbind() { if (!isRoot) BridgeClient.unbind() }

    fun startMerge(mappingJson: String): Boolean =
        if (isRoot) RootLauncher.startOrUpdate(app, mappingJson).also { pollRoot() } else BridgeClient.startMerge(mappingJson)

    fun updateMapping(mappingJson: String) {
        if (isRoot) RootLauncher.writeMapping(app, mappingJson) else BridgeClient.updateMapping(mappingJson)
    }

    fun stopMerge() {
        if (isRoot) {
            RootLauncher.stop()
            _status.value = BridgeStatus()
        } else {
            BridgeClient.stopMerge()
        }
    }

    /** Root: the daemon reports raw codes in its status; a standalone scan only exists on the bridge. */
    fun scanRawDevices(): String = if (isRoot) "{}" else BridgeClient.scanRawDevices()

    fun statusJson(): String? = if (isRoot) RootLauncher.readStatus() else BridgeClient.statusJson()

    fun setCaptureOnly(on: Boolean) {
        if (isRoot) RootLauncher.setCapture(on) else BridgeClient.setCaptureOnly(on)
    }

    fun diagnostics(): String? = if (isRoot) RootLauncher.diagnostics() else BridgeClient.diagnostics()

    fun readLog(lines: Int = 300): String? = if (isRoot) RootLauncher.readLog(lines) else BridgeClient.readLog(lines)

    fun clearLog() { if (isRoot) RootLauncher.clearLog() else BridgeClient.clearLog() }

    // ---- Joy-Con extras ------------------------------------------------------------------------

    /** NFC read on the right Joy-Con. Root only in practice (hidraw); Shizuku returns the reason. */
    fun nfcScan(timeoutMs: Int, readData: Boolean = true): String =
        if (isRoot) RootLauncher.nfcScan(app, timeoutMs, readData)
        else BridgeClient.nfcScan(timeoutMs, readData)
            ?: "{\"ok\":false,\"error\":\"The Shizuku bridge isn't running. Tap Connect first. (NFC also needs root.)\",\"log\":[]}"

    fun gyroReport(): String? = if (isRoot) RootLauncher.gyroReport() else BridgeClient.gyroReport()

    /** Root only: give the current controller profile a gyro in Android (see RootLauncher.installSensorLayout). */
    fun fixGyroLayout(): String {
        if (!isRoot) return "Needs root: Android's layout folder can't be written by Shizuku. Use the PS5 or PS3 profile for game gyro instead."
        val padId = statusJson()?.let { runCatching { JSONObject(it).optString("padId") }.getOrNull() }.orEmpty()
        val out = RootLauncher.installSensorLayout(padId)
        // Android reads layouts when a device appears: rebuild the virtual controller (the service brings it back).
        stopMerge()
        return out + "\n\nRestarting the merge so Android reloads the layout (a few seconds)."
    }

    fun undoGyroLayouts(): String = if (isRoot) RootLauncher.removeSensorLayouts().also { stopMerge() } else "Nothing to undo without root."

    /** Asks the active engine to stop Android from sleeping/killing JoynCon. Null if no engine can. */
    fun keepAlive(): String? =
        if (isRoot) RootLauncher.keepAlive(app.packageName) else BridgeClient.keepAlive(app.packageName)
}
