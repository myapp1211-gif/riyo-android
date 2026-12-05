package com.riyo.app.data.local

import android.content.Context
import android.util.Log
import java.io.File
import java.security.SecureRandom

/**
 * Why storage can't be used right now (Contract v4 Decision 7). Each says what is true about the user's data; none of
 * them ever opens anything unencrypted.
 */
enum class StorageFailure {
    /** A plaintext database from an older version is waiting to be encrypted, but the key can't be reached right now. */
    CONVERSION_PENDING,
    /** Encrypting the plaintext database failed; it is untouched. */
    CONVERSION_FAILED,
    /** A conversion was interrupted and its state is ambiguous; every file was kept. */
    CONVERSION_INTERRUPTED,
    /** The encrypted database can't be opened right now (key temporarily unavailable, or the file can't be read). Nothing was deleted. */
    ENCRYPTED_UNAVAILABLE,
    /**
     * SD-6 (2026-10-04): the key is permanently lost and only encrypted data exists. Riyo stops and asks; nothing is
     * deleted until the user chooses Start fresh ([DatabaseStorage.discardAndStartFresh]).
     */
    KEY_LOST,
    /** Not enough free space to encrypt; the plaintext database is untouched. */
    INSUFFICIENT_STORAGE,
    /**
     * DP-2 (D-S2): the stored database was written by a NEWER Riyo than this build understands. Riyo opens no database and
     * deletes nothing; the user installs the newer build, tries again, or explicitly erases and starts fresh.
     */
    NEWER_DATA,
    /** DP-2 (D-S2): upgrading the stored database failed. The original file is kept; Riyo runs on an empty in-memory database with capture off. */
    MIGRATION_FAILED,
}

/**
 * Contract v4, Decision 7: the database is encrypted at rest, always (SQLCipher). Its random passphrase is kept sealed
 * by a key in the Android Keystore that never leaves the phone. There is no plaintext mode and no silent downgrade.
 *
 * KEY STATES, kept distinct:
 *   OK            the sealed passphrase opens
 *   MISSING       no key file (first run, or after erase)
 *   UNAVAILABLE   the Keystore or the file can't be used right now (locked, busy, I/O, any Keystore error that isn't DEFINITE
 *                 per [KeyFailures], UnrecoverableKeyException included): never treated as loss
 *   LOST          definitive: the sealed passphrase can't ever be opened (bad tag, truncated, key permanently invalid, or the
 *                 Keystore key gone or damaged per [KeyFailures])
 *
 * Key loss destroys only data that depended on that key. A plaintext database (never encrypted, or the original kept
 * during a conversion) is never deleted because of a key: a new key is made and the conversion runs again. Only when
 * nothing but encrypted data exists is that data unrecoverable; then Riyo starts clean and says so.
 *
 * CONVERSION of a plaintext database is crash-safe. The original is never opened: its files (with the WAL) are copied to
 * `<db>.source`; the encrypted copy is written from that snapshot to `<db>.convert` and checked (opened on its own, page
 * and integrity checks, user_version, AUTOINCREMENT counters and every table's row count equal to the snapshot) before
 * anything moves. Only then is the original set aside with its WAL as `<db>.previous`, and the checked copy moved into
 * place. Before the plaintext is deleted, the passphrase is read back from disk through the normal unseal path and that
 * key must open and verify the encrypted database in place. An interruption at any step is finished or undone on the
 * next start; anything ambiguous stops Riyo with every file kept.
 *
 * [name] and [keyFileName] exist so the on-device conversion test works on its own files, never the app's.
 */
class DatabaseStorage(
    private val context: Context,
    private val cipher: SecretCipher = KeystoreCipher(ALIAS),
    private val converter: DatabaseConverter = SqlCipherConverter,
    private val name: String = RiyoDatabase.NAME,
    private val keyFileName: String = KEY_FILE,
    /** Free bytes where the database lives (injectable for the insufficient-space test). */
    private val freeSpace: (File) -> Long = { it.usableSpace },
    /** Deletes one file (injectable so a test can make a delete fail). */
    private val deleteFile: (File) -> Boolean = { it.delete() },
    /**
     * WAL-KEEP F-6 (phase 0 plan R7 §4.7): renames one file (injectable so a test can make a rename fail, or record it). Every
     * rename of a database file goes through here; the default is the only production behaviour.
     */
    private val renameFile: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
    /** WAL-KEEP F-6: the clock that names a set-aside file `<name>.kept-<epochMs>` (injectable so a test can force a name collision). */
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val dbFile: File get() = context.getDatabasePath(name)
    private val keyFile: File get() = File(context.filesDir, keyFileName)
    private val tmp: File get() = File(dbFile.path + CONVERT)
    private val previous: File get() = File(dbFile.path + PREVIOUS)
    private val snapshot: File get() = File(dbFile.path + SOURCE)

    sealed class Opened {
        class Ready(val passphrase: ByteArray) : Opened()
        /** [shortfallBytes]: for INSUFFICIENT_STORAGE, how much more free space the migration needs (SD-7 "about N MB"). */
        class Failed(val kind: StorageFailure, val reason: String, val shortfallBytes: Long? = null) : Opened()
    }

    /**
     * SD-1 (2026-10-04): when Riyo first failed to finish encrypting data that is still unencrypted on the phone, or null.
     * Content-free, outside the database, survives restarts; cleared once encryption succeeds or the data is discarded.
     * After 7 days the error screen offers the explicit choice; the clock itself never deletes or changes anything.
     */
    val stuckSince: Long? get() = prefs.getLong(STUCK_SINCE, 0L).takeIf { it > 0L }

    /**
     * SD-1 / SD-6: the user's explicit "Erase and start fresh" or "Start fresh". Deletes every database file (and the
     * key, so a new one is made), nothing else. Only ever called after the user confirmed; Riyo never calls it itself.
     * X2 b: [afterKeyLoss] = the user chose Start fresh on the KEY_LOST screen (SD-6); recorded so Riyo can say once what went.
     */
    @android.annotation.SuppressLint("ApplySharedPref")                  // synchronous on purpose: Riyo restarts right after
    fun discardAndStartFresh(afterKeyLoss: Boolean = false) {
        files().forEach { deleteFile(it) }                                   // WAL-KEEP F-6 / F-8: through the seam; kept files included
        deleteFile(keyFile)
        DurableFiles.discardLeftover(keyFile)
        val e = prefs.edit().remove(STUCK_SINCE)
        if (afterKeyLoss) e.putLong(KEY_LOST, System.currentTimeMillis())          // X2 b: the time only, content-free
        e.commit()
    }

    /** X2 b: when the user chose Start fresh because the key was lost (SD-6), or 0; cleared once they have seen the notice. */
    val dataLostAt: Long get() = prefs.getLong(KEY_LOST, 0L)
    fun acknowledgeLoss() { prefs.edit().remove(KEY_LOST).commit() }

    /**
     * Y5 a (Contract v4 §23 item 8): when the ID salt was last replaced, if the person hasn't been told yet; else null. Only
     * replacements recorded with a count (salt and key fix S2/F4: definite evidence, the new salt on disk) count; an older record
     * has no count and is never shown, because before that fix it was written even when the replacement then failed.
     */
    val saltReplacedUnseen: Long?
        get() = prefs.getInt(SALT_COUNT, 0).takeIf { it > prefs.getInt(SALT_SEEN, 0) }?.let { prefs.getLong(IdHash.SALT_RESET, 0L) }?.takeIf { it > 0L }
    /** Y5 a: the person has seen the notice for every replacement recorded so far (a count only). */
    @android.annotation.SuppressLint("ApplySharedPref")
    fun acknowledgeSaltReplaced() { prefs.edit().putInt(SALT_SEEN, prefs.getInt(SALT_COUNT, 0)).commit() }

    /** A plaintext copy of the user's data exists (the database itself, or the original kept during a conversion). */
    fun hasPlaintext(): Boolean = isPlaintextDb(dbFile) || isPlaintextDb(previous)

    /** X4: Riyo has opened the encrypted database in place at least once, so anything unencrypted beside it is older. */
    fun encryptedInUse(): Boolean = isEncryptedDb(dbFile) && prefs.getLong(IN_USE_SINCE, 0L) > 0L

    /**
     * X4b + Y4: unencrypted data still WAITING to be encrypted. A plaintext copy beside an encrypted database Riyo has already used is
     * an older leftover: it never makes Riyo say "not encrypted yet" and never starts the SD-1 7-day clock.
     */
    fun plaintextWaiting(): Boolean = isPlaintextDb(dbFile) || (isPlaintextDb(previous) && !encryptedInUse())

    private sealed class Key {
        class Ok(val pass: String) : Key()
        object Missing : Key()
        class Unavailable(val cause: Throwable) : Key()
        class Lost(val why: String) : Key()
    }

    /** The normal unseal path: always reads the file from disk and opens it through the Keystore. */
    private fun readKey(): Key {
        DurableFiles.discardLeftover(keyFile)
        if (!keyFile.exists()) return Key.Missing
        val bytes = try { keyFile.readBytes() } catch (t: Throwable) { return Key.Unavailable(t) }
        if (bytes.size < SEALED_MIN) return Key.Lost("the sealed key file is truncated")
        return try {
            val pass = String(cipher.open(bytes), Charsets.US_ASCII)
            if (pass.length == PASS_HEX_LEN && pass.all { it in '0'..'9' || it in 'a'..'f' }) Key.Ok(pass) else Key.Lost("the sealed key is not a passphrase")
        } catch (t: Throwable) {
            // S1: only a DEFINITE failure is loss. UnrecoverableKeyException is also what Android throws for a busy or restarting
            // Keystore at key load: "unavailable right now", try again later, never destroy, never "no longer available".
            if (KeyFailures.classify(t) != KeyFailure.DEFINITE) Key.Unavailable(t)
            else Key.Lost(when (t) {
                is javax.crypto.AEADBadTagException -> "the sealed key does not open (damaged file or a different Keystore key)"
                is KeyAliasMissing -> "the Keystore key is gone"
                is android.security.keystore.KeyPermanentlyInvalidatedException -> "the Keystore key was permanently invalidated"
                else -> "the Keystore key is damaged"
            })
        }
    }

    /** Creates, persists durably, and reads back through the normal path; returns the persisted passphrase. */
    private fun createKey(): Key {
        val hex = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        try {
            if (cipher.ensureKey()) note(context, DB_KEY_MADE)                // S2: the only place riyo_db_key is ever made
            DurableFiles.write(keyFile, cipher.seal(hex.toByteArray(Charsets.US_ASCII)))
        } catch (t: Throwable) {
            return Key.Unavailable(t)
        }
        val back = readKey()
        return if (back is Key.Ok && back.pass == hex) back else Key.Unavailable(IllegalStateException("the new key did not read back"))
    }

    /**
     * Contract v2.3 #50: the database passphrase for the full backup file, only when the key opens normally (null otherwise;
     * nothing is created, changed or deleted here). It is written only inside the password-encrypted backup.
     */
    fun passphraseForBackup(): String? = (readKey() as? Key.Ok)?.pass

    /** Contract v2.3 #50: [pass] sealed by THIS phone's database key, for a restore's key file (the key is made if missing, and recorded). */
    fun sealForRestore(pass: String): ByteArray {
        require(pass.length == PASS_HEX_LEN && pass.all { it in '0'..'9' || it in 'a'..'f' })
        if (cipher.ensureKey()) note(context, DB_KEY_MADE)
        return cipher.seal(pass.toByteArray(Charsets.US_ASCII))
    }

    /** Contract v2.3 #50: can [pass] open the database file [file], and which schema version is it? Throws if not; never deletes. */
    fun versionOf(file: File, pass: String): Int { converter.probe(file, pass); return converter.userVersion(file, pass) }

    /** SD-1: unencrypted data is waiting because something else failed first (the salt's key): start the clock. */
    @android.annotation.SuppressLint("ApplySharedPref")                  // the clock must be on disk before the screen reads it
    fun noteStuck() { if (plaintextWaiting() && stuckSince == null) prefs.edit().putLong(STUCK_SINCE, System.currentTimeMillis()).commit() }   // Y4

    /**
     * Opens the storage (the one migration path: startup and the error screen's "Try again" both come here). SD-1: a
     * failure that leaves unencrypted data starts the 7-day clock if it isn't running; success stops it.
     */
    @android.annotation.SuppressLint("ApplySharedPref")                  // the clock must be on disk before the screen reads it
    fun open(): Opened = openNow().also { r ->
        when {
            r is Opened.Ready -> prefs.edit().remove(STUCK_SINCE).commit()
            r is Opened.Failed && r.kind in STUCK && plaintextWaiting() && stuckSince == null ->          // Y4
                prefs.edit().putLong(STUCK_SINCE, System.currentTimeMillis()).commit()
        }
    }

    @android.annotation.SuppressLint("ApplySharedPref")                  // X4: the in-use mark must be on disk before Riyo writes to the database
    private fun openNow(): Opened {
        val pass = when (val k = readKey()) {
            is Key.Ok -> k.pass
            is Key.Unavailable -> return unavailable(k.cause)
            is Key.Missing -> {
                // No key file but encrypted data: it can never be opened again. SD-6: if only encrypted data exists, stop
                // and ask; never delete on Riyo's own diagnosis. With an unencrypted original, put it back (nothing lost).
                if (hasEncryptedData()) {
                    // X4: once the encrypted database has been used, an unencrypted file beside it is older: never put it back over it.
                    if (!hasPlaintext() || encryptedInUse()) return lost("there is encrypted data but no key file")
                    if (!keyLost("there is encrypted data but no key file")) return interrupted()
                }
                when (val c = createKey()) { is Key.Ok -> c.pass; is Key.Unavailable -> return unavailable(c.cause); else -> return unavailable(null) }
            }
            is Key.Lost -> {
                if (hasEncryptedData() && (!hasPlaintext() || encryptedInUse())) return lost(k.why)   // SD-6 (+X4): ask, keep everything
                if (!keyLost(k.why)) return interrupted()
                when (val c = createKey()) { is Key.Ok -> c.pass; is Key.Unavailable -> return unavailable(c.cause); else -> return unavailable(null) }
            }
        }
        recoverInterruptedConversion(pass)?.let { return it }
        if (isPlaintextDb(dbFile)) encryptExisting(pass)?.let { return it }
        else if (isEncryptedDb(dbFile)) {
            // Every start: the key must open the encrypted database. If not, stop; never recreate, never delete.
            try { converter.probe(dbFile, pass) } catch (t: Throwable) {
                Log.w(TAG, "The encrypted database can't be opened with the stored key; nothing is deleted", t)
                return Opened.Failed(StorageFailure.ENCRYPTED_UNAVAILABLE, "Riyo can't open its encrypted storage right now. Nothing was deleted.")
            }
            // DP-2 (D-S2): a database written by a NEWER Riyo is refused and kept, never wiped. Room migrates forward; it is never
            // asked to go back (the destructive downgrade fallback is gone from RiyoDatabase.create).
            val found = try { converter.userVersion(dbFile, pass) } catch (t: Throwable) {
                Log.w(TAG, "The stored database version can't be read; nothing is deleted", t)
                return Opened.Failed(StorageFailure.ENCRYPTED_UNAVAILABLE, "Riyo can't open its encrypted storage right now. Nothing was deleted.")
            }
            if (found > RIYO_DB_VERSION) {
                Log.w(TAG, "The stored database is version $found; this build understands up to $RIYO_DB_VERSION. Nothing is deleted.")
                return Opened.Failed(StorageFailure.NEWER_DATA, "These notes were saved by a newer version of Riyo. Nothing was deleted.")
            }
        }
        // X4: the first time Riyo opens the encrypted database in place (once per install; content-free).
        if (isEncryptedDb(dbFile) && !encryptedInUse()) prefs.edit().putLong(IN_USE_SINCE, System.currentTimeMillis()).commit()
        return Opened.Ready(pass.toByteArray(Charsets.US_ASCII))
    }

    private fun unavailable(cause: Throwable?): Opened.Failed {
        Log.w(TAG, "The database key is unavailable right now (not lost)", cause)
        // X4b: a stale unencrypted copy beside an encrypted database already in use is not "your data hasn't been encrypted".
        return if (plaintextWaiting()) Opened.Failed(StorageFailure.CONVERSION_PENDING, "Riyo's encryption key isn't available yet, so your data hasn't been encrypted.")
        else Opened.Failed(StorageFailure.ENCRYPTED_UNAVAILABLE, "Riyo's encryption key is unavailable right now. Nothing was deleted.")
    }

    private fun interrupted() = Opened.Failed(StorageFailure.CONVERSION_INTERRUPTED, "Riyo was interrupted while encrypting your data. Every copy was kept.")

    /** SD-6: the key is gone for good and only encrypted data exists. Nothing is touched; the user decides. */
    private fun lost(why: String): Opened.Failed {
        Log.w(TAG, "Database key lost ($why); keeping everything until the user chooses")
        return Opened.Failed(StorageFailure.KEY_LOST, "Riyo's encryption key is no longer available, so the previous history can't be opened. Nothing was deleted.")
    }

    /**
     * The key can never open anything it sealed. Destroys only what depended on it: encrypted copies. Any plaintext copy
     * survives: the set-aside original is put back in place if the main file is the encrypted copy. Returns false if the
     * files can't be brought to a safe state (then nothing more is touched).
     */
    private fun keyLost(why: String): Boolean {
        Log.w(TAG, "Database key lost: $why")
        // WAL-KEEP F-3 (plan R7 §4.4): the stray rule runs first; on a refusal nothing more is touched, the key file included.
        if (!strayPlanHolds()) return false
        // WAL-KEEP F-3 (MED-4): an ENCRYPTED .previous beside a plaintext <db> is kept, never deleted; Riyo stops before :262.
        if (isPlaintextDb(dbFile) && isEncryptedDb(previous)) return false
        // WAL-KEEP F-3 (R3): an OTHER main (under 16 bytes) with no data side file is set aside, never deleted, before :262.
        if (isPlaintextDb(dbFile) && mainKind(previous) == MainKind.OTHER && !setAsideOtherMain(previous)) return false
        if (isPlaintextDb(previous) && mainKind(dbFile) == MainKind.OTHER && !setAsideOtherMain(dbFile)) return false
        if (deleteFile(keyFile)) note(context, DB_KEY_FILE_DISCARDED)         // S2: Riyo discarding its own key file is recorded
        deleteWithWal(snapshot)
        if (tmp.exists()) deleteWithWalSidesFirst(tmp)                      // only ever encrypted with the lost key (P-9, side files first)
        if (isPlaintextDb(dbFile)) return true                              // WAL-KEEP F-3 (MED-4): :265 deletes nothing
        if (isPlaintextDb(previous)) {
            // Interrupted swap: the plaintext original is the data; the encrypted copy can't be read any more.
            if (isEncryptedDb(dbFile)) deleteWithWal(dbFile)                // P-5b: only the ENCRYPTED copy (SD-6 0.36.0 note, X4 build)
            return moveWithWal(previous, dbFile)
        }
        // SD-6 (2026-10-04): Riyo never destroys data on its own diagnosis. Encrypted-only data is the caller's to stop on
        // (KEY_LOST, ask the user); here nothing that holds data is deleted.
        return !hasEncryptedData()
    }

    private fun hasEncryptedData() = isEncryptedDb(dbFile) || isEncryptedDb(tmp) || isEncryptedDb(previous)

    /**
     * Every file of the database (for erase and key loss), including a conversion's working and set-aside files. WAL-KEEP F-8
     * (plan R7 §4.7b): also every kept file (`<name>….kept-<epochMs>`) beside it, so only the user's own erase removes them.
     */
    fun files(): List<File> = listOf("", SOURCE, CONVERT, PREVIOUS).flatMap { base -> SIDE.map { File(dbFile.path + base + it) } } + keptFiles()

    /** WAL-KEEP F-8: the kept files in the database's folder; none when the folder is absent (listFiles() is null). */
    private fun keptFiles(): List<File> =
        dbFile.parentFile?.listFiles()?.filter { it.name.startsWith(dbFile.name) && it.name.contains(KEPT) }?.sortedBy { it.name }.orEmpty()

    private fun deleteWithWal(f: File) { SIDE.forEach { deleteFile(File(f.path + it)) } }

    /**
     * WAL-KEEP §4.9b (plan R7, MED-1 (c)): the same approved P-9 deletion of the working copy, in the safer order: side files
     * first, the main file last, so a kill can never leave a side file without its main. Used only where that copy can never be
     * adopted later (a database main file is present, or the key is gone).
     */
    private fun deleteWithWalSidesFirst(f: File) { SIDE.asReversed().forEach { deleteFile(File(f.path + it)) } }

    /** X4: the unencrypted original goes once the encrypted copy is verified in place. If it doesn't, that is recorded, never silent. */
    private fun retireOriginal() {
        deleteWithWal(previous)
        if (SIDE.any { File(previous.path + it).exists() }) {
            Log.w(TAG, "The unencrypted original could not be removed; Riyo tries again at the next start")
            note(context, PLAINTEXT_COPY_LEFT)                                  // name, latest time and count only
        }
    }

    /**
     * Moves a database together with its WAL, shared-memory and journal files, so it stays a consistent set. If any part
     * can't move, the parts already moved go back and the result is false. The directory is synced afterwards.
     *
     * WAL-KEEP F-1 (plan R7 §4.2): it never deletes or overwrites. If a destination name exists, nothing moves and the result
     * is false; each rename (and each rollback rename) checks its own target again first, because rename(2) replaces silently.
     * [ownNamesOnly] (F-7, :408): only the names [from] itself has are checked, so unrelated strays keep P-6's shipped behaviour.
     */
    private fun moveWithWal(from: File, to: File, ownNamesOnly: Boolean = false): Boolean {
        if (SIDE.any { s -> File(to.path + s).exists() && (!ownNamesOnly || File(from.path + s).exists()) }) return false
        val moved = ArrayList<String>()
        for (s in SIDE) {
            val src = File(from.path + s)
            if (!src.exists()) continue
            val dst = File(to.path + s)
            if (!dst.exists() && renameFile(src, dst)) moved += s
            else {
                moved.forEach { m -> val back = File(from.path + m); if (!back.exists()) renameFile(File(to.path + m), back) }
                return false
            }
        }
        DurableFiles.syncDirectory(dbFile.parentFile)
        return true
    }

    // ------------------------------------------------------------ WAL-KEEP F-2: the stray rule (plan R7 §4.3)

    private fun mainKind(f: File): MainKind = when {
        !f.exists() -> MainKind.ABSENT
        isPlaintextDb(f) -> MainKind.PLAINTEXT
        isEncryptedDb(f) -> MainKind.ENCRYPTED
        else -> MainKind.OTHER
    }

    private fun sideKinds(main: File): List<SideKind> = SIDE.drop(1).map { s ->
        val f = File(main.path + s)
        when { !f.exists() -> SideKind.ABSENT; f.length() == 0L -> SideKind.EMPTY; else -> SideKind.CONTENT }
    }

    private fun view(keptTaken: Boolean) = StrayView(mainKind(dbFile), mainKind(previous), mainKind(tmp),
        sideKinds(dbFile), sideKinds(previous), sideKinds(tmp), encryptedInUse(), keptTaken)

    private fun fileOf(slot: StraySlot): File = File(when (slot.base) {
        StrayBase.DB -> dbFile
        StrayBase.PREVIOUS -> previous
        StrayBase.CONVERT -> tmp
    }.path + SIDE[slot.side])

    private fun keptName(f: File, t: Long) = File(f.path + KEPT + t)

    /** A -wal or -journal of [main] with content (a possible committed frame); a -shm or a zero-length file is not. */
    private fun hasDataSideFile(main: File): Boolean =
        listOf(StrayPlanner.WAL, StrayPlanner.JOURNAL).any { File(main.path + SIDE[it]).length() > 0L }

    /**
     * F-2's thin wrapper: reads the view, applies [StrayPlanner.plan] through the seams, syncs the folder. False means Refuse:
     * Riyo stops with every file kept. Nothing here deletes (Master's ruling (2), CHOICE_LOG "WAL-KEEP plan R2 written").
     * One now() serves the pre-check and every set-aside of the plan (F-2.2); every target is checked again right before its rename.
     */
    private fun strayPlanHolds(): Boolean {
        var plan = StrayPlanner.plan(view(keptTaken = false))
        val t = if (plan is StrayPlan.Moves && plan.setAsides.isNotEmpty()) now() else 0L
        // A kept name already taken: the one-bit model's keptTaken (plan R7 §4.3), so the plan refuses, or A′ leaves its strays.
        if (plan is StrayPlan.Moves && plan.setAsides.any { keptName(fileOf(it), t).exists() }) plan = StrayPlanner.plan(view(keptTaken = true))
        return when (plan) {
            is StrayPlan.Refuse -> refuseStrays()
            is StrayPlan.Moves -> applyMoves(plan, t) || refuseStrays()
            is StrayPlan.None -> true
        }
    }

    private fun applyMoves(plan: StrayPlan.Moves, t: Long): Boolean {
        for (s in plan.setAsides) if (!setAside(fileOf(s), t)) return false
        for (f in plan.folds) {
            val to = fileOf(f.to)
            if (to.exists() || !renameFile(fileOf(f.from), to)) return false
        }
        DurableFiles.syncDirectory(dbFile.parentFile)
        return true
    }

    private fun refuseStrays(): Boolean {
        Log.w(TAG, "Files left by an interrupted conversion can't be matched to their database safely; every file is kept")
        return false
    }

    /** F-2.2: one rename to `<name>.kept-<t>` in the same folder. Refuses if that name exists; nothing is ever overwritten or deleted. */
    private fun setAside(f: File, t: Long): Boolean {
        val kept = keptName(f, t)
        if (kept.exists() || !renameFile(f, kept)) return false
        Log.w(TAG, "Set aside ${f.name} as ${kept.name}; nothing is deleted")                     // names only, never shown
        return true
    }

    /**
     * F-3 / F-5 (plan R7 §4.4, §4.6): an OTHER main file (a zero-length or short file) is set aside with its -shm and its
     * zero-length side files, never deleted. Every kept name is checked first with one now(); a data side file (-wal or
     * -journal with content) or an existing kept name means false, with nothing renamed.
     */
    private fun setAsideOtherMain(main: File): Boolean {
        val parts = SIDE.indices.map { i -> i to File(main.path + SIDE[i]) }.filter { it.second.exists() }
        if (parts.any { (i, f) -> (i == StrayPlanner.WAL || i == StrayPlanner.JOURNAL) && f.length() > 0L }) return false
        val t = now()
        if (parts.any { keptName(it.second, t).exists() }) return false
        for (p in parts) if (!setAside(p.second, t)) return false
        DurableFiles.syncDirectory(dbFile.parentFile)
        return true
    }

    private fun verified(f: File, pass: String, expect: DatabaseCensus? = null): Boolean = runCatching {
        if (!isEncryptedDb(f)) return false
        val census = converter.verify(f, pass)
        expect == null || census == expect
    }.getOrElse { Log.w(TAG, "Encrypted database failed its check", it); false }

    /** Bytes needed to convert: the snapshot copy plus the encrypted copy, with a margin. */
    /** SD-7: how much more free space the migration needs now (never negative). */
    private fun shortfall(): Long = (neededBytes() - freeSpace(dbFile.parentFile ?: dbFile)).coerceAtLeast(0L)
    private fun neededBytes(): Long =SIDE.sumOf { File(dbFile.path + it).let { f -> if (f.exists()) f.length() else 0L } } * 2 + SPACE_MARGIN

    /**
     * Converts a plaintext database from an older version. Order: check space; copy the original (with its WAL) to a
     * snapshot; write and check the encrypted copy; set the original aside; move the checked copy in; read the key back
     * from disk and check the database in place with it; delete the original. Null = done; otherwise why it stopped.
     * A failure before the copy is in place leaves the original exactly as it was.
     */
    private fun encryptExisting(pass: String): Opened.Failed? {
        if (tmp.exists()) deleteWithWalSidesFirst(tmp)                      // WAL-KEEP §4.9b: P-9, guarded, side files first
        deleteWithWal(snapshot)
        if (freeSpace(dbFile.parentFile ?: dbFile) < neededBytes()) {
            Log.w(TAG, "Not enough free space to encrypt the database; the original is untouched")
            return Opened.Failed(StorageFailure.INSUFFICIENT_STORAGE, "Riyo needs more free space to encrypt your data. Your data is safe and unchanged.", shortfall())
        }
        try {
            // Work from a copy: opening the original would let SQLite fold its WAL in and change its files.
            SIDE.forEach { s -> File(dbFile.path + s).takeIf { it.exists() }?.copyTo(File(snapshot.path + s), overwrite = true) }
            val census = converter.export(snapshot, tmp, pass)
            check(verified(tmp, pass, census)) { "the encrypted copy failed its check" }
        } catch (t: Throwable) {
            Log.w(TAG, "Encrypting the existing database failed; the original is untouched and Riyo will not open it unencrypted", t)
            if (tmp.exists()) deleteWithWalSidesFirst(tmp)                  // WAL-KEEP §4.9b: P-9, guarded, side files first
            return if (isNoSpace(t)) Opened.Failed(StorageFailure.INSUFFICIENT_STORAGE, "Riyo needs more free space to encrypt your data. Your data is safe and unchanged.", shortfall())
            else Opened.Failed(StorageFailure.CONVERSION_FAILED, "Riyo couldn't encrypt your data. It is safe and unchanged, and Riyo won't use it unencrypted.")
        } finally {
            deleteWithWal(snapshot)                                         // a plaintext copy never outlives the attempt
        }
        return if (promote(pass)) null
        else Opened.Failed(StorageFailure.CONVERSION_FAILED, "Riyo couldn't encrypt your data. It is safe and unchanged, and Riyo won't use it unencrypted.")
    }

    private fun isNoSpace(t: Throwable): Boolean = generateSequence(t) { it.cause }.any { e ->
        e is android.database.sqlite.SQLiteFullException || e.javaClass.simpleName == "SQLiteFullException" ||
            e.message?.contains("ENOSPC") == true || e.message?.contains("No space left", ignoreCase = true) == true
    }

    /** [tmp] is a checked encrypted copy of [dbFile]: put it in place and retire the plaintext original. */
    private fun promote(pass: String): Boolean {
        if (!moveWithWal(dbFile, previous)) {
            Log.w(TAG, "Could not set the plaintext database aside; nothing changed")
            // WAL-KEEP §4.9b: P-9, guarded; side files first while <db> exists, main first only in the double fault (<db> absent).
            if (tmp.exists()) { if (dbFile.exists()) deleteWithWalSidesFirst(tmp) else deleteWithWal(tmp) }
            return false
        }
        if (!moveWithWal(tmp, dbFile)) {                                    // WAL-KEEP F-7: .convert moves with its side files
            Log.w(TAG, "Could not move the encrypted database in place; restoring the original")
            moveWithWal(previous, dbFile)
            if (tmp.exists()) { if (dbFile.exists()) deleteWithWalSidesFirst(tmp) else deleteWithWal(tmp) }
            return false
        }
        // WAL-KEEP F-7: no delete follows the move; nothing is left at .convert*.
        DurableFiles.syncDirectory(dbFile.parentFile)
        // The key Riyo will use from now on is the one on disk: read it back through the normal path, and it must open
        // and verify the database in place before the plaintext goes.
        val persisted = (readKey() as? Key.Ok)?.pass
        if (persisted == null || persisted != pass || !verified(dbFile, persisted)) {
            Log.w(TAG, "The persisted key did not open the encrypted database in place; restoring the original")
            deleteWithWal(dbFile)
            moveWithWal(previous, dbFile)
            return false
        }
        retireOriginal()                                                    // the plaintext copy is removed (X4: checked)
        DurableFiles.syncDirectory(dbFile.parentFile)
        return true
    }

    /**
     * Finishes or undoes a conversion that was interrupted (the app was killed between steps). Null = safe to continue.
     * - a stray snapshot is only ever a copy: removed;
     * - the original was set aside: side files left at the main name are moved to it first (an interrupted move);
     *   then nothing in place ⇒ a checked copy moves in, otherwise the original goes back; a checked encrypted database
     *   in place ⇒ the original is removed; anything else ⇒ stop, keep every file;
     * - nothing set aside: a working copy is removed, unless it is the only database and it checks out (then it is used).
     */
    private fun recoverInterruptedConversion(pass: String): Opened.Failed? {
        deleteWithWal(snapshot)
        // WAL-KEEP F-4 / F-5 (plan R7 §4.5, §4.6): the stray rule, once, before anything reads or moves a database file. Case B
        // restores <db>'s WAL before :406 and :217; case A replaces the old :415-418; case H folds a half-done F-7 move back.
        if (!strayPlanHolds()) return interrupted()
        // Y4: beside an encrypted database Riyo has already used, a set-aside plaintext file is a leftover, not an interrupted
        // conversion (SD-4: it should have gone after the in-place check). It goes only once the database opens now, with the same
        // light check as every start; if it doesn't, Riyo stops with every file kept. Never CONVERSION_INTERRUPTED, never the clock.
        if (isPlaintextDb(previous) && encryptedInUse()) {
            try { converter.probe(dbFile, pass) } catch (t: Throwable) {
                Log.w(TAG, "The encrypted database can't be opened right now; the older unencrypted copy is kept too", t)
                return Opened.Failed(StorageFailure.ENCRYPTED_UNAVAILABLE, "Riyo can't open its encrypted storage right now. Nothing was deleted.")
            }
            retireOriginal(); if (tmp.exists()) deleteWithWalSidesFirst(tmp)       // X4: checked, recorded if it can't go
            return null
        }
        if (!previous.exists()) {
            if (!dbFile.exists() && verified(tmp, pass)) {
                Log.w(TAG, "Only the checked encrypted copy exists; using it")
                // WAL-KEEP F-7: .convert moves with its own side files; a collision with one of them refuses (N-4).
                if (!moveWithWal(tmp, dbFile, ownNamesOnly = true)) return interrupted()
                DurableFiles.syncDirectory(dbFile.parentFile); return null
            }
            // WAL-KEEP §4.9b: P-9, guarded; side files first while <db> exists, main first only where <db> is absent.
            if (tmp.exists()) { if (dbFile.exists()) deleteWithWalSidesFirst(tmp) else deleteWithWal(tmp) }
            return null
        }
        Log.w(TAG, "Recovering an interrupted database conversion")
        // WAL-KEEP F-5 (R3): a zero-length <db> is set aside with its -shm and empty side files, never deleted. With a data side
        // file it stays (case F has refused, or the state is N-2 and ends at interrupted()).
        if (dbFile.exists() && dbFile.length() == 0L && !hasDataSideFile(dbFile) && !setAsideOtherMain(dbFile)) return interrupted()
        return when {
            !dbFile.exists() && verified(tmp, pass) -> {
                // WAL-KEEP F-5 (MED-3): :423 deletes only a PLAINTEXT .previous; with any other kind nothing moves (N-3).
                if (!isPlaintextDb(previous)) interrupted()
                else if (!moveWithWal(tmp, dbFile)) interrupted()                   // WAL-KEEP F-7: .convert moves as a set
                else { deleteWithWal(previous); DurableFiles.syncDirectory(dbFile.parentFile); null }
            }
            !dbFile.exists() -> { if (tmp.exists()) deleteWithWal(tmp); if (moveWithWal(previous, dbFile)) null else interrupted() }
            isEncryptedDb(dbFile) && verified(dbFile, pass) -> { retireOriginal(); if (tmp.exists()) deleteWithWalSidesFirst(tmp); null }
            else -> interrupted()
        }
    }

    companion object {
        private const val TAG = "RiyoStorage"
        const val PREFS = "riyo_storage"
        private const val KEY_LOST = "data_lost_at"
        /** Y5 a: written by [note] for the salt replacement (`salt_reset`, Secrets.kt), and how many of them the person has seen. */
        private const val SALT_COUNT = "salt_reset_count"
        private const val SALT_SEEN = "salt_reset_seen_count"
        /** SD-1: when Riyo first failed to finish encrypting still-unencrypted data (epoch ms). */
        private const val STUCK_SINCE = "migration_stuck_since"
        /** X4: when Riyo first opened the encrypted database in place (epoch ms); content-free. */
        private const val IN_USE_SINCE = "encrypted_db_in_use_since"
        /** S2 / X4: the content-free storage events recorded by [note]. */
        private const val DB_KEY_MADE = "db_key_made"
        private const val DB_KEY_FILE_DISCARDED = "db_key_file_discarded"
        private const val PLAINTEXT_COPY_LEFT = "plaintext_copy_left"

        /** S2: a content-free storage event in [PREFS]: `<name>_at` (latest, epoch ms) and `<name>_count`. Never content. */
        @android.annotation.SuppressLint("ApplySharedPref")                // on disk before Riyo goes on
        fun note(context: Context, name: String) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            p.edit().putLong("${name}_at", System.currentTimeMillis()).putInt("${name}_count", p.getInt("${name}_count", 0) + 1).commit()
            Log.w(TAG, "Storage event: $name")
        }
        /** Failures that leave unencrypted data waiting: the 7-day clock runs for these. */
        private val STUCK = setOf(StorageFailure.CONVERSION_PENDING, StorageFailure.CONVERSION_FAILED,
            StorageFailure.CONVERSION_INTERRUPTED, StorageFailure.INSUFFICIENT_STORAGE)
        /** SD-1: the recovery window before the explicit choice. */
        const val RECOVERY_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
        const val KEY_FILE = "riyo_db.key"
        private const val ALIAS = "riyo_db_key"
        const val CONVERT = ".convert"
        const val PREVIOUS = ".previous"
        const val SOURCE = ".source"
        /** WAL-KEEP F-2.2: the infix of a set-aside file, `<name>.kept-<epochMs>`. SQLite never opens such a name. */
        const val KEPT = ".kept-"
        /** IV (12) + GCM tag (16) + at least one byte: anything shorter can't be a sealed key. */
        private const val SEALED_MIN = 29
        private const val PASS_HEX_LEN = 64
        /** Room for SQLite's own temporary files while converting. */
        private const val SPACE_MARGIN = 8L * 1024 * 1024
        /** A database file and the files SQLite keeps beside it. */
        private val SIDE = listOf("", "-wal", "-shm", "-journal")
        private val HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        /** A plain SQLite file starts with a fixed 16-byte header; an encrypted one looks random. */
        fun isPlaintextSqlite(file: File): Boolean {
            if (!file.exists() || file.length() < HEADER.size) return true
            val head = ByteArray(HEADER.size)
            file.inputStream().use { it.read(head) }
            return head.contentEquals(HEADER)
        }

        /** A non-empty plaintext SQLite database. */
        fun isPlaintextDb(file: File): Boolean = file.exists() && file.length() >= HEADER.size && isPlaintextSqlite(file)
        /** A file that is long enough to be a database and is not plaintext SQLite. */
        fun isEncryptedDb(file: File): Boolean = file.exists() && file.length() >= HEADER.size && !isPlaintextSqlite(file)
    }
}

// ------------------------------------------------------------ WAL-KEEP F-2: strayPlan, pure (plan R7 §4.3)
//
// Built under the owner's Continuous Development Directive, as Master chose (CHOICE_LOG, the WAL-KEEP rows): in the paths
// WAL-KEEP touches, Riyo deletes no file on its own diagnosis. A side file that may hold a committed frame goes back to the
// main file it provably belongs to, or Riyo stops with every file kept.

/** The kind of a main file: ABSENT, PLAINTEXT, ENCRYPTED, or OTHER (it exists but is zero-length or shorter than 16 bytes). */
internal enum class MainKind { ABSENT, PLAINTEXT, ENCRYPTED, OTHER }

/** The kind of a side file: ABSENT, EMPTY (zero length) or CONTENT. */
internal enum class SideKind { ABSENT, EMPTY, CONTENT }

/** Which database name a file belongs to: `<db>`, `<db>.previous` or `<db>.convert`. */
internal enum class StrayBase { DB, PREVIOUS, CONVERT }

/** One file of the view: [side] is its index in the SIDE order (0 the main file, 1 -wal, 2 -shm, 3 -journal). */
internal data class StraySlot(val base: StrayBase, val side: Int)

/** One rename of a side file onto the same side of another main file. */
internal data class StrayFold(val from: StraySlot, val to: StraySlot)

/**
 * What strayPlan sees. Each side list holds -wal, -shm and -journal, in that order. [inUse] is encryptedInUse() (:128).
 * [keptTaken] is the one-bit model (plan R7 §4.3): true means the kept name of every file in the view already exists.
 */
internal class StrayView(
    val db: MainKind, val previous: MainKind, val convert: MainKind,
    val dbSide: List<SideKind>, val previousSide: List<SideKind>, val convertSide: List<SideKind>,
    val inUse: Boolean, val keptTaken: Boolean,
)

/** strayPlan's output. It has no removals field: nothing in a plan deletes. */
internal sealed class StrayPlan {
    /** Nothing to move. */
    object None : StrayPlan()
    /** Stop with every file kept (CONVERSION_INTERRUPTED). */
    object Refuse : StrayPlan()
    /** Set-asides (each to `<name>.kept-<t>`) first, then folds. */
    data class Moves(val setAsides: List<StraySlot>, val folds: List<StrayFold>) : StrayPlan()
}

/**
 * The ownership rule for stray side files (WAL-KEEP F-2, plan R7 F-2.1 and F-2.2). Two components, in this order: the
 * `.convert` component (case H), then the main component (cases F, A, A-prime, B, C, E, D, G; the first match wins). The
 * result is Refuse if either component refuses; otherwise the union of both plans (their targets are disjoint).
 */
internal object StrayPlanner {
    const val WAL = 1
    const val SHM = 2
    const val JOURNAL = 3

    private class Part(val setAsides: List<StraySlot>, val folds: List<StrayFold>)
    private val NO_PART = Part(emptyList(), emptyList())

    fun plan(v: StrayView): StrayPlan {
        val h = convertComponent(v) ?: return StrayPlan.Refuse
        val m = mainComponent(v) ?: return StrayPlan.Refuse
        if (h.setAsides.isEmpty() && h.folds.isEmpty() && m.setAsides.isEmpty() && m.folds.isEmpty()) return StrayPlan.None
        return StrayPlan.Moves(h.setAsides + m.setAsides, h.folds + m.folds)
    }

    /** A -wal or -journal with content: a possible committed frame. A -shm (a rebuildable index) never counts. */
    private fun data(sides: List<SideKind>) = sides[WAL - 1] == SideKind.CONTENT || sides[JOURNAL - 1] == SideKind.CONTENT
    private fun present(sides: List<SideKind>) = sides.any { it != SideKind.ABSENT }

    /** With keptTaken every set-aside would collide, so a component with one refuses (F-2.2). */
    private fun kept(v: StrayView, p: Part?): Part? = if (p != null && v.keptTaken && p.setAsides.isNotEmpty()) null else p

    /** Case H: an orphaned `.convert-*` (its main file absent). Null = Refuse. */
    private fun convertComponent(v: StrayView): Part? {
        if (v.convert != MainKind.ABSENT || !present(v.convertSide)) return NO_PART
        // The F-7 move that a kill or a failed rollback left half-done: back into an ENCRYPTED <db> that is not in use.
        if (v.db == MainKind.ENCRYPTED && !v.inUse) return kept(v, fold(StrayBase.CONVERT, v.convertSide, StrayBase.DB, v.dbSide))
        if (data(v.convertSide)) return null
        return kept(v, setAsideAll(StrayBase.CONVERT, v.convertSide))
    }

    /** Cases F, A, A-prime, B, C, E, D, G, in that order. Null = Refuse. */
    private fun mainComponent(v: StrayView): Part? {
        // F (M-1: evaluated before D): an OTHER main with a data side file beside a plaintext partner; its owner can't be proved.
        if (v.db == MainKind.OTHER && data(v.dbSide) && v.previous == MainKind.PLAINTEXT) return null
        if (v.previous == MainKind.OTHER && data(v.previousSide) && v.db == MainKind.PLAINTEXT) return null
        // A: <db> absent, a plaintext .previous, <db>-* strays.
        if (v.db == MainKind.ABSENT && v.previous == MainKind.PLAINTEXT && present(v.dbSide)) {
            if (v.convert == MainKind.ENCRYPTED) return kept(v, fold(StrayBase.DB, v.dbSide, StrayBase.PREVIOUS, v.previousSide))
            // M-3 / MED-2: without an encrypted .convert a stray may be foreign: a data stray refuses, the rest is set aside.
            if (data(v.dbSide)) return null
            return kept(v, setAsideAll(StrayBase.DB, v.dbSide))
        }
        // A-prime: <db> absent, an ENCRYPTED or OTHER .previous, <db>-* strays. A data stray stays where it is (F-1 at :425
        // then refuses, N-1); with keptTaken nothing is set aside. A-prime itself never refuses.
        if (v.db == MainKind.ABSENT && (v.previous == MainKind.ENCRYPTED || v.previous == MainKind.OTHER) && present(v.dbSide)) {
            if (v.keptTaken) return NO_PART
            val loose = (WAL..JOURNAL).filter { s -> v.dbSide[s - 1] == SideKind.EMPTY || (s == SHM && v.dbSide[s - 1] == SideKind.CONTENT) }
            return Part(loose.map { StraySlot(StrayBase.DB, it) }, emptyList())
        }
        // B: a plaintext <db>, .previous absent, .previous-* strays: they go back to <db>.
        if (v.db == MainKind.PLAINTEXT && v.previous == MainKind.ABSENT && present(v.previousSide))
            return kept(v, fold(StrayBase.PREVIOUS, v.previousSide, StrayBase.DB, v.dbSide))
        // C (an ENCRYPTED <db> with a .previous-* residue: never fold into it), E (both mains absent), D (both present, not F), G.
        return NO_PART
    }

    /** Every existing side of [base] is set aside; the caller has already refused on a data side, so each is a -shm or EMPTY. */
    private fun setAsideAll(base: StrayBase, sides: List<SideKind>): Part =
        Part((WAL..JOURNAL).filter { sides[it - 1] != SideKind.ABSENT }.map { StraySlot(base, it) }, emptyList())

    /**
     * Folds each existing side of [from] onto the same side of [to] (F-2.2). A -shm conflict sets both -shm files aside. A
     * conflict where at least one file is zero-length sets every zero-length file of the pair aside, and a CONTENT file then
     * folds into the freed name. A conflict between two CONTENT files refuses (null).
     */
    private fun fold(from: StrayBase, fromSide: List<SideKind>, to: StrayBase, toSide: List<SideKind>): Part? {
        val setAsides = ArrayList<StraySlot>()
        val folds = ArrayList<StrayFold>()
        for (s in WAL..JOURNAL) {
            val a = fromSide[s - 1]
            if (a == SideKind.ABSENT) continue
            val b = toSide[s - 1]
            when {
                b == SideKind.ABSENT -> folds += StrayFold(StraySlot(from, s), StraySlot(to, s))
                s == SHM -> { setAsides += StraySlot(from, s); setAsides += StraySlot(to, s) }
                a == SideKind.CONTENT && b == SideKind.CONTENT -> return null
                else -> {
                    if (a == SideKind.EMPTY) setAsides += StraySlot(from, s)
                    if (b == SideKind.EMPTY) setAsides += StraySlot(to, s)
                    if (a == SideKind.CONTENT) folds += StrayFold(StraySlot(from, s), StraySlot(to, s))
                }
            }
        }
        return Part(setAsides, folds)
    }
}
