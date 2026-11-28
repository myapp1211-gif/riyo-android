package com.riyo.app.rio.n02

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.people.BirthdaysAndDatesContent
import com.riyo.app.ui.people.BirthdaysAndDatesScreen
import com.riyo.app.ui.people.DATES_LIST_TAG
import com.riyo.app.ui.people.DatesFilter
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.RioAddADay
import com.riyo.app.ui.people.RioDates
import com.riyo.app.ui.people.dateRowTag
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
 * Rio N-02, Birthdays and dates, on screen (designs N02-1 to N02-4 and N-00; spoken labels of ACCESSIBILITY_R2.md). The page
 * content is driven by the mockups' sample; the Rio tab's real read point and the "See all" and "Add a day" paths run
 * through the real app container. Made-up names and dates only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class BirthdaysAndDatesUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            RioAddADay.asked.value = false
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
    private fun click(description: String) = compose.onNode(hasContentDescription(description)).performSemanticsAction(SemanticsActions.OnClick)

    private class Calls { val opened = mutableListOf<Long>(); var back = 0; var addADay = 0 }

    private fun show(upcoming: List<com.riyo.app.domain.people.MomentView>, loaded: Boolean = true): Calls {
        val calls = Calls()
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        compose.setContent {
            RiyoTheme(dark = false) {
                BirthdaysAndDatesContent(loaded, upcoming, onBack = { calls.back++ }, onOpen = { calls.opened += it }, onAddADay = { calls.addADay++ })
            }
        }
        compose.waitForIdle()
        return calls
    }

    @Test fun theFullList_asN02_1_titleChipsLineMonthsRowsAndAddADay() {
        val calls = show(N02Sample.upcoming())
        val title = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Birthdays and dates" } == true }
        assertTrue("the title is a heading", title.config.contains(SemanticsProperties.Heading))
        assertTrue(texts().contains("Days you remember, soonest first. A birthday shows its day and month only."))
        val months = listOf("November", "December", "January", "February", "March", "April", "June")
        months.forEach { m ->
            val n = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == m } == true }
            assertTrue("$m is a heading", n.config.contains(SemanticsProperties.Heading))
        }
        val d = descriptions()
        listOf("All, filter, selected", "Birthdays, filter", "Anniversaries, filter", "Other, filter", "Show", "Back").forEach { assertTrue(it, d.contains(it)) }
        // Every row is read by its approved label, in the list's order.
        val expected = RioDates.months(N02Sample.upcoming(), DatesFilter.ALL).flatMap { it.rows }.map { it.spoken }
        assertEquals(expected, d.filter { it.contains(". Birthday, ") || it.contains(". Anniversary, ") || it.contains(". Work anniversary, ") || it.contains(". Housewarming, ") })
        assertTrue(d.contains("Bela. Birthday, 26 November, every year. Tomorrow. Opens Bela's page."))
        assertTrue(d.contains("Our anniversary. Anniversary, 14 June 2014, every year. Monday 14 June."))
        assertTrue("Add a day ends the All list", texts().contains("Add a day"))
        assertFalse("hidden Pim: absent, and nothing said", (d + texts()).any { it.contains("Pim") || it.contains("hidden", ignoreCase = true) })
        assertEquals(0, calls.opened.size)
    }

    @Test fun theDateTileAndRowTextsAreNotReadSeparately_andNoCountIsExposed() {
        show(N02Sample.upcoming())
        val t = texts()
        listOf("NOV", "26", "Bela", "Tomorrow", "Birthday · 26 November · every year").forEach { assertFalse("'$it' is read only inside the row's label", t.contains(it)) }
        nodes().forEach { n ->
            val info = n.config.getOrNull(SemanticsProperties.CollectionInfo)
            assertTrue("no collection size for screen readers: $info", info == null || info.rowCount < 0)
            assertNull("no selectable group (it would be read as a size)", n.config.getOrNull(SemanticsProperties.SelectableGroup))
        }
    }

    @Test fun aRowWithAPersonOpensTheirPage_aDayLinkedToNoOneIsNotAButton() {
        val calls = show(N02Sample.upcoming())
        click("Bela. Birthday, 26 November, every year. Tomorrow. Opens Bela's page.")
        assertEquals(listOf(N02Sample.bela.id), calls.opened)
        val rows = RioDates.months(N02Sample.upcoming(), DatesFilter.ALL).flatMap { it.rows }
        val arin = rows.first { it.name == "Arin" }
        compose.onNode(hasTestTag(dateRowTag(arin.key))).performScrollTo().performClick()
        assertEquals("a tap opens it too", listOf(N02Sample.bela.id, N02Sample.arin.id), calls.opened)
        val ours = nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Our anniversary. Anniversary, 14 June 2014, every year. Monday 14 June.") == true }
        assertNull("not a button", ours.config.getOrNull(SemanticsActions.OnClick))
        val ourRow = rows.first { it.name == "Our anniversary" }
        compose.onNode(hasTestTag(dateRowTag(ourRow.key))).performScrollTo().performClick()
        assertEquals("tapping it does nothing", 2, calls.opened.size)
        click("Back"); assertEquals(1, calls.back)
    }

    @Test fun theAnniversariesChip_asN02_2_workUnderAnniversaries_noAddADayOnAFilteredList() {
        show(N02Sample.upcoming())
        click("Anniversaries, filter")
        compose.waitForIdle()
        val d = descriptions()
        assertTrue(d.contains("Anniversaries, filter, selected")); assertTrue(d.contains("All, filter"))
        val rows = d.filter { it.contains(" every year.") || it.contains(" 2026.") }
        assertEquals(listOf(
            "Devi. Anniversary, 3 December 2019, every year. Thursday 3 December. Opens Devi's page.",
            "Fern. Anniversary, 20 February, every year. Saturday 20 February. Opens Fern's page.",
            "Arin. Work anniversary, 8 April 2021, every year. Thursday 8 April. Opens Arin's page.",
            "Our anniversary. Anniversary, 14 June 2014, every year. Monday 14 June.",
        ), rows)
        assertFalse("as N02-2: no Add a day under a filtered list with days", texts().contains("Add a day"))
        assertTrue(texts().contains("Days you remember, soonest first. A birthday shows its day and month only."))
        click("Other, filter"); compose.waitForIdle()
        assertTrue(descriptions().contains("Juno. Housewarming, 5 December 2026. Saturday 5 December. Opens Juno's page."))
    }

    @Test fun emptyStates_asN02_4_forEveryFilter() {
        val calls = show(emptyList())
        assertTrue(texts().containsAll(listOf("No days yet", "Days you tell Riyo show here, soonest first.", "Add a day")))
        assertFalse("no list line on an empty page", texts().contains("Days you remember, soonest first. A birthday shows its day and month only."))
        listOf("Birthdays" to "No birthdays yet", "Anniversaries" to "No anniversaries yet", "Other" to "No other days yet").forEach { (chip, title) ->
            click("$chip, filter"); compose.waitForIdle()
            assertTrue(chip, texts().containsAll(listOf(title, "Add one with Add a day, or from someone's page.", "Add a day")))
            assertTrue(descriptions().contains("$chip, filter, selected"))
        }
        compose.onAllNodes(hasText("Add a day")).onFirst().performClick()
        assertEquals(1, calls.addADay)
    }

    @Test fun aFilterWithNothingInIt_whileOtherDaysExist() {
        show(N02Sample.upcoming(moments = N02Sample.moments.filter { it.kind == MomentKind.BIRTHDAY }))
        click("Anniversaries, filter"); compose.waitForIdle()
        assertTrue(texts().containsAll(listOf("No anniversaries yet", "Add one with Add a day, or from someone's page.", "Add a day")))
    }

    @Test fun whileLoading_nothingReadsAsEmpty() {
        show(emptyList(), loaded = false)
        val t = texts()
        assertTrue(t.contains("Birthdays and dates"))
        listOf("No days yet", "Days you tell Riyo show here, soonest first.", "Add a day").forEach { assertFalse("'$it' while still loading", t.contains(it)) }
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
            c.people.setHidden(hid.id, true, now)
            val soon = LocalDate.now().plusDays(10); val later = LocalDate.now().plusDays(12)
            c.people.addMoment(LifeMoment(personId = amma.id, kind = MomentKind.BIRTHDAY, month = soon.monthValue, day = soon.dayOfMonth))
            c.people.addMoment(LifeMoment(personId = hid.id, kind = MomentKind.BIRTHDAY, month = later.monthValue, day = later.dayOfMonth))
            amma to hid
        }
    }

    private lateinit var controller: NavHostController
    private fun route() = controller.currentBackStackEntry?.destination?.route

    private fun startRio() {
        compose.setContent {
            RiyoTheme(dark = false) {
                val ctl = rememberNavController()
                controller = ctl
                val nav = remember(ctl) { Nav(ctl) }
                NavHost(ctl, startDestination = Routes.RIO) {
                    composable(Routes.RIO) { PeopleScreen(nav, asTab = true) }
                    composable(Routes.RIO_DATES) { BirthdaysAndDatesScreen(nav) }
                    composable(Routes.PERSON) { e -> Text("person page ${e.arguments?.getString("personId")}") }
                }
            }
        }
    }

    @Test fun seeAllOnTheYearAhead_opensTheList_hiddenPeoplesDaysLeftOut_aRowOpensThePersonsPage() {
        val (amma, hid) = seed()
        startRio()
        compose.waitUntil(20_000) { descriptions().contains("See all birthdays and dates") }
        assertTrue(texts().contains("The year ahead"))
        click("See all birthdays and dates")
        compose.waitUntil(10_000) { route() == Routes.RIO_DATES }
        compose.waitUntil(20_000) { descriptions().any { it.startsWith("Amma. Birthday, ") } }
        val d = descriptions()
        assertFalse("the hidden person's day is left out at the Rio tab's read point", (d + texts()).any { it.contains("Quietone") })
        val row = d.single { it.startsWith("Amma. Birthday, ") }
        assertTrue(row, row.endsWith(" Opens Amma's page."))
        assertTrue("no year for a birthday", !row.contains(Regex("\\b(19|20)\\d\\d\\b")))
        click(row)
        compose.waitUntil(10_000) { route() == Routes.PERSON }
        compose.waitUntil(10_000) { texts().contains("person page ${amma.id}") }
        assertTrue("sanity: the hidden person exists and is still hidden", runBlocking { app.container.people.people().single { it.id == hid.id }.hidden })
    }

    @Test fun addADay_goesBackToTheRioScreen_withTellRiyoInViewAndItsFieldFocused() {
        seed()
        startRio()
        compose.waitUntil(20_000) { descriptions().contains("See all birthdays and dates") }
        click("See all birthdays and dates")
        compose.waitUntil(10_000) { route() == Routes.RIO_DATES }
        compose.waitUntil(20_000) { texts().contains("Add a day") }
        compose.onNode(hasText("Add a day")).performScrollTo().performClick()
        compose.waitUntil(10_000) { route() == Routes.RIO }
        compose.waitUntil(20_000) { !RioAddADay.asked.value }
        compose.waitUntil(10_000) { compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(texts().contains("Tell Riyo"))
        val field = compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().single()
        assertTrue("the focused field is Tell Riyo's", field.config.getOrNull(SemanticsProperties.EditableText)?.text.isNullOrEmpty())
        assertTrue("nothing was saved", runBlocking { app.container.people.moments().size == 2 })
    }
}
