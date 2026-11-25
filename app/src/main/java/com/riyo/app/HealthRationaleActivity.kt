package com.riyo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.theme.RiyoTheme
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Health Connect asks every app to explain how it uses health data (shown from Health Connect's own
 * screens). Riyo has no website and no internet, so the explanation lives here, in the app.
 */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Core Amendment D, Q-D1 gate: this page is behind the app lock too, and the screenshot switch covers it (clause (9)).
        // Hardening D-8 never applied here and still does not (hardeningD8 = false).
        val lock = (application as RiyoApplication).container.appLock
        val lockUi = com.riyo.app.ui.lock.AppLockUi(lock, lock.credentialFor(this))
        lifecycleScope.launch {
            lock.view.collect { v -> RecentsProtection.update(this@HealthRationaleActivity, RecentsProtection.protectionFor(v, hardeningD8 = false)) }
        }
        setContent {
            RiyoTheme { com.riyo.app.ui.lock.AppLockGate(lockUi) {
                val c = RiyoTheme.colors
                Column(Modifier.fillMaxSize().background(c.background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    Text("How Riyo uses Health Connect", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                    listOf(
                        "Riyo reads only three things, and only if you allow each one: your sleep, your steps and your exercise sessions.",
                        "It reads daily totals to shape Tio: the roots and the light along them (rhythm and rest) and the body branch (movement). It compares you only with your own usual.",
                        "It never writes to Health Connect, never reads heart rate or other health data, and never diagnoses anything.",
                        "Everything stays on this phone. Riyo has no internet permission, so this data cannot leave it.",
                        "It's kept with Tio's history and removed when you clear Tio history or turn this off in Health Connect.",
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp)) }
                    TextButton(onClick = { finish() }, modifier = Modifier.padding(top = 16.dp)) { Text("Close") }
                }
            } }
        }
    }

    override fun onStart() { (application as RiyoApplication).container.appLock.screenStarted(); super.onStart() }
    override fun onStop() { com.riyo.app.service.AppLockScreens.stopped(this); super.onStop() }
}
