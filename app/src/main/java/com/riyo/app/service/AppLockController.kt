package com.riyo.app.service

import com.riyo.app.domain.lock.AppLockSession
import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockNote
import com.riyo.app.domain.lock.LockPrefs
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.domain.lock.LockRead
import com.riyo.app.domain.lock.LockState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The phone's own credential, through the system prompt only (Core Amendment D clause (3), D2 a, FD-76). Riyo stores no
 * secret of its own: no PIN, no pattern, no verifier. Behind an interface so the rules can be tested without a phone.
 * Results go to [AppLockController.onAskResult] (not to a per-call callback), so a result still arrives after the
 * screen is recreated.
 */
interface PhoneCredential {
    /** The phone has a PIN, pattern or password (`KeyguardManager.isDeviceSecure`). */
    fun isDeviceSecure(): Boolean
    /** true / false: the fingerprint or face can / cannot be used now; null: this Android version cannot tell before asking. */
    fun biometricsUsable(): Boolean?
    /**
     * Shows the phone's own prompt. Exactly one [AppLockController.onAskResult] follows, unless the process ends or the
     * screen that showed it goes away without an answer (see [screenGone]).
     */
    fun authenticate(purpose: LockPurpose)
    /**
     * M-1 (security review, 25 Nov 2026): the screen this prompt belongs to has gone (finished or destroyed), so an answer may
     * never reach it. A prompt whose screen has gone no longer blocks a new ask; Riyo stays locked meanwhile.
     */
    fun screenGone(): Boolean = false
}

/** What the gate and the Settings card show. */
data class LockView(
    val state: LockState,
    val prefs: LockPrefs?,
    val note: LockNote? = null,
)

/**
 * Core Amendment D, the one app lock for the whole app (D1 a). One per process (it lives in [com.riyo.app.AppContainer]),
 * so a new process always starts locked (clause (4)). It never deletes, resets or hides data and never counts attempts
 * (clause (7)); it never changes any key (clause (6)).
 *
 * @param prefs the two switches from the settings file; an error while reading is shown as "try again" (Q-D5), never as unlocked.
 * @param saveLockOn / [saveScreenshotBlock] write a switch; false = the write failed and nothing changed.
 * @param now a monotonic clock (milliseconds).
 */
class AppLockController(
    private val prefs: Flow<LockPrefs>,
    private val saveLockOn: suspend (Boolean) -> Boolean,
    private val saveScreenshotBlock: suspend (Boolean) -> Boolean,
    private val scope: CoroutineScope,
    now: () -> Long,
) {
    private val session = AppLockSession(now)
    private var read: LockRead = LockRead.Loading
    private var note: LockNote? = null
    private var inFlight: LockPurpose? = null
    /**
     * M-1: the controller is the only record of why the phone's prompt is open. [inFlightAsk] names this one ask (a random id,
     * nothing secret) so an answer is matched to the ask it belongs to, never to a later one; [inFlightBy] is the screen's
     * prompt that showed it.
     *
     * R-1 (app lock fix re-check, 25 Nov 2026): [inFlightBy] is held weakly. This controller lives as long as the process, so it
     * must not keep a gone screen (and its activity) in memory until the next ask. A prompt nothing else holds can never answer,
     * so one that has been collected counts as gone ([abandoned]); Riyo stays locked meanwhile.
     */
    private var inFlightAsk: String? = null
    private var inFlightBy: java.lang.ref.WeakReference<PhoneCredential>? = null
    private var startedScreens = 0
    private var loadJob: Job? = null
    /** The lock screen asks once by itself each time the lock comes on; after that only the Unlock button asks. */
    private var askedThisTime = false

    private val _view = MutableStateFlow(LockView(LockState.LOADING, null))
    val view: StateFlow<LockView> = _view.asStateFlow()

    /** How a screen gets the phone's own prompt. The app uses the system one; tests may replace it. */
    @Volatile var credentialFor: (androidx.activity.ComponentActivity) -> PhoneCredential = { SystemPhoneCredential(it, this) }

    init { load() }

    /** (Re)reads the switches. Called at start and by "try again" after an unreadable read. */
    fun load() {
        loadJob?.cancel()
        loadJob = scope.launch {
            prefs.map<LockPrefs, LockRead> { LockRead.Read(it) }
                .catch { emit(LockRead.Unreadable) }
                .collect { r -> update { read = r; if (r is LockRead.Read && note == LockNote.TRY_AGAIN && inFlight == null) note = null } }
        }
    }

    @Synchronized private fun update(change: () -> Unit) {
        val wasLocked = _view.value.state
        change()
        val state = session.state(read)
        if (state == LockState.LOCKED && wasLocked != LockState.LOCKED) askedThisTime = false
        val shown = when {
            state == LockState.UNREADABLE -> LockNote.TRY_AGAIN
            state == LockState.LOCKED -> note
            note == LockNote.NO_SCREEN_LOCK || note == LockNote.SCREEN_LOCK_REMOVED || note == LockNote.TRY_AGAIN -> note
            else -> null
        }
        _view.value = LockView(state, (read as? LockRead.Read)?.prefs, shown)
    }

    // ---- lifecycle of Riyo's screens (MainActivity and HealthRationaleActivity)

    fun screenStarted() = update { if (startedScreens++ == 0) session.returned() }
    fun screenStopped() = update { startedScreens = (startedScreens - 1).coerceAtLeast(0); if (startedScreens == 0) session.left() }
    /** Clause (4): the screen turned off (broadcast while Riyo runs, or seen when Riyo's screen stopped). */
    fun screenOff() = update { session.screenOff() }

    // ---- the lock screen

    /** The lock screen may ask by itself once per locking; false after that (the Unlock button still asks). */
    @Synchronized fun shouldAskByItself(): Boolean =
        (_view.value.state == LockState.LOCKED && !askedThisTime && (inFlight == null || abandoned())).also { if (it) askedThisTime = true }

    /**
     * M-1: the prompt in flight belongs to a screen that has gone, so its answer can never come. It stays locked; a new ask may replace it.
     * R-1: a prompt that has been collected (nothing else held it) has gone too.
     */
    private fun abandoned(): Boolean {
        if (inFlight == null) return false
        val by = inFlightBy?.get() ?: return true
        return runCatching { by.screenGone() }.getOrNull() == true
    }

    /** Unlock button (and the lock screen's first ask). Unreadable switches are read again; nothing is opened without the prompt. */
    fun unlock(credential: PhoneCredential) {
        when (_view.value.state) {
            LockState.UNREADABLE -> { load(); return }
            LockState.LOCKED -> Unit
            else -> return
        }
        ask(credential, LockPurpose.UNLOCK)
    }

    private fun ask(credential: PhoneCredential, purpose: LockPurpose) {
        val secure = runCatching { credential.isDeviceSecure() }.getOrNull()
        if (secure == false) {
            update { note = LockNote.SCREEN_LOCK_REMOVED }
            return
        }
        val usable = runCatching { credential.biometricsUsable() }.getOrNull()
        val ask = synchronized(this) {
            if (inFlight != null && !abandoned()) null
            else java.util.UUID.randomUUID().toString().also { inFlight = purpose; inFlightAsk = it; inFlightBy = java.lang.ref.WeakReference(credential) }
        }
        if (ask == null) {
            // R-2 a (owner, 26 Nov 2026): the phone's prompt is already open for another Riyo screen. Unlock is refused, never silently
            // (clause (8)): the lock screen says so. Nothing opens; the prompt already open is left as it is.
            if (purpose == LockPurpose.UNLOCK) update { note = LockNote.ASKING_ELSEWHERE }
            return
        }
        update { note = if (usable == false) LockNote.BIOMETRIC_UNAVAILABLE else null }
        // R-3: a prompt that could not be shown answers its own ask by id, never whatever is in flight for the same purpose.
        runCatching { credential.authenticate(purpose) }.onFailure { onAskResult(ask, AuthResult.Unavailable) }
    }

    /** The ask now in flight for [purpose] (null: none), so the screen's prompt can name it in its answer. */
    @Synchronized fun askInFlight(purpose: LockPurpose): String? = inFlightAsk.takeIf { inFlight == purpose }

    /**
     * M-1: a rebuilt screen (rotation, dark mode, font or split-screen change) took over the phone's credential screen that its
     * earlier self opened for [ask]; the answer will come to [by]. An ask that is no longer in flight is not taken over.
     */
    @Synchronized fun adopt(ask: String, by: PhoneCredential) { if (inFlight != null && ask == inFlightAsk) inFlightBy = java.lang.ref.WeakReference(by) }

    /**
     * The phone's prompt answered. A result nobody asked for is ignored. Riyo counts none of them and deletes nothing (clause (7)).
     * R-3 (app lock fix re-check, 25 Nov 2026): tests only. It resolves whatever is in flight for [purpose] without the ask-id
     * match, so no production code may answer through it; every production answer names its ask ([onAskResult]).
     */
    @androidx.annotation.VisibleForTesting
    internal fun onAuthResult(purpose: LockPurpose, result: AuthResult) = resolve(result) { inFlight == purpose }

    /**
     * M-1: the phone's prompt answered the ask [ask]. It is resolved against what the controller has in flight (not against a
     * screen's own memory, which a rebuilt screen loses); an answer to an ask that is no longer in flight (one whose screen went
     * away and was replaced, or one from an earlier process) changes nothing.
     */
    fun onAskResult(ask: String, result: AuthResult) = resolve(result) { inFlight != null && inFlightAsk == ask }

    private fun resolve(result: AuthResult, matches: () -> Boolean) {
        val purpose = synchronized(this) {
            if (!matches()) return
            inFlight.also { inFlight = null; inFlightAsk = null; inFlightBy = null } ?: return
        }
        when (result) {
            is AuthResult.Success -> when (purpose) {
                LockPurpose.UNLOCK -> update { session.opened(); note = null }
                LockPurpose.TURN_OFF -> scope.launch {
                    val ok = saveLockOn(false)
                    update { note = if (ok) null else LockNote.TRY_AGAIN }
                }
            }
            AuthResult.Cancelled -> update { if (note != LockNote.BIOMETRIC_UNAVAILABLE) note = null }
            AuthResult.NoCredential -> update { note = LockNote.SCREEN_LOCK_REMOVED }
            AuthResult.Unavailable -> update { note = LockNote.TRY_AGAIN }
        }
    }

    // ---- Settings

    /** Clause (1) and (8): the lock can be turned on only when the phone has a screen lock. This visit stays open. */
    fun turnOn(credential: PhoneCredential) {
        if (runCatching { credential.isDeviceSecure() }.getOrDefault(false) != true) { update { note = LockNote.NO_SCREEN_LOCK }; return }
        scope.launch {
            update { session.turnedOnFromInside() }
            val ok = saveLockOn(true)
            update { note = if (ok) null else LockNote.TRY_AGAIN }
        }
    }

    /** Clause (1): turning the lock off asks for the phone's own credential first; it changes only after that succeeds. */
    fun turnOff(credential: PhoneCredential) {
        if (_view.value.state != LockState.UNLOCKED) return
        ask(credential, LockPurpose.TURN_OFF)
    }

    /** Clause (9): the screenshot switch, whether or not the lock is on. */
    fun setScreenshotBlock(on: Boolean) {
        scope.launch { val ok = saveScreenshotBlock(on); if (!ok) update { note = LockNote.TRY_AGAIN } }
    }

    /** Settings re-checks the phone when it comes back on screen, so the "no screen lock" state is current. */
    fun refreshScreenLockNote(credential: PhoneCredential) = update {
        val secure = runCatching { credential.isDeviceSecure() }.getOrNull()
        val on = (read as? LockRead.Read)?.prefs?.lockOn == true
        note = when {
            secure == false && on -> LockNote.SCREEN_LOCK_REMOVED
            secure == false -> LockNote.NO_SCREEN_LOCK
            note == LockNote.NO_SCREEN_LOCK || note == LockNote.SCREEN_LOCK_REMOVED -> null
            else -> note
        }
    }

    /** True while the phone's prompt is open (tests). */
    val asking: Boolean @Synchronized get() = inFlight != null
}

/**
 * The Android side of the lock's clock (clause (4)): the screen turning off, and Riyo's screens leaving the screen.
 * The screen-off receiver is registered by the app while it runs (Android delivers ACTION_SCREEN_OFF only to a receiver
 * registered in code, not to one in the manifest); it needs no permission and no manifest entry.
 */
object AppLockScreens {
    /** The app is a debug build (D-8 applies its default to release builds only; the lock's own rules apply to both). */
    @Volatile var debuggable: Boolean = false

    fun watchScreenOff(app: android.app.Application, lock: AppLockController) {
        debuggable = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == android.content.Intent.ACTION_SCREEN_OFF) lock.screenOff()
            }
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(app, receiver, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    /** A Riyo screen stopped. If it stopped because the screen went off, the lock is on at once (also if the broadcast is late). */
    fun stopped(activity: android.app.Activity) {
        val lock = (activity.application as com.riyo.app.RiyoApplication).container.appLock
        val interactive = runCatching { activity.getSystemService(android.os.PowerManager::class.java)?.isInteractive }.getOrNull()
        if (interactive == false) lock.screenOff()
        lock.screenStopped()
    }
}
