package com.riyo.app.domain.engine.dio.dial

import com.riyo.app.domain.engine.dio.world.DioWorld
import java.time.ZoneId

/*
 * DIO DAY DIAL (PROTOTYPE ONLY; owner request 16-17 Oct 2026, "a unique design, never seen before").
 *
 * DIO's day as a 24 hour clock face. THE CONTRACT BETWEEN THE FOUR BUILD STREAMS: change a field here only with Master.
 *
 *  - ANGLE IS REAL TIME of the current local calendar day: midnight at the top, noon at the bottom, clockwise. `hour` is a
 *    local hour-of-day in [0, 24) (14.5 = 2:30 pm). Nothing else is ever encoded in the angle.
 *  - DISTANCE FROM THE CENTRE is how much a situation needs the user: inner = NEEDS_YOU, middle = ON_ITS_WAY, outer = SETTLED.
 *  - An arc runs from when Riyo first saw the situation (clipped to 0 when it began before today) to now (open) or to when it
 *    settled. Dots on it are moments (a notification or a stage change). Dashed ahead of "now" = a due or expected time today.
 *  - FOG: hours Riyo could not observe. Hatched, across every band. A gap is NEVER drawn as quiet.
 *  - LAST LOOKED: the warm wedge from the user's last look to now ("what changed"); it empties once they look.
 *
 * Honesty rules (CLAUDE.md of riyo-ios applies to the idea, Android contracts to the code): real data only; no volume ranking;
 * UNKNOWN is never drawn as needs-you; no scores, streaks or engagement; no content (message text) in anything here.
 */

/** Inner to outer. */
enum class DialBand { NEEDS_YOU, ON_ITS_WAY, SETTLED }

/** Colour role; the UI maps these to Riyo tokens (amber, coral, teal, sand). */
enum class DialTone { AMBER, CORAL, TEAL, SAND }

/** A dot on an arc: a notification or a stage change. [label] is a short, content-free phrase ("Shipped"), may be empty. */
data class DialMoment(val hour: Float, val label: String = "")

data class DialArc(
    /** The DioSituation id; stable across recomputation. */
    val id: String,
    val title: String,
    val band: DialBand,
    /** 0-based lane inside the band, assigned deterministically so arcs of one band never overlap on a lane. */
    val lane: Int,
    /** Start hour, 0f when it began before today (then [continuesFromYesterday] is true). */
    val fromHour: Float,
    val continuesFromYesterday: Boolean,
    /** End hour: now for open situations, the settle time for settled ones. */
    val toHour: Float,
    /** A due or expected time later today, null if none or not today. Drawn dashed from now to here. */
    val dueHour: Float?,
    /** Past moments today, ascending. */
    val moments: List<DialMoment>,
    /** Future moments today (a meeting at 4:30 pm, a boarding call), ascending. Hollow dots. */
    val aheadMoments: List<DialMoment>,
    /** One honest line, e.g. "Due today, 11:59 pm" or "Appears to be trying to reach you". */
    val statusLine: String,
    val tone: DialTone,
    /** True when part of this situation fell inside fog (Riyo may be missing steps). */
    val partiallyObserved: Boolean,
)

data class DialFog(val fromHour: Float, val toHour: Float)

data class DialSpec(
    /** Start of the dial's day (local midnight) in epoch millis; [nowHour] is relative to it. */
    val dayStartMillis: Long,
    val nowHour: Float,
    /** Null when the user has never left DIO (no wedge). */
    val lastLookedHour: Float?,
    val fog: List<DialFog>,
    val arcs: List<DialArc>,
    /** The hero sentence, e.g. "Three things need you." Counts only real situations; hedged where Riyo can't be sure. */
    val headline: String,
    /** The second line, which states the fog honestly when there is any. */
    val subline: String,
) {
    val needsYou: List<DialArc> get() = arcs.filter { it.band == DialBand.NEEDS_YOU }
    val onItsWay: List<DialArc> get() = arcs.filter { it.band == DialBand.ON_ITS_WAY }
    val settled: List<DialArc> get() = arcs.filter { it.band == DialBand.SETTLED }

    companion object {
        val EMPTY = DialSpec(0L, 0f, null, emptyList(), emptyList(), "", "")
    }
}

/**
 * STREAM A OWNS THIS (stub on the base branch): a pure, deterministic projection of the existing DioWorld.
 * [now] is epoch millis; [zone] decides "today". No clock, no I/O, no Android types.
 */
object DialModel {
    fun project(world: DioWorld, now: Long, zone: ZoneId): DialSpec = DialSpec.EMPTY
}
