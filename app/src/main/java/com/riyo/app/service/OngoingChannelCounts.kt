package com.riyo.app.service

import com.riyo.app.domain.engine.ChannelCount
import com.riyo.app.domain.engine.ChannelCountSource
import com.riyo.app.domain.engine.ChannelUpdateTally
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A14 §2.11: the live, in-memory count of ongoing-post updates per (package, channel id). Process lifetime only: no
 * content, no persistence, nothing logged. Fills from the listener; empty after a restart (so it can only under-count).
 */
object OngoingChannelCounts : ChannelCountSource {
    private val tally = ChannelUpdateTally()
    private val version = MutableStateFlow(0)
    override val changes: StateFlow<Int> get() = version

    fun record(packageName: String, channelId: String, at: Long) {
        if (tally.record(packageName, channelId, at)) version.value += 1
    }

    override fun counts(now: Long): List<ChannelCount> = tally.counts(now)
}
