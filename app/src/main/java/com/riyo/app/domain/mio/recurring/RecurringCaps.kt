package com.riyo.app.domain.mio.recurring

import java.time.LocalDate

/** One "Not a subscription" answer: a salted one-way key of the merchant (the hashing is stage R1) and the day. Never the merchant. */
data class Dismissal(val keyHash: String, val day: LocalDate)

sealed interface CapResult<out T> {
    data class Ok<T>(val value: T) : CapResult<T>
    /** The list is full and the strategy is REFUSE: nothing was added and nothing was deleted. */
    data object CapReached : CapResult<Nothing>
}

/** The caps of A22-7 as pure functions. The caller (stage R1) stores what they return. */
object RecurringCaps {
    /** Records: refuse the 51st. Nothing is ever deleted to make room (the owner's data). */
    fun canAddRecord(count: Int, config: RecurringConfig): Boolean = count < config.maxRecords

    /** Dismissals older than the configured days (untouched) are dropped; the day a hash was matched again counts as touching it. */
    fun expire(list: List<Dismissal>, today: LocalDate, config: RecurringConfig): List<Dismissal> =
        list.filter { !it.day.plusDays(config.dismissalDays.toLong()).isBefore(today) }

    /**
     * Add a dismissal. When the list is full ([RecurringConfig.maxDismissals]) the strategy decides, behind ONE constant:
     * ROLL_OFF_OLDEST (the owner's choice in A22 R2: the newest answer is kept, the oldest is forgotten) or REFUSE (the earlier
     * signed text: the new answer is not stored and the suggestion may return). Adding a hash already present refreshes its day.
     */
    fun addDismissal(list: List<Dismissal>, keyHash: String, today: LocalDate, config: RecurringConfig): CapResult<List<Dismissal>> {
        val rest = list.filter { it.keyHash != keyHash }
        if (rest.size < config.maxDismissals) return CapResult.Ok(rest + Dismissal(keyHash, today))
        return when (config.dismissalStrategy) {
            // A22 R2-3(a): oldest day first, ties by the code itself, so the roll-off never depends on the order the rows were read.
            DismissalStrategy.ROLL_OFF_OLDEST -> CapResult.Ok(rest.sortedWith(compareBy({ it.day }, { it.keyHash })).drop(rest.size - config.maxDismissals + 1) + Dismissal(keyHash, today))
            DismissalStrategy.REFUSE -> CapResult.CapReached
        }
    }
}
