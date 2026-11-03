package com.riyo.app.data.local

import java.io.File

/**
 * What a database holds, for checking a conversion: its schema version and the row count of every table.
 * Counts only, never content.
 */
data class DatabaseCensus(
    val userVersion: Int,
    val rows: Map<String, Long>,
    /** AUTOINCREMENT counters (`sqlite_sequence`), so a converted database never reuses an id. */
    val sequences: Map<String, Long> = emptyMap(),
)

/**
 * Turns a plaintext SQLite database into an encrypted one (Contract v4 Decision 7). The only code that touches SQLCipher;
 * [DatabaseStorage] owns the files and the order of the swap, so its crash safety can be tested where SQLCipher can't load.
 */
interface DatabaseConverter {
    /** Writes an encrypted copy of [source] into [target] (which must not exist yet). Returns what [source] held. Throws on failure. */
    fun export(source: File, target: File, passphrase: String): DatabaseCensus

    /** Opens [target] on its own with [passphrase] and checks it: SQLCipher's page check and SQLite's integrity check. Throws on failure. */
    fun verify(target: File, passphrase: String): DatabaseCensus

    /** Can [passphrase] open [target]? A light check for every start (schema readable). Throws if not; never deletes anything. */
    fun probe(target: File, passphrase: String) { verify(target, passphrase) }

    /**
     * The schema version stored in [target] (`PRAGMA user_version`). DP-2: a version newer than this build's [RIYO_DB_VERSION]
     * is refused, never wiped. The default reads it from [verify] (fakes in tests); SQLCipher reads only the pragma, read-only.
     */
    fun userVersion(target: File, passphrase: String): Int = verify(target, passphrase).userVersion
}

/** SQLCipher, as the app uses it. */
object SqlCipherConverter : DatabaseConverter {
    /**
     * Explicit: a database SQLCipher can't read (wrong key, damaged file) is reported, never deleted. SQLCipher's own
     * default handler also returns early when a codec is present, but Riyo does not rely on that.
     */
    private val keepFiles = net.zetetic.database.DatabaseErrorHandler { }

    /**
     * The plaintext source is opened read-write AND create-if-necessary. SQLite gives every ATTACHed database the main
     * connection's open flags, so without CREATE the encrypted target (a new file) can't be created: SQLITE_CANTOPEN (14),
     * the failure seen on the OnePlus 13R, Android 16. The source itself always exists before this runs.
     */
    val SOURCE_FLAGS: Int = net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE or
        net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY

    override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
        System.loadLibrary("sqlcipher")
        require(source.exists()) { "no source database" }
        require(!target.exists()) { "the conversion target already exists" }
        val db = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(source.path, "", null, SOURCE_FLAGS, keepFiles, null)
        try {
            val census = census(db, "main")
            require(passphrase.all { it.isLetterOrDigit() }) { "unexpected passphrase format" }
            db.execSQL("ATTACH DATABASE '${target.path.replace("'", "''")}' AS target KEY '$passphrase'")
            try {
                db.rawQuery("SELECT sqlcipher_export('target')", null).use { it.moveToFirst() }
                db.execSQL("PRAGMA target.user_version = ${census.userVersion}")
                // Same connection, both sides: every table holds the same number of rows.
                val copied = census(db, "target")
                check(copied == census) { "the encrypted copy does not match the original" }
            } finally {
                db.execSQL("DETACH DATABASE target")
            }
            return census
        } finally {
            db.close()
        }
    }

    override fun verify(target: File, passphrase: String): DatabaseCensus {
        System.loadLibrary("sqlcipher")
        val db = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            target.path, passphrase, null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, keepFiles, null,
        )
        try {
            // Any row from cipher_integrity_check is a page that failed its HMAC.
            db.rawQuery("PRAGMA cipher_integrity_check", null).use { c -> check(!c.moveToFirst()) { "encrypted pages failed their check" } }
            db.rawQuery("PRAGMA integrity_check", null).use { c -> c.moveToFirst(); check(c.getString(0) == "ok") { "integrity check failed" } }
            return census(db, "main")
        } finally {
            db.close()
        }
    }

    override fun probe(target: File, passphrase: String) {
        System.loadLibrary("sqlcipher")
        net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            target.path, passphrase, null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, keepFiles, null,
        ).use { db -> db.rawQuery("SELECT COUNT(*) FROM sqlite_master", null).use { it.moveToFirst() } }
    }

    override fun userVersion(target: File, passphrase: String): Int {
        System.loadLibrary("sqlcipher")
        return net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            target.path, passphrase, null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, keepFiles, null,
        ).use { db -> db.rawQuery("PRAGMA user_version", null).use { c -> c.moveToFirst(); c.getInt(0) } }
    }

    private fun census(db: net.zetetic.database.sqlcipher.SQLiteDatabase, schema: String): DatabaseCensus {
        val version = db.rawQuery("PRAGMA $schema.user_version", null).use { c -> c.moveToFirst(); c.getInt(0) }
        val tables = db.rawQuery("SELECT name FROM $schema.sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        val rows = tables.associateWith { t -> db.rawQuery("SELECT COUNT(*) FROM $schema.\"$t\"", null).use { c -> c.moveToFirst(); c.getLong(0) } }
        val hasSequence = db.rawQuery("SELECT COUNT(*) FROM $schema.sqlite_master WHERE name = 'sqlite_sequence'", null).use { c -> c.moveToFirst(); c.getInt(0) > 0 }
        val sequences = if (!hasSequence) emptyMap() else db.rawQuery("SELECT name, seq FROM $schema.sqlite_sequence ORDER BY name", null)
            .use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) } }
        return DatabaseCensus(version, rows, sequences)
    }
}
