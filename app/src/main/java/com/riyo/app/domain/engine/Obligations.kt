package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * DATED OBLIGATIONS — Contract v4 Decision 4, rule (e), decided as OD-1 (approved 2026-10-04).
 *
 * An unresolved dated obligation (a bill, a card payment, an EMI, an auto-debit) is planned by the user's LOCAL CALENDAR
 * DAY of its due date, never by elapsed hours:
 *   - T-3, T-2, T-1: eligible for attention, once per calendar day ([Window.FINAL_DAYS]).
 *   - T-0: eligible for NOW attention until it is resolved ([Window.DUE_DAY]).
 *   - After T-0: the existing overdue handling ([Window.OVERDUE]): still NOW while the lifecycle keeps it OPEN
 *     (due date + 1 day, or 48 h for an alert posted after the due date, OWNER-OD1-FIX-O1; then EXPIRED); there is no daily "final days" loop after the due date.
 *   - Earlier: not in the deadline window ([Window.BEFORE]).
 *
 * The daily attention opportunity is a pure function of (obligation, local date), so recomposition, restarts,
 * reconnects, repeated updates and repeated reconciliation can never create a second one for the same day. Nothing is
 * written per day.
 *
 * One obligation = every alert about the same real bill, across apps, as cross-verified by [Index] from the alerts' own
 * text (last digits, issuer, amount, due date; see [match]); [key] only says whether an alert is a dated obligation at
 * all. Its LATEST notification is its current state: an amount change, a deadline change, or an amount or deadline appearing for the first time updates the
 * obligation and never creates another one; a deadline change recalculates the window from the new date. Completing it
 * (✓ Handled / paid / Not important) closes it: no further deadline resurfacing for that due date. Snooze is the user's
 * timing, applied by the callers; it is not a state and teaches nothing. Deadline resurfacing teaches nothing either.
 */
object Obligations {
    /** Dated payment obligations. Appointments and events keep their own rules. */
    val KINDS = setOf(EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE, EventType.AUTOPAY)

    /** How many calendar days before the due date the final window opens (T-3). */
    const val FINAL_DAYS = 3L

    enum class Window { BEFORE, FINAL_DAYS, DUE_DAY, OVERDUE }

    /** The obligation this notification belongs to, or null if it is not a dated payment obligation. */
    fun key(n: RiyoNotification): String? {
        val e = n.event ?: return null
        if (e.type !in KINDS) return null
        return "${e.type}:${n.packageName}:${e.counterparty?.trim()?.lowercase().orEmpty()}"
    }

    fun dueDay(dueAt: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()

    /** Calendar days from the user's local today to the due date (0 = due today, negative = overdue). */
    fun daysLeft(dueAt: Long, now: Long, zone: ZoneId): Long =
        ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), dueDay(dueAt, zone))

    fun window(dueAt: Long, now: Long, zone: ZoneId): Window {
        val d = daysLeft(dueAt, now, zone)
        return when {
            d > FINAL_DAYS -> Window.BEFORE
            d >= 1 -> Window.FINAL_DAYS
            d == 0L -> Window.DUE_DAY
            else -> Window.OVERDUE
        }
    }

    /** The one attention opportunity for today: the local date when the obligation is eligible today, else null. */
    fun opportunityDay(dueAt: Long, now: Long, zone: ZoneId): LocalDate? = when (window(dueAt, now, zone)) {
        Window.FINAL_DAYS, Window.DUE_DAY -> Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        else -> null
    }

    // ------------------------------------------------------------------ one bill, many apps (approved 2026-10-04)
    /*
     * The same real bill is often announced by several apps (the IDFC card bill by the IDFC app, PhonePe, Paytm and
     * Amazon Pay). Riyo cross-verifies what the alerts themselves say: the card or account's last digits, the issuer,
     * the amount and the due date. SAME merges them into one obligation; conflicting digits or issuers never merge;
     * anything in between is UNSURE: kept apart and asked once ("Same bill?"), and the answer is remembered for alerts
     * with the same signatures. When in doubt, two entries are better than a hidden bill.
     */
    enum class Match { SAME, DIFFERENT, UNSURE }

    /** What one alert says about its obligation. [digits] = the card or account's last 4 digits. */
    data class Evidence(
        val type: EventType, val packageName: String, val appName: String, val title: String,
        val issuer: String?, val digits: String?, val amount: Double?, val dueDay: LocalDate?, val counterparty: String?,
    ) {
        /** Identifies "this kind of alert from this app about this card" for remembering an answer; never shown. */
        val signature: String get() = listOf(type.name, packageName, issuer.orEmpty(), digits.orEmpty(), title.lowercase()).joinToString("|")
    }

    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val ISSUER = Regex("""\b(state bank of india|sbi|hdfc|icici|axis|kotak|yes bank|pnb|punjab national bank|bank of baroda|bob|canara|idfc(?:\s+first)?|indusind|federal bank|au small finance|au bank|rbl|citi(?:bank)?|hsbc|amex|american express|standard chartered|onecard|union bank|bank of india|idbi)\b""", opts)
    private val DIGITS = Regex("""(?:[x*•]{2,}\s*|ending(?:\s+(?:with|in))?\s*[x*•]*\s*|(?:card|a/?c|acct|account)\s*(?:no\.?|number)?\s*[:#]?\s*[x*•]+\s*)(\d{4})\b""", opts)
    /** Apps that announce many people's and companies' bills: one app is not one obligation there. */
    private val AGGREGATORS = setOf("com.phonepe.app", "net.one97.paytm", "in.amazon.mShop.android.shopping", "com.google.android.apps.nbu.paisa.user",
        "com.dreamplug.androidapp", "com.mobikwik_new", "in.org.npci.upiapp", "com.freecharge.android", "com.myairtelapp")

    internal fun issuerOf(s: String): String? = ISSUER.find(s)?.groupValues?.get(1)?.lowercase()?.let {
        when {
            it.startsWith("idfc") -> "idfc"
            it == "state bank of india" -> "sbi"
            it == "punjab national bank" -> "pnb"
            it == "bob" -> "bank of baroda"
            it.startsWith("citi") -> "citi"
            it == "american express" -> "amex"
            it.startsWith("au ") -> "au"
            else -> it
        }
    }

    /** The last 4 digits of the card/account an alert names (masked or "ending"), or null. Shared with MIO's payment matching. */
    internal fun digitsOf(s: String): String? = DIGITS.find(s)?.groupValues?.get(1)

    fun evidence(n: RiyoNotification, zone: ZoneId): Evidence? {
        val e = n.event ?: return null
        if (e.type !in KINDS) return null
        val all = "${n.title}\n${n.text}"
        return Evidence(e.type, n.packageName, n.appName, e.title, issuerOf(all), DIGITS.find(all)?.groupValues?.get(1), e.amount,
            e.dueAt?.let { dueDay(it, zone) }, e.counterparty?.trim()?.lowercase())
    }

    /** Whether two alerts are the same obligation, from what they say. */
    fun match(a: Evidence, b: Evidence): Match {
        if (a.digits != null && b.digits != null && a.digits != b.digits) return Match.DIFFERENT       // two cards
        if (autopayChainOnly(a, b)) return Match.UNSURE                                                 // PD-4 AutoPay: ask
        if (a.issuer != null && b.issuer != null && a.issuer != b.issuer) return Match.DIFFERENT       // two issuers
        if (a.digits != null && a.digits == b.digits) return Match.SAME                                 // the same card
        if (a.type != b.type) return Match.DIFFERENT
        if (a.counterparty != null && b.counterparty != null && a.counterparty != b.counterparty) return Match.DIFFERENT
        val sameDay = a.dueDay != null && a.dueDay == b.dueDay
        val sameAmount = a.amount != null && a.amount == b.amount
        if (a.packageName == b.packageName) {
            // One app's own updates (a biller, a bank): the same obligation (OD-1: amount and date changes update it).
            // An app that announces many bills: the same only when the date or the amount agrees.
            if (a.packageName !in AGGREGATORS && a.title.equals(b.title, true)) return Match.SAME
            return if (sameDay || sameAmount) Match.SAME else Match.UNSURE
        }
        if (a.issuer != null && a.issuer == b.issuer) return if (sameDay) Match.SAME else Match.UNSURE   // e.g. IDFC in Paytm and PhonePe
        if (sameDay && sameAmount) return Match.UNSURE                                                // same amount and date, no names
        return Match.DIFFERENT
    }

    /**
     * PD-4 AutoPay correction (owner OWNER-PD4-AUTOPAY, 2026-10-08; docs/PD4_AUTOPAY_ADDENDUM_2026-10-08.md). Several
     * participants in ONE payment chain announce the same debit (the AutoPay app, the paying bank, the payment-service
     * bank), naming different institutions and describing the payee differently ("Mobile Recharge" vs "Amazon India").
     * A different institution or payee wording therefore cannot by itself prove two different AutoPay obligations. When
     * two AutoPay alerts agree on the due day and the amount and differ ONLY in institution and/or counterparty, they are
     * UNSURE: kept apart and asked "Same bill?", never merged automatically. Card, bill and EMI matching are unchanged;
     * differing card or account digits (checked first) still mean two different obligations.
     */
    private fun autopayChainOnly(a: Evidence, b: Evidence): Boolean {
        if (a.type != EventType.AUTOPAY || b.type != EventType.AUTOPAY) return false
        if (a.dueDay == null || a.dueDay != b.dueDay || a.amount == null || a.amount != b.amount) return false
        val institutions = a.issuer != null && b.issuer != null && a.issuer != b.issuer
        val payees = a.counterparty != null && b.counterparty != null && a.counterparty != b.counterparty
        return institutions || payees
    }

    /** The remembered answer's key for two alerts (order-free). Hash it before storing: it holds card digits. */
    fun pairKey(a: Evidence, b: Evidence): String = listOf(a.signature, b.signature).sorted().joinToString("~")

    /** "Same bill?": two alerts Riyo could not tell apart, for the user to answer once. */
    data class Question(val pairKey: String, val first: RiyoNotification, val second: RiyoNotification, val title: String, val line: String, val evidence: String)

    /**
     * Every obligation (its notifications across apps) and its current notification (the latest posted).
     * [learned]: the user's earlier answer for a pair key (true = same bill), or null.
     */
    class Index(items: List<RiyoNotification>, private val zone: ZoneId, learned: (String) -> Boolean? = { null }) {
        private val rows = items.filter { key(it) != null }.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id })
        private val ev: Map<Long, Evidence> = rows.mapNotNull { n -> evidence(n, zone)?.let { n.id to it } }.toMap()
        private val parent = HashMap<Long, Long>().apply { rows.forEach { put(it.id, it.id) } }
        private fun root(id: Long): Long { var r = id; while (parent[r] != r) r = parent[r]!!; return r }
        private val members = HashMap<Long, MutableList<RiyoNotification>>()
        private val unsure = ArrayList<Pair<RiyoNotification, RiyoNotification>>()

        init {
            // Strongest evidence first; a merge only when the two groups have no conflicting digits or issuers anywhere.
            data class P(val a: RiyoNotification, val b: RiyoNotification, val strength: Int)
            val pairs = ArrayList<P>()
            for (i in rows.indices) for (j in i + 1 until rows.size) {
                val a = rows[i]; val b = rows[j]
                val ea = ev[a.id] ?: continue; val eb = ev[b.id] ?: continue
                when (match(ea, eb)) {
                    Match.SAME -> pairs += P(a, b, if (ea.digits != null && ea.digits == eb.digits) 3 else if (ea.packageName == eb.packageName) 2 else 1)
                    Match.UNSURE -> when (learned(pairKey(ea, eb))) {
                        true -> pairs += P(a, b, 0)
                        false -> Unit
                        null -> unsure += a to b
                    }
                    Match.DIFFERENT -> Unit
                }
            }
            val groupDigits = HashMap<Long, MutableSet<String>>(); val groupIssuers = HashMap<Long, MutableSet<String>>()
            rows.forEach { n -> ev[n.id]?.let { e -> e.digits?.let { groupDigits.getOrPut(n.id) { mutableSetOf() } += it }; e.issuer?.let { groupIssuers.getOrPut(n.id) { mutableSetOf() } += it } } }
            val groupAutopay = HashMap<Long, Boolean>().apply { rows.forEach { put(it.id, ev[it.id]?.type == EventType.AUTOPAY) } }
            for (p in pairs.sortedByDescending { it.strength }) {
                val ra = root(p.a.id); val rb = root(p.b.id)
                if (ra == rb) continue
                val digits = groupDigits[ra].orEmpty() + groupDigits[rb].orEmpty()
                val issuers = groupIssuers[ra].orEmpty() + groupIssuers[rb].orEmpty()
                // PD-4 AutoPay: a "Same bill" the USER confirmed may join one payment chain's participants, which name
                // different banks. Only between all-AutoPay groups, only for a confirmed answer; digits still never mix.
                val confirmedAutopay = p.strength == 0 && groupAutopay[ra] == true && groupAutopay[rb] == true
                if (digits.size > 1 || (issuers.size > 1 && !confirmedAutopay)) continue
                parent[rb] = ra
                groupDigits[ra] = digits.toMutableSet(); groupIssuers[ra] = issuers.toMutableSet()
                groupAutopay[ra] = groupAutopay[ra] == true && groupAutopay[rb] == true
            }
            rows.forEach { members.getOrPut(root(it.id)) { mutableListOf() } += it }
        }

        private fun group(n: RiyoNotification): List<RiyoNotification>? = parent[n.id]?.let { members[root(n.id)] }

        /** A stable id for the obligation [n] belongs to, or null if it is not one. */
        fun groupOf(n: RiyoNotification): Long? = parent[n.id]?.let { root(n.id) }

        fun latest(n: RiyoNotification): RiyoNotification? = group(n)?.lastOrNull()

        /** An older notification of an obligation that has a newer one (from any app): the newer one speaks for it. */
        fun isSuperseded(n: RiyoNotification): Boolean = latest(n)?.let { it.id != n.id } == true

        /**
         * The obligation is resolved for its current due date: its current notification was completed (✓ Handled or
         * Not important), or any notification of it with the same due day was, in any app. A later update for the same
         * due day does not reopen it; a new due date (the next cycle, or a moved deadline) is a new occurrence.
         */
        fun isClosed(n: RiyoNotification): Boolean {
            val all = group(n) ?: return false
            val current = all.last()
            if (current.state != AttentionState.OPEN) return true
            val day = current.event?.dueAt?.let { dueDay(it, zone) } ?: return false
            return all.any { it.state != AttentionState.OPEN && it.event?.dueAt?.let { d -> dueDay(d, zone) } == day }
        }

        /** Obligation rows that must not be planned: superseded by a newer update, or resolved. */
        fun hides(n: RiyoNotification): Boolean = key(n) != null && (isSuperseded(n) || isClosed(n))

        /** The other apps that announced the current occurrence (same due day), for "Also in …". */
        fun alsoFrom(n: RiyoNotification): List<String> {
            val all = group(n) ?: return emptyList()
            val day = n.event?.dueAt?.let { dueDay(it, zone) }
            return all.filter { it.packageName != n.packageName && (day == null || it.event?.dueAt?.let { d -> dueDay(d, zone) } == day) }
                .map { it.appName }.distinct()
        }

        /**
         * Invariant 8 #6: why the other apps' alerts were taken as the same bill (the merge is an inference), or null when
         * nothing was merged from another app. Strongest evidence first.
         */
        fun matchedBy(n: RiyoNotification): String? {
            val others = group(n)?.filter { it.packageName != n.packageName } ?: return null
            if (others.isEmpty()) return null
            val e = ev[n.id] ?: return null
            val oe = others.mapNotNull { ev[it.id] }
            return when {
                e.digits != null && oe.any { it.digits == e.digits } -> "matched by card ending"
                e.issuer != null && oe.any { it.issuer == e.issuer && it.dueDay == e.dueDay } -> "same issuer and date"
                else -> "you said it's the same bill"
            }
        }

        /** The newest open pair Riyo could not tell apart, as one question; null when there is nothing to ask. */
        fun question(now: Long, words: (RiyoNotification) -> String): Question? {
            val (a, b) = unsure
                .filter { (a, b) -> root(a.id) != root(b.id) && !isClosed(a) && !isClosed(b) && !isSuperseded(a) && !isSuperseded(b) }
                .maxByOrNull { (a, b) -> maxOf(a.postedAt, b.postedAt) } ?: return null
            val ea = ev[a.id]!!; val eb = ev[b.id]!!
            val why = buildList {
                if (ea.issuer != null && ea.issuer == eb.issuer) add("the same issuer")
                if (ea.dueDay != null && ea.dueDay == eb.dueDay) add("the same due date")
                if (ea.amount != null && ea.amount == eb.amount) add("the same amount")
                if (ea.packageName == eb.packageName) add("the same app")
            }.joinToString(", ")
            return Question(pairKey(ea, eb), a, b, "Same bill?",
                "${words(a)} in ${a.appName} and ${words(b)} in ${b.appName}. If they are one bill, Riyo shows it once; if not, it keeps both.",
                "Inferred from the two alerts' text: $why. Riyo can't be sure, so it asks.")
        }
    }
}
