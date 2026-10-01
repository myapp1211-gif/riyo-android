package com.riyo.app.domain.engine

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/*
 * Phase 5D.
 *
 * LIFE LEDGER — the month as real-life events from the content-free ledger: parcels delivered, rides
 * taken, trips, payment problems and how they ended, meetings that moved, money movements. Kinds,
 * stages, apps and dates only.
 *
 * FLOW GUARD — Riyo learns when the user is in a stretch (one app in the foreground for a while, the
 * screen on) from Android's usage records. While the user is in one, a new Low/Noise notification from
 * ANOTHER app is moved out of the shade until the stretch is likely over. Android has already played
 * its sound by then (contract §62): this protects the visual pile, not the ears.
 */

data class LedgerLine(val kind: EventKind, val count: Int, val label: String)

data class LifeMonth(val month: YearMonth, val lines: List<LedgerLine>, val events: List<LedgerEvent>) {
    val total: Int get() = events.size
}

object LifeLedger {
    private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

    fun month(events: List<LedgerEvent>, month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): LifeMonth {
        val inMonth = events.filter { YearMonth.from(Instant.ofEpochMilli(it.updatedAt).atZone(zone)) == month }.sortedByDescending { it.updatedAt }
        val byKind = inMonth.groupBy { it.kind }
        val lines = EventKind.entries.mapNotNull { k ->
            val list = byKind[k].orEmpty()
            if (list.isEmpty()) return@mapNotNull null
            val label = when (k) {
                EventKind.DELIVERY -> plural(list.size, "parcel", "parcels") + list.count { it.stage == EventStage.DELIVERED }.let { d -> if (d > 0) " · $d delivered" else "" }
                EventKind.RIDE -> plural(list.size, "ride", "rides")
                EventKind.TRAVEL -> plural(list.size, "trip", "trips") + list.count { it.stage == EventStage.TRAVEL_CANCELLED }.let { d -> if (d > 0) " · $d cancelled" else "" }
                EventKind.PAYMENT -> plural(list.size, "payment followed", "payments followed") +
                    list.count { it.done }.let { d -> if (d > 0) " · $d sorted out" else "" }
                EventKind.FOOD -> plural(list.size, "food order", "food orders")
                EventKind.STAY -> plural(list.size, "stay", "stays")
                EventKind.RETURN -> plural(list.size, "return or refund", "returns and refunds")
                EventKind.SERVICE -> plural(list.size, "service request", "service requests")
                EventKind.APPLICATION -> plural(list.size, "application", "applications")
                EventKind.MEETING -> plural(list.size, "meeting change", "meeting changes")
                EventKind.TRANSACTION -> plural(list.size, "money movement", "money movements")
            }
            LedgerLine(k, list.size, label)
        }
        return LifeMonth(month, lines, inMonth)
    }
}

/** One usage record: when, what kind (Android's UsageEvents type), which app. */
data class FlowEvent(val time: Long, val type: Int, val packageName: String)

object FlowDetector {
    const val RESUMED = 1          // UsageEvents.Event.ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
    const val SCREEN_OFF = 16      // UsageEvents.Event.SCREEN_NON_INTERACTIVE
    const val KEYGUARD_SHOWN = 17  // UsageEvents.Event.KEYGUARD_SHOWN
    const val MIN_STRETCH = 20 * 60_000L

    /**
     * The app the user has been in continuously, and since when, or null. A stretch ends when the
     * screen goes off or the keyguard shows, or another app comes to the foreground (launcher and
     * [ignore] apps break it too).
     */
    fun stretch(events: List<FlowEvent>, now: Long, ignore: Set<String> = emptySet(), min: Long = MIN_STRETCH): Pair<String, Long>? {
        var app: String? = null
        var since = 0L
        for (e in events.sortedBy { it.time }) {
            when (e.type) {
                SCREEN_OFF, KEYGUARD_SHOWN -> app = null
                RESUMED -> if (e.packageName != app) { app = e.packageName.takeIf { it !in ignore }; since = e.time }
            }
        }
        val a = app ?: return null
        return if (now - since >= min) a to since else null
    }

    /** Hold a notification while in flow: a stretch, from another app, rated Low/Noise, not protected. */
    fun shouldHold(stretchApp: String?, notifyingApp: String, filtered: Boolean, protected: Boolean): Boolean =
        stretchApp != null && stretchApp != notifyingApp && filtered && !protected
}
