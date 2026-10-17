package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.engine.CentreModel
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.ui.dio.centre.CentreActions
import com.riyo.app.ui.dio.centre.CentreClearScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** Riyo Centre Clear (DIO-RC-UX-001, R1) against the real repository and Room: marks seen, deletes nothing, teaches nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CentreClearTest {
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var actions: CentreActions
    private val refreshed = mutableListOf<Set<String>>()
    private val wa = "com.whatsapp"
    private val tg = "org.telegram.messenger"
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = 0L) },
            processor = NotificationProcessor(extractor = RuleBasedEventExtractor(ZoneId.of("Asia/Kolkata"))),
            relayRefresh = { refreshed += it })
        actions = CentreActions(repo)
    }
    @After fun tearDown() = db.close()

    private suspend fun msg(pkg: String, app: String, key: String, who: String, text: String, ago: Long = 60_000L) = repo.ingest(
        RawNotification(key, pkg, app, who, text, sender = who, androidCategory = "msg", postedAt = now - ago, messageAt = now - ago))!!.id

    private suspend fun data(): CentreData = CentreModel.of(repo.observeAll().first(), now, 7)
    private suspend fun seen(id: Long) = CentreModel.isSeen(repo.get(id)!!)
    private suspend fun behaviour() = db.behavior().getAll().map { "${it.packageName}|${it.sender}|${it.posted},${it.opened},${it.dismissed},${it.useful},${it.notUseful},${it.handled}" }.sorted().toString()

    private suspend fun fixture(): List<Long> = listOf(
        msg(wa, "WhatsApp", "w1", "Asha", "Dinner at 8?", 5 * 60_000L), msg(wa, "WhatsApp", "w2", "Ravi", "Call me when free", 4 * 60_000L),
        msg(tg, "Telegram", "t1", "Kim", "See you there", 3 * 60_000L), msg(tg, "Telegram", "t2", "Lee", "Running late", 2 * 60_000L),
    )

    @Test fun clearOne_marksOnlyThatSeen_staysInCentre_nothingDeleted() = runBlocking {
        val ids = fixture()
        val before = behaviour()
        actions.clear(CentreClearScope.One(ids[0]), data(), now)
        assertEquals(listOf(true, false, false, false), ids.map { seen(it) })
        val d = data()
        assertEquals("a seen item stays in the Centre", 4, d.dashboard.total)
        assertEquals(3, d.dashboard.unseen)
        assertEquals(4, History.select(repo.observeAll().first(), HistoryFilter.ALL, "", now).size)
        assertEquals("teaches nothing", before, behaviour())
    }

    @Test fun clearApp_marksThatAppOnly() = runBlocking {
        val ids = fixture()
        val before = behaviour()
        actions.clear(CentreClearScope.App(wa), data(), now)
        assertEquals(listOf(true, true, false, false), ids.map { seen(it) })
        assertEquals(4, data().items.size)
        assertEquals(2, data().apps.first { it.pkg == tg }.unseen)
        assertEquals(0, data().apps.first { it.pkg == wa }.unseen)
        assertEquals(before, behaviour())
    }

    @Test fun clearAll_marksEverything_deletesNothing_historyFindsAll() = runBlocking {
        val ids = fixture()
        val before = behaviour()
        actions.clear(CentreClearScope.All, data(), now)
        assertTrue(ids.all { seen(it) })
        assertEquals(0, data().dashboard.unseen)
        assertEquals(4, data().dashboard.total)
        assertEquals(4, db.notifications().getSince(0).size)
        assertEquals(listOf(ids[2]), History.select(repo.observeAll().first(), HistoryFilter.ALL, "Kim", now).map { it.id })
        assertEquals(before, behaviour())
    }

    @Test fun clearCategory_andAppWithCategory_onlyThatCategory() = runBlocking {
        val ids = fixture()
        val d = data()
        val cats = ids.map { id -> d.items.first { it.id == id }.category }
        val target = cats[0]
        actions.clear(CentreClearScope.CategoryScope(target), d, now)
        assertEquals(cats.map { it == target }, ids.map { seen(it) })
        // App + category on a fresh fixture: nothing outside (app, category) changes
        val ids2 = listOf(msg(wa, "WhatsApp", "w9", "Zed", "Another one", 60_000L))
        actions.clear(CentreClearScope.App(wa, Category.entries.first { it != cats[0] && it != Category.PERSONAL }), data(), now)
        assertFalse("wrong category: untouched", seen(ids2[0]))
        actions.clear(CentreClearScope.App(wa, data().items.first { it.id == ids2[0] }.category), data(), now)
        assertTrue(seen(ids2[0]))
    }

    @Test fun clearIds_marksExactlyThoseSeen_viaTheSameCalls_nothingElse() = runBlocking {
        val ids = fixture()
        repo.markRelayed("w1"); repo.markRelayed("t1")
        val before = behaviour()
        actions.clear(CentreClearScope.Ids(listOf(ids[0], ids[2])), data(), now)
        assertEquals(listOf(true, false, true, false), ids.map { seen(it) })
        assertEquals("relay-held rows retire like any Clear", ShadeReaction.RELAY_DISMISSED, repo.get(ids[0])!!.reaction)
        assertEquals(4, data().dashboard.total)
        assertEquals(4, db.notifications().getSince(0).size)
        assertEquals("teaches nothing", before, behaviour())
        assertEquals("already seen ids are not targets", emptyList<Long>(), actions.targets(CentreClearScope.Ids(listOf(ids[0])), data()).map { it.id })
        assertEquals("unknown ids are ignored", emptyList<Long>(), actions.targets(CentreClearScope.Ids(listOf(99_999L)), data()).map { it.id })
    }

    @Test fun targets_appCategoryAndCategoryScope_arePureAndExact() = runBlocking {
        val ids = fixture()
        val d = data()
        val cat = d.items.first { it.id == ids[0] }.category
        val expectApp = d.items.filter { it.packageName == wa && it.category == cat }.map { it.id }.toSet()
        assertEquals(expectApp, actions.targets(CentreClearScope.App(wa, cat), d).map { it.id }.toSet())
        assertTrue(actions.targets(CentreClearScope.App(wa, Category.entries.first { it != cat }), d).isEmpty())
        assertEquals(d.items.filter { it.category == cat }.map { it.id }.toSet(), actions.targets(CentreClearScope.CategoryScope(cat), d).map { it.id }.toSet())
        actions.clear(CentreClearScope.All, d, now)
        assertTrue("already seen: nothing to do", actions.targets(CentreClearScope.All, data()).isEmpty())
    }

    @Test fun relayHeldRows_retire_neverRePosted_andRiyosCopyRefreshes() = runBlocking {
        val ids = fixture()
        repo.markRelayed("w1"); repo.markRelayed("w2"); repo.markRelayed("t1")
        assertEquals(setOf(ids[0], ids[1]), repo.relayWaiting(wa).map { it.id }.toSet())
        refreshed.clear()
        val before = behaviour()
        actions.clear(CentreClearScope.App(wa), data(), now)
        assertTrue("Riyo's own copy for WhatsApp retired", repo.relayWaiting(wa).isEmpty())
        assertTrue(db.notifications().relayPosted(wa).isEmpty())
        assertEquals("relay copy refreshed for that app", true, refreshed.any { wa in it })
        assertEquals(ShadeReaction.RELAY_DISMISSED, repo.get(ids[0])!!.reaction)
        assertEquals(ShadeReaction.RELAY_DISMISSED, repo.get(ids[1])!!.reaction)
        assertTrue(repo.get(ids[0])!!.isRead)
        assertEquals("another app's relay copy untouched", listOf(ids[2]), repo.relayWaiting(tg).map { it.id })
        assertTrue("never re-posted: nothing pending for the cleared rows", repo.relayPending(repo.get(ids[0])!!, now).isEmpty())
        assertEquals("teaches nothing (RELAY_DISMISSED / markAllSeen)", before, behaviour())
        // one more clear changes nothing, nothing double-counted
        actions.clear(CentreClearScope.All, data(), now)
        assertTrue(repo.relayWaiting(tg).isEmpty())
        assertEquals(before, behaviour())
        assertEquals(4, data().dashboard.total)
    }

    @Test fun opened_marksSeen_retiresRelayCopy_noLearning() = runBlocking {
        val ids = fixture()
        repo.markRelayed("w1")
        val before = behaviour()
        actions.opened(repo.get(ids[0])!!, now)
        assertTrue(seen(ids[0]))
        assertTrue(repo.relayWaiting(wa).isEmpty())
        assertFalse(seen(ids[1]))
        assertEquals(before, behaviour())
        actions.opened(repo.get(ids[0])!!, now)          // idempotent
        assertEquals(4, data().dashboard.total)
    }
}
