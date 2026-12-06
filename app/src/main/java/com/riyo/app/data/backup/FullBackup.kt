package com.riyo.app.data.backup

import android.content.Context
import android.net.Uri
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.backup.BackupBundle
import com.riyo.app.domain.backup.BackupCrypto
import com.riyo.app.domain.backup.BackupManifest
import com.riyo.app.domain.backup.BackupUnreadable
import com.riyo.app.domain.backup.FullBackupEntries
import com.riyo.app.domain.backup.SettingsTransfer
import com.riyo.app.domain.backup.readAllBytesCompat
import java.io.File
import java.io.FileOutputStream

/**
 * Contract v2.3 #50 FULL BACKUP FILE. The user saves one password-encrypted file holding all of Riyo's on-phone data, to a
 * place they choose with the system file picker, and can restore it on this or another phone. Riyo never stores the password,
 * never sends the file anywhere and never makes a backup on its own. Restoring replaces Riyo's data only after the user
 * confirmed, and only at the next start (this phone's previous files are kept aside, see [RestoreFiles]).
 *
 * Inside the encrypted file: the database exactly as stored (still encrypted with its own key), that key, the hash salt, and
 * every setting (values sealed by this phone are opened so the new phone can seal them again). See [FullBackupEntries].
 */
class FullBackup(
    private val context: Context,
    private val database: RiyoDatabase,
    private val settings: SettingsRepository,
    private val storage: DatabaseStorage = DatabaseStorage(context),
    private val appVersionCode: () -> Long = {
        runCatching { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)) }.getOrDefault(0L)
    },
    private val now: () -> Long = System::currentTimeMillis,
    /** v1.1 Moments bundle: the Moment photos, carried opened inside the encrypted file and sealed again by the phone that restores. */
    private val photos: com.riyo.app.data.repository.MomentPhotos? = null,
    /** Contract v2.3 #51 (b): the sealed letters, carried opened inside the encrypted file and sealed again by the phone that restores. */
    private val letters: com.riyo.app.data.repository.SealedLetters? = null,
    /** Contract v2.3 #52: the Riyo Year counts, carried opened inside the encrypted file and sealed again by the phone that restores. */
    private val year: com.riyo.app.data.repository.YearCounts? = null,
    /** Contract v2.3 #53: the Moments' voice notes, carried opened inside the encrypted file and sealed again by the phone that restores. */
    private val voices: com.riyo.app.data.repository.MomentVoices? = null,
) {
    sealed class Saved {
        /** [settingsLeftOut], [photosLeftOut]: settings and Moment photos that couldn't be opened and so aren't in the file (said, never silent). */
        data class Ok(val settingsLeftOut: Int, val photosLeftOut: Int = 0, val lettersLeftOut: Int = 0, val yearLeftOut: Boolean = false, val voicesLeftOut: Int = 0) : Saved()
        data class Failed(val why: String) : Saved()
    }

    sealed class Prepared {
        /** The restore is staged; it is applied when Riyo restarts. */
        data class Ready(val manifest: BackupManifest) : Prepared()
        data class Refused(val why: String) : Prepared()
    }

    /** Writes the backup to [uri] (from the system file picker). Runs on the caller's background thread. */
    suspend fun save(uri: Uri, password: CharArray): Saved {
        val pass = storage.passphraseForBackup() ?: return Saved.Failed("Riyo's storage key isn't available right now")
        val salt = IdHash.saltForBackup() ?: return Saved.Failed("Riyo's storage key isn't available right now")
        val exported = SettingsTransfer.export(settings.storedForBackup()) { SecretBox.open(it) }
        val settingsText = SettingsTransfer.encode(exported.values).toByteArray(Charsets.UTF_8)
        val manifest = BackupManifest(now(), appVersionCode(), RIYO_DB_VERSION, exported.leftOut)
        val dbFile = context.getDatabasePath(RiyoDatabase.NAME)
        var photosLeftOut = 0
        var lettersLeftOut = 0
        var yearLeftOut = false
        var voicesLeftOut = 0
        return try {
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: return Saved.Failed("Couldn't open that place to save")
            BackupCrypto.encrypt(out, password).use { sealed ->
                BackupBundle.Writer(sealed).use { w ->
                    w.entry(BackupBundle.MANIFEST, manifest.encode().toByteArray(Charsets.UTF_8))
                    w.entry(FullBackupEntries.DATABASE_KEY, pass.toByteArray(Charsets.US_ASCII))
                    w.entry(FullBackupEntries.ID_SALT, java.util.Base64.getEncoder().encode(salt))
                    w.entry(FullBackupEntries.SETTINGS, settingsText)
                    photos?.uids()?.forEach { uid ->
                        when (val p = photos.open(uid)) {
                            is com.riyo.app.data.repository.MomentPhotos.Opened.Ok -> w.entry(FullBackupEntries.PHOTO_PREFIX + uid, p.jpeg)
                            else -> photosLeftOut++
                        }
                    }
                    voices?.uids()?.forEach { uid ->
                        when (val v = voices.open(uid)) {
                            is com.riyo.app.data.repository.MomentVoices.Opened.Ok -> w.entry(FullBackupEntries.VOICE_PREFIX + uid, v.audio)
                            else -> voicesLeftOut++
                        }
                    }
                    letters?.let { ls ->
                        val r = ls.read()
                        lettersLeftOut = r.unreadable
                        r.letters.forEach { l -> w.entry(FullBackupEntries.LETTER_PREFIX + l.uid, com.riyo.app.data.repository.SealedLetters.encode(l).toByteArray(Charsets.UTF_8)) }
                    }
                    year?.let { y ->
                        val bytes = y.forBackup()
                        if (bytes != null) w.entry(FullBackupEntries.YEAR, bytes)
                        else yearLeftOut = y.state.value == com.riyo.app.data.repository.YearCounts.State.Unreadable
                    }
                    // Everything written so far is moved into the database file, then writes wait while it is copied, so the copy is whole.
                    val db = database.openHelper.writableDatabase
                    db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                    database.runInTransaction(Runnable {
                        w.entry(FullBackupEntries.DATABASE, dbFile.length()) { o -> dbFile.inputStream().use { it.copyTo(o) } }
                    })
                }
            }
            Saved.Ok(exported.leftOut, photosLeftOut, lettersLeftOut, yearLeftOut, voicesLeftOut)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Full backup not saved: ${e.javaClass.simpleName}")
            Saved.Failed("Couldn't save the backup")
        }
    }

    /**
     * Reads the backup at [uri] with [password], checks every part, and stages it for the next start. Nothing of this phone's
     * data is changed here. Call only after the user confirmed that the backup replaces everything in Riyo on this phone.
     */
    suspend fun prepareRestore(uri: Uri, password: CharArray): Prepared {
        val files = restoreFiles(context)
        if (files.waiting) return Prepared.Refused("A restore is already waiting. Restart Riyo to finish it.")
        files.startStaging()
        try {
            var manifest: BackupManifest? = null
            var pass: String? = null
            var salt: ByteArray? = null
            var settingsText: String? = null
            var dbSeen = false
            val input = context.contentResolver.openInputStream(uri) ?: return refuse(files, "Couldn't open that file")
            BackupCrypto.decrypt(input, password).use { plain ->
                BackupBundle.read(plain) { name, _, data ->
                    if (manifest == null && name != BackupBundle.MANIFEST) throw BackupUnreadable("not a Riyo full backup")
                    when (name) {
                        BackupBundle.MANIFEST -> manifest = BackupManifest.decode(data.readAllBytesCompat().toString(Charsets.UTF_8))
                            ?: throw BackupUnreadable("not a Riyo full backup")
                        FullBackupEntries.DATABASE_KEY -> pass = data.readAllBytesCompat().toString(Charsets.US_ASCII)
                        FullBackupEntries.ID_SALT -> salt = runCatching { java.util.Base64.getDecoder().decode(data.readAllBytesCompat()) }.getOrNull()
                        FullBackupEntries.SETTINGS -> settingsText = data.readAllBytesCompat().toString(Charsets.UTF_8)
                        // #52: the Riyo Year counts, sealed by THIS phone before it is staged (never plaintext).
                        FullBackupEntries.YEAR -> {
                            val bytes = data.readAllBytesCompat()
                            if (!com.riyo.app.data.repository.YearCounts.checkFromBackup(bytes)) throw BackupUnreadable("damaged file")
                            val sealed = runCatching { SecretBox.cipher.seal(bytes) }.getOrNull() ?: throw PhotoNotSealed()
                            com.riyo.app.data.local.DurableFiles.write(java.io.File(files.stagedYear, com.riyo.app.data.repository.YearCounts.FILE), sealed)
                        }
                        FullBackupEntries.DATABASE -> { FileOutputStream(files.stagedDb).use { o -> data.copyTo(o); o.fd.sync() }; dbSeen = true }
                        else -> {
                            // v1.1: a Moment photo, #51 (b): a sealed letter, and #53: a voice note, each sealed by THIS phone before it is staged (never plaintext).
                            val photo = FullBackupEntries.photoUid(name)
                            val letter = FullBackupEntries.letterUid(name)
                            val voice = FullBackupEntries.voiceUid(name)
                            val bytes = if (photo != null || letter != null || voice != null) data.readAllBytesCompat() else throw BackupUnreadable("from a newer Riyo")
                            if (voice != null && (bytes.isEmpty() || bytes.size > com.riyo.app.data.repository.MomentVoices.MAX_BYTES)) throw BackupUnreadable("damaged file")
                            if (letter != null && com.riyo.app.data.repository.SealedLetters.decode(String(bytes, Charsets.UTF_8))?.uid != letter)
                                throw BackupUnreadable("damaged file")
                            val sealed = runCatching { SecretBox.cipher.seal(bytes) }.getOrNull() ?: throw PhotoNotSealed()
                            val (into, uid) = when { photo != null -> files.stagedPhotos to photo; letter != null -> files.stagedLetters to letter; else -> files.stagedVoices to voice!! }
                            com.riyo.app.data.local.DurableFiles.write(java.io.File(into, uid), sealed)
                        }
                    }
                }
            }
            val m = manifest ?: return refuse(files, "That isn't a Riyo full backup")
            if (m.formatVersion > FullBackupEntries.FORMAT_VERSION || m.databaseVersion > RIYO_DB_VERSION)
                return refuse(files, "This backup was made by a newer version of Riyo. Update Riyo, then restore it.")
            val p = pass; val s = salt; val st = settingsText?.let { SettingsTransfer.decode(it) }
            if (p == null || s == null || s.size != 32 || st == null || !dbSeen) return refuse(files, "This backup is incomplete")
            // The restored database must open with its own key, and be a version this Riyo understands.
            val found = runCatching { storage.versionOf(files.stagedDb, p) }.getOrElse { return refuse(files, "This backup's data can't be opened") }
            if (found > RIYO_DB_VERSION) return refuse(files, "This backup was made by a newer version of Riyo. Update Riyo, then restore it.")
            // Sealed again by THIS phone; nothing sealed is written in plaintext (a value that can't be sealed stops the restore).
            com.riyo.app.data.local.DurableFiles.write(files.stagedKey, storage.sealForRestore(p))
            com.riyo.app.data.local.DurableFiles.write(files.stagedSalt, (IdHash.sealedForRestore(s) ?: return refuse(files, KEY_UNAVAILABLE)).toByteArray(Charsets.UTF_8))
            val stored = try { SettingsTransfer.toStored(st) { SecretBox.seal(it) } } catch (e: SettingsTransfer.SealFailed) { return refuse(files, KEY_UNAVAILABLE) }
            val resealed = SettingsTransfer.export(stored) { it }      // already sealed: kept as stored, marked sealed
            com.riyo.app.data.local.DurableFiles.write(files.stagedSettings, SettingsTransfer.encode(resealed.values).toByteArray(Charsets.UTF_8))
            files.markReady()
            return Prepared.Ready(m)
        } catch (e: PhotoNotSealed) {
            return refuse(files, KEY_UNAVAILABLE)
        } catch (e: BackupUnreadable) {
            return refuse(files, if (e.why.startsWith("wrong password")) "Wrong password, or this isn't the backup that password was set for"
                else if (e.why == "from a newer Riyo" || e.why == "a newer backup format") "This backup was made by a newer version of Riyo. Update Riyo, then restore it."
                else "This file can't be read. It may be damaged, or not a Riyo backup.")
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Restore not staged: ${e.javaClass.simpleName}")
            return refuse(files, "Couldn't read that file")
        }
    }

    private class PhotoNotSealed : Exception()

    private fun refuse(files: RestoreFiles, why: String): Prepared { files.abandonStaging(); return Prepared.Refused(why) }

    companion object {
        private const val TAG = "RiyoBackup"
        private const val KEY_UNAVAILABLE = "Riyo's storage key isn't available right now. Nothing was changed."

        fun restoreFiles(context: Context) = RestoreFiles(context.filesDir, context.getDatabasePath(RiyoDatabase.NAME), DatabaseStorage.KEY_FILE,
            IdHash.SALT_FILE, dbFiles = { DatabaseStorage(context).files() })

        /** At start, before the salt and the database open: puts a staged restore's files in place. Never throws. */
        fun applyFilesAtStart(context: Context): Boolean = runCatching { restoreFiles(context).apply() }
            .onFailure { android.util.Log.w(TAG, "Restore not applied yet: ${it.javaClass.simpleName}; every file was kept") }.getOrDefault(false)

        /** At start, once settings can be written: applies a restore's settings, then finishes it. Never throws. */
        suspend fun applySettingsAtStart(context: Context, settings: SettingsRepository) {
            val files = restoreFiles(context)
            val f = files.settingsWaiting ?: return
            val values = SettingsTransfer.decode(f.readText()) ?: return
            val stored = SettingsTransfer.toStored(values) { it }
            if (settings.replaceAllFromBackup(stored) != null) files.finish()
        }
    }
}
