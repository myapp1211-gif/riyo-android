package com.riyo.app.ui.dio.dial.home

import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialFog
import com.riyo.app.domain.engine.dio.dial.DialSpec
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/*
 * DIO DAY DIAL, screen copy and rules (PROTOTYPE; no Compose, no Android). Every line is a function of the DialSpec, so
 * nothing here can claim more than the data does: no "calm" over fog, no "awaiting your reply", UNKNOWN never needs you
 * (the spec never puts it there), no scores or streaks.
 */
object DialText {
    // ---- time

    /** Local clock text for an hour-of-day in [0, 24]: 14.5 -> "2:30 pm", 0 -> "12:00 am". */
    fun clock(hour: Float): String {
        // Floor to the minute (what DateTimeFormatter shows for the same instant); the epsilon absorbs float error (11:55 = 714.99997).
        val m = Math.floor(hour * 60.0 + 0.001).toInt().coerceIn(0, 1440)
        val h24 = (m / 60) % 24
        val mm = m % 60
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        return "$h12:${mm.toString().padStart(2, '0')} ${if (h24 < 12) "am" else "pm"}"
    }

    private fun meridiem(hour: Float): String = clock(hour).takeLast(2)

    /** "5:13 to 6:55 am" when both ends share am/pm, else "11:40 am to 1:05 pm". */
    fun range(fromHour: Float, toHour: Float): String {
        val a = clock(fromHour); val b = clock(toHour)
        return if (meridiem(fromHour) == meridiem(toHour)) "${a.dropLast(3)} to $b" else "$a to $b"
    }

    /** "Sat · 2:40 pm" (the header); the day name comes from the dial's own day start in [zone]. */
    fun dayAndTime(spec: DialSpec, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val day = Instant.ofEpochMilli(spec.dayStartMillis).atZone(zone).dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        return "$day · ${clock(spec.nowHour)}"
    }

    // ---- fog

    /** Hours of fog that fall between midnight and now. */
    fun fogHoursSoFar(spec: DialSpec): Float =
        spec.fog.sumOf { f -> (minOf(f.toHour, spec.nowHour) - maxOf(f.fromHour, 0f)).coerceAtLeast(0f).toDouble() }.toFloat()

    fun hasFog(spec: DialSpec): Boolean = spec.fog.isNotEmpty()

    /** Half or more of today so far was not observed (internal; nothing words it any more). */
    fun mostlyFog(spec: DialSpec): Boolean = spec.nowHour > 0f && fogHoursSoFar(spec) >= spec.nowHour / 2f

    /** Nothing open AND every hour observed (the only state allowed to say "nothing is open"). */
    fun isEmptyAndObserved(spec: DialSpec): Boolean = spec.arcs.isEmpty() && spec.fog.isEmpty()

    // ---- headline fallbacks (the spec's own headline wins whenever it has one)

    const val EMPTY_HEADLINE = "Nothing is open."
    const val EMPTY_SUBLINE = "Riyo is watching your notifications now."
    /** A18: not fully observed and nothing drawn: the plain count, no verdict. */
    const val NO_CLAIM_HEADLINE = "0 things on the dial"

    fun headline(spec: DialSpec): String = spec.headline.ifBlank {
        when {
            isEmptyAndObserved(spec) -> EMPTY_HEADLINE
            spec.arcs.isEmpty() -> NO_CLAIM_HEADLINE
            else -> ""
        }
    }

    fun subline(spec: DialSpec): String = spec.subline.ifBlank {
        when {
            isEmptyAndObserved(spec) -> EMPTY_SUBLINE
            else -> ""
        }
    }.trim()

    // ---- accessibility sentence for the dial

    private val WORDS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    private fun word(n: Int) = WORDS.getOrNull(n) ?: n.toString()
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** "Day dial. Three things need you, three on their way, nine settled." No fog clause: spoken text never words what is not shown (A18). */
    fun describe(spec: DialSpec): String {
        val n = spec.needsYou.size; val w = spec.onItsWay.size; val s = spec.settled.size
        val needs = when (n) { 0 -> "Nothing needs you"; 1 -> "One thing needs you"; else -> "${cap(word(n))} things need you" }
        val way = when (w) { 0 -> "none on their way"; 1 -> "one on its way"; else -> "${word(w)} on their way" }
        val done = if (s == 0) "none settled" else "${word(s)} settled"
        return "Day dial. $needs, $way, $done."
    }

    /** The detail dial: one situation on the day. */
    fun describeOne(arc: DialArc, spec: DialSpec): String {
        return "Day dial for ${arc.title}. ${arc.statusLine}. ${bandLabel(arc.band)}."
    }

    // ---- rows

    fun bandLabel(b: DialBand): String = when (b) {
        DialBand.NEEDS_YOU -> "Needs you"
        DialBand.ON_ITS_WAY -> "On its way"
        DialBand.SETTLED -> "Settled"
    }

    /** The one expanded line under a selected row: only what the arc itself records. */
    fun detailLine(arc: DialArc): String {
        val parts = ArrayList<String>()
        parts += if (arc.continuesFromYesterday) "Began before today." else "First seen at ${clock(arc.fromHour)}."
        arc.moments.takeLast(3).forEach { parts += "${momentLabel(it.label)} at ${clock(it.hour)}." }
        arc.aheadMoments.take(2).forEach { parts += "Ahead: ${momentLabel(it.label).lowercase()} at ${clock(it.hour)}." }
        return parts.joinToString(" ")
    }

    private fun momentLabel(label: String) = label.ifBlank { "Activity" }

    fun rowDescription(arc: DialArc, selected: Boolean): String =
        "${arc.title}. ${arc.statusLine}. ${bandLabel(arc.band)}." + if (selected) " Selected." else ""

    // ---- static copy

    const val INFO_LABEL = DioLookCopy.HOW_LABEL
    const val INFO_TITLE = "Reading this screen"
    val READ_POINTS: List<Pair<String, String>> = listOf(
        "The dial is a day." to "Midnight at the top, noon at the bottom. Angle is real time, nothing else.",
        "The hand is now." to "Behind it is what happened, ahead is what's coming.",
        "Dashed means ahead." to "A due time, a meeting, a boarding call.",
        "The warm wedge is what changed." to "From your last look to now. Look, and it empties.",
        "Distance is need." to "Inner needs you, middle is on its way, faint outer has settled.",
    )
    const val SCALE_LEGEND = "Inner needs you · middle on its way · outer settled"
    /** The existing click label of the header chip when it opens notification access (unchanged wording). */
    const val ACCESS_ACTION = "Check notification access"
    const val LOADING = "Opening your day…"
    const val PROTOTYPE_LABEL = "Prototype · DIO day dial"

    /**
     * Shipped builds hide the prototype chip. There is no existing prototype flag in this base, so this one constant is it
     * (flip to true to review with the chip). Fixed separately in fix-0562; this keeps the new look chip-free meanwhile.
     */
    const val SHOW_PROTOTYPE_CHIP = false
}
