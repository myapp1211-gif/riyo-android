package com.riyo.app.rio.circles

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.ReadFailingTestApplication
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.recordingUncaught
import com.riyo.app.ui.Nav
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.Routes
import com.riyo.app.ui.people.CIRCLES_ENTRY_TAG
import com.riyo.app.ui.people.CIRCLE_DELETE_ROW_TAG
import com.riyo.app.ui.people.CIRCLE_EMBLEM_TAG
import com.riyo.app.ui.people.CIRCLE_MOVE_ROW_TAG
import com.riyo.app.ui.people.CIRCLE_NAME_FIELD_TAG
import com.riyo.app.ui.people.CIRCLE_PICTURE_TAG
import com.riyo.app.ui.people.CircleNameSheet
import com.riyo.app.ui.people.CircleSearchResults
import com.riyo.app.ui.people.MAKE_CIRCLE_DRAWN_TAG
import com.riyo.app.ui.people.MOVE_CANCEL_DRAWN_TAG
import com.riyo.app.ui.people.MOVE_DONE_DRAWN_TAG
import com.riyo.app.ui.people.PEOPLE_SEARCH_FIELD_TAG
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.PersonCirclesSection
import com.riyo.app.ui.people.RioCircleCard
import com.riyo.app.ui.people.RioCircleEmptyCard
import com.riyo.app.ui.people.RioCircleMove
import com.riyo.app.ui.people.RioCircleScreen
import com.riyo.app.ui.people.RioCircleWords
import com.riyo.app.ui.people.RioCirclesEntry
import com.riyo.app.ui.people.RioCirclesOverflowList
import com.riyo.app.ui.people.RioCirclesScreen
import com.riyo.app.ui.people.RioPeopleScreen
import com.riyo.app.ui.people.SHOW_LIST_DRAWN_TAG
import com.riyo.app.ui.people.freePlaceTag
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Signed RIO Amendment A (circles), on screen (circles phase 0 R4, section 4, T-U1 to T-U18): the R5 RIO Circle card and its
 * RIO-01-NC state, the more-than-six list, RIO-05, RIO-06 with its picker, Rename, Move and Delete, the name sheet, the person page's
 * Circles part and its "Circles for {name}" sheet, the circle results in People search, the "Your circles" row (Q9 (a)), storage
 * failure, the Privacy Center paragraph, light and dark at large text, navigation and back, failed writes, and the owner's "48 dp
 * everywhere" tap areas. The words are the plan's section 6 (approved where marked, drafts otherwise). Made-up names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RioCirclesUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            RioCircleMove.moving.value = null
            com.riyo.app.TestDbIo.awaitIdle()
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    // ------------------------------------------------------------------ helpers

    private fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
    private fun nodes(unmerged: Boolean = false): List<SemanticsNode> = compose.onAllNodes(isRoot(), useUnmergedTree = unmerged).fetchSemanticsNodes().flatMap(::walk)
    private fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    private fun texts() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }
    private fun editable() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
    /** Clicks the one node [m] finds, scrolled into view first when it sits in a scrolling container. */
    private fun click(m: SemanticsMatcher) {
        val n = compose.onNode(m)
        runCatching { n.performScrollTo() }
        n.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }
    private fun spoken(description: String) = click(hasContentDescription(description))
    private fun tap(words: String) = click(hasText(words) and hasClickAction())
    /**
     * Closes the open bottom sheet the way Back does (its onDismissRequest), through the sheet's own dismiss action. A snackbar also
     * carries a dismiss action, so a node that shows one of the circle failure lines is never the one chosen.
     */
    private fun dismissSheet() {
        val snackbar = listOf(RioCircleWords.SAVE_FAILED, RioCircleWords.DELETE_FAILED)
            .map { hasText(it) or androidx.compose.ui.test.hasAnyDescendant(hasText(it)) }.reduce { a, b -> a or b }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss) and !snackbar).onFirst().performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
    }
    /** setContent may run once per test: every screen is shown through one host whose content is swapped. */
    private val content = mutableStateOf<Pair<Int, @Composable () -> Unit>?>(null)
    private var hosted = false
    private var generation = 0
    private fun show(body: @Composable () -> Unit) {
        // A fresh key each time, so a second screen starts with fresh state (a new NavHost and controller), never the last one's.
        val next = (generation++) to body
        if (!hosted) {
            content.value = next; hosted = true
            compose.setContent { content.value?.let { (g, b) -> androidx.compose.runtime.key(g) { b() } } }
        } else compose.runOnIdle { content.value = next }
        compose.waitForIdle()
    }
    private fun tag(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true)
    private fun has(t: String) = compose.onAllNodes(hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun isHeading(text: String) = nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true && it.config.contains(SemanticsProperties.Heading) }
    private fun waitFor(timeout: Long = 20_000, ok: () -> Boolean) = compose.waitUntil(timeout) { compose.waitForIdle(); ok() }

    private fun person(name: String, hidden: Boolean = false) = Person(id = name.hashCode().toLong().let { if (it < 0) -it else it }, name = name, uid = "p-$name", hidden = hidden)
    private fun circle(name: String, place: Int? = null, vararg members: Person) = RioCircle("uid-$name", name, place, members.map { it.uid }.toSet())

    private class Seeded(val people: Map<String, Person>, val circles: Map<String, RioCircle>)

    /** Seeds the test application's in-memory store (onboarding done; people, hidden ones, circles, members and places). */
    private fun seed(names: List<String>, hidden: Set<String> = emptySet(), circles: Map<String, List<String>> = emptyMap(), places: Map<String, Int> = emptyMap()): Seeded {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        return runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", LocalDate.of(1990, 1, 1))
            val now = System.currentTimeMillis()
            val ps = names.associateWith { n -> c.people.addPerson(Person(name = n), now).let { id -> c.people.people().single { it.id == id } } }
            hidden.forEach { c.people.setHidden(ps.getValue(it).id, true, now) }
            circles.forEach { (name, members) ->
                assertTrue(c.relationships.makeCircle(name))
                val uid = c.relationships.observeCircles().first().single { it.name == name }.uid
                members.forEach { assertTrue(c.relationships.addToCircle(uid, ps.getValue(it).uid)) }
                places[name]?.let { assertTrue(c.relationships.moveCircle(uid, it)) }
            }
            Seeded(c.people.people().associateBy { it.name }, c.relationships.observeCircles().first().associateBy { it.name })
        }
    }
    private fun storedCircles(): List<RioCircle> = runBlocking { app.container.relationships.observeCircles().first() }

    private lateinit var controller: NavHostController
    private fun route() = controller.currentBackStackEntry?.destination?.route

    /** The Rio routes the circles screens use, in a NavHost of their own (the app's registration is the Look 1 commit's). */
    private fun start(at: String = Routes.RIO, dark: Boolean = false) {
        show {
            RiyoTheme(dark = dark) {
                val ctl = rememberNavController()
                controller = ctl
                val nav = remember(ctl) { Nav(ctl) }
                NavHost(ctl, startDestination = at) {
                    composable(Routes.RIO) { PeopleScreen(nav, asTab = true) }
                    composable(Routes.RIO_PEOPLE) { RioPeopleScreen(nav) }
                    composable(Routes.RIO_CIRCLES) { RioCirclesScreen(nav) }
                    composable(Routes.RIO_CIRCLE, arguments = listOf(navArgument("circleUid") { type = NavType.StringType })) { e ->
                        RioCircleScreen(nav, e.arguments?.getString("circleUid").orEmpty())
                    }
                    composable(Routes.PERSON, arguments = listOf(navArgument("personId") { type = NavType.LongType })) { e ->
                        PeopleScreen(nav, openPerson = e.arguments?.getLong("personId"))
                    }
                }
            }
        }
        waitFor { texts().isNotEmpty() }
    }
    private fun go(to: String) { compose.runOnIdle { controller.navigate(to) }; waitFor { route() != null } }

    /** The card on its own, as RIO Home draws it (RioHomeCircles' arguments). */
    private fun card(circles: List<RioCircle>, people: List<Person>, dark: Boolean = false, moving: RioCircle? = null, target: Int? = null, fontScale: Float = 1f,
                     calls: MutableList<String> = mutableListOf()) {
        val ui = PeopleUi(loaded = true, people = people, circles = circles)
        show {
            RiyoTheme(dark = dark) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    Column {
                        RioCircleCard(dark, circles, ui::shownMembers, moving, target, onOpen = { calls += "open ${it.name}" }, onShowList = { calls += "list" },
                            onFreePlace = { calls += "free $it" }, onCancel = { calls += "cancel" }, onDone = { calls += "done" })
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    // ------------------------------------------------------------------ T-U1, T-U2 (RIO-13, RIO-01-NC)

    @Test fun t_u1_rioHome_withNobodyAndNoCircle_showsNoCircleCard() {
        seed(emptyList())
        start()
        waitFor { texts().contains("People in your life") }
        assertFalse(has(CIRCLE_PICTURE_TAG)); assertFalse(has(CIRCLE_EMBLEM_TAG)); assertFalse(has(CIRCLES_ENTRY_TAG))
        assertFalse(texts().contains(RioCircleWords.MAKE_A_CIRCLE))
    }

    @Test fun t_u2_peopleButNoCircle_theEmblemAndMakeACircle_noArcs_noRioCircleLabel_andMakeACircleOpensTheNameSheet() {
        seed(listOf("Amma"))
        start()
        waitFor { has(CIRCLE_EMBLEM_TAG) }
        assertTrue(texts().contains(RioCircleWords.MAKE_A_CIRCLE))
        assertFalse("no arcs: no picture", has(CIRCLE_PICTURE_TAG))
        assertFalse("R4.3 RIO-01-NC: no visible RIO Circle label", texts().contains(RioCircleWords.RIO_CIRCLE))
        assertTrue("the emblem is hidden from screen readers", descriptions().none { it.contains(RioCircleWords.RIO_CIRCLE) })
        tap(RioCircleWords.MAKE_A_CIRCLE)
        waitFor { has(CIRCLE_NAME_FIELD_TAG) }
        assertTrue("the sheet's title", isHeading(RioCircleWords.MAKE_A_CIRCLE))
    }

    // ------------------------------------------------------------------ T-U3, T-U4, T-U5 (the R5 card; C-Q5; more than six)

    @Test fun t_u3_oneToSixCircles_thePicture_theCaption_showAsAList_marksAToZInFocusOrder_theGroupLabelExact() {
        val bela = person("Bela"); val ivo = person("Ivo")
        val circles = listOf(circle("Relatives", null, bela), circle("Family", null, bela), circle("My Love", null, ivo), circle("Colleagues"), circle("Friends"))
        val calls = mutableListOf<String>()
        card(circles, listOf(bela, ivo), calls = calls)
        assertTrue(has(CIRCLE_PICTURE_TAG))
        assertTrue(texts().contains(RioCircleWords.PLACED_A_TO_Z)); assertTrue(texts().contains(RioCircleWords.SHOW_AS_A_LIST))
        assertTrue("the picture's one label", descriptions().contains(
            "RIO Circle picture. Circles A to Z: Colleagues, Family, Friends, My Love, Relatives. Position and arc mean nothing."))
        val marks = nodes().filter { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("rio-circle-mark-") == true }
        val order = marks.sortedBy { it.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f }
            .map { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().first().substringBefore(".") }
        assertEquals("focus order A to Z, whatever the places", listOf("Colleagues", "Family", "Friends", "My Love", "Relatives"), order)
        assertTrue(descriptions().contains("My Love. Shows Ivo. Opens its people, A to Z."))
        assertTrue(descriptions().contains("Colleagues. Opens its people, A to Z."))
        tap(RioCircleWords.SHOW_AS_A_LIST); spoken("My Love. Shows Ivo. Opens its people, A to Z.")
        assertEquals(listOf("list", "open My Love"), calls)
    }

    @Test fun t_u4_theCQ5Frame_aHiddenMemberNeverCounts_andThePlusIsSpokenWhereDrawn() {
        val bela = person("Bela"); val cato = person("Cato"); val gale = person("Gale", hidden = true); val devi = person("Devi")
        card(listOf(circle("Family", null, bela, cato, gale), circle("Friends", null, bela, cato, devi)), listOf(bela, cato, gale, devi))
        assertTrue("B and C, no +", descriptions().contains("Family. Shows Bela and Cato. Opens its people, A to Z."))
        assertTrue(descriptions().contains("Friends. Shows Bela and Cato, and more people. Opens its people, A to Z."))
        assertFalse("the hidden member is never named", (descriptions() + texts()).any { it.contains("Gale") })
        assertFalse("no number anywhere", (texts() + descriptions()).any { s -> s.any(Char::isDigit) })
    }

    @Test fun t_u5_moreThanSix_thePlainListWithTheApprovedSentence() {
        val circles = (1..7).map { RioCircle("uid-$it", "Circle ${('A' + it)}", null, emptySet()) }
        val ui = PeopleUi(loaded = true, people = listOf(person("Amma")), circles = circles)
        show { RiyoTheme(dark = false) { RioCirclesOverflowList(ui) { } } }
        compose.waitForIdle()
        assertTrue(texts().contains(RioCircleWords.MORE_THAN_PLACES)); assertTrue(isHeading(RioCircleWords.YOUR_CIRCLES))
        assertFalse(has(CIRCLE_PICTURE_TAG))
        assertEquals("rows A to Z", circles.map { "${it.name}. Opens its people, A to Z." }, descriptions().filter { it.endsWith("Opens its people, A to Z.") })
    }

    // ------------------------------------------------------------------ T-U6 (move, Q-06 a)

    @Test fun t_u6_move_fromOneCircle_toRioHomeInMoveMode_aFreePlaceThenDoneSavesIt_cancelSavesNothing_andWithSixTakenNotAvailable() {
        val s = seed(listOf("Bela"), circles = mapOf("Family" to listOf("Bela"), "Friends" to emptyList()))
        val family = s.circles.getValue("Family")
        start()
        go(Routes.rioCircle(family.uid))
        waitFor { texts().contains(RioCircleWords.MOVE_LINE) }
        compose.onNode(hasTestTag(CIRCLE_MOVE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { route() == Routes.RIO && has(freePlaceTag(6)) }
        assertTrue(texts().contains(RioCircleWords.moving("Family"))); assertTrue(texts().contains(RioCircleWords.MOVE_BAR_LINE))
        assertFalse("no list link in move mode", texts().contains(RioCircleWords.SHOW_AS_A_LIST))
        tap(RioCircleWords.CANCEL)
        waitFor { !has(freePlaceTag(6)) }
        assertEquals("Cancel saves nothing", null, storedCircles().single { it.name == "Family" }.place)
        RioCircleMove.moving.value = family.uid
        waitFor { has(freePlaceTag(6)) }
        click(hasTestTag(freePlaceTag(6)))
        tap(RioCircleWords.DONE)
        waitFor { storedCircles().single { it.name == "Family" }.place != null }
        assertEquals("Done saves the place tapped", 6, storedCircles().single { it.name == "Family" }.place)
        waitFor { texts().contains(RioCircleWords.PLACED_WHERE_YOU_PUT_THEM) }
        // Six places taken: Move shows the approved line and does nothing.
        runBlocking { listOf("A1", "A2", "A3", "A4").forEach { assertTrue(app.container.relationships.makeCircle(it)) } }
        go(Routes.rioCircle(family.uid))
        waitFor { texts().contains(RioCircleWords.NOT_AVAILABLE) }
        assertFalse(texts().contains(RioCircleWords.MOVE_LINE))
    }

    // ------------------------------------------------------------------ T-U7 (RIO-05)

    @Test fun t_u7_theCirclesList_rowsAToZ_withShownMembersAToZ_noNumberAnywhere() {
        seed(listOf("Cato", "Bela", "Gale"), hidden = setOf("Gale"), circles = mapOf("Relatives" to listOf("Gale", "Cato"), "Family" to listOf("Cato", "Bela", "Gale"), "Aunts" to emptyList()))
        start()
        go(Routes.RIO_CIRCLES)
        waitFor { texts().contains(RioCircleWords.ONLY_FOR_ORGANISING) }
        assertTrue(isHeading(RioCircleWords.CIRCLES)); assertTrue(isHeading(RioCircleWords.YOUR_CIRCLES)); assertTrue(texts().contains(RioCircleWords.LIST_FOOT))
        assertEquals(listOf("Aunts. Opens its people, A to Z.", "Family, Bela, Cato. Opens its people, A to Z.", "Relatives, Cato. Opens its people, A to Z."),
            descriptions().filter { it.endsWith("Opens its people, A to Z.") })
        assertTrue("the + is read Make a circle", descriptions().contains(RioCircleWords.MAKE_A_CIRCLE))
        assertFalse("no number anywhere", (texts() + descriptions()).any { s -> s.any(Char::isDigit) })
        assertFalse((texts() + descriptions()).any { it.contains("Gale") })
    }

    // ------------------------------------------------------------------ T-U8 (RIO-06, the picker, the delete confirmation)

    @Test fun t_u8_oneCircle_membersAToZ_thePickerListsVisiblePeopleOnly_eachTickOneRow_aHiddenMemberSurvives_deleteKeepAndDelete() {
        val s = seed(listOf("Cato", "Bela", "Gale", "Devi"), hidden = setOf("Gale"), circles = mapOf("Family" to listOf("Cato", "Bela", "Gale")))
        val family = s.circles.getValue("Family")
        start()
        go(Routes.rioCircle(family.uid))
        waitFor { texts().contains(RioCircleWords.peopleIn("Family")) }
        assertEquals("members A to Z, hidden left out", listOf("Bela. Opens Bela's page.", "Cato. Opens Cato's page."), descriptions().filter { it.endsWith("'s page.") })
        assertTrue(texts().contains(RioCircleWords.LISTED_A_TO_Z))
        tap(RioCircleWords.ADD_OR_REMOVE)
        waitFor { texts().contains(RioCircleWords.whoIsIn("Family")) }
        assertTrue(texts().contains(RioCircleWords.PICKER_LINE))
        assertFalse("the picker lists visible people only", texts().contains("Gale"))
        assertTrue(texts().containsAll(listOf("Bela", "Cato", "Devi")))
        val before = storedCircles().single().memberUids
        compose.onNode(hasText("Devi") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { storedCircles().single().memberUids != before }
        assertEquals("one membership written", before + s.people.getValue("Devi").uid, storedCircles().single().memberUids)
        compose.onNode(hasText("Bela") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { s.people.getValue("Bela").uid !in storedCircles().single().memberUids }
        assertTrue("the hidden member survives", s.people.getValue("Gale").uid in storedCircles().single().memberUids)
        tap(RioCircleWords.DONE)
        waitFor { !texts().contains(RioCircleWords.PICKER_LINE) }
        compose.onNode(hasTestTag(CIRCLE_DELETE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { texts().contains(RioCircleWords.deleteTitle("Family")) }
        tap(RioCircleWords.KEEP)
        waitFor { !texts().contains(RioCircleWords.deleteTitle("Family")) }
        assertEquals("Keep keeps it", 1, storedCircles().filter { it.name == "Family" }.count())
        compose.onNode(hasTestTag(CIRCLE_DELETE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { texts().contains(RioCircleWords.deleteTitle("Family")) }
        tap(RioCircleWords.DELETE)
        waitFor { storedCircles().isEmpty() }
        waitFor { route() == Routes.RIO }
        assertEquals("the people in it stay in Riyo", 4, runBlocking { app.container.people.people().filter { it.name in setOf("Cato", "Bela", "Gale", "Devi") }.count() })
    }

    // ------------------------------------------------------------------ T-U9 (the name sheet)

    @Test fun t_u9_theNameSheet_theKeyboardNoticeOnce_a41stCharacterIsCut_saveWaitsForAName_renameKeepsThePlace() {
        val saved = mutableListOf<String>()
        show { RiyoTheme(dark = false) { CircleNameSheet(RioCircleWords.MAKE_A_CIRCLE, "", onDismiss = { }, onSave = { saved += it }) } }
        waitFor { has(CIRCLE_NAME_FIELD_TAG) }
        assertEquals("the keyboard notice, once", 1, texts().count { it == RioCircleWords.KEYBOARD })
        assertTrue(texts().contains(RioCircleWords.UP_TO_40))
        compose.onNode(hasText(RioCircleWords.SAVE) and hasClickAction()).assertIsNotEnabled()
        tag(CIRCLE_NAME_FIELD_TAG).performTextInput("x".repeat(41))
        compose.waitForIdle()
        compose.onNode(hasText(RioCircleWords.SAVE) and hasClickAction()).assertIsEnabled()
        tap(RioCircleWords.SAVE)
        assertEquals("a 41st character is cut", listOf("x".repeat(40)), saved)
        // Rename keeps the place (through the store the sheet saves to).
        val s = seed(emptyList(), circles = mapOf("Family" to emptyList()), places = mapOf("Family" to 4))
        runBlocking { assertTrue(app.container.relationships.renameCircle(s.circles.getValue("Family").uid, "Relatives")) }
        assertEquals(4, storedCircles().single().place); assertEquals("Relatives", storedCircles().single().name)
    }

    // ------------------------------------------------------------------ T-U10 (RIO-03, C-Q7)

    @Test fun t_u10_thePersonPage_listsTheirCirclesAToZ_addToACircleOpensCirclesFor_andAHiddenPersonsOwnPageCanUntick() {
        val s = seed(listOf("Bela", "Gale"), hidden = setOf("Gale"), circles = mapOf("Relatives" to listOf("Bela", "Gale"), "Family" to listOf("Bela", "Gale"), "Aunts" to emptyList()))
        start()
        go(Routes.person(s.people.getValue("Bela").id))
        waitFor { descriptions().contains(RioCircleWords.opens("Family")) }
        assertTrue(isHeading(RioCircleWords.CIRCLES))
        assertEquals("their circles A to Z", listOf("Family. Opens its people, A to Z.", "Relatives. Opens its people, A to Z."),
            descriptions().filter { it.endsWith("Opens its people, A to Z.") })
        tap(RioCircleWords.ADD_TO_A_CIRCLE)
        waitFor { texts().contains(RioCircleWords.circlesFor("Bela")) }
        assertTrue(texts().contains(RioCircleWords.circlesForLine("Bela")))
        assertTrue(texts().containsAll(listOf("Aunts", "Family", "Relatives")))
        compose.onNode(hasText("Aunts") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { storedCircles().single { it.name == "Aunts" }.memberUids.isNotEmpty() }
        // A hidden person's own page (the Privacy Center route): their circles show and can be unticked.
        start()
        go(Routes.person(s.people.getValue("Gale").id))
        waitFor { descriptions().contains(RioCircleWords.opens("Family")) }
        tap(RioCircleWords.ADD_TO_A_CIRCLE)
        waitFor { texts().contains(RioCircleWords.circlesFor("Gale")) }
        compose.onNode(hasText("Family") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { s.people.getValue("Gale").uid !in storedCircles().single { it.name == "Family" }.memberUids }
        assertTrue("only that one", s.people.getValue("Gale").uid in storedCircles().single { it.name == "Relatives" }.memberUids)
    }

    // ------------------------------------------------------------------ T-U11 (circle results in People search)

    @Test fun t_u11_search_findsACircleByItsNameOnly_underCircles_afterThePeople_spokenWC35_hiddenNeverNamed() {
        val s = seed(listOf("Fern", "Bela", "Gale"), hidden = setOf("Gale"), circles = mapOf("Family" to listOf("Bela", "Gale"), "Book club" to listOf("Fern"), "Fans" to listOf("Gale")))
        start()
        go(Routes.RIO_PEOPLE)
        waitFor { has(PEOPLE_SEARCH_FIELD_TAG) }
        assertFalse("nothing of this while nothing is typed", isHeading(RioCircleWords.CIRCLES))
        tag(PEOPLE_SEARCH_FIELD_TAG).performTextInput("fa")
        waitFor { isHeading(RioCircleWords.CIRCLES) }
        assertTrue("the results line shows when only a circle matches", texts().contains("Names and labels that match, A to Z."))
        assertEquals("A to Z; members shown A to Z, the hidden one never named",
            listOf("Family, Bela. Opens its people, A to Z.", "Fans. Opens its people, A to Z."), descriptions().filter { it.endsWith("Opens its people, A to Z.") })
        assertFalse((descriptions() + texts()).any { it.contains("Gale") })
        // A member's name finds the person, not the circle.
        tag(PEOPLE_SEARCH_FIELD_TAG).performTextReplacement("Fern")
        waitFor { descriptions().contains("Fern. Opens Fern's page.") }
        assertFalse(isHeading(RioCircleWords.CIRCLES))
        // People first, then Circles: "b" finds Bela and Book club.
        tag(PEOPLE_SEARCH_FIELD_TAG).performTextReplacement("b")
        waitFor { isHeading(RioCircleWords.CIRCLES) && descriptions().contains("Bela. Opens Bela's page.") }
        val all = descriptions()
        assertTrue("after the last people letter group", all.indexOf("Bela. Opens Bela's page.") < all.indexOf("Book club, Fern. Opens its people, A to Z."))
        spoken("Book club, Fern. Opens its people, A to Z.")
        waitFor { route() == Routes.RIO_CIRCLE }
        compose.runOnIdle { controller.popBackStack() }
        tag(PEOPLE_SEARCH_FIELD_TAG).performTextReplacement("zz")
        waitFor { texts().contains("No one matches") }
        assertNotNull(s.circles["Family"])
    }

    // ------------------------------------------------------------------ T-U12 (storage failure)

    @Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi", application = ReadFailingTestApplication::class)
    @Test fun t_u12_aFailedRead_isTheExplicitStorageState_neverAnEmptyList() {
        val failing = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
        failing.failDbReads.set(true); failing.failSettingsReads.set(true)
        val uncaught = mutableListOf<Throwable>()
        recordingUncaught(uncaught) {
            show { RiyoTheme(dark = false) { val ctl = rememberNavController(); RioCirclesScreen(remember(ctl) { Nav(ctl) }) } }
            val end = System.currentTimeMillis() + 10_000
            while (failing.container.reads.problem.value == null && System.currentTimeMillis() < end) { compose.waitForIdle(); Thread.sleep(5) }
        }
        failing.failDbReads.set(false); failing.failSettingsReads.set(false)
        assertNotNull("the explicit storage-read state", failing.container.reads.problem.value)
        assertEquals("nothing may reach the crash handler", emptyList<String>(), uncaught.map { it.javaClass.name + ": " + it.message })
        assertFalse("never a loaded list in place of the failed read", texts().contains(RioCircleWords.ONLY_FOR_ORGANISING) || texts().contains(RioCircleWords.YOUR_CIRCLES))
    }

    // ------------------------------------------------------------------ T-U13 (W-C32)

    @Test fun t_u13_thePrivacyCenterShowsWC32Exactly() {
        seed(emptyList())
        val paragraph = "For each notification: the app, title, text, time, and Riyo's reading of it (area, priority, event such as amount or due date). " +
            "Plus what you taught it: rules, reminders, your “more / less like this” feedback, and counts of what you opened or swiped away. " +
            "Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), your circles (the name you give each, who is in it and, if you move it, its place in the RIO Circle picture), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone."
        show {
            RiyoTheme(dark = false) {
                val ctl = rememberNavController()
                com.riyo.app.ui.screens.PrivacyCenterScreen(remember(ctl) { Nav(ctl) }, remember { com.riyo.app.ui.SettingsViewModel(app.container) })
            }
        }
        waitFor { runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(paragraph)); true }.getOrDefault(false) }
        assertTrue(texts().contains(paragraph))
    }

    // ------------------------------------------------------------------ T-U14 (light and dark, font scale 1.3, Q11 (a))

    @Test fun t_u14_lightAndDark_atFontScale1_3_noOverlapBetweenMarks_theListLinkVisible_longNamesCutButSpokenWhole() {
        val long = "A very long circle name for the outer arc"
        listOf(false, true).forEach { dark ->
            val people = listOf(person("Bela"), person("Cato"))
            val circles = listOf(circle(long, 1, people[0]), circle("Family", 4, people[0], people[1]), circle("Friends", 3), circle("Relatives", 5), circle("My Love", 2), circle("Aunts", 6))
            card(circles, people, dark = dark, fontScale = 1.3f)
            assertTrue(texts().contains(RioCircleWords.SHOW_AS_A_LIST))
            tag(SHOW_LIST_DRAWN_TAG).assertHeightIsEqualTo(44.dp)
            val marks = nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("rio-circle-mark-") == true }
            assertEquals(6, marks.size)
            for (i in marks.indices) for (j in i + 1 until marks.size) {
                assertFalse("dark=$dark: marks ${i} and $j overlap", marks[i].touchBoundsInRoot.overlaps(marks[j].touchBoundsInRoot))
            }
            assertTrue("the long name is still spoken whole (Q11 (a))", descriptions().contains("$long. Shows Bela. Opens its people, A to Z."))
        }
    }

    // ------------------------------------------------------------------ T-U15 (Q9 (a), Master's recorded choice)

    @Test fun t_u15_nobodyListed_circlesKept_theYourCirclesRow_opensTheList_andNoRowWithNoCircle() {
        seed(listOf("Bela", "Cato"), circles = mapOf("Family" to listOf("Bela"), "Aunts" to listOf("Cato")))
        runBlocking { app.container.people.clearAll() }
        start()
        waitFor { has(CIRCLES_ENTRY_TAG) }
        assertFalse("no picture, arcs or emblem", has(CIRCLE_PICTURE_TAG) || has(CIRCLE_EMBLEM_TAG))
        assertTrue(descriptions().contains(RioCircleWords.YOUR_CIRCLES_SPOKEN))
        spoken(RioCircleWords.YOUR_CIRCLES_SPOKEN)
        waitFor { route() == Routes.RIO_CIRCLES && descriptions().contains("Aunts. Opens its people, A to Z.") }
        assertEquals(listOf("Aunts. Opens its people, A to Z.", "Family. Opens its people, A to Z."), descriptions().filter { it.endsWith("Opens its people, A to Z.") })
        spoken("Family. Opens its people, A to Z.")
        waitFor { texts().contains(RioCircleWords.RENAME) }
        assertFalse("Add or remove people is not shown while nobody is listed", texts().contains(RioCircleWords.ADD_OR_REMOVE))
        assertFalse(texts().contains(RioCircleWords.LISTED_A_TO_Z))
        // With every person hidden, the same row; with no circle and nobody, no row.
        runBlocking { val c = app.container; storedCircles().forEach { c.relationships.deleteCircle(it.uid) } }
        start()
        waitFor { texts().contains("People in your life") }
        assertFalse(has(CIRCLES_ENTRY_TAG))
        seed(listOf("Quietone"), hidden = setOf("Quietone"), circles = mapOf("Kin" to listOf("Quietone")))
        start()
        waitFor { has(CIRCLES_ENTRY_TAG) }
        assertFalse((texts() + descriptions()).any { it.contains("Quietone") })
    }

    // ------------------------------------------------------------------ T-U16 (navigation and back, section 2.3)

    @Test fun t_u16_navigationAndBack_eachOpenerLandsRight_andBackReturnsWhereItWasOpenedFrom() {
        val s = seed(listOf("Bela"), circles = mapOf("Family" to listOf("Bela")))
        val family = s.circles.getValue("Family")
        start()
        waitFor { has(CIRCLE_PICTURE_TAG) }
        tap(RioCircleWords.SHOW_AS_A_LIST)
        waitFor { route() == Routes.RIO_CIRCLES }
        spoken("Back"); waitFor { route() == Routes.RIO }
        spoken("Family. Shows Bela. Opens its people, A to Z.")
        waitFor { route() == Routes.RIO_CIRCLE && texts().contains(RioCircleWords.peopleIn("Family")) }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { route() == Routes.RIO }
        // From RIO-05 to RIO-06 and back to RIO-05.
        go(Routes.RIO_CIRCLES); waitFor { descriptions().contains("Family, Bela. Opens its people, A to Z.") }
        spoken("Family, Bela. Opens its people, A to Z."); waitFor { route() == Routes.RIO_CIRCLE }
        spoken("Back"); waitFor { route() == Routes.RIO_CIRCLES }
        // From People search, with the search text kept.
        go(Routes.RIO_PEOPLE); waitFor { has(PEOPLE_SEARCH_FIELD_TAG) }
        tag(PEOPLE_SEARCH_FIELD_TAG).performTextInput("Fam")
        waitFor { descriptions().contains("Family, Bela. Opens its people, A to Z.") }
        spoken("Family, Bela. Opens its people, A to Z."); waitFor { route() == Routes.RIO_CIRCLE }
        spoken("Back"); waitFor { route() == Routes.RIO_PEOPLE }
        waitFor { editable().contains("Fam") }
        // From the person sheet, back to the person sheet.
        go(Routes.person(s.people.getValue("Bela").id))
        waitFor { descriptions().contains(RioCircleWords.opens("Family")) }
        spoken(RioCircleWords.opens("Family")); waitFor { route() == Routes.RIO_CIRCLE }
        spoken("Back"); waitFor { route() == Routes.PERSON && descriptions().contains(RioCircleWords.opens("Family")) }
        // Sheets close on Back with nothing saved; Back in move mode saves nothing.
        go(Routes.rioCircle(family.uid)); waitFor { texts().contains(RioCircleWords.RENAME) }
        tap(RioCircleWords.RENAME); waitFor { has(CIRCLE_NAME_FIELD_TAG) }
        tag(CIRCLE_NAME_FIELD_TAG).performTextReplacement("Kin")
        dismissSheet()
        waitFor { !has(CIRCLE_NAME_FIELD_TAG) }
        assertEquals("nothing saved", "Family", storedCircles().single().name)
        compose.onNode(hasTestTag(CIRCLE_MOVE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { route() == Routes.RIO && has(freePlaceTag(6)) }
        click(hasTestTag(freePlaceTag(6)))
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { RioCircleMove.moving.value == null }
        assertEquals("Back in move mode saves nothing", null, storedCircles().single().place)
        // RIO-06 closes back after Delete elsewhere.
        go(Routes.rioCircle(family.uid)); waitFor { texts().contains(RioCircleWords.RENAME) }
        runBlocking { assertTrue(app.container.relationships.deleteCircle(family.uid)) }
        waitFor { route() == Routes.RIO }
    }

    // ------------------------------------------------------------------ T-U17 (failed writes, W-C37 and W-C38)

    private fun failWrites(on: Boolean) {
        val w = app.container.database.openHelper.writableDatabase
        listOf("rio_circles", "rio_circle_members").forEach { t ->
            listOf("INSERT", "UPDATE", "DELETE").forEach { op ->
                if (on) w.execSQL("CREATE TEMP TRIGGER IF NOT EXISTS fail_${t}_$op BEFORE $op ON $t BEGIN SELECT RAISE(ABORT, 'test: injected failure'); END")
                else w.execSQL("DROP TRIGGER IF EXISTS fail_${t}_$op")
            }
        }
    }

    @Test fun t_u17_failedWrites_sayWC37OrWC38_once_andNothingChangesAsIfTheyHadHappened() {
        val s = seed(listOf("Bela", "Devi"), circles = mapOf("Family" to listOf("Bela")))
        val family = s.circles.getValue("Family")
        start()
        go(Routes.rioCircle(family.uid)); waitFor { texts().contains(RioCircleWords.RENAME) }
        failWrites(true)
        try {
            // Rename: the sheet stays open with what was typed.
            tap(RioCircleWords.RENAME); waitFor { has(CIRCLE_NAME_FIELD_TAG) }
            tag(CIRCLE_NAME_FIELD_TAG).performTextReplacement("Kin")
            tap(RioCircleWords.SAVE)
            waitFor { texts().count { it == RioCircleWords.SAVE_FAILED } == 1 }
            assertTrue("the sheet stays, with what was typed", has(CIRCLE_NAME_FIELD_TAG) && editable().contains("Kin"))
            assertEquals("Family", storedCircles().single().name)
            dismissSheet()
            waitFor { !has(CIRCLE_NAME_FIELD_TAG) }
            // A tick in the picker.
            tap(RioCircleWords.ADD_OR_REMOVE); waitFor { texts().contains(RioCircleWords.PICKER_LINE) }
            compose.onNode(hasText("Devi") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitFor { texts().contains(RioCircleWords.SAVE_FAILED) }
            assertTrue("the picker stays", texts().contains(RioCircleWords.PICKER_LINE))
            assertEquals(setOf(s.people.getValue("Bela").uid), storedCircles().single().memberUids)
            tap(RioCircleWords.DONE); waitFor { !texts().contains(RioCircleWords.PICKER_LINE) }
            // Delete.
            compose.onNode(hasTestTag(CIRCLE_DELETE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitFor { texts().contains(RioCircleWords.deleteTitle("Family")) }
            tap(RioCircleWords.DELETE)
            waitFor { texts().count { it == RioCircleWords.DELETE_FAILED } == 1 }
            assertEquals("still there, and RIO-06 stays", 1, storedCircles().size); assertEquals(Routes.RIO_CIRCLE, route())
            // Done in move mode.
            compose.onNode(hasTestTag(CIRCLE_MOVE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitFor { route() == Routes.RIO && has(freePlaceTag(6)) }
            click(hasTestTag(freePlaceTag(6))); tap(RioCircleWords.DONE)
            waitFor { texts().contains(RioCircleWords.SAVE_FAILED) }
            assertTrue("still in move mode", RioCircleMove.moving.value == family.uid)
            assertEquals(null, storedCircles().single().place)
        } finally { failWrites(false) }
    }

    // ------------------------------------------------------------------ T-U18 (R4, R3-L6; builder condition R4-L1)

    /**
     * Every node with a click action in each root (a screen, a sheet or a dialog, compared within its own root only) is at least
     * 48 x 48 dp, and no two siblings' tap areas overlap (a node and its ancestor are nesting, not an overlap). The bottom sheet's
     * scrim, which fills its root, is left out (R4-L1).
     */
    private fun assertTapAreas(where: String) {
        val px = compose.density.density
        compose.onAllNodes(isRoot()).fetchSemanticsNodes().forEach { root ->
            val rootBounds = root.boundsInRoot
            val clickable = walk(root).filter { it.config.contains(SemanticsActions.OnClick) }
                .filterNot { it.touchBoundsInRoot.width >= rootBounds.width && it.touchBoundsInRoot.height >= rootBounds.height }
            clickable.forEach { n ->
                val b = n.touchBoundsInRoot
                val label = n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
                assertTrue("$where: '$label' tap area ${b.width / px} x ${b.height / px} dp", b.width / px >= 47.5f && b.height / px >= 47.5f)
            }
            fun ancestors(n: SemanticsNode): Set<Int> = generateSequence(n.parent) { it.parent }.map { it.id }.toSet()
            for (i in clickable.indices) for (j in i + 1 until clickable.size) {
                val a = clickable[i]; val b = clickable[j]
                if (a.id in ancestors(b) || b.id in ancestors(a)) continue
                val x = a.touchBoundsInRoot.intersect(b.touchBoundsInRoot)
                assertFalse("$where: tap areas overlap: ${a.config.getOrNull(SemanticsProperties.ContentDescription)} / ${b.config.getOrNull(SemanticsProperties.ContentDescription)}",
                    x.width > 0.5f && x.height > 0.5f)
            }
        }
    }

    @Test fun t_u18_tapAreas_48dpEverywhere_theDrawnControlsStay44Tall_noOverlap() {
        listOf(false, true).forEach { dark ->
            val bela = person("Bela"); val cato = person("Cato"); val devi = person("Devi")
            val circles = listOf(circle("Colleagues", null, bela, cato), circle("Family", null, bela, cato, devi), circle("Friends"), circle("My Love", null, devi), circle("Relatives"))
            card(circles, listOf(bela, cato, devi), dark = dark)
            assertTapAreas("RIO Home's card (dark=$dark)")
            tag(SHOW_LIST_DRAWN_TAG).assertHeightIsEqualTo(44.dp)
            card(circles, listOf(bela, cato, devi), dark = dark, moving = circles[0], target = null)
            assertTapAreas("move mode (dark=$dark)")
            tag(MOVE_CANCEL_DRAWN_TAG).assertHeightIsEqualTo(44.dp); tag(MOVE_DONE_DRAWN_TAG).assertHeightIsEqualTo(44.dp)
            assertTrue(has(freePlaceTag(6)))
            show { RiyoTheme(dark = dark) { RioCircleEmptyCard(dark, onMakeCircle = { }) } }
            compose.waitForIdle()
            assertTapAreas("RIO-01-NC (dark=$dark)")
            tag(MAKE_CIRCLE_DRAWN_TAG).assertHeightIsEqualTo(44.dp)
            val ui = PeopleUi(loaded = true, people = listOf(bela, cato), circles = (1..7).map { RioCircle("u$it", "Circle ${'A' + it}", null, setOf(bela.uid)) })
            show { RiyoTheme(dark = dark) { Column { RioCirclesOverflowList(ui) { }; RioCirclesEntry { } } } }
            compose.waitForIdle()
            assertTapAreas("the more-than-six list and the Q9 row (dark=$dark)")
            show { RiyoTheme(dark = dark) { CircleSearchResults(ui.circles.take(3), "Cir", ui::shownMembers) { } } }
            compose.waitForIdle()
            assertTapAreas("the circle search rows (dark=$dark)")
        }
        // The person page's Circles part and "Circles for {name}", RIO-05, RIO-06, the picker, the name sheet and the delete confirmation.
        val s = seed(listOf("Bela", "Cato"), circles = mapOf("Family" to listOf("Bela"), "Aunts" to listOf("Bela", "Cato")))
        val vm = PeopleViewModel(app.container, readsContacts = false)
        show {
            RiyoTheme(dark = false) {
                val ui by vm.ui.collectAsStateWithLifecycle()
                Column { ui.people.firstOrNull { it.name == "Bela" }?.let { p -> PersonCirclesSection(p, ui, vm, onOpenCircle = { }, onFailed = { }) } }
            }
        }
        waitFor { descriptions().contains(RioCircleWords.opens("Family")) }
        assertTapAreas("the person page's Circles part")
        tap(RioCircleWords.ADD_TO_A_CIRCLE); waitFor { texts().contains(RioCircleWords.circlesFor("Bela")) }
        assertTapAreas("Circles for {name}")
        start(); go(Routes.RIO_CIRCLES); waitFor { texts().contains(RioCircleWords.LIST_FOOT) }
        assertTapAreas("RIO-05")
        go(Routes.rioCircle(s.circles.getValue("Family").uid)); waitFor { texts().contains(RioCircleWords.RENAME) }
        assertTapAreas("RIO-06")
        tap(RioCircleWords.ADD_OR_REMOVE); waitFor { texts().contains(RioCircleWords.PICKER_LINE) }
        assertTapAreas("the picker")
        tap(RioCircleWords.DONE); waitFor { !texts().contains(RioCircleWords.PICKER_LINE) }
        tap(RioCircleWords.RENAME); waitFor { has(CIRCLE_NAME_FIELD_TAG) }
        assertTapAreas("the name sheet")
        dismissSheet(); waitFor { !has(CIRCLE_NAME_FIELD_TAG) }
        compose.onNode(hasTestTag(CIRCLE_DELETE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { texts().contains(RioCircleWords.deleteTitle("Family")) }
        assertTapAreas("the delete confirmation")
    }
}
