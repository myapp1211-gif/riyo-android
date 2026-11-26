package com.riyo.app.domain.lock

/**
 * Core Amendment D (app lock), signed 25 Nov 2026 (D_APP_LOCK_FILLED_R4.md section 3, sha256 60419e61...), built under the
 * owner's build line of 25 Nov 2026 (W-2 item 1). Pure rules, no Android: what the stored switches say, whether Riyo's
 * screens may be shown, and when the lock comes back on. Riyo Core owns it; no other domain reads or writes it.
 *
 * Clause (6), a door, not encryption: nothing here touches the database key or any other key.
 * Clause (7), failure never deletes: nothing here deletes, resets or hides data, and nothing counts attempts.
 */

/** The two switches of Amendment D, kept in the existing settings file (no Room change). Both are off by default (clauses (1), (9)). */
data class LockPrefs(val lockOn: Boolean = false, val screenshotBlock: Boolean = false)

/** What reading the switches gave. [Unreadable]: the settings file could not be read (Q-D5 yes: "try again", never unlocked). */
sealed interface LockRead {
    data object Loading : LockRead
    data class Read(val prefs: LockPrefs) : LockRead
    data object Unreadable : LockRead
}

/** What the one gate shows. Only [NO_LOCK] and [UNLOCKED] show Riyo's screens; every other state shows the lock screen only. */
enum class LockState {
    /** The switches are not read yet: nothing of Riyo is shown (fail closed). */
    LOADING,
    /** The lock is off: Riyo opens as it always did. */
    NO_LOCK,
    /** The lock is on and this process has seen the phone's own credential since it last locked. */
    UNLOCKED,
    /** The lock is on and has not been opened (or has come back on). */
    LOCKED,
    /** The switches could not be read: shown as "try again", never as unlocked (Q-D5). */
    UNREADABLE;

    val showsRiyo: Boolean get() = this == NO_LOCK || this == UNLOCKED
}

/** Clause (8): the named states Riyo shows on the lock screen and in Settings. Never silent. */
enum class LockNote {
    /** The phone has no screen lock, so the lock cannot be turned on (Settings). */
    NO_SCREEN_LOCK,
    /** The fingerprint or face is unavailable, so the phone's PIN, pattern or password is asked instead. */
    BIOMETRIC_UNAVAILABLE,
    /** Authentication is temporarily unavailable (try again). Also used when the switches cannot be read (Q-D5). */
    TRY_AGAIN,
    /** The phone's screen lock was removed while the lock is on: it stays locked; set a screen lock again (the recovery path). */
    SCREEN_LOCK_REMOVED,
    /**
     * R-2 a (owner, 26 Nov 2026): Unlock was refused because the phone's prompt is already open for another Riyo screen (for example
     * one waiting in the background). It stays locked; the note goes when that prompt answers or a new ask starts.
     */
    ASKING_ELSEWHERE,
}

/** Why the phone's own prompt is shown. */
enum class LockPurpose { UNLOCK, TURN_OFF }

/** What the phone's own prompt answered. Riyo counts none of them (clause (7)). */
sealed interface AuthResult {
    /** [usedFallback]: the fingerprint or face was unavailable and the PIN, pattern or password was asked instead. */
    data class Success(val usedFallback: Boolean = false) : AuthResult
    data object Cancelled : AuthResult
    /** The phone has no screen lock (any more). */
    data object NoCredential : AuthResult
    /** The prompt could not be shown or ended in an error: try again. */
    data object Unavailable : AuthResult
}

/**
 * The lock's memory, in this process only (clause (4): a restart of the phone or of Riyo's process always starts locked,
 * because a new process starts with [authenticated] false). [now] is a monotonic clock in milliseconds (the app passes
 * `SystemClock.elapsedRealtime`, which keeps counting while the phone sleeps and ignores clock changes).
 */
class AppLockSession(private val now: () -> Long) {
    companion object {
        /** D3 b: the lock comes back on after Riyo has been off the screen for 1 minute. A fixed time; there is no timeout control. */
        const val AWAY_LIMIT_MS = 60_000L
    }

    var authenticated: Boolean = false
        private set
    private var leftAt: Long? = null

    /** Riyo left the screen (its last screen stopped). */
    fun left() { leftAt = now() }

    /** Riyo is back on the screen. After 1 minute or more away, the lock is on again. */
    fun returned() {
        val at = leftAt ?: return
        leftAt = null
        if (now() - at >= AWAY_LIMIT_MS) authenticated = false
    }

    /** Clause (4): always when the screen turns off. */
    fun screenOff() { authenticated = false }

    /** The phone's own prompt succeeded. */
    fun opened() { authenticated = true; leftAt = null }

    /** The user turned the lock on from inside Riyo: this visit stays open; the next lock follows the rules above. */
    fun turnedOnFromInside() { authenticated = true }

    fun state(read: LockRead): LockState = when (read) {
        LockRead.Loading -> LockState.LOADING
        LockRead.Unreadable -> LockState.UNREADABLE
        is LockRead.Read -> when {
            !read.prefs.lockOn -> LockState.NO_LOCK
            authenticated -> LockState.UNLOCKED
            else -> LockState.LOCKED
        }
    }
}
