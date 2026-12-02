package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.Engine
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import kotlinx.coroutines.launch

/** Everything that used to be on the old Status + Setup tabs for the Shizuku engine. */
@Composable
fun ShizukuScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuState by ShizukuHelper.state.collectAsState()
    val bridgeStatus by BridgeClient.status.collectAsState()
    val connection by ConnectionState.state.collectAsState()
    var capabilityResult by remember { mutableStateOf<String?>(null) }

    val running = shizukuState != ShizukuState.NOT_INSTALLED && shizukuState != ShizukuState.NOT_RUNNING

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("Shizuku") {
            StatusLight("Shizuku running", running)
            StatusLight("Permission granted", shizukuState == ShizukuState.READY)
            StatusLight(
                "Bridge connected",
                bridgeStatus.bound,
                detail = if (!bridgeStatus.bound && shizukuState == ShizukuState.READY) "starts with the merge service" else null,
            )
            StatusLight("Left Joy-Con grabbed", connection.leftSeen && bridgeStatus.left.grabbed)
            StatusLight("Right Joy-Con grabbed", connection.rightSeen && bridgeStatus.right.grabbed)
            StatusLight("Virtual gamepad active", bridgeStatus.uinputActive)
            Text(shizukuStateLabel(shizukuState))
            when (shizukuState) {
                ShizukuState.NOT_INSTALLED ->
                    Button(onClick = { ShizukuHelper.openPlayStore(context) }) { Text("Get Shizuku on Google Play") }
                ShizukuState.NOT_RUNNING ->
                    Button(onClick = { ShizukuHelper.openShizukuApp(context) }) { Text("Open Shizuku") }
                ShizukuState.RUNNING_NO_PERMISSION, ShizukuState.RUNNING_DENIED ->
                    Button(onClick = { ShizukuHelper.requestPermission() }) { Text("Grant Shizuku permission") }
                ShizukuState.READY ->
                    OutlinedButton(onClick = { BridgeClient.bind(context) }) { Text("Reconnect bridge") }
            }
        }

        SectionCard("Shizuku merge") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    AppPrefs.setEngine(Engine.SHIZUKU)
                    scope.launch { EngineControl.startShizuku(context) }
                }) { Text("Start merge service") }
                OutlinedButton(onClick = { EngineControl.stopShizuku(context) }) { Text("Stop") }
            }
            bridgeStatus.lastError?.let { Text("Last error: $it", color = MaterialTheme.colorScheme.error) }
        }

        SectionCard("Capability self-check") {
            Text("Needs the bridge connected first.")
            Button(onClick = {
                val (uinput, evdev) = BridgeClient.capabilities()
                capabilityResult = "uinput writable: $uinput · evdev readable: $evdev"
            }) { Text("Run check") }
            capabilityResult?.let { Text(it) }
        }

        SectionCard("One-time Shizuku setup") {
            Text("1. Install Shizuku from Google Play.")
            Text("2. Start it: rooted phones can use \"Start (root)\" in Shizuku. Otherwise use Wireless debugging: Settings > Developer options > Wireless debugging > Pair with pairing code, then enter the code in Shizuku.")
            Text("3. Come back here and tap Grant Shizuku permission.")
            Text("4. Wireless-debugging mode must be restarted after every reboot.")
        }
    }
}

private fun shizukuStateLabel(state: ShizukuState) = when (state) {
    ShizukuState.NOT_INSTALLED -> "Not installed"
    ShizukuState.NOT_RUNNING -> "Not running: open Shizuku and start it"
    ShizukuState.RUNNING_NO_PERMISSION -> "Running, permission not yet requested"
    ShizukuState.RUNNING_DENIED -> "Running, permission denied: grant it in Shizuku"
    ShizukuState.READY -> "Ready"
}
