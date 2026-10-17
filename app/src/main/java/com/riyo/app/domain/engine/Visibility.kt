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
    fun state(paused: Boolean, accessGranted: Boolean, connected: Boolean?, lastAliveAt: Long?, now: Long, reconciling: Boolean = false): VisibilityState = when {
        paused -> VisibilityState.PAUSED
        !accessGranted -> VisibilityState.NO_ACCESS
        connected == false -> VisibilityState.DISCONNECTED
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

    /** The one inline Home gap notice: the latest recovered gap of 10 min or more, within 24 h, not dismissed. */
    fun notice(periods: List<BlindPeriod>, now: Long): BlindPeriod? = periods
        .filter { it.end != null && level(it.duration(now)) != GapLevel.RECORD_ONLY && !it.noticeDismissed && now - it.end <= NOTICE_LIFETIME_MS }
        .maxByOrNull { it.end!! }

    /**
     * Whether the trust notification is due for [p]: a loss of 30 min or more, posted live or on recovery, at most once,
     * never if the loss happened while the user was in Riyo, never if they are in Riyo now or have seen the gap notice.
     */
    fun trustDue(p: BlindPeriod, now: Long, inRiyo: Boolean): Boolean =
        level(p.duration(now)) == GapLevel.NOTICE_AND_NOTIFY && !p.notified && !p.suppressed && !p.noticeSeen && !inRiyo

    /** The stored reason for a gap found while the listener stayed bound: the phone froze or starved Riyo. */
    const val REASON_PAUSED_BY_PHONE = "UNEXPLAINED"

    /**
     * Approved product decision (2026-10-03): a gap during which Android kept Riyo's notification access but the phone
     * paused Riyo (an OEM freeze, Doze). On the OnePlus 13R, 4 of 4 such gaps lost nothing: Android delivered what was
     * queued when Riyo resumed (device sessions 7, 14, 15). An access cut or a killed process can really lose items, so
     * those keep "may be missing".
     */
    fun pausedByPhone(p: BlindPeriod): Boolean = p.reason == REASON_PAUSED_BY_PHONE

    /** The notice for a gap. Interval only; never what was missed. */
    fun noticeText(p: BlindPeriod, time: (Long) -> String): String =
        if (pausedByPhone(p)) "Riyo couldn't confirm which notifications Android delivered between ${time(p.start)} and ${time(p.end ?: p.start)}. Some notifications may be missing."
        else "Riyo couldn't see notifications between ${time(p.start)} and ${time(p.end ?: p.start)}. Items cleared during this time may be missing."

    /** The trust notification's title for a recovered gap. */
    fun noticeTitle(p: BlindPeriod): String = if (pausedByPhone(p)) "Riyo couldn't confirm notifications" else "Riyo couldn't see your notifications"

    /** What Home and the glance say for a recovered, still unresolved gap with nothing else to show. */
    fun recovered(p: BlindPeriod?): Pair<String, String> =
        if (p != null && pausedByPhone(p)) "Riyo couldn't confirm what happened" to "Some notifications from that time may be missing." else RECOVERED

    /** What Home says instead of the all-clear when Riyo is not observing (Decision 9). */
    /**
     * The all-clear ("nothing needs you") is a claim about visibility: allowed only while Riyo observes now, storage is
     * healthy, and no recent unobserved interval is still unresolved (the user has not seen or dismissed its notice).
     */
    fun allClear(state: VisibilityState, unresolvedGap: BlindPeriod?, storageOk: Boolean = true): Boolean =
        state.allClearAllowed && unresolvedGap == null && storageOk

    /** Recovered from a blind period, with nothing else to say: what Home says instead of an all-clear. */
    val RECOVERED: Pair<String, String> = "Riyo couldn't see your notifications for a while" to "Anything that arrived then may be missing here."

    fun headline(state: VisibilityState): Pair<String, String>? = when (state) {
        VisibilityState.OBSERVING -> null
        VisibilityState.PAUSED -> "Paused" to "Riyo isn't reading new notifications until you resume."
        VisibilityState.NO_ACCESS -> "Riyo can't see your notifications" to "Notification access is off, so Riyo may miss important activity."
        VisibilityState.DISCONNECTED -> "Riyo isn't receiving notifications" to "Android disconnected Riyo's notification access. Riyo may miss important activity."
        VisibilityState.UNKNOWN -> "Checking Riyo's connection" to "Riyo hasn't confirmed it can see your notifications yet."
    }
}
