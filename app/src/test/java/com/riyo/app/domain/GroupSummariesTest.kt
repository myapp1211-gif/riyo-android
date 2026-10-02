package com.riyo.app.domain

import com.riyo.app.domain.engine.GroupSummaries
import com.riyo.app.domain.engine.GroupSummaries.Shade
import org.junit.Assert.assertEquals
import org.junit.Test

/** The reported case: Riyo cleared the WhatsApp Business chat, its "new messages" summary stayed on screen. */
class GroupSummariesTest {
    private val wa = "com.whatsapp.w4b"
    private val summary = Shade("0|$wa|1|null|10367", wa, "0|$wa|g:group_key_messages", isSummary = true)
    private fun chat(n: Int) = Shade("0|$wa|$n|jid$n|10367", wa, "0|$wa|g:group_key_messages", isSummary = false)

    @Test fun theSummaryGoesWithItsLastMessage() {
        assertEquals("one chat cleared, another still there: summary stays",
            emptyList<String>(), GroupSummaries.orphans(listOf(summary, chat(2), chat(3)), setOf(chat(2).key), setOf(wa)))
        assertEquals("last chat cleared: summary goes", listOf(summary.key),
            GroupSummaries.orphans(listOf(summary, chat(2), chat(3)), setOf(chat(2).key, chat(3).key), setOf(wa)))
        assertEquals("children already gone (the reported phone state)", listOf(summary.key), GroupSummaries.orphans(listOf(summary), emptySet(), setOf(wa)))
    }

    @Test fun otherAppsAndOtherGroupsAreNeverTouched() {
        val other = Shade("0|com.instagram.android|1|null|1", "com.instagram.android", "g", isSummary = true)
        assertEquals(emptyList<String>(), GroupSummaries.orphans(listOf(other), emptySet(), setOf(wa)))
        val callGroup = Shade("0|$wa|9|call|10367", wa, "0|$wa|g:calls", isSummary = false)
        val callSummary = Shade("0|$wa|8|null|10367", wa, "0|$wa|g:calls", isSummary = true)
        assertEquals("a summary still holding a call stays", listOf(summary.key),
            GroupSummaries.orphans(listOf(summary, callSummary, callGroup), emptySet(), setOf(wa)))
        assertEquals(wa, GroupSummaries.pkgOf(summary.key))
    }
}
