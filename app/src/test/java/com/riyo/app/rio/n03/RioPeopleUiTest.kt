package com.riyo.app.rio.n03

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.MemorySource
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.RelationshipLabels
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.people.ADD_DAY_FIELD_TAG
import com.riyo.app.ui.people.ADD_NAME_FIELD_TAG
import com.riyo.app.ui.people.AddSomeoneContent
import com.riyo.app.ui.people.AddSomeoneScreen
import com.riyo.app.ui.people.DRAFT_ADD_LABEL_FIELD_TAG
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.RioLabelWords
import com.riyo.app.ui.people.RioPeopleContent
import com.riyo.app.ui.people.RioPeopleHandOff
import com.riyo.app.ui.people.RioPeopleScreen
import com.riyo.app.ui.people.personRowSpoken
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Rio N-03, People and Add someone, on screen (designs N03-1 to N03-10 and N-00; words of WORDING_SHEET_R2.md group A and
 * spoken labels of ACCESSIBILITY_R2.md). The pages are driven by the mockups' sample; "See all", the read point, the hand-off
 * and the one write run through the real app container. Made-up names, labels and dates only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RioPeopleUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            RioPeopleHandOff.open.value = null
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun nodes(): List<SemanticsNode> = compose.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        walk(root)
    }
    private fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    private fun texts() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }
    private fun spoken(description: String) = compose.onNode(hasContentDescription(description)).performSemanticsAction(SemanticsActions.OnClick)
    /** Look 2 plan R5 P-13: the Add someone row, by its words and its click action. */
    private fun addSomeoneRow() = compose.onNode(hasText("Add someone") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    /** How many controls say Add someone (its words or its spoken label, on a node with a click action). */
    private fun addSomeoneControls() = compose.onAllNodes(hasClickAction() and (hasText("Add someone") or hasContentDescription("Add someone"))).fetchSemanticsNodes().size
    /** A button or chip by its words, scrolled into view first. */
    private fun tap(words: String) = compose.onNode(hasText(words) and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    private fun isHeading(text: String) = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true }
        .config.contains(SemanticsProperties.Heading)

    // ------------------------------------------------------------------ People on its own (N03-1 to N03-3)

    private class PeopleCalls { val opened = mutableListOf<Long>(); var back = 0; var add = 0 }

    private fun people(list: List<Person>, loaded: Boolean = true): PeopleCalls {
        val calls = PeopleCalls()
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        compose.setContent {
            RiyoTheme(dark = false) {
                RioPeopleContent(loaded, list, labelsOf = N03Sample::labelsOf, onBack = { calls.back++ }, onAddSomeone = { calls.add++ }, onOpen = { calls.opened += it })
            }
        }
        compose.waitForIdle()
        return calls
    }

    @Test fun thePeopleList_asN03_1_titleLineLettersRowsAndAddSomeone() {
        // The sample includes hidden Pim: the page's own rule leaves them out too.
        val calls = people(N03Sample.people)
        assertTrue("the title is a heading", isHeading("People"))
        assertTrue(texts().contains("People are listed A to Z. Labels are shown in the order you added them."))
        listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J").forEach { assertTrue("$it is a heading", isHeading(it)) }
        val rows = descriptions().filter { it.endsWith("'s page.") }
        val expected = listOf(N03Sample.arin, N03Sample.bela, N03Sample.ben, N03Sample.cato, N03Sample.devi, N03Sample.elio, N03Sample.fern,
            N03Sample.gale, N03Sample.hira, N03Sample.ivo, N03Sample.juno).map { personRowSpoken(it.name, N03Sample.labelsOf(it)) }
        assertEquals("every row read by A-004 only, A to Z", expected, rows)
        assertTrue(rows.contains("Arin, college friend, book club. Opens Arin's page."))
        assertTrue(rows.contains("Ben, neighbour. Opens Ben's page."))
        assertTrue("D-15 a", rows.contains("Ivo. Opens Ivo's page."))
        // Restated in the Look 2 build (Look 2 plan R5 P-13; OC-23 (a)): the "+" and the foot button retire; the one Add someone row
        // is read by its words (A-008's) and shown at the top; exactly one control says Add someone (one path).
        assertTrue("the Add someone row is read 'Add someone' (A-008's words)", addSomeoneControls() == 1)
        assertTrue("the back arrow (A-007)", descriptions().contains("Back"))
        assertTrue("the Add someone row's words are shown", texts().contains("Add someone"))
        assertEquals(0, calls.opened.size)
    }

    @Test fun aRowsWordsAreReadOnlyInItsLabel_andNoCountIsExposed() {
        people(N03Sample.people)
        val t = texts()
        listOf("Arin", "college friend", "book club", "Ivo").forEach { assertFalse("'$it' is read only inside the row's label", t.contains(it)) }
        nodes().forEach { n ->
            val info = n.config.getOrNull(SemanticsProperties.CollectionInfo)
            assertTrue("no collection size for screen readers: $info", info == null || info.rowCount < 0)
            assertNull(n.config.getOrNull(SemanticsProperties.SelectableGroup))
        }
        assertFalse("no number anywhere on the page", (t + descriptions()).any { s -> s.any(Char::isDigit) })
    }

    @Test fun n03_2_aHiddenPersonIsAbsent_andNothingIsSaidAboutThem() {
        people(N03Sample.people)
        val all = texts() + descriptions()
        assertFalse(all.any { it.contains("Pim") })
        assertFalse(all.any { it.contains("hidden", ignoreCase = true) || it.contains("Data & privacy") || it.contains("Kept apart") })
    }

    @Test fun aRowOpensThatPerson_thePlusAndTheFootButtonOpenAddSomeone_backGoesBack() {
        val calls = people(N03Sample.people)
        spoken("Arin, college friend, book club. Opens Arin's page.")
        assertEquals(listOf(N03Sample.arin.id), calls.opened)
        addSomeoneRow(); assertEquals(1, calls.add)
        tap("Add someone"); assertEquals(2, calls.add)
        assertEquals("exactly one control says Add someone", 1, addSomeoneControls())
        spoken("Back"); assertEquals(1, calls.back)
    }

    @Test fun n03_3_nobodyListed_theEmptyWords_noLine_andAddSomeone() {
        people(emptyList())
        val t = texts()
        assertTrue(t.containsAll(listOf("No one here yet", "People you add, or remember with Tell Riyo or Riyo found, show here, A to Z.", "Add someone")))
        assertFalse("no line on an empty page", t.contains("People are listed A to Z. Labels are shown in the order you added them."))
    }

    @Test fun everyoneHidden_isTheSameEmptyPage_andNothingNamesThem() {
        people(listOf(N03Sample.pim))
        assertTrue(texts().contains("No one here yet"))
        assertFalse((texts() + descriptions()).any { it.contains("Pim") })
    }

    @Test fun whileLoading_nothingReadsAsEmpty() {
        people(emptyList(), loaded = false)
        assertTrue(texts().contains("People"))
        assertFalse(texts().contains("No one here yet"))
    }

    // ------------------------------------------------------------------ Add someone on its own (N03-4 to N03-10)

    private class AddCalls { var closed = 0; val opened = mutableListOf<Long>(); val added = mutableListOf<Triple<String, List<String>, MomentParser.Parsed?>>() }

    private fun addSomeone(): AddCalls {
        val calls = AddCalls()
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        compose.setContent {
            RiyoTheme(dark = false) {
                AddSomeoneContent(true, N03Sample.people, LocalDate.of(2026, 11, 25), onClose = { calls.closed++ }, onOpenExisting = { calls.opened += it },
                    onAdd = { n, l, d -> calls.added += Triple(n, l, d) })
            }
        }
        compose.waitForIdle()
        return calls
    }

    private fun typeName(name: String) { compose.onNodeWithTag(ADD_NAME_FIELD_TAG).performTextInput(name); compose.waitForIdle() }

    @Test fun theFourSteps_asN03_4_to_N03_7_nothingIsSavedUntilAddName() {
        val calls = addSomeone()
        // Step 1 (N03-4)
        assertTrue("the title is a heading", isHeading("Add someone"))
        assertTrue("the close is read A-020", descriptions().contains("Leave Add someone"))
        assertTrue(texts().containsAll(listOf("Step 1 of 3", "Their name", "The name you use for them. Riyo doesn't look them up or link them to a contact.",
            "Name", "Up to 40 characters.")))
        assertTrue(isHeading("Their name"))
        compose.onNode(hasText("Next")).assertIsNotEnabled()
        typeName("Lumi")
        compose.onNode(hasText("Next")).assertIsEnabled()
        tap("Next")
        // Step 2 (N03-5)
        assertTrue(texts().containsAll(listOf("Step 2 of 3", "Who they are to you",
            "Optional. Up to 3 labels, in your words, in the order you add them. Only you see them.", RioLabelWords.KEYBOARD, RioLabelWords.CAP)))
        assertTrue("the step heading", isHeading("Who they are to you"))
        RelationshipLabels.presets.forEach { assertTrue("preset $it offered while blank, never chosen", texts().contains(it)) }
        assertFalse("nothing to add while blank", nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Add" } == true })
        compose.onNodeWithTag(DRAFT_ADD_LABEL_FIELD_TAG).performTextInput("school friend"); compose.waitForIdle()
        tap("Add")
        assertTrue("the saved field is read A-021", descriptions().contains("Who they are to you, school friend"))
        assertTrue("its Remove is read A-022", descriptions().contains("Remove label school friend"))
        assertTrue("the add field now says Add another label", texts().contains(RioLabelWords.ADD_ANOTHER))
        tap("Next")
        // Step 3 (N03-6)
        assertTrue(texts().containsAll(listOf("Step 3 of 3", "A day to remember", "Optional. A birthday, an anniversary or another day.")))
        assertTrue("the day field is read A-024", descriptions().contains("A day to remember, for example birthday 14 November"))
        compose.onNodeWithTag(ADD_DAY_FIELD_TAG).performTextInput("birthday 12 June"); compose.waitForIdle()
        assertTrue("what Riyo read (B-35)", texts().contains("Birthday · 12 June · every year"))
        assertTrue(texts().contains("A birthday shows its day and month only."))
        tap("Next")
        // Step 4 (N03-7)
        assertTrue(isHeading("Add Lumi to People?"))
        assertTrue(texts().containsAll(listOf("Name", "Lumi", "Labels", "school friend", "Day", "Birthday · 12 June · every year",
            "Riyo adds no one by itself. You can change or remove any of this later on their page.", "Back", "Add Lumi")))
        assertFalse("no step line on the check", texts().any { it.startsWith("Step ") })
        assertTrue("nothing is saved before Add Lumi", calls.added.isEmpty())
        tap("Add Lumi")
        val (name, labels, day) = calls.added.single()
        assertEquals("Lumi", name); assertEquals(listOf("school friend"), labels)
        assertEquals(MomentKind.BIRTHDAY, day!!.kind); assertEquals(6, day.month); assertEquals(12, day.day); assertTrue(day.recurring)
        assertEquals(0, calls.closed)
    }

    @Test fun skippedRows_areLeftOutOfTheCheck_andOfTheSave() {
        val calls = addSomeone()
        typeName("Lumi"); tap("Next")
        compose.onNodeWithTag(DRAFT_ADD_LABEL_FIELD_TAG).performTextInput("cousin"); compose.waitForIdle()
        tap("Skip")
        assertTrue(texts().contains("Step 3 of 3"))
        compose.onNodeWithTag(ADD_DAY_FIELD_TAG).performTextInput("birthday 12 June"); compose.waitForIdle()
        tap("Skip")
        val t = texts()
        assertTrue(t.contains("Add Lumi to People?"))
        listOf("Labels", "Day", "cousin", "Birthday · 12 June · every year").forEach { assertFalse("skipped: '$it' left out", t.contains(it)) }
        tap("Add Lumi")
        assertEquals(Triple("Lumi", emptyList<String>(), null), calls.added.single())
    }

    @Test fun aDayRiyoCannotRead_keepsNextUnavailable_andAddsNoWordOffTheSheet() {
        addSomeone()
        typeName("Lumi"); tap("Next"); tap("Next")
        compose.onNodeWithTag(ADD_DAY_FIELD_TAG).performTextInput("birthday"); compose.waitForIdle()
        compose.onNode(hasText("Next")).assertIsNotEnabled()
        assertFalse("not a birthday line without a day", texts().contains("A birthday shows its day and month only."))
        assertFalse("no read-back", texts().any { it.startsWith("Birthday · ") })
        assertFalse("the person page's not-understood words are listed for the owner, not used",
            texts().any { it.startsWith("Add the date") || it.startsWith("Try ") || it.startsWith("When is ") })
        tap("Skip")
        assertTrue("Skip still goes on", texts().contains("Add Lumi to People?"))
    }

    @Test fun n03_9_aNameAlreadyInPeople_offersTheirPage_orAnotherPerson() {
        val calls = addSomeone()
        typeName("Juno"); tap("Next")
        val t = texts()
        assertTrue(t.containsAll(listOf("Someone called Juno is already in People.", "You can open their page, or add another person with the same name.",
            "Open Juno's page", "Add another Juno")))
        assertFalse("no Next and no line while the notice shows", t.contains("Next") || t.contains("Up to 40 characters."))
        tap("Open Juno's page")
        assertEquals(listOf(N03Sample.juno.id), calls.opened)
        assertTrue("nothing saved", calls.added.isEmpty())
    }

    @Test fun n03_9_addAnother_goesOnToStep2() {
        addSomeone()
        typeName("Juno"); tap("Next"); tap("Add another Juno")
        assertTrue(texts().contains("Step 2 of 3"))
    }

    @Test fun a2_aHiddenPersonWithTheSameName_neverShowsTheNotice() {
        addSomeone()
        typeName("Pim"); tap("Next")
        val t = texts()
        assertTrue("straight on to step 2", t.contains("Step 2 of 3"))
        assertFalse(t.any { it.startsWith("Someone called") || it.startsWith("Open ") })
    }

    @Test fun n03_10_leaving_asksOnlyWhenSomethingWasTyped_andKeepsNothing() {
        val calls = addSomeone()
        spoken("Leave Add someone")
        assertEquals("nothing typed: it just closes", 1, calls.closed)
        typeName("Lumi")
        spoken("Leave Add someone")
        assertTrue(texts().containsAll(listOf("Leave without adding Lumi?", "What you typed here isn't kept.", "Keep going", "Leave")))
        compose.onNode(hasText("Keep going") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertFalse("Keep going stays", texts().contains("Leave without adding Lumi?"))
        assertEquals(1, calls.closed)
        assertTrue(texts().contains("Step 1 of 3"))
        spoken("Leave Add someone")
        compose.onNode(hasText("Leave") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(2, calls.closed)
        assertTrue("nothing saved", calls.added.isEmpty())
    }

    // ------------------------------------------------------------------ through the real container and navigation

    private fun seed(): Pair<Person, Person> {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        return runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", LocalDate.of(1990, 1, 1))
            val now = System.currentTimeMillis()
            suspend fun add(n: String) = c.people.addPerson(Person(name = n), now).let { id -> c.people.people().single { it.id == id } }
            val amma = add("Amma"); val hid = add("Quietone")
            c.relationships.addRelationshipLabel(amma.uid, "Mom")
            c.people.setHidden(hid.id, true, now)
            amma to hid
        }
    }

    private lateinit var controller: NavHostController
    private fun route() = controller.currentBackStackEntry?.destination?.route

    private fun start(at: String) {
        compose.setContent {
            RiyoTheme(dark = false) {
                val ctl = rememberNavController()
                controller = ctl
                val nav = remember(ctl) { Nav(ctl) }
                NavHost(ctl, startDestination = at) {
                    composable(Routes.RIO) { PeopleScreen(nav, asTab = true) }
                    composable(Routes.RIO_PEOPLE) { RioPeopleScreen(nav) }
                    composable(Routes.RIO_ADD_SOMEONE) { AddSomeoneScreen(nav) }
                    // Look 2 (OC-27 (a); Master's pin, the 131 build): a person opens as a full page at people/{personId}, registered
                    // exactly as RiyoApp registers it.
                    composable(Routes.PERSON, arguments = listOf(androidx.navigation.navArgument("personId") { type = androidx.navigation.NavType.LongType })) { e ->
                        PeopleScreen(nav, openPerson = e.arguments?.getLong("personId"))
                    }
                }
            }
        }
    }

    @Test fun seeAllOnEveryone_opensPeople_withLabels_hiddenLeftOut_aRowOpensTheirPage() {
        val (_, hid) = seed()
        start(Routes.RIO)
        compose.waitUntil(20_000) { texts().contains("People in your life") }
        // "Everyone" sits low on the Rio screen's lazy list: bring it into view once it is there.
        compose.waitUntil(20_000) { runCatching { compose.onNode(hasScrollToKeyAction()).performScrollToKey("everyone"); true }.getOrDefault(false) }
        compose.waitUntil(20_000) { descriptions().contains("See all people") }
        assertTrue(texts().contains("Everyone"))
        assertFalse("the Rio tab's pills stay names only", texts().contains("Mom"))
        spoken("See all people")
        compose.waitUntil(10_000) { route() == Routes.RIO_PEOPLE }
        compose.waitUntil(20_000) { descriptions().contains("Amma, Mom. Opens Amma's page.") }
        assertFalse("the hidden person is not listed", (descriptions() + texts()).any { it.contains("Quietone") })
        spoken("Amma, Mom. Opens Amma's page.")
        // Restated in the Look 2 build (Master's pin; OC-27 (a)): their full page opens at people/{personId}, above People.
        onTheirPage("Amma")
        assertTrue("sanity: still hidden", runBlocking { app.container.people.people().single { it.id == hid.id }.hidden })
    }

    /** Look 2 (OC-27 (a); Master's pin, the 131 build): the person's own page is open at people/{personId}, for [name]. */
    private fun onTheirPage(name: String) {
        compose.waitUntil(20_000) { compose.waitForIdle(); route() == Routes.PERSON }
        val id = runBlocking { app.container.people.people().single { it.name == name }.id }
        assertEquals("their page is $name's", id, controller.currentBackStackEntry?.arguments?.getLong("personId"))
        compose.waitUntil(20_000) { texts().contains("YOUR RELATIONSHIP") }
        assertEquals("their page sits on People", Routes.RIO_PEOPLE, controller.previousBackStackEntry?.destination?.route)
    }

    private fun waitForNext() = compose.waitUntil(20_000) { compose.onAllNodes(hasText("Next") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }

    @Test fun addSomeone_throughTheApp_savesOnePerson_withTheLabelAndTheDay_andOpensTheirPage() {
        seed()
        start(Routes.RIO_PEOPLE)
        compose.waitUntil(20_000) { descriptions().contains("Amma, Mom. Opens Amma's page.") }
        addSomeoneRow()
        compose.waitUntil(10_000) { route() == Routes.RIO_ADD_SOMEONE }
        compose.waitUntil(20_000) { texts().contains("Step 1 of 3") }
        typeName("Lumi"); waitForNext(); tap("Next")
        compose.onNodeWithTag(DRAFT_ADD_LABEL_FIELD_TAG).performTextInput("school friend"); compose.waitForIdle()
        tap("Add"); tap("Next")
        compose.onNodeWithTag(ADD_DAY_FIELD_TAG).performTextInput("birthday 12 June"); compose.waitForIdle()
        tap("Next")
        assertEquals("nothing saved before Add Lumi", 2, runBlocking { app.container.people.people().size })
        tap("Add Lumi")
        // The write finishes on Room's transaction thread and comes back to the main thread to go back; let the paused main
        // looper run it on every check (a check that reads only the route never does).
        // Restated in the Look 2 build (Master's pin; OC-27 (a)): People hands the new person to their full page at
        // people/{personId}, above People, and the page says the added words once.
        onTheirPage("Lumi")
        compose.waitUntil(20_000) { texts().contains("Lumi is in People now.") }
        runBlocking {
            val c = app.container
            val lumi = c.people.people().single { it.name == "Lumi" }
            assertEquals("one person added", 3, c.people.people().size)
            assertEquals(MemorySource.USER, lumi.source); assertFalse(lumi.hidden)
            assertEquals(listOf("school friend"), c.relationships.get(lumi.uid)!!.labels)
            val day = c.people.moments().single { it.personId == lumi.id }
            assertEquals(MomentKind.BIRTHDAY, day.kind); assertEquals(6, day.month); assertEquals(12, day.day); assertTrue(day.recurring)
        }
        // Back from their page returns to People, which lists them.
        spoken("Back")
        compose.waitUntil(10_000) { compose.waitForIdle(); route() == Routes.RIO_PEOPLE }
        compose.waitUntil(20_000) { descriptions().contains("Lumi, school friend. Opens Lumi's page.") }
        assertTrue("People lists them", descriptions().contains("Lumi, school friend. Opens Lumi's page."))
    }

    @Test fun leavingAddSomeone_throughTheApp_savesNothing() {
        seed()
        start(Routes.RIO_PEOPLE)
        compose.waitUntil(20_000) { descriptions().contains("Amma, Mom. Opens Amma's page.") }
        addSomeoneRow()
        compose.waitUntil(10_000) { route() == Routes.RIO_ADD_SOMEONE }
        compose.waitUntil(20_000) { texts().contains("Step 1 of 3") }
        typeName("Lumi"); waitForNext(); tap("Next")
        compose.onNodeWithTag(DRAFT_ADD_LABEL_FIELD_TAG).performTextInput("school friend"); compose.waitForIdle()
        tap("Add")
        spoken("Leave Add someone")
        compose.onNode(hasText("Leave") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { route() == Routes.RIO_PEOPLE }
        runBlocking { assertEquals("nothing saved", listOf("Amma", "Quietone"), app.container.people.people().map { it.name }.sorted()) }
        assertNull("no hand-off left", RioPeopleHandOff.open.value)
    }

    @Test fun aSameNameThroughTheApp_opensThatPersonsPageOnPeople() {
        seed()
        start(Routes.RIO_PEOPLE)
        compose.waitUntil(20_000) { descriptions().contains("Amma, Mom. Opens Amma's page.") }
        addSomeoneRow()
        compose.waitUntil(20_000) { texts().contains("Step 1 of 3") }
        typeName("amma"); waitForNext(); tap("Next")
        assertTrue(texts().contains("Someone called Amma is already in People."))
        tap("Open Amma's page")
        // Restated in the Look 2 build (Master's pin; OC-27 (a)): Amma's full page opens at people/{personId}, above People.
        onTheirPage("Amma")
        assertFalse("no message for a person who was already there", texts().any { it.endsWith(" is in People now.") })
        runBlocking { assertEquals(2, app.container.people.people().size) }
    }
}
