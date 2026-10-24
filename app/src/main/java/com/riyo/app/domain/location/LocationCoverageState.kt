package com.riyo.app.domain.location

import com.riyo.app.evidence.CoverageState

/*
 * A23 (SIGNED 24 Oct 2026, ledger OWNER-A23-SIGNED-1024): on-device location and place episodes.
 * STAGE 2, FIRST SLICE: pure domain only. Nothing here is reachable from the app, reads a sensor, touches storage, adds a
 * permission or shows a word to the user. No Android, no network, no database, no UI (a tripwire test pins all of that).
 */

/**
 * A23-6: how much of a period Riyo could actually observe. The eleven states are the amendment's own.
 * A period that is not [mayAssertAbsence] must never be shown or counted as "no places", "stayed home", "quiet" or zero.
 *
 * Words used elsewhere in the brief map as follows (no twelfth state was invented): paused -> [OFF_BY_USER] (a user action
 * that stops reading); stale (no recent fix) -> [NOT_OBSERVED]; unavailable (no provider) -> [PROVIDER_OFF].
 */
enum class LocationCoverageState(
    /** Where the state lands in the existing coverage layer (Freeze section 10); no new gap wording is invented. */
    val freeze: CoverageState,
    /** Real episodes in this period can exist and may be listed (they were observed). */
    val mayListObserved: Boolean,
    /** Only these states allow a statement of absence ("no places"); everything else is withheld. */
    val mayAssertAbsence: Boolean,
) {
    COVERED(CoverageState.COVERED, true, true),
    APPROXIMATE_ONLY(CoverageState.COVERED, true, true), // info: approximate is what the feature stores, so it is enough
    FOREGROUND_ONLY(CoverageState.NOT_OBSERVED, true, false), // background gaps are NOT_OBSERVED
    NOT_PERMITTED(CoverageState.NOT_PERMITTED, false, false),
    REVOKED(CoverageState.NOT_PERMITTED, false, false),
    OFF_BY_USER(CoverageState.NOT_PERMITTED, false, false), // master switch off or paused
    PROVIDER_OFF(CoverageState.SOURCE_UNAVAILABLE, false, false),
    POWER_LIMITED(CoverageState.DELAYED, false, false),
    DEVICE_OFF_OR_REBOOT_GAP(CoverageState.NOT_OBSERVED, false, false),
    NOT_OBSERVED(CoverageState.NOT_OBSERVED, false, false),
    UNKNOWN(CoverageState.UNKNOWN, false, false);

    companion object {
        /**
         * Reporting precedence when several states describe one period (Freeze section 10 order, refined inside each group):
         * the first listed wins. Covered states come last. An empty set is [UNKNOWN]: missing is never quiet.
         */
        val PRECEDENCE: List<LocationCoverageState> = listOf(
            OFF_BY_USER, NOT_PERMITTED, REVOKED, // -> NOT_PERMITTED
            PROVIDER_OFF, // -> SOURCE_UNAVAILABLE
            DEVICE_OFF_OR_REBOOT_GAP, NOT_OBSERVED, FOREGROUND_ONLY, // -> NOT_OBSERVED
            POWER_LIMITED, // -> DELAYED
            UNKNOWN,
            APPROXIMATE_ONLY, COVERED,
        )

        fun reported(states: Collection<LocationCoverageState>): LocationCoverageState =
            PRECEDENCE.firstOrNull { it in states } ?: UNKNOWN
    }
}
