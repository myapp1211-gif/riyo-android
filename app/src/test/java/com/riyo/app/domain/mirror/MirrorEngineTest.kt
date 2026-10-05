package com.riyo.app.domain.mirror

import com.riyo.app.evidence.CoverageInterval
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.RetentionClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** 2C-1 engine (PHASE2C1_PLAN M5–M7, N1–N3; Freeze §18–19). Synthetic evidence only. */
class MirrorEngineTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val week = MirrorWeek(LocalDate.of(2026, 9, 28), ist)
    private val p = MirrorParams.CURRENT

    private fun cov(domain: Domain, from: Long, to: Long, state: CoverageState = CoverageState.COVERED) =
        CoverageInterval(domain, if (domain == Domain.DIO) CoverageRules.SOURCE_NOTIFICATIONS else CoverageRules.SOURCE_USAGE, from, to, state, "t", RetentionClass.USAGE_SESSIONS)

    /** Notifications / checks per hour from functions of (day index 0..6, local hour); full coverage unless given. */
    private fun inputs(
        notif: (Int, Int) -> Long = { _, _ -> 2 }, checks: (Int, Int) -> Long = { _, _ -> 2 },
        dioCov: List<CoverageInterval> = listOf(cov(Domain.DIO, week.start, week.end)),
        fioCov: List<CoverageInterval> = listOf(cov(Domain.FIO, week.start, week.end)),
        stretches: List<Stretch> = emptyList(),
    ): MirrorInputs {
        val n = ArrayList<HourCount>(); val c = ArrayList<HourCount>()
        week.days.forEachIndexed { i, d -> week.hours(d).forEach { w ->
            val h = java.time.Instant.ofEpochMilli(w.start).atZone(ist).hour
            notif(i, h).takeIf { it > 0 }?.let { n += HourCount(w.start, w.end, it, "n:${w.start}") }
            checks(i, h).takeIf { it > 0 }?.let { c += HourCount(w.start, w.end, it, "c:${w.start}") }
        } }
        return MirrorInputs(n, dioCov, c, fioCov, stretches)
    }
    private fun at(day: Int, h: Int, m: Int = 0, s: Int = 0) = week.days[day].atTime(h, m, s).atZone(ist).toInstant().toEpochMilli()
    private fun gen(i: MirrorInputs, off: Set<MirrorTemplate> = emptySet()) = MirrorEngine.generate(week, i, p, off)
    private fun only(i: MirrorInputs, t: MirrorTemplate) = gen(i, MirrorTemplate.entries.toSet() - t).statements.singleOrNull()

    // ------------------------------------------------------------------ C1

    @Test fun c1_highestAndLowestDay_perCoveredHour_withApprovedWording() {
        val s = only(inputs(notif = { d, _ -> if (d == 1) 6 else if (d == 5) 2 else 3 }), MirrorTemplate.C1)!!
        assertEquals("Riyo saw the most notifications per hour on Tuesday (6.0 an hour) and the fewest on Saturday (2.0 an hour).", s.text)
        assertEquals(3.0, s.ratio!!, 1e-9)
        assertTrue(s.why.endsWith(MirrorText.WHY_END))
    }

    @Test fun c1_thresholds_relative_absolute_count_coverage() {
        assertNull("1.4x is below 1.5x", only(inputs(notif = { d, _ -> if (d == 1) 14 else 10 }), MirrorTemplate.C1))
        assertNull("0.8/h apart is below 1/h", only(inputs(notif = { d, h -> if (h < 1) (if (d == 1) 30L else 10L) else 0L }), MirrorTemplate.C1))
        assertNull("a day with < 15 notifications is not compared", only(inputs(notif = { d, h -> if (d == 5) (if (h < 7) 2 else 0) else if (d == 1) 6 else 3 }), MirrorTemplate.C1)?.takeIf { it.values["day2"] == "Saturday" })
        val gap = listOf(cov(Domain.DIO, week.start, at(1, 0)), cov(Domain.DIO, at(1, 6), week.end))   // Tuesday 18/24 = 75% covered
        val s = only(inputs(notif = { d, _ -> if (d == 1) 9 else if (d == 5) 2 else 3 }, dioCov = gap), MirrorTemplate.C1)!!
        assertFalse("a day below 80% coverage is not compared", s.text.contains("Tuesday"))
    }

    // ------------------------------------------------------------------ C2

    @Test fun c2_namesTheGroupsExplicitly() {
        val s = only(inputs(notif = { d, _ -> if (d >= 5) 1 else 3 }), MirrorTemplate.C2)!!
        assertEquals("Riyo saw 3.0 notifications an hour Monday–Friday and 1.0 an hour Saturday–Sunday.", s.text)
        assertNull("1.2x is not enough", only(inputs(notif = { d, _ -> if (d >= 5) 5 else 6 }), MirrorTemplate.C2))
    }

    // ------------------------------------------------------------------ C3

    @Test fun c3_shareInAFixedWindow_mustReach60PercentAndBeatTheWindowsLength() {
        // Wednesday: 18 of 24 notifications in 12:00–17:59 (75%, window is 25% of the day).
        val s = only(inputs(notif = { d, h -> if (d == 2) (if (h in 12..17) 3 else if (h < 6) 1 else 0) else 0 }), MirrorTemplate.C3)!!
        assertEquals("On Wednesday, 75% of the notifications Riyo saw came between 12:00 and 17:59.", s.text)
        assertEquals(3.0, s.ratio!!, 1e-9)
        // 00:00–11:59 is half the day: 55% there is below 60%.
        assertNull(only(inputs(notif = { d, h -> if (d == 2) (if (h == 0) 11 else if (h == 12) 9 else 0) else 0 }), MirrorTemplate.C3))
    }

    // ------------------------------------------------------------------ C4 (M7, N1)

    @Test fun c4_sameDay_0600to2300_both_ends_exactly() {
        val ok1 = Stretch(at(1, 6, 0, 0), at(1, 7, 0), "q1")                     // starts exactly 06:00
        val ok2 = Stretch(at(2, 22, 0), at(2, 23, 0, 0), "q2")                   // ends exactly 23:00
        val early = Stretch(at(3, 5, 59, 30), at(3, 9, 0), "q3")                 // starts 05:59:30
        val late = Stretch(at(3, 22, 30), at(3, 23, 0, 30), "q4")                // ends 23:00:30
        val night = Stretch(at(4, 22, 30), at(5, 6, 30), "q5")                   // crosses midnight (N1)
        val short = Stretch(at(6, 10, 0), at(6, 10, 29), "q6")                   // 29 min
        val e = MirrorEngine.eligibleStretches(week, inputs(stretches = listOf(night, late, early, ok2, short, ok1)), p)
        assertEquals(listOf("q1", "q2"), e.map { it.evidenceId })
        val s = only(inputs(stretches = listOf(ok1, ok2, Stretch(at(3, 9, 0), at(3, 11, 15), "q7"))), MirrorTemplate.C4)!!
        assertEquals("Between 06:00 and 23:00, your longest observed stretch without a phone check was Thursday, 09:00–11:15 (2 h 15 min).", s.text)
    }

    @Test fun c4_unobservedTime_isNeverAStretch() {
        val fio = listOf(cov(Domain.FIO, week.start, at(1, 9)), cov(Domain.FIO, at(1, 9), at(1, 10), CoverageState.NOT_OBSERVED), cov(Domain.FIO, at(1, 10), week.end))
        assertTrue(MirrorEngine.eligibleStretches(week, inputs(fioCov = fio, stretches = listOf(Stretch(at(1, 8), at(1, 11), "q"))), p).isEmpty())
    }

    // ------------------------------------------------------------------ C5

    @Test fun c5_checksPerHour() {
        val s = only(inputs(checks = { d, _ -> if (d == 0) 4 else if (d == 6) 1 else 2 }), MirrorTemplate.C5)!!
        assertEquals("Phone checks per hour were highest on Monday (4.0) and lowest on Sunday (1.0).", s.text)
    }

    // ------------------------------------------------------------------ global floor, coverage, no absence

    @Test fun belowTheGlobalFloor_noStatementsOfThatDomain_andShapeShowsNoRate() {
        val dio = listOf(cov(Domain.DIO, week.start, at(3, 0)))                  // only Mon–Wed observed
        val r = gen(inputs(notif = { d, _ -> if (d == 1) 6 else 3 }, dioCov = dio))
        assertTrue(r.statements.none { it.template.domain == Domain.DIO })
        assertTrue(r.limitedVisibility)
        assertTrue("unobserved days have no rate, never zero", r.shape.drop(3).all { it.notificationsPerHour == null })
    }

    @Test fun nothingStoodOut_whenNoContrastPasses() {
        assertTrue(gen(inputs()).statements.isEmpty())
    }

    // ------------------------------------------------------------------ selection (N2, N3, P1, P15)

    @Test fun selection_onePerMeasure_ratioOrder_c4Last_capThree_deterministic() {
        val i = inputs(
            notif = { d, h -> if (d == 2) (if (h in 12..17) 6 else 1) else if (d >= 5) 1 else 3 },
            checks = { d, _ -> if (d == 0) 4 else if (d == 6) 1 else 2 },
            stretches = listOf(Stretch(at(3, 9, 0), at(3, 11, 15), "q")),
        )
        val r = gen(i)
        assertEquals(3, r.statements.size)
        assertEquals("one per measure", r.statements.map { it.template.measure }.toSet().size, 3)
        assertFalse("C1 and C2 never together", r.statements.map { it.template }.containsAll(listOf(MirrorTemplate.C1, MirrorTemplate.C2)))
        val ratios = r.statements.mapNotNull { it.ratio }
        assertEquals("highest ratio first", ratios.sortedDescending(), ratios)
        assertEquals("same inputs, same statements", r, gen(i))
        assertEquals("input order does not matter", r.statements, gen(i.copy(notifications = i.notifications.reversed(), checks = i.checks.shuffled(java.util.Random(7)))).statements)
        // With room for it, C4 comes after every comparison template.
        val withC4 = MirrorEngine.select(r.statements + gen(i, MirrorTemplate.entries.toSet() - MirrorTemplate.C4).statements, p.copy(maxStatements = 5))
        assertEquals(MirrorTemplate.C4, withC4.last().template)
    }

    @Test fun ties_goToTheEarlierDate() {
        val s = only(inputs(notif = { d, _ -> when (d) { 1, 3 -> 6; 5 -> 2; else -> 3 } }), MirrorTemplate.C1)!!
        assertEquals("Tuesday", s.values["day1"])
    }

    @Test fun templateSwitchedOffByNotTrue_isNotSelected() {
        val i = inputs(notif = { d, _ -> if (d == 1) 6 else if (d == 5) 2 else 3 })
        assertTrue(gen(i, setOf(MirrorTemplate.C1, MirrorTemplate.C2)).statements.none { it.template.measure == Measure.NOTIFICATIONS_PER_HOUR })
    }

    // ------------------------------------------------------------------ DST days (owner detail)

    @Test fun dstDays_coverageAgainstTheRealDayLength() {
        val ny = ZoneId.of("America/New_York")
        val w = MirrorWeek(LocalDate.of(2026, 10, 26), ny)                      // Sunday 1 Nov 2026 has 25 hours
        assertEquals(25, w.hours(LocalDate.of(2026, 11, 1)).size)
        assertEquals(23, MirrorWeek(LocalDate.of(2026, 3, 2), ny).hours(LocalDate.of(2026, 3, 8)).size)
        val full = listOf(cov(Domain.DIO, w.start, w.end))
        val r = MirrorEngine.generate(w, MirrorInputs(emptyList(), full, emptyList(), full, emptyList()), p)
        assertEquals(25, r.shape.last().hours); assertEquals(25, r.shape.last().dioCoveredHours)
    }

    // ------------------------------------------------------------------ wording guards (M6, Freeze §18, no absence)

    @Test fun lexiconLint_everyTemplateAndFixedLine() {
        val r = gen(inputs(notif = { d, h -> if (d == 2) (if (h in 12..17) 6 else 1) else if (d >= 5) 1 else 3 },
            checks = { d, _ -> if (d == 0) 4 else if (d == 6) 1 else 2 }, stretches = listOf(Stretch(at(3, 9, 0), at(3, 11, 15), "q"))))
        val texts = MirrorTemplate.entries.flatMap { listOf(it.wording, it.definition) } + MirrorText.run {
            listOf(HEADER, BASED_ON, LIMITED, NOTHING, PROMPT, EXPIRED, FIRST_WEEK, WHY_END) } + r.statements.flatMap { listOf(it.text, it.why) }
        texts.forEach { t -> MirrorLexicon.violations(t).let { assertTrue("$t → $it", it.isEmpty()) } }
        MirrorTemplate.entries.forEach { t -> assertTrue("${t.name} can express absence", MirrorLexicon.absence(t.wording).isEmpty()) }
        assertEquals(listOf("busiest"), MirrorLexicon.violations("your busiest day"))
        assertEquals(listOf("calm"), MirrorLexicon.violations("a calmer evening").map { it.take(4) })
    }
}
