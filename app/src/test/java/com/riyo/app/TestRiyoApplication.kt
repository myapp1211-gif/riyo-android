package com.riyo.app

import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SecretBox

/**
 * Robolectric has no Android Keystore and cannot load SQLCipher's native library, so tests run with an in-memory cipher,
 * a fixed hash salt and an in-memory test database. This class exists only in test sources: the app itself has no
 * plaintext path (Contract v4, Decision 7).
 */
class TestRiyoApplication : RiyoApplication() {
    override fun onCreate() {
        SecretBox.cipher = MemoryCipher()
        super.onCreate()
    }

    override fun openStorage(): StorageOpen {
        IdHash.install(ByteArray(32) { 3 })
        // In memory: the app never holds riyo.db open, so storage tests can create and delete it freely.
        return StorageOpen(androidx.room.Room.inMemoryDatabaseBuilder(this, RiyoDatabase::class.java).build(), null)
    }
}
