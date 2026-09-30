package com.riyo.app.data

import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.DatabaseStorage.Plan
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.engine.Reminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZonedDateTime

/**
 * The parts of optional encryption that can run on the JVM: detecting a plain SQLite file and deciding
 * whether to convert. (The SQLCipher conversion itself needs the device's native library.)
 */
class DatabaseStorageTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun recognisesPlainSqliteByItsHeader() {
        val plain = tmp.newFile("plain.db").apply { writeBytes("SQLite format 3\u0000".toByteArray() + ByteArray(100)) }
        val random = tmp.newFile("enc.db").apply { writeBytes(ByteArray(4096) { (it * 31 + 7).toByte() }) }
        assertTrue(DatabaseStorage.isPlaintextSqlite(plain))
        assertFalse(DatabaseStorage.isPlaintextSqlite(random))
        assertTrue(DatabaseStorage.isPlaintextSqlite(java.io.File(tmp.root, "missing.db")))     // nothing to protect yet
    }

    @Test fun convertsOnlyWhenTheFileDiffersFromTheRequest() {
        assertEquals(Plan.NONE, DatabaseStorage.decide(requested = true, fileExists = false, encryptedNow = false))   // new install: created encrypted
        assertEquals(Plan.ENCRYPT, DatabaseStorage.decide(requested = true, fileExists = true, encryptedNow = false))
        assertEquals(Plan.NONE, DatabaseStorage.decide(requested = true, fileExists = true, encryptedNow = true))
        assertEquals(Plan.DECRYPT, DatabaseStorage.decide(requested = false, fileExists = true, encryptedNow = true))
        assertEquals(Plan.NONE, DatabaseStorage.decide(requested = false, fileExists = true, encryptedNow = false))    // default: untouched
    }

    @Test fun quickReminderTimes() {
        val zone = Fixtures.zone
        val times = Reminders.quickTimes(Fixtures.now, zone).toMap()                      // Wed 10:00
        assertEquals(Fixtures.now + Fixtures.HOUR, times["In 1 hour"])
        assertEquals(ZonedDateTime.of(2026, 9, 30, 18, 0, 0, 0, zone).toInstant().toEpochMilli(), times["This evening"])
        assertEquals(ZonedDateTime.of(2026, 10, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli(), times["Tomorrow morning"])
        val late = ZonedDateTime.of(2026, 9, 30, 20, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(late + 3 * Fixtures.HOUR, Reminders.quickTimes(late, zone).toMap()["This evening"])
    }
}
