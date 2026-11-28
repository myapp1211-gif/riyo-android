package com.riyo.app.look1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** N7 (plan R3; sheet e.2, R3 and R4 widenings): the frozen files name no Look 1 symbol; the bar's else branch; hand colours. */
class Look1SourceScanTest {
    private val main = Look1Source.main

    /** Comments stripped, strings kept (as ReleaseHardeningScanTest.kt:31-49 reads code). */
    private fun code(t: String): String {
        val sb = StringBuilder(); var i = 0; var q = false
        while (i < t.length) {
            if (!q && t.startsWith("//", i)) { while (i < t.length && t[i] != '\n') i++; continue }
            if (!q && t.startsWith("/*", i)) { val e = t.indexOf("*/", i + 2); i = if (e < 0) t.length else e + 2; continue }
            if (t[i] == '"' && (i == 0 || t[i - 1] != '\\')) q = !q
            sb.append(t[i]); i++
        }
        return sb.toString()
    }

    // Look 2 plan R5 P-34: N7's list gains the Look 2 symbols RiyoBarPalette and RiyoDomain, banned in the same frozen files (stronger).
    private val symbols = listOf("Look1LightRiyoColors", "Look1DarkRiyoColors", "Look1Earth", "Look1MaterialRoles", "RiyoLook.LOOK1", "RiyoLookScope",
        "LOOK1_ROUTES", "look1 {", "lookFor(", "riyoLookProbe", "LocalRiyoLook", "RiyoBarPalette", "RiyoDomain")
    /** The look-aware overloads take a look argument: tint(look, dark), spaceAccent(key, look, dark), momentAccent(tone, look, dark). */
    private val overloads = Regex("""\btint\([^)]*RiyoLook|spaceAccent\([^)]*,[^)]*,|momentAccent\([^)]*,[^)]*,""")

    private fun frozenFiles(): List<File> {
        fun under(d: String) = File(main, d).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val named = listOf(
            "ui/screens/SrioChange.kt", "ui/screens/SrioGlanceUi.kt", "ui/screens/SrioLive.kt", "ui/screens/SrioScreen.kt", "ui/screens/SrioViews.kt", "ui/screens/SignalUi.kt",
            "ui/screens/HomeFlowUi.kt", "ui/screens/HomeLive.kt", "ui/screens/HomeScreen.kt", "ui/screens/HomeSurface.kt", "ui/screens/SpioScreen.kt",
            "ui/screens/SpioMapUi.kt", "ui/screens/SpacesLens.kt",
            "ui/design/LiveHomeScene.kt", "ui/design/ValleyScene.kt", "ui/design/RiyoSky.kt",
            "ui/screens/HistoryScreen.kt", "ui/screens/WorthItScreen.kt", "ui/screens/LifeLedgerScreen.kt", "ui/screens/LearnedScreen.kt",
            "ui/screens/ThreadScreen.kt", "ui/screens/NotificationDetailScreen.kt", "ui/screens/MoveToSpace.kt", "ui/screens/SpaceEditor.kt",
            "ui/screens/BehaviourSettingsScreen.kt",
            "MainActivity.kt", "ui/BirthdayCardUi.kt", "ui/screens/OnboardingScreen.kt",
            "service/Outside.kt", "service/BirthdayCards.kt",
        ).map { File(main, it) }
        named.forEach { assertTrue("$it exists", it.isFile) }
        return under("ui/dio") + under("ui/life") + under("ui/lock") + named
    }

    @Test fun noFrozenFileNamesALook1Symbol() {
        val files = frozenFiles()
        assertTrue("the list is read (${files.size} files)", files.size > 60)
        files.forEach { f ->
            val c = code(f.readText())
            symbols.forEach { s -> assertFalse("${f.relativeTo(main)} names $s", c.contains(s)) }
            assertFalse("${f.relativeTo(main)} calls a look-aware overload", overloads.containsMatchIn(c))
        }
    }

    @Test fun theLaunchWindowColoursAreByteIdenticalTo180a4dcd() {
        assertEquals(Look1Recorded.COLORS_XML_SHA256, Look1Source.sha256(File(Look1Source.app, "src/main/res/values/colors.xml")))
    }

    @Test fun dioGraph_andTheFrozenBarBranch_andTheFrozenRegistrations() {
        val dio = code(Look1Source.src("ui/dio/DioNavGraph.kt"))
        assertFalse(dio.contains("RiyoLookScope")); assertFalse(dio.contains("look1"))
        val app = code(Look1Source.src("ui/RiyoApp.kt"))
        // The bar: RiyoLookScope only on the LOOK1 branch; the else branch is today's call, exactly.
        val bar = app.substring(app.indexOf("bottomBar = {"), app.indexOf(") { padding ->"))
        assertTrue(bar.contains("if (lookFor(currentRoute) == RiyoLook.LOOK1) com.riyo.app.ui.theme.RiyoLookScope(RiyoLook.LOOK1) {"))
        // Restated in the Look 2 build (Look 2 plan R5 P-34): the same exact text with the bar tab (OC-12 (a)) and the owner's own
        // clause OC-02 (a) (the same accents on every tab; LOOK2_APPROVAL_LINE_PASTED.txt, sha256 8d37eb6d80e8f776...).
        assertTrue(bar.contains("else com.riyo.app.ui.design.RiyoBottomNav(topLevel, barTab, onSelect = { nav.tab(it) }, overScene = onScene, colors = com.riyo.app.ui.theme.RiyoBarPalette.look2(com.riyo.app.ui.theme.RiyoTheme.colors.isDark))"))
        assertEquals(1, Regex("RiyoLookScope").findAll(bar).count())
        // Every frozen registration lies outside every look1 { } block (W1).
        val graph = app.substring(app.indexOf("internal fun NavGraphBuilder.riyoGraph("))
        val blocks = Regex("""\n    look1 \{\n(.*?)\n    }\n""", RegexOption.DOT_MATCHES_ALL).findAll(graph).map { it.groupValues[1] }.toList()
        assertEquals("six look1 runs", 6, blocks.size)
        val inside = blocks.joinToString("\n")
        listOf("ONBOARDING", "HOME", "SPIO", "HISTORY", "WORTH", "LEDGER", "TRIO", "SPACE", "NOTIFICATION", "TRIO_SETTINGS", "SRIO", "SPIO_SIGNAL",
            "LEARNED", "CENTRE", "SRIO_EXPERIMENTS", "SRIO_NOTICED", "THREAD", "BEHAVIOUR").forEach { r ->
            assertFalse("frozen $r is inside a look1 block", Regex("""composable\(Routes\.$r[,)]""").containsMatchIn(inside))
            assertTrue("frozen $r is registered", Regex("""composable\(Routes\.$r[,)]""").containsMatchIn(graph))
        }
        assertFalse("dioPrototypeGraph stays outside", inside.contains("dioPrototypeGraph"))
    }

    /**
     * The hand-written colour scan (sheet e.6): per-file counts outside ui/theme as at 180a4dcd (175 lines in 11 files). Restated in
     * the Look 2 build (Look 2 plan R5 P-35), the same exact map at the Look 2 tip: RiyoComponents.kt 3 -> 1 (the orb row's halo
     * line `Color(0xFFFFD36B)` and rays line `Color(0xFFFFC94A)` go with RiyoOrbNav; the wave line stays, OC-13 (a));
     * PeopleScreen.kt stays 4 (PersonPill's `Color(0xFF1B2433)` line goes and EveryoneRow's same navy initial line comes);
     * LioLook.kt stays 18; 173 lines in 11 files. The hex-number and hex-string counts are unchanged.
     */
    @Test fun handWrittenColours_outsideUiTheme_asAt180a4dcd() {
        val expected = mapOf("ui/design/LiveHomeScene.kt" to 7, "ui/design/RiyoComponents.kt" to 1, "ui/design/RiyoSky.kt" to 11, "ui/design/ValleyScene.kt" to 2,
            "ui/dio/dial/home/DioLookParts.kt" to 48, "ui/dio/freeze/DioFreezeTheme.kt" to 70, "ui/lio/LioCards.kt" to 1, "ui/lio/LioLook.kt" to 18,
            "ui/people/MomentCard.kt" to 10, "ui/people/PeopleScreen.kt" to 4, "ui/screens/HomeSurface.kt" to 1)
        val all = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val outside = all.filter { !it.invariantSeparatorsPath.contains("/ui/theme/") }
        val counts = outside.associate { it.relativeTo(main).invariantSeparatorsPath to it.readLines().count { l -> l.contains("Color(0x") } }.filterValues { it > 0 }
        assertEquals(expected, counts)
        assertEquals(173, counts.values.sum())
        // No new 0xFF...... number or #RRGGBB string outside ui/theme beyond those lines.
        val hexNumber = Regex("""0x[Ff][Ff][0-9A-Fa-f]{6}\b""")
        val hexString = Regex(""""#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?"""")
        val numberLines = outside.sumOf { f -> f.readLines().count { l -> hexNumber.containsMatchIn(l) && !l.contains("Color(0x") } }
        val stringLines = outside.sumOf { f -> f.readLines().count { l -> hexString.containsMatchIn(l) } }
        assertEquals("0xFF numbers outside Color(0x lines, as at 180a4dcd", Look1Recorded.HEX_NUMBER_LINES_OUTSIDE_THEME, numberLines)
        assertEquals("#RRGGBB strings outside ui/theme, as at 180a4dcd", Look1Recorded.HEX_STRING_LINES_OUTSIDE_THEME, stringLines)
    }
}
