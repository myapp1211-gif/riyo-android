package com.riyo.app.data

import com.riyo.app.data.local.MainKind
import com.riyo.app.data.local.SideKind
import com.riyo.app.data.local.StrayBase
import com.riyo.app.data.local.StrayFold
import com.riyo.app.data.local.StrayPlan
import com.riyo.app.data.local.StrayPlanner
import com.riyo.app.data.local.StraySlot
import com.riyo.app.data.local.StrayView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WAL-KEEP phase 0 plan R7 section 5.3: strayPlan (F-2) over every view, pruned, against an oracle written from the plan's
 * properties p1 to p9, plus the eleven mutants the oracle must reject. Pure: no files, no Android.
 *
 * Built under the owner's Continuous Development Directive, as Master chose (CHOICE_LOG, the WAL-KEEP rows).
 */
class StrayPlanTest {

    // ------------------------------------------------------------ the views

    private val sideStates: List<List<SideKind>> = SideKind.values().let { k -> k.flatMap { a -> k.flatMap { b -> k.map { c -> listOf(a, b, c) } } } }
    /** `inUse` can be true only with an ENCRYPTED `<db>`: 3 + 2 = 5 pairs (R5, LOW-2). */
    private val dbAndInUse: List<Pair<MainKind, Boolean>> =
        MainKind.values().map { it to false } + (MainKind.ENCRYPTED to true)
    private val mains = MainKind.values().toList()

    /** 5 × 4 × 4 × 27³ × 2 = 3,149,280 (plan R7 section 5.3). */
    private val viewCount = dbAndInUse.size * mains.size * mains.size * 27 * 27 * 27 * 2

    /** The view for an integer index; no text is built per view. */
    private fun view(index: Int): StrayView {
        var i = index
        val kept = i % 2 == 1; i /= 2
        val cs = sideStates[i % 27]; i /= 27
        val ps = sideStates[i % 27]; i /= 27
        val ds = sideStates[i % 27]; i /= 27
        val c = mains[i % 4]; i /= 4
        val p = mains[i % 4]; i /= 4
        val (d, inUse) = dbAndInUse[i]
        return StrayView(d, p, c, ds, ps, cs, inUse, kept)
    }

    private fun StrayView.with(keptTaken: Boolean = this.keptTaken, convertSide: List<SideKind> = this.convertSide, convert: MainKind = this.convert) =
        StrayView(db, previous, convert, dbSide, previousSide, convertSide, inUse, keptTaken)

    private fun describe(v: StrayView) = "db=${v.db} prev=${v.previous} convert=${v.convert} dbSide=${v.dbSide} prevSide=${v.previousSide} " +
        "convertSide=${v.convertSide} inUse=${v.inUse} keptTaken=${v.keptTaken}"

    // ------------------------------------------------------------ the oracle (written from the plan, not from the code)

    /** A plan as the oracle sees it. [removals] exists only so a mutant that deletes can be expressed; strayPlan has none. */
    private class Out(val refuse: Boolean, val setAsides: List<StraySlot>, val folds: List<StrayFold>, val removals: List<StraySlot> = emptyList()) {
        val empty get() = !refuse && setAsides.isEmpty() && folds.isEmpty() && removals.isEmpty()
    }
    private fun out(p: StrayPlan): Out = when (p) {
        is StrayPlan.Refuse -> Out(true, emptyList(), emptyList())
        is StrayPlan.None -> Out(false, emptyList(), emptyList())
        is StrayPlan.Moves -> Out(false, p.setAsides, p.folds)
    }

    private val WAL = StrayPlanner.WAL
    private val SHM = StrayPlanner.SHM
    private val JOURNAL = StrayPlanner.JOURNAL
    private val sidesIdx = listOf(WAL, SHM, JOURNAL)

    private fun main(v: StrayView, b: StrayBase) = when (b) { StrayBase.DB -> v.db; StrayBase.PREVIOUS -> v.previous; StrayBase.CONVERT -> v.convert }
    private fun sides(v: StrayView, b: StrayBase) = when (b) { StrayBase.DB -> v.dbSide; StrayBase.PREVIOUS -> v.previousSide; StrayBase.CONVERT -> v.convertSide }
    private fun kind(v: StrayView, s: StraySlot): SideKind = sides(v, s.base)[s.side - 1]
    private fun exists(v: StrayView, s: StraySlot) = if (s.side == 0) main(v, s.base) != MainKind.ABSENT else kind(v, s) != SideKind.ABSENT
    private fun data(sides: List<SideKind>) = sides[WAL - 1] == SideKind.CONTENT || sides[JOURNAL - 1] == SideKind.CONTENT
    private fun present(sides: List<SideKind>) = sides.any { it != SideKind.ABSENT }
    private fun existingSides(v: StrayView, b: StrayBase) = sidesIdx.filter { sides(v, b)[it - 1] != SideKind.ABSENT }.map { StraySlot(b, it) }

    private fun isF(v: StrayView) = (v.db == MainKind.OTHER && data(v.dbSide) && v.previous == MainKind.PLAINTEXT) ||
        (v.previous == MainKind.OTHER && data(v.previousSide) && v.db == MainKind.PLAINTEXT)
    private fun isA(v: StrayView) = v.db == MainKind.ABSENT && v.previous == MainKind.PLAINTEXT && present(v.dbSide)
    private fun isAPrime(v: StrayView) = v.db == MainKind.ABSENT && (v.previous == MainKind.ENCRYPTED || v.previous == MainKind.OTHER) && present(v.dbSide)
    private fun isB(v: StrayView) = v.db == MainKind.PLAINTEXT && v.previous == MainKind.ABSENT && present(v.previousSide)
    private fun isH(v: StrayView) = v.convert == MainKind.ABSENT && present(v.convertSide)
    private fun hFolds(v: StrayView) = v.db == MainKind.ENCRYPTED && !v.inUse

    /** A CONTENT conflict: a data side (-wal or -journal) with content on both sides of a fold. */
    private fun contentConflict(from: List<SideKind>, to: List<SideKind>) =
        listOf(WAL, JOURNAL).any { from[it - 1] == SideKind.CONTENT && to[it - 1] == SideKind.CONTENT }

    /** Strays of the case that applies (A, A-prime, B and H). */
    private fun strays(v: StrayView): Set<StraySlot> = buildSet {
        if (isH(v)) addAll(existingSides(v, StrayBase.CONVERT))
        if (isA(v) || isAPrime(v)) addAll(existingSides(v, StrayBase.DB))
        if (isB(v)) addAll(existingSides(v, StrayBase.PREVIOUS))
    }

    /** The fold cases' targets that F-2.2 may set aside in a conflict: -shm or EMPTY, beside an existing stray of the same side. */
    private fun conflictTargets(v: StrayView): Set<StraySlot> = buildSet {
        fun add(from: StrayBase, to: StrayBase) = sidesIdx.forEach { s ->
            val t = StraySlot(to, s)
            if (sides(v, from)[s - 1] != SideKind.ABSENT && (s == SHM || kind(v, t) == SideKind.EMPTY) && exists(v, t)) add(t)
        }
        if (isH(v) && hFolds(v)) add(StrayBase.CONVERT, StrayBase.DB)
        if (isA(v) && v.convert == MainKind.ENCRYPTED) add(StrayBase.DB, StrayBase.PREVIOUS)
        if (isB(v)) add(StrayBase.PREVIOUS, StrayBase.DB)
    }

    /** The A-prime-only exception of p4: every set-aside of the keptTaken = false plan is A-prime's (a `<db>` side, `<db>` absent). */
    private fun onlyAPrimeSetAsides(v: StrayView, o: Out) = isAPrime(v) && o.setAsides.all { it.base == StrayBase.DB }

    /** Returns the first property the plan breaks, or null. [planner] supplies the keptTaken = false plan p4 refers to. */
    private fun violation(v: StrayView, o: Out, planner: (StrayView) -> StrayPlan): String? {
        // (p4) Refuse exactly in the listed states.
        val hConflict = isH(v) && hFolds(v) && contentConflict(v.convertSide, v.dbSide)
        val hOrphan = isH(v) && !hFolds(v) && data(v.convertSide)
        val aNoConvert = isA(v) && v.convert != MainKind.ENCRYPTED && data(v.dbSide)
        val aConflict = isA(v) && v.convert == MainKind.ENCRYPTED && contentConflict(v.dbSide, v.previousSide)
        val bConflict = isB(v) && contentConflict(v.previousSide, v.dbSide)
        val keptRefuse = v.keptTaken && out(planner(v.with(keptTaken = false))).let { base ->
            !base.refuse && base.setAsides.isNotEmpty() && !onlyAPrimeSetAsides(v, base)
        }
        val expectRefuse = isF(v) || aNoConvert || aConflict || bConflict || hConflict || hOrphan || keptRefuse
        if (o.refuse != expectRefuse) return "p4 (Refuse exactly in the listed states): expected refuse=$expectRefuse"
        // (p8) F and D together: Refuse.
        if (isF(v) && !o.refuse) return "p8 (F before D)"
        if (o.refuse) {
            // (p6) a main-component Refuse never without a plaintext main (H's refusals without one are N-5).
            val hReason = hConflict || hOrphan || (v.keptTaken && isH(v) && out(planner(v.with(keptTaken = false))).setAsides.any { it.base == StrayBase.CONVERT || (hFolds(v) && it.base == StrayBase.DB) })
            if (!hReason && v.db != MainKind.PLAINTEXT && v.previous != MainKind.PLAINTEXT) return "p6 (main-component Refuse without a plaintext main)"
            return null
        }
        // (p7) no plan removes a file.
        if (o.removals.isNotEmpty()) return "p7 (a plan removed a file)"
        val setAside = o.setAsides.toSet()
        // (p1) no fold or set-aside has an existing target.
        if (v.keptTaken && o.setAsides.isNotEmpty()) return "p1 (a set-aside onto an existing kept name)"
        for (f in o.folds) if (exists(v, f.to) && f.to !in setAside) return "p1 (a fold onto an existing file)"
        for (f in o.folds) {
            if (f.from.side != f.to.side || f.from.side !in sidesIdx) return "p3 (a fold that is not side to same side)"
            val toMain = main(v, f.to.base)
            val hFold = f.from.base == StrayBase.CONVERT && f.to.base == StrayBase.DB && v.db == MainKind.ENCRYPTED && !v.inUse
            // (p9) H never folds into a <db> in use.
            if (f.from.base == StrayBase.CONVERT && f.to.base == StrayBase.DB && v.inUse) return "p9 (H folded into a <db> in use)"
            // (p2) nothing folds into an ENCRYPTED or OTHER main, except H's fold.
            if (toMain != MainKind.PLAINTEXT && !hFold) return "p2 (a fold into a non-plaintext main)"
            // (p3) folds only in A (with an ENCRYPTED .convert), B, or H.
            val aFold = f.from.base == StrayBase.DB && f.to.base == StrayBase.PREVIOUS && isA(v) && v.convert == MainKind.ENCRYPTED
            val bFold = f.from.base == StrayBase.PREVIOUS && f.to.base == StrayBase.DB && isB(v)
            if (!(aFold || bFold || (hFold && isH(v)))) return "p3 (a fold outside A, B and H)"
            if (!exists(v, f.from)) return "p7 (a fold of a file that does not exist)"
        }
        // (p7) every set-aside is a -shm or EMPTY side file of a stray or a conflict target; no main, no CONTENT data file.
        val targets = conflictTargets(v)
        val stray = strays(v)
        for (s in o.setAsides) {
            if (s.side == 0) return "p7 (strayPlan set a main file aside; that belongs to F-3 and F-5)"
            if (!exists(v, s)) return "p7 (a set-aside of a file that does not exist)"
            if (s.side != SHM && kind(v, s) != SideKind.EMPTY) return "p7 (a CONTENT data file set aside)"
            if (s !in stray && s !in targets) return "p7 (a non-stray file renamed)"
        }
        val sources = o.setAsides + o.folds.map { it.from }
        if (sources.size != sources.toSet().size) return "p7 (a file moved twice)"
        for (f in o.folds) if (f.from !in stray) return "p7 (a non-stray file renamed)"
        // (p7) completeness: no case-A, B or H stray remains; in A-prime only its CONTENT strays, or every stray under keptTaken.
        val moved = sources.toSet()
        for (s in stray) if (s !in moved) {
            val aPrimeLeft = s.base == StrayBase.DB && isAPrime(v) && (v.keptTaken || (s.side != SHM && kind(v, s) == SideKind.CONTENT))
            if (!aPrimeLeft) return "p7 (a stray remains: $s)"
        }
        // (p5) never None when A, B or H has a stray that can be folded or set aside and there is no refusal reason.
        if (o.empty && (isA(v) || isB(v) || isH(v))) return "p5 (None with a stray to fold or set aside)"
        return null
    }

    /** Walks [range] of views; returns the first counterexample's text, or null. Only that one is formatted. */
    private fun walk(planner: (StrayView) -> StrayPlan, mutant: ((StrayView) -> Out)? = null, indices: Sequence<Int>): String? {
        for (i in indices) {
            val v = view(i)
            val o = mutant?.invoke(v) ?: out(planner(v))
            val bad = violation(v, o, planner)
            if (bad != null) return "$bad at ${describe(v)}"
        }
        return null
    }

    // ------------------------------------------------------------ the real strayPlan over every view

    @Test fun strayPlan_holdsP1toP9_atEveryPrunedView_withinTheTimeBudget() {
        assertEquals("the pruned count (plan R7 section 5.3)", 3_149_280, viewCount)
        val started = System.nanoTime()
        // Estimate on the first 100,000 views; past 5 minutes the walk falls back (plan R7 section 5.3; later item 7h: the seed is recorded).
        assertNull(walk(StrayPlanner::plan, indices = (0 until 100_000).asSequence()))
        val projected = (System.nanoTime() - started) / 100_000.0 * viewCount
        if (projected <= 5 * 60e9) {
            assertNull(walk(StrayPlanner::plan, indices = (100_000 until viewCount).asSequence()))
            println("StrayPlanTest: full walk of $viewCount views in ${(System.nanoTime() - started) / 1_000_000} ms")
        } else {
            val seed = 20261128L
            println("StrayPlanTest: projected ${projected / 1e9} s for the full walk; FALLBACK used, seed $seed")
            assertNull("H over 46,656 views", walkH())
            assertNull("the main component over 93,312 views", walkMain())
            val rnd = java.util.Random(seed)
            assertNull("seeded sample", walk(StrayPlanner::plan, indices = generateSequence { rnd.nextInt(viewCount) }.take(200_000)))
        }
    }

    /**
     * Fallback walk 1: case H exhaustively, 4 `<db>` kinds × 2 inUse × 4 `.convert` kinds × 27 `<db>` sides × 27 `.convert` sides
     * × 2 keptTaken = 46,656 views, with `.previous` absent.
     */
    private fun walkH(): String? {
        var n = 0
        for (d in mains) for (inUse in listOf(false, true)) for (c in mains) for (ds in sideStates) for (cs in sideStates) for (k in listOf(false, true)) {
            n++
            val v = StrayView(d, MainKind.ABSENT, c, ds, sideStates[0], cs, inUse, k)
            violation(v, out(StrayPlanner.plan(v)), StrayPlanner::plan)?.let { return "$it at ${describe(v)}" }
        }
        assertEquals(46_656, n)
        return null
    }

    /**
     * Fallback walk 2: the main component exhaustively, 4 × 4 × 4 main kinds × 27 `<db>` sides × 27 `.previous` sides × 2
     * keptTaken = 93,312 views, with no `.convert` side file and inUse false.
     */
    private fun walkMain(): String? {
        var n = 0
        for (d in mains) for (p in mains) for (c in mains) for (ds in sideStates) for (ps in sideStates) for (k in listOf(false, true)) {
            n++
            val v = StrayView(d, p, c, ds, ps, sideStates[0], false, k)
            violation(v, out(StrayPlanner.plan(v)), StrayPlanner::plan)?.let { return "$it at ${describe(v)}" }
        }
        assertEquals(93_312, n)
        return null
    }

    // ------------------------------------------------------------ named views (readable anchors for the walk)

    private val none = listOf(SideKind.ABSENT, SideKind.ABSENT, SideKind.ABSENT)
    private fun s(wal: SideKind = SideKind.ABSENT, shm: SideKind = SideKind.ABSENT, journal: SideKind = SideKind.ABSENT) = listOf(wal, shm, journal)

    @Test fun f7_withAnEncryptedConvert_foldsTheStraysIntoPrevious() {
        val v = StrayView(MainKind.ABSENT, MainKind.PLAINTEXT, MainKind.ENCRYPTED, s(SideKind.CONTENT, SideKind.CONTENT), none, none, false, false)
        val p = StrayPlanner.plan(v) as StrayPlan.Moves
        assertEquals(setOf(StrayFold(StraySlot(StrayBase.DB, WAL), StraySlot(StrayBase.PREVIOUS, WAL)), StrayFold(StraySlot(StrayBase.DB, SHM), StraySlot(StrayBase.PREVIOUS, SHM))), p.folds.toSet())
        assertTrue(p.setAsides.isEmpty())
    }

    @Test fun f7_withoutConvert_contentRefuses_shmAndEmptyAreSetAside() {
        assertEquals(StrayPlan.Refuse, StrayPlanner.plan(StrayView(MainKind.ABSENT, MainKind.PLAINTEXT, MainKind.ABSENT, s(SideKind.CONTENT), none, none, false, false)))
        val p = StrayPlanner.plan(StrayView(MainKind.ABSENT, MainKind.PLAINTEXT, MainKind.ABSENT, s(SideKind.EMPTY, SideKind.CONTENT), none, none, false, false)) as StrayPlan.Moves
        assertEquals(setOf(StraySlot(StrayBase.DB, WAL), StraySlot(StrayBase.DB, SHM)), p.setAsides.toSet()); assertTrue(p.folds.isEmpty())
    }

    @Test fun caseH_foldsIntoAnEncryptedDbNotInUse_refusesBesideOneInUse() {
        val orphan = s(SideKind.CONTENT)
        val fold = StrayPlanner.plan(StrayView(MainKind.ENCRYPTED, MainKind.PLAINTEXT, MainKind.ABSENT, none, none, orphan, false, false)) as StrayPlan.Moves
        assertEquals(listOf(StrayFold(StraySlot(StrayBase.CONVERT, WAL), StraySlot(StrayBase.DB, WAL))), fold.folds)
        assertEquals("N-5 (a)", StrayPlan.Refuse, StrayPlanner.plan(StrayView(MainKind.ENCRYPTED, MainKind.ABSENT, MainKind.ABSENT, none, none, orphan, true, false)))
        val shm = StrayPlanner.plan(StrayView(MainKind.ENCRYPTED, MainKind.ABSENT, MainKind.ABSENT, none, none, s(shm = SideKind.CONTENT), true, false)) as StrayPlan.Moves
        assertEquals(listOf(StraySlot(StrayBase.CONVERT, SHM)), shm.setAsides)
    }

    @Test fun keptTaken_refuses_exceptAPrimeAlone_whichLeavesItsStrays() {
        val a = StrayView(MainKind.ABSENT, MainKind.PLAINTEXT, MainKind.ABSENT, s(shm = SideKind.CONTENT), none, none, false, true)
        assertEquals(StrayPlan.Refuse, StrayPlanner.plan(a))
        val aPrime = StrayView(MainKind.ABSENT, MainKind.ENCRYPTED, MainKind.ABSENT, s(SideKind.EMPTY, SideKind.CONTENT), none, none, false, true)
        assertEquals("A-prime never refuses; it leaves its strays", StrayPlan.None, StrayPlanner.plan(aPrime))
        val aPrimeAndH = StrayView(MainKind.ABSENT, MainKind.ENCRYPTED, MainKind.ABSENT, s(SideKind.EMPTY), none, s(shm = SideKind.CONTENT), false, true)
        assertEquals("H's collision still refuses", StrayPlan.Refuse, StrayPlanner.plan(aPrimeAndH))
    }

    @Test fun caseC_neverFoldsIntoAnEncryptedMain() {
        assertEquals(StrayPlan.None, StrayPlanner.plan(StrayView(MainKind.ENCRYPTED, MainKind.ABSENT, MainKind.ABSENT, none, s(SideKind.CONTENT, SideKind.CONTENT), none, false, false)))
    }

    // ------------------------------------------------------------ mutants the oracle must reject (each stops at its first counterexample)

    private val all get() = (0 until viewCount).asSequence()
    private fun rejected(name: String, mutant: (StrayView) -> Out, planner: (StrayView) -> StrayPlan = StrayPlanner::plan) =
        assertNotNull("the oracle must reject the mutant: $name", walk(planner, mutant, all))
    private fun real(v: StrayView) = out(StrayPlanner.plan(v))

    @Test fun mutant_theShippedSkipRule_isRejected_p4() = rejected("the shipped :415-418 skip rule (fold if the target is free, skip otherwise)", { v ->
        if (v.db == MainKind.ABSENT && v.previous != MainKind.ABSENT && present(v.dbSide))
            Out(false, emptyList(), sidesIdx.filter { v.dbSide[it - 1] != SideKind.ABSENT && v.previousSide[it - 1] == SideKind.ABSENT }
                .map { StrayFold(StraySlot(StrayBase.DB, it), StraySlot(StrayBase.PREVIOUS, it)) })
        else Out(false, emptyList(), emptyList())
    })

    @Test fun mutant_foldIntoAnyMain_isRejected_p2() = rejected("fold case C into the encrypted main", { v ->
        if (v.db == MainKind.ENCRYPTED && v.previous == MainKind.ABSENT && present(v.previousSide) && v.convert != MainKind.ABSENT)
            Out(false, emptyList(), existingSides(v, StrayBase.PREVIOUS).filter { kind(v, StraySlot(StrayBase.DB, it.side)) == SideKind.ABSENT }
                .map { StrayFold(it, StraySlot(StrayBase.DB, it.side)) })
        else real(v)
    })

    @Test fun mutant_dEvaluatedBeforeF_isRejected_p8() = rejected("D before F", { v ->
        if (v.db != MainKind.ABSENT && v.previous != MainKind.ABSENT && !isH(v)) Out(false, emptyList(), emptyList()) else real(v)
    })

    @Test fun mutant_aWithoutTheConvertCondition_isRejected_p4() = rejected("A folds without an encrypted .convert (the R1 rule)", { v ->
        if (isA(v) && v.convert != MainKind.ENCRYPTED && !isH(v)) real(v.with(convert = MainKind.ENCRYPTED)) else real(v)
    })

    @Test fun mutant_aPartialFold_isRejected_p7() = rejected("a partial fold (the last fold dropped)", { v ->
        real(v).let { o -> if (o.folds.isNotEmpty()) Out(false, o.setAsides, o.folds.dropLast(1)) else o }
    })

    @Test fun mutant_deleteInsteadOfSetAside_isRejected_p7() = rejected("a plan that deletes a -shm or EMPTY file instead of setting it aside", { v ->
        real(v).let { o -> if (o.setAsides.isNotEmpty()) Out(false, emptyList(), o.folds, removals = o.setAsides) else o }
    })

    @Test fun mutant_setAsideOntoAnExistingKeptName_isRejected_p1() {
        val ignoresKept: (StrayView) -> StrayPlan = { v -> StrayPlanner.plan(v.with(keptTaken = false)) }
        rejected("a set-aside onto an existing kept name", { v -> out(ignoresKept(v)) }, ignoresKept)
    }

    @Test fun mutant_theR3RuleAWithoutConvertAlwaysRefuses_isRejected_p5() = rejected("A without .convert always refuses (the R3 rule)", { v ->
        if (isA(v) && v.convert != MainKind.ENCRYPTED) Out(true, emptyList(), emptyList()) else real(v)
    })

    @Test fun mutant_hFoldingIntoADbInUse_isRejected_p9() = rejected("H folds into a <db> in use", { v ->
        if (isH(v) && v.db == MainKind.ENCRYPTED && v.inUse) {
            val asIfNotInUse = StrayView(v.db, v.previous, v.convert, v.dbSide, v.previousSide, v.convertSide, false, v.keptTaken)
            real(asIfNotInUse)
        } else real(v)
    })

    @Test fun mutant_noHComponent_isRejected_p5p7() = rejected("a strayPlan with no H component", { v ->
        if (isH(v)) real(v.with(convertSide = none)) else real(v)
    })

    @Test fun mutant_anAPrimeThatRefusesOnKeptTaken_isRejected_p6() = rejected("A-prime refuses on keptTaken", { v ->
        if (isAPrime(v) && v.keptTaken && real(v.with(keptTaken = false)).setAsides.isNotEmpty()) Out(true, emptyList(), emptyList()) else real(v)
    })
}

/**
 * WAL-KEEP phase 0 plan R7 section 5.4: source scans of DatabaseStorage.kt. Each scan's control is a fixture holding the old
 * (or a wrong) text, which must fail the scan.
 */
class WalKeepSourceScanTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }
    private val source = File(app, "src/main/java/com/riyo/app/data/local/DatabaseStorage.kt").readText().replace("\r\n", "\n")

    /** The body of `fun name(` up to its closing brace at class-member indentation. */
    private fun body(text: String, name: String): String {
        val start = text.indexOf("fun $name(")
        check(start >= 0) { "no fun $name" }
        val end = text.indexOf("\n    }\n", start)
        return text.substring(start, if (end < 0) text.length else end)
    }

    private val sidesFirstBranch = "if (tmp.exists()) { if (dbFile.exists()) deleteWithWalSidesFirst(tmp) else deleteWithWal(tmp) }"
    private val sidesFirstGuarded = "if (tmp.exists()) deleteWithWalSidesFirst(tmp)"
    private val mainFirstGuarded = "if (tmp.exists()) deleteWithWal(tmp);"

    private fun occurrences(text: String, s: String): Int { var n = 0; var i = text.indexOf(s); while (i >= 0) { n++; i = text.indexOf(s, i + 1) }; return n }

    /** Every failure of the site and guard scans, for [text]. Empty = pass. */
    private fun siteFailures(text: String): List<String> = buildList {
        val keyLost = body(text, "keyLost")
        val encrypt = body(text, "encryptExisting")
        val promote = body(text, "promote")
        val recover = body(text, "recoverInterruptedConversion")
        // :264 (keyLost), :327 and :340 (encryptExisting): side files first, guarded, no main-first.
        if (occurrences(keyLost, sidesFirstGuarded) != 1 || occurrences(keyLost, "deleteWithWal(tmp)") != 0) add(":264 is not side files first")
        if (occurrences(encrypt, sidesFirstGuarded) != 2 || occurrences(encrypt, "deleteWithWal(tmp)") != 0) add(":327/:340 are not side files first")
        // :359 and :365 (promote): split by dbFile.exists().
        if (occurrences(promote, sidesFirstBranch) != 2 || occurrences(promote, "deleteWithWal(tmp)") != 2) add(":359/:365 are not split by <db>")
        // :402 and :426 side files first; :411 split; :425 main first.
        if (occurrences(recover, "retireOriginal(); $sidesFirstGuarded") != 2) add(":402/:426 are not side files first")
        if (occurrences(recover, sidesFirstBranch) != 1) add(":411 is not split by <db>")
        if (occurrences(recover, "-> { $mainFirstGuarded if (moveWithWal(previous, dbFile))") != 1) add(":425 is not main first")
        if (occurrences(recover, "deleteWithWal(tmp)") != 2 || occurrences(recover, "deleteWithWalSidesFirst(tmp)") != 3) add("recovery has a P-9 site outside the lists")
        // Every P-9 call sits behind the main-present guard, on the same line.
        text.lines().filter { it.contains("deleteWithWal(tmp)") || it.contains("deleteWithWalSidesFirst(tmp)") }
            .filter { line -> !line.trimStart().startsWith("//") && !line.trimStart().startsWith("*") }
            .forEach { line ->
                val calls = Regex("""deleteWithWal(SidesFirst)?\(tmp\)""").findAll(line).count()
                if (!line.contains("if (tmp.exists())") || calls > 2) add("an unguarded P-9 delete: ${line.trim()}")
            }
        val total = occurrences(text, "deleteWithWal(tmp)") + occurrences(text, "deleteWithWalSidesFirst(tmp)")
        if (total != 12) add("P-9 call count is $total, not 12 (4 main-first, 8 side-files-first)")
    }

    @Test fun moveWithWal_hasNoDelete() {
        assertTrue(!Regex("""\bdelete\w*\(""").containsMatchIn(body(source, "moveWithWal")))
        // Control: the shipped text (:297's deleteWithWal(to)) fails.
        assertTrue(Regex("""\bdelete\w*\(""").containsMatchIn("private fun moveWithWal(from: File, to: File): Boolean {\n        deleteWithWal(to)\n"))
    }

    @Test fun everyRenameAndDeleteOfADatabaseFile_isInsideASeamDefault() {
        fun offenders(text: String) = text.lines().filter { Regex("""\.renameTo\(|\.delete\(\)""").containsMatchIn(it) }
            .filterNot { it.contains("private val deleteFile: (File) -> Boolean = { it.delete() },") || it.contains("private val renameFile: (File, File) -> Boolean = { from, to -> from.renameTo(to) },") }
        assertEquals(emptyList<String>(), offenders(source))
        // Control: the shipped :101, :102, :262, :302, :303, :362, :408, :417, :419 lines fail.
        listOf("        files().forEach { it.delete() }", "        keyFile.delete()", "        if (!tmp.renameTo(dbFile)) {", "        if (dbFile.exists() && dbFile.length() == 0L) dbFile.delete()")
            .forEach { assertTrue(it, offenders(it).isNotEmpty()) }
    }

    @Test fun theOldFoldIsGone_strayPlanRunsFirstInKeyLost_andOnceInRecovery() {
        fun failures(text: String) = buildList {
            if (text.contains("SIDE.drop(1).forEach { s ->\n            val stray")) add(":415-418 remain")
            if (text.contains("stray.renameTo(")) add(":417 remains")
            val k = body(text, "keyLost").lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }
            if (k.getOrNull(1) != "Log.w(TAG, \"Database key lost: \$why\")" || k.getOrNull(2) != "if (!strayPlanHolds()) return false") add("strayPlan is not first in keyLost")
            if (occurrences(body(text, "recoverInterruptedConversion"), "strayPlanHolds()") != 1) add("strayPlan is not called once in recovery")
            if (occurrences(text, "strayPlanHolds()") != 3) add("strayPlan is called elsewhere")
        }
        assertEquals(emptyList<String>(), failures(source))
        // Control: the shipped recovery text with :415-418 fails.
        val old = source.replace("        if (!strayPlanHolds()) return interrupted()\n", "        if (!dbFile.exists()) SIDE.drop(1).forEach { s ->\n            val stray = File(dbFile.path + s)\n            if (stray.exists() && !File(previous.path + s).exists()) stray.renameTo(File(previous.path + s))\n        }\n")
        assertTrue(failures(old).isNotEmpty())
    }

    @Test fun noTmpRenameToDbFile_remains() {
        assertTrue(!source.contains("tmp.renameTo(dbFile)"))
        assertTrue("control", "if (!tmp.renameTo(dbFile)) return interrupted()".contains("tmp.renameTo(dbFile)"))
    }

    @Test fun everyP9Delete_isGuarded_andAtExactlyItsSites() {
        assertEquals(emptyList<String>(), siteFailures(source))
        // Controls: each site or branch in the wrong list fails the scan.
        val fixtures = mapOf(
            "sides first at :425" to source.replace("-> { $mainFirstGuarded if (moveWithWal(previous, dbFile))", "-> { if (tmp.exists()) deleteWithWalSidesFirst(tmp); if (moveWithWal(previous, dbFile))"),
            "main first at :264" to source.replace("        if (tmp.exists()) deleteWithWalSidesFirst(tmp)                      // only ever", "        if (tmp.exists()) deleteWithWal(tmp)                      // only ever"),
            "main first in :359's <db>-present branch" to source.replaceFirst(sidesFirstBranch, "if (tmp.exists()) { if (dbFile.exists()) deleteWithWal(tmp) else deleteWithWal(tmp) }"),
            "sides first in :359's <db>-absent branch" to source.replaceFirst(sidesFirstBranch, "if (tmp.exists()) { if (dbFile.exists()) deleteWithWalSidesFirst(tmp) else deleteWithWalSidesFirst(tmp) }"),
            "sides first in :365's <db>-absent branch" to source.replace(sidesFirstBranch + "\n            return false\n        }\n        // WAL-KEEP F-7: no delete", "if (tmp.exists()) { if (dbFile.exists()) deleteWithWalSidesFirst(tmp) else deleteWithWalSidesFirst(tmp) }\n            return false\n        }\n        // WAL-KEEP F-7: no delete"),
            "an unguarded :426" to source.replace("retireOriginal(); if (tmp.exists()) deleteWithWalSidesFirst(tmp); null", "retireOriginal(); deleteWithWalSidesFirst(tmp); null"),
            "the shipped :411" to source.replace("            " + sidesFirstBranch + "\n            return null", "            deleteWithWal(tmp)\n            return null"),
        )
        fixtures.forEach { (name, text) ->
            assertTrue("the fixture must differ from the source: $name", text != source)
            assertTrue("the scan must fail: $name", siteFailures(text).isNotEmpty())
        }
    }

    @Test fun line423_retiresOnlyAPlaintextPrevious() {
        fun ok(text: String): Boolean {
            val branch = body(text, "recoverInterruptedConversion").substringAfter("!dbFile.exists() && verified(tmp, pass) -> {").substringBefore("\n            }")
            val guard = branch.indexOf("if (!isPlaintextDb(previous)) interrupted()")
            val delete = branch.indexOf("deleteWithWal(previous)")
            return guard >= 0 && delete > guard
        }
        assertTrue(ok(source))
        // Control: R4's :423, which deletes any kind.
        assertTrue(!ok(source.replace("                if (!isPlaintextDb(previous)) interrupted()\n                else if (!moveWithWal(tmp, dbFile)) interrupted()", "                if (!moveWithWal(tmp, dbFile)) interrupted()")))
    }

    @Test fun keyLost_hasNoDeleteOfPrevious() {
        assertTrue(!body(source, "keyLost").contains("deleteWithWal(previous)"))
        assertTrue("control: the shipped :265", "if (isPlaintextDb(dbFile)) { if (isPlaintextDb(previous)) Unit else deleteWithWal(previous); return true }".contains("deleteWithWal(previous)"))
    }

    @Test fun theWrapperAndTheSetAsideHelpers_containNoDelete() {
        val noDelete = Regex("""\bdelete\w*\(""")
        listOf("strayPlanHolds", "applyMoves", "setAside", "setAsideOtherMain", "refuseStrays").forEach { f ->
            assertTrue("$f deletes", !noDelete.containsMatchIn(body(source, f)))
        }
        assertTrue(!noDelete.containsMatchIn(source.substringAfter("internal object StrayPlanner {")))
        // Control: a planted deleteFile(shm) in the wrapper fails.
        assertTrue(noDelete.containsMatchIn(body(source, "applyMoves").replace("for (s in plan.setAsides)", "deleteFile(fileOf(s)); for (s in plan.setAsides)")))
    }
}
