package com.eastonseidel.joyncon.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Whether su works for this app, and whether the root merge daemon is alive. */
object RootState {
    private val _granted = MutableStateFlow<Boolean?>(null) // null = not checked yet
    val granted: StateFlow<Boolean?> = _granted

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /** One su round-trip. The first call is what makes Magisk show its grant prompt. */
    suspend fun refresh() = withContext(Dispatchers.IO) { refreshBlocking() }

    fun refreshBlocking() {
        val out = RootShell.exec("id -u; " + RootLauncher.ALIVE_CHECK)
        if (out == null) {
            _granted.value = false
            _running.value = false
        } else {
            val lines = out.lines().map { it.trim() }
            _granted.value = lines.firstOrNull() == "0"
            _running.value = lines.contains("RUNNING")
        }
    }

    internal fun setRunning(running: Boolean) {
        _running.value = running
    }
}
