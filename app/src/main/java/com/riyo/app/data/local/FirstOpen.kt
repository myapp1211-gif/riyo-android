package com.riyo.app.data.local

/**
 * DP-2 (D-S2): the first open of the Room database runs its migrations, so a failure there is an explicit state (the original file
 * is kept, Riyo runs on an empty in-memory database with capture off), never a wipe and never a crash loop.
 */
sealed class FirstOpen<out T> {
    data class Opened<T>(val value: T) : FirstOpen<T>()
    data class Failed(val kind: StorageFailure, val reason: String, val cause: Throwable) : FirstOpen<Nothing>()
}

/** Runs [open] once. An Exception becomes MIGRATION_FAILED; an Error (for example out of memory) is not swallowed. */
fun <T> guardedFirstOpen(open: () -> T): FirstOpen<T> =
    try {
        FirstOpen.Opened(open())
    } catch (e: Exception) {
        FirstOpen.Failed(StorageFailure.MIGRATION_FAILED, "Riyo couldn't update its saved notes. Nothing was deleted.", e)
    }
