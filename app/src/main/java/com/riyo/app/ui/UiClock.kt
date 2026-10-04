package com.riyo.app.ui

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

/**
 * The time the screens show and plan with (NOW/NEXT, "due tomorrow", "Longest …").
 *
 * Ticks on each wall-clock minute, and at once when a screen comes back ([refresh], from MainActivity.onResume).
 * Session 24 on the OnePlus: after OxygenOS froze Riyo while the phone was locked, Home showed the time it was locked
 * at for a few seconds after unlock, and the minute tick trailed the real minute by up to 60 s.
 */
object UiClock {
    private const val MINUTE = 60_000L

    private val returns = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A screen is visible again: re-read the clock now. */
    fun refresh() { returns.tryEmit(Unit) }

    fun ticks(clock: () -> Long = System::currentTimeMillis): Flow<Long> = channelFlow {
        launch { returns.collect { send(clock()) } }
        while (true) {
            val now = clock()
            send(now)
            delay(MINUTE - now % MINUTE)
        }
    }
}
