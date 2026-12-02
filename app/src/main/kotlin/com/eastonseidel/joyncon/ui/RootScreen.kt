package com.eastonseidel.joyncon.ui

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
import androidx.compose.runtime.LaunchedEffect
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
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.Engine
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.root.RootState
import kotlinx.coroutines.launch

private const val MAGISK_PACKAGE = "com.topjohnwu.magisk"

@Composable
fun RootScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val granted by RootState.granted.collectAsState()
    val running by RootState.running.collectAsState()
    var output by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { RootState.refresh() }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("Root access") {
            StatusLight(
                "su granted to JoynCon",
                granted,
                detail = when (granted) {
                    null -> "not checked yet"
                    true -> "uid 0 confirmed"
                    false -> "denied or su not available"
                },
            )
            Button(onClick = { scope.launch { RootState.refresh() } }) { Text("Request / re-check root") }
            if (granted == false) {
                Text(
                    "If Magisk said no (or the prompt timed out), it remembers that. Open Magisk, go to " +
                        "Superuser, switch JoynCon ON, come back and tap Request / re-check root.",
                )
                val launch = remember { context.packageManager.getLaunchIntentForPackage(MAGISK_PACKAGE) }
                if (launch != null) {
                    OutlinedButton(onClick = { context.startActivity(launch) }) { Text("Open Magisk") }
                }
            }
        }

        SectionCard("Root merge (no Shizuku)") {
            StatusLight("Root merge running", running)
            Text("Runs the merge directly as root. Starting it stops the Shizuku merge first.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    AppPrefs.setEngine(Engine.ROOT)
                    output = "Starting root merge…"
                    scope.launch { output = EngineControl.startRoot(context) }
                }) { Text("Start") }
                OutlinedButton(onClick = { scope.launch { output = EngineControl.stopRoot() } }) { Text("Stop") }
                OutlinedButton(onClick = { scope.launch { output = RootLauncher.log() } }) { Text("Log") }
            }
            output?.let {
                SelectionContainer {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (it == RootLauncher.ROOT_DENIED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
