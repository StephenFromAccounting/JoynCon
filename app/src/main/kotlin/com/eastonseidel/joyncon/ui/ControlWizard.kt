package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.model.JoyConRole
import com.eastonseidel.joyncon.model.KernelCodeNames
import com.eastonseidel.joyncon.model.LogicalOutput
import com.eastonseidel.joyncon.model.MappingEntry
import com.eastonseidel.joyncon.model.RawCodeType
import com.eastonseidel.joyncon.model.RemapConfig
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors
import com.eastonseidel.joyncon.ui.theme.LocalThemeStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject

/** One thing the merged controller should do, and where it usually lives on the Joy-Cons. */
private data class Step(
    val output: LogicalOutput,
    val title: String,
    val hint: String,
    val side: JoyConRole,
    val spot: String,
    /** null = button step; 'X' = push the stick RIGHT; 'Y' = push the stick UP. */
    val stickAxis: Char? = null,
)

private val STEPS = listOf(
    Step(LogicalOutput.BUTTON_A, "A button", "Steam/Xbox A is the BOTTOM face button. Nintendo A is the RIGHT one. Press whichever you want as A.", JoyConRole.RIGHT, "FACE"),
    Step(LogicalOutput.BUTTON_B, "B button", "Steam/Xbox B = RIGHT face button. Nintendo B = BOTTOM.", JoyConRole.RIGHT, "FACE"),
    Step(LogicalOutput.BUTTON_X, "X button", "Steam/Xbox X = LEFT face button. Nintendo X = TOP.", JoyConRole.RIGHT, "FACE"),
    Step(LogicalOutput.BUTTON_Y, "Y button", "Steam/Xbox Y = TOP face button. Nintendo Y = LEFT.", JoyConRole.RIGHT, "FACE"),
    Step(LogicalOutput.BUMPER_R, "Right bumper (R / RB)", "Top shoulder button on the RIGHT Joy-Con.", JoyConRole.RIGHT, "R"),
    Step(LogicalOutput.TRIGGER_ZR_AXIS, "Right trigger (ZR / RT)", "Back trigger on the RIGHT Joy-Con.", JoyConRole.RIGHT, "ZR"),
    Step(LogicalOutput.BUTTON_PLUS, "Start / Menu (+)", "Small + button on the RIGHT Joy-Con.", JoyConRole.RIGHT, "PLUS"),
    Step(LogicalOutput.BUTTON_HOME, "Home / Guide", "Round Home button on the RIGHT Joy-Con.", JoyConRole.RIGHT, "HOME"),
    Step(LogicalOutput.STICK_R_CLICK, "Right stick click (R3)", "Press the RIGHT stick straight down until it clicks.", JoyConRole.RIGHT, "RSTICK"),
    Step(LogicalOutput.RIGHT_STICK_X, "Right stick: left/right", "Push the RIGHT stick all the way to the RIGHT, then let it go.", JoyConRole.RIGHT, "RSTICK", 'X'),
    Step(LogicalOutput.RIGHT_STICK_Y, "Right stick: up/down", "Push the RIGHT stick all the way UP, then let it go.", JoyConRole.RIGHT, "RSTICK", 'Y'),
    Step(LogicalOutput.BUMPER_L, "Left bumper (L / LB)", "Top shoulder button on the LEFT Joy-Con.", JoyConRole.LEFT, "L"),
    Step(LogicalOutput.TRIGGER_ZL_AXIS, "Left trigger (ZL / LT)", "Back trigger on the LEFT Joy-Con.", JoyConRole.LEFT, "ZL"),
    Step(LogicalOutput.BUTTON_MINUS, "Select / View (−)", "Small − button on the LEFT Joy-Con.", JoyConRole.LEFT, "MINUS"),
    Step(LogicalOutput.BUTTON_CAPTURE, "Capture", "Square button on the LEFT Joy-Con.", JoyConRole.LEFT, "CAPTURE"),
    Step(LogicalOutput.STICK_L_CLICK, "Left stick click (L3)", "Press the LEFT stick straight down until it clicks.", JoyConRole.LEFT, "LSTICK"),
    Step(LogicalOutput.LEFT_STICK_X, "Left stick: left/right", "Push the LEFT stick all the way to the RIGHT, then let it go.", JoyConRole.LEFT, "LSTICK", 'X'),
    Step(LogicalOutput.LEFT_STICK_Y, "Left stick: up/down", "Push the LEFT stick all the way UP, then let it go.", JoyConRole.LEFT, "LSTICK", 'Y'),
    Step(LogicalOutput.DPAD_UP, "D-pad up", "UP arrow button on the LEFT Joy-Con.", JoyConRole.LEFT, "DPAD"),
    Step(LogicalOutput.DPAD_DOWN, "D-pad down", "DOWN arrow button on the LEFT Joy-Con.", JoyConRole.LEFT, "DPAD"),
    Step(LogicalOutput.DPAD_LEFT, "D-pad left", "LEFT arrow button on the LEFT Joy-Con.", JoyConRole.LEFT, "DPAD"),
    Step(LogicalOutput.DPAD_RIGHT, "D-pad right", "RIGHT arrow button on the LEFT Joy-Con.", JoyConRole.LEFT, "DPAD"),
)

private data class Raw(val seq: Long, val role: JoyConRole, val type: RawCodeType, val code: Int, val dir: Int)

private suspend fun readLastRaw(): Raw? = runCatching {
    val status = RootLauncher.readStatus() ?: return null
    val o = JSONObject(status).getJSONObject("lastRaw")
    Raw(
        seq = o.getLong("seq"),
        role = if (o.getString("role") == "RIGHT") JoyConRole.RIGHT else JoyConRole.LEFT,
        type = if (o.getString("type") == "ABS") RawCodeType.ABS else RawCodeType.KEY,
        code = o.getInt("code"),
        dir = o.getInt("dir"),
    )
}.getOrNull()

/** Builds the new config from what was pressed: each captured control replaces whatever it, or that output, was mapped to before. */
private fun buildConfig(current: RemapConfig, captured: Map<Int, Raw>): RemapConfig {
    var entries = current.entries
    var left = current.leftStickCalibration
    var right = current.rightStickCalibration
    for ((i, raw) in captured.toSortedMap()) {
        val step = STEPS[i]
        entries = entries.filterNot {
            (it.role == raw.role && it.rawType == raw.type && it.rawCode == raw.code) || it.output == step.output
        } + MappingEntry(raw.role, raw.type, raw.code, step.output)
        // Output convention: right = positive X, up = negative Y. Flip the axis if the stick reports the opposite.
        when (step.output) {
            LogicalOutput.LEFT_STICK_X -> left = left.copy(invertX = raw.dir < 0)
            LogicalOutput.LEFT_STICK_Y -> left = left.copy(invertY = raw.dir > 0)
            LogicalOutput.RIGHT_STICK_X -> right = right.copy(invertX = raw.dir < 0)
            LogicalOutput.RIGHT_STICK_Y -> right = right.copy(invertY = raw.dir > 0)
            else -> {}
        }
    }
    return current.copy(entries = entries, leftStickCalibration = left, rightStickCalibration = right)
}

@Composable
fun ControlWizard(current: RemapConfig, onSave: (RemapConfig) -> Unit, onCancel: () -> Unit) {
    var index by remember { mutableStateOf(0) }
    var captured by remember { mutableStateOf(mapOf<Int, Raw>()) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(index) {
        if (index >= STEPS.size) return@LaunchedEffect
        val step = STEPS[index]
        var base: Long? = null
        while (isActive) {
            val raw = readLastRaw()
            if (raw == null) {
                message = "Waiting for root merge. Go to Status and tap \"Start root merge\" first."
                delay(1000)
                continue
            }
            if (base == null) {
                base = raw.seq
                message = null
            } else if (raw.seq > base) {
                base = raw.seq
                val wantStick = step.stickAxis != null
                if ((raw.type == RawCodeType.ABS) != wantStick) {
                    message = if (wantStick) "That was a button. Move the stick instead." else "That was a stick. Press a button instead."
                } else {
                    captured = captured + (index to raw)
                    message = null
                    index += 1
                    return@LaunchedEffect
                }
            }
            delay(200)
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Controller setup", style = MaterialTheme.typography.headlineMedium)

        if (index < STEPS.size) {
            val step = STEPS[index]
            LinearProgressIndicator(progress = { index / STEPS.size.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text("Step ${index + 1} of ${STEPS.size}", style = MaterialTheme.typography.labelLarge)
            JoyConDiagram(activeSide = step.side, activeSpot = step.spot)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Set: ${step.title}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(step.hint)
                    Text("Listening…", style = MaterialTheme.typography.bodySmall)
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppOutlinedButton(onClick = { if (index > 0) index -= 1 }, enabled = index > 0) { Text("Back") }
                AppOutlinedButton(onClick = { index += 1 }) { Text("Skip") }
                AppOutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
        } else {
            Text("Done. Here is what each control will do:", style = MaterialTheme.typography.titleMedium)
            val usedBy = captured.values.groupingBy { Triple(it.role, it.type, it.code) }.eachCount()
            STEPS.forEachIndexed { i, step ->
                val raw = captured[i]
                val what = raw?.let { "${it.role} ${KernelCodeNames.nameFor(it.type, it.code)}" } ?: "skipped (unchanged)"
                val dup = raw != null && (usedBy[Triple(raw.role, raw.type, raw.code)] ?: 0) > 1
                Text(
                    "${step.title}: $what" + if (dup) "  ⚠ same control used twice" else "",
                    color = if (dup) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(onClick = { onSave(buildConfig(current, captured)) }) { Text("Save") }
                AppOutlinedButton(onClick = { captured = emptyMap(); index = 0 }) { Text("Start over") }
                AppOutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}

/** Simple picture of the two Joy-Cons with the control for the current step highlighted. */
@Composable
private fun JoyConDiagram(activeSide: JoyConRole, activeSpot: String) {
    val jc = LocalJoyConColors.current
    val light = LocalThemeStyle.current.isLight
    // Highlight chip = the bright accent in either mode (the light-mode icon colours are deep shades),
    // so its dark label is always >= 5:1.
    val leftHi = if (light) MaterialTheme.colorScheme.primary else jc.left
    val rightHi = if (light) MaterialTheme.colorScheme.secondary else jc.right
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ControllerHalf(
            title = "LEFT Joy-Con",
            spots = listOf("ZL" to "ZL (back trigger)", "L" to "L (shoulder)", "MINUS" to "−", "LSTICK" to "Stick / L3", "DPAD" to "▲ ▼ ◀ ▶", "CAPTURE" to "■ Capture"),
            active = activeSpot.takeIf { activeSide == JoyConRole.LEFT },
            body = jc.left,
            highlight = leftHi,
            modifier = Modifier.weight(1f),
        )
        ControllerHalf(
            title = "RIGHT Joy-Con",
            spots = listOf("ZR" to "ZR (back trigger)", "R" to "R (shoulder)", "PLUS" to "+", "FACE" to "X  A  B  Y", "RSTICK" to "Stick / R3", "HOME" to "⌂ Home"),
            active = activeSpot.takeIf { activeSide == JoyConRole.RIGHT },
            body = jc.right,
            highlight = rightHi,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ControllerHalf(
    title: String,
    spots: List<Pair<String, String>>,
    active: String?,
    body: Color,
    highlight: Color,
    modifier: Modifier,
) {
    // Each half is drawn in its Joy-Con colour; the control for the current step is highlighted.
    Column(
        modifier
            .clip(MaterialTheme.shapes.extraLarge)
            // Tinted panel + full-colour outline: keeps the Joy-Con colour but white text stays readable.
            .background(body.copy(alpha = 0.35f))
            .border(2.dp, body, MaterialTheme.shapes.extraLarge)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        spots.forEach { (id, label) ->
            val on = id == active
            Text(
                label,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (on) highlight else Color.Transparent)
                    .padding(vertical = 6.dp),
                textAlign = TextAlign.Center,
                // Highlight chip is the bright Joy-Con colour, so its label is always dark; the rest follow the mode.
                color = if (on) Color(0xFF1A1A1A) else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}
