package com.riyo.app.rio.n02

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Rio N-02, Birthdays and dates: a plain JVM source scan of this build's files. Every literal is an approved word (group A
 * of WORDING_SHEET_R2.md or a spoken label of ACCESSIBILITY_R2.md, approved by name on 27 Nov 2026), already shipped
 * (group B), or not shown at all; the page reads only the Rio tab's days, through the Rio tab's read point; it stores
 * nothing and reads no Contacts, Moments or relationship words. No user data.
 */
class RioDatesScanTest {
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
    private fun literals(path: String): Set<String> =
        Regex("\"((?:\\\\.|[^\"\\\\\\n])*)\"").findAll(code(src(path))).map { it.groupValues[1] }.toSet()

    private val newFiles = listOf("ui/people/RioDates.kt", "ui/people/BirthdaysAndDatesScreen.kt", "ui/RioDatesViewModel.kt")

    /** Each literal in this build's new files, with where it comes from. */
    private val approved: Map<String, Map<String, String>> = mapOf(
        "ui/people/RioDates.kt" to mapOf(
            "Birthdays and dates" to "A-06",
            "Days you remember, soonest first. A birthday shows its day and month only." to "A-11",
            "Add a day" to "A-14",
            "See all" to "A-01",
            "See all birthdays and dates" to "A-002 (spoken)",
            "Show" to "A-015 (spoken)",
            "No days yet" to "A-17",
            "Days you tell Riyo show here, soonest first." to "A-18",
            "No birthdays yet" to "A-15",
            "No anniversaries yet" to "A-19",
            "No other days yet" to "A-16",
            "Add one with Add a day, or from someone's page." to "A-20",
            "All" to "A-07", "Birthdays" to "A-08", "Anniversaries" to "A-09", "Other" to "A-10",
            "\${f.word}, filter, selected" to "A-011, A-017 (spoken)",
            "\${f.word}, filter" to "A-012 to A-014, A-016 (spoken)",
            "\$name. \${m.kind.label}, \${spokenDate(line)}. \${spokenWhen(v)}." to "A-009 / A-010 (spoken)",
            "\$spokenLine Opens \$name's page." to "A-009 (spoken)",
            " · " to "the shipped date line's separator (dateText, B-17 to B-22)",
            ", " to "the same separator as spoken in A-009",
            "MMMM" to "not shown: the month heading's format (A-12)",
            "MMM" to "not shown: the date tile's month format (A-13)",
            "EEEE d MMMM" to "not shown: the format of 'when, in full' (A-009)",
            "\${m.id}:\${v.date}" to "not shown: a row key",
        ),
        "ui/people/BirthdaysAndDatesScreen.kt" to mapOf(
            "Back" to "A-007 (spoken)",
            "\${r.kindLabel} · \${r.dateLine}" to "{Kind} · {date line}: shipped kind labels and dateText (B-04, B-07, B-17 to B-22)",
            "rio-dates-list" to "not shown: a test tag",
            "rio-date-\$key" to "not shown: a test tag",
        ),
        "ui/RioDatesViewModel.kt" to mapOf("RioDatesViewModel.ui" to "not shown: the storage-read name"),
    )

    @Test fun everyLiteral_isApprovedByName_shipped_orNotShown() {
        newFiles.forEach { f -> assertEquals("$f literals", approved.getValue(f).keys, literals(f)) }
    }

    @Test fun noCountAgeOrDuration_inThisBuildsFiles() {
        newFiles.forEach { f ->
            val c = code(src(f)).lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
            assertFalse("$f counts", Regex("""(?i)\bcount\b|count =|\.size(?![\w(])""").containsMatchIn(c))
            listOf("ageOn", "yearsOn", "years", "ChronoUnit.YEARS", "Period.between", "turns", "since", " ago").forEach { bad ->
                assertFalse("$f has '$bad'", c.contains(bad))
            }
            assertFalse("$f: CollectionInfo or selectableGroup would give screen readers a size", c.contains("CollectionInfo") || c.contains("selectableGroup("))
        }
    }

    @Test fun storesNothing_readsOnlyPeopleAndTheirDays_throughTheRioTabsReadPoint() {
        newFiles.forEach { f ->
            val c = code(src(f))
            listOf("Dao", "Room", "DataStore", "SharedPreferences", "settings", "insert", "addMoment", ".remember(", "deleteMoment", "setHidden",
                "contactEvents", "refreshContacts", "ContactsContract", "c.lio", "LioMemory", "relationships", "Relationship", "labels",
                "Log.", "PilotLog", "println(", "http", "Socket").forEach { bad -> assertFalse("$f has '$bad'", c.contains(bad)) }
        }
        val vm = code(src("ui/RioDatesViewModel.kt"))
        assertEquals("only the people store", setOf("people"), Regex("""\bc\.(\w+)""").findAll(vm).map { it.groupValues[1] }.toSet())
        assertEquals(setOf("observePeople", "observeMoments"), Regex("""\bc\.people\.(\w+)""").findAll(vm).map { it.groupValues[1] }.toSet())
        assertTrue("the Rio tab's one read point", vm.contains("LifeMoments.upcoming(people, RioBoundary.rioTabMoments(people, moments), LocalDate.now(zone))"))
        assertTrue("an explicit storage-read state", vm.contains(""".storageRead(c, "RioDatesViewModel.ui").flowOn(Dispatchers.Default).stateIn("""))
        // The same expression the Rio tab itself uses.
        assertTrue(code(src("ui/PeopleViewModel.kt")).contains("LifeMoments.upcoming(people, RioBoundary.rioTabMoments(people, moments), today)"))
        val screen = code(src("ui/people/BirthdaysAndDatesScreen.kt"))
        assertFalse("the page never opens PeopleViewModel (that one reads Contacts when it starts)", screen.contains("PeopleViewModel"))
        assertTrue(screen.contains("val vm: RioDatesViewModel = viewModel(factory = RiyoViewModels.Factory)"))
        assertTrue("the page's own guard", code(src("ui/people/RioDates.kt")).contains("upcoming.filterNot { it.person?.hidden == true }"))
        // The hand-off to Tell Riyo is in memory only.
        assertTrue(code(src("ui/people/RioDates.kt")).contains("val asked = MutableStateFlow(false)"))
    }

    @Test fun labelsAndRelationshipContextNeverReachThisPage() {
        val markers = Regex("RelationshipContext|relationship_context|RelationshipRepository|domain\\.rio|label2|label3|RelationshipLabels|RioLabelWords|RelationshipLabelsEditor")
        newFiles.forEach { f -> assertFalse("$f names relationship context or labels", markers.containsMatchIn(src(f))) }
    }

    @Test fun theRoute_theSeeAllLink_andTheHandOff_areWired() {
        val riyoApp = src("ui/RiyoApp.kt")
        assertTrue(riyoApp.contains("const val RIO_DATES = \"rio/dates\""))
        assertTrue(riyoApp.contains("composable(Routes.RIO_DATES) { com.riyo.app.ui.people.BirthdaysAndDatesScreen(nav) }"))
        val bar = riyoApp.substringAfter("private val topLevel = listOf(").substringBefore("\n)")
        assertFalse("an inner page: no bottom bar, as every inner page", bar.contains("RIO_DATES"))
        assertTrue(src("ui/ViewModels.kt").contains("initializer { RioDatesViewModel(container()) }"))
        val people = code(src("ui/people/PeopleScreen.kt"))
        assertTrue("See all sits on The year ahead (D-01 c)",
            people.contains("RiyoSectionHeader(\"The year ahead\", trailing = { SeeAllDatesLink { nav.to(com.riyo.app.ui.Routes.RIO_DATES) } })"))
        assertEquals("one See all on the Rio screen (Everyone's is N-03, not built)", 1, Regex("SeeAllDatesLink").findAll(people).toList().size)
        assertTrue(people.contains("if (list.scrollToKey(\"tell\")) runCatching { tellField.requestFocus() }"))
        assertTrue(people.contains("item(key = \"tell\") { TellRiyo(vm, ui, tellField)"))
        val screen = code(src("ui/people/BirthdaysAndDatesScreen.kt"))
        assertTrue("a row opens the person's page by the shipped route", screen.contains("onOpen = { id -> nav.to(Routes.person(id)) }"))
        assertTrue(screen.contains("onAddADay = { RioAddADay.asked.value = true; nav.back() }"))
    }

    /**
     * The MB-2 build (MB-2 phase 0 R5 section 8), restated at equal strength under the owner's standing build delegation (Master's
     * pin P-18 of the MB-2 plan; Master's recorded build order, 28 Nov 2026): 0.64.1/129, DB v33, on circles (0.64.0/128), on Look 1 (0.63.6/127).
     * Restated at equal strength in the WAL-KEEP build (WAL-KEEP phase 0 plan R7 section 6), under the owner's Continuous Development
     * Directive as Master chose (CHOICE_LOG, the WAL-KEEP rows: after MB-2 129, at the next free number): 0.64.2/130, DB v33 unchanged, on MB-2 (0.64.1/129).
     * Restated at equal strength in the Look 2 build (Look 2 plan R5 P-29), under the owner's standing build delegation (Master's rule: the next free number in the order it is built, CHOICE_LOG, 28 Nov 2026): 0.64.3/131 (Master's build order: Look 2 on WAL-KEEP 130; DB v33 unchanged).
     */
    @Test fun versionIs0_64_3_131_asMastersBuildOrderGives() {
        val gradle = File(app, "build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 131")); assertTrue(gradle.contains("versionName = \"0.64.3\""))
    }
}
