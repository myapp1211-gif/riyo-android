package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.PersonEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.Person
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Gate 2, RIO contract v2.0 cleanup (D-15, D-17, D-19): a Person holds no contact ID and no notification sender; People
 * is never suggested from senders and shows no "heard from" counts; Tio receives no People data. Remembered dates (Lio),
 * Moments, People identity and evidence identity are untouched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioContractGapTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    @get:Rule val tmp = TemporaryFolder()

    private val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun src(path: String) = main.resolve(path)
    private fun kt(dir: String) = src(dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    // ------------------------------------------------------------------ A, B: no contact ID, no sender identifier

    @Test fun aPersonHoldsNoContactIdAndNoSenderIdentifier() {
        val forbidden = setOf("contactKey", "senderLabel")
        assertTrue(PersonEntity::class.java.declaredFields.map { it.name }.none { it in forbidden })
        assertTrue(Person::class.java.declaredFields.map { it.name }.none { it in forbidden })
        val schema = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase/23.json").readText()
        forbidden.forEach { assertFalse("schema 23 has no $it", schema.contains("\"$it\"")) }
        // Nothing reads a contact lookup key any more (no hidden replacement identifier).
        kt("").forEach { f ->
            if (f.name != "RiyoDatabase.kt") forbidden.forEach { assertFalse("${f.name} mentions $it", f.readText().contains(it)) }
            // Signed A19 (23 Oct): the user-chosen Contacts-only list stores each person's lookup key, sealed in settings. The rule here
            // is about the People directory (#40), so only the A19 resolver is exempt.
            if (f.name != "AllowedContacts.kt") assertFalse("${f.name} reads a contact lookup key", f.readText().contains("LOOKUP_KEY"))
        }
    }

    @Test fun migration22to23_dropsTheIdentifiers_andKeepsPeopleDatesAndMoments() {
        val name = "gate2"
        helper.createDatabase(name, 22).use { db ->
            db.execSQL("INSERT INTO people (id, name, relationship, label, important, note, contactKey, senderLabel, source, confidence, privacy, createdAt, updatedAt, uid) VALUES " +
                "(7, 'Amma', 'FAMILY', 'Mom', 1, 'likes jasmine', 'lookup-0r7-ABCD', 'Amma Sender', 'CONTACTS', 'MEDIUM', 'DISCREET', 1, 2, '11111111-1111-4111-8111-111111111111'), " +
                "(9, 'Ravi', 'OTHER', NULL, 0, NULL, NULL, 'Ravi WhatsApp', 'SEEN', 'MEDIUM', 'NORMAL', 3, 4, '22222222-2222-4222-8222-222222222222')")
            // Someone deleted earlier had id 12: the counter must not go back.
            db.execSQL("UPDATE sqlite_sequence SET seq = 12 WHERE name = 'people'")
            db.execSQL("INSERT INTO life_moments (id, personId, kind, title, month, day, year, recurring, source, confidence, confirmedAt, remind, createdAt, updatedAt, uid) " +
                "VALUES (4, 7, 'BIRTHDAY', NULL, 5, 12, NULL, 1, 'CONTACTS', 'MEDIUM', 1, 1, 1, 1, '33333333-3333-4333-8333-333333333333')")
            db.execSQL("INSERT INTO lio_memories (id, start, `end`, placeKey, placeLabel, experienceType, category, valueTags, evidenceSummary, confirmationSource, createdAt, updatedAt, title, uid) " +
                "VALUES (3, 1000, 2000, NULL, NULL, 'SOCIAL', NULL, '', '', 'MANUAL', 1, 1, 'Dinner with Amma', '44444444-4444-4444-8444-444444444444')")
        }
        helper.runMigrationsAndValidate(name, 23, true, RiyoDatabase.MIGRATION_22_23).use { db ->
            val cols = db.query("PRAGMA table_info(people)").use { c -> generateSequence { if (c.moveToNext()) c.getString(1) else null }.toList() }
            assertFalse(cols.contains("contactKey")); assertFalse(cols.contains("senderLabel"))
            // J: identity and every other legacy value (F4, deferred) are intact.
            db.query("SELECT id, name, relationship, label, important, note, source, confidence, privacy, createdAt, updatedAt, uid FROM people ORDER BY id").use { c ->
                val rows = generateSequence { if (c.moveToNext()) (0 until 12).map { c.getString(it) } else null }.toList()
                assertEquals(listOf("7", "Amma", "FAMILY", "Mom", "1", "likes jasmine", "CONTACTS", "MEDIUM", "DISCREET", "1", "2", "11111111-1111-4111-8111-111111111111"), rows[0])
                assertEquals(listOf("9", "Ravi", "OTHER", null, "0", null, "SEEN", "MEDIUM", "NORMAL", "3", "4", "22222222-2222-4222-8222-222222222222"), rows[1])
            }
            // F, G: remembered dates and Moments (with their user-typed title) are untouched.
            db.query("SELECT id, personId, kind, month, day, uid FROM life_moments").use { c -> c.moveToFirst()
                assertEquals(listOf("4", "7", "BIRTHDAY", "5", "12", "33333333-3333-4333-8333-333333333333"), (0 until 6).map { c.getString(it) }) }
            db.query("SELECT id, title, uid FROM lio_memories").use { c -> c.moveToFirst()
                assertEquals(listOf("3", "Dinner with Amma", "44444444-4444-4444-8444-444444444444"), (0 until 3).map { c.getString(it) }) }
            // The removed values exist nowhere in the database.
            val all = db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
                .joinToString("\n") { t -> db.query("SELECT * FROM `$t`").use { c -> generateSequence { if (c.moveToNext()) (0 until c.columnCount).joinToString("|") { runCatching { c.getString(it) }.getOrNull() ?: "" } else null }.joinToString("\n") } }
            listOf("lookup-0r7-ABCD", "Amma Sender", "Ravi WhatsApp").forEach { assertFalse("'$it' remains", all.contains(it)) }
            // A new person never reuses a deleted id, gets a uid, and the uid stays immutable.
            db.execSQL("INSERT INTO people (name, relationship, label, important, note, source, confidence, privacy, createdAt, updatedAt) VALUES ('Bina', 'OTHER', NULL, 0, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1)")
            db.query("SELECT id, uid FROM people WHERE name = 'Bina'").use { c -> c.moveToFirst(); assertEquals(13L, c.getLong(0)); assertEquals(36, c.getString(1).length) }
            db.execSQL("UPDATE people SET uid = 'changed' WHERE id = 7")
            db.query("SELECT uid FROM people WHERE id = 7").use { c -> c.moveToFirst(); assertEquals("11111111-1111-4111-8111-111111111111", c.getString(0)) }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'index_people_uid'").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }

    // ------------------------------------------------------------------ C, D: no sender suggestions, no sender frequency

    @Test fun peopleNeverReadsSenderActivity() {
        val people = kt("domain/people") + listOf(src("data/repository/PeopleRepository.kt"), src("ui/PeopleViewModel.kt"), src("ui/people/PeopleScreen.kt"),
            src("data/repository/ContactDates.kt"))
        people.forEach { f ->
            val t = f.readText()
            listOf("SourceDay", "observeSourceDays", "source_days", "ledger", "heardFrom", "PersonCandidate", "fun seen(").forEach {
                assertFalse("${f.name} uses $it", t.contains(it))
            }
            assertFalse("${f.name}: no 'You hear from' suggestion", Regex("\"You hear(d)? from").containsMatchIn(t))
        }
    }

    @Test fun declinedSenderSuggestionKeysAreCleared_othersKept() = runBlocking {
        val s = SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") })
        s.declineNoticed(LifeMoments.SENDER_DECLINE_PREFIX + "a1b2c3"); s.declineNoticed("moment:d4e5f6"); s.declineNoticed("lio_offer")
        s.clearNoticed(LifeMoments.SENDER_DECLINE_PREFIX)
        assertEquals(setOf("moment:d4e5f6", "lio_offer"), s.current().noticedDeclined)
        // The app runs exactly this at start (RiyoApplication).
        assertTrue(src("RiyoApplication.kt").readText().contains("clearNoticed(p)"))
    }

    // ------------------------------------------------------------------ E: Tio receives no People data

    @Test fun tioAndTheMirrorReadNoPeopleData() {
        val tio = kt("domain/life") + kt("domain/mirror") + kt("ui/life") + kt("ui/mirror") + listOf(src("ui/TrioViewModel.kt"), src("ui/MirrorViewModel.kt"))
        assertTrue(tio.size > 5)
        tio.forEach { f ->
            val t = f.readText()
            listOf("domain.people", "c.people", "PeopleRepository", "with people you kept", "dates in People").forEach {
                assertFalse("${f.name} uses $it", t.contains(it))
            }
        }
    }
}
