package com.eastonseidel.joyncon.root

import android.content.Context
import com.eastonseidel.joyncon.data.MappingJson
import com.eastonseidel.joyncon.data.RemapRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
        val cmd = stopCommand() + "; rm -f ${RootMain.CAPTURE_FILE}; " +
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

    /** App-lifetime scope for work that must finish even after the screen that started it is gone. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Lifts the capture lock without depending on the caller's (possibly already cancelled) scope. */
    fun releaseCaptureAsync() {
        appScope.launch { setCapture(false) }
    }

    /** Guided-setup capture lock on/off (refresh it with on=true every ~20 s while setup is open). */
    suspend fun setCapture(on: Boolean) = withContext(Dispatchers.IO) {
        // Only when root is known to work: never trigger a su prompt just for the lock.
        if (RootState.granted.value == true) {
            RootShell.exec(if (on) "touch ${RootMain.CAPTURE_FILE}" else "rm -f ${RootMain.CAPTURE_FILE}")
        }
    }

    suspend fun stop(): String = withContext(Dispatchers.IO) { su(stopCommand() + "; echo stopped") }

    suspend fun log(): String = withContext(Dispatchers.IO) { su("tail -n 25 $LOG_FILE") }

    // Kill by PID file only: `pkill -f RootMain` would also match (and kill) this very su shell,
    // whose own command line contains the class name.
    private fun stopCommand() =
        "if [ -f ${RootMain.PID_FILE} ]; then kill \$(cat ${RootMain.PID_FILE}) 2>/dev/null; rm -f ${RootMain.PID_FILE}; sleep 1; fi"

    const val ROOT_DENIED =
        "Root permission denied. Open Magisk > Superuser > JoynCon, switch it ON, then try again."

    /** Runs through the shared long-lived su shell, so Magisk asks once per app session at most. */
    private fun su(cmd: String): String = RootShell.exec(cmd)?.ifBlank { "(no output)" } ?: ROOT_DENIED
}
