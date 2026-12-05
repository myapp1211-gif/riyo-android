package com.riyo.app.domain.lio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MomentSkyTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0, zone: ZoneId = ist) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test fun knownMoons() {
        // Full moons: 24 Nov 2026 (~14:53 UTC); 31 Jan 2026. New moons: 9 Nov 2026 (~07:02 UTC); 18 Jan 2026.
        assertEquals(MomentSky.Moon.FULL, MomentSky.moonOf(MomentSky.moonAge(at(2026, 11, 24, 20))))
        assertEquals(MomentSky.Moon.FULL, MomentSky.moonOf(MomentSky.moonAge(at(2026, 2, 1, 22))))
        assertEquals(MomentSky.Moon.NEW, MomentSky.moonOf(MomentSky.moonAge(at(2026, 11, 9, 12))))
        assertEquals(MomentSky.Moon.NEW, MomentSky.moonOf(MomentSky.moonAge(at(2026, 1, 18, 21))))
        // First quarter about 17 Nov 2026; last quarter about 1 Dec 2026.
        assertEquals(MomentSky.Moon.HALF, MomentSky.moonOf(MomentSky.moonAge(at(2026, 11, 17, 12))))
        assertEquals(MomentSky.Moon.HALF, MomentSky.moonOf(MomentSky.moonAge(at(2026, 12, 1, 12))))
    }

    @Test fun partsMatchHomesSky() {
        listOf(4.9f to MomentSky.Part.NIGHT, 5f to MomentSky.Part.DAWN, 7.99f to MomentSky.Part.DAWN, 8f to MomentSky.Part.DAY,
            17.49f to MomentSky.Part.DAY, 17.5f to MomentSky.Part.DUSK, 19.99f to MomentSky.Part.DUSK, 20f to MomentSky.Part.NIGHT)
            .forEach { (h, p) -> assertEquals("$h", p, MomentSky.partOf(h)) }
    }

    @Test fun theLine() {
        assertEquals("Kept at dusk, under a full moon.", MomentSky.of(at(2026, 11, 24, 18, 30), null, ist).line)
        assertEquals("Kept in daylight.", MomentSky.of(at(2026, 11, 24, 11), null, ist).line)
        assertEquals("Kept at night, under a new moon.", MomentSky.of(at(2026, 11, 9, 23), null, ist).line)
    }

    @Test fun theMomentsOwnOffsetWins_overThePhonesZoneNow() {
        // Kept at 19:00 in London (offset 0), read later on a phone set to India (+5:30): still dusk, not night.
        val t = at(2026, 11, 24, 19, zone = ZoneId.of("Europe/London"))
        assertEquals(MomentSky.Part.DUSK, MomentSky.of(t, 0, ist).part)
        assertEquals(MomentSky.Part.NIGHT, MomentSky.of(t, null, ist).part)
    }

    @Test fun ageStaysInRange_beforeAndAfter2000() {
        listOf(at(1990, 5, 5, 5), at(2000, 1, 6, 23), at(2099, 12, 31, 23)).forEach { val a = MomentSky.moonAge(it); assertTrue("$a", a >= 0.0 && a < 1.0) }
    }
}
