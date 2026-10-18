package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

/** What kind of noise something is (for Diagnostics). Counts only; never the text. */
enum class NoiseKind(val label: String) {
    MARKETING("Marketing & promotions"),
    OTP("One-time codes"),
    STATUS("Delivery & ride status"),
    SOCIAL("Social reactions"),
    REPEATED("Repeated updates you haven't acted on in 2 weeks"),
    SYSTEM("System & app housekeeping"),
    OTHER("Other low-value"),
}

/**
 * Recognises recurring notification *patterns* within one app, so a pattern the user never acts on
 * can be lowered without silencing the app (one app can send Low, Useful, Important and NOW).
 * The fingerprint is computed in memory from stored text and never stored or reported.
 */
object NoiseFingerprint {
    /** Earlier occurrences (in [WINDOW_MS]) before a never-acted-on pattern is lowered. */
    const val REPEATS = 5
    const val WINDOW_MS = 14 * 24 * 60 * 60_000L

    private val DIGITS = Regex("""\d+""")
    private val NON_WORD = Regex("""[^\p{L}#\s]""")
    private val SPACES = Regex("""\s+""")
    private val SYSTEM_PACKAGES = setOf("android", "com.android.systemui", "com.google.android.gms", "com.android.vending")

    /** "Your order #402-111 ships in 2 days!" → "your order # # ships in # days". */
    fun of(title: String, text: String): String =
        "$title $text".lowercase().replace(DIGITS, "#").replace(NON_WORD, " ").replace(SPACES, " ").trim().take(80)

    /** The user did something with it: opened it, handled it, 👍, or kept it in Attention. */
    fun engaged(n: RiyoNotification): Boolean =
        n.isPinned || n.feedback == 1 || n.state == AttentionState.HANDLED || n.reaction == ShadeReaction.OPENED || n.isRead

    /**
     * For [n]: how many *earlier* notifications from the same app within [WINDOW_MS] share its pattern,
     * and whether the user ever engaged with that pattern. [history] = the app's stored notifications.
     */
    fun repeatsOf(title: String, text: String, postedAt: Long, history: List<RiyoNotification>, selfId: Long = -1): Pair<Int, Boolean> {
        val fp = of(title, text)
        val same = history.filter { it.id != selfId && it.postedAt < postedAt && postedAt - it.postedAt <= WINDOW_MS && of(it.title, it.text) == fp }
        return same.size to same.any(::engaged)
    }

    /**
     * An app's history with each row's fingerprint computed ONCE (0.56.0 ANR: the old code ran the regex chain on every
     * history row for every notification being rescored). Answers exactly what [repeatsOf] answers for the same list.
     */
    class Index(history: List<RiyoNotification>) {
        private class Row(val id: Long, val postedAt: Long, val engaged: Boolean)
        private val byFingerprint: Map<String, List<Row>> =
            history.groupBy({ of(it.title, it.text) }, { Row(it.id, it.postedAt, engaged(it)) })

        fun repeatsOf(title: String, text: String, postedAt: Long, selfId: Long = -1): Pair<Int, Boolean> {
            val same = byFingerprint[of(title, text)].orEmpty().filter { it.id != selfId && it.postedAt < postedAt && postedAt - it.postedAt <= WINDOW_MS }
            return same.size to same.any { it.engaged }
        }
    }

    fun repeatsOf(title: String, text: String, postedAt: Long, history: Index, selfId: Long = -1): Pair<Int, Boolean> =
        history.repeatsOf(title, text, postedAt, selfId)

    fun kindOf(n: RiyoNotification): NoiseKind {
        val c = n.reasonCodes
        return when {
            n.event?.type == EventType.OTP || Reason.OTP_CAP in c -> NoiseKind.OTP
            Reason.PROMOTIONAL in c -> NoiseKind.MARKETING
            Reason.REPEATED_TEMPLATE in c -> NoiseKind.REPEATED
            Reason.SOCIAL_ACTIVITY in c -> NoiseKind.SOCIAL
            n.event?.type == EventType.DELIVERY || n.event?.type == EventType.RIDE || Reason.DELIVERY in c -> NoiseKind.STATUS
            n.packageName in SYSTEM_PACKAGES || (n.category == Category.OTHER && n.sender == null) -> NoiseKind.SYSTEM
            else -> NoiseKind.OTHER
        }
    }
}
