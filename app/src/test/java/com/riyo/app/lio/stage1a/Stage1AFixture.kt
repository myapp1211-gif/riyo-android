package com.riyo.app.lio.stage1a

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.IdentityTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.LioCentreRepository
import com.riyo.app.data.repository.LioRepository
import java.io.File
import java.time.LocalDate

/** A real in-memory Room database (with the identity and evidence triggers, as on open) and real repositories. Synthetic data only. */
class Stage1AFixture(dir: File) {
    val context: android.content.Context get() = ApplicationProvider.getApplicationContext()
    val db: RiyoDatabase = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        .also { EvidenceTriggers.install(it.openHelper.writableDatabase); IdentityTriggers.install(it.openHelper.writableDatabase) }
    val store = PreferenceDataStoreFactory.create { File(dir, "s1a.preferences_pb") }
    val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
    val lio = LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() })
    /** The day the period choices are saved on (the signed nine-month amendment R2); today unless a test fixes it. */
    var day: LocalDate = LocalDate.now()
    val centre = LioCentreRepository(db, settings, today = { day })

    fun count(table: String): Int = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getInt(0) }
    /** Every row of a table as text, for a byte-for-byte comparison before and after. */
    fun rows(table: String): List<String> = db.openHelper.readableDatabase.query("SELECT * FROM `$table`").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).joinToString("|") { runCatching { c.getString(it) }.getOrNull().toString() } else null }.toList().sorted()
    }
    fun rowid(memoryId: Long): Long = db.openHelper.readableDatabase.query("SELECT rowid FROM lio_memories WHERE id = $memoryId").use { it.moveToFirst(); it.getLong(0) }
    suspend fun uid(memoryId: Long): String = db.lioCentre().uidOfMoment(memoryId)!!
    fun close() = db.close()

    companion object {
        val FOUR = listOf("memory_star", "book_exclusion", "collection", "collection_member")
        /** The tables a leave-out must never touch: the Moment, its labels and its people. */
        val LIVE = listOf("lio_memories", "moment_labels", "user_labels", "moment_people")
    }
}
