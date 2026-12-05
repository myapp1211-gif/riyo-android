package com.riyo.app.domain.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

class BackupFileTest {
    private val pw = "correct horse".toCharArray()
    private val fast = BackupCrypto.MIN_ITERATIONS

    private fun seal(plain: ByteArray, chunk: Int = 64, password: CharArray = pw): ByteArray {
        val out = ByteArrayOutputStream()
        BackupCrypto.encrypt(out, password, iterations = fast, chunk = chunk).use { it.write(plain) }
        return out.toByteArray()
    }
    private fun open(file: ByteArray, password: CharArray = pw): ByteArray =
        BackupCrypto.decrypt(ByteArrayInputStream(file), password).readAllBytesCompat()
    private fun refused(file: ByteArray, password: CharArray = pw) {
        try { open(file, password); fail("read a file it should refuse") } catch (e: BackupUnreadable) { /* expected */ }
    }
    private fun bytes(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }

    @Test fun roundTrip_everySizeAroundChunkEdges() {
        for (n in listOf(0, 1, 63, 64, 65, 127, 128, 129, 1000)) { val p = bytes(n); assertArrayEquals("size $n", p, open(seal(p))) }
    }

    @Test fun wrongPassword_isRefused() = refused(seal(bytes(200)), "wrong horse!".toCharArray())

    @Test fun theContentIsNotInTheFile() {
        val secret = "Mom's birthday is November 14".toByteArray()
        val file = seal(secret)
        assertFalse(String(file, Charsets.ISO_8859_1).contains("November"))
    }

    @Test fun cutShort_isRefused_atEveryChunkBoundary() {
        val file = seal(bytes(300))
        for (cut in listOf(file.size - 1, file.size - 20, 60, 120)) refused(file.copyOf(cut))
    }

    @Test fun lastChunkDropped_isRefused_evenOnAnExactMultiple() {
        val file = seal(bytes(128))           // two full chunks, then an empty last one
        val chunkBytes = 4 + 64 + 16
        refused(file.copyOf(file.size - (4 + 16)))
        refused(file.copyOf(file.size - (4 + 16) - chunkBytes))
    }

    @Test fun anyFlippedByte_isRefused() {
        val file = seal(bytes(150))
        for (i in listOf(0, 9, 20, 41, 45, 60, file.size - 1)) refused(file.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() })
    }

    @Test fun extraBytesAfterTheEnd_areRefused() = refused(seal(bytes(10)) + byteArrayOf(0))

    @Test fun chunksSwapped_areRefused() {
        val file = seal(bytes(128 + 10))
        val h = 41; val c = 4 + 64 + 16
        val swapped = file.copyOfRange(0, h) + file.copyOfRange(h + c, h + 2 * c) + file.copyOfRange(h, h + c) + file.copyOfRange(h + 2 * c, file.size)
        refused(swapped)
    }

    @Test fun notABackup_isRefused() { refused("hello, this is not a backup at all".toByteArray()); refused(ByteArray(0)) }

    @Test fun shortPassword_isNotAccepted() {
        try { seal(bytes(1), password = "short".toCharArray()); fail() } catch (e: IllegalArgumentException) { /* expected */ }
    }

    @Test fun bundle_roundTrip_inOrder() {
        val out = ByteArrayOutputStream()
        val db = bytes(5000)
        BackupCrypto.encrypt(out, pw, iterations = fast, chunk = 1024).use { s ->
            BackupBundle.Writer(s).use { w ->
                w.entry(BackupBundle.MANIFEST, "format=riyo-full-backup\n".toByteArray())
                w.entry(FullBackupEntries.DATABASE, db.size.toLong()) { o -> o.write(db, 0, 2000); o.write(db, 2000, 3000) }
            }
        }
        val seen = mutableListOf<Pair<String, ByteArray>>()
        BackupBundle.read(BackupCrypto.decrypt(ByteArrayInputStream(out.toByteArray()), pw)) { name, _, data -> seen += name to data.readAllBytesCompat() }
        assertEquals(listOf(BackupBundle.MANIFEST, FullBackupEntries.DATABASE), seen.map { it.first })
        assertArrayEquals(db, seen[1].second)
    }

    @Test fun bundle_wrongLength_failsWhileWriting() {
        try { BackupBundle.Writer(ByteArrayOutputStream()).entry("x", 10) { it.write(ByteArray(9)) }; fail() } catch (e: java.io.IOException) { /* expected */ }
    }

    @Test fun manifest_roundTrip_andForeignTextRefused() {
        val m = BackupManifest(createdAt = 1_700_000_000_000, appVersionCode = 131, databaseVersion = 33, settingsLeftOut = 2)
        assertEquals(m, BackupManifest.decode(m.encode()))
        assertNull(BackupManifest.decode("format=riyo-setup\ncreatedAt=1"))
    }

    @Test fun settings_sealedValuesAreOpenedOutAndSealedAgainIn() {
        val stored = mapOf<String, Any>(
            "name" to "Sam", "secret" to "e1:AAA", "lost" to "e1:BROKEN", "n" to 7, "big" to 9_000_000_000L, "on" to true,
            "f" to 1.5f, "d" to 2.25, "set" to setOf("plain", "e1:BBB"), "badset" to setOf("e1:BROKEN"),
        )
        val opened = mapOf("e1:AAA" to "Mom", "e1:BBB" to "h:abc")
        val ex = SettingsTransfer.export(stored) { opened[it] }
        assertEquals(2, ex.leftOut)
        val text = SettingsTransfer.encode(ex.values)
        assertFalse("no sealed text crosses phones", text.contains("e1:"))
        val back = SettingsTransfer.decode(text)!!
        assertEquals(ex.values, back)
        val restored = SettingsTransfer.toStored(back) { "e1:new(" + it + ")" }
        assertEquals("e1:new(Mom)", restored["secret"])
        assertEquals("Sam", restored["name"])
        assertEquals(setOf("plain", "e1:new(h:abc)"), restored["set"])
        assertEquals(7, restored["n"]); assertEquals(9_000_000_000L, restored["big"]); assertEquals(true, restored["on"])
        assertEquals(1.5f, restored["f"]); assertEquals(2.25, restored["d"])
        assertFalse("lost" in restored); assertFalse("badset" in restored)
    }

    @Test fun settings_aValueThatCantBeSealedStopsTheRestore() {
        val v = mapOf("secret" to SettingValue.Str("Mom", sealed = true))
        try { SettingsTransfer.toStored(v) { null }; fail() } catch (e: SettingsTransfer.SealFailed) { assertEquals("secret", e.key) }
    }

    @Test fun settings_damagedTextIsRefusedWhole() {
        assertNull(SettingsTransfer.decode("bmFtZQ==\tS\n"))
        assertNull(SettingsTransfer.decode("bmFtZQ==\tX\tU2Ft\n"))
        assertTrue(SettingsTransfer.decode("")!!.isEmpty())
    }
}
