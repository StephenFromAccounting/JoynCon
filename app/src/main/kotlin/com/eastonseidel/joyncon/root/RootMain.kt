package com.eastonseidel.joyncon.root

import android.util.Log
import com.eastonseidel.joyncon.data.MappingJson
import com.eastonseidel.joyncon.joycon.DefaultMapping
import com.eastonseidel.joyncon.model.RemapConfig
import com.eastonseidel.joyncon.shizuku.UInputBridgeService
import java.io.File

/**
 * Root-only entry point (no Shizuku). Started by [RootLauncher] with:
 *
 *   su -c "CLASSPATH=<base.apk> app_process -Djava.library.path=<nativeLibDir> /system/bin \
 *          com.eastonseidel.joyncon.root.RootMain [mapping.json]"
 *
 * Runs the same native merge engine as the Shizuku bridge, but directly as root. Writes its live
 * status (including the last raw input, used by the guided configurator) to [STATUS_FILE] and
 * re-applies the mapping file whenever the app saves a change to it.
 */
object RootMain {
    private const val TAG = "JoynConRoot"
    const val PID_FILE = "/data/local/tmp/joyncon_root.pid"
    const val STATUS_FILE = "/data/local/tmp/joyncon_status.json"
    /** Present (and fresh) while guided setup is open. The app refreshes it every ~20 s. */
    const val CAPTURE_FILE = "/data/local/tmp/joyncon_capture"
    /** If the app dies mid-setup, the lock lifts itself after this long without a refresh. */
    private const val CAPTURE_EXPIRY_MS = 2 * 60 * 1000L

    /**
     * Android only uses the DualSense layout file when the kernel has CONFIG_HID_PLAYSTATION; otherwise
     * it uses Vendor_054c_Product_0ce6_fallback.kl. Android decides by reading /proc/config.gz (missing
     * or unreadable = not present), so do exactly the same here. Root can read it; normal apps can't.
     */
    private val ps5Fallback: Boolean by lazy {
        val cfg = runCatching {
            java.util.zip.GZIPInputStream(File("/proc/config.gz").inputStream()).bufferedReader().use { it.readText() }
        }.getOrNull()
        cfg == null || !(cfg.contains("CONFIG_HID_PLAYSTATION=y") || cfg.contains("CONFIG_HID_PLAYSTATION=m"))
    }

    /** Adds the root-only kernel facts to the mapping JSON before it reaches the native engine. */
    private fun withKernelFlags(mapping: String): String {
        val t = mapping.trimStart()
        return if (t.startsWith("{")) "{\"ps5Fallback\":$ps5Fallback," + t.substring(1) else mapping
    }

    @JvmStatic
    fun main(args: Array<String>) {
        // One-shot NFC read: `RootMain --nfc <timeoutMs>` prints the result JSON and exits. It runs in
        // its own process so the merge daemon keeps going while the right Joy-Con is being read.
        if (args.getOrNull(0) == "--nfc") {
            println(com.eastonseidel.joyncon.shizuku.NfcNative.scanOnce(args.getOrNull(1)?.toIntOrNull() ?: 10_000, args.contains("--read")))
            return
        }
        val mappingFile = args.getOrNull(0)?.let { File(it) }
        val mapping = mappingFile
            ?.let { runCatching { it.readText() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: MappingJson.encode(RemapConfig(entries = DefaultMapping.entries))
        var mappingStamp = mappingFile?.lastModified() ?: 0L

        runCatching { File(PID_FILE).writeText(android.os.Process.myPid().toString()) }
        log("JoynCon root merge starting, pid=${android.os.Process.myPid()} uid=${android.os.Process.myUid()}")

        val bridge = UInputBridgeService()
        log("uinputWritable=${bridge.isUinputWritable()} evdevReadable=${bridge.isEvdevReadable()}")
        log("kernel CONFIG_HID_PLAYSTATION present=${!ps5Fallback} (PS5 profile uses the ${if (ps5Fallback) "fallback" else "standard"} layout)")
        val ok = bridge.startMerge(withKernelFlags(mapping))
        log("startMerge=$ok")

        Runtime.getRuntime().addShutdownHook(Thread { runCatching { bridge.stopMerge() } })

        val statusFile = File(STATUS_FILE)
        val captureFile = File(CAPTURE_FILE)
        var capture = false
        var captureSentAt = 0L
        var lastStatus = ""
        var lastLogged = ""
        while (true) {
            val status = bridge.getStatusJson()
            if (status != lastStatus) {
                runCatching { statusFile.writeText(status) }
                lastStatus = status
                // lastRaw changes on every button press; only log when the rest of the status changes.
                val core = status.substringBefore(",\"lastRaw\"")
                if (core != lastLogged) {
                    log("status $core}")
                    lastLogged = core
                }
            }
            val fresh = captureFile.exists() && System.currentTimeMillis() - captureFile.lastModified() < CAPTURE_EXPIRY_MS
            if (!fresh && captureFile.exists()) captureFile.delete()
            if (fresh != capture) {
                capture = fresh
                bridge.setCaptureOnly(fresh)
                captureSentAt = System.currentTimeMillis()
                log("capture lock ${if (fresh) "ON (guided setup)" else "OFF"}")
            } else if (fresh && System.currentTimeMillis() - captureSentAt > 3_000) {
                // The bridge lifts the lock 10 s after the last refresh; keep it alive while the file is fresh.
                bridge.setCaptureOnly(true)
                captureSentAt = System.currentTimeMillis()
            }
            if (mappingFile != null) {
                val stamp = mappingFile.lastModified()
                if (stamp != mappingStamp) {
                    mappingStamp = stamp
                    runCatching { mappingFile.readText() }.getOrNull()?.takeIf { it.isNotBlank() }?.let {
                        bridge.updateMapping(withKernelFlags(it))
                        log("mapping reloaded from ${mappingFile.path}")
                    }
                }
            }
            Thread.sleep(150)
        }
    }

    private fun log(msg: String) {
        println(msg)
        Log.i(TAG, msg)
    }
}
