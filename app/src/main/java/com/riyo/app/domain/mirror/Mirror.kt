package com.riyo.app.domain.mirror

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.EvidenceProducers
import com.riyo.app.evidence.EvidenceType
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.Window
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/*
 * PHASE 2C-1: LIFE MIRROR (docs/PHASE2C1_PLAN.md; owner decisions M1–M8, N1–N5; Freeze v1.0 §15–22).
 *
 * Tio is a deterministic template renderer and evidence synthesizer, not a language model (Freeze §17). Everything here
 * is pure: published evidence, coverage and fixed parameters go in; the same statements come out, always. Nothing here
 * reads a Moment's title, description, labels or a reflection note (B7, Freeze §22).
 */

/**
 * One statement the Mirror shows, as the screen sees it (cloud-readiness G3: the UI never holds the Room row).
 * [evidenceIds] is `;`-separated, exactly as stored.
 */
data class MirrorStatementView(
    val id: String,
    val weekStart: String,
    val template: String,
    val templateVersion: Int,
    val rank: Int,
    val text: String,
    val why: String,
    val evidenceIds: String,
    val linkId: String?,
)

/** One Mirror week: Monday 00:00 → next Monday 00:00 local (P7), with each day's real local hours (23 or 25 on DST days). */
data class MirrorWeek(val monday: LocalDate, val zone: ZoneId) {
    init { require(monday.dayOfWeek == DayOfWeek.MONDAY) { "a Mirror week starts on Monday" } }
    val start: Long get() = dayStart(monday)
    val end: Long get() = dayStart(monday.plusDays(7))
    val days: List<LocalDate> get() = (0L..6L).map { monday.plusDays(it) }
    fun dayStart(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    /** The day's local-hour windows (P12, Freeze §27: stored offsets); 23 or 25 of them on DST days. */
    fun hours(d: LocalDate): List<Window> = EvidenceProducers.windowsBetween(dayStart(d), dayStart(d.plusDays(1)), zone)
    fun dateOf(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    /** P8: available once the week has ended plus the settle window. */
    fun availableAt(params: MirrorParams): Long = end + params.settleMs

    companion object {
        fun containing(t: Long, zone: ZoneId) = MirrorWeek(
            Instant.ofEpochMilli(t).atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), zone)
        /** The newest week whose Mirror is available at [now] (P8). Whether it has any data is decided by the caller (N4). */
        fun latestAvailable(now: Long, zone: ZoneId, params: MirrorParams): MirrorWeek {
            val current = containing(now, zone)
            val previous = MirrorWeek(current.monday.minusWeeks(1), zone)
            return if (now >= previous.availableAt(params)) previous else MirrorWeek(current.monday.minusWeeks(2), zone)
        }
    }
}

/**
 * The owner-approved parameters (PHASE2C1_PLAN §2, M5, M7, N1). A Mirror keeps the [version] it was first generated with
 * (M2a); changing any value here means a new version.
 */
data class MirrorParams(
    val version: Int = 1,
    val maxStatements: Int = 3,                     // P1
    val settleMs: Long = 6 * 3_600_000L,            // P8
    val dayCoverage: Double = 0.80,                 // M5: a day (or window, or group) is usable at ≥ 80% of its hours covered
    val minUsableDays: Int = 4,                     // M5 global floor
    val minRatio: Double = 1.5,                     // M5 (C1, C2, C5)
    val minAbsPerHour: Double = 1.0,                // M5 (C1, C2, C5)
    val notifMinCount: Int = 15,                    // M5 C1, C2, C3
    val c2MinCoveredHours: Int = 20,                // M5 / P14
    val c3MinShare: Double = 0.60,                  // P13
    val c4MinMs: Long = 30 * 60_000L,               // P9
    val c4WindowStartMinute: Int = 6 * 60,          // M7 / N1: 06:00
    val c4WindowEndMinute: Int = 23 * 60,           //           23:00
    val checksMinCount: Int = 10,                   // M5 C5
    val tie: Double = 0.05,                         // P15
) {
    companion object { val CURRENT = MirrorParams() }
}

/** "One statement per measure" (N3): C1 and C2 share one. */
enum class Measure { NOTIFICATIONS_PER_HOUR, NOTIFICATION_SHARE, STRETCH, CHECKS_PER_HOUR }

/**
 * The template record (Freeze §18). Wording is owner-approved text (M6, C4 approved verbatim); placeholders are filled
 * with numbers, day names and clock times only.
 */
enum class MirrorTemplate(
    val version: Int,
    val level: String,
    val domain: Domain,
    val inputs: Set<EvidenceType>,
    val measure: Measure,
    val definition: String,
    val wording: String,
    val provenance: Provenance,
    val confidenceCap: Confidence,
    val hasRatio: Boolean,
) {
    C1(1, "B", Domain.DIO, setOf(EvidenceType.NOTIFICATION_SUMMARY), Measure.NOTIFICATIONS_PER_HOUR,
        "Highest and lowest day, notifications Riyo saw per covered hour",
        "Riyo saw the most notifications per hour on {day1} ({x} an hour) and the fewest on {day2} ({y} an hour).",
        Provenance.INFERRED, Confidence.MEDIUM, hasRatio = true),
    C2(1, "B", Domain.DIO, setOf(EvidenceType.NOTIFICATION_SUMMARY), Measure.NOTIFICATIONS_PER_HOUR,
        "Notifications Riyo saw per covered hour, Monday–Friday compared with Saturday–Sunday",
        "Riyo saw {x} notifications an hour Monday–Friday and {y} an hour Saturday–Sunday.",
        Provenance.INFERRED, Confidence.MEDIUM, hasRatio = true),
    C3(1, "B", Domain.DIO, setOf(EvidenceType.NOTIFICATION_SUMMARY), Measure.NOTIFICATION_SHARE,
        "Share of one day's notifications within a fixed clock window",
        "On {day1}, {p}% of the notifications Riyo saw came between {window}.",
        Provenance.INFERRED, Confidence.MEDIUM, hasRatio = true),
    C4(1, "B", Domain.FIO, setOf(EvidenceType.QUIET_PERIOD), Measure.STRETCH,
        "Longest observed stretch without a phone check that starts and ends within the same day's 06:00–23:00",
        "Between 06:00 and 23:00, your longest observed stretch without a phone check was {day1}, {start}–{end} ({duration}).",
        Provenance.INFERRED, Confidence.MEDIUM, hasRatio = false),
    C5(1, "B", Domain.FIO, setOf(EvidenceType.ATTENTION_WINDOW), Measure.CHECKS_PER_HOUR,
        "Highest and lowest day, phone checks per covered hour",
        "Phone checks per hour were highest on {day1} ({x}) and lowest on {day2} ({y}).",
        Provenance.INFERRED, Confidence.MEDIUM, hasRatio = true);

    fun render(values: Map<String, String>): String =
        values.entries.fold(wording) { s, (k, v) -> s.replace("{$k}", v) }.also { check('{' !in it) { "unfilled placeholder in $name" } }
}

/** Fixed text (owner-approved or frozen; M2b, N4, Freeze §15, OD-F9). */
object MirrorText {
    const val HEADER = "Your week, as Riyo saw it"
    const val BASED_ON = "Based on your digital activity, notifications and the moments you recorded."
    const val LIMITED = "Riyo had limited visibility into part of this week."
    const val NOTHING = "Nothing stood out this week."
    const val PROMPT = "Does this look like your week?"
    const val EXPIRED = "Riyo no longer keeps the data behind some of this week's observations."
    const val FIRST_WEEK = "Your first week appears after it ends, on Monday at 06:00."
    const val WHY_END = "Riyo chose this by a fixed rule. It doesn't know whether this matters to you."
}

/** Neutral formatting of the numbers placed into wording (no rounding that changes a comparison: one decimal). */
object MirrorFormat {
    fun day(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    fun rate(r: Double): String = String.format(Locale.ROOT, "%.1f", r)
    fun clock(t: Long, zone: ZoneId): String = Instant.ofEpochMilli(t).atZone(zone).toLocalTime().let { String.format(Locale.ROOT, "%02d:%02d", it.hour, it.minute) }
    fun duration(ms: Long): String {
        val min = ms / 60_000L
        return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
    }
    /** P13 windows by their fixed clock text. */
    fun window(w: ClockWindow): String = when (w) {
        ClockWindow.MORNING -> "00:00 and 11:59"; ClockWindow.AFTERNOON -> "12:00 and 17:59"; ClockWindow.EVENING -> "18:00 and 23:59"
    }
}

/** P13 fixed clock windows (local hour of the window start). */
enum class ClockWindow(val fromHour: Int, val toHourExclusive: Int) { MORNING(0, 12), AFTERNOON(12, 18), EVENING(18, 24) }
