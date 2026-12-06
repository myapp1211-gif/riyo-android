package com.riyo.app.data.repository

import com.riyo.app.data.local.DurableFiles
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Contract v2.3 #53 VOICE MOMENTS: one short sound recording per Moment, made by you in Lio. Riyo asks for the microphone only when
 * you first record, never at onboarding. The recording is AAC (ADTS) captured straight into memory (never a plaintext file) and
 * stored sealed by this phone's Keystore in `files/moment-voices/<moment uid>`. It is never analysed or transcribed, never leaves
 * the phone except inside your own full backup file, and is played back from memory.
 *
 * It goes with its Moment: Forget (and Undo brings it back), "Also delete the Moments only they were part of", Forget everything,
 * and Erase Everything. Riyo never deletes a recording on its own diagnosis (one it can't open is kept).
 */
class MomentVoices(private val dir: File, private val cipher: () -> SecretCipher = { SecretBox.cipher }) {

    sealed class Opened {
        class Ok(val audio: ByteArray) : Opened()
        object Absent : Opened()
        /** Kept as stored: the Keystore failed this time, or the recording can't be opened with this phone's key. */
        object Unreadable : Opened()
    }

    private val _present = MutableStateFlow(scan())
    /** The uids of the Moments that have a recording. */
    val present: StateFlow<Set<String>> = _present.asStateFlow()
    private val _changes = MutableStateFlow(0L)
    /** Counts every change. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private fun file(uid: String): File { require(safe(uid)) { "not a Moment uid" }; return File(dir, uid) }

    fun has(uid: String): Boolean = safe(uid) && file(uid).exists()

    /** Keeps [audio] for the Moment [uid] (replacing its recording). False when it can't be sealed: then nothing is written. */
    @Synchronized fun put(uid: String, audio: ByteArray): Boolean {
        if (!safe(uid) || audio.isEmpty() || audio.size > MAX_BYTES) return false
        val sealed = runCatching { cipher().seal(audio) }.getOrNull() ?: return false
        DurableFiles.write(file(uid), sealed)
        refresh(); return true
    }

    fun open(uid: String): Opened {
        if (!safe(uid)) return Opened.Absent
        val f = file(uid)
        val sealed = runCatching { f.readBytes() }.getOrNull() ?: return Opened.Absent
        return runCatching { Opened.Ok(cipher().open(sealed)) }.getOrDefault(Opened.Unreadable)
    }

    /** Forget: the recording goes now. Returns it as stored (sealed), for Undo to put back with [putBack]; held in memory only. */
    @Synchronized fun take(uid: String): ByteArray? {
        if (!safe(uid)) return null
        val f = file(uid)
        val sealed = runCatching { f.readBytes() }.getOrNull() ?: return null
        f.delete(); DurableFiles.syncDirectory(dir); refresh()
        return sealed
    }

    /** Undo of Forget: the recording as it was stored. */
    @Synchronized fun putBack(uid: String, sealed: ByteArray) {
        if (!safe(uid)) return
        DurableFiles.write(file(uid), sealed); refresh()
    }

    @Synchronized fun remove(uid: String) {
        if (!safe(uid)) return
        file(uid).delete(); DurableFiles.syncDirectory(dir); refresh()
    }

    /** Forget everything Lio has. */
    @Synchronized fun removeAll() { dir.deleteRecursively(); refresh() }

    /** For the full backup file. */
    fun uids(): List<String> = scan().sorted()

    /** After a restore was put in place at start, or anything else that changed the folder. */
    fun refresh() { _present.value = scan(); _changes.value++ }

    private fun scan(): Set<String> = dir.listFiles()?.filter { it.isFile && safe(it.name) }?.map { it.name }?.toSet().orEmpty()

    companion object {
        const val DIR = com.riyo.app.data.backup.RestoreFiles.VOICES_DIR
        /** The longest recording, in seconds ("short", #53). Recording stops by itself here. */
        const val MAX_SECONDS = 60
        /** A recording bigger than this is refused (nothing is written): 60 s of 64 kbit/s AAC is about 480 KB. */
        const val MAX_BYTES = 2 * 1024 * 1024
        private val UID = Regex("[A-Za-z0-9_-]{1,80}")
        fun safe(uid: String) = UID.matches(uid)

        fun of(context: android.content.Context) = MomentVoices(File(context.filesDir, DIR))
    }
}
