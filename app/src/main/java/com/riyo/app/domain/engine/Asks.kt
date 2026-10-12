package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.ConversationKind
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.RiyoNotification

/*
 * Phase 5B — OPEN ASKS and the WORTH-IT LEDGER.
 *
 * Open asks: inboxes show messages; Riyo shows the obligations inside them. A direct conversation
 * whose message asks something of the user ("can you send…", "please review", "bhej dena", "call
 * me") is an open ask until the user handles or dismisses it, or a week passes. Collapsed: who,
 * where, how long ago. Never the words.
 *
 * Worth it: for each source (a person, a chat, an app) over the last week, how many notifications
 * came, and what the user explicitly said about them (Contract v4 Decision 8). A claim needs explicit evidence
 * and is shown as the observed fact. Counts only; nothing changes without a tap.
 */

object AskDetector {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val EN = Regex(
        """\b((can|could|would|will) (you|u)\b|please (send|share|review|check|call|confirm|reply|update|approve|sign|pay|look|tell|forward|let me know)|""" +
            """(send|share|forward) (me|it|the)\b|call me\b|let me know|get back to me|when can (you|u)|are (you|u) (free|coming|available|around)|need (you|u) to|pls (send|call|check)|""" +
            // DIO V1 lexicon v1 (owner, 2026-10-08): the reach-out phrases are asks too, so ReachOutLexicon stays a strict subset.
            """are (you|u) there\b|where are (you|u)\b|pick up( (the|your|ur) (phone|call))?[\s.!?]*$|call back\b)""",
        opts,
    )
    private val HI = Regex(
        """\b(bhej (do|dena|dijiye)|bhejo|call kar(o|na|dena|lo)?|bata (do|dena|dijiye)|batao|check kar (lo|lena|na|do)|dekh (lo|lena)|reply kar(o|na)|kar (dena|do|dijiye)|bol (do|dena)|yaad dila|""" +
            """kahan ho|phone utha(o|na)?)\b""",
        opts,
    )
    private val YOU_QUESTION = Regex("""\b(you|u|tum|aap|tu)\b""", opts)

    fun isAsk(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        return EN.containsMatchIn(t) || HI.containsMatchIn(t) || (t.endsWith("?") && YOU_QUESTION.containsMatchIn(t))
    }
}

/**
 * DIO V1, E1 (owner decision DD-2, 2026-10-08): a REACH-OUT ASK is the narrow kind of ask that says "get in touch with
 * me now": "call me", "please call", "are you there?", "where are you?", "pick up", "call back", "call karo", "kahan ho",
 * "phone utha". It is a strict subset of [AskDetector.isAsk] (pinned by test), deterministic, versioned and
 * human-readable. No model, no fuzzy matching. "jaldi" is urgency ([TextSignals.urgent]), never a reach-out by itself.
 *
 * Detection is a signal only. Whether it may reach the user is decided later by the Attention Policy: KNOWN sender
 * (DD-3), the current mode, the planner and the relay, once per attention instance.
 */
object ReachOutLexicon {
    /** Bump when the word lists change; tests pin the version with the lists. */
    const val VERSION = 1

    private val opts = setOf(RegexOption.IGNORE_CASE)
    /** "Pick up" counts only as the whole request ("pick up", "pick up the phone"), not "pick up the groceries". */
    val EN = Regex(
        """\b(call me\b|please call\b|pls call\b|call back\b|are (you|u) there\b|where are (you|u)\b|pick up( (the|your|ur) (phone|call))?[\s.!?]*$)""",
        opts,
    )
    val HI = Regex("""\b(call kar(o|na|dena|lo)?\b|kahan ho\b|phone utha(o|na)?\b)""", opts)

    fun isReachOut(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        return EN.containsMatchIn(t) || HI.containsMatchIn(t)
    }
}

/** Someone asked the user for something. Content-free. */
data class Ask(
    val threadId: String,
    val leadId: Long,
    /** Masked identity. */
    val name: String,
    val appName: String,
    val askedAt: Long,
    /** Ask messages in the thread still open. */
    val count: Int,
    /** Every open notification of the thread (for Done). */
    val memberIds: List<Long>,
)

object OpenAsks {
    private const val WEEK = 7 * 86_400_000L

    fun of(items: List<RiyoNotification>, now: Long, max: Int = 6): List<Ask> =
        items.asSequence()
            // "People asked you for something": a human direct chat only (entity boundary, product decision 2026-10-04).
            .filter { it.conversation?.kind == ConversationKind.DIRECT && it.event?.type?.isFinancial != true && Senders.kind(it) == EntityKind.HUMAN }
            .filter { it.state == AttentionState.OPEN && now - it.postedAt in 0..WEEK }
            .filter { AskDetector.isAsk(it.text) }
            .groupBy { ThreadResolver.threadId(it) }
            .map { (tid, asks) ->
                val first = asks.minBy { it.postedAt }
                val members = items.filter { ThreadResolver.threadId(it) == tid && it.state == AttentionState.OPEN }.map { it.id }
                Ask(tid, asks.maxBy { it.postedAt }.id, PrivacyPresentationPolicy.identity(first), first.appName, first.postedAt, asks.size, members)
            }
            .sortedBy { it.askedAt }
            .take(max)

    /** "3 people asked you for something. Oldest: 2 days." */
    fun headline(asks: List<Ask>, now: Long): String? {
        if (asks.isEmpty()) return null
        val who = if (asks.size == 1) "1 person asked you for something" else "${asks.size} people asked you for something"
        return "$who · oldest ${age(now - asks.first().askedAt)}"
    }

    fun age(ms: Long): String = when {
        ms < 3_600_000L -> "${(ms / 60_000L).coerceAtLeast(1)} min"
        ms < 86_400_000L -> "${ms / 3_600_000L} h"
        else -> "${ms / 86_400_000L} d"
    }
}

/**
 * Contract v4 Decision 8. NOISY = "rarely worth your attention": ≥3 explicit negatives across ≥2 distinct days that
 * outnumber explicit positives. ALWAYS = "useful to you": the mirror, from 👍 or Pin. Anything else makes no claim.
 */
enum class WorthVerdict { NOISY, ALWAYS, NEUTRAL }

data class WorthRow(
    val source: String,
    val label: String,
    val appName: String,
    val packageName: String,
    val isPerson: Boolean,
    val received: Int,
    /** Explicit positives (👍 or Pin). */
    val mattered: Int,
    val verdict: WorthVerdict,
    /** What the user already chose for this source (Prioritize / Quiet / Mute), if anything. */
    val current: RuleAction?,
    /** Explicit negatives (Not important or 👎). */
    val notImportant: Int = 0,
    /** Distinct days carrying the evidence behind [verdict] (0 when there is no claim). */
    val evidenceDays: Int = 0,
) {
    /** The observed fact behind a claim, never a verdict: "You marked 4 items from WhatsApp as not important". */
    val fact: String? get() = when (verdict) {
        WorthVerdict.NOISY -> "You marked $notImportant item${if (notImportant == 1) "" else "s"} from $label as not important"
        WorthVerdict.ALWAYS -> "You pinned or marked $mattered item${if (mattered == 1) "" else "s"} from $label as useful"
        WorthVerdict.NEUTRAL -> null
    }
    /** Provenance: INFERRED at most, with what the confidence rests on. Null when there is no claim. */
    val confidence: String? get() = if (verdict == WorthVerdict.NEUTRAL) null
        else "Inferred from your own choices on $evidenceDays day${if (evidenceDays == 1) "" else "s"}"
    /** "140 received". Counts only. */
    val line: String get() = "$received received"
}

object WorthIt {
    const val MIN_EXPLICIT = 3
    const val MIN_DAYS = 2

    /** Aggregate the last days' [SourceDay]s per source, with a claim only on explicit evidence, and the user's existing choice. */
    fun of(days: List<SourceDay>, rules: List<Rule>, max: Int = 20): List<WorthRow> =
        days.groupBy { it.source }.map { (source, list) ->
            val last = list.maxBy { it.day }
            val pos = list.sumOf { it.mattered }
            val neg = list.sumOf { it.notImportant }
            val negDays = list.count { it.notImportant > 0 }
            val posDays = list.count { it.mattered > 0 }
            val verdict = verdict(pos, neg, posDays, negDays)
            WorthRow(source, last.label, last.appName, last.packageName, last.isPerson, list.sumOf { it.received }, pos, verdict,
                current(source, last, rules), neg,
                when (verdict) { WorthVerdict.NOISY -> negDays; WorthVerdict.ALWAYS -> posDays; WorthVerdict.NEUTRAL -> 0 })
        }
            .sortedByDescending { it.received }
            .take(max)

    fun verdict(pos: Int, neg: Int, posDays: Int, negDays: Int): WorthVerdict = when {
        neg >= MIN_EXPLICIT && negDays >= MIN_DAYS && neg > pos -> WorthVerdict.NOISY
        pos >= MIN_EXPLICIT && posDays >= MIN_DAYS && pos > neg -> WorthVerdict.ALWAYS
        else -> WorthVerdict.NEUTRAL
    }

    /** Person and chat sources are hashed (Decision 5): a rule matches when its sender hashes to the same key. */
    private fun current(source: String, d: SourceDay, rules: List<Rule>): RuleAction? {
        val r = if (!d.isPerson) rules.firstOrNull { it.scope == RuleScope.APP && it.packageName == d.packageName && it.action.affectsPriority }
        else rules.firstOrNull {
            (it.scope == RuleScope.SENDER || it.scope == RuleScope.CONVERSATION) && it.packageName == d.packageName &&
                it.sender != null && com.riyo.app.data.local.IdHash.of("s:${d.packageName}:${it.sender.lowercase()}") == source
        }
        return r?.action?.takeIf { it != RuleAction.NORMAL }
    }

    fun noisiest(rows: List<WorthRow>): WorthRow? = rows.filter { it.verdict == WorthVerdict.NOISY && it.current == null }.maxByOrNull { it.received }
}
