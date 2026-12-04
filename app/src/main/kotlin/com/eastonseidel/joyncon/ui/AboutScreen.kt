package com.eastonseidel.joyncon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext

/** About: who made JoynCon, and every licence it uses. Same list as README.md and NOTICE. */
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("JoynCon", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Two Joy-Cons, one controller. Version $version. Free, no ads.", style = MaterialTheme.typography.bodyMedium)

        SectionCard("People") {
            Credit("Easton Seidel", "Created JoynCon. Original app, merge engine and Shizuku bridge. github.com/easton57")
            Credit("Josiah Ball (StephenFromAccounting)", "Joy-Con edition: root engine, one Engine card, controller test, gyro, NFC / amiibo, profiles, Greyscale UI. github.com/StephenFromAccounting")
            Credit("Claude (Anthropic)", "AI coding assistant used by Josiah to write and document this edition.")
        }

        SectionCard("Licences") {
            Credit("JoynCon", "Apache License 2.0. Copyright Easton Seidel and contributors.")
            Credit("Shizuku API (RikkaApps)", "MIT License. Copyright (c) 2021 RikkaW.")
            Credit("AndroidX, Jetpack Compose, Material 3 (Google / AOSP)", "Apache License 2.0")
            Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization (JetBrains)", "Apache License 2.0")
            Credit("Android key layout files (AOSP frameworks/base)", "Apache License 2.0. Used for the controller IDs and layouts.")
            Credit("AmiiboAPI database (N3evin)", "MIT License. Copyright (c) 2017 Nevin Vu. Amiibo names, downloaded once on the phone.")
        }

        SectionCard("Not affiliated") {
            Text(
                "Nintendo, Joy-Con, Switch and amiibo are trademarks of Nintendo. PlayStation and DualSense are trademarks of " +
                    "Sony Interactive Entertainment. Xbox is a trademark of Microsoft. JoynCon is not made or endorsed by any of them.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Credit(name: String, what: String) {
    Column {
        Text(name, fontWeight = FontWeight.SemiBold)
        Text(what, style = MaterialTheme.typography.bodySmall)
    }
}
