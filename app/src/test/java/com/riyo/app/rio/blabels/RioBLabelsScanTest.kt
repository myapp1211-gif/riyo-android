package com.riyo.app.rio.blabels

import com.riyo.app.data.local.RelationshipContextEntity
import com.riyo.app.domain.rio.RelationshipContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Signed RIO Amendment B, labels part: the rules a source scan can hold, with the owner's G1-Q3 (the Rio tab's boundary is
 * Rio's single read point), G1-Q7 ("Yes, widen both": the "never on ..." scan covers every place in clause (3) and the writer
 * scan catches every writer, the Gate 7A path included), "names only on the pills", and the wording approved by name on
 * 26 Nov 2026. JVM only; reads source files, no user data.
 */
class RioBLabelsScanTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }
    private val main = File(app, "src/main/java/com/riyo/app")
    private fun rel(f: File, root: File) = f.relativeTo(root).invariantSeparatorsPath
    private fun kt(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun src(path: String) = main.resolve(path).readText()
    /** Code without comments. */
    private fun bare(t: String) = t.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }

    /** Anything that names Rio's relationship context or its labels. */
    private val markers = Regex("RelationshipContext|relationship_context|RelationshipRepository|domain\\.rio|label2|label3|RelationshipLabels|RioLabelWords|RelationshipLabelsEditor")

    /**
     * Every file allowed to name them (gate review section 3 at da0b4317, re-read at d5c9203c, plus this build's two new files).
     * Restated in the circles build (circles phase 0 R4, P-18; the owner's Q-R3b "widened by named files"): the same 19 plus exactly
     * the new circle files that name a marker (RioCircleWords.kt stays marker-free and unlisted).
     */
    private val allowed = setOf(
        "RiyoApplication.kt", "data/local/Daos.kt", "data/local/DataInventory.kt", "data/local/Entities.kt", "data/local/RiyoDatabase.kt",
        "data/repository/PeopleRepository.kt", "data/repository/PersonPurge.kt", "data/repository/RelationshipRepository.kt",
        "domain/rio/RelationshipSuggestions.kt", "domain/rio/Relationships.kt", "domain/rio/Rituals.kt",
        "ui/PeopleViewModel.kt", "ui/people/NoKeyboardLearning.kt", "ui/people/PeopleScreen.kt", "ui/people/RelationshipSuggestionsUi.kt",
        "ui/people/RioBoundary.kt", "ui/people/RioLabelWords.kt", "ui/people/RitualsUi.kt", "ui/screens/SettingsScreen.kt",
        "domain/rio/Circles.kt", "ui/people/RioCircles.kt", "ui/people/RioCirclePicture.kt",
    )

    // ------------------------------------------------------------------ clause (3), G1-Q7: never anywhere else

    @Test fun t26_b3_g1q7_labelsNeverReachHomeRelayLockScreenNotificationsWidgetTilesTioMirrorEvidenceOrTheSharedLayer() {
        val roots = listOf("src/main/java", "src/tools/java", "src/release/java", "src/debug/java").map { File(app, it) }.filter { it.isDirectory }
        val naming = roots.flatMap { r -> kt(r).filter { markers.containsMatchIn(it.readText()) }.map { rel(it, File(r, "com/riyo/app")) } }.toSet()
        assertTrue("only Rio's own files and the Core plumbing name relationship context or labels: ${naming - allowed}", naming.all { it in allowed })
        assertTrue("sanity: the scan sees them", naming.containsAll(setOf("ui/people/PeopleScreen.kt", "data/repository/RelationshipRepository.kt")))
        // Each place clause (3) names, by its code, explicitly (a directory counts every file in it).
        val places = mapOf(
            "Home" to listOf("ui/HomeFlow.kt", "ui/HomeUiState.kt", "ui/screens/HomeScreen.kt"),
            "Relay" to listOf("service/RelayPoster.kt", "domain/engine/RelayBundle.kt"),
            "the lock screen and notifications" to listOf("service", "ui/lock"),
            "the widget" to listOf("service/Outside.kt"),
            "Quick Settings tiles" to listOf("service/ModeTileService.kt", "service/ContactsOnlyTileService.kt"),
            "Tio" to listOf("domain/life", "ui/life", "ui/TrioViewModel.kt"),
            "the Life Mirror" to listOf("domain/mirror", "ui/mirror", "ui/MirrorViewModel.kt"),
            "the evidence layer and the Shared Life Event Layer" to listOf("evidence"),
            "sharing (XD-11: template and name only)" to listOf("ui/BirthdayCardUi.kt"),
            "the Privacy Center (its hidden list shows names only)" to listOf("ui/screens/PrivacyCenterScreen.kt"),
        )
        places.forEach { (place, paths) ->
            paths.forEach { p ->
                val f = main.resolve(p)
                assertTrue("$place: $p exists", f.exists())
                (if (f.isDirectory) kt(f) else listOf(f)).forEach { assertFalse("$place: ${rel(it, main)} names Rio's labels", markers.containsMatchIn(it.readText())) }
            }
        }
        assertFalse("no evidence trigger on relationship context", src("data/local/EvidenceTriggers.kt").contains("relationship_context"))
    }

    // ------------------------------------------------------------------ G1-Q3, G1-Q7: one read point

    @Test fun t27_g1q3_everyDisplayReaderOfRelationshipContextGoesThroughRioBoundary() {
        val all = kt(main)
        fun callers(re: Regex) = all.filter { re.containsMatchIn(bare(it.readText())) }.map { rel(it, main) }.toSet()
        assertEquals("one subscriber of every context row", setOf("ui/PeopleViewModel.kt"), callers(Regex("relationships\\.observe\\(\\)")))
        assertEquals("the one single-row read outside Rio is Core's Gate 7A check (active people only)", setOf("data/repository/PeopleRepository.kt"),
            callers(Regex("\\b(relationships|rio)\\.get\\(")))
        assertEquals("nobody but Rio's repository reads the table itself", emptySet<String>(),
            callers(Regex("relationships\\(\\)\\.(observeAll|get)\\(")) - "data/repository/RelationshipRepository.kt")
        val vm = bare(src("ui/PeopleViewModel.kt"))
        assertTrue(vm.contains("RioBoundary.forActivePeople(active, rio.context"))
        assertTrue("the screen state gets only what the boundary returns", vm.contains("context = read.context"))
        assertFalse("never the raw rows", Regex("context = rio\\.context|context = ctx\\b").containsMatchIn(vm))
        assertTrue("sealed people are dropped there", bare(src("ui/people/RioBoundary.kt")).contains("context = context.filterKeys { it in activeUids }"))
    }

    // ------------------------------------------------------------------ G1-Q7, L-2: every writer, any receiver

    @Test fun t28_g1q7_everyWriterOfRelationshipContext_anyReceiver_includingTheGate7aPath() {
        val writer = Regex("\\b([A-Za-z_]+)\\.(setRelationshipLabel|addRelationshipLabel|editRelationshipLabel|removeRelationshipLabel|setNote|setSeason|setSuggestions|removeContext)\\(")
        val roots = listOf("src/main/java", "src/tools/java", "src/release/java", "src/debug/java").map { File(app, it) }.filter { it.isDirectory }
        val calls = roots.flatMap { r -> kt(r).flatMap { f -> writer.findAll(bare(f.readText())).map { Triple(rel(f, File(r, "com/riyo/app")), it.groupValues[1], it.groupValues[2]) }.toList() } }
            .filter { it.first != "data/repository/RelationshipRepository.kt" }.toSet()
        val receivers = calls.map { it.second }.toSet()
        assertTrue("an unknown receiver needs a look: $receivers", receivers.all { it in setOf("relationships", "rio", "vm", "mirror") })
        val rioWrites = calls.filter { it.second == "relationships" || it.second == "rio" }.map { it.first to it.third }.toSet()
        assertEquals("Rio's repository is written only by the Rio tab's view model and, for the note only, Core's Gate 7A \"Use as context\"",
            setOf("ui/PeopleViewModel.kt" to "addRelationshipLabel", "ui/PeopleViewModel.kt" to "editRelationshipLabel", "ui/PeopleViewModel.kt" to "removeRelationshipLabel",
                "ui/PeopleViewModel.kt" to "setNote", "ui/PeopleViewModel.kt" to "setSeason", "ui/PeopleViewModel.kt" to "setSuggestions", "ui/PeopleViewModel.kt" to "removeContext",
                "data/repository/PeopleRepository.kt" to "setNote"), rioWrites)
        val viaVm = calls.filter { it.second == "vm" && it.third.contains("RelationshipLabel") }.map { it.first }.toSet()
        assertEquals("label actions come only from the person page", setOf("ui/people/PeopleScreen.kt"), viaVm)
        assertTrue("the mirror's setNote is the Mirror's own notes", calls.filter { it.second == "mirror" }.all { it.first == "ui/MirrorViewModel.kt" && it.third == "setNote" })
    }

    // ------------------------------------------------------------------ clause (4): never analysed

    @Test fun t29_b4_labelsAreNeverAnalysed_orLogged() {
        val readsLabels = Regex("label2|label3|\\.labels\\b|ctx\\??\\.label\\b|RioLabelWords")
        val mayRead = setOf("domain/rio/Relationships.kt", "data/repository/RelationshipRepository.kt", "data/local/Entities.kt", "data/local/RiyoDatabase.kt",
            "ui/people/PeopleScreen.kt", "ui/people/RioLabelWords.kt", "ui/people/NoKeyboardLearning.kt")
        (allowed - mayRead).forEach { p -> assertFalse("$p reads a label", readsLabels.containsMatchIn(bare(src(p)))) }
        assertFalse("suggestions never read a label", Regex("\\.label\\b|labels").containsMatchIn(bare(src("domain/rio/RelationshipSuggestions.kt"))))
        listOf("domain/rio/Relationships.kt", "data/repository/RelationshipRepository.kt", "ui/people/PeopleScreen.kt", "ui/people/RioLabelWords.kt", "ui/people/NoKeyboardLearning.kt").forEach { p ->
            listOf("Log.", "PilotLog", "println(", "Timber").forEach { assertFalse("$p logs ($it)", bare(src(p)).contains(it)) }
        }
        val rules = bare(src("domain/rio/Relationships.kt"))
        listOf("sorted", "sortedBy", "count {", "groupBy", "score").forEach { assertFalse("no label is sorted, counted or scored ($it)", rules.contains(it)) }
    }

    // ------------------------------------------------------------------ clause (2), (6), (8)

    @Test fun t07_b3b_noCategoryFieldOrValue_andT30_b8_noPrivateNoteOrNewTable() {
        listOf(RelationshipContext::class.java, RelationshipContextEntity::class.java).forEach { k ->
            val f = k.declaredFields.map { it.name.lowercase() }
            listOf("category", "relationship", "type", "kind", "important", "priority", "note2", "privatenote").forEach { bad -> assertFalse("${k.simpleName} has '$bad'", f.any { it.contains(bad) }) }
        }
        assertEquals(setOf("personUid", "label", "contextNote", "season", "seasonSetAt", "suggestions", "pausedUntilDay", "updatedAt", "label2", "label3"),
            RelationshipContextEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) || it.isSynthetic }.map { it.name }.toSet())
        kt(main).forEach { assertFalse("${rel(it, main)}: no private note in this part", Regex("PrivateNote|private_notes").containsMatchIn(it.readText())) }
    }

    @Test fun t18_b6_noAutomaticExpiry_onlyTheTwoKnownDeletes() {
        val daos = src("data/local/Daos.kt")
        assertEquals("by person (Remove context, purge) and all (Clear people, Forget all)", 2, Regex("DELETE FROM relationship_context").findAll(daos).count())
        assertTrue(daos.contains("@Query(\"DELETE FROM relationship_context WHERE personUid = :uid\")")); assertTrue(daos.contains("@Query(\"DELETE FROM relationship_context\")"))
        assertFalse("retention never touches context or labels", markers.containsMatchIn(src("data/repository/Retention.kt").replace("db.relationships().deleteEndedNotNow", "")))
    }

    // ------------------------------------------------------------------ the owner's "names only on the pills"

    /**
     * Restated in the Look 2 build (Look 2 plan R5 P-11; OC-22 (a)): Everyone is rows now, so the same five assertions apply to the
     * rows' bodies (EveryoneRows and EveryoneRow, each cut to its closing brace), and the last line to the rows' call.
     */
    @Test fun t21_namesOnlyOnThePills_scan() {
        val screen = src("ui/people/PeopleScreen.kt")
        val rows = bare(screen.substringAfter("private fun EveryoneRows(").substringBefore("\n}\n") + "\n" + screen.substringAfter("private fun EveryoneRow(").substringBefore("\n}\n"))
        assertTrue(rows.contains("Text(p.name"))
        assertEquals("the rows read the person's name and initial only", setOf("name", "initial", "id"), Regex("\\bp\\.(\\w+)").findAll(rows).map { it.groupValues[1] }.toSet())
        assertEquals("the row itself reads the name and initial only", setOf("name", "initial"),
            Regex("\\bp\\.(\\w+)").findAll(bare(screen.substringAfter("private fun EveryoneRow(").substringBefore("\n}\n"))).map { it.groupValues[1] }.toSet())
        listOf("\\blabels?\\b", "\\bctx\\b", "context", "RioLabelWords", "\\bui\\b").forEach { assertFalse("the rows read '$it'", Regex(it).containsMatchIn(rows)) }
        assertTrue("rows are given only the person", screen.contains("EveryoneRows(everyone) { nav.to(com.riyo.app.ui.Routes.person(it)) }"))
    }

    // ------------------------------------------------------------------ wording approved by name (26 Nov 2026)

    @Test fun t37_everyNewWordIsExactlyAsApprovedByName() {
        val words = com.riyo.app.ui.people.RioLabelWords
        assertEquals("Add another label", words.ADD_ANOTHER)
        assertEquals("Remove", words.REMOVE)
        assertEquals("Up to 3 labels, shown in the order you added them.", words.CAP)
        assertEquals("Riyo asks your keyboard not to learn what you type in your labels and context. Some keyboards may not follow this.", words.KEYBOARD)
        assertEquals(", ", words.SEPARATOR)
        assertEquals(listOf(words.ADD_ANOTHER, words.REMOVE, words.CAP, words.KEYBOARD, words.SEPARATOR), words.ALL)
        val file = src("ui/people/RioLabelWords.kt")
        assertEquals("each marked approved", words.ALL.size, Regex("// owner-approved wording 26 Nov 2026 \\(B labels phase 0 dialog\\)").findAll(file).count())
        assertFalse(file.contains("PROPOSED"))
        val privacy = src("ui/screens/PrivacyCenterScreen.kt")
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026: "because my Stage 1A
        // wording line changes the Privacy Center paragraph"): the approved merged paragraph (LINE1), which keeps W-5b, exactly.
        // Restated at equal strength in the circles build (circles phase 0 R4, under the owner's standing build delegation (Master's pin P-19)): the
        // merged paragraph naming circles (W-C32, a DRAFT for approval by name), exactly, and W-5b kept.
        assertTrue("the merged paragraph naming circles (circles phase 0, for approval by name) exactly", privacy.contains("Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), your circles (the name you give each, who is in it and, if you move it, its place in the RIO Circle picture), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone."))
        assertTrue("W-5b kept", privacy.contains("(a name, up to 3 labels and the relationship context you write, the date)"))
        assertFalse("the untrue contact-link claim is gone", privacy.contains("a link to open the contact"))
        assertTrue("W-6 exactly", src("data/local/DataInventory.kt").contains(
            "\"RIO: your labels (up to 3, in the order you added them), Season, context note and suggestions boundary per person (keyed by the Core Person uid); removed with the person\""))
        assertEquals("the header joins the labels, in the order added, with W-7 only", "Mom, Mentor", words.header(listOf("Mom", "Mentor")))
        assertEquals(null, words.header(emptyList()))
    }
}
