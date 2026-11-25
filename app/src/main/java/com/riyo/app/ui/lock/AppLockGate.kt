package com.riyo.app.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.currentStateAsState
import com.riyo.app.domain.lock.LockState
import com.riyo.app.service.AppLockController
import com.riyo.app.service.PhoneCredential
import com.riyo.app.ui.theme.RiyoTheme

/** The lock and the phone's own prompt for the screens inside the gate (the Settings card uses them). */
class AppLockUi(val controller: AppLockController, val credential: PhoneCredential)

val LocalAppLock = staticCompositionLocalOf<AppLockUi?> { null }

/**
 * Core Amendment D clause (5): the lock is checked once, at navigation level. MainActivity (and HealthRationaleActivity, Q-D1
 * gate) put their whole screen inside this gate, so every way in (the launcher, a Riyo notification, the widget, a Quick
 * Settings tile that opens Riyo, a share into Riyo, opening an image with Riyo, Recents, split screen, a return from another
 * app) reaches the same check. While the lock is on and not opened, Riyo's screens are not composed at all, so nothing sits
 * under the lock screen; a route or a shared image waits in [com.riyo.app.ui.LaunchRoute] / [com.riyo.app.ui.IncomingCard]
 * until Riyo's screens are composed after unlocking. Where you were (rememberSaveable state such as the navigation back stack)
 * is kept as saved state and given back after unlocking.
 *
 * Clause (12): Erase Everything (Privacy Center) and the storage error screen's erase are inside the gate, so they are
 * reachable only after unlocking.
 */
@Composable
fun AppLockGate(lock: AppLockUi, content: @Composable () -> Unit) {
    val view by lock.controller.view.collectAsState()   // always collected: a lock that comes on is drawn at once
    val holder = rememberSaveableStateHolder()
    if (view.state.showsRiyo) {
        CompositionLocalProvider(LocalAppLock provides lock) { holder.SaveableStateProvider("riyo") { content() } }
    } else {
        LockedScreen(lock, view.state, view.note?.let(AppLockWords::note))
    }
}

/** A blank Riyo screen with the named state (clause (8)) and an Unlock button; the phone's own prompt opens over it. */
@Composable
private fun LockedScreen(lock: AppLockUi, state: LockState, note: String?) {
    val c = RiyoTheme.colors
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // The lock screen asks once by itself, when it is on screen; after a cancel only the button asks again.
    LaunchedEffect(state, lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        if (state == LockState.LOCKED && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && lock.controller.shouldAskByItself()) lock.controller.unlock(lock.credential)
    }
    Column(
        Modifier.fillMaxSize().background(c.background).systemBarsPadding().padding(24.dp).testTag(LOCK_SCREEN_TAG),
        verticalArrangement = Arrangement.Center,
    ) {
        if (state == LockState.LOADING) return@Column        // fail closed: nothing shown until the switches are read
        Text(AppLockWords.LOCKED_TITLE, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp))
        TextButton(onClick = { lock.controller.unlock(lock.credential) }, modifier = Modifier.padding(top = 12.dp)) {
            Text(AppLockWords.UNLOCK_BUTTON, color = c.teal)
        }
    }
}

const val LOCK_SCREEN_TAG = "riyo_lock_screen"
