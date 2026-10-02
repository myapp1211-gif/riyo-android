package com.riyo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
            RiyoTheme(dark = dark) { RiyoApp() }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.riyo.app.ui.LaunchRoute.offer(intent.getStringExtra(com.riyo.app.ui.LaunchRoute.EXTRA))
    }

    // Pilot: opens and minutes in Riyo (counts only).
    override fun onStart() { super.onStart(); com.riyo.app.service.PilotUsage.started() }
    override fun onStop() { com.riyo.app.service.PilotUsage.stopped(); super.onStop() }
}
