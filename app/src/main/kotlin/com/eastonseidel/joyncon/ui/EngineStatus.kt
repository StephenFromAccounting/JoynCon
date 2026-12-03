package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.engine.EngineKind
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors

/** One shared view of "is the engine ready, is the merge running" for the top-right indicator and the Mapping screen. */
data class EngineStatus(val engineConnected: Boolean, val bridgeBound: Boolean, val mergeActive: Boolean, val label: String = "SHIZUKU")

@Composable
fun rememberEngineStatus(): EngineStatus {
    val shizukuState by ShizukuHelper.state.collectAsState()
    val bridge by Engine.status.collectAsState()
    val kind by Engine.kind.collectAsState()
    val rootGranted by RootState.granted.collectAsState()
    val ready = if (kind == EngineKind.ROOT) rootGranted == true else shizukuState == ShizukuState.READY
    return EngineStatus(ready, bridge.bound, bridge.uinputActive, kind?.label ?: "SHIZUKU")
}

/**
 * Top-right of every screen.
 *  - Shizuku ready (or merging):  "SHIZUKU" [icon green/red] [merge icon green/red]
 *  - nothing ready, no merge:     "Merge inactive" [merge icon red]
 */
@Composable
fun EngineIndicator(modifier: Modifier = Modifier) {
    val s = rememberEngineStatus()
    val jc = LocalJoyConColors.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.engineConnected || s.mergeActive) {
            Text(s.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Icon(
                Icons.Filled.Adb,
                contentDescription = if (s.engineConnected) "${s.label} connected" else "${s.label} not connected",
                tint = if (s.engineConnected) jc.yes else jc.no,
                modifier = Modifier.size(22.dp),
            )
        } else {
            Text("Merge inactive", style = MaterialTheme.typography.labelLarge)
        }
        Icon(
            Icons.Filled.SportsEsports,
            contentDescription = if (s.mergeActive) "Merge active" else "Merge inactive",
            tint = if (s.mergeActive) jc.yes else jc.no,
            modifier = Modifier.size(22.dp),
        )
    }
}
