package com.riyo.app.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DatabaseCensus
import com.riyo.app.data.local.DatabaseConverter
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.StorageFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Thrown from a seam after operation k: the process dies there. An Error, so no `catch (e: Exception)` can swallow it. */
internal class Killed : Error("killed by the harness")

/**
 * WAL-KEEP (phase 0 plan R7 section 5): the recording rename and delete seams. Each call is one operation. It classifies
 * every delete against I-4's approved list by the DatabaseStorage function that made it (the stack, so "tagged by caller"),
 * checks that every rename's target is absent, runs the invariant hook after every operation, and throws [Killed] after
 * operation [killAt].
 */
internal class WalKeepLedger(private val db: File, private val keyFile: File) {
    enum class Kind { DB, SOURCE, CONVERT, PREVIOUS, KEPT, KEY, OTHER }

    class Op(val index: Int, val open: Int, val delete: Boolean, val file: File, val to: File?, val frames: List<String>,
             val site: String, val existed: Boolean, val label: String)

    val ops = ArrayList<Op>()
    /** The operations after which a kill was thrown, in order. */
    val kills = ArrayList<Op>()
    val violations = ArrayList<String>()
    var killAt = Int.MAX_VALUE
    var count = 0
    /** True = this rename fails (returns false, nothing moves). Used for the forced failures of S-e, S-j and T-18. */
    var failRename: (File, File) -> Boolean = { _, _ -> false }
    /** True = this delete fails (returns false, the file stays). */
    var failDelete: (File) -> Boolean = { false }
    /** A planted action run before a rename's own checks (the harness controls only). */
    var beforeRename: (File, File) -> Unit = { _, _ -> }
    /** Runs after every operation (the invariants). */
    var afterEach: () -> Unit = {}

    private val name = db.name
    private val tmp = File(db.path + DatabaseStorage.CONVERT)
    private val previous = File(db.path + DatabaseStorage.PREVIOUS)
    private var open = 0
    private var phase = "pre"
    /** After a kill the process is dead: any further seam call (a finally block, say) throws again and does nothing. */
    private var dead = false

    fun newOpen(index: Int) { open = index; phase = "pre"; dead = false }

    fun kindOf(f: File): Kind = when {
        f.path == keyFile.path -> Kind.KEY
        !f.name.startsWith(name) -> Kind.OTHER
        f.name.contains(DatabaseStorage.KEPT) -> Kind.KEPT
        f.name.startsWith(name + DatabaseStorage.SOURCE) -> Kind.SOURCE
        f.name.startsWith(name + DatabaseStorage.CONVERT) -> Kind.CONVERT
        f.name.startsWith(name + DatabaseStorage.PREVIOUS) -> Kind.PREVIOUS
        f.name in listOf(name, "$name-wal", "$name-shm", "$name-journal") -> Kind.DB
        else -> Kind.OTHER
    }

    /** DatabaseStorage's frames, innermost first. */
    fun frames(): List<String> = Throwable().stackTrace.filter { it.className == DatabaseStorage::class.java.name }.map { it.methodName }

    private val helpers = setOf("deleteWithWal", "deleteWithWalSidesFirst", "moveWithWal", "moveWithWal\$default")
    fun site(frames: List<String>) = frames.firstOrNull { it !in helpers } ?: "?"

    // I-4's approved list, per DatabaseStorage function. A deleteWithWal call is 4 consecutive deletes of one base; the condition
    // is judged when its first delete is made (so a main-first P-9 delete counts as made "while .convert's main exists").
    private var blockKey: Pair<String, Kind>? = null
    private var blockPos = 0
    private var blockOk = false

    private fun startOk(site: String, kind: Kind): Boolean = when (site) {
        "discardAndStartFresh" -> true                                                    // the user's own erase: exempt
        "keyLost" -> kind == Kind.KEY || kind == Kind.SOURCE || (kind == Kind.CONVERT && tmp.exists()) || (kind == Kind.DB && DatabaseStorage.isEncryptedDb(db))
        "encryptExisting" -> kind == Kind.SOURCE || (kind == Kind.CONVERT && tmp.exists())
        "promote" -> (kind == Kind.CONVERT && tmp.exists()) || (kind == Kind.DB && DatabaseStorage.isEncryptedDb(db))
        "retireOriginal" -> kind == Kind.PREVIOUS && DatabaseStorage.isPlaintextDb(previous)
        "recoverInterruptedConversion" -> kind == Kind.SOURCE || (kind == Kind.CONVERT && tmp.exists()) || (kind == Kind.PREVIOUS && DatabaseStorage.isPlaintextDb(previous))
        else -> false
    }

    private fun approved(site: String, kind: Kind): Boolean {
        val key = site to kind
        if (key != blockKey || blockPos >= 4 || kind == Kind.KEY) { blockKey = key; blockPos = 0; blockOk = startOk(site, kind) }
        blockPos++
        return blockOk
    }

    private fun label(delete: Boolean, f: File, to: File?, frames: List<String>): String {
        if ("promote" !in frames) return if ("retireOriginal" in frames) "retire-recovery" else phase.takeIf { it == "pre" } ?: "post"
        val from = kindOf(f); val dest = to?.let { kindOf(it) }
        phase = when {
            !delete && from == Kind.DB && dest == Kind.PREVIOUS -> "M1"
            !delete && from == Kind.PREVIOUS && dest == Kind.DB && phase == "M1" -> "M1"                 // M1's own rollback
            !delete && (from == Kind.CONVERT && dest == Kind.DB || from == Kind.DB && dest == Kind.CONVERT) -> "F7"
            !delete && from == Kind.PREVIOUS && dest == Kind.DB && phase == "F7" -> "364"
            delete && from == Kind.CONVERT -> if (phase == "M1") "359" else "365"
            delete && from == Kind.DB -> if (f.name == name) "375-main" else "375"
            !delete && from == Kind.PREVIOUS && dest == Kind.DB -> "376"
            delete && from == Kind.PREVIOUS -> "retire"
            else -> phase
        }
        return phase
    }

    fun delete(f: File, siteOverride: String? = null): Boolean {
        if (dead) throw Killed()
        val fr = frames()
        val s = siteOverride ?: site(fr)
        val kind = kindOf(f)
        val existed = f.exists()
        val ok = approved(s, kind)
        if (existed && !ok) violations += "I-4: ${f.name} deleted by $s (not on the approved list)"
        val lbl = label(true, f, null, fr)
        val r = if (failDelete(f)) false else f.delete()
        count++
        ops += Op(count, open, true, f, null, fr, s, existed, lbl)
        afterEach()
        if (count == killAt) { kills += ops.last(); dead = true; throw Killed() }
        return r
    }

    fun rename(a: File, b: File): Boolean {
        if (dead) throw Killed()
        beforeRename(a, b)
        val fr = frames()
        if (b.exists()) violations += "I-4: ${a.name} renamed onto the existing ${b.name}"
        val lbl = label(false, a, b, fr)
        val r = if (failRename(a, b)) false else a.renameTo(b)
        count++
        ops += Op(count, open, false, a, b, fr, site(fr), a.exists() || r, lbl)
        afterEach()
        if (count == killAt) { kills += ops.last(); dead = true; throw Killed() }
        return r
    }
}

/**
 * WAL-KEEP phase 0 plan R7 section 5.2: the kill harness. A kill is [Killed], thrown from the rename or delete seam after
 * operation k; it must escape `open()`. After a kill the harness opens again with healthy seams, up to three times; for every
 * k1 it also kills at every k2 of the first re-open (depth 2). Invariants I-1a (after every operation), I-1b (at the end of
 * every open that returns; for a killed open, when the next open returns), I-2, I-3, I-4 and I-5.
 *
 * The S-i fault (R7, MED-1; builder condition W-1): the converter throws on the first verify(dbFile, ...) made after an export
 * in the same open, once per run. The "exported in this open" flag resets when each open's DatabaseStorage is made; the
 * "fired" flag resets at the start of every run (every kill point and every kill pair) and persists across that run's opens;
 * no converter is reused across runs. verify(dbFile, ...) is also called at :220 (probe), :226 (userVersion) and :398 (probe);
 * none of them follows an export in the same open, so the fault fires only at :373.
 *
 * Built under the owner's Continuous Development Directive, as Master chose (CHOICE_LOG, the WAL-KEEP rows).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageKillHarnessTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val name = "harness-test.db"
    private val keyName = "harness-test.key"
    private val db get() = context.getDatabasePath(name)
    private val keyFile get() = File(context.filesDir, keyName)
    private fun f(suffix: String) = File(db.path + suffix)
    private val prefs get() = context.getSharedPreferences(DatabaseStorage.PREFS, 0)
    private val names get() = listOf("", ".convert", ".previous").flatMap { b -> listOf("", "-wal", "-shm", "-journal").map { f(b + it) } }
    private val pass = "c".repeat(64)

    @Before fun clean() {
        db.parentFile?.mkdirs()
        db.parentFile?.listFiles()?.filter { it.name.startsWith(name) }?.forEach { it.delete() }
        keyFile.delete(); File(keyFile.path + ".tmp").delete(); prefs.edit().clear().commit()
    }

    // ------------------------------------------------------------ the original: 10 rows checkpointed, 15 only in the WAL

    /** [checkpointed]: the same 25 rows with no WAL (the file after a clean close), for the Y4 leftover of S-h. */
    private class Original(val main: ByteArray, val wal: ByteArray, val shm: ByteArray?, var checkpointed: ByteArray = ByteArray(0))

    private val original: Original by lazy {
        val p = context.getDatabasePath("harness-fixture.db").also { it.parentFile?.mkdirs() }
        listOf("", "-wal", "-shm", "-journal").forEach { File(p.path + it).delete() }
        val live = SQLiteDatabase.openOrCreateDatabase(p, null)
        live.enableWriteAheadLogging()
        live.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { it.moveToFirst() }
        live.execSQL("CREATE TABLE t (x INTEGER)")
        repeat(10) { live.execSQL("INSERT INTO t VALUES ($it)") }
        live.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        repeat(15) { live.execSQL("INSERT INTO t VALUES (${it + 10})") }
        val o = Original(p.readBytes(), File(p.path + "-wal").readBytes(), File(p.path + "-shm").takeIf { it.exists() }?.readBytes())
        live.close()
        o.checkpointed = p.readBytes()
        listOf("", "-wal", "-shm", "-journal").forEach { File(p.path + it).delete() }
        check(o.wal.isNotEmpty()) { "the original must have rows in its WAL" }
        o
    }

    /** Row counts by the snapshot's bytes, counted once with real SQLite (the census a real conversion of that snapshot gives). */
    private val censusMemo = HashMap<Pair<Int, Int>, Long>()
    private fun rowsOf(source: File): Long {
        val key = source.readBytes().contentHashCode() to (File(source.path + "-wal").takeIf { it.exists() }?.readBytes()?.contentHashCode() ?: 0)
        return censusMemo.getOrPut(key) {
            SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READONLY).use { d -> d.rawQuery("SELECT COUNT(*) FROM t", null).use { it.moveToFirst(); it.getLong(0) } }
        }
    }

    // ------------------------------------------------------------ scenarios

    private enum class Fault { NONE, SI1, SI2 }

    private val stray = "foreign committed frames (S-g)".toByteArray()
    private val roomFrames = "frames Room wrote before the erase (S-h)".toByteArray()
    private val convertFrames = "the encrypted copy's own frames, written by export".toByteArray()
    private val encryptedPrevious = ByteArray(64) { (it * 7 + 3).toByte() }
    private val encryptedPreviousWal = "an encrypted copy's WAL (S-k)".toByteArray()

    private inner class Scenario(
        val id: String,
        val setup: () -> Unit,
        /** The tracked originals for I-1a (and the pair for I-1b), or empty where the user's erase removes them (S-h). */
        val originals: () -> Map<String, ByteArray> = { mapOf("main" to original.main, "wal" to original.wal) },
        val pair: Boolean = true,
        val convertWal: ByteArray? = null,
        val fault: Fault = Fault.NONE,
        val keyVanishes: Boolean = false,
        /** A forced rename failure, applied in the first open only (one-shot per name pair). */
        val forced: List<Pair<String, String>> = emptyList(),
        val erase: Boolean = false,
        val i5: Boolean = false,
    )

    private fun plaintextAtDb() { f("").writeBytes(original.main); f("-wal").writeBytes(original.wal); original.shm?.let { f("-shm").writeBytes(it) } }
    private fun sealKey(p: String = pass) { keyFile.parentFile?.mkdirs(); keyFile.writeBytes(MemoryCipher().seal(p.toByteArray())) }
    private fun lostKey() { keyFile.parentFile?.mkdirs(); keyFile.writeBytes(ByteArray(10) { 1 }) }
    private fun encryptedCopy(target: File, p: String = pass) = target.writeText("ENC::$p::25")

    private val sA = Scenario("S-a", { plaintextAtDb() })
    private val sB = Scenario("S-b", { plaintextAtDb(); f("").renameTo(f(".previous")); encryptedCopy(f(".convert"), "9".repeat(64)); lostKey() })
    private val sC = Scenario("S-c", { plaintextAtDb(); f("-wal").renameTo(f(".previous-wal")); f("-shm").takeIf { it.exists() }?.renameTo(f(".previous-shm")); sealKey() })
    private val sD = Scenario("S-d", {
        plaintextAtDb(); listOf("", "-wal", "-shm").forEach { s -> f(s).takeIf { it.exists() }?.renameTo(f(".previous$s")) }
        encryptedCopy(f(""), "e".repeat(64)); lostKey()
    })
    private val sE = Scenario("S-e", { plaintextAtDb(); sealKey() }, forced = listOf(".convert" to ""))
    private val sF = Scenario("S-f", { plaintextAtDb(); sealKey() }, keyVanishes = true)
    private val sG = Scenario("S-g", {
        f(".previous").writeBytes(original.main); f(".previous-wal").writeBytes(original.wal)
        f("-wal").writeBytes(stray); encryptedCopy(f(".convert")); sealKey()
    }, originals = { mapOf("main" to original.main, "wal" to original.wal, "stray" to stray) })
    private val sH = Scenario("S-h", {
        encryptedCopy(f("")); f("-wal").writeBytes(roomFrames); f("-shm").writeBytes(ByteArray(64) { 1 })
        f(".previous").writeBytes(original.checkpointed)                                     // a Y4 leftover: its own 25 rows, no WAL
        sealKey(); prefs.edit().putLong("encrypted_db_in_use_since", 1L).commit()
    }, originals = { emptyMap() }, pair = false, erase = true)
    private val sI1 = Scenario("S-i1", { plaintextAtDb(); sealKey() }, convertWal = convertFrames, fault = Fault.SI1, i5 = true)
    private val sI2 = Scenario("S-i2", { plaintextAtDb(); sealKey() }, fault = Fault.SI2)
    /** W-6: S-i2's header allows an EMPTY .convert-wal; its cells are S-i2's (nothing with content moves, so every region ends Ready). */
    private val sI2Empty = Scenario("S-i2 (an empty .convert-wal)", { plaintextAtDb(); sealKey() }, convertWal = ByteArray(0), fault = Fault.SI2)
    private val sB2 = Scenario("S-b2", { sB.setup(); f(".convert-wal").writeBytes(convertFrames) })
    private val sJ = Scenario("S-j", { plaintextAtDb(); sealKey() }, convertWal = convertFrames, i5 = true)
    private val sJRollback = Scenario("S-j (the forced failed rollback)", { plaintextAtDb(); sealKey() }, convertWal = convertFrames, i5 = true,
        forced = listOf(".convert-wal" to "-wal", "" to ".convert"))
    private val sK = Scenario("S-k", {
        plaintextAtDb(); f(".previous").writeBytes(encryptedPrevious); f(".previous-wal").writeBytes(encryptedPreviousWal); lostKey()
    }, originals = { mapOf("main" to original.main, "wal" to original.wal, "encrypted previous" to encryptedPrevious, "its wal" to encryptedPreviousWal) })

    // ------------------------------------------------------------ the converter (file level, like StorageStatesTest's Fake)

    private inner class HarnessFake(val sc: Scenario) : DatabaseConverter {
        var exportedThisOpen = false
        var fired = false
        var pastCheck = false
        var vanished = false
        override fun export(source: File, target: File, passphrase: String): DatabaseCensus {
            val n = rowsOf(source)
            target.writeText("ENC::$passphrase::$n")
            sc.convertWal?.let { File(target.path + "-wal").writeBytes(it) }
            exportedThisOpen = true
            if (sc.keyVanishes && !vanished) { vanished = true; keyFile.delete() }
            return DatabaseCensus(16, mapOf("t" to n))
        }
        override fun verify(target: File, passphrase: String): DatabaseCensus {
            if (target.path == db.path && exportedThisOpen) {
                pastCheck = true
                if (sc.fault != Fault.NONE && !fired) {
                    fired = true
                    if (sc.fault == Fault.SI2) { f("-wal").writeBytes(ByteArray(0)); f("-shm").writeBytes(ByteArray(32) { 2 }) }
                    error("the one-shot check fault (S-i)")
                }
            }
            val p = target.readText().split("::")
            check(p[0] == "ENC" && p[1] == passphrase) { "wrong key" }
            return DatabaseCensus(16, mapOf("t" to p[2].toLong()))
        }
        override fun userVersion(target: File, passphrase: String): Int = 16
    }

    // ------------------------------------------------------------ one run

    private inner class Run(val sc: Scenario) {
        val fake = HarnessFake(sc)                                                        // W-1: a new converter per run
        val ledger = WalKeepLedger(db, keyFile)
        var clock = 1_764_331_200_000L
        var opens = 0
        var trackI5 = false
        var i5Window = true
        val violations get() = ledger.violations

        init {
            clean(); sc.setup()
            val forced = sc.forced.toMutableList()
            ledger.failRename = { a, b ->
                val hit = if (opens == 1) forced.firstOrNull { (x, y) -> a.path == f(x).path && b.path == f(y).path } else null
                if (hit != null) { forced.remove(hit); true } else false
            }
            ledger.afterEach = { checkAfterOperation(this) }
        }

        fun storage(): DatabaseStorage {
            fake.exportedThisOpen = false
            ledger.newOpen(++opens)
            if (sc.fault == Fault.SI1 && opens > 1) i5Window = false                        // S-i1: I-5 (a) only within the first open
            return DatabaseStorage(context, MemoryCipher(), fake, name = name, keyFileName = keyName, freeSpace = { Long.MAX_VALUE },
                deleteFile = { ledger.delete(it) }, renameFile = { a, b -> ledger.rename(a, b) }, now = { ++clock })
        }

        /** The first action: an open, or (S-h) the user's erase. */
        fun first(killAt: Int): First {
            ledger.killAt = killAt
            val s = storage()
            try {
                if (sc.erase) { s.discardAndStartFresh(); return First(false, null) }
                return First(false, s.open().also { endOfOpen(this, it) })
            } catch (k: Killed) {
                return First(true, null)
            } finally { ledger.killAt = Int.MAX_VALUE }
        }

        fun open(killAt: Int = Int.MAX_VALUE): DatabaseStorage.Opened? {
            ledger.killAt = if (killAt == Int.MAX_VALUE) Int.MAX_VALUE else ledger.count + killAt
            try { return storage().open().also { endOfOpen(this, it) } } catch (k: Killed) { return null } finally { ledger.killAt = Int.MAX_VALUE }
        }
    }

    // ------------------------------------------------------------ invariants

    private fun keyPass(): String? = runCatching { String(MemoryCipher().open(keyFile.readBytes())) }.getOrNull()

    /** The encrypted <db> has verified in place with the expected census: it holds 25 rows under the key on disk. */
    private fun verifiedInPlace(): Boolean {
        if (!DatabaseStorage.isEncryptedDb(db)) return false
        val p = runCatching { db.readText().split("::") }.getOrNull() ?: return false
        return p.size == 3 && p[0] == "ENC" && p[2] == "25" && p[1] == keyPass()
    }

    private fun checkAfterOperation(run: Run) {
        val sc = run.sc
        val v = run.violations
        // I-1a: every original exists under a database name other than .source* (never a kept name), unless verified in place.
        if (!verifiedInPlace()) sc.originals().forEach { (what, bytes) ->
            if (names.none { it.exists() && it.readBytes().contentEquals(bytes) }) v += "I-1a: the original $what exists under no database name (op ${run.ledger.count})"
        }
        keptFiles().forEach { k -> sc.originals().forEach { (what, bytes) -> if (bytes.isNotEmpty() && k.readBytes().contentEquals(bytes)) v += "I-1a: the original $what is under a kept name" } }
        // I-2: an encrypted <db> never sits beside the original plaintext WAL.
        if (DatabaseStorage.isEncryptedDb(db) && f("-wal").exists() && f("-wal").readBytes().contentEquals(original.wal)) v += "I-2: the original WAL beside the encrypted <db>"
        // I-5 (a): from export's write until Ready, the tracked bytes are under <db>-wal or .convert-wal, never under a kept name.
        // S-i1 (R7, MED-1): only within the first open, from export's write up to :373 (the check that fails by design). This
        // harness applies that window in every S-i1 run's first open, a superset of the plan's runs (it holds on correct code).
        if (sc.fault == Fault.SI1 && run.fake.pastCheck) run.i5Window = false
        if (sc.i5 && run.trackI5 && run.i5Window) checkI5(v)
        if (sc.convertWal != null && f(".convert-wal").exists() && !run.trackI5 && run.i5Window) run.trackI5 = true
    }

    private fun checkI5(v: MutableList<String>) {
        val t = convertFrames
        if (!(f("-wal").exists() && f("-wal").readBytes().contentEquals(t)) && !(f(".convert-wal").exists() && f(".convert-wal").readBytes().contentEquals(t)))
            v += "I-5 (a): export's .convert-wal bytes are under neither <db>-wal nor .convert-wal"
        if (keptFiles().any { it.readBytes().contentEquals(t) }) v += "I-5 (a): export's bytes are under a kept name"
    }

    private fun endOfOpen(run: Run, r: DatabaseStorage.Opened) {
        val v = run.violations
        // I-1b: the original main and WAL as a pair under one base, unless verified in place.
        if (run.sc.pair && !verifiedInPlace()) {
            val (m, w) = run.sc.originals().let { it["main"] to it["wal"] }
            if (m != null && w != null) {
                val paired = listOf("", ".previous").any { b -> f(b).exists() && f(b).readBytes().contentEquals(m) && f("$b-wal").exists() && f("$b-wal").readBytes().contentEquals(w) }
                if (!paired) v += "I-1b: the original main and WAL are not a pair under one base after an open returned $r"
            }
        }
        // I-5 (b): at every Ready the tracked bytes are under <db>-wal and no .convert* exists.
        if (run.sc.i5 && run.sc.fault == Fault.NONE && r is DatabaseStorage.Opened.Ready) {
            if (!(f("-wal").exists() && f("-wal").readBytes().contentEquals(convertFrames))) v += "I-5 (b): at Ready the bytes are not under <db>-wal"
            if (listOf("", "-wal", "-shm", "-journal").any { f(".convert$it").exists() }) v += "I-5 (b): a .convert* file beside a Ready <db>"
        }
        if (r is DatabaseStorage.Opened.Ready) run.trackI5 = false
    }

    private fun keptFiles() = db.parentFile?.listFiles()?.filter { it.name.startsWith(name) && it.name.contains(DatabaseStorage.KEPT) }.orEmpty()

    private fun kindOf(r: DatabaseStorage.Opened?) = when (r) {
        null -> "KILLED"
        is DatabaseStorage.Opened.Ready -> "READY"
        is DatabaseStorage.Opened.Failed -> r.kind.name
    }

    /** I-3: the last open is Ready with census 25, or a failure in the allowed set with I-1b true. */
    private fun i3(final: DatabaseStorage.Opened?): String? = when (final) {
        is DatabaseStorage.Opened.Ready -> if (verifiedInPlace() || !DatabaseStorage.isEncryptedDb(db) && !db.exists()) null else "I-3: Ready without census 25"
        is DatabaseStorage.Opened.Failed -> if (final.kind in setOf(StorageFailure.CONVERSION_INTERRUPTED, StorageFailure.CONVERSION_FAILED, StorageFailure.CONVERSION_PENDING)) null else "I-3: ${final.kind}"
        null -> "I-3: still killed"
    }

    // ------------------------------------------------------------ the harness

    private class First(val killed: Boolean, val result: DatabaseStorage.Opened?)

    private class Result(val k: Int, val label: String, val outcomes: List<String>, val violations: List<String>)

    /** Heals with up to three healthy opens; stops at the first Ready. */
    private fun heal(run: Run): List<DatabaseStorage.Opened?> {
        val out = ArrayList<DatabaseStorage.Opened?>()
        repeat(3) { val r = run.open(); out += r; if (r is DatabaseStorage.Opened.Ready) return out }
        return out
    }

    /** The unkilled run's operations of the first action, with their labels. */
    private fun dryRun(sc: Scenario): Pair<List<WalKeepLedger.Op>, List<String>> {
        val run = Run(sc)
        val first = run.first(Int.MAX_VALUE)
        assertTrue("${sc.id}: no kill was asked for", !first.killed)
        val firstOps = run.ledger.ops.toList()
        val outcomes = (if (sc.erase) emptyList() else listOf(kindOf(first.result))) + heal(run).map { kindOf(it) }
        assertEquals("${sc.id} unkilled: ${run.violations}", emptyList<String>(), run.violations)
        return firstOps to outcomes
    }

    private fun depth1(sc: Scenario, ks: List<Int>, labelOf: (Int) -> String): List<Result> = ks.map { k ->
        val run = Run(sc)
        if (!run.first(k).killed) fail("${sc.id} k=$k: Killed must escape the first action (no runCatching or catch (t: Throwable) may swallow it)")
        val healed = heal(run)
        Result(k, labelOf(k), healed.map { kindOf(it) }, run.violations.toList() + listOfNotNull(i3(healed.lastOrNull())))
    }

    /** Depth 2: a kill at k1 in the first action, then at every k2 of the first re-open. */
    private fun depth2(sc: Scenario, k1s: List<Int>, check: (Int, Int, List<String>, Run) -> Unit) {
        for (k1 in k1s) {
            var k2 = 1
            while (true) {
                val run = Run(sc)
                if (!run.first(k1).killed) fail("${sc.id} k1=$k1: Killed must escape")
                val before = run.ledger.count
                val second = run.open(k2)
                if (second != null) break                                                  // past the re-open's last operation
                assertTrue("Killed escaped the re-open after an operation", run.ledger.count > before)
                val healed = heal(run)
                val outcomes = healed.map { kindOf(it) }
                i3(healed.lastOrNull())?.let { run.violations += it }
                check(k1, k2, outcomes, run)
                k2++
            }
        }
    }

    private fun assertClean(sc: Scenario, results: List<Result>) {
        val bad = results.filter { it.violations.isNotEmpty() }
        assertTrue("${sc.id}: " + bad.joinToString("\n") { "k=${it.k} (${it.label}) ${it.outcomes}: ${it.violations}" }, bad.isEmpty())
    }

    /** I-3's general form, plus "Ready eventually" for the scenarios whose only allowed end is Ready. */
    private fun generic(sc: Scenario, readyAtEnd: Boolean) {
        val (ops, _) = dryRun(sc)
        val results = depth1(sc, ops.indices.map { it + 1 }) { ops[it - 1].label }
        assertClean(sc, results)
        if (readyAtEnd) results.forEach { assertEquals("${sc.id} k=${it.k} (${it.label})", "READY", it.outcomes.last()) }
        depth2(sc, ops.indices.map { it + 1 }) { k1, k2, outcomes, run ->
            assertTrue("${sc.id} k1=$k1 k2=$k2 $outcomes: ${run.violations}", run.violations.isEmpty())
            if (readyAtEnd) assertEquals("${sc.id} k1=$k1 k2=$k2", "READY", outcomes.last())
            else assertTrue("${sc.id} k1=$k1 k2=$k2 $outcomes", outcomes.last() in setOf("READY", "CONVERSION_INTERRUPTED", "CONVERSION_FAILED", "CONVERSION_PENDING"))
        }
    }

    @Test fun sA_aFreshConversion() = generic(sA, readyAtEnd = false)
    @Test fun sB_f7_keyLost() = generic(sB, readyAtEnd = false)
    @Test fun sC_m4_keyOk() = generic(sC, readyAtEnd = false)
    @Test fun sD_theInterruptedSwap_keyLost() = generic(sD, readyAtEnd = false)
    @Test fun sE_line362Fails_thenKillsDuring364() = generic(sE, readyAtEnd = false)
    @Test fun sF_theKeyVanishesAfterTheExport_thenKillsDuring375And376() = generic(sF, readyAtEnd = false)

    /** R5: inside :264 (side files first) no orphan; the next start is Missing, keyLost removes the rest: Ready for every k. */
    @Test fun sB2_killsInsideLine264_alwaysReady() = generic(sB2, readyAtEnd = true)

    /** W-3: :393's approved snapshot deletes run first, then strayPlan refuses: CONVERSION_INTERRUPTED for every k. */
    @Test fun sG_aCaseAConflict_isInterruptedForEveryK() {
        val (ops, outcomes) = dryRun(sG)
        assertEquals(listOf("CONVERSION_INTERRUPTED", "CONVERSION_INTERRUPTED", "CONVERSION_INTERRUPTED", "CONVERSION_INTERRUPTED"), outcomes)
        assertTrue("only :393's four snapshot deletes run before the refusal", ops.size == 4 && ops.all { it.delete && it.site == "recoverInterruptedConversion" })
        val results = depth1(sG, ops.indices.map { it + 1 }) { ops[it - 1].label }
        assertClean(sG, results)
        results.forEach { assertEquals("k=${it.k}", "CONVERSION_INTERRUPTED", it.outcomes.last()) }
        depth2(sG, ops.indices.map { it + 1 }) { k1, k2, o, run -> assertEquals("k1=$k1 k2=$k2", "CONVERSION_INTERRUPTED", o.last()); assertTrue(run.violations.toString(), run.violations.isEmpty()) }
    }

    /**
     * S-h (R5, LOW-5): the user's erase, killed after each of its operations, then healthy opens. After `<db>` and before
     * `<db>-wal`: CONVERSION_INTERRUPTED (case A, CONTENT). Later: Ready. The cells where :425 restores the Y4 `.previous` are
     * P-16's pre-existing resurrection, recorded as known, not passed (plan R7 section 5.2). I-1a does not apply: the user's own
     * erase removes the originals; I-4 applies to every delete Riyo makes.
     */
    @Test fun sH_anInterruptedUserErase_whileAY4PreviousExists() {
        val (ops, _) = dryRun(sH)
        assertTrue("the erase goes through the :101 seam", ops.isNotEmpty() && ops.all { it.site == "discardAndStartFresh" })
        val results = depth1(sH, ops.indices.map { it + 1 }) { ops[it - 1].file.name }
        assertClean(sH, results)
        results.forEach { r ->
            val expected = if (ops[r.k - 1].file.path == db.path) "CONVERSION_INTERRUPTED" else "READY"
            assertEquals("k=${r.k} after ${r.label}", expected, r.outcomes.last())
        }
        depth2(sH, ops.indices.map { it + 1 }) { k1, k2, o, run ->
            assertTrue("k1=$k1 k2=$k2 ${run.violations}", run.violations.isEmpty())
            assertTrue("k1=$k1 k2=$k2 $o", o.last() in setOf("READY", "CONVERSION_INTERRUPTED"))
            if (ops[k1 - 1].file.path == db.path) assertEquals("k1=$k1 k2=$k2", "CONVERSION_INTERRUPTED", o.last())
        }
    }

    /** S-k (R4, MED-4): T-13's state with the key Lost. keyLost returns before :262: no operation at all, nothing deleted. */
    @Test fun sK_aPlaintextDbAndAnEncryptedPrevious_keyLost_isInterrupted_nothingDeleted() {
        val (ops, outcomes) = dryRun(sK)
        assertEquals("no operation, so no kill point", 0, ops.size)
        assertTrue(outcomes.all { it == "CONVERSION_INTERRUPTED" })
        assertTrue("the key file is kept", keyFile.readBytes().contentEquals(ByteArray(10) { 1 }))
        assertTrue(f(".previous").readBytes().contentEquals(encryptedPrevious) && f(".previous-wal").readBytes().contentEquals(encryptedPreviousWal))
    }

    // ------------------------------------------------------------ S-i and S-j: outcomes by kill region (plan R7 section 5.2)

    private fun region(op: WalKeepLedger.Op, firstM1: Int) = when {
        op.label == "pre" && op.index < firstM1 -> "before M1"
        op.label == "375-main" -> "375 main"
        op.label == "375" -> "375 after the main"
        else -> op.label
    }

    private fun regionsOf(ops: List<WalKeepLedger.Op>): List<String> {
        val firstM1 = ops.firstOrNull { it.label == "M1" }?.index ?: Int.MAX_VALUE
        return ops.map { region(it, firstM1) }
    }

    private fun sI(sc: Scenario) {
        val (ops, unkilled) = dryRun(sc)
        assertEquals("unkilled: the fault fires at :373, then the next open converts", listOf("CONVERSION_FAILED", "READY"), unkilled)
        val regions = regionsOf(ops)
        assertTrue("the first open has regions before M1, M1, F7, 375 and 376: $regions", regions.containsAll(listOf("before M1", "M1", "F7", "375 main", "376")))
        val results = depth1(sc, ops.indices.map { it + 1 }) { regions[it - 1] }
        assertClean(sc, results)
        results.forEach { r ->
            val expected = when (r.label) {
                "before M1" -> listOf("CONVERSION_FAILED", "READY")
                "M1", "F7", "375 after the main", "376" -> listOf("READY")
                "375 main" -> if (sc.fault == Fault.SI1) listOf("CONVERSION_INTERRUPTED", "CONVERSION_INTERRUPTED", "CONVERSION_INTERRUPTED") else listOf("READY")
                else -> error("unexpected region ${r.label}")
            }
            assertEquals("${sc.id} k=${r.k} (${r.label})", expected, r.outcomes)
        }
        // Depth 2: only the final outcome, plus I-4 and I-5 where they apply (R7, MED-1).
        depth2(sc, ops.indices.map { it + 1 }) { k1, k2, o, run ->
            val inShape1 = sc.fault == Fault.SI1 && run.ledger.kills.any { it.label == "375-main" }
            assertEquals("${sc.id} k1=$k1 k2=$k2 $o", if (inShape1) "CONVERSION_INTERRUPTED" else "READY", o.last())
            assertTrue("${sc.id} k1=$k1 k2=$k2 ${run.violations}", run.violations.none { it.startsWith("I-4") || it.startsWith("I-5") })
        }
    }

    @Test fun sI1_aContentConvertWal_andTheOneShotCheckFault() = sI(sI1)
    @Test fun sI2_noConvertWal_andTheOneShotCheckFault() = sI(sI2)
    @Test fun sI2_anEmptyConvertWal_andTheOneShotCheckFault_W6() = sI(sI2Empty)

    /** S-j (R7, LOW-1): kills inside M1 (:357), inside F-7 (:362) and inside the retire (:379 -> :285); strict I-5 throughout. */
    @Test fun sJ_killsInsideM1_F7_andTheRetire_strictI5() {
        val (ops, unkilled) = dryRun(sJ)
        assertEquals(listOf("READY"), unkilled.take(1))
        val regions = regionsOf(ops)
        val ks = ops.indices.map { it + 1 }.filter { regions[it - 1] in setOf("M1", "F7", "retire") }
        assertTrue("S-j's kill points: $regions", ks.isNotEmpty() && setOf("M1", "F7", "retire").all { it in ks.map { k -> regions[k - 1] } })
        val results = depth1(sJ, ks) { regions[it - 1] }
        assertClean(sJ, results)
        results.forEach { assertEquals("k=${it.k} (${it.label})", listOf("READY"), it.outcomes) }
        depth2(sJ, ks) { k1, k2, o, run ->
            assertEquals("k1=$k1 k2=$k2", "READY", o.last())
            assertTrue("k1=$k1 k2=$k2 ${run.violations}", run.violations.isEmpty())
        }
    }

    /** S-j, the seam-forced failed rollback: :364 refuses under F-1, :365 is a guarded no-op, CONVERSION_FAILED; then H folds, Ready. */
    @Test fun sJ_theForcedFailedRollback_isFailedThenReady_strictI5() {
        val (_, outcomes) = dryRun(sJRollback)
        assertEquals(listOf("CONVERSION_FAILED", "READY"), outcomes)
    }

    // ------------------------------------------------------------ W-1: the one-shot fault resets per run

    @Test fun w1_theFiredFlagResetsAtTheStartOfEveryRun_andPersistsAcrossItsOpens() {
        val a = Run(sI1)
        assertEquals("CONVERSION_FAILED", kindOf(a.first(Int.MAX_VALUE).result))
        assertTrue(a.fake.fired)
        assertEquals("the fault is spent for the rest of this run", "READY", kindOf(a.open()))
        val b = Run(sI1)
        assertTrue("a new run has a new converter", a.fake !== b.fake && !b.fake.fired)
        assertEquals("so the fault fires again", "CONVERSION_FAILED", kindOf(b.first(Int.MAX_VALUE).result))
    }

    // ------------------------------------------------------------ controls: each planted fault trips its oracle

    /** (i) A planted :297-style delete (the fold's source deleted instead of renamed) trips I-1a. */
    @Test fun control_i_aPlanted297Delete_tripsI1a() {
        val run = Run(sC)
        run.ledger.failRename = { a, _ -> if (a.name.endsWith(".previous-wal")) { a.delete(); true } else false }
        run.first(Int.MAX_VALUE)
        assertTrue(run.violations.toString(), run.violations.any { it.startsWith("I-1a") })
    }

    /** (ii) A planted overwrite (the M1 target made to exist first) trips I-4. */
    @Test fun control_ii_aPlantedOverwrite_tripsI4() {
        val run = Run(sA)
        run.ledger.beforeRename = { _, b -> if (b.path == f(".previous").path && !b.exists()) b.writeText("in the way") }
        run.first(Int.MAX_VALUE)
        assertTrue(run.violations.toString(), run.violations.any { it.startsWith("I-4") && it.contains("onto the existing") })
    }

    /** (iii) A planted skip-on-conflict (the stray WAL left beside the encrypted <db>) trips I-2. */
    @Test fun control_iii_aPlantedSkipOnConflict_tripsI2() {
        val run = Run(sA)
        encryptedCopy(f("")); f("-wal").writeBytes(original.wal)
        checkAfterOperation(run)
        assertTrue(run.violations.toString(), run.violations.any { it.startsWith("I-2") })
    }

    /** (iv) A planted "fold without .convert" in S-h (k = 1) and in S-i1's shape 1 trips I-3's per-k outcome. */
    @Test fun control_iv_aPlantedFoldWithoutConvert_tripsI3() {
        val h = Run(sH)
        assertTrue(h.first(1).killed)
        f("-wal").renameTo(f(".previous-wal")); f("-shm").delete()                         // the planted fold (no .convert), the -shm dropped
        assertTrue("the planted fold lets the foreign WAL be converted, so the expected CONVERSION_INTERRUPTED does not hold",
            kindOf(heal(h).last()) != "CONVERSION_INTERRUPTED")
        val (ops, _) = dryRun(sI1)
        val k = ops.indexOfFirst { it.label == "375-main" } + 1
        val i = Run(sI1)
        assertTrue(i.first(k).killed)
        f(".previous-wal").takeIf { it.exists() }?.delete(); f("-wal").renameTo(f(".previous-wal"))
        assertTrue("shape 1 folded without .convert does not refuse", kindOf(heal(i).last()) != "CONVERSION_INTERRUPTED")
    }

    /** (v) A planted unguarded P-9 delete (what an unguarded :365 would remove) in S-j's failed rollback trips I-5. */
    @Test fun control_v_aPlantedUnguardedP9Delete_tripsI5() {
        val run = Run(sJRollback)
        assertEquals("CONVERSION_FAILED", kindOf(run.first(Int.MAX_VALUE).result))
        listOf("-journal", "-shm", "-wal").forEach { f(".convert$it").delete() }
        val v = ArrayList<String>(); checkI5(v)
        assertTrue(v.toString(), v.isNotEmpty())
    }

    /** (vi) A planted :265 deletion (of the ENCRYPTED .previous, by keyLost) in S-k trips I-4. */
    @Test fun control_vi_aPlanted265Deletion_tripsI4() {
        val run = Run(sK)
        run.ledger.delete(f(".previous"), siteOverride = "keyLost")
        assertTrue(run.violations.toString(), run.violations.any { it.startsWith("I-4") })
    }

    /** (vii) A planted main-first order at :264 in S-b2 leaves an orphan, and the next open refuses (I-3 per-k: Ready expected). */
    @Test fun control_vii_aPlantedMainFirstAt264_leavesAnOrphan_andTheNextOpenRefuses() {
        val (ops, _) = dryRun(sB2)
        val keyDelete = ops.indexOfFirst { it.file.path == keyFile.path } + 1
        val run = Run(sB2)
        assertTrue(run.first(keyDelete + 4).killed)                                     // past :263's snapshot deletes
        f(".convert").delete()                                                          // what main first would delete first, then the kill
        assertTrue("an orphan", f(".convert-wal").exists() && !f(".convert").exists())
        assertEquals("CONVERSION_INTERRUPTED", kindOf(heal(run).last()))
    }

    /** (viii) A planted "strayPlan without H" in S-j (the bytes left at .convert-wal beside a Ready <db>) trips I-5 (b). */
    @Test fun control_viii_aPlantedStrayPlanWithoutH_tripsI5b() {
        val run = Run(sJ)
        assertEquals("READY", kindOf(run.first(Int.MAX_VALUE).result))
        f("-wal").renameTo(f(".convert-wal"))
        endOfOpen(run, DatabaseStorage.Opened.Ready(pass.toByteArray()))
        assertTrue(run.violations.toString(), run.violations.any { it.startsWith("I-5 (b)") })
    }

    /** The ledger's own I-4 classification: the approved list passes on correct code (S-a) and a delete off the list trips it. */
    @Test fun i4_theApprovedList_passesOnS_a_andADeleteOffTheListTripsIt() {
        val run = Run(sA)
        assertEquals("READY", kindOf(run.first(Int.MAX_VALUE).result))
        assertTrue(run.violations.toString(), run.violations.isEmpty())
        assertTrue("S-a reaches every P-8, P-9 and P-11 site it can", run.ledger.ops.any { it.site == "retireOriginal" } && run.ledger.ops.any { it.site == "encryptExisting" })
        f(".previous").writeText("x".repeat(20))
        run.ledger.delete(f(".previous"), siteOverride = "moveWithWal")
        assertTrue(run.violations.any { it.startsWith("I-4") })
    }
}
