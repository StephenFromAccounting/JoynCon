package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Shows assets/CHANGELOG.md: every version, what changed, and how the engine works. */
@Composable
fun ChangelogScreen() {
    val context = LocalContext.current
    val lines = remember {
        runCatching { context.assets.open("CHANGELOG.md").bufferedReader().readLines() }
            .getOrElse { listOf("Changelog missing from this build: ${it.message}") }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(lines) { raw -> MdLine(raw) }
    }
}

@Composable
private fun MdLine(raw: String) {
    val line = raw.replace("**", "").replace("`", "")
    when {
        line.startsWith("# ") -> Text(line.drop(2), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        line.startsWith("## ") -> Text(line.drop(3), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        line.startsWith("### ") -> Text(line.drop(4), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") -> {
            val indent = (line.length - line.trimStart().length) / 2
            Row(Modifier.padding(start = (indent * 14).dp)) {
                Text("•  ")
                Text(line.trimStart().drop(2), style = MaterialTheme.typography.bodyMedium)
            }
        }
        line.startsWith("    ") -> Text(line.trim(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        line.isBlank() -> Text("")
        else -> Text(line, style = MaterialTheme.typography.bodyMedium)
    }
}
