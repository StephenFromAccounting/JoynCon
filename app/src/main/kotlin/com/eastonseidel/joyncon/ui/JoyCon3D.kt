package com.eastonseidel.joyncon.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.eastonseidel.joyncon.joycon.JoyConIds
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// The model. Built in code from Nintendo's measurements: Joy-Con body 102 mm tall x 35.9 mm wide,
// 13.9 mm thick (the console body; 28.4 mm is only with the stick). The rail side is straight, the
// outer side has big rounded corners, like the real thing. A stick ring shows which side is the
// front, and a pixel-font L / R sits in the bottom outer corner.
// ---------------------------------------------------------------------------------------------

enum class JoyConSide { LEFT, RIGHT }
enum class ModelStyle(val label: String) { PIXEL("8-bit"), OUTLINE("Outline") }

data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3(x * s, y * s, z * s)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len() = sqrt(dot(this))
    fun norm() = len().let { if (it < 1e-6f) this else this * (1f / it) }
}

/** Unit quaternion (w, x, y, z). */
data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    operator fun times(q: Quat) = Quat(
        w * q.w - x * q.x - y * q.y - z * q.z,
        w * q.x + x * q.w + y * q.z - z * q.y,
        w * q.y - x * q.z + y * q.w + z * q.x,
        w * q.z + x * q.y - y * q.x + z * q.w,
    )
    fun conj() = Quat(w, -x, -y, -z)
    fun normalized(): Quat { val n = sqrt(w * w + x * x + y * y + z * z); return Quat(w / n, x / n, y / n, z / n) }
    fun rotate(v: V3): V3 { val r = this * Quat(0f, v.x, v.y, v.z) * conj(); return V3(r.x, r.y, r.z) }
    companion object { val IDENTITY = Quat(1f, 0f, 0f, 0f) }
}

private const val BODY_W = 35.9f
private const val BODY_H = 102f
private const val BODY_T = 13.9f
private const val CORNER_R = 15f

/** Face outline in the x/y plane (mm, centred). Rounded on the outer side only. */
private fun outline(side: JoyConSide): List<Pair<Float, Float>> {
    val hw = BODY_W / 2; val hh = BODY_H / 2
    val outer = if (side == JoyConSide.LEFT) -1f else 1f   // outer side: left edge for (L), right edge for (R)
    val pts = mutableListOf<Pair<Float, Float>>()
    // Rail side, top then bottom (straight).
    pts += -outer * hw to -hh
    pts += -outer * hw to hh
    // Outer bottom corner (y down = +), then outer top corner.
    val cxo = outer * (hw - CORNER_R)
    for (i in 0..6) { // bottom
        val a = (PI / 2 * i / 6).toFloat()
        pts += (cxo + outer * CORNER_R * sin(a)) to (hh - CORNER_R + CORNER_R * cos(a))
    }
    for (i in 0..6) { // top
        val a = (PI / 2 * i / 6).toFloat()
        pts += (cxo + outer * CORNER_R * cos(a)) to (-hh + CORNER_R - CORNER_R * sin(a))
    }
    return pts
}

private val GLYPH_L = listOf("10000", "10000", "10000", "10000", "10000", "10000", "11111")
private val GLYPH_R = listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001")

private class Face(val pts: List<V3>, val normal: V3, val base: Color, val kind: Int) // kind: 0 body, 1 front, 2 glyph, 3 stick

private fun buildFaces(side: JoyConSide): List<Face> {
    val o = outline(side)
    val zf = BODY_T / 2; val zb = -BODY_T / 2
    val front = o.map { V3(it.first, it.second, zf) }
    val back = o.map { V3(it.first, it.second, zb) }.reversed()
    val faces = mutableListOf<Face>()
    val bodyCol = Color(0xFFDADADA)
    faces += Face(front, V3(0f, 0f, 1f), Color(0xFFEFEFEF), 1)
    faces += Face(back, V3(0f, 0f, -1f), bodyCol, 0)
    for (i in o.indices) {
        val a = o[i]; val b = o[(i + 1) % o.size]
        val quad = listOf(V3(a.first, a.second, zf), V3(b.first, b.second, zf), V3(b.first, b.second, zb), V3(a.first, a.second, zb))
        // Outward normal of this side strip, whatever the outline's winding.
        val dx = b.first - a.first; val dy = b.second - a.second
        var n = V3(dy, -dx, 0f).norm()
        if (n.x * (a.first + b.first) + n.y * (a.second + b.second) < 0) n = n * -1f
        faces += Face(quad, n, bodyCol, 0)
    }
    // Stick ring (left stick near the top, right stick lower down), slightly in front of the face.
    val stickY = if (side == JoyConSide.LEFT) -BODY_H * 0.24f else BODY_H * 0.08f
    val ring = (0 until 16).map { i -> val a = (2 * PI * i / 16).toFloat(); V3(9f * cos(a), stickY + 9f * sin(a), zf + 0.3f) }
    faces += Face(ring, V3(0f, 0f, 1f), Color(0xFF3A3A3A), 3)
    // Pixel-font letter in the bottom outer corner.
    val glyph = if (side == JoyConSide.LEFT) GLYPH_L else GLYPH_R
    val px = 2.2f
    val outer = if (side == JoyConSide.LEFT) -1f else 1f
    val gx0 = if (outer < 0) -BODY_W / 2 + 5f else BODY_W / 2 - 5f - 5 * px
    val gy0 = BODY_H / 2 - 7f - 7 * px
    for ((row, line) in glyph.withIndex()) for ((col, c) in line.withIndex()) if (c == '1') {
        val x = gx0 + col * px; val y = gy0 + row * px; val z = zf + 0.4f
        faces += Face(listOf(V3(x, y, z), V3(x + px, y, z), V3(x + px, y + px, z), V3(x, y + px, z)), V3(0f, 0f, 1f), Color(0xFF111111), 2)
    }
    return faces
}

// ---------------------------------------------------------------------------------------------
// Orientation: gyro integration with a light accelerometer correction (Mahony-style), so it
// follows fast twists from the gyro but doesn't slowly drift off level.
// ---------------------------------------------------------------------------------------------
class JoyConOrientation {
    var q by mutableStateOf(Quat.IDENTITY)
        private set
    private var lastNs = 0L
    private var accel: V3? = null
    /** "Up" when last recentred (or first seen), in the controller's frame: the level the model returns to. */
    private var refUp: V3? = null
    var invertX = false; var invertY = false; var invertZ = false

    fun onAccel(v: FloatArray) {
        val a = V3(v[0], v[1], v[2])
        accel = a
        if (refUp == null && a.len() > 1f) refUp = q.rotate(a.norm())
    }

    fun onGyro(v: FloatArray, timestampNs: Long) {
        if (lastNs == 0L) { lastNs = timestampNs; return }
        val dt = ((timestampNs - lastNs) / 1e9f).coerceIn(0f, 0.05f)
        lastNs = timestampNs
        var w = V3(if (invertX) -v[0] else v[0], if (invertY) -v[1] else v[1], if (invertZ) -v[2] else v[2])
        val ref = refUp
        accel?.let { a ->
            if (ref != null && a.len() > 1f) {
                // Expected "up" in the controller's frame vs measured; nudge the rotation towards it.
                val upBody = q.conj().rotate(ref)
                val err = a.norm().cross(upBody)
                w = w + err * 1.5f
            }
        }
        val angle = w.len() * dt
        if (angle > 1e-6f) {
            val axis = w * (1f / w.len())
            val s = sin(angle / 2)
            q = (q * Quat(cos(angle / 2), axis.x * s, axis.y * s, axis.z * s)).normalized()
        }
    }

    /** Model faces you again, and however you're holding the Joy-Con now counts as level. */
    fun recenter() { q = Quat.IDENTITY; lastNs = 0L; refUp = accel?.takeIf { it.len() > 1f }?.norm() }
}

/** The real Joy-Con of this side as Android sees it, if Android gives it a gyro. */
private fun joyConSensors(context: Context, side: JoyConSide): Pair<String, SensorManager>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val im = context.getSystemService(InputManager::class.java) ?: return null
    val want = if (side == JoyConSide.LEFT) com.eastonseidel.joyncon.model.JoyConRole.LEFT else com.eastonseidel.joyncon.model.JoyConRole.RIGHT
    for (id in im.inputDeviceIds) {
        val d: InputDevice = im.getInputDevice(id) ?: continue
        if (d.vendorId != JoyConIds.VENDOR_NINTENDO || JoyConIds.roleFor(d.productId) != want) continue
        val sm = d.sensorManager
        if (sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null) return d.name to sm
    }
    return null
}

/** Follows one Joy-Con's own gyro + accelerometer. Returns the device name, or null if none. */
@Composable
fun rememberJoyConMotion(side: JoyConSide, orientation: JoyConOrientation, refreshKey: Int): String? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var name by remember { mutableStateOf<String?>(null) }
    DisposableEffect(refreshKey) {
        val found = joyConSensors(context, side)
        name = found?.first
        val sm = found?.second
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_GYROSCOPE -> orientation.onGyro(e.values, e.timestamp)
                    Sensor.TYPE_ACCELEROMETER -> orientation.onAccel(e.values)
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { runCatching { sm?.unregisterListener(listener) } }
    }
    return name
}

/** Draws one Joy-Con at [orientation], in 8-bit (low-res, blocky) or outline style. */
@Composable
fun JoyCon3DView(side: JoyConSide, orientation: JoyConOrientation, style: ModelStyle, modifier: Modifier = Modifier, outlineColor: Color = Color.White) {
    val faces = remember(side) { buildFaces(side) }
    // 8-bit: render to a tiny bitmap and blow it up with no smoothing.
    val lowRes = remember { ImageBitmap(96, 96) }
    val q = orientation.q
    Canvas(modifier.aspectRatio(1f)) {
        if (style == ModelStyle.PIXEL) {
            val small = Size(lowRes.width.toFloat(), lowRes.height.toFloat())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(lowRes), small) {
                drawRect(Color.Transparent, size = size, blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                renderModel(faces, q, filled = true, outline = Color.Black)
            }
            drawImage(lowRes, dstSize = IntSize(size.width.toInt(), size.height.toInt()), dstOffset = IntOffset.Zero, filterQuality = FilterQuality.None)
        } else {
            renderModel(faces, q, filled = false, outline = outlineColor)
        }
    }
}

private fun DrawScope.renderModel(faces: List<Face>, q: Quat, filled: Boolean, outline: Color) {
    // Locked in place: it only turns about its own centre. Orthographic (no perspective shift) and sized for
    // its longest diagonal (~109 mm), so it never moves, grows or leaves the box at any angle.
    val scale = minOf(size.width, size.height) / 112f
    val light = V3(-0.4f, -0.6f, 0.7f).norm()
    fun project(p: V3): Offset {
        val r = q.rotate(p)
        return Offset(size.width / 2 + r.x * scale, size.height / 2 + r.y * scale)
    }
    data class Drawn(val face: Face, val depth: Float, val n: V3)
    val visible = faces.mapNotNull { f ->
        val n = q.rotate(f.normal)
        // Screen y points down, so "towards the viewer" is +z.
        if (n.z <= 0.02f) null else Drawn(f, f.pts.map { q.rotate(it).z }.average().toFloat(), n)
    }.sortedBy { it.depth }
    for (d in visible) {
        val path = Path().apply {
            d.face.pts.forEachIndexed { i, p -> val s = project(p); if (i == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y) }
            close()
        }
        if (filled) {
            val shade = (0.55f + 0.45f * maxOf(0f, d.n.dot(light))).coerceIn(0f, 1f)
            // 8-bit palette: snap the shade to 4 levels.
            val level = (shade * 4).toInt().coerceIn(1, 4) / 4f
            val c = d.face.base
            val col = if (d.face.kind >= 2) c else Color(c.red * level, c.green * level, c.blue * level, 1f)
            drawPath(path, col)
            if (d.face.kind != 2) drawPath(path, outline, style = Stroke(1f))
        } else {
            if (d.face.kind == 2) drawPath(path, outline) else drawPath(path, outline, style = Stroke(2.5f))
        }
    }
}
