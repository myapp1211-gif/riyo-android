package com.riyo.app.ui.dio.freeze

import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.domain.engine.dio.world.DioWorld
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * DIO FREEZE — the pure rules behind the components (no Compose): tree layout, badge rule, glow, grammar tones,
 * lifecycle marks, scene choice, time and coverage wording, deterministic search intents, app provenance.
 * Everything is a function of the contract types (domain/engine/dio/world/DioWorldModel.kt); nothing is invented.
 */

// ------------------------------------------------------------------ grammar tones

/** The visual tone of a grammar. UNKNOWN is NEUTRAL: it never borrows the Needs-me tone. */
enum class DioTone { NEEDS, LIVE, SETTLED, NEUTRAL }

object DioGrammarStyle {
    fun tone(g: DioGrammar): DioTone = when (g) {
        DioGrammar.NEEDS_ME -> DioTone.NEEDS
        DioGrammar.HAPPENING -> DioTone.LIVE
        DioGrammar.SETTLED -> DioTone.SETTLED
        DioGrammar.UNKNOWN -> DioTone.NEUTRAL
    }
    /** Section headers (on-screen copy). */
    fun title(g: DioGrammar): String = when (g) {
        DioGrammar.NEEDS_ME -> "Needs me"
        DioGrammar.HAPPENING -> "Happening"
        DioGrammar.SETTLED -> "Settled"
        DioGrammar.UNKNOWN -> "Not sure yet"
    }
    /** Only NEEDS_ME is outside signed rev 2.6 wording (V4:340 / AC-A5): it always carries the Prototype marker. */
    fun prototypeMarked(g: DioGrammar): Boolean = g == DioGrammar.NEEDS_ME
    /** The items a grammar section shows: exactly that grammar (so UNKNOWN can never appear under Needs me). */
    fun sectionItems(g: DioGrammar, all: List<DioSituation>): List<DioSituation> =
        all.filter { it.grammar == g }.sortedWith(compareByDescending<DioSituation> { it.updatedAt }.thenBy { it.id })
}

/** The UnknownCard's tone: always NEUTRAL (asserted by tests: never the Needs-me style). */
val UNKNOWN_CARD_TONE: DioTone = DioGrammarStyle.tone(DioGrammar.UNKNOWN)

// ------------------------------------------------------------------ area badge + glow

object AreaBadgeRule {
    /** The badge text, or null when nothing needs the user there. Badge == needsMeCount only. */
    fun text(needsMeCount: Int): String? = when {
        needsMeCount <= 0 -> null
        needsMeCount > 99 -> "99+"
        else -> needsMeCount.toString()
    }
}

object AreaGlowRule {
    /** Glow opacity from activityLevel (0..1). 0 → no glow (a dim leaf). Never drawn for NOT_OBSERVED (unknown ≠ dark). */
    fun alpha(activity: Float, coverage: DioCoverage): Float = when {
        coverage == DioCoverage.NOT_OBSERVED -> 0f
        activity <= 0f -> 0f
        else -> 0.18f + 0.52f * activity.coerceIn(0f, 1f)
    }
    /** Glow radius as a multiple of the node radius. */
    fun radiusFactor(activity: Float): Float = 1.25f + 0.95f * activity.coerceIn(0f, 1f)
    /** A leaf is dim when Riyo kept nothing there in the period and nothing is open (never called "quiet" on screen). */
    fun dim(a: DioAreaSummary): Boolean = a.activityLevel <= 0f && a.needsMeCount == 0 && a.happening == 0
    /** Only areas with HAPPENING situations may breathe (addendum: subtle motion only there). */
    fun breathes(a: DioAreaSummary): Boolean = a.happening > 0 && a.coverage != DioCoverage.NOT_OBSERVED
    /** Coverage is incomplete: drawn dashed, never as certainty. */
    fun uncertain(a: DioAreaSummary): Boolean = a.coverage != DioCoverage.COVERED
}

// ------------------------------------------------------------------ tree layout

/**
 * The tree's geography. Each default area has a STABLE slot (the world keeps its shape day to day), tuned to the
 * mockup: Work at the crown, Money and Personal either side, Shopping on the trunk, Travel and Entertainment low.
 * Coordinates are in "width units": x in 0..1 of the width, y in 0..[TreeLayout.heightRatio] (height / width).
 * Custom areas fill extra rows ABOVE the crown (the tree grows taller), three per row.
 */
data class TreeLeaf(val areaId: String, val x: Float, val y: Float)
data class TreeLayout(val leaves: List<TreeLeaf>, val heightRatio: Float, val trunkTopY: Float)

object DioTreeLayout {
    const val BASE_RATIO = 1.1667f            // 360 x 420 at the reference width
    const val EXTRA_ROW = 0.24f
    /** Leaf hit box at the reference width (dp): node + label, ≥ 48dp in both directions. */
    const val LEAF_W_DP = 88f
    const val LEAF_ABOVE_DP = 30f              // from the node centre to the top of the hit box
    const val LEAF_BELOW_DP = 48f              // from the node centre to the bottom (label included)
    const val NODE_DP = 52f

    /** Base slots (x, y as a fraction of the base height). */
    private val slots: Map<String, Pair<Float, Float>> = linkedMapOf(
        "WORK" to (0.56f to 0.08f),
        "FINANCE" to (0.26f to 0.20f),
        "PERSONAL" to (0.82f to 0.20f),
        "CALENDAR" to (0.56f to 0.31f),
        "OTHER" to (0.14f to 0.39f),
        "SOCIAL" to (0.85f to 0.47f),
        "SHOPPING" to (0.44f to 0.51f),
        "NEWS" to (0.14f to 0.59f),
        "ENTERTAINMENT" to (0.80f to 0.71f),
        "TRAVEL_DELIVERY" to (0.20f to 0.79f),
    )
    private val extraX = listOf(0.18f, 0.50f, 0.82f)

    fun layout(areaIds: List<String>): TreeLayout {
        val known = areaIds.filter { it in slots }
        val extra = areaIds.filter { it !in slots }
        val rows = (extra.size + extraX.size - 1) / extraX.size
        val lift = rows * EXTRA_ROW
        val leaves = areaIds.map { id ->
            val s = slots[id]
            if (s != null) TreeLeaf(id, s.first, lift + s.second * BASE_RATIO)
            else {
                val k = extra.indexOf(id)
                val row = k / extraX.size
                // Row 0 is the one nearest the crown.
                TreeLeaf(id, extraX[k % extraX.size], lift - (row + 1) * EXTRA_ROW + 0.10f)
            }
        }
        check(known.size + extra.size == areaIds.size)
        return TreeLayout(leaves, BASE_RATIO + lift, lift + 0.36f * BASE_RATIO)
    }

    const val REFERENCE_WIDTH_DP = 360f

    /** The leaf geometry scales with the tree's width (the whole tree is one drawing). */
    fun scale(widthDp: Float): Float = widthDp / REFERENCE_WIDTH_DP

    /** Hit box of a leaf in dp for a tree [widthDp] wide (left, top, right, bottom). */
    fun hitBox(leaf: TreeLeaf, widthDp: Float): FloatArray {
        val k = scale(widthDp)
        val cx = leaf.x * widthDp; val cy = leaf.y * widthDp
        val half = LEAF_W_DP * k / 2f
        return floatArrayOf(cx - half, cy - LEAF_ABOVE_DP * k, cx + half, cy + LEAF_BELOW_DP * k)
    }
}

// ------------------------------------------------------------------ lifecycle

enum class StageMark { DONE, CURRENT, AHEAD }

object SituationLifecycleRules {
    /** done / current / ahead from DioStage (works for any type). A stage that is both reached and current is CURRENT. */
    fun marks(stages: List<DioStage>): List<StageMark> = stages.map {
        when { it.current -> StageMark.CURRENT; it.reached -> StageMark.DONE; else -> StageMark.AHEAD }
    }
    /** Spoken summary: "Stage 3 of 5: Shipped. Done: Ordered, Packed. Ahead: Out for delivery, Delivered." */
    fun description(stages: List<DioStage>): String {
        if (stages.isEmpty()) return "No known stages."
        val m = marks(stages)
        val cur = m.indexOf(StageMark.CURRENT)
        return buildString {
            if (cur >= 0) append("Stage ${cur + 1} of ${stages.size}: ${stages[cur].label}. ")
            val done = stages.filterIndexed { i, _ -> m[i] == StageMark.DONE }.map { it.label }
            val ahead = stages.filterIndexed { i, _ -> m[i] == StageMark.AHEAD }.map { it.label }
            if (done.isNotEmpty()) append("Done: ${done.joinToString(", ")}. ")
            if (ahead.isNotEmpty()) append("Ahead: ${ahead.joinToString(", ")}.")
        }.trim()
    }
}

// ------------------------------------------------------------------ scenes

enum class DioSceneKind { STREET_VAN, RUNWAY_PLANE, ROAD_CAR, DOCUMENT, CONVERSATION, BUILDING, GENERIC }

fun DioSituationType.scene(): DioSceneKind = when (this) {
    DioSituationType.DELIVERY, DioSituationType.FOOD_ORDER -> DioSceneKind.STREET_VAN
    DioSituationType.FLIGHT -> DioSceneKind.RUNWAY_PLANE
    DioSituationType.RIDE -> DioSceneKind.ROAD_CAR
    DioSituationType.BILL, DioSituationType.PAYMENT, DioSituationType.REFUND, DioSituationType.APPLICATION -> DioSceneKind.DOCUMENT
    DioSituationType.CONVERSATION -> DioSceneKind.CONVERSATION
    DioSituationType.TRAVEL_BOOKING, DioSituationType.MEETING -> DioSceneKind.BUILDING
    DioSituationType.OTHER -> DioSceneKind.GENERIC
}

// ------------------------------------------------------------------ time + coverage wording

object DioTime {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dayClock = DateTimeFormatter.ofPattern("EEE h:mm a", Locale.ENGLISH)
    private val dateClock = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)

    /** Short relative time: "Now", "5m", "2h", "Yesterday", "3 days", "16 Oct". Deterministic in (at, now, zone). */
    fun ago(at: Long, now: Long, zone: ZoneId): String {
        val d = now - at
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val then = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        return when {
            d < MIN -> "Now"
            d < HOUR -> "${d / MIN}m"
            then == today -> "${d / HOUR}h"
            then == today.minusDays(1) -> "Yesterday"
            then.isAfter(today.minusDays(7)) -> "${java.time.temporal.ChronoUnit.DAYS.between(then, today)} days"
            else -> dayMonth.format(Instant.ofEpochMilli(at).atZone(zone))
        }
    }

    /** A point in time for sentences: "9:40 PM" (today), "Mon 9:40 PM" (this week), "14 Oct, 9:40 PM". */
    fun point(at: Long, now: Long, zone: ZoneId): String {
        val z = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            z.toLocalDate() == today -> clock.format(z)
            z.toLocalDate().isAfter(today.minusDays(7)) -> dayClock.format(z)
            else -> dateClock.format(z)
        }
    }

    fun date(at: Long, zone: ZoneId): String = dayMonth.format(Instant.ofEpochMilli(at).atZone(zone))
}

object DioCoverageText {
    const val TITLE = "Your digital world may be incomplete."
    const val ACTION = "Review coverage"
    fun banner(gap: LongRange, now: Long, zone: ZoneId): String =
        "$TITLE Riyo couldn't observe activity from ${DioTime.point(gap.first, now, zone)} to ${DioTime.point(gap.last, now, zone)}."
    /** The tree overlay line when any area or the period is not fully observed. */
    const val TREE = "Coverage incomplete"
    fun areaLine(c: DioCoverage): String? = when (c) {
        DioCoverage.COVERED -> null
        DioCoverage.PARTIAL -> "Riyo could observe only part of this area."
        DioCoverage.NOT_OBSERVED -> "Riyo couldn't observe this area."
    }
}

// ------------------------------------------------------------------ one situation, once

/**
 * A situation appears ONCE in a record of changes. The model can hold two change rows for one situationId (e.g. "Now in
 * Needs me" and "Boarding -> Gate changed"); presentation keeps the latest, and on a tie the most significant type
 * (Needs me > Moved forward > Changed > Settled). Counts of "things that changed" are counts of the result. Order is kept.
 */
fun dioDistinctChanges(changes: List<com.riyo.app.domain.engine.dio.world.DioChange>): List<com.riyo.app.domain.engine.dio.world.DioChange> {
    val keep = changes.groupBy { it.situationId }.mapValues { (_, l) ->
        l.sortedWith(compareByDescending<com.riyo.app.domain.engine.dio.world.DioChange> { it.at }.thenBy { it.type.ordinal }).first()
    }
    return changes.filter { it === keep[it.situationId] }
}

// ------------------------------------------------------------------ change wording

object DioChangeStyle {
    fun label(t: DioChangeType): String = when (t) {
        DioChangeType.NEEDS_YOU -> "Now in Needs me"
        DioChangeType.PROGRESSED -> "Moved forward"
        DioChangeType.CHANGED -> "Changed"
        DioChangeType.SETTLED -> "Settled"
    }
    fun tone(t: DioChangeType): DioTone = when (t) {
        DioChangeType.NEEDS_YOU -> DioTone.NEEDS
        DioChangeType.PROGRESSED -> DioTone.LIVE
        DioChangeType.CHANGED -> DioTone.LIVE
        DioChangeType.SETTLED -> DioTone.SETTLED
    }
    /** "While you were away": a one-line summary by type, in a fixed order; no change → null. */
    fun summary(types: List<DioChangeType>): String? {
        if (types.isEmpty()) return null
        val parts = DioChangeType.entries.mapNotNull { t ->
            val n = types.count { it == t }
            if (n == 0) null else when (t) {
                DioChangeType.NEEDS_YOU -> "$n now in Needs me"
                DioChangeType.PROGRESSED -> "$n moved forward"
                DioChangeType.CHANGED -> "$n changed"
                DioChangeType.SETTLED -> "$n settled"
            }
        }
        return parts.joinToString(" · ")
    }
}

// ------------------------------------------------------------------ app provenance

object DioAppProvenance {
    /** [source] = the app label (DioSituation.sources); [packageName] = its package when known (icon, app route). */
    data class Item(val source: String, val situations: Int, val needsMe: Int, val packageName: String? = null) {
        /** The key for icons and the app route: the package when known, else the source string. */
        val pkg: String get() = packageName ?: source
    }

    /** Each source app with the number of situations it backs (an app in several sources counts once per situation). */
    fun of(situations: List<DioSituation>): List<Item> {
        val pkgOf = HashMap<String, String>()
        situations.forEach { s -> s.sources.forEachIndexed { i, l -> s.packageOf(i)?.let { pkgOf.putIfAbsent(l, it) } } }
        return situations.flatMap { s -> s.sources.distinct().map { it to s } }
            .groupBy({ it.first }, { it.second })
            .map { (src, list) -> Item(src, list.size, list.count { it.grammar == DioGrammar.NEEDS_ME }, pkgOf[src]) }
            .sortedWith(compareByDescending<Item> { it.situations }.thenBy { it.source })
    }

    fun line(i: Item): String = buildString {
        append("${i.situations} situation${if (i.situations == 1) "" else "s"}")
        if (i.needsMe > 0) append(" · ${i.needsMe} in Needs me")
    }
}

// ------------------------------------------------------------------ deterministic search intents

enum class DioIntentKind { GRAMMAR, TYPE, AREA, APP, SITUATION }
data class DioIntent(val kind: DioIntentKind, val label: String, val target: String, val count: Int)

/**
 * Search suggestions, deterministic (no LLM, no ranking model): case-insensitive word-prefix matching over Riyo's own
 * words (situation titles, area labels, app labels, type and grammar names). Empty query → shortcuts for what exists.
 * Ordered by kind, then count (desc), then label. Never stores a query.
 */
object DioSearchIntents {
    const val PLACEHOLDER = "Search your digital world…"
    const val LIMIT = 8

    private val typeWords: Map<DioSituationType, Pair<String, List<String>>> = mapOf(
        DioSituationType.DELIVERY to ("Orders & deliveries" to listOf("order", "delivery", "deliveries", "package", "parcel", "shipping")),
        DioSituationType.FOOD_ORDER to ("Food orders" to listOf("food", "order", "meal")),
        DioSituationType.RIDE to ("Rides" to listOf("ride", "cab", "taxi", "car")),
        DioSituationType.FLIGHT to ("Flights" to listOf("flight", "plane", "airport", "boarding", "gate")),
        DioSituationType.TRAVEL_BOOKING to ("Bookings" to listOf("booking", "hotel", "stay", "trip", "travel")),
        DioSituationType.BILL to ("Bills" to listOf("bill", "due", "invoice")),
        DioSituationType.PAYMENT to ("Payments" to listOf("payment", "paid", "debit", "upi", "bank")),
        DioSituationType.REFUND to ("Refunds" to listOf("refund", "return")),
        DioSituationType.CONVERSATION to ("Conversations" to listOf("conversation", "message", "chat")),
        DioSituationType.MEETING to ("Meetings" to listOf("meeting", "call", "event")),
        DioSituationType.APPLICATION to ("Applications" to listOf("application", "job", "apply")),
        DioSituationType.OTHER to ("Other" to listOf("other")),
    )

    private fun words(s: String) = s.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    private fun matches(q: String, text: String): Boolean {
        val qs = words(q); if (qs.isEmpty()) return false
        val ws = words(text)
        return qs.all { qw -> ws.any { it.startsWith(qw) } }
    }

    fun suggest(query: String, world: DioWorld, appLabel: (String) -> String): List<DioIntent> {
        val sit = world.situations
        val out = mutableListOf<DioIntent>()
        val q = query.trim()
        fun grammar(g: DioGrammar) = DioIntent(DioIntentKind.GRAMMAR, DioGrammarStyle.title(g), "grammar:${g.name}", sit.count { it.grammar == g })
        if (q.isEmpty()) {
            listOf(DioGrammar.NEEDS_ME, DioGrammar.HAPPENING, DioGrammar.SETTLED).map(::grammar).filter { it.count > 0 }.forEach(out::add)
            typeWords.forEach { (t, lw) -> val n = sit.count { it.type == t }; if (n > 0) out += DioIntent(DioIntentKind.TYPE, lw.first, "type:${t.name}", n) }
            return order(out)
        }
        DioGrammar.entries.filter { it != DioGrammar.UNKNOWN }.map(::grammar).filter { it.count > 0 && matches(q, it.label) }.forEach(out::add)
        typeWords.forEach { (t, lw) ->
            val n = sit.count { it.type == t }
            if (n > 0 && (matches(q, lw.first) || lw.second.any { w -> words(q).all { w.startsWith(it) } }))
                out += DioIntent(DioIntentKind.TYPE, lw.first, "type:${t.name}", n)
        }
        world.areas.filter { matches(q, it.label) }.forEach { a ->
            out += DioIntent(DioIntentKind.AREA, a.label, "area:${a.areaId}", sit.count { it.areaId == a.areaId })
        }
        DioAppProvenance.of(sit).forEach { p ->
            val l = appLabel(p.source)
            if (matches(q, l)) out += DioIntent(DioIntentKind.APP, l, "app:${p.source}", p.situations)
        }
        sit.filter { matches(q, it.title) }.forEach { s -> out += DioIntent(DioIntentKind.SITUATION, s.title, "situation:${s.id}", 1) }
        return order(out)
    }

    private fun order(l: List<DioIntent>): List<DioIntent> =
        l.distinctBy { it.target }
            .sortedWith(compareBy<DioIntent> { it.kind.ordinal }.thenByDescending { it.count }.thenBy { it.label })
            .take(LIMIT)
}
