package com.eastonseidel.joyncon.root

import java.io.BufferedReader
import java.io.BufferedWriter

/**
 * One long-lived `su` shell, so polling (the configurator reads the status file several times a
 * second) costs a single root grant instead of a Magisk prompt/toast per command.
 */
object RootShell {
    private var proc: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    /** Runs [cmd] as root and returns its output, or null if su isn't available. Blocking: call off the main thread. */
    @Synchronized
    fun exec(cmd: String): String? = try {
        val p = proc?.takeIf { it.isAlive } ?: ProcessBuilder("su").redirectErrorStream(true).start().also {
            proc = it
            writer = it.outputStream.bufferedWriter()
            reader = it.inputStream.bufferedReader()
        }
        val marker = "__JOYNCON_END_${System.nanoTime()}__"
        writer!!.apply {
            write("$cmd\necho\necho $marker\n")
            flush()
        }
        val out = StringBuilder()
        var finished = false
        while (true) {
            val line = reader!!.readLine() ?: break
            if (line == marker) { finished = true; break }
            out.append(line).append('\n')
        }
        if (!finished) {
            p.destroy()
            proc = null
            null
        } else {
            out.toString().trimEnd()
        }
    } catch (e: Exception) {
        proc = null
        null
    }
}
