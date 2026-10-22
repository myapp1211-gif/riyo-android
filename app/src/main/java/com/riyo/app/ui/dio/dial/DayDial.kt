package com.riyo.app.ui.dio.dial

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoTheme
import kotlin.math.min

/*
 * DIO DAY DIAL: the drawn dial. STREAM B OWNS THIS FILE. See DialSpec.kt for what every mark means.
 *
 * Contract for the screens (Stream C): a square, fills the width it is given, no internal scrolling, no continuous animation
 * (redraw only when [spec] or [selectedId] changes; the "now" hand may move once a minute because [spec] changes).
 * [selectedId] highlights one arc (full strength, thicker) and dims the others; null = all at rest. A tap on an arc or
 * its head calls [onSelect] with its id; a tap elsewhere calls [onSelect] with null.
 * Accessibility: the canvas is decorative (the list below it is the accessible surface), so it exposes ONE semantics node
 * with [contentDescription], a plain sentence the screen supplies; it must not be focusable per arc.
 *
 * Colours come from Riyo's tokens only (sun/coral/teal/sand, text and background), so it follows light and dark. The dial
 * draws no centre text; the screen may overlay its own.
 */
@Composable
fun DayDial(
    spec: DialSpec,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = RiyoTheme.colors
    val scene = remember(spec) { DialScene.build(spec) }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val base = MaterialTheme.typography.labelSmall
    val capped = min(density.fontScale, MAX_LABEL_FONT_SCALE) / density.fontScale
    val labelStyle = remember(base, capped) { base.copy(fontSize = (base.fontSize.value * capped).sp, color = Color.Unspecified) }
    val labels = remember(measurer, labelStyle, density) { DialScene.measureLabels(measurer, labelStyle) }
    val currentSpec by rememberUpdatedState(spec)
    val currentOnSelect by rememberUpdatedState(onSelect)

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { this.contentDescription = contentDescription }
            .pointerInput(Unit) {
                // Only a tap is ours. A drag (a vertical swipe that starts on the dial) is never consumed here, so the page scrolls.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = viewConfiguration.touchSlop
                    var tap = true
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed || (change.position - down.position).getDistance() > slop) tap = false
                        if (!change.pressed) {
                            if (tap) {
                                change.consume()
                                val p = change.position
                                val unit = size.width / 2f / DialGeometry.EXTENT
                                val tol = TAP_TOLERANCE_DP * density.density / unit
                                val x = (p.x - size.width / 2f) / unit
                                val y = (p.y - size.height / 2f) / unit
                                currentOnSelect(DialGeometry.hitTest(currentSpec, x, y, tol))
                            }
                            break
                        }
                        if (!tap) break
                    }
                }
            },
    ) {
        drawDial(scene, selectedId, colors, labels)
    }
}

private const val TAP_TOLERANCE_DP = 24f
private const val MAX_LABEL_FONT_SCALE = 1.3f
private const val DIM_ALPHA = 0.35f
private const val FOG_NOTCH_TO = 147f

/** Everything that depends only on the spec, in dial units, built once per spec. */
internal class DialScene private constructor(
    val spec: DialSpec,
    /** Ordered outermost band first, so the inner (needs you) arcs draw on top. */
    val arcs: List<SceneArc>,
    val laneGuides: List<Float>,
    val fogPaths: List<Path>,
    /** Rim notch (inner, outer) at the centre of each fog window. */
    val fogNotches: List<Pair<Offset, Offset>>,
    /** A small dot just outside each notch. */
    val fogMarks: List<Offset>,
    /** Big rim triangles (and their leader lines) for short fog windows. */
    val fogTriangles: List<Pair<Path, Pair<Offset, Offset>?>>,
    val lastPath: Path?,
    val lastLine: Pair<Offset, Offset>?,
    val handStart: Offset,
    val handEnd: Offset,
) {
    class SceneArc(
        val arc: DialArc, val restWidth: Float, val selectedWidth: Float,
        val path: Path?, val dot: Offset?, val duePath: Path?, val dueDot: Offset?,
        val moments: List<Dot>, val ahead: List<Dot>, val head: Offset?,
    )

    class Dot(val at: Offset, val count: Int)

    companion object {
        private val LABELS = listOf(0 to "12a", 6 to "6a", 12 to "12p", 18 to "6p")

        /** Diagonal lines, 5 units apart, rotated 40 degrees, covering the dial; clipped to a fog sector when drawn. */
        val hatch: Path by lazy {
            val p = Path()
            val rot = Math.toRadians(40.0)
            val c = Math.cos(rot).toFloat()
            val s = Math.sin(rot).toFloat()
            var x = -140f
            while (x <= 140f) {
                p.moveTo(x * c + 140f * s, x * s - 140f * c)
                p.lineTo(x * c - 140f * s, x * s + 140f * c)
                x += 5f
            }
            p
        }

        fun sector(fromHour: Float, toHour: Float, r1: Float, r2: Float): Path {
            val sweep = DialGeometry.sweepDeg(fromHour, toHour)
            val start = DialGeometry.hourToCanvasDeg(fromHour)
            return Path().apply {
                arcTo(Rect(-r2, -r2, r2, r2), start, sweep, true)
                arcTo(Rect(-r1, -r1, r1, r1), start + sweep, -sweep, false)
                close()
            }
        }

        private fun arcPath(r: Float, from: Float, to: Float): Path? {
            val sweep = DialGeometry.sweepDeg(from, to)
            if (sweep < 0.05f) return null
            return Path().apply { arcTo(Rect(-r, -r, r, r), DialGeometry.hourToCanvasDeg(from), sweep, true) }
        }

        private fun dots(hours: List<Float>, r: Float): List<Dot> =
            DialGeometry.clusterDots(hours).map { Dot(off(it.hour, r), it.count) }

        private fun off(h: Float, r: Float): Offset = DialGeometry.pointAt(h, r).let { Offset(it.x, it.y) }

        fun build(spec: DialSpec): DialScene {
            val counts = DialGeometry.laneCounts(spec)
            val now = spec.nowHour
            // Pass 1: lanes, clusters and the markers (heads and dots) that may need to be pulled apart.
            class Pre(val a: DialArc, val n: Int, val r: Float, val span: Pair<Float, Float>, val open: Boolean,
                      val mom: List<DialGeometry.DotCluster>, val ahead: List<DialGeometry.DotCluster>)
            val pre = spec.arcs.map { a ->
                val n = counts[a.band.ordinal]
                val open = DialGeometry.isOpen(a, now)
                Pre(a, n, DialGeometry.laneRadius(a.band, a.lane, n), DialGeometry.arcSpan(a.fromHour, a.toHour, open), open,
                    DialGeometry.collapseDots(DialGeometry.clusterDots(a.moments.map { it.hour })), DialGeometry.clusterDots(a.aheadMoments.map { it.hour }))
            }
            val markers = ArrayList<DialGeometry.Marker>()
            // marker slots per arc: heads, moments, ahead (in this order), recorded as start indices
            val slot = IntArray(pre.size)
            pre.forEachIndexed { i, p ->
                slot[i] = markers.size
                if (p.open) markers += DialGeometry.Marker(i, p.span.second, p.r)
                p.mom.forEach { markers += DialGeometry.Marker(i, it.hour, p.r) }
                p.ahead.forEach { markers += DialGeometry.Marker(i, it.hour, p.r) }
            }
            val nudge = DialGeometry.separateMarkers(markers)
            val arcs = pre.mapIndexed { i, p ->
                val a = p.a
                var k = slot[i]
                val headNudge = if (p.open) nudge[k++] else 0f
                val moms = p.mom.map { Dot(off(it.hour, p.r + nudge[k++]), it.count) }
                val aheads = p.ahead.map { Dot(off(it.hour, p.r + nudge[k++]), it.count) }
                val (from, to) = p.span
                val due = a.dueHour?.takeIf { it > now }
                val path = arcPath(p.r, from, to)
                SceneArc(
                    arc = a,
                    restWidth = DialGeometry.strokeWidth(a.band, p.n, false),
                    selectedWidth = DialGeometry.strokeWidth(a.band, p.n, true),
                    path = path, dot = if (path == null) off(from, p.r) else null,
                    duePath = due?.let { arcPath(p.r, now, it) }, dueDot = due?.let { off(it, p.r) },
                    moments = moms, ahead = aheads,
                    head = if (p.open) off(to, p.r + headNudge) else null,
                )
            }
            val guides = DialBand.entries.flatMap { b -> (0 until counts[b.ordinal]).map { DialGeometry.laneRadius(b, it, counts[b.ordinal]) } }
            val fogWindows = spec.fog.filter { it.toHour > it.fromHour }
            val fog = fogWindows.map { f -> DialGeometry.fogSpan(f.fromHour, f.toHour, now).let { sector(it.first, it.second, DialGeometry.GUIDE_INNER, DialGeometry.OUTER) } }
            val notches = fogWindows.map { f -> DialGeometry.fogCentre(f.fromHour, f.toHour).let { off(it, DialGeometry.TICK_FROM) to off(it, FOG_NOTCH_TO) } }
            val marks = fogWindows.map { f -> DialGeometry.fogCentre(f.fromHour, f.toHour).let { off(it, DialGeometry.fogDotRadius(it)) } }
            val triangles = DialGeometry.separateFogMarkers(fogWindows.mapNotNull { f -> DialGeometry.fogMarker(f.fromHour, f.toHour, now) }).let { ms ->
                ms.map { m ->
                    run {
                    val t = DialGeometry.markerTriangle(m.markerHour)
                    val path = Path().apply { moveTo(t[0].x, t[0].y); lineTo(t[1].x, t[1].y); lineTo(t[2].x, t[2].y); close() }
                    path to (if (m.hasLeader) off(m.markerHour, DialGeometry.MARKER_TIP + 3f) to off(m.centreHour, DialGeometry.TICK_FROM) else null)
                    }
                }
            }
            val last = spec.lastLookedHour?.takeIf { it < now }
            val he = off(now, DialGeometry.HAND_END)
            return DialScene(
                spec, arcs.sortedByDescending { it.arc.band.ordinal }, guides, fog, notches, marks, triangles,
                last?.let { sector(it, now, DialGeometry.GUIDE_INNER, DialGeometry.OUTER) },
                last?.let { off(it, DialGeometry.GUIDE_INNER) to off(it, DialGeometry.TICK_FROM) },
                off(now, DialGeometry.HAND_START), he,
            )
        }

        fun measureLabels(m: TextMeasurer, style: TextStyle): List<Pair<Int, TextLayoutResult>> =
            LABELS.map { (h, t) -> h to m.measure(t, style) }
    }
}

private fun DrawScope.drawDial(scene: DialScene, selectedId: String?, c: RiyoColors, labels: List<Pair<Int, TextLayoutResult>>) {
    val unit = size.width / 2f / DialGeometry.EXTENT
    val ink = c.textPrimary
    val hasSel = selectedId != null && scene.arcs.any { it.arc.id == selectedId }

    withTransform({ translate(size.width / 2f, size.height / 2f); scale(unit, unit, Offset.Zero) }) {
        // guides
        for (g in DialGeometry.GUIDES) drawCircle(DialPalette.guide(c), g, Offset.Zero, style = Stroke(1f))
        for (g in scene.laneGuides) drawCircle(DialPalette.laneGuide(c), g, Offset.Zero, style = Stroke(1f))
        // last looked: the warm wedge, dashed edge
        scene.lastPath?.let { drawPath(it, DialPalette.wedgeFill(c)) }
        scene.lastLine?.let { (a, b) ->
            drawLine(DialPalette.wedgeEdge(c), a, b, 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 3f)))
        }
        // the now hand's line sits UNDER the fog so it never hides a gap that just ended
        drawLine(ink.copy(alpha = 0.9f), scene.handStart, scene.handEnd, 1.2f)
        // fog: faint fill, then diagonal hatch clipped to the sector. Never drawn as quiet.
        for (f in scene.fogPaths) {
            drawPath(f, DialPalette.fogFill(c))
            clipPath(f) { drawPath(DialScene.hatch, DialPalette.hatch(c), style = Stroke(1f)) }
        }
        // hour ticks
        for (h in 0 until 24) {
            val major = h % 6 == 0
            val a = DialGeometry.pointAt(h.toFloat(), DialGeometry.TICK_FROM)
            val b = DialGeometry.pointAt(h.toFloat(), if (major) DialGeometry.TICK_MAJOR_TO else DialGeometry.TICK_MINOR_TO)
            drawLine(ink.copy(alpha = if (major) 0.55f else 0.22f), Offset(a.x, a.y), Offset(b.x, b.y), if (major) 1.4f else 1f)
        }
        // arcs: settled first, then on its way, then needs you; the selected one last, on top
        val ordered = scene.arcs
        for (sa in ordered) if (sa.arc.id != selectedId) drawArc(sa, c, selected = false, alpha = if (hasSel) DIM_ALPHA else DialPalette.restAlpha(sa.arc.band, c.isDark))
        for (sa in ordered) if (sa.arc.id == selectedId) drawArc(sa, c, selected = true, alpha = 1f)
        // the now hand's head, then the fog notches and markers on top of everything so any gap is findable
        drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.9f), Color.Transparent), center = scene.handEnd, radius = 9f), 9f, scene.handEnd)
        drawCircle(ink, 2.8f, scene.handEnd)
        for ((a, b) in scene.fogNotches) drawLine(DialPalette.notch(c), a, b, 2.5f, cap = StrokeCap.Round)
        for (m in scene.fogMarks) drawCircle(DialPalette.notch(c), 2.2f, m)
        for ((tri, leader) in scene.fogTriangles) {
            drawPath(tri, DialPalette.notch(c))
            leader?.let { (a, b) -> drawLine(DialPalette.notch(c), a, b, 1.4f, cap = StrokeCap.Round) }
        }
    }

    // hour labels (outside the unit transform so text keeps its own size), clamped inside the canvas
    for ((h, layout) in labels) {
        val p = DialGeometry.pointAt(h.toFloat(), DialGeometry.LABEL_RADIUS)
        val x = (size.width / 2f + p.x * unit - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
        val y = (size.height / 2f + p.y * unit - layout.size.height / 2f).coerceIn(0f, (size.height - layout.size.height).coerceAtLeast(0f))
        drawText(layout, c.textMuted, Offset(x, y))
    }
}

private val DUE_EFFECT = PathEffect.dashPathEffect(floatArrayOf(0.1f, 5f))
private val AHEAD_EFFECT = PathEffect.dashPathEffect(floatArrayOf(2f, 1.6f))

private fun DrawScope.drawArc(sa: DialScene.SceneArc, c: RiyoColors, selected: Boolean, alpha: Float) {
    val base = DialPalette.tone(sa.arc.tone, c)
    val col = base.copy(alpha = alpha)
    val w = if (selected) sa.selectedWidth else sa.restWidth
    val hole = c.background
    sa.path?.let { drawPath(it, col, style = Stroke(w, cap = StrokeCap.Round)) }
    sa.dot?.let { drawCircle(col, w / 2f, it) }
    sa.duePath?.let { drawPath(it, base.copy(alpha = alpha * DialPalette.dueAlpha(c.isDark)), style = Stroke(2f, cap = StrokeCap.Round, pathEffect = DUE_EFFECT)) }
    val ring = Stroke(1.4f)
    for (m in sa.moments) {
        val r = w / 2f + 1.1f + if (m.count > 1) 0.8f else 0f
        drawCircle(hole, r, m.at); drawCircle(col, r, m.at, style = ring)
        if (m.count >= 3) drawCircle(col.copy(alpha = alpha * 0.7f), r + 2.2f, m.at, style = Stroke(0.8f))
    }
    for (m in sa.ahead) {
        val r = 3.4f + if (m.count > 1) 0.8f else 0f
        drawCircle(hole, r, m.at); drawCircle(col, r, m.at, style = Stroke(1.4f, pathEffect = AHEAD_EFFECT))
        if (m.count >= 3) drawCircle(col.copy(alpha = alpha * 0.7f), r + 2.2f, m.at, style = Stroke(0.8f))
    }
    sa.dueDot?.let { drawCircle(hole, 3.4f, it); drawCircle(col, 3.4f, it, style = ring) }
    sa.head?.let { drawCircle(col, w / 2f + 0.6f, it) }
}
