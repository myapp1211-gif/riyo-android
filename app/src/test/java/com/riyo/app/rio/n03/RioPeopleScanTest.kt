package com.riyo.app.rio.n03

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Rio N-03, People and Add someone: a plain JVM source scan. Every literal in the new file is an approved word (group A of
 * WORDING_SHEET_R2.md, a spoken label of ACCESSIBILITY_R2.md, or the owner's "Add"), or not shown; the new file names no
 * relationship context or label; People and Add someone read through the Rio tab's view model without its Contacts read;
 * the one new write is "Add {name}", in one transaction; nothing about storage, the manifest or the version changed. No user data.
 */
class RioPeopleScanTest {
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

    /** The N-03 part of PeopleScreen.kt: from its section header to the end of the file. */
    private val n03Marker = "// ============================================================== Rio N-03: People and Add someone"
    private fun n03Section(): String = src("ui/people/PeopleScreen.kt").let { s -> assertTrue("the N-03 section exists", s.contains(n03Marker)); s.substringAfter(n03Marker) }

    private val newFileWords: Map<String, String> = mapOf(
        "See all people" to "A-001 (spoken)",
        "People" to "A-21",
        "People are listed A to Z. Labels are shown in the order you added them." to "A-24",
        "Add someone" to "A-25; A-008 (spoken)",
        "No one here yet" to "A-26",
        "People you add, or remember with Tell Riyo or Riyo found, show here, A to Z." to "A-27",
        "Back" to "A-43; A-007 (spoken)",
        "Leave Add someone" to "A-020 (spoken)",
        "Their name" to "A-29",
        "The name you use for them. Riyo doesn't look them up or link them to a contact." to "A-30",
        "Name" to "A-31; A-019 (spoken)",
        "Up to 40 characters." to "A-32",
        "Next" to "A-33",
        "Skip" to "A-35",
        "Optional. Up to 3 labels, in your words, in the order you add them. Only you see them." to "A-34",
        "Add" to "the owner's step 2 button (L2498)",
        "A day to remember" to "A-36",
        "Optional. A birthday, an anniversary or another day." to "A-37",
        "A birthday shows its day and month only." to "A-38",
        "A day to remember, for example birthday 14 November" to "A-024 (spoken)",
        "Labels" to "A-40",
        "Day" to "A-41",
        "Riyo adds no one by itself. You can change or remove any of this later on their page." to "A-42",
        "You can open their page, or add another person with the same name." to "A-47",
        "What you typed here isn't kept." to "A-51",
        "Keep going" to "A-52",
        "Leave" to "A-53",
        "Step \$n of 3" to "A-28",
        "Add \$name to People?" to "A-39",
        "Add \$name" to "A-44",
        "\$name is in People now." to "A-45",
        "Someone called \$name is already in People." to "A-46",
        "Open \$name's page" to "A-48",
        "Add another \$name" to "A-49",
        "Leave without adding \$name?" to "A-50; A-025 (spoken)",
        "Opens \$name's page." to "the end of A-004 (spoken)",
    )

    /** Every literal in the N-03 part of PeopleScreen.kt, with where it comes from. */
    private val sectionWords: Map<String, String> = mapOf(
        "rio-people-list" to "not shown: a test tag",
        "rio-person-\$id" to "not shown: a test tag",
        "rio-add-name" to "not shown: a test tag",
        "rio-add-day" to "not shown: a test tag",
        "rio-add-label-\$position" to "not shown: a test tag",
        "rio-add-label-new" to "not shown: a test tag",
        "" to "not shown: an empty field",
        "\$name. \$end" to "A-004 (spoken), no labels",
        "\$name, " to "A-004 (spoken)",
        ", " to "A-004 (spoken): between labels",
        ". \$end" to "A-004 (spoken)",
        "Who they are to you, \$label" to "A-021 (spoken)",
        "Remove label \$label" to "A-022 (spoken)",
        "Undo" to "shipped: the Rio screen's snackbar action (PeopleScreen.kt, say)",
        "\${person.name} was removed from People" to "shipped: the Rio screen's message after Remove (PeopleScreen.kt)",
        "\$clean's \$dayText" to "not shown: what the shipped parser reads, as a person page does",
        "Who they are to you" to "B-28 (shipped)",
        "Dad, Best Friend, Mentor…" to "B-31 (shipped)",
        "\${d.kind.label} · \${dateText(LifeMoment(kind = d.kind, month = d.month, day = d.day, year = d.year, recurring = d.recurring))}" to "B-35 (shipped pattern)",
    )

    @Test fun everyLiteral_isApprovedByName_shipped_orNotShown() {
        assertEquals("ui/people/RioPeople.kt literals", newFileWords.keys, literals(src("ui/people/RioPeople.kt")))
        assertEquals("the N-03 part of PeopleScreen.kt", sectionWords.keys, literals(n03Section()))
    }

    @Test fun theNewFileNamesNoRelationshipContextOrLabel() {
        val markers = Regex("RelationshipContext|relationship_context|RelationshipRepository|domain\\.rio|label2|label3|RelationshipLabels|RioLabelWords|RelationshipLabelsEditor")
        assertFalse(markers.containsMatchIn(src("ui/people/RioPeople.kt")))
        // The label code sits in PeopleScreen.kt, one of the files signed Amendment B lets name them.
        assertTrue(markers.containsMatchIn(n03Section()))
    }

    @Test fun noCountAgeOrDuration_andNoCollectionSize() {
        val file = code(src("ui/people/RioPeople.kt")).lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
        val section = code(n03Section())
        listOf("ui/people/RioPeople.kt" to file, "PeopleScreen.kt N-03" to section).forEach { (where, c) ->
            assertFalse("$where counts", Regex("""(?i)\bcount\b|count =""").containsMatchIn(c))
            assertFalse("$where prints a size", Regex("""\$\{[^}]*\.size""").containsMatchIn(c))
            listOf("ageOn", "yearsOn", "years", "ChronoUnit.YEARS", "Period.between", "turns", "since", " ago").forEach { bad -> assertFalse("$where has '$bad'", c.contains(bad)) }
            assertFalse("$where: CollectionInfo, selectableGroup or a lazy list would give screen readers a size",
                c.contains("CollectionInfo") || c.contains("selectableGroup(") || c.contains("LazyColumn"))
        }
        assertFalse("the new file has no size", Regex("""\.size(?![\w(])""").containsMatchIn(file))
    }

    @Test fun peopleAndAddSomeone_readThroughTheRioTabsViewModel_withoutItsContactsRead() {
        val section = code(n03Section())
        assertEquals("both screens use the factory without the Contacts read", 2, Regex("""viewModel\(factory = RiyoViewModels\.RioPeople\)""").findAll(section).count())
        listOf("RiyoViewModels.Factory", "refreshContacts", "contactEvents", "LifecycleResumeEffect", "ContactsContract").forEach { assertFalse("N-03 has '$it'", section.contains(it)) }
        val factories = code(src("ui/ViewModels.kt"))
        val rio = factories.substringAfter("val RioPeople: ViewModelProvider.Factory = viewModelFactory {").substringBefore("\n    }")
        assertEquals("initializer { PeopleViewModel(container(), readsContacts = false) }", rio.trim())
        assertTrue("the Rio tab's own factory is unchanged", factories.contains("initializer { PeopleViewModel(container()) }"))
        val vm = code(src("ui/PeopleViewModel.kt"))
        assertTrue(vm.contains("class PeopleViewModel(private val c: AppContainer, private val readsContacts: Boolean = true) : ViewModel()"))
        val init = vm.substringAfter("init {").substringBefore("\n    }\n")
        assertTrue("Contacts are read at start only for the Rio tab", init.contains("if (readsContacts) refreshContacts()"))
        assertEquals("no other start read of Contacts", 1, Regex("refreshContacts\\(\\)").findAll(init).count())
        // The Rio tab still reads them on resume (unchanged), and nowhere in the N-03 screens.
        assertTrue(code(src("ui/people/PeopleScreen.kt")).contains("LifecycleResumeEffect(Unit) { vm.refreshContacts(); onPauseOrDispose { } }"))
    }

    @Test fun theOneNewWrite_isAddName_inOneTransaction_withTheShippedWriters() {
        val vm = code(src("ui/PeopleViewModel.kt"))
        val body = vm.substringAfter("fun addSomeone(").substringBefore("\n    }\n")
        assertTrue(body.startsWith("name: String, labels: List<String>, day: MomentParser.Parsed?, onDone: (Long) -> Unit) = viewModelScope.launch {"))
        assertTrue("one transaction, through the data layer", body.contains("val id = c.people.inOneWrite {"))
        assertEquals("only the shipped writers and the read-back of the new uid",
            setOf("c.people.inOneWrite", "c.people.addPerson", "c.people.people", "c.relationships.addRelationshipLabel", "c.people.addMoment"),
            Regex("""\bc\.[\w.]+""").findAll(body).map { it.value }.toSet())
        // The helper is one transaction on the repository's own database, and nothing else.
        assertEquals("inOneWrite is exactly one database transaction", 1,
            Regex("""suspend fun <T> inOneWrite\(block: suspend \(\) -> T\): T = db\.withTransaction \{ block\(\) \}""").findAll(code(src("data/repository/PeopleRepository.kt"))).count())
        assertTrue("the name only (made by you, the shipped name rule)", body.contains("c.people.addPerson(Person(name = name))"))
        assertTrue("the day is that person's", body.contains("LifeMoment(personId = pid, kind = d.kind, title = d.title, month = d.month, day = d.day, year = d.year, recurring = d.recurring)"))
        // Called from one place only: step 4's "Add {name}".
        val callers = main.walkTopDown().filter { it.isFile && it.extension == "kt" && code(it.readText()).contains("addSomeone(") }.map { it.relativeTo(main).invariantSeparatorsPath }.toSet()
        assertEquals(setOf("ui/PeopleViewModel.kt", "ui/people/PeopleScreen.kt"), callers)
        val section = code(n03Section())
        assertEquals(1, Regex("""vm\.addSomeone\(""").findAll(section).count())
        assertEquals("onAdd is called only from the Add {name} button", 1, Regex("""onAdd\(clean, labels, day\)""").findAll(section).count())
        listOf("c.people", "c.relationships", "c.database", "Dao", "DataStore", "SharedPreferences", "settings", "Log.", "PilotLog", "println(").forEach {
            assertFalse("the N-03 screens write or log nothing themselves ($it)", section.contains(it))
        }
    }

    @Test fun theRoutes_theSeeAllLink_andTheHandOff_areWired() {
        val riyoApp = src("ui/RiyoApp.kt")
        assertTrue(riyoApp.contains("const val RIO_PEOPLE = \"rio/people\""))
        assertTrue(riyoApp.contains("const val RIO_ADD_SOMEONE = \"rio/people/add\""))
        assertTrue(riyoApp.contains("composable(Routes.RIO_PEOPLE) { com.riyo.app.ui.people.RioPeopleScreen(nav) }"))
        assertTrue(riyoApp.contains("composable(Routes.RIO_ADD_SOMEONE) { com.riyo.app.ui.people.AddSomeoneScreen(nav) }"))
        val bar = riyoApp.substringAfter("private val topLevel = listOf(").substringBefore("\n)")
        assertFalse("inner pages: no bottom bar", bar.contains("RIO_PEOPLE") || bar.contains("RIO_ADD_SOMEONE"))
        val people = code(src("ui/people/PeopleScreen.kt"))
        assertTrue("See all sits on Everyone (D-01 c)",
            people.contains("item(key = \"everyone\") { RiyoSectionHeader(\"Everyone\", trailing = { SeeAllPeopleLink { nav.to(com.riyo.app.ui.Routes.RIO_PEOPLE) } }) }"))
        assertEquals("one See all on Everyone", 1, Regex("SeeAllPeopleLink").findAll(people).count())
        assertEquals("N-02's See all is untouched", 1, Regex("SeeAllDatesLink").findAll(people).count())
        // Restated in the Look 2 build (Look 2 plan R5 P-10; OC-22 (a), OC-27 (a)): Everyone as rows, one exact text, each row given
        // only the person; its body reads the person's name and initial only (RioBLabelsScanTest t21 applies the same check).
        assertTrue("names only on the Rio tab's rows", people.contains("EveryoneRows(everyone) { nav.to(com.riyo.app.ui.Routes.person(it)) }"))
        val row = people.substringAfter("private fun EveryoneRow(").substringBefore("\n}\n")
        assertEquals("the row reads the person's name and initial only", setOf("name", "initial"), Regex("\\bp\\.(\\w+)").findAll(row).map { it.groupValues[1] }.toSet())
        val file = code(src("ui/people/RioPeople.kt"))
        assertTrue("the link is read A-001", file.contains("contentDescription = RioPeopleWords.SEE_ALL_PEOPLE_SPOKEN"))
        assertTrue("the hand-off is in memory only", file.contains("val open = MutableStateFlow<RioPeopleOpen?>(null)"))
        assertTrue("same name: hidden people never count", file.contains("return PeopleList.visible(people).firstOrNull { PersonNames.same(it.name, name) }"))
        val section = code(n03Section())
        assertTrue("People lists only who is not hidden", section.contains("RioPeopleContent(ui.loaded, ui.visible, labelsOf = { p -> ui.context[p.uid]?.labels.orEmpty() }"))
        assertTrue("a hand-off never opens a hidden person", section.contains("ui.people.firstOrNull { it.id == h.personId && !it.hidden }"))
        assertTrue("step 2 asks the keyboard not to learn", section.contains("NoKeyboardLearning {"))
        assertTrue("and says so", section.contains("Text(RioLabelWords.KEYBOARD"))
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
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pins P-20 and P-21); v33 adds a migration): N-03 itself changed none. (P-20, P-21)
        assertTrue("Room version: circles' v33 (N-03 itself changed none)", src("data/local/RiyoDatabase.kt").contains("const val RIYO_DB_VERSION = 33"))
        val schemas = listOf(File(app, "schemas"), File("schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        assertEquals("no schema after circles' v33", 33, schemas.listFiles()!!.mapNotNull { it.nameWithoutExtension.toIntOrNull() }.max())
        // Restated at equal strength in the MB-2 build (MB-2 phase 0 R5 section 8), under the owner's standing build delegation (Master's pin P-18 of the MB-2 plan; Master's recorded build order, 28 Nov 2026): 0.64.1/129, on circles 0.64.0/128.
        // Restated at equal strength in the WAL-KEEP build (WAL-KEEP phase 0 plan R7 section 6), under the owner's Continuous Development Directive as Master chose (CHOICE_LOG, the WAL-KEEP rows: after MB-2 129, at the next free number): 0.64.2/130, on MB-2 0.64.1/129.
        val gradle = File(app, "build.gradle.kts").readText()
        // Restated at equal strength in the Look 2 build (Look 2 plan R5 P-29), under the owner's standing build delegation (Master's rule: the next free number in the order it is built, CHOICE_LOG, 28 Nov 2026): 0.64.3/131 (Master's build order: Look 2 on WAL-KEEP 130; DB v33 unchanged).
        assertTrue(gradle.contains("versionCode = 131")); assertTrue(gradle.contains("versionName = \"0.64.3\""))
        val application = src("RiyoApplication.kt")
        assertTrue(application.contains("const val VERSION = \"0.64.3\"")); assertTrue(application.contains("const val VERSION_CODE = 131"))
    }
}
