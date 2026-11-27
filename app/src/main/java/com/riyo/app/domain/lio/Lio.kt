package com.riyo.app.domain.lio

/**
 * Lio: Riyo's real-life experience layer (docs/LIO_ARCHITECTURE.md). Pure Kotlin, deterministic.
 *
 * Three levels of truth never mix: OBSERVED evidence ("Paid at X at 7:42 PM"), an INFERRED guess
 * ("may have been a coffee break"), and a USER-CONFIRMED memory.
 */

enum class SignalType(val label: String) {
    PAYMENT("a payment notification"),
    PHONE_IDLE("a quiet stretch on your phone"),
    CALENDAR("a calendar event"),
    LOCATION_DWELL("time at a place"),
    TIME_CONTEXT("the time of day"),
}

/** How far this kind of signal can be trusted on its own. */
enum class Reliability { HIGH, MEDIUM, LOW }

enum class PlaceCategory(val label: String, val leisure: Boolean = false, val errand: Boolean = false, val sensitive: Boolean = false, val online: Boolean = false) {
    CAFE("Café", leisure = true),
    RESTAURANT("Restaurant", leisure = true),
    CINEMA("Cinema", leisure = true),
    GYM("Gym", leisure = true),
    OUTDOOR("Park or outdoors", leisure = true),
    CULTURE("Museum or show", leisure = true),
    SHOPPING("Shop"),
    GROCERY("Grocery", errand = true),
    FUEL("Fuel", errand = true),
    TRAVEL("Travel"),
    MEDICAL("Health", sensitive = true),
    ONLINE("Online", online = true),
    OTHER("Place"),
}

/** One piece of observed evidence, with its provenance. Never an amount, an account or a calendar title. */
data class MomentEvidence(
    val type: SignalType,
    val source: String,
    val start: Long,
    val end: Long,
    val reliability: Reliability,
    /** What was literally observed, in words: "Payment to Blue Tokai Coffee". */
    val observed: String,
    val placeKey: String? = null,
    val placeLabel: String? = null,
    val category: PlaceCategory? = null,
    /** CALENDAR only: the kind of event, derived from its title (the title itself is not kept). */
    val calendarKind: ExperienceType? = null,
    /** PHONE_IDLE only: minutes the screen was on inside the window. Read only from candidates stored before XF-02; Lio no longer produces PHONE_IDLE. */
    val activeMinutes: Int? = null,
)

enum class ExperienceType(val label: String, val phrase: String, val emoji: String) {
    COFFEE("Coffee", "a coffee break", "☕"),
    FOOD("Food", "a meal out", "🍽"),
    MEETING("Meeting", "a meeting", "🤝"),
    WORK("Work", "work", "💼"),
    MOVIE("Movie", "a movie", "🎬"),
    WORKOUT("Workout", "a workout", "🏋"),
    OUTDOOR("Outdoors", "time outdoors", "🌳"),
    SHOPPING("Shopping", "shopping", "🛍"),
    SOCIAL("Time with people", "time with people", "🙂"),
    TRAVEL("Travel", "travel", "🧭"),
    OTHER("Something else", "something else", "✦"),
}

/** Named, transparent reasons; their points decide whether Riyo asks at all. */
data class Reason(val code: String, val points: Int, val text: String)

enum class Strength { STRONG, MODERATE, FILTERED }

enum class CandidateState { CANDIDATE, CONFIRMED, REJECTED, IGNORED, EXPIRED, SILENT }

data class MomentCandidate(
    val id: Long = 0,
    /** place|day|2-hour bucket: one candidate per place visit. */
    val key: String,
    val start: Long,
    val end: Long,
    val placeKey: String,
    val placeLabel: String,
    val category: PlaceCategory,
    /** Inferred, never a fact: shown as "may have been…" / "Was this…?". */
    val guess: ExperienceType?,
    val strength: Strength,
    val reasons: List<Reason>,
    val evidence: List<MomentEvidence>,
    val state: CandidateState = CandidateState.CANDIDATE,
    /** Unseen Return: days since the user's last confirmed, valued moment here (null = not a return). */
    val returnAfterDays: Int? = null,
    val returnNote: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val expiresAt: Long = 0,
) {
    val open: Boolean get() = state == CandidateState.CANDIDATE
}

enum class Rating(val label: String, val emoji: String, val positive: Boolean) {
    LOVED("Loved", "❤️", true), GOOD("Good", "🙂", true), OKAY("Okay", "😐", false), NOT_GREAT("Not great", "🙁", false)
}

enum class RepeatIntent(val label: String) { DEFINITELY("Definitely"), MAYBE("Maybe"), NO("No") }

enum class ValueTag(val label: String) {
    PEOPLE("People"), PLACE("Place"), FOOD("Food"), PEACE("Peace"), FUN("Fun"), ACHIEVEMENT("Achievement"),
    LEARNING("Learning"), HEALTH("Health"), EXPLORATION("Exploration"), OTHER("Other")
}

enum class ConfirmationSource { PROMPT_YES, PROMPT_CHOICE, MANUAL }

/** A confirmed experience: what happened and how it felt, never raw telemetry. */
data class LioMemory(
    val id: Long = 0,
    val start: Long,
    val end: Long,
    val placeKey: String?,
    val placeLabel: String?,
    val experienceType: ExperienceType,
    val category: PlaceCategory?,
    val valueTags: Set<ValueTag> = emptySet(),
    val rating: Rating? = null,
    val repeatIntent: RepeatIntent? = null,
    val notes: String? = null,
    /** Kinds of evidence only: "a payment notification · a calendar event" (one confirmed from a candidate stored before XF-02 may also name a quiet stretch). */
    val evidenceSummary: String,
    val confirmationSource: ConfirmationSource,
    /** Srio presence, derived numbers only. */
    val phoneActiveMin: Int? = null,
    val unlocks: Int? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** What the moment meant, when you logged it yourself ("Log a moment"). Null for answered questions. */
    val meaning: MomentMeaning? = null,
    /**
     * 2B-lite (PHASE2B_LITE_PLAN B1–B7): your own optional title. User content: shown in Lio (and the future Mirror and
     * Tio) only, never analysed, never in evidence, never generated. [notes] is the description.
     */
    val title: String? = null,
    /** The UTC offset at the occurred time ([start]), in minutes. Null on moments from before 2B-lite. */
    val occurredOffsetMinutes: Int? = null,
    /** Where [start] came from. Null: Riyo's suggestion (a confirmed moment) or a moment from before 2B-lite. */
    val timeSource: TimeSource? = null,
    /** At most one of each kind (owner E): your own Place and Activity labels. */
    val labels: List<UserLabel> = emptyList(),
    /**
     * Signed Lio Stage 1A R7: the stored random uid (M1), which stars, left-out marks and collections point at. Blank only on
     * a Moment not stored yet (a new uid is given when it is). Undo of Forget puts the same uid back (OQ-8 answer).
     */
    val uid: String = "",
    /** Filled only by Forget, so Undo can bring back the Moment's star, left-out marks and collections (DEL-Q1a). */
    val marks: MomentMarks = MomentMarks.NONE,
) {
    val durationMin: Int? get() = ((end - start) / 60_000L).toInt().takeIf { it >= 5 }
    /** You logged it yourself, not in answer to a question Lio asked. */
    val createdFromManualLog: Boolean get() = confirmationSource == ConfirmationSource.MANUAL
    /** Every memory is something you said happened: the highest trust Riyo has. */
    val evidence: Evidence get() = Evidence.USER_CONFIRMED
    /** The name it goes by: its meaning when you logged it, otherwise what it was. Never your own words. */
    val name: String get() = meaning?.label ?: experienceType.label
    /** What Lio shows as its heading: your title if you gave one, else [name]. Lio only (B1). */
    val heading: String get() = title ?: name
    /** Provenance by creation source only (B4, owner B): editing the time never changes it. */
    val provenance: String get() = if (createdFromManualLog) "you recorded" else "you confirmed"
    fun label(kind: LabelKind): UserLabel? = labels.firstOrNull { it.kind == kind }
}

/** Where a Moment's occurred time came from (B3). */
enum class TimeSource { RECORDED_NOW, USER_ENTERED }

/** Your own plain tags (B5): not Zones, never created, matched or read by Riyo. */
enum class LabelKind(val label: String) { PLACE("Place"), ACTIVITY("Activity") }
data class UserLabel(val id: Long, val kind: LabelKind, val text: String)

/** The occurred-time rules (B3, owner A): never in the future, never more than 7 days before the moment was recorded. */
object MomentTime {
    const val WINDOW_MS = 7 * 86_400_000L
    const val MAX_TITLE = 80
    const val MAX_LABEL = 40
    /** The earliest time [m] may be set to; fixed by its recording time, so edits never extend it. */
    fun earliest(createdAt: Long) = createdAt - WINDOW_MS
    fun allowed(at: Long, createdAt: Long, now: Long) = at in earliest(createdAt)..minOf(createdAt, now)
}

/**
 * How Riyo knows something. Three levels that never mix: a guess never silently becomes a memory.
 * OBSERVED "Paid at a café at 7:42 PM" · INFERRED "may have been a coffee break" · USER_CONFIRMED "Coffee reset".
 */
enum class Evidence { OBSERVED, INFERRED, USER_CONFIRMED }

/**
 * What a moment you logged meant. A small, deliberate set (not thirty categories); add to the end
 * to extend it. Each one lights its own branch on Trio.
 */
enum class MomentMeaning(val label: String, val hint: String) {
    PAUSE("Pause", "a pause in the day"),
    CONNECTION("Connection", "time with someone"),
    FAMILY("Family", "time with family"),
    JOY("Joy", "something that felt good"),
    HEALTH("Health", "looking after your body"),
    LEARNING("Learning", "something you learned"),
    ACHIEVEMENT("Achievement", "something you did"),
    EXPLORE("Explore", "somewhere new"),
    CREATE("Create", "something you made"),
    WORK("Work", "work that mattered"),
    PEACE("Peace", "a quiet, settled moment"),
    OTHER("Something else", "a moment of your own"),
}

/** User choices about what Lio may use. */
data class LioPrefs(
    val enabled: Boolean = false,
    val payments: Boolean = true,
    val phoneIdle: Boolean = true,
    val calendar: Boolean = false,
    val mutedCategories: Set<PlaceCategory> = emptySet(),
    /** Hashed muted places (after repeated ignores). */
    val mutedPlaces: Set<String> = emptySet(),
)
