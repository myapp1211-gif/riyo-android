package com.riyo.app

import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.StorageFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SD-1 to SD-7 (approved 2026-10-04): the storage error screen says exactly the approved words and offers only the approved actions. */
class StorageScreenTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L
    private fun screen(kind: StorageFailure, shortfall: Long? = null, stuckDays: Long? = null) =
        storageScreen(StorageProblem(kind, "", shortfall, stuckDays?.let { now - it * day }), now)

    @Test fun everyState_saysRiyoIsntReading_andOffersTryAgain() {
        StorageFailure.entries.forEach { k ->
            val s = screen(k)
            assertTrue("$k: ${s.body}", s.body.contains("Riyo isn't reading new notifications"))
            assertEquals("$k", "Try again", s.retry)
        }
    }

    @Test fun approvedWording_perState() {
        screen(StorageFailure.CONVERSION_FAILED).let {
            assertEquals("Riyo couldn't finish encrypting your data", it.title)
            assertEquals("Your notification history is safe and unchanged on this phone, but it isn't encrypted yet, so Riyo won't open it. " +
                "Riyo isn't reading new notifications until encryption finishes. Tap Try again. If it keeps failing, restarting your phone can help.", it.body)
            assertNull("no destructive action in the window (SD-5)", it.destructive)
        }
        assertTrue("evidence: the key store wasn't available", screen(StorageFailure.CONVERSION_PENDING).body.endsWith("Restart your phone, then tap Try again."))
        screen(StorageFailure.CONVERSION_INTERRUPTED).let {
            assertEquals("Riyo was interrupted while encrypting your data", it.title)
            assertEquals("Every copy of your data was kept. Riyo will finish or undo the change safely before it opens anything. Riyo isn't reading new notifications until then.", it.body)
        }
        screen(StorageFailure.ENCRYPTED_UNAVAILABLE).let {
            assertEquals("Riyo can't open its encrypted storage right now", it.title)
            assertTrue(it.body.startsWith("Nothing was deleted."))
            assertTrue(it.body.endsWith("Unlock or restart your phone, then tap Try again."))
            assertNull(it.destructive)
        }
        screen(StorageFailure.KEY_LOST).let {
            assertEquals("Riyo can't open your previous history", it.title)
            assertTrue("before the choice, nothing is claimed lost", it.body.contains("Nothing has been deleted."))
            assertEquals("Start fresh", it.destructive)
            assertEquals("Start fresh?", it.confirm!!.title)
            assertTrue(it.confirm.body.endsWith("This can't be undone."))
        }
    }

    @Test fun space_aboutNMb_fromTheActualRequirement_neverAFakeNumber() {
        val mb = 1024L * 1024L
        assertTrue(screen(StorageFailure.INSUFFICIENT_STORAGE, shortfall = 150 * mb + 1).body.endsWith("Free up about 151 MB, then tap Try again."))
        assertTrue(screen(StorageFailure.INSUFFICIENT_STORAGE, shortfall = 200 * mb).body.endsWith("Free up about 200 MB, then tap Try again."))
        assertTrue("unknown amount: no number", screen(StorageFailure.INSUFFICIENT_STORAGE).body.endsWith("Free up some space on your phone, then tap Try again."))
        assertEquals("Riyo needs more free space to encrypt your data", screen(StorageFailure.INSUFFICIENT_STORAGE).title)
    }

    @Test fun sevenDays_thenTheExplicitChoice_never_before() {
        assertNull("day 6: Try again only", screen(StorageFailure.CONVERSION_FAILED, stuckDays = 6).destructive)
        val s = screen(StorageFailure.CONVERSION_FAILED, stuckDays = 7)
        assertEquals("Riyo still can't encrypt your data", s.title)
        assertTrue(s.body.endsWith("It's been 7 days. You can keep trying, or erase Riyo's data and start fresh with encrypted storage."))
        assertEquals("Keep trying", s.retry); assertEquals("Erase and start fresh", s.destructive)
        assertNotNull(s.confirm); assertEquals("Erase Riyo's data?", s.confirm!!.title)
        assertTrue(s.confirm.body.endsWith("This can't be undone."))
        // The same choice for every state that leaves unencrypted data waiting; never for encrypted-only problems.
        listOf(StorageFailure.CONVERSION_PENDING, StorageFailure.CONVERSION_INTERRUPTED, StorageFailure.INSUFFICIENT_STORAGE)
            .forEach { assertEquals("$it", "Erase and start fresh", screen(it, stuckDays = 8).destructive) }
        assertNull(screen(StorageFailure.ENCRYPTED_UNAVAILABLE, stuckDays = 30).destructive)
        assertEquals(7L * day, DatabaseStorage.RECOVERY_WINDOW_MS)
    }

    @Test fun noScreen_claimsLossItDoesNotKnow() {
        StorageFailure.entries.forEach { k ->
            val b = screen(k).body
            assertFalse("$k: $b", Regex("""(?i)\b(was|were|has been|have been) (lost|deleted|erased)\b""").findAll(b)
                .any { m -> !b.substring(maxOf(0, m.range.first - 8), m.range.first).contains("Nothing") })
        }
    }

    /** Y4-5 (Y1_Y5_CHECK_2026-11-25 section 5.4): the state a stale older copy now gets never offers the 7-day erase. */
    @Test fun y4_5_encryptedUnavailable_afterEightDays_offersNoErase() {
        val s = screen(StorageFailure.ENCRYPTED_UNAVAILABLE, stuckDays = 8)
        assertEquals("Riyo can't open its encrypted storage right now", s.title)
        assertNull("no destructive action", s.destructive); assertNull(s.confirm)
        assertEquals("Try again", s.retry)
    }
}
