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
 * came and how many mattered (the user acted on them), with one proposal: hold the noisy ones
 * quietly, let the always-worth-it ones through. Counts only; nothing changes without a tap.
 */

object AskDetector {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val EN = Regex(
        """\b((can|could|would|will) (you|u)\b|please (send|share|review|check|call|confirm|reply|update|approve|sign|pay|look|tell|forward|let me know)|""" +
            """(send|share|forward) (me|it|the)\b|call me\b|let me know|get back to me|when can (you|u)|are (you|u) (free|coming|available|around)|need (you|u) to|pls (send|call|check))""",
        opts,
    )
    private val HI = Regex(
        """\b(bhej (do|dena|dijiye)|bhejo|call kar(o|na|dena)?|bata (do|dena|dijiye)|batao|check kar (lo|lena|na|do)|dekh (lo|lena)|reply kar(o|na)|kar (dena|do|dijiye)|bol (do|dena)|yaad dila)\b""",
        opts,
    )
    private val YOU_QUESTION = Regex("""\b(you|u|tum|aap|tu)\b""", opts)

    fun isAsk(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        return EN.containsMatchIn(t) || HI.containsMatchIn(t) || (t.endsWith("?") && YOU_QUESTION.containsMatchIn(t))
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
            .filter { it.conversation?.kind == ConversationKind.DIRECT && it.event?.type?.isFinancial != true }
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

enum class WorthVerdict { NOISY, ALWAYS, NEUTRAL }

data class WorthRow(
    val source: String,
    val label: String,
    val appName: String,
    val packageName: String,
    val isPerson: Boolean,
    val received: Int,
    val mattered: Int,
    val verdict: WorthVerdict,
    /** What the user already chose for this source (Prioritize / Quiet / Mute), if anything. */
    val current: RuleAction?,
) {
    /** "2 of 140 mattered". */
    val line: String get() = "$mattered of $received mattered"
    val share: Float get() = if (received == 0) 0f else mattered.toFloat() / received
}

object WorthIt {
    /** Aggregate the last days' [SourceDay]s per source, with a verdict and the user's existing choice. */
    fun of(days: List<SourceDay>, rules: List<Rule>, max: Int = 20): List<WorthRow> =
        days.groupBy { it.source }.map { (source, list) ->
            val last = list.maxBy { it.day }
            val received = list.sumOf { it.received }
            val mattered = list.sumOf { it.mattered }
            val verdict = when {
                received >= 15 && mattered * 100 <= received * 5 -> WorthVerdict.NOISY
                received >= 4 && mattered * 10 >= received * 8 -> WorthVerdict.ALWAYS
                else -> WorthVerdict.NEUTRAL
            }
            WorthRow(source, last.label, last.appName, last.packageName, last.isPerson, received, mattered, verdict, current(source, last, rules))
        }
            .sortedByDescending { it.received }
            .take(max)

    private fun current(source: String, d: SourceDay, rules: List<Rule>): RuleAction? {
        val r = if (!d.isPerson) rules.firstOrNull { it.scope == RuleScope.APP && it.packageName == d.packageName && it.action.affectsPriority }
        else {
            val who = source.substringAfter("s:${d.packageName}:")
            rules.firstOrNull { (it.scope == RuleScope.SENDER || it.scope == RuleScope.CONVERSATION) && it.packageName == d.packageName && it.sender.equals(who, true) }
        }
        return r?.action?.takeIf { it != RuleAction.NORMAL }
    }

    /** Spaces/Srio summary line: "This week 3 sources sent 210 notifications; 4 of them mattered." */
    fun noisiest(rows: List<WorthRow>): WorthRow? = rows.filter { it.verdict == WorthVerdict.NOISY && it.current == null }.maxByOrNull { it.received }
}
