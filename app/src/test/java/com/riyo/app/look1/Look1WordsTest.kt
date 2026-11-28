package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.screens.SettingsScreen
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** N10 (plan R3; f.2, f.1): the Settings words, and no other wording change. */
class Look1WordsTest {
    private val newLine = "Light, dark, or follow your phone"
    private val oldLine = "Warm light, deep-teal dark, or follow your phone"

    @Test fun settingsTheThemeLine_readsTheApprovedWords_once_andTheOldLineIsGone() {
        val settings = Look1Source.src("ui/screens/SettingsScreen.kt")
        assertEquals(1, Regex(Regex.escape("Text(\"$newLine\", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)")).findAll(settings).count())
        Look1Source.main.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { assertTrue("${it.name} keeps the old Theme line", !it.readText().contains(oldLine)) }
        // Dio's own link title is a different sentence and stays.
        assertTrue(Look1Source.src("ui/dio/freeze/screens/apps/DioAppsModel.kt").contains("Light, dark or follow your phone, in Settings"))
    }

    /**
     * The set of string literals in src/main equals the one recorded at 180a4dcd, minus the old Theme line, plus the new one, plus
     * only the non-shown semantics key names this build lists. BuildConfigInfo's VERSION literal is left out on both sides
     * (build condition 1, M-1 form (a)): BuildConfigInfoTest and the version pins hold the version. Later builds that add or
     * change a src/main literal restate this recorded set in their own pins.
     */
    /** Restated in the circles build (0.64.0/128; circles phase 0 R4 under the owner's standing build delegation; the Look 1 'later builds restate' item N10): every src/main literal circles adds, written out (90) */
    private val circlesAdded: Set<String> = setOf(
        "\$circle, \${shownAToZ.joinToString(SEPARATOR)}. Opens its people, A to Z.",
        "\$circle. Opens its people, A to Z.",
        "\$circle. Shows \$first and \$second, and more people. Opens its people, A to Z.",
        "\$circle. Shows \$first and \$second. Opens its people, A to Z.",
        "\$circle. Shows \$first. Opens its people, A to Z.",
        "(SELECT COUNT(*) FROM relationship_suggestion_suppressions WHERE personUid = :uid) + ",
        "(SELECT COUNT(*) FROM rio_circle_members WHERE personUid = :uid)",
        "+ Add to a circle",
        ", and more people",
        "Add or remove people",
        "CREATE INDEX IF NOT EXISTS `index_rio_circle_members_personUid` ON `rio_circle_members` (`personUid`)",
        "CREATE TABLE IF NOT EXISTS `rio_circle_members` (`circleUid` TEXT NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`circleUid`, `personUid`))",
        "CREATE TABLE IF NOT EXISTS `rio_circles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', ",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_place` ON `rio_circles` (`place`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_uid` ON `rio_circles` (`uid`)",
        "Choose a free place for this circle in the picture.",
        "Circles",
        "Circles A to Z, whatever their place in the picture. People in each circle A to Z.",
        "Circles are only for organising. Their order, size and place mean nothing.",
        "Circles for \$name",
        "Couldn't delete this circle. Nothing was changed. Try again.",
        "Couldn't save this change. Nothing was changed. Try again.",
        "DELETE FROM rio_circle_members",
        "DELETE FROM rio_circle_members WHERE circleUid = :circleUid",
        "DELETE FROM rio_circle_members WHERE circleUid = :circleUid AND personUid = :personUid",
        "DELETE FROM rio_circle_members WHERE personUid = :personUid",
        "DELETE FROM rio_circles WHERE uid = :uid",
        "Delete \$circle?",
        "Delete circle",
        "Everyone A to Z. Tick to add, untick to remove. Riyo never suggests anyone.",
        "Free place",
        "Listed A to Z.",
        "M12 11v5.5M12 7.8v.4",
        "M12 5v14M5 12h14",
        "M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0",
        "M3.8 10.2a11.6 11.6 0 0 1 16.4 0",
        "M6.9 13.4a7.2 7.2 0 0 1 10.2 0",
        "M9.9 16.5a3 3 0 0 1 4.2 0",
        "Make a circle",
        "Moving \$circle. Tap a free place.",
        "Not available: every place in the picture is taken.",
        "Only you move a circle. Its place means nothing.",
        "People in \$circle",
        "Placed A to Z. Position and arc mean nothing.",
        "Placed where you put them. Position and arc mean nothing.",
        "Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), your circles (the name you give each, who is in it and, if you move it, its place in the RIO Circle picture), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone.",
        "RIO Circle",
        "RIO Circle picture. Circles A to Z: \$names. Placed where you put them. Position and arc mean nothing.",
        "RIO Circle picture. Circles A to Z: \$names. Position and arc mean nothing.",
        "RIO: who you put in each circle (by the Core Person uid); removed with the person, by Clear people and moments, when you take them out, or with the circle",
        "RIO: your circles: the name you typed and, if you moved it, its place in the RIO Circle picture (a layout choice only, never an order or a meaning); kept, empty, by Clear people and moments; removed by you or by Erase Everything",
        "Rename \$circle",
        "Riyo asks your keyboard not to learn the circle names you type. Some keyboards may not follow this.",
        "RiyoDatabase.kt:RiyoDatabase::class.java, name)",
        "SELECT * FROM rio_circle_members",
        "SELECT * FROM rio_circles",
        "SELECT * FROM rio_circles WHERE place = :place",
        "SELECT * FROM rio_circles WHERE uid = :uid",
        "SELECT COUNT(*) FROM rio_circle_members WHERE circleUid = :circleUid AND personUid = :personUid",
        "Show as a list",
        "The people in it stay in Riyo.",
        "There are more circles than places in the picture, so they show as a list, A to Z.",
        "Tick the circles you want \$name in. Riyo never adds or removes anyone.",
        "UPDATE rio_circles SET name = :name, updatedAt = :now WHERE uid = :uid",
        "UPDATE rio_circles SET place = :place, updatedAt = :now WHERE uid = :uid",
        "Who is in \$circle",
        "Your circles",
        "Your circles. Opens your circles, A to Z.",
        "`name` TEXT NOT NULL, `place` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "circleUid",
        "rio-circle",
        "rio-circle-cancel-drawn",
        "rio-circle-chip-\$uid",
        "rio-circle-delete",
        "rio-circle-done-drawn",
        "rio-circle-emblem",
        "rio-circle-free-\$place",
        "rio-circle-make-drawn",
        "rio-circle-mark-\$uid",
        "rio-circle-move",
        "rio-circle-name",
        "rio-circle-picture",
        "rio-circle-row-\$uid",
        "rio-circle-show-list-drawn",
        "rio-circles-entry",
        "rio/circles",
        "rio/circles/\$uid",
        "rio/circles/{circleUid}",
        "rio_circle_members",
        "rio_circles",
    )
    /** Restated in the circles build: the src/main literals circles replaces (3): the Privacy Center paragraph before W-C32, referencesTo's last line before the circles count, and the data inventory's code token for the database builder line */
    private val circlesRemoved: Set<String> = setOf(
        "(SELECT COUNT(*) FROM relationship_suggestion_suppressions WHERE personUid = :uid)",
        "Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone.",
        "RiyoDatabase.kt:NAME",
    )

    @Test fun noOtherWordingChange_theLiteralSetIs180a4dcds_withOnlyTheseChanges() {
        val now = Look1Source.literals()
        val probeNames = setOf("RiyoProbeSite", "RiyoLook", "RiyoGround", "RiyoContentColor")
        val expectedChange = (now - oldLine + newLine).let { it }
        assertTrue("the new line is a literal", newLine in now)
        assertTrue("the old line is gone", oldLine !in now)
        probeNames.forEach { assertTrue("$it is a probe key name", it in now) }
        // Restated in the circles build: circles' own literal changes are exactly the written-out sets above; the rest is 180a4dcd's.
        circlesAdded.forEach { assertTrue("circles adds '$it'", it in now) }
        circlesRemoved.forEach { assertTrue("circles replaces '$it'", it !in now) }
        val asAtBase = (now - newLine - probeNames - circlesAdded + oldLine + circlesRemoved).toSortedSet()
        assertEquals(Look1Recorded.LITERALS_COUNT, asAtBase.size)
        assertEquals(Look1Recorded.LITERALS_SHA256, Look1Source.sha256(asAtBase.joinToString("\n")))
        assertTrue(expectedChange.isNotEmpty())
    }
}

/** N10, UI part: under "Theme", the approved words; the chips System, Light and Dark unchanged. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1WordsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun settingsShowsTheApprovedThemeLine_andTheSameThreeChips() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        runBlocking { app.container.settings.setOnboardingDone(true) }
        compose.setContent {
            val controller = rememberNavController()
            val vm: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = RiyoViewModels.Factory)
            RiyoTheme(dark = false) { SettingsScreen(Nav(controller), vm) }
        }
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Theme")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Light, dark, or follow your phone")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodes(hasText("Warm light, deep-teal dark, or follow your phone")).fetchSemanticsNodes().isEmpty())
        listOf("System", "Light", "Dark").forEach { l -> assertTrue(l, compose.onAllNodes(hasText(l), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) }
    }
}
