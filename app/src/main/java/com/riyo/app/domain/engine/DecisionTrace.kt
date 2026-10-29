package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import java.time.ZoneId

/** One layer of the decision, in the order the pipeline applies them. */
enum class TraceLayer(val label: String) {
    APP("App"),
    PERSON("Person"),
    CONVERSATION("Conversation"),
    RULE("Your rules"),
    LEARNING("Learning"),
    MEANING("Message"),
    EVENT("Event"),
    SAFETY("Safety"),
    LEVEL("Level"),
    LIFECYCLE("Your decision"),
    MODE("Mode"),
    RESULT("Result"),
}

data class TraceStep(val layer: TraceLayer, val text: String)

/** A rule that matched this item, and whether it was the one applied. */
data class RuleCandidate(val rule: Rule, val won: Boolean, val note: String)

/**
 * "Why was (or wasn't) this shown?", for developers and diagnostics: the ordered chain from app to
 * result, and every rule that matched with the one that won.
 *
 * Not a second engine: it replays the existing pieces (rule matching and specificity from [Rule],
 * the reason codes the priority engine stored, [EventThreads], [ModePolicy], [AttentionPlanner]).
 * Text is generated from structure; message content never appears in it.
 */
data class DecisionTrace(val steps: List<TraceStep>, val candidates: List<RuleCandidate>, val result: String)

object DecisionTracer {

    private fun treatment(a: RuleAction): String = when (a) {
        RuleAction.PRIORITIZE -> "Priority"
        RuleAction.NORMAL -> "Normal"
        RuleAction.QUIET -> "Quiet"
        RuleAction.MUTE -> "Ignore"
        else -> a.name.lowercase()
    }

    /** Hide names (Decision 10): a person's or group's name is never printed; the approved masked form stands in (DV-20). */
    private fun hidden() = PrivacyPresentationPolicy.hideNames
    private fun personOr(name: String?): String? = if (hidden() && name != null) RuleText.SOMEONE else name

    private fun scopeLabel(r: Rule): String = when (r.scope) {
        RuleScope.CONVERSATION -> if (hidden()) RuleText.SOMEONE else "conversation ${r.sender}"
        RuleScope.SENDER -> if (hidden()) RuleText.SOMEONE else "person ${r.sender}"
        RuleScope.APP -> "app"
        RuleScope.APP_CATEGORY -> "this app in ${r.spaceKey}"
        RuleScope.CATEGORY -> "Area ${r.spaceKey}"
    }

    /**
     * @param items everything Riyo has (for event threads and the NOW flood guard); must contain [n].
     * @param inputs what Home plans with (reminders and snoozes, "Same bill?" answers, KNOWN), so the trace explains the
     *   placement Home actually shows. Required: [AttentionInputs.NONE] says explicitly that none are known.
     */
    fun trace(
        n: RiyoNotification,
        items: List<RiyoNotification>,
        rules: List<Rule>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        mode: ModeContext = ModeContext.NORMAL,
        inputs: AttentionInputs,
    ): DecisionTrace {
        val steps = mutableListOf<TraceStep>()
        val codes = n.reasonCodes
        val conv = n.conversation
        fun step(layer: TraceLayer, text: String) { steps += TraceStep(layer, text) }

        // ---- Rules, exactly as the engine matches them (most specific wins, then the newest).
        val matching = rules.filter { it.action.affectsPriority && it.matches(n.packageName, n.sender, n.category, n.spaceId, conv?.name) }
        val winner = matching.maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
        val candidates = matching.sortedByDescending { it.specificity }.map { r ->
            RuleCandidate(r, r == winner, if (r == winner) "Applied" else "Overridden by the more specific ${winner?.let(::scopeLabel)} rule")
        }

        val appRule = matching.firstOrNull { it.scope == RuleScope.APP }
        step(TraceLayer.APP, "${n.appName}: " + (appRule?.let { "default ${treatment(it.action)}" } ?: "no app setting (Riyo decides)"))
        if (n.sender != null && conv?.isGroup != true) {
            val r = matching.firstOrNull { it.scope == RuleScope.SENDER }
            step(TraceLayer.PERSON, "${personOr(n.sender)}: " + (r?.let { treatment(it.action) } ?: "no rule for this person"))
        }
        if (conv?.isGroup == true) {
            val kind = if (conv.isWork) "work group" else "group"
            val r = matching.firstOrNull { it.scope == RuleScope.CONVERSATION }
            step(TraceLayer.CONVERSATION, "${personOr(conv.name)} ($kind): " + (r?.let { treatment(it.action) } ?: "no rule for this conversation"))
            n.sender?.let { s -> matching.firstOrNull { it.scope == RuleScope.SENDER }?.let { step(TraceLayer.PERSON, "${personOr(s)}: ${treatment(it.action)}") } }
        }
        if (winner != null) {
            val effect = when {
                Reason.RULE_MUTE in codes -> "kept out of Attention"
                Reason.RULE_QUIET in codes -> "kept low (nothing here needed more)"
                Reason.THROUGH_QUIET in codes -> "Quiet, but a real event came through"
                Reason.RULE_PRIORITIZE in codes && (Reason.SMALL_TALK in codes || Reason.ROUTINE_INFO in codes) -> "prioritized, but nothing to act on: Useful"
                Reason.RULE_PRIORITIZE in codes -> "lifted to at least Important"
                winner.action == RuleAction.PRIORITIZE -> "not lifted (promotion)"
                else -> "Riyo's own reading stands"
            }
            val lost = candidates.count { !it.won }
            step(TraceLayer.RULE, "${scopeLabel(winner).replaceFirstChar { it.uppercase() }} = ${treatment(winner.action)} won: $effect" +
                if (lost > 0) " ($lost broader rule${if (lost == 1) "" else "s"} overridden)" else "")
        } else {
            step(TraceLayer.RULE, "No rule applies")
        }

        when {
            // Invariant 8 #2: learned, so labelled inferred; the screen shows the counts under it.
            Reason.LEARNED_UP in codes -> step(TraceLayer.LEARNING, "You usually act on these (inferred, raised)")
            Reason.LEARNED_DOWN in codes -> step(TraceLayer.LEARNING, "You often mark these not important (inferred, lowered)")
        }

        val meaning = buildList {
            if (Reason.WORK_CONVERSATION in codes) add("work conversation")
            if (Reason.DIRECT_MESSAGE in codes) add("direct message")
            if (Reason.GROUP_CHAT in codes) add("group chatter")
            if (Reason.PLANS_CHANGED in codes) add("plan changed")
            if (Reason.WORK_REQUEST in codes) add("someone needs something")
            if (Reason.TIME_SENSITIVE in codes || Reason.DUE_SOON in codes) add("time-sensitive")
            if (Reason.OVERDUE in codes) add("overdue")
            if (Reason.URGENT_WORDING in codes) add("urgent wording")
            if (Reason.MONEY_OUT in codes) add("money left your account")
            if (Reason.BILL_DUE in codes) add("bill due")
            if (Reason.RIDE_ARRIVING in codes) add("driver arriving")
            if (Reason.RIDE_ASSIGNED in codes) add("driver assigned")
            if (Reason.SMALL_TALK in codes) add("small talk")
            if (Reason.ROUTINE_INFO in codes) add("routine notice")
            if (Reason.PROMOTIONAL in codes) add("promotion")
            if (Reason.SOCIAL_ACTIVITY in codes) add("social activity")
            if (Reason.REPEATED_TEMPLATE in codes) add("repeating pattern you haven't acted on in 2 weeks")
            if (Reason.WORK_HOURS in codes) add("during work hours")
            if (Reason.OFF_HOURS in codes) add("outside work hours")
            if (Reason.OTP_CAP in codes) add("one-time code")
        }
        step(TraceLayer.MEANING, if (meaning.isEmpty()) "Nothing that changes attention" else meaning.joinToString(", ").replaceFirstChar { it.uppercase() })

        val threads = EventThreads.link(items)
        val thread = threads[n.id]
        when {
            thread != null && EventThreads.isSuperseded(n, threads) ->
                step(TraceLayer.EVENT, "${thread.kind.label}: replaced by a newer update (${thread.stage.label})")
            thread != null && EventThreads.isSettled(n, threads) ->
                step(TraceLayer.EVENT, "${thread.kind.label}: finished (${thread.stage.label})")
            thread != null && thread.updates > 1 -> step(TraceLayer.EVENT, "${thread.kind.label}: latest of ${thread.updates} updates (${thread.stage.label})")
            n.event != null -> step(TraceLayer.EVENT, n.event.type.label)
            else -> step(TraceLayer.EVENT, "No event")
        }

        when {
            Reason.SAFETY_FLOOR in codes -> step(TraceLayer.SAFETY, "Protected: may affect your money or account, kept visible")
            AttentionPlanner.isSafetyCritical(n) && winner?.let { it.action == RuleAction.MUTE && it.scope == RuleScope.SENDER } == true ->
                step(TraceLayer.SAFETY, "Safety signal, but you muted this exact sender")
            AttentionPlanner.isSafetyCritical(n) -> step(TraceLayer.SAFETY, "Safety signal: always protected")
        }

        step(TraceLayer.LEVEL, n.level.label + if (n.isPinned) " · kept in Attention by you" else "")

        val state = AttentionLifecycle.effectiveState(n, now)
        if (state != AttentionState.OPEN) step(TraceLayer.LIFECYCLE, state.label)

        val modeDecision = ModePolicy.decide(n, mode, now)
        if (mode.mode != com.riyo.app.domain.model.AttentionMode.NORMAL) {
            step(TraceLayer.MODE, "${mode.mode.label}: ${modeDecision.treatment.name.lowercase()} (${modeDecision.why.name.lowercase().replace('_', ' ')})")
        }

        val plan = inputs.plan(items, now, zone, mode)
        val bucket = plan.buckets.entries.firstOrNull { n in it.value }?.key
        val result = when {
            bucket != null -> bucket.label.uppercase() + if (bucket == AttentionBucket.TODAY && n in plan[AttentionBucket.TODAY].take(plan.movedToToday)) " (moved from NOW to keep NOW short)" else ""
            state != AttentionState.OPEN -> "Not in Attention: ${state.label.lowercase()}"
            thread != null && EventThreads.isSuperseded(n, threads) -> "Not in Attention: a newer update speaks for this event"
            thread != null && EventThreads.isSettled(n, threads) -> "Not in Attention: the ${thread.kind.label.lowercase()} has finished"
            n in plan.heldBack -> "Held back by ${mode.mode.label}"
            n.level.isFiltered -> "Quiet (${n.level.label})"
            n.level == PriorityLevel.NORMAL -> "Useful, not in Attention"
            else -> "Not in Attention"
        }
        step(TraceLayer.RESULT, result)
        return DecisionTrace(steps, candidates, result)
    }
}
