package com.riyo.app.domain.engine

/*
 * PULL MODE DASHBOARD (Contract V4 Decision 1-A, owner 2026-10-05; docs/PULL_MODE_DECISIONS.md PM-2, PM-3).
 *
 * In Pull mode everything Riyo relays that is not an ALERT is presented only here: one silent notification with a row of
 * app icons, each with its count. App icons, app names and counts only: never message text, never a person's name.
 * Pure, so the content is tested without Android.
 */

/** One app on the dashboard: what is waiting in Riyo from it (items already shown by an ALERT are not counted again). */
data class DashboardApp(val pkg: String, val appName: String, val count: Int)

data class DashboardView(
    /** Apps shown with an icon and a count, busiest first. */
    val apps: List<DashboardApp>,
    /** Apps not shown for lack of room, and how many items they hold. */
    val moreApps: Int,
    val moreItems: Int,
    val waiting: Int,
    val needYou: Int,
) {
    val title: String get() = "Riyo"
    val text: String get() = listOfNotNull("$waiting waiting", if (needYou > 0) "$needYou need you" else null).joinToString(" · ")
    /** The lock-screen version: counts only. */
    val publicText: String get() = text
}

object PullDashboard {
    const val MAX_ICONS = 6

    /** Null when nothing waits and nothing needs you: no dashboard is shown. */
    fun of(apps: List<DashboardApp>, needYou: Int, maxIcons: Int = MAX_ICONS): DashboardView? {
        val counted = apps.filter { it.count > 0 }.sortedWith(compareByDescending<DashboardApp> { it.count }.thenBy { it.appName.lowercase() }.thenBy { it.pkg })
        val waiting = counted.sumOf { it.count }
        if (waiting == 0 && needYou <= 0) return null
        val shown = counted.take(maxIcons)
        val rest = counted.drop(maxIcons)
        return DashboardView(shown, rest.size, rest.sumOf { it.count }, waiting, needYou.coerceAtLeast(0))
    }

    /** A count as it fits on an icon. */
    fun badge(count: Int): String = if (count > 99) "99+" else count.toString()
}
