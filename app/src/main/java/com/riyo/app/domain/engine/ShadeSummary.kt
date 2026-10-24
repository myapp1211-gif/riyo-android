package com.riyo.app.domain.engine

/*
 * SHADE SUMMARY (0.57.2, owner-approved Q1-Q12). The compact projection of the SAME situation model Home and Dio use, for
 * Riyo's one silent notification. The only count that may reach a headline is the size of the needs-your-awareness set.
 * The number of copies Riyo holds is not an input. Pure, so every state is tested without Android.
 *
 *   AWARE     something needs you: "N things need your awareness" + lines (Q6: top item collapsed, up to 3 expanded)
 *   CALM      observing, storage healthy, no open or 24 h hold-back gap, nothing needs you (Q1; never "quiet")
 *   BLIND     notification access off / listener disconnected 10 min or more: an action (Q3)
 *   PAUSED    the user paused Riyo
 *   STORAGE   storage problem: Riyo says so
 *   NO_CLAIM  anything else (not yet confirmed, recent gap): "Riyo" / "Open Riyo", the widget's no-claim words (Q4: no gap is worded)
 */
enum class ShadeTone { AWARE, CALM, BLIND, PAUSED, STORAGE, NO_CLAIM }

data class ShadeView(
    val tone: ShadeTone,
    /** Line 2. Never a held count. */
    val headline: String,
    /** Expanded lines, at most ShadeCopy.MAX_LINES. */
    val lines: List<String>,
    /** Items beyond [lines] (expanded "+N more"). */
    val moreExpanded: Int,
    /** Items beyond the top one (collapsed "+N more"). */
    val moreCollapsed: Int,
    /** A short word when blind (or paused) and nothing else uses the sub text. */
    val subText: String?,
    /** An extra expanded line: the blind-now action, when items also need you. */
    val blindLine: String?,
    /** The lock-screen version: no names, no app, no number. */
    val publicText: String,
    /** What decides "changed": tone, item keys, blind state, hide names. Durations are excluded. */
    val identityKey: String,
    val itemCount: Int,
    /** Tap goes to Android's notification access settings. */
    val tapOpensAccess: Boolean,
    /** Present even when nothing is held (an action the user can take, or something needs awareness). */
    val standsAlone: Boolean,
    /** The stored-inputs stamp this view was computed under (a recount sets it); null = not tied to a stamp (tests). A CALM view is trusted only while it still matches. */
    val basis: String? = null,
    /**
     * A19-9: the Contacts only line, an ADDITIONAL first line of the notification while the mode is on (null = off). A statement
     * about the user's own setting; it never changes tone, headline or any A18 gate. [modeUntil]: when it ends (0/null = never by time).
     */
    val modeLine: String? = null,
    val modeUntil: Long? = null,
    /** The mode is on but can't work (A19-2): then no held line and never beside the calm headline. */
    val modeNotWorking: Boolean = false,
    /** What [standsAlone] and [identityKey] were without the mode, so an expired mode can be dropped at render time. */
    val baseStandsAlone: Boolean = standsAlone,
    val baseIdentityKey: String = identityKey,
) {
    /** A19-7(d): an expired mode is never shown as on, whatever view was cached. */
    fun withoutExpiredMode(now: Long): ShadeView =
        if (modeLine != null && modeUntil != null && modeUntil > 0L && now >= modeUntil)
            copy(modeLine = null, modeUntil = null, modeNotWorking = false, standsAlone = baseStandsAlone, identityKey = baseIdentityKey)
        else this

    /** The line under the headline when collapsed. */
    val collapsedLine: String? get() = lines.firstOrNull() ?: blindLine
    /** Everything the user can read (change detection for duration-only reposts). */
    val textKey: String get() = listOf(headline, lines.joinToString("|"), moreExpanded, moreCollapsed, subText, blindLine).joinToString("#") + (modeLine?.let { "#$it" } ?: "")
}

object ShadeCopy {
    const val MAX_LINES = 3
    const val MAX_LEN = 40
    const val AWARE_PUBLIC = "Something needs your awareness"
    const val CALM_HEADLINE = "Nothing needs your awareness"
    const val CALM_LINE = "Riyo is watching your notifications"
    const val NO_CLAIM_HEADLINE = "Riyo"
    const val NO_CLAIM_LINE = "Open Riyo"
    const val NOT_WATCHING = "Not watching"
    const val PAUSED = "Paused"
    private const val DOT = " · "

    fun things(n: Int): String = if (n == 1) "1 thing needs your awareness" else "$n things need your awareness"
    fun more(n: Int): String = "+$n more"

    /** "new" / "42m" / "8h 35m" (floored to 5 minutes over an hour) / "1d 6h". */
    fun waited(ms: Long): String {
        val m = (ms / 60_000L).coerceAtLeast(0)
        return when {
            m < 1 -> "new"
            m < 60 -> "${m}m"
            m < 24 * 60 -> (m - m % 5).let { "${it / 60}h ${it % 60}m" }
            else -> (m - m % 60).let { "${it / 1440}d ${(it % 1440) / 60}h" }
        }
    }

    /** One line for an item. Who, kind and elapsed time only. */
    fun line(i: AwarenessItem, now: Long): String {
        if (i.redacted) return AWARE_PUBLIC
        val since = i.sinceAt?.let { waited(now - it) }
        val raw = when {
            i.kind == AwarenessKind.PEOPLE -> "${i.people} people${DOT}longest ${since ?: "waiting"}"
            i.kind == AwarenessKind.EVENT || i.kind == AwarenessKind.DUE || i.kindOnly -> "${i.kindWord ?: "Notification"}$DOT${i.appName}"
            else -> i.identity + DOT + (if (since == null) "waiting" else if (since == "new") "new" else "waiting $since")
        }
        return fit(raw)
    }

    /** At most [MAX_LEN] characters: the suffix after the last dot is kept whole; the name part ends with an ellipsis. */
    fun fit(s: String): String {
        if (s.length <= MAX_LEN) return s
        val at = s.lastIndexOf(DOT)
        if (at <= 0) return s.take(MAX_LEN - 1).trimEnd() + "…"
        val suffix = s.substring(at)
        val room = (MAX_LEN - suffix.length - 1).coerceAtLeast(1)
        val head = s.substring(0, at)
        val cut = head.take(room).let { c -> if (head.length > room && ' ' in c) c.substringBeforeLast(' ') else c }.trimEnd()
        return cut + "…" + suffix
    }
}

object ShadeSummary {
    fun of(items: List<AwarenessItem>, state: VisibilityState, holdBack: BlindPeriod?, storageProblem: Pair<String, String>?,
           hideNames: Boolean, now: Long, mode: ContactsOnlyState = ContactsOnlyState.Off, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): ShadeView {
        val v = base(items, state, holdBack, storageProblem, hideNames, now, mode is ContactsOnlyState.NotWorking)
        val line = ContactsOnlyCopy.modeLine(mode, zone) ?: return v
        // A19-9: the line is added; the A18 words, tone and counts are what they were. While the mode is on the notification stands on
        // its own (even when nothing is held and nothing needs awareness): the reminder is permanent.
        return v.copy(modeLine = line, modeUntil = (mode as? ContactsOnlyState.On)?.untilAt?.takeIf { it > 0L },
            modeNotWorking = mode is ContactsOnlyState.NotWorking, standsAlone = true, identityKey = v.identityKey + "|mode:" + line)
    }

    private fun base(items: List<AwarenessItem>, state: VisibilityState, holdBack: BlindPeriod?, storageProblem: Pair<String, String>?,
                     hideNames: Boolean, now: Long, modeNotWorking: Boolean): ShadeView {
        val blindNow = state == VisibilityState.NO_ACCESS || state == VisibilityState.DISCONNECTED
        val action = Visibility.headline(state)
        fun key(tone: ShadeTone) = listOf(tone, items.joinToString(",") { it.key + if (it.redacted) "!" else "" }, hideNames, state, storageProblem != null).joinToString("|")
        val n = items.size
        // The one thing that may be added under items when Riyo cannot work now: the action, in the existing words.
        val blindLine = when {
            storageProblem != null -> storageProblem.first
            blindNow || state == VisibilityState.PAUSED -> action?.first
            else -> null
        }
        if (n > 0) {
            val lines = items.take(ShadeCopy.MAX_LINES).map { ShadeCopy.line(it, now) }
            val moreCollapsed = n - 1
            val sub = if (moreCollapsed > 0) ShadeCopy.more(moreCollapsed) else when {
                blindNow || storageProblem != null -> ShadeCopy.NOT_WATCHING
                state == VisibilityState.PAUSED -> ShadeCopy.PAUSED
                else -> null
            }
            return ShadeView(ShadeTone.AWARE, ShadeCopy.things(n), lines, n - lines.size, moreCollapsed, sub, blindLine, ShadeCopy.AWARE_PUBLIC,
                key(ShadeTone.AWARE), n, tapOpensAccess = false, standsAlone = true)
        }
        fun bare(tone: ShadeTone, head: String, line: String?, public: String, alone: Boolean, access: Boolean = false) =
            ShadeView(tone, head, listOfNotNull(line), 0, 0, null, null, public, key(tone), 0, access, alone)
        return when {
            storageProblem != null -> bare(ShadeTone.STORAGE, storageProblem.first, storageProblem.second, storageProblem.first, true)
            blindNow -> bare(ShadeTone.BLIND, action!!.first, action.second, action.first, true, access = true)
            state == VisibilityState.PAUSED -> bare(ShadeTone.PAUSED, action!!.first, action.second, action.first, false)
            // A19-9(d): never the calm headline beside "Contacts only ... can't work right now".
            Visibility.fullyObservedNow(state, listOfNotNull(holdBack), now) && !modeNotWorking ->
                bare(ShadeTone.CALM, ShadeCopy.CALM_HEADLINE, ShadeCopy.CALM_LINE, ShadeCopy.CALM_HEADLINE, false)
            else -> bare(ShadeTone.NO_CLAIM, ShadeCopy.NO_CLAIM_HEADLINE, ShadeCopy.NO_CLAIM_LINE, ShadeCopy.NO_CLAIM_HEADLINE, false)
        }
    }
}

/** What the notification says, in the order it says it (pure; the poster only hands it to Android). */
data class ShadeText(
    val title: String, val collapsedText: String?, val expandedTitle: String, val expandedLines: List<String>,
    val publicTitle: String, val publicText: String,
)

object ShadeLayout {
    /**
     * Without the mode: exactly the A18 layout. With it (A19-9): the mode line is the first line, collapsed and expanded; the
     * awareness headline follows it unchanged. [heldInRiyo] (the poster's own held counter) becomes the last expanded line
     * "N held in Riyo" only while the mode works; never in the collapsed or lock-screen view (Phase 2C condition 4: the calm
     * headline never stands in the expanded view beside withheld messages without it).
     */
    fun of(v: ShadeView, heldInRiyo: Int = 0): ShadeText {
        val mode = v.modeLine ?: return ShadeText(v.headline, v.collapsedLine, v.headline, v.lines + listOfNotNull(v.blindLine), "Riyo", v.publicText)
        val held = if (!v.modeNotWorking && heldInRiyo > 0) listOf(ContactsOnlyCopy.heldLine(heldInRiyo)) else emptyList()
        return ShadeText(mode, v.headline, mode, listOf(v.headline) + v.lines + listOfNotNull(v.blindLine) + held, mode, v.publicText)
    }
}
