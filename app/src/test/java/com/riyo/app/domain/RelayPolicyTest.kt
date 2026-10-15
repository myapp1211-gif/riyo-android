package com.riyo.app.domain

import com.riyo.app.domain.engine.RelayBundle
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract v4, Decision 1: relay is per-app delegated delivery. Synthetic notifications only. */
class RelayPolicyTest {
    private val now = 1_800_000_000_000L
    private val wa = "com.whatsapp"

    private fun n(
        title: String = "Asha", text: String = "Are we still on for dinner?", sender: String? = "Asha",
        level: PriorityLevel = PriorityLevel.NORMAL, group: Boolean = false, pkg: String = wa, at: Long = now - 30_000L,
        demo: Boolean = false, pinned: Boolean = false, reaction: ShadeReaction = ShadeReaction.NONE, id: Long = 1, codes: Set<Reason> = emptySet(),
    ) = RiyoNotification(id, "k$id", pkg, "WhatsApp", title, text, sender, at, Category.PERSONAL, 50, level, emptyList(),
        isRead = false, isPinned = pinned, feedback = 0, isDemo = demo, reaction = reaction, isGroupConversation = group, reasonCodes = codes)

    private fun ctx(
        off: Set<String> = emptySet(), missed: Boolean = false, canNotify: Boolean = true, cat: String? = "msg", ongoing: Boolean = false,
        shares: Boolean = false, now0: Boolean = false, already: Boolean = false, alerts: Int = 0, lastForChat: Long? = null,
    ) = RelayContext(off, missed, canNotify, AttentionMode.NORMAL, emptyList(), cat, ongoing, shares, now0, already, alerts, lastForChat, now)

    private fun kind(n: RiyoNotification, c: RelayContext = ctx()) = RelayPolicy.decide(n, c).kind

    /** A14 (DRAFT): relay is per app and ON by default; an app the user turned off stays on the phone. */
    @Test fun relayIsPerApp_onByDefault() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(off = setOf(wa))))
        assertEquals(RelayKind.BUNDLE, kind(n(pkg = "org.telegram.messenger")))
        assertEquals(RelayKind.BUNDLE, kind(n()))
    }

    @Test fun callsProtectedAndSamples_alwaysStay() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Incoming voice call"), ctx(cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(ongoing = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Missed voice call"), ctx(cat = "missed_call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "WhatsApp", sender = null, text = "Your WhatsApp code is 482-913. Don't share it.")))
        assertEquals("A14: pinned is relayed", RelayKind.BUNDLE, kind(n(pinned = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(shares = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(demo = true)))
    }

    @Test fun neverRemovesWhatItCantPresent() = assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(canNotify = false)))

    /** A14: kept-quiet items and promotions are relayed too, as quiet lines, never alerting. */
    @Test fun keptQuietAndPromotions_areBundled() {
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.NOISE)))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.LOW, sender = null, title = "Sale")))
        assertEquals(RelayKind.BUNDLE, kind(n(codes = setOf(Reason.PROMOTIONAL))))
    }

    /** A14: important (NOW) items are pushed; a safety-floor item not in Now bundles until open question 2 is decided. */
    @Test fun alertOnlyForNow() {
        assertEquals("important but not in Now: bundled", RelayKind.BUNDLE, kind(n(level = PriorityLevel.IMPORTANT)))
        assertEquals(RelayKind.ALERT, kind(n(level = PriorityLevel.IMPORTANT), ctx(now0 = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(codes = setOf(Reason.SAFETY_FLOOR)), ctx(now0 = false)))
    }

    @Test fun limits_oneAlertPerChatPer5Min_12PerHour_oldNeverPings() {
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(now0 = true, lastForChat = now - 60_000L)))
        assertEquals(RelayKind.ALERT, kind(n(), ctx(now0 = true, lastForChat = now - 6 * 60_000L)))
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(now0 = true, alerts = RelayPolicy.ALERTS_PER_HOUR)))
        assertEquals(RelayKind.BUNDLE, kind(n(at = now - 20 * 60_000L), ctx(now0 = true)))
    }

    /** Regression 17: a relay is never re-posted for the same instance. */
    @Test fun sameInstance_isNeverPresentedTwice() {
        assertEquals(RelayKind.ALREADY_RELAYED, kind(n(), ctx(already = true, now0 = true)))
        assertEquals(RelayKind.ALREADY_RELAYED, kind(n(reaction = ShadeReaction.RELAYED_BY_RIYO)))
    }

    @Test fun bundleShowsWhoAndHowMany_neverTheMessage() {
        val msgs = (1..3).map { n(id = it.toLong(), title = "Family", group = true, sender = "P$it", text = "secret text $it", at = now - it * 1000L) } +
            listOf(n(id = 9, sender = "+91 90000 12345", title = "+91 90000 12345", text = "pay 4500 now"))
        val v = RelayBundle.of(wa, msgs)!!
        val shown = (listOf(v.title, v.text, v.publicText) + v.lines).joinToString(" | ")
        assertFalse(shown, shown.contains("secret text")); assertFalse(shown.contains("4500")); assertFalse("numbers masked", shown.contains("90000 12345"))
        assertEquals("4 messages waiting in Riyo", v.publicText)
        assertNull(RelayBundle.of("org.other", msgs))
        assertTrue(v.lines.any { it.startsWith("Family") })
    }
}
