package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MioRecurringDismissedEntity
import com.riyo.app.data.local.MioRecurringEntity
import com.riyo.app.data.local.MioRecurringPaymentEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.mio.CanonicalFinancialEvent
import com.riyo.app.domain.mio.MioCurrency
import com.riyo.app.domain.mio.MioEvidenceGate
import com.riyo.app.domain.mio.PaymentMatching
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.AutopaySuggestion
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.CapResult
import com.riyo.app.domain.mio.recurring.Dismissal
import com.riyo.app.domain.mio.recurring.EntrySource
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.OwnerAnswers
import com.riyo.app.domain.mio.recurring.PaymentFact
import com.riyo.app.domain.mio.recurring.PaymentFacts
import com.riyo.app.domain.mio.recurring.PaymentMatch
import com.riyo.app.domain.mio.recurring.PaymentRole
import com.riyo.app.domain.mio.recurring.PaymentToRecord
import com.riyo.app.domain.mio.recurring.RecordUpdates
import com.riyo.app.domain.mio.recurring.RecurringCaps
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringLifecycle
import com.riyo.app.domain.mio.recurring.RecurringPayment
import com.riyo.app.domain.mio.recurring.RecurringRecord
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.Suggestions
import com.riyo.app.domain.mio.recurring.SubscriptionSuggestion
import com.riyo.app.domain.mio.recurring.merchantKeyOf
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** What a write to the owner's records returned. Nothing is ever deleted to make room for another record. */
sealed interface RecurringWrite<out T> {
    data class Ok<T>(val value: T) : RecurringWrite<T>
    /** The 51st record: refused, with the count, and nothing is deleted. */
    data class CapReached(val max: Int) : RecurringWrite<Nothing>
    data class Invalid(val why: String) : RecurringWrite<Nothing>
    data object NotFound : RecurringWrite<Nothing>
}

/**
 * What the one-time Q-I re-key (signed M5 R6 RK-2) did, in memory only: it is never stored, logged or shown. [recordsBefore] equals
 * [recordsAfter] and [paymentsBefore] equals [paymentsAfter], or the re-key's transaction was rolled back and nothing changed.
 */
data class QiRekeyCounts(val recordsBefore: Int, val recordsAfter: Int, val paymentsBefore: Int, val paymentsAfter: Int, val keysChanged: Int)

/**
 * A22 (signed R1/R2/R3, addendum R1): the owner's subscription and AutoPay records, in the one encrypted database.
 *
 *  - Suggestions live in memory. A record exists only after the owner's "Keep this" or a hand-made entry (A22-4).
 *  - Retention, Delete history, Lio "Forget all" and the totals switch NEVER delete a record or an entry. Only the owner (Remove,
 *    Remove all) and Erase Everything do. Reset learning removes only the hashed dismissals.
 *  - Logging: none. Nothing here writes a merchant, an amount or a day anywhere but its own tables.
 *  - Pure rules (recognition, windows, answers, caps) are in domain/mio/recurring; this class only loads, calls them and stores.
 *  - The ONE start-up step (signed M5 R6 RK-2, with RK-10 B amending signed A22-1 for this re-key only, and RK-11 a): at the first
 *    start of the app's process, whatever starts it, [ensureQiKeysTried] re-keys the kept records to the Q-I key, and every path that
 *    attaches a payment or compares a key waits for that try first. It reads only these records' own names, no notification row.
 *    No other start-up step, re-read of stored rows or extractor VERSION change is added. Nothing is stored to say it ran (the
 *    owner's MB-1 reading OQ-1 a): after a success, the next process start finds every key already equal and writes nothing.
 *  - MB-2 E-1 (the MB-1 re-check's L-3 rule, RC1 l.253-259): every owner write awaits [ensureQiKeysTried] BEFORE its transaction,
 *    and every read-modify-write path reads its record INSIDE the transaction, so neither the re-key nor the ingestion hook can
 *    interleave between the read and [save] (which rewrites every payment entry of the record). The view path is
 *    [observeAfterRekey]. E-2 (O-3): nothing guarded is called inside a transaction (a scan test, T-07, enforces it).
 */
class MioRecurringRepository(
    private val db: RiyoDatabase,
    private val config: RecurringConfig = RecurringConfig.INITIAL,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val dao get() = db.mioRecurring()

    /**
     * TESTS ONLY (T-08, the L-3 ordering checks): told when the re-key try completes, when an owner write's transaction starts, and
     * between an owner write's read and its save. Null in the app; it carries no data (a path name only).
     */
    internal class TestHooks(
        val tried: () -> Unit = {},
        val writeStarted: (String) -> Unit = {},
        val afterRead: suspend (String) -> Unit = {},
    )
    @Volatile internal var testHooks: TestHooks? = null

    /** The start of an owner write's transaction (the T-08 ordering log). */
    private fun started(path: String) { testHooks?.writeStarted?.invoke(path) }

    // ---------------------------------------------------------------- reading

    fun observeAll(): Flow<List<RecurringRecord>> = combine(dao.observeRecords(), dao.observePayments()) { rs, ps ->
        val by = ps.groupBy { it.recordId }
        rs.map { toDomain(it, by[it.id].orEmpty()) }
    }

    /**
     * MB-2 E-1 (c): the records for the Route B screens, only after the one-time re-key has been tried, so no view compares a
     * pre-re-key key (S-01a, S-02a, S-04a wait on this). A failed try changes nothing and is not retried in this process (RK-2).
     */
    fun observeAfterRekey(): Flow<List<RecurringRecord>> = flow { ensureQiKeysTried(); emitAll(observeAll()) }

    suspend fun records(): List<RecurringRecord> {
        val by = dao.allPayments().groupBy { it.recordId }
        return dao.records().map { toDomain(it, by[it.id].orEmpty()) }
    }

    suspend fun record(id: String): RecurringRecord? = dao.record(id)?.let { toDomain(it, dao.payments(id)) }
    /** One cheap query: the hook does nothing at all when this is 0. */
    suspend fun recordCount(): Int = dao.recordCount()

    // ---------------------------------------------------------------- validation

    /** A name the owner will see: 1 to 60 characters, not a UPI handle, not a phone number, not digits only. */
    fun validName(raw: String): String? {
        val n = raw.trim()
        if (n.isEmpty() || n.length > 60 || '@' in n) return null
        val digits = n.count { it.isDigit() }
        if (digits == n.count { !it.isWhitespace() } || (digits >= 7 && n.all { it.isDigit() || it in "+- ()" })) return null
        return n
    }

    // ---------------------------------------------------------------- creating (the owner chose)

    /** "Keep this" on a suggestion. The interval defaults to the inferred one; the owner may state another (then CONFIRMED). */
    suspend fun confirmSuggestion(s: SubscriptionSuggestion, stated: RecurringInterval?, today: LocalDate): RecurringWrite<RecurringRecord> {
        ensureQiKeysTried()                                                     // E-1 (a)
        val name = validName(s.name) ?: return RecurringWrite.Invalid("name")
        val key = merchantKeyOf(s.name) ?: return RecurringWrite.Invalid("merchant")
        val amounts = s.amountsMinor
        if (amounts.isEmpty() || amounts.any { it <= 0 }) return RecurringWrite.Invalid("amount")
        val interval = stated ?: s.interval
        val payments = s.days.zip(amounts).map { (d, a) -> RecurringPayment(d, a) }.takeLast(config.paymentsKept)
        val rec = newRecord(name, key, true, AutopayStatus.UNKNOWN, null, median(payments.map { it.amountMinor }), interval,
            if (stated != null) Provenance.CONFIRMED else Provenance.INFERRED, SourceKind.USER_CONFIRMED, today, payments)
        return insert(rec)
    }

    /** "Yes, keep it" on a detected AutoPay. The owner supplies (or confirms) the usual amount; status is set by the owner's answer only. */
    suspend fun confirmAutopay(s: AutopaySuggestion, amountMinor: Long, status: AutopayStatus, today: LocalDate): RecurringWrite<RecurringRecord> {
        ensureQiKeysTried()                                                     // E-1 (a)
        if (status == AutopayStatus.UNKNOWN) return RecurringWrite.Invalid("status")
        val name = validName(s.name) ?: return RecurringWrite.Invalid("name")
        if (amountMinor <= 0) return RecurringWrite.Invalid("amount")
        val rec = newRecord(name, s.merchantKey, false, status, today, amountMinor, RecurringInterval.UNKNOWN, null, SourceKind.USER_CONFIRMED, today, emptyList())
            .copy(lastAutopayNoticeDay = s.day)
        return insert(rec)
    }

    /** A record the owner makes by hand: "You added this", never "detected". Its interval is the owner's word (CONFIRMED). */
    suspend fun createByHand(
        name: String, amountMinor: Long, interval: RecurringInterval, inSubscriptions: Boolean, autopay: AutopayStatus, today: LocalDate,
    ): RecurringWrite<RecurringRecord> {
        ensureQiKeysTried()                                                     // E-1 (a)
        val n = validName(name) ?: return RecurringWrite.Invalid("name")
        val key = merchantKeyOf(n) ?: return RecurringWrite.Invalid("merchant")
        if (amountMinor <= 0) return RecurringWrite.Invalid("amount")
        if (!inSubscriptions && autopay == AutopayStatus.UNKNOWN) return RecurringWrite.Invalid("a record is in at least one list")
        val rec = newRecord(n, key, inSubscriptions, autopay, if (autopay == AutopayStatus.UNKNOWN) null else today, amountMinor, interval,
            if (interval == RecurringInterval.UNKNOWN) null else Provenance.CONFIRMED, SourceKind.USER_CREATED, today, emptyList())
        return insert(rec)
    }

    private fun newRecord(
        name: String, key: String, inSubs: Boolean, autopay: AutopayStatus, autopayDay: LocalDate?, typical: Long, interval: RecurringInterval,
        intervalProvenance: Provenance?, source: SourceKind, today: LocalDate, payments: List<RecurringPayment>,
    ) = RecurringRecord(
        id = UUID.randomUUID().toString(), displayName = name, merchantKey = key, inSubscriptions = inSubs, autopayStatus = autopay,
        autopayConfirmedDay = autopayDay, lastAutopayNoticeDay = null, typicalAmountMinor = typical, interval = interval,
        intervalProvenance = intervalProvenance, lifecycle = RecurringLifecycle.ACTIVE, lifecycleDay = today, askedForCycleDay = null,
        provenance = Provenance.CONFIRMED, sourceKind = source, createdDay = today, updatedDay = today, payments = payments,
        youAddedThis = source == SourceKind.USER_CREATED, currency = MioCurrency.INR,
    )

    private suspend fun insert(rec: RecurringRecord): RecurringWrite<RecurringRecord> = db.withTransaction {
        started("insert")
        if (!RecurringCaps.canAddRecord(dao.recordCount(), config)) return@withTransaction RecurringWrite.CapReached(config.maxRecords)
        save(rec)
        RecurringWrite.Ok(rec)
    }

    // ---------------------------------------------------------------- owner edits and answers

    /**
     * E-1 (b): one owner edit of one record, read and saved in ONE transaction (after the re-key try, E-1 (a)), so nothing can
     * interleave between the read and [save]. [change] returns the record to save, or the refusal; it runs inside the transaction
     * and calls nothing guarded (E-2).
     */
    private suspend fun editInTransaction(path: String, id: String, change: (RecurringRecord) -> RecurringWrite<RecurringRecord>): RecurringWrite<RecurringRecord> {
        ensureQiKeysTried()
        return db.withTransaction {
            started(path)
            val r = record(id) ?: return@withTransaction RecurringWrite.NotFound
            testHooks?.afterRead?.invoke(path)
            val w = change(r)
            if (w is RecurringWrite.Ok) save(w.value)
            w
        }
    }

    suspend fun addPaymentByHand(id: String, day: LocalDate, amountMinor: Long, today: LocalDate): RecurringWrite<RecurringRecord> {
        if (amountMinor <= 0) return RecurringWrite.Invalid("amount")
        return editInTransaction("addPaymentByHand", id) { r -> RecurringWrite.Ok(RecordUpdates.addByHand(r, day, amountMinor, today, config)) }
    }

    suspend fun applyOwnerAnswer(id: String, answer: OwnerAnswer, today: LocalDate): RecurringWrite<RecurringRecord> =
        editInTransaction("applyOwnerAnswer", id) { r -> RecurringWrite.Ok((OwnerAnswers.apply(r, answer, today, config) as com.riyo.app.domain.mio.recurring.AnswerResult.Applied).record) }

    /**
     * The question for this cycle was actually SHOWN to the owner: only now is the cycle marked asked (a question that waited its turn
     * is not marked, and one that is dropped because a payment arrived or the next cycle opened is never asked late).
     */
    suspend fun markQuestionShown(id: String, cycleDay: LocalDate, today: LocalDate): RecurringWrite<RecurringRecord> =
        editInTransaction("markQuestionShown", id) { r -> RecurringWrite.Ok(r.copy(askedForCycleDay = cycleDay, updatedDay = today)) }

    /** Only the owner sets ACTIVE or INACTIVE (or clears to UNKNOWN). Never inferred. */
    suspend fun setAutopayStatus(id: String, status: AutopayStatus, today: LocalDate): RecurringWrite<RecurringRecord> =
        editInTransaction("setAutopayStatus", id) { r ->
            if (!r.inSubscriptions && status == AutopayStatus.UNKNOWN) RecurringWrite.Invalid("a record is in at least one list")
            else RecurringWrite.Ok(AutopayEvidence.setByOwner(r, status, today))
        }

    /**
     * The owner edits the name or the usual amount: USER_CORRECTED, and later payments match the new merchant key. A record the owner
     * made by hand stays USER_CREATED, so it still says "You added this" (A22-9, R2-10; the owner's MB-1 reading OQ-7 a).
     */
    suspend fun edit(id: String, newName: String?, newAmountMinor: Long?, today: LocalDate): RecurringWrite<RecurringRecord> =
        editInTransaction("edit", id) { r ->
            var out = r
            if (newName != null) {
                val n = validName(newName) ?: return@editInTransaction RecurringWrite.Invalid("name")
                out = out.copy(displayName = n, merchantKey = merchantKeyOf(n) ?: return@editInTransaction RecurringWrite.Invalid("merchant"))
            }
            if (newAmountMinor != null) { if (newAmountMinor <= 0) return@editInTransaction RecurringWrite.Invalid("amount"); out = out.copy(typicalAmountMinor = newAmountMinor) }
            RecurringWrite.Ok(out.copy(sourceKind = correctedKind(r), updatedDay = today))
        }

    /** The owner states the interval: CONFIRMED at once, and an inferred one never overwrites it. A hand-made record stays USER_CREATED. */
    suspend fun confirmInterval(id: String, interval: RecurringInterval, today: LocalDate): RecurringWrite<RecurringRecord> =
        editInTransaction("confirmInterval", id) { r -> RecurringWrite.Ok(RecordUpdates.confirmInterval(r, interval, today).copy(sourceKind = correctedKind(r))) }

    /** An owner correction: USER_CORRECTED, except that a record the owner made by hand keeps USER_CREATED ("You added this"). */
    private fun correctedKind(r: RecurringRecord): SourceKind =
        if (r.sourceKind == SourceKind.USER_CREATED) SourceKind.USER_CREATED else SourceKind.USER_CORRECTED

    // ---------------------------------------------------------------- removing

    /** "Remove" in the record's Detail: the record and its payments are physically gone, in ONE transaction. Nothing else is remembered. */
    suspend fun removeRecord(id: String): Boolean {
        ensureQiKeysTried()                                                     // E-1 (a)
        return db.withTransaction {
            started("removeRecord")
            if (dao.record(id) == null) return@withTransaction false
            dao.deletePaymentsOf(id); dao.deleteRecord(id); true
        }
    }

    /**
     * A22 R3 "Remove" after "Yes, I cancelled it": a HARD delete of the record and its payments in one transaction, and ONLY a
     * salted one-way key of the merchant plus the day, with the same 200-cap rule as "Not a subscription".
     */
    suspend fun removeCancelled(id: String, today: LocalDate): Boolean {
        ensureQiKeysTried()
        return db.withTransaction {
            val r = dao.record(id) ?: return@withTransaction false
            dao.deletePaymentsOf(id); dao.deleteRecord(id)
            persistDismissals(RecurringCaps.addDismissal(readDismissals(), hashOf(merchantKeyOf(r.displayName) ?: r.merchantKey), today, config).let { (it as? CapResult.Ok)?.value ?: readDismissals() })
            true
        }
    }

    /** "Remove all subscription and AutoPay records": every record and entry, ONE transaction. Dismissals stay (Reset learning removes them). Returns the count removed. */
    suspend fun removeAll(): Int {
        ensureQiKeysTried()                                                     // E-1 (a)
        return db.withTransaction {
            started("removeAll")
            val n = dao.recordCount()
            dao.deleteAllPayments(); dao.deleteAllRecords()
            n
        }
    }

    // ---------------------------------------------------------------- dismissals ("Not a subscription")

    /**
     * The code of a shop stored from the Q-I build on, under its own label (signed M5 R6 RK-3, RK-12 b): it is checked under the Q-I
     * key only. Codes stored before this build carry the old label and are checked only under the old key ([oldLabelHashOf]).
     */
    private fun hashOf(merchantKey: String) = IdHash.of("mio-dismiss-qi:$merchantKey")
    /** Only for the RK-3 look-up of codes stored before the Q-I build. Nothing is ever stored under this label again. */
    private fun oldLabelHashOf(oldKey: String) = IdHash.of("mio-dismiss:$oldKey")
    /**
     * RK-3: the old key of a shop, worked out in memory from its Q-I key (so from the shop name alone, RK-1A) and never stored. The
     * old rule absorbs every Q-I step, so the old key of the Q-I key equals the old key of the name.
     */
    private fun oldKeyOf(qiKey: String): String? = PaymentMatching.normaliseMerchant(qiKey)
    private suspend fun readDismissals(): List<Dismissal> = dao.dismissals().map { Dismissal(it.keyHash, LocalDate.parse(it.dismissedDay)) }
    private suspend fun persistDismissals(list: List<Dismissal>) {
        dao.deleteAllDismissals()
        list.forEach { dao.putDismissal(MioRecurringDismissedEntity(it.keyHash, it.day.toString())) }
    }

    /** "Not a subscription" / "Not an AutoPay": a salted one-way key and a day, never the merchant. At 200 the oldest rolls off (A22 R2). */
    suspend fun dismiss(merchantKey: String, today: LocalDate): CapResult<Unit> {
        ensureQiKeysTried()
        return db.withTransaction {
            when (val r = RecurringCaps.addDismissal(RecurringCaps.expire(readDismissals(), today, config), hashOf(merchantKey), today, config)) {
                is CapResult.Ok -> { persistDismissals(r.value); CapResult.Ok(Unit) }
                CapResult.CapReached -> CapResult.CapReached
            }
        }
    }

    /** Reset learning: only the dismissals. Records and entries are untouched. */
    suspend fun clearDismissals() = dao.deleteAllDismissals()

    // ---------------------------------------------------------------- suggestions (memory) and the touch (the one write on a read path)

    /**
     * The suggestions for [events] and [notices]. In memory: nothing is stored. The one write is the TOUCH: a live dismissal that
     * matches a candidate merchant gets today as its day, at most once per key per day, never a new row. A failure of that write is
     * swallowed: the suggestions are the same and the next open retries (a dismissal may then expire a little earlier).
     * RK-3 (signed M5 R6): a shop is answered if the code of its Q-I key (this build's label) OR the code of its old key (the label
     * of codes stored before this build) is live; every matching code, of either label, is touched (RK-3 a). No row is added.
     */
    suspend fun suggestions(events: List<CanonicalFinancialEvent>, notices: List<AutopayNotice>, today: LocalDate): Suggestions {
        ensureQiKeysTried()
        val live = RecurringCaps.expire(readDismissals(), today, config).map { it.keyHash }.toSet()
        val matched = HashSet<String>()
        val isDismissed = { key: String ->
            val hits = listOfNotNull(hashOf(key), oldKeyOf(key)?.let(::oldLabelHashOf)).filter { it in live }
            matched += hits
            hits.isNotEmpty()
        }
        val result = RecurringSuggestions.compute(events, notices, records(), isDismissed, config, zone)
        matched.forEach { runCatching { dao.touchDismissal(it, today.toString()) } }
        return result
    }

    // ---------------------------------------------------------------- the ingestion hook and reconcile

    private fun evidenceKeyOf(event: CanonicalFinancialEvent) = IdHash.of("mio-pay:${event.id}")

    /**
     * Attach ONE resolved payment to the record it belongs to, if exactly one fits. Idempotent: the same payment (the same key) is
     * never added twice, and a retained alert whose entry lost its key is ADOPTED (the key is set, no new entry) when the same
     * record already holds an unkeyed observed entry of the same day, amount and role (accepted cost: two genuine same-day,
     * same-amount payments to one record count as one). An entry the owner added is never adopted.
     */
    suspend fun attachObserved(event: CanonicalFinancialEvent, today: LocalDate): Boolean {
        // RK-11 a: no payment is attached in this process before the Q-I re-key was tried.
        ensureQiKeysTried()
        return db.withTransaction { attachInTransaction(event, today) }
    }

    private suspend fun attachInTransaction(event: CanonicalFinancialEvent, today: LocalDate): Boolean {
        val fact = PaymentFacts.of(event, zone) ?: return false
        val all = records()
        val m = PaymentToRecord.match(fact, all, config) as? PaymentMatch.Attach ?: return false
        val key = evidenceKeyOf(event)
        val stored = dao.payments(m.record.id)
        if (stored.any { it.evidenceKey == key }) return false
        // Adopt by day and amount only: the same payment may have been stored as the cycle payment and now read as an extra one.
        val adoptable = stored.firstOrNull {
            it.evidenceKey == null && it.entrySource == EntrySource.OBSERVED.name && it.payDay == fact.day.toString() && it.amountMinor == fact.amountMinor
        }
        if (adoptable != null) { dao.setEvidenceKey(adoptable.id, key); return true }
        val out = RecordUpdates.attach(m.record, fact, m.role, key, today, config)
        if (out == m.record) return false
        save(out)
        return true
    }

    /** Reads the retained rows and attaches every resolved payment. Safe to run any number of times; it cannot double add. */
    suspend fun reconcile(rows: List<RiyoNotification>, today: LocalDate): Int {
        ensureQiKeysTried()
        if (recordCount() == 0) return 0
        var n = 0
        MioEvidenceGate.resolveRows(rows).events.forEach { if (attachObserved(it, today)) n++ }
        return n
    }

    // ---------------------------------------------------------------- the one-time Q-I re-key (signed M5 R6 RK-2, RK-10 B, RK-11 a)

    private val qiMutex = Mutex()
    @Volatile private var qiTried = false

    /**
     * Tries the re-key once per repository instance, that is once per process (the container holds one). Called at the first start
     * of the app's process and awaited before any payment is attached or any key is compared. A failure changes nothing (one
     * transaction) and is NOT retried in this process: it is tried again at the next start of the app's process (RK-2). Until it
     * succeeds, kept records keep their old keys, so a payment attaches to a record only where its Q-I key equals that old key.
     */
    suspend fun ensureQiKeysTried() {
        if (qiTried) return
        qiMutex.withLock {
            if (qiTried) return
            try {
                rekeyToQi()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e                                                  // not tried: the next caller tries
            } catch (_: Throwable) {
                // Contained: nothing changed (the transaction rolled back); the next process start tries again. Nothing is written about it.
            }
            qiTried = true
            testHooks?.tried?.invoke()
        }
    }

    /**
     * RK-2: every kept record's merchantKey becomes the Q-I key of its own displayName, in ONE transaction, with the counts of
     * records and payment entries before and after (a difference throws, so nothing is kept). Idempotent. Changes only merchantKey
     * (a targeted update: no payment entry is rewritten, no day, status, answer, provenance or source kind moves) and stores no old
     * key. A record whose name gives no Q-I key keeps its old key and is never deleted. Reads no notification row.
     */
    suspend fun rekeyToQi(): QiRekeyCounts = db.withTransaction {
        val recordsBefore = dao.recordCount()
        if (recordsBefore == 0) return@withTransaction QiRekeyCounts(0, 0, 0, 0, 0)
        val paymentsBefore = dao.allPayments().size
        var changed = 0
        dao.records().forEach { e ->
            val qi = merchantKeyOf(e.displayName) ?: return@forEach
            if (qi != e.merchantKey) {
                check(dao.setMerchantKey(e.id, qi) == 1) { "re-key: one record expected" }
                changed++
            }
        }
        val counts = QiRekeyCounts(recordsBefore, dao.recordCount(), paymentsBefore, dao.allPayments().size, changed)
        check(counts.recordsBefore == counts.recordsAfter && counts.paymentsBefore == counts.paymentsAfter) { "re-key: counts differ" }
        counts
    }

    // ---------------------------------------------------------------- retention (called by Retention.run AFTER pruneOld)

    /**
     * (a) An entry's private key is nulled ONLY when its source row is gone (never by time alone, so a retained alert is never
     * re-added as new); (b) dismissals untouched for the configured days expire. A22-29: retention never removes a record or an
     * entry (with or without its record); it only nulls keys and expires dismissals. [existingRowIds] = the ids of the notification
     * rows that still exist AFTER pruneOld.
     */
    suspend fun sweep(existingRowIds: Collection<Long>, today: LocalDate) = sweep({ existingRowIds }, today)

    /**
     * Same, but the ids are loaded (and hashed) only when there is something to do: with no keyed payment and no dismissal it returns
     * at once, before loading a single payment or id (the 0.56.3 lesson: this runs on every start and listener connect, and a phone
     * with no records must pay nothing for it).
     */
    suspend fun sweep(existingRowIds: suspend () -> Collection<Long>, today: LocalDate) = db.withTransaction {
        // Mio sweep fix (owner, L2487): no orphan delete here, on either path; an entry without a record stays (A22-29).
        if (dao.keyedPaymentCount() == 0 && dao.dismissalCount() == 0) return@withTransaction
        val alive = existingRowIds().mapTo(HashSet()) { IdHash.of("mio-pay:$it") }
        dao.allPayments().forEach { p -> if (p.evidenceKey != null && p.evidenceKey !in alive) dao.setEvidenceKey(p.id, null) }
        val kept = RecurringCaps.expire(readDismissals(), today, config)
        if (kept.size != dao.dismissalCount()) persistDismissals(kept)
    }

    // ---------------------------------------------------------------- mapping

    private fun median(v: List<Long>) = v.sorted().let { if (it.isEmpty()) 1L else it[it.size / 2] }

    private suspend fun save(r: RecurringRecord) {
        val e = MioRecurringEntity(
            r.id, r.displayName, r.merchantKey, r.inSubscriptions, r.autopayStatus.name, r.autopayConfirmedDay?.toString(), r.lastAutopayNoticeDay?.toString(),
            r.currency.code, r.typicalAmountMinor, r.interval.name, r.intervalProvenance?.name, r.lifecycle.name, r.lifecycleDay.toString(),
            r.askedForCycleDay?.toString(), r.provenance.name, r.sourceKind?.name, r.createdDay.toString(), r.updatedDay.toString(),
        )
        if (dao.record(r.id) == null) dao.insertRecord(e) else dao.updateRecord(e)
        dao.deletePaymentsOf(r.id)
        r.payments.forEach { p ->
            dao.insertPayment(MioRecurringPaymentEntity(UUID.randomUUID().toString(), r.id, p.day.toString(), p.amountMinor, p.role.name, p.uncertain, p.evidenceKey, p.entrySource.name))
        }
    }

    private fun toDomain(e: MioRecurringEntity, ps: List<MioRecurringPaymentEntity>) = RecurringRecord(
        id = e.id, displayName = e.displayName, merchantKey = e.merchantKey, inSubscriptions = e.inSubscriptions,
        autopayStatus = AutopayStatus.valueOf(e.autopayStatus), autopayConfirmedDay = e.autopayConfirmedDay?.let(LocalDate::parse),
        lastAutopayNoticeDay = e.lastAutopayNoticeDay?.let(LocalDate::parse), typicalAmountMinor = e.typicalAmountMinor,
        interval = RecurringInterval.valueOf(e.intervalKind), intervalProvenance = e.intervalProvenance?.let(Provenance::valueOf),
        lifecycle = RecurringLifecycle.valueOf(e.lifecycle), lifecycleDay = LocalDate.parse(e.lifecycleDay),
        askedForCycleDay = e.askedForCycleDay?.let(LocalDate::parse), provenance = Provenance.valueOf(e.provenance),
        sourceKind = e.sourceKind?.let(SourceKind::valueOf), createdDay = LocalDate.parse(e.createdDay), updatedDay = LocalDate.parse(e.updatedDay),
        payments = ps.sortedWith(compareBy({ it.payDay }, { it.id })).map {
            RecurringPayment(LocalDate.parse(it.payDay), it.amountMinor, PaymentRole.valueOf(it.role), it.uncertain, EntrySource.valueOf(it.entrySource), it.evidenceKey)
        },
        youAddedThis = e.sourceKind == SourceKind.USER_CREATED.name,
        currency = MioCurrency.INR,
    )
}
