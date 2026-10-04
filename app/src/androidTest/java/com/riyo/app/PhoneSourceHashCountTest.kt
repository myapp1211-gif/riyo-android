package com.riyo.app

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.KeystoreCipher
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Phase 1 exit check I3 on a real phone (session 24): every per-sender row in `source_days` holds only a hash.
 *
 * READ-ONLY, for the tester's own phone, run alone with
 * `am instrument -w -r -e class com.riyo.app.PhoneSourceHashCountTest com.riyo.app.test/com.riyo.app.StorageTestRunner`.
 * It opens the app's real encrypted database with SQLCipher OPEN_READONLY and the app's own sealed key; it never
 * writes, converts or migrates (the runner starts a bare Application, so Riyo's storage code does not run). It reports
 * counts only, never a value. Skipped when the app has no encrypted database (the emulator or a fresh install).
 */
@RunWith(AndroidJUnit4::class)
class PhoneSourceHashCountTest {

    @Test fun perSenderRowsHoldOnlyAHash() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = context.getDatabasePath(RiyoDatabase.NAME)
        val key = File(context.filesDir, DatabaseStorage.KEY_FILE)
        assumeTrue("no encrypted Riyo database on this device", DatabaseStorage.isEncryptedDb(db) && key.exists())

        val pass = String(KeystoreCipher("riyo_db_key").open(key.readBytes()), Charsets.US_ASCII)
        System.loadLibrary("sqlcipher")
        val sql = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            db.path, pass, null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, { }, null,
        )
        val counts = sql.use { d ->
            fun count(where: String): Int = d.rawQuery("SELECT COUNT(*) FROM source_days WHERE $where", null).use { it.moveToFirst(); it.getInt(0) }
            linkedMapOf(
                "rows" to count("1"),
                "person_rows" to count("isPerson = 1"),
                "person_hashed" to count("isPerson = 1 AND source LIKE 'h:%'"),
                "person_not_hashed" to count("isPerson = 1 AND source NOT LIKE 'h:%'"),
                // IdHash.of: "h:" + 32 lowercase hex digits. Anything else (a name, a number) is not a hash.
                "person_not_hash_form" to count("isPerson = 1 AND NOT (length(source) = 34 AND source LIKE 'h:%' AND substr(source, 3) NOT GLOB '*[^0-9a-f]*')"),
                "app_rows" to count("isPerson = 0"),
            )
        }
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { counts.forEach { (k, v) -> putInt("i3_$k", v) } })

        assertEquals("person rows that are not hashed: $counts", 0, counts.getValue("person_not_hashed"))
        assertEquals("person rows not in the hash form: $counts", 0, counts.getValue("person_not_hash_form"))
    }
}
