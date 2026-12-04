package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** One tab: its title and what it shows. */
class TabPage(val title: String, val content: @Composable () -> Unit)

/** Two or more old screens shown as tabs of one menu entry (each tab keeps its own scrolling). */
@Composable
fun Tabbed(vararg tabs: TabPage) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selected, containerColor = MaterialTheme.colorScheme.background) {
            tabs.forEachIndexed { i, tab ->
                Tab(selected = selected == i, onClick = { selected = i }, text = { Text(tab.title) })
            }
        }
        Box(Modifier.fillMaxSize()) { tabs[selected].content() }
    }
}
