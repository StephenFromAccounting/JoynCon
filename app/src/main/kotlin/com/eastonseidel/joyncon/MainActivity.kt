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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.DrawerValue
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
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.ui.AppVisibility
import com.eastonseidel.joyncon.ui.AboutScreen
import com.eastonseidel.joyncon.ui.DiagnosticsChecks
import com.eastonseidel.joyncon.ui.TabPage
import com.eastonseidel.joyncon.ui.Tabbed
import com.eastonseidel.joyncon.ui.ChangelogScreen
import com.eastonseidel.joyncon.ui.ControllerTestBus
import com.eastonseidel.joyncon.ui.ControllerTestScreen
import com.eastonseidel.joyncon.ui.ConsoleScreen
import com.eastonseidel.joyncon.ui.ExtrasScreen
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.service.MergeForegroundService
import com.eastonseidel.joyncon.ui.EngineIndicator
import com.eastonseidel.joyncon.ui.MappingsScreen
import com.eastonseidel.joyncon.ui.SetupScreen
import com.eastonseidel.joyncon.ui.theme.JoynConTheme
import com.eastonseidel.joyncon.ui.theme.LocalThemeStyle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Persistent notification: the service runs whenever the app has been opened (Keep running on).
        if (AppPrefs.keepAlive.value || AppPrefs.mergeEnabled.value) MergeForegroundService.ensureRunning(this)

        setContent {
            JoynConTheme {
                AppShell()
            }
        }
    }

    // Controller test screen: it sees every gamepad event first, and keeps it (so B can't go Back).
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        ControllerTestBus.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean =
        ControllerTestBus.onMotion(event) || super.dispatchGenericMotionEvent(event)

    override fun onStart() {
        super.onStart()
        AppVisibility.foreground = true
    }

    override fun onStop() {
        AppVisibility.foreground = false
        // Never leave the controller locked behind a backgrounded guided setup.
        AppVisibility.releaseCaptureAsync()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Picks up Shizuku having been installed or started while the user was away.
        ShizukuHelper.refreshState()
        ConnectionState.rescan()
        // Re-attach to a bridge that kept merging while the app was closed, so the screen shows it.
        Engine.attachIfRunning(this)
        // Root check / Magisk prompt only while JoynCon is on screen.
        com.eastonseidel.joyncon.engine.Engine.resolveAsync()
    }
}

/** Menu entries, in drawer order. Home is the start screen. Old screens are merged into these. */
private enum class Screen(val title: String) {
    HOME("JoynCon"),            // status, Connect, profile, buttons (was Mapping)
    TEST("Test"),               // Controller test + Gyro & NFC
    SETUP("Setup"),             // Engine (Root / Shizuku / Accessibility), keep alive, appearance
    DIAGNOSTICS("Diagnostics"), // self-test, spoof profile, controllers + verbose console
    CHANGELOG("Changelog"),
    ABOUT("About & licences"),
}

@Composable
private fun AppShell() {
    // rememberSaveable keeps the current screen across rotation; theme changes never recreate the
    // activity (they only recolour), so nothing on screen is lost when switching themes.
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var immersive by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()


    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    BackHandler(enabled = !drawerState.isOpen && !immersive && screen != Screen.HOME) { screen = Screen.HOME }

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
                                    Screen.HOME -> Icons.Filled.SportsEsports
                                    Screen.TEST -> Icons.Filled.Gamepad
                                    Screen.SETUP -> Icons.Filled.Settings
                                    Screen.DIAGNOSTICS -> Icons.Filled.Code
                                    Screen.CHANGELOG -> Icons.Filled.History
                                    Screen.ABOUT -> Icons.Filled.Info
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
                        Screen.HOME -> MappingsScreen(onImmersiveChange = { immersive = it })
                        Screen.TEST -> Tabbed(TabPage("Buttons & sticks") { ControllerTestScreen() }, TabPage("Gyro & NFC") { ExtrasScreen() })
                        Screen.SETUP -> SetupScreen()
                        Screen.DIAGNOSTICS -> Tabbed(TabPage("Checks") { DiagnosticsChecks() }, TabPage("Console") { ConsoleScreen() })
                        Screen.CHANGELOG -> ChangelogScreen()
                        Screen.ABOUT -> AboutScreen()
                    }
                }
            }
          }
        }
    }
}
