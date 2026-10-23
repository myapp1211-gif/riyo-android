package com.riyo.app.domain.dio.busy

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.dio.busy.DioBusyApp
import com.riyo.app.domain.engine.dio.busy.DioBusyApps
import com.riyo.app.domain.engine.dio.busy.DioBusyWords
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.explore.DioExploreModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

/**
 * DIO PROTOTYPE busiest-apps read-model (OWNER-DIO-REDESIGN-1015: notification volume, never screen time). Synthetic
 * data only: sorting, period bounds, held-quietly parity with the dashboard, no message text, banned verdict words,
 * honest empty state, "Don't collect".
 */
class DioBusyAppsTest {
    private fun source(all: List<RiyoNotification>, rules: List<Rule> = emptyList()) =
        DioSource(all, SpaceCatalog(emptyList()), now, rules, RiyoSettings(), emptyMap(), zone)

    private fun of(all: List<RiyoNotification>, p: SpioPeriod = SpioPeriod.TODAY, rules: List<Rule> = emptyList(), max: Int = 10) =
        DioBusyApps.of(source(all, rules), p, now, zone, max)

    private fun from(pkg: String, app: String, n: Int, minutesAgo: Long = 10, level: PriorityLevel = PriorityLevel.NORMAL,
                     space: Category = Category.SHOPPING, text: String = "Text") =
        (0 until n).map { Fixtures.note(level, space, minutesAgo = minutesAgo + it, app = app, pkg = pkg, title = "T-$pkg", text = text) }

    // Owner bans for this thread + the dashboard's bans. "held/kept … quietly" is the shipped concept, stripped first.
    private val banned = Regex("""(?i)(too many|spam|noisy|noise|annoying|excessive|overload|addict|screen time|usage|quiet|busy|busier|activity|needs you|waiting on you|awareness|escalat|score|streak|\bai\b|because)""")
    private fun assertClean(text: String) {
        val stripped = text.replace(Regex("""(?i)(held|kept)\b[^.]*?\bquietly"""), "held")
        assertFalse(text, banned.containsMatchIn(stripped))
    }

    @Test fun sortedByKeptThenLabelAndCapped() {
        val all = from("p.b", "Beta", 3) + from("p.a", "Alpha", 3) + from("p.c", "Gamma", 5) + from("p.d", "delta", 1)
        val apps = of(all)
        assertEquals(listOf("Gamma", "Alpha", "Beta", "delta"), apps.map { it.label })
        assertEquals(listOf(5, 3, 3, 1), apps.map { it.kept })
        assertEquals(1f, apps.sumOf { it.share.toDouble() }.toFloat(), 1e-4f)
        assertEquals(5f / 12, apps[0].share, 1e-6f)
        assertEquals(listOf("Gamma", "Alpha"), of(all, max = 2).map { it.label })
        assertEquals("share stays over the whole period, not the capped list", 5f / 12, of(all, max = 2)[0].share, 1e-6f)
        assertTrue(of(all, max = 0).isEmpty())
    }

    @Test fun periodBoundsMatchTheDashboardWindow() {
        val day = 24 * 60L
        val all = from("p.a", "A", 1, minutesAgo = day - 1) + from("p.a", "A", 1, minutesAgo = day + 1) +
            from("p.a", "A", 1, minutesAgo = 7 * day - 1) + from("p.a", "A", 1, minutesAgo = 7 * day + 1) +
            listOf(Fixtures.note(minutesAgo = -5, pkg = "p.future", app = "Future"))
        assertEquals(1, of(all, SpioPeriod.TODAY).single().kept)
        val week = of(all, SpioPeriod.WEEK).single()
        assertEquals(3, week.kept)
        assertEquals(now - (7 * day - 1) * Fixtures.MIN, week.sinceFirst)
        SpioPeriod.entries.forEach { p ->
            val src = source(all)
            assertEquals("same window as DioSource.within", src.within(p).size, of(all, p).sumOf { it.kept })
        }
    }

    @Test fun heldQuietlyAndKeptAgreeWithExplore() {
        val all = from("p.a", "A", 2, level = PriorityLevel.NOISE) + from("p.a", "A", 1, level = PriorityLevel.LOW) +
            from("p.a", "A", 2, level = PriorityLevel.IMPORTANT) +
            listOf(Fixtures.note(PriorityLevel.LOW, Category.SHOPPING, pkg = "p.b", app = "B", pinned = true)) +
            from("p.c", "C", 3, level = PriorityLevel.LOW, space = Category.NEWS)
        SpioPeriod.entries.forEach { p ->
            val e = DioExploreModel.of(source(all), p)
            val apps = of(all, p)
            assertEquals(e.areas.sumOf { it.kept }, apps.sumOf { it.kept })
            assertEquals(e.areas.sumOf { it.heldQuietly }, apps.sumOf { it.heldQuietly })
            assertEquals(e.signal!!.heldQuietly, apps.sumOf { it.heldQuietly })
        }
        val a = of(all).single { it.pkg == "p.a" }
        assertEquals(3, a.heldQuietly)
        assertEquals("pinned is never held", 0, of(all).single { it.pkg == "p.b" }.heldQuietly)
        assertEquals(Category.NEWS.name, of(all).single { it.pkg == "p.c" }.areaId)
        assertEquals(listOf("News"), of(all).single { it.pkg == "p.c" }.topKinds)
    }

    @Test fun inProgressCountsLiveEventsByApp() {
        val shop = (0 until 2).map { i -> Msg.run(Msg.app("com.synthetic.shop", "Shop", "Out for delivery", "Your package with order #40${i}77812 is out for delivery.", minutesAgo = 20L + i)) }
        val apps = of(shop + from("p.x", "X", 1))
        val e = DioExploreModel.of(source(shop + from("p.x", "X", 1)), SpioPeriod.TODAY)
        assertEquals(e.inProgress.size, apps.sumOf { it.inProgress })
        assertEquals(0, apps.single { it.pkg == "p.x" }.inProgress)
        val s = apps.single { it.pkg == "com.synthetic.shop" }
        assertTrue(s.topKinds.isNotEmpty() && s.topKinds.size <= 3)
    }

    @Test fun neverCarriesMessageTextOrSender() {
        val secret = "Your OTP 482913 for account 99887766 sent to Priya"
        val all = from("p.a", "Bank", 4, text = secret) +
            listOf(Fixtures.note(pkg = "p.chat", app = "Chat", title = "Priya", sender = "Priya", text = secret))
        val apps = of(all)
        apps.forEach { a ->
            val shown = listOf(a.label, a.peakLabel.orEmpty(), DioBusyWords.counts(a), DioBusyWords.detail(a)) + a.topKinds
            shown.forEach { s ->
                assertFalse(s, s.contains("482913") || s.contains("99887766") || s.contains("Priya") || s.contains("T-p.") || s.contains("OTP 4"))
            }
        }
        assertEquals("Chat", apps.single { it.pkg == "p.chat" }.label)
    }

    @Test fun dontCollectAppsNeverAppear() {
        val all = from("p.a", "A", 2) + from("p.gone", "Gone", 5)
        val rules = listOf(Rule(scope = RuleScope.APP, action = RuleAction.EXCLUDE, packageName = "p.gone"))
        val apps = of(all, rules = rules)
        assertEquals(listOf("p.a"), apps.map { it.pkg })
        assertEquals(1f, apps.single().share, 1e-6f)
    }

    @Test fun peakOnlyWhenOnePartOfTheDayClearlyLeads() {
        fun at(h: Int) = ZonedDateTime.of(2026, 9, 29, h, 15, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Mostly evenings", DioBusyApps.peakLabel(listOf(18, 19, 20, 9).map(::at), zone))
        assertEquals("Mostly at night", DioBusyApps.peakLabel(listOf(23, 1, 2, 9).map(::at), zone))
        assertNull("too few", DioBusyApps.peakLabel(listOf(18, 19, 20).map(::at), zone))
        assertNull("tie", DioBusyApps.peakLabel(listOf(18, 19, 9, 10).map(::at), zone))
        assertNull("under half", DioBusyApps.peakLabel(listOf(18, 19, 9, 13, 2).map(::at), zone))
    }

    @Test fun emptyIsAnHonestEmptyState() {
        SpioPeriod.entries.forEach { p ->
            assertTrue(of(emptyList(), p).isEmpty())
            assertNull(DioBusyWords.summary(emptyList(), p))
            val span = if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"
            assertEquals("Riyo kept no notifications $span.", DioBusyWords.emptyTitle(p, observing = true))
            assertEquals("No situations to show.", DioBusyWords.emptyTitle(p, observing = false))
            assertClean(DioBusyWords.emptyTitle(p, true)); assertClean(DioBusyWords.emptyTitle(p, false))
        }
    }

    @Test fun wordsArePlainCountsWithoutVerdicts() {
        val all = from("p.a", "Shop", 6, level = PriorityLevel.NOISE) + from("p.b", "News app", 2, space = Category.NEWS)
        val apps = of(all)
        val lines = DioBusyWords.fixed + listOfNotNull(DioBusyWords.summary(apps, SpioPeriod.TODAY)) +
            apps.flatMap { listOf(DioBusyWords.counts(it), DioBusyWords.detail(it)) } +
            SpioPeriod.entries.map(DioBusyWords::subtitle) + DioBusyWords.retention(7) + DioBusyWords.retention(1)
        lines.forEach(::assertClean)
        assertEquals("Riyo kept 8 notifications today. Shop sent 6 of them.", DioBusyWords.summary(apps, SpioPeriod.TODAY))
        assertEquals("6 kept · 6 held quietly", DioBusyWords.counts(apps[0]))
        assertTrue(DioBusyWords.detail(apps[0]).startsWith("75% of what Riyo kept"))
        assertEquals(DioBusyApp("p", "P", "NEWS", 1, 0, 0, emptyList(), null, 1f, null).let(DioBusyWords::counts), "1 kept")
    }
}
