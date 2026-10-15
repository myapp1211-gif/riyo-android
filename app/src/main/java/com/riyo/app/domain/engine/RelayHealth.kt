package com.riyo.app.domain.engine

/*
 * MC-1 RELAY HEALTH GATE (OWNER-CAPTURE-RULINGS-2 (2) "verified-health gate", OWNER-MC-DIRECTIVE-1012 MC-1, Contract V4
 * Decision 1). Riyo may take an original out of the shade (a relay, or the restart recovery's cancel) only while it can
 * vouch for what it is doing. Any condition false = the original stays on the phone: no relay, no cancel. Never a loss.
 * Pure: the listener gathers the facts, this decides. It never changes WHICH items are relayed (RelayPolicy does).
 */
object RelayHealth {

    data class Input(
        /** Android has the listener connected now. */
        val listenerConnected: Boolean,
        /** Decision 9 visibility: only OBSERVING is healthy (not paused, no access, disconnected, unknown or reconciling). */
        val visibility: VisibilityState,
        /** The encrypted database opened normally (no storage error state). */
        val storageHealthy: Boolean,
        /** A failed save not yet followed by [IngestHold.RELEASE_AFTER] good saves that read back ([IngestHold]). */
        val ingestHeld: Boolean,
        /** The stored row for this notification was read back by id. */
        val rowReadBack: Boolean,
        /** Riyo can post its own notifications (permission on, relay channels not blocked). */
        val canNotify: Boolean,
    )

    /** Why the original stays (content-free, for the pilot log). */
    enum class Block { NOT_CONNECTED, NOT_OBSERVING, STORAGE, INGEST_FAILED, ROW_UNREAD, CANNOT_NOTIFY }

    fun blocks(i: Input): List<Block> = buildList {
        if (!i.listenerConnected) add(Block.NOT_CONNECTED)
        if (i.visibility != VisibilityState.OBSERVING) add(Block.NOT_OBSERVING)
        if (!i.storageHealthy) add(Block.STORAGE)
        if (i.ingestHeld) add(Block.INGEST_FAILED)
        if (!i.rowReadBack) add(Block.ROW_UNREAD)
        if (!i.canNotify) add(Block.CANNOT_NOTIFY)
    }

    /** True only when every condition holds. */
    fun mayClearOriginal(i: Input): Boolean = blocks(i).isEmpty()
}

/**
 * S1 (Phase 2 review of d13c3b1): a failed save holds relays (originals stay on the phone) until the store has shown it
 * works again: [RELEASE_AFTER] consecutive saves that were read back by id. A failure in between starts the count again.
 * Released by evidence, not by a timer: after a failure, a clock alone says nothing about whether the next save will land,
 * and a held relay only keeps originals on the phone (never a loss), while normal traffic reaches three good saves within
 * minutes. A new listener connection starts clean. Thread-safe; in memory only.
 */
class IngestHold {
    enum class Change { HELD, RELEASED }

    private var held = false
    private var good = 0

    val holding: Boolean
        @Synchronized get() = held

    /** A save failed. [Change.HELD] when this starts a hold. */
    @Synchronized fun failed(): Change? { good = 0; if (held) return null; held = true; return Change.HELD }

    /** A save landed and was read back. [Change.RELEASED] when this ends a hold. */
    @Synchronized fun succeeded(): Change? {
        if (!held) return null
        if (++good < RELEASE_AFTER) return null
        held = false; good = 0
        return Change.RELEASED
    }

    @Synchronized fun reset() { held = false; good = 0 }

    companion object { const val RELEASE_AFTER = 3 }
}
