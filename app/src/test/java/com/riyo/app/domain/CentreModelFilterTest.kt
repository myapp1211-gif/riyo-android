package com.riyo.app.domain

import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The filtered Centre view (appsFor / categoriesFor / itemsFor): a tile's counts are the filtered ones and match its page. */
class CentreModelFilterTest {
    private val now = 1_760_000_000_000L

    private fun n(id: Long, pkg: String, app: String, cat: Category, level: PriorityLevel, read: Boolean) = RiyoNotification(
        id = id, key = "k$id", packageName = pkg, appName = app, title = "t$id", text = "x$id", sender = null, postedAt = now - id * 60_000, category = cat,
        score = 0, level = level, reasons = emptyList(), isRead = read, isPinned = false, feedback = 0, isDemo = false,
    )

    private val data = CentreModel.of(
        listOf(
            n(1, "wa", "WhatsApp", Category.PERSONAL, PriorityLevel.IMPORTANT, false),
            n(2, "wa", "WhatsApp", Category.PERSONAL, PriorityLevel.NORMAL, false),
            n(3, "wa", "WhatsApp", Category.PERSONAL, PriorityLevel.IMPORTANT, true),
            n(4, "wa", "WhatsApp", Category.WORK, PriorityLevel.NORMAL, true),
            n(5, "bank", "Bank", Category.FINANCE, PriorityLevel.NORMAL, false),
            n(6, "shop", "Shop", Category.SHOPPING, PriorityLevel.NORMAL, true),
        ),
        now, 7,
    )

    @Test fun allIsTheUnfilteredModel() {
        assertEquals(data.apps, CentreModel.appsFor(data, CentreFilter.ALL, now))
        assertEquals(data.categories, CentreModel.categoriesFor(data, CentreFilter.ALL, now))
    }

    @Test fun needAwarenessKeepsOnlyAppsWithThoseItemsAndCountsOnlyThem() {
        val apps = CentreModel.appsFor(data, CentreFilter.NEED_AWARENESS, now)
        assertEquals(listOf("wa"), apps.map { it.pkg })
        val wa = apps.single()
        assertEquals(2, wa.total)
        assertEquals(1, wa.unseen)
        assertEquals(listOf(1L, 3L), wa.ids)
        assertEquals(listOf(1L), wa.unseenIds)
        // the tile equals its page
        assertEquals(wa.ids, CentreModel.notificationsOf(data, "wa", null, CentreFilter.NEED_AWARENESS, now).map { it.id })
    }

    @Test fun unseenKeepsOnlyUnseenItems() {
        val apps = CentreModel.appsFor(data, CentreFilter.UNSEEN, now)
        assertEquals(setOf("wa", "bank"), apps.map { it.pkg }.toSet())
        apps.forEach { a ->
            assertEquals(a.total, a.unseen)
            assertEquals(a.ids, CentreModel.notificationsOf(data, a.pkg, null, CentreFilter.UNSEEN, now).map { it.id })
        }
        assertEquals(2, apps.first { it.pkg == "wa" }.total)
    }

    @Test fun categoriesFollowTheFilterToo() {
        val cats = CentreModel.categoriesFor(data, CentreFilter.NEED_AWARENESS, now)
        assertEquals(listOf(Category.PERSONAL), cats.map { it.category })
        assertEquals(2, cats.single().total)
        assertEquals(1, cats.single().unseen)
        assertEquals(listOf("wa"), cats.single().apps.map { it.pkg })
        assertTrue(CentreModel.itemsFor(data, CentreFilter.UNSEEN, now).none { CentreModel.isSeen(it) })
    }
}
