package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.CanonicalFinancialEvent
import com.riyo.app.domain.mio.CurrencyReading
import com.riyo.app.domain.mio.EvidenceStage
import com.riyo.app.domain.mio.FlowDirection
import com.riyo.app.domain.mio.MioCurrency
import com.riyo.app.domain.mio.MoneySourceClass
import com.riyo.app.domain.mio.MioTestKit
import com.riyo.app.evidence.Provenance
import java.time.LocalDate
import java.time.ZoneId

/** Synthetic fixtures for the recurring tests. Never real merchants' data; the names are only labels. */
internal object RecurringTestKit {
    val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    val CFG = RecurringConfig.INITIAL
    fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    fun epoch(day: LocalDate) = day.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()

    /** A settled INR payment (money out) as the M-A gate would resolve it. */
    fun event(id: String, day: LocalDate, merchant: String?, amountRupees: Double = 499.0, pkg: String = "com.phonepe.app",
              source: MoneySourceClass = MoneySourceClass.FINANCIAL_SYSTEM, dir: FlowDirection = FlowDirection.OUT,
              stage: EvidenceStage = EvidenceStage.ALERT, currency: CurrencyReading = CurrencyReading.Inr) =
        CanonicalFinancialEvent(
            id, dir, amountRupees, MioCurrency.INR,
            listOf(MioTestKit.candidate(id, pkg = pkg, at = epoch(day), dir = dir, amount = amountRupees, merchant = merchant, source = source, stage = stage, currency = currency)),
            emptyList(),
        )

    fun series(merchant: String, vararg days: LocalDate, amount: Double = 499.0) = days.mapIndexed { i, day -> event("$merchant-$i", day, merchant, amount) }

    fun fact(merchant: String, day: LocalDate, minor: Long = 49_900L) = PaymentFact(merchantKeyOf(merchant)!!, day, minor, false)

    /** A kept record of a monthly or other series, built from payments (days) the way the stored stage will hold them. */
    fun record(
        id: String, merchant: String, vararg days: LocalDate, amountMinor: Long = 49_900L, interval: RecurringInterval = RecurringInterval.MONTHLY,
        intervalProvenance: Provenance? = Provenance.INFERRED, lifecycle: RecurringLifecycle = RecurringLifecycle.ACTIVE,
        autopay: AutopayStatus = AutopayStatus.UNKNOWN, lifecycleDay: LocalDate = days.last(),
    ) = RecurringRecord(
        id = id, displayName = merchant, merchantKey = merchantKeyOf(merchant)!!, inSubscriptions = true, autopayStatus = autopay,
        autopayConfirmedDay = if (autopay == AutopayStatus.UNKNOWN) null else days.last(), lastAutopayNoticeDay = null,
        typicalAmountMinor = amountMinor, interval = interval, intervalProvenance = intervalProvenance, lifecycle = lifecycle,
        lifecycleDay = lifecycleDay, askedForCycleDay = null, provenance = Provenance.CONFIRMED, sourceKind = com.riyo.app.evidence.SourceKind.USER_CONFIRMED,
        createdDay = days.first(), updatedDay = days.last(),
        payments = days.map { RecurringPayment(it, amountMinor) },
    )

    /** A monthly record on the 23rd: 23 Aug, 23 Sep, 23 Oct 2026, so the next expected day is 23 Nov. */
    fun monthly23(id: String = "r1", merchant: String = "Streamflix", amountMinor: Long = 49_900L) =
        record(id, merchant, d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23), amountMinor = amountMinor)
}
