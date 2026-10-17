package com.riyo.app.domain.engine.dio.changes

import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventPhase
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RelativeDay
import com.riyo.app.domain.engine.dio.situations.DioPlace
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * DIO PROTOTYPE — CHANGES read-model (stream stca; OWNER-DIO-PROTOTYPE-1015; PROPOSED; AM-6). Named DioChanges… so it is
 * never confused with Fio's ChangeRepository (behaviour experiments).
 *
 * What changed in the user's digital world, from what Riyo already keeps (within retention), newest first:
 *   - an event moving to its next stage (ordered → shipped → out for delivery → delivered), from EventThreads.link;
 *   - a change to plans (gate changed, delayed, schedule changed, cancelled), the stages Home's live layer flags;
 *   - an update that replaced an older one (stored instanceEnd = SUPERSEDED), e.g. a newer one-time code;
 *   - a dated payment's due date or amount updated in place (OD-1: never a new instance; the amount is never shown).
 * Pure and read-only: building or viewing it creates no attention instance, alert, notification, count or learning.
 * It never reports an absence as a change ("nothing happened", "went quiet"); parsed stages are Riyo's reading (D6).
 */

enum class DioChangeType(val tag: String) {
    NEXT_STAGE("Next stage"),
    PLAN_CHANGE("Change to plans"),
    LAST_STAGE("Last stage"),
    REPLACED("Newer update"),
    DUE_DATE("Due date"),
    AMOUNT("Amount"),
}

data class DioChange(
    val key: String,
    val type: DioChangeType,
    /** Riyo's label for the thing that changed ("Package delivery", "Card payment", "One-time code"). */
    val title: String,
    /** What changed, in Riyo's words ("Shipped → Out for delivery", "Due date changed to 14 Oct", "Amount updated"). */
    val line: String,
    val appName: String,
    val place: DioPlace?,
    /** When the change was recorded (the notification that carried it). */
    val at: Long,
    /** The notification that carried it (opens the existing item detail). */
    val notificationId: Long,
    /** The situation it belongs to (detail route key), when there is one. */
    val situationKey: String? = null,
    val eventKind: EventKind? = null,
)

data class DioChangeDay(val label: String, val changes: List<DioChange>)

object DioChanges {
    private const val DAY = 86_400_000L
    private val DATE: DateTimeFormatter get() = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val DAY_HEADER: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())

    /** Every change recorded within the last [days] days (1 = the last 24 hours, Riyo's "Today"), newest first. */
    fun of(
        all: List<RiyoNotification>,
        now: Long,
        zone: ZoneId,
        days: Int,
        inputs: AttentionInputs,
        place: (RiyoNotification) -> DioPlace?,
    ): List<DioChange> {
        val threads = EventThreads.link(all)
        val out = mutableListOf<DioChange>()
        val covered = HashSet<Long>()

        // Event stage moves and changes to plans.
        threads.values.distinctBy { it.key }.filter { it.kind != EventKind.TRANSACTION }.forEach { t ->
            covered += t.items.map { it.id }
            val key = DioSituations.eventKey(t)
            t.items.forEachIndexed { i, n ->
                val stage = t.stages[i]
                val prev = t.stages.getOrNull(i - 1)
                val plan = stage in DioSituations.PLAN_CHANGES
                if (prev == null && !plan) return@forEachIndexed            // the event starting is not a change to something in progress
                if (prev == stage) return@forEachIndexed                     // the same stage again updates in place
                val type = when {
                    plan -> DioChangeType.PLAN_CHANGE
                    stage.terminal && stage.phase == EventPhase.COMPLETED -> DioChangeType.LAST_STAGE
                    else -> DioChangeType.NEXT_STAGE
                }
                val line = if (prev != null) "${prev.label} → ${stage.label}" else stage.label
                out += DioChange("s:${n.id}", type, t.kind.label, line, n.appName, place(n), n.postedAt, n.id, key, t.kind)
            }
        }

        // Dated payments: due date or amount updated in place (OD-1).
        val index = Obligations.Index(all, zone, inputs.billLinks)
        all.filter { Obligations.key(it) != null }.groupBy { index.groupOf(it) ?: -it.id }.values.forEach { group ->
            val members = group.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id })
            covered += members.map { it.id }
            val steps = DioSituations.obligationSteps(members, zone)
            members.forEachIndexed { i, n ->
                if (i == 0) return@forEachIndexed
                val e = n.event ?: return@forEachIndexed
                val label = steps[i].label
                val (type, line) = when (label) {
                    "Due date added" -> DioChangeType.DUE_DATE to "Due date added: ${date(e.dueAt!!, zone)}"
                    "Due date changed" -> DioChangeType.DUE_DATE to "Due date changed to ${date(e.dueAt!!, zone)}"
                    "Amount added", "Amount updated" -> DioChangeType.AMOUNT to label
                    else -> return@forEachIndexed
                }
                out += DioChange("o:${n.id}", type, com.riyo.app.domain.engine.ComingUp.label(e.type), line, n.appName, place(n), n.postedAt, n.id)
            }
        }

        // Replaced by a newer update (stored instanceEnd), for what the two above don't already say.
        all.filter { it.instanceEnd == InstanceEnd.SUPERSEDED && it.id !in covered }.forEach { old ->
            val newer = all.asSequence().filter { it.postedAt > old.postedAt && Instances.sameThread(old, it, threads) }.minByOrNull { it.postedAt }
                ?: return@forEach                                            // no recorded newer update: say nothing rather than guess a time
            out += DioChange("r:${old.id}", DioChangeType.REPLACED, PrivacyPresentationPolicy.kind(old), InstanceEnd.SUPERSEDED.label,
                newer.appName, place(newer), newer.postedAt, newer.id)
        }

        return out.filter { now - it.at in 0..DAY * days }.sortedWith(compareByDescending<DioChange> { it.at }.thenBy { it.key })
    }

    /** Group by the user's local day, newest day first: "Today", "Yesterday", "Mon 12 Oct". */
    fun byDay(changes: List<DioChange>, now: Long, zone: ZoneId): List<DioChangeDay> =
        changes.groupBy { RelativeDay.daysBetween(now, it.at, zone) }.toSortedMap(compareByDescending { it }).map { (d, list) ->
            val label = when (d) {
                0L -> "Today"
                -1L -> "Yesterday"
                else -> Instant.ofEpochMilli(list.first().at).atZone(zone).format(DAY_HEADER)
            }
            DioChangeDay(label, list)
        }

    private fun date(at: Long, zone: ZoneId): String = Instant.ofEpochMilli(at).atZone(zone).format(DATE)

    fun strings(c: DioChange): List<String> = listOfNotNull(c.type.tag, c.title, c.line, c.appName, c.place?.label)
}
