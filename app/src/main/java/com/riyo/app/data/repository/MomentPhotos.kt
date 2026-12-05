package com.riyo.app.data.repository

import com.riyo.app.data.local.DurableFiles
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * v1.1 Moments bundle: one photo per Moment, chosen by you with the system photo picker (Riyo asks for no photo permission and
 * never reads your gallery). The photo is re-drawn before it is kept (at most [MAX_SIDE] px, JPEG, so the camera's EXIF, place
 * included, is not kept) and stored sealed by this phone's Keystore in `files/moment-photos/<moment uid>`, never in plaintext.
 *
 * It goes with its Moment: Forget (and Undo brings it back), "Also delete the Moments only they were part of", Forget everything,
 * and Erase Everything. It is in the full backup file. Riyo never looks inside a photo: it is memory, never evidence, never on
 * Home or a glance surface, never on a postcard. Riyo never deletes a photo on its own diagnosis (one it can't open is kept).
 */
class MomentPhotos(private val dir: File, private val cipher: () -> SecretCipher = { SecretBox.cipher }) {

    sealed class Opened {
        class Ok(val jpeg: ByteArray) : Opened()
        object Absent : Opened()
        /** Kept as stored: the Keystore failed this time, or the photo can't be opened with this phone's key. */
        object Unreadable : Opened()
    }

    private val _present = MutableStateFlow(scan())
    /** The uids of the Moments that have a photo (changes on every write, so a screen can redraw). */
    val present: StateFlow<Set<String>> = _present.asStateFlow()
    private val _changes = MutableStateFlow(0L)
    /** Counts every change, so a photo replaced by another is redrawn. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private fun file(uid: String): File { require(safe(uid)) { "not a Moment uid" }; return File(dir, uid) }

    fun has(uid: String): Boolean = safe(uid) && file(uid).exists()

    /** Keeps [jpeg] for the Moment [uid] (replacing its photo). False when it can't be sealed: then nothing is written. */
    @Synchronized fun put(uid: String, jpeg: ByteArray): Boolean {
        if (!safe(uid) || jpeg.isEmpty() || jpeg.size > MAX_BYTES) return false
        val sealed = runCatching { cipher().seal(jpeg) }.getOrNull() ?: return false
        DurableFiles.write(file(uid), sealed)
        refresh(); return true
    }

    fun open(uid: String): Opened {
        if (!safe(uid)) return Opened.Absent
        val f = file(uid)
        val sealed = runCatching { f.readBytes() }.getOrNull() ?: return Opened.Absent
        return runCatching { Opened.Ok(cipher().open(sealed)) }.getOrDefault(Opened.Unreadable)
    }

    /** Forget: the photo goes now. Returns it as stored (sealed), for Undo to put back with [putBack]; held in memory only. */
    @Synchronized fun take(uid: String): ByteArray? {
        if (!safe(uid)) return null
        val f = file(uid)
        val sealed = runCatching { f.readBytes() }.getOrNull() ?: return null
        f.delete(); DurableFiles.syncDirectory(dir); refresh()
        return sealed
    }

    /** Undo of Forget: the photo as it was stored. */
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
        const val DIR = com.riyo.app.data.backup.RestoreFiles.PHOTOS_DIR
        /** The longest side kept, in pixels. */
        const val MAX_SIDE = 1600
        /** A photo bigger than this after re-drawing is refused (nothing is written). */
        const val MAX_BYTES = 4 * 1024 * 1024
        private val UID = Regex("[A-Za-z0-9_-]{1,80}")
        fun safe(uid: String) = UID.matches(uid)

        fun of(context: android.content.Context) = MomentPhotos(File(context.filesDir, DIR))
    }
}
