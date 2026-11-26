package com.riyo.app.data.local

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T1 (STORAGE_ERROR_HANDLING_CHECK_2026-11-25 section 4.4; owner's answers S1-S6, 26 Nov 2026): the storage-read state and how a
 * failure is classed. Robolectric, because the SQLite exception classes are Android classes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageReadsTest {
    private fun failing(e: Throwable) = flow<Int> { throw e }
    private fun guarded(r: StorageReads, e: Throwable) = runBlocking { failing(e).catch { x -> if (!r.record("T.flow", x)) throw x }.toList() }

    @Test fun aSqliteReadFailureIsTheExplicitState_andNoStandInIsEmitted() {
        val r = StorageReads { 42L }
        assertEquals("the flow stops: nothing is emitted in its place", emptyList<Int>(), guarded(r, SQLiteDiskIOException("disk I/O error")))
        assertEquals(StorageReadProblem(StorageReadFailure.UNREADABLE, "T.flow", 42L), r.problem.value)
    }

    @Test fun noSpaceAndDamagedNeedEvidence() {
        assertEquals(StorageReadFailure.NO_SPACE, StorageReads.kindOf(SQLiteFullException("database or disk is full")))
        assertEquals(StorageReadFailure.DAMAGED, StorageReads.kindOf(SQLiteDatabaseCorruptException("malformed")))
        assertEquals(StorageReadFailure.UNREADABLE, StorageReads.kindOf(SQLiteException("other")))
        assertEquals(StorageReadFailure.UNREADABLE, StorageReads.kindOf(java.io.IOException("settings")))                       // DataStore
        assertEquals(StorageReadFailure.UNREADABLE, StorageReads.kindOf(androidx.datastore.core.CorruptionException("bad")))
        assertEquals("no space only with SQLite's own words", StorageReadFailure.NO_SPACE, StorageReads.kindOf(SQLiteDiskIOException("write failed: ENOSPC")))
        assertEquals("a wrapped cause is read", StorageReadFailure.DAMAGED, StorageReads.kindOf(RuntimeException("room", SQLiteDatabaseCorruptException("x"))))
    }

    @Test fun aClosedConnectionPool_isAStorageFailure() {
        // The real class and the code that throws it: SQLite's own connection pool, closed under a query (as Erase does).
        val e = IllegalStateException("Cannot perform this operation because the connection pool has been closed.")
        e.stackTrace = arrayOf(StackTraceElement("android.database.sqlite.SQLiteConnectionPool", "throwIfClosedLocked", "SQLiteConnectionPool.java", 1))
        assertEquals(StorageReadFailure.UNREADABLE, StorageReads.kindOf(e))
        val z = IllegalStateException("closed")
        z.stackTrace = arrayOf(StackTraceElement("net.zetetic.database.sqlcipher.SQLiteConnectionPool", "throwIfClosedLocked", "x", 1))
        assertEquals("SQLCipher's own pool too", StorageReadFailure.UNREADABLE, StorageReads.kindOf(z))
    }

    @Test fun aBugIsNotAStorageFailure_andIsRethrownUnchanged() {
        val r = StorageReads()
        assertThrows(NullPointerException::class.java) { guarded(r, NullPointerException()) }
        val room = IllegalStateException("Cannot access database on the main thread since it may potentially lock the UI for a long period of time.")
        room.stackTrace = arrayOf(StackTraceElement("androidx.room.RoomDatabase", "assertNotMainThread", "RoomDatabase.kt", 1))
        assertThrows("Room's own main-thread check is a bug, not storage", IllegalStateException::class.java) { guarded(r, room) }
        assertThrows(IllegalArgumentException::class.java) { guarded(r, IllegalArgumentException("bug")) }
        assertNull("nothing recorded for a bug", r.problem.value)
    }

    @Test fun cancellationAndErrorsPassThrough() {
        assertNull(StorageReads.kindOf(kotlinx.coroutines.CancellationException()))
        val r = StorageReads()
        assertThrows(OutOfMemoryError::class.java) { r.read("T", { 0 }) { throw OutOfMemoryError() } }
        assertThrows(kotlinx.coroutines.CancellationException::class.java) { r.read("T", { 0 }) { throw kotlinx.coroutines.CancellationException() } }
        assertFalse("S4: an Error is never swallowed", r.recordAny("T", OutOfMemoryError()))
        assertFalse("S4: cancellation is not a fault", r.recordAny("T", kotlinx.coroutines.CancellationException()))
        assertNull(r.problem.value)
    }

    @Test fun aOneShotRead_recordsAStorageFailure_andReturnsWhatTheCallerChose_othersRethrow() {
        val r = StorageReads { 7L }
        assertEquals(-1, r.read("Vm.load", { -1 }) { throw SQLiteDiskIOException("io") })
        assertEquals("Vm.load", r.problem.value?.where)
        assertEquals(5, r.read("Vm.other", { -1 }) { 5 })
        assertThrows(IllegalArgumentException::class.java) { r.read("Vm.bug", { -1 }) { throw IllegalArgumentException() } }
    }

    @Test fun s4_anyExceptionIsTheExplicitState_storageKeepsItsKind() {
        val r = StorageReads { 3L }
        assertTrue(r.recordAny("HomeViewModel.holdBack", IllegalArgumentException("a bug in a read")))
        assertEquals(StorageReadProblem(StorageReadFailure.UNREADABLE, "HomeViewModel.holdBack", 3L), r.problem.value)
        val s = StorageReads()
        assertTrue(s.recordAny("HomeViewModel.inRiyo", SQLiteFullException()))
        assertEquals(StorageReadFailure.NO_SPACE, s.problem.value?.kind)
    }

    @Test fun theFirstFailureWins() {
        val r = StorageReads { 1L }
        r.record("A", SQLiteFullException()); r.record("B", SQLiteDiskIOException())
        assertEquals("A", r.problem.value?.where)
        assertEquals(StorageReadFailure.NO_SPACE, r.problem.value?.kind)
    }
}
