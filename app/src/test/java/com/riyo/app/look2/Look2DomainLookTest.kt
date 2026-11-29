package com.riyo.app.look2

import androidx.lifecycle.viewmodel.initializer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.look1.probes
import androidx.compose.ui.semantics.getOrNull
import com.riyo.app.ui.LOOK1_ROUTES
import com.riyo.app.ui.Look1Registry
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.barTabFor
import com.riyo.app.ui.domainFor
import com.riyo.app.ui.riyoGraph
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1LightRiyoColors
import com.riyo.app.ui.theme.RiyoDomain
import com.riyo.app.ui.theme.RiyoDomainMetrics
import com.riyo.app.ui.theme.RiyoMetricsFor
import com.riyo.app.ui.theme.riyoDomainColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L2-T7 (Look 2 plan R5 section 4; sheet R10 tests 1 and 11; the guard M-8). The walk: every destination of the app's real graph
 * has the domain section 3.1 N-3 gives it; every Look 1 route a non-TODAY domain, except the circles routes, which are TODAY
 * under Master's Q-N2 (a); every other route TODAY. D-26 per domain and theme, and in light no shared second text is olive.
 * E-04: Lio's cardEdge is kept. No colour literal in RiyoDomainLook.kt. The metrics are sheet R10 section 4.3's values, written
 * here. The composed half (RiyoDomainKey at each destination) is Look2DomainLookUiTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Look2DomainLookTest {
    @Before fun reset() { Look1Registry.reset() }
    // LP-32: the graph's SettingsViewModel lives in a store this test clears, and the app's scope is cancelled after each test (the
    // project's settle pattern), so no collector or storage job outlives the test in the shared Robolectric sandbox.
    private val vmStore = androidx.lifecycle.ViewModelStore()
    private fun look2SettingsVm(app: RiyoApplication): SettingsViewModel = androidx.lifecycle.ViewModelProvider(vmStore,
        androidx.lifecycle.viewmodel.viewModelFactory { initializer { SettingsViewModel(app.container) } })[SettingsViewModel::class.java]
    @org.junit.After fun settle() {
        vmStore.clear()
        runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        Thread.sleep(600)
    }

    private fun destinations(g: NavGraph): List<NavDestination> = g.flatMap { if (it is NavGraph) destinations(it) else listOf(it) }

    private fun graphRoutes(): List<String> {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val controller = NavHostController(app).apply { navigatorProvider.addNavigator(ComposeNavigator()); navigatorProvider.addNavigator(DialogNavigator()) }
        val g = controller.createGraph(startDestination = Routes.HOME) { riyoGraph(Nav(controller), look2SettingsVm(app), true) }
        return destinations(g).map { it.route!! }
    }

    /** The expected domain of every Look 1 route, written out (N-3). */
    private val expected: Map<String, RiyoDomain> = buildMap {
        listOf(Routes.LIO, Routes.LIO_COLLECTION, Routes.LIO_LEFT_OUT, Routes.LIO_PERIOD, Routes.MIRROR, Routes.LIO_SETTINGS).forEach { put(it, RiyoDomain.LIO) }
        listOf(Routes.RIO, Routes.PEOPLE, Routes.PERSON, Routes.RIO_DATES, Routes.RIO_PEOPLE, Routes.RIO_ADD_SOMEONE).forEach { put(it, RiyoDomain.RIO) }
        listOf(Routes.RIO_CIRCLES, Routes.RIO_CIRCLE).forEach { put(it, RiyoDomain.TODAY) } // Master's Q-N2 (a)
        listOf(Routes.MIO, Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.MIO_RECORD, Routes.MIO_ADD, Routes.MIO_PAYMENT, Routes.MIO_EDIT).forEach { put(it, RiyoDomain.MIO) }
        listOf(Routes.ACCESS, Routes.ME, Routes.PROFILE, Routes.SETTINGS, Routes.SETTINGS_SECTION, Routes.PRIVACY, Routes.DIAGNOSTICS, Routes.MODES,
            Routes.CONTACTS_ONLY_PEOPLE, Routes.APPS, Routes.LEARNING).forEach { put(it, RiyoDomain.SHARED) }
    }

    /** Routes whose domain differs from the rule; empty when the given mapping is right. */
    private fun walkErrors(routes: List<String>, domain: (String?) -> RiyoDomain): List<String> = routes.mapNotNull { r ->
        val want = expected[r] ?: RiyoDomain.TODAY
        if (domain(r) != want) "$r: ${domain(r)}, expected $want" else null
    }

    @Test fun theWalk_everyDestinationHasItsDomain() {
        val routes = graphRoutes()
        assertTrue("the graph is read (${routes.size} destinations)", routes.size > 60)
        assertEquals("every Look 1 route is in the written table", LOOK1_ROUTES, expected.keys)
        assertEquals(emptyList<String>(), walkErrors(routes, ::domainFor))
        routes.filter { it !in LOOK1_ROUTES }.forEach { assertEquals("$it is TODAY", RiyoDomain.TODAY, domainFor(it)) }
        routes.filter { it.startsWith("dio/") }.forEach { assertEquals(RiyoDomain.TODAY, domainFor(it)) }
        assertEquals(RiyoDomain.TODAY, domainFor(null))
        // Every Look 1 route is non-TODAY except the two circles routes (Q-N2 (a)), which still show the Rio bar.
        (LOOK1_ROUTES - Routes.RIO_CIRCLES - Routes.RIO_CIRCLE).forEach { assertFalse("$it", domainFor(it) == RiyoDomain.TODAY) }
        listOf(Routes.RIO_CIRCLES, Routes.RIO_CIRCLE).forEach { assertEquals(Routes.RIO, barTabFor(it)) }
        println("Look2 L2-T7 walk: ${routes.size} destinations, ${routes.count { domainFor(it) != RiyoDomain.TODAY }} with a domain")
    }

    @Test fun d26_eachDomainsSecondTextAndChevron_isTheNamedRole() {
        fun check(dark: Boolean) {
            val l = if (dark) Look1DarkRiyoColors else Look1LightRiyoColors
            assertNull(riyoDomainColors(RiyoDomain.TODAY, dark))
            riyoDomainColors(RiyoDomain.LIO, dark)!!.let { assertEquals(l.textSecondary, it.secondText); assertEquals(l.textSecondary, it.chevron) }
            riyoDomainColors(RiyoDomain.RIO, dark)!!.let { assertEquals(if (dark) l.textSecondary else l.textMuted, it.secondText); assertEquals(l.olive, it.chevron) }
            riyoDomainColors(RiyoDomain.MIO, dark)!!.let { assertEquals(if (dark) l.olive else l.textMuted, it.secondText); assertEquals(l.olive, it.chevron) }
            riyoDomainColors(RiyoDomain.SHARED, dark)!!.let { assertEquals(if (dark) l.olive else l.textMuted, it.secondText); assertEquals(l.olive, it.chevron) }
        }
        check(false); check(true)
        // The values themselves (sheet R10 section 3.4's table), written here.
        assertEquals(Color(0xFF76604F), riyoDomainColors(RiyoDomain.RIO, false)!!.secondText)
        assertEquals(Color(0xFFC4AE9C), riyoDomainColors(RiyoDomain.RIO, true)!!.secondText)
        assertEquals(Color(0xFFC3B2A4), riyoDomainColors(RiyoDomain.MIO, true)!!.secondText)
        assertEquals(Color(0xFF7A6C64), riyoDomainColors(RiyoDomain.SHARED, false)!!.chevron)
        assertFalse("light: no shared second text is olive", lightSharedSecondIsOlive { d, dark -> riyoDomainColors(d, dark) })
    }

    private fun lightSharedSecondIsOlive(colors: (RiyoDomain, Boolean) -> com.riyo.app.ui.theme.RiyoDomainColors?) =
        colors(RiyoDomain.SHARED, false)!!.secondText == Look1LightRiyoColors.olive

    @Test fun e04_lioKeepsItsCardEdge() {
        val look = Look2Source.src("ui/lio/LioLook.kt")
        assertTrue(look.contains("cardEdge = Color(0xFFF1DCC8)")); assertTrue(look.contains("cardEdge = Color(0xFF3A2A20)"))
    }

    @Test fun noColourLiteral_inTheDomainLook() {
        assertFalse(Look2Source.src("ui/theme/RiyoDomainLook.kt").contains("Color(0x"))
    }

    @Test fun theMetricsAreSheetR10Section4_3s() {
        assertNull(RiyoMetricsFor(RiyoDomain.TODAY))
        val l = RiyoDomainMetrics.LIO; val r = RiyoDomainMetrics.RIO; val m = RiyoDomainMetrics.MIO; val s = RiyoDomainMetrics.SHARED
        assertEquals(listOf(16.dp, 16.dp, 16.dp, 16.dp), listOf(l.gutter, r.gutter, m.gutter, s.gutter))
        assertEquals(listOf(14.dp, 16.dp, 14.dp, 12.dp), listOf(l.blockGap, r.blockGap, m.blockGap, s.blockGap))
        assertEquals(26.sp, l.tabTitle!!.fontSize); assertEquals(24.sp, r.tabTitle!!.fontSize); assertEquals(26.sp, m.tabTitle!!.fontSize); assertNull(s.tabTitle)
        assertEquals(listOf(18.sp, 19.sp, 20.sp, 19.sp), listOf(l, r, m, s).map { it.topBarTitle.fontSize })
        assertEquals(listOf(false, true, true, true), listOf(l, r, m, s).map { it.topBarCentred })
        assertEquals(listOf(56.dp, 52.dp, 48.dp, 56.dp), listOf(l, r, m, s).map { it.topBarMinHeight })
        assertEquals(listOf(22.dp, 22.dp, 24.dp, 22.dp), listOf(l, r, m, s).map { it.topBarIcon })
        assertEquals(listOf(44.dp, 44.dp, 44.dp, 48.dp), listOf(l, r, m, s).map { it.topBarIconBox })
        assertEquals(listOf(18.sp, 15.sp, 17.sp, 16.sp), listOf(l, r, m, s).map { it.sectionTitle.fontSize })
        assertEquals("the shared section title: start 16, top 6 (the preview's LiveScreens.kt:505-507)", listOf(16.dp, 6.dp), listOf(s.sectionTitleStart, s.sectionTitleTop))
        assertEquals(listOf(48.dp, 48.dp, 50.dp, 48.dp), listOf(l, r, m, s).map { it.mainButtonHeight })
        assertEquals(listOf(34.dp, 36.dp, 40.dp, 40.dp), listOf(l, r, m, s).map { it.chipMinHeight })
        assertEquals(listOf(44.dp, 46.dp, 56.dp, 48.dp), listOf(l, r, m, s).map { it.fieldMinHeight })
        assertEquals(listOf(16.dp, 16.dp, 16.dp, 16.dp), listOf(l, r, m, s).map { it.cardCorner })
        assertEquals(listOf(56.dp, 56.dp, 56.dp, 56.dp), listOf(l, r, m, s).map { it.rowMinHeight })
        assertEquals(listOf(12.dp to 14.dp, 10.dp to 14.dp, 12.dp to 0.dp, 8.dp to 14.dp), listOf(l, r, m, s).map { it.rowPadVertical to it.rowPadHorizontal })
        assertEquals(listOf(42.dp to 25.dp, 40.dp to 23.dp, 44.dp to 26.dp, 44.dp to 26.dp), listOf(l, r, m, s).map { it.switchWidth to it.switchHeight })
        assertEquals(listOf(48.dp, 48.dp, 48.dp, 48.dp), listOf(l, r, m, s).map { it.minTouch })
        assertNull("the shared pages' cards have no shadow", s.cardShadow)
        assertEquals(2, l.cardShadow!!.layers(false).size); assertEquals(1, l.cardShadow!!.layers(true).size)
        assertEquals(Look1LightRiyoColors.brown, l.cardShadow!!.tint(false))
    }

    /**
     * C-27 (E-01, E-02): on Look 1 files no gutter or block gap is read straight from RiyoSpacing any more; each read goes through
     * the domain's metrics with today's value as the TODAY fallback (`RiyoDomainLook.metrics?.gutter ?: RiyoSpacing.gutter`).
     */
    internal fun bareGutterReads(text: String): Int = Regex("""(?<!\?: )RiyoSpacing\.gutter""").findAll(Look2Source.code(text)).count()

    @Test fun c27_everyLook1GutterRead_goesThroughTheMetrics() {
        val files = listOf("ui/lio/LioScreen.kt", "ui/lio/LioCentrePages.kt", "ui/lio/MomentCapture.kt", "ui/people/PeopleScreen.kt",
            "ui/people/BirthdaysAndDatesScreen.kt", "ui/people/RioPeopleSearch.kt", "ui/people/RioPeople.kt")
        files.forEach { f -> assertEquals("$f reads RiyoSpacing.gutter bare", 0, bareGutterReads(Look2Source.src(f))) }
    }

    // ------------------------------------------------------------------ negative controls

    @Test fun control_aDomainForThatMapsSettingsToRio_failsTheWalk() {
        val doctored: (String?) -> RiyoDomain = { r -> if (r == Routes.SETTINGS) RiyoDomain.RIO else domainFor(r) }
        assertEquals(1, walkErrors(listOf(Routes.SETTINGS, Routes.LIO), doctored).size)
    }

    @Test fun control_aDomainForThatMapsCirclesToRio_failsTheWalk() {
        val doctored: (String?) -> RiyoDomain = { r -> if (r == Routes.RIO_CIRCLES) RiyoDomain.RIO else domainFor(r) }
        assertEquals(1, walkErrors(listOf(Routes.RIO_CIRCLES, Routes.RIO_CIRCLE), doctored).size)
    }

    @Test fun control_sharedLightSecondTextOlive_fails() {
        assertTrue(lightSharedSecondIsOlive { d, dark ->
            if (d == RiyoDomain.SHARED && !dark) com.riyo.app.ui.theme.RiyoDomainColors(Look1LightRiyoColors.olive, Look1LightRiyoColors.olive) else riyoDomainColors(d, dark)
        })
    }

    @Test fun control_aPlanted20dpGutterAtOneSite_fails() {
        val t = Look2Source.src("ui/lio/LioScreen.kt")
        assertEquals(1, bareGutterReads(t + "\nprivate val planted = Modifier.padding(horizontal = RiyoSpacing.gutter)\n"))
    }
}

/** L2-T7, composed half: at every destination of N3 layer 2's sample, the destination probe carries its route's domain; frozen pages none. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2DomainLookUiTest {
    val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:org.junit.Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)

    @Test fun everyComposedDestination_carriesItsDomain() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        try {
            com.riyo.app.look1.Look1App.start(compose, dark = false)
            for (r in com.riyo.app.look1.Look1App.look1Sample()) {
                com.riyo.app.look1.Look1App.open(compose, r) { com.riyo.app.look1.Look1App.look1Shown(compose) }
                val probe = compose.probes(com.riyo.app.ui.theme.RiyoProbeSite.DESTINATION).single()
                assertEquals("$r: its domain", domainFor(Look2Routes.patternOf(r)), probe.config.getOrNull(com.riyo.app.ui.theme.RiyoDomainKey))
                com.riyo.app.look1.Look1App.open(compose, Routes.HISTORY) { com.riyo.app.look1.Look1App.frozenShown(compose) }
                assertTrue("a frozen page has no destination probe, so LocalRiyoDomain is TODAY there",
                    compose.probes(com.riyo.app.ui.theme.RiyoProbeSite.DESTINATION).isEmpty())
            }
        } finally { com.riyo.app.ui.design.RiyoAmbient.enabled = true }
    }
}
