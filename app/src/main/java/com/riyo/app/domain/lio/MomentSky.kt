package com.riyo.app.domain.lio

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * v1.1 Moments bundle: every Moment keeps its sky (DRAFT wording, not yet approved by name). The part of the day comes from
 * the Moment's own local clock time (the offset it was recorded with, else the phone's zone); the moon from the date alone.
 * No place, no location, no network: the sky is worked out, never looked up. Nothing here reads the Moment's words.
 */
object MomentSky {
    /** The same parts and hours as Home's sky (ui/design/RiyoSky.kt DayPart.of), so a Moment's sky matches the sky it was kept under. */
    enum class Part(val words: String) { DAWN("at dawn"), DAY("in daylight"), DUSK("at dusk"), NIGHT("at night") }
    enum class Moon(val words: String) { NEW("a new moon"), CRESCENT("a crescent moon"), HALF("a half moon"), GIBBOUS("a nearly full moon"), FULL("a full moon") }

    data class Sky(val part: Part, val moon: Moon, /** 0 = new, 0.5 = full, towards 1 = new again. */ val moonAge: Double, val hour: Float, val line: String)

    const val SYNODIC_DAYS = 29.530588853
    /** A known new moon: 6 Jan 2000, 18:14 UTC. */
    const val NEW_MOON_2000 = 947_182_440_000L

    fun of(start: Long, offsetMinutes: Int?, zone: ZoneId): Sky {
        val local = Instant.ofEpochMilli(start).atZone(offsetMinutes?.let { ZoneOffset.ofTotalSeconds(it.coerceIn(-18 * 60, 18 * 60) * 60) } ?: zone)
        val hour = local.hour + local.minute / 60f
        val part = partOf(hour)
        val age = moonAge(start)
        val moon = moonOf(age)
        val line = if (part == Part.DAY) "Kept in daylight." else "Kept ${part.words}, under ${moon.words}."
        return Sky(part, moon, age, hour, line)
    }

    fun partOf(hour: Float): Part = when {
        hour < 5f || hour >= 20f -> Part.NIGHT
        hour < 8f -> Part.DAWN
        hour < 17.5f -> Part.DAY
        else -> Part.DUSK
    }

    /** The moon's age as a fraction of its cycle (0 = new, 0.5 = full). Within about a day of the true phase. */
    fun moonAge(at: Long): Double {
        val days = (at - NEW_MOON_2000) / 86_400_000.0
        val f = (days / SYNODIC_DAYS) % 1.0
        return if (f < 0) f + 1.0 else f
    }

    fun moonOf(age: Double): Moon {
        val d = age * SYNODIC_DAYS
        return when {
            d < 1.85 || d >= 27.68 -> Moon.NEW
            d < 5.54 || d >= 23.99 -> Moon.CRESCENT
            d < 9.23 || d >= 20.30 -> Moon.HALF
            d < 12.92 || d >= 16.61 -> Moon.GIBBOUS
            else -> Moon.FULL
        }
    }
}
