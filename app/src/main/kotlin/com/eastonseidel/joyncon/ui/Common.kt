package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors

/**
 * One line of a status checklist: a static coloured light, a label and Y/N.
 * [on] = null means "unknown / not checked yet" (grey). [onColor] overrides the green "yes" colour.
 */
@Composable
fun StatusLight(label: String, on: Boolean?, detail: String? = null, onColor: Color? = null) {
    val jc = LocalJoyConColors.current
    val light = when (on) {
        true -> onColor ?: jc.yes
        false -> jc.no
        null -> Color(0xFF777777)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(light))
            Text(label, modifier = Modifier.weight(1f))
            Text(
                when (on) {
                    true -> "Y"
                    false -> "N"
                    null -> "?"
                },
                fontWeight = FontWeight.Bold,
            )
        }
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 24.dp))
        }
    }
}

/** Card with a title, used by every screen so they all look the same in both themes. */
@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
