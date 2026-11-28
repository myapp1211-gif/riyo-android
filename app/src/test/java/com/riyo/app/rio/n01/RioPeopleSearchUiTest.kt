package com.riyo.app.rio.n01

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.Person
import com.riyo.app.rio.n03.N03Sample
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.people.PEOPLE_SEARCH_FIELD_TAG
import com.riyo.app.ui.people.RioPeopleContent
import com.riyo.app.ui.people.RioPeopleHandOff
import com.riyo.app.ui.people.RioPeopleScreen
import com.riyo.app.ui.people.personRowSpoken
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Rio N-01, search on People, on screen (designs N01-1 to N01-4; words of WORDING_SHEET_R2.md group A and spoken labels of
 * ACCESSIBILITY_R2.md). Driven by the mockups' sample; the last test runs through the real app container. Made-up data only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RioPeopleSearchUiTest {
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
    private fun rows() = descriptions().filter { it.endsWith("'s page.") }
    private fun spokenRow(p: Person) = personRowSpoken(p.name, N03Sample.labelsOf(p))

    private class Calls { val opened = mutableListOf<Long>() }

    private fun people(list: List<Person> = N03Sample.people): Calls {
        val calls = Calls()
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        compose.setContent {
            RiyoTheme(dark = false) {
                RioPeopleContent(true, list, labelsOf = N03Sample::labelsOf, onBack = { }, onAddSomeone = { }, onOpen = { calls.opened += it })
            }
        }
        compose.waitForIdle()
        return calls
    }

    private fun search(text: String) {
        compose.onNodeWithTag(PEOPLE_SEARCH_FIELD_TAG).performTextClearance()
        compose.onNodeWithTag(PEOPLE_SEARCH_FIELD_TAG).performTextInput(text)
        compose.waitForIdle()
    }

    private val caption = "People are listed A to Z. Labels are shown in the order you added them."
    private val results = "Names and labels that match, A to Z."

    @Test fun theField_isOnPeople_readA006_withoutAClearButtonUntilSomethingIsTyped() {
        people()
        assertTrue("A-22", texts().contains("Search by name or label"))
        assertTrue("A-006", descriptions().contains("Search by name or label"))
        assertFalse(descriptions().contains("Clear search"))
        assertTrue("the full list and its line while nothing is typed", texts().contains(caption) && rows().size == 11)
        search("Be")
        assertTrue("A-005", descriptions().contains("Clear search"))
    }

    @Test fun n01_1_be_givesBelaAndBen_underB_withTheResultsLine_aPoliteStatus_noLine_noFootButton() {
        people()
        search("Be")
        assertEquals(listOf(spokenRow(N03Sample.bela), spokenRow(N03Sample.ben)), rows())
        assertEquals("Bela, sister, book club. Opens Bela's page.", rows().first())
        val t = texts()
        assertTrue(t.contains(results))
        val line = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { s -> s.text == results } == true }
        assertEquals("a polite status region", LiveRegionMode.Polite, line.config.getOrNull(SemanticsProperties.LiveRegion))
        assertTrue("the letter B", t.contains("B")); assertFalse(t.contains("A"))
        assertFalse("no line while searching", t.contains(caption))
        // Restated in the Look 2 build (Look 2 plan R5 P-14; OC-23 (a), the row kept while searching): no Add someone at the foot (no
        // node with those words below the results line), and the Add someone row stays at the top, above the results line.
        val adds = nodes().filter { it.config.getOrNull(SemanticsProperties.Text)?.any { s -> s.text == "Add someone" } == true }
        assertEquals("one Add someone while searching, the row", 1, adds.size)
        assertTrue("the Add someone row stays at the top, above the results line", adds.single().boundsInRoot.bottom <= line.boundsInRoot.top)
        assertFalse("no number of results", (t + descriptions()).any { s -> s.any(Char::isDigit) })
    }

    @Test fun n01_2_aResultOpensThatPerson() {
        val calls = people()
        search("Be")
        compose.onNode(hasContentDescription(spokenRow(N03Sample.ben))).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(N03Sample.ben.id), calls.opened)
    }

    @Test fun n01_4_aLabel_findsItsPeople_AtoZ_eachWithAllTheirLabels() {
        people()
        search("book")
        assertEquals(listOf(N03Sample.arin, N03Sample.bela, N03Sample.juno).map(::spokenRow), rows())
        assertTrue("all of Juno's labels, in the order added", rows().contains("Juno, work, book club. Opens Juno's page."))
        search("club")
        assertEquals(listOf(N03Sample.arin, N03Sample.bela, N03Sample.juno).map(::spokenRow), rows())
    }

    @Test fun n01_3_noMatch_saysSo_andClearSearchBringsBackTheList() {
        people()
        search("ela")
        val t = texts()
        assertTrue(t.containsAll(listOf("No one matches", "Search looks only at the names and labels you typed. Riyo doesn't guess or suggest anyone.", "Clear search")))
        assertTrue(rows().isEmpty())
        assertFalse(t.contains(results))
        compose.onNode(hasText("Clear search") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue("the full list again", rows().size == 11 && texts().contains(caption))
        assertFalse(texts().contains("No one matches"))
    }

    @Test fun theClearButtonInTheField_bringsBackTheList() {
        people()
        search("Zed")
        compose.onNode(hasContentDescription("Clear search")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(11, rows().size)
    }

    @Test fun d03_aHiddenPersonsName_givesTheSameNoMatch_andNothingNamesThem() {
        people()
        search("Pim")
        val all = texts() + descriptions()
        assertTrue(texts().contains("No one matches"))
        assertFalse(all.any { it.contains("hidden", ignoreCase = true) })
        assertFalse("only the typed text says Pim", descriptions().any { it.contains("Pim") })
    }

    @Test fun noFieldWhileNobodyIsListed() {
        people(listOf(N03Sample.pim))
        assertTrue(texts().contains("No one here yet"))
        assertFalse(texts().contains("Search by name or label") || descriptions().contains("Search by name or label"))
    }

    // ------------------------------------------------------------------ through the real container

    @Test fun throughTheApp_aLabelFindsItsPerson_aHiddenNameFindsNobody() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", LocalDate.of(1990, 1, 1))
            val now = System.currentTimeMillis()
            suspend fun add(n: String) = c.people.addPerson(Person(name = n), now).let { id -> c.people.people().single { it.id == id } }
            val amma = add("Amma"); add("Bina"); val hid = add("Quietone")
            c.relationships.addRelationshipLabel(amma.uid, "Mom")
            c.relationships.addRelationshipLabel(hid.uid, "Mom")
            c.people.setHidden(hid.id, true, now)
        }
        compose.setContent {
            RiyoTheme(dark = false) {
                val ctl = rememberNavController()
                val nav = remember(ctl) { Nav(ctl) }
                NavHost(ctl, startDestination = Routes.RIO_PEOPLE) { composable(Routes.RIO_PEOPLE) { RioPeopleScreen(nav) } }
            }
        }
        compose.waitUntil(20_000) { descriptions().contains("Amma, Mom. Opens Amma's page.") }
        search("mo")
        compose.waitUntil(10_000) { rows() == listOf("Amma, Mom. Opens Amma's page.") }
        assertFalse("the hidden person with the same label is not found", (texts() + descriptions()).any { it.contains("Quietone") })
        search("quiet")
        compose.waitUntil(10_000) { texts().contains("No one matches") }
        assertTrue(rows().isEmpty())
    }
}
