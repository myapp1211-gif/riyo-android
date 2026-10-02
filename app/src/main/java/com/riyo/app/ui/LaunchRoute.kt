package com.riyo.app.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** A screen to open when Riyo is launched from its own notification (e.g. the bundle opens the Notification Centre). */
object LaunchRoute {
    const val EXTRA = "riyo.open"
    val pending = MutableStateFlow<String?>(null)
    /** Only Riyo's own screens may be opened this way. */
    private val ALLOWED = setOf(Routes.CENTRE)
    /** Riyo's own screens only: the Centre, or one item's detail (a relay fallback when the source can't be opened). */
    fun offer(route: String?) { if (route != null && (route in ALLOWED || Regex("""notification/\d{1,19}""").matches(route))) pending.value = route }
}
