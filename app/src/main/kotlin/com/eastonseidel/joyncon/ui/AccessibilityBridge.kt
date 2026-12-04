package com.eastonseidel.joyncon.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.R

/** True if Android lists JoynCon's accessibility service as enabled. Reading this setting needs no permission. */
fun isAccessibilityBridgeEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
    return enabled.contains(context.packageName + "/")
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * The accessibility-icon popup on the Home screen. Shows the bridge status and the required in-app disclosure;
 * "Accept" is the affirmative consent before opening Accessibility settings (same text as before).
 */
@Composable
fun AccessibilityBridgeDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val enabled = remember { isAccessibilityBridgeEnabled(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Accessibility (fallback engine)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLight("Bridge enabled", enabled, iconOn = Icons.Filled.Accessibility, iconOff = Icons.Filled.Accessibility)
                Text("Third engine, buttons only. Used only when Root and Shizuku can't merge. Also in Setup > Engine.", style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.accessibility_disclosure_body), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                openAccessibilitySettings(context)
            }) { Text("Accept & open settings") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/** Accessibility part of the Engine card: status, what it does, and the consent flow before opening settings. */
@Composable
fun AccessibilityEngineRows() {
    val context = LocalContext.current
    var showDisclosure by remember { mutableStateOf(false) }
    val enabled = remember { isAccessibilityBridgeEnabled(context) }

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            title = { Text(stringResource(R.string.accessibility_disclosure_title)) },
            text = { Text(stringResource(R.string.accessibility_disclosure_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDisclosure = false
                    openAccessibilitySettings(context)
                }) { Text("Accept") }
            },
            dismissButton = { TextButton(onClick = { showDisclosure = false }) { Text("No thanks") } },
        )
    }

    StatusLight("Accessibility fallback on", enabled, iconOn = Icons.Filled.Accessibility, iconOff = Icons.Filled.Accessibility)
    Text(
        "Buttons only, no sticks. Only needed when neither Root nor Shizuku can reach /dev/uinput.",
        style = MaterialTheme.typography.bodySmall,
    )
    AppOutlinedButton(onClick = { showDisclosure = true }) { Text("Open Accessibility settings") }
}
