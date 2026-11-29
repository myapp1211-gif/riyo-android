package com.riyo.app.ui

import com.riyo.app.ui.design.RiyoIcons

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.riyo.app.ui.screens.AppRulesScreen
import com.riyo.app.ui.screens.ModesScreen
import com.riyo.app.ui.screens.ProfileScreen
import com.riyo.app.ui.screens.SrioScreen
import com.riyo.app.ui.screens.ThreadScreen
import com.riyo.app.ui.screens.BehaviourSettingsScreen
import com.riyo.app.ui.screens.DiagnosticsScreen
import com.riyo.app.ui.screens.HistoryScreen
import com.riyo.app.ui.screens.HomeScreen
import com.riyo.app.ui.screens.LearningScreen
import com.riyo.app.ui.screens.NotificationDetailScreen
import com.riyo.app.ui.screens.OnboardingScreen
import com.riyo.app.ui.screens.PrivacyCenterScreen
import com.riyo.app.ui.screens.SettingsScreen
import com.riyo.app.ui.screens.SpaceDetailScreen
import com.riyo.app.ui.screens.SpioScreen
import com.riyo.app.ui.dio.dioPrototypeGraph
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoProbeSite
import com.riyo.app.ui.theme.riyoLookProbe
import com.riyo.app.ui.mio.recurring.mioGraph

object Routes {
    const val ONBOARDING = "onboarding"
    const val ACCESS = "access"
    const val HOME = "home"
    const val SPIO = "spio"
    const val HISTORY = "history"
    const val DIAGNOSTICS = "diagnostics"
    const val SPACE = "space/{key}"
    const val NOTIFICATION = "notification/{id}"
    const val THREAD = "thread/{tid}"
    const val LEARNING = "learning"
    const val APPS = "apps"
    const val PRIVACY = "privacy"
    const val SETTINGS = "settings"
    const val MODES = "modes"
    /** A19: "Choose people" for Contacts only. */
    const val CONTACTS_ONLY_PEOPLE = "modes/contacts-only/people"
    const val PROFILE = "profile"
    const val SRIO = "srio"
    const val SRIO_EXPERIMENTS = "srio/experiments"
    const val SPIO_SIGNAL = "spio/signal"
    const val SETTINGS_SECTION = "settings/{section}"
    fun settings(s: com.riyo.app.ui.screens.SettingsSection) = "settings/${s.name}"
    const val LIO_SETTINGS = "lio/settings"
    const val TRIO_SETTINGS = "trio/settings"
    const val SRIO_NOTICED = "srio/noticed"
    const val LEARNED = "learned"
    const val CENTRE = "centre"
    const val BEHAVIOUR = "behaviour"
    const val WORTH = "worth"
    const val LEDGER = "ledger"
    const val TRIO = "trio"
    const val PEOPLE = "people"
    /** Gate 7A: one person's detail opened directly (Settings → Hidden people); opening never unhides them. */
    const val PERSON = "people/{personId}"
    fun person(id: Long) = "people/$id"
    /** Rio N-02: Birthdays and dates, opened from "See all" on "The year ahead" (an inner page; with Look 2 the bar shows, Rio selected). */
    const val RIO_DATES = "rio/dates"
    /** Rio N-03: People, opened from "See all" on "Everyone", and Add someone, opened from People (inner pages; with Look 2 the bar shows, Rio selected). */
    const val RIO_PEOPLE = "rio/people"
    const val RIO_ADD_SOMEONE = "rio/people/add"
    /** Signed RIO Amendment A: the Circles list (RIO-05) and one circle (RIO-06), inner pages (with Look 2 the bar shows, Rio selected). */
    const val RIO_CIRCLES = "rio/circles"
    const val RIO_CIRCLE = "rio/circles/{circleUid}"
    fun rioCircle(uid: String) = "rio/circles/$uid"
    const val LIO = "lio"
    /** Signed Lio Stage 1A R7: Lio's inner pages (with Look 2 the bar shows, Lio selected). Patterns only reach the debug route log. */
    const val LIO_COLLECTION = "lio/collection/{id}"
    fun lioCollection(id: Long) = "lio/collection/$id"
    const val LIO_LEFT_OUT = "lio/left-out"
    const val LIO_PERIOD = "lio/period/{key}"
    fun lioPeriod(key: String) = "lio/period/" + android.net.Uri.encode(key)
    /** Phase 2C-1: the Life Mirror ("Your week"). */
    const val MIRROR = "mirror"
    /** Contract v1.6: Mio (money) and Rio (relationships). Mio MB-2 (Route B): the Mio tab opens MIO Home. */
    const val MIO = "mio"
    /**
     * Mio MB-2 Route B: Mio's inner pages (with Look 2 the bar shows, Mio selected). Each is a Look 1 route, registered only through
     * mioGraph (ui/mio/recurring/MioHomeScreen.kt); nothing outside ui/mio links to them (OQ-10 a). Ids are record ids (random).
     */
    const val MIO_SUBSCRIPTIONS = "mio/subscriptions"
    const val MIO_AUTOPAY = "mio/autopay"
    const val MIO_RECORD = "mio/record/{id}?from={list}"
    fun mioRecord(id: String, fromAutopay: Boolean) = "mio/record/" + android.net.Uri.encode(id) + "?from=" + if (fromAutopay) "autopay" else "subscriptions"
    const val MIO_ADD = "mio/add/{list}"
    fun mioAdd(autopay: Boolean) = "mio/add/" + if (autopay) "autopay" else "subscriptions"
    const val MIO_PAYMENT = "mio/record/{id}/payment"
    fun mioPayment(id: String) = "mio/record/" + android.net.Uri.encode(id) + "/payment"
    const val MIO_EDIT = "mio/record/{id}/edit"
    fun mioEdit(id: String) = "mio/record/" + android.net.Uri.encode(id) + "/edit"
    const val RIO = "rio"
    /** Contract v1.9: your profile (name, date of birth, email) and birthday reminders. */
    const val ME = "me"

    fun space(key: String) = "space/$key"
    fun notification(id: Long) = "notification/$id"
    fun thread(tid: String) = "thread/" + android.net.Uri.encode(tid)
}

// Contract v1.6 #21: DIO · FIO · LIO · HOME · MIO · RIO · TIO, Home in the middle. Internal routes keep their earlier
// names (spio = Dio, srio = Fio, trio = Tio); only what the user sees changed. Look 2 (the owner's Look 2 approval line, sha256
// 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463): the visible labels in the preview's case (OC-09 (a)), the
// spoken names as today (OC-10 (a)), and the preview's Lucide icons on the bar (OC-11 (a)).
private val topLevel = listOf(
    com.riyo.app.ui.design.RiyoNavItem(Routes.SPIO, "DIO", com.riyo.app.ui.design.RiyoLucide.BellRing, spoken = "Dio"),
    com.riyo.app.ui.design.RiyoNavItem(Routes.SRIO, "FIO", com.riyo.app.ui.design.RiyoLucide.Focus, spoken = "Fio"),
    com.riyo.app.ui.design.RiyoNavItem(Routes.LIO, "LIO", com.riyo.app.ui.design.RiyoLucide.Sun, spoken = "Lio"),
    com.riyo.app.ui.design.RiyoNavItem(Routes.HOME, "Home", com.riyo.app.ui.design.RiyoLucide.House, spoken = "Home"),
    com.riyo.app.ui.design.RiyoNavItem(Routes.MIO, "MIO", com.riyo.app.ui.design.RiyoLucide.Wallet, spoken = "Mio"),
    com.riyo.app.ui.design.RiyoNavItem(Routes.RIO, "RIO", com.riyo.app.ui.design.RiyoLucide.Users, spoken = "Rio"),
    com.riyo.app.ui.design.RiyoNavItem(Routes.TRIO, "TIO", com.riyo.app.ui.design.RiyoLucide.Network, spoken = "Tio"),
)

/** Simple navigation actions passed to screens so they stay free of NavController. */
class Nav(private val controller: NavHostController) {
    fun back() { controller.popBackStack() }
    fun to(route: String) { controller.navigate(route) { launchSingleTop = true } }
    fun notification(id: Long) = to(Routes.notification(id))
    fun thread(tid: String) = to(Routes.thread(tid))
    fun space(key: String) = to(Routes.space(key))

    /**
     * Contract v4 Decision 12: tabs are peers. Switching builds no history (Back goes to Home); reselecting the
     * current tab returns to its root.
     */
    fun tab(route: String) {
        // Look 2 (OC-12 (a)): the bar also shows on Lio's, Rio's and Mio's inner pages; their tab is the page's own domain.
        val current = controller.currentBackStackEntry?.destination?.route
        val onTab = barTabFor(current)
        if (onTab == route) {
            if (current == route) { controller.popBackStack(route, inclusive = false); return } // today's reselect, unchanged
            if (controller.popBackStack(route, inclusive = false)) return                       // an inner page: back to its root
        }
        // A person page opened from Settings (no Rio root on the stack) falls through to here.
        controller.navigate(route) {
            popUpTo(controller.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        // Screens open tabs with nav.to (a link from Home to Fio, from Fio to Lio), so the stack can hold two tab
        // destinations ([home, fio, lio]). The pop above then saves both as ONE state keyed by the lower tab, and restoring
        // it puts the upper one on top: tapping Fio landed on Lio. A tab tap must show that tab, so when the restore left
        // another destination on top, rebuild this tab fresh (the stale saved stack is dropped by the pop).
        if (controller.currentBackStackEntry?.destination?.route != route) {
            controller.navigate(route) {
                popUpTo(controller.graph.findStartDestination().id)
                launchSingleTop = true
            }
        }
    }

    /** Decision 12: an external entry (Riyo's own notification, a relay fallback) opens above Home; Back goes to Home, then exits. */
    fun external(route: String) = controller.navigate(route) {
        popUpTo(controller.graph.findStartDestination().id)
        launchSingleTop = true
    }

    fun finishOnboarding() = controller.navigate(Routes.HOME) {
        popUpTo(0) { inclusive = true }
    }

    fun restartOnboarding() = controller.navigate(Routes.ONBOARDING) {
        popUpTo(0) { inclusive = true }
    }
}

@Composable
fun RiyoApp() {
    val settingsVm: SettingsViewModel = viewModel(factory = RiyoViewModels.Factory)
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    val loaded = settings
    when {
        // DataStore takes a few ms on first read; keep the window calm instead of flashing a screen.
        // There is no registration step (hardening D-1): a first run goes straight to onboarding.
        loaded == null -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        else -> {
            RiyoNavigation(settingsVm, startAtHome = loaded.onboardingDone)
            // Gate C: a birthday card shared to Riyo asks before remembering.
            BirthdayCardInbox()
        }
    }
}

@Composable
private fun RiyoNavigation(settingsVm: SettingsViewModel, startAtHome: Boolean) {
    val controller = rememberNavController()
    val nav = remember(controller) { Nav(controller) }
    val start = remember { if (startAtHome) Routes.HOME else Routes.ONBOARDING }
    val backStack by controller.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    // Developer surfaces (Diagnostics) exist only in a debuggable build: a release build has no route to them.
    val developerSurfaces = com.riyo.app.ui.dio.freeze.isDebuggableBuild(androidx.compose.ui.platform.LocalContext.current)
    // Pilot: which screens are visited (route patterns only).
    androidx.compose.runtime.LaunchedEffect(currentRoute) { com.riyo.app.service.PilotUsage.screen(currentRoute) }
    // Mio MB-2 (S-17, G-1): leaving the Mio routes ends the Mio visit: names and amounts hidden again, "Not now" cleared. Memory only.
    val mioVisit = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.riyo.app.RiyoApplication).container.mioVisit
    androidx.compose.runtime.LaunchedEffect(currentRoute) { if (currentRoute != Routes.MIO && currentRoute?.startsWith("mio/") != true) mioVisit.leave() }
    // Opened from Riyo's own notification: go to that screen (after onboarding only).
    androidx.compose.runtime.LaunchedEffect(startAtHome) {
        if (startAtHome) LaunchRoute.pending.collect { r -> if (r != null) { LaunchRoute.pending.value = null; nav.external(r) } }
    }
    // Look 2 (OC-12 (a); plan R5 C-26): the bar shows on the tab roots and on Lio's, Rio's and Mio's inner pages, with the page's
    // own tab selected, unless a reason hides it: Moment capture (LY-02) or, on the listed pages, the keyboard (Master's Q-N4 (a)).
    val barTab = barTabFor(currentRoute)
    val barHide = remember { RiyoBarHide() }
    val ime = LocalRiyoImeOverride.current ?: imeVisible()
    androidx.compose.runtime.SideEffect { barHide.set(RiyoBarHideReason.KEYBOARD, ime && currentRoute in KEYBOARD_HIDES_BAR) }
    val showBar = barTab != null && barHide.reasons.isEmpty()

    // The Home tab's live scene sits behind the whole screen (status bar to the gesture bar, and behind the icon row).
    // It is on only while the Calm Home publishes its clock and the Home route is current; elsewhere nothing changes.
    val homeHour = com.riyo.app.ui.design.HomeSceneHost.hour
    val dioHour = com.riyo.app.ui.design.HomeSceneHost.dioHour
    val onHomeScene = currentRoute == Routes.HOME && homeHour != null
    val onDioScene = currentRoute == Routes.SPIO && dioHour != null
    var lastSceneHour by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(12f) }
    var lastSceneStyle by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.riyo.app.ui.design.SceneStyle.HOME) }
    if (onDioScene) { lastSceneHour = dioHour ?: lastSceneHour; lastSceneStyle = com.riyo.app.ui.design.SceneStyle.DIO }
    else if (homeHour != null) { lastSceneHour = homeHour; if (onHomeScene) lastSceneStyle = com.riyo.app.ui.design.SceneStyle.HOME }
    val onScene = onHomeScene || onDioScene
    val sceneAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (onScene) 1f else 0f, tween(com.riyo.app.ui.theme.RiyoMotion.MEDIUM), label = "homeScene")
    // Look 1 (the owner's f.1 line): the ground is the current route's page colour, so today's dark teal never shows behind a Look 1
    // page while pages fade. On a frozen (TODAY) route it is today's expression, value for value.
    val look1Colors = if (lookFor(currentRoute) == RiyoLook.LOOK1) com.riyo.app.ui.theme.riyoColorsFor(RiyoLook.LOOK1, com.riyo.app.ui.theme.RiyoTheme.colors.isDark) else null
    val ground = look1Colors?.background ?: MaterialTheme.colorScheme.background
    val container = ground.copy(alpha = 1f - sceneAlpha)
    Box(Modifier.fillMaxSize().background(ground).riyoLookProbe(RiyoProbeSite.ROOT, ground = ground)) {
    if (sceneAlpha > 0f) {
        com.riyo.app.ui.design.LiveHomeScene(lastSceneHour, com.riyo.app.ui.theme.RiyoTheme.colors.isDark,
            Modifier.graphicsLayer { alpha = sceneAlpha }, style = lastSceneStyle)
    }
    Scaffold(
        modifier = Modifier.riyoLookProbe(RiyoProbeSite.SCAFFOLD, ground = container),
        containerColor = container,
        contentColor = if (look1Colors != null) look1Colors.textPrimary else contentColorFor(container),
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            // The bar's ground and hairline follow the tab: Look 1 on the Lio, Rio and Mio tabs; on Dio, Fio, Tio and Home the
            // frozen ground, with no wrapper. Its accents are Look 2's on every tab (the owner's own clause OC-02 (a)).
            if (showBar) {
                if (lookFor(currentRoute) == RiyoLook.LOOK1) com.riyo.app.ui.theme.RiyoLookScope(RiyoLook.LOOK1) {
                    val bar = com.riyo.app.ui.theme.RiyoBarPalette.look2(com.riyo.app.ui.theme.RiyoTheme.colors.isDark)
                    com.riyo.app.ui.design.RiyoBottomNav(topLevel, barTab, onSelect = { nav.tab(it) },
                        modifier = Modifier.riyoLookProbe(RiyoProbeSite.BAR, look = com.riyo.app.ui.theme.LocalRiyoLook.current,
                            ground = com.riyo.app.ui.theme.RiyoTheme.colors.background, content = LocalContentColor.current, bar = bar),
                        overScene = onScene, colors = bar)
                }
                else com.riyo.app.ui.design.RiyoBottomNav(topLevel, barTab, onSelect = { nav.tab(it) }, overScene = onScene, colors = com.riyo.app.ui.theme.RiyoBarPalette.look2(com.riyo.app.ui.theme.RiyoTheme.colors.isDark))
            }
        },
    ) { padding ->
        // The Home scene runs behind the icon row, so Home's content may too: no bottom padding there (Home leaves room for
        // its own last item through LocalBottomBarHeight). Every other screen keeps its content above the row, as before.
        val barHeight = padding.calculateBottomPadding()
        val bottomPad by androidx.compose.animation.core.animateDpAsState(if (onScene) 0.dp else barHeight, tween(com.riyo.app.ui.theme.RiyoMotion.MEDIUM), label = "homeBottom")
        androidx.compose.runtime.CompositionLocalProvider(com.riyo.app.ui.design.LocalBottomBarHeight provides barHeight, LocalRiyoBarHide provides barHide) {
        NavHost(
            navController = controller,
            startDestination = start,
            modifier = Modifier.padding(androidx.compose.foundation.layout.PaddingValues(bottom = bottomPad)).consumeWindowInsets(padding)
                .riyoLookProbe(RiyoProbeSite.NAVHOST, content = LocalContentColor.current),
            // Calm: a fade with a small rise, never a slide or a bounce. Android's "remove animations" makes these instant.
            enterTransition = { fadeIn(tween(com.riyo.app.ui.theme.RiyoMotion.MEDIUM)) + androidx.compose.animation.slideInVertically(tween(com.riyo.app.ui.theme.RiyoMotion.MEDIUM)) { it / 40 } },
            exitTransition = { fadeOut(tween(com.riyo.app.ui.theme.RiyoMotion.SHORT)) },
            popEnterTransition = { fadeIn(tween(com.riyo.app.ui.theme.RiyoMotion.MEDIUM)) },
            popExitTransition = { fadeOut(tween(com.riyo.app.ui.theme.RiyoMotion.SHORT)) + androidx.compose.animation.slideOutVertically(tween(com.riyo.app.ui.theme.RiyoMotion.SHORT)) { it / 40 } },
        ) {
            riyoGraph(nav, settingsVm, developerSurfaces)
        }
        }
    }
    }
}

/**
 * The app's graph, moved out of the NavHost line for line (plan R3 M5, R2 L7) so the NavGraph walk test can build it
 * without composing RiyoApp. The Look 1 routes are registered inside `look1 { }` runs (Look1Graph, ui/RiyoLookRoutes.kt);
 * every frozen route, and dioPrototypeGraph, outside them.
 */
internal fun NavGraphBuilder.riyoGraph(nav: Nav, settingsVm: SettingsViewModel, developerSurfaces: Boolean) {
    composable(Routes.ONBOARDING) {
        OnboardingScreen(settingsVm, onDone = nav::finishOnboarding)
    }
    look1 {
        composable(Routes.ACCESS) { com.riyo.app.ui.screens.RiyoAccessScreen(nav, settingsVm) }
    }
    // HOME TAB: PrototypeHomeEntry. On a device or emulator it is the Calm Home (owner decision, see
    // docs/master/DECISION_LEDGER.md), with a way-back link to the signed Home (rev 2.6); under Robolectric
    // (Build.FINGERPRINT "robolectric") it keeps the signed Home, which RiyoUiTest pins. Every Dio prototype route
    // is registered once by dioPrototypeGraph; the rev 2.6 Dio screen stays at dio/classic.
    composable(Routes.HOME) { com.riyo.app.ui.dio.home.PrototypeHomeEntry(nav) }
    composable(Routes.SPIO) {
        when {
            !com.riyo.app.ui.dio.DioPrototype.LANDING_ENABLED -> SpioScreen(nav)
            com.riyo.app.ui.dio.home.PrototypeHome.defaultOn() -> com.riyo.app.ui.dio.dial.home.DialHome(nav)
            else -> com.riyo.app.ui.dio.DioLandingScreen(nav)
        }
    }
    dioPrototypeGraph(nav)
    look1 {
        composable(Routes.ME) { YourProfileEditScreen(nav) }
        // Mio MB-2 (F-01; Look 1 plan R3 section 2.1): MIO Home and Mio's six inner pages, registered on Look 1's receiver.
        mioGraph(nav)
    }
    // Owner decision F2 (RIO Domain Contract v2.0, Gate 3): the Rio tab is the Riyo Core People Directory.
    look1 {
        composable(Routes.RIO) { com.riyo.app.ui.people.PeopleScreen(nav, asTab = true) }
    }
    composable(Routes.HISTORY) { HistoryScreen(nav) }
    composable(Routes.WORTH) { com.riyo.app.ui.screens.WorthItScreen(nav) }
    composable(Routes.LEDGER) { com.riyo.app.ui.screens.LifeLedgerScreen(nav) }
    composable(Routes.TRIO) { com.riyo.app.ui.life.TrioScreen(nav) }
    look1 {
        composable(Routes.PEOPLE) { com.riyo.app.ui.people.PeopleScreen(nav) }
        composable(Routes.RIO_DATES) { com.riyo.app.ui.people.BirthdaysAndDatesScreen(nav) }
        composable(Routes.RIO_PEOPLE) { com.riyo.app.ui.people.RioPeopleScreen(nav) }
        composable(Routes.RIO_ADD_SOMEONE) { com.riyo.app.ui.people.AddSomeoneScreen(nav) }
        // Signed RIO Amendment A: the Circles list (RIO-05) and one circle (RIO-06), Look 1 routes (circles phase 0 R4, F-15, F-19),
        // in the look1 { } run that holds RIO_PEOPLE and RIO_ADD_SOMEONE: composable(...) here is Look1Graph's member.
        composable(Routes.RIO_CIRCLES) { com.riyo.app.ui.people.RioCirclesScreen(nav) }
        composable(Routes.RIO_CIRCLE, arguments = listOf(navArgument("circleUid") { type = NavType.StringType })) { e ->
            com.riyo.app.ui.people.RioCircleScreen(nav, e.arguments?.getString("circleUid").orEmpty())
        }
        composable(Routes.PERSON, arguments = listOf(navArgument("personId") { type = NavType.LongType })) { e ->
            com.riyo.app.ui.people.PeopleScreen(nav, openPerson = e.arguments?.getLong("personId"))
        }
        composable(Routes.LIO) { com.riyo.app.ui.lio.LioScreen(nav) }
        composable(Routes.LIO_COLLECTION, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
            com.riyo.app.ui.lio.LioCollectionPage(nav, e.arguments?.getLong("id") ?: -1L)
        }
        composable(Routes.LIO_LEFT_OUT) { com.riyo.app.ui.lio.LioLeftOutPage(nav) }
        composable(Routes.LIO_PERIOD, arguments = listOf(navArgument("key") { type = NavType.StringType })) { e ->
            com.riyo.app.ui.lio.LioPeriodPage(nav, e.arguments?.getString("key").orEmpty())
        }
        composable(Routes.MIRROR) { com.riyo.app.ui.mirror.MirrorScreen(nav) }
        if (developerSurfaces) composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(nav) }
    }
    composable(Routes.SPACE, arguments = listOf(navArgument("key") { type = NavType.StringType })) {
        SpaceDetailScreen(nav)
    }
    composable(Routes.NOTIFICATION, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
        NotificationDetailScreen(nav)
    }
    look1 {
        composable(Routes.LEARNING) { LearningScreen(nav) }
        composable(Routes.APPS) { AppRulesScreen(nav) }
        composable(Routes.PRIVACY) { PrivacyCenterScreen(nav, settingsVm) }
        composable(Routes.SETTINGS) { SettingsScreen(nav, settingsVm) }
        composable(Routes.SETTINGS_SECTION, arguments = listOf(navArgument("section") { type = NavType.StringType })) { e ->
            SettingsScreen(nav, settingsVm, runCatching { com.riyo.app.ui.screens.SettingsSection.valueOf(e.arguments?.getString("section").orEmpty()) }.getOrNull())
        }
        composable(Routes.LIO_SETTINGS) { com.riyo.app.ui.lio.LioSettingsScreen(nav) }
    }
    composable(Routes.TRIO_SETTINGS) { com.riyo.app.ui.life.TrioSettingsScreen(nav) }
    look1 {
        composable(Routes.MODES) { ModesScreen(nav) }
        composable(Routes.CONTACTS_ONLY_PEOPLE) { com.riyo.app.ui.screens.ContactsOnlyPeopleScreen(nav) }
        composable(Routes.PROFILE) { ProfileScreen(nav) }
    }
    composable(Routes.SRIO) { SrioScreen(nav) }
    composable(Routes.SPIO_SIGNAL) { com.riyo.app.ui.screens.SpioSignalScreen(nav) }
    composable(Routes.LEARNED) { com.riyo.app.ui.screens.LearnedScreen(nav) }
    // The Riyo glyph, Riyo's relay notification and old deep links all land on the one Centre (DIO-owned, ui/dio/centre).
    composable(Routes.CENTRE) { com.riyo.app.ui.dio.centre.CentreHome(nav) }
    composable(Routes.SRIO_EXPERIMENTS) { com.riyo.app.ui.screens.SrioExperimentsScreen(nav) }
    composable(Routes.SRIO_NOTICED) { com.riyo.app.ui.screens.SrioNoticedScreen(nav) }
    composable(Routes.THREAD, arguments = listOf(navArgument("tid") { type = NavType.StringType })) { ThreadScreen(nav) }
    composable(Routes.BEHAVIOUR) { BehaviourSettingsScreen(nav) }
}

/**
 * The keyboard's visibility, for Master's Q-N4 (a) (plan R5 C-26); only the shell reads it. Read as the keyboard's inset being
 * taller than nothing: WindowInsets.isImeVisible starts as true until the first insets arrive, which would hide the bar on the
 * listed pages before the window has ever reported a keyboard.
 */
@Composable
private fun imeVisible(): Boolean = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
