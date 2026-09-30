package com.riyo.app.domain.behaviour

import java.time.LocalDate

/*
 * Phase 3B — explainable insights. Templated words over structured evidence: every insight says
 * what was noticed, why (the numbers), your usual, how often it was observed, how confident Riyo is,
 * and how it was calculated. No LLM. OBSERVED facts are kept apart from INFERRED (timing) ones.
 */

enum class Basis(val label: String) {
    OBSERVED("Observed"),
    INFERRED("Inferred from timing: it doesn't show why"),
}

data class Insight(
    val id: String,
    val basis: Basis,
    val title: String,
    val summary: String,
    /** "Why we think this": the measured numbers. */
    val why: String,
    /** "Your usual" (a range from your own comparable days), when there is one. */
    val usual: String?,
    /** "Observed": on how many days, or today. */
    val observed: String,
    val window: String?,
    val confidence: Confidence,
    val calculation: String,
    val related: List<String> = emptyList(),
) {
    /** Every string on screen (for privacy and wording tests). */
    val strings: List<String> get() = listOfNotNull(title, summary, why, usual, observed, window, calculation, basis.label) + related
}

/** Today so far, in rollup form, plus how far the day has got. */
data class TodayBehaviour(val rollup: DayRollup, val nowHour: Int, val isToday: Boolean)

object InsightEngine {
    private fun conf(n: Int): Confidence = when {
        n >= 10 -> Confidence.HIGH
        n >= 5 -> Confidence.MEDIUM
        else -> Confidence.INSUFFICIENT_DATA
    }

    private fun range(lo: Long, hi: Long, unit: String = "") = if (lo == hi) "$lo$unit" else "$lo–$hi$unit"
    private fun days(e: PatternEvidence, type: DayType) = "${e.observedDays} of your last ${e.consideredDays} ${type.plural}"

    fun fromPattern(p: BehaviourPattern, label: (String) -> String): Insight {
        val e = p.evidence
        val tentative = p.confidence == Confidence.LOW
        val w = if (p.startHour != null && p.endHour != null) SrioText.window(p.startHour, p.endHour) else null
        val usual = e.usualLow?.let { lo -> "Your usual: ${range(lo, e.usualHigh ?: lo)} (middle half of your ${p.dayType.plural})" }
        fun insight(title: String, summary: String, why: String, basis: Basis = Basis.OBSERVED, related: List<String> = emptyList()) =
            Insight(p.key, basis, if (tentative) "Possibly forming: ${title.replaceFirstChar { it.lowercase() }}" else title, summary, why,
                usual, days(e, p.dayType), w, p.confidence, "${e.rule} Measured: ${e.measure}.", related)
        return when (p.type) {
            PatternType.TIME_WINDOW_CHECKING -> insight(
                "Your ${SrioText.partOf(p.startHour!!).label.lowercase()} checking is consistent",
                "Typically ${e.typical} estimated phone checks between ${w}.",
                "${e.typical} estimated checks on a typical day it was seen, ${w}.",
                related = listOf("Repeated short sessions", "Context switching"),
            )
            PatternType.REPEATED_SHORT_SESSIONS -> {
                val app = label(e.packageName!!)
                insight("Short, repeated sessions in $app",
                    "$app often has runs of short sessions close together.",
                    "Typically ${e.typical} run${if (e.typical == 1L) "" else "s"} a day when seen.",
                    related = listOf("Checking at a regular time"))
            }
            PatternType.NOTIFICATION_LINKED -> insight(
                "You often open apps soon after their notifications",
                "Typically ${e.typical}% of notification bursts were followed by opening that app within 2 minutes.",
                "${e.typical}% of bursts on a typical day it was seen (a burst = notifications from one conversation close together).",
                basis = Basis.INFERRED,
            )
            PatternType.LATE_NIGHT_USE -> insight(
                "Screen time late at night",
                "Typically ${e.typical} minutes between 11 PM and 5 AM.",
                "${e.typical} minutes on a typical night it was seen.",
            )
            PatternType.HIGH_CONTEXT_SWITCHING -> insight(
                "A lot of app switching, $w",
                "Typically ${e.typical} app switches between $w.",
                "${e.typical} switches on a typical day it was seen. Switching is information, not a judgement.",
            )
            PatternType.LONG_STRETCH -> insight(
                if (p.startHour != null) "Long uninterrupted stretches, usually in the ${SrioText.partOf(p.startHour).label.lowercase()}"
                else "Long uninterrupted stretches",
                "Typically ${e.typical} minutes in one app without switching.",
                "Your longest single-app stretch was ${e.typical} minutes on a typical day it was seen.",
            ).copy(window = null)
            PatternType.WEEKDAY_WEEKEND_DIFFERENCE -> Insight(
                p.key, Basis.OBSERVED, "Weekdays and weekends look different",
                "Typically ${SrioText.duration(e.extra.getValue("weekday") * 60_000)} on weekdays and " +
                    "${SrioText.duration(e.extra.getValue("weekend") * 60_000)} on weekend days.",
                "Medians of ${e.extra["weekdays"]} weekdays and ${e.extra["weekendDays"]} weekend days. This describes a difference; neither is better.",
                null, "${e.extra["weekdays"]} weekdays, ${e.extra["weekendDays"]} weekend days", null, p.confidence, e.rule,
            )
        }
    }

    /**
     * Today (or a past day) against your usual, only where a fair comparison exists: a part of the
     * day that has ended (never half an evening against whole ones), or a whole-day measure already
     * above your usual whole day. Differences under max(3, 20 %) aren't mentioned.
     */
    fun todayVsUsual(
        today: TodayBehaviour,
        history: BehaviourHistory,
        appSessionsToday: Map<String, Int> = emptyMap(),
        appSessionsUsual: Map<String, List<Long>> = emptyMap(),
        label: (String) -> String = { it },
    ): List<Insight> {
        if (!history.enough) return emptyList()
        val c = conf(history.days.size)
        val out = mutableListOf<Insight>()
        val r = today.rollup
        fun notable(x: Long, lo: Long, hi: Long) = (x > hi && x - hi >= maxOf(3L, hi / 5)) || (x < lo && lo - x >= maxOf(3L, lo / 5))
        fun direction(x: Long, hi: Long) = if (x > hi) "higher" else "lower"

        if (r.checks != null) DayPart.entries.forEach { part ->
            val ended = !today.isToday || (part != DayPart.LATE_NIGHT && today.nowHour > part.hours.last())
            if (!ended) return@forEach
            val x = part.hours.sumOf { r.hourChecks[it] }.toLong()
            val usual = history.days.filter { it.checks != null }.map { d -> part.hours.sumOf { d.hourChecks[it] }.toLong() }
            if (usual.size < history.need) return@forEach
            val (lo, hi) = Stats.usual(usual)
            if (notable(x, lo, hi)) out += Insight(
                "today:${part.name}", Basis.OBSERVED,
                "Your ${part.label.lowercase()} checking was ${direction(x, hi)} than your usual",
                "$x estimated phone checks in the ${part.label.lowercase()}.",
                "$x screen-on periods of 2 s or longer, ${SrioText.window(part.hours.first(), (part.hours.last() + 1) % 24)}.",
                "Your usual: ${range(lo, hi)} (middle half of your last ${usual.size} ${history.type.plural})",
                if (today.isToday) "Today" else today.rollup.day.toString(), part.label, conf(usual.size),
                "Estimated checks are screen-on periods of at least 2 seconds. Compared with the same part of the day on your own comparable days.",
            )
        }
        appSessionsToday.forEach { (pkg, x) ->
            val usual = appSessionsUsual[pkg] ?: return@forEach
            if (usual.size < history.need) return@forEach
            val (lo, hi) = Stats.usual(usual)
            // Mid-day, only "already above your usual whole day" is fair.
            if (x > hi && x - hi >= maxOf(3L, hi / 5)) out += Insight(
                "today:app:$pkg", Basis.OBSERVED,
                "${label(pkg)} sessions are higher than your usual",
                "${label(pkg)}: $x sessions${if (today.isToday) " so far today" else ""}.",
                "$x separate times ${label(pkg)} came to the screen.",
                "Your usual for a whole ${history.type.label}: ${range(lo, hi)}",
                if (today.isToday) "Today" else today.rollup.day.toString(), null, conf(usual.size),
                "Sessions are stretches of an app on screen (screens of one app within 2 s count once). Compared with your own comparable days.",
            )
        }
        if (!today.isToday && r.linked != null) {
            val usual = history.days.mapNotNull { it.linked?.toLong() }
            if (usual.size >= history.need) {
                val (lo, hi) = Stats.usual(usual)
                if (notable(r.linked.toLong(), lo, hi)) out += Insight(
                    "day:linked", Basis.INFERRED, "Notification-linked interactions were ${direction(r.linked.toLong(), hi)} than usual",
                    "${r.linked} app opens came within 2 minutes of that app's notification.", "${r.linked} such opens.",
                    "Your usual: ${range(lo, hi)}", r.day.toString(), null, conf(usual.size),
                    "A session of an app starting within 2 minutes of a notification from that app. Timing only.",
                )
            }
        }
        return out.sortedByDescending { it.confidence.ordinal }
    }

    /** The one observation Today shows: the most confident comparison, else the most confident pattern (MEDIUM or better). */
    fun headline(today: List<Insight>, patterns: List<Insight>): Insight? =
        (today + patterns).filter { it.confidence >= Confidence.MEDIUM }.maxWithOrNull(
            compareBy<Insight> { it.confidence.ordinal }.thenBy { if (it.id.startsWith("today:")) 1 else 0 })
}

/** One dimension of the Personal Attention Profile: a measured statement, never a label. */
data class ProfileDimension(val name: String, val statement: String, val confidence: Confidence, val basis: Basis, val detail: String)

object BehaviourProfile {
    const val NEED_DAYS = 5

    /**
     * @param days complete measured days (both day types), newest first, within the last 28 days
     * @param shares per category, its share of each day's app time (0..1), same days
     */
    fun build(days: List<DayRollup>, shares: Map<AttentionCategory, List<Double>> = emptyMap()): List<ProfileDimension> {
        val n = days.size
        fun conf(k: Int) = when { k >= 10 -> Confidence.HIGH; k >= NEED_DAYS -> Confidence.MEDIUM; else -> Confidence.INSUFFICIENT_DATA }
        fun dim(name: String, k: Int, basis: Basis = Basis.OBSERVED, detail: String, statement: () -> String) =
            if (k < NEED_DAYS) ProfileDimension(name, "${SrioText.NOT_ENOUGH} ($k of $NEED_DAYS days)", Confidence.INSUFFICIENT_DATA, basis, detail)
            else ProfileDimension(name, statement(), conf(k), basis, detail)
        fun med(v: List<Long>) = Baseline.median(v)

        val withBursts = days.filter { (it.bursts ?: 0) >= 5 }
        val withScreens = days.filter { it.checks != null }
        return listOf(
            dim("Notification responsiveness", withBursts.size, Basis.INFERRED,
                "Bursts are notifications from one conversation close together. Only days measured with notification analysis on.") {
                "On a typical day, ${med(withBursts.map { ((it.responseRate ?: 0.0) * 100).toLong() })}% of notification bursts were followed by opening that app within 2 minutes."
            },
            dim("Repeated checking", n, detail = "A run is 3 or more sessions of one app, each under a minute, close together.") {
                "Typically ${med(days.map { it.repeatedRuns.toLong() })} runs of short, repeated sessions a day."
            },
            dim("Focus continuity", n, detail = "The longest time one app stayed on screen without a switch (not a measure of intent).") {
                val part = days.mapNotNull { it.longestHour }.groupingBy { SrioText.partOf(it) }.eachCount().maxByOrNull { it.value }?.key
                "Your longest single-app stretch is typically ${SrioText.duration(med(days.map { it.longestMs }))}" +
                    (part?.let { ", most often in the ${it.label.lowercase()}." } ?: ".")
            },
            dim("Context switching", n, detail = "Switches per hour of phone use: opening another app within a minute, screen on.") {
                val perHour = days.filter { it.activeHours > 0 }.map { (it.switches * 10L / it.activeHours) }
                "Typically ${med(perHour) / 10.0} app switches per hour of phone use."
            },
            dim("Evening checking", withScreens.size, detail = "Screen-on periods of 2 s or longer, 5–9 PM.") {
                "Typically ${med(withScreens.map { d -> DayPart.EVENING.hours.sumOf { d.hourChecks[it] }.toLong() })} estimated checks in the evening."
            },
            dim("Night use", n, detail = "Screen attention between 11 PM and 5 AM.") {
                "Typically ${SrioText.duration(med(days.map { it.lateNightMs }))} between 11 PM and 5 AM."
            },
            dim("Communication", shares[AttentionCategory.COMMUNICATION]?.size ?: 0,
                detail = "Share of app time in apps categorised as Communication (by you, or from the conversations Riyo has seen).") {
                "Communication apps are typically ${(med(shares.getValue(AttentionCategory.COMMUNICATION).map { (it * 100).toLong() }))}% of your app time."
            },
            dim("Entertainment", shares[AttentionCategory.ENTERTAINMENT]?.size ?: 0,
                detail = "Share of app time in apps categorised as Entertainment (by you, or as the app declares itself).") {
                "Entertainment apps are typically ${(med(shares.getValue(AttentionCategory.ENTERTAINMENT).map { (it * 100).toLong() }))}% of your app time."
            },
        )
    }
}

/** Days kept apart by type, described side by side (never one judged against the other). */
data class TypeSummary(val type: DayType, val days: Int, val screenMin: Long?, val unlocks: Long?, val checks: Long?, val switches: Long?)

object DayTypes {
    fun summarize(days: List<DayRollup>, complete: Set<LocalDate>): List<TypeSummary> = DayType.entries.map { t ->
        val d = days.filter { it.day in complete && DayType.of(it.day) == t }
        val ok = d.size >= Baseline.need(t)
        TypeSummary(t, d.size,
            if (ok) Baseline.median(d.map { it.screenMin.toLong() }) else null,
            if (ok) Baseline.median(d.map { it.unlocks.toLong() }) else null,
            if (ok) d.mapNotNull { it.checks?.toLong() }.takeIf { it.size >= Baseline.need(t) }?.let(Baseline::median) else null,
            if (ok) Baseline.median(d.map { it.switches.toLong() }) else null)
    }
}
