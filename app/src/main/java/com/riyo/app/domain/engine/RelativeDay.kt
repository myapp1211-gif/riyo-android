package com.riyo.app.domain.engine

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** "today", "tomorrow", "yesterday", "on 3 Oct": one wording for dates across Riyo. */
object RelativeDay {
    private val DATE = DateTimeFormatter.ofPattern("d MMM")

    fun daysBetween(from: Long, to: Long, zone: ZoneId): Long =
        ChronoUnit.DAYS.between(Instant.ofEpochMilli(from).atZone(zone).toLocalDate(), Instant.ofEpochMilli(to).atZone(zone).toLocalDate())

    fun phrase(ts: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String = when (daysBetween(now, ts, zone)) {
        0L -> "today"
        1L -> "tomorrow"
        -1L -> "yesterday"
        else -> "on " + Instant.ofEpochMilli(ts).atZone(zone).format(DATE)
    }
}
