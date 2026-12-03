package com.eastonseidel.joyncon.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.MappingJson
import com.eastonseidel.joyncon.data.RemapRepository
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.engine.EngineKind
import com.eastonseidel.joyncon.model.RemapConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Joy-Con-only extras: gyro passthrough and the right Joy-Con's NFC reader. */
@Composable
fun ExtrasScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GyroCard()
        JoyCons3DCard()
        NfcCard()
    }
}

// ------------------------------------------------------------------------------------------- Gyro

@Composable
private fun GyroCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { RemapRepository(context.applicationContext) }
    val config by repo.configFlow.collectAsState(initial = RemapConfig())
    var imuLine by remember { mutableStateOf("…") }

    // Engine's view of the gyro: which IMU node is grabbed and whether the virtual one exists.
    LaunchedEffect(Unit) {
        while (true) {
            imuLine = withContext(Dispatchers.IO) {
                val json = Engine.statusJson() ?: return@withContext "Engine not running (tap Connect)."
                runCatching {
                    val imu = JSONObject(json).optJSONObject("imu") ?: return@runCatching "This engine build doesn't report the gyro."
                    val src = imu.optString("source")
                    when {
                        src == "OFF" -> "Gyro off."
                        !imu.optBoolean("grabbed") -> "Waiting for the ${src.lowercase()} Joy-Con's motion sensor (needs both Joy-Cons merged)."
                        !imu.optBoolean("virtual") -> "Reading ${imu.optString("name")}, but the virtual sensor isn't up (check Verbose console)."
                        else -> "Passing ${imu.optString("name")} through to the merged controller."
                    }
                }.getOrElse { "Status unreadable: ${it.message}" }
            }
            delay(1_000)
        }
    }

    SectionCard("Gyro / motion controls") {
        Text(
            "Games that read controller motion (Android's controller sensor API) get the gyro and accelerometer " +
                "of the Joy-Con you pick, attached to the merged controller.",
            style = MaterialTheme.typography.bodySmall,
        )
        listOf("RIGHT" to "Right Joy-Con (best for aiming)", "LEFT" to "Left Joy-Con", "OFF" to "Off").forEach { (id, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = config.gyro == id, onClick = {
                    scope.launch {
                        val updated = config.copy(gyro = id)
                        repo.save(updated)
                        withContext(Dispatchers.IO) { Engine.updateMapping(MappingJson.encode(updated)) }
                    }
                })
                Text(label)
            }
        }
        Text(imuLine, style = MaterialTheme.typography.bodySmall)
        LiveGyro()
        var console by remember { mutableStateOf(false) }
        AppOutlinedButton(onClick = { console = !console }) { Text(if (console) "Hide gyro console" else "Problems with gyro?") }
        if (console) GyroConsole()
    }
}

/** Reads the gyro back the way a game would, from whichever controller Android says has one. */
@Composable
private fun LiveGyro() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        Text("Live test needs Android 12+.", style = MaterialTheme.typography.bodySmall)
        return
    }
    val context = LocalContext.current
    var device by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) { delay(3_000); refresh++ }
    }

    DisposableEffect(refresh) {
        val found = findGyroController(context)
        device = found?.first?.name
        val sm = found?.second
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                reading = "x %+6.2f  y %+6.2f  z %+6.2f rad/s".format(e.values[0], e.values[1], e.values[2])
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null && sm != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { runCatching { sm?.unregisterListener(listener) } }
    }

    Text(
        device?.let { "Controller with gyro (as games see it): $it" } ?: "No merged controller with a gyro yet.",
        style = MaterialTheme.typography.labelLarge,
    )
    if (reading.isNotEmpty()) Text(reading, fontFamily = FontFamily.Monospace)
}

/** First gamepad (not a raw Joy-Con, which is grabbed) whose InputDevice has a gyroscope. */
internal fun findGyroController(context: Context): Pair<InputDevice, SensorManager>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val im = context.getSystemService(InputManager::class.java) ?: return null
    for (id in im.inputDeviceIds) {
        val d = im.getInputDevice(id) ?: continue
        if (!d.supportsSource(InputDevice.SOURCE_GAMEPAD) && !d.supportsSource(InputDevice.SOURCE_JOYSTICK)) continue
        if (d.name.contains("Joy-Con")) continue
        val sm = d.sensorManager
        if (sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null) return d to sm
    }
    return null
}

// -------------------------------------------------------------------------------------------- NFC

@Composable
private fun NfcCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kind by Engine.kind.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var amiibo by remember { mutableStateOf<com.eastonseidel.joyncon.amiibo.AmiiboInfo?>(null) }
    var dump by remember { mutableStateOf<ByteArray?>(null) }
    var uid by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<String?>(null) }
    var log by remember { mutableStateOf("") }

    SectionCard("Amiibo / NFC (right Joy-Con) — experimental") {
        Text(
            "Tap Read, then hold the amiibo on the right Joy-Con's stick until it says done (a few seconds). " +
                "It reads the tag ID and the whole amiibo (540 bytes), names it, and can save a .bin backup. " +
                "Root only: it uses the Joy-Con's raw HID channel, which Android keeps closed to Shizuku. " +
                "The gyro pauses while it reads.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (kind != EngineKind.ROOT) {
            Text("Current engine is ${kind?.label ?: "not chosen"}; this will most likely say it needs root.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(enabled = !busy, onClick = {
                busy = true
                result = "Hold the amiibo on the right stick now…"
                amiibo = null; dump = null; saved = null; log = ""
                scope.launch {
                    val json = withContext(Dispatchers.IO) { Engine.nfcScan(10_000, readData = true) }
                    runCatching {
                        val o = JSONObject(json)
                        val arr = o.optJSONArray("log")
                        log = (0 until (arr?.length() ?: 0)).joinToString("\n") { arr!!.optString(it) }
                        if (!o.optBoolean("ok")) {
                            result = "No tag: ${o.optString("error")}"
                            return@runCatching
                        }
                        uid = o.optString("uid")
                        val type = tagType(o.optInt("tagIc", -1))
                        val hex = o.optString("data")
                        if (hex.length != 1080) {
                            result = "Tag $uid ($type)\nCouldn't read the whole tag: ${o.optString("error").ifBlank { "no data" }}"
                            return@runCatching
                        }
                        val bytes = com.eastonseidel.joyncon.amiibo.Amiibo.hexToBytes(hex)
                        dump = bytes
                        val id = com.eastonseidel.joyncon.amiibo.Amiibo.idOf(bytes)
                        if (id == null) {
                            result = "Tag $uid ($type), 540 bytes read, but it isn't an amiibo."
                        } else {
                            result = "Read done."
                            amiibo = withContext(Dispatchers.IO) { com.eastonseidel.joyncon.amiibo.Amiibo.identify(context, id) }
                        }
                    }.onFailure { result = "Unreadable result: ${json.take(300)}" }
                    busy = false
                }
            }) { Text(if (busy) "Reading…" else "Read amiibo") }
            dump?.let { bytes ->
                AppOutlinedButton(onClick = {
                    scope.launch {
                        saved = withContext(Dispatchers.IO) {
                            runCatching { "Saved to " + com.eastonseidel.joyncon.amiibo.Amiibo.save(context, bytes, amiibo?.name, uid) }
                                .getOrElse { "Save failed: ${it.message}" }
                        }
                    }
                }) { Text("Save .bin") }
            }
        }
        result?.let { Text(it, fontWeight = FontWeight.SemiBold) }
        amiibo?.let { a ->
            Text(a.name ?: "Unknown amiibo (name list not downloaded yet, or a new release)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                listOfNotNull(
                    "ID ${a.idHex}",
                    "UID $uid",
                    a.type,
                    a.character?.let { "Character: $it" },
                    a.gameSeries?.let { "Game series: $it" },
                    a.amiiboSeries?.let { "Amiibo series: $it" },
                ).joinToString("\n"),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (a.name == null) {
                AppOutlinedButton(onClick = {
                    scope.launch {
                        amiibo = withContext(Dispatchers.IO) {
                            com.eastonseidel.joyncon.amiibo.Amiibo.database(context, refresh = true)
                            com.eastonseidel.joyncon.amiibo.Amiibo.identify(context, a.idHex)
                        }
                    }
                }) { Text("Download name list and retry") }
            }
        }
        saved?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (log.isNotBlank()) SelectionContainer { Text(log, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
    }
}

private fun tagType(ic: Int) = when (ic) {
    2 -> "NTAG (amiibo-compatible)"
    4 -> "MIFARE"
    -1 -> "?"
    else -> "IC 0x%02X".format(ic)
}

/** "Problems with gyro?": live motion data from the engine, Android's side of it, and the fixes. */
@Composable
private fun GyroConsole() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        com.eastonseidel.joyncon.engine.ImuStream.subscribe()
        onDispose { com.eastonseidel.joyncon.engine.ImuStream.unsubscribe() }
    }
    val frame by com.eastonseidel.joyncon.engine.ImuStream.frame.collectAsState()
    val connected by com.eastonseidel.joyncon.engine.ImuStream.connected.collectAsState()
    val rate by com.eastonseidel.joyncon.engine.ImuStream.rate.collectAsState()
    val err by com.eastonseidel.joyncon.engine.ImuStream.error.collectAsState()
    val kind by Engine.kind.collectAsState()
    var report by remember { mutableStateOf<String?>(null) }

    fun sideText(name: String, s: com.eastonseidel.joyncon.engine.ImuSide?): String =
        if (s == null || !s.ok) "$name: no motion node (Joy-Con off, or the kernel gives it no IMU)"
        else "$name ${if (s.grabbed) "[merged gyro source]" else "[read only]"} #${s.seq}\n" +
            "  accel m/s²  %+7.2f %+7.2f %+7.2f\n  gyro rad/s  %+7.2f %+7.2f %+7.2f\n  raw  %s".format(
                s.v[0], s.v[1], s.v[2], s.v[3], s.v[4], s.v[5], s.raw.joinToString(" "))
    val live = buildString {
        appendLine("Engine: ${kind?.label ?: "?"} · stream 127.0.0.1:${com.eastonseidel.joyncon.engine.ImuStream.PORT} " +
            if (connected) "connected, $rate frames/s" else "NOT connected" + (err?.let { " ($it)" } ?: ""))
        appendLine(sideText("Left ", frame?.left))
        append(sideText("Right", frame?.right))
    }
    SectionCard("Gyro console") {
        Text(
            "Twist each Joy-Con: its gyro numbers should jump. If they do but games get nothing, Android isn't giving the " +
                "merged controller a gyro: use Fix gyro for games (root) or the PS5 / PS3 profile (Shizuku).",
            style = MaterialTheme.typography.bodySmall,
        )
        SelectionContainer { Text(live, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(onClick = {
                report = "Running…"
                scope.launch { report = withContext(Dispatchers.IO) { Engine.gyroReport() } ?: "Engine not connected (tap Connect first)." }
            }) { Text("Full report") }
            AppOutlinedButton(onClick = {
                val text = live + "\n\n" + (report ?: "")
                context.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("JoynCon gyro console", text))
                android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Copy") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(enabled = kind == EngineKind.ROOT, onClick = {
                report = "Writing the layout…"
                scope.launch { report = withContext(Dispatchers.IO) { Engine.fixGyroLayout() } }
            }) { Text("Fix gyro for games (root)") }
            AppOutlinedButton(enabled = kind == EngineKind.ROOT, onClick = {
                scope.launch { report = withContext(Dispatchers.IO) { Engine.undoGyroLayouts() } }
            }) { Text("Undo") }
        }
        report?.let { SelectionContainer { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
    }
}
