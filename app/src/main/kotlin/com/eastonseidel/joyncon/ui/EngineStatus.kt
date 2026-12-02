package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.Engine
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.shizuku.BridgeClient
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import com.eastonseidel.joyncon.ui.theme.LocalJoyConColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * One shared view of "which engine, is it connected, is the merge running", used by the top-right
 * indicator on every screen and by the Mapping screen, so they can never disagree.
 */
data class EngineStatus(val engine: Engine, val engineConnected: Boolean, val mergeActive: Boolean)

@Composable
fun rememberEngineStatus(): EngineStatus {
    val engine by AppPrefs.engine.collectAsState()
    val rootGranted by RootState.granted.collectAsState()
    val rootRunning by RootState.running.collectAsState()
    val shizukuState by ShizukuHelper.state.collectAsState()
    val bridge by BridgeClient.status.collectAsState()
    return when (engine) {
        Engine.ROOT -> EngineStatus(engine, rootGranted == true, rootRunning)
        Engine.SHIZUKU -> EngineStatus(engine, shizukuState == ShizukuState.READY, bridge.uinputActive)
    }
}

/**
 * Top-right of every screen.
 *  - engine connected (or merging):  "ROOT" / "SHIZUKU"  [engine icon green/red]  [merge icon green/red]
 *  - nothing connected, no merge:     "Merge inactive"  [merge icon red]
 */
@Composable
fun EngineIndicator(modifier: Modifier = Modifier) {
    val s = rememberEngineStatus()
    val jc = LocalJoyConColors.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.engineConnected || s.mergeActive) {
            Text(s.engine.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Icon(
                if (s.engine == Engine.ROOT) Icons.Filled.Security else Icons.Filled.Adb,
                contentDescription = s.engine.label + if (s.engineConnected) " connected" else " not connected",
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
