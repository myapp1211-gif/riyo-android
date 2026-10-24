package com.riyo.app.domain.zone

/**
 * The whole of what Zone can do, and nothing else (draft 8.4 allow-list, ZT6). Stage Z0 has NO real implementation: the only one is
 * `FakeZoneBackend` in test sources. There is no reply, no direct message, no follow, no profile, no follower list, no score of a
 * person, no discovery of people, nothing about where anyone is or whether anyone is present. A reflection test fails if any method is
 * added or renamed; a future change must update that test, in review.
 *
 * Every call may be refused ([ZoneResult.Refused]); nothing is queued silently and nothing retries into a later, invisible publish.
 *
 * The Zone contract R3 is signed (OWNER-ZONE-CONTRACT-R3-SIGNED-1024); DF-05..DF-08 (the data flows that would carry these calls) are NOT,
 * so this interface has no implementation outside tests.
 */
interface ZoneBackend {
    /** Takes only a Moment the user approved ([ZonePublishValidator.approve]). */
    suspend fun publishMoment(moment: ApprovedZoneMoment): ZoneResult<MomentId>
    suspend fun withdrawMoment(id: MomentId): ZoneResult<Unit>
    suspend fun fetchDaily(): ZoneResult<DailyFeed>

    /** Resonance or I've Been There; one kind per person per Moment; replaces the earlier kind. */
    suspend fun react(momentId: MomentId, kind: ResonanceKind): ZoneResult<Unit>
    suspend fun removeReaction(momentId: MomentId): ZoneResult<Unit>

    /** An Echo is attached to a Moment id only. */
    suspend fun postEcho(momentId: MomentId, text: String): ZoneResult<EchoId>
    suspend fun withdrawEcho(id: EchoId): ZoneResult<Unit>
    suspend fun hideEchoOnMyMoment(id: EchoId): ZoneResult<Unit>

    suspend fun report(target: ReportTarget, reason: ReportReason, note: String?): ZoneResult<Unit>
    suspend fun block(alias: ZoneAlias): ZoneResult<Unit>
    suspend fun mute(alias: ZoneAlias): ZoneResult<Unit>

    /** A new, unrelated Zone key and alias; the old one is not linkable by Riyo. */
    suspend fun resetIdentity(): ZoneResult<ZoneAlias>

    /** Leave Zone: removes every Moment, Echo, reaction and the hashed identity. Memories on the phone are untouched. */
    suspend fun deleteMyData(): ZoneResult<Unit>
}
