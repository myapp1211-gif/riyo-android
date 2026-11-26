package com.riyo.app.ui.lock

import com.riyo.app.domain.lock.LockNote
import com.riyo.app.domain.lock.LockPurpose

/**
 * Every user-facing word of Core Amendment D (app lock). NONE IS APPROVED. Each is the PROPOSED wording of the build
 * readiness report section 4.3 (25 Nov 2026), except [PROMPT_USE_CREDENTIAL], which this build had to add (Android 9's
 * prompt needs a button of its own), and [ASKING_ELSEWHERE], added by the storage and lock fixes build (R-2 a, 26 Nov 2026). The owner's build line says: "Strings: only those I approve by name are shipped;
 * the others stay PROPOSED and are not shipped." This is an uninstalled debug build; none of these may ship until the
 * owner approves it by name.
 *
 * Clause (10): no word here calls the lock "secure", "safe" or says "only you can open it" (AppLockWordsTest scans them).
 */
object AppLockWords {
    const val LOCK_TITLE = "Lock Riyo"   // PROPOSED wording, owner approval pending
    const val LOCK_SUBTITLE = "Ask for this phone's fingerprint, face or screen lock before Riyo opens"   // PROPOSED wording, owner approval pending
    const val NO_SCREEN_LOCK = "Set a screen lock on this phone first. Riyo uses the phone's own lock."   // PROPOSED wording, owner approval pending
    const val LIMITS = "Riyo locks after 1 minute away, and whenever the screen turns off or the phone restarts. Anyone who knows this phone's PIN, pattern or password, or whose fingerprint or face is set up on it, can open Riyo. The lock covers Riyo's screens only; it does not change how your data is stored on this phone. Riyo's own notifications, the widget and the Quick Settings tiles still show as they do now."   // PROPOSED wording, owner approval pending
    const val SCREENSHOT_TITLE = "Block screenshots of Riyo"   // PROPOSED wording, owner approval pending
    const val SCREENSHOT_SUBTITLE = "Stops screenshots and screen recording of every Riyo screen on this phone, whether or not Lock Riyo is on."   // PROPOSED wording, owner approval pending
    const val SCREENSHOT_ALREADY_BLOCKED = "On this phone, screenshots of Riyo are already blocked."   // PROPOSED wording, owner approval pending
    const val LOCKED_TITLE = "Riyo is locked"   // PROPOSED wording, owner approval pending
    const val UNLOCK_BUTTON = "Unlock"   // PROPOSED wording, owner approval pending
    const val PROMPT_TITLE = "Unlock Riyo"   // PROPOSED wording, owner approval pending
    const val PROMPT_SUBTITLE = "Use this phone's fingerprint, face or screen lock"   // PROPOSED wording, owner approval pending
    const val PROMPT_TURN_OFF_SUBTITLE = "Use this phone's screen lock to turn off Lock Riyo"   // PROPOSED wording, owner approval pending
    /** Not in readiness section 4.3: Android 9's system prompt needs a button that opens the phone's PIN, pattern or password screen. */
    const val PROMPT_USE_CREDENTIAL = "Use PIN, pattern or password"   // PROPOSED wording, owner approval pending (new in this build, not in readiness 4.3)
    const val BIOMETRIC_UNAVAILABLE = "Fingerprint or face isn't available right now, so this phone's PIN, pattern or password is asked instead."   // PROPOSED wording, owner approval pending
    const val TRY_AGAIN = "Riyo couldn't ask for this phone's lock just now. Try again."   // PROPOSED wording, owner approval pending
    const val SCREEN_LOCK_REMOVED = "This phone no longer has a screen lock. Set a screen lock on this phone again to open Riyo. Nothing has been deleted."   // PROPOSED wording, owner approval pending
    /** R-2 a (owner, 26 Nov 2026): new in the storage and lock fixes build, not in readiness 4.3. */
    const val ASKING_ELSEWHERE = "Riyo is already asking for this phone's lock. Finish or cancel that first."   // PROPOSED wording, owner approval pending (new in 0.61.1, R-2 a)

    /** Title and subtitle of the phone's own prompt. Turning the lock off uses the Settings row's name as the title. */
    fun prompt(purpose: LockPurpose): Pair<String, String> = when (purpose) {
        LockPurpose.UNLOCK -> PROMPT_TITLE to PROMPT_SUBTITLE
        LockPurpose.TURN_OFF -> LOCK_TITLE to PROMPT_TURN_OFF_SUBTITLE
    }

    /** Clause (8): the words for each named state. */
    fun note(n: LockNote): String = when (n) {
        LockNote.NO_SCREEN_LOCK -> NO_SCREEN_LOCK
        LockNote.BIOMETRIC_UNAVAILABLE -> BIOMETRIC_UNAVAILABLE
        LockNote.TRY_AGAIN -> TRY_AGAIN
        LockNote.SCREEN_LOCK_REMOVED -> SCREEN_LOCK_REMOVED
        LockNote.ASKING_ELSEWHERE -> ASKING_ELSEWHERE
    }

    /** Every string above, for the wording scan (clause (10)). */
    val ALL: List<String> = listOf(LOCK_TITLE, LOCK_SUBTITLE, NO_SCREEN_LOCK, LIMITS, SCREENSHOT_TITLE, SCREENSHOT_SUBTITLE, SCREENSHOT_ALREADY_BLOCKED,
        LOCKED_TITLE, UNLOCK_BUTTON, PROMPT_TITLE, PROMPT_SUBTITLE, PROMPT_TURN_OFF_SUBTITLE, PROMPT_USE_CREDENTIAL, BIOMETRIC_UNAVAILABLE, TRY_AGAIN, SCREEN_LOCK_REMOVED,
        ASKING_ELSEWHERE)
}
