package com.riyo.app

import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SecretBox
import kotlinx.coroutines.sync.withLock

/**
 * Robolectric has no Android Keystore and cannot load SQLCipher's native library, so tests run with an in-memory cipher,
 * a fixed hash salt and an in-memory test database. This class exists only in test sources: the app itself has no
 * plaintext path (Contract v4, Decision 7).
 */
open class TestRiyoApplication : RiyoApplication() {
    override fun onCreate() {
        SecretBox.cipher = MemoryCipher()
        super.onCreate()
    }

    override fun openStorage(): StorageOpen {
        IdHash.install(ByteArray(32) { 3 })
        // In memory: the app never holds riyo.db open, so storage tests can create and delete it freely.
        // Its background queries run on TestDbIo, so a test can wait for them before Robolectric resets SQLite.
        return StorageOpen(androidx.room.Room.inMemoryDatabaseBuilder(this, RiyoDatabase::class.java)
            .setQueryExecutor(TestDbIo.executor).build(), null)
    }

    /** Settings in memory, fresh for every test's application (see [InMemoryPreferencesStore] for why not the DataStore file). */
    override fun openSettingsStore() = InMemoryPreferencesStore()
}

/**
 * The test application database's background work, counted. A query still running when Robolectric resets SQLite fails
 * with "Illegal connection pointer", and kotlinx-coroutines-test then blames the next test (CentreScreensTest, 25 Nov 2026).
 * [awaitIdle] waits for work already started; it never cancels or drops any.
 */
object TestDbIo {
    private val running = java.util.concurrent.atomic.AtomicInteger()
    // Room's own default pool, the one used before, only counted (reflection: it is not on the test compile classpath). A new pool of
    // its own was tried first and made other Compose tests fail the same way (ChannelGuideTest, DioLookUiTest, HomeTabWithDialTest).
    private val roomDefault = Class.forName("androidx.arch.core.executor.ArchTaskExecutor").getMethod("getIOThreadExecutor").invoke(null) as java.util.concurrent.Executor
    val executor = java.util.concurrent.Executor { r ->
        running.incrementAndGet()
        roomDefault.execute { try { r.run() } finally { running.decrementAndGet() } }
    }
    fun awaitIdle(timeoutMs: Long = 10_000) {
        val end = System.currentTimeMillis() + timeoutMs
        while (running.get() > 0 && System.currentTimeMillis() < end) Thread.sleep(5)
    }
}

/** Outer rule: after the inner (Compose) rule has closed the activity and cancelled its view models, wait for their reads. */
class AwaitTestDbIdle : org.junit.rules.ExternalResource() {
    override fun after() = TestDbIo.awaitIdle()
}

/**
 * Kept for SetupReconcileTest's explicit @Config; since the default test application is in memory too it is now the same thing.
 * Why in memory: the app keeps settings in one DataStore file whose
 * atomic rename onto the settings file can fail on Windows (AccessDeniedException while a scanner or indexer has the file open); the
 * repository then drops that write by design, and a test that depends on the write fails at random (SetupReconcileTest). Use this
 * application (`@Config(application = InMemorySettingsTestApplication::class)`) for tests whose outcome depends on settings writes.
 */
class InMemorySettingsTestApplication : TestRiyoApplication() {
    override fun openSettingsStore() = InMemoryPreferencesStore()
}

/** A DataStore<Preferences> that never touches the disk: the same atomic read-modify-write, one writer at a time. */
class InMemoryPreferencesStore : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
    private val state = kotlinx.coroutines.flow.MutableStateFlow(androidx.datastore.preferences.core.emptyPreferences())
    private val writer = kotlinx.coroutines.sync.Mutex()
    override val data: kotlinx.coroutines.flow.Flow<androidx.datastore.preferences.core.Preferences> = state
    override suspend fun updateData(
        transform: suspend (t: androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences,
    ): androidx.datastore.preferences.core.Preferences = writer.withLock {
        transform(state.value).also { state.value = it }
    }
}
