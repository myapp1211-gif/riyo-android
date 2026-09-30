package com.riyo.app.domain.engine

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Indian-style rupee formatting: 4820 → "₹4,820", 120000 → "₹1,20,000", 12.5 → "₹12.50". */
object Money {
    fun format(amount: Double): String {
        val whole = amount.toLong()
        val paise = Math.round((amount - whole) * 100).toInt()
        val digits = whole.toString()
        val grouped = if (digits.length <= 3) digits else {
            val last3 = digits.takeLast(3)
            val rest = digits.dropLast(3)
            rest.reversed().chunked(2).joinToString(",").reversed() + "," + last3
        }
        return "₹" + grouped + if (paise > 0) ".%02d".format(paise) else ""
    }

    fun parse(raw: String?): Double? = raw?.replace(",", "")?.toDoubleOrNull()
}

/**
 * Finds a date (and optional time) in notification text, relative to when it was posted.
 * Indian conventions: numeric dates are DD/MM. Only a best-effort reading; returns null
 * rather than guessing when nothing date-like is present.
 */
object DateReader {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec"
    private val MONTH_INDEX = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private val DAY_MONTH = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?[\s\-/]*($MONTHS)[a-z]*\.?(?:[\s\-,/]*(\d{4}|\d{2})\b)?""", opts)
    private val MONTH_DAY = Regex("""\b($MONTHS)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s*(\d{4}))?""", opts)
    private val NUMERIC = Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4}|\d{2})\b""")
    private val TODAY = Regex("""\b(today|tonight|eod|end of day)\b""", opts)
    private val TOMORROW = Regex("""\btomorrow\b""", opts)
    private val IN_DAYS = Regex("""\b(?:in|within)\s+(\d{1,2})\s+days?\b""", opts)
    private val TIME = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b|\b(\d{1,2}):(\d{2})\b""", opts)

    /**
     * Returns epoch millis. With a time → that moment; date only → 23:59 that day
     * (a deadline "on 3 Oct" means "by the end of 3 Oct").
     */
    fun find(text: String, postedAt: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val posted = Instant.ofEpochMilli(postedAt).atZone(zone)
        val date: LocalDate = findDate(text, posted) ?: return null
        val time = findTime(text) ?: LocalTime.of(23, 59)
        return ZonedDateTime.of(date, time, zone).toInstant().toEpochMilli()
    }

    private fun findDate(text: String, posted: ZonedDateTime): LocalDate? {
        val today = posted.toLocalDate()
        TOMORROW.find(text)?.let { return today.plusDays(1) }
        IN_DAYS.find(text)?.let { return today.plusDays(it.groupValues[1].toLong()) }
        DAY_MONTH.find(text)?.let { m ->
            return build(m.groupValues[1].toInt(), monthOf(m.groupValues[2]), m.groupValues[3], today)
        }
        MONTH_DAY.find(text)?.let { m ->
            return build(m.groupValues[2].toInt(), monthOf(m.groupValues[1]), m.groupValues[3], today)
        }
        NUMERIC.find(text)?.let { m ->
            return build(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3], today)
        }
        TODAY.find(text)?.let { return today }
        return null
    }

    private fun findTime(text: String): LocalTime? {
        val m = TIME.find(text) ?: return null
        return runCatching {
            if (m.groupValues[3].isNotEmpty()) {
                var h = m.groupValues[1].toInt() % 12
                if (m.groupValues[3].equals("pm", true)) h += 12
                LocalTime.of(h, m.groupValues[2].ifEmpty { "0" }.toInt())
            } else {
                LocalTime.of(m.groupValues[4].toInt(), m.groupValues[5].toInt())
            }
        }.getOrNull()
    }

    private fun monthOf(s: String): Int = MONTH_INDEX.indexOf(s.lowercase().take(3)) + 1

    private fun build(day: Int, month: Int, yearText: String, today: LocalDate): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        val explicitYear = when (yearText.length) {
            4 -> yearText.toInt()
            2 -> 2000 + yearText.toInt()
            else -> null
        }
        return runCatching {
            if (explicitYear != null) return LocalDate.of(explicitYear, month, day)
            val thisYear = LocalDate.of(today.year, month, day)
            // No year given: a date far in the past most likely means next year (Dec → Jan).
            if (ChronoUnit.DAYS.between(thisYear, today) > 60) thisYear.plusYears(1) else thisYear
        }.getOrNull()
    }
}
