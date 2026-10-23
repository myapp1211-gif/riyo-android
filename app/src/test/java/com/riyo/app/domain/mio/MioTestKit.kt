package com.riyo.app.domain.mio

import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.model.RiyoNotification

/** Synthetic notifications run through the real pipeline (signals, classifier, extractor). Never real content. */
internal object MioTestKit {
    const val SMS = "com.google.android.apps.messaging"
    const val HDFC_APP = "com.snapwork.hdfc"
    const val PHONEPE = "com.phonepe.app"
    const val GPAY = "com.google.android.apps.nbu.paisa.user"

    fun sms(sender: String, text: String, minutesAgo: Long = 5) = Msg.run(Msg.app(SMS, "Messages", sender, text, minutesAgo))
    fun hdfcApp(text: String, minutesAgo: Long = 5) = Msg.run(Msg.app(HDFC_APP, "HDFC Bank", "HDFC Bank", text, minutesAgo))
    fun phonepe(title: String, text: String, minutesAgo: Long = 5) = Msg.run(Msg.app(PHONEPE, "PhonePe", title, text, minutesAgo))

    /** Number of distinct payment threads among [rows] (a row with no thread counts as its own). */
    fun paymentThreads(vararg rows: RiyoNotification): Int {
        val threads = EventThreads.link(rows.toList())
        return rows.map { threads[it.id]?.key ?: "row:${it.id}" }.toSet().size
    }

    fun candidate(
        id: String, pkg: String = HDFC_APP, at: Long = 0L, dir: FlowDirection? = FlowDirection.OUT, amount: Double? = 2500.0,
        currency: CurrencyReading = CurrencyReading.Inr, merchant: String? = null, last4: String? = null, issuer: String? = null,
        ref: String? = null, stage: EvidenceStage = EvidenceStage.ALERT, source: MoneySourceClass = MoneySourceClass.BANK_CARD,
    ) = FinancialCandidate(
        observationId = id, packageName = pkg, channel = ObservationChannel.BANK_APP, sourceClass = source, observedAt = at,
        direction = dir, amount = amount, currency = currency, counterparty = merchant, accountLast4 = last4, issuer = issuer,
        reference = ref, stage = stage,
    )
}
