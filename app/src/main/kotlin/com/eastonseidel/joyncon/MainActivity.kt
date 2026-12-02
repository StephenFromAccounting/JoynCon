package com.eastonseidel.joyncon

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.Brightness7
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.AppTheme
import com.eastonseidel.joyncon.data.ThemeMode
import com.eastonseidel.joyncon.root.RootLauncher
import com.eastonseidel.joyncon.root.RootState
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.ui.AppVisibility
import com.eastonseidel.joyncon.ui.ConnectionScreen
import com.eastonseidel.joyncon.ui.ConsoleScreen
import com.eastonseidel.joyncon.ui.EngineIndicator
import com.eastonseidel.joyncon.ui.MappingsScreen
import com.eastonseidel.joyncon.ui.theme.JoynConTheme
import com.eastonseidel.joyncon.ui.theme.LocalThemeStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            JoynConTheme {
                AppShell()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.foreground = true
    }

    override fun onStop() {
        AppVisibility.foreground = false
        // Never leave the controller locked behind a backgrounded guided setup.
        RootLauncher.releaseCaptureAsync()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Picks up Shizuku having been installed or started while the user was away.
        ShizukuHelper.refreshState()
        ConnectionState.rescan()
    }
}

/** Menu entries, in drawer order. Mappings is the home screen. */
private enum class Screen(val title: String) {
    MAPPINGS("Mapping"),
    CONNECTION("Connection"),
    CONSOLE("Verbose console"),
}

@Composable
private fun AppShell() {
    // rememberSaveable keeps the current screen across rotation; theme changes never recreate the
    // activity (they only recolour), so nothing on screen is lost when switching themes.
    var screen by rememberSaveable { mutableStateOf(Screen.MAPPINGS) }
    var immersive by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val theme by AppPrefs.theme.collectAsState()
    val mode by AppPrefs.mode.collectAsState()

    // Check root once at launch (this is what makes Magisk ask), then keep the top-right indicator fresh.
    // su is only re-run while root works, so a phone without root isn't hit every few seconds.
    LaunchedEffect(Unit) {
        RootState.refresh()
        while (isActive) {
            delay(3000)
            if (RootState.granted.value == true) RootState.refresh()
        }
    }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    BackHandler(enabled = !drawerState.isOpen && !immersive && screen != Screen.MAPPINGS) { screen = Screen.MAPPINGS }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !immersive,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface, drawerShape = MaterialTheme.shapes.extraLarge) {
              Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "JoynCon",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 28.dp, top = 24.dp, bottom = 16.dp),
                )
                Screen.values().forEach { s ->
                    NavigationDrawerItem(
                        label = { Text(s.title) },
                        icon = {
                            Icon(
                                when (s) {
                                    Screen.MAPPINGS -> Icons.Filled.SportsEsports
                                    Screen.CONNECTION -> Icons.Filled.Link
                                    Screen.CONSOLE -> Icons.Filled.Code
                                },
                                contentDescription = null,
                            )
                        },
                        shape = MaterialTheme.shapes.extraLarge,
                        selected = screen == s,
                        onClick = {
                            screen = s
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text(
                    "Theme",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 28.dp, bottom = 8.dp),
                )
                AppTheme.values().forEach { t ->
                    NavigationDrawerItem(
                        label = { Text(t.label) },
                        icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                        shape = MaterialTheme.shapes.extraLarge,
                        selected = theme == t,
                        onClick = { AppPrefs.setTheme(t) },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text(
                    "Mode",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 28.dp, bottom = 8.dp),
                )
                ThemeMode.values().forEach { m ->
                    NavigationDrawerItem(
                        label = { Text(m.label) },
                        icon = {
                            Icon(
                                when (m) {
                                    ThemeMode.DARK -> Icons.Filled.Brightness4
                                    ThemeMode.LIGHT -> Icons.Filled.Brightness7
                                    ThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
                                },
                                contentDescription = null,
                            )
                        },
                        shape = MaterialTheme.shapes.extraLarge,
                        selected = mode == m,
                        onClick = { AppPrefs.setMode(m) },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
              }
            }
        },
    ) {
        // Flat colour, or the tinted Mica-style gradient on Metro21.
        Box(Modifier.fillMaxSize().background(LocalThemeStyle.current.background)) {
          // A plain Box doesn't set a default text/icon colour (Surface did), so set it here:
          // white on dark themes, dark on light themes, for everything outside cards.
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                if (!immersive) {
                    // Transparent top bar: just the menu button and the screen name.
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Menu")
                        }
                        Text(screen.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        EngineIndicator(Modifier.padding(end = 12.dp))
                    }
                }
                Box(Modifier.fillMaxSize()) {
                    when (screen) {
                        Screen.MAPPINGS -> MappingsScreen(onImmersiveChange = { immersive = it })
                        Screen.CONNECTION -> ConnectionScreen()
                        Screen.CONSOLE -> ConsoleScreen()
                    }
                }
            }
          }
        }
    }
}
