package com.riyo.app.lio.stage1a

import com.riyo.app.ui.lio.LioCentreWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Signed Lio Stage 1A R7: source scans. The in-scope part of T13, and N04, N16, N17, N22, N23, N30, N32; the key names; every
 * new word exactly as approved; the identity-trigger lists; nothing in the rules backup. Reads sources only.
 */
class LioStage1AScanTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/java/com/riyo/app").isDirectory }
    private val main = File(app, "src/main/java/com/riyo/app")
    private fun src(path: String) = main.resolve(path).readText()
    /** Code without comments (string literals stay). */
    private fun code(t: String) = t.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") {
        // A "//" inside a string literal (a URL) is not in any Stage 1A file; cut at the first "//" outside quotes.
        var q = false; var cut = it.length
        for (i in 0 until it.length - 1) { if (it[i] == '"' && (i == 0 || it[i - 1] != '\\')) q = !q; if (!q && it[i] == '/' && it[i + 1] == '/') { cut = i; break } }
        it.substring(0, cut)
    }
    private fun kt(dir: String) = main.resolve(dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun rel(f: File) = f.relativeTo(main).invariantSeparatorsPath

    /** The Stage 1A code paths (domain, store, screens). */
    private val stage1aFiles = listOf("domain/lio/ExperienceBook.kt", "domain/lio/Collections.kt", "data/repository/LioCentreRepository.kt",
        "ui/lio/ExperienceBookSection.kt", "ui/lio/CollectionsUi.kt", "ui/lio/LioCentrePages.kt", "ui/lio/LioCentreWords.kt", "ui/lio/LioLook.kt")
    /** The Stage 1A DAO, cut from Daos.kt. */
    private fun dao(): String { val t = src("data/local/Daos.kt"); val i = t.indexOf("interface LioCentreDao"); return t.substring(i, t.indexOf("\n}\n", i)) }
    private val markers = Regex("""ExperienceBook|LioCentre|lioCentre|memory_star|book_exclusion|collection_member|`collection`|LioCollection|MemoryStar|BookExclusion|CollectionEntity|CollectionMember|ebSchedule|ebCadence|ebStartMonth|ebFallback|eb_schedule|eb_cadence|eb_rolling|eb_fallback""")

    @Test fun noSnapshotOrExclusionCodePathReadsMomentText() {
        // T13, in-scope part: the exclusion, star and collection paths read no words, labels or place. Stage 1A has no snapshot code.
        val words = Regex("""\.notes\b|\.title\b|\.labels\b|placeKey|placeLabel|\bnotes\b|\btitle\b""")
        listOf("domain/lio/ExperienceBook.kt", "domain/lio/Collections.kt", "data/repository/LioCentreRepository.kt").forEach { f ->
            assertFalse(f, words.containsMatchIn(code(src(f))))
        }
        assertFalse("the Stage 1A DAO reads no words", Regex("""notes|title|label|placeKey|placeLabel""").containsMatchIn(dao()))
        assertTrue("no snapshot code exists in Stage 1A", main.walkTopDown().filter { it.isFile && it.extension == "kt" }.none { code(it.readText()).contains("experience_snapshot") || code(it.readText()).contains("Snapshot") && rel(it).startsWith("domain/lio") })
    }

    @Test fun noStage1ATableHasAPersonColumn() {
        val schema = File(app, "schemas/com.riyo.app.data.local.RiyoDatabase/32.json").readText()
        listOf("memory_star", "book_exclusion", "collection", "collection_member").forEach { t ->
            val sql = Regex("\"tableName\": \"$t\",\\s*\"createSql\": \"([^\"]*)\"").find(schema)!!.groupValues[1]
            assertFalse("$t: $sql", Regex("(?i)person|people|contact|name`? TEXT NOT NULL, `?person").containsMatchIn(sql))
        }
        val entities = src("data/local/Entities.kt").let { t -> t.substring(t.indexOf("data class MemoryStarEntity"), t.indexOf("data class CollectionMemberEntity")).let { it + t.substring(t.indexOf("data class CollectionMemberEntity")).lines().first() } }
        assertFalse(Regex("(?i)person|people").containsMatchIn(code(entities)))
    }

    @Test fun noCountBesideACollectionOrInAMonthHeading() {
        listOf("ui/lio/ExperienceBookSection.kt", "ui/lio/CollectionsUi.kt", "ui/lio/LioCentrePages.kt").forEach { f ->
            val body = code(src(f)).lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
            assertFalse("$f shows no count", Regex("""(?i)\.size(?![\w(])|count""").containsMatchIn(body))
        }
        assertEquals("September 2026", com.riyo.app.domain.lio.ExperienceBook.monthHeading(java.time.YearMonth.of(2026, 9)))
    }

    @Test fun collectionNamesNeverReachHomeWidgetNotificationLockScreenDiagnosticsOrLogs() {
        val allowed = setOf("RiyoApplication.kt", "ui/LioViewModel.kt", "ui/RiyoApp.kt", "data/local/Daos.kt", "data/local/Entities.kt", "data/local/RiyoDatabase.kt",
            "data/local/DataInventory.kt", "data/local/IdentityTriggers.kt", "data/prefs/SettingsRepository.kt", "data/repository/LioRepository.kt",
            "data/repository/LioCentreRepository.kt")
        val naming = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.filter { markers.containsMatchIn(code(it.readText())) }.map { rel(it) }
            .filter { !it.startsWith("ui/lio/") && !it.startsWith("domain/lio/") }.toSet()
        assertTrue("Stage 1A is named only by Lio and the Core plumbing: ${naming - allowed}", naming.all { it in allowed })
        // No Stage 1A file logs anything.
        stage1aFiles.forEach { f -> assertFalse(f, Regex("""\bLog\.|PilotLog|println\(""").containsMatchIn(code(src(f)))) }
    }

    @Test fun nothingFromExperienceBookOrCollectionsOnHomeWidgetGlanceOrNotifications() {
        val places = listOf("ui/HomeFlow.kt", "ui/HomeUiState.kt", "ui/screens/HomeScreen.kt", "ui/ViewModels.kt", "service", "ui/lock", "ui/dio", "ui/design")
        places.flatMap { p -> main.resolve(p).let { if (it.isDirectory) kt(p) else listOf(it) } }.forEach { f ->
            assertFalse("${rel(f)} names a Stage 1A store", markers.containsMatchIn(code(f.readText())))
        }
    }

    @Test fun noBackgroundWorkerOrNotificationForCompletedPeriods() {
        val banned = Regex("""WorkManager|Worker\b|AlarmManager|JobScheduler|NotificationManager|NotificationCompat|BroadcastReceiver|PendingIntent|postNotification|Glance""")
        stage1aFiles.forEach { f -> assertFalse(f, banned.containsMatchIn(code(src(f)))) }
        assertFalse(banned.containsMatchIn(code(src("ui/LioViewModel.kt"))))
        val manifest = File(app, "src/main/AndroidManifest.xml").readText()
        assertFalse("no Stage 1A component", Regex("(?i)experience|lio\\.centre|collection").containsMatchIn(manifest))
    }

    @Test fun mirrorTioAndHomeReadNoStage1ATable() {
        listOf("domain/mirror", "ui/mirror", "domain/life", "ui/life", "evidence").flatMap { kt(it) }
            .plus(listOf("ui/MirrorViewModel.kt", "ui/TrioViewModel.kt", "ui/HomeFlow.kt", "ui/HomeUiState.kt").map { main.resolve(it) })
            .forEach { f -> assertFalse(rel(f), markers.containsMatchIn(code(f.readText()))) }
    }

    /** N32: the word list is the G3 design check's (BANNED in the designer's check.py); L2272 decided no list, so this is engineering's reading. */
    @Test fun lioStringsContainNoBannedWord() {
        val banned = listOf("can.t be undone", "LIO Centre", "\\bpreserv", "\\bplans?\\b", "\\bsnapshot", "\\bstreak", "\\bscore", "\\bbadge", "\\bZone", "\\bMeet\\b",
            "\\bphoto", "\\bvideo", "\\bmedia\\b", "\\b\\d+ (moments|Moments|entries|items|collections|selected|members)\\b").map { Regex(it) }
        LioCentreWords.ALL.forEach { w -> banned.forEach { b -> assertFalse("'$w' has '${b.pattern}'", b.containsMatchIn(w)) } }
        // No new literal on Lio's screens says "LIO Centre" or the held sentence.
        (stage1aFiles + listOf("ui/lio/LioScreen.kt", "ui/lio/MomentCapture.kt", "ui/LioViewModel.kt")).forEach { f ->
            val c = code(src(f))
            assertFalse("$f: no 'LIO Centre' on screen", c.contains("LIO Centre"))
            assertFalse("$f: 'This can't be undone.' stays held (row 4)", c.contains("can't be undone") || c.contains("can\\'t be undone"))
        }
    }

    @Test fun theFiveKeys_haveTheirNames_andNoneSaysZone() {
        // R7's four and the signed nine-month amendment R2's anchor year.
        val keys = listOf("eb_schedule_enabled", "eb_cadence", "eb_rolling_start_month", "eb_fallback_tz", "eb_nine_month_anchor_year")
        val settings = src("data/prefs/SettingsRepository.kt")
        keys.forEach { k -> assertTrue(k, settings.contains("PreferencesKey(\"$k\")")); assertFalse(k, k.contains("zone")) }
    }

    @Test fun everyNewWordIsExactlyAsApproved() {
        val w = LioCentreWords
        val expected = linkedMapOf(
            w.EXPERIENCE_BOOK to "Experience Book", w.PERIOD to "Period", w.MONTHLY to "Monthly", w.THREE_MONTHS to "3 months", w.SIX_MONTHS to "6 months",
            w.NINE_MONTHS to "9 months", w.YEARLY to "Yearly", w.CHOOSE_DATES to "Choose dates", w.SHOW_FINISHED to "Show finished periods",
            w.SHOW_FINISHED_HELP to "Off unless you turn it on. A finished period shows here the next time you open Lio.", w.START_MONTH to "Start month",
            w.FALLBACK to "Time zone used for older Moments", w.FALLBACK_HELP to "Only for Moments saved without their own time zone. It changes only if you change it here.",
            w.STAR to "Star", w.REMOVE_STAR to "Remove star", w.LEAVE_OUT to "Leave out of this book", w.BRING_BACK to "Bring back",
            w.LEFT_OUT_EARLIER to "Left out of earlier books", w.DELETE to "Delete", w.COLLECTIONS to "Collections", w.NEW_COLLECTION to "New collection",
            w.NAME to "Name", w.RENAME to "Rename", w.ADD_TO_COLLECTION to "Add to collection", w.REMOVE_FROM_COLLECTION to "Remove from this collection",
            w.NAME_WARNING to "Names are shown as you type them and aren't anonymised. Avoid putting sensitive personal details in a name.",
            w.DELETE_COLLECTION_TITLE to "Delete this collection?", w.DELETE_COLLECTION_BODY to "This removes the collection only. Your Moments stay.",
            w.FORGET_ONE_TITLE to "Forget this Moment?",
            w.FORGET_ONE_BODY to "It also leaves any collections it's in and loses its star and any left-out marks. You can undo this right after.",
            w.KEPT to "Kept until you delete it.",
            w.FORGET_ALL_BODY to "Every remembered moment, including the ones you logged, and its links to people, your place and activity labels, every possible moment, your muted places, your collections, your stars and your left-out marks are deleted from this phone; the people themselves stay.",
            w.FORGET to "Forget", w.CANCEL to "Cancel", w.SAVE to "Save", w.STARRED_ONLY to "Starred only", w.CHANGE_DATES to "Change dates",
            w.MORE_OPTIONS to "More options", w.CLOSE_SELECTION to "Close selection", w.MOVE_UP to "Move up", w.MOVE_DOWN to "Move down", w.SELECT to "Select")
        expected.forEach { (actual, approved) -> assertEquals(approved, actual) }
        assertEquals("Your October 2026 book is ready.", w.ready("October 2026"))
        val file = src("ui/lio/LioCentreWords.kt")
        val constants = Regex("""^\s*const val [A-Z_]+ = """, RegexOption.MULTILINE).findAll(file).count()
        assertEquals("every word carries its approval mark", constants, Regex("""^\s*const val [A-Z_]+ = ".*" // approved: """, RegexOption.MULTILINE).findAll(file).count())
        assertEquals(constants, w.ALL.size)
        assertFalse(file.contains("PROPOSED"))
        // Each word is used where it was approved: the Forget-all body is W-N22 and the title and buttons stay as shipped.
        val screen = src("ui/lio/LioScreen.kt")
        assertTrue(screen.contains("text = { Text(LioCentreWords.FORGET_ALL_BODY) }"))
        assertTrue(screen.contains("title = { Text(\"Forget all Lio moments?\") }"))
        // Restated in the Look 2 build, stronger (Look 2 plan R5 P-45; C-28, E-24, D-10): the Forget all confirm is the destructive
        // pill, its words in onErrorContainer on an errorContainer fill (the fill pinned too, in the same dialog); the title and body
        // lines above are unchanged, and "This can't be undone." stays held.
        val dialog = screen.substring(screen.indexOf("title = { Text(\"Forget all Lio moments?\") }")).substringBefore("dismissButton")
        assertTrue(screen.contains("Text(\"Forget all\", color = MaterialTheme.colorScheme.onErrorContainer)") && screen.contains("{ Text(\"Cancel\") }"))
        assertTrue(dialog.contains("containerColor = MaterialTheme.colorScheme.errorContainer"))
    }

    @Test fun identityTriggers_collectionIsLater_tablesUnchanged_andNothingInTheRulesBackup() {
        val triggers = src("data/local/IdentityTriggers.kt")
        // Restated at equal strength in the circles build (circles phase 0 R4 F-5), under the owner's standing build delegation (Master's pin P-29): rio_circles joins LATER after collection; Stage 1A's collection stays in it.
        assertTrue(triggers.contains("val LATER = listOf(\"relationship_intentions\", \"relationship_anchors\", \"collection\", \"rio_circles\")"))
        assertTrue(triggers.contains("val TABLES = listOf(\"lio_memories\", \"user_labels\", \"people\", \"life_moments\", \"behaviour_goals\", \"behaviour_experiments\", \"rules\", \"reminders\")"))
        assertFalse("the rules backup holds no Stage 1A table or key", markers.containsMatchIn(code(src("data/repository/RulesBackup.kt"))))
        val export = src("data/repository/NotificationRepository.kt").lines().single { it.contains("fun exportSetup") }
        assertFalse(markers.containsMatchIn(export))
    }
}
