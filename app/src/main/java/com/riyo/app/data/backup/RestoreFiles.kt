package com.riyo.app.data.backup

import com.riyo.app.data.local.DurableFiles
import java.io.File

/**
 * Contract v2.3 #50: where a confirmed restore waits, and how it is put in place. Plain files (JVM-tested):
 *
 * `files/restore/staged/` holds the restored database (still encrypted with its own key), its key file and the salt file
 * (both already sealed by THIS phone), and the settings (sealed values already sealed by this phone). [READY] is written
 * last, so a restore interrupted while staging is never applied.
 *
 * At the next start, before the salt or the database is opened, [apply] moves this phone's current files into
 * `files/restore/before-<time>/` (kept, never deleted by Riyo; Erase Everything removes them) and the staged ones into place.
 * A journal file makes this safe to repeat after a crash. The settings are applied after the files (see FullRestore).
 */
class RestoreFiles(private val filesDir: File, private val dbFile: File, private val keyFileName: String, private val saltFileName: String,
                   /** Every database file Riyo's storage knows (main, side, conversion and set-aside files); all are kept aside. */
                   private val dbFiles: () -> List<File> = { SIDES.map { File(dbFile.path + it) } },
                   private val now: () -> Long = System::currentTimeMillis) {
    val root = File(filesDir, ROOT)
    val staged = File(root, "staged")
    val stagedDb = File(staged, "riyo.db")
    val stagedKey = File(staged, "db.key")
    val stagedSalt = File(staged, "id.salt")
    val stagedSettings = File(staged, "settings.tsv")
    /** v1.1 Moments bundle: the restored Moment photos, sealed by this phone. Always made, so a restore replaces the photos too. */
    val stagedPhotos = File(staged, "photos")
    private val photosDir get() = File(filesDir, PHOTOS_DIR)
    /** Contract v2.3 #51 (b): the restored sealed letters, sealed by this phone. Always made, so a restore replaces the letters too. */
    val stagedLetters = File(staged, "letters")
    private val lettersDir get() = File(filesDir, LETTERS_DIR)
    /** Contract v2.3 #53: the restored Moment voice notes, sealed by this phone. Always made, so a restore replaces them too. */
    val stagedVoices = File(staged, "voices")
    private val voicesDir get() = File(filesDir, VOICES_DIR)
    /** Contract v2.3 #52: the restored Riyo Year counts, sealed by this phone. Always made, so a restore replaces them too. */
    val stagedYear = File(staged, "year")
    private val yearDir get() = File(filesDir, YEAR_DIR)
    private val ready = File(staged, READY)
    private val filesMoved = File(staged, FILES_MOVED)
    private val moving = File(staged, MOVING)
    private val keyFile get() = File(filesDir, keyFileName)
    private val saltFile get() = File(filesDir, saltFileName)

    /** A new staging area (an earlier unfinished one is removed: it was never applied and holds nothing the backup file doesn't). */
    fun startStaging() {
        check(!ready.exists()) { "a restore is already waiting" }
        staged.deleteRecursively(); staged.mkdirs(); stagedPhotos.mkdirs(); stagedLetters.mkdirs(); stagedYear.mkdirs(); stagedVoices.mkdirs()
    }

    fun markReady() { DurableFiles.write(ready, byteArrayOf(1)) }

    fun abandonStaging() { if (!filesMoved.exists()) staged.deleteRecursively() }

    val waiting: Boolean get() = ready.exists()

    /** Settings still to apply after [apply] moved the files (null = none waiting). */
    val settingsWaiting: File? get() = stagedSettings.takeIf { filesMoved.exists() && it.exists() }

    /** Step 1 at start: the files. Returns true when a restore's files are in place (now or from an earlier, interrupted start). */
    fun apply(): Boolean {
        if (filesMoved.exists()) return true
        if (!ready.exists()) return false
        // The time names the kept folder; written first so a start interrupted halfway keeps using the same folder.
        val t = moving.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() ?: now().also { DurableFiles.write(moving, it.toString().toByteArray()) }
        val before = File(root, "before-$t").also { it.mkdirs() }
        // Each part is swapped only while its staged copy is still waiting, so repeating after a crash never moves a restored file aside.
        // This phone's current files are kept aside, never deleted. Side and conversion files belong to the old database.
        if (stagedDb.exists()) {
            (dbFiles() + SIDES.map { File(dbFile.path + it) }).distinct().filter { it.exists() }.forEach { move(it, File(before, it.name)) }
            dbFile.parentFile?.mkdirs()
            move(stagedDb, dbFile)
        }
        if (stagedKey.exists()) { if (keyFile.exists()) move(keyFile, File(before, keyFile.name)); move(stagedKey, keyFile) }
        if (stagedSalt.exists()) { if (saltFile.exists()) move(saltFile, File(before, saltFile.name)); move(stagedSalt, saltFile) }
        if (stagedPhotos.exists()) { if (photosDir.exists()) move(photosDir, File(before, photosDir.name)); move(stagedPhotos, photosDir) }
        if (stagedLetters.exists()) { if (lettersDir.exists()) move(lettersDir, File(before, lettersDir.name)); move(stagedLetters, lettersDir) }
        if (stagedVoices.exists()) { if (voicesDir.exists()) move(voicesDir, File(before, voicesDir.name)); move(stagedVoices, voicesDir) }
        if (stagedYear.exists()) { if (yearDir.exists()) move(yearDir, File(before, yearDir.name)); move(stagedYear, yearDir) }
        DurableFiles.write(filesMoved, byteArrayOf(1))
        return true
    }

    /** Step 2, once the settings are written: the restore is finished. */
    fun finish() { staged.deleteRecursively() }

    private fun move(from: File, to: File) {
        if (!from.exists()) return                                 // already moved by an interrupted earlier start
        if (to.exists()) throw java.io.IOException("${to.name} is already there; nothing is replaced")
        if (!from.renameTo(to)) throw java.io.IOException("can't move ${from.name}")
        DurableFiles.syncDirectory(to.parentFile)
    }

    companion object {
        const val ROOT = "restore"
        const val READY = "READY"
        const val FILES_MOVED = "FILES_MOVED"
        const val MOVING = "MOVING"
        /** The Moment photos' folder in files/ (MomentPhotos.DIR; kept here so this class stays plain JVM). */
        const val PHOTOS_DIR = "moment-photos"
        /** The sealed letters' folder in files/ (SealedLetters.DIR). */
        const val LETTERS_DIR = "letters"
        /** The Moment voice notes' folder in files/ (MomentVoices.DIR). */
        const val VOICES_DIR = "moment-voices"
        /** The Riyo Year counts' folder in files/ (YearCounts.DIR). */
        const val YEAR_DIR = "year-counts"
        private val SIDES = listOf("", "-wal", "-shm", "-journal")
    }
}
