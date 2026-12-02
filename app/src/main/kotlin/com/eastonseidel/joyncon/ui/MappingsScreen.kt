package com.eastonseidel.joyncon.ui

import androidx.activity.compose.BackHandler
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
import com.eastonseidel.joyncon.joycon.DefaultMapping
import com.eastonseidel.joyncon.model.ControllerProfile
import com.eastonseidel.joyncon.model.OutputSlot
import com.eastonseidel.joyncon.model.OutputSlots
import com.eastonseidel.joyncon.model.SlotKind
import com.eastonseidel.joyncon.model.JoyConRole
import com.eastonseidel.joyncon.model.KernelCodeNames
import com.eastonseidel.joyncon.model.MappingEntry
import com.eastonseidel.joyncon.model.RawCodeType
import com.eastonseidel.joyncon.model.RemapConfig
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors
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
                val profile = ControllerProfile.from(config.profile)
                if (profile.hasGuide) {
                    GuidePicker(
                        profile = profile,
                        fromCapture = config.guideFromCapture(),
                        onPick = { applyConfig(config.withGuideFromCapture(it)) },
                    )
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
                    // Buttons only: the chosen profile and Guide choices stay.
                    AppOutlinedButton(onClick = { applyConfig(config.copy(entries = DefaultMapping.entries)) }) { Text("Reset buttons") }
                }
            }
        }

        item { HorizontalDivider() }
        item { Text("Buttons", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }

        if (!mergeActive) {
            // Changing the mapping needs the merged controller, so the list is blanked until the merge is on.
            item {
                SectionCard("Merge not active") {
                    Text("Connect the Joy-Cons (Connect above) to see and change the button mapping.")
                }
            }
        } else {
            val profile = ControllerProfile.from(config.profile)
            val shown = MappingJson.shownButtons(config)
            val inputs = joyConInputs(detected)
            items(OutputSlots.all.filter { it.visibleFor(profile) }) { slot ->
                SlotRow(
                    slot = slot,
                    profile = profile,
                    shown = shown,
                    inputs = inputs,
                    fromCapture = config.guideFromCapture(),
                    onAssign = { role, code -> applyConfig(MappingJson.fromShown(config, OutputSlots.assign(shown, slot, role, code))) },
                    onGuide = { applyConfig(config.withGuideFromCapture(it)) },
                )
            }
        }
    }
}

private data class JoyConInput(val role: JoyConRole, val code: Int) {
    val label: String get() = (if (role == JoyConRole.LEFT) "Left · " else "Right · ") + KernelCodeNames.friendly(RawCodeType.KEY, code)
}

/** Every Joy-Con button the app knows about (default layout + anything found with Detect raw codes). */
private fun joyConInputs(detected: List<DetectedCode>): List<JoyConInput> =
    (DefaultMapping.entries.filter { it.rawType == RawCodeType.KEY }.map { JoyConInput(it.role, it.rawCode) } +
        detected.filter { it.type == RawCodeType.KEY }.map { JoyConInput(it.role, it.code) }).distinct()

/** One numbered row: the controller button on the left, the Joy-Con button that presses it on the right. */
@Composable
private fun SlotRow(
    slot: OutputSlot,
    profile: ControllerProfile,
    shown: List<MappingEntry>,
    inputs: List<JoyConInput>,
    fromCapture: Boolean,
    onAssign: (JoyConRole, Int) -> Unit,
    onGuide: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${slot.number}. ${slot.label(profile)}", modifier = Modifier.weight(1f))
        when (slot.kind) {
            SlotKind.STICK -> Text(
                if (slot.number <= 18) "Left stick (fixed)" else "Right stick (fixed)",
                style = MaterialTheme.typography.bodySmall,
            )
            SlotKind.GUIDE -> Box {
                AppButton(onClick = { expanded = true }) { Text(if (fromCapture) "Left · CAPTURE" else "Right · HOME") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Right · HOME") }, onClick = { expanded = false; onGuide(false) })
                    DropdownMenuItem(text = { Text("Left · CAPTURE") }, onClick = { expanded = false; onGuide(true) })
                }
            }
            else -> Box {
                val current = shown.firstOrNull { it.output in slot.outputs }
                AppButton(onClick = { expanded = true }) {
                    Text(current?.let { JoyConInput(it.role, it.rawCode).label } ?: "Not set")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    inputs.forEach { input ->
                        DropdownMenuItem(text = { Text(input.label) }, onClick = {
                            expanded = false
                            onAssign(input.role, input.code)
                        })
                    }
                }
            }
        }
    }
}

/** Which Joy-Con button is this controller's Guide button (Xbox / PS / Home). Saved separately for each profile. */
@Composable
private fun GuidePicker(profile: ControllerProfile, fromCapture: Boolean, onPick: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${profile.guideName} (Guide)", style = MaterialTheme.typography.labelLarge)
        Box {
            AppOutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (fromCapture) "Capture (screenshot) button" else "Home button", modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose Guide button")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("Home button") }, onClick = { open = false; onPick(false) })
                DropdownMenuItem(text = { Text("Capture (screenshot) button") }, onClick = { open = false; onPick(true) })
            }
        }
        Text(
            if (fromCapture) "Capture is the ${profile.guideName}; Home takes Capture's place. Saved for this profile."
            else "Home is the ${profile.guideName}. Saved for this profile.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Drop-down for the controller translation profile, with what each one does. */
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
                ControllerProfile.values().forEachIndexed { i, p ->
                    // A full blank line between profiles so the list isn't crowded.
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    DropdownMenuItem(
                        text = {
                            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
