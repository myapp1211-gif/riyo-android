package com.riyo.app.domain.engine

/**
 * 0.57.2 "keep Riyo watching": when Android unbinds the notification listener, Riyo asks to be bound again, so the
 * time it cannot see notifications is as short as the system allows. This file is the pure part: when a request is
 * worth making and how often. It reads no storage and no content, and it never changes how a gap is measured
 * ([Visibility] and VisibilityRepository still measure from the last sign of life); it only makes real gaps shorter.
 */
class RebindPolicy(private val clock: () -> Long) {
    private val attempts = ArrayDeque<Long>()
    private var last: Long? = null

    /**
     * Asks permission to request a rebind now. Returns the attempt count (1-based, since the last successful connect)
     * when allowed, or null when the request must wait: never more than one per [MIN_GAP_MS]; after [BURST] requests
     * inside [WINDOW_MS] without a connect, never more than one per [BACKOFF_MS]. Allowed means "recorded as made".
     */
    @Synchronized fun tryRequest(): Int? {
        val now = clock()
        val prev = last
        if (prev != null && now - prev < MIN_GAP_MS) return null
        while (attempts.isNotEmpty() && now - attempts.first() > WINDOW_MS) attempts.removeFirst()
        if (attempts.size >= BURST && prev != null && now - prev < BACKOFF_MS) return null
        attempts.addLast(now)
        last = now
        return attempts.size
    }

    /** A successful onListenerConnected: the loop is over, the next disconnect starts from a clean slate. */
    @Synchronized fun connected() { attempts.clear(); last = null }

    companion object {
        const val MIN_GAP_MS = 30_000L
        const val BURST = 5
        const val WINDOW_MS = 10 * 60_000L
        const val BACKOFF_MS = 5 * 60_000L

        /**
         * Whether a rebind request is pointless or unwanted. Null = go ahead. Access revoked: a request cannot succeed.
         * Paused by the user, or capture locked (before setup, or being erased): Riyo is not meant to be watching.
         */
        fun refusal(accessGranted: Boolean, processingEnabled: Boolean, captureLocked: Boolean): String? = when {
            !accessGranted -> "access_revoked"
            CaptureClassifier.isPaused(processingEnabled, captureLocked) -> "paused"
            else -> null
        }
    }
}

/** The watchdog's tick, decided without touching anything: cheap inputs in, one action out. */
object WatchdogLogic {
    enum class Action { CANCEL, REARM_ONLY, CHECK_AGAIN_SOON, REQUEST_REBIND }

    /** Access gone: stop. Bound: nothing to do. Unbound at a tick: look again in ~2 minutes; still unbound then: request. */
    fun decide(accessGranted: Boolean, bound: Boolean, confirmation: Boolean): Action = when {
        !accessGranted -> Action.CANCEL
        bound -> Action.REARM_ONLY
        !confirmation -> Action.CHECK_AGAIN_SOON
        else -> Action.REQUEST_REBIND
    }

    const val PERIOD_MS = 15 * 60_000L
    const val CONFIRM_MS = 2 * 60_000L
}
