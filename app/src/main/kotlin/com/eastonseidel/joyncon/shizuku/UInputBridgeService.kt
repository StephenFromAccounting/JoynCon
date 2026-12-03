package com.eastonseidel.joyncon.shizuku

import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import org.json.JSONObject

/**
 * Runs inside the Shizuku user-service process as UID 2000 (shell), not as this app's own UID.
 *
 * Why shell can do this without root (checked against AOSP):
 *  - /dev/input/ (all nodes)  is 0660 root:input and adbd gives shell the `input` group;
 *  - /dev/uinput              is 0660 uhid:uhid  and adbd gives shell the `uhid` group, and SELinux
 *    labels /dev/uinput uhid_device, which shell may read/write (that's what the `hid`/`uinput`
 *    shell commands and the CTS gamepad tests use).
 * Shizuku started through Wireless debugging (or `adb shell`) inherits exactly those groups. The
 * [diagnostics] report checks every one of these facts on the actual phone.
 *
 * Instantiated by Shizuku via reflection, so it must keep this public no-arg constructor.
 */
class UInputBridgeService : IUInputBridge.Stub() {

    private var callback: IBridgeCallback? = null
    private var poller: ScheduledExecutorService? = null
    @Volatile private var lastStatusJson: String = ""

    /** Capture lock deadline (elapsedRealtime). 0 = off. Lifts itself if the app stops refreshing it. */
    @Volatile private var captureUntil = 0L

    init {
        killStaleBridgeSiblings()
        System.loadLibrary("joyncon_native")
        Log.i(TAG, "bridge up: pid=${Process.myPid()} uid=${Process.myUid()}")
    }

    override fun setCallback(cb: IBridgeCallback?) {
        callback = cb
        // A (re)connecting app gets the current state straight away, e.g. after it was killed and
        // reopened while this daemon kept the merge running.
        lastStatusJson = ""
        startPolling()
    }

    override fun scanRawDevices(): String = runCatching { nativeScanRawDevices() }.getOrElse {
        Log.e(TAG, "scanRawDevices failed", it)
        "{}"
    }

    override fun startMerge(mappingJson: String): Boolean {
        val ok = runCatching { nativeStartMerge(withKernelFlags(mappingJson)) }.getOrElse {
            Log.e(TAG, "startMerge failed", it)
            callback?.onError("startMerge threw: ${it.message}")
            false
        }
        Log.i(TAG, "startMerge -> $ok")
        if (!ok) callback?.onError(JSONObject(statusJsonSafe()).optString("detail").ifBlank { "Could not create the virtual gamepad (/dev/uinput). Open Setup > Diagnostics." })
        startPolling()
        return ok
    }

    override fun updateMapping(mappingJson: String) {
        runCatching { nativeUpdateMapping(withKernelFlags(mappingJson)) }.onFailure {
            callback?.onError("updateMapping threw: ${it.message}")
        }
    }

    override fun stopMerge() {
        captureUntil = 0
        runCatching { nativeSetCaptureOnly(false) }
        runCatching { nativeStopMerge() }.onFailure {
            callback?.onError("stopMerge threw: ${it.message}")
        }
        // Push the post-release (ungrabbed) status once so the app doesn't keep the last "merged" snapshot.
        lastStatusJson = ""
        pollOnce()
    }

    override fun isUinputWritable(): Boolean = runCatching { nativeIsUinputWritable() }.getOrDefault(false)

    override fun isEvdevReadable(): Boolean = runCatching { nativeIsEvdevReadable() }.getOrDefault(false)

    override fun getStatusJson(): String = statusJsonSafe()

    override fun setCaptureOnly(on: Boolean) {
        captureUntil = if (on) SystemClock.elapsedRealtime() + CAPTURE_TIMEOUT_MS else 0
        runCatching { nativeSetCaptureOnly(on) }
        startPolling() // the poller is also the capture-lock watchdog
    }

    override fun destroy() {
        stopMerge()
        stopPolling()
    }

    override fun readLog(lines: Int): String = sh(
        "logcat -d -v time -t ${lines.coerceIn(10, 2000)} -s joyncon_native:V UInputBridgeService:V BridgeClient:V " +
            "JoynConRoot:V ShizukuServiceStarter:V UserServiceManager:V AndroidRuntime:E DEBUG:V"
    )

    /** Reads an NFC tag on the right Joy-Con. Needs /dev/hidraw access, i.e. root; as shell it explains why not. */
    override fun nfcScan(timeoutMs: Int, readData: Boolean): String = NfcNative.scanOnce(timeoutMs, readData)

    /**
     * Stops Android from putting JoynCon to sleep: Doze whitelist + background-run app-ops. Both are
     * allowed for shell and root. Returns what each command said.
     */
    override fun keepAlive(packageName: String): String {
        if (!packageName.matches(Regex("[A-Za-z0-9_.]+"))) return "bad package name"
        return listOf(
            "cmd deviceidle whitelist +$packageName",
            "cmd appops set $packageName RUN_IN_BACKGROUND allow",
            "cmd appops set $packageName RUN_ANY_IN_BACKGROUND allow",
            "cmd appops set $packageName WAKE_LOCK allow",
        ).joinToString("\n") { "$it -> " + sh("$it 2>&1").ifBlank { "ok" } }
    }

    override fun gyroReport(): String = GyroReport.build { sh(it) }

    override fun clearLog() {
        sh("logcat -c")
    }

    override fun diagnostics(): String = buildString {
        fun line(k: String, v: String) = append(k.padEnd(18)).append(v.trim()).append('\n')
        appendLine("== JoynCon bridge diagnostics ==")
        line("Process", "pid=${Process.myPid()} uid=${Process.myUid()}")
        line("id", sh("id"))
        line("SELinux context", runCatching { File("/proc/self/attr/current").readText().trim('\u0000', '\n') }.getOrDefault("?"))
        line("SELinux mode", sh("getenforce"))
        line("Android", sh("getprop ro.build.version.release") + " (SDK " + sh("getprop ro.build.version.sdk") + "), " + sh("getprop ro.product.model"))
        line("Kernel", sh("uname -r"))
        appendLine()
        line("/dev/uinput", sh("ls -lZ /dev/uinput 2>&1"))
        line("uinput open", if (isUinputWritable()) "OK (can create the virtual gamepad)" else "FAILED: " + uinputError())
        line("/dev/input read", if (isEvdevReadable()) "OK" else "FAILED (no /dev/input/event* node could be opened)")
        line("Joy-Con driver", joyConDriver())
        line("Gyro (IMU) nodes", sh("getevent -p 2>/dev/null | grep -c 'Joy-Con IMU'").let { if (it == "0") "none (Joy-Cons off, or no hid-nintendo IMU support)" else "$it found" })
        line("/dev/hidraw (NFC)", sh("ls -l /dev/hidraw* 2>&1 | head -4"))
        line("PS5 layout", if (ps5Fallback) "fallback (kernel has no CONFIG_HID_PLAYSTATION or it can't be read)" else "standard")
        appendLine()
        appendLine("-- Input devices the kernel sees (getevent -p, names only) --")
        appendLine(sh("getevent -p 2>&1 | grep -E '^add device|name:'").lines().take(60).joinToString("\n"))
        appendLine()
        appendLine("-- Engine status --")
        appendLine(statusJsonSafe())
    }

    private fun statusJsonSafe(): String = runCatching { nativeGetStatusJson() }.getOrDefault("{}")

    private fun uinputError(): String {
        val out = sh("test -w /dev/uinput && echo writable || echo 'not writable for this uid/groups'")
        return out + if (!sh("id").contains("uhid")) " - this process is NOT in the uhid group. Start Shizuku with Wireless debugging (not root mode of a broken su) and reconnect." else " - in the uhid group, so SELinux or the vendor blocks it (check logcat for avc: denied)."
    }

    /** hid-nintendo names the nodes "Nintendo Switch Left/Right Joy-Con"; the generic HID driver gives "Joy-Con (L)/(R)". */
    private fun joyConDriver(): String {
        val names = sh("getevent -p 2>/dev/null | grep name:")
        return when {
            names.contains("Nintendo Switch Left Joy-Con") || names.contains("Nintendo Switch Right Joy-Con") ->
                "hid-nintendo (full support: sticks + all buttons)"
            names.contains("Joy-Con (L)") || names.contains("Joy-Con (R)") ->
                "generic HID only - kernel has no hid-nintendo. Buttons work; sticks may only report as a hat (8 directions). Use Guided setup / Detect raw codes."
            else -> "no Joy-Con connected right now"
        }
    }

    private fun startPolling() {
        if (poller != null) return
        poller = Executors.newSingleThreadScheduledExecutor().also { exec ->
            exec.scheduleWithFixedDelay({ tick() }, 0, 250, TimeUnit.MILLISECONDS)
        }
    }

    private fun stopPolling() {
        poller?.shutdownNow()
        poller = null
    }

    private fun tick() {
        val until = captureUntil
        if (until != 0L && SystemClock.elapsedRealtime() > until) {
            captureUntil = 0
            runCatching { nativeSetCaptureOnly(false) }
            Log.w(TAG, "capture lock expired (app stopped refreshing it)")
        }
        pollOnce()
    }

    private fun pollOnce() {
        val statusJson = statusJsonSafe()
        // lastRaw changes on every press; only push when the rest changes.
        val core = statusJson.substringBefore(",\"lastRaw\"")
        if (core == lastStatusJson) return
        lastStatusJson = core
        val cb = callback ?: return
        runCatching {
            val root = JSONObject(statusJson)
            for (role in listOf("left", "right")) {
                val obj = root.optJSONObject(role) ?: continue
                if (obj.optBoolean("grabbed", false)) {
                    cb.onDeviceGrabbed(role, obj.optString("name", ""), obj.optString("rawCodes", "[]"))
                } else {
                    cb.onDeviceReleased(role)
                }
            }
            cb.onMergeStateChanged(root.optBoolean("uinputActive", false), root.optString("detail", ""))
        }.onFailure {
            // The app died: forget it, keep merging (this is a daemon).
            if (it is android.os.DeadObjectException) callback = null
        }
    }

    /** Android picks the DualSense layout only when the kernel has CONFIG_HID_PLAYSTATION (from /proc/config.gz). */
    private val ps5Fallback: Boolean by lazy {
        val f = File("/proc/config.gz")
        if (!f.exists()) return@lazy true
        val cfg = runCatching { GZIPInputStream(f.inputStream()).bufferedReader().use { it.readText() } }.getOrNull()
            ?: return@lazy false // exists but unreadable for shell: Android (system) can read it, assume the standard layout
        !(cfg.contains("CONFIG_HID_PLAYSTATION=y") || cfg.contains("CONFIG_HID_PLAYSTATION=m"))
    }

    private fun withKernelFlags(mapping: String): String {
        val t = mapping.trimStart()
        return if (t.startsWith("{")) "{\"ps5Fallback\":$ps5Fallback," + t.substring(1) else mapping
    }

    /** Runs a command as this (shell) process. */
    private fun sh(cmd: String): String = runCatching {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(5, TimeUnit.SECONDS)
        out.trim()
    }.getOrElse { "(${it.message})" }

    /**
     * A force-stopped app or an older version can leave a previous bridge running, still holding
     * EVIOCGRAB on the Joy-Cons and its own virtual gamepad, which silently blocks every new merge.
     * Same (shell) UID, so killing it is always allowed.
     */
    private fun killStaleBridgeSiblings(): Int {
        val myPid = Process.myPid()
        val pidDirs = File("/proc").listFiles { f -> f.isDirectory && f.name.toIntOrNull() != null } ?: return 0
        var killed = 0
        for (dir in pidDirs) {
            val pid = dir.name.toIntOrNull() ?: continue
            if (pid == myPid) continue
            val cmdline = runCatching { File(dir, "cmdline").readBytes().toString(Charsets.UTF_8).trim('\u0000') }.getOrNull() ?: continue
            // Our own earlier bridge, or the older JoynCon builds' bridge: both would hold the Joy-Cons.
            if (cmdline == "${BridgeClient.APP_ID}:bridge" || cmdline == "com.eastonseidel.joyncon:bridge") {
                Log.w(TAG, "Killing stale bridge process $pid")
                if (runCatching { Process.killProcess(pid) }.isSuccess) killed++
            }
        }
        return killed
    }

    private external fun nativeScanRawDevices(): String
    private external fun nativeStartMerge(mappingJson: String): Boolean
    private external fun nativeUpdateMapping(mappingJson: String)
    private external fun nativeStopMerge()
    private external fun nativeIsUinputWritable(): Boolean
    private external fun nativeIsEvdevReadable(): Boolean
    private external fun nativeGetStatusJson(): String
    private external fun nativeSetCaptureOnly(on: Boolean)

    companion object {
        private const val TAG = "UInputBridgeService"
        private const val CAPTURE_TIMEOUT_MS = 10_000L
    }
}
