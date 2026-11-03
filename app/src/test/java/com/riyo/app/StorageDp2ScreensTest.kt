package com.riyo.app

import com.riyo.app.data.local.StorageFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * DP-2 (D-S2): the two new storage screens say exactly the words the owner approved conversationally (4 Nov 2026). The title of
 * the erase confirmation is the one string derived from the button label ("Erase and start fresh?"), flagged for the owner's reading.
 */
class StorageDp2ScreensTest {
    private fun screen(kind: StorageFailure) = storageScreen(StorageProblem(kind, ""), 1_800_000_000_000L)

    @Test fun newerData_saysExactlyTheApprovedWords_andOffersEraseOnlyBehindAConfirm() {
        val s = screen(StorageFailure.NEWER_DATA)
        assertEquals("Riyo's saved notes are from a newer version", s.title)
        assertEquals(
            "These notes were saved by a newer version of Riyo than the one now installed. Nothing has been deleted. " +
                "Riyo isn't reading new notifications until you choose. Install the newer version of Riyo to keep your notes, or tap Try again.",
            s.body,
        )
        assertEquals("Try again", s.retry)
        assertEquals("Erase and start fresh", s.destructive)
        assertNotNull(s.confirm)
        assertEquals("Riyo deletes its saved notes and starts again. This can't be undone.", s.confirm!!.body)
        assertEquals("Erase and start fresh", s.confirm.action)
    }

    @Test fun migrationFailed_saysExactlyTheApprovedWords_andOffersNoErase() {
        val s = screen(StorageFailure.MIGRATION_FAILED)
        assertEquals("Riyo couldn't open its storage", s.title)
        assertEquals(
            "Riyo tried to update its saved notes and couldn't finish. Your notes were not changed. " +
                "Riyo isn't reading new notifications until this is fixed. Tap Try again; if it keeps happening, restart your phone.",
            s.body,
        )
        assertEquals("Try again", s.retry)
        assertNull("a restart repeats the same outcome by design, so no erase is offered", s.destructive)
        assertNull(s.confirm)
    }
}
