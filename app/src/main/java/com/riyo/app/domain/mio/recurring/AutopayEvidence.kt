package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.engine.FinancialParser
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A22-20 to A22-24: AutoPay from EVIDENCE only. It reuses what Riyo already reads (the parser's AUTOPAY event type, the same
 * evidence the bill/AutoPay chain logic in Obligations works on); there is no new evidence source.
 *
 *  - An AUTOPAY-typed alert is a NOTICE: it can raise a SUGGESTION ("AutoPay may be enabled for X") that the owner confirms. It is
 *    never a payment (the parser types any "mandate" or "will be debited" wording AUTOPAY, so a record whose alerts always say
 *    "mandate" never accumulates payment entries; its record stays valid and the owner adds payments by hand: a documented limit,
 *    FinancialParser is not changed here).
 *  - The status ACTIVE or INACTIVE is set ONLY by the owner. It is NEVER inferred from recurrence, however regular. UNKNOWN is the default.
 *  - Mio never disables an AutoPay, cancels a subscription, or touches a bank or payment app.
 *  - A failed AutoPay payment keeps its existing alert path (PAYMENT_FAILED under A14): nothing here suppresses or adds an alert.
 */
data class AutopayNotice(
    val merchantKey: String,
    /** The merchant as the alert wrote it, cleaned of trailing punctuation. Shown only behind Show amounts. */
    val name: String,
    /** The alert's posted day (a day, never a time). */
    val day: LocalDate,
    /**
     * MB-2 E-15 under Q-12 (1) (a) (Master's reading of signed A22-21, for the owner's batch; draft M3-A1, unsigned): the due day the
     * alert announces, Dio's `ExtractedEvent.dueAt` turned into a local day, or null when Dio's date reader found nothing date-like.
     * A day only, never words. In memory only: never written to `lastAutopayNoticeDay`, a payment entry or anywhere else (DM-5,
     * DM-7). Read only for A22-21's expected line and status ([announcedExpectedDay]).
     */
    val announcedDay: LocalDate? = null,
)

object AutopayEvidence {
    /** The parser's payee capture can run on into the status words ("STREAMFLIX has been cancelled"): the name stops before them. */
    private val STATUS_TAIL = Regex("""\s+(has|have|is|was|will|been)\b.*$""", RegexOption.IGNORE_CASE)
    // N-2 (the owner's Route B Q8 "remove 2, name 2"): the unused cancellation-wording detector is removed. Signed A22-22: Riyo MUST
    // NOT detect a cancellation or pause from alert wording in V1, and nothing here reads an alert's words for that.

    /** AutoPay notices from retained rows. Needs a merchant that is not a handle; a notice without one is not usable evidence. */
    fun notices(rows: List<RiyoNotification>, zone: ZoneId): List<AutopayNotice> = rows.mapNotNull { n ->
        if (n.event?.type != EventType.AUTOPAY) return@mapNotNull null
        val all = "${n.title}\n${n.text}"
        val name = (n.event.counterparty ?: FinancialParser.counterpartyOf(all, outgoing = true))?.replace(STATUS_TAIL, "")?.trim()?.trimEnd('.', ',', ';', ':')?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val key = merchantKeyOf(name) ?: return@mapNotNull null
        // DL-I dueAt reader (E-15, Q-12 (1) (a)): the AUTOPAY row's due day, as a local day in the device zone (as Obligations.dueDay does).
        val due = n.event.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        AutopayNotice(key, name, Instant.ofEpochMilli(n.postedAt).atZone(zone).toLocalDate(), due)
    }

    /**
     * E-15 (1): whether a record takes signed A22-21's day: not cancelled, not in Subscriptions, and its interval UNKNOWN (so it has
     * no expected day of its own). A22-21 sets no AutoPay-status condition, so one the owner marked "Turned off" is included.
     */
    fun takesAnnouncedDay(r: RecurringRecord): Boolean =
        r.lifecycle != RecurringLifecycle.USER_CONFIRMED_CANCELLED && !r.inSubscriptions && r.interval == RecurringInterval.UNKNOWN

    /**
     * E-15 (1), signed A22-21's last sentence: "the announced day of the newest AUTOPAY-typed alert if still in the window, else none".
     * Among the notices for the record's key that count, the newest (the greatest posted day; ties to the greatest day shown), and
     * its day: the due day it announces, else its posted day (Q-12 (1) (a)). An alert counts only when its posted day AND the day
     * shown are on or after [windowStart] (one local-day form for both tests, R5 R4-L1); a day still to come has not left the
     * window. Q-12 (1) alert part (n), the build's default: every AUTOPAY-typed alert counts, as A22-21's words say; no wording rule
     * is used (A22-22), and an [AutopayNotice] carries no alert words. The named cost (LP-23): a post-debit or cancellation alert can
     * supply the day, and a far-off "valid till" day shows with no year. Null when none counts.
     */
    fun announcedExpectedDay(r: RecurringRecord, notices: List<AutopayNotice>, windowStart: LocalDate): LocalDate? =
        notices.filter { it.merchantKey == r.merchantKey && !it.day.isBefore(windowStart) && !shownDay(it).isBefore(windowStart) }
            .maxWithOrNull(compareBy<AutopayNotice>({ it.day.toEpochDay() }, { shownDay(it).toEpochDay() }))
            ?.let(::shownDay)

    private fun shownDay(n: AutopayNotice): LocalDate = n.announcedDay ?: n.day

    /**
     * The first local day still inside the owner's notification window: the person-days form of Retention's cutoff, so the answer
     * depends only on the local day, not on when the retention step last ran (E-15 (1)). [retentionDays] is the owner's setting.
     */
    fun windowStart(today: LocalDate, retentionDays: Int): LocalDate = today.minusDays(retentionDays.coerceIn(1, 30).toLong() - 1)

    /** The informational hint for a record: shown as a suggestion the owner may confirm, never as a status. Null when nothing was seen. */
    fun hintFor(r: RecurringRecord, notices: List<AutopayNotice>): AutopayNotice? =
        if (r.autopayStatus != AutopayStatus.UNKNOWN) null else notices.filter { it.merchantKey == r.merchantKey }.maxByOrNull { it.day }

    /** The owner confirms or denies. Only this and the confirmation of a suggestion ever write ACTIVE or INACTIVE. */
    fun setByOwner(r: RecurringRecord, status: AutopayStatus, today: LocalDate): RecurringRecord =
        r.copy(autopayStatus = status, autopayConfirmedDay = if (status == AutopayStatus.UNKNOWN) null else today, updatedDay = today)

    /** A notice for a record's merchant refreshes only "last AutoPay alert seen"; it writes no payment and no status. */
    fun noteNotice(r: RecurringRecord, n: AutopayNotice, today: LocalDate): RecurringRecord =
        if (n.merchantKey != r.merchantKey || (r.lastAutopayNoticeDay != null && !n.day.isAfter(r.lastAutopayNoticeDay))) r
        else r.copy(lastAutopayNoticeDay = n.day, updatedDay = today)

    /** "No AutoPay alert seen since {day}" as a FACT, never a change of status. */
    fun silentSince(r: RecurringRecord): LocalDate? = if (r.autopayStatus == AutopayStatus.ACTIVE) r.lastAutopayNoticeDay else null
}
