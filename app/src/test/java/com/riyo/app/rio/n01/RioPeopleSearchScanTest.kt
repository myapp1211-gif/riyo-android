package com.riyo.app.rio.n01

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Rio N-01, search on People: a plain JVM source scan. Every literal in the new file is an approved word (group A of
 * WORDING_SHEET_R2.md or a spoken label of ACCESSIBILITY_R2.md) or not shown; the new file names no relationship context or
 * label; search reads a person's name and labels only, of the people People lists; it sits on People only and stores
 * nothing; nothing about storage, the manifest or the version changed. No user data.
 */
class RioPeopleSearchScanTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }
    private val main = File(app, "src/main/java/com/riyo/app")
    private fun src(path: String) = main.resolve(path).readText()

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

    private val file = "ui/people/RioPeopleSearch.kt"

    private val approved: Map<String, String> = mapOf(
        "Search by name or label" to "A-22; A-006 (spoken)",
        "Names and labels that match, A to Z." to "A-02",
        "No one matches" to "A-03",
        "Search looks only at the names and labels you typed. Riyo doesn't guess or suggest anyone." to "A-04",
        "Clear search" to "A-05; A-005 (spoken)",
        "rio-people-search" to "not shown: a test tag",
    )

    @Test fun everyLiteral_isApprovedByName_orNotShown() {
        assertEquals(approved.keys, literals(src(file)))
    }

    @Test fun theNewFileNamesNoRelationshipContextOrLabel_andCountsNothing() {
        val markers = Regex("RelationshipContext|relationship_context|RelationshipRepository|domain\\.rio|label2|label3|RelationshipLabels|RioLabelWords|RelationshipLabelsEditor")
        assertFalse(markers.containsMatchIn(src(file)))
        val c = code(src(file)).lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
        assertFalse(Regex("""(?i)\bcount\b|count =|\.size(?![\w(])""").containsMatchIn(c))
        listOf("ageOn", "yearsOn", "years", "ChronoUnit.YEARS", "Period.between", "since", " ago", "CollectionInfo", "selectableGroup(", "LazyColumn").forEach {
            assertFalse("the search file has '$it'", c.contains(it))
        }
    }

    @Test fun searchReadsTheNameAndTheLabelsOnly_ofThePeoplePeopleLists() {
        val screen = code(src("ui/people/PeopleScreen.kt"))
        val search = screen.substringAfter("internal fun searchPeople(").substringBefore("\n\n")
        assertTrue("names and labels only (signed B (4))", search.contains(
            "PeopleList.visible(people).filter { p -> RioSearch.matches(p.name, query) || labelsOf(p).any { RioSearch.matches(it, query) } }"))
        listOf("note", "Note", "season", "Season", "ctx", "context", "moment", "Moment", "lio", "Contact", "mio", "Mio").forEach {
            assertFalse("search reads '$it'", search.contains(it))
        }
        // People gives search only the people it lists: who is not hidden (N-03's read; D-03 a).
        assertTrue(screen.contains("RioPeopleContent(ui.loaded, ui.visible, labelsOf = { p -> ui.context[p.uid]?.labels.orEmpty() }"))
        assertTrue(screen.contains("val groups = if (searching) RioPeople.groups(searchPeople(people, labelsOf, query)) else everyone"))
        val matcher = code(src(file))
        listOf("c.lio", "LioMemory", "ContactsContract", "contactEvents", "domain.mio", "Dao", "Room", "DataStore", "SharedPreferences", "settings",
            "Log.", "PilotLog", "println(", "http").forEach { assertFalse("the search file has '$it'", matcher.contains(it)) }
    }

    @Test fun theFieldSitsOnPeopleOnly_andWhatIsTypedIsScreenStateOnly() {
        val all = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val users = all.filter { code(it.readText()).contains("PeopleSearchField(") }.map { it.relativeTo(main).invariantSeparatorsPath }.toSet()
        assertEquals(setOf("ui/people/PeopleScreen.kt", "ui/people/RioPeopleSearch.kt"), users)
        val screen = code(src("ui/people/PeopleScreen.kt"))
        assertEquals("one field", 1, Regex("""PeopleSearchField\(""").findAll(screen).count())
        val people = screen.substringAfter("internal fun RioPeopleContent(").substringBefore("\n}\n")
        assertTrue("inside People", people.contains("PeopleSearchField(query, { query = it }, { clear() }, searchField)"))
        assertTrue("screen state only", people.contains("var query by rememberSaveable { mutableStateOf(\"\") }"))
        val rioTab = screen.substringAfter("fun PeopleScreen(").substringBefore("fun YearOfMoments(")
        assertFalse("not on the Rio tab (D-02 a)", rioTab.contains("PeopleSearchField") || rioTab.contains("searchPeople"))
        assertEquals("search is called from People only", 1, Regex("""searchPeople\(people, labelsOf, query\)""").findAll(screen).count())
        assertTrue("no field while nobody is listed", people.indexOf("if (everyone.isEmpty())") in 0 until people.indexOf("PeopleSearchField("))
        assertTrue("the results line is a polite status region", code(src(file)).contains("semantics { liveRegion = LiveRegionMode.Polite }"))
        assertTrue("the field is read A-006", code(src(file)).contains("semantics { contentDescription = RioSearchWords.FIELD }"))
        // Restated in the Look 2 build (Look 2 plan R5 P-08; R-06): the clear button is the bare Lucide "x", still read A-005.
        assertTrue("its clear button is read A-005", code(src(file)).contains("RiyoIconButton(com.riyo.app.ui.design.RiyoLucide.X, RioSearchWords.CLEAR)"))
    }

    @Test fun noStorageManifestPermissionOrVersionChange() {
        val manifest = File(app, "src/main/AndroidManifest.xml").readText()
        val permissions = Regex("""<uses-permission\s+android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals("exactly the permissions at 1f58afd9", setOf(
            "android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_CONTACTS", "android.permission.READ_CALENDAR",
            "android.permission.POST_NOTIFICATIONS", "android.permission.ACTIVITY_RECOGNITION", "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS", "android.permission.health.READ_EXERCISE",
            "android.permission.USE_BIOMETRIC",
            "android.permission.RECORD_AUDIO"), permissions)   // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): asked only when you first record
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-24); v33 adds a migration): N-01 itself changed none. (P-24)
        assertTrue("Room version: circles' v33 (N-01 itself changed none)", src("data/local/RiyoDatabase.kt").contains("const val RIYO_DB_VERSION = 33"))
        // Restated at equal strength in the MB-2 build (MB-2 phase 0 R5 section 8), under the owner's standing build delegation (Master's pin P-18 of the MB-2 plan; Master's recorded build order, 28 Nov 2026): 0.64.1/129, on circles 0.64.0/128.
        // Restated at equal strength in the WAL-KEEP build (WAL-KEEP phase 0 plan R7 section 6), under the owner's Continuous Development Directive as Master chose (CHOICE_LOG, the WAL-KEEP rows: after MB-2 129, at the next free number): 0.64.2/130, on MB-2 0.64.1/129.
        val gradle = File(app, "build.gradle.kts").readText()
        // Restated at equal strength in the Look 2 build (Look 2 plan R5 P-29), under the owner's standing build delegation (Master's rule: the next free number in the order it is built, CHOICE_LOG, 28 Nov 2026): 0.64.3/131 (Master's build order: Look 2 on WAL-KEEP 130; DB v33 unchanged).
        assertTrue(gradle.contains("versionCode = 131")); assertTrue(gradle.contains("versionName = \"0.64.3\""))
    }
}
