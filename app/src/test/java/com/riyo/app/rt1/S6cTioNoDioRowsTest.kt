package com.riyo.app.rt1

import com.riyo.app.domain.life.Completeness
import com.riyo.app.domain.life.LeafState
import com.riyo.app.domain.life.LifeArea
import com.riyo.app.domain.life.LifeZoom
import com.riyo.app.domain.life.TrioView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * S6c (X11-1): Tio stops reading Dio notification rows. TrioViewModel, TrioView, TrioScene, TrioScreen and LifeRepository
 * read no notification row (no notification stream, no event threads linked from rows, no per-day surfaced/held count, no
 * notifications-only input); the strings are exactly the owner's approved W10, 11a and B-1 to B-4, and 11b, 11c and the
 * old texts are gone. Plain JVM source scans and pure calls.
 *
 * HOW TO READ: every `..._failsAtBase` test fails at the base aeb593b1 (TrioViewModel linked EventThreads from
 * c.repository.observeAll() into TrioUi.events and passed "any notifications" to LifeStateEngine; TrioScreen passed ui.events
 * to TrioScenes.of; LifeRepository counted each day's notifications and set notificationsOnly from them; the old strings were
 * there). `control_...` tests pass at both: what S6c must not change (the categories read, which belongs to S2; confirmed
 * Moment names; Health Connect; the LIMITED state code; TrioScene's events input; S6a's W7-b line).
 *
 * Comments are stripped by a small Kotlin lexer, not a regex: a block-comment opener or a line-comment marker inside a
 * string or char literal is kept as code, nested block comments are handled, and string templates are followed (see
 * [stripperIsSafe]).
 */
class S6cTioNoDioRowsTest {
    private val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun src(rel: String) = root.resolve(rel).also { assertTrue("missing ${it.path}", it.isFile) }
    private fun code(rel: String) = KtComments.strip(src(rel).readText())

    private val vmPath = "ui/TrioViewModel.kt"
    private val viewPath = "domain/life/TrioView.kt"
    private val scenePath = "domain/life/TrioScene.kt"
    private val screenPath = "ui/life/TrioScreen.kt"
    private val areasPath = "domain/life/TrioAreas.kt"
    private val lifePath = "data/repository/LifeRepository.kt"

    /** Reading Dio's notification rows, in any form Tio used or could use. */
    private val rowReads = listOf(
        Regex("""\bobserveAll\s*\("""),                 // NotificationRepository's 30-day stream
        Regex("""\bEventThreads\s*\.\s*link\b"""),       // real-world events linked from notification rows
        Regex("""\bc\s*\.\s*repository\b"""),            // AppContainer's NotificationRepository
        Regex("""\bnotifications\s*\(\s*\)"""),          // the notifications DAO
        Regex("""\bRiyoNotification\b"""),
        Regex("""\bNotificationRepository\b"""),
        Regex("""\.level\s*\.\s*isFiltered\b"""),        // the surfaced / held split
    )

    private fun offenders(name: String, text: String, patterns: List<Regex>) = patterns.filter { it.containsMatchIn(text) }.map { "$name (${it.pattern})" }

    /** TrioViewModel without `categoryOf()`: the categories read is S2's (must not change in S6c). */
    private fun vmWithoutCategories(): Pair<String, String> {
        val t = code(vmPath)
        val start = t.indexOf("private suspend fun categoryOf(")
        assertTrue("precondition: categoryOf() was found", start >= 0)
        val open = t.indexOf('{', start)
        var depth = 0; var end = open
        while (end < t.length) {
            when (t[end]) { '{' -> depth++; '}' -> { depth--; if (depth == 0) break } }
            end++
        }
        assertTrue("precondition: categoryOf()'s body was closed", depth == 0)
        return t.substring(start, end + 1) to (t.substring(0, start) + t.substring(end + 1))
    }

    // ------------------------------------------------------------------ the scan itself

    @Test fun stripperIsSafe() {
        val src = """
            val a = "/* not a comment */ keepA" // observeAll(
            /* observeAll( /* nested */ observeAll( */ val b = 1
            val q = '"'; // observeAll(
            val e = '\''; val s = "say \"//\" keepS"
            val t = "${'$'}{if (x) "inner // keepT" else "y"} after"
            val r = ""${'"'}raw /* keepR */ ""${'"'} // observeAll(
            val u = "http://keepU"
        """.trimIndent()
        val out = KtComments.strip(src)
        listOf("\"/* not a comment */ keepA\"", "val b = 1", "'\"'", "\"say \\\"//\\\" keepS\"", "inner // keepT", "\"y\"} after\"",
            "raw /* keepR */", "\"http://keepU\"").forEach { assertTrue("kept: $it\n$out", out.contains(it)) }
        assertFalse("every comment went:\n$out", out.contains("observeAll("))
        assertEquals("lines are kept", src.lines().size, out.lines().size)
    }

    // ------------------------------------------------------------------ Tio reads no notification rows

    @Test fun tioReadsNoNotificationRows_failsAtBase() {
        val (_, vm) = vmWithoutCategories()
        val found = offenders("TrioViewModel.kt (outside categoryOf)", vm, rowReads) +
            offenders("TrioView.kt", code(viewPath), rowReads + Regex("""\bEventThread\b""")) +
            offenders("TrioScene.kt", code(scenePath), rowReads) +
            offenders("TrioScreen.kt", code(screenPath), rowReads + Regex("""\bui\s*\.\s*events\b""")) +
            offenders("TrioAreas.kt", code(areasPath), rowReads)
        assertEquals(emptyList<String>(), found)
    }

    @Test fun tioUiCarriesNoEvents_andTheScreenPassesNone_failsAtBase() {
        val (_, vm) = vmWithoutCategories()
        assertFalse("TrioUi.events", Regex("""\bval\s+events\b""").containsMatchIn(vm))
        assertFalse("events = … in the view model", Regex("""\bevents\s*=""").containsMatchIn(vm))
        assertFalse("EventThread in the view model", Regex("""\bEventThreads?\b""").containsMatchIn(vm))
        val screen = code(screenPath)
        assertTrue("the screen passes no events", screen.contains("TrioScenes.of(zoom, today, zone, ui.reading, ui.states, ui.days, lights, events = emptyList())"))
    }

    @Test fun theNotificationsOnlyInputIsOff_failsAtBase() {
        val (_, vm) = vmWithoutCategories()
        assertTrue("TrioViewModel's fallback reading", vm.contains("LifeStateEngine.read(days, LocalDate.now(zone), zone, states.lastOrNull(), access, false)"))
        val life = code(lifePath)
        assertTrue("LifeRepository's snapshots", life.contains("val notificationsOnly = false"))
        assertTrue(life.contains("LifeStateEngine.read(days, d, zone, prev, usageAccess, notificationsOnly)"))
    }

    @Test fun lifeRepositoryCountsNoNotifications_andCarriesTheStoredCountsForward_failsAtBase() {
        val life = code(lifePath)
        val found = offenders("LifeRepository.kt", life, rowReads.filterNot { it.pattern.contains("NotificationRepository") } +
            listOf(Regex("""\bnotesByDay\b"""), Regex("""\bdayNotes\b"""), Regex("""\.postedAt\b"""), Regex("""\bnotifications\s*\.""")))
        assertEquals(emptyList<String>(), found)
        // The constructor parameter stays (the app container passes it) but nothing reads it: its name appears once.
        assertEquals("`notifications` is only declared", 1, Regex("""\bnotifications\b""").findAll(life).count())
        // S6-9, Q-B a: a rebuilt day passes the stored numbers, never null in their place.
        assertTrue("carry forward", Regex("""\bold\?\.notifSurfaced\s*,\s*old\?\.notifHeld\s*,""").containsMatchIn(life))
    }

    // ------------------------------------------------------------------ the approved strings

    @Test fun w10_isTheThinPictureLine_andTheTitleStays_failsAtBase() {
        val today = LocalDate.of(2026, 11, 20)
        val i = TrioView.insight(LifeZoom.MONTH, null, emptyList(), emptyList(), emptyList(), today)
        assertEquals("Your recent rhythm is still taking shape.", i.title)
        assertEquals("Riyo hasn't measured enough of your phone use to show a rhythm yet.", i.detail)
        assertTrue("Review access stays", i.reviewAccess)
    }

    @Test fun eleven_a_andB1_inTheScreen_exactly_failsAtBase() {
        val screen = code(screenPath)
        assertTrue("11a", screen.contains("Callout(\"Crystals = Key moments\", \"Moments you kept in Lio during the \$period appear as glowing crystals.\", c.coral)"))
        assertTrue("B-1 with its condition unchanged", screen.contains(
            "if (!ui.behaviourOn || !ui.usageAccess) Text(\"Phone-use measurement is off, so the tree can't show your phone rhythm yet. Turn it on in Fio.\","))
    }

    @Test fun m1_theCategoriesLineInWhatTioUses_exactly_failsAtBase() {
        val screen = code(screenPath)
        val usage = "\"Android's usage records: when the screen was on, which apps (by category) and for how long, switches and checks.\","
        val m1 = "\"Which apps send you notifications, used only to sort apps into areas. Never their text.\","
        assertTrue("M-1, exactly", screen.contains(m1))
        assertTrue("M-1 sits right after the usage-records entry", Regex(Regex.escape(usage) + """\s*""" + Regex.escape(m1)).containsMatchIn(screen))
    }

    @Test fun b2_b3_b4_exactly_failsAtBase() {
        assertEquals("B-2", "Moments you confirm in Lio.", LifeArea.MOMENTS.sources)
        assertEquals("B-3", "A moment you kept in Lio.", LeafState.IMPORTANT.meaning)
        assertEquals("B-3: the label is unchanged", "Important events", LeafState.IMPORTANT.label)
        assertTrue("B-4", code(viewPath).contains("\"The tree grows as Riyo measures your days — attention, moments, balance and rest.\$moments\""))
    }

    @Test fun eleven_b_eleven_c_andTheOldTextsAreGone_failsAtBase() {
        val gone = listOf(
            "A real-world event Riyo saw finish in your notifications",                       // 11b
            "Notification counts (how many came, how many Riyo held)",                         // 11c
            "Important events of the",                                                         // old 11a
            "Right now Riyo only sees your notifications",                                     // old W10
            "so the tree only knows your notifications",                                       // old B-1
            "real-world events Riyo saw finish",                                               // old B-2
            "Something you kept or a real-world event happened",                               // old B-3
            "attention, events, balance and rest",                                             // old B-4
        )
        val tio = listOf(vmPath, viewPath, scenePath, screenPath, areasPath, lifePath) +
            root.resolve("domain/life").walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.relativeTo(root).invariantSeparatorsPath } +
            root.resolve("ui/life").walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.relativeTo(root).invariantSeparatorsPath }
        val found = tio.distinct().flatMap { rel -> val t = src(rel).readText(); gone.filter { t.contains(it) }.map { "$rel: $it" } }
        assertEquals(emptyList<String>(), found)
        // 11b: the OBSERVED case still compiles and shows no text.
        assertTrue(Regex("""Provenance\.OBSERVED\s*->\s*null""").containsMatchIn(code(screenPath)))
    }

    // ------------------------------------------------------------------ what S6c must not change

    @Test fun control_theCategoriesStillReadAsBefore_S2_passesAtBase() {
        val (categories, _) = vmWithoutCategories()
        assertTrue("categoryOf() keeps its read (S2 moves it, not S6c)", categories.contains("val notes = c.repository.observeAll().first()"))
        assertTrue(categories.contains("SrioBuilder.evidence(notes.map"))
        assertTrue(code(vmPath).contains("c.life.refresh(categoryOf(), access && s.behaviour.enabled, zone = zone)"))
    }

    @Test fun control_confirmedNamesHealthFioAndW7b_passesAtBase() {
        val vm = code(vmPath)
        assertTrue(vm.contains("memories = runCatching { c.lio.memories() }"))
        assertTrue(vm.contains("health = runCatching { c.health.granted() }"))
        val life = code(lifePath)
        assertTrue("the Fio days read", life.contains("val usage = db.usage().getDays().associateBy { it.day }"))
        assertTrue(life.contains("val rollups = behaviour.rollups().associateBy { it.day }"))
        assertTrue("Health Connect", life.contains("health.days(today.minusDays(29).coerceAtLeast(keepFrom), today, zone)"))
        assertTrue("S6a W7-b", code(screenPath).contains("\"Moments you kept in Lio glow on the tree.\","))
    }

    @Test fun control_theLimitedStateCodeAndTheEventsInputStay_passesAtBase() {
        val engine = code("domain/life/LifeStateEngine.kt")
        assertTrue("X11-1 C keep", Regex("""!usageAccess\s*&&\s*notificationsOnly\s*->\s*Completeness\.LIMITED""").containsMatchIn(engine))
        assertEquals("Notifications only", Completeness.LIMITED.label)
        assertTrue("TrioScene keeps its events input (owner's ruling)", code(scenePath).contains("events: List<EventThread> = emptyList(),"))
    }

    @Test fun control_noSchemaChange_passesAtBase() {
        val entity = code("data/local/Entities.kt")
        assertTrue("life_days keeps its count columns", entity.contains("val notifSurfaced: Int?, val notifHeld: Int?, val steps: Int?, val activeMin: Int?,"))
        assertTrue("and the database schema text names them", code("data/local/RiyoDatabase.kt").contains("notifSurfaced INTEGER, notifHeld INTEGER"))
    }
}

/**
 * Kotlin source with its comments replaced by a space (line breaks kept), and everything else as written. A small lexer:
 * string literals (with escapes and `${…}` templates, which may hold further strings), raw strings, char literals, line
 * comments and nested block comments.
 */
internal object KtComments {
    private const val CODE = 0
    private const val STR = 1
    private const val RAW = 2

    fun strip(src: String): String {
        val out = StringBuilder(src.length)
        // Each entry: [kind, brace depth]. The bottom is top-level code; a CODE entry above it is a string template.
        val stack = ArrayList<IntArray>().apply { add(intArrayOf(CODE, 0)) }
        val n = src.length
        var i = 0
        fun at(s: String) = src.startsWith(s, i)
        while (i < n) {
            val top = stack.last()
            when (top[0]) {
                CODE -> when {
                    at("//") -> { while (i < n && src[i] != '\n') i++; out.append(' ') }
                    at("/*") -> {
                        var depth = 1; i += 2
                        while (i < n && depth > 0) {
                            when {
                                at("/*") -> { depth++; i += 2 }
                                at("*/") -> { depth--; i += 2 }
                                else -> { if (src[i] == '\n') out.append('\n'); i++ }
                            }
                        }
                        out.append(' ')
                    }
                    at("\"\"\"") -> { stack.add(intArrayOf(RAW, 0)); out.append("\"\"\""); i += 3 }
                    src[i] == '"' -> { stack.add(intArrayOf(STR, 0)); out.append('"'); i++ }
                    src[i] == '\'' -> {
                        out.append('\''); i++
                        while (i < n && src[i] != '\'' && src[i] != '\n') {
                            if (src[i] == '\\' && i + 1 < n) { out.append(src, i, i + 2); i += 2 } else { out.append(src[i]); i++ }
                        }
                        if (i < n && src[i] == '\'') { out.append('\''); i++ }
                    }
                    src[i] == '{' -> { if (stack.size > 1) top[1]++; out.append('{'); i++ }
                    src[i] == '}' -> {
                        if (stack.size > 1) { if (top[1] == 0) stack.removeAt(stack.size - 1) else top[1]-- }
                        out.append('}'); i++
                    }
                    else -> { out.append(src[i]); i++ }
                }
                STR -> when {
                    src[i] == '\\' && i + 1 < n -> { out.append(src, i, i + 2); i += 2 }
                    src[i] == '"' -> { stack.removeAt(stack.size - 1); out.append('"'); i++ }
                    at("\${") -> { stack.add(intArrayOf(CODE, 0)); out.append("\${"); i += 2 }
                    else -> { out.append(src[i]); i++ }
                }
                else -> when {     // RAW
                    at("\"\"\"") -> {
                        while (src.startsWith("\"\"\"\"", i)) { out.append('"'); i++ }   // extra quotes before the closing three belong to the string
                        stack.removeAt(stack.size - 1); out.append("\"\"\""); i += 3
                    }
                    at("\${") -> { stack.add(intArrayOf(CODE, 0)); out.append("\${"); i += 2 }
                    else -> { out.append(src[i]); i++ }
                }
            }
        }
        return out.toString()
    }
}
