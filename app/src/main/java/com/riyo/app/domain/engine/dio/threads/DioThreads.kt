package com.riyo.app.domain.engine.dio.threads

import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.CommunicationThreads
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RelativeDay
import com.riyo.app.domain.engine.dio.situations.DioPlace
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.domain.model.RiyoNotification
import java.time.ZoneId

/*
 * DIO PROTOTYPE — THREADS read-model (stream stca; OWNER-DIO-PROTOTYPE-1015; PROPOSED; AM-7).
 *
 * The owner's meaning of a Thread is larger than a Situation (a "Bangalore Trip" holding a flight, a stay, a ride and an
 * expense). Nothing in Riyo groups across kinds or apps today (EventThreads.link joins one kind; only strong ids and
 * TRANSACTION cross apps), and grouping them automatically would be new inference (OD-A2, #49). So this read-model shows
 * ONLY the groupings Riyo really makes, and the screen shows the cross-situation thread as a PROPOSED concept with no data:
 *   - one real-world thing over several updates (an event thread with 2+ updates; "linked by the same reference" only
 *     when the thread really carries an order/booking/PNR identifier, never showing it);
 *   - one conversation over time (a Communication Thread with 2+ messages);
 *   - one bill announced by several apps (PD-4, Obligations.Index cross-verification, incl. the user's "Same bill?" answers);
 *   - one money movement reported by several apps (EventKind.TRANSACTION, same amount and direction within 30 minutes).
 * Note the naming clash: Riyo already calls the first two "threads" (Event Thread, Communication Thread; AD-14).
 */

enum class DioThreadKind { EVENT, CONVERSATION, SAME_BILL, SAME_PAYMENT }

data class DioThreadItem(
    val key: String,
    val kind: DioThreadKind,
    /** Riyo's label or, for a conversation, who it is with (masked; the app when names are hidden). */
    val title: String,
    /** What holds it together, in Riyo's words ("4 updates · Order placed → Out for delivery"). */
    val line: String,
    /** "Last update 2:41 PM" / "Last update yesterday". */
    val whenLine: String,
    val appNames: List<String>,
    val place: DioPlace?,
    val latestAt: Long,
    val count: Int,
    val leadId: Long,
    /** A conversation's thread id (opens the existing ThreadScreen). */
    val conversationId: String? = null,
    /** The situation detail key for an event or a dated bill. */
    val situationKey: String? = null,
    val eventKind: EventKind? = null,
)

data class DioThreadsModel(
    val events: List<DioThreadItem>,
    val conversations: List<DioThreadItem>,
    val acrossApps: List<DioThreadItem>,
) {
    val isEmpty: Boolean get() = events.isEmpty() && conversations.isEmpty() && acrossApps.isEmpty()
}

object DioThreads {
    fun of(
        all: List<RiyoNotification>,
        now: Long,
        zone: ZoneId,
        inputs: AttentionInputs,
        place: (RiyoNotification) -> DioPlace?,
    ): DioThreadsModel {
        val links = EventThreads.link(all).values.distinctBy { it.key }
        val events = links.filter { it.kind != EventKind.TRANSACTION && it.updates >= 2 }.map { t ->
            val apps = t.items.map { it.appName }.distinct()
            val parts = buildList {
                add("${t.updates} updates · ${t.stages.first().label} → ${t.stage.label}")
                if (t.identifiers.isNotEmpty() && t.kind != EventKind.RIDE && t.kind != EventKind.MEETING && t.kind != EventKind.PAYMENT) add("linked by the same reference")
                if (apps.size > 1) add("from ${apps.size} apps")
            }
            DioThreadItem(DioSituations.eventKey(t), DioThreadKind.EVENT, t.kind.label, parts.joinToString(" · "),
                DioSituations.lastUpdate(t.latest.postedAt, now, zone), apps, place(t.latest), t.latest.postedAt, t.updates, t.latest.id,
                situationKey = DioSituations.eventKey(t), eventKind = t.kind)
        }.sortedByDescending { it.latestAt }

        val conversations = CommunicationThreads.derive(all, now, inputs.known).filter { it.count >= 2 }.map { t ->
            val first = t.members.first().postedAt
            val days = RelativeDay.daysBetween(first, t.latest.postedAt, zone) + 1
            val span = if (days <= 1) "${t.count} messages in one day" else "${t.count} messages over $days days"
            DioThreadItem("c:" + t.id, DioThreadKind.CONVERSATION, PrivacyPresentationPolicy.identity(t.latest),
                (if (t.latest.conversation?.isGroup == true) "Group conversation · " else "Conversation · ") + span,
                DioSituations.lastUpdate(t.latest.postedAt, now, zone), listOf(t.latest.appName), place(t.latest), t.latest.postedAt, t.count,
                t.latest.id, conversationId = t.id)
        }.sortedByDescending { it.latestAt }

        val index = Obligations.Index(all, zone, inputs.billLinks)
        val bills = all.filter { Obligations.key(it) != null && index.groupOf(it) != null }.groupBy { index.groupOf(it)!! }.values
            .mapNotNull { g ->
                val members = g.sortedBy { it.postedAt }
                val apps = members.map { it.appName }.distinct()
                if (apps.size < 2) return@mapNotNull null
                val latest = members.last()
                DioThreadItem("b:${latest.id}", DioThreadKind.SAME_BILL, ComingUp.label(latest.event!!.type),
                    "One bill, announced by ${apps.size} apps", DioSituations.lastUpdate(latest.postedAt, now, zone), apps, place(latest),
                    latest.postedAt, members.size, latest.id)
            }
        val payments = links.filter { it.kind == EventKind.TRANSACTION }.mapNotNull { t ->
            val apps = t.items.map { it.appName }.distinct()
            if (apps.size < 2) return@mapNotNull null
            DioThreadItem(DioSituations.eventKey(t), DioThreadKind.SAME_PAYMENT, t.stage.label,
                "Same payment reported by ${apps.size} apps", DioSituations.lastUpdate(t.latest.postedAt, now, zone), apps, place(t.latest),
                t.latest.postedAt, t.updates, t.latest.id, situationKey = DioSituations.eventKey(t), eventKind = t.kind)
        }
        return DioThreadsModel(events, conversations, (bills + payments).sortedByDescending { it.latestAt })
    }

    fun strings(t: DioThreadItem): List<String> = listOfNotNull(t.title, t.line, t.whenLine, t.place?.label) + t.appNames
}
