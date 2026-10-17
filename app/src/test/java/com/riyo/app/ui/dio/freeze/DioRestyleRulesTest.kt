package com.riyo.app.ui.dio.freeze

import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppInContext
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppState
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppsWords
import com.riyo.app.ui.dio.freeze.screens.apps.state
import com.riyo.app.ui.dio.freeze.screens.record.DioArchiveFilter
import com.riyo.app.ui.dio.freeze.screens.record.DioRecordArchive
import com.riyo.app.ui.dio.freeze.screens.record.DioRecordSearch
import com.riyo.app.ui.dio.freeze.screens.record.DioAsk
import com.riyo.app.ui.dio.freeze.screens.world.DioAreasText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Pure rules added by the day-dial restyle: the dots, the Areas order and fog note, the Archive timeline, the Apps state, the asks. */
class DioRestyleRulesTest {
    private val zone = ZoneId.of("UTC")
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = 1_760_000_000_000L

    private fun area(id: String, label: String = id, needs: Int = 0, hap: Int = 0, settled: Int = 0, cov: DioCoverage = DioCoverage.COVERED, changed: Long? = null) =
        DioAreaSummary(id, label, needs, hap, settled, 0.5f, cov, changed)

    private fun sit(id: String, g: DioGrammar, area: String = "A", updated: Long = now - hour) =
        DioSituation(id, "Title $id", DioSituationType.DELIVERY, area, "ACTIVE", g, "Status $id", null, listOf("App"), 1, now - day, updated, null, null,
            1f, DioCoverage.COVERED, emptyList(), emptyList(), null)

    private fun world(areas: List<DioAreaSummary> = emptyList(), sits: List<DioSituation> = emptyList(), gaps: List<LongRange> = emptyList()) =
        DioWorld(areas, sits, emptyList(), null, gaps, emptyList())

    @Test fun dotsAreOnePerSituationPerStateCapped() {
        assertEquals(listOf(DioDot.NEEDS, DioDot.WAY, DioDot.WAY, DioDot.SETTLED), dioDotsFor(1, 2, 1))
        assertEquals(18, dioDotsFor(99, 99, 99).size)
        assertEquals(6, dioDotsFor(99, 99, 99).count { it == DioDot.NEEDS })
        assertTrue(dioDotsFor(0, 0, 0).isEmpty())
        assertEquals(3, dioDotsFor(5, 5, 5, max = 1).size)
    }

    @Test fun areasAreOrderedByWhatNeedsTheUserNeverByVolume() {
        val busy = area("BUSY", needs = 0, hap = 0, settled = 40)
        val needs = area("NEEDS", needs = 1)
        val way = area("WAY", hap = 3)
        assertEquals(listOf("NEEDS", "WAY", "BUSY"), DioAreasText.order(listOf(busy, way, needs)).map { it.areaId })
    }

    @Test fun areaRowLineIsFromRealSituationsAndHedgesAnUnseenEmptyArea() {
        val a = area("A", needs = 1, hap = 1)
        val w = world(listOf(a), listOf(sit("1", DioGrammar.HAPPENING), sit("2", DioGrammar.NEEDS_ME)))
        assertEquals("Title 2 · Status 2 · +1 more", DioAreasText.rowLine(w, a))
        val seen = area("S")
        assertEquals(DioAreasText.NO_OPEN_SEEN, DioAreasText.rowLine(world(listOf(seen)), seen))
        val partly = area("P", cov = DioCoverage.PARTIAL)
        assertEquals(DioAreasText.NO_OPEN_PARTLY, DioAreasText.rowLine(world(listOf(partly)), partly))
        val settled = area("T", settled = 2)
        assertEquals("2 settled recently", DioAreasText.rowLine(world(listOf(settled)), settled))
    }

    @Test fun fogNoteNamesTheWindowAndIsAbsentOnlyWhenEverythingWasSeen() {
        val gap = (now - 6 * hour)..(now - 4 * hour)
        val note = DioAreasText.fogNote(world(listOf(area("A")), gaps = listOf(gap)), now, zone, observing = true)
        assertNotNull(note); assertTrue(note!!.contains("Riyo couldn't see notifications from")); assertTrue(note.contains("A short row is not a quiet one."))
        assertNull(DioAreasText.fogNote(world(listOf(area("A"))), now, zone, observing = true))
        assertNotNull(DioAreasText.fogNote(world(listOf(area("A"))), now, zone, observing = false))
        assertNotNull(DioAreasText.fogNote(world(listOf(area("A", cov = DioCoverage.PARTIAL))), now, zone, observing = true))
        // A gap older than the 24 hours of the day does not make today's rows foggy by itself.
        val old = (now - 3 * day)..(now - 3 * day + hour)
        assertNull(DioAreasText.fogNote(world(listOf(area("A")), gaps = listOf(old)), now, zone, observing = true))
    }

    @Test fun archiveTimelineInterleavesFogChronologicallyUnderPeriodHeaders() {
        val s1 = sit("1", DioGrammar.SETTLED, updated = now - hour)
        val s2 = sit("2", DioGrammar.SETTLED, updated = now - 8 * hour)
        val gap = (now - 6 * hour)..(now - 4 * hour)
        val v = DioRecordArchive.view(world(sits = listOf(s1, s2), gaps = listOf(gap)), DioArchiveFilter.ALL, now, zone, 7, { it }, VisibilityState.OBSERVING, listOf(gap))
        val kinds = DioRecordArchive.timeline(v, now, zone).map { it::class.simpleName }
        assertTrue(kinds.toString(), kinds.filter { it != "Header" } == listOf("Item", "Fog", "Item"))
        val entries = DioRecordArchive.timeline(v, now, zone)
        assertTrue(entries.first() is DioRecordArchive.Entry.Header)
        assertEquals(1, entries.count { it is DioRecordArchive.Entry.Fog })
        // Every gap the view reports appears, and nothing else is invented.
        assertEquals(v.gaps.size, entries.count { it is DioRecordArchive.Entry.Fog })
    }

    @Test fun archiveTimelineWithNoSettledItemsStillShowsItsFog() {
        val gap = (now - 6 * hour)..(now - 4 * hour)
        val v = DioRecordArchive.view(world(gaps = listOf(gap)), DioArchiveFilter.DATES, now, zone, 7, { it }, VisibilityState.OBSERVING, listOf(gap))
        val e = DioRecordArchive.timeline(v, now, zone)
        assertEquals(2, e.size)
        assertTrue(e[1] is DioRecordArchive.Entry.Fog)
    }

    @Test fun anOpenGapReadsUntilNow() {
        val open = (now - 2 * hour)..Long.MAX_VALUE
        assertTrue(DioRecordArchive.fogTitle(open, now, zone).endsWith("until now"))
    }

    @Test fun appStateComesFromTheModelsCountsAndQuietIsNeverATag() {
        fun app(n: Int = 0, h: Int = 0, s: Int = 0, u: Int = 0) =
            DioAppInContext("p", "P", DioAppProvenance.Item("p", n + h + s + u, n, "p"), h, s, u, emptyList(), emptyList(), 0)
        assertEquals(DioAppState.NEEDS, app(n = 1, h = 1).state())
        assertEquals(DioAppState.OPEN, app(h = 1, u = 1).state())
        assertEquals(DioAppState.UNFAMILIAR, app(u = 1, s = 1).state())
        assertEquals(DioAppState.SETTLED, app(s = 2).state())
        assertEquals(DioAppState.NONE, app().state())
        DioAppState.entries.forEach { assertFalse(DioAppsWords.stateTag(it).orEmpty().contains("quiet", ignoreCase = true)) }
        assertEquals("Unfamiliar source", DioAppsWords.stateTag(DioAppState.UNFAMILIAR))
        assertEquals("Open now", DioAppsWords.ACTIVE)
    }

    @Test fun searchAsksAreTheFourFixedQuestionsAndTwoOfThemNarrow() {
        assertEquals(listOf("What needs me", "What's on its way", "What changed since I looked", "What Riyo couldn't see"), DioAsk.entries.map { it.label })
        assertEquals(DioRecordSearch.T_NEEDS, DioRecordSearch.askFocus(DioAsk.NEEDS)!!.target)
        assertEquals("grammar:HAPPENING", DioRecordSearch.askFocus(DioAsk.WAY)!!.target)
        assertNull(DioRecordSearch.askFocus(DioAsk.CHANGED)); assertNull(DioRecordSearch.askFocus(DioAsk.FOG))
        val happening = sit("h", DioGrammar.HAPPENING); val settled = sit("s", DioGrammar.SETTLED)
        assertTrue(DioRecordSearch.accepts("grammar:HAPPENING", happening)); assertFalse(DioRecordSearch.accepts("grammar:HAPPENING", settled))
    }

    @Test fun searchFogLineNeverClaimsNoGapsWithoutKnowing() {
        assertTrue(DioRecordSearch.fogLine(null, VisibilityState.OBSERVING, 7)!!.contains("couldn't read"))
        assertTrue(DioRecordSearch.fogLine(emptyList(), VisibilityState.OBSERVING, 7)!!.contains("recorded no gaps"))
        assertTrue(DioRecordSearch.fogLine(emptyList(), VisibilityState.PAUSED, 7)!!.contains("can't confirm"))
        assertNull(DioRecordSearch.fogLine(listOf(1L..2L), VisibilityState.OBSERVING, 7))
    }
}
