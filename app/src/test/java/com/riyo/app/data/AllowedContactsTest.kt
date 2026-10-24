package com.riyo.app.data

import com.riyo.app.data.repository.AllowedContacts
import com.riyo.app.data.repository.ContactsSource
import com.riyo.app.data.repository.ResolvedContact
import com.riyo.app.domain.engine.AllowedPerson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A19-4: the in-memory allowed set. Synthetic contacts only. Fail closed everywhere. C-13..C-20, C-67, C-68, C-76. */
class AllowedContactsTest {
    private class Fake : ContactsSource {
        var granted = true
        var fail: Throwable? = null
        var calls = 0
        val book = mutableListOf<ResolvedContact>()
        override fun permissionGranted() = granted
        override fun resolve(keys: Collection<String>, includeStarred: Boolean): List<ResolvedContact> {
            calls++
            fail?.let { throw it }
            return book.filter { it.key in keys || (includeStarred && it.starred) }
        }
    }

    private val a = AllowedPerson("ka", "Test Person A")
    private val b = AllowedPerson("kb", "Test Person B")
    private fun fake() = Fake().apply {
        book += ResolvedContact("ka", "Test Person A", listOf("+91 98765 43210"), starred = false)
        book += ResolvedContact("kb", "Test Person B", emptyList(), starred = false)
        book += ResolvedContact("ks", "Test Starred", listOf("011-2345 6789"), starred = true)
    }
    private val inline: (() -> Unit) -> Unit = { it() }
    private fun resolver(f: Fake, lost: () -> Unit = {}, launch: (() -> Unit) -> Unit = inline) = AllowedContacts(f, runOffMain = launch, onPermissionLost = lost)

    @Test fun c13_unresolved_holdsEverything() {
        val r = resolver(fake())
        assertEquals(AllowedContacts.Status.UNRESOLVED, r.status)
        assertFalse(r.isAllowed("Test Person A"))
    }

    @Test fun c14_aThrowingSource_holds_doesNotCrash_andTheNextRebuildRecovers() {
        val f = fake().apply { fail = IllegalStateException("provider died") }
        val r = resolver(f)
        r.rebuild(listOf(a), false)
        assertEquals(AllowedContacts.Status.UNREADABLE, r.status)
        assertFalse(r.isAllowed("Test Person A"))
        f.fail = null
        r.rebuild(listOf(a), false)
        assertEquals(AllowedContacts.Status.OK, r.status)
        assertTrue(r.isAllowed("Test Person A"))
    }

    @Test fun c16_aContactDeletedFromThePhone_isNoLongerInYourContacts_andNeverMatches() {
        val f = fake()
        val r = resolver(f)
        r.rebuild(listOf(a, b), false)
        assertTrue(r.isAllowed("Test Person B"))
        f.book.removeAll { it.key == "kb" }
        r.rebuild(listOf(a, b), false)
        assertFalse(r.isAllowed("Test Person B"))
        assertEquals(setOf("kb"), r.missingKeys())
        assertEquals(mapOf("ka" to "Test Person A"), r.resolvedNames())
    }

    @Test fun c17_caseAndWhitespaceMatch_aDifferentNameDoesNot() {
        val r = resolver(fake()); r.rebuild(listOf(a), false)
        assertTrue(r.isAllowed("  test   PERSON a "))
        assertFalse("honest negative", r.isAllowed("Test Person"))
        assertFalse(r.isAllowed("Test Person AA"))
        assertFalse(r.isAllowed(null)); assertFalse(r.isAllowed("   "))
    }

    @Test fun c18_twoContactsWithTheSameName_bothMatch_andTheCollisionIsReported() {
        val f = fake().apply { book += ResolvedContact("ka2", "Test Person A", emptyList(), false) }
        val r = resolver(f); r.rebuild(listOf(a), false)
        assertTrue(r.isAllowed("Test Person A"))
        assertEquals("the picker note is derived from the phone's names, not stored", 2, r.sameNameCount("Test Person A", f.book))
    }

    @Test fun c19_aNumberShapedSender_matchesByDigitsInMemory_anUnsavedNumberIsHeld() {
        val r = resolver(fake()); r.rebuild(listOf(a), false)
        assertTrue(r.isAllowed("+91 98765 43210"))
        assertTrue("same number written differently", r.isAllowed("098765-43210"))
        assertFalse(r.isAllowed("+91 90000 00000"))
        assertFalse("a number is never matched by name", r.isAllowed("+000 TEST"))
    }

    @Test fun c20_starredSwitch_offHolds_onPasses_andIsNeverStored() {
        val f = fake()
        val r = resolver(f)
        r.rebuild(listOf(a), includeStarred = false)
        assertFalse(r.isAllowed("Test Starred"))
        r.rebuild(listOf(a), includeStarred = true)
        assertTrue(r.isAllowed("Test Starred"))
        assertTrue("its number too", r.isAllowed("011 2345 6789"))
        assertFalse("starred people are not part of the sealed list's names", r.resolvedNames().containsKey("ks"))
    }

    @Test fun c15_c76_revoked_keysStay_namesAreCleared_matchingFailsClosed() {
        val f = fake(); var lost = 0
        val r = resolver(f, lost = { lost++ })
        r.rebuild(listOf(a), false)
        assertTrue(r.isAllowed("Test Person A"))
        f.granted = false
        r.rebuild(listOf(a), false)
        assertEquals(AllowedContacts.Status.NO_PERMISSION, r.status)
        assertFalse(r.isAllowed("Test Person A"))
        assertEquals("the settings are told to clear the name snapshots (the keys stay)", 1, lost)
        assertEquals(0, f.calls - 1)
    }

    @Test fun c68_grantingAgain_doesNotResurrectNames_untilResolved() {
        val f = fake().apply { granted = false }
        val r = resolver(f); r.rebuild(listOf(a), false)
        f.granted = true
        assertFalse("not resolved yet", r.isAllowed("Test Person A"))
        r.rebuild(listOf(a), false)
        assertTrue(r.isAllowed("Test Person A"))
    }

    @Test fun c76_revocationIsNoticedOnACheck_withoutAWholeRebuildPerNotification() {
        val f = fake(); var lost = 0
        val r = resolver(f, lost = { lost++ })
        r.rebuild(listOf(a), false)
        f.granted = false
        assertTrue(r.noticeRevocation())
        assertFalse(r.isAllowed("Test Person A"))
        assertEquals(1, lost)
        assertFalse("nothing further to notice", r.noticeRevocation())
    }

    @Test fun c67_matchesNeverQueriesContacts_andEnsureFreshRunsOffTheCallersThread() {
        val f = fake(); val queued = mutableListOf<() -> Unit>()
        var now = 1_000L
        val r = AllowedContacts(f, now = { now }, runOffMain = { queued += it }, onPermissionLost = {})
        repeat(100) { r.isAllowed("Test Person A") }
        assertEquals(0, f.calls)
        r.ensureFresh(listOf(a), false)
        assertEquals("deferred, not run inline", 0, f.calls)
        assertEquals(1, queued.size)
        queued.removeAt(0)()
        assertEquals(1, f.calls)
        r.ensureFresh(listOf(a), false); assertTrue("fresh: nothing queued", queued.isEmpty())
        now += 16 * 60_000L
        r.ensureFresh(listOf(a), false); assertEquals("stale after 15 minutes", 1, queued.size)
        r.ensureFresh(listOf(a), false); assertEquals("one rebuild in flight at a time", 1, queued.size)
    }

    @Test fun unchangedNames_areNotWrittenAgainOnEveryRefresh() {
        val f = fake(); val written = mutableListOf<Map<String, String>>()
        var now = 1L
        val r = AllowedContacts(f, now = { now }, runOffMain = { it() }, onPermissionLost = {}, onNames = { written += it })
        r.rebuild(listOf(a), false); r.rebuild(listOf(a), false); now += 16 * 60_000L; r.rebuild(listOf(a), false)
        assertEquals("written once, not at every refresh", 1, written.size)
        f.book[0] = f.book[0].copy(name = "Test Person A2")
        r.rebuild(listOf(a), false)
        assertEquals("a changed name is written", 2, written.size)
    }

    @Test fun revokedThenGrantedAgain_inTheSameProcess_writesTheNamesAgain() {
        val f = fake(); val written = mutableListOf<Map<String, String>>()
        val r = AllowedContacts(f, runOffMain = { it() }, onPermissionLost = {}, onNames = { written += it })
        r.rebuild(listOf(a), false)
        assertEquals(1, written.size)
        f.granted = false; r.rebuild(listOf(a), false)          // the stored names are cleared by the caller
        f.granted = true; r.rebuild(listOf(a), false)           // same map as before the loss
        assertEquals("the cleared display names must be written back", 2, written.size)
        r.invalidate(); r.rebuild(listOf(a), false)
        assertEquals("after an invalidate (Erase) the names are written again too", 3, written.size)
    }

    @Test fun listChange_forcesARebuild() {
        val f = fake(); val queued = mutableListOf<() -> Unit>()
        val r = AllowedContacts(f, now = { 1L }, runOffMain = { queued += it }, onPermissionLost = {})
        r.ensureFresh(listOf(a), false); queued.removeAt(0)()
        r.ensureFresh(listOf(a), false); assertTrue(queued.isEmpty())
        r.ensureFresh(listOf(a, b), false); assertEquals("a changed list is not fresh", 1, queued.size)
    }
}
