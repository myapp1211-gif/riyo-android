package com.riyo.app.data.repository

import com.riyo.app.data.backup.RestoreFiles
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.domain.backup.FullBackupEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Contract v2.3 #51 (b): a sealed letter can't be read before its day, is never stored in plaintext, and goes when you forget it. */
class SealedLettersTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, SealedLetters.DIR) }
    private val cipher = MemoryCipher()
    private fun letters(c: SecretCipher = cipher) = SealedLetters(dir, { c })
    private val today = LocalDate.of(2026, 12, 5)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val words = "Dear me, did you go to the sea? नमस्ते"

    @Test fun sealed_isNeverPlaintext_andItsWordsStayHiddenUntilItsDay() {
        val l = letters()
        assertNull(l.seal(words, today.plusYears(1), today, "person-uid", notify = true, now = 1L))
        dir.listFiles()!!.forEach { f -> assertFalse("not stored in plaintext", String(f.readBytes(), Charsets.ISO_8859_1).contains("sea")) }
        val (before, _) = l.shown(today.plusYears(1).minusDays(1))
        assertNull("no words before its day", before.single().text)
        assertEquals("person-uid", before.single().toPersonUid)
        val (on, _) = l.shown(today.plusYears(1))
        assertEquals(words, on.single().text)
    }

    @Test fun refusals_writeNothing() {
        val l = letters()
        assertEquals(SealedLetters.Refused.EMPTY, l.seal("   ", today.plusDays(1), today, null, true, 1L))
        assertEquals(SealedLetters.Refused.NOT_LATER, l.seal(words, today, today, null, true, 1L))
        assertEquals(SealedLetters.Refused.TOO_FAR, l.seal(words, today.plusYears(51), today, null, true, 1L))
        assertEquals(SealedLetters.Refused.TOO_LONG, l.seal("x".repeat(SealedLetters.MAX_CHARS + 1), today.plusDays(1), today, null, true, 1L))
        val broken = object : SecretCipher {
            override fun seal(plain: ByteArray): ByteArray = throw IllegalStateException("keystore busy")
            override fun open(sealed: ByteArray): ByteArray = throw IllegalStateException("keystore busy")
        }
        assertEquals(SealedLetters.Refused.NOT_SEALED, letters(broken).seal(words, today.plusDays(1), today, null, true, 1L))
        assertTrue(dir.list().isNullOrEmpty())
    }

    @Test fun anyScriptAndNewLines_survive() {
        val l = letters()
        val text = "Line one\nशुभकामनाएँ 🌊\n= not a key"
        l.seal(text, today.plusDays(1), today, null, true, 1L)
        assertEquals(text, l.read().letters.single().text)
    }

    @Test fun aLetterThatCantBeOpened_isKept_andCounted() {
        letters().seal(words, today.plusDays(1), today, null, true, 1L)
        val r = letters(MemoryCipher(ByteArray(32) { 9 })).read()
        assertEquals(0, r.letters.size); assertEquals(1, r.unreadable)
        assertEquals(1, dir.list()!!.size)
    }

    @Test fun forget_andForgetAll() {
        val l = letters()
        l.seal(words, today.plusDays(1), today, null, true, 1L); l.seal("Two", today.plusDays(2), today, null, true, 2L)
        l.forget(l.read().letters.first().uid)
        assertEquals(listOf("Two"), l.read().letters.map { it.text })
        l.forgetAll(); assertFalse(dir.exists())
    }

    @Test fun notifySwitch_perLetter() {
        val l = letters()
        l.seal(words, today.plusDays(1), today, null, true, 1L)
        val uid = l.read().letters.single().uid
        l.setNotify(uid, false)
        assertFalse(l.read().letters.single().notify)
        assertEquals(words, l.read().letters.single().text)
    }

    @Test fun alerts_onItsDayAt9_once_onlyWhenAsked() {
        val l = letters()
        l.seal(words, today.plusDays(3), today, null, true, 1L); l.seal("Quiet", today.plusDays(1), today, null, false, 2L)
        val all = l.read().letters
        val nine = today.plusDays(3).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals("the quiet one asks for nothing", nine, SealedLetters.nextAlertAt(all, emptySet(), zone))
        assertTrue(SealedLetters.alertsDue(all, emptySet(), nine - 1, zone).isEmpty())
        val due = SealedLetters.alertsDue(all, emptySet(), nine, zone)
        assertEquals(1, due.size)
        val noticed = setOf(SealedLetters.alertKey(due.single().uid))
        assertTrue("shown once", SealedLetters.alertsDue(all, noticed, nine + 1, zone).isEmpty())
        assertNull(SealedLetters.nextAlertAt(all, noticed, zone))
    }

    @Test fun encodeDecode_roundTrip_andBackupNames() {
        val letter = SealedLetters.Letter("0b3f2c1a-9d8e-4f00-a1b2-c3d4e5f60718", 5L, today, words, null, false)
        assertEquals(letter, SealedLetters.decode(SealedLetters.encode(letter)))
        assertNull(SealedLetters.decode("v=2\nuid=x"))
        assertEquals(RestoreFiles.LETTERS_DIR, SealedLetters.DIR)
        assertEquals(letter.uid, FullBackupEntries.letterUid("letters/${letter.uid}"))
        assertNull(FullBackupEntries.letterUid("letters/../db"))
    }
}
