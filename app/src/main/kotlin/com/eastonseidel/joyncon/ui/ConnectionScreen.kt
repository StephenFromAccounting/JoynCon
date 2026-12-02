package com.eastonseidel.joyncon.ui

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.Engine
import com.eastonseidel.joyncon.data.RemapRepository
import com.eastonseidel.joyncon.model.ControllerProfile
import com.eastonseidel.joyncon.model.RemapConfig
import com.eastonseidel.joyncon.joycon.JoyConIds
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val MAGISK_PACKAGE = "com.topjohnwu.magisk"

/** Connection: what the merged controller is pretending to be, the Joy-Cons, and every game controller Android sees. */
@Composable
fun ConnectionScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SpoofCard()
        IdentifierTab()
    }
}

/** Setup: Wireless ADB (via Shizuku) accessibility bridge, with Root at the bottom. */
@Composable
fun SetupScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WirelessAdbTab()
        Text("Root", style = MaterialTheme.typography.titleLarge)
        RootTab()
    }
}

/** "Spoof profile": the exact device identity the virtual gamepad reports for the chosen profile. */
@Composable
private fun SpoofCard() {
    val context = LocalContext.current
    val repo = remember { RemapRepository(context.applicationContext) }
    val config by repo.configFlow.collectAsState(initial = RemapConfig())
    val status = rememberEngineStatus()
    val profile = ControllerProfile.from(config.profile)
    val id = profile.identity
    SectionCard("Spoof profile") {
        Text(profile.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        SelectionContainer {
            Text(
                "Name:    ${id.deviceName}\n" +
                    "IDs:     ${id.ids}  (vendor 0x${String.format("%04x", id.vendorId)}, product 0x${String.format("%04x", id.productId)})\n" +
                    "Version: 0x${String.format("%04x", id.version)}\n" +
                    "Bus:     ${id.bus}\n" +
                    "Layout:  ${id.layoutFile}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
        Text(
            if (status.mergeActive) "Active now: this is the controller games see." else "Used the next time the merge starts.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

// ---------------------------------------------------------------- Identifier

private data class PadInfo(val title: String, val details: String, val role: String?)

/** Game controllers only: anything Android reports as a gamepad or joystick. Keyboards, mice, sensors etc. are ignored. */
private fun gameControllers(context: Context): List<PadInfo> {
    val im = context.getSystemService(InputManager::class.java) ?: return emptyList()
    return im.inputDeviceIds.toList().mapNotNull { id ->
        val d = im.getInputDevice(id) ?: return@mapNotNull null
        val isPad = (d.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (d.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!isPad) return@mapNotNull null
        val role = when {
            d.vendorId != JoyConIds.VENDOR_NINTENDO -> null
            d.productId == JoyConIds.PRODUCT_JOYCON_L -> "LEFT Joy-Con"
            d.productId == JoyConIds.PRODUCT_JOYCON_R -> "RIGHT Joy-Con"
            d.productId == JoyConIds.PRODUCT_PRO_CONTROLLER -> "Pro Controller"
            else -> "Nintendo"
        }
        PadInfo(
            title = d.name,
            details = "id $id · ${String.format("%04x:%04x", d.vendorId, d.productId)}\n${d.descriptor}",
            role = role,
        )
    }
}

@Composable
private fun IdentifierTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connection by ConnectionState.state.collectAsState()
    val jc = LocalJoyConColors.current
    var kernel by remember { mutableStateOf<String?>(null) }
    val pads = remember(connection) { gameControllers(context) }

    SectionCard("Joy-Cons") {
        StatusLight(
            "Left Joy-Con (057e:2006)", connection.leftSeen, onColor = jc.left,
            iconOn = Icons.Filled.BluetoothConnected, iconOff = Icons.Filled.BluetoothDisabled,
        )
        StatusLight(
            "Right Joy-Con (057e:2007)", connection.rightSeen, onColor = jc.right,
            iconOn = Icons.Filled.BluetoothConnected, iconOff = Icons.Filled.BluetoothDisabled,
        )
    }

    SectionCard("Game controllers") {
        if (pads.isEmpty()) Text("No game controllers connected.")
        pads.forEach { pad ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.SportsEsports, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(pad.title, fontWeight = FontWeight.SemiBold)
                    pad.role?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    SelectionContainer {
                        Text(pad.details, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
        AppOutlinedButton(onClick = { ConnectionState.rescan() }) { Text("Rescan") }
    }

    SectionCard("Joy-Con kernel codes") {
        Text("What the root merge reads from each Joy-Con (root mode must be running).", style = MaterialTheme.typography.bodySmall)
        AppButton(onClick = {
            scope.launch {
                val status = RootLauncher.readStatus()
                kernel = if (status == null) "Root merge isn't running (or root is denied)." else formatKernel(status)
            }
        }) { Text("Read kernel codes") }
        kernel?.let {
            SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
        }
    }
}

private fun formatKernel(status: String): String = runCatching {
    val root = JSONObject(status)
    buildString {
        for (side in listOf("left", "right")) {
            val o = root.optJSONObject(side) ?: continue
            append(side.uppercase()).append(": ").append(o.optString("name").ifBlank { "(not grabbed)" })
            append("  grabbed=").append(o.optBoolean("grabbed")).append('\n')
            val codes = o.optJSONArray("rawCodes")
            if (codes != null) {
                for (i in 0 until codes.length()) {
                    val c = codes.getJSONObject(i)
                    append("  ").append(c.optString("type")).append(' ')
                        .append(c.optInt("code")).append(' ').append(c.optString("name")).append('\n')
                }
            }
        }
        append("virtual gamepad: ").append(root.optBoolean("uinputActive"))
        append("  profile: ").append(root.optString("profile", "?"))
        if (root.optBoolean("ps5Fallback")) append(" (PS5 fallback layout)")
    }
}.getOrElse { "Could not parse status: ${it.message}" }

// ---------------------------------------------------------------- Root

@Composable
private fun RootTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val granted by RootState.granted.collectAsState()
    val running by RootState.running.collectAsState()
    var output by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { RootState.refresh() }

    SectionCard("Root access") {
        StatusLight(
            "su granted to JoynCon", granted,
            detail = when (granted) {
                null -> "not checked yet"
                true -> "uid 0 confirmed"
                false -> "denied or su not available"
            },
            iconOn = Icons.Filled.Security,
        )
        AppButton(onClick = { scope.launch { RootState.refresh() } }) { Text("Request / re-check root") }
        if (granted == false) {
            Text(
                "Magisk remembers a refused or timed-out prompt. Open Magisk > Superuser, switch JoynCon ON, then tap Request / re-check root.",
                style = MaterialTheme.typography.bodySmall,
            )
            val launch = remember { context.packageManager.getLaunchIntentForPackage(MAGISK_PACKAGE) }
            if (launch != null) AppOutlinedButton(onClick = { context.startActivity(launch) }) { Text("Open Magisk") }
        }
    }

    SectionCard("Root merge") {
        StatusLight("Running", running, iconOn = Icons.Filled.SportsEsports, iconOff = Icons.Filled.SportsEsports)
        Text("Merges directly as root, no Shizuku. Starting it stops the Shizuku merge.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(onClick = {
                AppPrefs.setEngine(Engine.ROOT)
                output = "Starting root merge…"
                scope.launch { output = EngineControl.startRoot(context) }
            }) { Text("Start") }
            AppOutlinedButton(onClick = { scope.launch { output = EngineControl.stopRoot() } }) { Text("Stop") }
            AppOutlinedButton(onClick = { scope.launch { output = RootLauncher.log() } }) { Text("Log") }
        }
        output?.let {
            SelectionContainer {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (it == RootLauncher.ROOT_DENIED) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Wireless ADB (via Shizuku) accessibility bridge

@Composable
private fun WirelessAdbTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuState by ShizukuHelper.state.collectAsState()
    val bridgeStatus by BridgeClient.status.collectAsState()
    var capabilityResult by remember { mutableStateOf<String?>(null) }
    val running = shizukuState != ShizukuState.NOT_INSTALLED && shizukuState != ShizukuState.NOT_RUNNING

    Text(
        "Wireless ADB (via Shizuku) accessibility bridge",
        style = MaterialTheme.typography.titleLarge,
    )

    BridgeSection()

    SectionCard("Shizuku") {
        StatusLight("Shizuku running", running, detail = shizukuStateLabel(shizukuState), iconOn = Icons.Filled.Adb)
        StatusLight("Permission granted", shizukuState == ShizukuState.READY)
        StatusLight(
            "Bridge connected", bridgeStatus.bound,
            detail = if (!bridgeStatus.bound && shizukuState == ShizukuState.READY) "starts with the merge service" else null,
        )
        when (shizukuState) {
            ShizukuState.NOT_INSTALLED ->
                AppButton(onClick = { ShizukuHelper.openPlayStore(context) }) { Text("Get Shizuku on Google Play") }
            ShizukuState.NOT_RUNNING ->
                AppButton(onClick = { ShizukuHelper.openShizukuApp(context) }) { Text("Open Shizuku") }
            ShizukuState.RUNNING_NO_PERMISSION, ShizukuState.RUNNING_DENIED ->
                AppButton(onClick = { ShizukuHelper.requestPermission() }) { Text("Grant Shizuku permission") }
            ShizukuState.READY ->
                AppOutlinedButton(onClick = { BridgeClient.bind(context) }) { Text("Reconnect bridge") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(onClick = {
                AppPrefs.setEngine(Engine.SHIZUKU)
                scope.launch { EngineControl.startShizuku(context) }
            }) { Text("Start merge") }
            AppOutlinedButton(onClick = { EngineControl.stopShizuku(context) }) { Text("Stop") }
        }
        bridgeStatus.lastError?.let { Text("Last error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    SectionCard("Capability check") {
        Text("Needs the bridge connected.", style = MaterialTheme.typography.bodySmall)
        AppOutlinedButton(onClick = {
            val (uinput, evdev) = BridgeClient.capabilities()
            capabilityResult = "uinput writable: $uinput · evdev readable: $evdev"
        }) { Text("Run check") }
        capabilityResult?.let { Text(it) }
    }

    SectionCard("Setup") {
        Text(
            "1. Install Shizuku from Google Play.\n" +
                "2. Start it: rooted phones can use Start (root); otherwise use Wireless debugging " +
                "(Developer options > Wireless debugging > Pair with pairing code, then enter the code in Shizuku).\n" +
                "3. Tap Grant Shizuku permission above.\n" +
                "4. Wireless-debugging mode has to be restarted after every reboot.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun shizukuStateLabel(state: ShizukuState) = when (state) {
    ShizukuState.NOT_INSTALLED -> "not installed"
    ShizukuState.NOT_RUNNING -> "not running: open Shizuku and start it"
    ShizukuState.RUNNING_NO_PERMISSION -> "running, permission not requested yet"
    ShizukuState.RUNNING_DENIED -> "running, permission denied"
    ShizukuState.READY -> "ready"
}
