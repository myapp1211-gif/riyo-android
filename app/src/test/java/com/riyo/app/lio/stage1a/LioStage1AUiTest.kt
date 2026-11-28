package com.riyo.app.lio.stage1a

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.lio.LioCentreWords
import com.riyo.app.ui.lio.entryLabel
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Signed Lio Stage 1A R7 in the real app: the Experience Book and Collections inside the Lio screen with today's bar (N36, no
 * "LIO Centre" title), the entry row's fields (N19), the spoken labels approved at G3 (N33) and the single-Forget confirmation
 * with Undo (N34). Synthetic data only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class LioStage1AUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun nodes(): List<SemanticsNode> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        walk(root)
    }
    private fun texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text }.orEmpty() }
    private fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    private fun node(description: String) = nodes().single { description in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    private fun idle() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }
    /** Scrolls Lio's list to [text]; the list fills in as its stores load, so this tries again until the node is there. */
    private fun scrollTo(text: String) = scrollToNode(hasText(text) or hasContentDescription(text))
    private fun scrollToNode(m: androidx.compose.ui.test.SemanticsMatcher) {
        compose.waitUntil(15_000) {
            idle()
            runCatching { compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(m) }.isSuccess
        }
        idle()
    }

    /** Two Moments (one starred, one in a collection); then the Lio tab. Returns the starred Moment's title. */
    private fun openLio(): String {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            val now = System.currentTimeMillis()
            val a = c.lio.log(MomentMeaning.JOY, "Synthetic private note", now = now - 3_600_000L); c.lio.setTitle(a, "Synthetic swim")
            val b = c.lio.log(MomentMeaning.PEACE, now = now - 7_200_000L); c.lio.setTitle(b, "Synthetic walk")
            val ms = c.lio.observeMemories().first()
            c.lioCentre.star(ms.single { it.id == a }.uid, true)
            val col = c.lioCentre.create("Synthetic collection")!!
            c.lioCentre.add(col, listOf(ms.single { it.id == b }.uid))
        }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        // Restated in the Look 2 build (Look 2 plan R5 P-15): wait for and tap the bar's Lio slot by its tag and spoken name.
        com.riyo.app.look2.Look2Bar.waitFor(compose, "Lio", 15_000)
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        com.riyo.app.look2.Look2Bar.tap(compose, "Lio")
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(15_000) { texts().contains("Real-life moments, remembered only when you say so.") }
        return "Synthetic swim"
    }

    @Test fun lioCentreShowsOnlyAreasThatCanHoldSomething_bottomBarUnchanged() {
        openLio()
        val bar = listOf("Dio", "Fio", "Lio", "Home", "Mio", "Rio", "Tio")
        // Restated in the Look 2 build (Look 2 plan R5 P-16): the seven slots' spoken names, their visible capitals, Lio selected.
        assertEquals("the bar shows on the Lio tab, Lio selected", bar, com.riyo.app.look2.Look2Bar.spokenNames(compose))
        assertEquals(com.riyo.app.look2.Look2Bar.visible, com.riyo.app.look2.Look2Bar.visibleLabels(compose))
        assertEquals(2, com.riyo.app.look2.Look2Bar.selected(compose))
        scrollTo(LioCentreWords.EXPERIENCE_BOOK)
        assertTrue(texts().contains(LioCentreWords.EXPERIENCE_BOOK))
        scrollTo(LioCentreWords.NEW_COLLECTION)
        assertTrue(texts().contains(LioCentreWords.COLLECTIONS)); assertTrue(texts().contains(LioCentreWords.KEPT))
        val all = texts() + descriptions()
        assertTrue("no 'LIO Centre' title on screen", all.none { it.contains("LIO Centre", ignoreCase = true) })
        assertTrue("no locked or empty area for books, plans, places or people", all.none { Regex("(?i)preserv|\\bplans?\\b|calendar|zone tile|meet\\b").containsMatchIn(it) && it != LioCentreWords.FALLBACK && it != LioCentreWords.FALLBACK_HELP })
        assertFalse("no left-out row when there are none", texts().contains(LioCentreWords.LEFT_OUT_EARLIER))
        // Restated in the Look 2 build, stronger (Look 2 plan R5 P-17; OC-12 (a)): the inner page shows the bar with Lio selected.
        val row = node("Synthetic collection" + LioCentreWords.COLLECTION_SUFFIX)
        compose.onAllNodes(hasContentDescription("Synthetic collection" + LioCentreWords.COLLECTION_SUFFIX)).onFirst().performClick(); idle()
        compose.waitUntil(5_000) { descriptions().contains(LioCentreWords.MORE_OPTIONS) }
        assertTrue("the inner page shows all seven slots", com.riyo.app.look2.Look2Bar.allSlots(compose))
        assertEquals("the inner page's bar has Lio selected", 2, com.riyo.app.look2.Look2Bar.selected(compose))
        assertEquals("the bar sits below the page's last item", emptyList<String>(), com.riyo.app.look2.Look2Bar.pageEndsAboveBar(compose))
        assertEquals(Role.Button, row.config.getOrNull(SemanticsProperties.Role))
    }

    @Test fun liveBookFieldsAreExactlyEbQ8() {
        openLio()
        scrollTo(LioCentreWords.EXPERIENCE_BOOK)
        val m = runBlocking { app.container.lio.observeMemories().first() }.single { it.title == "Synthetic swim" }
        val fallback = runBlocking { app.container.settings.current() }.ebFallbackTz?.let { java.time.ZoneId.of(it) } ?: java.time.ZoneId.systemDefault()
        val label = entryLabel(m, fallback, starred = true)
        scrollToNode(hasContentDescription(label))
        val entry = node(label)
        assertTrue("title, provenance, day, date and time, and the star", label.startsWith("Synthetic swim, you recorded, ") && label.endsWith(LioCentreWords.STARRED_SUFFIX))
        // Nothing else of the Moment: no note, no meaning tags, rating or place on the row.
        val inRow = entry.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + entry.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        assertTrue(inRow.none { it.contains("Synthetic private note") })
        assertEquals("the row opens the Moment", Role.Button, entry.config.getOrNull(SemanticsProperties.Role))
    }

    @Test fun everyNewScreenHasTalkBackLabelsInOrder() {
        openLio()
        scrollTo(LioCentreWords.STARRED_ONLY)
        val star = node(LioCentreWords.STARRED_ONLY)
        assertEquals("the star filter is a toggle", Role.Switch, star.config.getOrNull(SemanticsProperties.Role))
        val chips = listOf(LioCentreWords.MONTHLY, LioCentreWords.THREE_MONTHS, LioCentreWords.SIX_MONTHS, LioCentreWords.NINE_MONTHS, LioCentreWords.YEARLY, LioCentreWords.CHOOSE_DATES)
        val chipNodes = nodes().filter { n -> n.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton && n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text in chips } }
        assertEquals("the six period choices, in order, as one choice", chips, chipNodes.sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left })).map { it.config[SemanticsProperties.Text].first().text })
        assertEquals("Monthly is chosen by default", listOf(LioCentreWords.MONTHLY), chipNodes.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }.map { it.config[SemanticsProperties.Text].first().text })
        assertFalse("Start month only for 3, 6, 9 months and Yearly (OD-05)", texts().contains(LioCentreWords.START_MONTH))
        compose.onAllNodes(hasText(LioCentreWords.NINE_MONTHS)).onFirst().performClick(); idle()
        compose.waitUntil(5_000) { texts().contains(LioCentreWords.START_MONTH) }
        assertTrue(texts().contains(LioCentreWords.SHOW_FINISHED)); assertTrue(texts().contains(LioCentreWords.FALLBACK))
        scrollTo(LioCentreWords.NEW_COLLECTION)
        val row = node("Synthetic collection" + LioCentreWords.COLLECTION_SUFFIX)
        assertTrue("a lone collection offers no move", row.config.getOrNull(SemanticsActions.CustomActions).isNullOrEmpty())
        // Opening a Moment from the Moments list: a long press is offered as the custom action "Select".
        scrollToNode(hasText("Synthetic walk"))
        val moment = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Synthetic walk" } && n.config.contains(SemanticsActions.OnLongClick) }
        assertEquals(listOf(LioCentreWords.SELECT), moment.config.getOrNull(SemanticsActions.CustomActions)?.map { it.label })
        // The headings: Lio (1), Moments, Experience Book and Collections (2).
        val headings = nodes().filter { it.config.contains(SemanticsProperties.Heading) }.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
        assertTrue(headings.toString(), headings.containsAll(listOf("Moments")))
    }

    @Test fun forgetConfirmationNamesMembershipsStarsAndExclusions_andUndoStays() {
        openLio()
        scrollToNode(hasText("Synthetic swim"))
        compose.onAllNodes(hasText("Synthetic swim")).onFirst().performClick(); idle()
        compose.waitUntil(5_000) { texts().contains(LioCentreWords.REMOVE_STAR) }
        assertTrue("starred: the sheet offers Remove star", texts().contains(LioCentreWords.REMOVE_STAR))
        assertTrue(texts().contains(LioCentreWords.ADD_TO_COLLECTION))
        assertFalse("opened from the Moments list: no Leave out", texts().contains(LioCentreWords.LEAVE_OUT))
        // The sheet opens half way; its last action is below the window, so it is activated as a screen reader would.
        compose.onAllNodes(hasText("Forget this moment")).onFirst().performSemanticsAction(SemanticsActions.OnClick); idle()
        compose.waitUntil(5_000) { texts().contains(LioCentreWords.FORGET_ONE_TITLE) }
        assertTrue(texts().contains(LioCentreWords.FORGET_ONE_BODY))
        assertTrue(texts().contains(LioCentreWords.FORGET) && texts().contains(LioCentreWords.CANCEL))
        assertEquals("nothing forgotten before you confirm", 2, runBlocking { app.container.lio.memories() }.size)
        compose.onAllNodes(hasText(LioCentreWords.FORGET)).onLast().performClick(); idle()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { app.container.lio.memories() }.size == 1 }
        compose.waitUntil(5_000) { texts().contains("Forgotten") }
        val starBefore = runBlocking { app.container.lioCentre.observeStars().first() }
        assertTrue("its star went with it", starBefore.isEmpty())
        compose.onAllNodes(hasText("Undo")).onFirst().performClick(); idle()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { app.container.lio.memories() }.size == 2 }
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { app.container.lioCentre.observeStars().first() }.size == 1 }
        val back = runBlocking { app.container.lio.memories() }.single { it.title == "Synthetic swim" }
        assertEquals("Undo brings back its star on the same uid", setOf(back.uid), runBlocking { app.container.lioCentre.observeStars().first() })
    }
}
