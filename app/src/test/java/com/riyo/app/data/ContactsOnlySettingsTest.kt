package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DataInventory
import com.riyo.app.data.prefs.AllowedAdd
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.engine.AllowedPerson
import com.riyo.app.domain.engine.TimerChoice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A19-12: the mode keys and the sealed allowed list in the existing riyo_settings store. C-35, C-61..C-65, C-68. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactsOnlySettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var file: File
    private lateinit var settings: SettingsRepository

    private lateinit var store: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    /** A second repository over the same store = a reader that holds nothing in memory (two DataStores on one file are not allowed). */
    private fun open(): SettingsRepository = SettingsRepository(ApplicationProvider.getApplicationContext<android.app.Application>(), store)
    @Before fun setUp() {
        file = File(tmp.root, "prefs.preferences_pb"); store = PreferenceDataStoreFactory.create { file }; settings = open()
    }

    @Test fun defaults_modeOff_starredOff_noList() = runBlocking {
        val s = settings.current()
        assertFalse(s.contactsOnly.enabled); assertEquals(0L, s.contactsOnly.untilAt); assertFalse(s.contactsOnly.includeStarred)
        assertTrue(s.allowedContacts.isEmpty()); assertFalse(s.contactsOnlyGuideSeen); assertEquals(TimerChoice.UNTIL_OFF, s.contactsOnlyLastChoice)
    }

    @Test fun c35_stateSurvivesAReload_andExpiredWhileOffReadsAsOff() = runBlocking {
        settings.setContactsOnly(true, untilAt = 5_000L, choice = TimerChoice.ONE_HOUR)
        settings.setContactsOnlyStarred(true)
        val again = open().current()           // a new repository on the same file = process death + reload
        assertTrue(again.contactsOnly.enabled); assertEquals(5_000L, again.contactsOnly.untilAt); assertTrue(again.contactsOnly.includeStarred)
        assertEquals(TimerChoice.ONE_HOUR, again.contactsOnlyLastChoice)
        assertTrue(again.contactsOnly.isOn(4_999L)); assertFalse("expired while the app was dead", again.contactsOnly.isOn(5_000L))
    }

    @Test fun c61_theListIsSealed_theRawFileHasNoPlainNameOrKey() = runBlocking {
        settings.addAllowedContact("lookup-key-XYZ-123", "Zorblax Quimby")
        assertEquals(listOf(AllowedPerson("lookup-key-XYZ-123", "Zorblax Quimby")), open().current().allowedContacts)
        val raw = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse(raw.contains("Zorblax")); assertFalse(raw.contains("lookup-key-XYZ"))
        assertTrue("the sealed key is in the store", raw.contains("e_allowed_contacts"))
    }

    @Test fun c62_onlyTheThreePlainKeysAndOneSealedKeyAreAdded() {
        val keys = SettingsRepository::class.java.declaredClasses.first { it.simpleName == "Keys" }
        val names = keys.declaredFields.map { it.name }
        listOf("contactsOnly", "contactsOnlyUntil", "contactsOnlyStarred", "eAllowedContacts").forEach { assertTrue(it, it in names) }
        assertEquals("no other contacts-only key (no phone number, email or per-notification record)", 4, names.count { it.lowercase().contains("contactsonly") || it == "eAllowedContacts" })
    }

    @Test fun c63_capOf50_duplicatesMerge() = runBlocking {
        repeat(50) { assertEquals(AllowedAdd.ADDED, settings.addAllowedContact("k$it", "P$it")) }
        assertEquals(AllowedAdd.LIMIT_REACHED, settings.addAllowedContact("k51", "P51"))
        assertEquals(AllowedAdd.MERGED, settings.addAllowedContact("k3", "P3 renamed"))
        val list = settings.current().allowedContacts
        assertEquals(50, list.size); assertEquals("P3 renamed", list.first { it.key == "k3" }.name)
    }

    @Test fun c64_awkwardNamesRoundTripThroughTheRealStore() = runBlocking {
        val people = listOf(AllowedPerson("a@b@1", "Test@Person"), AllowedPerson("t\tab", "Tab\tName"), AllowedPerson("nl", "Line\nBreak"), AllowedPerson("em", "Emoji 😀"))
        people.forEach { settings.addAllowedContact(it.key, it.name) }
        assertEquals(people, open().current().allowedContacts)
        settings.removeAllowedContact("nl")
        assertEquals(people - people[2], open().current().allowedContacts)
    }

    @Test fun c65_eraseRemovesTheListTheKeysAndTheGuideFlag() = runBlocking {
        settings.addAllowedContact("k", "Test"); settings.setContactsOnly(true, 0L, TimerChoice.UNTIL_OFF); settings.markContactsOnlyGuideSeen(); settings.setContactsOnlyStarred(true)
        settings.eraseAll()
        val s = settings.current()
        assertFalse(s.contactsOnly.enabled); assertTrue(s.allowedContacts.isEmpty()); assertFalse(s.contactsOnlyGuideSeen); assertFalse(s.contactsOnly.includeStarred)
        assertEquals("only the capture lock is written back", 1, settings.keyCount())
    }

    @Test fun c65_inventory_listsTheKeysAndTheContactsOnlyRow_eachKeyInOneGroup() {
        val groups = DataInventory.settings
        val prefs = groups.single { it.name == "riyo_settings: your preferences" }
        listOf("contacts_only", "contacts_only_until", "contacts_only_starred").forEach { assertTrue(it, it in prefs.keys) }
        val row = groups.single { it.name.contains("Contacts-only list") }
        assertEquals(setOf("e_allowed_contacts"), row.keys)
        assertTrue(row.userAuthored)
        assertTrue("A19-12(a) erratum", row.note.contains("the sealed list also holds two small flags: the Do Not Disturb guide was handled, and the last timer choice"))
        assertTrue(row.note.contains("names and contact keys") && row.note.contains("sealed"))
        assertTrue("kept like rules: Erase removes it (eraseAll); Delete history keeps it", row.note.contains("Erase") && row.note.contains("Delete history keeps"))
    }

    @Test fun unchangedNames_causeNoStoreWrite() = runBlocking {
        settings.addAllowedContact("k1", "Test One")
        var writes = 0
        val counting = object : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> by store {
            override suspend fun updateData(transform: suspend (androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences) =
                store.updateData(transform).also { writes++ }
        }
        val s = SettingsRepository(ApplicationProvider.getApplicationContext<android.app.Application>(), counting)
        s.updateAllowedNames(mapOf("k1" to "Test One"))
        s.updateAllowedNames(mapOf("unknown" to "Nobody"))
        assertEquals(0, writes)
        s.updateAllowedNames(mapOf("k1" to "Test One Renamed"))
        assertEquals(1, writes)
    }

    @Test fun c68_clearingNames_keepsKeys_andIsIdempotent() = runBlocking {
        settings.addAllowedContact("k1", "Test One"); settings.addAllowedContact("k2", "Test Two")
        settings.clearAllowedNames()
        assertEquals(listOf(AllowedPerson("k1", ""), AllowedPerson("k2", "")), settings.current().allowedContacts)
        settings.clearAllowedNames()
        settings.updateAllowedNames(mapOf("k1" to "Test One Renamed"))
        assertEquals(listOf(AllowedPerson("k1", "Test One Renamed"), AllowedPerson("k2", "")), settings.current().allowedContacts)
    }
}
