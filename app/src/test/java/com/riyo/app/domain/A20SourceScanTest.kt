package com.riyo.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A20 (message text stored, not displayed): the source rules. T-1, T-6, T-10, T-21, T-24, T-27 (relay extras, addendum C4),
 * T-28, T-29, T-32 of docs/master/A20_TEST_MATRIX. These read Kotlin sources only; no message content anywhere.
 */
class A20SourceScanTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private val appRoot: File = root.absoluteFile.parentFile.parentFile.parentFile
    private fun file(rel: String) = File(root, "com/riyo/app/$rel")
    private fun src(rel: String) = file(rel).readText()
    /** Code without block comments and line comments (KDoc may talk about text; code may not render it). */
    private fun codeOf(text: String) = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }
    private fun code(rel: String) = codeOf(src(rel))
    private val allKotlin: List<File> get() = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun rel(f: File) = f.relativeTo(File(root, "com/riyo/app")).invariantSeparatorsPath

    // ------------------------------------------------------------------ T-1 detail screen

    @Test fun t1_detailScreenRendersNeitherTheTitleNorTheBody() {
        val c = code("ui/screens/NotificationDetailScreen.kt")
        assertFalse("note.title is rendered", Regex("""Text\(\s*note\.title""").containsMatchIn(c))
        assertFalse("note.text is rendered", Regex("""Text\(\s*note\.text""").containsMatchIn(c))
        assertFalse("displayText is used", c.contains("displayText"))
        assertFalse("hiddenOr is rendered", Regex("""Text\(\s*hiddenOr""").containsMatchIn(c))
        assertFalse("the raw title/text are passed anywhere", Regex("""\bnote\.(title|text)\b""").containsMatchIn(c))
        assertFalse("the raw event title is rendered", Regex("""Text\(\s*e\.title""").containsMatchIn(c))
        assertFalse("a raw sender or conversation name is concatenated into visible text",
            Regex("""\"[^\"\n]*\$\{?note\.sender\}?[^\"\n]*\"|\"[^\"\n]*\$\{?conv\.name\}?[^\"\n]*\"""").containsMatchIn(c))
    }

    // ------------------------------------------------------------------ T-6 thread screen

    @Test fun t6_threadScreenHasNoRevealNoDisplayTextNoBody() {
        val c = code("ui/screens/ThreadScreen.kt")
        assertFalse(c.contains("RiyoPrivacyReveal"))
        assertFalse(c.contains("displayText"))
        assertFalse(Regex("""\breveal\b""").containsMatchIn(c))
        assertFalse(Regex("""\.(text|title)\b""").containsMatchIn(c.replace(Regex("""MaterialTheme\.typography\.\w+"""), "")))
    }

    // ------------------------------------------------------------------ T-10 every reader of an event title

    /** Lines that read the title of an ExtractedEvent (or the stored column). The allow-list names each permitted reader. */
    private val eventTitleRead = Regex("""(\bevent\??\.title\b|\bevent!!\.title\b|\b(e|ev)\.title\b|\beventTitle\b|\.event\)?\??\.title\b)""")

    /** Permitted readers: file -> what it does with the title. Anything new fails the test. */
    private val allowed = mapOf(
        "data/local/Entities.kt" to "the stored column (unchanged)",
        "data/local/RiyoDatabase.kt" to "the v-old migration that added the column",
        "data/repository/NotificationRepository.kt" to "storing and rebuilding the row (unchanged)",
        "domain/engine/EventLabel.kt" to "the one display accessor (non-clip kinds only)",
        "domain/engine/CaptureClassifier.kt" to "RIDE and DELIVERY titles, Riyo's own words",
        "domain/engine/EventPhrase.kt" to "BILL_DUE and DELIVERY titles (Riyo wording / bill name), never the clip kinds",
        "domain/engine/Obligations.kt" to "the bill name evidence (a derived fact)",
        "ui/dio/area/DioAreaModel.kt" to "LiveEvent.title = kind.label (addendum C1), Riyo's own word",
        "ui/screens/HomeScreen.kt" to "the experiment's title (not an event); no ExtractedEvent title",
    )

    @Test fun t10_noReaderOfAnEventTitleOutsideTheAllowList_domainAndUi() {
        val readers = allKotlin.filter { f ->
            val c = codeOf(f.readText())
            (c.contains("ExtractedEvent") || Regex("""\.event\b""").containsMatchIn(c) || c.contains("eventTitle")) && eventTitleRead.containsMatchIn(c)
        }.map(::rel).filterNot { it.startsWith("ui/screens/SrioChange") || it.startsWith("ui/life/TrioScreen") }.sorted()
        val unexpected = readers.filterNot { it in allowed }
        assertTrue("new reader(s) of an event title: $unexpected", unexpected.isEmpty())
    }

    @Test fun t10_theClipKindsAreOnlyReadThroughTheLabelAccessor() {
        // No display file reads the clip directly: the three display files use the accessor.
        listOf("domain/engine/Explainer.kt", "ui/components/Components.kt", "ui/screens/NotificationDetailScreen.kt").forEach { f ->
            val c = code(f)
            assertFalse("$f reads an event title directly", eventTitleRead.containsMatchIn(c))
            assertTrue("$f must use EventLabel", c.contains("EventLabel"))
        }
        // EventPhrase: the clip kinds and the Security alert never use n.title or e.title for the four clip kinds.
        val phrase = code("domain/engine/EventPhrase.kt")
        assertFalse("EventPhrase falls back to n.title", Regex("""\bn\.title\b""").containsMatchIn(phrase))
        val appt = phrase.lines().first { it.contains("EventType.APPOINTMENT ->") }
        assertFalse(appt, appt.contains("e.title"))
    }

    @Test fun t10_displayTextIsUsedBySearchMatchingOnly() {
        val users = allKotlin.filter { it.readText().let { t -> codeOf(t).contains("displayText(") && !rel(it).endsWith("AttentionLifecycle.kt") } }.map(::rel)
        assertEquals(listOf("domain/engine/History.kt"), users)
    }

    @Test fun addendumC5_billTitleIsRiyoWording_BILL_KIND_isAClosedAlternation() {
        val fp = src("domain/engine/FinancialParser.kt")
        val kind = Regex("""private val BILL_KIND = Regex\(\"\"\"([^\"]+)\"\"\"""").find(fp)!!.groupValues[1]
        assertTrue(kind, Regex("""^\\b\([a-z |]+\)\\b$""").matches(kind))         // literals only: no wildcard can carry message words
        assertTrue(fp.contains("""kind?.let { "${'$'}it bill" } ?: "Bill payment""""))
    }

    // ------------------------------------------------------------------ T-21 Live now exemption does not leak into the notifications table

    @Test fun t21_noLiveDetailComposableReadsNotificationsRows() {
        // A15 is not on this branch. Guard: the notification detail screen never takes a live item, and nothing in it is shared with one.
        val c = code("ui/screens/NotificationDetailScreen.kt")
        assertFalse(c.contains("LiveEvent") || c.contains("LiveItem") || c.contains("liveDetail", ignoreCase = true))
    }

    // ------------------------------------------------------------------ T-24 search rows carry no text

    @Test fun t24_theSearchRowModelHasNoTextField() {
        val model = src("domain/engine/Privacy.kt").substringAfter("data class SafeRow(").substringBefore(")")
        assertFalse(model, Regex("""\b(title|text|snippet|body|excerpt)\b""", RegexOption.IGNORE_CASE).containsMatchIn(model))
    }

    // ------------------------------------------------------------------ T-27 the relay copy's extras (addendum C4)

    @Test fun t27_relayExtraSourceIsNeverRendered() {
        val users = allKotlin.filter { codeOf(it.readText()).contains("EXTRA_SOURCE") }.map(::rel)
        assertEquals("EXTRA_SOURCE may only appear in the relay poster", listOf("service/RelayPoster.kt"), users)
        val lines = code("service/RelayPoster.kt").lines().filter { it.contains("EXTRA_SOURCE") }
        val renders = Regex("""setContentText|setContentTitle|setSubText|setTicker|setSummaryText|setBigContentTitle|setStyle|\.setText\(|setCustomContentView|bigText|contentDescription""")
        lines.forEach { l -> assertFalse("EXTRA_SOURCE reaches a rendered field: $l", renders.containsMatchIn(l)) }
        // It is only compared in memory (getString) or put into the extras bundle for matching.
        lines.forEach { l -> assertTrue("unexpected use of EXTRA_SOURCE: $l", l.contains("getString(EXTRA_SOURCE)") || l.contains("putString(EXTRA_SOURCE") || l.contains("const val EXTRA_SOURCE")) }
        // And the value read back is never an argument to a text builder in the code that reads it.
        val poster = code("service/RelayPoster.kt")
        assertFalse(Regex("""source\b[^\n]*\b(setContentText|setContentTitle|setSubText)""").containsMatchIn(poster))
    }

    // ------------------------------------------------------------------ T-28 detail and thread screens: no text in snackbars or toasts

    @Test fun t28_snackbarsAndToastsCarryNoNotificationText() {
        listOf("ui/screens/NotificationDetailScreen.kt", "ui/screens/ThreadScreen.kt").forEach { f ->
            val c = code(f)
            c.lines().filter { it.contains("showSnackbar") || it.contains("Toast") }.forEach { l ->
                assertFalse("$f: $l", Regex("""\b(note|n|it)\.(title|text)\b""").containsMatchIn(l))
            }
        }
    }

    // ------------------------------------------------------------------ T-29 / T-32 nothing new stored, asked or sent

    @Test fun t29_noNewSchemaOrMigration() {
        val schemas = File(appRoot, "schemas").walkTopDown().filter { it.isFile && it.extension == "json" }.flatMap { it.walkTopDown().filter { f -> f.isFile } }.map { it.parentFile.name + "/" + it.name }.toList()
        assertTrue(schemas.toString(), schemas.any { it.endsWith("/29.json") })
        // A20 adds no schema. Version numbers are assigned at merge time (Mio A22 round B holds v30 provisionally), so the intent is
        // pinned on the A20 files themselves: none declares an entity, a DAO, a database or a migration, and no version beyond the
        // single provisional one exists.
        // Restated at equal strength in the B labels build (owner's typed MQ-1 line, 26 Nov 2026, "because v31 adds a migration"):
        // v31 is B labels' own schema, so no version beyond it exists, and 31.json is 30.json plus only B labels' two columns.
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): v32 is Lio Stage 1A's own
        // schema, so no version beyond it exists, and 32.json is 31.json plus only Lio Stage 1A's four tables.
        val schemaDir = File(appRoot, "schemas/com.riyo.app.data.local.RiyoDatabase")
        fun createSql(n: Int) = Regex("\"tableName\": \"([^\"]+)\",\\s*\"createSql\": \"([^\"]*)\"")
            .findAll(File(schemaDir, "$n.json").readText()).associate { it.groupValues[1] to it.groupValues[2] }
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-08); v33 adds a migration): v33 is circles' own schema, so no version
        // beyond it exists, and 33.json is 32.json plus only circles' two tables. (P-08)
        assertFalse("an unexpected v34 schema appeared", schemas.any { it.endsWith("/34.json") })
        assertEquals("v33 adds only circles' two tables", createSql(32).keys + setOf("rio_circles", "rio_circle_members"), createSql(33).keys)
        assertEquals("v33 changes no other table", createSql(32), createSql(33) - setOf("rio_circles", "rio_circle_members"))
        val v32 = createSql(32)
        assertEquals("v32 adds only Lio Stage 1A's four tables", createSql(31).keys + setOf("memory_star", "book_exclusion", "collection", "collection_member"), v32.keys)
        assertEquals("v32 changes no other table", createSql(31), v32 - setOf("memory_star", "book_exclusion", "collection", "collection_member"))
        val v30 = createSql(30); val v31 = createSql(31)
        assertTrue("sanity: tables read", v30.size > 40 && "relationship_context" in v30)
        assertEquals("v31 adds no table", v30.keys, v31.keys)
        assertEquals("v31 changes no other table", v30 - "relationship_context", v31 - "relationship_context")
        assertEquals("v31 is only B labels' two columns",
            v30.getValue("relationship_context").replace("`updatedAt` INTEGER NOT NULL, PRIMARY KEY", "`updatedAt` INTEGER NOT NULL, `label2` TEXT, `label3` TEXT, PRIMARY KEY"),
            v31.getValue("relationship_context"))
        val a20Files = listOf(
            "domain/engine/EventLabel.kt", "domain/engine/Privacy.kt", "ui/screens/NotificationDetailScreen.kt",
            "ui/screens/ThreadScreen.kt", "domain/engine/Explainer.kt", "domain/engine/EventPhrase.kt",
        ).map { file(it).also { f -> assertTrue("A20 file missing: ${f.path}", f.isFile) } }
        val storing = a20Files.filter { f -> Regex("""@Entity|@Dao|@Database|Migration\(""").containsMatchIn(f.readText()) }.map(::rel)
        assertTrue("A20 code declares storage: $storing", storing.isEmpty())
    }

    @Test fun t32_noNewPermissionAndNoNetworkClass() {
        val manifest = File(appRoot, "src/main/AndroidManifest.xml").readText()
        val perms = Regex("""uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSortedSet()
        assertEquals(setOf(
            "android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_CONTACTS", "android.permission.READ_CALENDAR",
            "android.permission.POST_NOTIFICATIONS", "android.permission.ACTIVITY_RECOGNITION", "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS", "android.permission.health.READ_EXERCISE",
            "android.permission.USE_BIOMETRIC",   // Core Amendment D (app lock), owner's build line of 25 Nov 2026; not A20's
            "android.permission.RECORD_AUDIO",   // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): asked only when you first record; not A20's
        ), perms.toSet())
        assertFalse(perms.any { it.contains("INTERNET") })
        val net = allKotlin.filter { f -> f.readLines().any { l -> l.startsWith("import ") && Regex("""java\.net\.(Http|URL)|okhttp|retrofit|firebase|com\.google\.android\.gms\.analytics""", RegexOption.IGNORE_CASE).containsMatchIn(l) } }.map(::rel)
        assertTrue("network or analytics reference: $net", net.isEmpty())
    }

    @Test fun t32_a20AddsNoSettingKeyAndNoStartupStep() {
        val settings = src("data/prefs/SettingsRepository.kt")
        assertFalse(settings.lowercase().contains("a20"))
        assertFalse(code("RiyoApplication.kt").contains("EventLabel"))
    }

    // owner-approved wording D12 23 Oct
    @Test fun d12_privacyAndOnboardingWording() {
        val priv = src("ui/screens/PrivacyCenterScreen.kt")
        val onb = src("ui/screens/OnboardingScreen.kt")
        val det = src("ui/screens/NotificationDetailScreen.kt")
        assertFalse(priv.contains("secure hardware"))
        assertTrue(priv.contains("Android Keystore") && onb.contains("Android Keystore"))
        assertTrue("onboarding uses the A20 sentence", onb.contains("A20_TEXT_NOT_SHOWN_SENTENCE"))
        assertTrue("privacy page uses the A20 sentence", priv.contains("A20_TEXT_NOT_SHOWN_SENTENCE"))
        assertTrue(det.contains("except for items still in progress under Live now"))
        assertFalse("the overstating baseline is gone", det.contains("it never shows you the message text"))
    }

    // T-34: de-duplication keys on the stored title and text exactly as before.
    @Test fun t34_contentHashIsUnchanged() {
        val c = code("data/repository/NotificationRepository.kt")
        assertTrue(c.contains("(raw.title + \"\\u0000\" + raw.text + (raw.messageAt?.let { \"\\u0000${'$'}it\" } ?: \"\")).hashCode()"))
    }

    // Phase 2C: a counterparty is a name; every display read goes through EventLabel.counterparty (Hide names).
    private val counterpartyAllowed = mapOf(
        "domain/engine/EventLabel.kt" to "the accessor",
        "domain/model/Event.kt" to "the field",
        "domain/engine/FinancialParser.kt" to "extraction",
        "domain/engine/EventExtractor.kt" to "extraction",
        "data/repository/NotificationRepository.kt" to "storage",
        "domain/engine/Obligations.kt" to "bill de-duplication keys, never displayed",
        "domain/engine/Threads.kt" to "removes the name from a reason line under Hide names",
        "domain/engine/EventPhrase.kt" to "DELIVERY: the counterparty is the app name",
        "ui/LioViewModel.kt" to "a count of debits, never displayed",
        "data/repository/LioRepository.kt" to "Lio payment signals (existing; outside A20 display scope, flagged to Master)",
    )

    @Test fun counterpartyIsOnlyReadThroughTheAccessorForDisplay() {
        val readers = allKotlin.filter { Regex("""(?<!EventLabel)\.counterparty""").containsMatchIn(codeOf(it.readText())) }.map(::rel)
            .filterNot { it.startsWith("domain/mio/") }.sorted()
        val unexpected = readers.filterNot { it in counterpartyAllowed }
        assertTrue("direct reads of event.counterparty: $unexpected", unexpected.isEmpty())
        assertFalse(Regex("""(?<!EventLabel)\.counterparty""").containsMatchIn(code("domain/engine/Explainer.kt")))
        // EventPhrase reads it only for DELIVERY.
        val lines = code("domain/engine/EventPhrase.kt").lines().filter { Regex("""(?<!EventLabel)\.counterparty""").containsMatchIn(it) }
        lines.forEach { assertTrue(it, it.contains("DELIVERY")) }
    }
}
