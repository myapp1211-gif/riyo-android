package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** App fixes 25 Nov, item 1 (R-10 a): the person sheet shows no age, even when a birth year is stored. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class AppFixPersonSheetUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    @Test fun personSheetShowsNoAge() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        val today = LocalDate.now()
        val born = today.plusDays(20)
        val id = runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", LocalDate.of(1990, 1, 1))
            val pid = c.people.addPerson(Person(name = "Agetest"))
            c.people.addMoment(LifeMoment(personId = pid, kind = MomentKind.BIRTHDAY, month = born.monthValue, day = born.dayOfMonth, year = 1950))
            pid
        }
        compose.setContent { RiyoTheme(dark = false) { PeopleScreen(Nav(rememberNavController()), asTab = false, openPerson = id) } }
        compose.waitUntil(20_000) { allText().any { it == "DAYS YOU REMEMBER" } }
        compose.waitUntil(10_000) { allText().any { it == "Birthday" } }
        compose.mainClock.advanceTimeBy(1_000)
        val shown = allText()
        assertTrue("the birthday row is on the sheet", shown.any { it == "Birthday" })
        assertFalse("no 'turns'", shown.any { it.contains("turns") })
        val age = born.year - 1950
        listOf(age - 1, age, age + 1).forEach { n -> assertFalse("no age number $n", shown.any { Regex("\\b$n\\b").containsMatchIn(it) }) }
    }
}
