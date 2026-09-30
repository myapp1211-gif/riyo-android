package com.riyo.app.domain.model

/** REMIND: stays in Attention and comes to the top of NOW at the time. SNOOZE: leaves Attention until then. */
enum class ReminderKind { REMIND, SNOOZE;
    companion object { fun fromName(name: String?) = entries.firstOrNull { it.name == name } ?: REMIND }
}

/** An active reminder or snooze on one attention item. A treatment, never a lifecycle state. */
data class Reminder(
    val id: Long,
    val notificationId: Long,
    val threadKey: String?,
    val remindAt: Long,
    val kind: ReminderKind,
) {
    fun isDue(now: Long): Boolean = remindAt <= now
}

/** The user's own label for the accuracy check: where this *should* have gone. */
enum class AttentionLabel(val label: String) {
    NOW("Now"), TODAY("Today"), LATER("Later"), QUIET("Quiet");

    companion object { fun fromName(name: String?): AttentionLabel? = entries.firstOrNull { it.name == name } }
}
