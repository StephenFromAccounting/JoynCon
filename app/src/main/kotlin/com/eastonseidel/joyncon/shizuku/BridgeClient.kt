package com.eastonseidel.joyncon.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

data class DeviceStatus(
    val connected: Boolean = false,
    val grabbed: Boolean = false,
    val name: String = "",
    val rawCodesJson: String = "[]",
)

data class BridgeStatus(
    val bound: Boolean = false,
    val uinputActive: Boolean = false,
    val left: DeviceStatus = DeviceStatus(),
    val right: DeviceStatus = DeviceStatus(),
    val lastError: String? = null,
)

/**
 * App-process singleton that owns the Shizuku user-service connection and republishes its
 * (shell-UID) status as a StateFlow the UI can collect.
 */
object BridgeClient {

    private val _status = MutableStateFlow(BridgeStatus())
    val status: StateFlow<BridgeStatus> = _status

    private var bridge: IUInputBridge? = null
    private var bindRequested = false
    private var bindRequestedAt = 0L

    /**
     * daemon(true): the bridge keeps merging when Android kills or freezes this app in the
     * background (Samsung does this a lot while a game is open). Bump [BRIDGE_VERSION] whenever the
     * bridge code changes so Shizuku replaces an old running bridge instead of reusing it.
     */
    private const val BRIDGE_VERSION = 23

    /** applicationId of this build (app/build.gradle.kts). The Kotlin package stays com.eastonseidel.joyncon. */
    const val APP_ID = "com.joyncon.ts_jconly"

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(APP_ID, UInputBridgeService::class.java.name)
    )
        .daemon(true)
        .processNameSuffix("bridge")
        .debuggable(false)
        .version(BRIDGE_VERSION)

    private val callback = object : IBridgeCallback.Stub() {
        override fun onDeviceGrabbed(role: String, deviceName: String, rawCodesJson: String) {
            updateDevice(role) { it.copy(connected = true, grabbed = true, name = deviceName, rawCodesJson = rawCodesJson) }
        }

        override fun onDeviceReleased(role: String) {
            updateDevice(role) { it.copy(grabbed = false) }
        }

        override fun onMergeStateChanged(uinputActive: Boolean, detail: String?) {
            // The native side reports grab/uinput failures in `detail`; a blank detail means all clear.
            _status.value = _status.value.copy(
                uinputActive = uinputActive,
                lastError = detail?.takeIf { it.isNotBlank() },
            )
        }

        override fun onError(message: String?) {
            _status.value = _status.value.copy(lastError = message)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder?) {
            if (service == null || !service.pingBinder()) {
                bindRequested = false
                _status.value = _status.value.copy(bound = false, lastError = "Shizuku returned no bridge. Restart Shizuku and tap Connect again.")
                return
            }
            val b = IUInputBridge.Stub.asInterface(service)
            bridge = b
            runCatching { b.setCallback(callback) }
            _status.value = _status.value.copy(bound = true, lastError = null)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            bridge = null
            bindRequested = false
            _status.value = _status.value.copy(bound = false).released()
        }
    }

    /**
     * Every call used to unconditionally re-invoke Shizuku.bindUserService with the same
     * (never-unbound) [connection], and on this Shizuku build that spawns a brand new bridge
     * process each time rather than reusing the existing one — repeated calls (each app restart's
     * ShizukuState collector, every "Reconnect bridge" tap) orphaned a fresh process per call
     * instead of connecting to what was already there. Guard so a bind is only ever in flight once.
     */
    fun bind(@Suppress("UNUSED_PARAMETER") context: Context) {
        if (ShizukuHelper.state.value != ShizukuState.READY) return
        if (_status.value.bound) return
        val now = SystemClock.elapsedRealtime()
        // A bridge that died during startup never calls onServiceDisconnected, which left
        // bindRequested stuck at true forever. After 10 s without a connection, drop the stale
        // request and bind again. remove=false: only forget our local connection - never kill a
        // daemon that may already be merging (a slow first start must not be killed and respawned
        // in a loop by the merge service's 5 s retry).
        if (bindRequested && now - bindRequestedAt < 10_000) return
        if (bindRequested) runCatching { Shizuku.unbindUserService(userServiceArgs, connection, false) }
        bindRequested = true
        bindRequestedAt = now
        runCatching { Shizuku.bindUserService(userServiceArgs, connection) }.onFailure {
            Log.e("BridgeClient", "bindUserService failed", it)
            bindRequested = false
            _status.value = _status.value.copy(lastError = "bindUserService failed: ${it.message}")
        }
    }

    /**
     * Connects to an already-running bridge daemon (e.g. one that kept merging after the app was
     * killed) without starting anything new. Shizuku only reuses a daemon with the same version,
     * and a bind with no daemon running would start an idle bridge, so only bind when one exists.
     */
    fun attachIfRunning(@Suppress("UNUSED_PARAMETER") context: Context) {
        if (bridge != null || ShizukuHelper.state.value != ShizukuState.READY) return
        if (bindRequested) return
        // peekUserService registers [connection] and, when a bridge is running, connects it (no new
        // process is ever started). Count it as a pending bind so bind() doesn't connect twice;
        // if no callback arrives, bind()'s 10 s timeout retries normally.
        val running = runCatching {
            Shizuku.peekUserService(userServiceArgs, connection)
        }.getOrDefault(-1)
        if (running >= 0) {
            bindRequested = true
            bindRequestedAt = SystemClock.elapsedRealtime()
        }
    }

    fun unbind() {
        runCatching { bridge?.destroy() }
        runCatching { Shizuku.unbindUserService(userServiceArgs, connection, true) }
        bridge = null
        bindRequested = false
        _status.value = _status.value.copy(bound = false).released()
    }

    fun scanRawDevices(): String = runCatching { bridge?.scanRawDevices() }.getOrNull() ?: "{}"

    /** Live engine status JSON, or null when the bridge isn't connected. */
    fun statusJson(): String? = runCatching { bridge?.statusJson }.getOrNull()

    /** Guided-setup capture lock; the bridge lifts it by itself 10 s after the last call. */
    fun setCaptureOnly(on: Boolean) {
        runCatching { bridge?.setCaptureOnly(on) }
    }

    fun diagnostics(): String? = runCatching { bridge?.diagnostics() }.getOrNull()

    fun readLog(lines: Int = 300): String? = runCatching { bridge?.readLog(lines) }.getOrNull()

    fun clearLog() {
        runCatching { bridge?.clearLog() }
    }

    val isBound: Boolean get() = bridge != null

    fun nfcScan(timeoutMs: Int, readData: Boolean): String? = runCatching { bridge?.nfcScan(timeoutMs, readData) }.getOrNull()

    fun gyroReport(): String? = runCatching { bridge?.gyroReport() }.getOrNull()

    fun keepAlive(packageName: String): String? = runCatching { bridge?.keepAlive(packageName) }.getOrNull()

    fun startMerge(mappingJson: String): Boolean =
        runCatching { bridge?.startMerge(mappingJson) }.getOrNull() ?: false

    fun updateMapping(mappingJson: String) {
        runCatching { bridge?.updateMapping(mappingJson) }
    }

    fun stopMerge() {
        runCatching { bridge?.stopMerge() }
        // stopMerge() always releases everything; don't wait on (or depend on) the bridge's callback.
        _status.value = _status.value.released()
    }

    private fun BridgeStatus.released() = copy(
        uinputActive = false,
        left = left.copy(grabbed = false),
        right = right.copy(grabbed = false),
    )

    fun capabilities(): Pair<Boolean, Boolean> {
        val b = bridge ?: return false to false
        val uinput = runCatching { b.isUinputWritable() }.getOrDefault(false)
        val evdev = runCatching { b.isEvdevReadable() }.getOrDefault(false)
        return uinput to evdev
    }

    private inline fun updateDevice(role: String, transform: (DeviceStatus) -> DeviceStatus) {
        val current = _status.value
        _status.value = if (role == "left") {
            current.copy(left = transform(current.left))
        } else {
            current.copy(right = transform(current.right))
        }
    }
}
