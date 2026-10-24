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
    val day: LocalDate,
    /** The wording says the AutoPay/mandate was cancelled, revoked or stopped: it can only suggest "It's turned off". */
    val turnedOffWording: Boolean,
)

object AutopayEvidence {
    /** The parser's payee capture can run on into the status words ("STREAMFLIX has been cancelled"): the name stops before them. */
    private val STATUS_TAIL = Regex("""\s+(has|have|is|was|will|been)\b.*$""", RegexOption.IGNORE_CASE)
    private val TURNED_OFF = Regex("""\b(cancel(?:l)?ed|revoked|stopped|deactivated|disabled|removed|terminated|paused)\b""", RegexOption.IGNORE_CASE)

    /** AutoPay notices from retained rows. Needs a merchant that is not a handle; a notice without one is not usable evidence. */
    fun notices(rows: List<RiyoNotification>, zone: ZoneId): List<AutopayNotice> = rows.mapNotNull { n ->
        if (n.event?.type != EventType.AUTOPAY) return@mapNotNull null
        val all = "${n.title}\n${n.text}"
        val name = (n.event.counterparty ?: FinancialParser.counterpartyOf(all, outgoing = true))?.replace(STATUS_TAIL, "")?.trim()?.trimEnd('.', ',', ';', ':')?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val key = merchantKeyOf(name) ?: return@mapNotNull null
        AutopayNotice(key, name, Instant.ofEpochMilli(n.postedAt).atZone(zone).toLocalDate(), TURNED_OFF.containsMatchIn(all))
    }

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
