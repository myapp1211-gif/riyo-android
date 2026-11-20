package com.riyo.app.domain.lio

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** A payment Riyo already read from a notification: merchant and time only (never the amount). */
data class PaymentSignal(val at: Long, val merchant: String, val app: String)

/** A screen-on period (Srio usage_sessions, kind SCREEN) or an unlock marker. */
data class ScreenSpan(val start: Long, val end: Long, val unlock: Boolean = false)

/** A calendar instance, reduced on the phone to its time and a derived kind (the title is dropped). */
data class CalendarSignal(val start: Long, val end: Long, val kind: ExperienceType?)

// ============================================================== places

object Places {
    private val online = listOf("amazon", "flipkart", "myntra", "swiggy", "zomato", "zepto", "blinkit", "instamart", "bigbasket", "jiomart", "meesho", "ajio",
        "nykaa", "netflix", "spotify", "hotstar", "prime", "google play", "apple", "recharge", "airtel", "jio", "vodafone", "vi ", "bescom", "electricity",
        "insurance", "mutual fund", "zerodha", "groww", "paytm wallet", "uber", "ola", "rapido", "irctc", "makemytrip", "goibibo", "bookmyshow", "district")
    private val table = listOf(
        PlaceCategory.MEDICAL to listOf("pharma", "pharmacy", "chemist", "medical", "medplus", "apollo", "hospital", "clinic", "diagnostic", "lab ", "labs", "dental", "netmeds", "1mg", "pharmeasy", "health"),
        PlaceCategory.FUEL to listOf("petrol", "fuel", "indian oil", "iocl", "hpcl", "bharat petroleum", "bpcl", "shell", "filling station"),
        PlaceCategory.GROCERY to listOf("dmart", "d mart", "grocer", "grocery", "supermarket", "kirana", "more retail", "reliance fresh", "ratnadeep", "nature's basket", "spar", "provision", "general store", "vegetable", "fruits"),
        PlaceCategory.CAFE to listOf("coffee", "cafe", "café", "starbucks", "blue tokai", "third wave", "chaayos", "chai", "tea ", "ccd", "barista", "roasters", "bakery", "patisserie"),
        PlaceCategory.RESTAURANT to listOf("restaurant", "kitchen", "biryani", "pizza", "dhaba", "bistro", "diner", "grill", "bar ", "brew", "pub", "eatery", "mess", "bhavan", "darshini",
            "mcdonald", "kfc", "domino", "burger", "haldiram", "barbeque", "bbq", "sagar", "udupi", "hotel", "foods", "sweets", "momo", "noodle", "sushi", "tandoor"),
        PlaceCategory.CINEMA to listOf("pvr", "inox", "cinepolis", "cinema", "multiplex", "theatre", "theater"),
        PlaceCategory.GYM to listOf("gym", "fitness", "cult", "yoga", "crossfit", "sports", "badminton", "swimming", "turf"),
        PlaceCategory.OUTDOOR to listOf("park", "garden", "zoo", "lake", "trek", "beach", "botanical"),
        PlaceCategory.CULTURE to listOf("museum", "gallery", "art", "concert", "theatre", "bookstore", "books", "library", "smaaash", "timezone", "bowling"),
        PlaceCategory.TRAVEL to listOf("airport", "railway", "metro", "toll", "fastag", "parking", "bus stand"),
        PlaceCategory.SHOPPING to listOf("store", "mall", "retail", "fashion", "decathlon", "lifestyle", "westside", "pantaloons", "trends", "zudio", "electronics", "croma", "ikea"),
    )
    private val business = listOf("pvt", "ltd", "llp", "enterprises", "& co", "traders", "services", "india", "corporation", "co.", "shop", "centre", "center", "point", "house", "world", "hub")

    /**
     * One list entry as a whole-word cue (LI-3): it matches only where it is not glued to a letter or digit on either side,
     * so "chai" no longer matches inside "Chaitanya" nor "art" inside "Parth". A multi-word entry matches as the whole phrase.
     * A single-word entry ending in a letter also matches with one trailing "s" ("stores", "medicals", "mcdonalds").
     * The padding spaces in "vi ", "lab ", "tea " and "bar " were the old word end; they are trimmed, the word rule replaces them.
     * An entry's punctuation stays part of the cue: "& co" needs the "&", "co." needs the ".", "nature's basket" the apostrophe.
     */
    private fun cue(entry: String): Regex {
        val k = entry.trim()
        val edge = """[\p{L}\p{N}]"""
        val plural = ' ' !in k && k.last().isLetter()
        return Regex((if (k.first().isLetterOrDigit()) "(?<!$edge)" else "") + Regex.escape(k) + (if (plural) "s?" else "") +
            (if (k.last().isLetterOrDigit()) "(?!$edge)" else ""))
    }
    private val onlineCues = online.map(::cue)
    private val tableCues = table.map { (cat, words) -> cat to words.map(::cue) }
    private val businessCues = business.map(::cue)

    /** A stable, case-insensitive key for one merchant. */
    fun key(merchant: String): String = merchant.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
        .replace(Regex("\\b(pvt|private|ltd|limited|llp|india)\\b"), "").replace(Regex("\\s+"), " ").trim()

    /** "BLUE TOKAI COFFEE ROASTERS" → "Blue Tokai Coffee Roasters". */
    fun label(merchant: String): String = merchant.trim().split(Regex("\\s+")).take(5).joinToString(" ") { w ->
        if (w.length <= 3 && w.all { it.isUpperCase() || !it.isLetter() } && w.any { it.isLetter() } && w.lowercase() in setOf("ccd", "kfc", "pvr", "bbq")) w
        else w.lowercase().replaceFirstChar { it.uppercase() }
    }.take(40)

    /**
     * Category, or null for what is probably a person (UPI to a name): Lio 1.0 never guesses about people.
     * A payment may be asked about only if both V's matching and the whole-word matching allow it. Owner's line for this
     * round, typed: "LI-3 may have one extra author round to treat V1's "no category" as excluded too (askable only if both
     * V1's matching and the whole-word matching allow it)". So a whole-word null stays null, and a whole-word category the
     * scan excludes stands. Where the whole-word result is askable: V's null stays null (so "Fern Teas" or "Bar." are not
     * read as a café or a bar where V saw no place), V's excluded category is kept (see [categoryAtV]), and only where V's
     * category was askable too does the whole-word result stand.
     */
    fun category(merchant: String): PlaceCategory? {
        val word = wholeWordCategory(merchant) ?: return null
        if (keptOut(word)) return word
        val atV = categoryAtV(merchant) ?: return null
        return if (keptOut(atV)) atV else word
    }

    /** The categories CandidateEngine.detect drops before any candidate exists, read from the flags: online or sensitive. */
    private fun keptOut(c: PlaceCategory): Boolean = c.online || c.sensitive

    /**
     * Owner's rule for LI-3 review F-1, typed: "LI-3 review F-1: a, V1's exclusions still apply". A payment may be considered
     * for a question only if V's original matching would also have allowed it. This is V's `category()` (4858e1ba) unchanged:
     * substring matching on the space-padded, lower-cased merchant, the same lists in the same order. It is used solely for
     * that safety check in [category], never as a result of its own: where it gives a category the scan excludes and the
     * whole-word result is one the scan would ask about, V's category is returned, so "... Healthcare Ltd", "lalpathlabs@ybl"
     * or "healthinsurance@ybl" stay out as at V. Where the whole-word result is null (a person), null stands.
     */
    private fun categoryAtV(merchant: String): PlaceCategory? {
        val m = " " + merchant.lowercase() + " "
        if (online.any { m.contains(it) }) return PlaceCategory.ONLINE
        table.firstOrNull { (_, words) -> words.any { m.contains(it) } }?.let { return it.first }
        if (business.any { m.contains(it) } || merchant.any { it.isDigit() }) return PlaceCategory.OTHER
        val words = merchant.trim().split(Regex("\\s+"))
        // One to three plain words and no business marker: most likely a person.
        return if (words.size in 1..3 && words.all { w -> w.all { it.isLetter() || it == '.' } }) null else PlaceCategory.OTHER
    }

    /** LI-3 whole-word matching, the order of the checks as at V: online, the table in its order, business or a digit, the person test. */
    private fun wholeWordCategory(merchant: String): PlaceCategory? {
        val m = merchant.lowercase()
        if (onlineCues.any { it.containsMatchIn(m) }) return PlaceCategory.ONLINE
        tableCues.firstOrNull { (_, cues) -> cues.any { it.containsMatchIn(m) } }?.let { return it.first }
        if (businessCues.any { it.containsMatchIn(m) } || merchant.any { it.isDigit() }) return PlaceCategory.OTHER
        val words = merchant.trim().split(Regex("\\s+"))
        // One to three plain words and no business marker: most likely a person.
        return if (words.size in 1..3 && words.all { w -> w.all { it.isLetter() || it == '.' } }) null else PlaceCategory.OTHER
    }
}

// ============================================================== signals → evidence

object LioSignals {
    private const val GLANCE_MS = 3 * 60_000L
    private const val PAY_SLACK_MS = 5 * 60_000L
    private const val BACK_MS = 3 * 3_600_000L
    private const val FWD_MS = 2 * 3_600_000L

    fun payment(p: PaymentSignal): MomentEvidence? {
        val cat = Places.category(p.merchant) ?: return null
        val label = Places.label(p.merchant)
        return MomentEvidence(SignalType.PAYMENT, "notification:${p.app}", p.at, p.at, Reliability.HIGH, "Payment to $label",
            placeKey = Places.key(p.merchant), placeLabel = label, category = cat)
    }

    /**
     * The stretch around [at] when the phone was mostly idle: glances under 3 minutes don't end it;
     * the payment itself (±5 min) doesn't count. Unknown stays unknown: without usage records on
     * both sides of the window there is no evidence at all (idle ≠ unmeasured).
     */
    fun idleAround(at: Long, spans: List<ScreenSpan>): MomentEvidence? {
        val screens = spans.filter { !it.unlock && it.end > it.start }.sortedBy { it.start }
        if (screens.none { it.end <= at - PAY_SLACK_MS && it.end >= at - 6 * 3_600_000L } ||
            screens.none { it.start >= at + PAY_SLACK_MS && it.start <= at + 6 * 3_600_000L }) return null
        val outside = screens.filter { it.end < at - PAY_SLACK_MS || it.start > at + PAY_SLACK_MS }
        // Backwards: the first real use (≥3 min) before the payment ends the window.
        val before = outside.filter { it.end <= at - PAY_SLACK_MS && it.end - it.start >= GLANCE_MS }.maxOfOrNull { it.end }
        val after = outside.filter { it.start >= at + PAY_SLACK_MS && it.end - it.start >= GLANCE_MS }.minOfOrNull { it.start }
        val start = maxOf(before ?: (at - BACK_MS), at - BACK_MS)
        val end = minOf(after ?: (at + FWD_MS), at + FWD_MS)
        if (end - start < 10 * 60_000L) return null
        val active = screens.sumOf { s -> (minOf(s.end, end) - maxOf(s.start, start)).coerceAtLeast(0) } / 60_000L
        return MomentEvidence(SignalType.PHONE_IDLE, "srio:usage", start, end, Reliability.MEDIUM,
            "Phone mostly idle for about ${Words.duration(end - start)}", activeMinutes = active.toInt())
    }

    fun calendar(c: CalendarSignal): MomentEvidence = MomentEvidence(SignalType.CALENDAR, "calendar", c.start, c.end, Reliability.HIGH,
        "A calendar event" + (c.kind?.let { " (${it.label.lowercase()})" } ?: ""), calendarKind = c.kind)

    /** The kind of a calendar event from its title, on the phone; the title is not kept. */
    fun calendarKind(title: String?): ExperienceType? {
        val t = " " + (title ?: "").lowercase() + " "
        return when {
            listOf("dinner", "lunch", "brunch", "breakfast", "meal").any { t.contains(it) } -> ExperienceType.FOOD
            listOf("coffee", "chai", " tea").any { t.contains(it) } -> ExperienceType.COFFEE
            listOf("gym", "run ", "yoga", "workout", "training", "swim", "badminton").any { t.contains(it) } -> ExperienceType.WORKOUT
            listOf("movie", "film", "cinema").any { t.contains(it) } -> ExperienceType.MOVIE
            listOf("meeting", "sync", "standup", "stand-up", "review", "interview", "1:1", "call").any { t.contains(it) } -> ExperienceType.MEETING
            listOf("party", "birthday", "meetup", "date", "wedding", "catch up", "catch-up").any { t.contains(it) } -> ExperienceType.SOCIAL
            listOf("flight", "train", "trip").any { t.contains(it) } -> ExperienceType.TRAVEL
            listOf("walk", "hike", "trek", "park").any { t.contains(it) } -> ExperienceType.OUTDOOR
            else -> null
        }
    }
}

// ============================================================== meaning model + candidates

/** What Lio knows about the user's past at places (from its own records). */
data class LioHistory(val memories: List<LioMemory>, val candidates: List<MomentCandidate>)

object MeaningModel {
    fun guess(category: PlaceCategory?, calendar: ExperienceType?): ExperienceType? = calendar ?: when (category) {
        PlaceCategory.CAFE -> ExperienceType.COFFEE
        PlaceCategory.RESTAURANT -> ExperienceType.FOOD
        PlaceCategory.CINEMA -> ExperienceType.MOVIE
        PlaceCategory.GYM -> ExperienceType.WORKOUT
        PlaceCategory.OUTDOOR -> ExperienceType.OUTDOOR
        PlaceCategory.SHOPPING -> ExperienceType.SHOPPING
        PlaceCategory.TRAVEL -> ExperienceType.TRAVEL
        else -> null
    }

    /** Whether a calendar kind fits a place: a coffee meeting at a café fits; a workout at a restaurant doesn't. */
    fun fits(kind: ExperienceType, category: PlaceCategory): Boolean = when (kind) {
        ExperienceType.FOOD, ExperienceType.SOCIAL -> category in setOf(PlaceCategory.RESTAURANT, PlaceCategory.CAFE, PlaceCategory.OTHER)
        ExperienceType.COFFEE, ExperienceType.MEETING, ExperienceType.WORK -> category in setOf(PlaceCategory.CAFE, PlaceCategory.RESTAURANT, PlaceCategory.OTHER)
        ExperienceType.MOVIE -> category in setOf(PlaceCategory.CINEMA, PlaceCategory.CULTURE, PlaceCategory.OTHER)
        ExperienceType.WORKOUT -> category in setOf(PlaceCategory.GYM, PlaceCategory.OUTDOOR, PlaceCategory.OTHER)
        ExperienceType.OUTDOOR -> category in setOf(PlaceCategory.OUTDOOR, PlaceCategory.CAFE, PlaceCategory.OTHER)
        else -> true
    }

    fun assess(evidence: List<MomentEvidence>, placeKey: String, at: Long, zone: ZoneId, history: LioHistory): Triple<Strength, List<Reason>, ExperienceType?> {
        val pay = evidence.firstOrNull { it.type == SignalType.PAYMENT }
        val cat = pay?.category ?: PlaceCategory.OTHER
        val idle = evidence.firstOrNull { it.type == SignalType.PHONE_IDLE }
        val cal = evidence.firstOrNull { it.type == SignalType.CALENDAR }
        val reasons = ArrayList<Reason>()
        if (pay != null) reasons += Reason("payment", 1, "You paid at ${pay.placeLabel}")
        idle?.let {
            val min = (it.end - it.start) / 60_000L
            when {
                min >= 45 -> reasons += Reason("idle_long", 2, "Your phone was mostly idle for about ${Words.duration(it.end - it.start)} around then")
                min >= 20 -> reasons += Reason("idle_some", 1, "Your phone was mostly idle for about ${Words.duration(it.end - it.start)}")
                min < 15 -> reasons += Reason("idle_short", -1, "Only a short quiet stretch")
            }
        }
        if (cat.leisure) reasons += Reason("leisure", 1, "${cat.label}s are often somewhere people spend time")
        if (cat.errand) reasons += Reason("errand", -2, "${cat.label} visits are usually quick errands")
        var conflict = false
        cal?.calendarKind?.let { k ->
            if (fits(k, cat)) reasons += Reason("calendar_match", 2, "It lines up with a calendar event")
            else { conflict = true; reasons += Reason("calendar_conflict", -1, "Your calendar had something else then") }
        } ?: cal?.let { reasons += Reason("calendar_any", 1, "It lines up with a calendar event") }
        val t = Instant.ofEpochMilli(at).atZone(zone)
        if (t.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) || t.hour in 17..22) reasons += Reason("free_time", 1, "It was a weekend or an evening")
        val day = 86_400_000L
        val mems = history.memories.filter { it.placeKey == placeKey }
        val past = history.candidates.filter { it.placeKey == placeKey && it.start < at - day / 2 }
        if (mems.isNotEmpty()) reasons += Reason("confirmed_before", 1, "You remembered a moment here before")
        val turnedDown = past.count { it.state == CandidateState.REJECTED || it.state == CandidateState.IGNORED }
        if (turnedDown > 0) reasons += Reason("declined_before", -2, "You passed on this place before")
        // Novelty counts only where there is something to go on (a leisure place, or a quiet stretch or calendar event).
        if ((cat.leisure || idle != null || cal != null) && mems.none { at - it.end < 90 * day } && past.none { at - it.start < 90 * day })
            reasons += Reason("new_place", 1, "It's new for you, or a first in a while")
        val routine = past.count { at - it.start <= 28 * day &&
            Instant.ofEpochMilli(it.start).atZone(zone).let { p -> p.dayOfWeek == t.dayOfWeek && abs(p.hour - t.hour) <= 1 } }
        if (routine >= 3) reasons += Reason("routine", -1, "This looks like part of a routine")
        val total = reasons.sumOf { it.points }
        val strength = when {
            conflict && total >= 2 -> Strength.MODERATE
            total >= 4 -> Strength.STRONG
            total >= 2 -> Strength.MODERATE
            else -> Strength.FILTERED
        }
        val guess = if (conflict) null else guess(cat, cal?.calendarKind)
        return Triple(strength, reasons, guess)
    }
}

object CandidateEngine {
    private const val HOUR = 3_600_000L
    const val SETTLE_MS = HOUR            // ask only once the moment is over
    const val LOOKBACK_MS = 48 * HOUR     // and while it's still fresh
    const val EXPIRE_MS = 72 * HOUR

    fun key(placeKey: String, at: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(at).atZone(zone)
        return "$placeKey|${t.toLocalDate()}|${t.hour / 2}"
    }

    /**
     * New candidates from payments, with idle and calendar evidence fused in. Filtered visits are
     * kept SILENT (no prompt) so routines and novelty can be learned; nothing sensitive, online, to
     * a person, muted, too recent or too old ever becomes a candidate.
     */
    fun detect(
        payments: List<PaymentSignal>, spans: List<ScreenSpan>, calendar: List<CalendarSignal>,
        history: LioHistory, prefs: LioPrefs, now: Long, zone: ZoneId, salt: String,
    ): List<MomentCandidate> {
        if (!prefs.enabled || !prefs.payments) return emptyList()
        val known = history.candidates.map { it.key }.toMutableSet()
        val out = ArrayList<MomentCandidate>()
        payments.sortedBy { it.at }.forEach { p ->
            val pay = LioSignals.payment(p) ?: return@forEach
            val cat = pay.category ?: return@forEach
            if (cat.online || cat.sensitive || cat in prefs.mutedCategories) return@forEach
            val placeKey = pay.placeKey ?: return@forEach
            if (placeHash(salt, placeKey) in prefs.mutedPlaces) return@forEach
            val k = key(placeKey, p.at, zone)
            if (k in known) return@forEach
            val idle = if (prefs.phoneIdle) LioSignals.idleAround(p.at, spans) else null
            val windowStart = idle?.start ?: p.at
            val windowEnd = idle?.end ?: p.at
            if (now - windowEnd < SETTLE_MS || now - windowEnd > LOOKBACK_MS) return@forEach
            val cal = if (prefs.calendar) calendar.firstOrNull { it.start <= maxOf(windowEnd, p.at + 30 * 60_000L) && it.end >= minOf(windowStart, p.at - 30 * 60_000L) } else null
            val evidence = listOfNotNull(pay, idle, cal?.let(LioSignals::calendar))
            val (strength, reasons, guess) = MeaningModel.assess(evidence, placeKey, p.at, zone, history)
            val ret = if (strength == Strength.FILTERED) null else UnseenReturn.check(placeKey, history.memories, p.at)
            known += k
            out += MomentCandidate(key = k, start = windowStart, end = windowEnd, placeKey = placeKey, placeLabel = pay.placeLabel ?: p.merchant,
                category = cat, guess = guess, strength = strength, reasons = reasons, evidence = if (strength == Strength.FILTERED) emptyList() else evidence,
                state = if (strength == Strength.FILTERED) CandidateState.SILENT else CandidateState.CANDIDATE,
                returnAfterDays = ret?.first, returnNote = ret?.second, createdAt = now, updatedAt = now, expiresAt = windowEnd + EXPIRE_MS)
        }
        return out
    }

    /** Unanswered for 72 h: expired (its evidence is dropped). */
    fun expire(c: MomentCandidate, now: Long): MomentCandidate =
        if (c.open && now >= c.expiresAt) c.copy(state = CandidateState.EXPIRED, evidence = emptyList(), updatedAt = now) else c

    /** After [IGNORES_TO_MUTE] ignores at one place, it's muted (stored hashed). */
    const val IGNORES_TO_MUTE = 2
    fun shouldMute(placeKey: String, history: List<MomentCandidate>): Boolean =
        history.count { it.placeKey == placeKey && it.state == CandidateState.IGNORED } >= IGNORES_TO_MUTE

    fun placeHash(salt: String, placeKey: String): String = "lio:place:" + com.riyo.app.domain.people.LifeMoments.key(salt, placeKey)

    /** Turning a candidate into a memory: the experience and its provenance, not the telemetry. */
    fun confirm(c: MomentCandidate, type: ExperienceType, source: ConfirmationSource, spans: List<ScreenSpan>, now: Long): LioMemory {
        val presence = Presence.during(c.start, c.end, spans)
        return LioMemory(start = c.start, end = c.end, placeKey = c.placeKey, placeLabel = c.placeLabel, experienceType = type, category = c.category,
            evidenceSummary = c.evidence.map { it.type.label }.distinct().joinToString(" · "), confirmationSource = source,
            phoneActiveMin = presence?.activeMin, unlocks = presence?.unlocks, createdAt = now, updatedAt = now)
    }
}

// ============================================================== presence, return, prompts

/** Srio → Lio: how much the phone was used during a moment. A reflection, never a score. */
object Presence {
    data class Observation(val activeMin: Int, val unlocks: Int)

    fun during(start: Long, end: Long, spans: List<ScreenSpan>): Observation? {
        if (end - start < 20 * 60_000L) return null
        if (spans.none { it.end <= start } || spans.none { it.start >= end }) return null   // not measured around it
        val active = spans.filter { !it.unlock }.sumOf { (minOf(it.end, end) - maxOf(it.start, start)).coerceAtLeast(0) } / 60_000L
        val unlocks = spans.count { it.unlock && it.start > start && it.start < end }   // an unlock at the edge belongs to the use around it
        return Observation(active.toInt(), unlocks)
    }

    fun sentence(m: LioMemory): String? {
        val d = m.durationMin ?: return null
        val a = m.phoneActiveMin ?: return null
        return "During this ${Words.duration(d * 60_000L)} moment, your phone was active for about $a ${if (a == 1) "minute" else "minutes"}."
    }
}

object UnseenReturn {
    const val MIN_DAYS = 60

    /** (days since, note) when the last confirmed moment here was valued and long enough ago. */
    fun check(placeKey: String, memories: List<LioMemory>, at: Long): Pair<Int, String>? {
        val last = memories.filter { it.placeKey == placeKey }.maxByOrNull { it.end } ?: return null
        val days = ((at - last.end) / 86_400_000L).toInt()
        if (days < MIN_DAYS) return null
        val felt = when {
            ValueTag.PEACE in last.valueTags -> "restorative"
            last.rating == Rating.LOVED -> "loved"
            last.rating == Rating.GOOD -> "good"
            else -> return null
        }
        return days to "You haven't been here in ${Words.ago(days)}. Last time you marked it $felt."
    }
}

data class LioPrompt(val kicker: String, val title: String, val lines: List<String>, val question: String, val yesNo: Boolean, val choices: List<ExperienceType>)

object LioPrompts {
    private val time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    /** [collapsed]: a Home card (Contract v4 Decision 10) shows the kind of place, never the merchant name. */
    fun of(c: MomentCandidate, zone: ZoneId, collapsed: Boolean = false): LioPrompt {
        val pay = c.evidence.firstOrNull { it.type == SignalType.PAYMENT }
        val idle = c.evidence.firstOrNull { it.type == SignalType.PHONE_IDLE }
        val cal = c.evidence.firstOrNull { it.type == SignalType.CALENDAR }
        val lines = listOfNotNull(
            pay?.let { "Paid here around ${Instant.ofEpochMilli(it.start).atZone(zone).format(time)}" },
            idle?.observed,
            cal?.let { "It lines up with a calendar event" },
            c.returnNote,
        )
        val strong = c.strength == Strength.STRONG && c.guess != null
        return LioPrompt(
            kicker = if (c.returnNote != null) "A RETURN" else "A POSSIBLE MOMENT",
            title = if (collapsed) c.category.label else c.placeLabel, lines = lines,
            question = if (strong) "Was this ${c.guess!!.phrase}?" else "What were you doing?",
            yesNo = strong,
            choices = listOf(ExperienceType.COFFEE, ExperienceType.FOOD, ExperienceType.MEETING, ExperienceType.WORK, ExperienceType.SOCIAL, ExperienceType.OTHER),
        )
    }
}

object Words {
    fun duration(ms: Long): String {
        val m = (ms / 60_000L).toInt()
        val h = m / 60; val r = m % 60
        return when {
            h == 0 -> "$m min"
            r < 5 -> "${h}h"
            else -> "${h}h ${(r / 5) * 5}m"
        }
    }

    fun ago(days: Int): String = when {
        days >= 60 -> "${days / 30} months"
        days >= 14 -> "${days / 7} weeks"
        else -> "$days days"
    }

    /** "Paid at…" (observed), "may have been…" (inferred), "You remembered…" (confirmed). */
    fun memoryLine(m: LioMemory): String = "You remembered ${m.experienceType.phrase}" + (m.placeLabel?.let { " at $it" } ?: "")
}
