package com.riyo.app.domain.mio

import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance

/*
 * MIO (OWNER-MIO-PHASE2-PROMPT-1023, items 8, 9, 11): architecture preparation for the later Mio screens. PURE, NON-PERSISTENT
 * types only: no UI, no navigation, no settings storage, no table. The Mio tab stays locked; M-B builds the screens.
 *
 * Names: "MIO Home" is the intelligence view, "MIO Workspace" the detailed workspace. "Riyo Centre" is the existing notification
 * Centre and a second Centre is never named in new product-facing strings (a scan test enforces it).
 *
 * Attention: Riyo Core decides attention and alerts. Mio never alerts and never ranks. Fio only provides attention-relevant
 * observations about the phone and never overrides Riyo Core's attention governance.
 */
object MioNames {
    const val HOME = "MIO Home"
    const val WORKSPACE = "MIO Workspace"
}

/**
 * "Show amounts" for NEW Mio surfaces: amounts, merchants and counterparties are hidden by default and hidden again on leaving.
 * A value in memory only; never saved. The caller owns one instance per surface and calls [leave] when the surface goes away.
 */
data class ShowAmounts(val visible: Boolean = false) {
    fun reveal(): ShowAmounts = ShowAmounts(true)
    fun hide(): ShowAmounts = ShowAmounts(false)
    fun toggle(): ShowAmounts = ShowAmounts(!visible)
    /** Leaving the surface hides again (the default for the next visit). */
    fun leave(): ShowAmounts = ShowAmounts(false)

    /** [text] when amounts are shown, otherwise a neutral mask. The mask carries no digits and no length hint. */
    fun display(text: String): String = if (visible) text else MASK

    companion object {
        /** Owner-approved wording D10, 23 Oct: the first-use explanation and its counterpart (the control covers shop names too). */
        const val FIRST_USE = "Show amounts also shows shop names."
        const val FIRST_USE_HIDING = "Hide amounts also hides shop names."
        const val MASK = "••••"
        /** Every new surface starts here. */
        val DEFAULT = ShowAmounts(false)
    }
}

/** The sections of the MIO Workspace (the ten of the owner's prompt plus A22's Subscriptions and AutoPay). */
enum class MioWorkspaceSection(val title: String) {
    OVERVIEW("Overview"), TRANSACTIONS("Transactions"), CATEGORIES("Categories"), MERCHANTS("Merchants"), BUDGETS("Budgets"),
    DUES_COMMITMENTS("Dues & Commitments"), ACCOUNTS("Accounts"), GOALS("Money goals"), INVESTMENTS("Investments"), TRENDS("Trends"),
    /** A22: the owner's kept subscriptions (a pure state model in R0; nothing is stored until A22's stored stage). */
    SUBSCRIPTIONS("Subscriptions"),
    /** A22: the owner's AutoPay list ("detected, you confirm"). */
    AUTOPAY("AutoPay"),
}

/** The whole Workspace state: the period, "Show amounts", and exactly one state per section. In memory only. */
data class MioWorkspaceState(
    val period: MioPeriod,
    val showAmounts: ShowAmounts,
    val sections: Map<MioWorkspaceSection, MioSectionState<Any>>,
) {
    fun section(s: MioWorkspaceSection): MioSectionState<Any> = sections.getValue(s)

    /** Leaving the Workspace hides amounts again; the section states are kept for the visit only. */
    fun leave(): MioWorkspaceState = copy(showAmounts = showAmounts.leave())

    companion object {
        /**
         * The honest starting point: every section is Loading, except those whose data does not exist under M-A's limits. Those say
         * why, instead of showing a zero: trends and goals need history or storage the retention contract does not allow yet (A21);
         * investments have no on-phone source.
         */
        fun initial(period: MioPeriod): MioWorkspaceState = MioWorkspaceState(
            period = period,
            showAmounts = ShowAmounts.DEFAULT,
            sections = MioWorkspaceSection.entries.associateWith { sec ->
                when (sec) {
                    MioWorkspaceSection.TRENDS -> MioSectionState.Insufficient("Not enough history is kept to compare periods yet.")
                    MioWorkspaceSection.GOALS -> MioSectionState.Unavailable("Money goals are not available yet.")   // owner-approved wording D2, 23 Oct
                    MioWorkspaceSection.INVESTMENTS -> MioSectionState.Unavailable("Riyo only sees investment alerts that reach this phone.")
                    MioWorkspaceSection.SUBSCRIPTIONS, MioWorkspaceSection.AUTOPAY -> MioSectionState.Unavailable("Not available yet.")
                    else -> MioSectionState.Loading
                }
            },
        )
    }
}

// ---------------------------------------------------------------- MIO Home: intelligence, not a transaction list

/** The kinds of situation MIO Home may state. Each needs its own evidence (see [MioSituations]). */
enum class MioSituationKind { SPENDING_INCREASED, PAYMENT_APPROACHING, RECURRING_CHANGED, ACTIVITY_UNUSUALLY_HIGH }

/** What a situation would rest on. Counts and a comparison; never raw message text. */
data class SituationEvidence(
    val observations: Int,
    /** Needed for SPENDING_INCREASED, RECURRING_CHANGED and ACTIVITY_UNUSUALLY_HIGH. */
    val change: ChangeAssessment? = null,
    /** Needed for PAYMENT_APPROACHING: an announced due date seen in an alert (OBSERVED), not a guess. */
    val announcedDueAt: Long? = null,
    val recurring: RecurringAssessment? = null,
)

sealed interface MioSituation {
    /** Not stated: [why] names the missing evidence. Home shows nothing, never an invented line. */
    data class Insufficient(val kind: MioSituationKind, val why: String) : MioSituation
    data class Ready(val kind: MioSituationKind, val observations: Int, val provenance: Provenance, val confidence: Confidence) : MioSituation
}

object MioSituations {
    /** Evidence gates. [minObservations] is passed in (no hidden default). */
    fun evaluate(kind: MioSituationKind, e: SituationEvidence, minObservations: Int): MioSituation {
        if (e.observations < minObservations) return MioSituation.Insufficient(kind, "too few observations")
        return when (kind) {
            MioSituationKind.PAYMENT_APPROACHING ->
                if (e.announcedDueAt == null) MioSituation.Insufficient(kind, "no announced due date")
                else MioSituation.Ready(kind, e.observations, Provenance.OBSERVED, Confidence.HIGH)
            MioSituationKind.RECURRING_CHANGED ->
                if (e.recurring !is RecurringAssessment.LooksRecurring) MioSituation.Insufficient(kind, "not recurring")
                else if (!meaningful(e.change)) MioSituation.Insufficient(kind, "no meaningful change")
                else MioSituation.Ready(kind, e.observations, Provenance.INFERRED, Confidence.MEDIUM)
            MioSituationKind.SPENDING_INCREASED, MioSituationKind.ACTIVITY_UNUSUALLY_HIGH ->
                if (!meaningful(e.change)) MioSituation.Insufficient(kind, "no meaningful change")
                else if ((e.change as ChangeAssessment.Compared).direction != ChangeDirection.INCREASED) MioSituation.Insufficient(kind, "not an increase")
                else MioSituation.Ready(kind, e.observations, Provenance.INFERRED, Confidence.MEDIUM)
        }
    }

    private fun meaningful(c: ChangeAssessment?) = c is ChangeAssessment.Compared && c.verdict == ChangeVerdict.MEANINGFUL
}

/** Owner-approved wording D10, 23 Oct: the starter category list exactly as signed ("Unclassified" is the default and is not choosable). */
object MioCategories {
    val STARTER = listOf("Food", "Transport", "Shopping", "Bills and utilities", "Health", "Travel", "Entertainment", "Education", "Home", "Other")
    const val UNCLASSIFIED = "Unclassified"
}
