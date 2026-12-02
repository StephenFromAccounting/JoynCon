package com.eastonseidel.joyncon.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Whether su works for this app, and whether the root merge process is alive. */
object RootState {
    private val _granted = MutableStateFlow<Boolean?>(null) // null = not checked yet
    val granted: StateFlow<Boolean?> = _granted

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /** One su round-trip. The first call is what makes Magisk show its grant prompt. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val out = RootShell.exec(
            "id -u; if [ -f ${RootMain.PID_FILE} ] && kill -0 \$(cat ${RootMain.PID_FILE}) 2>/dev/null; " +
                "then echo RUNNING; else echo STOPPED; fi"
        )
        if (out == null) {
            _granted.value = false
            _running.value = false
        } else {
            val lines = out.lines().map { it.trim() }
            _granted.value = lines.firstOrNull() == "0"
            _running.value = lines.contains("RUNNING")
        }
    }
}
