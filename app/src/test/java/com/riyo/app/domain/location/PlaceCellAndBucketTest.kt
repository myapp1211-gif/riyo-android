package com.riyo.app.domain.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** A23 section 8 (pure): place-cell rounding and 15-minute bucketing. Table-driven; no device. */
class PlaceCellAndBucketTest {

    private data class Row(val lat: Double, val lon: Double, val cellLat: Int, val cellLon: Int, val why: String)

    @Test fun cellRounding_table() {
        val rows = listOf(
            Row(12.34, 77.59, 1234, 7759, "floating-point trap: 12.34*100 is 1233.999..."),
            Row(12.3399, 77.5901, 1233, 7759, "just below a boundary floors down"),
            Row(12.3400, 77.5900, 1234, 7759, "exactly on a boundary stays"),
            Row(0.0, 0.0, 0, 0, "origin"),
            Row(-0.0, -0.0, 0, 0, "negative zero"),
            Row(-0.001, -0.001, -1, -1, "negative values floor away from zero, not toward it"),
            Row(-12.341, -77.591, -1235, -7760, "negative floor"),
            Row(-12.34, -77.59, -1234, -7759, "negative exact"),
            Row(89.999, 10.0, 8999, 1000, "near the north pole"),
            Row(90.0, 10.0, 8999, 1000, "the pole belongs to the last cell"),
            Row(-90.0, 10.0, -9000, 1000, "south pole"),
            Row(10.0, 180.0, 1000, -18000, "180 is the same meridian as -180"),
            Row(10.0, -180.0, 1000, -18000, "-180"),
            Row(10.0, 179.999, 1000, 17999, "just west of the date line"),
            Row(28.6139, 77.2090, 2861, 7720, "a typical reading"),
        )
        rows.forEach { r ->
            val c = PlaceCell.fromDegrees(r.lat, r.lon)
            assertNotNull(r.why, c)
            assertEquals(r.why, r.cellLat, c!!.latHundredths)
            assertEquals(r.why, r.cellLon, c.lonHundredths)
        }
    }

    @Test fun invalidReadings_areNullNeverAPlace() {
        listOf(
            Double.NaN to 0.0, 0.0 to Double.NaN, Double.POSITIVE_INFINITY to 0.0, 0.0 to Double.NEGATIVE_INFINITY,
            90.0001 to 0.0, -90.0001 to 0.0, 0.0 to 180.0001, 0.0 to -180.0001,
        ).forEach { (la, lo) -> assertNull("$la,$lo", PlaceCell.fromDegrees(la, lo)) }
    }

    @Test fun twoPointsInTheSameCell_areTheSameCell_andAreIndistinguishable() {
        val a = PlaceCell.fromDegrees(12.3401, 77.5901)
        val b = PlaceCell.fromDegrees(12.3499, 77.5999)
        assertEquals(a, b)
    }

    @Test fun observation_roundsAtTheBoundary_andHidesTheFix() {
        val o = LocationObservation(12.3456, 77.5678, 1_000L)
        val co = o.toCellObservation()!!
        assertEquals(PlaceCell(1234, 7756), co.cell)
        assertEquals(1_000L, co.atMillis)
        assertEquals(LocationSourceKind.LOCATION_COARSE, co.source)
        assertFalse("raw digits must not leak through the text form", o.toString().contains("12.3") || o.toString().contains("77.5"))
        assertNull(LocationObservation(Double.NaN, 0.0, 1L).toCellObservation())
    }

    @Test fun adjacency_oneStepIncludingDiagonals_andWrapsAtTheDateLine() {
        val c = PlaceCell(1000, 1000)
        val near = listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, 1 to -1, -1 to 1)
        near.forEach { (dy, dx) -> assertTrue("$dy,$dx", c.isWithinOneStep(PlaceCell(1000 + dy, 1000 + dx))) }
        listOf(2 to 0, 0 to 2, 2 to 2, -2 to 1, 5 to 5).forEach { (dy, dx) ->
            assertFalse("$dy,$dx", c.isWithinOneStep(PlaceCell(1000 + dy, 1000 + dx)))
        }
        assertTrue("date line", PlaceCell(0, 17999).isWithinOneStep(PlaceCell(0, -18000)))
        assertFalse(PlaceCell(0, 17998).isWithinOneStep(PlaceCell(0, -18000)))
    }

    @Test fun cellOutOfRange_isRejectedByTheType() {
        listOf(
            { PlaceCell(9000, 0) }, { PlaceCell(-9001, 0) }, { PlaceCell(0, 18000) }, { PlaceCell(0, -18001) },
        ).forEach { make ->
            try { make(); org.junit.Assert.fail("expected rejection") } catch (_: IllegalArgumentException) { /* ok */ }
        }
    }

    // ------------------------------------------------------------------ 15-minute buckets

    private fun ms(z: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        ZonedDateTime.of(y, mo, d, h, mi, s, 0, z).toInstant().toEpochMilli()

    @Test fun bucketing_floorsToFifteenMinutes_table() {
        val utc = ZoneId.of("UTC")
        val base = ms(utc, 2026, 10, 24, 10, 0)
        listOf(0 to 0, 1 to 0, 14 to 0, 15 to 1, 29 to 1, 30 to 2, 44 to 2, 45 to 3, 59 to 3, 60 to 4).forEach { (min, slot) ->
            val b = TimeBucket.of(base + min * 60_000L)
            assertEquals("min $min", 40 + slot, b.local(utc).slotOfDay)
        }
        assertEquals(TimeBucket.of(base), TimeBucket.of(base + 14 * 60_000L + 59_999L))
        assertEquals(TimeBucket.of(base).index + 1, TimeBucket.of(base + 15 * 60_000L).index)
    }

    @Test fun bucketing_negativeEpoch_floorsDownNotTowardZero() {
        assertEquals(-1L, TimeBucket.of(-1L).index)
        assertEquals(-1L, TimeBucket.of(-TimeBucket.BUCKET_MILLIS).index)
        assertEquals(-2L, TimeBucket.of(-TimeBucket.BUCKET_MILLIS - 1).index)
    }

    @Test fun bucket_hasNoFinerTimeInside() {
        val b = TimeBucket.of(123_456_789_012L)
        assertEquals(0L, b.startMillis % TimeBucket.BUCKET_MILLIS)
        assertEquals(TimeBucket.BUCKET_MILLIS, b.endMillis - b.startMillis)
    }

    @Test fun localBucket_indiaHalfHourOffset_staysOnTheQuarterHour() {
        val ist = ZoneId.of("Asia/Kolkata")
        val lb = TimeBucket.of(ms(ist, 2026, 10, 24, 9, 40)).local(ist)
        assertEquals(LocalDate.of(2026, 10, 24), lb.date)
        assertEquals(9 * 4 + 2, lb.slotOfDay) // 09:30 slot
    }

    @Test fun localBucket_nepalOffset_staysOnTheQuarterHour() {
        val npt = ZoneId.of("Asia/Kathmandu")
        val lb = TimeBucket.of(ms(npt, 2026, 10, 24, 9, 50)).local(npt)
        assertEquals(9 * 4 + 3, lb.slotOfDay) // 09:45
    }

    @Test fun localBucket_dateFollowsTheInjectedZone() {
        val t = ms(ZoneId.of("UTC"), 2026, 10, 24, 23, 0)
        assertEquals(LocalDate.of(2026, 10, 24), TimeBucket.of(t).local(ZoneId.of("UTC")).date)
        assertEquals(LocalDate.of(2026, 10, 25), TimeBucket.of(t).local(ZoneId.of("Asia/Kolkata")).date)
    }

    @Test fun dst_fallBack_repeatedLocalHourIsTwoDistinctBuckets_andDurationsStayTrue() {
        val ny = ZoneId.of("America/New_York")
        // 2026-11-01: 01:30 happens twice (EDT then EST).
        val first = Instant.parse("2026-11-01T05:30:00Z").toEpochMilli()  // 01:30 EDT
        val second = Instant.parse("2026-11-01T06:30:00Z").toEpochMilli() // 01:30 EST
        val b1 = TimeBucket.of(first)
        val b2 = TimeBucket.of(second)
        assertEquals(b1.local(ny).slotOfDay, b2.local(ny).slotOfDay)
        assertEquals(b1.local(ny).date, b2.local(ny).date)
        assertTrue(b1 < b2)
        assertEquals(60L, b1.minutesUntil(b2))
    }

    @Test fun dst_springForward_skippedHourDoesNotCreateAFalseGap() {
        val ny = ZoneId.of("America/New_York")
        val before = Instant.parse("2026-03-08T06:45:00Z").toEpochMilli() // 01:45 EST
        val after = Instant.parse("2026-03-08T07:00:00Z").toEpochMilli()  // 03:00 EDT
        assertEquals(15L, TimeBucket.of(before).minutesUntil(TimeBucket.of(after)))
        assertEquals(1 * 4 + 3, TimeBucket.of(before).local(ny).slotOfDay)
        assertEquals(3 * 4, TimeBucket.of(after).local(ny).slotOfDay)
    }

    @Test fun timeZoneChange_doesNotChangeTheBucketOrItsOrder() {
        val t = Instant.parse("2026-10-24T10:07:00Z").toEpochMilli()
        val b = TimeBucket.of(t)
        assertEquals(b, TimeBucket.of(t)) // zone is only a display argument
        assertEquals(10 * 4, b.local(ZoneId.of("UTC")).slotOfDay)
        assertEquals(15 * 4 + 2, b.local(ZoneId.of("Asia/Kolkata")).slotOfDay) // 10:00Z bucket = 15:30 IST
    }
}
