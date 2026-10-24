package com.riyo.app.domain.location

import java.math.BigDecimal
import java.math.RoundingMode

/** Where a fix came from. Only the approximate source is enabled (owner answer 2: approximate only for now). */
enum class LocationSourceKind { LOCATION_COARSE, LOCATION_FINE }

/**
 * A23-3 / A23-9: the only spatial value ever kept: a grid cell of 0.01 degree (about 1.1 km), as two whole numbers of
 * hundredths of a degree (the cell's south-west corner; index = floor(degrees * 100)). There is no way to get back a
 * coordinate finer than the cell.
 */
data class PlaceCell(val latHundredths: Int, val lonHundredths: Int) {
    init {
        require(latHundredths in LAT_MIN..LAT_MAX) { "latitude cell out of range" }
        require(lonHundredths in LON_MIN..LON_MAX) { "longitude cell out of range" }
    }

    /** True when [other] is this cell or one grid step away (diagonals included). Longitude wraps at the date line. */
    fun isWithinOneStep(other: PlaceCell): Boolean {
        val dLat = kotlin.math.abs(latHundredths - other.latHundredths)
        val rawLon = kotlin.math.abs(lonHundredths - other.lonHundredths)
        val dLon = minOf(rawLon, LON_SPAN - rawLon)
        return dLat <= 1 && dLon <= 1
    }

    /** Never shows the cell: a cell is a place (about 1 km), and no log, crash text or screen may print one. */
    override fun toString(): String = "PlaceCell(redacted)"

    /**
     * Q6 ("Don't record here"): this cell plus the surrounding ring, up to 9 cells (all 8 neighbours including diagonals).
     * Derived, never stored. Longitude wraps at the date line; at a pole the cells beyond the pole do not exist, so fewer
     * are returned.
     */
    fun ring(): Set<PlaceCell> {
        val out = LinkedHashSet<PlaceCell>()
        for (dLat in -1..1) for (dLon in -1..1) {
            val lat = latHundredths + dLat
            if (lat !in LAT_MIN..LAT_MAX) continue
            var lon = lonHundredths + dLon
            if (lon > LON_MAX) lon -= LON_SPAN
            if (lon < LON_MIN) lon += LON_SPAN
            out += PlaceCell(lat, lon)
        }
        return out
    }

    companion object {
        const val LAT_MIN = -9000
        const val LAT_MAX = 8999 // latitude 90.0 exactly belongs to the last cell, not to a cell beyond the pole
        const val LON_MIN = -18000
        const val LON_MAX = 17999 // longitude 180.0 is the same meridian as -180.0
        private const val LON_SPAN = 36000

        /** Floors without binary floating-point error (12.34 is cell 1234, not 1233). Null for NaN, infinite or out of range. */
        fun fromDegrees(latitude: Double, longitude: Double): PlaceCell? {
            if (!latitude.isFinite() || !longitude.isFinite()) return null
            if (latitude < -90.0 || latitude > 90.0 || longitude < -180.0 || longitude > 180.0) return null
            val lat = floorHundredths(latitude).coerceAtMost(LAT_MAX)
            var lon = floorHundredths(longitude)
            if (lon > LON_MAX) lon = LON_MIN
            return PlaceCell(lat, lon)
        }

        private fun floorHundredths(degrees: Double): Int =
            BigDecimal(degrees.toString()).movePointRight(2).setScale(0, RoundingMode.FLOOR).toInt()
    }
}

/**
 * The one injected input: a position reading. It is raw by nature and therefore sealed: the coordinates are private, there is
 * no getter, no equals, no copy and the text form is redacted. The only thing that can leave this type is a [CellObservation]
 * (rounding happens here, at the boundary). Fixes are never persisted, logged or passed on (A23-8).
 */
class LocationObservation(
    private val latitude: Double,
    private val longitude: Double,
    /** Injected clock reading, epoch milliseconds. */
    val atMillis: Long,
    val source: LocationSourceKind = LocationSourceKind.LOCATION_COARSE,
) {
    /** Rounds to the cell. Null when the reading is not a valid position (treated as no reading, never as a place). */
    fun toCellObservation(): CellObservation? =
        PlaceCell.fromDegrees(latitude, longitude)?.let { CellObservation(it, atMillis, source) }

    override fun toString(): String = "LocationObservation(redacted)"
}

/**
 * A fix after rounding: a cell and the moment it was seen. Held in memory by the reducer only; the exact [atMillis] is never
 * stored (a stored episode keeps 15-minute buckets, A23-9, A23-13).
 */
data class CellObservation(val cell: PlaceCell, val atMillis: Long, val source: LocationSourceKind) {
    override fun toString(): String = "CellObservation(redacted)"
}

/**
 * "Don't record here" (A23-21c, owner Q6): an exclusion is stored as its centre cell only; the area it covers is that cell
 * and the ring of 8 neighbours, derived on demand. Two steps away is not covered.
 */
object ExclusionRing {
    fun covers(exclusions: Set<PlaceCell>, cell: PlaceCell): Boolean = exclusions.any { it.isWithinOneStep(cell) }
}
