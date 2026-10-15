package com.riyo.app.domain.engine.dio.world

import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/*
 * DIO DESIGN FREEZE — lastLooked: the moment the user last LEFT the Dio landing ("changes since you last looked").
 * Kept in memory (so the value is right the instant the user comes back) plus ONE content-free DataStore value,
 * `dio_last_looked_at` (SettingsRepository, the same pattern as Home's `home_last_seen_at`), disclosed in DataInventory
 * (operational state). A NEW operational key: recorded as a conflict row in docs/prototype/conflicts/freeze.md.
 * Nothing else is stored: no list of what was seen, no per-situation marks.
 */
class DioLastLooked(
    /** The stored value (0 = never). */
    stored: Flow<Long>,
    /** Writes the stored value. */
    private val persist: suspend (Long) -> Unit,
) {
    private val memory = MutableStateFlow<Long?>(null)

    /** The in-memory value wins over the stored one (it is newer or equal); null = the user never left the landing. */
    val value: Flow<Long?> = combine(memory, stored) { m, s -> resolve(m, s) }

    /** In-memory only, for callers that need the value synchronously. */
    val inMemory: StateFlow<Long?> = memory.asStateFlow()

    /** The user left the Dio landing at [at] (call on leaving it: ON_STOP or dispose, like Home's markSeen). */
    suspend fun markLeft(at: Long) {
        memory.value = at
        persist(at)
    }

    companion object {
        fun resolve(memory: Long?, stored: Long): Long? = memory ?: stored.takeIf { it > 0L }

        @Volatile private var shared: DioLastLooked? = null

        /** The process-wide instance over the app's settings (one memory value for every Dio screen). */
        fun of(settings: SettingsRepository): DioLastLooked =
            shared ?: synchronized(this) {
                shared ?: DioLastLooked(settings.settings.map { it.dioLastLookedAt }) { settings.setDioLastLooked(it) }.also { shared = it }
            }
    }
}
