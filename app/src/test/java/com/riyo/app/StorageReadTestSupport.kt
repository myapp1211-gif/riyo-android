package com.riyo.app

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.RiyoDatabase
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Storage and lock fixes build (26 Nov 2026), test support for the storage-read state (STORAGE_ERROR_HANDLING_CHECK section 4.4).
 * Riyo's storage OPENS normally; afterwards a switch makes every database query (or every settings read) fail the way a damaged
 * page, a full disk or a closed database fails on a phone: an android.database.sqlite exception thrown by the read itself. Nothing
 * here is used by the app; the app has no such switch.
 */
open class ReadFailingTestApplication : RiyoApplication() {
    // As TestRiyoApplication (whose settings-store override is typed to the in-memory store): an in-memory cipher, a fixed salt.
    override fun onCreate() {
        com.riyo.app.data.local.SecretBox.cipher = com.riyo.app.data.local.MemoryCipher()
        super.onCreate()
    }

    /** true = every database query fails with [dbFailure] (after the open, which worked). */
    val failDbReads = AtomicBoolean(false)
    /** true = every settings read and write fails with an IOException (the settings file unreadable). */
    val failSettingsReads = AtomicBoolean(false)
    /** What a failing query throws (default: SQLite's disk I/O error). A test may swap in a non-storage fault (a bug). */
    val dbFailure = AtomicReference<() -> RuntimeException>({ android.database.sqlite.SQLiteDiskIOException("disk I/O error (code 10)") })
    /** How many queries failed. */
    val dbFailures = AtomicInteger()
    /** What a failing settings read throws (default: an IOException, the settings file unreadable). */
    val settingsFailure = AtomicReference<() -> Exception>({ java.io.IOException("settings file unreadable") })

    override fun openStorage(): StorageOpen {
        IdHash.install(ByteArray(32) { 3 })
        val framework = Class.forName("androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory").getDeclaredConstructor().newInstance() as SupportSQLiteOpenHelper.Factory
        val db = androidx.room.Room.inMemoryDatabaseBuilder(this, RiyoDatabase::class.java)
            .setQueryExecutor(TestDbIo.executor)
            .openHelperFactory(object : SupportSQLiteOpenHelper.Factory {
                override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
                    FailingOpenHelper(framework.create(configuration)) { if (failDbReads.get()) { dbFailures.incrementAndGet(); throw dbFailure.get()() } }
            })
            .build()
        return StorageOpen(db, null)
    }

    override fun openSettingsStore() = FailingPreferencesStore(failSettingsReads) { settingsFailure.get()() }
}

/** Delegates everything; every query first asks [gate], which throws while reads are switched to fail. */
class FailingOpenHelper(private val inner: SupportSQLiteOpenHelper, private val gate: () -> Unit) : SupportSQLiteOpenHelper by inner {
    @Volatile private var wrapped: Pair<SupportSQLiteDatabase, SupportSQLiteDatabase>? = null
    private fun wrap(d: SupportSQLiteDatabase): SupportSQLiteDatabase =
        wrapped?.takeIf { it.first === d }?.second ?: FailingDatabase(d, gate).also { wrapped = d to it }
    override val writableDatabase: SupportSQLiteDatabase get() = wrap(inner.writableDatabase)
    override val readableDatabase: SupportSQLiteDatabase get() = wrap(inner.readableDatabase)
}

class FailingDatabase(private val inner: SupportSQLiteDatabase, private val gate: () -> Unit) : SupportSQLiteDatabase by inner {
    override fun query(query: String): android.database.Cursor { gate(); return inner.query(query) }
    override fun query(query: String, bindArgs: Array<out Any?>): android.database.Cursor { gate(); return inner.query(query, bindArgs) }
    override fun query(query: SupportSQLiteQuery): android.database.Cursor { gate(); return inner.query(query) }
    override fun query(query: SupportSQLiteQuery, cancellationSignal: android.os.CancellationSignal?): android.database.Cursor { gate(); return inner.query(query, cancellationSignal) }
}

/** The in-memory settings store, whose reads and writes fail ([failure]: by default an IOException, an unreadable settings file) while [fail] is set. */
class FailingPreferencesStore(private val fail: AtomicBoolean, private val failure: () -> Exception = { java.io.IOException("settings file unreadable") }) :
    androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
    private val inner = InMemoryPreferencesStore()
    override val data: kotlinx.coroutines.flow.Flow<androidx.datastore.preferences.core.Preferences> =
        inner.data.map { if (fail.get()) throw failure() else it }
    override suspend fun updateData(
        transform: suspend (t: androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences,
    ): androidx.datastore.preferences.core.Preferences {
        if (fail.get()) throw failure()
        return inner.updateData(transform)
    }
}

/** Records what reaches a thread's uncaught-exception handler while [block] runs (a crash in viewModelScope lands there). */
fun <T> recordingUncaught(sink: MutableList<Throwable>, block: () -> T): T {
    val t = Thread.currentThread()
    val before = t.uncaughtExceptionHandler
    t.uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, e -> synchronized(sink) { sink += e } }
    try { return block() } finally { t.uncaughtExceptionHandler = before }
}
