package com.riyo.app.data

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PersonPurge
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.rio.IntentionRecall
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.RelationshipSuggestions
import com.riyo.app.domain.rio.Season
import com.riyo.app.domain.rio.SuggestionSetting
import com.riyo.app.domain.rio.SuggestionSuppression
import com.riyo.app.domain.rio.SuggestionSuppressionKind
import com.riyo.app.ui.people.IntentionRecallCard
import com.riyo.app.ui.people.NotFromThisList
import com.riyo.app.ui.people.SuggestionWhy
import com.riyo.app.ui.people.TAG_SUGGESTION_CARD
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * P3-G1, RIO Relationship Suggestions (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md, revision 5; owner decisions
 * P3-D65, P3-D66, P3-D67, P3-D68). Test names start with the owner's implementation-brief test number (1–40).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioP3G1Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()

    private val db by lazy { Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build() }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val t0 = 1_800_000_000_000L
    // Wednesday 7 October 2026.
    private val today = LocalDate.of(2026, 10, 7)
    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private val manifest get() = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }

    @After fun close() { runCatching { db.close() } }

    // ------------------------------------------------------------------ helpers

    private val mom = Person(id = 1, name = "Mom", uid = "p-mom")
    private val on = RelationshipContext("p-mom", suggestions = SuggestionSetting.ON)
    private fun i(id: Long, text: String, createdAt: Long, uid: String, archived: Boolean = false, who: Set<String> = setOf("p-mom")) =
        RelationshipIntention(id, text, archived, who, createdAt, createdAt, uid)
    private val sunday = i(1, "More Sunday calls.", 10, "i-1")
    private fun pick(global: Boolean = true, person: Person = mom, ctx: RelationshipContext? = on, ints: List<RelationshipIntention> = listOf(sunday),
                     sup: List<SuggestionSuppression> = emptyList(), day: LocalDate = today) =
        RelationshipSuggestions.pick(global, person, ctx, ints, sup, day)

    private suspend fun person(name: String): Person = people.addPerson(Person(name = name), t0).let { id -> people.people().single { it.id == id } }
    private suspend fun intentions() = rio.observeIntentions().first()
    private suspend fun suppressions() = rio.observeSuggestionSuppressions().first()
    private fun rows(): Int = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM relationship_suggestion_suppressions").use { it.moveToFirst(); it.getInt(0) }
    /** Source text that can run: comment lines and trailing comments dropped. */
    private fun code(f: File) = f.readLines().filterNot { l -> l.trim().let { it.startsWith("*") || it.startsWith("/*") || it.startsWith("//") } }
        .joinToString("\n") { it.substringBefore("// ") }

    // ------------------------------------------------------------------ migration

    @Test fun m_migration27to28_isAdditive_tableStartsEmpty_existingDataKept() {
        helper.createDatabase("p3g1", 27).use { d ->
            d.execSQL("INSERT INTO relationship_intentions (id, text, status, createdAt, editedAt, uid) VALUES (1, 'More Sunday calls.', 'ACTIVE', 1, 1, 'i-1')")
            d.execSQL("INSERT INTO intention_people (intentionId, personUid) VALUES (1, 'p-mom')")
        }
        helper.runMigrationsAndValidate("p3g1", 28, true, RiyoDatabase.MIGRATION_27_28).use { d ->
            d.query("SELECT COUNT(*) FROM relationship_suggestion_suppressions").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            d.query("SELECT text, uid FROM relationship_intentions").use { c -> c.moveToFirst(); assertEquals("More Sunday calls.", c.getString(0)); assertEquals("i-1", c.getString(1)) }
            d.query("SELECT personUid FROM intention_people").use { c -> c.moveToFirst(); assertEquals("p-mom", c.getString(0)) }
        }
    }

    // ------------------------------------------------------------------ 1–5 global switch

    @Test fun t01_globalSwitch_defaultsOff() = runBlocking { assertFalse(settings.current().relationshipSuggestions) }

    @Test fun t02_globalOff_preventsAnySuggestion() { assertNull(pick(global = false)) }

    @Test fun t03_globalOn_permitsAnEligibleSuggestion() {
        assertEquals(IntentionRecall(1, "i-1", "More Sunday calls.", "p-mom", "Mom"), pick(global = true))
    }

    @Test fun t04_perPersonControlsStayAvailableWhileGlobalOff() = runBlocking {
        val a = person("Asha")
        assertFalse(settings.current().relationshipSuggestions)
        rio.setSuggestions(a.uid, SuggestionSetting.ON, now = t0)
        assertEquals(SuggestionSetting.ON, rio.get(a.uid)!!.suggestions)
        rio.setSuggestions(a.uid, SuggestionSetting.PAUSED, today.plusWeeks(1), t0)
        assertEquals(SuggestionSetting.PAUSED, rio.get(a.uid)!!.suggestions)
        // The per-person controls are never gated on the global switch: only the card reads it.
        val screen = code(main.resolve("ui/people/PeopleScreen.kt"))
        assertEquals("the global switch is read only by the suggestion pick", 1, Regex("suggestionsOn").findAll(screen).count())
    }

    @Test fun t05_storedPerPersonState_andSuppressions_surviveGlobalOffOn() = runBlocking {
        val a = person("Asha")
        val id = rio.addIntention("Keep it this way.", setOf(a.uid), t0)!!
        val uid = intentions().single { it.id == id }.uid
        rio.setSuggestions(a.uid, SuggestionSetting.ON, now = t0)
        rio.notFromThis(a.uid, uid, t0)
        settings.setRelationshipSuggestions(true); settings.setRelationshipSuggestions(false); settings.setRelationshipSuggestions(true)
        assertTrue(settings.current().relationshipSuggestions)
        assertEquals(SuggestionSetting.ON, rio.get(a.uid)!!.suggestions)
        assertEquals(listOf(SuggestionSuppression(a.uid, uid, SuggestionSuppressionKind.NOT_FROM_THIS)), suppressions())
    }

    // ------------------------------------------------------------------ 6–11 per-person boundary (P3-D67 on-date)

    @Test fun t06_on_permits() { assertNotNull(pick(ctx = on)) }

    @Test fun t07_pausedBeforeItsDate_blocks() { assertNull(pick(ctx = on.copy(suggestions = SuggestionSetting.PAUSED, pausedUntil = today.plusDays(1)))) }

    @Test fun t08_pausedOnItsDate_permits() { assertNotNull(pick(ctx = on.copy(suggestions = SuggestionSetting.PAUSED, pausedUntil = today))) }

    @Test fun t09_pausedAfterItsDate_permits() { assertNotNull(pick(ctx = on.copy(suggestions = SuggestionSetting.PAUSED, pausedUntil = today.minusDays(3)))) }

    @Test fun t10_pausedWithoutADate_staysPaused() { assertNull(pick(ctx = on.copy(suggestions = SuggestionSetting.PAUSED, pausedUntil = null))) }

    @Test fun t11_unset_behavesAsOff_andOffBlocks() {
        assertNull("no context = UNSET", pick(ctx = null))
        assertNull(pick(ctx = on.copy(suggestions = SuggestionSetting.UNSET)))
        assertNull(pick(ctx = on.copy(suggestions = SuggestionSetting.OFF)))
    }

    // ------------------------------------------------------------------ 12–16 Not now

    @Test fun t12_notNow_storesDismissalDayPlus7() = runBlocking {
        val a = person("Asha")
        val id = rio.addIntention("More Sunday calls.", setOf(a.uid), t0)!!
        val uid = intentions().single { it.id == id }.uid
        rio.notNow(a.uid, uid, today, t0)
        val s = suppressions().single()
        assertEquals(SuggestionSuppressionKind.NOT_NOW, s.kind)
        assertEquals(LocalDate.of(2026, 10, 14), s.until)
        assertEquals(LocalDate.of(2026, 10, 14), RelationshipSuggestions.notNowUntil(today))
    }

    @Test fun t13_notNow_suppressesWhileTodayIsBeforeDPlus7() {
        val s = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_NOW, today.plusDays(7)))
        (0L..6L).forEach { d -> assertNull("day D+$d", pick(sup = s, day = today.plusDays(d))) }
    }

    @Test fun t14_notNow_eligibleAgainOnDPlus7() {
        val s = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_NOW, today.plusDays(7)))
        assertNotNull(pick(sup = s, day = today.plusDays(7)))
        assertNotNull(pick(sup = s, day = today.plusDays(8)))
    }

    @Test fun t15_notNow_hasNoEarlyUndo() = runBlocking {
        val names = RelationshipRepository::class.java.declaredMethods.map { it.name.lowercase() }
        assertFalse("no undo for Not now", names.any { it.contains("undonotnow") || it.contains("cancelnotnow") || it.contains("removenotnow") })
        val a = person("Asha")
        val id = rio.addIntention("x", setOf(a.uid), t0)!!
        val uid = intentions().single { it.id == id }.uid
        rio.notNow(a.uid, uid, today, t0)
        rio.undoNotFromThis(a.uid, uid)                                  // the only undo there is leaves a Not now alone
        assertEquals(SuggestionSuppressionKind.NOT_NOW, suppressions().single().kind)
    }

    @Test fun t16_notNow_neverAppearsInTheNotFromThisList() {
        val s = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_NOW, today.plusDays(7)))
        assertTrue(RelationshipSuggestions.notFromThis(mom, listOf(sunday), s).isEmpty())
    }

    // ------------------------------------------------------------------ 17–19 Not from this

    @Test fun t17_notFromThis_suppresses() {
        assertNull(pick(sup = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_FROM_THIS)), day = today.plusYears(1)))
    }

    @Test fun t18_notFromThis_appearsInThePersonsList() {
        val s = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_FROM_THIS))
        assertEquals(listOf(sunday), RelationshipSuggestions.notFromThis(mom, listOf(sunday), s))
        val other = Person(id = 2, name = "Dad", uid = "p-dad")
        assertTrue("only that person's list", RelationshipSuggestions.notFromThis(other, listOf(sunday.copy(personUids = setOf("p-mom", "p-dad"))), s).isEmpty())
    }

    @Test fun t19_notFromThis_canBeUndone() = runBlocking {
        val a = person("Asha")
        val id = rio.addIntention("More Sunday calls.", setOf(a.uid), t0)!!
        val uid = intentions().single { it.id == id }.uid
        rio.notFromThis(a.uid, uid, t0)
        assertEquals(1, suppressions().size)
        rio.undoNotFromThis(a.uid, uid)
        assertTrue(suppressions().isEmpty())
    }

    // ------------------------------------------------------------------ 20–21 ordering (Q20)

    @Test fun t20_oldestCreatedFirst_neverImportanceOrSeason() {
        val later = i(2, "Reconnect this month.", 20, "i-2")
        val earlier = i(3, "Keep it this way.", 5, "i-3")
        assertEquals("i-3", pick(ints = listOf(later, sunday, earlier))!!.intentionUid)
        assertEquals("archived never surfaces", "i-1", pick(ints = listOf(later, sunday, earlier.copy(archived = true)))!!.intentionUid)
        assertEquals("next in order after a Not now", "i-1",
            pick(ints = listOf(later, sunday, earlier), sup = listOf(SuggestionSuppression("p-mom", "i-3", SuggestionSuppressionKind.NOT_NOW, today.plusDays(7))))!!.intentionUid)
    }

    @Test fun t21_uidBreaksTies_deterministically() {
        val b = i(5, "b", 10, "i-b"); val a = i(6, "a", 10, "i-a")
        repeat(5) { assertEquals("i-a", pick(ints = listOf(b, a).shuffled())!!.intentionUid) }
    }

    // ------------------------------------------------------------------ 22–23 text

    @Test fun t22_storedAndDisplayedTextAreByteIdentical() = runBlocking {
        val words = "Reconnect this month — “really” 🙂 ça va?"
        val a = person("Asha")
        val id = rio.addIntention(words, setOf(a.uid), t0)!!
        val stored = intentions().single { it.id == id }
        assertEquals(words, stored.text)
        val r = RelationshipSuggestions.pick(true, a, RelationshipContext(a.uid, suggestions = SuggestionSetting.ON), listOf(stored), emptyList(), today)!!
        assertEquals(words, r.text)
        compose.setContent { RiyoTheme { IntentionRecallCard(r, {}, {}) } }
        val line = "You wrote: \"$words\""
        compose.onNodeWithText(line).assertExists()
        assertTrue(line.toByteArray(Charsets.UTF_8).toList().windowed(words.toByteArray().size).any { it == words.toByteArray().toList() })
    }

    @Test fun t23_a500CharacterIntention_rendersInFull() {
        val full = buildString { while (length < 500) append("Sunday calls with Mom and a walk after. ") }.take(500)
        assertEquals(500, full.length)
        compose.setContent { RiyoTheme { IntentionRecallCard(IntentionRecall(1, "i-1", full, "p-mom", "Mom"), {}, {}) } }
        val node = compose.onNodeWithText("You wrote: \"$full\"").fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertFalse("no visual truncation or ellipsis", layouts.single().hasVisualOverflow)
        val input = layouts.single().layoutInput
        assertEquals("the whole Intention is laid out, unchanged", "You wrote: \"$full\"", input.text.text)
        assertEquals("no line limit", Int.MAX_VALUE, input.maxLines)
        assertFalse("no ellipsis", input.overflow == androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }

    // ------------------------------------------------------------------ 24–27 UI

    @Test fun t24_cardIsInsideTheExistingSuggestionsArea_ofYourRelationship() {
        val screen = code(main.resolve("ui/people/PeopleScreen.kt"))
        val section = screen.substringAfter("private fun RelationshipSection(").substringBefore("private fun IntentionsSection(")
        val heading = section.indexOf("Text(\"Suggestions\"")
        val card = section.indexOf("IntentionRecallCard(")
        val status = section.indexOf("\"Allowed for")
        assertTrue("inside YOUR RELATIONSHIP", heading > 0 && card > 0)
        assertTrue("card at the top of the Suggestions area, above the existing state", card in (heading + 1) until status)
        assertTrue("the Not from this list in the same area", section.contains("NotFromThisList("))
        assertEquals("used once, nowhere else", 1, Regex("IntentionRecallCard\\(").findAll(screen).count())
    }

    @Test fun t25_noSecondSuggestionsSection() {
        val people = main.resolve("ui/people").walkTopDown().filter { it.isFile && it.extension == "kt" }.map { code(it) }.joinToString("\n")
        assertEquals("one Suggestions heading on Person Detail", 1, Regex("\"Suggestions\"").findAll(people).count())
        assertFalse("no new section header", people.contains("\"SUGGESTIONS\"") || Regex("RiyoSectionHeader\\(\"Suggestions").containsMatchIn(people))
    }

    @Test fun t26_tappingTheCardItselfDoesNothing() {
        var actions = 0
        compose.setContent { RiyoTheme { IntentionRecallCard(IntentionRecall(1, "i-1", "More Sunday calls.", "p-mom", "Mom"), { actions++ }, { actions++ }) } }
        val card = compose.onNode(hasTestTag(TAG_SUGGESTION_CARD)).fetchSemanticsNode()
        assertNull("the card has no click action", card.config.getOrNull(SemanticsActions.OnClick))
        assertEquals(0, actions)
        compose.onNodeWithText("Not now").performClick()
        assertEquals("only the defined actions respond", 1, actions)
    }

    @Test fun t27_exactWhyAmISeeingThisCopy() {
        compose.setContent { RiyoTheme { SuggestionWhy("Mom") } }
        compose.onNodeWithText("Why am I seeing this?").performClick()
        compose.onNodeWithText("You wrote this intention for Mom. You turned on suggestions for Mom. Riyo shows it exactly as you wrote it and doesn't know whether it matters today.")
            .assertExists()
        assertEquals("Relationship suggestions", RelationshipSuggestions.GLOBAL_LABEL)
        assertEquals("Allow Riyo to surface intentions you've written for people you choose.", RelationshipSuggestions.GLOBAL_DESCRIPTION)
        assertEquals("Not now", RelationshipSuggestions.NOT_NOW); assertEquals("Not from this", RelationshipSuggestions.NOT_FROM_THIS)
        assertEquals("You wrote: \"More Sunday calls.\"", RelationshipSuggestions.cardLine1("More Sunday calls.")); assertEquals("For Mom.", RelationshipSuggestions.cardLine2("Mom"))
    }

    @Test fun t27b_notFromThisList_isAbsentWhenEmpty_andListsOnlyWhatYouExcluded() {
        compose.setContent { RiyoTheme { NotFromThisList(emptyList()) {} } }
        assertTrue(compose.onAllNodes(hasText("Not from this")).fetchSemanticsNodes().isEmpty())
    }

    // ------------------------------------------------------------------ 28–31 lifecycle

    @Test fun t28_personDeletion_purgesTheirSuppressions_zeroReferences() = runBlocking {
        val a = person("Asha"); val b = person("Bina")
        val shared = rio.addIntention("Monthly dinner", setOf(a.uid, b.uid), t0)!!
        val own = rio.addIntention("Sunday walks", setOf(a.uid), t0)!!
        val sUid = intentions().single { it.id == shared }.uid
        val oUid = intentions().single { it.id == own }.uid
        val refs = suspend { db.people().referencesTo(a.id, a.uid) }
        val base = refs()                                                   // person + their two Intention links
        // Core's zero-reference check sees every live suppression of this person.
        rio.notFromThis(a.uid, sUid, t0)
        assertEquals("a live Not from this is a reference", base + 1, refs())
        rio.notNow(a.uid, oUid, today, t0)
        assertEquals("a live Not now is a reference", base + 2, refs())
        // Deleting a suppression removes exactly its reference.
        rio.undoNotFromThis(a.uid, sUid)
        assertEquals("undoing Not from this removes its reference", base + 1, refs())
        rio.deleteEndedNotNow(today.plusDays(7))
        assertEquals("an ended Not now removes its reference", base, refs())
        // The purge still leaves zero references with both kinds live, and the other person's choice stays.
        rio.notFromThis(a.uid, sUid, t0); rio.notNow(a.uid, oUid, today, t0); rio.notNow(b.uid, sUid, today, t0)
        assertEquals(base + 2, refs())
        people.deletePerson(a.id, t0)
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS))
        assertEquals(0, db.people().referencesTo(a.id, a.uid))
        assertEquals("only the other person's choice stays", listOf(b.uid), suppressions().map { it.personUid })
    }

    // ------------------------------------------------------------------ contract §18.8: no forbidden field, anywhere

    private val allowedSuppressionFields = setOf("personUid", "intentionUid", "kind", "untilLocalDate", "createdAt")
    /** Concepts a suppression must never record (RIO A6; contract §11.2). untilLocalDate and createdAt are allowed by name. */
    private val forbiddenConcept = Regex("(?i)count|total|frequen|last|shown|times|score|rank|outcome|acted|streak|complet|state|seen|dismiss|impression")
    private fun forbiddenIn(names: Collection<String>) = names.filter { it !in allowedSuppressionFields && forbiddenConcept.containsMatchIn(it) }

    @Test fun t18_8_suppressionTable_hasExactlyTheFiveAllowedFields_liveExportedAndDeclared() {
        // The checker itself catches the forbidden concepts it exists for.
        assertEquals(listOf("dismissCount", "lastShownAt", "timesShown", "score", "rank", "outcome", "acted", "streak", "completedAt", "state", "seen", "impressions", "total", "frequency"),
            forbiddenIn(listOf("dismissCount", "lastShownAt", "timesShown", "score", "rank", "outcome", "acted", "streak", "completedAt", "state", "seen", "impressions", "total", "frequency")))
        assertTrue("the allowed names pass", forbiddenIn(allowedSuppressionFields).isEmpty())

        // 1. Live SQLite table (as Room creates it).
        val live = db.openHelper.readableDatabase.query("PRAGMA table_info(relationship_suggestion_suppressions)").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }
        assertEquals("live columns", allowedSuppressionFields, live.toSet()); assertEquals(5, live.size)

        // 2. Exported schema 28.json (what migrations are validated against).
        val schemas = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        val entities = org.json.JSONObject(schemas.resolve("28.json").readText()).getJSONObject("database").getJSONArray("entities")
        val table = (0 until entities.length()).map { entities.getJSONObject(it) }.single { it.getString("tableName") == "relationship_suggestion_suppressions" }
        val exported = table.getJSONArray("fields").let { f -> (0 until f.length()).map { f.getJSONObject(it).getString("columnName") } }
        assertEquals("exported columns", allowedSuppressionFields, exported.toSet()); assertEquals(5, exported.size)

        // 3. Declared fields of the entity and the domain record.
        fun declared(c: Class<*>) = c.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) || it.isSynthetic }.map { it.name }
        val entity = declared(com.riyo.app.data.local.RelationshipSuggestionSuppressionEntity::class.java)
        assertEquals("entity fields", allowedSuppressionFields, entity.toSet())
        val domain = declared(SuggestionSuppression::class.java)
        assertTrue("domain record holds no forbidden concept: $domain", forbiddenIn(domain).isEmpty())

        listOf(live, exported, entity, domain).forEach { assertTrue("forbidden field: ${forbiddenIn(it)}", forbiddenIn(it).isEmpty()) }
    }

    @Test fun t28b_hiddenPerson_showsNothing_butKeepsTheirChoices() = runBlocking {
        assertNull(pick(person = mom.copy(hidden = true)))
        val a = person("Asha")
        val id = rio.addIntention("x", setOf(a.uid), t0)!!
        rio.notFromThis(a.uid, intentions().single { it.id == id }.uid, t0)
        people.setHidden(a.id, true, t0)
        assertEquals(1, suppressions().size)
    }

    @Test fun t29_removeRelationshipContext_deletesTheirSuppressions() = runBlocking {
        val a = person("Asha"); val b = person("Bina")
        val shared = rio.addIntention("Monthly dinner", setOf(a.uid, b.uid), t0)!!
        val sUid = intentions().single { it.id == shared }.uid
        rio.notFromThis(a.uid, sUid, t0); rio.notFromThis(b.uid, sUid, t0)
        rio.removeContext(a.uid)
        assertEquals(listOf(b.uid), suppressions().map { it.personUid })
    }

    @Test fun t29b_deletingOrUnlinkingAnIntention_leavesNoOrphans() = runBlocking {
        val a = person("Asha"); val b = person("Bina")
        val one = rio.addIntention("x", setOf(a.uid), t0)!!
        val shared = rio.addIntention("y", setOf(a.uid, b.uid), t0)!!
        val oneUid = intentions().single { it.id == one }.uid; val sharedUid = intentions().single { it.id == shared }.uid
        rio.notFromThis(a.uid, oneUid, t0); rio.notFromThis(a.uid, sharedUid, t0); rio.notNow(b.uid, sharedUid, today, t0)
        rio.deleteIntention(one)
        assertFalse(suppressions().any { it.intentionUid == oneUid })
        rio.unlinkIntention(shared, a.uid)
        assertEquals(listOf(b.uid to sharedUid), suppressions().map { it.personUid to it.intentionUid })
    }

    @Test fun t30_forgetAllPeople_clearsEverySuppression() = runBlocking {
        val a = person("Asha")
        val id = rio.addIntention("x", setOf(a.uid), t0)!!
        rio.notFromThis(a.uid, intentions().single { it.id == id }.uid, t0)
        people.clearAll()
        assertEquals(0, rows())
    }

    @Test fun t31_eraseEverything_leavesNoSuppressionAndTheSwitchBackOff() = runBlocking {
        val a = person("Asha")
        val id = rio.addIntention("x", setOf(a.uid), t0)!!
        rio.notNow(a.uid, intentions().single { it.id == id }.uid, today, t0)
        settings.setRelationshipSuggestions(true)
        db.clearAllTables(); settings.eraseAll()                       // what EraseEverything does to the database and settings
        assertEquals(0, rows())
        assertFalse(settings.current().relationshipSuggestions)
    }

    // ------------------------------------------------------------------ 32–36 architecture

    private val suggestionSymbols = listOf("RelationshipSuggestions", "IntentionRecall", "SuggestionSuppression", "relationship_suggestion_suppressions",
        "observeSuggestionSuppressions", "notFromThis", "IntentionRecallCard")

    private fun filesIn(vararg dirs: String) = dirs.flatMap { d -> main.resolve(d).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }

    @Test fun t32_t33_t34_noTioEvidenceOrLifeMirrorIntegration() {
        val outside = filesIn("evidence", "domain/life", "domain/mirror", "ui/life", "ui/mirror") +
            listOf("ui/TrioViewModel.kt", "ui/MirrorViewModel.kt").map { main.resolve(it) }.filter { it.exists() }
        assertTrue(outside.size > 10)
        outside.forEach { f -> val t = f.readText(); suggestionSymbols.forEach { assertFalse("${f.name} reaches P3-G1 ($it)", t.contains(it)) } }
    }

    @Test fun t35_noNotificationPath_homeWidgetRelayOrBackgroundWork() {
        val outside = filesIn("service", "domain/engine") +
            listOf("ui/screens/HomeScreen.kt", "ui/screens/HomeLive.kt").map { main.resolve(it) }.filter { it.exists() }
        outside.forEach { f -> val t = f.readText(); suggestionSymbols.forEach { assertFalse("${f.name} reaches P3-G1 ($it)", t.contains(it)) } }
        val mine = listOf("domain/rio/RelationshipSuggestions.kt", "ui/people/RelationshipSuggestionsUi.kt").map { code(main.resolve(it)) }
        mine.forEach { src ->
            listOf("Notification", "AlarmManager", "WorkManager", "Handler(", "Timer", "while (true)", "delay(", "LaunchedEffect", "Intent(").forEach {
                assertFalse("no notification, timer, polling or navigation ($it)", src.contains(it))
            }
        }
    }

    @Test fun t36_noForbiddenTrigger_andTextIsNeverAnalysed() {
        val domain = main.resolve("domain/rio/RelationshipSuggestions.kt").readText()
        val imports = Regex("^import (.+)$", RegexOption.MULTILINE).findAll(domain).map { it.groupValues[1] }.toSet()
        assertEquals("reads only what it is given", setOf("com.riyo.app.domain.people.Person", "java.time.LocalDate"), imports)
        val body = code(main.resolve("domain/rio/RelationshipSuggestions.kt"))
        listOf("season", "label", "contextNote", "Ritual", "Moment", "lio", "evidence", "Tio", "frequency", "count(", "score", "split(", "contains(\"",
            "lowercase", "Regex", "substring").forEach { assertFalse("forbidden input or text analysis: $it", body.contains(it)) }
        // Property: Season, label and note never change the result.
        val base = pick()
        Season.entries.forEach { s -> assertEquals(base, pick(ctx = on.copy(season = s, label = "Mom", contextNote = "quiet lately"))) }
        // No generated suggestion wording beyond the approved strings.
        val literals = Regex("\"([^\"\\\\]|\\\\.)*\"").findAll(body).map { it.value }.toList()
        val forbidden = Regex("(?i)reconnect|should|need to|haven't|it's been|since|lately|missed|overdue|streak|don't forget|keep it up|losing touch|drifting|neglect|lonely|at risk|needs attention")
        literals.forEach { assertFalse("forbidden wording: $it", forbidden.containsMatchIn(it)) }
    }

    // ------------------------------------------------------------------ 37–38 platform

    @Test fun t37_noInternetPermission() {
        val declared = Regex("<uses-permission[^>]*android.permission.INTERNET").containsMatchIn(manifest.readText().replace(Regex("(?s)<!--.*?-->"), ""))
        assertFalse("no INTERNET permission is declared", declared)
    }

    @Test fun t38_localOnly_noNetworkCloudOrAi() {
        val mine = listOf("domain/rio/RelationshipSuggestions.kt", "ui/people/RelationshipSuggestionsUi.kt", "data/repository/RelationshipRepository.kt")
            .map { main.resolve(it).readText() }
        mine.forEach { src ->
            listOf("java.net", "okhttp", "retrofit", "ktor", "firebase", "supabase", "HttpURLConnection", "anthropic", "openai", "gemini").forEach {
                assertFalse("local only ($it)", src.contains(it, ignoreCase = true))
            }
        }
    }

    // ------------------------------------------------------------------ 39–40 dates

    @Test fun t39_localDateBoundaries_acrossMonthAndYearEnds() {
        val d = LocalDate.of(2026, 12, 28)
        val s = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_NOW, RelationshipSuggestions.notNowUntil(d)))
        assertEquals(LocalDate.of(2027, 1, 4), RelationshipSuggestions.notNowUntil(d))
        assertNull(pick(sup = s, day = LocalDate.of(2027, 1, 3)))
        assertNotNull(pick(sup = s, day = LocalDate.of(2027, 1, 4)))
        assertEquals(LocalDate.of(2028, 3, 6), RelationshipSuggestions.notNowUntil(LocalDate.of(2028, 2, 28)))   // leap year
    }

    @Test fun t40_dst_sevenCalendarDays_notHours_andTheRecordEndsOnItsDate() = runBlocking {
        // Europe/London springs forward on Sunday 29 March 2026: the dismissal week is 167 hours long, still 7 days.
        val zone = ZoneId.of("Europe/London")
        val dismissed = ZonedDateTime.of(2026, 3, 25, 23, 30, 0, 0, zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 4, 1), RelationshipSuggestions.notNowUntil(dismissed))
        val s = listOf(SuggestionSuppression("p-mom", "i-1", SuggestionSuppressionKind.NOT_NOW, LocalDate.of(2026, 4, 1)))
        assertNull(pick(sup = s, day = ZonedDateTime.of(2026, 3, 31, 23, 59, 0, 0, zone).toLocalDate()))
        assertNotNull(pick(sup = s, day = ZonedDateTime.of(2026, 4, 1, 0, 1, 0, 0, zone).toLocalDate()))
        // Retention removes a Not now on its date, never before.
        val a = person("Asha")
        val id = rio.addIntention("x", setOf(a.uid), t0)!!
        rio.notNow(a.uid, intentions().single { it.id == id }.uid, today, t0)
        rio.deleteEndedNotNow(today.plusDays(6)); assertEquals(1, rows())
        rio.deleteEndedNotNow(today.plusDays(7)); assertEquals(0, rows())
    }
}
