package com.eastonseidel.joyncon.ui

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.joycon.JoyConIds
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.service.ConnectionState
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun describeDevices(context: Context, showAll: Boolean): List<String> {
    val im = context.getSystemService(InputManager::class.java) ?: return emptyList()
    val out = mutableListOf<String>()
    for (id in im.inputDeviceIds) {
        val d = im.getInputDevice(id) ?: continue
        val isPad = (d.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (d.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        val isNintendo = d.vendorId == JoyConIds.VENDOR_NINTENDO
        if (!showAll && !isPad && !isNintendo) continue
        val role = when {
            !isNintendo -> ""
            d.productId == JoyConIds.PRODUCT_JOYCON_L -> "  [LEFT Joy-Con]"
            d.productId == JoyConIds.PRODUCT_JOYCON_R -> "  [RIGHT Joy-Con]"
            d.productId == JoyConIds.PRODUCT_PRO_CONTROLLER -> "  [Pro Controller]"
            else -> "  [Nintendo]"
        }
        out += buildString {
            append(d.name).append(role).append('\n')
            append("id=").append(id)
            append("  vendor=0x").append(String.format("%04x", d.vendorId))
            append("  product=0x").append(String.format("%04x", d.productId)).append('\n')
            append("sources=0x").append(Integer.toHexString(d.sources))
            append("  virtual=").append(d.isVirtual).append('\n')
            append("descriptor=").append(d.descriptor)
        }
    }
    return out
}

/** Lists what Android sees, and (in root mode) the raw kernel codes each Joy-Con reports. */
@Composable
fun DeviceScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connection by ConnectionState.state.collectAsState()
    var showAll by remember { mutableStateOf(false) }
    var kernel by remember { mutableStateOf<String?>(null) }
    // Re-read whenever a Joy-Con connects/disconnects or the filter changes.
    val devices = remember(connection, showAll) { describeDevices(context, showAll) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("Joy-Cons") {
            StatusLight("Left Joy-Con (0x057e:0x2006)", connection.leftSeen)
            StatusLight("Right Joy-Con (0x057e:0x2007)", connection.rightSeen)
        }

        SectionCard(if (showAll) "All input devices" else "Controllers seen by Android") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Controllers only" else "Show all devices") }
                OutlinedButton(onClick = { ConnectionState.rescan() }) { Text("Rescan") }
            }
            if (devices.isEmpty()) Text("Nothing found.")
            devices.forEach { text ->
                SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }

        SectionCard("Kernel codes (root mode)") {
            Text("Reads what the running root merge sees from each Joy-Con.")
            Button(onClick = {
                scope.launch {
                    val status = RootLauncher.readStatus()
                    kernel = if (status == null) "Root merge isn't running (or root is denied)." else formatKernel(status)
                }
            }) { Text("Read kernel codes") }
            kernel?.let {
                SelectionContainer {
                    Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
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
        append("  layout: ").append(root.optString("layout", "?"))
    }
}.getOrElse { "Could not parse status: ${it.message}" }
