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
 *    "8h . 4 apps" exists only when computable: the age of the oldest open situation in the area (its real startedAt) and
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

    /** The owner's mockup line. "understands" claims more than Riyo does (counts and who / kind / time only): pending approval. */
    const val SUBLINE_MOCKUP = "Riyo observes, understands and brings the important things to you."

    /** The honest alternative, true of what Riyo does. */
    const val SUBLINE_HONEST = "Riyo watches your notifications and brings the important things to you."

    /** The line the screen shows. Swap to [SUBLINE_HONEST] to take the alternative. */
    const val SUBLINE = SUBLINE_MOCKUP

    const val HOW_LABEL = "How Dio works"
    const val AWARENESS = "Needs Your Awareness"
    const val CHANGING = "What's Changing"
    const val VIEW_ALL = "View all"
    const val SHOW_FEWER = "Show fewer"
    const val ON_ITS_WAY = "On its way"

    /** Orb faces. "Nothing needs you" is the dial's own existing copy (DialText.describe, DialModel headline). */
    const val NOTHING = "Nothing needs you"
    const val NOTHING_SEEN = "Nothing needs you that Riyo could see"
    const val NEED_YOU = "Need you"
    const val NEEDS_YOU = "Needs you"
    const val COULD_SEE = "that Riyo could see"

    /** How many needs-you rows the card shows before "View all". */
    const val AWARENESS_LIMIT = 3
    const val BUBBLE_MAX = 4
    const val CHANGES_MAX = 8
}

/** The centre orb: a real count with its words, or the calm / honest empty face. [count] null = no number is shown. */
data class OrbFace(val count: Int?, val label: String, val hedge: String?, val spoken: String)

data class BubbleApp(val packageName: String, val label: String)

/** One floating area bubble. [line] is null when neither the age nor the app count is computable. */
data class AreaBubble(val areaId: String, val label: String, val line: String?, val apps: List<BubbleApp>, val spoken: String)

/** A needs-you (or on-its-way) row's extras: the source app's icon and the latest moment's time, both real or null. */
data class RowExtra(val app: BubbleApp?, val time: String?)

object DioLookModel {
    /**
     * The orb. [visibility] hedges the count while Riyo is not observing, and an empty orb is NEVER calm over fog or while
     * blind: "Nothing needs you" only when every hour was observed and Riyo is observing (the same rule as the hero).
     */
    fun orb(spec: DialSpec, visibility: VisibilityState): OrbFace {
        val n = spec.needsYou.size
        val hedged = visibility != VisibilityState.OBSERVING || DialText.mostlyFog(spec)
        if (n > 0) {
            val label = if (n == 1) DioLookCopy.NEEDS_YOU else DioLookCopy.NEED_YOU
            val hedge = if (hedged) DioLookCopy.COULD_SEE else null
            return OrbFace(n, label, hedge, "$n ${label.lowercase()}" + (hedge?.let { " $it" } ?: "") + ".")
        }
        val calm = visibility.allClearAllowed && !DialText.hasFog(spec)
        val text = if (calm) DioLookCopy.NOTHING else DioLookCopy.NOTHING_SEEN
        return OrbFace(null, text, null, "$text.")
    }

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

    private fun ageWords(startedAt: Long, now: Long): String? {
        val a = age(startedAt, now) ?: return null
        val n = a.dropLast(1)
        val unit = when (a.last()) { 'm' -> "minute"; 'h' -> "hour"; else -> "day" }
        return "$n $unit${if (n == "1") "" else "s"}"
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
        val oldest = open.minOf { it.startedAt }
        val age = age(oldest, now)
        val appText = when {
            apps.isEmpty() -> null
            apps.size == 1 -> "1 app"
            else -> "${apps.size} apps"
        }
        val line = listOfNotNull(age, appText).joinToString(" · ").ifEmpty { null }
        val spoken = buildString {
            append(a.label); append(". ")
            append(if (open.size == 1) "One open situation." else "${open.size} open situations.")
            ageWords(oldest, now)?.let { append(" The oldest started $it ago.") }
            appText?.let { append(" Across $it.") }
        }
        return AreaBubble(a.areaId, a.label, line, apps.take(3), spoken)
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
            arc.id to RowExtra(app, arc.moments.lastOrNull()?.let { DialText.clock(it.hour) })
        }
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
