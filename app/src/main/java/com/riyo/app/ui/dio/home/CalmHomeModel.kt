package com.riyo.app.ui.dio.home

import com.riyo.app.domain.engine.GlimpseKind
import com.riyo.app.domain.engine.HomeGlimpsesView
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.HomeFlow

/*
 * CALM HOME (PROTOTYPE, AM-4 in riyo-ios/docs/master/DIO_PROTOTYPE_AUDIT_2026-10-15.md). Pure read-model over the bands
 * Home already builds ([HomeFlow.of], unchanged). Nothing here ranks, filters by importance or decides "needs you":
 *
 *  - NOW stays on Home exactly as the planner and [HomeFlow] placed it (same objects, same order).
 *  - Invariant 1 guard: any object Home counts as needing you ([FlowObject.needsYou], the ONE definition read by
 *    [HomeFlow.needsYou] and the Valley headline) stays on Home even if [HomeFlow] put it in NEXT/LATER (e.g. an overdue
 *    dated item without an OD-1 window). So the calm Home never says "N things need you" while hiding one of them, and
 *    Dio never receives a needs-you object (V4:340).
 *  - Everything else in NEXT/LATER (coming up, further ahead, open requests, approaching events, waiting-not-urgent
 *    threads) is shown in Dio instead; Home keeps one entry to it.
 *  - "Riyo noticed" routines (Fio habit predictions, not notification-derived) are left out of the calm Home and not
 *    sent to Dio either (they stay in Fio / What Riyo learned).
 */
data class CalmHomeModel(
    /** What Home shows: NOW in planner order, then any needs-you object from NEXT/LATER. */
    val now: List<FlowObject>,
    /** NEXT/LATER objects that Dio shows instead (never needs-you). */
    val inDio: List<FlowObject>,
    /** "Riyo noticed" routines left out of the calm Home. */
    val routinesLeftOut: Int,
) {
    /** Home's needs-you count over what the calm Home shows: equals [HomeFlow.needsYou] over the full bands. */
    val needsYou: Int get() = now.count { it.needsYou }

    /** The NOW label, from Home's own wording ("Needs you now" only when something in it needs you, else "Now"). */
    val hint: String get() = HomeFlow.hint(FlowBand(FlowZone.NOW, now))

    val shown: List<FlowObject> get() = now.take(CAP)
    val more: Int get() = (now.size - CAP).coerceAtLeast(0)
    val isEmpty: Boolean get() = now.isEmpty()

    companion object {
        /** The same cap as Home's bands. */
        const val CAP = HomeFlow.CAP
    }
}

/** Where a calm line opens: the same destinations Home's flow opens today. */
sealed interface CalmTarget {
    data class Thread(val id: String) : CalmTarget
    data class Item(val id: Long) : CalmTarget
    /** A Life Moment invitation: the Rio tab. */
    data object Moments : CalmTarget
    /** A Lio question: the Lio screen. */
    data object Lio : CalmTarget
    /** People waiting: opened in place (Home's own waiting object lists who). */
    data object Waiting : CalmTarget
    data object None : CalmTarget
}

object CalmHome {
    fun of(bands: List<FlowBand>): CalmHomeModel {
        val now = bands.filter { it.zone == FlowZone.NOW }.flatMap { it.objects }
        val ahead = bands.filter { it.zone != FlowZone.NOW }.flatMap { it.objects }
        val stays = ahead.filter { it.needsYou }
        val routines = ahead.count { !it.needsYou && it.kind == FlowKind.ROUTINE }
        val inDio = ahead.filter { !it.needsYou && it.kind != FlowKind.ROUTINE }
        return CalmHomeModel(now + stays, inDio, routines)
    }

    /**
     * 0.56.1: the calm Home's "N things need you" counts exactly the cards flagged needs-you on this screen ([CalmHomeModel.needsYou]),
     * so the headline can never disagree with the list below it. [Horizon] counts urgent threads, which can differ from the
     * flagged objects (a check-in or boarding event is flagged by Home but is not an urgent thread). Only the count wording of
     * the STRONG/PRESENT pulse is replaced; the pulse, the sub line and every classification are untouched.
     */
    fun headline(h: com.riyo.app.domain.engine.HorizonView, calm: CalmHomeModel): com.riyo.app.domain.engine.HorizonView {
        val n = calm.needsYou
        val counted = h.pulse == com.riyo.app.domain.engine.PulseLevel.STRONG || h.pulse == com.riyo.app.domain.engine.PulseLevel.PRESENT
        return if (counted && n > 0) h.copy(centre = "$n ${if (n == 1) "thing needs" else "things need"} you") else h
    }

    /** The same routing Home's flow uses (HomeScreen onOpen), as data. */
    fun target(o: FlowObject): CalmTarget = when {
        o.kind == FlowKind.WAITING -> CalmTarget.Waiting
        o.kind == FlowKind.INVITE && o.key.startsWith("moment:") -> CalmTarget.Moments
        o.kind == FlowKind.INVITE -> CalmTarget.Lio
        o.thread != null -> if (o.thread.thread.count > 1 || o.thread.thread.isConversation) CalmTarget.Thread(o.thread.thread.id) else CalmTarget.Item(o.thread.lead.id)
        o.threadId != null -> CalmTarget.Thread(o.threadId)
        o.leadId != null -> CalmTarget.Item(o.leadId)
        else -> CalmTarget.None
    }

    /**
     * The life signal without its Dio glimpse: that one is the notification count (notification-derived), which moves to
     * Dio with the signal line. Fio, Lio and Tio glimpses stay. Null when nothing is left.
     */
    fun personalGlimpses(v: HomeGlimpsesView?): HomeGlimpsesView? =
        v?.copy(glimpses = v.glimpses.filter { it.kind != GlimpseKind.SPIO })

    /** One line for the entry to Dio. New copy (prototype, needs M-b). Never a count, never "needs you". */
    fun dioEntryLine(m: CalmHomeModel): String =
        if (m.inDio.isNotEmpty()) "What's coming up and what's in progress is in Dio."
        else "Your digital world and today's signal are in Dio."

    const val DIO_ENTRY_TITLE = "More in Dio"
    const val SHOW_SIGNED = "Show the signed Home (rev 2.6)"
    const val SHOW_CALM = "Prototype · back to the prototype Home"
    const val MARKER = "Prototype · Home (NOW only)"

    /** Every new string this variant puts on screen (for the wording tests and the conflict rows). */
    val newCopy: List<String> = listOf(
        DIO_ENTRY_TITLE, "What's coming up and what's in progress is in Dio.", "Your digital world and today's signal are in Dio.",
        SHOW_SIGNED, SHOW_CALM, MARKER,
    )
}
