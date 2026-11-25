package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.behaviour.ExperimentType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Y1 (Y1_Y5_CHECK_2026-11-25 section 2): the one-time v4 migration removes an old plaintext value only in the same edit that stores
 * its sealed copy. If it can't be sealed (or the sealed list it merges into can't be opened) it stays exactly as the older version
 * left it, and the next start tries again. The test application installs a salt (X1). Neutral sample values only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsMigrationNoLossTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var file: File
    private lateinit var store: androidx.datastore.core.DataStore<Preferences>
    private lateinit var saved: SecretCipher

    /** Fails every seal from the [n]-th on; opens always work (with the same key as a default MemoryCipher). */
    private class FailFrom(private val n: Int, private val inner: SecretCipher = MemoryCipher()) : SecretCipher {
        var seals = 0
        override fun seal(plain: ByteArray): ByteArray { if (++seals >= n) throw java.security.GeneralSecurityException("down"); return inner.seal(plain) }
        override fun open(sealed: ByteArray): ByteArray = inner.open(sealed)
    }

    private val legacyStrings = mapOf("user_name" to "Sample Person", "pilot_name" to "Pilot Sample", "life_lat" to "12.5", "life_lon" to "77.5")
    private val legacySets = mapOf(
        "behaviour_suggestion_memory" to setOf("A|SLEEP|2", "D|FOCUS_WINDOW|1"),
        "noticed_declined" to setOf("p:s:com.example.chat:Sample Sender", "digest"),
        "forgotten_learning" to setOf("daily:com.example.game"),
    )
    private val sealedKeys = listOf("e_user_name", "e_pilot_name", "e_life_lat", "e_life_lon", "e_suggestion_memory", "e_noticed_declined", "e_forgotten_learning")

    private fun repo() = SettingsRepository(context, store)
    private fun prefs(): Preferences = runBlocking { store.data.first() }
    private fun str(name: String) = prefs()[stringPreferencesKey(name)]
    private fun set(name: String) = prefs()[stringSetPreferencesKey(name)]
    private fun raw(): String = file.readBytes().toString(Charsets.ISO_8859_1)

    private suspend fun seedLegacy() = store.edit { p ->
        legacyStrings.forEach { (k, v) -> p[stringPreferencesKey(k)] = v }
        legacySets.forEach { (k, v) -> p[stringSetPreferencesKey(k)] = v }
    }

    private fun assertLegacyUntouched(names: Collection<String>) {
        names.forEach { n ->
            legacyStrings[n]?.let { assertEquals("$n kept exactly", it, str(n)) }
            legacySets[n]?.let { assertEquals("$n kept exactly", it, set(n)) }
        }
    }

    private suspend fun assertEverythingMoved() {
        val s = repo().current()
        assertEquals("Sample Person", s.userName); assertEquals("Pilot Sample", s.pilotName)
        assertEquals(12.5, s.lifeLat!!, 0.0001); assertEquals(77.5, s.lifeLon!!, 0.0001)
        assertEquals(2, s.behaviour.memory.accepted[ExperimentType.SLEEP]); assertEquals(1, s.behaviour.memory.declined[ExperimentType.FOCUS_WINDOW])
        assertTrue("digest" in s.noticedDeclined)
        assertTrue("p:" + IdHash.of("s:com.example.chat:Sample Sender") in s.noticedDeclined)
        assertTrue(IdHash.of("daily:com.example.game") in s.forgottenLearning)
        (legacyStrings.keys + legacySets.keys).forEach { n -> assertNull("$n moved away", prefs().asMap().keys.firstOrNull { it.name == n }) }
        val disk = raw()
        listOf("Sample Person", "Pilot Sample", "Sample Sender", "com.example.game", "|SLEEP|").forEach { assertFalse("no plaintext '$it' on disk", disk.contains(it)) }
    }

    @Before fun setUp() {
        saved = SecretBox.cipher
        file = File(tmp.root, "prefs.preferences_pb"); store = PreferenceDataStoreFactory.create { file }
    }
    @After fun tearDown() { SecretBox.cipher = saved }

    @Test fun y1_1_sealFails_everyOldValueStaysExactlyAsItWas() = runBlocking {
        val c = CountingCipher(); SecretBox.cipher = c
        seedLegacy()
        c.failSeal = true
        repo().migrateToV4()
        assertLegacyUntouched(legacyStrings.keys + legacySets.keys)
        sealedKeys.forEach { assertNull("$it not written", str(it)) }
    }

    @Test fun y1_2_retriedAtTheNextStart_movesEverything() = runBlocking {
        val c = CountingCipher(); SecretBox.cipher = c
        seedLegacy()
        c.failSeal = true
        repo().migrateToV4()
        c.failSeal = false
        repo().migrateToV4()                                                       // the next start: a fresh repository over the same store
        assertEverythingMoved()
    }

    @Test fun y1_3_sealFailsPartWay_neverLosesEither() = runBlocking {
        SecretBox.cipher = FailFrom(3)
        seedLegacy()
        repo().migrateToV4()
        assertNotNull(str("e_user_name")); assertNotNull(str("e_pilot_name"))
        assertNull(str("user_name")); assertNull(str("pilot_name"))
        assertLegacyUntouched(listOf("life_lat", "life_lon") + legacySets.keys)
        listOf("e_life_lat", "e_life_lon", "e_suggestion_memory", "e_noticed_declined", "e_forgotten_learning").forEach { assertNull("$it not written", str(it)) }
        SecretBox.cipher = MemoryCipher()                                          // the Keystore works again (same key)
        repo().migrateToV4()
        assertEverythingMoved()
    }

    @Test fun y1_4_sealedSetThatCannotBeOpened_isNeverOverwritten() = runBlocking {
        SecretBox.cipher = MemoryCipher(ByteArray(32) { 1 })
        store.edit {
            it[stringPreferencesKey("e_noticed_declined")] = SecretBox.seal("offer-alpha@${java.time.LocalDate.now().toEpochDay()}")!!
            it[stringSetPreferencesKey("noticed_declined")] = setOf("p:s:com.example.chat:Sample Sender", "digest")
        }
        val before = str("e_noticed_declined")
        SecretBox.cipher = MemoryCipher(ByteArray(32) { 2 })                       // can't open what is stored
        repo().migrateToV4()
        assertEquals("byte-identical", before, str("e_noticed_declined"))
        assertEquals(setOf("p:s:com.example.chat:Sample Sender", "digest"), set("noticed_declined"))
    }

    @Test fun y1_5_aValueSetSince_wins() = runBlocking {
        SecretBox.cipher = MemoryCipher()
        store.edit {
            it[stringPreferencesKey("user_name")] = "Older Name"
            it[stringPreferencesKey("e_user_name")] = SecretBox.seal("Newer Name")!!
        }
        repo().migrateToV4()
        assertEquals("Newer Name", repo().current().userName)
        assertNull("the older plaintext is gone", str("user_name"))
        assertFalse(raw().contains("Older Name"))
    }

    @Test fun y1_6_twoSuggestionMemories_addUp() = runBlocking {
        SecretBox.cipher = MemoryCipher()
        val future = System.currentTimeMillis() + 86_400_000L
        store.edit {
            it[stringSetPreferencesKey("behaviour_suggestion_memory")] = setOf("A|SLEEP|2", "H|k|$future")
            it[stringPreferencesKey("e_suggestion_memory")] = SecretBox.seal("A|SLEEP|1")!!
        }
        repo().migrateToV4()
        val m = repo().current().behaviour.memory
        assertEquals("counts add up", 3, m.accepted[ExperimentType.SLEEP])
        assertEquals("k stays hidden", future, m.hidden["k"])
        assertNull(set("behaviour_suggestion_memory"))
    }
}
