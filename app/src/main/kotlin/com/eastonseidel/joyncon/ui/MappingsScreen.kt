package com.eastonseidel.joyncon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.Engine
import com.eastonseidel.joyncon.data.MappingJson
import com.eastonseidel.joyncon.data.RemapRepository
import com.eastonseidel.joyncon.model.ControllerProfile
import com.eastonseidel.joyncon.model.JoyConRole
import com.eastonseidel.joyncon.model.KernelCodeNames
import com.eastonseidel.joyncon.model.LogicalOutput
import com.eastonseidel.joyncon.model.MappingEntry
import com.eastonseidel.joyncon.model.RawCodeType
import com.eastonseidel.joyncon.model.RemapConfig
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class DetectedCode(val role: JoyConRole, val type: RawCodeType, val code: Int, val name: String)

/**
 * Main screen: status checklist, engine button (ROOT / SHIZUKU), Connect, the "*" accessibility
 * bridge popup, and the mapping editor. While the guided setup runs, [onImmersiveChange] hides the
 * top bar and the menu.
 */
@Composable
fun MappingsScreen(onImmersiveChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val repo = remember { RemapRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val config by repo.configFlow.collectAsState(initial = RemapConfig())
    val connection by ConnectionState.state.collectAsState()
    val bridgeStatus by BridgeClient.status.collectAsState()
    val status = rememberEngineStatus()
    val engine = status.engine
    val jc = LocalJoyConColors.current

    var detected by remember { mutableStateOf<List<DetectedCode>>(emptyList()) }
    var wizardOpen by remember { mutableStateOf(false) }
    var bridgeDialog by remember { mutableStateOf(false) }
    var engineMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(wizardOpen) { onImmersiveChange(wizardOpen) }
    DisposableEffect(Unit) { onDispose { onImmersiveChange(false) } }
    BackHandler(enabled = wizardOpen) { wizardOpen = false }

    // Every change goes to both engines: the Shizuku bridge (if bound) and root mode's mapping file.
    fun applyConfig(updated: RemapConfig) {
        scope.launch {
            repo.save(updated)
            RootLauncher.pushMapping(context, updated)
            BridgeClient.updateMapping(MappingJson.encode(updated))
        }
    }

    if (wizardOpen) {
        ControlWizard(
            current = config,
            onSave = { updated ->
                applyConfig(updated)
                wizardOpen = false
            },
            onCancel = { wizardOpen = false },
        )
        return
    }

    if (bridgeDialog) AccessibilityBridgeDialog(onDismiss = { bridgeDialog = false })

    val mergeActive = status.mergeActive

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SectionCard("Status") {
                StatusLight(
                    "Left Joy-Con", connection.leftSeen, onColor = jc.left,
                    iconOn = Icons.Filled.BluetoothConnected, iconOff = Icons.Filled.BluetoothDisabled,
                )
                StatusLight(
                    "Right Joy-Con", connection.rightSeen, onColor = jc.right,
                    iconOn = Icons.Filled.BluetoothConnected, iconOff = Icons.Filled.BluetoothDisabled,
                )
                StatusLight(
                    "Merge active", mergeActive,
                    detail = if (mergeActive) "as ${ControllerProfile.from(config.profile).label}" else null,
                    iconOn = Icons.Filled.SportsEsports, iconOff = Icons.Filled.SportsEsports,
                )
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left: which engine. Tap to switch.
                AppOutlinedButton(onClick = {
                    AppPrefs.setEngine(if (engine == Engine.ROOT) Engine.SHIZUKU else Engine.ROOT)
                    engineMessage = null
                }) { Text(engine.label, fontWeight = FontWeight.Bold) }

                AppButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            engineMessage = if (mergeActive) {
                                if (engine == Engine.ROOT) EngineControl.stopRoot() else { EngineControl.stopShizuku(context); "Shizuku merge stopped" }
                            } else {
                                if (engine == Engine.ROOT) {
                                    engineMessage = "Starting root merge…"
                                    EngineControl.startRoot(context)
                                } else {
                                    EngineControl.startShizuku(context)
                                    "Shizuku merge service started"
                                }
                            }
                        }
                    },
                ) { Text(if (mergeActive) "Disconnect" else "Connect") }

                // "*": accessibility bridge popup.
                FilledTonalIconButton(onClick = { bridgeDialog = true }) { Text("*", fontWeight = FontWeight.Bold) }
            }
        }

        engineMessage?.let { msg ->
            item {
                Text(
                    msg.lines().takeLast(6).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (msg == RootLauncher.ROOT_DENIED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        bridgeStatus.lastError?.let { err ->
            if (engine == Engine.SHIZUKU) item { Text("Last error: $err", color = MaterialTheme.colorScheme.error) }
        }

        item { HorizontalDivider() }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mapping", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                ProfilePicker(
                    selected = ControllerProfile.from(config.profile),
                    onPick = { applyConfig(config.copy(profile = it.id)) },
                )
                Row(
                    Modifier.fillMaxWidth().clickable { applyConfig(config.copy(guideOnCapture = !config.guideOnCapture)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = config.guideOnCapture,
                        onCheckedChange = { applyConfig(config.copy(guideOnCapture = it)) },
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Capture (screenshot) button = Steam / Guide")
                        Text(
                            if (config.guideOnCapture) "Capture is Guide; Home takes Capture's place."
                            else "Off: Home is Guide.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    "Sticks are fixed: left stick = left stick, right stick = right stick.",
                    style = MaterialTheme.typography.bodySmall,
                )
                AppButton(onClick = { wizardOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Guided setup: press each control")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppOutlinedButton(onClick = {
                        scope.launch {
                            // Root mode: codes come from the running root merge. Shizuku mode: from the bridge.
                            val json = if (engine == Engine.ROOT) RootLauncher.readStatus() ?: "{}" else BridgeClient.scanRawDevices()
                            detected = parseDetected(json)
                        }
                    }) { Text("Detect raw codes") }
                    AppOutlinedButton(onClick = {
                        scope.launch {
                            repo.resetToDefault()
                            val fresh = repo.configFlow.first()
                            RootLauncher.pushMapping(context, fresh)
                            BridgeClient.updateMapping(MappingJson.encode(fresh))
                        }
                    }) { Text("Reset to default") }
                }
                Text(
                    "Or tap any entry below to change what it does.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // Stick entries are never shown: the sticks are fixed (see MappingJson.FIXED_STICKS).
        items(config.entries.filterNot { it.output in MappingJson.STICK_OUTPUTS || it.rawType == RawCodeType.ABS }) { entry ->
            MappingRow(entry) { newOutput -> applyConfig(config.with(entry.copy(output = newOutput))) }
        }

        val unmapped = detected.filter { d ->
            d.type == RawCodeType.KEY && config.entries.none { it.role == d.role && it.rawType == d.type && it.rawCode == d.code }
        }
        if (unmapped.isNotEmpty()) {
            item { HorizontalDivider() }
            item { Text("Detected but not yet mapped", style = MaterialTheme.typography.titleSmall) }
            items(unmapped) { d ->
                DetectedRow(d) { output -> applyConfig(config.with(MappingEntry(d.role, d.type, d.code, output))) }
            }
        }
    }
}

@Composable
private fun MappingRow(entry: MappingEntry, onPick: (LogicalOutput) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${entry.role} · ${KernelCodeNames.friendly(entry.rawType, entry.rawCode)}")
        }
        Column {
            AppButton(onClick = { expanded = true }) { Text(entry.output.label) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                LogicalOutput.values().filterNot { it in MappingJson.STICK_OUTPUTS }.forEach { output ->
                    DropdownMenuItem(text = { Text(output.label) }, onClick = {
                        expanded = false
                        onPick(output)
                    })
                }
            }
        }
    }
}

@Composable
private fun DetectedRow(d: DetectedCode, onPick: (LogicalOutput) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${d.role} · ${KernelCodeNames.friendly(d.type, d.code)}")
        }
        Column {
            AppButton(onClick = { expanded = true }) { Text("Assign") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                LogicalOutput.values().filterNot { it in MappingJson.STICK_OUTPUTS }.forEach { output ->
                    DropdownMenuItem(text = { Text(output.label) }, onClick = {
                        expanded = false
                        onPick(output)
                    })
                }
            }
        }
    }
}

/** Drop-down for the controller translation profile (Xbox / PS4 / PS5 / Emulator), with what each one does. */
@Composable
private fun ProfilePicker(selected: ControllerProfile, onPick: (ControllerProfile) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Controller profile", style = MaterialTheme.typography.labelLarge)
        Box {
            AppOutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(selected.label, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose profile")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                ControllerProfile.values().forEach { p ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(p.label, fontWeight = FontWeight.SemiBold)
                                Text(p.description, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        onClick = {
                            open = false
                            onPick(p)
                        },
                    )
                }
            }
        }
        Text(selected.description, style = MaterialTheme.typography.bodySmall)
    }
}

/** Accepts the Shizuku scan format ({"left":{"codes":[…]}}) and the root status format ({"left":{"rawCodes":[…]}}). */
private fun parseDetected(json: String): List<DetectedCode> {
    val result = mutableListOf<DetectedCode>()
    runCatching {
        val root = JSONObject(json)
        for ((key, role) in listOf("left" to JoyConRole.LEFT, "right" to JoyConRole.RIGHT)) {
            val obj = root.optJSONObject(key) ?: continue
            val codes = obj.optJSONArray("codes") ?: obj.optJSONArray("rawCodes") ?: continue
            for (i in 0 until codes.length()) {
                val c = codes.getJSONObject(i)
                val type = if (c.getString("type") == "ABS") RawCodeType.ABS else RawCodeType.KEY
                result += DetectedCode(role, type, c.getInt("code"), c.getString("name"))
            }
        }
    }
    return result
}
