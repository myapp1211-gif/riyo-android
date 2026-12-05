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

/** v1.1 Moments bundle: one photo per Moment, sealed, and gone with its Moment. */
class MomentPhotosTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, MomentPhotos.DIR) }
    private val cipher = MemoryCipher()
    private fun photos(c: SecretCipher = cipher) = MomentPhotos(dir, { c })
    private val uid = "0b3f2c1a-9d8e-4f00-a1b2-c3d4e5f60718"
    private val jpeg = byteArrayOf(-1, -40, -1, -32, 1, 2, 3, 4, 5)

    @Test fun keptSealed_neverInPlaintext_andOpensAgain() {
        val p = photos()
        assertTrue(p.put(uid, jpeg))
        val stored = File(dir, uid).readBytes()
        assertFalse("not stored in plaintext", stored.toList().windowed(jpeg.size).any { it == jpeg.toList() })
        assertArrayEquals(jpeg, (photos().open(uid) as MomentPhotos.Opened.Ok).jpeg)
        assertEquals(setOf(uid), p.present.value)
    }

    @Test fun aPhotoThatCantBeSealed_isNotWritten() {
        val broken = object : SecretCipher {
            override fun seal(plain: ByteArray): ByteArray = throw IllegalStateException("keystore busy")
            override fun open(sealed: ByteArray): ByteArray = throw IllegalStateException("keystore busy")
        }
        assertFalse(photos(broken).put(uid, jpeg))
        assertFalse(File(dir, uid).exists())
    }

    @Test fun aPhotoThatCantBeOpened_isKept_neverDeletedByRiyo() {
        photos().put(uid, jpeg)
        assertTrue(photos(MemoryCipher(ByteArray(32) { 9 })).open(uid) is MomentPhotos.Opened.Unreadable)
        assertTrue(File(dir, uid).exists())
    }

    @Test fun forget_takesIt_andUndoPutsItBack() {
        val p = photos(); p.put(uid, jpeg)
        val held = p.take(uid)!!
        assertFalse(File(dir, uid).exists()); assertFalse(p.has(uid)); assertTrue(p.present.value.isEmpty())
        p.putBack(uid, held)
        assertArrayEquals(jpeg, (p.open(uid) as MomentPhotos.Opened.Ok).jpeg)
    }

    @Test fun removeAndRemoveAll() {
        val p = photos(); p.put(uid, jpeg); p.put("other-uid", jpeg)
        p.remove(uid); assertEquals(listOf("other-uid"), p.uids())
        p.removeAll(); assertFalse(dir.exists()); assertTrue(p.uids().isEmpty())
    }

    @Test fun onlyMomentUidsAreFileNames() {
        val p = photos()
        listOf("", "../riyo_db.key", "a/b", "x".repeat(81)).forEach { bad ->
            assertFalse(bad, p.put(bad, jpeg)); assertTrue(p.open(bad) is MomentPhotos.Opened.Absent); assertNull(p.take(bad))
        }
        assertFalse(File(tmp.root, "riyo_db.key").exists())
    }

    @Test fun tooBigOrEmpty_isRefused() {
        assertFalse(photos().put(uid, ByteArray(0)))
        assertFalse(photos().put(uid, ByteArray(MomentPhotos.MAX_BYTES + 1)))
    }

    @Test fun aReplacedPhoto_isCountedAsAChange() {
        val p = photos(); p.put(uid, jpeg); val before = p.changes.value
        p.put(uid, jpeg + 7)
        assertTrue(p.changes.value > before)
    }

    @Test fun theFolder_isTheOneARestorePutsInPlace_andBackupEntriesNameOnlyMomentUids() {
        assertEquals(RestoreFiles.PHOTOS_DIR, MomentPhotos.DIR)
        assertEquals(uid, FullBackupEntries.photoUid("photos/$uid"))
        assertNull(FullBackupEntries.photoUid("photos/../db/riyo.db"))
        assertNull(FullBackupEntries.photoUid("settings.tsv"))
    }
}
