package com.riyo.app.ui.dio.area

import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.engine.EventFreshness
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStatus
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.engine.SpaceStats
import com.riyo.app.domain.engine.SpaceThreads
import com.riyo.app.domain.engine.SpioMap
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.ui.dio.DioMoving
import com.riyo.app.ui.dio.DioSource
import java.time.Instant
import java.time.format.TextStyle
import java.util.Locale

/*
 * DIO PROTOTYPE — AREAS + DETAIL stream (docs/prototype/FILES.md, S-AREA). PURE, READ-ONLY read-models for an area as a
 * place in the user's digital world, its deeper view ("Everything Riyo kept here") and one item in it. Built only from
 * one [DioSource] snapshot with the engines the rev 2.6 Dio tab and area page already use (SpaceStats, SpaceThreads,
 * EventThreads, LiveEvents, ComingUp, SpaceLenses.pulse, SpioMap.peak). No table, no column, no log, no new engine.
 *
 * Privacy: never message text. Titles are Riyo's own labels (event kind, stage, event type, app) or the masked identity
 * the area page already shows (PrivacyPresentationPolicy.identity). Text is revealed only in the existing item detail
 * and ThreadScreen, which this stream links to and never edits.
 *
 * N-21 / AM-9: an area page reached from Dio shows counts only, never "{n} need attention" (SpaceStats.attentionLine is
 * not used here; SpaceThreads.group gets no open ids, so nothing is ordered or labelled by attention).
 */

/** Where a row leads: the existing ThreadScreen, the existing item detail, or this stream's item view. */
enum class DioAreaOpen { THREAD, NOTIFICATION, ITEM }

/** One row in an area: Riyo's label, one line of what it is, the app, when. Never message text. */
data class DioAreaRow(
    val key: String,
    val title: String,
    val body: String,
    val appName: String,
    val packageName: String,
    val at: Long,
    val open: DioAreaOpen,
    /** Thread id (THREAD), notification id as text (NOTIFICATION) or item key (ITEM). */
    val ref: String,
    val eventKind: EventKind? = null,
)

/** A change Riyo recorded to something it follows in this area (an event moving on, an update replaced). */
data class DioAreaChange(
    val key: String,
    val title: String,
    /** "In transit → Out for delivery", or the stored instance end ("Replaced by a newer update"). */
    val what: String,
    val appName: String,
    val at: Long,
    val open: DioAreaOpen,
    val ref: String,
    val eventKind: EventKind? = null,
)

/** An app that feeds this area, as Riyo already shows apps (name, icon, how many it kept). */
data class DioAreaApp(val packageName: String, val appName: String, val kept: Int, val latestAt: Long)

data class DioAreaPage(
    val loaded: Boolean = false,
    /** False for an area Riyo no longer has (a deleted or disabled custom area). */
    val exists: Boolean = true,
    val id: String = "",
    val label: String = "",
    val description: String? = null,
    val category: Category? = null,
    val custom: CustomSpace? = null,
    val period: SpioPeriod = SpioPeriod.TODAY,
    /** Notifications Riyo kept in this area in the period (Today = the last 24 hours, Home's window). */
    val kept: Int = 0,
    /** The same over the last 7 days (the Today vs 7 Days contrast). */
    val keptWeek: Int = 0,
    /** Kept but held out of attention (W-06). */
    val heldQuietly: Int = 0,
    /** SpaceStats, the area page's own counts ("4 conversations", "2 meetings"); zeros dropped. */
    val stats: List<String> = emptyList(),
    /** Today: 24 hourly counts of the calendar day. 7 days: 7 daily counts, oldest first. */
    val rhythm: List<Int> = emptyList(),
    /** Today only: a two-hour window that clearly leads (SpioMap.peak), as text ("9–11 AM"). */
    val peak: String? = null,
    /** 7 days: short day names for [rhythm] (the last is today). */
    val days: List<String> = emptyList(),
    /** Today: the current hour (for the "now" mark). */
    val hourNow: Int = 0,
    val live: List<DioMoving> = emptyList(),
    val comingUp: List<DioMoving> = emptyList(),
    val conversations: List<DioAreaRow> = emptyList(),
    val changes: List<DioAreaChange> = emptyList(),
    val apps: List<DioAreaApp> = emptyList(),
    val paused: Boolean = false,
    val now: Long = 0,
)

/** The deeper view: everything Riyo kept in the area in the period, as conversations, events and apps. */
data class DioAreaKept(
    val loaded: Boolean = false,
    val exists: Boolean = true,
    val label: String = "",
    val period: SpioPeriod = SpioPeriod.TODAY,
    val kept: Int = 0,
    val conversations: List<DioAreaRow> = emptyList(),
    val events: List<DioAreaRow> = emptyList(),
    val fromApps: List<DioAreaRow> = emptyList(),
    val paused: Boolean = false,
    val now: Long = 0,
)

/** One step of an event's usual path, for the item view. Never colour alone: the state is also in words. */
data class DioPathStep(val label: String, val state: State) { enum class State { DONE, NOW, AHEAD } }

/** One stored notification inside an item: Riyo's label for it and when. Opens the existing item detail. */
data class DioAreaEntry(val id: Long, val label: String, val appName: String, val at: Long)

data class DioAreaItem(
    val loaded: Boolean = false,
    /** False when Riyo no longer keeps it (retention) or the key is unknown. */
    val found: Boolean = false,
    val kind: Kind = Kind.APP,
    val areaLabel: String = "",
    val title: String = "",
    /** "Package delivery from Amazon, in Shopping". */
    val subtitle: String = "",
    val appName: String = "",
    val packageName: String = "",
    /** Event: where it stands now in words (EventFreshness; "No recent update" for STALE, WR W-75). */
    val status: String? = null,
    /** Event: the usual path for its kind, when it is live and has one. */
    val path: List<DioPathStep> = emptyList(),
    /** Oldest first for an event (its story), newest first for an app. */
    val entries: List<DioAreaEntry> = emptyList(),
    val eventKind: EventKind? = null,
    val now: Long = 0,
) { enum class Kind { EVENT, APP } }

object DioAreaModel {
    /** "Your area. Riyo files things here…": the shipped description of a custom area (SpioScreen SpaceDetailScreen). */
    const val CUSTOM_DESCRIPTION = "Your area. Riyo files things here only when you move them here or add a rule."
    private const val MAX_CONVERSATIONS = 4
    private const val MAX_CHANGES = 6
    private val ENDS = setOf(InstanceEnd.SUPERSEDED, InstanceEnd.EVENT_SETTLED)

    private fun inWindow(s: DioSource, at: Long, p: SpioPeriod) = s.now - at in 0..DAY * p.days

    /** Pure: the area page from one snapshot. */
    fun of(s: DioSource, id: String, period: SpioPeriod): DioAreaPage {
        val category = SpaceIds.defaultOf(id)
        val custom = s.catalog.custom(id)
        val exists = s.catalog.isActive(id)
        val label = s.areaLabel(id)
        val mine = s.all.filter { s.spaceOf(it) == id }
        val inPeriod = mine.filter { inWindow(s, it.postedAt, period) }
        val week = mine.filter { inWindow(s, it.postedAt, SpioPeriod.WEEK) }
        val threads = EventThreads.link(s.all)
        val leadArea = { leadId: Long -> s.all.firstOrNull { it.id == leadId }?.let { s.spaceOf(it) } }

        val today = Instant.ofEpochMilli(s.now).atZone(s.zone).toLocalDate()
        val rhythm = when (period) {
            SpioPeriod.TODAY -> IntArray(24).also { h ->
                inPeriod.forEach { n -> val t = Instant.ofEpochMilli(n.postedAt).atZone(s.zone); if (t.toLocalDate() == today) h[t.hour]++ }
            }.toList()
            SpioPeriod.WEEK -> SpaceLenses.pulse(week, s.now, s.zone)
        }
        val days = (6 downTo 0).map { d -> if (d == 0) "Today" else today.minusDays(d.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }

        val live = LiveEvents.of(s.all, s.now, max = 50).filter { leadArea(it.leadId) == id }.map { e ->
            DioMoving("live:${e.key}", e.title, e.stage.label, e.appName, id, label, e.leadId, e.updatedAt, DioMoving.Kind.LIVE, e.kind)
        }
        val coming = s.inputs.comingUp(s.all, s.now, s.zone, max = 50).filter { leadArea(it.leadId) == id }.map { u ->
            DioMoving("up:${u.key}", u.label, u.whenLine, u.appName, id, label, u.leadId, u.dueAt, DioMoving.Kind.COMING_UP)
        }

        val groups = SpaceThreads.group(inPeriod, emptySet(), threads)
        val conversations = groups.filter { it.key.startsWith("chat:") }.sortedByDescending { it.latestAt }.take(MAX_CONVERSATIONS).map { t ->
            DioAreaRow(t.key, t.title, t.description, t.appName, t.packageName, t.latestAt, DioAreaOpen.THREAD, t.key.removePrefix("chat:"))
        }

        return DioAreaPage(
            loaded = true, exists = exists, id = id, label = label,
            description = category?.description ?: custom?.let { CUSTOM_DESCRIPTION },
            category = category, custom = custom, period = period,
            kept = inPeriod.size, keptWeek = week.size,
            heldQuietly = inPeriod.count { !it.needsAttention && it.level.isFiltered },
            stats = SpaceStats.of(category, inPeriod, threads, max = 3).map { it.text },
            rhythm = rhythm,
            peak = if (period == SpioPeriod.TODAY) SpioMap.peak(rhythm)?.let { (a, b) -> SrioText.window(a, b) } else null,
            days = days,
            hourNow = Instant.ofEpochMilli(s.now).atZone(s.zone).hour,
            live = live, comingUp = coming,
            conversations = conversations,
            changes = changes(s, id, period, threads, mine).take(MAX_CHANGES),
            apps = inPeriod.groupBy { it.packageName }.map { (pkg, list) ->
                DioAreaApp(pkg, list.maxBy { it.postedAt }.appName, list.size, list.maxOf { it.postedAt })
            }.sortedWith(compareByDescending<DioAreaApp> { it.kept }.thenByDescending { it.latestAt }),
            paused = s.paused, now = s.now,
        )
    }

    /**
     * Changes Riyo recorded in this area in the period, newest first: an event's stage moving on (from its stored
     * notifications, in order) and an attention instance that ended by itself (stored `instanceEnd` SUPERSEDED /
     * EVENT_SETTLED) when it is not already told by its event. Never an absence as a change.
     */
    fun changes(s: DioSource, id: String, period: SpioPeriod, threads: Map<Long, EventThread>, mine: List<RiyoNotification>): List<DioAreaChange> {
        val events = threads.values.distinctBy { it.key }
            .filter { it.kind != EventKind.TRANSACTION && s.spaceOf(it.latest) == id }
        val moves = events.flatMap { t ->
            (1 until t.items.size).filter { i -> t.stages[i] != t.stages[i - 1] && inWindow(s, t.items[i].postedAt, period) }.map { i ->
                val n = t.items[i]
                DioAreaChange("stage:${t.key}:${n.id}", t.kind.label, "${t.stages[i - 1].label} → ${t.stages[i].label}", n.appName, n.postedAt,
                    DioAreaOpen.ITEM, itemKeyOf(t), t.kind)
            }
        }
        val told = events.filter { it.updates > 1 }.flatMap { t -> t.items.map { it.id } }.toSet()
        val ends = mine.filter { it.instanceEnd in ENDS && it.id !in told }.mapNotNull { n ->
            val at = n.stateChangedAt ?: n.postedAt
            if (!inWindow(s, at, period)) return@mapNotNull null
            DioAreaChange("end:${n.id}", n.event?.type?.label ?: n.appName, n.instanceEnd!!.label, n.appName, at,
                DioAreaOpen.NOTIFICATION, n.id.toString())
        }
        return (moves + ends).sortedByDescending { it.at }
    }

    fun itemKeyOf(t: EventThread): String = "event:${t.key}"
    fun appKey(packageName: String): String = "app:$packageName"

    /** Pure: the deeper view. Same grouping as the area page's threads (SpaceThreads), without attention ordering. */
    fun kept(s: DioSource, id: String, period: SpioPeriod): DioAreaKept {
        val inPeriod = s.all.filter { s.spaceOf(it) == id && inWindow(s, it.postedAt, period) }
        val threads = EventThreads.link(s.all)
        val groups = SpaceThreads.group(inPeriod, emptySet(), threads).sortedByDescending { it.latestAt }
        fun row(key: String, t: com.riyo.app.domain.engine.SpaceThread, open: DioAreaOpen, ref: String, kind: EventKind? = null) =
            DioAreaRow(key, t.title, t.description, t.appName, t.packageName, t.latestAt, open, ref, kind)
        return DioAreaKept(
            loaded = true, exists = s.catalog.isActive(id), label = s.areaLabel(id), period = period, kept = inPeriod.size,
            conversations = groups.filter { it.key.startsWith("chat:") }.map { row(it.key, it, DioAreaOpen.THREAD, it.key.removePrefix("chat:")) },
            events = groups.filter { it.key.startsWith("event:") }.map { t ->
                row(t.key, t, DioAreaOpen.ITEM, t.key, threads[t.items.first().id]?.kind)
            },
            fromApps = groups.filter { it.key.startsWith("app:") }.map { row(it.key, it, DioAreaOpen.ITEM, appKey(it.packageName)) },
            paused = s.paused, now = s.now,
        )
    }

    /** Riyo's label for one stored notification inside an item: its event and stage, its event type, or a masked identity. */
    fun entryLabel(n: RiyoNotification, threads: Map<Long, EventThread>): String {
        val t = threads[n.id]
        if (t != null) {
            val i = t.items.indexOfFirst { it.id == n.id }
            return "${t.kind.label} · ${(t.stages.getOrNull(i) ?: t.stage).label}"
        }
        n.event?.type?.let { return it.label }
        if (n.conversation != null) return "Message · ${PrivacyPresentationPolicy.identity(n)}"
        return "Notification"
    }

    /** Where an event stands now, in words. STALE is "No recent update" (WR W-75 candidate), never "went quiet". */
    fun statusWords(st: EventStatus): String = if (st == EventStatus.STALE) "No recent update" else st.label

    /** Pure: one item in the area (an event, or one app's notifications kept in it). */
    fun item(s: DioSource, areaId: String, key: String): DioAreaItem {
        val areaLabel = s.areaLabel(areaId)
        val threads = EventThreads.link(s.all)
        when {
            key.startsWith("event:") -> {
                val t = threads.values.firstOrNull { itemKeyOf(it) == key }
                    ?: return DioAreaItem(loaded = true, found = false, kind = DioAreaItem.Kind.EVENT, areaLabel = areaLabel, now = s.now)
                val live = LiveEvents.of(s.all, s.now, max = 100).firstOrNull { it.key == t.key }
                val path = live?.takeIf { it.stepIndex != null && it.steps.isNotEmpty() }?.let { e ->
                    e.steps.mapIndexed { i, l ->
                        DioPathStep(l, when { i < e.stepIndex!! -> DioPathStep.State.DONE; i == e.stepIndex -> DioPathStep.State.NOW; else -> DioPathStep.State.AHEAD })
                    }
                }.orEmpty()
                return DioAreaItem(
                    loaded = true, found = true, kind = DioAreaItem.Kind.EVENT, areaLabel = areaLabel,
                    title = t.kind.label, subtitle = "${t.kind.label} from ${t.latest.appName}, in $areaLabel",
                    appName = t.latest.appName, packageName = t.latest.packageName,
                    status = "${statusWords(EventFreshness.status(t, s.now))} · last stage Riyo saw: ${t.stage.label}",
                    path = path,
                    entries = t.items.mapIndexed { i, n -> DioAreaEntry(n.id, t.stages[i].label, n.appName, n.postedAt) },
                    eventKind = t.kind, now = s.now,
                )
            }
            key.startsWith("app:") -> {
                val pkg = key.removePrefix("app:")
                val list = s.all.filter { it.packageName == pkg && s.spaceOf(it) == areaId }.sortedByDescending { it.postedAt }
                if (list.isEmpty()) return DioAreaItem(loaded = true, found = false, kind = DioAreaItem.Kind.APP, areaLabel = areaLabel, now = s.now)
                val app = list.first().appName
                return DioAreaItem(
                    loaded = true, found = true, kind = DioAreaItem.Kind.APP, areaLabel = areaLabel,
                    title = app, subtitle = DioAreaWords.appKept(list.size, app, areaLabel),
                    appName = app, packageName = pkg,
                    entries = list.map { n -> DioAreaEntry(n.id, entryLabel(n, threads), n.appName, n.postedAt) },
                    now = s.now,
                )
            }
            else -> return DioAreaItem(loaded = true, found = false, areaLabel = areaLabel, now = s.now)
        }
    }
}

/**
 * The area's words. PROTOTYPE copy (every string is new copy for M-b unless marked as shipped or a WR candidate):
 * Riyo's own record only ("Riyo kept…", "appears here"); never "quiet" for nothing kept, never "busy", "activity",
 * "needs you", "waiting on you", "arrived", scores or judgements. "Held quietly"/"kept quietly" describes Riyo's action
 * (WR W-05 / W-06) and is the only "quiet" family allowed.
 */
object DioAreaWords {
    fun span(p: SpioPeriod): String = if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"
    private fun notes(n: Int) = if (n == 1) "1 notification" else "$n notifications"

    /** The area's state in one sentence. Absence is said only with what Riyo can see (Decision 9). */
    fun state(label: String, kept: Int, p: SpioPeriod, observing: Boolean): String = when {
        kept > 0 -> "Riyo kept ${notes(kept)} in $label ${span(p)}."
        observing -> "Riyo kept no notifications in $label ${span(p)}."
        else -> "Riyo kept no notifications in $label ${span(p)}. It can't fully see your notifications right now, so this may be incomplete."
    }

    /** SpaceStats' own counts, joined ("4 conversations · 2 meetings"). */
    fun stats(stats: List<String>): String? = stats.joinToString(" · ").ifBlank { null }

    /** WR W-06 (KEEP) when something was held; WR W-05 candidate otherwise; nothing when nothing was kept. */
    fun held(held: Int, kept: Int, p: SpioPeriod): String? = when {
        kept == 0 -> null
        held > 0 -> "$held kept quietly ${span(p)}. Riyo kept them out of your attention."
        else -> "Riyo held nothing quietly ${span(p)}."
    }

    fun inProgress(live: Int, comingUp: Int): String? {
        if (live == 0 && comingUp == 0) return null
        val parts = listOfNotNull(
            if (live > 0) (if (live == 1) "1 live update" else "$live live updates") else null,
            if (comingUp > 0) "$comingUp coming up" else null,
        )
        return "In progress here: ${parts.joinToString(" · ")}."
    }

    /** Today vs 7 Days: the week, said under Today. */
    fun week(keptWeek: Int, p: SpioPeriod): String? =
        if (p == SpioPeriod.TODAY) "Over the last 7 days Riyo kept ${notes(keptWeek)} here." else null

    /** The rhythm in words (the strip's text equivalent). "Most active around …" is WR W-21 (KEEP). */
    fun rhythm(values: List<Int>, p: SpioPeriod, peak: String?, days: List<String>): String? {
        if (values.sum() == 0) return null
        return when (p) {
            SpioPeriod.TODAY -> peak?.let { "Most active around $it." }
                ?: values.count { it > 0 }.let { k -> "Riyo kept notifications here in $k ${if (k == 1) "hour" else "hours"} of today." }
            SpioPeriod.WEEK -> {
                val max = values.max()
                val top = values.indices.filter { values[it] == max }
                if (top.size == 1) "Riyo kept the most here ${days.getOrNull(top[0])?.let { if (it == "Today") "today" else "on $it" } ?: ""}."
                else values.count { it > 0 }.let { k -> "Riyo kept notifications here on $k of the last 7 days." }
            }
        }
    }

    /** The strip read aloud: every bucket with its count. */
    fun rhythmSpoken(values: List<Int>, p: SpioPeriod, days: List<String>): String = when (p) {
        SpioPeriod.TODAY -> "Today by hour: " + values.withIndex().filter { it.value > 0 }
            .joinToString(", ") { "${SrioText.window(it.index, it.index + 1)}: ${it.value}" }.ifBlank { "no notifications kept" } + "."
        SpioPeriod.WEEK -> "Last 7 days: " + values.withIndex().joinToString(", ") { "${days.getOrNull(it.index).orEmpty()} ${it.value}" } + "."
    }

    fun appKept(n: Int, app: String, area: String): String = "${notes(n)} from $app that Riyo keeps in $area."
    fun appRow(n: Int, p: SpioPeriod): String = "${notes(n)} kept ${span(p)}"
}
