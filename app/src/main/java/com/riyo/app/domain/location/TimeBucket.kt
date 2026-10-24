package com.riyo.app.domain.location

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A23-9 / A23-13: time is never kept finer than 15 minutes. A bucket is a whole number of 15-minute steps since the epoch
 * (UTC, floored), so ordering and durations stay correct across daylight-saving changes and time-zone moves; the local date
 * and local slot are derived on demand with an injected [ZoneId]. (Every real zone offset is a whole number of 15 minutes
 * today, so a UTC bucket is also a local 15-minute bucket.)
 */
@JvmInline
value class TimeBucket(val index: Long) : Comparable<TimeBucket> {
    override fun compareTo(other: TimeBucket): Int = index.compareTo(other.index)

    val startMillis: Long get() = index * BUCKET_MILLIS
    val endMillis: Long get() = startMillis + BUCKET_MILLIS

    fun local(zone: ZoneId): LocalBucket {
        val dt = Instant.ofEpochMilli(startMillis).atZone(zone)
        return LocalBucket(dt.toLocalDate(), dt.hour * 4 + dt.minute / BUCKET_MINUTES)
    }

    fun minutesUntil(later: TimeBucket): Long = (later.index - index) * BUCKET_MINUTES

    companion object {
        const val BUCKET_MINUTES = 15
        const val BUCKET_MILLIS = BUCKET_MINUTES * 60_000L

        fun of(epochMillis: Long): TimeBucket = TimeBucket(Math.floorDiv(epochMillis, BUCKET_MILLIS))
    }
}

/** Local date and slot of the day (0..95; 0 = 00:00, 4 = 01:00). Display and grouping only; never stored as time. */
data class LocalBucket(val date: LocalDate, val slotOfDay: Int)
