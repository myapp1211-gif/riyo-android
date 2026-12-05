package com.riyo.app.data.repository

import com.riyo.app.data.local.DurableFiles
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.domain.engine.RiyoYear
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Contract v2.3 #52: the content-free counts ledger for Riyo Year (see [RiyoYear] for what it holds and how it is counted).
 *
 * One file, `files/year-counts/ledger`, sealed by this phone's Keystore (never plaintext). Erase Everything deletes the folder;
 * "Delete history" removes the event counts; the full backup file carries it. Riyo never deletes it on its own diagnosis: a ledger
 * it can't open is kept as it is, nothing is written over it, and the screens say it can't be opened.
 */
class YearCounts(private val dir: File, private val cipher: () -> SecretCipher = { SecretBox.cipher }) {

    sealed class State {
        data object Empty : State()
        data class Kept(val counts: RiyoYear.Counts) : State()
        /** There is a ledger but this phone can't open it now. It is kept. */
        data object Unreadable : State()
    }

    private val file get() = File(dir, FILE)
    private val _state = MutableStateFlow<State?>(null)
    /** Null until first read. */
    val state: StateFlow<State?> = _state.asStateFlow()

    @Synchronized fun read(): State {
        val s = if (!file.exists()) State.Empty
        else runCatching { RiyoYear.decode(String(cipher().open(file.readBytes()), Charsets.UTF_8)) }.getOrNull()?.let { State.Kept(it) } ?: State.Unreadable
        _state.value = s
        return s
    }

    /** Brings the ledger up to date. Nothing is written when the kept ledger can't be opened (false then, and when sealing fails). */
    @Synchronized fun update(ended: List<RiyoYear.Ended>, unseen: List<LongRange>, now: Long, zone: ZoneId, startFloor: LocalDate?): Boolean {
        val kept = when (val s = read()) {
            State.Unreadable -> return false
            State.Empty -> RiyoYear.Counts(null, emptyList())
            is State.Kept -> s.counts
        }
        val next = RiyoYear.update(kept, ended, unseen, now, zone, startFloor)
        if (next == kept) return true
        return write(next)
    }

    /** "Delete history": the event counts go now (the unseen days stay: they are about Riyo, not you). */
    @Synchronized fun forgetEvents(): Boolean = when (val s = read()) {
        is State.Kept -> write(RiyoYear.withoutEvents(s.counts))
        State.Empty -> true
        State.Unreadable -> false
    }

    @Synchronized fun forgetAll() { dir.deleteRecursively(); _state.value = State.Empty }

    private fun write(c: RiyoYear.Counts): Boolean {
        val sealed = runCatching { cipher().seal(RiyoYear.encode(c).toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return false
        DurableFiles.write(file, sealed)
        _state.value = State.Kept(c)
        return true
    }

    /** For the full backup file: the ledger opened (the backup file is encrypted with its own password), or null when there is none or it can't be opened. */
    fun forBackup(): ByteArray? = (read() as? State.Kept)?.let { RiyoYear.encode(it.counts).toByteArray(Charsets.UTF_8) }

    companion object {
        const val DIR = com.riyo.app.data.backup.RestoreFiles.YEAR_DIR
        const val FILE = "ledger"
        fun of(context: android.content.Context) = YearCounts(File(context.filesDir, DIR))
        /** For a restore: true when [plain] is a ledger this Riyo can read. */
        fun checkFromBackup(plain: ByteArray): Boolean = runCatching { RiyoYear.decode(String(plain, Charsets.UTF_8)) }.getOrNull() != null
    }
}
