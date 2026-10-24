package com.riyo.app.domain.location

import java.time.ZoneId

/** What the operating system has told Riyo about the location permission. A fact supplied by the later collector slice. */
enum class PermissionState { NEVER_ASKED, DENIED, REVOKED, WHILE_IN_USE, BACKGROUND }

enum class GrantedPrecision { APPROXIMATE, PRECISE }

/**
 * Everything the collector will know about whether a reading is possible. Null means "could not find out", which is never
 * treated as fine (A23-6: missing is not quiet). Supplied by the caller; this slice reads no device state.
 */
data class LocationFacts(
    val permission: PermissionState,
    val precision: GrantedPrecision = GrantedPrecision.APPROXIMATE,
    /** Location services on, or null when unknown. */
    val providerEnabled: Boolean?,
    /** Battery saver or an OS restriction in force, or null when unknown. */
    val powerLimited: Boolean?,
    val appInForeground: Boolean,
    /** The device was off or rebooted since the last observation. */
    val rebootGapDetected: Boolean = false,
    val lastObservedAtMillis: Long? = null,
)

/**
 * The user's controls (A23-4, A23-21). The master switch defaults OFF. Exclusions are place cells where nothing is ever
 * recorded; pause is a time-boxed stop. Turning the switch off deletes nothing (deleting is a separate act).
 */
data class LocationControls(
    val masterSwitchOn: Boolean = false,
    val pausedUntilMillis: Long? = null,
    val exclusions: Set<PlaceCell> = emptySet(),
) {
    fun isPaused(nowMillis: Long): Boolean = pausedUntilMillis != null && nowMillis < pausedUntilMillis

    companion object {
        private const val HOUR = 3_600_000L

        /** "Pause for 1 hour". */
        fun pausedForOneHour(nowMillis: Long): Long = nowMillis + HOUR

        /** "Pause until tomorrow": the start of the next local day. */
        fun pausedUntilTomorrow(nowMillis: Long, zone: ZoneId): Long =
            java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

object LocationCoverage {
    /**
     * The coverage state "right now" from the user's controls and the OS facts. First match wins; missing facts are
     * [LocationCoverageState.UNKNOWN], never COVERED. [preciseWanted] is false while the owner's answer is "approximate only",
     * so an approximate grant is simply sufficient ([LocationCoverageState.APPROXIMATE_ONLY] appears only if precise is wanted).
     */
    fun derive(
        controls: LocationControls,
        facts: LocationFacts,
        nowMillis: Long,
        rules: EpisodeRules = EpisodeRules(),
        preciseWanted: Boolean = false,
    ): LocationCoverageState = when {
        !controls.masterSwitchOn || controls.isPaused(nowMillis) -> LocationCoverageState.OFF_BY_USER
        facts.permission == PermissionState.NEVER_ASKED || facts.permission == PermissionState.DENIED -> LocationCoverageState.NOT_PERMITTED
        facts.permission == PermissionState.REVOKED -> LocationCoverageState.REVOKED
        facts.providerEnabled == false -> LocationCoverageState.PROVIDER_OFF
        facts.powerLimited == true -> LocationCoverageState.POWER_LIMITED
        facts.rebootGapDetected -> LocationCoverageState.DEVICE_OFF_OR_REBOOT_GAP
        facts.providerEnabled == null || facts.powerLimited == null -> LocationCoverageState.UNKNOWN
        facts.permission == PermissionState.WHILE_IN_USE -> LocationCoverageState.FOREGROUND_ONLY
        facts.lastObservedAtMillis == null || nowMillis - facts.lastObservedAtMillis > rules.maxSilenceMillis -> LocationCoverageState.NOT_OBSERVED
        preciseWanted && facts.precision == GrantedPrecision.APPROXIMATE -> LocationCoverageState.APPROXIMATE_ONLY
        else -> LocationCoverageState.COVERED
    }

    /** States in which a fix must not be read or kept at all. Anything unknown fails closed. */
    internal val BLOCKS_READING = setOf(
        LocationCoverageState.OFF_BY_USER, LocationCoverageState.NOT_PERMITTED, LocationCoverageState.REVOKED,
        LocationCoverageState.PROVIDER_OFF, LocationCoverageState.POWER_LIMITED, LocationCoverageState.UNKNOWN,
    )

    internal fun gapReasonFor(state: LocationCoverageState): GapReason = when (state) {
        LocationCoverageState.OFF_BY_USER -> GapReason.SWITCH_OFF
        LocationCoverageState.NOT_PERMITTED, LocationCoverageState.REVOKED -> GapReason.PERMISSION_REVOKED
        LocationCoverageState.PROVIDER_OFF -> GapReason.PROVIDER_OFF
        LocationCoverageState.POWER_LIMITED -> GapReason.POWER_LIMITED
        LocationCoverageState.DEVICE_OFF_OR_REBOOT_GAP -> GapReason.REBOOT
        else -> GapReason.UNKNOWN
    }
}

class IngestResult(val result: ReducerResult, val coverage: LocationCoverageState, val blocked: Boolean)

/**
 * The single entry the collector will use: controls and facts first, the reducer second. When reading is not allowed the fix
 * is dropped unread (never rounded, never kept) and any open episode is closed at its last observation with the gap on
 * record. Master OFF and pause therefore stop all episode writing except that closing of work already observed.
 */
class LocationIngest(private val reducer: PlaceEpisodeReducer, private val rules: EpisodeRules = EpisodeRules()) {

    fun ingest(state: ReducerState, fix: LocationObservation, controls: LocationControls, facts: LocationFacts, nowMillis: Long): IngestResult {
        val coverage = LocationCoverage.derive(controls, facts, nowMillis, rules)
        val inBackgroundWithoutGrant = facts.permission == PermissionState.WHILE_IN_USE && !facts.appInForeground
        if (coverage in LocationCoverage.BLOCKS_READING || inBackgroundWithoutGrant) {
            val reason = LocationCoverage.gapReasonFor(coverage)
            val closed = reducer.step(state, ReducerInput.Gap(nowMillis, if (controls.isPaused(nowMillis)) GapReason.PAUSED else reason), controls.exclusions)
            return IngestResult(closed, if (inBackgroundWithoutGrant && coverage !in LocationCoverage.BLOCKS_READING) LocationCoverageState.FOREGROUND_ONLY else coverage, true)
        }
        var working = state
        val writes = mutableListOf<PlaceEpisode>()
        if (facts.rebootGapDetected) {
            val gap = reducer.step(working, ReducerInput.Gap(nowMillis, GapReason.REBOOT), controls.exclusions)
            working = gap.state; writes += gap.writes
        }
        val stepped = reducer.step(working, ReducerInput.Observation(fix), controls.exclusions)
        return IngestResult(ReducerResult(stepped.state, writes + stepped.writes, stepped.rejected), coverage, false)
    }
}
