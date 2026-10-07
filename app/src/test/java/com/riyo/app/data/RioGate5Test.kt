package com.riyo.app.data

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.AnchorEntity
import com.riyo.app.data.local.RitualTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.data.repository.PersonPurge
import com.riyo.app.data.repository.RelationshipRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonDeletion
import com.riyo.app.domain.people.Relationship
import com.riyo.app.domain.rio.Occurrence
import com.riyo.app.domain.rio.Rhythm
import com.riyo.app.domain.rio.Ritual
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.domain.rio.Rituals
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.people.ComingUp
import com.riyo.app.ui.people.comingUpList
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * Gate 5 (docs/RIO_RITUALS_CONTRACT.md): RIO Rituals, passive relationship context that keeps what matters in view and
 * never keeps score. Letters in brackets map to the Gate 5 brief's test list (A–AL).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioGate5Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()

    private val db by lazy {
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
            .also { RitualTriggers.install(it.openHelper.writableDatabase) }      // the app installs it on open
    }
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val people by lazy { PeopleRepository(db, settings, object : ContactDates { override fun permitted() = false; override fun events() = emptyList<ContactEvent>() }) }
    private val rio by lazy { RelationshipRepository(db) }
    private val t0 = 1_800_000_000_000L
    // Wednesday 7 October 2026.
    private val today = LocalDate.of(2026, 10, 7)

    @After fun close() { runCatching { db.close() } }

    private suspend fun person(name: String): Person =
        people.addPerson(Person(name = name, relationship = Relationship.OTHER), t0).let { id -> people.people().single { it.id == id } }
    private suspend fun rituals() = rio.observeRituals().first()
    private fun r(rhythm: Rhythm, weekday: Int? = null, dom: Int? = null, month: Int? = null, day: Int? = null, ref: String? = null, archived: Boolean = false,
                  who: Set<String> = setOf("a"), text: String = "x") = Ritual(1, text, rhythm, weekday, dom, month, day, ref, archived, who)
    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    // ------------------------------------------------------------------ [A, B] migration

    @Test fun a_b_migration25to26_isAdditive_tablesStartEmpty_andIdsAreGiven() {
        helper.createDatabase("g5", 25).use { d ->
            d.execSQL("INSERT INTO people (id, name, relationship, label, important, note, source, confidence, privacy, createdAt, updatedAt, uid, hidden, lifecycle, purgeAttempts) " +
                "VALUES (7, 'Amma', 'FAMILY', NULL, 0, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1, '11111111-1111-4111-8111-111111111111', 0, 'ACTIVE', 0)")
        }
        helper.runMigrationsAndValidate("g5", 26, true, RiyoDatabase.MIGRATION_25_26).use { d ->
            listOf("relationship_anchors", "anchor_people").forEach { t -> d.query("SELECT COUNT(*) FROM $t").use { c -> c.moveToFirst(); assertEquals(t, 0, c.getInt(0)) } }
            d.query("SELECT name, uid FROM people").use { c -> c.moveToFirst(); assertEquals("Amma", c.getString(0)); assertEquals("11111111-1111-4111-8111-111111111111", c.getString(1)) }
            d.execSQL("INSERT INTO relationship_anchors (text, rhythm, createdAt, editedAt) VALUES ('Sunday call', 'WEEKLY', 1, 1)")
            d.query("SELECT uid FROM relationship_anchors").use { c -> c.moveToFirst(); assertEquals(36, c.getString(0).length) }
            d.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name = 'rio_anchor_date_gone'").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }

    // ------------------------------------------------------------------ [C–J] next occurrence

    @Test fun c_weekly_isTheNextThatWeekday_todayIncluded() {
        assertEquals(LocalDate.of(2026, 10, 11), (Rituals.next(r(Rhythm.WEEKLY, weekday = 7), today) as Occurrence.On).date)    // Sunday
        assertEquals(today, (Rituals.next(r(Rhythm.WEEKLY, weekday = 3), today) as Occurrence.On).date)                        // Wednesday = today
        assertEquals("Sunday", Rituals.words(Rituals.next(r(Rhythm.WEEKLY, weekday = 7), today), today))
    }

    @Test fun d_e_monthly_specificDay_day31UsesTheLastDay_andNoDayIsSomeTimeThisMonth() {
        assertEquals(LocalDate.of(2026, 10, 15), (Rituals.next(r(Rhythm.MONTHLY, dom = 15), today) as Occurrence.On).date)
        assertEquals(LocalDate.of(2026, 11, 5), (Rituals.next(r(Rhythm.MONTHLY, dom = 5), today) as Occurrence.On).date)
        assertEquals(LocalDate.of(2026, 11, 30), (Rituals.next(r(Rhythm.MONTHLY, dom = 31), LocalDate.of(2026, 11, 2)) as Occurrence.On).date)
        assertEquals(LocalDate.of(2027, 2, 28), (Rituals.next(r(Rhythm.MONTHLY, dom = 31), LocalDate.of(2027, 2, 1)) as Occurrence.On).date)
        assertEquals(Occurrence.SomeTimeThisMonth, Rituals.next(r(Rhythm.MONTHLY), today))
        assertEquals("Some time this month", Rituals.words(Occurrence.SomeTimeThisMonth, today))
    }

    @Test fun f_g_yearly_andTheLeapDay() {
        assertEquals(LocalDate.of(2026, 11, 12), (Rituals.next(r(Rhythm.YEARLY, month = 11, day = 12), today) as Occurrence.On).date)
        assertEquals(LocalDate.of(2027, 5, 12), (Rituals.next(r(Rhythm.YEARLY, month = 5, day = 12), today) as Occurrence.On).date)
        assertEquals("12 May", Rituals.words(Rituals.next(r(Rhythm.YEARLY, month = 5, day = 12), today), today))
        assertEquals(LocalDate.of(2027, 2, 28), (Rituals.next(r(Rhythm.YEARLY, month = 2, day = 29), today) as Occurrence.On).date)
        assertEquals(LocalDate.of(2028, 2, 29), (Rituals.next(r(Rhythm.YEARLY, month = 2, day = 29), LocalDate.of(2028, 1, 1)) as Occurrence.On).date)
    }

    @Test fun h_i_aLioDateIsReferencedNeverCopied_andDeletingItClearsTheReference() = runBlocking {
        val amma = person("Amma")
        val dateId = people.addMoment(LifeMoment(personId = amma.id, kind = MomentKind.ANNIVERSARY, month = 6, day = 12), t0)
        val dateUid = people.moments().single { it.id == dateId }.uid
        val id = rio.addRitual("Our anniversary trip", setOf(amma.uid), RitualRhythmChoice.YearlyOn(dateUid), t0)!!
        val stored = db.relationships().anchor(id)!!
        assertEquals(dateUid, stored.lifeMomentUid); assertNull("never a copy", stored.month); assertNull(stored.day)
        val dateOf: (String) -> Pair<Int, Int>? = { u -> if (u == dateUid) 6 to 12 else null }
        assertEquals(LocalDate.of(2027, 6, 12), (Rituals.next(rituals().single(), today, dateOf) as Occurrence.On).date)
        people.deleteMoment(dateId)
        val after = rituals().single()
        assertNull("the reference is cleared", after.lifeMomentUid)
        assertEquals("the Ritual stays", "Our anniversary trip", after.text)
        assertNull("no date: like now and then", Rituals.next(after, today) { null })
    }

    @Test fun j_nowAndThenHasNoOccurrence() {
        assertNull(Rituals.next(r(Rhythm.NONE), today)); assertNull(Rituals.words(null, today))
    }

    // ------------------------------------------------------------------ [K–P] people, archive, delete

    @Test fun k_l_m_n_o_p_peopleSharingArchiveDelete() = runBlocking {
        val a = person("Asha"); val b = person("Bina"); val c = person("Chitra")
        assertNull("always about someone", rio.addRitual("Dinner", emptySet(), RitualRhythmChoice.NowAndThen, t0))
        assertNull("your words are required", rio.addRitual("  ", setOf(a.uid), RitualRhythmChoice.NowAndThen, t0))
        val id = rio.addRitual("x".repeat(300), setOf(a.uid, b.uid), RitualRhythmChoice.Monthly(15), t0)!!
        assertEquals(Ritual.MAX, rituals().single().text.length)
        assertEquals(setOf(a.uid, b.uid), rituals().single().personUids)
        rio.shareRitual(id, c.uid); assertEquals(setOf(a.uid, b.uid, c.uid), rituals().single().personUids)
        rio.unshareRitual(id, b.uid); rio.unshareRitual(id, c.uid); assertEquals(setOf(a.uid), rituals().single().personUids)
        rio.unshareRitual(id, a.uid); assertEquals("the last person can't be removed", setOf(a.uid), rituals().single().personUids)
        rio.setRitualRhythm(id, RitualRhythmChoice.Weekly(7), t0)
        rituals().single().let { assertEquals(Rhythm.WEEKLY, it.rhythm); assertEquals(7, it.weekday); assertNull("the old rhythm's fields are cleared", it.dayOfMonth) }
        rio.setRitualArchived(id, true, t0); assertTrue(rituals().single().archived)
        rio.deleteRitual(id); assertTrue(rituals().isEmpty())
        assertEquals(0, db.query("SELECT COUNT(*) FROM anchor_people", null).use { it.moveToFirst(); it.getInt(0) })
    }

    // ------------------------------------------------------------------ [Q–T] deletion, hidden, sealed

    @Test fun q_personPurge_ownRitualsGo_sharedLoseThem_zeroReferences() = runBlocking {
        val a = person("Asha"); val b = person("Bina")
        rio.addRitual("Sunday call with Asha", setOf(a.uid), RitualRhythmChoice.Weekly(7), t0)
        val shared = rio.addRitual("Monthly dinner", setOf(a.uid, b.uid), RitualRhythmChoice.Monthly(1), t0)!!
        people.deletePerson(a.id, t0)
        assertEquals(PersonPurge.Result(1, 0), PersonPurge(db, rio).run(t0 + PersonDeletion.PURGE_MS))
        assertEquals(0, db.people().referencesTo(a.id, a.uid))
        assertEquals(listOf(shared), rituals().map { it.id }); assertEquals(setOf(b.uid), rituals().single().personUids)
    }

    @Test fun r_removeRelationshipContext_ownGo_sharedLoseThem() = runBlocking {
        val a = person("Asha"); val b = person("Bina")
        rio.addRitual("Walks", setOf(a.uid), RitualRhythmChoice.NowAndThen, t0)
        val shared = rio.addRitual("Diwali", setOf(a.uid, b.uid), RitualRhythmChoice.Yearly(11, 8), t0)!!
        rio.removeContext(a.uid)
        assertEquals(listOf(shared), rituals().map { it.id }); assertEquals(setOf(b.uid), rituals().single().personUids)
        assertEquals("the person stays", 2, people.people().size)
    }

    @Test fun s_t_hiddenRitualsAreKeptButNotComingUp_sealedAreUnreadable() = runBlocking {
        val a = person("Asha"); val b = person("Bina")
        rio.addRitual("Sunday call", setOf(a.uid), RitualRhythmChoice.Weekly(7), t0)
        rio.addRitual("Friday tea", setOf(b.uid), RitualRhythmChoice.Weekly(5), t0)
        people.setHidden(a.id, true, t0)
        people.deletePerson(b.id, t0)
        val ui = PeopleUi(loaded = true, people = people.people(), today = today, rituals = rituals())
        assertEquals("kept", 2, ui.rituals.size)
        assertTrue("neither hidden-only nor sealed Rituals come up", comingUpList(ui).isEmpty())
    }

    // ------------------------------------------------------------------ [Z–AF, AK, AL] Coming up

    @Test fun ab_ac_ad_comingUp_onlyTheNext7Days_noNowAndThen_noArchived_orderedByDateThenName() {
        val v = setOf("a")
        val all = listOf(r(Rhythm.WEEKLY, weekday = 7, text = "b call"), r(Rhythm.WEEKLY, weekday = 7, text = "A walk"),
            r(Rhythm.WEEKLY, weekday = 4, text = "thursday"), r(Rhythm.NONE, text = "now and then"), r(Rhythm.MONTHLY, text = "some time"),
            r(Rhythm.WEEKLY, weekday = 5, archived = true, text = "archived"), r(Rhythm.YEARLY, month = 10, day = 14, text = "in a week"),
            r(Rhythm.YEARLY, month = 10, day = 13, text = "sixth day"))
        val soon = Rituals.comingUp(all, v, today)
        assertEquals(listOf("thursday", "A walk", "b call", "sixth day"), soon.map { it.first.text })
        assertTrue(soon.all { (_, d) -> !d.isBefore(today) && d.isBefore(today.plusDays(7)) })
    }

    @Test fun ae_af_comingUp_excludesHiddenOnlyAndDeletedPeople_butKeepsSharedWithSomeoneVisible() {
        val all = listOf(r(Rhythm.WEEKLY, weekday = 7, who = setOf("hidden")), r(Rhythm.WEEKLY, weekday = 7, who = setOf("hidden", "visible"), text = "shared"))
        assertEquals(listOf("shared"), Rituals.comingUp(all, setOf("visible"), today).map { it.first.text })
    }

    @Test fun z_aa_ak_al_comingUpIsAbsentWhenEmptyOrOff_andTheSettingDefaultsOn() = runBlocking {
        assertTrue("default on", settings.current().ritualsComingUp)
        val visible = Person(id = 1, name = "Asha", relationship = Relationship.OTHER, uid = "a")
        val on = PeopleUi(loaded = true, people = listOf(visible), today = today, rituals = listOf(r(Rhythm.WEEKLY, weekday = 7, text = "Sunday call")))
        assertEquals(1, comingUpList(on).size)
        assertTrue("empty: absent", comingUpList(on.copy(rituals = listOf(r(Rhythm.NONE)))).isEmpty())
        settings.setRitualsComingUp(false)
        assertTrue("off: absent", comingUpList(on.copy(comingUpOn = settings.current().ritualsComingUp)).isEmpty())
    }

    @Test fun ag_ah_ai_comingUpShowsLiteralTextAndADay_noCountBadgeOrCountdown() {
        val visible = Person(id = 1, name = "Asha", relationship = Relationship.OTHER, uid = "a")
        val ui = PeopleUi(loaded = true, people = listOf(visible), today = today,
            rituals = listOf(r(Rhythm.WEEKLY, weekday = 7, text = "Sunday call with Asha"), r(Rhythm.YEARLY, month = 10, day = 13, text = "Diwali at Nani's")))
        compose.setContent { RiyoTheme { ComingUp(ui) {} } }
        val shown = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
                (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
            walk(root)
        }
        assertEquals(listOf("Coming up", "Sunday call with Asha", "Sunday", "Diwali at Nani's", "Tuesday"), shown)
        assertFalse("no count", shown.any { s -> s.any(Char::isDigit) && s != "Diwali at Nani's" })
        assertFalse("no countdown", shown.any { Regex("(?i)\\bin \\d+ days?\\b|days? left|\\bdue\\b").containsMatchIn(it) })
    }

    @Test fun z_comingUpRendersNothingWhenEmpty() {
        compose.setContent { RiyoTheme { ComingUp(PeopleUi(loaded = true, today = today)) {} } }
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("Coming up")).fetchSemanticsNodes().isEmpty())
    }

    // ------------------------------------------------------------------ [U–Y, AG, AJ] static contract checks

    @Test fun u_v_w_x_y_noRitualCodeInEvidenceTioMirrorHomeNotificationsWidgetOrRelay() {
        val outside = listOf("evidence", "domain/life", "domain/mirror", "domain/engine", "ui/life", "ui/mirror", "service").flatMap { d ->
            main.resolve(d).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        } + listOf("ui/screens/HomeScreen.kt", "ui/screens/HomeLive.kt", "ui/TrioViewModel.kt", "ui/MirrorViewModel.kt").map { main.resolve(it) }.filter { it.exists() }
        assertTrue(outside.size > 20)
        outside.forEach { f ->
            val t = f.readText()
            listOf("domain.rio", "observeRituals", "relationship_anchors", "anchor_people", "comingUpList", "RitualsSection", "AnchorEntity").forEach {
                assertFalse("${f.name} reaches Rituals ($it)", t.contains(it))
            }
        }
    }

    @Test fun aj_noForbiddenWordingInAnyRitualText_andNoTrackingFields() {
        // Only what the user can see: string literals outside comments.
        val sources = listOf("ui/people/RitualsUi.kt", "domain/rio/Rituals.kt").map { f ->
            main.resolve(f).readLines().filterNot { l -> l.trim().let { it.startsWith("*") || it.startsWith("/*") || it.startsWith("//") } }
                .joinToString("\n") { it.substringBefore("// ") }
        }
        val literals = sources.flatMap { Regex("\"([^\"\\\\]|\\\\.)*\"").findAll(it).map { m -> m.value }.toList() }
        val forbidden = Regex("(?i)missed|overdue|don't forget|keep it up|streak|it's been|in \\d+ days|in \\$|days left|completed|completion|adherence|compliance|performance|\\bdone\\b|\\bdue\\b")
        literals.forEach { assertFalse("forbidden wording: $it", forbidden.containsMatchIn(it)) }
        assertFalse("the user never sees 'Anchor'", literals.any { it.contains("Anchor") })
        val fields = AnchorEntity::class.java.declaredFields.map { it.name.lowercase() }
        listOf("done", "kept", "missed", "complete", "count", "streak", "due", "remind", "snooze", "next", "last", "time", "score").forEach { w ->
            assertFalse("a Ritual has no '$w' field", fields.any { it.contains(w) && it != "createdat" && it != "editedat" })
        }
    }
}
