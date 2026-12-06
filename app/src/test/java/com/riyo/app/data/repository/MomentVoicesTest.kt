package com.riyo.app.data.repository

import com.riyo.app.data.backup.RestoreFiles
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.domain.backup.FullBackupEntries
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Contract v2.3 #53: one voice note per Moment, sealed, never plaintext, and gone with its Moment. */
class MomentVoicesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, MomentVoices.DIR) }
    private val cipher = MemoryCipher()
    private fun voices(c: SecretCipher = cipher) = MomentVoices(dir, { c })
    private val uid = "0b3f2c1a-9d8e-4f00-a1b2-c3d4e5f60718"
    private val jpeg = byteArrayOf(-1, -15, 80, -128, 1, 2, 3, 4, 5)   // an ADTS frame header and a few bytes

    @Test fun keptSealed_neverInPlaintext_andOpensAgain() {
        val p = voices()
        assertTrue(p.put(uid, jpeg))
        val stored = File(dir, uid).readBytes()
        assertFalse("not stored in plaintext", stored.toList().windowed(jpeg.size).any { it == jpeg.toList() })
        assertArrayEquals(jpeg, (voices().open(uid) as MomentVoices.Opened.Ok).audio)
        assertEquals(setOf(uid), p.present.value)
    }

    @Test fun aRecordingThatCantBeSealed_isNotWritten() {
        val broken = object : SecretCipher {
            override fun seal(plain: ByteArray): ByteArray = throw IllegalStateException("keystore busy")
            override fun open(sealed: ByteArray): ByteArray = throw IllegalStateException("keystore busy")
        }
        assertFalse(voices(broken).put(uid, jpeg))
        assertFalse(File(dir, uid).exists())
    }

    @Test fun aRecordingThatCantBeOpened_isKept_neverDeletedByRiyo() {
        voices().put(uid, jpeg)
        assertTrue(voices(MemoryCipher(ByteArray(32) { 9 })).open(uid) is MomentVoices.Opened.Unreadable)
        assertTrue(File(dir, uid).exists())
    }

    @Test fun forget_takesIt_andUndoPutsItBack() {
        val p = voices(); p.put(uid, jpeg)
        val held = p.take(uid)!!
        assertFalse(File(dir, uid).exists()); assertFalse(p.has(uid)); assertTrue(p.present.value.isEmpty())
        p.putBack(uid, held)
        assertArrayEquals(jpeg, (p.open(uid) as MomentVoices.Opened.Ok).audio)
    }

    @Test fun removeAndRemoveAll() {
        val p = voices(); p.put(uid, jpeg); p.put("other-uid", jpeg)
        p.remove(uid); assertEquals(listOf("other-uid"), p.uids())
        p.removeAll(); assertFalse(dir.exists()); assertTrue(p.uids().isEmpty())
    }

    @Test fun onlyMomentUidsAreFileNames() {
        val p = voices()
        listOf("", "../riyo_db.key", "a/b", "x".repeat(81)).forEach { bad ->
            assertFalse(bad, p.put(bad, jpeg)); assertTrue(p.open(bad) is MomentVoices.Opened.Absent); assertNull(p.take(bad))
        }
        assertFalse(File(tmp.root, "riyo_db.key").exists())
    }

    @Test fun tooBigOrEmpty_isRefused() {
        assertFalse(voices().put(uid, ByteArray(0)))
        assertFalse(voices().put(uid, ByteArray(MomentVoices.MAX_BYTES + 1)))
    }

    @Test fun aReplacedRecording_isCountedAsAChange() {
        val p = voices(); p.put(uid, jpeg); val before = p.changes.value
        p.put(uid, jpeg + 7)
        assertTrue(p.changes.value > before)
    }

    @Test fun theFolder_isTheOneARestorePutsInPlace_andBackupEntriesNameOnlyMomentUids() {
        assertEquals(RestoreFiles.VOICES_DIR, MomentVoices.DIR)
        assertEquals(60, MomentVoices.MAX_SECONDS)
        assertEquals(uid, FullBackupEntries.voiceUid("voices/$uid"))
        assertNull(FullBackupEntries.voiceUid("voices/../db/riyo.db"))
        assertNull(FullBackupEntries.voiceUid("photos/$uid"))
    }
}
