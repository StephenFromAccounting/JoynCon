package com.eastonseidel.joyncon.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eastonseidel.joyncon.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Every control drawn on the test picture (assets: res/drawable-nodpi/controller_test.jpg). */
enum class TestButton(val label: String) {
    L("L"), ZL("ZL"), R("R"), ZR("ZR"),
    MINUS("−"), PLUS("+"), HOME("Home"), CAPTURE("Capture"),
    LSTICK("Left stick (click)"), RSTICK("Right stick (click)"),
    DUP("D-pad ↑"), DDOWN("D-pad ↓"), DLEFT("D-pad ←"), DRIGHT("D-pad →"),
    A("A"), B("B"), X("X"), Y("Y"),
    GYRO("Gyro"), NFC("NFC"),
}

enum class ZoneShape { ROUND, STICK, SQUARE, BAR, BUMPER, TRIGGER }

/** Centre and half-size of a control, as fractions of the picture's width / height. */
data class Zone(val button: TestButton, val shape: ZoneShape, val cx: Float, val cy: Float, val rx: Float, val ry: Float)

/** Measured on the 1792×2400 picture. */
private val ZONES = listOf(
    Zone(TestButton.L, ZoneShape.BUMPER, 0.2306f, 0.0542f, 0.0847f, 0.0127f),
    Zone(TestButton.ZL, ZoneShape.TRIGGER, 0.2331f, 0.1184f, 0.0636f, 0.0249f),
    Zone(TestButton.R, ZoneShape.BUMPER, 0.7748f, 0.0542f, 0.0847f, 0.0127f),
    Zone(TestButton.ZR, ZoneShape.TRIGGER, 0.7748f, 0.1184f, 0.0636f, 0.0249f),
    Zone(TestButton.MINUS, ZoneShape.BAR, 0.3347f, 0.5356f, 0.0194f, 0.0063f),
    Zone(TestButton.PLUS, ZoneShape.ROUND, 0.6659f, 0.5356f, 0.0206f, 0.0154f),
    Zone(TestButton.LSTICK, ZoneShape.STICK, 0.2718f, 0.6079f, 0.0496f, 0.0371f),
    Zone(TestButton.DUP, ZoneShape.ROUND, 0.2718f, 0.7019f, 0.0254f, 0.0190f),
    Zone(TestButton.DLEFT, ZoneShape.ROUND, 0.2222f, 0.7372f, 0.0254f, 0.0190f),
    Zone(TestButton.DRIGHT, ZoneShape.ROUND, 0.3214f, 0.7372f, 0.0254f, 0.0190f),
    Zone(TestButton.DDOWN, ZoneShape.ROUND, 0.2718f, 0.7729f, 0.0254f, 0.0190f),
    Zone(TestButton.CAPTURE, ZoneShape.SQUARE, 0.3069f, 0.8312f, 0.0206f, 0.0154f),
    Zone(TestButton.X, ZoneShape.ROUND, 0.7300f, 0.5722f, 0.0254f, 0.0190f),
    Zone(TestButton.Y, ZoneShape.ROUND, 0.6804f, 0.6084f, 0.0254f, 0.0190f),
    Zone(TestButton.A, ZoneShape.ROUND, 0.7797f, 0.6084f, 0.0254f, 0.0190f),
    Zone(TestButton.B, ZoneShape.ROUND, 0.7300f, 0.6445f, 0.0254f, 0.0190f),
    Zone(TestButton.RSTICK, ZoneShape.STICK, 0.7300f, 0.7390f, 0.0496f, 0.0371f),
    Zone(TestButton.HOME, ZoneShape.ROUND, 0.6943f, 0.8271f, 0.0266f, 0.0199f),
)

private const val PIC_W = 1792f
private const val PIC_H = 2400f

/**
 * Live controller state for the test screen. MainActivity feeds it every gamepad key and joystick
 * motion event while the screen is open (and swallows them, so B / Back can't leave the screen).
 * It reads what Android itself receives, so it tests the whole chain: Joy-Cons -> engine -> virtual
 * controller -> Android, exactly as a game sees it.
 */
object ControllerTestBus {
    @Volatile var active = false

    val pressed = mutableStateListOf<TestButton>()
    /** Everything pressed at least once since the screen opened / was reset. */
    val tested = mutableStateListOf<TestButton>()
    var lx by mutableFloatStateOf(0f)
    var ly by mutableFloatStateOf(0f)
    var rx by mutableFloatStateOf(0f)
    var ry by mutableFloatStateOf(0f)
    var lt by mutableFloatStateOf(0f)
    var rt by mutableFloatStateOf(0f)
    var lastEvent by mutableStateOf("Press anything on the Joy-Cons")
    var device by mutableStateOf("")

    var gx by mutableFloatStateOf(0f)
    var gy by mutableFloatStateOf(0f)
    var gz by mutableFloatStateOf(0f)
    var gyroDevice by mutableStateOf<String?>(null)
    var nfcResult by mutableStateOf<String?>(null)

    fun markTested(b: TestButton) { if (b !in tested) tested.add(b) }

    fun reset() {
        gx = 0f; gy = 0f; gz = 0f; nfcResult = null
        pressed.clear(); tested.clear()
        lx = 0f; ly = 0f; rx = 0f; ry = 0f; lt = 0f; rt = 0f
        lastEvent = "Press anything on the Joy-Cons"
    }

    private fun isController(source: Int) =
        source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD

    /** Android key codes are by position (A = bottom, B = right, X = left, Y = top), as on every profile. */
    private fun buttonFor(keyCode: Int): TestButton? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> TestButton.B
        KeyEvent.KEYCODE_BUTTON_B -> TestButton.A
        KeyEvent.KEYCODE_BUTTON_X -> TestButton.Y
        KeyEvent.KEYCODE_BUTTON_Y -> TestButton.X
        KeyEvent.KEYCODE_BUTTON_L1 -> TestButton.L
        KeyEvent.KEYCODE_BUTTON_R1 -> TestButton.R
        KeyEvent.KEYCODE_BUTTON_L2 -> TestButton.ZL
        KeyEvent.KEYCODE_BUTTON_R2 -> TestButton.ZR
        KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK -> TestButton.MINUS
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> TestButton.PLUS
        KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_HOME -> TestButton.HOME
        KeyEvent.KEYCODE_BUTTON_C, KeyEvent.KEYCODE_BUTTON_Z, KeyEvent.KEYCODE_MEDIA_RECORD,
        KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_SYSRQ -> TestButton.CAPTURE
        KeyEvent.KEYCODE_BUTTON_THUMBL -> TestButton.LSTICK
        KeyEvent.KEYCODE_BUTTON_THUMBR -> TestButton.RSTICK
        KeyEvent.KEYCODE_DPAD_UP -> TestButton.DUP
        KeyEvent.KEYCODE_DPAD_DOWN -> TestButton.DDOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> TestButton.DLEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> TestButton.DRIGHT
        else -> null
    }

    private fun set(b: TestButton, down: Boolean) {
        if (down) {
            if (b !in pressed) pressed.add(b)
            if (b !in tested) tested.add(b)
        } else {
            pressed.remove(b)
        }
    }

    /** True if the event was used (the activity then doesn't pass it on). */
    fun onKey(e: KeyEvent): Boolean {
        if (!active || !isController(e.source)) return false
        device = e.device?.name ?: ""
        val b = buttonFor(e.keyCode)
        val down = e.action == KeyEvent.ACTION_DOWN
        if (e.repeatCount == 0) {
            lastEvent = "${KeyEvent.keyCodeToString(e.keyCode)} ${if (down) "down" else "up"}" + (b?.let { " → ${it.label}" } ?: " (not on the picture)")
        }
        if (b != null) set(b, down)
        return true
    }

    fun onMotion(e: MotionEvent): Boolean {
        if (!active || !isController(e.source) || e.action != MotionEvent.ACTION_MOVE) return false
        val dev = e.device ?: return false
        device = dev.name
        // A stick axis goes negative; a trigger axis only 0..1. Pick the right stick's axes by that.
        fun isStick(axis: Int) = (dev.getMotionRange(axis, e.source)?.min ?: 0f) < -0.5f
        fun v(axis: Int) = e.getAxisValue(axis)
        lx = v(MotionEvent.AXIS_X)
        ly = v(MotionEvent.AXIS_Y)
        rx = if (isStick(MotionEvent.AXIS_Z)) v(MotionEvent.AXIS_Z) else v(MotionEvent.AXIS_RX)
        ry = if (isStick(MotionEvent.AXIS_RZ)) v(MotionEvent.AXIS_RZ) else v(MotionEvent.AXIS_RY)
        lt = maxOf(v(MotionEvent.AXIS_LTRIGGER), v(MotionEvent.AXIS_BRAKE), if (isStick(MotionEvent.AXIS_Z)) 0f else v(MotionEvent.AXIS_Z))
        rt = maxOf(v(MotionEvent.AXIS_RTRIGGER), v(MotionEvent.AXIS_GAS), if (isStick(MotionEvent.AXIS_RZ)) 0f else v(MotionEvent.AXIS_RZ))
        // Triggers and the hat d-pad also count as presses.
        // Only when this controller really has analog triggers; digital ZL/ZR come in as key events.
        fun hasAxis(vararg axes: Int) = axes.any { dev.getMotionRange(it, e.source) != null }
        if (hasAxis(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE) || !isStick(MotionEvent.AXIS_Z) && hasAxis(MotionEvent.AXIS_Z)) {
            set(TestButton.ZL, lt > 0.5f || TestButton.ZL in pressed && lt > 0.3f)
        }
        if (hasAxis(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS) || !isStick(MotionEvent.AXIS_RZ) && hasAxis(MotionEvent.AXIS_RZ)) {
            set(TestButton.ZR, rt > 0.5f || TestButton.ZR in pressed && rt > 0.3f)
        }
        val hx = v(MotionEvent.AXIS_HAT_X)
        val hy = v(MotionEvent.AXIS_HAT_Y)
        if (dev.getMotionRange(MotionEvent.AXIS_HAT_X, e.source) != null) {
            set(TestButton.DLEFT, hx < -0.5f); set(TestButton.DRIGHT, hx > 0.5f)
            set(TestButton.DUP, hy < -0.5f); set(TestButton.DDOWN, hy > 0.5f)
        }
        // Moving a stick far counts as "tested" for that stick.
        if (abs(lx) > 0.9f || abs(ly) > 0.9f) if (TestButton.LSTICK !in tested) lastEvent = "Left stick moved"
        if (abs(rx) > 0.9f || abs(ry) > 0.9f) if (TestButton.RSTICK !in tested) lastEvent = "Right stick moved"
        return true
    }
}

/** The test suite screen: the grip picture, a barrier round every control, ⚫ on whatever is held. */
@Composable
fun ControllerTestScreen() {
    DisposableEffect(Unit) {
        ControllerTestBus.reset()
        ControllerTestBus.active = true
        onDispose { ControllerTestBus.active = false; ControllerTestBus.reset() }
    }
    val bus = ControllerTestBus
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Press every button and move both sticks. ⚫ shows what's held; a barrier turns green once that control " +
                "has worked. B / − won't leave this screen. Open the menu to exit.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Tested ${bus.tested.size} / ${TestButton.values().size}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            AppOutlinedButton(onClick = { bus.reset() }) { Text("Reset") }
        }
        ControllerPicture()
        Text(bus.lastEvent, fontWeight = FontWeight.SemiBold)
        JoyCons3DTest()
        GyroTest()
        NfcTest()
        Text(
            "LX %+.2f  LY %+.2f   RX %+.2f  RY %+.2f\nZL %.2f   ZR %.2f".format(bus.lx, bus.ly, bus.rx, bus.ry, bus.lt, bus.rt),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
        if (bus.device.isNotBlank()) Text("From: ${bus.device}", style = MaterialTheme.typography.bodySmall)
        val missing = TestButton.values().filter { it !in bus.tested }
        Text(
            if (missing.isEmpty()) "All controls passed ✅" else "Not tested yet: " + missing.joinToString(", ") { it.label },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ControllerPicture() {
    val bus = ControllerTestBus
    val density = LocalDensity.current
    val idle = MaterialTheme.colorScheme.outline
    val ok = Color(0xFF2E9E44)
    val live = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val w = maxWidth
        val h = w * (PIC_H / PIC_W)
        Box(Modifier.size(w, h)) {
            // The drawing itself is black on white, so keep a white card behind it in dark themes too.
            Image(
                painter = painterResource(R.drawable.controller_test),
                contentDescription = "Joy-Cons in the grip",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            // Barriers round every control.
            Canvas(Modifier.fillMaxSize()) {
                for (z in ZONES) {
                    val c = Offset(z.cx * size.width, z.cy * size.height)
                    val half = Size(z.rx * size.width, z.ry * size.height)
                    val tl = Offset(c.x - half.width - 6f, c.y - half.height - 6f)
                    val sz = Size(half.width * 2 + 12f, half.height * 2 + 12f)
                    val color = when {
                        z.button in bus.pressed -> live
                        z.button in bus.tested -> ok
                        else -> idle
                    }
                    val stroke = Stroke(width = if (z.button in bus.pressed) 7f else 4f)
                    when (z.shape) {
                        ZoneShape.ROUND, ZoneShape.STICK, ZoneShape.TRIGGER -> drawOval(color, tl, sz, style = stroke)
                        ZoneShape.SQUARE, ZoneShape.BAR, ZoneShape.BUMPER ->
                            drawRoundRect(color, tl, sz, CornerRadius(10f, 10f), style = stroke)
                    }
                }
            }
            // ⚫ markers.
            val wPx = with(density) { w.toPx() }
            val hPx = with(density) { h.toPx() }
            for (z in ZONES) {
                val isStick = z.shape == ZoneShape.STICK
                if (!isStick && z.button !in bus.pressed) continue
                // Sticks: always shown, centred in the stick circle and moved by the stick's data.
                val (sx, sy) = when (z.button) {
                    TestButton.LSTICK -> bus.lx to bus.ly
                    TestButton.RSTICK -> bus.rx to bus.ry
                    else -> 0f to 0f
                }
                val cx = z.cx * wPx + sx * z.rx * wPx * 0.75f
                val cy = z.cy * hPx + sy * z.ry * hPx * 0.75f
                val dotPx = (minOf(z.rx * wPx, z.ry * hPx) * if (isStick) 0.9f else 1.3f).coerceAtLeast(18f)
                val dotSp = with(density) { (if (isStick && z.button in bus.pressed) dotPx * 1.4f else dotPx).toSp() }
                Box(
                    Modifier.offset { IntOffset((cx - dotPx).roundToInt(), (cy - dotPx).roundToInt()) }
                        .size(with(density) { (dotPx * 2).toDp() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⚫", fontSize = dotSp, lineHeight = dotSp)
                }
            }
        }
    }
}

/** Gyro: read back from the merged controller exactly as a game would; ⚫ moves with the rotation. */
@Composable
private fun GyroTest() {
    val bus = ControllerTestBus
    val context = androidx.compose.ui.platform.LocalContext.current
    var refresh by androidx.compose.runtime.remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3_000); refresh++ } }
    DisposableEffect(refresh) {
        val found = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) findGyroController(context) else null
        bus.gyroDevice = found?.first?.name
        val sm = found?.second
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                bus.gx = e.values[0]; bus.gy = e.values[1]; bus.gz = e.values[2]
                if (abs(e.values[0]) > 1.5f || abs(e.values[1]) > 1.5f || abs(e.values[2]) > 1.5f) bus.markTested(TestButton.GYRO)
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        if (sensor != null && sm != null) sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME)
        onDispose { runCatching { sm?.unregisterListener(listener) } }
    }
    val ok = TestButton.GYRO in bus.tested
    SectionCard("Gyro test" + if (ok) " ✅" else "") {
        Text(
            bus.gyroDevice?.let { "Twist the Joy-Cons. Reading from: $it" }
                ?: "No merged controller with a gyro yet (Connect, both Joy-Cons, Gyro & NFC > Right/Left).",
            style = MaterialTheme.typography.bodySmall,
        )
        val idle = MaterialTheme.colorScheme.outline
        val green = Color(0xFF2E9E44)
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, 180.dp)
            Box(Modifier.size(side), contentAlignment = Alignment.TopStart) {
                Canvas(Modifier.fillMaxSize()) {
                    drawOval(if (ok) green else idle, Offset(4f, 4f), Size(size.width - 8f, size.height - 8f), style = Stroke(5f))
                    drawLine(idle, Offset(size.width / 2, 8f), Offset(size.width / 2, size.height - 8f), 2f)
                    drawLine(idle, Offset(8f, size.height / 2), Offset(size.width - 8f, size.height / 2), 2f)
                }
                val sidePx = with(density) { side.toPx() }
                val dot = sidePx * 0.09f
                // Yaw (z) moves it sideways, pitch (x) up/down; 4 rad/s reaches the edge.
                val nx = (-bus.gz / 4f).coerceIn(-1f, 1f)
                val ny = (-bus.gx / 4f).coerceIn(-1f, 1f)
                val cx = sidePx / 2 + nx * (sidePx / 2 - dot * 1.5f)
                val cy = sidePx / 2 + ny * (sidePx / 2 - dot * 1.5f)
                Box(
                    Modifier.offset { IntOffset((cx - dot).roundToInt(), (cy - dot).roundToInt()) }.size(with(density) { (dot * 2).toDp() }),
                    contentAlignment = Alignment.Center,
                ) { Text("⚫", fontSize = with(density) { dot.toSp() }) }
            }
        }
        Text("gyro x %+.2f  y %+.2f  z %+.2f rad/s".format(bus.gx, bus.gy, bus.gz), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
    }
}

/** NFC: hold an amiibo / tag on the right stick; passes when the right Joy-Con reads its ID (root). */
@Composable
private fun NfcTest() {
    val bus = ControllerTestBus
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by androidx.compose.runtime.remember { mutableStateOf(false) }
    val ok = TestButton.NFC in bus.tested
    SectionCard("NFC test" + if (ok) " ✅" else "") {
        Text("Tap Test NFC, then hold an amiibo or NFC tag on the right stick (root only).", style = MaterialTheme.typography.bodySmall)
        AppButton(enabled = !busy, onClick = {
            busy = true
            bus.nfcResult = "Hold the tag on the right stick now…"
            scope.launch {
                val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.eastonseidel.joyncon.engine.Engine.nfcScan(8_000, readData = false)
                }
                bus.nfcResult = runCatching {
                    val o = org.json.JSONObject(json)
                    if (o.optBoolean("ok")) {
                        bus.markTested(TestButton.NFC)
                        "⚫ Tag read: ${o.optString("uid")}"
                    } else "Failed: ${o.optString("error")}"
                }.getOrElse { "Unreadable result: ${json.take(200)}" }
                busy = false
            }
        }) { Text(if (busy) "Waiting for a tag…" else "Test NFC") }
        bus.nfcResult?.let { Text(it, fontWeight = FontWeight.SemiBold) }
    }
}

/**
 * Two 3D Joy-Cons, each turned by ITS OWN Joy-Con's gyro and accelerometer (not the merged one), so
 * they move independently. While "Each on its own" is on, the engine stops taking one Joy-Con's
 * motion sensor for the merged controller (gyro set to Off), so Android can hand both to this screen;
 * the previous gyro setting comes back when it's switched off or the screen closes.
 */
@Composable
private fun JoyCons3DTest() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = androidx.compose.runtime.remember { com.eastonseidel.joyncon.data.RemapRepository(context.applicationContext) }
    var independent by androidx.compose.runtime.remember { mutableStateOf(true) }
    var style by androidx.compose.runtime.remember { mutableStateOf(ModelStyle.PIXEL) }
    var refresh by androidx.compose.runtime.remember { mutableStateOf(0) }
    val left = androidx.compose.runtime.remember { JoyConOrientation() }
    val right = androidx.compose.runtime.remember { JoyConOrientation() }
    var invX by androidx.compose.runtime.remember { mutableStateOf(false) }
    var invY by androidx.compose.runtime.remember { mutableStateOf(false) }
    var invZ by androidx.compose.runtime.remember { mutableStateOf(false) }
    for (o in listOf(left, right)) { o.invertX = invX; o.invertY = invY; o.invertZ = invZ }

    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3_000); refresh++ } }

    // Free both Joy-Cons' motion sensors from the merge while independent mode is on.
    DisposableEffect(independent) {
        val app = context.applicationContext
        var saved: com.eastonseidel.joyncon.model.RemapConfig? = null
        val job = if (independent) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val cfg = repo.configFlow.first()
            saved = cfg
            com.eastonseidel.joyncon.engine.Engine.updateMapping(com.eastonseidel.joyncon.data.MappingJson.encode(cfg.copy(gyro = "OFF")))
        } else null
        onDispose {
            job?.cancel()
            val back = saved
            if (independent) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                val cfg = back ?: com.eastonseidel.joyncon.data.RemapRepository(app).configFlow.first()
                com.eastonseidel.joyncon.engine.Engine.updateMapping(com.eastonseidel.joyncon.data.MappingJson.encode(cfg))
            }
        }
    }

    val leftName = rememberJoyConMotion(JoyConSide.LEFT, left, refresh)
    val rightName = rememberJoyConMotion(JoyConSide.RIGHT, right, refresh)
    val outlineColor = MaterialTheme.colorScheme.onSurface

    SectionCard("3D Joy-Cons (each one on its own gyro)") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                JoyCon3DView(JoyConSide.LEFT, left, style, Modifier.fillMaxWidth(), outlineColor)
                Text(if (leftName != null) "(L) live" else "(L) no gyro", style = MaterialTheme.typography.labelSmall)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                JoyCon3DView(JoyConSide.RIGHT, right, style, Modifier.fillMaxWidth(), outlineColor)
                Text(if (rightName != null) "(R) live" else "(R) no gyro", style = MaterialTheme.typography.labelSmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(onClick = { left.recenter(); right.recenter() }) { Text("Recentre") }
            AppOutlinedButton(onClick = { style = if (style == ModelStyle.PIXEL) ModelStyle.OUTLINE else ModelStyle.PIXEL }) {
                Text(if (style == ModelStyle.PIXEL) "Outline" else "8-bit")
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Each on its own", Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = independent, onCheckedChange = { independent = it })
        }
        Text(
            if (independent) "The merged controller's gyro is paused while this is on, so both Joy-Cons can be read separately."
            else "Off: the engine keeps one Joy-Con's gyro for games; that Joy-Con's model may stop moving.",
            style = MaterialTheme.typography.bodySmall,
        )
        Text("If a twist turns the model the wrong way, flip that axis:", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppOutlinedButton(onClick = { invX = !invX }) { Text("X " + if (invX) "flipped" else "normal") }
            AppOutlinedButton(onClick = { invY = !invY }) { Text("Y " + if (invY) "flipped" else "normal") }
            AppOutlinedButton(onClick = { invZ = !invZ }) { Text("Z " + if (invZ) "flipped" else "normal") }
        }
        if (leftName == null || rightName == null) {
            Text(
                "A model that says \"no gyro\" isn't getting motion data: pair that Joy-Con, keep \"Each on its own\" on, and wait a few seconds.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
