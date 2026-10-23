package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.RiyoNotification

/**
 * A20 (message text stored, not displayed): the one DISPLAY accessor for an event's title.
 *
 * Four event kinds store a 60-character clip of the source notification's own title ([EventExtractor]). That stored value is
 * unchanged (no migration, old rows included); what a screen may SHOW for those kinds is a Riyo-written label, never the clip.
 * Every display path reads the title through [of]; a source scan (A20SourceScanTest) fails on any other reader.
 */
object EventLabel {
    /** The kinds whose stored title is a clip of the source title. */
    private val CLIP_KINDS = setOf(EventType.TRAVEL_CHANGE, EventType.MEETING_CHANGE, EventType.APPOINTMENT, EventType.WORK_REQUEST)

    fun isClipKind(type: EventType): Boolean = type in CLIP_KINDS

    /**
     * What to show as the event's title. [appName] is accepted so a surface that has room can add it ("{label} · {App}");
     * the label itself never contains title words. Other kinds return their stored title (Riyo wording or a derived fact).
     */
    @Suppress("UNUSED_PARAMETER")
    // [PROPOSED WORDING] the four labels below are not yet owner-approved strings (they match existing Riyo wording; approval of
    // the 'remaining matching strings' line is pending, OWNER-WORDING-DECISIONS-APPROVED-1023). Do not ship until approved.
    fun of(e: ExtractedEvent, appName: String? = null): String = when (e.type) {
        EventType.TRAVEL_CHANGE -> "Travel plan changed"
        EventType.MEETING_CHANGE -> "Meeting changed"
        EventType.APPOINTMENT -> "Upcoming event"
        EventType.WORK_REQUEST -> "Work request"
        else -> e.title
    }

    /**
     * The event's counterparty as a screen may show it, or null. Extracted payee, payer and merchant names are derived facts
     * (A20-3, addendum C3) and follow Hide names. A counterparty that is a copy of the notification title, or a "sender" that
     * is not a name ([Senders.isNameFor]), is never shown: a WORK_REQUEST / OTP counterparty can be the raw title.
     */
    fun counterparty(n: RiyoNotification, hide: Boolean = PrivacyPresentationPolicy.hideNames): String? {
        val e = n.event ?: return null
        val who = e.counterparty?.takeIf { it.isNotBlank() } ?: return null
        if (hide) return null
        return when (e.type) {
            // Kinds whose counterparty can be a copy of the title: only the app (travel) or a real sender name is shown.
            EventType.WORK_REQUEST, EventType.OTP, EventType.MEETING_CHANGE, EventType.TRAVEL_CHANGE, EventType.APPOINTMENT ->
                who.takeIf { it == n.appName }
                    ?: who.takeIf { it == n.sender && Senders.isNameFor(n, it) && (it != n.title || n.conversation != null) }
                        ?.let(PrivacyPresentationPolicy::mask)
            else -> who
        }
    }
}
