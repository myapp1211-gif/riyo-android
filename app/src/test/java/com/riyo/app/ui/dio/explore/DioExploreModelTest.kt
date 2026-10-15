package com.riyo.app.ui.dio.explore

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.SignalCounts
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.dio.explore.DioExploreRhythm
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioMoving
import com.riyo.app.ui.dio.DioSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO PROTOTYPE dashboard read-model: real-data mapping (counts agree with Your signal and the areas), honest empty
 * states (a zero is Riyo's record, never "quiet"), the uncapped in-progress list, the rhythm strip and the gap rule.
 * Synthetic data only.
 */
class DioExploreModelTest {
    private fun source(all: List<RiyoNotification>, prefs: RiyoSettings = RiyoSettings()) =
        DioSource(all, SpaceCatalog(emptyList()), now, emptyList(), prefs, emptyMap(), zone)

    private fun time(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalTime().toString()

    // Freeze §18 + M6 stems, WR W-03/W-04/W-16/W-17, V4:340 Home-only words, prototype brief bans. "Held quietly" is the
    // shipped name of a real concept and is removed before checking; "quiet" anywhere else fails.
    private val banned = Regex("""(?i)\b(quiet|quieter|calm|busy|busier|peace|activity|needs you|need you|waiting on you|nothing happened|arrived|awareness|escalat|score|streak|ai|needed|because|interrupt)""")
    private fun assertClean(text: String) {
        val stripped = text.replace(Regex("""(?i)(held|kept)\b[^.]*?\bquietly"""), "held")
        assertFalse(text, banned.containsMatchIn(stripped))
    }

    @Test fun emptyWorldIsRiyosRecordNeverQuiet() {
        SpioPeriod.entries.forEach { p ->
            val e = DioExploreModel.of(source(emptyList()), p)
            assertTrue(e.loaded)
            assertEquals(0, e.signal!!.received)
            assertTrue(e.inProgress.isEmpty())
            assertTrue("default areas are always listed", e.areas.isNotEmpty())
            val span = if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"
            assertEquals("Riyo kept no notifications $span.", DioExploreModel.signalLine(e.signal!!, p, observing = true))
            e.areas.forEach { a -> assertEquals("No notifications kept $span.", DioExploreModel.areaLine(a, p)) }
            assertNull(DioExploreModel.inProgressLine(e))
            assertEquals(0, e.rhythm!!.total)
            assertNull(DioExploreRhythm.peakLine(e.rhythm!!, zone, ::time))
        }
    }

    @Test fun zeroWhileNotObservingSaysRiyoCannotFullySee() {
        val line = DioExploreModel.signalLine(SignalCounts(0, 0, 0, 0, emptyList()), SpioPeriod.TODAY, observing = false)
        assertTrue(line, line.contains("can't fully see"))
        assertClean(line)
    }

    @Test fun countsAgreeWithSignalAndAreas() {
        val items = listOf(
            Fixtures.note(PriorityLevel.IMPORTANT, Category.FINANCE, minutesAgo = 10),
            Fixtures.note(PriorityLevel.IMPORTANT, Category.FINANCE, minutesAgo = 70),
            Fixtures.note(PriorityLevel.NORMAL, Category.FINANCE, minutesAgo = 200),
            Fixtures.note(PriorityLevel.NOISE, Category.SHOPPING, minutesAgo = 30),
            Fixtures.note(PriorityLevel.LOW, Category.SHOPPING, minutesAgo = 300, feedback = -1),
            Fixtures.note(PriorityLevel.IMPORTANT, Category.WORK, minutesAgo = 3 * 24 * 60),
        )
        val today = DioExploreModel.of(source(items), SpioPeriod.TODAY)
        val sig = today.signal!!
        assertEquals(5, sig.received); assertEquals(2, sig.surfaced); assertEquals(2, sig.heldQuietly); assertEquals(1, sig.notImportant)
        assertEquals("every kept item is in exactly one area", sig.received, today.areas.sumOf { it.kept })
        assertEquals(sig.heldQuietly, today.areas.sumOf { it.heldQuietly })
        val finance = today.areas.single { it.id == Category.FINANCE.name }
        assertEquals("3 kept", DioExploreModel.areaLine(finance, SpioPeriod.TODAY))
        val shopping = today.areas.single { it.id == Category.SHOPPING.name }
        assertEquals("2 kept · 2 held quietly", DioExploreModel.areaLine(shopping, SpioPeriod.TODAY))
        assertEquals("Riyo kept 5 notifications today. It surfaced 2 and held 2 quietly.", DioExploreModel.signalLine(sig, SpioPeriod.TODAY, true))
        assertEquals(5, today.rhythm!!.total)
        assertEquals(24, today.rhythm!!.cells.size)

        val week = DioExploreModel.of(source(items), SpioPeriod.WEEK)
        assertEquals(6, week.signal!!.received)
        assertEquals(6, week.areas.sumOf { it.kept })
        assertEquals(7, week.rhythm!!.cells.size)
        assertEquals(6, week.rhythm!!.total)
        (today.areas + week.areas).forEach { assertClean(DioExploreModel.areaLine(it, SpioPeriod.TODAY)) }
        listOf(DioExploreModel.heldLine(sig, SpioPeriod.TODAY), DioExploreModel.notImportantLine(sig)!!,
            DioExploreModel.signalLine(sig, SpioPeriod.WEEK, false)).forEach(::assertClean)
    }

    @Test fun inProgressIsUncappedAndCountsPerArea() {
        val apps = listOf("Amazon", "Flipkart", "Myntra", "Ajio", "Meesho", "Nykaa")
        val deliveries = apps.mapIndexed { i, app ->
            Msg.run(Msg.app("com.synthetic.shop$i", app, "Out for delivery", "Your package with order #40${i}77812 is out for delivery.", minutesAgo = 20L + i))
                .copy(id = 50_000L + i)
        }
        val bill = Fixtures.note(PriorityLevel.IMPORTANT, Category.FINANCE, minutesAgo = 60,
            event = Fixtures.event(EventType.BILL_DUE, dueAt = now + 2 * DAY))
        val all = deliveries + bill
        val e = DioExploreModel.of(source(all), SpioPeriod.TODAY)
        val live = e.inProgress.filter { it.kind == DioMoving.Kind.LIVE }
        assertEquals(LiveEvents.of(all, now, max = 100).size, live.size)
        assertTrue("more than the landing's cap of 4: ${live.size}", live.size > 4)
        val coming = e.inProgress.filter { it.kind == DioMoving.Kind.COMING_UP }
        assertEquals(1, coming.size)
        assertEquals(Category.FINANCE.name, coming.single().areaId)
        assertEquals(1, e.areas.single { it.id == Category.FINANCE.name }.inProgress)
        assertEquals(e.inProgress.size, e.areas.sumOf { it.inProgress })
        assertNotNull(DioExploreModel.inProgressLine(e))
        assertClean(DioExploreModel.inProgressLine(e)!!)
        assertClean(DioExploreModel.situationsLine(e.inProgress.size))
        e.inProgress.forEach { m -> assertFalse("no message text on the row: ${m.title}", m.title.contains("order #")) }
    }

    @Test fun rhythmBucketsRealTimesAndClaimsAPeakOnlyWhenItLeads() {
        val r = DioExploreRhythm.hours(listOf(now - 10 * MIN, now - 15 * MIN, now - 90 * MIN, now - 25 * HOUR, now + HOUR), now, zone)
        assertEquals(24, r.cells.size)
        assertEquals("the item 25 h ago and the future one fall outside", 3, r.total)
        // now is 10:00 sharp: the current hour (10:00) holds nothing yet; 09:50 and 09:45 are in 09:00, 08:30 in 08:00.
        assertEquals(0, r.cells.last().count)
        assertEquals(2, r.cells[22].count)
        assertEquals(1, r.cells[21].count)
        assertEquals(0, r.level(r.cells.last()))
        assertEquals(3, r.level(r.cells[22]))
        assertEquals(2, r.level(r.cells[21]))
        assertNull("fewer than 4: no claim", DioExploreRhythm.peakLine(r, zone, ::time))

        val peak = DioExploreRhythm.hours(List(5) { now - (it + 1) * MIN } + listOf(now - 6 * HOUR), now, zone)
        val line = DioExploreRhythm.peakLine(peak, zone, ::time)
        assertNotNull(line); assertTrue(line!!, line.startsWith("Riyo kept the most between")); assertClean(line)
        assertTrue(DioExploreRhythm.describe(peak, zone, ::time).contains(", 5"))

        val days = DioExploreRhythm.days(List(4) { now - 2 * DAY - it * MIN } + listOf(now - MIN), now, zone)
        assertEquals(7, days.cells.size)
        assertEquals(5, days.total)
        val dayLine = DioExploreRhythm.peakLine(days, zone, ::time)
        assertEquals("Of the last 7 days, Riyo kept the most on Monday.", dayLine)
        assertEquals("No notifications kept in the last 7 days.", DioExploreRhythm.describe(DioExploreRhythm.days(emptyList(), now, zone), zone, ::time))
    }

    @Test fun gapsFollowTheCentreRuleWithinThePeriod() {
        val periods = listOf(
            BlindPeriod(1, now - 5 * HOUR, now - 4 * HOUR, "ACCESS_OFF"),              // 60 min, today: shown
            BlindPeriod(2, now - 3 * HOUR, now - 3 * HOUR + 15 * MIN, "ACCESS_OFF"),  // 15 min: record only
            BlindPeriod(3, now - 30 * MIN, null, "ACCESS_OFF"),                       // ongoing: coverage says it
            BlindPeriod(4, now - 3 * DAY, now - 3 * DAY + 45 * MIN, "UNEXPLAINED"),    // 45 min, 3 days ago: week only
        )
        assertEquals(listOf(1L), DioExploreModel.gaps(periods, now - DAY, now).map { it.id })
        assertEquals(listOf(1L, 4L), DioExploreModel.gaps(periods, now - 7 * DAY, now).map { it.id })
        val e = DioExploreModel.of(source(emptyList()), SpioPeriod.WEEK, periods)
        assertEquals(2, e.gaps.size)
        assertClean(DioExploreModel.gapsNone(SpioPeriod.TODAY))
        assertEquals("Riyo keeps notifications for 7 days. Nothing older is counted here.", DioExploreModel.retentionLine(7))
    }
}
