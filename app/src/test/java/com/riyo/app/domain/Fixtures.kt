package com.riyo.app.domain

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SuggestedAction
import java.time.ZoneId
import java.time.ZonedDateTime

/** Synthetic notifications for Phase 2 tests. Never real content, never real OTPs. */
object Fixtures {
    val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    /** Wed 30 Sep 2026, 10:00 IST. */
    val now: Long = ZonedDateTime.of(2026, 9, 30, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
    const val MIN = 60_000L
    const val HOUR = 60 * MIN
    const val DAY = 24 * HOUR

    private var nextId = 1L

    fun note(
        level: PriorityLevel = PriorityLevel.IMPORTANT,
        space: Category = Category.FINANCE,
        minutesAgo: Long = 10,
        title: String = "Title",
        text: String = "Text",
        app: String = "App",
        pkg: String = "com.example.app",
        sender: String? = null,
        event: ExtractedEvent? = null,
        state: AttentionState = AttentionState.OPEN,
        pinned: Boolean = false,
        feedback: Int = 0,
        reasons: List<String> = emptyList(),
        score: Int = when (level) {
            PriorityLevel.CRITICAL -> 85; PriorityLevel.IMPORTANT -> 65; PriorityLevel.NORMAL -> 45
            PriorityLevel.LOW -> 25; PriorityLevel.NOISE -> 5
        },
    ): RiyoNotification {
        val id = nextId++
        return RiyoNotification(
            id = id, key = "k$id", packageName = pkg, appName = app, title = title, text = text, sender = sender,
            postedAt = now - minutesAgo * MIN, category = space, score = score, level = level, reasons = reasons,
            isRead = false, isPinned = pinned, feedback = feedback, isDemo = false, event = event, state = state,
        )
    }

    fun event(type: EventType, title: String = type.label, amount: Double? = null, dueAt: Long? = null,
              counterparty: String? = null, action: SuggestedAction = SuggestedAction.NONE) =
        ExtractedEvent(type, title, amount, dueAt, counterparty, action)
}
