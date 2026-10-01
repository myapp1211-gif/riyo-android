package com.riyo.app.domain.life

import java.time.LocalDate
import java.time.ZoneId

/*
 * SYNTHETIC demo datasets (plan §14). Always labelled "Demo" in the UI and never mixed with real
 * data. Each is 28 ordinary days (the baseline) followed by the scenario, so the engines see a real
 * "usual" first. The work-heavy week exists to prove that a lot of screen time is not judged.
 */
object DemoWeeks {
    enum class Kind(val label: String) {
        RESTORATIVE("A restorative week"), FRAGMENTED("A fragmented week"), WORK_HEAVY("A work-heavy week"), RECOVERY("A recovery fortnight"),
    }

    private data class Shape(
        val screen: Int, val checks: Int, val switches: Int, val repeated: Int, val late: Int, val focus: Int,
        val restStartMin: Int, val restJitter: Int, val restHours: Double, val away: Int, val steps: Int,
        val work: Int, val rel: Int, val play: Int, val learn: Int, val quietHourFilled: Int,
    )

    private val USUAL = Shape(200, 60, 120, 3, 20, 35, 330, 20, 7.5, 300, 6000, 60, 50, 40, 15, 0)
    private val RESTFUL = Shape(170, 42, 95, 2, 5, 70, 285, 10, 8.0, 390, 9000, 60, 45, 25, 25, 0)
    private val SCATTERED = Shape(260, 115, 230, 9, 75, 14, 420, 90, 6.0, 210, 5000, 40, 70, 90, 5, 25)
    private val WORKING = Shape(430, 55, 95, 2, 15, 125, 335, 20, 7.4, 190, 5500, 320, 40, 20, 15, 0)

    /** Minutes after 18:00 of the previous day (330 = 23:30). */
    private fun day(d: LocalDate, s: Shape, i: Int, zone: ZoneId): LifeDay {
        val wobble = ((i * 37) % 7 - 3) / 3.0                                   // deterministic, -1..1
        val restStartMin = s.restStartMin + (wobble * s.restJitter).toInt()
        val restStart = d.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli() + restStartMin * 60_000L
        val restMs = (s.restHours * 3_600_000L).toLong() + (wobble * 15 * 60_000L).toLong()
        fun v(x: Int) = (x * (1 + 0.08 * wobble)).toInt().coerceAtLeast(0)
        val hours = MutableList(24) { h -> if (h in 8..22) v(s.screen) / 15 else 0 }.also { it[19] = s.quietHourFilled; if (s.late > 0) it[23] = minOf(59, v(s.late)) }
        return LifeDay(
            day = d, coverage = 1f, screenMs = v(s.screen) * 60_000L, unlocks = v(s.checks) + 10, checks = v(s.checks), switches = v(s.switches),
            repeatedRuns = v(s.repeated), longestFocusMs = v(s.focus) * 60_000L, focusStretches = if (s.focus >= 25) 1 + s.focus / 60 else 0,
            lateNightMs = v(s.late) * 60_000L, firstUseMin = 7 * 60 + (wobble * 20).toInt(), lastUseMin = 22 * 60 + (wobble * 30).toInt(),
            restStart = restStart, restEnd = restStart + restMs, restMs = restMs, awayMs = v(s.away) * 60_000L, longestAwayMs = v(s.away) * 60_000L / 3,
            domainMinutes = mapOf(Domain.WORK to v(s.work), Domain.RELATIONSHIPS to v(s.rel), Domain.DIGITAL to v(s.play), Domain.LEARNING to v(s.learn),
                Domain.PERSONAL to 10, Domain.CREATION to 5),
            notifSurfaced = 30, notifHeld = 60, steps = v(s.steps), activeMin = v(s.steps) / 100, hourScreenMin = hours,
        )
    }

    fun days(kind: Kind, end: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<LifeDay> {
        val scenario: List<Shape> = when (kind) {
            Kind.RESTORATIVE -> List(7) { RESTFUL }
            Kind.FRAGMENTED -> List(7) { SCATTERED }
            Kind.WORK_HEAVY -> List(7) { WORKING }
            Kind.RECOVERY -> List(7) { SCATTERED } + List(7) { RESTFUL }
        }
        val all = List(28) { USUAL } + scenario
        val start = end.minusDays(all.size.toLong() - 1)
        return all.mapIndexed { i, s -> day(start.plusDays(i.toLong()), s, i, zone) }
    }

    /** Replays the engine day by day (as the repository does), so slow parts move as they would. */
    fun states(kind: Kind, end: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<LifeReading> {
        val days = days(kind, end, zone)
        var prev: LifeState? = null
        return days.map { d -> LifeStateEngine.read(days, d.day, zone, prev, usageAccess = true, notificationsOnly = false).also { prev = it.state } }
    }
}
