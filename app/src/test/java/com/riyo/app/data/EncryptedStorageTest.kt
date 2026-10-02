package com.riyo.app.data

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SecretCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Contract v4 Decision 7 (regression 20): encryption is mandatory; never a plaintext fallback; key loss is disclosed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedStorageTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val dbFile get() = context.getDatabasePath(RiyoDatabase.NAME)

    @Before fun clean() {
        DatabaseStorage(context, MemoryCipher()).files().forEach { it.delete() }
        File(context.filesDir, DatabaseStorage.KEY_FILE).delete()
        DatabaseStorage(context, MemoryCipher()).acknowledgeLoss()
    }

    @Test fun newInstall_opensEncrypted() {
        val r = DatabaseStorage(context, MemoryCipher()).open()
        assertTrue(r is DatabaseStorage.Opened.Ready)
        assertEquals(64, (r as DatabaseStorage.Opened.Ready).passphrase.size)
    }

    @Test fun plaintextDatabase_thatCannotBeEncrypted_isNeverOpenedPlain() {
        dbFile.parentFile?.mkdirs()
        dbFile.writeBytes("SQLite format 3\u0000".toByteArray() + ByteArray(4096))
        // Robolectric can't load SQLCipher, so the conversion fails: Riyo must stop, not fall back to plaintext.
        val r = DatabaseStorage(context, MemoryCipher()).open()
        assertTrue("explicit error state", r is DatabaseStorage.Opened.Failed)
        assertTrue("the data is left untouched, not deleted", dbFile.exists())
    }

    @Test fun keyUnavailable_isAnExplicitErrorState() {
        val broken = object : SecretCipher {
            override fun seal(plain: ByteArray): ByteArray = throw java.security.KeyStoreException("keystore locked")
            override fun open(sealed: ByteArray): ByteArray = throw java.security.KeyStoreException("keystore locked")
        }
        assertTrue(DatabaseStorage(context, broken).open() is DatabaseStorage.Opened.Failed)
    }

    @Test fun keyLost_startsCleanAndSaysSo() {
        DatabaseStorage(context, MemoryCipher(ByteArray(32) { 1 })).open()               // a key sealed with the old Keystore key
        dbFile.parentFile?.mkdirs(); dbFile.writeBytes(ByteArray(4096) { 9 })            // an encrypted database from before
        val r = DatabaseStorage(context, MemoryCipher(ByteArray(32) { 2 })).open()      // the Keystore key is gone
        assertTrue(r is DatabaseStorage.Opened.Ready)
        assertFalse("unrecoverable data removed", dbFile.exists() && dbFile.length() == 4096L && dbFile.readBytes().all { it == 9.toByte() })
        assertTrue("disclosed to the user", DatabaseStorage(context, MemoryCipher()).dataLostAt > 0)
    }
}
