package com.riyo.app.data.local

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why a read from Riyo's storage failed after it opened. Each names only what the evidence shows (as SD-7). */
enum class StorageReadFailure { NO_SPACE, DAMAGED, UNREADABLE }

/** The first read failure in this process: its kind, which screen flow asked (a name, never data), and when. */
data class StorageReadProblem(val kind: StorageReadFailure, val where: String, val at: Long)

/**
 * Contract v4 Decision 7, after the open (STORAGE_ERROR_HANDLING_CHECK_2026-11-25 section 4, owner's answers S1-S6, 26 Nov 2026):
 * a screen's read can still fail (no space, a damaged page, the database closed under it, the settings file unreadable). That is
 * one explicit state: never a crash, never an empty, zero or calm stand-in, never a plaintext fallback, and nothing is deleted.
 * The first failure wins; Try again restarts Riyo through the one open path. Held per container, so each process starts clean.
 */
class StorageReads(private val clock: () -> Long = System::currentTimeMillis) {
    private val _problem = MutableStateFlow<StorageReadProblem?>(null)
    val problem: StateFlow<StorageReadProblem?> = _problem.asStateFlow()

    /** Records [e] if it is a storage failure (true). False = not a storage failure: the caller rethrows it. */
    fun record(where: String, e: Throwable): Boolean {
        val kind = kindOf(e) ?: return false
        mark(kind, where, e)
        return true
    }

    /**
     * S4 (owner, 26 Nov 2026): for the few flows whose stand-in would read as calm or zero (Home's hold-back, the Riyo glyph's
     * count, the suggestion count), ANY fault but cancellation becomes this explicit state, not only a storage failure. An
     * [Error] (out of memory, for example) is never swallowed: false, so the caller rethrows it.
     */
    fun recordAny(where: String, e: Throwable): Boolean {
        if (e is CancellationException || e !is Exception) return false
        mark(kindOf(e) ?: StorageReadFailure.UNREADABLE, where, e)
        return true
    }

    private fun mark(kind: StorageReadFailure, where: String, e: Throwable) {
        // Content-free: the flow's name, the kind and the exception's class only (a message is never logged).
        runCatching { android.util.Log.w(TAG, "A storage read failed at $where (${kind.name}, ${e.javaClass.simpleName}); nothing was deleted") }
        _problem.compareAndSet(null, StorageReadProblem(kind, where, clock()))
    }

    /** A one-shot screen read. A storage failure is recorded and [onStorageFailure] decides what the caller does; others rethrow. */
    inline fun <T> read(where: String, onStorageFailure: () -> T, block: () -> T): T =
        try { block() } catch (e: Exception) {
            if (e is CancellationException || !record(where, e)) throw e
            onStorageFailure()
        }

    companion object {
        private const val TAG = "RiyoStorage"
        private val STORAGE_CODE = listOf("android.database.sqlite.", "net.zetetic.database.")

        /** Storage or not, by class and the code that threw. Only SQLite's own no-space words are read (as DatabaseStorage.isNoSpace). */
        fun kindOf(e: Throwable): StorageReadFailure? {
            if (e is CancellationException) return null
            val chain = generateSequence(e) { it.cause }.take(8).toList()
            fun named(n: String) = chain.any { it.javaClass.simpleName == n }
            val storage = chain.any { t ->
                t is android.database.SQLException || t is java.io.IOException ||
                    STORAGE_CODE.any { p -> t.javaClass.name.startsWith(p) } ||
                    (t is IllegalStateException && t.stackTrace.firstOrNull()?.className?.let { c -> STORAGE_CODE.any { c.startsWith(it) } } == true)
            }
            if (!storage) return null
            return when {
                named("SQLiteFullException") || chain.any { it.message?.contains("ENOSPC") == true || it.message?.contains("No space left", ignoreCase = true) == true } -> StorageReadFailure.NO_SPACE
                named("SQLiteDatabaseCorruptException") -> StorageReadFailure.DAMAGED
                else -> StorageReadFailure.UNREADABLE
            }
        }
    }
}
