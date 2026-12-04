package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.ThemeMode

/**
 * Appearance (on the Setup screen). There is one theme, Greyscale; this only picks dark or light.
 * Replaces the old Themes screen and its 14 colour themes.
 */
@Composable
fun AppearanceCard() {
    val mode by AppPrefs.mode.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val follow = mode == ThemeMode.SYSTEM
    val dark = if (follow) systemDark else mode == ThemeMode.DARK

    SectionCard("Appearance (Greyscale)") {
        SwitchRow(
            title = "Dark mode",
            detail = if (follow) "Following the phone (${if (systemDark) "dark" else "light"})" else if (dark) "Black background" else "White background",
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
