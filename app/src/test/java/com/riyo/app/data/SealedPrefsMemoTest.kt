package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Counts every Keystore-class call. [failOpen] / [failSeal] make the cipher unavailable (a storage problem). */
class CountingCipher(private val inner: SecretCipher = MemoryCipher()) : SecretCipher {
    @Volatile var opens = 0
    @Volatile var seals = 0
    @Volatile var failOpen = false
    @Volatile var failSeal = false
    override fun seal(plain: ByteArray): ByteArray { seals++; if (failSeal) throw java.security.GeneralSecurityException("down"); return inner.seal(plain) }
    override fun open(sealed: ByteArray): ByteArray { opens++; if (failOpen) throw java.security.GeneralSecurityException("down"); return inner.open(sealed) }
}

/**
 * Keystore ANR fix (24 Oct): settings.current() decoded every sealed pref through the Keystore on every call. Unchanged sealed
 * values must now cost zero cipher.open calls after the first read; changed values are re-read; nothing about storage-error
 * handling or the never-plaintext rule changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SealedPrefsMemoTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var file: File
    private lateinit var settings: SettingsRepository
    private lateinit var cipher: CountingCipher
    private lateinit var saved: SecretCipher

    private lateinit var store: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    /** A new repository over the same store = a reader that holds nothing in memory (two DataStores on one file are not allowed). */
    private fun repo() = SettingsRepository(ApplicationProvider.getApplicationContext<android.app.Application>(), store)

    @Before fun setUp() {
        saved = SecretBox.cipher; cipher = CountingCipher(); SecretBox.cipher = cipher
        file = File(tmp.root, "prefs.preferences_pb"); store = PreferenceDataStoreFactory.create { file }; settings = repo()
    }
    @After fun tearDown() { SecretBox.cipher = saved }

    private suspend fun fill() {
        settings.setUserName("Asha"); settings.setPilotName("Skipper"); settings.setLifePlace(12.9, 77.6)
        settings.addAllowedContact("lookup-1", "Zed")
    }

    @Test fun unchangedSealedValues_costZeroOpensAfterTheFirstRead() = runBlocking {
        fill()
        val first = settings.current()
        assertEquals("Asha", first.userName); assertEquals("Skipper", first.pilotName); assertEquals(12.9, first.lifeLat!!, 0.0); assertEquals(1, first.allowedContacts.size)
        cipher.opens = 0
        repeat(10) { settings.current() }
        settings.settings.first()
        println("MEASURED cipher.open calls over 11 further settings reads, unchanged values: ${cipher.opens}")
        assertEquals("no Keystore call for an unchanged value", 0, cipher.opens)
    }

    @Test fun firstReadOpensEachSealedValueOnce_andAFreshRepositoryHoldsNothing() = runBlocking {
        fill()
        cipher.opens = 0
        val r = repo()                                      // new repository, same file = a fresh process
        assertEquals("Asha", r.current().userName)
        assertEquals("one open per sealed value: name, pilot, lat, lon, allowed list", 5, cipher.opens)
        r.current(); r.current()
        println("MEASURED cipher.open calls, first read of 5 sealed values + 2 more reads: ${cipher.opens}")
        assertEquals("further reads on the same repository add none", 5, cipher.opens)
    }

    @Test fun aWrite_rereadsOnlyWhatChanged() = runBlocking {
        fill(); settings.current(); cipher.opens = 0
        settings.setPilotName("Captain")
        assertEquals("Captain", settings.current().pilotName)
        assertTrue("only the changed value is opened again", cipher.opens <= 1)
        cipher.opens = 0
        assertEquals("Asha", settings.current().userName)
        assertEquals(0, cipher.opens)
    }

    @Test fun removedOrErasedValue_isNotServedFromMemory() = runBlocking {
        fill(); settings.current()
        settings.setLifePlace(null, null)
        settings.removeAllowedContact("lookup-1")
        val s = settings.current()
        assertNull(s.lifeLat); assertNull(s.lifeLon); assertTrue(s.allowedContacts.isEmpty())
    }

    @Test fun anUnreadableValue_isNeverFrozenAsAbsent() = runBlocking {
        fill()
        val fresh = repo()
        cipher.failOpen = true
        assertEquals("unreadable reads as absent, as before", "", fresh.current().userName)
        cipher.failOpen = false
        assertEquals("and is read again once the Keystore recovers", "Asha", fresh.current().userName)
    }

    @Test fun swappingTheCipher_forgetsWhatWasDecodedWithTheOldOne() = runBlocking {
        fill(); settings.current()
        val down = CountingCipher().also { it.failOpen = true }
        SecretBox.cipher = down
        assertEquals("a cipher that cannot open must not be answered from memory", "", settings.current().userName)
        assertTrue(down.opens > 0)
    }

    @Test fun neverPlaintext_aValueThatCannotBeSealedIsNotStored() = runBlocking {
        cipher.failSeal = true
        settings.setUserName("Plainly Visible")
        assertEquals("", settings.current().userName)
        assertFalse(file.exists() && String(file.readBytes(), Charsets.ISO_8859_1).contains("Plainly Visible"))
    }
}
