package com.riyo.app.ui

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

/** Session 24 (OnePlus): Home must re-read the clock when it comes back, and tick on the real minute. */
class UiClockTest {

    @Test fun aScreenComingBack_reReadsTheClockAtOnce() = runBlocking {
        var now = 0L                                     // on a minute boundary: the next tick is 60 s away
        val seen = Channel<Long>(Channel.UNLIMITED)
        val job = launch { UiClock.ticks { now }.collect { seen.send(it) } }
        assertEquals(0L, withTimeout(2_000) { seen.receive() })
        now = 6 * 60_000L                                // the phone was locked (and Riyo frozen) for six minutes
        UiClock.refresh()
        assertEquals("the new time, without waiting for the next tick", 6 * 60_000L, withTimeout(2_000) { seen.receive() })
        job.cancel()
    }

    @Test fun ticksLandOnTheMinute() = runBlocking {
        var now = 59_700L                                // 300 ms before the minute
        val seen = Channel<Long>(Channel.UNLIMITED)
        val job = launch { UiClock.ticks { now }.collect { seen.send(it); now = 60_000L } }
        assertEquals(59_700L, withTimeout(2_000) { seen.receive() })
        assertEquals("next tick at the minute, not 60 s later", 60_000L, withTimeout(2_000) { seen.receive() })
        job.cancel()
    }
}
