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
    @Test fun noOtherWordingChange_theLiteralSetIs180a4dcds_withOnlyTheseChanges() {
        val now = Look1Source.literals()
        val probeNames = setOf("RiyoProbeSite", "RiyoLook", "RiyoGround", "RiyoContentColor")
        val expectedChange = (now - oldLine + newLine).let { it }
        assertTrue("the new line is a literal", newLine in now)
        assertTrue("the old line is gone", oldLine !in now)
        probeNames.forEach { assertTrue("$it is a probe key name", it in now) }
        val asAtBase = (now - newLine - probeNames + oldLine).toSortedSet()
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
