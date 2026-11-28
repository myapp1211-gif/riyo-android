package com.riyo.app.look1

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.LaunchRoute
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.Routes
import com.riyo.app.ui.theme.RiyoContentColorKey
import com.riyo.app.ui.theme.RiyoGroundKey
import com.riyo.app.ui.theme.RiyoLookKey
import com.riyo.app.ui.theme.RiyoProbeSite
import com.riyo.app.ui.theme.RiyoProbeSiteKey
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Reads the test-only probe (M3) at one site (re-check L-1: each site has its own marker). */
internal fun Look1Rule.probes(site: RiyoProbeSite): List<SemanticsNode> =
    onAllNodes(SemanticsMatcher.expectValue(RiyoProbeSiteKey, site), useUnmergedTree = true).fetchSemanticsNodes()

internal fun SemanticsNode.lookKey() = config.getOrNull(RiyoLookKey)
internal fun SemanticsNode.groundKey(): Color? = config.getOrNull(RiyoGroundKey)
internal fun SemanticsNode.contentKey(): Color? = config.getOrNull(RiyoContentColorKey)

/** The real RiyoApp after onboarding, seeded (plan N6 "Seeded data"); routes opened through LaunchRoute.pending (ui/RiyoApp.kt:209). */
internal object Look1App {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    fun start(rule: Look1Rule, dark: Boolean) {
        Look1Seed.seed()
        rule.setContent { RiyoTheme(dark = dark) { RiyoApp() } }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitUntil(30_000) { rule.onAllNodes(hasTestTag("nav-slot-0")).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Opens [route], then the recipe: wait (autoAdvance on), pause, advance 400 ms, idle. [ready] says the new page is shown. */
    fun open(rule: Look1Rule, route: String, ready: () -> Boolean) {
        rule.look1Resume()
        rule.runOnIdle { LaunchRoute.pending.value = route }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitUntil(60_000) { ready() }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    /** A Look 1 page is shown once exactly one destination probe is composed (the outgoing page has faded). */
    fun look1Shown(rule: Look1Rule) = rule.probes(RiyoProbeSite.DESTINATION).size == 1
    /** A frozen page is shown once no destination probe is left. */
    fun frozenShown(rule: Look1Rule) = rule.probes(RiyoProbeSite.DESTINATION).isEmpty()

    /** N3's composed sample, with ids from the seeded data (never a guessed literal). */
    fun look1Sample(): List<String> {
        val person = runBlocking { app.container.people.observePeople().first().first().id }
        val collection = runBlocking { app.container.lioCentre.create("Look 1 sample") }!!
        val period = com.riyo.app.domain.lio.ExperienceBook.current(java.time.LocalDate.now(), com.riyo.app.domain.lio.Cadence.MONTHLY, null, null).bookKey
        val debug = com.riyo.app.ui.dio.freeze.isDebuggableBuild(app)
        val circle = runBlocking {
            app.container.relationships.makeCircle("Look 1 sample")
            app.container.relationships.observeCircles().first().first().uid
        }
        // Restated in the MB-2 build (MB-2 phase 0 R5 F-20, under the owner's standing build delegation (Master's pin P-23 of the MB-2 plan)): the Mio
        // samples. loadDemoData seeds no subscription or AutoPay record, so one is made through the store, as the circle above is.
        val record = (runBlocking { app.container.mioRecurring.createByHand("Look 1 sample", 49_900L, com.riyo.app.domain.mio.recurring.RecurringInterval.MONTHLY, true,
            com.riyo.app.domain.mio.recurring.AutopayStatus.UNKNOWN, java.time.LocalDate.now()) } as com.riyo.app.data.repository.RecurringWrite.Ok).value.id
        return listOfNotNull(Routes.LIO, Routes.RIO, Routes.MIO, Routes.PEOPLE, Routes.person(person), Routes.RIO_DATES, Routes.RIO_PEOPLE, Routes.RIO_ADD_SOMEONE,
            Routes.RIO_CIRCLES, Routes.rioCircle(circle),
            Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.mioAdd(autopay = false), Routes.mioRecord(record, fromAutopay = false), Routes.mioPayment(record), Routes.mioEdit(record),
            Routes.lioCollection(collection), Routes.LIO_LEFT_OUT, Routes.lioPeriod(period), Routes.LIO_SETTINGS, Routes.MIRROR,
            Routes.ME, Routes.PROFILE, Routes.SETTINGS, "settings/NOTIFICATIONS", "settings/SYSTEM", "settings/PRIORITY", Routes.PRIVACY,
            if (debug) Routes.DIAGNOSTICS else null, Routes.MODES, Routes.CONTACTS_ONLY_PEOPLE, Routes.APPS, Routes.LEARNING, Routes.ACCESS)
    }

    /**
     * N3 layer 2 and N4 for one shown route. Look 1: the page's probe carries LOOK1, the Look 1 main text as content colour and
     * the Look 1 page colour as RiyoTheme.colors.background (the Look 1 set). Frozen: no destination probe (no RiyoLookScope is
     * composed). Both: the root Box's and the Scaffold's grounds (alpha 1 off the scene) and the Scaffold's content colour, read
     * at the NavHost's probe inside the Scaffold's Surface (re-check L-1), are the route's set's page colour and main text.
     */
    fun checkShown(rule: Look1Rule, route: String, look1: Boolean, dark: Boolean) {
        val set = com.riyo.app.ui.theme.riyoColorsFor(if (look1) com.riyo.app.ui.theme.RiyoLook.LOOK1 else com.riyo.app.ui.theme.RiyoLook.TODAY, dark)
        val dest = rule.probes(RiyoProbeSite.DESTINATION)
        if (look1) {
            org.junit.Assert.assertEquals("$route: one page probe", 1, dest.size)
            org.junit.Assert.assertEquals("$route: look", com.riyo.app.ui.theme.RiyoLook.LOOK1, dest.single().lookKey())
            org.junit.Assert.assertEquals("$route: page content colour", set.textPrimary, dest.single().contentKey())
            org.junit.Assert.assertEquals("$route: the page's RiyoTheme.colors is the Look 1 set", set.background, dest.single().groundKey())
        } else org.junit.Assert.assertTrue("$route: no RiyoLookScope on a frozen page", dest.isEmpty())
        org.junit.Assert.assertEquals("$route: root ground", set.background, rule.probes(RiyoProbeSite.ROOT).single().groundKey())
        org.junit.Assert.assertEquals("$route: Scaffold ground", set.background, rule.probes(RiyoProbeSite.SCAFFOLD).single().groundKey())
        org.junit.Assert.assertEquals("$route: Scaffold content colour (at the NavHost)", set.textPrimary, rule.probes(RiyoProbeSite.NAVHOST).single().contentKey())
    }

    /** Every route of both samples, alternating looks so each step proves the page changed (a stuck page fails, never passes). */
    fun walk(rule: Look1Rule, dark: Boolean): Pair<Int, Int> {
        val l = look1Sample(); val f = frozenSample()
        for (i in l.indices) {
            open(rule, l[i]) { look1Shown(rule) }; checkShown(rule, l[i], true, dark)
            val fr = f.getOrElse(i) { Routes.HISTORY }
            open(rule, fr) { frozenShown(rule) }; checkShown(rule, fr, false, dark)
        }
        for (i in l.size until f.size) { open(rule, Routes.SETTINGS) { look1Shown(rule) }; open(rule, f[i]) { frozenShown(rule) }; checkShown(rule, f[i], false, dark) }
        println("Look1 walk dark=$dark: ${l.size} Look 1 routes, ${f.size} frozen routes")
        return l.size to f.size
    }

    fun frozenSample(): List<String> = listOf(Routes.HISTORY, Routes.WORTH, Routes.LEDGER, Routes.LEARNED, Routes.notification(Look1Seed.firstNotificationId()),
        Routes.thread(Look1Seed.firstThreadId()), Routes.space("WORK"), Routes.SPIO_SIGNAL, Routes.CENTRE, Routes.BEHAVIOUR, Routes.TRIO_SETTINGS,
        Routes.SRIO_EXPERIMENTS, Routes.SRIO_NOTICED, com.riyo.app.ui.dio.DioRoutes.CLASSIC)
}
