package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors
import com.eastonseidel.joyncon.ui.theme.LocalThemeStyle

/**
 * One status line: an icon that changes with the state (e.g. Bluetooth connected / disabled),
 * a label, and a Y / N / ? badge. [on] = null means unknown (grey).
 * [iconOn]/[iconOff] default to a check / cross; [onColor] overrides the "yes" colour.
 */
@Composable
fun StatusLight(
    label: String,
    on: Boolean?,
    detail: String? = null,
    onColor: Color? = null,
    iconOn: ImageVector = Icons.Filled.CheckCircle,
    iconOff: ImageVector = Icons.Filled.Cancel,
) {
    val jc = LocalJoyConColors.current
    val tint = when (on) {
        true -> onColor ?: jc.yes
        false -> jc.no
        null -> Color(0xFF8A8A8A)
    }
    val icon = when (on) {
        true -> iconOn
        false -> iconOff
        null -> Icons.Filled.Info
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Text(label, modifier = Modifier.weight(1f))
            Text(
                when (on) {
                    true -> "Y"
                    false -> "N"
                    null -> "?"
                },
                fontWeight = FontWeight.Bold,
                // Text follows the mode (white on dark, dark on light); only the icon carries the colour.
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (detail != null) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 34.dp),
            )
        }
    }
}

/** Titled card used by every screen; colour and corners follow the theme (translucent on Mica, square on Metro12). */
@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = LocalThemeStyle.current.cardColor, contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

/** Buttons that follow the theme's corner style (Material buttons are always pills otherwise). */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = Button(onClick = onClick, modifier = modifier, enabled = enabled, shape = LocalThemeStyle.current.buttonShape, content = content)

@Composable
fun AppOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled, shape = LocalThemeStyle.current.buttonShape, content = content)
