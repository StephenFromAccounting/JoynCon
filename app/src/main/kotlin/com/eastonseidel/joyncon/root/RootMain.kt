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

    @JvmStatic
    fun main(args: Array<String>) {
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
        val ok = bridge.startMerge(mapping)
        log("startMerge=$ok")

        Runtime.getRuntime().addShutdownHook(Thread { runCatching { bridge.stopMerge() } })

        val statusFile = File(STATUS_FILE)
        var lastStatus = ""
        var lastLogged = ""
        while (true) {
            val status = bridge.statusJson()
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
            if (mappingFile != null) {
                val stamp = mappingFile.lastModified()
                if (stamp != mappingStamp) {
                    mappingStamp = stamp
                    runCatching { mappingFile.readText() }.getOrNull()?.takeIf { it.isNotBlank() }?.let {
                        bridge.updateMapping(it)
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
