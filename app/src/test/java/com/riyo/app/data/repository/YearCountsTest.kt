package com.riyo.app.data.repository

import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventPhase
import com.riyo.app.domain.engine.RiyoYear
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Contract v2.3 #52: the Riyo Year counts are sealed, never plaintext, and never deleted on Riyo's own diagnosis. */
class YearCountsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, YearCounts.DIR) }
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 22)
    private val now = today.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
    private val ended = listOf(RiyoYear.Ended(EventKind.DELIVERY, EventPhase.COMPLETED, now - 3_600_000L))

    @Test fun kept_sealed_andReadBack() {
        val y = YearCounts(dir, { MemoryCipher() })
        assertEquals(YearCounts.State.Empty, y.read())
        assertTrue(y.update(ended, emptyList(), now, zone, null))
        val raw = File(dir, YearCounts.FILE).readBytes()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("DELIVERY"))
        val s = y.read() as YearCounts.State.Kept
        assertEquals(listOf(RiyoYear.Row(today, "DELIVERY", "COMPLETED", 1)), s.counts.rows)
        assertTrue(YearCounts.checkFromBackup(y.forBackup()!!))
    }

    @Test fun unreadable_isKeptAsItIs_andNothingIsWrittenOverIt() {
        YearCounts(dir, { MemoryCipher(ByteArray(32) { 1 }) }).update(ended, emptyList(), now, zone, null)
        val before = File(dir, YearCounts.FILE).readBytes()
        val other = YearCounts(dir, { MemoryCipher(ByteArray(32) { 2 }) })
        assertEquals(YearCounts.State.Unreadable, other.read())
        assertFalse(other.update(ended, emptyList(), now, zone, null))
        assertFalse(other.forgetEvents())
        assertArrayEquals(before, File(dir, YearCounts.FILE).readBytes())
        assertEquals(null, other.forBackup())
    }

    @Test fun deleteHistory_takesTheEventCounts_eraseTakesAll() {
        val y = YearCounts(dir, { MemoryCipher() })
        val gap = (now - 30 * 3_600_000L)..(now - 26 * 3_600_000L)
        y.update(ended, listOf(gap), now, zone, null)
        assertTrue(y.forgetEvents())
        assertTrue((y.read() as YearCounts.State.Kept).counts.rows.all { it.kind == RiyoYear.UNSEEN })
        y.forgetAll()
        assertFalse(dir.exists())
    }
}
