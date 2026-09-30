package com.riyo.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Optional at-rest encryption of Riyo's database (Privacy Center → "Encrypt stored data", off by
 * default). Local only: the passphrase is random, and it is kept encrypted by a key in the Android
 * Keystore that never leaves the phone.
 *
 * Switching is done once, at process start, before the database opens: the whole database is
 * exported to a new file in the other format with SQLCipher's `sqlcipher_export`, and only when that
 * succeeded does the new file replace the old one. On any failure nothing is replaced and Riyo keeps
 * using the database as it was.
 */
class DatabaseStorage(private val context: Context) {
    private val prefs = context.getSharedPreferences("riyo_storage", Context.MODE_PRIVATE)
    private val dbFile: File get() = context.getDatabasePath(RiyoDatabase.NAME)
    private val keyFile: File get() = File(context.filesDir, "riyo_db.key")

    /** What the user asked for. */
    var encryptionRequested: Boolean
        get() = prefs.getBoolean(KEY_REQUESTED, false)
        set(value) { prefs.edit().putBoolean(KEY_REQUESTED, value).commit() }

    /** The last conversion failed (shown in Privacy Center; the data is unchanged). */
    val lastConversionFailed: Boolean get() = prefs.getBoolean(KEY_FAILED, false)

    /** Whether the database file on disk is encrypted right now. */
    val isEncrypted: Boolean get() = dbFile.exists() && !isPlaintextSqlite(dbFile)

    /**
     * Brings the file in line with the request, then returns the passphrase Room must use (null =
     * plain SQLite). Called once, before the database is opened.
     */
    fun prepare(): ByteArray? {
        val want = encryptionRequested
        val exists = dbFile.exists()
        val encryptedNow = exists && !isPlaintextSqlite(dbFile)
        when (decide(want, exists, encryptedNow)) {
            Plan.NONE -> Unit
            Plan.ENCRYPT -> convert(toEncrypted = true)
            Plan.DECRYPT -> convert(toEncrypted = false)
        }
        // Whatever the file is now decides how it is opened (a failed switch leaves it as it was).
        val encrypted = dbFile.exists() && !isPlaintextSqlite(dbFile)
        return if (encrypted || (!dbFile.exists() && want)) passphrase().toByteArray() else null
    }

    private fun convert(toEncrypted: Boolean) {
        val pass = passphrase()
        val tmp = File(dbFile.path + ".convert")
        val old = File(dbFile.path + ".previous")
        try {
            System.loadLibrary("sqlcipher")
            listOf(tmp, File(tmp.path + "-journal")).forEach { it.delete() }
            val source = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                dbFile.path, if (toEncrypted) "" else pass, null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE, null, null,
            )
            try {
                val version = source.rawQuery("PRAGMA user_version", null).use { c -> c.moveToFirst(); c.getInt(0) }
                source.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
                val key = if (toEncrypted) pass else ""
                source.execSQL("ATTACH DATABASE '${tmp.path}' AS target KEY '$key'")
                source.rawQuery("SELECT sqlcipher_export('target')", null).use { it.moveToFirst() }
                source.execSQL("PRAGMA target.user_version = $version")
                source.execSQL("DETACH DATABASE target")
            } finally {
                source.close()
            }
            // Swap only after the export succeeded: old → .previous, new → riyo.db, then drop the old one.
            listOf("-wal", "-shm").forEach { File(dbFile.path + it).delete() }
            old.delete()
            check(dbFile.renameTo(old)) { "could not set the old database aside" }
            if (!tmp.renameTo(dbFile)) {
                old.renameTo(dbFile)                    // put it back exactly as it was
                error("could not move the converted database in place")
            }
            old.delete()
            prefs.edit().putBoolean(KEY_FAILED, false).commit()
        } catch (t: Throwable) {
            Log.w(TAG, "Database ${if (toEncrypted) "encryption" else "decryption"} failed; keeping it as it was", t)
            tmp.delete()
            if (!dbFile.exists() && old.exists()) old.renameTo(dbFile)
            encryptionRequested = !toEncrypted          // reflect reality, so the switch shows the true state
            prefs.edit().putBoolean(KEY_FAILED, true).commit()
        }
    }

    // ---------------------------------------------------------------- key handling

    /** 32 random bytes as hex. Stored only encrypted by the Keystore key. */
    private fun passphrase(): String {
        val keystoreKey = keystoreKey()
        if (keyFile.exists()) {
            val bytes = keyFile.readBytes()
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            return String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.US_ASCII)
        }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val hex = raw.joinToString("") { "%02x".format(it) }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey)
        keyFile.writeBytes(cipher.iv + cipher.doFinal(hex.toByteArray(Charsets.US_ASCII)))
        return hex
    }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    enum class Plan { NONE, ENCRYPT, DECRYPT }

    companion object {
        private const val TAG = "RiyoStorage"
        private const val KEY_REQUESTED = "encrypt_requested"
        private const val KEY_FAILED = "conversion_failed"
        private const val ALIAS = "riyo_db_key"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private val HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        /** A plain SQLite file starts with a fixed 16-byte header; an encrypted one looks random. */
        fun isPlaintextSqlite(file: File): Boolean {
            if (!file.exists() || file.length() < HEADER.size) return true   // empty/new: nothing to protect yet
            val head = ByteArray(HEADER.size)
            file.inputStream().use { it.read(head) }
            return head.contentEquals(HEADER)
        }

        /** What to do at start: only convert an existing file whose format differs from the request. */
        fun decide(requested: Boolean, fileExists: Boolean, encryptedNow: Boolean): Plan = when {
            !fileExists -> Plan.NONE
            requested && !encryptedNow -> Plan.ENCRYPT
            !requested && encryptedNow -> Plan.DECRYPT
            else -> Plan.NONE
        }
    }
}
