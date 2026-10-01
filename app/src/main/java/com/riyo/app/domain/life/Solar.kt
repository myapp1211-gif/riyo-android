package com.riyo.app.domain.life

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/*
 * The tree's REAL sun, offline: NOAA's solar equations. The place comes from an optional coarse
 * location the user allowed (rounded to 0.1°), otherwise from a reference point for the time zone,
 * and is then labelled approximate. Never a trail; one point.
 */

data class Place(val lat: Double, val lon: Double, val approximate: Boolean)

data class SunTimes(val sunrise: Long?, val sunset: Long?, val noon: Long, val approximate: Boolean)

object Solar {
    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    /** Fractional year γ, equation of time (min) and declination (rad) for a day and hour (UTC). */
    private fun terms(dayOfYear: Int, hourUtc: Double): Pair<Double, Double> {
        val g = 2 * PI / 365 * (dayOfYear - 1 + (hourUtc - 12) / 24)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) -
            0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        return eqTime to decl
    }

    fun times(date: LocalDate, place: Place, zone: ZoneId): SunTimes {
        val (eq, decl) = terms(date.dayOfYear, 12.0)
        val latR = rad(place.lat)
        val cosH = (cos(rad(90.833)) / (cos(latR) * cos(decl))) - tan(latR) * tan(decl)
        val midnightUtc = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val noonMin = 720 - 4 * place.lon - eq
        fun at(min: Double) = midnightUtc + (min * 60_000).toLong()
        if (cosH > 1 || cosH < -1) return SunTimes(null, null, at(noonMin), place.approximate)   // polar day / night
        val ha = deg(acos(cosH))
        return SunTimes(at(noonMin - 4 * ha), at(noonMin + 4 * ha), at(noonMin), place.approximate)
    }

    /** Sun elevation and azimuth (degrees) at an instant: for light and the tree's shadow. */
    fun position(at: Long, place: Place): Pair<Double, Double> {
        val t = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC)
        val hour = t.hour + t.minute / 60.0
        val (eq, decl) = terms(t.dayOfYear, hour)
        val tst = hour * 60 + eq + 4 * place.lon
        val ha = rad(tst / 4 - 180)
        val latR = rad(place.lat)
        val cosZen = (sin(latR) * sin(decl) + cos(latR) * cos(decl) * cos(ha)).coerceIn(-1.0, 1.0)
        val zen = acos(cosZen)
        val az = deg(atan2(sin(ha), cos(ha) * sin(latR) - tan(decl) * cos(latR))) + 180
        return (90 - deg(zen)) to ((az + 360) % 360)
    }

    /** The user's place if they allowed it; otherwise the time zone's reference point (approximate). */
    fun place(lat: Double?, lon: Double?, zone: ZoneId): Place =
        if (lat != null && lon != null) Place(lat, lon, false) else TimeZonePlaces.of(zone)
}

/** A reference point per time zone (a major city), for an approximate sun without any permission. */
object TimeZonePlaces {
    private val known = mapOf(
        "Asia/Kolkata" to (20.6 to 78.9), "Asia/Calcutta" to (20.6 to 78.9), "Asia/Dubai" to (25.2 to 55.3), "Asia/Karachi" to (24.9 to 67.0),
        "Asia/Dhaka" to (23.8 to 90.4), "Asia/Kathmandu" to (27.7 to 85.3), "Asia/Colombo" to (6.9 to 79.9), "Asia/Singapore" to (1.35 to 103.8),
        "Asia/Kuala_Lumpur" to (3.1 to 101.7), "Asia/Bangkok" to (13.8 to 100.5), "Asia/Jakarta" to (-6.2 to 106.8), "Asia/Manila" to (14.6 to 121.0),
        "Asia/Shanghai" to (31.2 to 121.5), "Asia/Hong_Kong" to (22.3 to 114.2), "Asia/Tokyo" to (35.7 to 139.7), "Asia/Seoul" to (37.6 to 127.0),
        "Asia/Riyadh" to (24.7 to 46.7), "Asia/Tehran" to (35.7 to 51.4), "Asia/Jerusalem" to (31.8 to 35.2), "Europe/London" to (51.5 to -0.1),
        "Europe/Paris" to (48.9 to 2.4), "Europe/Berlin" to (52.5 to 13.4), "Europe/Madrid" to (40.4 to -3.7), "Europe/Rome" to (41.9 to 12.5),
        "Europe/Amsterdam" to (52.4 to 4.9), "Europe/Stockholm" to (59.3 to 18.1), "Europe/Moscow" to (55.8 to 37.6), "Europe/Istanbul" to (41.0 to 29.0),
        "Africa/Cairo" to (30.0 to 31.2), "Africa/Lagos" to (6.5 to 3.4), "Africa/Nairobi" to (-1.3 to 36.8), "Africa/Johannesburg" to (-26.2 to 28.0),
        "America/New_York" to (40.7 to -74.0), "America/Chicago" to (41.9 to -87.6), "America/Denver" to (39.7 to -105.0),
        "America/Los_Angeles" to (34.1 to -118.2), "America/Toronto" to (43.7 to -79.4), "America/Mexico_City" to (19.4 to -99.1),
        "America/Sao_Paulo" to (-23.6 to -46.6), "America/Buenos_Aires" to (-34.6 to -58.4), "America/Bogota" to (4.7 to -74.1),
        "Australia/Sydney" to (-33.9 to 151.2), "Australia/Melbourne" to (-37.8 to 145.0), "Australia/Perth" to (-31.95 to 115.9),
        "Pacific/Auckland" to (-36.8 to 174.8), "UTC" to (0.0 to 0.0),
    )

    fun of(zone: ZoneId): Place {
        known[zone.id]?.let { (la, lo) -> return Place(la, lo, true) }
        // Unknown zone: longitude from the standard offset; a mid latitude. Approximate, and labelled so.
        val offset = zone.rules.getStandardOffset(java.time.Instant.now()).totalSeconds / 3600.0
        return Place(25.0, offset * 15, true)
    }
}
