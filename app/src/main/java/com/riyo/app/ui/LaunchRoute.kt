package com.riyo.app.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** A screen to open when Riyo is launched from its own notification (e.g. the bundle opens the Notification Centre). */
object LaunchRoute {
    const val EXTRA = "riyo.open"
    val pending = MutableStateFlow<String?>(null)
    /** Only Riyo's own screens may be opened this way. */
    private val ALLOWED = setOf(Routes.CENTRE)
    fun offer(route: String?) { if (route in ALLOWED) pending.value = route }
}
