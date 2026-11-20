package com.riyo.app.domain.life

import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventThread
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * TRIO SCENE — what the living tree shows for a range, as data (the renderer draws only this).
 *
 * - LEAF CLUSTERS are periods of your life: a day (Day/Week/Month), a week (Year), a month (Life).
 *   Their colour is what that period was like (descriptive, never a grade), their size how many areas
 *   of life it touched, and the current one is brighter. OBSERVED from Srio's measured days.
 * - CRYSTALS are key moments: moments you kept in Lio (CONFIRMED; no People data, RIO contract v2.0 #43).
 *   S6c (X11-1): Tio reads no Dio notification rows, so the app passes no finished real-world events; the
 *   [TrioScenes.of] events input is kept (owner's ruling) and stays empty in the app. S6a: Lio's open
 *   questions are not an input either.
 * - ROOTS are your rhythm's steadiness; the POND your estimated rest window against your usual.
 * Nothing is invented: with no data the tree is still drawn, bare and calm.
 */

/** What a period was like. Descriptive states, not grades: no state is better than another. */
enum class LeafState(val label: String, val meaning: String) {
    NORMAL("Normal day", "Close to your usual rhythm."),
    IMPORTANT("Important events", "A moment you kept in Lio."),
    HIGH_ATTENTION("More phone time", "More phone use, or more short checks, than your usual."),
    CALM("Quieter phone", "Less phone use, or longer stretches without a check, than your usual."),
    LOW_ACTIVITY("Less activity", "Little was measured, or a lighter day."),
}

/** One cluster of leaves: one period. [size] 0.6–1.3 (how many areas of life it touched). */
data class LeafCluster(
    val key: String,
    val from: LocalDate,
    val to: LocalDate,
    val state: LeafState,
    val size: Float,
    val current: Boolean,
    /** Which life area it grew from (the branch it hangs on), when known. */
    val domain: Domain?,
)

enum class CrystalHue { CYAN, BLUE, GOLD, PINK }

data class Crystal(val id: String, val day: LocalDate, val label: String, val hue: CrystalHue, val provenance: Provenance)

data class TrioScene(
    val zoom: LifeZoom,
    val clusters: List<LeafCluster>,
    val crystals: List<Crystal>,
    /** 0..1 steadiness of your rhythm (roots), null = not measured yet. */
    val roots: Float?,
    /** 0..1 rest window against your usual (the light along the roots), null = not measured yet. */
    val rest: Float?,
    val mood: TreeMood,
    /** 0..1 how far the tree has grown: days Riyo has known you (full at about [TrioScenes.FULL_DAYS]). Never shrinks for a hard week. */
    val growth: Float = 1f,
    /** Days Riyo has some measurement for (Srio, Health Connect or steps). */
    val daysKnown: Int = 0,
)

object TrioScenes {
    private const val MAX_CRYSTALS = 9
    /** The tree is fully grown after about three months of days with Riyo. */
    const val FULL_DAYS = 90

    /** The leaf state of a measured day. A kept moment or a finished event that day makes it IMPORTANT. */
    fun stateOf(day: LifeDay?, state: LifeState?, important: Boolean): LeafState = when {
        important -> LeafState.IMPORTANT
        day == null || !day.measured || state?.leaf == null -> LeafState.LOW_ACTIVITY
        else -> when (state.leaf) {
            LeafType.FRAGMENTED, LeafType.DIGITALLY_FULL -> LeafState.HIGH_ATTENTION
            LeafType.FOCUSED, LeafType.RECOVERY -> LeafState.CALM
            else -> LeafState.NORMAL
        }
    }

    /** How many areas of life the day touched (10+ minutes each), as a leaf size. Never "better". */
    fun sizeOf(days: List<LifeDay>): Float {
        val areas = days.flatMap { d -> d.domainMinutes.filterValues { it >= 10 }.keys }.toSet().size +
            (if (days.any { (it.steps ?: 0) >= 2000 }) 1 else 0)
        return 0.6f + 0.7f * (areas.coerceAtMost(7) / 7f)
    }

    private fun mostLived(days: List<LifeDay>): Domain? =
        days.flatMap { it.domainMinutes.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }.maxByOrNull { it.value }?.key

    /** Finished real-world events worth a crystal (not every ride or meal: routine isn't a key moment). */
    private val KEY_KINDS = setOf(EventKind.TRAVEL, EventKind.STAY, EventKind.DELIVERY, EventKind.APPLICATION, EventKind.SERVICE, EventKind.RETURN)

    fun of(
        zoom: LifeZoom,
        today: LocalDate,
        zone: ZoneId,
        reading: LifeReading?,
        states: List<LifeState>,
        days: List<LifeDay>,
        lights: List<LifeLight>,
        events: List<EventThread> = emptyList(),
    ): TrioScene {
        val from = zoom.days?.let { today.minusDays(it - 1) } ?: (days.minOfOrNull { it.day } ?: today)
        fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val finished = events.filter { it.isSettled && it.kind in KEY_KINDS }.map { it to dayOf(it.latest.postedAt) }.filter { (_, d) -> d in from..today }
        val importantDays = (lights.filter { it.provenance == Provenance.CONFIRMED }.map { it.day } + finished.map { it.second }).toSet()
        val byDay = days.associateBy { it.day }
        val stateByDay = states.associateBy { it.day }

        // The period a cluster stands for: a day up to Month, a week in Year, a month in Life.
        val unit = when (zoom) { LifeZoom.YEAR -> 7L; LifeZoom.LIFE -> 30L; else -> 1L }
        val count = (ChronoUnit.DAYS.between(from, today) / unit + 1).toInt().coerceIn(1, 60)
        val clusters = (0 until count).map { i ->
            val end = today.minusDays(i * unit)
            val start = end.minusDays(unit - 1).let { if (it < from) from else it }
            val span = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.toList()
            val spanDays = span.mapNotNull { byDay[it] }
            // The period's state: important if anything was kept; else what most of its measured days were.
            val st = if (span.any { it in importantDays }) LeafState.IMPORTANT
                else span.map { stateOf(byDay[it], stateByDay[it], false) }.filter { it != LeafState.LOW_ACTIVITY }
                    .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: LeafState.LOW_ACTIVITY
            LeafCluster("$zoom:$start", start, end, st, sizeOf(spanDays), current = today in span, domain = mostLived(spanDays))
        }.reversed()

        val crystals = (lights.map { l ->
            Crystal(l.id, l.day, l.label, hueOf(l.kind), l.provenance)
        } + finished.map { (t, d) ->
            Crystal("ev:${t.key}", d, "${t.kind.label} · ${t.stage.label}", if (t.kind == EventKind.TRAVEL || t.kind == EventKind.STAY) CrystalHue.BLUE else CrystalHue.GOLD, Provenance.OBSERVED)
        }).sortedByDescending { it.day }.take(MAX_CRYSTALS)

        val s = reading?.state
        val known = days.count { it.coverage > 0f || it.restMs != null || it.steps != null || it.exerciseMin != null }
        return TrioScene(zoom, clusters, crystals, roots = s?.root, rest = s?.water, mood = TrioView.mood(reading),
            growth = (known / FULL_DAYS.toFloat()).coerceIn(0f, 1f), daysKnown = known)
    }

    fun hueOf(k: LightKind): CrystalHue = when (k) {
        LightKind.CONNECTION, LightKind.FAMILY, LightKind.CELEBRATION -> CrystalHue.PINK
        LightKind.WORK, LightKind.ACHIEVEMENT, LightKind.LEARNING, LightKind.CREATIVITY -> CrystalHue.GOLD
        LightKind.EXPLORATION -> CrystalHue.BLUE
        LightKind.HEALTH, LightKind.REST, LightKind.EXPERIENCE -> CrystalHue.CYAN
    }
}
