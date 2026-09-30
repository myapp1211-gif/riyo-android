package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class DigestLine(
    val notificationId: Long,
    val level: PriorityLevel,
    val category: Category,
    val appName: String,
    val sentence: String,
    /** The user already dealt with it (✓ Handled). */
    val handled: Boolean = false,
)

/** One Space in "While you were away": "Money · ₹12,500 debited · ₹1,299 refund". */
data class DigestSection(
    /** The default Space, or null for a custom Space (see [custom]). */
    val space: Category?,
    val lines: List<DigestLine>,
    /** Further items in this Space that did not fit the short list. */
    val more: Int,
    val custom: CustomSpace? = null,
) {
    val id: String get() = custom?.id ?: space!!.name
    val label: String get() = custom?.name ?: space!!.label
}

data class Digest(
    val windowStart: Long,
    val total: Int,
    val important: Int,
    val useful: Int,
    val filtered: Int,
    val headlines: List<DigestLine>,
    val usefulLines: List<DigestLine>,
    val byCategory: List<Pair<Category, Int>>,
    val headline: String,
    /** What happened, Space by Space, in the default Space order. Excludes what is still open in Attention. */
    val sections: List<DigestSection> = emptyList(),
    /** Items from this window still open in Attention: named once as a count, never repeated. */
    val stillOpen: Int = 0,
    /** Low-value items Riyo kept quiet in this window. */
    val keptQuiet: Int = 0,
    /** "While you were in Focus": what a mode held back in this window, as counts per Space. */
    val modeQuiet: ModeQuietSummary? = null,
) {
    /** The last line: whether anything still needs the user. */
    val closing: String
        get() = when (stillOpen) {
            0 -> "Nothing urgent requires your attention."
            1 -> "1 thing still needs you. It's on Home."
            else -> "$stillOpen things still need you. They're on Home."
        }
}

/**
 * "While you were in Focus · Riyo kept 14 notifications quiet · Work 4 · Social 5 · Shopping 3".
 * Counts only, never message text. [mode] is the mode that held back the most in the window.
 */
data class ModeQuietSummary(val mode: AttentionMode, val total: Int, val bySpace: List<Pair<String, Int>>) {
    val title: String get() = "While you were in ${mode.label}"
    val line: String get() = if (total == 1) "Riyo kept 1 notification quiet." else "Riyo kept $total notifications quiet."
    val breakdown: String get() = bySpace.joinToString(" · ") { (space, n) -> "$space $n" }
}

/**
 * Seam for richer on-device summaries later. The template version below runs on the phone and
 * never sends content anywhere; Riyo has no network access at all.
 */
interface DigestSummarizer {
    fun sentence(n: RiyoNotification): String
}

/** Plain-language sentences from the extracted event when there is one, otherwise the text. */
class TemplateSummarizer(
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : DigestSummarizer {

    override fun sentence(n: RiyoNotification): String {
        val e = n.event
        // For SMS/email the app name ("Messages") says nothing; the sender ("SBI") does.
        val who = if (n.packageName in RuleBasedClassifier.CONTEXTUAL_PACKAGES && n.title.isNotBlank()) n.title.oneLine() else n.appName
        val body = n.text.ifBlank { n.title }.oneLine()
        val amount = e?.amount?.let { Money.format(it) }
        val of = amount?.let { " of $it" } ?: ""
        val due = e?.dueAt?.let { " is due ${whenText(it)}" } ?: " is due soon"

        if (e != null) when (e.type) {
            EventType.SUSPICIOUS -> return "$who flagged unusual activity. Check it was you."
            EventType.PAYMENT_FAILED -> return "A payment$of failed ($who)."
            EventType.UPI_REQUEST -> return "${e.counterparty ?: "Someone"} requested ${amount ?: "money"} on UPI. Approve only if you expected it."
            EventType.CARD_DUE -> return "Your ${bankName(n)}credit card payment$of$due."
            EventType.EMI_DUE -> return "Your EMI$of$due."
            EventType.BILL_DUE -> return "Your ${e.title.lowercase()}$of$due."
            EventType.AUTOPAY -> return "An auto-debit$of is scheduled" + (e.dueAt?.let { " for ${whenText(it)}" } ?: "") + " ($who)."
            EventType.DEBIT -> return "${amount ?: "Money"} was debited" + (e.counterparty?.let { " to $it" } ?: "") + " ($who)."
            EventType.CREDIT -> return "${amount ?: "Money"} was credited" + (e.counterparty?.let { " from $it" } ?: "") + " ($who)."
            EventType.REFUND -> return "A refund$of came through ($who)."
            EventType.TRAVEL_CHANGE -> return "Travel change from $who: ${body.clip(80)}"
            EventType.MEETING_CHANGE -> return "Meeting update: ${body.clip(80)}"
            EventType.DELIVERY -> return "$who: ${body.clip(80)}"
            EventType.MESSAGE -> return "${e.counterparty} messaged you: “${body.clip(70)}”"
            EventType.APPOINTMENT -> return "${n.title.oneLine()}" + (e.dueAt?.let { ", ${whenText(it, withTime = true)}" } ?: "") + "."
            else -> Unit
        }
        if (n.category == Category.PERSONAL && n.sender != null) return "${n.sender} messaged you: “${body.clip(70)}”"
        return if (n.title.isNotBlank() && n.title.oneLine() != body) "${n.title.oneLine()}: ${body.clip(90)}" else "$who: ${body.clip(90)}"
    }

    private fun bankName(n: RiyoNotification): String {
        val t = (n.title + " " + n.appName)
        return BANKS.find(t)?.value?.uppercase()?.let { "$it " } ?: ""
    }

    private fun whenText(ts: Long, withTime: Boolean = false): String {
        val today = Instant.ofEpochMilli(now()).atZone(zone).toLocalDate()
        val at = Instant.ofEpochMilli(ts).atZone(zone)
        val days = ChronoUnit.DAYS.between(today, at.toLocalDate())
        val day = when (days) {
            0L -> "today"
            1L -> "tomorrow"
            -1L -> "yesterday"
            else -> "on " + at.format(DATE)
        }
        return if (withTime && !(at.hour == 23 && at.minute == 59)) "$day at ${at.format(TIME)}" else day
    }

    private fun String.oneLine() = replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
    private fun String.clip(max: Int) = if (length <= max) this else take(max - 1).trimEnd() + "…"

    companion object {
        private val DATE = DateTimeFormatter.ofPattern("d MMM")
        private val TIME = DateTimeFormatter.ofPattern("h:mm a")
        private val BANKS = Regex("""\b(sbi|hdfc|icici|axis|kotak|idfc|indusind|yes bank|rbl|hsbc|amex|au)\b""", RegexOption.IGNORE_CASE)
    }
}

/**
 * Builds "While you were away". Deliberately short: the digest exists so the user
 * does NOT need to scroll through everything.
 */
class DigestGenerator(private val summarizer: DigestSummarizer = TemplateSummarizer()) {

    /**
     * @param now used to tell what is still open in Attention (not repeated here) and to word dates.
     */
    fun build(
        items: List<RiyoNotification>,
        windowStart: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        catalog: SpaceCatalog = SpaceCatalog.EMPTY,
    ): Digest {
        // Handled items stay in the digest: it describes what happened, not what is still open.
        val inWindow = items.filter { it.postedAt >= windowStart }
        // Open = in Attention now, one per real-world event (older updates of a ride or parcel "happened").
        val openIds = AttentionPlanner.openIds(items, now)
        val important = inWindow.filter { it.needsAttention }
        val useful = inWindow.filter { !it.needsAttention && it.level == PriorityLevel.NORMAL && it.event?.type != EventType.OTP }
        val filtered = inWindow.filter { !it.needsAttention && it.level.isFiltered }

        fun lines(list: List<RiyoNotification>, max: Int) = list
            .sortedWith(compareBy<RiyoNotification> { it.level.ordinal }.thenByDescending { it.postedAt })
            .distinctBy { it.packageName to (it.event?.title ?: it.title).lowercase() }   // collapse repeats of one thread
            .take(max)
            .map { DigestLine(it.id, it.level, it.category, it.appName, summarizer.sentence(it)) }

        val headline = when {
            inWindow.isEmpty() -> "All quiet. Nothing new came in."
            important.isEmpty() -> "Nothing needs you right now."
            important.size == 1 -> "1 thing needs your attention."
            else -> "${important.size} things need your attention."
        }

        return Digest(
            windowStart = windowStart,
            total = inWindow.size,
            important = important.size,
            useful = useful.size,
            filtered = filtered.size,
            headlines = lines(important, 6),
            usefulLines = lines(useful, 5),
            byCategory = inWindow.groupingBy { it.category }.eachCount().toList().sortedByDescending { it.second },
            headline = headline,
            sections = sections(inWindow, now, zone, catalog, openIds),
            stillOpen = inWindow.count { it.id in openIds },
            keptQuiet = filtered.size,
            modeQuiet = modeQuiet(inWindow, catalog),
        )
    }

    private fun modeQuiet(inWindow: List<RiyoNotification>, catalog: SpaceCatalog): ModeQuietSummary? {
        val held = inWindow.filter { it.heldByMode && it.modeAtArrival != AttentionMode.NORMAL }
        if (held.isEmpty()) return null
        val mode = held.groupingBy { it.modeAtArrival }.eachCount().maxByOrNull { it.value }!!.key
        val bySpace = held.groupingBy { catalog.label(if (catalog.isActive(it.spaceId)) it.spaceId else it.category.name) }
            .eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
        return ModeQuietSummary(mode, held.size, bySpace)
    }

    /**
     * "What happened", per Space. An item belongs here if it meant something (an event other than
     * a one-time code, or anything Riyo rated useful or important) and it is NOT still open in
     * Attention: open items are counted once in [Digest.stillOpen] and live on Home.
     */
    private fun sections(inWindow: List<RiyoNotification>, now: Long, zone: ZoneId, catalog: SpaceCatalog, openIds: Set<Long>): List<DigestSection> {
        val happened = inWindow.filter { n ->
            n.id !in openIds &&
                n.event?.type != EventType.OTP &&
                !(n.level.isFiltered && !n.isPinned) &&
                (n.event != null || n.level == PriorityLevel.NORMAL || n.needsAttention)
        }
        // Grouped by where items live; default Spaces first, then custom Spaces in the user's order.
        val order = (Category.DEFAULT_SPACES + Category.OTHER).map { it.name } + catalog.enabledCustom.map { it.id }
        return happened.groupBy { if (catalog.isActive(it.spaceId)) it.spaceId else it.category.name }
            .toSortedMap(compareBy { order.indexOf(it) })
            .map { (spaceId, list) ->
                val lines = list
                    .sortedWith(compareBy<RiyoNotification> { if (it.event != null) 0 else 1 }
                        .thenBy { it.level.ordinal }.thenByDescending { it.postedAt })
                    .map { n ->
                        DigestLine(
                            n.id, n.level, n.category, n.appName,
                            EventPhrase.of(n, now, zone) ?: Explainer.title(n, now, zone),
                            handled = n.state == com.riyo.app.domain.model.AttentionState.HANDLED,
                        )
                    }
                    .distinctBy { it.sentence }
                DigestSection(
                    SpaceIds.defaultOf(spaceId), lines.take(SECTION_LINES), more = (lines.size - SECTION_LINES).coerceAtLeast(0),
                    custom = catalog.custom(spaceId),
                )
            }
    }

    companion object {
        const val SECTION_LINES = 3
    }
}
