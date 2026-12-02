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
 * Runs the exact same native merge engine as the Shizuku bridge, but directly as root, so it does
 * not depend on Shizuku's UserService machinery at all. Killing this process releases the
 * EVIOCGRAB on both Joy-Cons and destroys the virtual gamepad (the kernel does that on fd close).
 */
object RootMain {
    private const val TAG = "JoynConRoot"
    const val PID_FILE = "/data/local/tmp/joyncon_root.pid"

    @JvmStatic
    fun main(args: Array<String>) {
        val mapping = args.getOrNull(0)
            ?.let { path -> runCatching { File(path).readText() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: MappingJson.encode(RemapConfig(entries = DefaultMapping.entries))

        runCatching { File(PID_FILE).writeText(android.os.Process.myPid().toString()) }
        log("JoynCon root merge starting, pid=${android.os.Process.myPid()} uid=${android.os.Process.myUid()}")

        val bridge = UInputBridgeService()
        log("uinputWritable=${bridge.isUinputWritable()} evdevReadable=${bridge.isEvdevReadable()}")
        val ok = bridge.startMerge(mapping)
        log("startMerge=$ok")

        Runtime.getRuntime().addShutdownHook(Thread { runCatching { bridge.stopMerge() } })

        var last = ""
        while (true) {
            val status = bridge.statusJson()
            if (status != last) {
                log("status $status")
                last = status
            }
            Thread.sleep(1000)
        }
    }

    private fun log(msg: String) {
        println(msg)
        Log.i(TAG, msg)
    }
}
