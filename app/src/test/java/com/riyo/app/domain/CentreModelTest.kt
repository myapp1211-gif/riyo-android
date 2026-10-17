package com.riyo.app.domain

import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.NotificationCentre
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Riyo Centre data layer (DIO-RC-UX-001, R1): window, seen rule, awareness rule, counts, categories, day groups, search. */
class CentreModelTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private fun n(
        id: Long, pkg: String = "com.a", app: String = "A", who: String = "Asha", text: String = "hello", minsAgo: Long = 5,
        cat: Category = Category.PERSONAL, level: PriorityLevel = PriorityLevel.NORMAL, reaction: ShadeReaction = ShadeReaction.NONE,
        read: Boolean = false, state: AttentionState = AttentionState.OPEN, demo: Boolean = false, instanceEnd: InstanceEnd? = null,
        at: Long = now - minsAgo * 60_000L, pinned: Boolean = false,
    ) = RiyoNotification(id, "k$id", pkg, app, who, text, who, at, cat, 50, level, emptyList(), isRead = read, isPinned = pinned, feedback = 0,
        isDemo = demo, reaction = reaction, state = state, instanceEnd = instanceEnd)

    @Test fun window_excludesDemoAndOlderThanRetention_keepsSeen() {
        val items = listOf(
            n(1), n(2, read = true), n(3, demo = true),
            n(4, at = now - 7 * day + 1_000), n(5, at = now - 7 * day - 1_000), n(6, at = now - 8 * day - 1_000),
        )
        val d = CentreModel.of(items, now, 7)
        assertEquals(listOf(1L, 2L, 4L), d.items.map { it.id }.sorted())
        assertEquals(7, d.retentionDays)
        assertEquals("a seen item stays in the Centre, counted as seen", 2, d.dashboard.unseen)
        assertEquals(3, d.dashboard.total)
        assertEquals("a longer retention widens the window", listOf(1L, 2L, 4L, 5L), CentreModel.of(items, now, 8).items.map { it.id }.sorted())
        assertEquals(listOf(1L, 2L), CentreModel.of(items, now, 1).items.map { it.id }.sorted())
    }

    @Test fun seenRule_perFact() {
        assertFalse(CentreModel.isSeen(n(1)))
        assertTrue("markOpened / markAllSeen write isRead", CentreModel.isSeen(n(2, read = true)))
        assertTrue("reactedToRelay(OPENED)", CentreModel.isSeen(n(3, reaction = ShadeReaction.OPENED)))
        assertTrue("reactedToRelay(DISMISSED) is stored as RELAY_DISMISSED", CentreModel.isSeen(n(4, reaction = ShadeReaction.RELAY_DISMISSED)))
        assertTrue("seen in the app", CentreModel.isSeen(n(5, reaction = ShadeReaction.SEEN_IN_APP)))
        for (r in listOf(ShadeReaction.NONE, ShadeReaction.DISMISSED, ShadeReaction.CLEARED_BY_APP, ShadeReaction.CLEARED_IN_BULK,
            ShadeReaction.CLEARED_BY_RIYO, ShadeReaction.RELAYED_BY_RIYO)) {
            assertFalse("$r is not seen", CentreModel.isSeen(n(6, reaction = r)))
        }
    }

    @Test fun needAwareness_openAndLevel_expiredAndHandledExcluded() {
        assertTrue(CentreModel.needsAwareness(n(1, level = PriorityLevel.IMPORTANT), now))
        assertTrue(CentreModel.needsAwareness(n(2, level = PriorityLevel.CRITICAL), now))
        assertFalse(CentreModel.needsAwareness(n(3, level = PriorityLevel.NORMAL), now))
        assertFalse(CentreModel.needsAwareness(n(4, level = PriorityLevel.LOW), now))
        assertFalse("handled", CentreModel.needsAwareness(n(5, level = PriorityLevel.IMPORTANT, state = AttentionState.HANDLED), now))
        assertFalse("not important", CentreModel.needsAwareness(n(6, level = PriorityLevel.IMPORTANT, state = AttentionState.DISMISSED), now))
        assertFalse("expired (instance ended)", CentreModel.needsAwareness(n(7, level = PriorityLevel.IMPORTANT, instanceEnd = InstanceEnd.SUPERSEDED), now))
        assertFalse("a pin alone is not the stored level", CentreModel.needsAwareness(n(8, level = PriorityLevel.NORMAL, pinned = true), now))
        assertTrue("a seen item can still be open and flagged", CentreModel.needsAwareness(n(9, level = PriorityLevel.IMPORTANT, read = true), now))
    }

    @Test fun counts_perAppAndCategory_matchDashboard() {
        val items = listOf(
            n(1, "com.a", "A", cat = Category.FINANCE, level = PriorityLevel.IMPORTANT, minsAgo = 1),
            n(2, "com.a", "A", cat = Category.FINANCE, read = true, minsAgo = 2),
            n(3, "com.a", "A", cat = Category.WORK, minsAgo = 3),
            n(4, "com.b", "B", cat = Category.FINANCE, minsAgo = 10, level = PriorityLevel.CRITICAL, state = AttentionState.HANDLED),
            n(5, "com.b", "B", cat = Category.SOCIAL, minsAgo = 20),
        )
        val d = CentreModel.of(items, now, 7)
        assertEquals(listOf("com.a", "com.b"), d.apps.map { it.pkg })
        val a = d.apps[0]
        assertEquals(3, a.total); assertEquals(2, a.unseen); assertEquals(1, a.needAwareness)
        assertEquals(listOf(1L, 2L, 3L), a.ids); assertEquals(listOf(1L, 3L), a.unseenIds)
        assertEquals(now - 60_000L, a.latestAt)
        assertEquals(d.dashboard.total, d.apps.sumOf { it.total })
        assertEquals(d.dashboard.unseen, d.apps.sumOf { it.unseen })
        assertEquals(d.dashboard.needAwareness, d.apps.sumOf { it.needAwareness })
        assertEquals(d.dashboard.total, d.categories.sumOf { it.total })
        assertEquals(d.dashboard.unseen, d.categories.sumOf { it.unseen })
        assertEquals(2, d.dashboard.appCount); assertEquals(3, d.dashboard.categoryCount)
        val money = d.categories.first { it.category == Category.FINANCE }
        assertEquals(3, money.total); assertEquals(2, money.unseen)
        val moneyA = money.apps.first { it.pkg == "com.a" }
        assertEquals("counts restricted to the category", 2, moneyA.total); assertEquals(1, moneyA.unseen); assertEquals(listOf(1L, 2L), moneyA.ids)
        assertEquals(money.total, money.apps.sumOf { it.total })
    }

    @Test fun categories_inEntriesOrder_emptyOmitted_overrideRespected() {
        val items = listOf(
            n(1, cat = Category.OTHER), n(2, cat = Category.FINANCE), n(3, cat = Category.CALENDAR), n(4, cat = Category.NEWS),
            // category is the effective (override-aware) one: systemCategory differs, category wins
            RiyoNotification(5, "k5", "com.a", "A", "t", "x", "s", now - 1000, Category.TRAVEL_DELIVERY, 50, PriorityLevel.NORMAL, emptyList(), false, false, 0, false,
                systemCategory = Category.SHOPPING, categorySource = CategorySource.OVERRIDE),
        )
        val d = CentreModel.of(items, now, 7)
        val expected = Category.entries.filter { it in setOf(Category.OTHER, Category.FINANCE, Category.CALENDAR, Category.NEWS, Category.TRAVEL_DELIVERY) }
        assertEquals(expected, d.categories.map { it.category })
        assertTrue(d.categories.none { it.category == Category.SHOPPING })
    }

    @Test fun appsOrderedByLatestNewestFirst_andNotificationsOfFilters() {
        val items = listOf(
            n(1, "com.a", "A", minsAgo = 50, cat = Category.FINANCE), n(2, "com.b", "B", minsAgo = 5),
            n(3, "com.a", "A", minsAgo = 40, read = true, cat = Category.WORK, level = PriorityLevel.IMPORTANT),
            n(4, "com.a", "A", minsAgo = 30, cat = Category.FINANCE, level = PriorityLevel.IMPORTANT),
        )
        val d = CentreModel.of(items, now, 7)
        assertEquals(listOf("com.b", "com.a"), d.apps.map { it.pkg })
        assertEquals(listOf(4L, 3L, 1L), CentreModel.notificationsOf(d, "com.a").map { it.id })
        assertEquals(listOf(4L, 1L), CentreModel.notificationsOf(d, "com.a", Category.FINANCE).map { it.id })
        assertEquals(listOf(4L, 1L), CentreModel.notificationsOf(d, "com.a", filter = CentreFilter.UNSEEN).map { it.id })
        assertEquals(listOf(4L, 3L), CentreModel.notificationsOf(d, "com.a", filter = CentreFilter.NEED_AWARENESS, now = now).map { it.id })
        assertTrue(CentreModel.notificationsOf(d, "com.zzz").isEmpty())
    }

    @Test fun dayGroups_todayYesterdayDate() {
        val zone = ZoneId.of("Asia/Kolkata")
        fun at(m: Int, d: Int, h: Int) = ZonedDateTime.of(2026, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()
        val t = at(10, 17, 15)
        val items = listOf(n(1, at = at(10, 17, 14)), n(2, at = at(10, 17, 0)), n(3, at = at(10, 16, 23)), n(4, at = at(10, 15, 9)), n(5, at = at(9, 3, 9)))
        val g = CentreModel.dayGroups(items, t, zone)
        assertEquals(listOf("Today", "Yesterday", "15 Oct", "3 Sep"), g.map { it.label })
        assertEquals(listOf(listOf(1L, 2L), listOf(3L), listOf(4L), listOf(5L)), g.map { gr -> gr.items.map { it.id } })
        assertTrue(CentreModel.dayGroups(emptyList(), t, zone).isEmpty())
    }

    @Test fun dayGroups_dstDay() {
        // US spring-forward on 8 Mar 2026 (a 23-hour day): headings follow calendar dates, not 24-hour arithmetic.
        val zone = ZoneId.of("America/New_York")
        fun at(m: Int, d: Int, h: Int, min: Int = 0) = ZonedDateTime.of(2026, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()
        val t = at(3, 9, 0, 30)
        val items = listOf(n(1, at = at(3, 9, 0, 10)), n(2, at = at(3, 8, 23, 59)), n(3, at = at(3, 8, 0, 0)), n(4, at = at(3, 7, 23, 59)))
        val g = CentreModel.dayGroups(items, t, zone)
        assertEquals(listOf("Today", "Yesterday", "7 Mar"), g.map { it.label })
        assertEquals(listOf(2L, 3L), g[1].items.map { it.id })
        // fall-back on 1 Nov 2026 (a 25-hour day)
        val t2 = at(11, 2, 0, 30)
        val items2 = listOf(n(5, at = at(11, 1, 0, 0)), n(6, at = at(11, 1, 23, 59)), n(7, at = at(10, 31, 23, 59)))
        val g2 = CentreModel.dayGroups(items2, t2, zone)
        assertEquals(listOf("Yesterday", "31 Oct"), g2.map { it.label })
        assertEquals(listOf(6L, 5L), g2[0].items.map { it.id })
    }

    @Test fun search_reusesHistoryMatching_newestFirst_capped_windowed() {
        val items = listOf(
            n(1, "com.whatsapp", "WhatsApp", "Asha", "Dinner at 8?", 5), n(2, "in.swiggy", "Swiggy", "Swiggy", "Your order is on the way", 60),
            n(3, "com.whatsapp", "WhatsApp", "Ravi", "Lunch?", 3), n(4, "com.whatsapp", "WhatsApp", "Old", "old lunch", 60 * 24 * 9),
        )
        val d = CentreModel.of(items, now, 7)
        assertEquals(listOf(1L), CentreModel.search(d, "asha", now).map { it.id })
        assertEquals(listOf(2L), CentreModel.search(d, "ORDER", now).map { it.id })
        assertEquals(listOf(3L, 1L), CentreModel.search(d, "whatsapp", now).map { it.id })
        assertTrue("outside the window", CentreModel.search(d, "old lunch", now).isEmpty())
        assertTrue(CentreModel.search(d, "  ", now).isEmpty())
        val many = (1L..150L).map { n(it, text = "needle $it", minsAgo = it) }
        val r = CentreModel.search(CentreModel.of(many, now, 7), "needle", now)
        assertEquals(NotificationCentre.RESULTS_MAX, r.size); assertEquals(1L, r.first().id)
        assertEquals(History.select(d.items, HistoryFilter.ALL, "whatsapp", now).map { it.id }, CentreModel.search(d, "whatsapp", now).map { it.id })
    }

    @Test fun deterministic_andInputOrderIndependent() {
        val items = (1L..30L).map { n(it, "com.p${it % 4}", "P${it % 4}", minsAgo = it % 7, cat = Category.entries[(it % 10).toInt()], read = it % 3L == 0L) }
        val a = CentreModel.of(items, now, 7)
        assertEquals(a, CentreModel.of(items, now, 7))
        assertEquals(a, CentreModel.of(items.reversed(), now, 7))
        assertEquals(a, CentreModel.of(items.shuffled(java.util.Random(7)), now, 7))
    }
}
