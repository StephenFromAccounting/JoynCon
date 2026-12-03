package com.eastonseidel.joyncon.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.shizuku.BridgeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Source(val label: String) { BRIDGE_LOG("Bridge log"), STATUS("Status"), APP_LOG("App log") }

private suspend fun read(source: Source): String = withContext(Dispatchers.IO) {
    when (source) {
        // The bridge runs as shell, so it can read the merge engine's log lines; the app can't.
        Source.BRIDGE_LOG -> BridgeClient.readLog(300) ?: "The bridge isn't connected. Tap Connect on the Mapping screen first."
        Source.STATUS -> BridgeClient.statusJson() ?: "The bridge isn't connected."
        // An app can always read its OWN log lines.
        Source.APP_LOG -> runCatching {
            val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "300").redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText()
        }.getOrElse { "logcat failed: ${it.message}" }
    }
}

@Composable
fun ConsoleScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf(Source.BRIDGE_LOG) }
    var auto by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }

    LaunchedEffect(source, auto) {
        text = read(source)
        while (auto && isActive) {
            delay(2000)
            text = read(source)
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Source.values().forEach { s ->
                FilterChip(selected = source == s, onClick = { source = s }, label = { Text(s.label) })
            }
            FilterChip(selected = auto, onClick = { auto = !auto }, label = { Text("Auto 2s") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppOutlinedButton(onClick = { scope.launch { text = read(source) } }) { Text("Refresh") }
            AppOutlinedButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("JoynCon ${source.label}", text))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy") }
            AppOutlinedButton(onClick = {
                scope.launch {
                    if (source == Source.BRIDGE_LOG) withContext(Dispatchers.IO) { BridgeClient.clearLog() }
                    text = ""
                }
            }) { Text("Clear") }
        }
        SelectionContainer(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                text.ifBlank { "(empty)" },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
