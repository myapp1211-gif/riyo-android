package com.riyo.app.ui.dio.dial.home

import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.dio.freeze.dioDistinctChanges
import com.riyo.app.ui.dio.freeze.screens.world.DioAreasText

/*
 * DIO LOOK (owner mockup, 19 Oct 2026): the pure data behind the Dio tab's scene, centre orb, floating area bubbles,
 * "Needs Your Awareness" list and "What's Changing" cards. No Compose, no Android. Everything is a function of the same
 * DialSpec / DioWorld the dial already uses, so nothing can claim more than the data does:
 *
 *  - ORB COUNT = DialSpec.needsYou.size = the number in the spec's headline = the number of "needs you" rows. One source.
 *  - BUBBLES = real areas that have an open (needs me or happening) situation; never a topic Riyo cannot know. The line
 *    DIO V2 (25 Oct): the line is one plain state word (needs your awareness / in progress); the old "8h . 4 apps" (age of the oldest item, app count) is gone from the surface. It was: the age of the oldest open situation in the area (its real startedAt) and
 *    the number of distinct source apps behind the open situations. Otherwise the part that is not computable is left out.
 *  - ROWS = the dial's own needs-you arcs (title and statusLine as the current rows show them), with the source app's icon
 *    and the time of the latest moment, both already on the dial detail.
 *  - CHANGES = DioWorld.changes (real, newest first); only the kinds the model has (needs me, moved, changed, settled).
 */

/** The mockup's words, in one place so the owner's approval (or the honest swap) is a one-line change. */
object DioLookCopy {
    const val EYEBROW = "DIGITAL LIFE"
    const val TAGLINE = "Your Digital Life"
    const val HEADLINE_LEAD = "Your digital life,"
    const val HEADLINE_ACCENT = "in motion."

    /** The owner's original mockup line. "understands" claims more than Riyo does (counts and who / kind / time only); NOT shown. */
    const val SUBLINE_MOCKUP = "Riyo observes, understands and brings the important things to you."

    /** The honest line, true of what Riyo does. Owner-approved 22 Oct ("swap"). */
    const val SUBLINE_HONEST = "Riyo watches your notifications and brings the important things to you."

    /** The line the screen shows: the honest one (owner decision 22 Oct). */
    const val SUBLINE = SUBLINE_HONEST

    const val HOW_LABEL = "How Dio works"
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-02): was "Needs Your Awareness"
    const val AWARENESS = "Needs your awareness"
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-03): was "What's Changing"
    const val CHANGING = "Recent changes"
    const val VIEW_ALL = "View all"
    const val SHOW_FEWER = "Show fewer"
    const val ON_ITS_WAY = "On its way"

    const val ACTIVE = "Active Situations"
    const val ACTIVE_ONE = "Active Situation"
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-05): was "Needs attention"
    const val CHIP_NEEDS = "Needs awareness"
    const val CHIP_WAY = "On its way"
    const val CHIP_SETTLED = "Settled"

    /** DIO V2: the settled door (no number) and the two words an area bubble carries instead of an age and an app count. */
    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-04, DV-06, DV-06a)
    const val QUIETLY_HANDLED = "Quietly handled"
    const val QUIETLY_SHOW = "Show what Riyo quietly handled"
    const val QUIETLY_HIDE = "Hide what Riyo quietly handled"
    const val BUBBLE_NEEDS = "Needs your awareness"
    const val BUBBLE_WAY = "In progress"

    /** What the "How Dio works" sheet says (the dial is no longer on the tab). */
    val HOW_POINTS: List<Pair<String, String>> = listOf(
        "The orb counts what is active." to "Active situations are the open ones Riyo can name. The smaller line says how many of them need your awareness.",
        "Bubbles are your areas." to // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-07)
        "Each bubble is one area with something open. Open it to see what is happening there.",
        "Needs your awareness is a short list." to "Only what needs you. View all shows the rest.",
    )

    /** Orb faces. "Nothing needs you" is the dial's own existing copy, allowed only when fully observed (A18); else "0 Active Situations". */
    const val NOTHING = "Nothing needs you"
    const val NEED_YOU = "Need you"
    const val NEEDS_YOU = "Needs you"

    /** How many needs-you rows the card shows before "View all". */
    const val AWARENESS_LIMIT = 3
    const val BUBBLE_MAX = 4
    const val CHANGES_MAX = 3
}

/**
 * The centre orb. [active] = open situations (needs you + on its way), the number on the orb; null = no number is shown
 * (nothing active, or nothing Riyo can honestly call calm). [needs] = how many of them need the user's awareness: the same
 * set as the headline's number and the "needs you" rows. [label] is the words under the number.
 */
data class OrbFace(val active: Int?, val needs: Int, val label: String, val line: String?, val spoken: String)

data class BubbleApp(val packageName: String, val label: String)

/** One floating area bubble. [line] is null when neither the age nor the app count is computable. */
data class AreaBubble(val areaId: String, val label: String, val line: String?, val apps: List<BubbleApp>, val spoken: String, val title: String = label)

/**
 * A row's extras: the source app's icon, the latest moment's time, and [detail] (a real counts line: "3 notifications . 2 apps"),
 * all real or null. [title] is null today (the row shows the situation's own title); it is the one field a future, approved
 * topic title would fill. No inference lives here.
 */
data class RowExtra(val app: BubbleApp?, val time: String?, val detail: String? = null, val title: String? = null)

object DioLookModel {
    /**
     * The orb. A positive count is always true and is shown as it is (no hedge). With nothing active, "Nothing needs you" only
     * when [fullyObserved] (observing now, no open gap, no 10-minute gap in the last 24 h: A18, Q3/Q7); otherwise the plain
     * count "0 Active Situations" with no verdict and no second line. [visibility] must also be OBSERVING.
     */
    fun orb(spec: DialSpec, visibility: VisibilityState, fullyObserved: Boolean): OrbFace {
        val needs = spec.needsYou.size
        val active = needs + spec.onItsWay.size
        if (active > 0) {
            val label = if (active == 1) DioLookCopy.ACTIVE_ONE else DioLookCopy.ACTIVE
            val line = when (needs) { 0 -> "None need your awareness"; 1 -> "1 needs your awareness"; else -> "$needs need your awareness" }
            return OrbFace(active, needs, label, line, "$active ${label.lowercase()}. $line.")
        }
        if (visibility.allClearAllowed && fullyObserved) return OrbFace(null, needs, DioLookCopy.NOTHING, null, "${DioLookCopy.NOTHING}.")
        return OrbFace(0, needs, DioLookCopy.ACTIVE, null, "0 ${DioLookCopy.ACTIVE.lowercase()}.")
    }

    /**
     * The header chip / thin line: only when Riyo cannot work right now, as an ACTION (access off, paused, reconnect). A
     * past or partial gap is never worded (A18, Q1/Q2/Q4). Null otherwise.
     */
    fun notice(visibility: VisibilityState): String? = com.riyo.app.domain.engine.Visibility.headline(visibility)?.first

    /** "42m", "8h", "3d": the age of [startedAt] at [now], or null when it is not a real past instant. */
    fun age(startedAt: Long, now: Long): String? {
        if (startedAt <= 0L || startedAt > now) return null
        val m = (now - startedAt) / 60_000L
        return when {
            m < 1 -> "1m"
            m < 60 -> "${m}m"
            m < 24 * 60 -> "${m / 60}h"
            else -> "${m / (24 * 60)}d"
        }
    }

    private val OPEN = setOf(DioGrammar.NEEDS_ME, DioGrammar.HAPPENING)

    /**
     * Up to [max] real areas that have at least one open (needs me or happening) situation, in the Areas page's own order
     * (what needs the user first, never volume). No open situation, no bubble.
     */
    fun bubbles(world: DioWorld?, now: Long, max: Int = DioLookCopy.BUBBLE_MAX): List<AreaBubble> {
        if (world == null) return emptyList()
        val open = world.situations.filter { it.grammar in OPEN }
        if (open.isEmpty()) return emptyList()
        val byArea = open.groupBy { it.areaId }
        return DioAreasText.order(world.areas.filter { it.areaId in byArea })
            .take(max)
            .map { a -> bubble(a, byArea.getValue(a.areaId), now) }
    }

    private fun bubble(a: DioAreaSummary, open: List<DioSituation>, now: Long): AreaBubble {
        val apps = appsOf(open)
        val state = if (open.any { it.grammar == DioGrammar.NEEDS_ME }) DioLookCopy.BUBBLE_NEEDS else DioLookCopy.BUBBLE_WAY
        return AreaBubble(a.areaId, a.label, state, apps.take(3), "${a.label}. $state.")
    }

    /** The distinct source apps behind [situations] (by package when known, else by label), in order of first appearance. */
    fun appsOf(situations: List<DioSituation>): List<BubbleApp> {
        val seen = LinkedHashMap<String, BubbleApp>()
        situations.forEach { s ->
            s.sources.forEachIndexed { i, label ->
                val pkg = s.packageOf(i)
                val key = pkg ?: label
                if (key !in seen) seen[key] = BubbleApp(pkg ?: label, label)
            }
        }
        return seen.values.toList()
    }

    /** The extras for a dial row, keyed by arc id (= situation id). The app is the situation's first source app. */
    fun rowExtras(spec: DialSpec, world: DioWorld?): Map<String, RowExtra> {
        val byId = world?.situations?.associateBy { it.id }.orEmpty()
        return spec.arcs.associate { arc ->
            val app = byId[arc.id]?.let { s -> s.sources.firstOrNull()?.let { l -> BubbleApp(s.packageOf(0) ?: l, l) } }
            // DIO V2: the counts line ("3 notifications . 2 apps") is no longer on the row; detailOf stays for the evidence level.
            arc.id to RowExtra(app, arc.moments.lastOrNull()?.let { DialText.clock(it.hour) }, null)
        }
    }

    data class NoticeChip(val short: String, val full: String)

    fun noticeChip(visibility: VisibilityState): NoticeChip? = notice(visibility)?.let { NoticeChip(it, it) }

    /** "3 notifications . 2 apps": real counts only (stored notifications behind the situation, distinct source apps). Null when it has neither. */
    fun detailOf(s: DioSituation): String? {
        val n = s.evidenceCount
        val apps = s.sources.distinct().size
        val parts = listOfNotNull(
            if (n > 0) "$n notification${if (n == 1) "" else "s"}" else null,
            if (apps > 0) "$apps app${if (apps == 1) "" else "s"}" else null,
        )
        return parts.joinToString(" · ").ifEmpty { null }
    }

    /** The pill on a row: the owner's words for what the band says. */
    fun chip(b: com.riyo.app.domain.engine.dio.dial.DialBand): String = when (b) {
        com.riyo.app.domain.engine.dio.dial.DialBand.NEEDS_YOU -> DioLookCopy.CHIP_NEEDS
        com.riyo.app.domain.engine.dio.dial.DialBand.ON_ITS_WAY -> DioLookCopy.CHIP_WAY
        com.riyo.app.domain.engine.dio.dial.DialBand.SETTLED -> DioLookCopy.CHIP_SETTLED
    }

    /** The cards of "What's Changing": real changes, one per situation, newest first. Empty = no section. */
    fun changes(world: DioWorld?, max: Int = DioLookCopy.CHANGES_MAX): List<DioChange> =
        world?.let { dioDistinctChanges(it.changes).sortedWith(compareByDescending<DioChange> { c -> c.at }.thenBy { c -> c.situationId }).take(max) }.orEmpty()

    /** The needs-you rows the card shows: the first [limit], or all of them (when [all], or when a selected arc is beyond the limit). */
    fun visibleNeeds(needs: List<DialArc>, all: Boolean, selectedId: String?, limit: Int = DioLookCopy.AWARENESS_LIMIT): List<DialArc> {
        val beyond = selectedId != null && needs.indexOfFirst { it.id == selectedId } >= limit
        return if (all || beyond) needs else needs.take(limit)
    }

    /** The mockup copy as one spoken sentence for the hero (a heading). */
    fun heroSpoken(): String = "${DioLookCopy.HEADLINE_LEAD} ${DioLookCopy.HEADLINE_ACCENT}"
}

// ------------------------------------------------------------------------------------------------ the stage's geometry

/** A rectangle in dp, from the top-left of the stage. */
data class StageRect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    fun overlaps(o: StageRect, gap: Float = 0f): Boolean = x < o.right + gap && o.x < right + gap && y < o.bottom + gap && o.y < bottom + gap
}

/** A circle in dp (the orb, a bubble's icon). */
data class StageCircle(val cx: Float, val cy: Float, val r: Float) {
    fun overlapsRect(o: StageRect, gap: Float = 0f): Boolean {
        val nx = cx.coerceIn(o.x, o.right); val ny = cy.coerceIn(o.y, o.bottom)
        val dx = cx - nx; val dy = cy - ny
        return dx * dx + dy * dy < (r + gap) * (r + gap)
    }
    fun overlaps(o: StageCircle, gap: Float = 0f): Boolean {
        val dx = cx - o.cx; val dy = cy - o.cy
        return dx * dx + dy * dy < (r + o.r + gap) * (r + o.r + gap)
    }
}

enum class BubbleAnchor { LEFT, TOP_CENTER, TOP_START }

/** One bubble slot: the outer [box] (card and icon), the [card], the icon [circle] and where the icon sits. */
data class StageSlot(val anchor: BubbleAnchor, val box: StageRect, val card: StageRect, val circle: StageCircle)

/**
 * WHERE EVERYTHING GOES on the one-screen stage, computed from the screen's width alone (pure; tested for 340 to 420 dp wide):
 * the orb, the four bubble slots around it (top right, left, right-lower, bottom: the mockup's positions) and the hero text's
 * rectangles. The composables draw exactly these numbers, so what the test proves is what is on screen: no two bubbles, no
 * bubble and the orb, no bubble and the headline or subline overlap, and everything sits inside the stage with a side margin.
 * Heights are in dp and do not scale with width; widths and the orb scale with it.
 */
object StageGeometry {
    const val DESIGN_W = 411f
    /** 356 dp before UX-4: the cards grew by 16 dp (see [CARD_H]) and the stage grew by the same amount so the lowest bubble keeps [CARD_GAP]. */
    const val HEIGHT = 372f
    /** The least gap kept between the lowest bubble and the awareness card below, and between two bubbles. */
    const val CARD_GAP = 10f
    const val BUBBLE_GAP = 6f
    const val SIDE_MARGIN = 6f
    /** 64 dp before UX-4 (it clipped the app-icon row when the state line wraps); now the height [neededCardHeight] asks for under the orb (79.8 dp, rounded up). */
    const val CARD_H = 80f
    const val ICON = 44f

    // A bubble card's content, top to bottom, at the default font. The composable draws exactly these numbers, so the pure test
    // below the geometry proves the card is tall enough for what it holds: the title, the state line at its widest (two lines:
    // "Needs your awareness" wraps on a narrow card and the approved words are not cut), and the row of app icons.
    // Measured in the render of the real composable (3 Nov, 393 dp and 423 dp, default font): the title row is 16.6 dp and each
    // state-line line is 14.1 dp, a little more than the styles' 15 sp and 13 sp line heights.
    const val TITLE_LINE = 16.6f
    const val STATE_LINE = 14.1f
    const val STATE_LINES_MAX = 2
    const val APP_ICON = 18f
    const val ICON_ROW_GAP = 3f
    const val CARD_PAD_BOTTOM = 3f
    const val CARD_PAD_TOP_LEFT = 5f
    /** The orb's icon overlaps the top of a TOP_* card by 12 dp, so its content starts below it. */
    const val CARD_PAD_TOP_BELOW_ORB = 11f

    /** The least card height that holds the title, a two-line state line and the app-icon row without clipping. */
    fun neededCardHeight(anchor: BubbleAnchor): Float {
        val top = if (anchor == BubbleAnchor.LEFT) CARD_PAD_TOP_LEFT else CARD_PAD_TOP_BELOW_ORB
        return top + TITLE_LINE + STATE_LINES_MAX * STATE_LINE + ICON_ROW_GAP + APP_ICON + CARD_PAD_BOTTOM
    }

    private fun k(w: Float) = (w / DESIGN_W).coerceIn(0.8f, 1.05f)

    fun orb(w: Float): StageCircle = StageCircle(cx = 0.528f * w, cy = 196f, r = 66f * k(w))

    /** The hero's rectangles: the headline block, and the subline's lines (the last one is short). [hero] is the width given to the text. */
    fun hero(w: Float): List<StageRect> {
        val tw = heroWidth(w)
        // The subline column is narrow, like the mockup's (about 114 dp of 411): "Riyo observes, understands" / "and brings the
        // important" / "things to you." in three lines, four on a narrow phone; never a one-word last line.
        val lines = if (tw >= 136f) 3 else 4
        val sub = ArrayList<StageRect>()
        sub += StageRect(24f, 95f, tw, 28f)                                   // lines 1 and 2
        if (lines == 3) sub += StageRect(24f, 123f, 80f, 14f) else { sub += StageRect(24f, 123f, tw, 14f); sub += StageRect(24f, 137f, 70f, 14f) }
        return listOf(StageRect(24f, 0f, 100f, 91f)) + sub
    }

    fun heroWidth(w: Float): Float = 0.34f * w

    private fun slot(anchor: BubbleAnchor, x: Float, y: Float, bw: Float): StageSlot = when (anchor) {
        BubbleAnchor.LEFT -> StageSlot(anchor, StageRect(x, y, bw, CARD_H), StageRect(x + 22f, y, bw - 22f, CARD_H), StageCircle(x + 22f, y + CARD_H / 2f, ICON / 2f))
        BubbleAnchor.TOP_CENTER -> StageSlot(anchor, StageRect(x, y, bw, CARD_H + 32f), StageRect(x, y + 32f, bw, CARD_H), StageCircle(x + bw / 2f, y + 22f, ICON / 2f))
        BubbleAnchor.TOP_START -> StageSlot(anchor, StageRect(x, y, bw, CARD_H + 32f), StageRect(x + 41f, y + 32f, bw - 41f, CARD_H), StageCircle(x + 22f, y + 22f, ICON / 2f))
    }

    /** The four slots, in the order bubbles fill them. */
    fun slots(w: Float): List<StageSlot> = listOf(
        slot(BubbleAnchor.LEFT, 0.50f * w, 10f, 0.40f * w),
        slot(BubbleAnchor.TOP_CENTER, 0.045f * w, 156f, 0.28f * w),
        slot(BubbleAnchor.TOP_CENTER, 0.715f * w, 160f, 0.26f * w),
        slot(BubbleAnchor.TOP_START, 0.345f * w, 250f, 0.43f * w),
    )
}


/** One cubic curve on the stage, in dp (design space of the stage: x from 0 to its width, y from 0 to [StageGeometry.HEIGHT]). */
data class StageCurve(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x3: Float, val y3: Float) {
    /** The point at [t] (0 = start, 1 = end). */
    fun at(t: Float): StageCircle {
        val u = 1f - t
        val a = u * u * u; val b = 3f * u * u * t; val c = 3f * u * t * t; val d = t * t * t
        return StageCircle(a * x0 + b * x1 + c * x2 + d * x3, a * y0 + b * y1 + c * y2 + d * y3, 0f)
    }
}

/**
 * The flowing connections behind the Dio stage (decoration: they encode nothing). Pure and deterministic from the stage
 * geometry: for each bubble a primary ribbon and a fainter secondary arc, both running from the bubble's icon centre to the orb's
 * rim (activity, area, situation, orb), plus a few small nodes. Every control point is kept inside the stage bounds.
 */
object StageFlow {
    /** Two ribbons per bubble at most (the primary and one secondary arc), whatever the data. */
    const val PER_BUBBLE = 2

    private fun clampX(v: Float, w: Float) = v.coerceIn(0f, w)
    private fun clampY(v: Float) = v.coerceIn(0f, StageGeometry.HEIGHT)

    /** Slot index i gets ribbons [2i] (primary) and [2i + 1] (secondary). */
    fun ribbons(w: Float, count: Int): List<StageCurve> {
        val orb = StageGeometry.orb(w)
        val slots = StageGeometry.slots(w).take(count)
        val out = ArrayList<StageCurve>(slots.size * PER_BUBBLE)
        slots.forEachIndexed { i, sl ->
            val ex = sl.circle.cx; val ey = sl.circle.cy
            val dx = orb.cx - ex; val dy = orb.cy - ey
            val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val ux = dx / len; val uy = dy / len
            val side = if (i % 2 == 0) 1f else -1f
            // primary: the rim point straight toward the orb
            val rx = orb.cx - ux * orb.r * 0.98f; val ry = orb.cy - uy * orb.r * 0.98f
            val nx = -uy * side; val ny = ux * side
            out += StageCurve(ex, ey,
                clampX(ex + ux * len * 0.25f + nx * len * 0.22f, w), clampY(ey + uy * len * 0.25f + ny * len * 0.22f),
                clampX(rx - ux * len * 0.30f - nx * len * 0.30f, w), clampY(ry - uy * len * 0.30f - ny * len * 0.30f), rx, ry)
            // secondary: bows the other way, shorter, and meets the rim 0.3 rad around from the primary's end (a gentle crossing)
            val ang = kotlin.math.atan2(ry - orb.cy, rx - orb.cx) + 0.30f * side
            val sx = orb.cx + kotlin.math.cos(ang) * orb.r * 0.98f; val sy = orb.cy + kotlin.math.sin(ang) * orb.r * 0.98f
            out += StageCurve(ex, ey,
                clampX(ex + ux * len * 0.40f - nx * len * 0.14f, w), clampY(ey + uy * len * 0.40f - ny * len * 0.14f),
                clampX(sx - ux * len * 0.18f + nx * len * 0.10f, w), clampY(sy - uy * len * 0.18f + ny * len * 0.10f), sx, sy)
        }
        return out
    }

    /** Small floating nodes (centres, dp): one on each primary just past the bubble's icon, one mid-path on the first two primaries. */
    fun nodes(w: Float, count: Int): List<StageCircle> {
        val r = ribbons(w, count)
        val out = ArrayList<StageCircle>()
        for (i in 0 until count) out += r[i * PER_BUBBLE].at(0.30f)
        for (i in 0 until minOf(count, 2)) out += r[i * PER_BUBBLE].at(0.62f)
        return out
    }

    /** Extra arcs around the orb: (radius multiple, start degrees, sweep degrees). The two hugging arcs the look always had stay as drawn. */
    val ORB_ARCS: List<Triple<Float, Float, Float>> = listOf(Triple(1.40f, 150f, 48f), Triple(1.07f, 245f, 42f), Triple(1.40f, 330f, 36f))
}
