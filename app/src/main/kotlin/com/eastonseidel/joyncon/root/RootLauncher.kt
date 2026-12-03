package com.eastonseidel.joyncon.root

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Root engine: runs [RootMain] as its own root process (app_process through su). No Shizuku and no
 * bridge: the daemon owns the Joy-Cons and the virtual pad itself and keeps running when Android
 * kills the app. The app talks to it through files:
 *  - mapping:  <app files>/root_mapping.json (the daemon re-reads it when it changes)
 *  - status:   [RootMain.STATUS_FILE]  (read back through the long-lived su shell)
 *  - capture:  [RootMain.CAPTURE_FILE] (guided-setup lock)
 * Everything here blocks: call it from Dispatchers.IO.
 */
object RootLauncher {
    const val LOG_FILE = "/data/local/tmp/joyncon_root.log"
    private const val MAIN_CLASS = "com.eastonseidel.joyncon.root.RootMain"

    /** Prints RUNNING or STOPPED. */
    val ALIVE_CHECK =
        "if [ -f ${RootMain.PID_FILE} ] && kill -0 \$(cat ${RootMain.PID_FILE}) 2>/dev/null; then echo RUNNING; else echo STOPPED; fi"

    const val ROOT_DENIED =
        "Root permission denied. Open Magisk > Superuser > JoynCon, switch it ON, then try again."

    private fun mappingFile(context: Context) = File(context.filesDir, "root_mapping.json")

    private fun launchPrefix(context: Context): String {
        val info = context.applicationInfo
        return "CLASSPATH=${info.sourceDir} app_process -Djava.library.path=${info.nativeLibraryDir} /system/bin $MAIN_CLASS"
    }

    fun isRunning(): Boolean = RootShell.exec(ALIVE_CHECK)?.contains("RUNNING") == true

    fun writeMapping(context: Context, mappingJson: String) {
        runCatching { mappingFile(context).writeText(mappingJson) }
    }

    /** Starts the daemon if it isn't running, otherwise just hands it the new mapping. True once it runs. */
    fun startOrUpdate(context: Context, mappingJson: String): Boolean {
        writeMapping(context, mappingJson)
        if (isRunning()) {
            RootState.setRunning(true)
            return true
        }
        val cmd = stopCommand() + "; rm -f ${RootMain.CAPTURE_FILE} ${RootMain.STATUS_FILE}; " +
            "setsid nohup ${launchPrefix(context)} ${mappingFile(context).absolutePath} > $LOG_FILE 2>&1 < /dev/null & " +
            // Wait up to 5 s for the daemon to write its PID.
            "i=0; while [ \$i -lt 20 ]; do [ -f ${RootMain.PID_FILE} ] && break; sleep 0.25; i=\$((i+1)); done; " +
            ALIVE_CHECK
        val running = RootShell.exec(cmd)?.contains("RUNNING") == true
        RootState.setRunning(running)
        return running
    }

    fun stop() {
        RootShell.exec(stopCommand())
        RootState.setRunning(false)
    }

    /** Latest status JSON written by [RootMain], or null if the daemon isn't running / su unavailable. */
    fun readStatus(): String? {
        val out = RootShell.exec("$ALIVE_CHECK; cat ${RootMain.STATUS_FILE} 2>/dev/null") ?: return null
        val running = out.lineSequence().firstOrNull()?.trim() == "RUNNING"
        RootState.setRunning(running)
        if (!running) return null
        return out.lineSequence().drop(1).joinToString("\n").trim().takeIf { it.startsWith("{") }
    }

    /** Guided-setup capture lock on/off; the app refreshes it while setup is open. */
    fun setCapture(on: Boolean) {
        if (RootState.granted.value == true) {
            RootShell.exec(if (on) "touch ${RootMain.CAPTURE_FILE}" else "rm -f ${RootMain.CAPTURE_FILE}")
        }
    }

    fun readLog(lines: Int): String = RootShell.exec(
        "logcat -d -v time -t ${lines.coerceIn(10, 2000)} -s joyncon_native:V JoynConRoot:V AndroidRuntime:E DEBUG:V; " +
            "echo; echo '--- root daemon output ---'; tail -n 40 $LOG_FILE 2>/dev/null"
    ) ?: ROOT_DENIED

    fun clearLog() {
        RootShell.exec("logcat -c")
    }

    fun diagnostics(): String {
        fun run(cmd: String) = (RootShell.exec(cmd) ?: ROOT_DENIED).trim()
        fun line(k: String, v: String) = k.padEnd(18) + v.trim() + "\n"
        return buildString {
            appendLine("== JoynCon root diagnostics ==")
            append(line("id", run("id")))
            append(line("SELinux mode", run("getenforce")))
            append(line("Android", run("getprop ro.build.version.release") + " (SDK " + run("getprop ro.build.version.sdk") + "), " + run("getprop ro.product.model")))
            append(line("Kernel", run("uname -r")))
            append(line("Root daemon", run(ALIVE_CHECK)))
            append(line("/dev/uinput", run("ls -lZ /dev/uinput 2>&1")))
            append(line("/dev/hidraw (NFC)", run("ls -l /dev/hidraw* 2>&1 | head -4")))
            append(line("Gyro (IMU) nodes", run("getevent -p 2>/dev/null | grep -c 'Joy-Con IMU'")))
            appendLine()
            appendLine("-- Input devices (getevent -p, names only) --")
            appendLine(run("getevent -p 2>&1 | grep -E '^add device|name:' | head -60"))
            appendLine()
            appendLine("-- Engine status --")
            appendLine(readStatus() ?: "(daemon not running)")
            appendLine()
            appendLine("-- Daemon output (last 15 lines) --")
            appendLine(run("tail -n 15 $LOG_FILE 2>/dev/null"))
        }
    }

    fun gyroReport(): String = com.eastonseidel.joyncon.shizuku.GyroReport.build { RootShell.exec(it) ?: ROOT_DENIED }

    private const val KL_DIR = "/data/system/devices/keylayout"

    /**
     * Android reads controller gyro only from "sensor" lines in the key layout. For the current virtual
     * controller (padId "vvvv:pppp:rrrr" from the engine status), writes a version-specific copy of its
     * layout into /data/system/devices/keylayout with the six sensor lines added. Version-specific
     * files win over the system's plain Vendor_..._Product_....kl, so the buttons stay exactly the same.
     */
    fun installSensorLayout(padId: String): String {
        val parts = padId.split(":")
        if (parts.size != 3 || parts.any { !it.matches(Regex("[0-9a-f]{4}")) }) return "Unknown controller id '$padId' (tap Connect first)."
        val (v, p, ver) = parts
        val name = "Vendor_${v}_Product_${p}_Version_${ver}.kl"
        val srcs = listOf("/odm", "/vendor", "/system").flatMap { root ->
            listOf("$root/usr/keylayout/Vendor_${v}_Product_${p}_Version_${ver}.kl", "$root/usr/keylayout/Vendor_${v}_Product_${p}.kl")
        } + "/system/usr/keylayout/Generic.kl"
        val sensors = (0..5).joinToString("\\n") { i ->
            "sensor 0x0$i ${if (i < 3) "ACCELEROMETER" else "GYROSCOPE"} ${"XYZ"[i % 3]}"
        }
        val cmd = "src=''; for f in ${srcs.joinToString(" ")}; do [ -f \$f ] && src=\$f && break; done; " +
            "mkdir -p $KL_DIR; t=$KL_DIR/$name; cat \$src > \$t; " +
            "grep -q '^sensor ' \$t || printf '\\n# Added by JoynCon: controller gyro / accelerometer\\n$sensors\\n' >> \$t; " +
            "chown system:system $KL_DIR \$t; chmod 775 $KL_DIR; chmod 644 \$t; restorecon -R $KL_DIR 2>/dev/null; " +
            "echo \"from: \$src\"; echo \"wrote: \$t\"; grep '^sensor' \$t"
        return RootShell.exec(cmd) ?: ROOT_DENIED
    }

    fun removeSensorLayouts(): String =
        RootShell.exec("rm -f $KL_DIR/*.kl && echo removed; ls -l $KL_DIR 2>&1") ?: ROOT_DENIED

    /** Doze whitelist + background app-ops, as root. */
    fun keepAlive(packageName: String): String = RootShell.exec(
        "for c in 'cmd deviceidle whitelist +$packageName' 'cmd appops set $packageName RUN_IN_BACKGROUND allow' " +
            "'cmd appops set $packageName RUN_ANY_IN_BACKGROUND allow' 'cmd appops set $packageName WAKE_LOCK allow'; " +
            "do echo \"\$c -> \$(\$c 2>&1)\"; done"
    ) ?: ROOT_DENIED

    /**
     * Reads one NFC tag on the right Joy-Con in a separate root process (`RootMain --nfc`), so the
     * merge daemon and the shared su shell aren't blocked while it waits for a tag.
     */
    fun nfcScan(context: Context, timeoutMs: Int, readData: Boolean): String = runCatching {
        val p = ProcessBuilder("su", "-c", "${launchPrefix(context)} --nfc $timeoutMs${if (readData) " --read" else ""} 2>&1")
            .redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(timeoutMs + 20_000L, TimeUnit.MILLISECONDS)
        out.lines().lastOrNull { it.trim().startsWith("{") }?.trim()
            ?: "{\"ok\":false,\"error\":\"No result from the root NFC reader: ${out.takeLast(200).replace("\"", "'").replace("\n", " ")}\",\"log\":[]}"
    }.getOrElse { "{\"ok\":false,\"error\":\"su failed: ${it.message?.replace("\"", "'")}\",\"log\":[]}" }

    // Kill by PID file only: `pkill -f RootMain` would also match (and kill) this very su shell,
    // whose own command line contains the class name.
    private fun stopCommand() =
        "if [ -f ${RootMain.PID_FILE} ]; then kill \$(cat ${RootMain.PID_FILE}) 2>/dev/null; rm -f ${RootMain.PID_FILE}; sleep 1; fi"
}
