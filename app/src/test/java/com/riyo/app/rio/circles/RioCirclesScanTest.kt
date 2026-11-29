package com.riyo.app.rio.circles

import androidx.compose.ui.graphics.Color
import com.riyo.app.ui.theme.RioCircleTones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Signed RIO Amendment A (circles): the rules a source scan can hold (circles phase 0 R4, section 4, T-X1 to T-X14; T-X15 comes
 * with the Look 1 registration). Who writes circles, where circles may be named, the one read point, the schema's columns, who reads
 * a place, no evidence trigger, every literal an approved or draft word, the wording, no count, the keyboard flag, no drawing, the
 * colours (Q12 (b), with builder conditions R4-L4 and R4-L5), nothing triggered, and the version. JVM only; no user data.
 */
class RioCirclesScanTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }
    private val main = File(app, "src/main/java/com/riyo/app")
    private fun src(path: String) = main.resolve(path).readText()
    private fun rel(f: File, root: File) = f.relativeTo(root).invariantSeparatorsPath
    private fun kt(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    /** Code without comments; string literals kept (the walk ScreenFlowsGuardTest uses). */
    private fun code(s: String): String {
        val out = StringBuilder(); var i = 0; val n = s.length
        while (i < n) {
            val c = s[i]
            when {
                c == '"' -> { var j = i + 1; while (j < n && s[j] != '"' && s[j] != '\n') { if (s[j] == '\\') j++; j++ }; out.append(s, i, minOf(j + 1, n)); i = j + 1 }
                s.startsWith("//", i) -> { while (i < n && s[i] != '\n') i++ }
                s.startsWith("/*", i) -> {
                    var depth = 1; i += 2
                    while (i < n && depth > 0) { if (s.startsWith("/*", i)) { depth++; i += 2 } else if (s.startsWith("*/", i)) { depth--; i += 2 } else i++ }
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }
    private fun literals(text: String): Set<String> = Regex("\"((?:\\\\.|[^\"\\\\\\n])*)\"").findAll(code(text)).map { it.groupValues[1] }.toSet()
    /** Code without comments and without the text inside string literals. */
    private fun bare(text: String): String = Regex("\"((?:\\\\.|[^\"\\\\\\n])*)\"").replace(code(text), "\"\"")

    private val roots = listOf("src/main/java", "src/tools/java", "src/release/java", "src/debug/java").map { File(app, it) }.filter { it.isDirectory }

    private val circleFiles = listOf("domain/rio/Circles.kt", "ui/people/RioCirclePicture.kt", "ui/people/RioCircles.kt", "ui/people/RioCircleWords.kt")
    private val uiCircleFiles = listOf("ui/people/RioCircleWords.kt", "ui/people/RioCircles.kt", "ui/people/RioCirclePicture.kt")

    // ------------------------------------------------------------------ T-X1 [A 3]

    @Test fun t_x1_writers_onlyTheRioTabsViewModel_fromUserTaps_andNoWholeSetReplace() {
        val writer = Regex("\\b([A-Za-z_]+)\\.(makeCircle|renameCircle|moveCircle|deleteCircle|addToCircle|removeFromCircle|setInCircle)\\(")
        val calls = roots.flatMap { r -> kt(r).flatMap { f -> writer.findAll(code(f.readText())).map { Triple(rel(f, File(r, "com/riyo/app")), it.groupValues[1], it.groupValues[2]) }.toList() } }
            .filter { it.first != "data/repository/RelationshipRepository.kt" }
        val storeWrites = calls.filter { it.second == "relationships" || it.second == "rio" }.map { it.first }.toSet()
        assertEquals("the circle writers of RelationshipRepository are called only by the Rio tab's view model", setOf("ui/PeopleViewModel.kt"), storeWrites)
        val viaVm = calls.filter { it.second == "vm" }.map { it.first }.toSet()
        assertTrue("its circle actions come only from the circles screens and the Rio tab: $viaVm",
            viaVm.isNotEmpty() && viaVm.all { it in setOf("ui/people/RioCircles.kt", "ui/people/RioCirclePicture.kt", "ui/people/PeopleScreen.kt") })
        val receivers = calls.map { it.second }.toSet()
        assertTrue("an unknown receiver needs a look: $receivers", receivers.all { it in setOf("relationships", "rio", "vm", "dao", "c") })
        val repo = code(src("data/repository/RelationshipRepository.kt")); val daos = code(src("data/local/Daos.kt"))
        listOf("setMembers", "replaceMembers", "replaceCircle", "setCircleMembers").forEach { assertFalse("no whole-set API ($it)", repo.contains(it) || daos.contains(it)) }
        assertFalse(Regex("INSERT OR REPLACE INTO `?rio_circle").containsMatchIn(daos))
        assertFalse("no upsert of a circle row", Regex("@androidx\\.room\\.Upsert\\s+suspend fun \\w+\\(\\w+: RioCircle").containsMatchIn(daos))
    }

    // ------------------------------------------------------------------ T-X2 [A 4; A (10)]

    private val pattern = Regex("RioCircle|rio_circles|rio_circle_members|observeCircles|RioCircleLayout")

    /** The allowed set, by name (R2, L-1; R3, R2-L1): 14 files, or 15 with F-20 (Q12 (b), as built). */
    private val allowed = setOf("data/local/RiyoDatabase.kt", "data/local/Entities.kt", "data/local/Daos.kt", "data/local/IdentityTriggers.kt", "data/local/DataInventory.kt",
        "data/repository/RelationshipRepository.kt", "domain/rio/Circles.kt", "ui/PeopleViewModel.kt", "ui/people/RioBoundary.kt", "ui/people/PeopleScreen.kt",
        "ui/people/RioCircles.kt", "ui/people/RioCirclePicture.kt", "ui/RiyoApp.kt", "ui/people/RioCircleWords.kt", "ui/theme/RioCircleTones.kt")

    @Test fun t_x2_circlesAreNamedOnlyByTheAllowedFiles_neverOnHomeRelayServiceTioMirrorEvidenceSharingLioDioMioOrThePrivacyCenterCode() {
        assertEquals(15, allowed.size)
        val naming = roots.flatMap { r -> kt(r).filter { pattern.containsMatchIn(it.readText()) }.map { rel(it, File(r, "com/riyo/app")) } }.toSet()
        assertTrue("only the allowed files name circles: ${naming - allowed}", naming.all { it in allowed })
        assertTrue("sanity: the scan sees them", naming.containsAll(setOf("data/repository/RelationshipRepository.kt", "ui/people/RioCirclePicture.kt", "ui/theme/RioCircleTones.kt")))
        val places = mapOf(
            "Home" to listOf("ui/HomeFlow.kt", "ui/HomeUiState.kt", "ui/screens/HomeScreen.kt"),
            "Relay" to listOf("service/RelayPoster.kt", "domain/engine/RelayBundle.kt"),
            "the lock screen, notifications, widget and tiles" to listOf("service", "ui/lock"),
            "Tio" to listOf("domain/life", "ui/life", "ui/TrioViewModel.kt"),
            "the Life Mirror" to listOf("domain/mirror", "ui/mirror", "ui/MirrorViewModel.kt"),
            "the evidence layer" to listOf("evidence"),
            "sharing" to listOf("ui/BirthdayCardUi.kt"),
            "Lio" to listOf("ui/lio", "domain/lio", "ui/LioViewModel.kt"),
            "Dio" to listOf("ui/dio"),
            "Mio" to listOf("domain/mio", "ui/mio"),
            "the Privacy Center code (W-C32 is a literal there)" to listOf("ui/screens/PrivacyCenterScreen.kt"),
        )
        places.forEach { (place, paths) ->
            paths.forEach { p ->
                val f = main.resolve(p)
                assertTrue("$place: $p exists", f.exists())
                (if (f.isDirectory) kt(f) else listOf(f)).forEach { assertFalse("$place: ${rel(it, main)} names circles", pattern.containsMatchIn(it.readText())) }
            }
        }
    }

    // ------------------------------------------------------------------ T-X3 (C-Q4)

    @Test fun t_x3_oneReadPoint() {
        val callers = kt(main).filter { Regex("relationships\\.observeCircles\\(\\)").containsMatchIn(code(it.readText())) }.map { rel(it, main) }.toSet()
        assertEquals("one subscriber of every circle", setOf("ui/PeopleViewModel.kt"), callers)
        val vm = code(src("ui/PeopleViewModel.kt"))
        assertTrue("the screen state gets only what the boundary returns", vm.contains("circles = read.circles"))
        assertFalse("never the raw rows", Regex("circles = rio\\.circles\\b").containsMatchIn(vm))
        assertTrue(vm.contains("RioBoundary.forActivePeople(active, rio.context, rio.intentions, rio.rituals, rio.suppressions, rio.circles)"))
        assertTrue("sealed members are dropped there", code(src("ui/people/RioBoundary.kt")).contains("circles = circles.map { c -> c.copy(memberUids = c.memberUids.filterTo(HashSet()) { it in activeUids }) }"))
    }

    // ------------------------------------------------------------------ T-X4 [A 2]

    private val schema33 get() = File(app, "schemas/com.riyo.app.data.local.RiyoDatabase/33.json").readText()

    @Test fun t_x4_theCircleTablesHaveExactlyTheirColumns_noneNamedLikeACountRankOrTime() {
        fun columns(table: String): List<String> {
            val block = schema33.substringAfter("\"tableName\": \"$table\"").substringBefore("\"primaryKey\"")
            return Regex("\"columnName\": \"([^\"]+)\"").findAll(block).map { it.groupValues[1] }.toList()
        }
        assertEquals(listOf("id", "uid", "name", "place", "createdAt", "updatedAt"), columns("rio_circles"))
        assertEquals(listOf("circleUid", "personUid"), columns("rio_circle_members"))
        val bad = Regex("order|rank|priority|weight|count|score|frequency|position|last|streak|total|strength|health|days", RegexOption.IGNORE_CASE)
        (columns("rio_circles") + columns("rio_circle_members")).forEach { assertFalse("no '$it'-like column", bad.containsMatchIn(it)) }
    }

    // ------------------------------------------------------------------ T-X5 [A 2]

    @Test fun t_x5_aPlaceIsReadOnlyByTheLayoutRules_andTheStore() {
        val naming = kt(main).filter { pattern.containsMatchIn(it.readText()) }
        val readers = naming.filter { Regex("\\.place\\b(?!\\s*\\()").containsMatchIn(code(it.readText())) }.map { rel(it, main) }.toSet()
        assertTrue("place is read only by RioCircleLayout and the store: $readers",
            readers.all { it in setOf("domain/rio/Circles.kt", "data/repository/RelationshipRepository.kt", "data/local/Entities.kt", "data/local/Daos.kt") })
        val rules = code(src("domain/rio/Circles.kt"))
        assertTrue("the layout reads it", rules.substringAfter("object RioCircleLayout").contains(".place"))
        assertFalse("no sort or filter by place", Regex("sortedBy \\{ it\\.place|filter \\{ it\\.place|sortedBy \\{ \\w+\\.place").containsMatchIn(rules))
        assertTrue("A to Z by name only", rules.contains("circles.sortedBy { it.name.lowercase() }"))
    }

    // ------------------------------------------------------------------ T-X6 [A (10)]

    @Test fun t_x6_noEvidenceTrigger_identityTablesUnchanged_rioCirclesInLater() {
        assertFalse(src("data/local/EvidenceTriggers.kt").contains("rio_circle"))
        assertEquals(listOf("lio_memories", "user_labels", "people", "life_moments", "behaviour_goals", "behaviour_experiments", "rules", "reminders"), com.riyo.app.data.local.IdentityTriggers.TABLES)
        assertEquals(listOf("relationship_intentions", "relationship_anchors", "collection", "rio_circles"), com.riyo.app.data.local.IdentityTriggers.LATER)
        kt(main.resolve("evidence")).forEach { assertFalse(it.name, pattern.containsMatchIn(it.readText())) }
    }

    // ------------------------------------------------------------------ T-X7: every literal is a word of section 6 (with its id) or not shown

    /** RioCircleWords.kt: the plan's section 6 words, with their ids. Approved: L2492 (12), the R5 line (W-C05 to W-C09); the rest DRAFT. */
    private val words: Map<String, String> = mapOf(
        "RIO Circle" to "L2492", "+" to "L2492", ", and more people" to "L2492 (the + spoken)",
        "Placed A to Z. Position and arc mean nothing." to "L2492", "Placed where you put them. Position and arc mean nothing." to "L2492",
        "Show as a list" to "L2492", "Make a circle" to "L2492", "Free place" to "L2492", "Move" to "L2492",
        "Choose a free place for this circle in the picture." to "L2492", "Not available: every place in the picture is taken." to "L2492",
        "There are more circles than places in the picture, so they show as a list, A to Z." to "L2492", "Your circles" to "L2492",
        ", " to "the join in W-C05, W-C06, W-C14, W-C35",
        "RIO Circle picture. Circles A to Z: \$names. Position and arc mean nothing." to "W-C05 (R5 line)",
        "RIO Circle picture. Circles A to Z: \$names. Placed where you put them. Position and arc mean nothing." to "W-C06 (R5 line)",
        "\$circle. Shows \$first. Opens its people, A to Z." to "W-C07 (R5 line)",
        "\$circle. Shows \$first and \$second. Opens its people, A to Z." to "W-C08 (R5 line)",
        "\$circle. Shows \$first and \$second, and more people. Opens its people, A to Z." to "W-C09 (R5 line)",
        "Moving \$circle. Tap a free place." to "W-C01", "Only you move a circle. Its place means nothing." to "W-C02", "Cancel" to "W-C03", "Done" to "W-C04",
        "\$circle. Opens its people, A to Z." to "W-C10", "Circles" to "W-C11",
        "Circles are only for organising. Their order, size and place mean nothing." to "W-C12",
        "Circles A to Z, whatever their place in the picture. People in each circle A to Z." to "W-C13",
        "\$circle, \${shownAToZ.joinToString(SEPARATOR)}. Opens its people, A to Z." to "W-C14 and W-C35",
        "People in \$circle" to "W-C16", "Listed A to Z." to "W-C17", "Add or remove people" to "W-C18", "Rename" to "W-C19", "Delete circle" to "W-C20",
        "The people in it stay in Riyo." to "W-C21", "Who is in \$circle" to "W-C22",
        "Everyone A to Z. Tick to add, untick to remove. Riyo never suggests anyone." to "W-C23", "Delete \$circle?" to "W-C24", "Keep" to "W-C25", "Delete" to "W-C25",
        "Rename \$circle" to "W-C26",
        "Riyo asks your keyboard not to learn the circle names you type. Some keyboards may not follow this." to "W-C29", "Save" to "W-C30",
        "+ Add to a circle" to "W-C31", "Circles for \$name" to "W-C31", "Tick the circles you want \$name in. Riyo never adds or removes anyone." to "W-C31",
        "Your circles. Opens your circles, A to Z." to "W-C36",
        "Couldn't save this change. Nothing was changed. Try again." to "W-C37", "Couldn't delete this circle. Nothing was changed. Try again." to "W-C38",
    )

    private val circlesTags = setOf("rio-circle-name", "rio-circle-row-\$uid", "rio-circle-chip-\$uid", "rio-circles-entry", "rio-circle-move", "rio-circle-delete", "")
    private val pictureTags = setOf("rio-circle-mark-\$uid", "rio-circle-free-\$place", "rio-circle-picture", "rio-circle-emblem", "rio-circle-show-list-drawn",
        "rio-circle-make-drawn", "rio-circle-cancel-drawn", "rio-circle-done-drawn")
    /** R4.3's stroke glyphs (24-unit path data): drawings, never shown as words. */
    private val glyphPaths = setOf("M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0", "M12 11v5.5M12 7.8v.4", "M12 5v14M5 12h14",
        "M3.8 10.2a11.6 11.6 0 0 1 16.4 0", "M6.9 13.4a7.2 7.2 0 0 1 10.2 0", "M9.9 16.5a3 3 0 0 1 4.2 0")

    @Test fun t_x7_everyLiteral_isASection6Word_aTestTag_orADrawing() {
        assertEquals("ui/people/RioCircleWords.kt literals", words.keys, literals(src("ui/people/RioCircleWords.kt")))
        assertEquals("ui/people/RioCircles.kt literals (test tags, and the name sheet's empty start)", circlesTags, literals(src("ui/people/RioCircles.kt")))
        assertEquals("ui/people/RioCirclePicture.kt literals (test tags and glyph paths)", pictureTags + glyphPaths, literals(src("ui/people/RioCirclePicture.kt")))
        val file = src("ui/people/RioCircleWords.kt")
        assertEquals("the 12 approved words, each marked", 12, Regex("// owner-approved wording \\(L2492 item 5, Q-09\\)\\s*$", RegexOption.MULTILINE).findAll(file).count())
        assertEquals("the R5 line's five labels, each marked", 5, Regex("// owner-approved wording \\(R5 line, L2498 item 3; W-C0[5-9]\\)").findAll(file).count())
        assertTrue("every draft is marked", Regex("// DRAFT wording, not yet approved by name \\(W-C\\d\\d\\)").findAll(file).count() >= 30)
        assertFalse("'Choose a drawing' is not shown", file.contains("Choose a drawing"))
    }

    // ------------------------------------------------------------------ T-X8 [A 10]

    @Test fun t_x8_theWordingScan_noCloseness_rank_or_importanceWord() {
        val all = literals(src("ui/people/RioCircleWords.kt")) + literals(src("data/local/DataInventory.kt")).filter { it.startsWith("RIO: your circles") || it.startsWith("RIO: who you put") } +
            literals(src("ui/screens/PrivacyCenterScreen.kt")).filter { it.contains("your circles") }
        assertTrue("sanity: the W-C32 clause and both inventory notes are read", all.count { it.contains("circle") } > 20)
        val banned = listOf("buddy", "closest", "inner circle", "top", "favourite", "favorite", "important", "near", "nearest", "signal")
        all.forEach { w -> banned.forEach { b -> assertFalse("'$w' says '$b'", Regex("\\b${Regex.escape(b)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(w)) } }
    }

    // ------------------------------------------------------------------ T-X9 [A (7)]

    @Test fun t_x9_noCount_noPrintedSize_andNoListSizeForScreenReaders() {
        uiCircleFiles.forEach { p ->
            val c = code(src(p)).lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
            assertFalse("$p counts", Regex("""(?i)\bcount\b|count =""").containsMatchIn(c))
            assertFalse("$p prints a size", Regex("""\$\{[^}]*\.size""").containsMatchIn(c))
            assertFalse("$p reads a size", Regex("""\.size(?![\w(])""").containsMatchIn(c))
            listOf("LazyColumn", "LazyRow", "CollectionInfo", "selectableGroup(", "collectionInfo").forEach { assertFalse("$p has $it", c.contains(it)) }
        }
    }

    // ------------------------------------------------------------------ T-X10 (Q-R5)

    @Test fun t_x10_theNameFieldAsksTheKeyboardNotToLearn_andSaysSoOnce() {
        val c = code(src("ui/people/RioCircles.kt"))
        val sheet = c.substringAfter("internal fun CircleNameSheet(").substringBefore("\n}\n")
        val inside = sheet.substringAfter("NoKeyboardLearning {").substringBefore("\n            }")
        assertTrue("the name field sits inside NoKeyboardLearning", inside.contains("OutlinedTextField(") && inside.contains("CIRCLE_NAME_FIELD_TAG"))
        assertEquals("the keyboard notice, once", 1, Regex("Text\\(RioCircleWords\\.KEYBOARD").findAll(c).count())
        assertEquals("one name field", 1, Regex("OutlinedTextField\\(").findAll(c).count())
    }

    // ------------------------------------------------------------------ T-X11 (RIO-Q04, Q-R4)

    @Test fun t_x11_noDrawing_initialsOnly() {
        assertFalse("no drawing table", schema33.contains("drawing", ignoreCase = true))
        assertFalse(code(src("data/local/Entities.kt")).contains("Drawing"))
        kt(main).forEach { assertFalse("${rel(it, main)}: 'Choose a drawing' is not built", it.readText().contains("Choose a drawing")) }
        val pic = code(src("ui/people/RioCirclePicture.kt"))
        assertTrue("person marks draw initials only", pic.contains("marks.first.forEach { p -> PersonToken(t, p.initial) }"))
        assertFalse(pic.contains("Image(") || pic.contains("painterResource") || pic.contains("photo", ignoreCase = true))
    }

    // ------------------------------------------------------------------ T-X12: the colours (Q12 (b), Master's recorded choice for the build)

    /** §8a's pinned table, R5's exact values (light :12, dark :15 of RIO_CIRCLE_PICTURE_R5.html). */
    private val tones: Map<String, Color> = mapOf(
        "cardLight" to Color(0xFFFBF7F1), "cardDark" to Color(0xFF2A221E),
        "heroTopLight" to Color(0xFFF3E8DA), "heroTopDark" to Color(0xFF2F2621),
        "edgeLight" to Color(0xFFE8DCCD), "edgeDark" to Color(0xFF3E332D),
        "outlineStrongLight" to Color(0xFF8C7B6F), "outlineStrongDark" to Color(0xFF8F7E72),
        "canvasLight" to Color(0xFFF6F0E8), "canvasDark" to Color(0xFF1C1714),
        "avatarLight" to Color(0xFFEBD5C6), "avatarDark" to Color(0xFF4A3A31),
        "t1Light" to Color(0xFF493F3A), "t1Dark" to Color(0xFFF6F0E8),
        "t2Light" to Color(0xFF625650), "t2Dark" to Color(0xFFCBB9A8),
        "brandLight" to Color(0xFF9E5A42), "brandDark" to Color(0xFFD98C6E),
        "onBrandLight" to Color(0xFFFFFFFF), "onBrandDark" to Color(0xFF1C1714),
        "tintAccentLight" to Color(0xFFFAF0EA), "tintAccentDark" to Color(0xFF42291F),
        "mutedLight" to Color(0xFFE5D3BF), "mutedDark" to Color(0xFF3B302A),
        "arcLight" to Color(0xFFD2AB86), "arcDark" to Color(0xFF7E5D47),
        "cardShadowNearLight" to Color(0xFF3B2F1E).copy(alpha = 0.07f), "cardShadowFarLight" to Color(0xFF3B2F1E).copy(alpha = 0.06f),
        "markShadowLight" to Color(0xFF3B2F1E).copy(alpha = 0.10f),
    )

    @Test fun t_x12_theColours_theCardInR5sExactValuesFromOneObject_everyOtherCirclesScreenInTheAppsRoles() {
        val hex = Regex("""Color\(0x|0x[Ff][Ff][0-9A-Fa-f]{6}|"#[0-9A-Fa-f]{6}""")
        circleFiles.forEach { assertFalse("$it has a hand-written colour", hex.containsMatchIn(code(src(it)))) }
        val picture = code(src("ui/people/RioCirclePicture.kt")); val screens = code(src("ui/people/RioCircles.kt"))
        assertTrue("the card takes every colour from RioCircleTones", picture.contains("RioCircleTones."))
        assertFalse("and none from RiyoTheme.colors", picture.contains("RiyoTheme.colors"))
        assertTrue("every other circles screen reads RiyoTheme.colors", screens.contains("RiyoTheme.colors"))
        assertFalse("and never RioCircleTones", screens.contains("RioCircleTones"))
        uiCircleFiles.forEach { assertFalse("$it reads personLight", code(src(it)).contains("personLight")) }
        assertEquals("PeopleScreen keeps its hand-written colour lines (Look 1's N7 count)", 4, src("ui/people/PeopleScreen.kt").lines().count { it.contains("Color(0x") })
        // (1) R4-L5, the shape is a whitelist: outside the object's braces only the package line, import lines and the one header.
        val tonesFile = File(main, "ui/theme/RioCircleTones.kt")
        val stripped = bare(tonesFile.readText())
        val header = "internal object RioCircleTones {"
        val at = stripped.indexOf(header)
        assertTrue("one internal object RioCircleTones", at >= 0 && stripped.indexOf(header, at + 1) < 0)
        stripped.substring(0, at).lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            assertTrue("only package and import lines before the object: '$line'", line.startsWith("package ") || line.startsWith("import "))
        }
        var depth = 0; var end = -1
        for (i in at + header.length - 1 until stripped.length) {
            if (stripped[i] == '{') depth++ else if (stripped[i] == '}') { depth--; if (depth == 0) { end = i; break } }
        }
        assertTrue("the object closes", end > at)
        assertTrue("nothing after the object", stripped.substring(end + 1).isBlank())
        // (2) Readers: no main file but the card names it.
        val readers = kt(main).filter { it.readText().contains("RioCircleTones") }.map { rel(it, main) }.toSet()
        assertEquals(setOf("ui/people/RioCirclePicture.kt", "ui/theme/RioCircleTones.kt"), readers)
        // (3) Pins: exactly the 29 entries, by name and value, and no other val.
        val body = stripped.substring(at + header.length, end)
        val vals = Regex("""\bval (\w+): Color = """).findAll(body).map { it.groupValues[1] }.toList()
        assertEquals("every line in the object is one Color entry", Regex("""\bval \w+""").findAll(body).count(), vals.size)
        assertEquals(29, tones.size)
        assertEquals(tones.keys, vals.toSet())
        val actual: Map<String, Color> = mapOf(
            "cardLight" to RioCircleTones.cardLight, "cardDark" to RioCircleTones.cardDark,
            "heroTopLight" to RioCircleTones.heroTopLight, "heroTopDark" to RioCircleTones.heroTopDark,
            "edgeLight" to RioCircleTones.edgeLight, "edgeDark" to RioCircleTones.edgeDark,
            "outlineStrongLight" to RioCircleTones.outlineStrongLight, "outlineStrongDark" to RioCircleTones.outlineStrongDark,
            "canvasLight" to RioCircleTones.canvasLight, "canvasDark" to RioCircleTones.canvasDark,
            "avatarLight" to RioCircleTones.avatarLight, "avatarDark" to RioCircleTones.avatarDark,
            "t1Light" to RioCircleTones.t1Light, "t1Dark" to RioCircleTones.t1Dark,
            "t2Light" to RioCircleTones.t2Light, "t2Dark" to RioCircleTones.t2Dark,
            "brandLight" to RioCircleTones.brandLight, "brandDark" to RioCircleTones.brandDark,
            "onBrandLight" to RioCircleTones.onBrandLight, "onBrandDark" to RioCircleTones.onBrandDark,
            "tintAccentLight" to RioCircleTones.tintAccentLight, "tintAccentDark" to RioCircleTones.tintAccentDark,
            "mutedLight" to RioCircleTones.mutedLight, "mutedDark" to RioCircleTones.mutedDark,
            "arcLight" to RioCircleTones.arcLight, "arcDark" to RioCircleTones.arcDark,
            "cardShadowNearLight" to RioCircleTones.cardShadowNearLight, "cardShadowFarLight" to RioCircleTones.cardShadowFarLight,
            "markShadowLight" to RioCircleTones.markShadowLight,
        )
        assertEquals("each entry is its R5 value (the shadows with their alpha); none was replaced under the closest-passing rule", tones, actual)
    }

    // ------------------------------------------------------------------ T-X13 [A (12)]

    @Test fun t_x13_nothingTriggers() {
        circleFiles.forEach { p ->
            val c = bare(src(p))
            listOf("NotificationManager", "NotificationCompat", "WorkManager", "AlarmManager", "RelayPoster", "Relay.", "RelationshipSuggestions", "PendingIntent").forEach {
                assertFalse("$p has $it", c.contains(it))
            }
        }
    }

    // ------------------------------------------------------------------ T-X15 (R2, Master's build order; Look 1 plan R3 section 2.1)

    /**
     * UNCOMPILED until the rebase onto the Look 1 build (127): it reads Look 1's LOOK1_ROUTES, lookFor and RiyoLook. The circle routes
     * are Look 1 routes, and in ui/RiyoApp.kt both registrations sit inside the look1 { } run that holds RIO_PEOPLE and
     * RIO_ADD_SOMEONE (Look1Graph, W1), never outside one. Look 1's N3 graph walk then also covers them.
     */
    @Test fun t_x15_theCircleRoutesAreLook1Routes_registeredInsideTheLook1Run() {
        assertEquals(com.riyo.app.ui.theme.RiyoLook.LOOK1, com.riyo.app.ui.lookFor(com.riyo.app.ui.Routes.RIO_CIRCLES))
        assertEquals(com.riyo.app.ui.theme.RiyoLook.LOOK1, com.riyo.app.ui.lookFor(com.riyo.app.ui.Routes.RIO_CIRCLE))
        assertTrue(com.riyo.app.ui.Routes.RIO_CIRCLES in com.riyo.app.ui.LOOK1_ROUTES && com.riyo.app.ui.Routes.RIO_CIRCLE in com.riyo.app.ui.LOOK1_ROUTES)
        val app = code(src("ui/RiyoApp.kt"))
        val graph = app.substring(app.indexOf("internal fun NavGraphBuilder.riyoGraph("))
        val blocks = Regex("""\n    look1 \{\n(.*?)\n    }\n""", RegexOption.DOT_MATCHES_ALL).findAll(graph).map { it.groupValues[1] }.toList()
        val run = blocks.single { it.contains("composable(Routes.RIO_ADD_SOMEONE)") }
        assertTrue(run.contains("composable(Routes.RIO_CIRCLES) { com.riyo.app.ui.people.RioCirclesScreen(nav) }"))
        assertTrue(run.contains("composable(Routes.RIO_CIRCLE, arguments = listOf(navArgument(\"circleUid\") { type = NavType.StringType })) { e ->"))
        assertEquals("each registered once", 1, Regex("""composable\(Routes\.RIO_CIRCLES\)""").findAll(graph).count())
        assertEquals(1, Regex("""composable\(Routes\.RIO_CIRCLE,""").findAll(graph).count())
        val routes = app.substringAfter("private val topLevel = listOf(").substringBefore("\n)")
        assertFalse("inner pages: no bottom bar", routes.contains("RIO_CIRCLE"))
    }

    // ------------------------------------------------------------------ T-X14

    /**
     * Restated at equal strength in the MB-2 build (MB-2 phase 0 R5 section 8), under the owner's standing build delegation (Master's
     * pin P-18 of the MB-2 plan; Master's recorded build order, CHOICE_LOG, 28 Nov 2026): MB-2 is 0.64.1/129 on circles' DB v33 (MB-2 takes no DB number).
     * Restated at equal strength in the WAL-KEEP build (WAL-KEEP phase 0 plan R7 section 6), under the owner's Continuous Development
     * Directive as Master chose (CHOICE_LOG, the WAL-KEEP rows: after MB-2 129, at the next free number): WAL-KEEP is 0.64.2/130 on circles' DB v33 (WAL-KEEP takes no DB number).
     * Restated at equal strength in the Look 2 build (Look 2 plan R5 P-29), under the owner's standing build delegation (Master's rule: the next free number in the order it is built, CHOICE_LOG, 28 Nov 2026): 0.64.3/131 (Master's build order: Look 2 on WAL-KEEP 130; DB v33 unchanged).
     */
    @Test fun versionIs0_64_3_131_asMastersBuildOrderGives() {
        val gradle = File(app, "build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 131")); assertTrue(gradle.contains("versionName = \"0.64.3\""))
        val application = src("RiyoApplication.kt")
        assertTrue(application.contains("const val VERSION = \"0.64.3\"")); assertTrue(application.contains("const val VERSION_CODE = 131"))
        assertTrue(src("data/local/RiyoDatabase.kt").contains("const val RIYO_DB_VERSION = 33"))
    }
}
