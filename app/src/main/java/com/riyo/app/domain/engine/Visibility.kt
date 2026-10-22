package com.riyo.app.domain.engine

/*
 * VISIBILITY (Contract v4, Decision 9). "Nothing needs you" is a claim about what Riyo can see, so it is allowed only
 * when Riyo currently observes notifications. Blindness comes from liveness evidence (permission, listener
 * connect/disconnect, the persisted last-confirmed-alive time), never from silence. Unknown is never healthy.
 *
 *   OBSERVING     access granted, the listener confirmed bound and recently alive
 *   PAUSED        the user paused Riyo (or capture waits for onboarding): Home says "Paused", no trust notification
 *   NO_ACCESS     notification access is off
 *   DISCONNECTED  Android unbound the listener
 *   UNKNOWN       liveness not confirmed yet (just started, or no recent sign of life)
 *
 * LOW ACTIVITY (no notification for 12 h) is internal only: it never makes Riyo blind and is never shown.
 *
 * A18 (0.57.2): nothing about a gap that has ended is shown. A gap of 10 minutes or more only withholds the calm claim for 24 h.
 */
enum class VisibilityState(val observing: Boolean) {
    OBSERVING(true), PAUSED(false), NO_ACCESS(false), DISCONNECTED(false), UNKNOWN(false);

    /** Riyo may say "Nothing needs you" only while it observes. */
    val allClearAllowed: Boolean get() = this == OBSERVING
}

/** How an unobserved interval surfaces (Decision 9 ladder). */
enum class GapLevel { RECORD_ONLY, NOTICE, NOTICE_AND_NOTIFY }

/** A content-free unobserved interval. [end] null = still unobserved. */
data class BlindPeriod(
    val id: Long,
    val start: Long,
    val end: Long?,
    val reason: String,
    /** The trust notification for this loss was posted (at most once). */
    val notified: Boolean = false,
    /** The user saw the inline gap notice (suppresses the trust notification). */
    val noticeSeen: Boolean = false,
    val noticeDismissed: Boolean = false,
    /** Lost while the user was in Riyo (e.g. permission revoked in the foreground): never notified. */
    val suppressed: Boolean = false,
) {
    fun duration(now: Long): Long = (end ?: now) - start
}

object Visibility {
    /** Contract values (Decision 9). Tuned only with evidence from local metrics. */
    const val NOTICE_AFTER_MS = 10 * 60_000L
    const val NOTIFY_AFTER_MS = 30 * 60_000L
    const val NOTICE_LIFETIME_MS = 24 * 60 * 60_000L
    /** Internal only (LOW ACTIVITY): silence never means blind. */
    const val LOW_ACTIVITY_MS = 12 * 60 * 60_000L
    /** Engineering cadence of the listener's sign of life, and when a missing one makes liveness unknown. */
    const val HEARTBEAT_MS = 5 * 60_000L
    const val ALIVE_STALE_MS = 2 * HEARTBEAT_MS

    /**
     * [reconciling]: setup has just unlocked capture and Riyo has not yet read the shade once (approved option A). Until
     * it has, it cannot vouch that nothing needs you, so it is not OBSERVING yet.
     */
    fun state(paused: Boolean, accessGranted: Boolean, connected: Boolean?, lastAliveAt: Long?, now: Long, reconciling: Boolean = false,
              disconnectedSince: Long? = null): VisibilityState = when {
        paused -> VisibilityState.PAUSED
        !accessGranted -> VisibilityState.NO_ACCESS
        // 0.57.2 (A18): an unbind younger than 10 minutes asks for nothing (Android usually rebinds in seconds): UNKNOWN, i.e. no claim and no prompt.
        connected == false -> if (disconnectedSince != null && now - disconnectedSince < NOTICE_AFTER_MS) VisibilityState.UNKNOWN else VisibilityState.DISCONNECTED
        reconciling -> VisibilityState.UNKNOWN
        connected == null || lastAliveAt == null || now - lastAliveAt > ALIVE_STALE_MS -> VisibilityState.UNKNOWN
        else -> VisibilityState.OBSERVING
    }

    /** Internal calibration only; never shown, never "blind". */
    fun lowActivity(lastCapturedAt: Long?, now: Long): Boolean = lastCapturedAt != null && now - lastCapturedAt > LOW_ACTIVITY_MS

    fun level(durationMs: Long): GapLevel = when {
        durationMs >= NOTIFY_AFTER_MS -> GapLevel.NOTICE_AND_NOTIFY
        durationMs >= NOTICE_AFTER_MS -> GapLevel.NOTICE
        else -> GapLevel.RECORD_ONLY
    }

    /**
     * A18 (OWNER-0572-COVERAGE-Q7): the gap that withholds every calm claim, or null. An OPEN period always (Riyo is blind
     * right now), a closed one only when it lasted [NOTICE_AFTER_MS] (10 min) or more and ended within the last
     * [NOTICE_LIFETIME_MS] (24 h, inclusive). Shorter closed gaps stay recorded and influence nothing. Nothing is shown for it:
     * no notice, no dismiss; only the calm claim is held back until it expires.
     */
    fun holdBack(periods: List<BlindPeriod>, now: Long): BlindPeriod? = periods
        .filter { it.end == null || (it.duration(now) >= NOTICE_AFTER_MS && now - it.end <= NOTICE_LIFETIME_MS) }
        .maxByOrNull { it.end ?: Long.MAX_VALUE }

    /**
     * FULLY OBSERVED NOW (A18 section 2.1): the only state allowed to say "Nothing needs you" / "All clear". Observing now,
     * storage healthy, no open period, no closed 10-minute period inside the 24-hour hold-back.
     */
    fun fullyObservedNow(state: VisibilityState, periods: List<BlindPeriod>, now: Long, storageOk: Boolean = true): Boolean =
        allClear(state, holdBack(periods, now), storageOk)

    /**
     * Whether the trust notification is due for [p] (A18, Q5): ONLY while Riyo is blind right now (an open loss of 30 min
     * or more), at most once, never if the loss happened while the user was in Riyo, never if they are in Riyo now. A gap
     * that already ended never notifies, retrospectively or otherwise.
     */
    fun trustDue(p: BlindPeriod, now: Long, inRiyo: Boolean): Boolean =
        p.end == null && level(p.duration(now)) == GapLevel.NOTICE_AND_NOTIFY && !p.notified && !p.suppressed && !inRiyo

    /** The stored reason for a gap found while the listener stayed bound: the phone froze or starved Riyo. */
    const val REASON_PAUSED_BY_PHONE = "UNEXPLAINED"

    /** The prompt while Riyo cannot work right now (access off): an action, never a confession (OWNER-0572-COVERAGE-Q5/Q8). */
    const val ACCESS_TITLE = "Riyo needs notification access"
    const val ACCESS_BODY = "Turn it on to see what needs you."

    /**
     * The calm claim ("Nothing needs you") is allowed only while Riyo observes now, storage is healthy, and no open or recent
     * 10-minute unobserved interval holds it back ([holdBack]).
     */
    fun allClear(state: VisibilityState, unresolvedGap: BlindPeriod?, storageOk: Boolean = true): Boolean =
        state.allClearAllowed && unresolvedGap == null && storageOk

    /**
     * What Home and the other surfaces ask for when Riyo cannot work right now. Only actions: access off, paused by the user,
     * or Android disconnected the listener for 10 minutes or more. OBSERVING and UNKNOWN (start-up, a short unbind, reading
     * the shade) return null: no claim is made, and no prompt is shown yet.
     */
    fun headline(state: VisibilityState): Pair<String, String>? = when (state) {
        VisibilityState.OBSERVING, VisibilityState.UNKNOWN -> null
        VisibilityState.PAUSED -> "Paused" to "Riyo isn't reading new notifications until you resume."
        VisibilityState.NO_ACCESS -> ACCESS_TITLE to ACCESS_BODY
        VisibilityState.DISCONNECTED -> "Riyo needs to reconnect" to "Open notification access and turn Riyo off and on again."
    }
}
