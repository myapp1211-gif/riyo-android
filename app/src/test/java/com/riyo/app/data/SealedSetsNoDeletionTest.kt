package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.prefs.SealedLists
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.Retention
import com.riyo.app.domain.behaviour.ExperimentType
import com.riyo.app.domain.engine.TimerChoice
import com.riyo.app.domain.profile.BirthdayReminders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * A1 (owner build line 25 Nov 2026; design A1_SETTINGS_DELETION_CHECK_2026-11-25 section 5): a sealed settings list that is
 * present but can't be opened is never removed or overwritten, an unchanged list is not re-sealed, answers given while a list
 * can't be opened are kept in memory and saved when it opens, and the state is recorded by key name only and logged without content.
 * Every check compares what DataStore actually stores (the raw sealed strings, and the file's bytes) before and after.
 * "Fresh repository" = a new SettingsRepository over the same store: a cold process with nothing in memory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SealedSetsNoDeletionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var file: File
    private lateinit var store: androidx.datastore.core.DataStore<Preferences>
    private lateinit var settings: SettingsRepository
    private lateinit var cipher: CountingCipher
    private lateinit var saved: SecretCipher

    private val three = listOf(SealedLists.NOT_NOW, SealedLists.FORGOTTEN, SealedLists.BILL_LINKS)
    private val pair1 = "h:pair01"
    private val pair2 = "h:pair02"

    private fun repo() = SettingsRepository(context, store)
    private fun raw(name: String): String? = runBlocking { store.data.first()[stringPreferencesKey(name)] }
    private fun rawThree(): Map<String, String?> = three.associateWith { raw(it) }
    private fun bytes(): ByteArray = file.readBytes()

    @Before fun setUp() {
        ShadowLog.clear()
        saved = SecretBox.cipher; cipher = CountingCipher(); SecretBox.cipher = cipher
        file = File(tmp.root, "prefs.preferences_pb"); store = PreferenceDataStoreFactory.create { file }; settings = repo()
    }
    @After fun tearDown() { SecretBox.cipher = saved }

    /** Two "Not now" answers, one forgotten pattern and one "Same bill?" answer, through the public API. */
    private suspend fun seed() {
        settings.declineNoticed("offer-alpha"); settings.declineNoticed("offer-beta")
        settings.forgetLearning("h:feedface01")
        settings.linkBills(pair1, same = true)
        three.forEach { assertTrue("$it is stored", raw(it) != null) }
    }

    private fun assertSeedReadsBack(s: RiyoSettings) {
        assertTrue(s.noticedDeclined.containsAll(setOf("offer-alpha", "offer-beta")))
        assertTrue("h:feedface01" in s.forgottenLearning)
        assertEquals(true, s.billLinks[pair1])
    }

    // ------------------------------------------------------------------ T1–T3: retention

    @Test fun t1_prune_whenSetsCannotBeOpened_keepsEveryStoredByte() = runBlocking {
        seed()
        val before = rawThree(); val disk = bytes()
        val fresh = repo()
        cipher.failOpen = true
        fresh.pruneLearningKeys()
        assertEquals("not one stored list was removed or replaced", before, rawThree())
        assertArrayEquals("the settings file is byte-for-byte the same", disk, bytes())
        cipher.failOpen = false
        assertSeedReadsBack(fresh.current())
        assertSeedReadsBack(repo().current())
    }

    @Test fun t2_prune_whenSealFails_removesNothing() = runBlocking {
        val old = LocalDate.now().minusDays(181).toEpochDay(); val today = LocalDate.now().toEpochDay()
        store.edit { it[stringPreferencesKey(SealedLists.NOT_NOW)] = SecretBox.seal("old@$old\nfresh@$today")!! }
        val before = raw(SealedLists.NOT_NOW); val disk = bytes()
        cipher.failSeal = true
        settings.pruneLearningKeys()
        assertEquals("an expired entry can't be dropped without sealing: the list is kept, not removed", before, raw(SealedLists.NOT_NOW))
        assertArrayEquals(disk, bytes())
        cipher.failSeal = false
        settings.pruneLearningKeys()
        assertNotEquals("retention runs once sealing works", before, raw(SealedLists.NOT_NOW))
        assertEquals(setOf("fresh"), repo().current().noticedDeclined)
    }

    @Test fun t3_prune_unchangedSets_areNotResealed() = runBlocking {
        seed()
        val before = rawThree(); val disk = bytes()
        val fresh = repo()
        cipher.seals = 0; cipher.opens = 0
        fresh.pruneLearningKeys()
        assertEquals("nothing expired: nothing is sealed again", 0, cipher.seals)
        assertEquals("one open per list, cold", 3, cipher.opens)
        assertEquals(before, rawThree())
        assertArrayEquals(disk, bytes())
        settings.pruneLearningKeys()
        assertEquals(0, cipher.seals)
    }

    // ------------------------------------------------------------------ T4–T6: saves while a list can't be opened

    @Test fun t4_notNow_whileUnreadable_doesNotOverwrite_andIsKeptInMemory() = runBlocking {
        seed()
        val before = raw(SealedLists.NOT_NOW)
        val fresh = repo()
        cipher.failOpen = true
        fresh.declineNoticed("offer-x")
        assertEquals("the stored list is not replaced by a one-entry list", before, raw(SealedLists.NOT_NOW))
        assertTrue("the answer holds in memory", "offer-x" in fresh.current().noticedDeclined)
        assertEquals(1, fresh.unsavedCountForTests(SealedLists.NOT_NOW))
        cipher.failOpen = false
        fresh.declineNoticed("offer-y")
        assertEquals(setOf("offer-alpha", "offer-beta", "offer-x", "offer-y"), repo().current().noticedDeclined)
        assertEquals("written once the list opened", 0, fresh.unsavedCountForTests(SealedLists.NOT_NOW))
    }

    @Test fun t5_forgottenPattern_whileUnreadable_doesNotOverwrite_andIsKeptInMemory() = runBlocking {
        seed()
        val before = raw(SealedLists.FORGOTTEN)
        val fresh = repo()
        cipher.failOpen = true
        fresh.forgetLearning("h:cafe02")
        assertEquals(before, raw(SealedLists.FORGOTTEN))
        assertTrue("h:cafe02" in fresh.current().forgottenLearning)
        cipher.failOpen = false
        fresh.forgetLearning("h:cafe03")
        assertEquals(setOf("h:feedface01", "h:cafe02", "h:cafe03"), repo().current().forgottenLearning)
        assertEquals(0, fresh.unsavedCountForTests(SealedLists.FORGOTTEN))
    }

    @Test fun t6_sameBill_whileUnreadable_doesNotOverwrite_andALaterAnswerStillReplacesTheEarlierOne() = runBlocking {
        seed()                                                                        // pair1 = same
        val before = raw(SealedLists.BILL_LINKS)
        val fresh = repo()
        cipher.failOpen = true
        fresh.linkBills(pair1, same = false)
        fresh.linkBills(pair2, same = true); fresh.linkBills(pair2, same = false)     // a later answer replaces the earlier, in memory too
        assertEquals(before, raw(SealedLists.BILL_LINKS))
        assertEquals("one waiting answer per pair", 2, fresh.unsavedCountForTests(SealedLists.BILL_LINKS))
        assertEquals(mapOf(pair1 to false, pair2 to false), fresh.current().billLinks)
        cipher.failOpen = false
        assertEquals("after recovery, the newer answers win over the stored one", mapOf(pair1 to false, pair2 to false), fresh.current().billLinks)
        fresh.linkBills(pair1, same = true)                                           // answered again once it opens
        assertEquals(mapOf(pair1 to true, pair2 to false), repo().current().billLinks)
        assertEquals(mapOf(pair1 to true, pair2 to false), fresh.current().billLinks)
        assertEquals(0, fresh.unsavedCountForTests(SealedLists.BILL_LINKS))
    }

    // ------------------------------------------------------------------ T7, T8: for good, and the explicit state

    @Test fun t7_wrongKey_isUnreadableForGood_keptAsStored() = runBlocking {
        val keyA = CountingCipher(MemoryCipher(ByteArray(32) { 1 })); SecretBox.cipher = keyA
        seed()
        val before = rawThree(); val disk = bytes()
        SecretBox.cipher = CountingCipher(MemoryCipher(ByteArray(32) { 2 }))        // bad tag for everything sealed with key A
        val fresh = repo()
        fresh.pruneLearningKeys()
        fresh.declineNoticed("offer-x"); fresh.forgetLearning("h:cafe02"); fresh.linkBills(pair2, true); fresh.clearNoticed("offer-")
        assertEquals(before, rawThree())
        assertArrayEquals(disk, bytes())
        val s = fresh.current()
        assertEquals(three.toSet(), s.sealedUnavailable)
        assertEquals("can never be opened with this key", three.toSet(), s.sealedUnreadable)
        SecretBox.cipher = keyA
        assertSeedReadsBack(repo().current())
    }

    @Test fun t8_explicitState_namesOnly_andLogsCarryNoContent() = runBlocking {
        seed()
        val fresh = repo()
        cipher.failOpen = true
        val s = fresh.current()
        assertEquals(three.toSet(), s.sealedUnavailable)
        assertTrue("busy is not for good", s.sealedUnreadable.isEmpty())
        assertTrue(s.notNowUnreadable)
        fresh.declineNoticed("offer-x"); fresh.pruneLearningKeys()
        val logs = ShadowLog.getLogs().filter { it.tag == "Riyo" }.map { it.msg ?: "" }
        assertTrue("the state is logged", logs.any { SealedLists.NOT_NOW in it })
        val content = listOf("offer-alpha", "offer-beta", "offer-x", "feedface", "pair01", "e1:")
        logs.forEach { m -> content.forEach { assertFalse("no content in \"$m\"", m.contains(it)) } }
        ShadowLog.getLogs().forEach { l -> content.forEach { assertFalse((l.msg ?: "").contains(it)) } }
        cipher.failOpen = false
        val after = fresh.current()
        assertTrue("recovered: nothing to report", after.sealedUnavailable.isEmpty())
        assertFalse(after.notNowUnreadable)
    }

    // ------------------------------------------------------------------ T9: start-up retention in the storage-error state

    @Test fun t9_startUp_withStorageProblem_retentionDeletesNothingInSettings() = runBlocking {
        seed()
        val before = rawThree(); val disk = bytes()
        val db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        try {
            val fresh = repo()
            cipher.failOpen = true
            Retention(db, fresh, NotificationRepository(db, settings = { fresh.current() })).run()
            assertEquals(before, rawThree())
            assertArrayEquals(disk, bytes())
        } finally { db.close() }
    }

    // ------------------------------------------------------------------ T10: no repeat-alert loop

    @Test fun t10_birthdayAlert_isNotRepeated_whileShownSetUnreadable() = runBlocking {
        seed()
        val zone = ZoneOffset.UTC
        val birth = LocalDate.of(1990, 6, 15)
        val now = LocalDate.of(2026, 6, 15).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val before = raw(SealedLists.NOT_NOW)
        val fresh = repo()
        cipher.failOpen = true
        val due = BirthdayReminders.due(birth, now, zone, fresh.current().noticedDeclined)
        assertTrue("the day's reminder is due", due.isNotEmpty())
        due.forEach { fresh.declineNoticed(it.key) }                                  // as BirthdayAlerts.fire marks it shown
        assertTrue("not shown again a minute later", BirthdayReminders.due(birth, now + 60_000L, zone, fresh.current().noticedDeclined).isEmpty())
        assertEquals("and the stored list was not replaced by the mark", before, raw(SealedLists.NOT_NOW))
    }

    // ------------------------------------------------------------------ T11: classification

    private class Throwing(private val t: () -> Throwable) : SecretCipher {
        override fun seal(plain: ByteArray): ByteArray = throw t()
        override fun open(sealed: ByteArray): ByteArray = throw t()
    }

    @Test fun t11_openResult_classification() {
        val good = SecretBox.seal("x")!!
        assertTrue(SecretBox.openResult(good) is SecretBox.Opened.Ok)
        assertEquals("x", (SecretBox.openResult(good) as SecretBox.Opened.Ok).value)
        assertEquals(SecretBox.Opened.Absent, SecretBox.openResult(null))
        assertEquals("not a sealed value", SecretBox.Opened.Unreadable, SecretBox.openResult("plain"))
        assertEquals("bad Base64", SecretBox.Opened.Unreadable, SecretBox.openResult("e1:!!!not base64!!!"))
        assertEquals("fewer than 28 bytes", SecretBox.Opened.Unreadable, SecretBox.openResult("e1:" + java.util.Base64.getEncoder().encodeToString(ByteArray(27))))
        val unavailable = listOf<() -> Throwable>({ java.security.GeneralSecurityException("x") }, { java.security.ProviderException("x") },
            { java.security.UnrecoverableKeyException("x") }, { IllegalStateException("x") }, { java.security.InvalidKeyException("x") })
        unavailable.forEach { t -> SecretBox.cipher = Throwing(t); assertEquals(t().javaClass.simpleName, SecretBox.Opened.Unavailable, SecretBox.openResult(good)) }
        val forGood = listOf<() -> Throwable>({ javax.crypto.AEADBadTagException("x") }, { android.security.keystore.KeyPermanentlyInvalidatedException() })
        forGood.forEach { t -> SecretBox.cipher = Throwing(t); assertEquals(t().javaClass.simpleName, SecretBox.Opened.Unreadable, SecretBox.openResult(good)) }
        SecretBox.cipher = MemoryCipher(ByteArray(32) { 9 })
        assertEquals("another key = bad tag", SecretBox.Opened.Unreadable, SecretBox.openResult(good))
        assertNull("the old open() is unchanged: still null", SecretBox.open(good))
    }

    // ------------------------------------------------------------------ T12: user-asked deletions clear memory too

    @Test fun t12_reset_and_erase_clearMemoryToo() = runBlocking {
        seed(); settings.updateMemory { it.copy(accepted = mapOf(ExperimentType.SLEEP to 1)) }
        val r = repo()
        cipher.failOpen = true
        r.declineNoticed("offer-x"); r.forgetLearning("h:cafe02"); r.updateMemory { it.copy(declined = mapOf(ExperimentType.SLEEP to 1)) }
        assertEquals(1, r.unsavedCountForTests(SealedLists.NOT_NOW)); assertEquals(1, r.unsavedCountForTests(SealedLists.MEMORY))
        r.resetLearningKeys()
        cipher.failOpen = false
        var s = r.current()
        assertTrue(s.noticedDeclined.isEmpty()); assertTrue(s.forgottenLearning.isEmpty()); assertTrue(s.billLinks.isEmpty())
        assertTrue("an erased answer does not come back from memory", s.behaviour.memory.declined.isEmpty())
        three.forEach { assertNull(raw(it)); assertEquals(0, r.unsavedCountForTests(it)) }
        assertEquals(0, r.unsavedCountForTests(SealedLists.MEMORY))

        seed(); settings.addAllowedContact("lookup-1", "Zed")
        val r2 = repo()
        cipher.failOpen = true
        r2.declineNoticed("offer-z"); r2.addAllowedContact("lookup-2", "Ann")
        assertEquals(1, r2.unsavedCountForTests(SealedLists.NOT_NOW)); assertEquals(1, r2.unsavedCountForTests(SealedLists.ALLOWED))
        r2.eraseAll()
        cipher.failOpen = false
        s = r2.current()
        assertTrue(s.noticedDeclined.isEmpty()); assertTrue(s.allowedContacts.isEmpty()); assertTrue(s.sealedUnavailable.isEmpty())
        assertEquals(0, r2.unsavedCountForTests(SealedLists.NOT_NOW)); assertEquals(0, r2.unsavedCountForTests(SealedLists.ALLOWED))
    }

    // ------------------------------------------------------------------ Q4: the Contacts-only list and the suggestion memory

    @Test fun q4a_contactsOnlyList_whileUnreadable_neverRemovedOrOverwritten_andSavedWhenItOpens() = runBlocking {
        settings.addAllowedContact("lookup-1", "Zed"); settings.markContactsOnlyGuideSeen(); settings.setContactsOnly(false, 0L, TimerChoice.ONE_HOUR)
        val before = raw(SealedLists.ALLOWED)!!; val zed = settings.current().allowedContacts
        val fresh = repo()
        cipher.failOpen = true
        fresh.clearAllowedNames()                                                     // automatic, when Contacts permission is lost
        fresh.addAllowedContact("lookup-2", "Ann"); fresh.removeAllowedContact("lookup-1"); fresh.markContactsOnlyGuideSeen()
        fresh.setContactsOnly(true, 123L, TimerChoice.UNTIL_EIGHT)                   // the tile
        assertEquals("the sealed list is kept exactly as stored", before, raw(SealedLists.ALLOWED))
        assertTrue("the switch itself still works", fresh.current().contactsOnly.enabled)
        assertEquals(123L, fresh.current().contactsOnly.untilAt)
        assertTrue(SealedLists.ALLOWED in fresh.current().sealedUnavailable)
        cipher.failOpen = false
        assertEquals("the changes made meanwhile apply to reads", listOf("lookup-2" to "Ann"), fresh.current().allowedContacts.map { it.key to it.name })
        fresh.setContactsOnlyStarred(true)                                            // a plain write: the list is not touched by it
        assertEquals(before, raw(SealedLists.ALLOWED))
        fresh.markContactsOnlyGuideSeen()                                             // the next change of the list saves them
        val stored = repo().current()
        assertEquals(listOf("lookup-2" to "Ann"), stored.allowedContacts.map { it.key to it.name })
        assertTrue(stored.contactsOnlyGuideSeen); assertEquals(TimerChoice.UNTIL_EIGHT, stored.contactsOnlyLastChoice)
        assertEquals(0, fresh.unsavedCountForTests(SealedLists.ALLOWED))
        assertNotEquals(zed, stored.allowedContacts)
    }

    @Test fun q4b_contactsOnlyList_whenSealFails_isNotRemoved_andUnchangedIsNotResealed() = runBlocking {
        settings.addAllowedContact("lookup-1", "Zed")
        val before = raw(SealedLists.ALLOWED)
        cipher.failSeal = true
        settings.clearAllowedNames()
        assertEquals("before A1 a failed seal removed the whole list", before, raw(SealedLists.ALLOWED))
        cipher.failSeal = false
        cipher.seals = 0
        settings.updateAllowedNames(mapOf("lookup-1" to "Zed"))
        settings.markContactsOnlyGuideSeen(); cipher.seals = 0
        settings.markContactsOnlyGuideSeen()
        assertEquals("already seen: not sealed again", 0, cipher.seals)
    }

    @Test fun q4c_suggestionMemory_whileUnreadable_neverRemovedOrOverwritten_andSavedWhenItOpens() = runBlocking {
        settings.updateMemory { it.copy(accepted = mapOf(ExperimentType.SLEEP to 1)) }
        val before = raw(SealedLists.MEMORY)!!
        val fresh = repo()
        cipher.failOpen = true
        fresh.updateMemory { m -> m.copy(declined = m.declined + (ExperimentType.SLEEP to (m.declined[ExperimentType.SLEEP] ?: 0) + 1)) }
        assertEquals(before, raw(SealedLists.MEMORY))
        assertEquals(1, fresh.current().behaviour.memory.declined[ExperimentType.SLEEP])
        assertTrue(SealedLists.MEMORY in fresh.current().sealedUnavailable)
        cipher.failSeal = true; cipher.failOpen = false
        fresh.updateMemory { m -> m.copy(useful = m.useful + (ExperimentType.SLEEP to 1)) }
        assertEquals("a failed seal removes nothing either", before, raw(SealedLists.MEMORY))
        cipher.failSeal = false
        fresh.updateMemory { m -> m.copy(notUseful = m.notUseful + (ExperimentType.SLEEP to 1)) }
        val stored = repo().current().behaviour.memory
        assertEquals(1, stored.accepted[ExperimentType.SLEEP]); assertEquals(1, stored.declined[ExperimentType.SLEEP])
        assertEquals(1, stored.useful[ExperimentType.SLEEP]); assertEquals(1, stored.notUseful[ExperimentType.SLEEP])
        assertEquals(0, fresh.unsavedCountForTests(SealedLists.MEMORY))
    }

    // ------------------------------------------------------------------ Q2 a: start fresh, only at your request

    @Test fun q2a_startFresh_replacesOnlyConfirmedListsThatCanNeverBeOpened_andKeepsAnswersGivenSince() = runBlocking {
        val keyA = CountingCipher(MemoryCipher(ByteArray(32) { 1 })); SecretBox.cipher = keyA
        seed(); settings.addAllowedContact("lookup-1", "Zed")
        val before = rawThree()
        // Only unavailable right now: nothing is started fresh even if asked.
        val fresh0 = repo(); keyA.failOpen = true
        assertTrue(fresh0.startUnreadableListsFresh(three.toSet() + SealedLists.ALLOWED).isEmpty())
        assertEquals(before, rawThree())
        keyA.failOpen = false
        SecretBox.cipher = CountingCipher(MemoryCipher(ByteArray(32) { 2 }))
        val fresh = repo()
        fresh.declineNoticed("offer-new")
        assertEquals(three.toSet() + SealedLists.ALLOWED, fresh.current().sealedUnreadable)
        val done = fresh.startUnreadableListsFresh(setOf(SealedLists.NOT_NOW, SealedLists.ALLOWED))
        assertEquals(setOf(SealedLists.NOT_NOW, SealedLists.ALLOWED), done)
        assertNotEquals(before[SealedLists.NOT_NOW], raw(SealedLists.NOT_NOW))
        assertNull("an empty Contacts-only list is simply not stored", raw(SealedLists.ALLOWED))
        assertEquals("not confirmed: kept as stored", before[SealedLists.FORGOTTEN], raw(SealedLists.FORGOTTEN))
        assertEquals(before[SealedLists.BILL_LINKS], raw(SealedLists.BILL_LINKS))
        val s = repo().current()
        assertEquals("the answer given since is in the fresh list", setOf("offer-new"), s.noticedDeclined)
        assertEquals(setOf(SealedLists.FORGOTTEN, SealedLists.BILL_LINKS), s.sealedUnreadable)
    }

    // ------------------------------------------------------------------ adaptation: the one-time v4 migration

    @Test fun migration_leavesAnUnopenableListAndItsOldKey_butStillMovesTheRest() = runBlocking {
        seed()
        val before = raw(SealedLists.NOT_NOW)
        store.edit {
            it[stringSetPreferencesKey("noticed_declined")] = setOf("digest")
            it[stringPreferencesKey("user_name")] = "Riyaz"
        }
        val fresh = repo()
        cipher.failOpen = true
        fresh.migrateToV4()
        assertEquals(before, raw(SealedLists.NOT_NOW))
        val p = store.data.first()
        assertEquals("the old list waits for the next start", setOf("digest"), p[stringSetPreferencesKey("noticed_declined")])
        assertNull("the plaintext name is still moved", p[stringPreferencesKey("user_name")])
        cipher.failOpen = false
        fresh.migrateToV4()
        assertTrue(repo().current().noticedDeclined.containsAll(setOf("offer-alpha", "offer-beta", "digest")))
        assertNull(store.data.first()[stringSetPreferencesKey("noticed_declined")])
    }

    // ------------------------------------------------------------------ Q1 b and the PROPOSED confirmation text

    @Test fun q1b_offersAreHeldWhileNotNowCantBeRead() {
        val held = RiyoSettings(sealedUnavailable = setOf(SealedLists.NOT_NOW))
        val open = RiyoSettings()
        assertTrue(held.notNowUnreadable); assertFalse(open.notNowUnreadable)
        assertFalse(RiyoSettings(sealedUnavailable = setOf(SealedLists.BILL_LINKS)).notNowUnreadable)
        val rules = com.riyo.app.ui.dio.centre.SuggestionRules
        assertTrue(rules.shadeOffer(open)); assertFalse(rules.shadeOffer(held))
        assertTrue(rules.relayNotice(open)); assertFalse(rules.relayNotice(held))
        assertTrue(rules.dndGuide(open.copy(relayOnSince = 1L))); assertFalse(rules.dndGuide(held.copy(relayOnSince = 1L)))
    }

    @Test fun q2a_confirmationNamesTheListsByLabel_neverByContent() {
        val t = com.riyo.app.ui.screens.startFreshConfirmText(setOf(SealedLists.NOT_NOW, SealedLists.ALLOWED))
        assertTrue(t.contains("your “Not now” answers")); assertTrue(t.contains("your Contacts only list"))
        assertFalse(t.contains("e_")); assertTrue(t.endsWith("This can't be undone."))
    }
}
