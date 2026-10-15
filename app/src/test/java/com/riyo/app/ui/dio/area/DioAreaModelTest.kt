package com.riyo.app.ui.dio.area

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.engine.EventStatus
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO prototype, areas stream: an area's read-model maps REAL stored rows (no invented items), says absence plainly
 * and only with coverage, never shows "need attention" (N-21 / AM-9) or banned words, and never shows message text.
 */
class DioAreaModelTest {
    private val now = Fixtures.now
    private fun src(all: List<RiyoNotification>, catalog: SpaceCatalog = SpaceCatalog.EMPTY) =
        DioSource(all, catalog, now, emptyList(), RiyoSettings(), emptyMap(), Fixtures.zone)

    // Freeze §18 + M6 stems, WR absence words, Home-only vocabulary; "kept/held quietly" (WR W-05/W-06) is the one allowed quiet.
    private val banned = Regex("""(?i)(\bquiet\b(?!ly)|\bcalm|\bbusy|\bbusier|\bpeace|\bactivity\b|needs? you|waiting on you|nothing happened|\barrived\b|awareness|escalat|\bscore|\bstreak|need attention|needs attention|\bneeded\b|\bbecause\b|went quiet|\bAI\b)""")
    private fun clean(s: String?) { if (s != null) assertFalse(s, banned.containsMatchIn(s)) }

    private val secret = "SECRET-BODY-42"

    @Test fun keptCountsStatsAppsAndHeldComeFromStoredRows() {
        val a = Fixtures.note(space = Category.WORK, minutesAgo = 30, app = "Slack", pkg = "com.slack", title = "Team", sender = "Asha", text = secret)
        val b = Fixtures.note(space = Category.WORK, minutesAgo = 90, app = "Slack", pkg = "com.slack", title = "Team", sender = "Ravi", text = secret)
        val held = Fixtures.note(space = Category.WORK, minutesAgo = 120, app = "Jira", pkg = "com.jira", level = PriorityLevel.NOISE, text = secret)
        val old = Fixtures.note(space = Category.WORK, minutesAgo = 3 * 24 * 60, app = "Jira", pkg = "com.jira", text = secret)
        val other = Fixtures.note(space = Category.SHOPPING, minutesAgo = 5, text = secret)
        val p = DioAreaModel.of(src(listOf(a, b, held, old, other)), Category.WORK.name, SpioPeriod.TODAY)

        assertTrue(p.loaded); assertTrue(p.exists)
        assertEquals("Work", p.label)
        assertEquals(Category.WORK.description, p.description)
        assertEquals(3, p.kept)
        assertEquals(4, p.keptWeek)
        assertEquals(1, p.heldQuietly)
        assertEquals(listOf("com.slack" to 2, "com.jira" to 1), p.apps.map { it.packageName to it.kept })
        assertEquals(24, p.rhythm.size)
        assertEquals(3, p.rhythm.sum())
        assertEquals(7, DioAreaModel.of(src(listOf(a, b, held, old)), Category.WORK.name, SpioPeriod.WEEK).rhythm.size)
        assertEquals(4, DioAreaModel.of(src(listOf(a, b, held, old)), Category.WORK.name, SpioPeriod.WEEK).rhythm.sum())

        // Never message text anywhere in the page.
        val strings = p.conversations.flatMap { listOf(it.title, it.body) } + p.changes.flatMap { listOf(it.title, it.what) } + p.stats + p.apps.map { it.appName }
        strings.forEach { assertFalse(it, it.contains(secret)) }
    }

    @Test fun conversationsOpenTheExistingThreadScreen() {
        val a = Fixtures.note(space = Category.PERSONAL, minutesAgo = 10, app = "WhatsApp", pkg = "com.whatsapp", title = "Mum", sender = "Mum", text = secret)
        val b = Fixtures.note(space = Category.PERSONAL, minutesAgo = 20, app = "WhatsApp", pkg = "com.whatsapp", title = "Mum", sender = "Mum", text = secret)
        val p = DioAreaModel.of(src(listOf(a, b)), Category.PERSONAL.name, SpioPeriod.TODAY)
        run {
            val r = p.conversations.single()
            assertEquals(DioAreaOpen.THREAD, r.open)
            assertTrue(r.ref, r.ref.startsWith("p:") || r.ref.startsWith("g:"))
            assertFalse(r.body.contains(secret)); assertFalse(r.title.contains(secret))
        }
        val k = DioAreaModel.kept(src(listOf(a, b)), Category.PERSONAL.name, SpioPeriod.TODAY)
        assertEquals(2, k.kept)
        (k.conversations + k.events + k.fromApps).forEach { assertFalse(it.body.contains(secret)); assertFalse(it.title.contains(secret)) }
    }

    @Test fun eventStageChangesAndInstanceEndsAreRecordedChanges() {
        val shipped = Fixtures.note(space = Category.SHOPPING, minutesAgo = 300, app = "Shop", pkg = "com.shop",
            title = "Order update", text = "Your order #AB1234567 has been shipped")
        val out = Fixtures.note(space = Category.SHOPPING, minutesAgo = 60, app = "Shop", pkg = "com.shop",
            title = "Order update", text = "Your order #AB1234567 is out for delivery")
        val replaced = Fixtures.note(space = Category.SHOPPING, minutesAgo = 100, app = "Bank", pkg = "com.bank").copy(instanceEnd = InstanceEnd.SUPERSEDED)
        val s = src(listOf(shipped, out, replaced))
        val p = DioAreaModel.of(s, Category.SHOPPING.name, SpioPeriod.TODAY)
        val stage = p.changes.single { it.open == DioAreaOpen.ITEM }
        run {
            assertEquals("Shipped → Out for delivery", stage.what)
            assertTrue(stage.ref.startsWith("event:"))
            // The item view tells the event's story from its stored updates, oldest first.
            val item = DioAreaModel.item(s, Category.SHOPPING.name, stage.ref)
            assertTrue(item.found)
            assertEquals(DioAreaItem.Kind.EVENT, item.kind)
            assertEquals(listOf(shipped.id, out.id), item.entries.map { it.id })
            assertEquals(listOf("Shipped", "Out for delivery"), item.entries.map { it.label })
            clean(item.status); clean(item.subtitle)
        }
        val end = p.changes.single { it.open == DioAreaOpen.NOTIFICATION }
        assertEquals(InstanceEnd.SUPERSEDED.label, end.what)
        assertEquals(replaced.id.toString(), end.ref)
        // Outside the period: no change claimed.
        val old = Fixtures.note(space = Category.SHOPPING, minutesAgo = 3 * 24 * 60).copy(instanceEnd = InstanceEnd.EVENT_SETTLED)
        assertTrue(DioAreaModel.of(src(listOf(old)), Category.SHOPPING.name, SpioPeriod.TODAY).changes.isEmpty())
        assertEquals(1, DioAreaModel.of(src(listOf(old)), Category.SHOPPING.name, SpioPeriod.WEEK).changes.size)
    }

    @Test fun emptyAreaSaysSoPlainlyAndNeverQuiet() {
        val p = DioAreaModel.of(src(emptyList()), Category.NEWS.name, SpioPeriod.TODAY)
        assertTrue(p.exists)
        assertEquals(0, p.kept)
        assertTrue(p.apps.isEmpty() && p.changes.isEmpty() && p.conversations.isEmpty() && p.live.isEmpty() && p.comingUp.isEmpty())
        assertEquals("Riyo kept no notifications in News today.", DioAreaWords.state("News", 0, SpioPeriod.TODAY, observing = true))
        val blind = DioAreaWords.state("News", 0, SpioPeriod.TODAY, observing = false)
        assertTrue(blind, blind.contains("can't fully see"))
        assertNull(DioAreaWords.held(0, 0, SpioPeriod.TODAY))
        assertNull(DioAreaWords.rhythm(p.rhythm, SpioPeriod.TODAY, null, p.days))
        clean(blind)
    }

    @Test fun removedCustomAreaIsNotPretendedAndUnknownItemIsNotFound() {
        val gone = DioAreaModel.of(src(emptyList()), "custom:gone", SpioPeriod.TODAY)
        assertFalse(gone.exists)
        val mine = CustomSpace(id = "custom:a", name = "Club")
        val n = Fixtures.note(space = Category.SOCIAL, minutesAgo = 5).copy(customSpaceId = "custom:a")
        val p = DioAreaModel.of(src(listOf(n), SpaceCatalog(listOf(mine))), "custom:a", SpioPeriod.TODAY)
        assertTrue(p.exists); assertEquals("Club", p.label); assertEquals(DioAreaModel.CUSTOM_DESCRIPTION, p.description); assertEquals(1, p.kept)
        assertFalse(DioAreaModel.item(src(emptyList()), Category.WORK.name, "event:nope").found)
        assertFalse(DioAreaModel.item(src(emptyList()), Category.WORK.name, "app:com.none").found)
        val app = DioAreaModel.item(src(listOf(n), SpaceCatalog(listOf(mine))), "custom:a", DioAreaModel.appKey(n.packageName))
        assertTrue(app.found); assertEquals(listOf(n.id), app.entries.map { it.id })
        app.entries.forEach { assertFalse(it.label.contains("Text")) }
    }

    @Test fun everyGeneratedLineIsRiyosRecordWithoutBannedWords() {
        SpioPeriod.entries.forEach { p ->
            listOf(0, 1, 7).forEach { k ->
                listOf(true, false).forEach { o -> clean(DioAreaWords.state("Work", k, p, o)) }
                clean(DioAreaWords.held(k / 2, k, p)); clean(DioAreaWords.held(0, k, p))
                clean(DioAreaWords.week(k, p)); clean(DioAreaWords.inProgress(k, k / 2))
                clean(DioAreaWords.appRow(k, p)); clean(DioAreaWords.appKept(k, "Slack", "Work"))
            }
        }
        val days = listOf("Thu", "Fri", "Sat", "Sun", "Mon", "Tue", "Today")
        listOf(List(24) { 0 }, List(24) { if (it in 9..10) 5 else 0 }, List(24) { if (it % 5 == 0) 1 else 0 }).forEach { v ->
            clean(DioAreaWords.rhythm(v, SpioPeriod.TODAY, null, days)); clean(DioAreaWords.rhythmSpoken(v, SpioPeriod.TODAY, days))
        }
        listOf(listOf(0, 0, 0, 0, 0, 0, 0), listOf(1, 4, 0, 0, 2, 0, 1), listOf(2, 2, 0, 0, 0, 0, 0)).forEach { v ->
            clean(DioAreaWords.rhythm(v, SpioPeriod.WEEK, null, days)); clean(DioAreaWords.rhythmSpoken(v, SpioPeriod.WEEK, days))
        }
        assertEquals("Riyo kept the most here on Fri.", DioAreaWords.rhythm(listOf(1, 4, 0, 0, 2, 0, 1), SpioPeriod.WEEK, null, days))
        assertEquals("No recent update", DioAreaModel.statusWords(EventStatus.STALE))
        EventStatus.entries.forEach { clean(DioAreaModel.statusWords(it)) }
        assertEquals("3 kept quietly today. Riyo kept them out of your attention.", DioAreaWords.held(3, 5, SpioPeriod.TODAY))
    }
}
