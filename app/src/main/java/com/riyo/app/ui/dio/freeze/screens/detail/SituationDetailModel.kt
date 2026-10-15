package com.riyo.app.ui.dio.freeze.screens.detail

import com.riyo.app.domain.engine.CommunicationThreads
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.freeze.DioChangeStyle
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import com.riyo.app.ui.dio.freeze.DioTime
import com.riyo.app.ui.dio.freeze.DioTone
import java.time.ZoneId

/*
 * DIO FREEZE, wave 2, DETAIL stream: the pure screen model behind `dio/w/situation/{id}` (PROTOTYPE; owner decisions
 * OWNER-DIO-DESIGN-FREEZE-1015 + OWNER-DIO-FINAL-IMPL-1015). ONE generic, data-driven story for every DioSituationType:
 * nothing here knows an app, a brand or a message. Everything comes from the shared DioSituation (DioWorldModel.kt) and
 * from the stored notification Riyo already treats as its lead (the same one the model's actions are computed on).
 * No Compose here: every rule is unit-tested (SituationDetailModelTest).
 */

/** Where "Open in Riyo" goes: the existing ThreadScreen or the existing item detail (NotificationDetailScreen). */
sealed interface RiyoTarget {
    data class Thread(val threadId: String) : RiyoTarget
    data class Item(val notificationId: Long) : RiyoTarget
}

/** An action Riyo can actually perform from this screen. Each one reuses an existing path; none adds semantics. */
sealed interface DetailAction {
    val label: String
    /** ActiveNotificationCache.open (the item detail's "Open in {app}"): the original tap action, else the app's launcher. */
    data class OpenSource(override val label: String, val notificationKey: String, val packageName: String) : DetailAction
    data class OpenInRiyo(override val label: String, val target: RiyoTarget) : DetailAction
    /** NotificationRepository.markHandled(lead), exactly the item detail's "Handled". */
    data class Handled(override val label: String, val notificationId: Long) : DetailAction
    /** NotificationRepository.markNotImportant(lead), exactly the item detail's "Not important". */
    data class NotImportant(override val label: String, val notificationId: Long) : DetailAction
}

/** An action the model lists that this screen does not wire, and why (reported, never silently dropped). */
data class OmittedAction(val label: String, val reason: String)

/** The CHANGED / PROGRESSED / SETTLED callout (ChangeCard's vocabulary). [at] = when Riyo recorded it (DioWorld.changes). */
data class DetailCallout(val type: DioChangeType, val label: String, val line: String, val at: Long?)

/** One row of "Details". */
data class DetailFact(val label: String, val value: String)

/** The notification an action works on, resolved exactly as DioWorldModel picks the situation's lead. */
data class SituationLead(
    val notification: RiyoNotification?,
    /** The conversation thread (ThreadScreen) when Riyo would open one, else null. */
    val threadId: String? = null,
    /** True when the situation stands on several people at once (Home's "people waiting"): no single lead to act on. */
    val ambiguous: Boolean = false,
) {
    companion object { val NONE = SituationLead(null) }
}

data class SituationDetailScreenModel(
    val id: String,
    val type: DioSituationType,
    val areaId: String,
    val grammar: DioGrammar,
    /** UNKNOWN: the UnknownCard leads the screen; neutral tone throughout. */
    val unknown: Boolean,
    /** Needs me (outside signed rev 2.6): the pill carries the Prototype marker too. */
    val prototypeMarked: Boolean,
    /** The status pill: the grammar in Riyo's words ("Needs me", "Happening", "Settled", "Not sure yet"). */
    val pill: String,
    val pillTone: DioTone,
    val title: String,
    val statusLine: String,
    /** "Next: {stage}" or null. Never a time. */
    val next: String?,
    val stages: List<DioStage>,
    /** ONE line, only when the model has one (never for UNKNOWN: the UnknownCard says it). */
    val interpretation: String?,
    val callout: DetailCallout?,
    /** Provenance (app labels) and, where Riyo knows it, the package (for the icon only). */
    val sources: List<String>,
    val sourcePackages: Map<String, String>,
    val facts: List<DetailFact>,
    val coverage: DioCoverage,
    val actions: List<DetailAction>,
    /** UNKNOWN only: the UnknownCard's "Open source" (the model's source action), else null. */
    val unknownOpenSource: DetailAction.OpenSource?,
    val omitted: List<OmittedAction>,
    val evidenceCount: Int,
    val updatedAt: Long,
    /** The model's situation itself (the UnknownCard component takes it). */
    val situation: DioSituation,
) {
    /** The header, spoken once (the scene is decorative). */
    val headerDescription: String get() = buildString {
        append(title); append(". "); append(statusLine); append(". "); append(pill); append('.')
        next?.let { append(' '); append(it); append('.') }
    }
}

sealed interface SituationDetailState {
    data object Loading : SituationDetailState
    /** The id is not (or no longer) in Riyo's world: ended past retention, removed, or malformed. */
    data class NotFound(val id: String) : SituationDetailState
    data class Ready(val model: SituationDetailScreenModel, val now: Long, val zone: ZoneId, val paused: Boolean) : SituationDetailState
}

object SituationDetailMapper {
    const val NEXT_PREFIX = "Next: "
    const val SOURCE = "Source"
    const val STARTED = "Started"
    const val UPDATED = "Updated"
    const val EVIDENCE = "Evidence"
    const val COVERAGE = "Coverage"
    const val CONFIDENCE = "Confidence"
    const val RECOGNISED = "Recognised"
    const val NOT_SURE = "Riyo isn't sure what this is"
    const val COVERED_LINE = "Observed throughout"
    const val PARTIAL_LINE = "Riyo could observe only part of this time. Some updates may be missing."
    const val NOT_OBSERVED_LINE = "Riyo isn't observing notifications right now. New updates can't appear here."
    const val NOT_FOUND_TITLE = "Riyo no longer has this"
    const val NOT_FOUND_BODY = "It may have ended and passed the time Riyo keeps things, or what it was based on was removed."
    const val USEFUL_ACK = "Thanks. Nothing was saved."
    const val NO_LEAD = "Riyo has no single notification to act on"
    const val DEMO = "a sample notification can't be opened"
    const val NOT_OPEN = "it is no longer open"
    const val UNSUPPORTED = "not something this screen can do"

    /** A time or a duration ("4:20 PM", "in 2 hours", "25 mins"): never allowed in "Next". */
    private val TIMEISH = Regex("""(?i)(\d{1,2}[:.]\d{2})|\b\d+\s*(min|mins|minutes|h|hr|hrs|hours?|days?)\b|\b(am|pm)\b|\bin \d""")

    fun evidence(n: Int): String = "Based on $n notification${if (n == 1) "" else "s"}"

    fun coverageLine(c: DioCoverage): String = when (c) {
        DioCoverage.COVERED -> COVERED_LINE
        DioCoverage.PARTIAL -> PARTIAL_LINE
        DioCoverage.NOT_OBSERVED -> NOT_OBSERVED_LINE
    }

    fun confidence(s: DioSituation): String = if (s.grammar == DioGrammar.UNKNOWN || s.confidence <= 0f) NOT_SURE else RECOGNISED

    /** "Next: {stage}" only for an open, recognised situation with a known next stage; never a time. */
    fun next(s: DioSituation): String? {
        if (s.grammar == DioGrammar.SETTLED || s.grammar == DioGrammar.UNKNOWN) return null
        val stage = s.expectedNext?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (TIMEISH.containsMatchIn(stage)) return null
        return NEXT_PREFIX + stage
    }

    /** One interpretation line when the model has one; UNKNOWN's is carried by the UnknownCard instead. */
    fun interpretation(s: DioSituation): String? =
        if (s.grammar == DioGrammar.UNKNOWN) null else s.interpretation?.trim()?.takeIf { it.isNotEmpty() }

    /** CHANGED / PROGRESSED / SETTLED (NEEDS_YOU is already the pill). The line is the change's own, else the status. */
    fun callout(s: DioSituation, change: DioChange?): DetailCallout? {
        val t = s.changeType ?: return null
        if (t == DioChangeType.NEEDS_YOU) return null
        val c = change?.takeIf { it.situationId == s.id && it.type == t }
        return DetailCallout(t, DioChangeStyle.label(t), c?.line?.takeIf { it.isNotBlank() } ?: s.statusLine, c?.at)
    }

    /** "Hide names" (Decision 10): a conversation is titled by its app, re-applied here so the screen never leaks a name. */
    fun title(s: DioSituation, lead: RiyoNotification?, hideNames: Boolean): String =
        if (hideNames && s.type == DioSituationType.CONVERSATION) lead?.appName ?: s.sources.firstOrNull() ?: s.title else s.title

    fun actions(s: DioSituation, lead: SituationLead): Pair<List<DetailAction>, List<OmittedAction>> {
        val out = ArrayList<DetailAction>()
        val omitted = ArrayList<OmittedAction>()
        val n = lead.notification.takeUnless { lead.ambiguous }
        s.actions.distinct().forEach { a ->
            when {
                a == DioWorldModel.OPEN_IN_RIYO -> {
                    val target = if (lead.ambiguous) null else lead.threadId?.let(RiyoTarget::Thread) ?: n?.let { RiyoTarget.Item(it.id) }
                    if (target != null) out += DetailAction.OpenInRiyo(a, target) else omitted += OmittedAction(a, NO_LEAD)
                }
                a == DioWorldModel.HANDLED || a == DioWorldModel.NOT_IMPORTANT -> when {
                    n == null -> omitted += OmittedAction(a, NO_LEAD)
                    n.state != AttentionState.OPEN -> omitted += OmittedAction(a, NOT_OPEN)
                    a == DioWorldModel.HANDLED -> out += DetailAction.Handled(a, n.id)
                    else -> out += DetailAction.NotImportant(a, n.id)
                }
                a.startsWith("Open in ") -> when {
                    n == null -> omitted += OmittedAction(a, NO_LEAD)
                    n.isDemo -> omitted += OmittedAction(a, DEMO)
                    else -> out += DetailAction.OpenSource(a, n.key, n.packageName)
                }
                else -> omitted += OmittedAction(a, UNSUPPORTED)
            }
        }
        return out to omitted
    }

    fun map(
        s: DioSituation,
        lead: SituationLead,
        change: DioChange?,
        hideNames: Boolean,
        now: Long,
        zone: ZoneId,
    ): SituationDetailScreenModel {
        val unknown = s.grammar == DioGrammar.UNKNOWN
        val (actions, omitted) = actions(s, lead)
        val facts = listOf(
            DetailFact(STARTED, DioTime.point(s.startedAt, now, zone)),
            DetailFact(UPDATED, DioTime.point(s.updatedAt, now, zone)),
            DetailFact(EVIDENCE, evidence(s.evidenceCount)),
            DetailFact(COVERAGE, coverageLine(s.coverage)),
            DetailFact(CONFIDENCE, confidence(s)),
        )
        // The model's packages (parallel to its labels); the lead's own package where the model gave none.
        val packages = s.sources.indices.mapNotNull { i -> s.packageOf(i)?.let { s.sources[i] to it } }.toMap() +
            lead.notification?.let { mapOf(it.appName to it.packageName) }.orEmpty().filterKeys { it in s.sources && s.packageFor(it) == null }
        return SituationDetailScreenModel(
            id = s.id, type = s.type, areaId = s.areaId, grammar = s.grammar, unknown = unknown,
            prototypeMarked = DioGrammarStyle.prototypeMarked(s.grammar),
            pill = DioGrammarStyle.title(s.grammar), pillTone = DioGrammarStyle.tone(s.grammar),
            title = title(s, lead.notification, hideNames), statusLine = s.statusLine, next = next(s),
            stages = s.stages, interpretation = interpretation(s), callout = callout(s, change),
            sources = s.sources, sourcePackages = packages, facts = facts, coverage = s.coverage,
            // UNKNOWN: the UnknownCard carries "Open source"; the row keeps the rest.
            actions = if (unknown) actions.filter { it !is DetailAction.OpenSource } else actions,
            unknownOpenSource = if (unknown) actions.filterIsInstance<DetailAction.OpenSource>().firstOrNull() else null,
            omitted = omitted, evidenceCount = s.evidenceCount, updatedAt = s.updatedAt, situation = s,
        )
    }

    /** The screen state for [id] in [world]. */
    fun state(id: String, world: DioWorld, source: DioSource, paused: Boolean): SituationDetailState {
        val s = world.situations.firstOrNull { it.id == id } ?: return SituationDetailState.NotFound(id)
        val lead = SituationLeadResolver.resolve(id, source, source.now, source.zone)
        // The full in-retention list (newest first): the latest change of the situation's type, with its time.
        val change = world.changes.firstOrNull { it.situationId == id && it.type == s.changeType }
            ?: world.changesSince.firstOrNull { it.situationId == id && it.type == s.changeType }
        return SituationDetailState.Ready(map(s, lead, change, source.prefs.hideNames, source.now, source.zone), source.now, source.zone, paused)
    }

    /** Every string the screen may show (for wording tests). */
    fun strings(m: SituationDetailScreenModel): List<String> =
        listOfNotNull(m.pill, m.title, m.statusLine, m.next, m.interpretation, m.callout?.label, m.callout?.line) +
            m.stages.map { it.label } + m.sources + m.facts.flatMap { listOf(it.label, it.value) } + m.actions.map { it.label }
}

/**
 * The notification a situation stands on, by the same rule DioWorldModel uses to compute its actions:
 * e: the event thread's latest item (DioSituations.event / settledEvent); c: the conversation's latest member (open:
 * DioSituations.conversation, settled: CommunicationThread members); d: the dated lead; h: Home's object lead
 * (DioWorldModel.leadOf), opened in Riyo exactly as HomeScreen opens it. Unknown prefixes resolve to nothing.
 */
object SituationLeadResolver {
    fun resolve(id: String, s: DioSource, now: Long, zone: ZoneId): SituationLead {
        val all = s.all
        return when {
            id.startsWith("e:") -> EventThreads.link(all).values.firstOrNull { DioSituations.eventKey(it) == id }
                ?.let { SituationLead(it.latest) } ?: SituationLead.NONE
            id.startsWith("c:") -> CommunicationThreads.derive(all, now, s.inputs.known).firstOrNull { "c:" + it.id == id }
                ?.let { SituationLead(it.latest, threadId = it.id) } ?: SituationLead.NONE
            id.startsWith("d:") -> id.removePrefix("d:").toLongOrNull()?.let { lid -> all.firstOrNull { it.id == lid } }
                ?.let { SituationLead(it) } ?: SituationLead.NONE
            id.startsWith("h:") -> home(id.removePrefix("h:"), s, now, zone)
            else -> SituationLead.NONE
        }
    }

    private fun home(key: String, s: DioSource, now: Long, zone: ZoneId): SituationLead {
        val o = DioWorldModel.homeBands(s, now, zone).flatMap { it.objects }.firstOrNull { it.key == key } ?: return SituationLead.NONE
        val byId = s.all.associateBy { it.id }
        if (o.kind == FlowKind.WAITING) {
            val p = o.people.singleOrNull() ?: return SituationLead(byId[o.people.firstOrNull()?.leadId], ambiguous = true)
            return SituationLead(byId[p.leadId], threadId = p.threadId.takeIf { p.isConversation })
        }
        val lead = DioWorldModel.leadOf(o)?.let(byId::get)
        // HomeScreen.kt:285-288: a thread with several items or a conversation opens ThreadScreen, else the item.
        val tid = when {
            o.thread != null -> o.thread.thread.id.takeIf { o.thread.thread.count > 1 || o.thread.thread.isConversation }
            else -> o.threadId
        }
        return SituationLead(lead, threadId = tid)
    }
}

/** Layout rules (pure). */
object SituationDetailLayout {
    /** The horizontal track needs about 72 dp per stage at normal font; beyond 1.3x font or below that, go vertical. */
    const val MIN_STAGE_DP = 72f
    const val MAX_FONT_SCALE = 1.3f
    fun verticalLifecycle(widthDp: Float, stages: Int, fontScale: Float): Boolean =
        stages > 0 && (fontScale >= MAX_FONT_SCALE || widthDp / stages < MIN_STAGE_DP * fontScale.coerceAtLeast(1f))
}
