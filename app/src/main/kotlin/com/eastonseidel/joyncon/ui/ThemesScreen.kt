package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.AppTheme
import com.eastonseidel.joyncon.data.ThemeMode
import com.eastonseidel.joyncon.ui.theme.themeSwatch

/** Themes: light/dark switch at the top, then every theme as a list (moved out of the side menu). */
@Composable
fun ThemesScreen() {
    val theme by AppPrefs.theme.collectAsState()
    val mode by AppPrefs.mode.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val follow = mode == ThemeMode.SYSTEM
    val dark = if (follow) systemDark else mode == ThemeMode.DARK

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SectionCard("Mode") {
                SwitchRow(
                    title = "Dark mode",
                    detail = if (follow) "Following the phone (${if (systemDark) "dark" else "light"})" else if (dark) "Dark" else "Light",
                    checked = dark,
                    enabled = !follow,
                    onChange = { AppPrefs.setMode(if (it) ThemeMode.DARK else ThemeMode.LIGHT) },
                )
                SwitchRow(
                    title = "Follow phone",
                    detail = "Use the phone's light / dark setting",
                    checked = follow,
                    enabled = true,
                    onChange = { on -> AppPrefs.setMode(if (on) ThemeMode.SYSTEM else if (systemDark) ThemeMode.DARK else ThemeMode.LIGHT) },
                )
            }
        }
        item { Text("Themes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        items(AppTheme.values().toList()) { t ->
            val (left, right) = themeSwatch(t, !dark)
            Row(
                Modifier.fillMaxWidth().clickable { AppPrefs.setTheme(t) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = theme == t, onClick = { AppPrefs.setTheme(t) })
                Text(t.label, modifier = Modifier.weight(1f), fontWeight = if (theme == t) FontWeight.Bold else FontWeight.Normal)
                Box(Modifier.size(18.dp).background(left, CircleShape))
                Box(Modifier.size(18.dp).background(right, CircleShape))
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
