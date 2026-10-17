package com.riyo.app.ui.dio.freeze.screens.world

import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.dio.freeze.DioAppProvenance
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import java.time.Instant
import java.time.ZoneId

/*
 * DIO FREEZE, WORLD STREAM — the pure rules behind dio/w, dio/w/away and dio/w/area/{areaId} (no Compose, no Android).
 * Every line is a function of the shared contract (DioWorld) plus what Riyo can see (VisibilityState, coverage gaps).
 * Nothing is invented: no ETA, no "typing", no "awaiting your reply", and absence is only said while Riyo could see.
 * New copy here is PROTOTYPE copy, listed in docs/prototype/conflicts/freeze-world.md.
 */

// ------------------------------------------------------------------ routes (the shared route strings)

object DioWorldRoutes {
    const val HOME = "dio/w"
    /** The away page; `since` is the lastLooked the home showed ("none" = it had none). Plain "dio/w/away" also matches. */
    const val AWAY = "dio/w/away"
    const val AWAY_PATTERN = "dio/w/away?since={since}"
    const val SINCE_NONE = "none"
    const val AREA = "dio/w/area/{areaId}"
    // Owned by the other wave-2 streams (linked by these exact strings).
    const val CHANGES = "dio/w/changes"
    const val ARCHIVE = "dio/w/archive"
    const val SEARCH = "dio/w/search"
    const val APPS = "dio/w/apps"
    const val SETTINGS = "dio/w/settings"

    fun away(since: Long?): String = "$AWAY?since=" + (since?.toString() ?: SINCE_NONE)
    fun area(id: String): String = "dio/w/area/" + android.net.Uri.encode(id)
    fun situation(id: String): String = "dio/w/situation/" + android.net.Uri.encode(id)
    fun app(pkg: String): String = "dio/w/apps/" + android.net.Uri.encode(pkg)

    /** Parses the `since` argument: null = not given, [Since.None] = the home had no lastLooked, else the moment. */
    fun parseSince(arg: String?): Since? = when {
        arg.isNullOrEmpty() -> null
        arg == SINCE_NONE -> Since.None
        else -> arg.toLongOrNull()?.let { Since.At(it) }
    }

    sealed interface Since {
        data object None : Since
        data class At(val at: Long) : Since
    }
}

/**
 * The lastLooked the Digital World home last SHOWED (in memory only, never stored). The home marks the user as having
 * left on ON_STOP, which also fires when they step into an area or the away page; those pages compare against what the
 * home showed, not against the moment they left it (else "while you were away" would always be empty).
 */
object DioWorldAnchor {
    @Volatile private var shown: Long? = null
    @Volatile private var known = false

    fun record(lastLooked: Long?) { shown = lastLooked; known = true }

    /** The lastLooked to compare against: what the home showed in this process, else the stored one. */
    fun effective(stored: Long?): Long? = if (known) shown else stored

    /** Tests only. */
    fun reset() { shown = null; known = false }
}

// ------------------------------------------------------------------ the home's one calm line

data class DioHomeLine(val text: String, val detail: String?)

object DioWorldHomeText {
    const val TITLE = "Dio"
    const val TAGLINE = "Your digital world, in flow."
    const val LOADING = "Opening your digital world…"
    const val TOUCH = "Touch an area to step into it."

    /**
     * One honest line from the real activityLevel (kept notifications in the last 24 h): the most active area(s), or
     * that Riyo kept nothing. Said as "In what Riyo could see, …" when the leading area was not fully observed; "kept no
     * notifications" adds that Riyo couldn't observe all of today unless it was observing throughout.
     */
    fun line(world: DioWorld, visibility: VisibilityState?): DioHomeLine {
        val areas = world.areas
        val top = areas.maxOfOrNull { it.activityLevel } ?: 0f
        if (top <= 0f) {
            val seen = visibility == VisibilityState.OBSERVING && areas.isNotEmpty() && areas.all { it.coverage == DioCoverage.COVERED }
            return DioHomeLine(
                if (seen) "Riyo kept no notifications today." else "Riyo kept no notifications today, and it couldn't observe all of today.",
                null,
            )
        }
        val leaders = areas.filter { it.activityLevel == top }
        val core = when (leaders.size) {
            1 -> "${leaders[0].label} is most active today."
            2 -> "${leaders[0].label} and ${leaders[1].label} are most active today."
            else -> "${leaders.size} areas are equally active today."
        }
        val uncertain = leaders.any { it.coverage != DioCoverage.COVERED }
        val text = when {
            !uncertain -> core
            leaders.size <= 2 -> "In what Riyo could see, $core"              // keeps the area's own capital
            else -> "In what Riyo could see, " + core.replaceFirstChar { it.lowercase() }
        }
        val detail = if (leaders.size == 1) kinds(world.situations.filter { it.areaId == leaders[0].areaId && it.grammar != DioGrammar.SETTLED }) else null
        return DioHomeLine(text, detail)
    }

    private fun plural(t: DioSituationType): String? = when (t) {
        DioSituationType.DELIVERY -> "deliveries"
        DioSituationType.FOOD_ORDER -> "food orders"
        DioSituationType.RIDE -> "rides"
        DioSituationType.FLIGHT -> "flights"
        DioSituationType.TRAVEL_BOOKING -> "bookings"
        DioSituationType.BILL -> "bills"
        DioSituationType.PAYMENT -> "payments"
        DioSituationType.REFUND -> "refunds"
        DioSituationType.CONVERSATION -> "conversations"
        DioSituationType.MEETING -> "meetings"
        DioSituationType.APPLICATION -> "applications"
        DioSituationType.OTHER -> null
    }

    /** "Conversations, payments and deliveries." from the kinds of open situations there (most first); null when none. */
    fun kinds(open: List<DioSituation>): String? {
        val ranked = open.groupingBy { it.type }.eachCount().entries
            .mapNotNull { (t, n) -> plural(t)?.let { Triple(it, n, t.ordinal) } }
            .sortedWith(compareByDescending<Triple<String, Int, Int>> { it.second }.thenBy { it.third })
            .map { it.first }
        if (ranked.isEmpty()) return null
        val shown = ranked.take(3)
        val body = when {
            ranked.size > 3 -> shown.joinToString(", ") + " and more"
            shown.size == 1 -> shown[0]
            else -> shown.dropLast(1).joinToString(", ") + " and " + shown.last()
        }
        return body.replaceFirstChar { it.uppercase() } + "."
    }

    /** The compact entry to the away page; null when there is nothing to enter (no lastLooked or no change). */
    fun awayEntry(world: DioWorld): String? =
        if (world.lastLooked == null || world.changesSince.isEmpty()) null else DioAwayText.headline(com.riyo.app.ui.dio.freeze.dioDistinctChanges(world.changesSince).size, AwayCoverage.FULL)

    /** The latest observation gap that touches the last 24 h (the tree's period), if any. */
    fun treeGap(world: DioWorld, now: Long): LongRange? =
        com.riyo.app.domain.engine.dio.world.DioWorldModel.bannerGaps(world.coverageGaps, now).filter { it.last >= now - DAY }.maxWithOrNull(compareBy<LongRange> { it.last }.thenBy { it.first })

    /** The tree is drawn as incomplete when there is a gap in its period or any area is not COVERED. */
    fun coverageIncomplete(world: DioWorld, now: Long): Boolean =
        treeGap(world, now) != null || world.areas.any { it.coverage != DioCoverage.COVERED }

    const val DAY = 86_400_000L
}

// ------------------------------------------------------------------ while you were away

/** How completely Riyo observed the away period. Only [FULL] permits "Everything else is quiet." */
data class AwayCoverage(
    /** Observation interruptions (≥ 10 min or still open) inside [lastLooked, now]. */
    val gaps: List<LongRange>,
    /** Riyo is not observing right now (paused, no access, disconnected) or can't confirm it (unknown / not provided). */
    val notObservingNow: Boolean,
    /** lastLooked is older than what Riyo keeps: changes before the retention window are gone. */
    val beyondRetention: Boolean,
) {
    val full: Boolean get() = gaps.isEmpty() && !notObservingNow && !beyondRetention

    companion object {
        val FULL = AwayCoverage(emptyList(), notObservingNow = false, beyondRetention = false)
    }
}

data class AwayGroup(val type: DioChangeType, val title: String, val changes: List<DioChange>) {
    /** Only the Needs-me group is outside signed rev 2.6 (V4:340 / AC-A5): it carries the Prototype marker. */
    val prototype: Boolean get() = type == DioChangeType.NEEDS_YOU
}

object DioAwayText {
    const val QUIET = "Everything else is quiet."
    const val TITLE = "While you were away"
    /** Said only when Riyo observed the whole away period ([AwayCoverage.full]). */
    const val WHOLE_WINDOW = "Riyo could see your notifications for this whole window."
    const val ENTER = "Enter digital world"
    const val FIRST_VISIT = "This is your first look at your digital world here."
    const val FIRST_VISIT_DETAIL = "Next time, this page shows what changed after you last left Dio. Riyo doesn't compare with anything before today's first look."

    fun greeting(now: Long, zone: ZoneId): String = when (Instant.ofEpochMilli(now).atZone(zone).hour) {
        in 5..11 -> "Good morning."
        in 12..16 -> "Good afternoon."
        else -> "Good evening."
    }

    /** Group header for a change type. "Needs me" (the freeze grammar), never "Needs you" (common brief). */
    fun groupTitle(t: DioChangeType): String = when (t) {
        DioChangeType.NEEDS_YOU -> DioGrammarStyle.title(DioGrammar.NEEDS_ME)
        DioChangeType.PROGRESSED -> "Progressed"
        DioChangeType.CHANGED -> "Changed"
        DioChangeType.SETTLED -> "Settled"
    }

    /** The four groups in a fixed order (NEEDS_YOU, PROGRESSED, CHANGED, SETTLED), empty ones dropped, newest first. */
    fun groups(changes: List<DioChange>): List<AwayGroup> = DioChangeType.entries.mapNotNull { t ->
        val mine = com.riyo.app.ui.dio.freeze.dioDistinctChanges(changes).filter { it.type == t }.sortedWith(compareByDescending<DioChange> { it.at }.thenBy { it.situationId })
        if (mine.isEmpty()) null else AwayGroup(t, groupTitle(t), mine)
    }

    fun headline(n: Int, coverage: AwayCoverage): String = when {
        n == 1 -> "1 thing changed while you were away."
        n > 1 -> "$n things changed while you were away."
        coverage.full -> "Nothing changed while you were away."
        else -> "Riyo recorded no changes while you were away."
    }

    /** "Everything else is quiet." ONLY when Riyo observed the whole away period and something did change. */
    fun quietLine(n: Int, coverage: AwayCoverage): String? = if (coverage.full && n > 0) QUIET else null

    fun coverage(lastLooked: Long, now: Long, gaps: List<LongRange>, visibility: VisibilityState?, retentionDays: Int): AwayCoverage =
        AwayCoverage(
            gaps = gaps.filter { it.first <= now && it.last >= lastLooked },
            notObservingNow = visibility != VisibilityState.OBSERVING,
            beyondRetention = lastLooked < now - retentionDays.coerceIn(1, 30) * DioWorldHomeText.DAY,
        )

    /** What Riyo couldn't see in the away period, in words (besides each gap's own CoverageBanner). */
    fun limits(c: AwayCoverage, retentionDays: Int): List<String> = buildList {
        if (c.notObservingNow) add("Riyo can't confirm it is seeing your notifications right now, so some changes may be missing.")
        if (c.beyondRetention) add("Riyo keeps notifications for ${retentionDays.coerceIn(1, 30)} days, so changes from before then aren't kept.")
    }
}

// ------------------------------------------------------------------ one area

enum class AreaFilter(val label: String) { OVERVIEW("Overview"), SITUATIONS("Situations"), CHANGES("Changes"), ARCHIVE("Archive"), APPS("Apps") }

data class DioAreaView(
    val area: DioAreaSummary?,
    val needsMe: List<DioSituation>,
    val happening: List<DioSituation>,
    val unknown: List<DioSituation>,
    val settled: List<DioSituation>,
    /** The type whose scene heads the page (the most frequent among open situations, else among all); null = generic. */
    val dominantType: DioSituationType?,
    /** The most recently updated open situation with a lifecycle path (its preview sits in the hero). */
    val lead: DioSituation?,
    val apps: List<DioAppProvenance.Item>,
    /** Changes since lastLooked in this area, newest first. */
    val changes: List<DioChange>,
    /** This area's earlier changes within retention (DioWorld.changes, at or before lastLooked), newest first. */
    val earlier: List<DioChange> = emptyList(),
) {
    val open: List<DioSituation> get() = needsMe + happening + unknown
    fun count(f: AreaFilter): Int? = when (f) {
        AreaFilter.OVERVIEW -> null
        AreaFilter.SITUATIONS -> open.size
        // Every change Riyo keeps for this area (since last looked + earlier), so the chip never says 0 over a list.
        AreaFilter.CHANGES -> changes.size + earlier.size
        AreaFilter.ARCHIVE -> settled.size
        AreaFilter.APPS -> apps.size
    }
}

object DioAreaText {
    const val NOT_FOUND = "Riyo doesn't have this area right now."
    const val EMPTY_OPEN = "No open situations in this area."
    const val EMPTY_ARCHIVE = "Nothing settled here within what Riyo keeps."
    const val EMPTY_APPS = "No app has a situation in this area right now."
    const val FIRST_VISIT_CHANGES = "Changes appear here after you have left Dio once; Riyo compares with that moment."
    const val NO_CHANGES = "No changes in this area since you last looked."
    const val NO_CHANGES_UNSEEN = "Riyo recorded no changes here since you last looked, but it couldn't observe all of that time."

    const val LOADING_TITLE = "Area"
    /** The three state words of the dots legend (the grammar titles Dio already uses). */
    const val LEGEND_NEEDS = "Needs me"
    const val LEGEND_WAY = "Happening"
    const val LEGEND_SETTLED = "Settled"
    /** Under a fog mark on an area that was not fully observed. */
    const val FOG_BODY = "A short list here is not a quiet one."

    /** The archive filter's empty line: "nothing" only when Riyo observed this area throughout. */
    fun archiveEmpty(coverage: DioCoverage?): String =
        if (coverage == DioCoverage.COVERED) EMPTY_ARCHIVE else "Nothing settled here that Riyo could see."

    const val EARLIER = "Earlier, within what Riyo keeps"
    const val EARLIER_LIMIT = 20
    private val CHANGE_ORDER = compareByDescending<DioChange> { it.at }.thenBy { it.situationId }.thenBy { it.type.ordinal }

    fun view(world: DioWorld, areaId: String): DioAreaView {
        val mine = world.situations.filter { it.areaId == areaId }
        val byRecent = compareByDescending<DioSituation> { it.updatedAt }.thenBy { it.id }
        val needs = DioGrammarStyle.sectionItems(DioGrammar.NEEDS_ME, mine)
        val hap = DioGrammarStyle.sectionItems(DioGrammar.HAPPENING, mine)
        val unk = DioGrammarStyle.sectionItems(DioGrammar.UNKNOWN, mine)
        val settled = DioGrammarStyle.sectionItems(DioGrammar.SETTLED, mine)
        val open = needs + hap
        val pool = open.ifEmpty { mine }
        val dominant = pool.groupBy { it.type }.entries
            .sortedWith(compareByDescending<Map.Entry<DioSituationType, List<DioSituation>>> { it.value.size }
                .thenByDescending { e -> e.value.maxOf { it.updatedAt } }.thenBy { it.key.ordinal })
            .firstOrNull()?.key
        return DioAreaView(
            area = world.areas.firstOrNull { it.areaId == areaId },
            needsMe = needs, happening = hap, unknown = unk, settled = settled,
            dominantType = dominant,
            lead = open.filter { it.stages.isNotEmpty() }.sortedWith(byRecent).firstOrNull(),
            apps = DioAppProvenance.of(mine),
            changes = com.riyo.app.ui.dio.freeze.dioDistinctChanges(world.changesSince.filter { it.areaId == areaId }).sortedWith(CHANGE_ORDER),
            earlier = world.changes.filter { it.areaId == areaId && (world.lastLooked == null || it.at <= world.lastLooked) }.sortedWith(CHANGE_ORDER),
        )
    }

    /** One line from real counts: "1 in Needs me · 2 happening · 3 settled recently"; never "quiet". */
    fun summary(v: DioAreaView): String {
        val parts = buildList {
            if (v.needsMe.isNotEmpty()) add("${v.needsMe.size} in Needs me")
            if (v.happening.isNotEmpty()) add("${v.happening.size} happening")
            if (v.unknown.isNotEmpty()) add("${v.unknown.size} not sure yet")
            if (v.settled.isNotEmpty()) add("${v.settled.size} settled recently")
        }
        return if (parts.isEmpty()) "No open or recently settled situations here." else parts.joinToString(" · ")
    }

    /**
     * Communication areas: "4 conversations · None in Needs me" from real counts (open conversations; settled ones are
     * in the Archive). Null when the area has no open conversation.
     */
    fun conversationLine(v: DioAreaView): String? {
        val convs = v.open.filter { it.type == DioSituationType.CONVERSATION }
        if (convs.isEmpty()) return null
        val n = convs.size
        val needs = convs.count { it.grammar == DioGrammar.NEEDS_ME }
        val noun = if (n == 1) "1 conversation" else "$n conversations"
        return "$noun · " + if (needs == 0) "None in Needs me" else "$needs in Needs me"
    }

    /** Riyo's hedged line for a conversation (the model's interpretation); null for other types or when none exists. */
    fun hedgedLine(s: DioSituation): String? = if (s.type == DioSituationType.CONVERSATION) s.interpretation else null

    fun changesEmpty(lastLooked: Long?, coverage: DioCoverage?): String = when {
        lastLooked == null -> FIRST_VISIT_CHANGES
        coverage == DioCoverage.COVERED -> NO_CHANGES
        else -> NO_CHANGES_UNSEEN
    }
}

/** Words never allowed on a world-stream surface (F1-7…F1-13, #49/AD-15, W-16, scores). Used by tests. */
val WORLD_BANNED = Regex("""(?i)(awaiting your reply|waiting on you|typing|\bscore|streak|\bAI\b|escalat|busier|quieter|needs you|\beta\b|minutes away|km away|nearby)""")
