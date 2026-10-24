package com.riyo.app.domain.zone

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class MemoryStatus { CANDIDATE, UNCONFIRMED, CONFIRMED, DELETED }

/**
 * What the validator is told about the Memory the user wants to share. It deliberately does NOT contain the Memory's text: the words
 * that would be shared are the user-made copy in [ShareChoices.text] (P3), and the validator never reads a saved Memory's text (B7).
 * There is no field here for coordinates or any location, and nothing about other people's whereabouts.
 *
 * [knownPeopleNames] and [knownPlaceLabels] are INPUT ONLY: words the phone already knows, used to warn the user when the copy they
 * are about to share contains one. They are never copied to the draft.
 */
class ZoneMemoryInput(
    val ref: MemoryRef,
    val status: MemoryStatus,
    val occurredAt: Instant,
    val title: String?,
    val feeling: String?,
    val valueTags: List<String>,
    val rating: Int?,
    val sensitive: Boolean,
    val knownPeopleNames: Set<String>,
    val knownPlaceLabels: Set<String>,
)

/**
 * What the user ticked (draft 6.2). Defaults are the draft's defaults: the words (the user's own editable copy), the coarse week; all
 * else off. There is no way to tick people, a place label, an exact time or a location: those choices do not exist.
 *
 * Z3 signed as recommended (R3): text only, no places in R1, so the user-typed place label of 6.2 is NOT offered.
 */
class ShareChoices(
    val text: String,
    val includeTitle: Boolean = false,
    val includeFeeling: Boolean = false,
    val includeValueTags: Boolean = false,
    val includeWeek: Boolean = true,
    val includeDayPart: Boolean = false,
    val includeRating: Boolean = false,
    val sensitiveConfirmed: Boolean = false,
)

enum class PublishRefusal {
    NOT_CONFIRMED, MEMORY_DELETED, ALREADY_SHARED, TEXT_EMPTY, TEXT_TOO_LONG,
    BLOCKED_PHONE, BLOCKED_EMAIL, BLOCKED_LINK, SENSITIVE_NOT_CONFIRMED, PREVIEW_CHANGED,
}

/** Fixed lines the preview must carry (draft 6.3 point 4, section 11). Copy is owner-approved later; these are only the keys. */
enum class PreviewNotice { PEOPLE_DID_NOT_AGREE, CANNOT_BE_RECALLED }

/** Exactly what strangers would see, and a digest of it so an approval can only ever apply to this preview. */
class ZonePreview(val draft: ZoneMomentDraft, val digest: String, val notices: Set<PreviewNotice>)

sealed class PrepareResult {
    class Ready(val draft: ZoneMomentDraft, val preview: ZonePreview, val warnings: List<ContentWarning>) : PrepareResult()
    class Refused(val reasons: List<PublishRefusal>) : PrepareResult()
}

/** The user's explicit act of approving one preview. There is no other way to get an [ApprovedZoneMoment]. */
class UserShareAct private constructor(val previewDigest: String, val at: Instant) {
    companion object {
        fun forPreview(preview: ZonePreview, at: Instant) = UserShareAct(preview.digest, at)
    }
}

/**
 * A Moment the user approved, ready for a future publisher to send. Only [ZonePublishValidator.approve] builds one. Nothing in Z0
 * sends it: the interface method that takes it has no real implementation (Stage Z0 has no publish).
 */
class ApprovedZoneMoment internal constructor(val draft: ZoneMomentDraft, val approvedAt: Instant)

sealed class ApprovalResult {
    class Approved(val moment: ApprovedZoneMoment) : ApprovalResult()
    class Refused(val reasons: List<PublishRefusal>) : ApprovalResult()
}

/**
 * Publish rules as a validator, NOT a publisher (audit Z0-4). Two steps, both pure:
 *  1. [prepare] checks the Memory and the user's copy and returns a preview or reasons to refuse;
 *  2. [approve] turns a preview plus the user's explicit act on that exact preview into an [ApprovedZoneMoment].
 * No scheduler, worker or receiver can call [approve] without a [UserShareAct], and a [UserShareAct] exists only for a shown preview.
 * The zone is injected (week and part of day depend on it), and so is the limit set.
 *
 * Rules: only a user-CONFIRMED Memory; never a candidate or an unconfirmed Moment; not a deleted one; not a Memory that is already
 * shared (no double share); phone numbers, emails and links stop it; names, handles and long digit runs only warn; a sensitive
 * Memory needs one extra confirmation.
 */
class ZonePublishValidator(private val zone: ZoneId, private val limits: ZoneLimits = ZoneLimits()) {

    fun prepare(memory: ZoneMemoryInput, choices: ShareChoices, currentlyShared: Set<MemoryRef> = emptySet()): PrepareResult {
        val no = ArrayList<PublishRefusal>()
        when (memory.status) {
            MemoryStatus.CONFIRMED -> Unit
            MemoryStatus.DELETED -> no += PublishRefusal.MEMORY_DELETED
            MemoryStatus.CANDIDATE, MemoryStatus.UNCONFIRMED -> no += PublishRefusal.NOT_CONFIRMED
        }
        if (memory.ref in currentlyShared) no += PublishRefusal.ALREADY_SHARED
        if (memory.sensitive && !choices.sensitiveConfirmed) no += PublishRefusal.SENSITIVE_NOT_CONFIRMED
        val text = choices.text.trim()
        if (text.isEmpty()) no += PublishRefusal.TEXT_EMPTY
        if (text.length > limits.postMaxChars) no += PublishRefusal.TEXT_TOO_LONG
        val found = ZoneTextRules.check(text, memory.knownPeopleNames, memory.knownPlaceLabels)
        if (HardStop.PHONE in found.hardStops) no += PublishRefusal.BLOCKED_PHONE
        if (HardStop.EMAIL in found.hardStops) no += PublishRefusal.BLOCKED_EMAIL
        if (HardStop.LINK in found.hardStops) no += PublishRefusal.BLOCKED_LINK
        if (no.isNotEmpty()) return PrepareResult.Refused(no)

        val local = memory.occurredAt.atZone(zone)
        val draft = ZoneMomentDraft(
            text = text,
            title = memory.title.takeIf { choices.includeTitle },
            feeling = memory.feeling.takeIf { choices.includeFeeling },
            valueTags = if (choices.includeValueTags) memory.valueTags else emptyList(),
            week = if (choices.includeWeek) WeekBucket(local.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) else null,
            dayPart = if (choices.includeDayPart) (if (local.hour < 12) DayPart.MORNING else DayPart.EVENING) else null,
            rating = memory.rating.takeIf { choices.includeRating },
        )
        val preview = ZonePreview(draft, digestOf(draft), setOf(PreviewNotice.PEOPLE_DID_NOT_AGREE, PreviewNotice.CANNOT_BE_RECALLED))
        return PrepareResult.Ready(draft, preview, found.warnings)
    }

    fun approve(ready: PrepareResult.Ready, act: UserShareAct): ApprovalResult =
        if (act.previewDigest != ready.preview.digest || ready.preview.digest != digestOf(ready.draft)) ApprovalResult.Refused(listOf(PublishRefusal.PREVIEW_CHANGED))
        else ApprovalResult.Approved(ApprovedZoneMoment(ready.draft, act.at))

    private fun digestOf(d: ZoneMomentDraft): String {
        // Length-prefixed fields so no two different drafts share a digest by accident.
        fun f(s: String?) = if (s == null) "-" else "${s.length}:$s"
        val canonical = listOf(f(d.text), f(d.title), f(d.feeling), d.valueTags.joinToString("|") { f(it) }, f(d.week?.weekStart?.toString()), f(d.dayPart?.name), f(d.rating?.toString())).joinToString("\n")
        return sha256Hex(canonical.toByteArray(Charsets.UTF_8))
    }
}
