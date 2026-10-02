package com.riyo.app.data.local

import android.content.Context
import android.util.Log
import java.io.File
import java.security.SecureRandom

/**
 * Contract v4, Decision 7: the database is encrypted at rest, always (SQLCipher). Its random passphrase is kept sealed
 * by a key in the Android Keystore that never leaves the phone. There is no plaintext mode and no silent downgrade:
 *
 *   READY     the encrypted database can be opened (a plaintext one from an older version is converted first)
 *   FAILED    the key is unavailable or the conversion failed: Riyo stops in an explicit error state, nothing unencrypted
 *   LOST      the key is gone for good (the sealed passphrase can't be opened): the old data is unrecoverable, so Riyo
 *             starts clean and says what was lost
 */
class DatabaseStorage(private val context: Context, private val cipher: SecretCipher = KeystoreCipher(ALIAS)) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val dbFile: File get() = context.getDatabasePath(RiyoDatabase.NAME)
    private val keyFile: File get() = File(context.filesDir, KEY_FILE)

    sealed class Opened {
        class Ready(val passphrase: ByteArray) : Opened()
        class Failed(val reason: String) : Opened()
    }

    /** Set when the key was lost and Riyo started clean; cleared once the user has been told. */
    val dataLostAt: Long get() = prefs.getLong(KEY_LOST, 0L)
    fun acknowledgeLoss() { prefs.edit().remove(KEY_LOST).commit() }

    fun open(): Opened {
        val pass = try {
            passphrase()
        } catch (lost: KeyLost) {
            Log.w(TAG, "Database key lost; local data is unrecoverable. Starting clean.")
            files().forEach { it.delete() }
            keyFile.delete()
            prefs.edit().putLong(KEY_LOST, System.currentTimeMillis()).commit()
            runCatching { passphrase() }.getOrElse { return Opened.Failed("Riyo can't create its encryption key.") }
        } catch (t: Throwable) {
            Log.w(TAG, "Database key unavailable", t)
            return Opened.Failed("Riyo's encryption key is unavailable right now.")
        }
        if (dbFile.exists() && isPlaintextSqlite(dbFile) && dbFile.length() > 0) {
            if (!encryptExisting(pass)) return Opened.Failed("Riyo couldn't encrypt its stored data, so it won't open it.")
        }
        return Opened.Ready(pass.toByteArray(Charsets.US_ASCII))
    }

    /** Every file of the database (for erase and key loss). */
    fun files(): List<File> = listOf("", "-wal", "-shm", "-journal", ".convert", ".previous").map { File(dbFile.path + it) }

    /** Converts a plaintext database from an older version; only after success does the encrypted file replace it. */
    private fun encryptExisting(pass: String): Boolean {
        val tmp = File(dbFile.path + ".convert")
        val old = File(dbFile.path + ".previous")
        return try {
            System.loadLibrary("sqlcipher")
            listOf(tmp, File(tmp.path + "-journal")).forEach { it.delete() }
            val source = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                dbFile.path, "", null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE, null, null,
            )
            try {
                val version = source.rawQuery("PRAGMA user_version", null).use { c -> c.moveToFirst(); c.getInt(0) }
                source.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
                source.execSQL("ATTACH DATABASE '${tmp.path}' AS target KEY '$pass'")
                source.rawQuery("SELECT sqlcipher_export('target')", null).use { it.moveToFirst() }
                source.execSQL("PRAGMA target.user_version = $version")
                source.execSQL("DETACH DATABASE target")
            } finally {
                source.close()
            }
            listOf("-wal", "-shm").forEach { File(dbFile.path + it).delete() }
            old.delete()
            check(dbFile.renameTo(old)) { "could not set the old database aside" }
            if (!tmp.renameTo(dbFile)) { old.renameTo(dbFile); error("could not move the encrypted database in place") }
            old.delete()                                    // the plaintext copy is removed
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Encrypting the existing database failed; Riyo will not open it unencrypted", t)
            tmp.delete()
            if (!dbFile.exists() && old.exists()) old.renameTo(dbFile)
            false
        }
    }

    private class KeyLost : Exception()

    /** 32 random bytes as hex, stored only sealed. A sealed passphrase that can't be opened means the key is lost. */
    private fun passphrase(): String {
        if (keyFile.exists()) {
            val bytes = keyFile.readBytes()
            return try {
                String(cipher.open(bytes), Charsets.US_ASCII)
            } catch (e: javax.crypto.AEADBadTagException) {
                throw KeyLost()
            } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
                throw KeyLost()
            } catch (e: java.security.UnrecoverableKeyException) {
                throw KeyLost()
            }
        }
        val hex = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        keyFile.writeBytes(cipher.seal(hex.toByteArray(Charsets.US_ASCII)))
        return hex
    }

    companion object {
        private const val TAG = "RiyoStorage"
        const val PREFS = "riyo_storage"
        private const val KEY_LOST = "data_lost_at"
        const val KEY_FILE = "riyo_db.key"
        private const val ALIAS = "riyo_db_key"
        private val HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        /** A plain SQLite file starts with a fixed 16-byte header; an encrypted one looks random. */
        fun isPlaintextSqlite(file: File): Boolean {
            if (!file.exists() || file.length() < HEADER.size) return true
            val head = ByteArray(HEADER.size)
            file.inputStream().use { it.read(head) }
            return head.contentEquals(HEADER)
        }
    }
}
