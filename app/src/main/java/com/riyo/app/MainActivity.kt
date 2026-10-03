package com.riyo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.theme.RiyoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        com.riyo.app.ui.LaunchRoute.offer(intent?.getStringExtra(com.riyo.app.ui.LaunchRoute.EXTRA))
        val settings = (application as RiyoApplication).container.settings.settings
        setContent {
            // Appearance: follow the phone unless the user chose light or dark in Settings.
            val mode by settings.collectAsState(initial = null)
            val dark = when (mode?.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }
            val problem = (application as RiyoApplication).container.storageProblem
            RiyoTheme(dark = dark) { if (problem != null) StorageErrorScreen(problem) { restart() } else RiyoApp() }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.riyo.app.ui.LaunchRoute.offer(intent.getStringExtra(com.riyo.app.ui.LaunchRoute.EXTRA))
    }

    /** Try again from a fresh process (the key may be available after unlocking the phone). */
    private fun restart() {
        startActivity(android.content.Intent(this, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Runtime.getRuntime().exit(0)
    }

    // Pilot: opens and minutes in Riyo (counts only).
    override fun onStart() { super.onStart(); com.riyo.app.service.AppForeground.visible = true; com.riyo.app.service.PilotUsage.started() }
    override fun onStop() { com.riyo.app.service.PilotUsage.stopped(); com.riyo.app.service.AppForeground.visible = false; super.onStop() }
}

/**
 * Contract v4, Decision 7: Riyo couldn't open its encrypted storage, so it does not run. It never falls back to keeping
 * your data unencrypted, and nothing is captured until this is resolved.
 */
@androidx.compose.runtime.Composable
private fun StorageErrorScreen(problem: StorageProblem, onRetry: () -> Unit) {
    val c = com.riyo.app.ui.theme.RiyoTheme.colors
    val (headline, advice) = storageWords(problem.kind)
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.fillMaxSize().background(c.background).padding(24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        androidx.compose.material3.Text(headline, style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        androidx.compose.material3.Text("${problem.message} Riyo won't use your data unencrypted, so it isn't reading notifications right now. $advice",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = androidx.compose.ui.Modifier.padding(top = 12.dp))
        androidx.compose.material3.TextButton(onClick = onRetry, modifier = androidx.compose.ui.Modifier.padding(top = 12.dp)) { androidx.compose.material3.Text("Try again", color = c.teal) }
    }
}

/** Contract v4 Decision 7: say what is true about the user's data for each storage state. */
internal fun storageWords(kind: com.riyo.app.data.local.StorageFailure): Pair<String, String> = when (kind) {
    com.riyo.app.data.local.StorageFailure.CONVERSION_PENDING ->
        "Riyo hasn't encrypted your data yet" to "Unlocking your phone and trying again usually helps."
    com.riyo.app.data.local.StorageFailure.CONVERSION_FAILED ->
        "Riyo couldn't encrypt your data" to "Your data is safe and unchanged on this phone. Try again later."
    com.riyo.app.data.local.StorageFailure.CONVERSION_INTERRUPTED ->
        "Riyo was interrupted while encrypting your data" to "Every copy was kept. Riyo won't open anything until it can finish safely."
    com.riyo.app.data.local.StorageFailure.ENCRYPTED_UNAVAILABLE ->
        "Riyo can't open its encrypted storage right now" to "Unlocking your phone and trying again usually helps."
    com.riyo.app.data.local.StorageFailure.INSUFFICIENT_STORAGE ->
        "Riyo needs more free space" to "Free up some space on your phone, then try again."
}
