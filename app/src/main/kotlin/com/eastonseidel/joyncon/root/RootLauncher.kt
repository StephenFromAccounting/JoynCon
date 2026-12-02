package com.eastonseidel.joyncon.root

import android.content.Context
import com.eastonseidel.joyncon.data.MappingJson
import com.eastonseidel.joyncon.data.RemapRepository
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Starts/stops [RootMain] through `su`. Every call is blocking I/O, so all of it runs on Dispatchers.IO. */
object RootLauncher {
    private const val LOG_FILE = "/data/local/tmp/joyncon_root.log"
    private const val MAIN_CLASS = "com.eastonseidel.joyncon.root.RootMain"

    suspend fun start(context: Context): String = withContext(Dispatchers.IO) {
        val config = RemapRepository(context.applicationContext).configFlow.first()
        val mappingFile = File(context.filesDir, "root_mapping.json")
        mappingFile.writeText(MappingJson.encode(config))
        val info = context.applicationInfo
        val cmd = stopCommand() + "; " +
            "CLASSPATH=${info.sourceDir} setsid nohup app_process " +
            "-Djava.library.path=${info.nativeLibraryDir} /system/bin $MAIN_CLASS " +
            "${mappingFile.absolutePath} > $LOG_FILE 2>&1 < /dev/null & " +
            "sleep 4; cat $LOG_FILE"
        su(cmd)
    }

    /** Writes the mapping file that a running [RootMain] watches; it re-applies it within ~150 ms. */
    suspend fun pushMapping(context: Context, config: com.eastonseidel.joyncon.model.RemapConfig) = withContext(Dispatchers.IO) {
        runCatching { File(context.filesDir, "root_mapping.json").writeText(MappingJson.encode(config)) }
    }

    /** Latest status JSON written by [RootMain], or null if root mode isn't running / su unavailable. */
    suspend fun readStatus(): String? = withContext(Dispatchers.IO) {
        RootShell.exec("cat ${RootMain.STATUS_FILE} 2>/dev/null")?.takeIf { it.startsWith("{") }
    }

    suspend fun stop(): String = withContext(Dispatchers.IO) { su(stopCommand() + "; echo stopped") }

    suspend fun log(): String = withContext(Dispatchers.IO) { su("tail -n 25 $LOG_FILE") }

    // Kill by PID file only: `pkill -f RootMain` would also match (and kill) this very su shell,
    // whose own command line contains the class name.
    private fun stopCommand() =
        "if [ -f ${RootMain.PID_FILE} ]; then kill \$(cat ${RootMain.PID_FILE}) 2>/dev/null; rm -f ${RootMain.PID_FILE}; sleep 1; fi"

    private fun su(cmd: String): String = runCatching {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(30, TimeUnit.SECONDS)) {
            p.destroy()
            "su timed out"
        } else {
            out.ifBlank { "exit code ${p.exitValue()}" }
        }
    }.getOrElse { "su failed: ${it.message}" }
}
