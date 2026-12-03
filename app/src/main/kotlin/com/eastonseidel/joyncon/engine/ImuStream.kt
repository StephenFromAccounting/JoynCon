package com.eastonseidel.joyncon.engine

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** One Joy-Con's motion: accel m/s² (ax, ay, az), gyro rad/s (gx, gy, gz), raw driver values. */
data class ImuSide(val ok: Boolean, val grabbed: Boolean, val seq: Long, val v: FloatArray, val raw: IntArray)
data class ImuFrame(val left: ImuSide, val right: ImuSide, val atNs: Long)

/**
 * Both Joy-Cons' gyro + accelerometer straight from the engine (root daemon or Shizuku bridge), over
 * 127.0.0.1:47011. Doesn't depend on Android turning the Joy-Cons into sensors (it doesn't: their
 * key layout files have no "sensor" lines). Runs while at least one screen is listening.
 */
object ImuStream {
    const val PORT = 47011

    private val _frame = MutableStateFlow<ImuFrame?>(null)
    val frame: StateFlow<ImuFrame?> = _frame
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    /** Frames per second actually received (about 100 when it's working). */
    private val _rate = MutableStateFlow(0)
    val rate: StateFlow<Int> = _rate

    private val listeners = CopyOnWriteArrayList<(ImuFrame) -> Unit>()
    private var users = 0
    @Volatile private var thread: Thread? = null

    @Synchronized
    fun subscribe(listener: ((ImuFrame) -> Unit)? = null) {
        listener?.let { listeners += it }
        users++
        if (thread == null) thread = Thread(::run, "ImuStream").apply { isDaemon = true; start() }
    }

    @Synchronized
    fun unsubscribe(listener: ((ImuFrame) -> Unit)? = null) {
        listener?.let { listeners -= it }
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) { thread?.interrupt(); thread = null }
    }

    private fun side(o: JSONObject?): ImuSide {
        if (o == null) return ImuSide(false, false, 0, FloatArray(6), IntArray(6))
        val v = o.optJSONArray("v"); val r = o.optJSONArray("raw")
        return ImuSide(
            ok = o.optBoolean("ok"), grabbed = o.optBoolean("grab"), seq = o.optLong("seq"),
            v = FloatArray(6) { (v?.optDouble(it) ?: 0.0).toFloat() },
            raw = IntArray(6) { r?.optInt(it) ?: 0 },
        )
    }

    private fun run() {
        val me = Thread.currentThread()
        while (!me.isInterrupted && thread === me) {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", PORT), 1500)
                    s.soTimeout = 2000
                    _connected.value = true
                    _error.value = null
                    val reader = s.getInputStream().bufferedReader()
                    var count = 0
                    var windowStart = System.nanoTime()
                    while (!me.isInterrupted && thread === me) {
                        val line = reader.readLine() ?: break
                        val o = JSONObject(line)
                        val f = ImuFrame(side(o.optJSONObject("l")), side(o.optJSONObject("r")), System.nanoTime())
                        _frame.value = f
                        listeners.forEach { runCatching { it(f) } }
                        count++
                        if (f.atNs - windowStart > 1_000_000_000L) { _rate.value = count; count = 0; windowStart = f.atNs }
                    }
                }
            } catch (e: Exception) {
                _error.value = e.message ?: e.javaClass.simpleName
            }
            _connected.value = false
            _rate.value = 0
            try { Thread.sleep(1000) } catch (_: InterruptedException) { break }
        }
    }
}
