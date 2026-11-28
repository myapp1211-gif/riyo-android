package com.riyo.app.domain.mio

import com.riyo.app.domain.mio.MioTestKit.hdfcApp
import com.riyo.app.domain.mio.MioTestKit.sms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** OWNER-MIO-PHASE2-PROMPT-1023, items 4 to 9 and 12: explicit thresholds, "Show amounts", Workspace and Home models, scans. */
class MioPhase2FoundationsTest {
    private val t = ChangeThresholds.forTests()                 // test values only
    private val day = 86_400_000L
    private fun sum(amount: Double, n: Int, days: Int = 30) = PeriodTotal(MoneyTotal.Sum(amount, "INR", n, 0), n, days)

    // ---------------------------------------------------------------- change detection (no baked-in numbers)

    @Test fun thresholdsHaveNoDefaultsSoNoProductNumberIsHidden() {
        val ctor = ChangeThresholds::class.java.declaredConstructors.map { it.parameterCount }
        assertTrue("no no-argument constructor (every threshold is passed in)", ctor.none { it == 0 })
    }

    @Test fun aChangeNeedsToClearBothThresholds() {
        val meaningful = MioChanges.compare(sum(2000.0, 4), sum(3000.0, 5), t) as ChangeAssessment.Compared
        assertEquals(ChangeVerdict.MEANINGFUL, meaningful.verdict)
        assertEquals(ChangeDirection.INCREASED, meaningful.direction)
        assertEquals(1000.0, meaningful.absolute, 0.0); assertEquals(0.5, meaningful.relative, 1e-9)
        assertEquals(com.riyo.app.evidence.Provenance.INFERRED, meaningful.provenance)
        // Big in percent, tiny in rupees: noise.
        assertEquals(ChangeVerdict.INSIGNIFICANT, (MioChanges.compare(sum(40.0, 3), sum(80.0, 3), t) as ChangeAssessment.Compared).verdict)
        // Big in rupees, tiny in percent: noise.
        assertEquals(ChangeVerdict.INSIGNIFICANT, (MioChanges.compare(sum(50000.0, 9), sum(50500.0, 9), t) as ChangeAssessment.Compared).verdict)
        assertEquals(ChangeDirection.DECREASED, (MioChanges.compare(sum(3000.0, 4), sum(2000.0, 4), t) as ChangeAssessment.Compared).direction)
    }

    @Test fun insufficientHistoryIsNamedNeverANumber() {
        fun why(p: PeriodTotal?, c: PeriodTotal?) = (MioChanges.compare(p, c, t) as ChangeAssessment.Insufficient).why
        assertEquals(ChangeAssessment.Why.MISSING_PERIOD, why(null, sum(1.0, 3)))
        assertEquals(ChangeAssessment.Why.ZERO_BASELINE, why(sum(0.0, 3), sum(500.0, 3)))
        assertEquals(ChangeAssessment.Why.TOO_FEW_OBSERVATIONS, why(sum(2000.0, 1), sum(3000.0, 5)))
        assertEquals(ChangeAssessment.Why.NOT_EQUIVALENT_PERIODS, why(sum(2000.0, 4, 7), sum(3000.0, 5, 30)))
        assertEquals(ChangeAssessment.Why.MIXED_CURRENCY, why(PeriodTotal(MoneyTotal.NotSummable(setOf("INR", "USD"), 0), 4, 30), sum(3000.0, 5)))
        assertEquals(ChangeAssessment.Why.DIFFERENT_CURRENCY, why(sum(2000.0, 4), PeriodTotal(MoneyTotal.Sum(3000.0, "USD", 5, 0), 5, 30)))
        assertEquals(ChangeAssessment.Why.TOO_FEW_OBSERVATIONS, why(PeriodTotal(MoneyTotal.NoEvidence, 0, 30), sum(3000.0, 5)))
        assertEquals(ChangeAssessment.Why.INVALID, (MioChanges.compare(sum(1.0, 3), sum(2.0, 3), ChangeThresholds(-1.0, 0.0, 1, 3)) as ChangeAssessment.Insufficient).why)
        assertEquals(ChangeVerdict.INSUFFICIENT_HISTORY, MioChanges.compare(null, null, t).verdict)
    }

    // ---------------------------------------------------------------- recurring: explicit tolerances

    @Test fun recurringRulesAreExplicitAndChangeTheOutcome() {
        val obs = listOf(0, 30, 60).mapIndexed { i, d -> RecurringObservation(d * day, 100.0 + i * 20, "INR") }       // 100, 120, 140
        assertTrue(MioRecurring.assess(obs, RecurringRules(3, 0.25, 3.0, 0.5)) is RecurringAssessment.LooksRecurring)
        assertEquals(RecurringAssessment.Why.AMOUNTS_DIFFER, (MioRecurring.assess(obs, RecurringRules(3, 0.25, 3.0, 0.01)) as RecurringAssessment.NotRecurring).why)
        assertEquals(RecurringAssessment.Why.TOO_FEW, (MioRecurring.assess(obs, RecurringRules(4, 0.25, 3.0, 0.5)) as RecurringAssessment.NotRecurring).why)
        assertEquals(3, RecurringRules.OWNER_Q14.minObservations)
    }

    // ---------------------------------------------------------------- Show amounts

    @Test fun showAmountsIsHiddenByDefaultAndHiddenAgainOnLeaving() {
        val s = ShowAmounts.DEFAULT
        assertFalse(s.visible)
        assertEquals(ShowAmounts.MASK, s.display("₹2,500 at Amazon"))
        assertFalse(ShowAmounts.MASK.any { it.isDigit() })
        val shown = s.reveal()
        assertEquals("₹2,500 at Amazon", shown.display("₹2,500 at Amazon"))
        assertFalse(shown.leave().visible)
        assertFalse(shown.toggle().visible); assertTrue(s.toggle().visible)
        val ws = MioWorkspaceState.initial(MioPeriod.CurrentMonth)
        assertFalse(ws.showAmounts.visible)
        assertFalse(ws.copy(showAmounts = ws.showAmounts.reveal()).leave().showAmounts.visible)
    }

    // ---------------------------------------------------------------- Workspace and Home models

    @Test fun approvedWordingD10TheShowAmountsExplanationAndTheStarterCategories() {
        assertEquals("Show amounts also shows shop names.", ShowAmounts.FIRST_USE)
        assertEquals("Hide amounts also hides shop names.", ShowAmounts.FIRST_USE_HIDING)
        assertEquals(listOf("Food", "Transport", "Shopping", "Bills and utilities", "Health", "Travel", "Entertainment", "Education", "Home", "Other"), MioCategories.STARTER)
        assertFalse(MioCategories.STARTER.contains(MioCategories.UNCLASSIFIED))
    }

    @Test fun theWorkspaceHasTwelveSectionsEachInExactlyOneHonestState() {
        val ws = MioWorkspaceState.initial(MioPeriod.CurrentMonth)
        assertEquals("ten of the prompt plus A22 Subscriptions and AutoPay", 12, MioWorkspaceSection.entries.size)
        assertEquals(MioWorkspaceSection.entries.toSet(), ws.sections.keys)
        assertTrue(ws.section(MioWorkspaceSection.TRENDS) is MioSectionState.Insufficient)
        assertTrue(ws.section(MioWorkspaceSection.INVESTMENTS) is MioSectionState.Unavailable)
        assertTrue(ws.section(MioWorkspaceSection.GOALS) is MioSectionState.Unavailable)
        assertTrue(ws.section(MioWorkspaceSection.OVERVIEW) is MioSectionState.Loading)
        assertEquals("Money goals", MioWorkspaceSection.GOALS.title)                                       // owner-approved wording D2, 23 Oct
        assertEquals("Money goals are not available yet.", (ws.section(MioWorkspaceSection.GOALS) as MioSectionState.Unavailable).why)
        assertTrue(ws.sections.values.none { it is MioSectionState.Ready<*> })     // no figure exists before data does
    }

    @Test fun homeSituationsNeedTheirOwnEvidence() {
        val up = MioChanges.compare(sum(2000.0, 4), sum(3000.0, 5), t)
        val flat = MioChanges.compare(sum(2000.0, 4), sum(2010.0, 5), t)
        val recurring = MioRecurring.assess(listOf(0, 30, 60).map { RecurringObservation(it * day, 499.0, "INR") })
        fun eval(k: MioSituationKind, e: SituationEvidence) = MioSituations.evaluate(k, e, minObservations = 3)
        assertTrue(eval(MioSituationKind.SPENDING_INCREASED, SituationEvidence(5, up)) is MioSituation.Ready)
        assertTrue(eval(MioSituationKind.SPENDING_INCREASED, SituationEvidence(5, flat)) is MioSituation.Insufficient)
        assertTrue(eval(MioSituationKind.SPENDING_INCREASED, SituationEvidence(2, up)) is MioSituation.Insufficient)
        assertTrue(eval(MioSituationKind.SPENDING_INCREASED, SituationEvidence(5, null)) is MioSituation.Insufficient)
        assertTrue(eval(MioSituationKind.PAYMENT_APPROACHING, SituationEvidence(3, announcedDueAt = 1L)) is MioSituation.Ready)
        assertTrue(eval(MioSituationKind.PAYMENT_APPROACHING, SituationEvidence(3)) is MioSituation.Insufficient)
        assertTrue(eval(MioSituationKind.RECURRING_CHANGED, SituationEvidence(3, up, recurring = recurring)) is MioSituation.Ready)
        assertTrue(eval(MioSituationKind.RECURRING_CHANGED, SituationEvidence(3, up, recurring = MioRecurring.assess(emptyList()))) is MioSituation.Insufficient)
        val ready = eval(MioSituationKind.ACTIVITY_UNUSUALLY_HIGH, SituationEvidence(5, up)) as MioSituation.Ready
        assertEquals(com.riyo.app.evidence.Provenance.INFERRED, ready.provenance)
        assertNotEquals(com.riyo.app.evidence.Confidence.HIGH, ready.confidence)
    }

    // ---------------------------------------------------------------- currency / budget / retention matrix (item 8)

    @Test fun currencyInrUnsupportedAndMixed() {
        assertEquals(CurrencyReading.Inr, CurrencyDetector.states("Rs 500 debited"))
        assertEquals(CurrencyReading.Unsupported("EUR", 40.0), CurrencyDetector.foreign("EUR 40 charged"))
        assertEquals(CurrencyReading.Unsupported("USD", 1200.5), CurrencyDetector.foreign("Spent USD 1,200.50 at store"))
        // INR and a foreign amount in one text: the rupee amount is the counted one.
        assertEquals(CurrencyReading.Inr, CurrencyDetector.states("Rs 4,150 debited for USD 50 purchase"))
        assertEquals(CurrencyReading.NotStated, CurrencyDetector.states("payment done"))
    }

    @Test fun budgetMatrixCoversZeroOverspendingAndMixed() {
        val b = MioBudget(30000.0, MioCurrency.INR)
        assertTrue(MioBudgets.remaining(MioBudget(0.0, MioCurrency.INR), MoneyTotal.Sum(1.0, "INR", 1, 0)) is BudgetRemaining.Invalid)
        assertEquals(-5000.0, (MioBudgets.remaining(b, MoneyTotal.Sum(35000.0, "INR", 3, 0)) as BudgetRemaining.Ok).remaining, 0.0)
        assertEquals(BudgetRemaining.Unavailable, MioBudgets.remaining(null, MoneyTotal.Sum(1.0, "INR", 1, 0)))
        assertEquals(BudgetRemaining.MixedCurrency, MioBudgets.remaining(b, MoneyTotal.NotSummable(setOf("INR", "USD"), 0)))
    }

    @Test fun expiredEvidenceLeavesTheDecisionBecauseNothingIsStored() {
        val a = hdfcApp("₹2,500 spent on your card XX1234 at Amazon", 12)
        val b = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon on 30-09", 10)
        assertEquals(2, MioEvidenceGate.resolveRows(listOf(a, b)).events.single().observations.size)
        // When the retention window removes a source row, the decision is recomputed from what is left; there is no copy.
        assertEquals(1, MioEvidenceGate.resolveRows(listOf(b)).events.single().observations.size)
        assertTrue(MioEvidenceGate.resolveRows(emptyList()).events.isEmpty())
    }

    // ---------------------------------------------------------------- scans: names, Fio wording, persistence

    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
    private fun mainSources() = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private val literal = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")

    @Test fun newProductFacingStringsNeverSayMioCentre() {
        assertEquals("MIO Home", MioNames.HOME); assertEquals("MIO Workspace", MioNames.WORKSPACE)
        val bad = mainSources().flatMap { f ->
            f.readLines().filter { l -> !l.trimStart().startsWith("*") && !l.trimStart().startsWith("//") && literal.findAll(l).any { Regex("""mio\s+cent(re|er)""", RegexOption.IGNORE_CASE).containsMatchIn(it.value) } }.map { f.name + ": " + it.trim() }
        }
        assertTrue("MIO Centre in a string: $bad", bad.isEmpty())
        val mioStrings = File(root, "com/riyo/app/domain/mio").walkTopDown().filter { it.isFile }.flatMap { f ->
            f.readLines().filter { l -> !l.trimStart().startsWith("*") && !l.trimStart().startsWith("//") && !l.trimStart().startsWith("/*") }.flatMap { l -> literal.findAll(l).map { it.value }.toList() }
        }.toList()
        assertTrue(mioStrings.none { it.contains("Centre", true) || it.contains("Center", true) })
    }

    @Test fun noCodeCommentNamesFioAsTheAttentionDecisionMaker() {
        val wrong = Regex("""\bfio\b[^.\n]{0,60}\b(is|as|are) the (final )?(attention|alert)[- ]?(decision|decider|decision[- ]?maker|layer|authority)""", RegexOption.IGNORE_CASE)
        val hits = mainSources().flatMap { f -> f.readLines().filter { wrong.containsMatchIn(it) }.map { f.name + ": " + it.trim() } }
        assertTrue("Fio described as the attention decision-maker: $hits", hits.isEmpty())
        val gate = File(root, "com/riyo/app/domain/mio/MioWorkspace.kt").readText()
        assertTrue(gate.contains("Riyo Core decides attention"))
    }

    @Test fun noNewTableColumnKeyFileOrStartupStepWasAdded() {
        val local = File(root, "com/riyo/app/data/local")
        // The non-Mio entities are unchanged since M-A's base (main 9115dbd). The Mio ones are the allow-listed A22 tables (MioTableAllowListTest).
        val entities = local.walkTopDown().filter { it.isFile && it.extension == "kt" && !it.name.startsWith("Mio") }.sumOf { f -> Regex("""@Entity\b""").findAll(f.readText()).count() }
        // Restated at equal strength in the Lio Stage 1A build (owner's typed "Stage 1A pins addition" line, 27 Nov 2026): 49 to 53,
        // the message naming exactly Lio Stage 1A's four tables.
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-16)): 53 to 55, the message also naming exactly circles' two tables. (P-16)
        assertEquals("the number of non-Mio Room entities is unchanged since M-A's base (main 9115dbd), plus exactly Lio Stage 1A's four tables (memory_star, book_exclusion, collection, collection_member)" +
            ", and exactly circles' two tables (rio_circles, rio_circle_members)", 55, entities)
        val mio = File(root, "com/riyo/app/domain/mio").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val persistence = Regex("""@Entity|@Dao|@Query|SharedPreferences|DataStore|openFileOutput|FileOutputStream|writeText|execSQL|ContentValues|WorkManager|Application\b|onCreate""")
        val hits = mio.flatMap { f -> f.readLines().filter { !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") && persistence.containsMatchIn(it) }.map { f.name + ": " + it.trim() } }
        assertTrue("persistence or startup code in Mio: $hits", hits.isEmpty())
        // The extractor version is unchanged: bumping it re-reads every stored row at first start.
        assertEquals(5, com.riyo.app.domain.engine.RuleBasedEventExtractor.VERSION)
    }
}
