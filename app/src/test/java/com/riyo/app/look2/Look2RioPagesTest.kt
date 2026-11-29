package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.look1.Look1App
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.RioPeopleContent
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L2-T15 (OC-27 (a); Look 2 plan R5 section 4): people/{personId} is the person's full page with the sheet's words and order,
 * Back returns where it was opened, opening never unhides (Gate 7A), and after Remove the screen below shows
 * "{name} was removed from People" once, with nothing stored. L2-T16 (OC-23 (a)): one Add someone row at the top of People,
 * present while searching and on the empty page, no "+" and no foot button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2PersonPageSourceTest {
    private val screen get() = Look2Source.src("ui/people/PeopleScreen.kt")
    private val gate7a = Regex("openPerson[^\\n]*setHidden")
    private fun body(t: String) = t.substringAfter("private fun PersonPage(").substringBefore("\n}\n")

    @Test fun thePage_neverUnhides_andIsWhereThePersonRouteOpens() {
        assertFalse(gate7a.containsMatchIn(body(screen)))
        assertFalse("the page calls no setHidden at all", body(screen).contains("setHidden"))
        assertTrue(screen.contains("var open by remember { mutableStateOf(openPerson) }"))
        assertTrue(screen.contains("if (openPerson != null) {"))
        assertFalse("no person sheet is opened any more", screen.contains("ModalBottomSheet(onDismissRequest = { open = null })"))
        assertTrue("the removal words cross the pop in memory", Look2Source.src("ui/people/RioPeople.kt").contains("internal object RioPersonRemovedHandOff"))
    }

    @Test fun control_aDoctoredPageWithOpenPersonSetHidden_onOneLine_fails() {
        val doctored = screen.replace("private fun PersonPage(", "private fun PersonPage(\n    openPerson.also { vm.setHidden(it, false) }\n")
        assertTrue(gate7a.containsMatchIn(body(doctored)))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2PersonPageTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true }
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun texts() = compose.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap { r ->
        fun w(n: androidx.compose.ui.semantics.SemanticsNode): List<String> = (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap { w(it) }
        w(r)
    }

    @Test fun thePersonsPage_inTheRealApp_backAndRemove() {
        Look1App.start(compose, dark = false)
        val sample = Look1App.look1Sample()
        val person = runBlocking { app.container.people.observePeople().first().first() }
        Look1App.open(compose, sample.first { Look2Routes.patternOf(it) == Routes.PERSON }) { texts().contains("DAYS YOU REMEMBER") }
        assertTrue("the page's top bar names them", texts().count { it == person.name } >= 1)
        assertTrue("the bar shows with Rio selected", Look2Bar.allSlots(compose) && Look2Bar.selected(compose) == 5)
        assertEquals("opening never unhides", person.hidden, runBlocking { app.container.people.people().single { it.id == person.id }.hidden })
        compose.onNode(hasContentDescription("Back") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        // Look1App.open leaves the clock paused: let the page's exit transition run before reading the screen.
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        assertFalse("Back leaves the page", texts().contains("DAYS YOU REMEMBER"))
    }

    /** The removal words: handed to the screen below, shown there once, then cleared (nothing stored). */
    @Test fun theRemovalWords_crossThePop_andShowOnce() {
        Look1App.start(compose, dark = false)
        val person = runBlocking { app.container.people.observePeople().first().first() }
        Look2Bar.tap(compose, "Rio"); compose.mainClock.advanceTimeBy(1_500)
        compose.runOnIdle { com.riyo.app.ui.people.RioPersonRemovedHandOff.removed.value = person }
        compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
        assertTrue(texts().contains("${person.name} was removed from People"))
        assertEquals("shown once: the hand-off is cleared", null, com.riyo.app.ui.people.RioPersonRemovedHandOff.removed.value)
    }

    /** Negative control (plan R5, R1-L10): a test-only copy of the page that unhides on opening fails the same "still hidden" check. */
    @Test fun control_aPageThatUnhidesOnOpening_failsTheSameAssertion() {
        // One composition per test: the data is seeded without composing anything, then the planted page is the only content.
        com.riyo.app.look1.Look1Seed.seed()
        val p = runBlocking { app.container.people.observePeople().first().first().also { app.container.people.setHidden(it.id, true) } }
        compose.setContent {
            RiyoTheme(dark = false) {
                androidx.compose.runtime.LaunchedEffect(Unit) { app.container.people.setHidden(p.id, false) } // the planted fault
                PeopleScreen(Nav(rememberNavController()), openPerson = p.id)
            }
        }
        compose.waitForIdle()
        compose.waitUntil(10_000) { !runBlocking { app.container.people.people().single { it.id == p.id }.hidden } }
        assertFalse("the same 'still hidden' check fails on the planted copy", runBlocking { app.container.people.people().single { it.id == p.id }.hidden })
    }
}

/** L2-T16 (OC-23 (a)): People's one Add someone row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2AddSomeoneRowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var adds = 0

    private fun show(people: List<com.riyo.app.domain.people.Person>) {
        compose.setContent {
            RiyoTheme(dark = false) {
                com.riyo.app.ui.theme.RiyoDomainScope(com.riyo.app.ui.theme.RiyoDomain.RIO) {
                    RioPeopleContent(true, people, labelsOf = { emptyList() }, onBack = {}, onAddSomeone = { adds++ }, onOpen = {})
                }
            }
        }
        compose.waitForIdle()
    }

    private fun addControls() = compose.onAllNodes(hasClickAction() and (hasText("Add someone") or hasContentDescription("Add someone"))).fetchSemanticsNodes().size

    @Test fun oneRow_atTheTop_noPlus_noFoot_andItOpensAddSomeone() {
        show(com.riyo.app.rio.n03.N03Sample.people)
        assertEquals("one path", 1, addControls())
        compose.onNode(hasText("Add someone") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, adds)
        val row = compose.onNode(hasText("Add someone") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val search = compose.onNode(hasContentDescription(com.riyo.app.ui.people.RioSearchWords.FIELD), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the row sits above the search field, at the top", row.bottom <= search.top + 1)
    }

    @Test fun theRow_isOnTheEmptyPage_too() {
        show(emptyList())
        assertEquals(1, addControls())
        assertTrue(compose.onAllNodes(hasText("No one here yet")).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun control_aPlantedSecondAddSomeone_failsOnePath() {
        compose.setContent {
            RiyoTheme(dark = false) {
                androidx.compose.foundation.layout.Column {
                    RioPeopleContent(true, emptyList(), labelsOf = { emptyList() }, onBack = {}, onAddSomeone = {}, onOpen = {})
                    androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("Add someone") }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(2, addControls())
    }
}

/**
 * L2-T9 in the held state: the Lio top navigation is NOT built in this commit series, because the owner's Look 2 approval line
 * says "The form I keep needs its own build line" (OC-17 (a) keeps it for that line) and "What LIO-05 shows … I give in their
 * own line". So no LioTopNav, LioTopNavTiles, LioTopNavSegments, lioSegmentTrack, rowShown or LIO-05 route exists in src/main,
 * LioHero's signature is the base's, and the Stage 1A rows 27, 28 and 33 hold unchanged. These checks move with that build line.
 */
class Look2LioTopNavHeldTest {
    private val symbols = listOf("LioTopNav", "LioTopNavTiles", "LioTopNavSegments", "lioSegmentTrack", "rowShown", "LIO_CENTRE_ROUTE", "LIO_ZONE_ROUTE", "LIO_MEET_ROUTE")

    internal fun heldSymbols(files: List<Pair<String, String>>): List<String> = files.flatMap { (name, text) ->
        val c = Look2Source.code(text); symbols.filter { c.contains(it) }.map { "$name: $it" }
    }

    @Test fun noTileRowCode_andLioHerosSignatureIsTheBases() {
        val files = Look2Source.ktFiles().map { Look2Source.rel(it) to it.readText() }
        assertEquals(emptyList<String>(), heldSymbols(files))
        assertTrue(Look2Source.src("ui/lio/LioLook.kt").contains("internal fun LioHero(gutter: Dp, line: String) {"))
    }

    @Test fun control_aPlantedRowShownParameter_fails() {
        assertEquals(1, heldSymbols(listOf("LioLook.kt" to "internal fun LioHero(gutter: Dp, line: String, rowShown: Boolean) {")).size)
    }
}
