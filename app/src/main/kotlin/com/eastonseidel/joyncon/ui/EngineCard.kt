package com.eastonseidel.joyncon.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.EngineMode
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.service.MergeForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Engine: ONE card for all three ways in.
 *  1. Root (Magisk / KernelSU)  2. Shizuku (no root)  3. Accessibility (fallback, buttons only)
 * Auto picks Root if the phone has it, otherwise Shizuku. Accessibility is only the last resort.
 */
@Composable
fun EngineCard() {
    val scope = rememberCoroutineScope()
    val mode by AppPrefs.engineMode.collectAsState()
    val kind by Engine.kind.collectAsState()
    val rootGranted by RootState.granted.collectAsState()
    val rootRunning by RootState.running.collectAsState()

    SectionCard("Engine") {
        Text("In use now: ${kind?.label ?: "deciding…"}", style = MaterialTheme.typography.titleSmall)
        EngineMode.values().forEach { m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = mode == m, onClick = {
                    AppPrefs.setEngineMode(m)
                    scope.launch { Engine.resolve() }
                })
                Text(m.label)
            }
        }

        EngineHeader("1 · Root", Icons.Filled.Security)
        StatusLight("Root (su) available", rootGranted, detail = if (rootGranted == null) "not checked yet" else null)
        StatusLight("Root engine running", rootRunning)
        var rootMsg by remember { mutableStateOf<String?>(null) }
        AppOutlinedButton(onClick = {
            rootMsg = "Asking for root… (allow JoynCon in the Magisk prompt)"
            scope.launch {
                val k = Engine.resolve()
                rootMsg = when {
                    RootState.granted.value == true -> "Root OK. Engine: ${k.label}." + if (k != com.eastonseidel.joyncon.engine.EngineKind.ROOT) " Pick Auto or Root only above to use it." else ""
                    else -> "No root. Open Magisk > Superuser, find JoynCon (com.joyncon.ts_jconly) and switch it ON, then tap this again."
                }
            }
        }) { Text("Request root") }
        rootMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        HorizontalDivider()
        EngineHeader("2 · Shizuku (no root)", Icons.Filled.Adb)
        ShizukuEngineRows()

        HorizontalDivider()
        EngineHeader("3 · Accessibility (fallback)", Icons.Filled.Accessibility)
        AccessibilityEngineRows()
    }

    KeepAliveCard()
}

@Composable
private fun EngineHeader(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun KeepAliveCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keepAlive by AppPrefs.keepAlive.collectAsState()
    val serviceRunning by MergeForegroundService.running.collectAsState()
    var batteryFree by remember { mutableStateOf(isIgnoringBattery(context)) }
    var output by remember { mutableStateOf<String?>(null) }

    // Re-check after the user comes back from the system dialog.
    LaunchedEffect(Unit) {
        while (true) {
            batteryFree = isIgnoringBattery(context)
            delay(2_000)
        }
    }

    SectionCard("Keep running (so the phone doesn't kill it)") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Persistent notification / always on", Modifier.weight(1f))
            Switch(checked = keepAlive, onCheckedChange = { on ->
                AppPrefs.setKeepAlive(on)
                if (on) MergeForegroundService.ensureRunning(context)
                else if (!AppPrefs.mergeEnabled.value) context.stopService(Intent(context, MergeForegroundService::class.java))
            })
        }
        StatusLight("Service + notification running", serviceRunning)
        StatusLight("Battery optimisation off", batteryFree)
        // One button: battery optimisation off, then the Doze whitelist through root / Shizuku if one is connected.
        AppButton(onClick = {
            if (!batteryFree) requestIgnoreBattery(context)
            output = "Working…"
            scope.launch {
                output = withContext(Dispatchers.IO) { Engine.keepAlive() }
                    ?: "Battery setting opened. Doze whitelist needs an engine: tap Connect first, then press this again."
            }
        }) { Text("Keep alive") }
        output?.let { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
        Text(
            "Samsung: Settings > Battery > Background usage limits > Never sleeping apps > add JoynCon. " +
                "Also Settings > Apps > JoynCon > Battery > Unrestricted.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun isIgnoringBattery(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

@SuppressLint("BatteryLife")
private fun requestIgnoreBattery(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(direct) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
