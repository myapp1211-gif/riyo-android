package com.riyo.app.domain

import com.riyo.app.domain.engine.NotificationCentre
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Notification Centre (C*): what Riyo moved out of the shade is always reachable; search finds anything kept. */
class NotificationCentreTest {
    private val now = 1_800_000_000_000L
    private fun n(id: Long, pkg: String, app: String, who: String, text: String, minsAgo: Long, reaction: ShadeReaction = ShadeReaction.NONE,
                  read: Boolean = false, state: AttentionState = AttentionState.OPEN, demo: Boolean = false) =
        RiyoNotification(id, "k$id", pkg, app, who, text, who, now - minsAgo * 60_000L, Category.PERSONAL, 50, PriorityLevel.NORMAL, emptyList(),
            isRead = read, isPinned = false, feedback = 0, isDemo = demo, reaction = reaction, state = state)

    @Test fun c1_everythingRelayedAndUnseen_byApp_newestFirst() {
        val items = listOf(
            n(1, "com.whatsapp.w4b", "WhatsApp Business", "Asha", "Dinner at 8?", 5, ShadeReaction.RELAYED_BY_RIYO),
            n(2, "com.whatsapp.w4b", "WhatsApp Business", "Ravi", "Call me", 2, ShadeReaction.RELAYED_BY_RIYO),
            n(3, "com.truecaller", "Truecaller", "Bank", "Your statement", 30, ShadeReaction.RELAYED_BY_RIYO),
            n(4, "com.whatsapp.w4b", "WhatsApp Business", "Mom", "Seen already", 1, ShadeReaction.SEEN_IN_APP),     // seen in the app
            n(5, "com.whatsapp.w4b", "WhatsApp Business", "Sam", "Opened in Riyo", 1, ShadeReaction.RELAYED_BY_RIYO, read = true),
            n(6, "com.whatsapp.w4b", "WhatsApp Business", "Lee", "Handled", 1, ShadeReaction.RELAYED_BY_RIYO, state = AttentionState.HANDLED),
            n(7, "org.telegram", "Telegram", "Kim", "Still on the phone", 1),                                          // never relayed
            n(8, "com.whatsapp.w4b", "WhatsApp Business", "Demo", "Sample", 1, ShadeReaction.RELAYED_BY_RIYO, demo = true),
        )
        val v = NotificationCentre.of(items, now)
        assertEquals(listOf("com.whatsapp.w4b", "com.truecaller"), v.inRiyo.map { it.pkg })
        assertEquals(listOf(2L, 1L), v.inRiyo[0].items.map { it.id })
        assertEquals(3, v.inRiyoCount)
        assertEquals("today lists everything that arrived, newest first", 8, v.today.size)
    }

    @Test fun c2_searchFindsPeopleAppsAndWords_acrossEverythingKept() {
        val items = listOf(n(1, "com.whatsapp", "WhatsApp", "Asha", "Dinner at 8?", 5), n(2, "in.swiggy.android", "Swiggy", "Swiggy", "Your order is on the way", 60 * 50),
            n(3, "com.whatsapp", "WhatsApp", "Ravi", "Lunch?", 3))
        assertEquals(listOf(1L), NotificationCentre.search(items, "asha", now).map { it.id })
        assertEquals(listOf(2L), NotificationCentre.search(items, "order", now).map { it.id })
        assertEquals(listOf(3L, 1L), NotificationCentre.search(items, "whatsapp", now).map { it.id })
        assertTrue(NotificationCentre.search(items, "   ", now).isEmpty())
    }

    // F1: the count is everything stored in the last 24 hours, taken before the 60-item display cap.
    @Test fun c3_moreThanTheCap_listsTheNewest60_andCountsThemAll() {
        val items = (1L..75L).map { n(it, "app.$it", "App", "Who", "Text", minsAgo = it) }
        val v = NotificationCentre.of(items, now)
        assertEquals(NotificationCentre.TODAY_MAX, v.today.size)
        assertEquals(75, v.todayTotal)
        assertTrue(v.todayCapped)
        assertEquals("the newest are the ones listed", (1L..60L).toList(), v.today.map { it.id })
    }

    @Test fun c4_underTheCap_countAndListAgree() {
        val items = (1L..10L).map { n(it, "app.$it", "App", "Who", "Text", minsAgo = it) }
        val v = NotificationCentre.of(items, now)
        assertEquals(10, v.today.size)
        assertEquals(10, v.todayTotal)
        assertFalse(v.todayCapped)
        val exactly = NotificationCentre.of((1L..60L).map { n(it, "app.$it", "App", "Who", "Text", minsAgo = it) }, now)
        assertEquals(60, exactly.todayTotal)
        assertFalse("exactly the cap is not capped", exactly.todayCapped)
    }

    @Test fun c5_olderThan24Hours_isNeitherListedNorCounted() {
        val recent = (1L..65L).map { n(it, "app.$it", "App", "Who", "Text", minsAgo = it) }
        val old = (100L..120L).map { n(it, "app.$it", "App", "Who", "Text", minsAgo = 25 * 60 + it) }
        val v = NotificationCentre.of(recent + old, now)
        assertEquals(65, v.todayTotal)
        assertTrue(v.today.none { it.id >= 100L })
    }
}
