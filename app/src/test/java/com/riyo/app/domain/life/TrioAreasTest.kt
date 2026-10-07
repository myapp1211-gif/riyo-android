package com.riyo.app.domain.life

import com.riyo.app.data.repository.HealthDay
import com.riyo.app.data.repository.HealthMerge
import com.riyo.app.domain.access.AccessKind
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** What shapes the tree: six weighted areas, read against your own usual, never added into a score. Synthetic only. */
class TrioAreasTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private val H = 3_600_000L

    /** 35 synthetic days: usual 7 h 30 m rest and 6,000 steps; the last week 6 h 20 m and 3,000. */
    private fun days(sleepMeasured: Boolean = false, steps: Boolean = true, usage: Boolean = true) = (0 until 35).map { i ->
        val d = today.minusDays(34L - i)
        val recent = i >= 28
        LifeDay(d, if (usage) 1f else 0f,
            restMs = if (recent) 6 * H + 20 * 60_000L else 7 * H + 30 * 60_000L, restMeasured = sleepMeasured,
            steps = if (steps) (if (recent) 3000 else 6000) else null,
            firstUseMin = if (usage) 7 * 60 + (i % 3) * 10 else null, lateNightMs = if (usage) 10 * 60_000L else null, checks = if (usage) 40 else null,
            domainMinutes = if (usage) mapOf(Domain.RELATIONSHIPS to 60) else emptyMap())
    }

    @Test fun weightsAreImportanceThatSumsToAHundred() {
        assertEquals(100, LifeArea.entries.sumOf { it.weight })
        assertEquals(listOf(LifeArea.REST, LifeArea.RHYTHM), LifeArea.entries.sortedByDescending { it.weight }.take(2))
        assertEquals(25, LifeArea.REST.weight); assertEquals(10, LifeArea.MOMENTS.weight)
    }

    @Test fun readingsCompareWithYourOwnUsual() {
        val r = TrioAreas.read(days(), today, 7, emptyList(), 0, usageAllowed = true, stepsAllowed = true).associateBy { it.area }
        assertEquals(6, r.size)
        assertEquals(Drift.LESS, r.getValue(LifeArea.REST).drift)
        assertEquals(Basis.ESTIMATED, r.getValue(LifeArea.REST).basis)
        assertTrue(r.getValue(LifeArea.REST).line.startsWith("Estimated rest about 6h 20m a night, about 1h 10m shorter"))
        assertEquals(Drift.LESS, r.getValue(LifeArea.MOVEMENT).drift)
        assertTrue(r.getValue(LifeArea.MOVEMENT).line.contains("fewer than your usual"))
        r.values.forEach { a ->
            assertFalse("no score words: ${a.line}", Regex("(?i)score|%|grade|good|bad|healthy|unhealthy|deprived").containsMatchIn(a.line))
            assertTrue("${a.line} ${HealthLanguagePolicy.violations(a.line)}", HealthLanguagePolicy.allowed(a.line))
        }
    }

    @Test fun theBiggestChangeInTheHeaviestAreaLeads() {
        val r = TrioAreas.read(days(), today, 7, emptyList(), 0, true, true)
        val lead = TrioAreas.lead(r)!!
        // Rest moved ~16% (weight 25), movement ~50% (weight 15): 25×0.4 vs 15×1 → movement leads? No: compare weight×confidence×change.
        val expect = r.filter { it.drift == Drift.LESS || it.drift == Drift.MORE }.maxByOrNull { it.area.weight * it.basis.confidence * it.change }!!.area
        assertEquals(expect, lead.area)
        // Nothing moved: nothing leads (the overall sentence stays).
        val flat = (0 until 35).map { i -> LifeDay(today.minusDays(34L - i), 1f, restMs = 7 * H, steps = 5000, firstUseMin = 420, lateNightMs = 0, checks = 30) }
        assertNull(TrioAreas.lead(TrioAreas.read(flat, today, 7, emptyList(), 0, true, true)))
    }

    @Test fun measuredSleepCountsFullyAndMissingAreasAreSaidAndShared() {
        val measured = TrioAreas.read(days(sleepMeasured = true), today, 7, emptyList(), 0, true, true).first { it.area == LifeArea.REST }
        assertEquals(Basis.MEASURED, measured.basis)
        assertTrue(measured.line.startsWith("Sleep about"))
        assertNull(measured.missing)
        val thin = TrioAreas.read(days(steps = false, usage = false), today, 7, emptyList(), 0, usageAllowed = false, stepsAllowed = false)
        val move = thin.first { it.area == LifeArea.MOVEMENT }
        assertEquals(Basis.NOT_MEASURED, move.basis); assertEquals(AccessKind.HEALTH, move.missing)
        assertEquals(AccessKind.PHONE_USAGE, thin.first { it.area == LifeArea.ATTENTION }.missing)
        val shares = TrioAreas.shares(thin)
        assertEquals(0f, shares.getValue(LifeArea.MOVEMENT))
        assertEquals(1f, shares.values.sum(), 0.001f)
        assertTrue("rest's share grows when others can't be seen", shares.getValue(LifeArea.REST) > 0.25f)
    }

    @Test fun momentsComeFromWhatYouKept() {
        val d = today.minusDays(1)
        val m = LioMemory(id = 1, start = d.atTime(19, 0).atZone(zone).toInstant().toEpochMilli(), end = d.atTime(21, 0).atZone(zone).toInstant().toEpochMilli(),
            placeKey = null, placeLabel = "Somewhere", experienceType = ExperienceType.SOCIAL, category = null, evidenceSummary = "", confirmationSource = ConfirmationSource.MANUAL)
        val lights = TrioView.lights(LifeZoom.WEEK, today, zone, listOf(m))
        val r = TrioAreas.read(days(), today, 7, lights, 2, true, true).associateBy { it.area }
        assertTrue(r.getValue(LifeArea.MOMENTS).line.startsWith("1 moment you kept this week"))
        assertTrue(r.getValue(LifeArea.MOMENTS).line.contains("2 real-world events finished"))
        assertFalse("RIO contract v2.0 #43: no person counts in Tio", r.getValue(LifeArea.CONNECTION).line.contains("with people you kept"))
    }

    @Test fun theTreeGrowsWithDaysAndNeverShrinksForAHardWeek() {
        fun grown(n: Int) = TrioScenes.of(LifeZoom.MONTH, today, zone, null, emptyList(), (0 until n).map { LifeDay(today.minusDays(it.toLong()), 1f) }, emptyList()).growth
        assertEquals(0f, grown(0)); assertTrue(grown(7) > grown(1)); assertTrue(grown(45) > grown(7)); assertEquals(1f, grown(120))
        val calm = days(); val hard = days().map { it.copy(lateNightMs = 3 * H, checks = 200) }
        assertEquals(TrioScenes.of(LifeZoom.MONTH, today, zone, null, emptyList(), calm, emptyList()).growth,
            TrioScenes.of(LifeZoom.MONTH, today, zone, null, emptyList(), hard, emptyList()).growth)
    }

    @Test fun healthConnectSleepReplacesTheEstimateAndStepsWin() {
        val d = LifeDay(today, 1f, restStart = 1L, restEnd = 2L, restMs = 5 * H, steps = 1200)
        val merged = HealthMerge.merge(d, HealthDay(sleepStart = 10L, sleepEnd = 20L, sleepMs = 7 * H, steps = 4321, exerciseMin = 35))
        assertEquals(7 * H, merged.restMs); assertTrue(merged.restMeasured); assertEquals(10L, merged.restStart)
        assertEquals(4321, merged.steps); assertEquals(35, merged.exerciseMin)
        // A nap is not a night's sleep: the estimate stays.
        val nap = HealthMerge.merge(d, HealthDay(sleepMs = 30 * 60_000L))
        assertEquals(5 * H, nap.restMs); assertFalse(nap.restMeasured)
        assertEquals(d, HealthMerge.merge(d, null))
    }
}
