package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject

/*
 * AWARENESS (0.57.2, shade spec section 2.3). THE needs-your-awareness set for the notification shade: exactly Home's
 * needs-you objects (HomeFlow.needsYou, Contract V4 Invariant 1), in Home's order, one item per object. It classifies
 * nothing and orders nothing of its own: it only decides how an object may be NAMED in a collapsed surface (Decision 10:
 * who, kind and elapsed time only; never text, amounts or merchants).
 */
enum class AwarenessKind { PERSON, PEOPLE, EVENT, DUE, THREAD }

data class AwarenessItem(
    /** FlowObject.key. */
    val key: String,
    val kind: AwarenessKind,
    /** Person or app, already masked by PrivacyPresentationPolicy.identity (the app when "Hide names" is on). */
    val identity: String,
    val appName: String,
    /** Riyo's word for what it is ("Bill", "Delivery"): never the notification's own title. */
    val kindWord: String?,
    /** The oldest unseen relevant notification behind this object, or null when unknown. */
    val sinceAt: Long?,
    /** More than 1 for the WAITING object. */
    val people: Int,
    /** The original was secret / its content hidden: never named, not even unlocked. */
    val redacted: Boolean,
    /** Financial or one-time-code items are named by kind and app only. */
    val kindOnly: Boolean = false,
)

object Awareness {
    /**
     * Home's needs-you set. size == HomeFlow.needsYou over the same bands, by construction (asserted in tests).
     * Moments, invitations and routines are never needs-you and are dropped here again as a guard.
     */
    fun of(bands: List<FlowBand>, lead: (FlowObject) -> RiyoNotification?, hide: Boolean, now: Long,
           isSecret: (RiyoNotification) -> Boolean = { false }): List<AwarenessItem> =
        bands.flatMap { it.objects }.filter { it.needsYou && it.kind != FlowKind.INVITE && it.kind != FlowKind.ROUTINE }.map { o ->
            val n = lead(o)
            val app = o.appName ?: n?.appName ?: "Notification"
            val secret = n != null && isSecret(n)
            val sensitive = n?.event?.type?.let { it.isFinancial || it == EventType.OTP } == true
            when (o.kind) {
                FlowKind.WAITING -> {
                    val single = o.people.singleOrNull()
                    AwarenessItem(o.key, if (single != null) AwarenessKind.PERSON else AwarenessKind.PEOPLE,
                        identity = if (hide || single == null) app else single.name.ifBlank { app }, appName = app, kindWord = null,
                        sinceAt = o.people.maxOfOrNull { it.waitedMs }?.let { now - it }, people = o.people.size.coerceAtLeast(1),
                        redacted = secret, kindOnly = sensitive)
                }
                FlowKind.EVENT, FlowKind.DUE -> AwarenessItem(o.key, if (o.kind == FlowKind.DUE) AwarenessKind.DUE else AwarenessKind.EVENT,
                    identity = app, appName = app, kindWord = n?.let(PrivacyPresentationPolicy::kind) ?: o.title,
                    sinceAt = null, people = 1, redacted = secret, kindOnly = true)
                else -> AwarenessItem(o.key, if (n != null && (n.conversation != null || n.sender != null)) AwarenessKind.PERSON else AwarenessKind.THREAD,
                    identity = n?.let { PrivacyPresentationPolicy.identity(it, hide) } ?: app, appName = app, kindWord = n?.let(PrivacyPresentationPolicy::kind),
                    sinceAt = o.thread?.thread?.firstAt ?: n?.postedAt, people = 1, redacted = secret, kindOnly = sensitive)
            }
        }
}
