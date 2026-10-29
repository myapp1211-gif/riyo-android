package com.riyo.app.ui.dio.freeze.screens.apps

import com.riyo.app.domain.engine.IngestPolicy
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.busy.DioBusyApp
import com.riyo.app.domain.engine.dio.busy.DioBusyApps
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.freeze.DioAppProvenance
import com.riyo.app.ui.dio.freeze.DioGrammarStyle
import com.riyo.app.ui.screens.SettingsSection

/*
 * DIO FREEZE wave 2, APPS stream (OWNER-DIO-DESIGN-FREEZE-1015 / OWNER-DIO-FINAL-IMPL-1015; PROTOTYPE, never merged to
 * main). PURE read-models for three screens: dio/w/apps (apps as PROVENANCE), dio/w/apps/{pkg} (one app's situations) and
 * dio/w/settings (links to EXISTING screens only). No storage, no new settings, no engine: everything comes from the
 * shared DioWorld (DioWorldModel.of) and the existing Busiest-apps read-model (DioBusyApps.of).
 *
 * Apps are provenance, never the meaning of Dio: the primary list is ordered by the SITUATIONS an app backs (Needs me,
 * then Happening, then all), never by how many notifications it sent. Notification volume (DioBusyApps) is a secondary,
 * supporting section only.
 *
 * Attribution: DioSituation.sources carries the app labels its evidence came from (RiyoNotification.appName; the
 * components also accept package names). A situation belongs to an app when one of its sources equals the app's package
 * or its label. Counting therefore equals DioAppProvenance.of(world.situations) for that label (tested). Two packages
 * sharing one display name both carry the situation (a rare collision; documented, never merged silently).
 */

/** One app in context: its package, its label and the situations Riyo built from its notifications. */
data class DioAppInContext(
    val pkg: String,
    val label: String,
    /** The component's provenance item (source = package, so AppProvenanceRow resolves the icon). */
    val item: DioAppProvenance.Item,
    val happening: Int,
    val settled: Int,
    val unknown: Int,
    /** This app's situations, newest first. */
    val situations: List<DioSituation>,
    /** Areas this app's stored notifications are filed under, most notifications first (for the per-app item view). */
    val areaIds: List<String>,
    /** Notifications Riyo keeps from this app (within retention). */
    val kept: Int,
) {
    val needsMe: Int get() = item.needsMe
    /** Active = something needs the user or is happening now. UNKNOWN and SETTLED are not "active". */
    val active: Boolean get() = needsMe + happening > 0
}

enum class DioAppsFilter { ALL, ACTIVE, QUIET }

/**
 * The one state a row of the Apps list speaks, from the model's own counts: Needs me first, then Happening, then an
 * unfamiliar source (situations Riyo isn't sure about and nothing else open), then Settled. [NONE] draws no tag (the
 * context line already says "Nothing in progress ..."; "Quiet" is only ever the chip label while Riyo is observing).
 */
enum class DioAppState { NEEDS, OPEN, UNFAMILIAR, SETTLED, NONE }

fun DioAppInContext.state(): DioAppState = when {
    needsMe > 0 -> DioAppState.NEEDS
    happening > 0 -> DioAppState.OPEN
    unknown > 0 -> DioAppState.UNFAMILIAR
    settled == 0 && kept > 0 -> DioAppState.UNFAMILIAR
    settled > 0 -> DioAppState.SETTLED
    else -> DioAppState.NONE
}

object DioAppsModel {

    /**
     * Every app Riyo keeps notifications from (minus "Don't collect" apps, filtered again), each with the situations it
     * backs. Ordered by situations, never by volume: Needs me desc, Happening desc, all situations desc, latest situation
     * desc, then label and package.
     */
    fun of(source: DioSource, world: DioWorld): List<DioAppInContext> {
        val excluded = IngestPolicy.excludedPackages(source.rules)
        val byPkg = source.all.filter { it.packageName !in excluded }.groupBy { it.packageName }
        return byPkg.map { (pkg, list) ->
            val latest = list.maxBy { it.postedAt }
            val label = latest.appName
            // The model's packages first (sourcePackages, parallel to the labels); the label for situations without them.
            val mine = world.situations.filter { s -> pkg in s.sourcePackages || s.sources.any { it == pkg || it == label } }
                .sortedWith(compareByDescending<DioSituation> { it.updatedAt }.thenBy { it.id })
            val areas = list.groupingBy { source.spaceOf(it) }.eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }
            DioAppInContext(
                pkg = pkg, label = label,
                item = DioAppProvenance.Item(pkg, mine.size, mine.count { it.grammar == DioGrammar.NEEDS_ME }, packageName = pkg),
                happening = mine.count { it.grammar == DioGrammar.HAPPENING },
                settled = mine.count { it.grammar == DioGrammar.SETTLED },
                unknown = mine.count { it.grammar == DioGrammar.UNKNOWN },
                situations = mine, areaIds = areas, kept = list.size,
            )
        }.sortedWith(ORDER)
    }

    val ORDER: Comparator<DioAppInContext> =
        compareByDescending<DioAppInContext> { it.needsMe }
            .thenByDescending { it.happening }
            .thenByDescending { it.item.situations }
            .thenByDescending { it.situations.firstOrNull()?.updatedAt ?: Long.MIN_VALUE }
            .thenBy { it.label.lowercase() }
            .thenBy { it.pkg }

    fun filter(apps: List<DioAppInContext>, f: DioAppsFilter): List<DioAppInContext> = when (f) {
        DioAppsFilter.ALL -> apps
        DioAppsFilter.ACTIVE -> apps.filter { it.active }
        DioAppsFilter.QUIET -> apps.filter { !it.active }
    }

    /** The busiest apps (supporting info only): the existing read-model, capped for the secondary section. */
    fun busy(source: DioSource, period: SpioPeriod, max: Int = BUSY_MAX): List<DioBusyApp> =
        DioBusyApps.of(source, period, source.now, source.zone, max)

    /** One app's busiest-apps figures for a period, or null when Riyo kept nothing from it then. */
    fun busyFor(source: DioSource, pkg: String, period: SpioPeriod): DioBusyApp? =
        DioBusyApps.of(source, period, source.now, source.zone, Int.MAX_VALUE).firstOrNull { it.pkg == pkg }

    const val BUSY_MAX = 5

    /** Resolves a situation source (a label or a package) to the app's label; unknown strings pass through. */
    fun labelOf(apps: List<DioAppInContext>): (String) -> String {
        val map = apps.associate { it.pkg to it.label }
        return { s -> map[s] ?: s }
    }
}

/**
 * The apps screens' words. PROTOTYPE copy: every string is new copy (conflict rows in docs/prototype/conflicts/
 * freeze-apps.md). Never "quiet" for something Riyo cannot vouch for, never a verdict about an app, never "waiting on you",
 * typing, ETAs or scores.
 */
object DioAppsWords {
    const val TITLE = "Apps"
    const val SUBTITLE = "Apps are sources. They're ordered by what is open, never by how loud they are."
    const val UNFAMILIAR = "Unfamiliar source"
    const val HIDDEN_NOTE = "Apps set to Don't collect aren't listed here. Riyo says nothing about them."

    fun stateTag(s: DioAppState): String? = when (s) {
        DioAppState.NEEDS -> DioGrammarStyle.title(DioGrammar.NEEDS_ME)
        DioAppState.OPEN -> DioGrammarStyle.title(DioGrammar.HAPPENING)
        DioAppState.UNFAMILIAR -> UNFAMILIAR
        DioAppState.SETTLED -> DioGrammarStyle.title(DioGrammar.SETTLED)
        DioAppState.NONE -> null
    }
    const val DETAIL_SUBTITLE = "Where Riyo saw it, in context."
    const val SETTINGS_TITLE = "Dio settings"
    const val SETTINGS_SUBTITLE = "Each row opens a Riyo setting that already exists."

    const val ALL = "All"
    const val ACTIVE = "Open now"
    /** Owner's chip label, used only while Riyo is fully observed (A18); otherwise the chip says only what is true of the list. */
    const val QUIET = "Quiet"
    const val NOTHING_IN_PROGRESS = "Nothing in progress"
    /** A18 (spec 2.2): the neutral state when Riyo cannot vouch for the period. */
    const val NO_SITUATIONS = "No situations to show."
    const val NOT_OPEN = "Not open now"
    const val NOTHING_SEEN_IN_PROGRESS = NO_SITUATIONS

    fun filterLabel(f: DioAppsFilter, observing: Boolean): String = when (f) {
        DioAppsFilter.ALL -> ALL
        DioAppsFilter.ACTIVE -> ACTIVE
        DioAppsFilter.QUIET -> if (observing) QUIET else NOT_OPEN
    }

    private fun plural(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "$n $many"

    /** Riyo's kinds and the part of the day, with NO share of volume (apps are described by open situations, never volume). */
    fun busyDetail(b: DioBusyApp): String = buildList {
        if (b.topKinds.isNotEmpty()) add(b.topKinds.joinToString(", "))
        b.peakLabel?.let(::add)
    }.joinToString(" · ")

    /** Riyo kept notifications from this source but built no situation from them: said as what happened, never as "nothing". */
    fun sawButUnclear(kept: Int): String =
        "Riyo couldn't tell what $kept notification${if (kept == 1) "" else "s"} from this source ${if (kept == 1) "is" else "are"} about."

    fun noun(t: DioSituationType): Pair<String, String> = when (t) {
        DioSituationType.DELIVERY -> "order" to "orders"
        DioSituationType.FOOD_ORDER -> "food order" to "food orders"
        DioSituationType.RIDE -> "ride" to "rides"
        DioSituationType.FLIGHT -> "flight" to "flights"
        DioSituationType.TRAVEL_BOOKING -> "booking" to "bookings"
        DioSituationType.BILL -> "bill" to "bills"
        DioSituationType.PAYMENT -> "payment" to "payments"
        DioSituationType.REFUND -> "refund" to "refunds"
        DioSituationType.CONVERSATION -> "conversation" to "conversations"
        DioSituationType.MEETING -> "meeting" to "meetings"
        DioSituationType.APPLICATION -> "application" to "applications"
        DioSituationType.OTHER -> "item" to "items"
    }

    /**
     * The app's situations in context: "1 order · Out for delivery", "3 conversations", "2 orders · 1 payment";
     * "Nothing in progress" (or "…that Riyo saw" when Riyo is not fully observing), with settled ones counted.
     * Built only from the app's NEEDS_ME + HAPPENING situations (the model's status lines, never message text).
     */
    fun context(app: DioAppInContext, observing: Boolean): String {
        val live = app.situations.filter { it.grammar == DioGrammar.NEEDS_ME || it.grammar == DioGrammar.HAPPENING }
        val parts = mutableListOf<String>()
        when {
            live.isEmpty() && app.settled == 0 && app.unknown == 0 && app.kept > 0 -> parts += sawButUnclear(app.kept)
            live.isEmpty() -> parts += if (observing) NOTHING_IN_PROGRESS else NOTHING_SEEN_IN_PROGRESS
            live.size == 1 -> { val s = live.first(); parts += "1 ${noun(s.type).first}"; parts += s.statusLine }
            else -> live.groupingBy { it.type }.eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<DioSituationType, Int>> { it.value }.thenBy { it.key.ordinal })
                .take(2).forEach { (t, n) -> val (one, many) = noun(t); parts += plural(n, one, many) }
        }
        if (app.unknown > 0) parts += "${app.unknown} ${DioGrammarStyle.title(DioGrammar.UNKNOWN).lowercase()}"
        if (live.isEmpty() && app.settled > 0) parts += "${app.settled} settled"
        return parts.joinToString(" · ")
    }

    fun empty(f: DioAppsFilter, observing: Boolean): Pair<String, String?> = when {
        f == DioAppsFilter.ALL && observing -> "No apps yet" to "Apps appear here once Riyo keeps a notification from them."
        f == DioAppsFilter.ALL -> NO_SITUATIONS to null
        f == DioAppsFilter.ACTIVE -> (if (observing) "Nothing in progress from any app right now" else NO_SITUATIONS) to null
        else -> "Every app here has something in progress" to null
    }

    // APPROVED wording (OWNER-DIOV2-WORDING-1029) (DV-08): the evidence door that replaces the Busiest apps block
    const val ACTIVITY_TITLE = "See app activity"
    const val ACTIVITY_LINE = "Which apps sent the most, in detail"
    const val BUSY_TITLE = "Busiest apps"
    fun busyCaption(p: SpioPeriod) = "Supporting detail: notifications Riyo kept, by app, ${if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"}."
    const val BUSY_ALL = "See every app by notifications"
    const val BUSY_PERIOD_TODAY = "Today"
    const val BUSY_PERIOD_WEEK = "Last 7 days"
    fun busyNone(p: SpioPeriod, observing: Boolean) =
        if (!observing) NO_SITUATIONS
        else "Riyo kept no notifications ${if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"}."

    // Detail
    const val DETAIL_FIGURES = "What this app sent"
    fun detailNone(label: String, p: SpioPeriod) = "Riyo kept no notifications from $label ${if (p == SpioPeriod.TODAY) "today" else "in the last 7 days"}."
    fun detailNoSituations(label: String, observing: Boolean, kept: Int = 0) =
        if (kept > 0) sawButUnclear(kept) else if (observing) "Nothing from $label is in progress or settled right now." else NO_SITUATIONS
    fun keptIn(label: String, areaLabel: String) = "What Riyo kept from $label in $areaLabel"
    fun rulesFor(label: String) = "Riyo's rules for $label"
    const val RULES_BODY = "Attention, area and Don't collect, in Apps & notifications"
    const val NOT_FOUND = "Riyo keeps nothing from this app right now."
    const val NOT_FOUND_BODY = "Its notifications may have reached the end of retention, or the app is set to Don't collect."
}

/** One Dio settings row: a link to an EXISTING route only (no new settings logic or storage). */
data class DioSettingsLink(val key: String, val title: String, val body: String, val route: String)

object DioAppsSettings {
    /** Every route a row may open: existing registered destinations only (tested). */
    val EXISTING: Set<String> = setOf(
        Routes.APPS, DioRoutes.CLASSIC, Routes.MODES, Routes.PRIVACY,
        Routes.settings(SettingsSection.NOTIFICATIONS), Routes.SETTINGS, Routes.settings(SettingsSection.SYSTEM),
    )

    val rows: List<DioSettingsLink> = listOf(
        DioSettingsLink("apps", "Include apps", "Each app's area, attention and Don't collect", Routes.APPS),
        DioSettingsLink("areas", "Areas & categories", "Your areas, and adding one of your own", DioRoutes.CLASSIC),
        DioSettingsLink("attention", "Attention preferences", "Your mode, priorities and what always comes through", Routes.MODES),
        DioSettingsLink("privacy", "Privacy & data", "Sensitive content, retention, forgetting data", Routes.PRIVACY),
        DioSettingsLink("notifications", "Notifications", "Relay, clearing the shade, the calm summary", Routes.settings(SettingsSection.NOTIFICATIONS)),
        DioSettingsLink("theme", "Theme", "Light, dark or follow your phone, in Settings", Routes.SETTINGS),
        DioSettingsLink("support", "Reset & support", "Keeping Riyo running and backup. Erasing data is in Privacy & data", Routes.settings(SettingsSection.SYSTEM)),
    )
}
