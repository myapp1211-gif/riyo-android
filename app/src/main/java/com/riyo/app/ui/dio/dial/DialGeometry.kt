package com.riyo.app.ui.dio.dial

import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** A point in dial units (y grows downward, like a canvas). */
data class DialPoint(val x: Float, val y: Float)

/**
 * DIO DAY DIAL geometry (PROTOTYPE ONLY). Pure maths, no Compose, no Android: unit-tested in DialGeometryTest.
 *
 * Everything is in DIAL UNITS: the dial's centre is (0, 0), the outer lane circle is [OUTER] = 130 units, and the canvas scales
 * units to pixels. Angle is real time: hour 0 at the top, clockwise, 24 h per turn (the mockup generator's exact geometry).
 */
object DialGeometry {
    const val OUTER = 130f
    /** The now hand starts here; the centre hole (nothing drawn, nothing tappable) is inside it. */
    const val HAND_START = 40f
    const val HAND_END = 133f
    const val GUIDE_INNER = 44f
    const val TICK_FROM = 134f
    const val TICK_MINOR_TO = 137f
    const val TICK_MAJOR_TO = 142f
    const val LABEL_RADIUS = 155f
    /** Half the extent the canvas must show: labels at 155 plus room for their height. */
    const val EXTENT = 168f
    val GUIDES = floatArrayOf(44f, 77f, 108f, 130f)

    /** Inner and outer radius of a band; lanes live strictly inside it. */
    fun bandInner(band: DialBand): Float = when (band) { DialBand.NEEDS_YOU -> 44f; DialBand.ON_ITS_WAY -> 77f; DialBand.SETTLED -> 108f }
    fun bandOuter(band: DialBand): Float = when (band) { DialBand.NEEDS_YOU -> 77f; DialBand.ON_ITS_WAY -> 108f; DialBand.SETTLED -> 130f }
    /** Lane spacing at rest (units): 10 for the two inner bands (50/60/70, 84/93/102), 6 for the settled band (114/120/126). */
    private fun restSpacing(band: DialBand): Float = if (band == DialBand.SETTLED) 6f else 10f
    /** Stroke width at rest (units): 4.4 needs you, 3.4 on its way, 2.4 settled. */
    private fun restWidth(band: DialBand): Float = when (band) { DialBand.NEEDS_YOU -> 4.4f; DialBand.ON_ITS_WAY -> 3.4f; DialBand.SETTLED -> 2.4f }
    private const val BAND_MARGIN = 5.5f

    fun hourToAngleRad(hour: Float): Float = hour / 24f * 2f * PI.toFloat()
    /** Compose/Android canvas degrees (0 = 3 o'clock, clockwise) for an hour: the top of the dial is -90. */
    fun hourToCanvasDeg(hour: Float): Float = hour / 24f * 360f - 90f
    fun sweepDeg(fromHour: Float, toHour: Float): Float = (toHour - fromHour) / 24f * 360f
    /** The SVG large-arc flag of the generator: true when the span is more than half a day. */
    fun isLargeArc(fromHour: Float, toHour: Float): Boolean = (toHour - fromHour) / 24f > 0.5f

    /** Point at [hour] on a circle of [radius] units. */
    fun pointAt(hour: Float, radius: Float): DialPoint {
        val a = hourToAngleRad(hour)
        return DialPoint(radius * sin(a), -radius * cos(a))
    }

    /** The hour (0 until 24) of a point; the inverse of [pointAt]. */
    fun hourOf(x: Float, y: Float): Float {
        var a = atan2(x, -y)                       // 0 at the top, clockwise
        if (a < 0f) a += 2f * PI.toFloat()
        return a / (2f * PI.toFloat()) * 24f
    }

    fun radiusOf(x: Float, y: Float): Float = hypot(x, y)

    /** The now hand: from [HAND_START] to [HAND_END]. */
    fun handStart(nowHour: Float): DialPoint = pointAt(nowHour, HAND_START)
    fun handEnd(nowHour: Float): DialPoint = pointAt(nowHour, HAND_END)

    /**
     * Radius of a lane. [laneCount] lanes (1..n) are centred in the band at the resting spacing, and the spacing shrinks so
     * that all of them stay inside the band with a margin, however many there are. [lane] is clamped into 0 until [laneCount].
     */
    fun laneRadius(band: DialBand, lane: Int, laneCount: Int): Float {
        val n = laneCount.coerceAtLeast(1)
        val i = lane.coerceIn(0, n - 1)
        val lo = bandInner(band) + BAND_MARGIN
        val hi = bandOuter(band) - BAND_MARGIN
        val mid = (lo + hi) / 2f
        if (n == 1) return mid
        val spacing = min(restSpacing(band), (hi - lo) / (n - 1))
        return mid + (i - (n - 1) / 2f) * spacing
    }

    /** Lane spacing actually used for [laneCount] lanes. */
    fun laneSpacing(band: DialBand, laneCount: Int): Float {
        val n = laneCount.coerceAtLeast(1)
        if (n == 1) return restSpacing(band)
        return min(restSpacing(band), (bandOuter(band) - bandInner(band) - 2 * BAND_MARGIN) / (n - 1))
    }

    /** Stroke width of an arc, shrunk when crowded so neighbouring lanes never touch. [selected] makes it thicker. */
    fun strokeWidth(band: DialBand, laneCount: Int, selected: Boolean): Float {
        val base = restWidth(band)
        val fit = if (laneCount <= 1) base else min(base, laneSpacing(band, laneCount) * 0.7f)
        return if (selected) fit * 1.36f else fit
    }

    /** Lane counts per band of a spec (the highest lane + 1, at least 1). Index = DialBand ordinal. */
    fun laneCounts(spec: DialSpec): IntArray {
        val out = IntArray(3) { 1 }
        for (a in spec.arcs) out[a.band.ordinal] = maxOf(out[a.band.ordinal], a.lane + 1)
        return out
    }

    /** Degrees to hours. */
    fun degToHours(deg: Float): Float = deg / 360f * 24f

    /** Fog windows narrower than this are drawn this wide (4.5 degrees = 18 minutes) (centred on the real window) so any gap is findable. */
    const val MIN_FOG_DEG = 4.5f
    /** Arcs shorter than this are drawn this long, so a situation first seen minutes ago still reads as a pill. */
    const val MIN_ARC_DEG = 2.5f
    /** Dots on one arc closer than this merge into one. */
    const val CLUSTER_DEG = 3f

    /**
     * The span a fog window is DRAWN with: the real window when it is at least [minDeg] wide, otherwise [minDeg] centred on it
     * (shifted to stay inside the day). Wider windows are never altered, so the hatch stays honest.
     */
    fun fogSpan(from: Float, to: Float, nowHour: Float = 24f, minDeg: Float = MIN_FOG_DEG): Pair<Float, Float> {
        val minH = degToHours(minDeg)
        if (to - from >= minH) return from to to
        val c = (from + to) / 2f
        var lo = c - minH / 2f
        var hi = c + minH / 2f
        // A window that has already ended is never drawn past now: it is anchored at now instead of centred ahead of it.
        if (hi > nowHour && to <= nowHour + 0.001f) { hi = nowHour; lo = hi - minH }
        if (lo < 0f) { hi -= lo; lo = 0f }
        if (hi > 24f) { lo -= hi - 24f; hi = 24f }
        return lo to hi
    }

    /**
     * The same rule for a horizontal day bar (the ribbon): the span as FRACTIONS of the bar (0..1) where [minFraction] is the
     * smallest visible width as a fraction of the day (e.g. 3 degrees = 3/360). Never past now; wider windows unchanged.
     */
    fun fogSpanOnBar(fromHour: Float, toHour: Float, nowHour: Float, minFraction: Float): Pair<Float, Float> {
        val (lo, hi) = fogSpan(fromHour, toHour, nowHour, minFraction * 360f)
        return (lo / 24f) to (hi / 24f)
    }

    /** A marker on the dial (a head or a moment dot) for radial separation. [key] identifies the arc it belongs to. */
    data class Marker(val key: Int, val hour: Float, val radius: Float)

    const val SEPARATE_DEG = 4f
    const val MIN_MARKER_GAP = 7f
    const val MAX_NUDGE = 3f

    /**
     * Radial nudges (units, + = outward) for markers of DIFFERENT arcs that sit within [SEPARATE_DEG] of each other and closer
     * than [MIN_MARKER_GAP] in radius: each pair is pushed apart by half the shortfall, at most [MAX_NUDGE] per marker. Only
     * dots move, never an arc. Deterministic (stable order by hour, radius, key); markers of one arc never move each other.
     */
    fun separateMarkers(markers: List<Marker>): FloatArray {
        val nudge = FloatArray(markers.size)
        val order = markers.indices.sortedWith(compareBy({ markers[it].hour }, { markers[it].radius }, { markers[it].key }, { it }))
        val gapH = degToHours(SEPARATE_DEG)
        for (ai in order.indices) for (bi in ai + 1 until order.size) {
            val a = order[ai]; val b = order[bi]
            val ma = markers[a]; val mb = markers[b]
            if (mb.hour - ma.hour >= gapH) break
            if (ma.key == mb.key) continue
            val lowIsA = ma.radius + nudge[a] <= mb.radius + nudge[b]
            val lo = if (lowIsA) a else b
            val hi = if (lowIsA) b else a
            val gap = (markers[hi].radius + nudge[hi]) - (markers[lo].radius + nudge[lo])
            if (gap < MIN_MARKER_GAP) {
                val push = (MIN_MARKER_GAP - gap) / 2f
                nudge[hi] = (nudge[hi] + push).coerceAtMost(MAX_NUDGE)
                nudge[lo] = (nudge[lo] - push).coerceAtLeast(-MAX_NUDGE)
            }
        }
        return nudge
    }

    /** Fog windows shorter than this many minutes also get the big rim marker. */
    const val SHORT_FOG_MIN = 20f
    /** The marker keeps at least this far from the now hand's head. */
    const val MARKER_CLEAR_DEG = 5f
    /** ...and is nudged at most this far from the real centre. */
    const val MARKER_MAX_NUDGE_DEG = 6f
    const val MARKER_TIP = 134f
    const val MARKER_BASE = 146f
    const val MARKER_HALF_WIDTH = 4.5f
    /** Labels sit at [LABEL_RADIUS]; anything on the rim must stay inside this radius where it is near a label. */
    const val LABEL_BOX_INNER = 148f
    const val LABEL_HOURS_NEAR = 0.5f          // hours either side of 0/6/12/18 (7.5 degrees)

    /** Rim marker of a short fog window: where its triangle points ([markerHour]) and the true centre ([centreHour]). */
    data class FogMarker(val centreHour: Float, val markerHour: Float) {
        val hasLeader: Boolean get() = abs(markerHour - centreHour) > 0.0005f
    }

    /**
     * The big rim marker for a fog window shorter than [SHORT_FOG_MIN], else null (a wide hatch is findable by itself). When the
     * centre is within [MARKER_CLEAR_DEG] of now the marker is moved towards earlier hours, so it clears the hand's head by
     * [MARKER_CLEAR_DEG], never more than [MARKER_MAX_NUDGE_DEG] from the true centre (the leader line joins them).
     */
    fun fogMarker(from: Float, to: Float, nowHour: Float): FogMarker? {
        if ((to - from) * 60f >= SHORT_FOG_MIN) return null
        val c = fogCentre(from, to)
        val clear = degToHours(MARKER_CLEAR_DEG)
        val m = if (abs(nowHour - c) >= clear) c else maxOf(nowHour - clear, c - degToHours(MARKER_MAX_NUDGE_DEG)).coerceAtLeast(0f)
        return FogMarker(c, m)
    }

    /** Neighbouring rim markers keep at least this many degrees between their tips (a marker is about 3.6 degrees wide). */
    const val MARKER_SEPARATION_DEG = 7f
    /** ...by moving each at most this far from its own true centre (the leader line still joins it to the gap). */
    const val MARKER_MAX_SEPARATION_NUDGE_DEG = 14f

    /**
     * Rim markers of gaps that are close together would overlap into one cluster. Pushes neighbours apart (half the
     * shortfall each, at most [MARKER_MAX_SEPARATION_NUDGE_DEG] from the true centre, kept inside the day) so each stays its
     * own triangle. Deterministic; the result is in the order given; a marker far from the others is returned unchanged.
     */
    fun separateFogMarkers(markers: List<FogMarker>): List<FogMarker> {
        if (markers.size < 2) return markers
        val sep = degToHours(MARKER_SEPARATION_DEG)
        val maxMove = degToHours(MARKER_MAX_SEPARATION_NUDGE_DEG)
        val order = markers.indices.sortedWith(compareBy({ markers[it].markerHour }, { markers[it].centreHour }, { it }))
        // Clusters of neighbours that would touch are laid out evenly, centred on where they were (pool adjacent violators).
        class Cluster(val members: MutableList<Int>) {
            fun start(): Float = members.indices.map { markers[members[it]].markerHour - it * sep }.average().toFloat()
            fun end(): Float = start() + (members.size - 1) * sep
        }
        val clusters = ArrayList<Cluster>()
        for (i in order) {
            clusters.add(Cluster(mutableListOf(i)))
            while (clusters.size > 1 && clusters[clusters.size - 2].end() + sep > clusters.last().start() + 1e-6f) {
                val top = clusters.removeAt(clusters.size - 1)
                clusters.last().members.addAll(top.members)
            }
        }
        val pos = FloatArray(markers.size) { markers[it].markerHour }
        for (c in clusters) if (c.members.size > 1) {
            val x = c.start()
            c.members.forEachIndexed { k, i ->
                val centre = markers[i].centreHour
                pos[i] = (x + k * sep).coerceIn(maxOf(0f, centre - maxMove), minOf(MAX_MARKER_HOUR, centre + maxMove))
            }
        }
        return markers.mapIndexed { i, m -> if (pos[i] == m.markerHour) m else FogMarker(m.centreHour, pos[i]) }
    }
    private const val MAX_MARKER_HOUR = 23.99f

    private fun nearLabel(hour: Float): Boolean = listOf(0f, 6f, 12f, 18f, 24f).any { abs(hour - it) < LABEL_HOURS_NEAR }

    /** Radius of the small dot outside a fog notch: 150.5, but pulled inside the label boxes' radius near 12a/6a/12p/6p. */
    fun fogDotRadius(hour: Float): Float = if (nearLabel(hour)) 144.5f else 150.5f

    /** The three corners of the rim marker's triangle (tip inward at 134, base at 146), in dial units. */
    fun markerTriangle(markerHour: Float): List<DialPoint> {
        val tip = pointAt(markerHour, MARKER_TIP)
        val base = pointAt(markerHour, MARKER_BASE)
        val a = hourToAngleRad(markerHour)
        val tx = cos(a); val ty = sin(a)
        return listOf(tip, DialPoint(base.x + tx * MARKER_HALF_WIDTH, base.y + ty * MARKER_HALF_WIDTH), DialPoint(base.x - tx * MARKER_HALF_WIDTH, base.y - ty * MARKER_HALF_WIDTH))
    }

    const val BURST_MAX = 4
    const val BURST_DEG = 15f

    /**
     * Collapses a burst: when more than [BURST_MAX] dots fall inside [BURST_DEG] (counted from the first dot of the run), the
     * first and last real dots are kept and everything between them becomes ONE dot carrying the sum of their counts (drawn with a
     * count ring). Deterministic; the data is untouched, only what is drawn.
     */
    fun collapseDots(dots: List<DotCluster>): List<DotCluster> {
        val sorted = dots.sortedBy { it.hour }
        val win = degToHours(BURST_DEG)
        val out = ArrayList<DotCluster>()
        var i = 0
        while (i < sorted.size) {
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1].hour - sorted[i].hour <= win) j++
            if (j - i + 1 > BURST_MAX) {
                val mid = sorted.subList(i + 1, j)
                out += sorted[i]
                out += DotCluster(mid.map { it.hour }.average().toFloat(), mid.sumOf { it.count })
                out += sorted[j]
                i = j + 1
            } else { out += sorted[i]; i++ }
        }
        return out
    }

    /** Where the rim notch of a fog window sits: the centre of the real window. */
    fun fogCentre(from: Float, to: Float): Float = (from + to) / 2f

    /** An arc is open when it is not settled and still ends at "now". */
    fun isOpen(arc: DialArc, nowHour: Float): Boolean = arc.band != DialBand.SETTLED && abs(arc.toHour - nowHour) < 0.02f

    /**
     * The span an arc is DRAWN with: the real span, or at least [minDeg] long. An open arc is extended backwards so it still
     * ends exactly at now; a settled one is centred on its real span. Kept inside 0..24.
     */
    fun arcSpan(from: Float, to: Float, open: Boolean, minDeg: Float = MIN_ARC_DEG): Pair<Float, Float> {
        val a = minOf(from, to)
        val b = maxOf(from, to)
        val minH = degToHours(minDeg)
        if (b - a >= minH) return a to b
        var lo: Float
        var hi: Float
        if (open) { hi = b; lo = b - minH } else { val c = (a + b) / 2f; lo = c - minH / 2f; hi = c + minH / 2f }
        if (lo < 0f) { hi -= lo; lo = 0f }
        if (hi > 24f) { lo -= hi - 24f; hi = 24f }
        return lo to hi
    }

    /** A drawn dot standing for [count] moments at [hour] (their mean). */
    data class DotCluster(val hour: Float, val count: Int)

    /**
     * Merges dots closer than [gapDeg] into one, deterministically (sorted, greedy from each cluster's first member, mean hour).
     * Clusters of one are single dots.
     */
    fun clusterDots(hours: List<Float>, gapDeg: Float = CLUSTER_DEG): List<DotCluster> {
        if (hours.isEmpty()) return emptyList()
        val gap = degToHours(gapDeg)
        val out = ArrayList<DotCluster>()
        var start = 0f
        var sum = 0f
        var n = 0
        for (h in hours.sorted()) {
            if (n > 0 && h - start >= gap) { out += DotCluster(sum / n, n); n = 0; sum = 0f }
            if (n == 0) start = h
            sum += h; n++
        }
        out += DotCluster(sum / n, n)
        return out
    }

    private fun spanDistance(from: Float, to: Float, r: Float, x: Float, y: Float): Float {
        val h = hourOf(x, y)
        if (h in from..to) return abs(radiusOf(x, y) - r)
        val a = pointAt(from, r)
        val b = pointAt(to, r)
        return min(hypot(x - a.x, y - a.y), hypot(x - b.x, y - b.y))
    }

    private fun pointDistance(hour: Float, r: Float, x: Float, y: Float): Float {
        val p = pointAt(hour, r)
        return hypot(x - p.x, y - p.y)
    }

    /**
     * Smallest distance (units) from the point to anything of the arc that belongs to it: its drawn span (with the minimum
     * length), the dashed run from now to its due time, the due dot and its ahead dots.
     */
    fun distanceToArc(arc: DialArc, laneCount: Int, nowHour: Float, x: Float, y: Float): Float {
        val r = laneRadius(arc.band, arc.lane, laneCount)
        val (from, to) = arcSpan(arc.fromHour, arc.toHour, isOpen(arc, nowHour))
        var d = spanDistance(from, to, r, x, y)
        val due = arc.dueHour
        if (due != null && due > nowHour) {
            d = min(d, spanDistance(nowHour, due, r, x, y))
            d = min(d, pointDistance(due, r, x, y))
        }
        for (m in arc.aheadMoments) d = min(d, pointDistance(m.hour, r, x, y))
        return d
    }

    /**
     * Which arc a tap at ([x], [y]) (dial units, centre = 0,0) hits: the nearest arc within [toleranceUnits] (callers pass at
     * least 24 dp converted to units), or null for empty space, the centre hole and anything outside the dial.
     */
    fun hitTest(spec: DialSpec, x: Float, y: Float, toleranceUnits: Float): String? {
        val r = radiusOf(x, y)
        if (r < HAND_START || r > TICK_MAJOR_TO + toleranceUnits) return null
        val counts = laneCounts(spec)
        var best: String? = null
        var bestD = Float.MAX_VALUE
        for (arc in spec.arcs) {
            val d = distanceToArc(arc, counts[arc.band.ordinal], spec.nowHour, x, y)
            if (d <= toleranceUnits && d < bestD) { bestD = d; best = arc.id }
        }
        return best
    }
}
