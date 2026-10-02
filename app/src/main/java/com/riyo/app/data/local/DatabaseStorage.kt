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
 *
 * Converting a plaintext database is crash-safe. The original is never opened: its files (with the WAL) are copied to
 * `<db>.source` and the encrypted copy is written from that snapshot to `<db>.convert` and checked (opened on its own,
 * page and integrity checks, every table's row count equal to the snapshot) before anything else moves. Only
 * then is the original set aside, together with its WAL, as `<db>.previous`, and the checked copy moved into place. A
 * `.convert` file is never used unless it passes the same check, and the original is deleted only once the encrypted
 * database is in place and opens. An interruption at any step is finished or undone on the next start; anything
 * ambiguous stops Riyo with every file kept.
 *
 * [name] and [keyFileName] exist so the on-device conversion test works on its own files, never the app's.
 */
class DatabaseStorage(
    private val context: Context,
    private val cipher: SecretCipher = KeystoreCipher(ALIAS),
    private val converter: DatabaseConverter = SqlCipherConverter,
    private val name: String = RiyoDatabase.NAME,
    private val keyFileName: String = KEY_FILE,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val dbFile: File get() = context.getDatabasePath(name)
    private val keyFile: File get() = File(context.filesDir, keyFileName)
    private val tmp: File get() = File(dbFile.path + CONVERT)
    private val previous: File get() = File(dbFile.path + PREVIOUS)
    private val snapshot: File get() = File(dbFile.path + SOURCE)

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
        if (!recoverInterruptedConversion(pass)) return Opened.Failed("Riyo couldn't finish encrypting its stored data, so it won't open it.")
        if (dbFile.exists() && dbFile.length() > 0 && isPlaintextSqlite(dbFile)) {
            if (!encryptExisting(pass)) return Opened.Failed("Riyo couldn't encrypt its stored data, so it won't open it.")
        }
        return Opened.Ready(pass.toByteArray(Charsets.US_ASCII))
    }

    /** Every file of the database (for erase and key loss), including a conversion's working and set-aside files. */
    fun files(): List<File> = listOf("", SOURCE, CONVERT, PREVIOUS).flatMap { base -> SIDE.map { File(dbFile.path + base + it) } }

    private fun deleteWithWal(f: File) { SIDE.forEach { File(f.path + it).delete() } }

    /** Moves a database together with its WAL, shared-memory and journal files, so it stays a consistent set. */
    private fun moveWithWal(from: File, to: File): Boolean {
        deleteWithWal(to)
        if (!from.renameTo(to)) return false
        SIDE.drop(1).forEach { s -> File(from.path + s).takeIf { it.exists() }?.renameTo(File(to.path + s)) }
        return true
    }

    private fun verified(f: File, pass: String, expect: DatabaseCensus? = null): Boolean = runCatching {
        if (!f.exists() || f.length() == 0L || isPlaintextSqlite(f)) return false
        val census = converter.verify(f, pass)
        expect == null || census == expect
    }.getOrElse { Log.w(TAG, "Encrypted database failed its check", it); false }

    /**
     * Converts a plaintext database from an older version. Order: write and check the encrypted copy; set the original
     * (with its WAL) aside; move the checked copy in and check it again; delete the original. A failure before the
     * copy is in place leaves the original exactly where it was.
     */
    private fun encryptExisting(pass: String): Boolean {
        deleteWithWal(tmp)                                                  // never reuse an unfinished copy
        deleteWithWal(snapshot)
        try {
            // Work from a copy: opening the original would let SQLite fold its WAL in and change its files.
            SIDE.forEach { s -> File(dbFile.path + s).takeIf { it.exists() }?.copyTo(File(snapshot.path + s), overwrite = true) }
            val census = converter.export(snapshot, tmp, pass)
            check(verified(tmp, pass, census)) { "the encrypted copy failed its check" }
        } catch (t: Throwable) {
            Log.w(TAG, "Encrypting the existing database failed; the original is untouched and Riyo will not open it unencrypted", t)
            deleteWithWal(tmp)
            return false
        } finally {
            deleteWithWal(snapshot)                                         // a plaintext copy never outlives the attempt
        }
        return promote(pass)
    }

    /** [tmp] is a checked encrypted copy of [dbFile]: put it in place and retire the plaintext original. */
    private fun promote(pass: String): Boolean {
        if (!moveWithWal(dbFile, previous)) {
            Log.w(TAG, "Could not set the plaintext database aside; nothing changed")
            deleteWithWal(tmp)
            return false
        }
        if (!tmp.renameTo(dbFile)) {
            Log.w(TAG, "Could not move the encrypted database in place; restoring the original")
            moveWithWal(previous, dbFile)
            deleteWithWal(tmp)
            return false
        }
        deleteWithWal(tmp)                                                  // the copy's own side files, if any
        if (!verified(dbFile, pass)) {
            Log.w(TAG, "The encrypted database in place failed its check; restoring the original")
            deleteWithWal(dbFile)
            moveWithWal(previous, dbFile)
            return false
        }
        deleteWithWal(previous)                                             // the plaintext copy is removed
        return true
    }

    /**
     * Finishes or undoes a conversion that was interrupted (the app was killed between steps):
     * - original set aside, nothing in place: a checked copy is moved in; otherwise the original goes back;
     * - original set aside and a checked encrypted database in place: the original is removed;
     * - no conversion was running: a stray working copy is removed.
     * Anything else keeps every file and returns false, so Riyo stops in its explicit error state.
     */
    private fun recoverInterruptedConversion(pass: String): Boolean {
        deleteWithWal(snapshot)                                             // only ever a copy of the original
        if (!previous.exists()) { deleteWithWal(tmp); return true }
        Log.w(TAG, "Recovering an interrupted database conversion")
        if (dbFile.exists() && dbFile.length() == 0L) dbFile.delete()
        return when {
            !dbFile.exists() && verified(tmp, pass) ->
                tmp.renameTo(dbFile).also { ok -> if (ok) { deleteWithWal(tmp); deleteWithWal(previous) } }
            !dbFile.exists() -> { deleteWithWal(tmp); moveWithWal(previous, dbFile) }
            !isPlaintextSqlite(dbFile) && verified(dbFile, pass) -> { deleteWithWal(previous); deleteWithWal(tmp); true }
            else -> false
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
        const val CONVERT = ".convert"
        const val PREVIOUS = ".previous"
        const val SOURCE = ".source"
        /** A database file and the files SQLite keeps beside it. */
        private val SIDE = listOf("", "-wal", "-shm", "-journal")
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
