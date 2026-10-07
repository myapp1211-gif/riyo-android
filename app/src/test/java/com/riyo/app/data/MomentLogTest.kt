package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.domain.life.Domain
import com.riyo.app.domain.life.LifeArea
import com.riyo.app.domain.life.LifeZoom
import com.riyo.app.domain.life.LightKind
import com.riyo.app.domain.life.Provenance
import com.riyo.app.domain.life.TrioAreas
import com.riyo.app.domain.life.TrioScenes
import com.riyo.app.domain.life.TrioView
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.Evidence
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.RepeatIntent
import com.riyo.app.ui.lio.MomentGroups
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.time.LocalDate
import java.time.ZoneId

/**
 * "Log a moment" on the real Lio store: one tap is enough, words and "again" are optional, it is
 * USER_CONFIRMED, survives a restart, needs no Lio questions, and becomes one small light on Trio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MomentLogTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private fun lio(db: RiyoDatabase) = LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() })
    private fun memoryDb() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()

    @Test fun oneTapIsAMomentAndItIsUserConfirmed() = runBlocking {
        val db = memoryDb()
        val lio = lio(db)
        assertFalse("Lio's questions are off: logging still works", lio.prefs().enabled)
        lio.log(MomentMeaning.CONNECTION)
        val m = lio.observeMemories().first().single()
        assertEquals(MomentMeaning.CONNECTION, m.meaning)
        assertNull("no words needed", m.notes); assertNull(m.repeatIntent)
        assertTrue(m.createdFromManualLog)
        assertEquals(ConfirmationSource.MANUAL, m.confirmationSource)
        assertEquals(Evidence.USER_CONFIRMED, m.evidence)
        assertNull("no place, nothing inferred", m.placeLabel)
        assertEquals("Connection", m.name)
        db.close()
    }

    @Test fun wordsAndAgainAreKeptWhenGiven() = runBlocking {
        val db = memoryDb()
        val lio = lio(db)
        lio.log(MomentMeaning.CONNECTION, "  Coffee with Dad after a long week.  ", RepeatIntent.DEFINITELY)
        lio.log(MomentMeaning.PEACE, "   ")
        lio.log(MomentMeaning.LEARNING, "x".repeat(1000))
        val all = lio.memories().associateBy { it.meaning }
        assertEquals("Coffee with Dad after a long week.", all.getValue(MomentMeaning.CONNECTION).notes)
        assertEquals(RepeatIntent.DEFINITELY, all.getValue(MomentMeaning.CONNECTION).repeatIntent)
        assertNull("blank words are no words", all.getValue(MomentMeaning.PEACE).notes)
        assertEquals("a moment, not a journal entry", LioRepository.MAX_WORDS, all.getValue(MomentMeaning.LEARNING).notes!!.length)
        // Changing what it meant, and forgetting it, work like any memory.
        val id = all.getValue(MomentMeaning.PEACE).id
        lio.setMeaning(id, MomentMeaning.PAUSE)
        assertEquals(MomentMeaning.PAUSE, lio.memories().first { it.id == id }.meaning)
        assertEquals(MomentMeaning.PAUSE, lio.forget(id)?.meaning)
        assertEquals(2, lio.memories().size)
        db.close()
    }

    @Test fun aMomentSurvivesARestart() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "moment-restart.db"
        ctx.deleteDatabase(name)
        val first = Room.databaseBuilder(ctx, RiyoDatabase::class.java, name).allowMainThreadQueries().build()
        lio(first).log(MomentMeaning.FAMILY, "Sunday lunch")
        first.close()
        val again = Room.databaseBuilder(ctx, RiyoDatabase::class.java, name).allowMainThreadQueries().build()
        val m = lio(again).memories().single()
        assertEquals(MomentMeaning.FAMILY, m.meaning); assertEquals("Sunday lunch", m.notes); assertTrue(m.createdFromManualLog)
        again.close(); ctx.deleteDatabase(name); Unit
    }

    @Test fun aMomentBecomesOneSmallLightOnItsBranch() = runBlocking {
        val db = memoryDb()
        val lio = lio(db)
        lio.log(MomentMeaning.CONNECTION, "Coffee with Dad")
        val mems = lio.memories()
        val lights = TrioView.lights(LifeZoom.WEEK, today, zone, mems)
        val l = lights.single()
        assertEquals(LightKind.CONNECTION, l.kind); assertEquals(Domain.RELATIONSHIPS, l.kind.domain)
        assertEquals(Provenance.CONFIRMED, l.provenance)
        assertEquals("2B-lite B1: Tio shows the meaning, never your words", "Connection", l.label)
        // On the tree: one crystal, never a sudden change.
        val scene = TrioScenes.of(LifeZoom.WEEK, today, zone, null, emptyList(), emptyList(), lights)
        assertEquals(1, scene.crystals.count { it.provenance == Provenance.CONFIRMED })
        // Even on a day-one sprout (no branches yet) the light is placed above the ground, by the sprout.
        val art = com.riyo.app.ui.life.buildTree(scene, 1080f, 2000f, 1L)
        assertTrue(art.limbs.isEmpty())
        val gem = art.crystals.single()
        assertTrue("${gem.center} ground=${art.ground} base=${art.base}", gem.center.y < art.ground && kotlin.math.abs(gem.center.x - art.base.x) < 200f)
        assertEquals(com.riyo.app.ui.life.TrioHit.Moment(gem.crystal), com.riyo.app.ui.life.hitTree(art, gem.center.x, gem.center.y))
        // In the reading: the Moments area knows about it, in words, never a score; Connection does not count it.
        val readings = TrioAreas.read(emptyList(), today, 7, lights, 0, usageAllowed = false, stepsAllowed = false)
        val moments = readings.first { it.area == LifeArea.MOMENTS }
        val connection = readings.first { it.area == LifeArea.CONNECTION }
        assertTrue(moments.line, moments.line.startsWith("1 moment you kept"))
        assertFalse("RIO contract v2.0 #43 / ruling C5: no count of moments with people in Tio", connection.line.contains("moment with people"))
        readings.forEach { assertFalse(it.line, Regex("(?i)score|%|points").containsMatchIn(it.line)) }
        // Every meaning has a branch.
        MomentMeaning.entries.forEach { TrioView.kindOf(it) }
        db.close()
    }

    @Test fun aMomentHasNoSocialOrEngagementFields() {
        val names = LioMemory::class.java.declaredFields.map { it.name.lowercase() } + com.riyo.app.data.local.LioMemoryEntity::class.java.declaredFields.map { it.name.lowercase() }
        listOf("like", "comment", "share", "follow", "public", "audience", "visibility", "reaction", "view", "photo", "image", "hashtag", "score")
            .forEach { bad -> assertTrue("no '$bad' field on a moment", names.none { it.contains(bad) }) }
    }

    @Test fun groupedByWhenAndOnlyClearRecurrenceIsMentioned() {
        val now = System.currentTimeMillis()
        fun m(id: Long, daysAgo: Long, meaning: MomentMeaning) = LioMemory(id = id, start = now - daysAgo * 86_400_000L, end = now - daysAgo * 86_400_000L, placeKey = null,
            placeLabel = null, experienceType = com.riyo.app.domain.lio.ExperienceType.OTHER, category = null, evidenceSummary = "",
            confirmationSource = ConfirmationSource.MANUAL, meaning = meaning)
        val list = listOf(m(1, 0, MomentMeaning.CONNECTION), m(2, 3, MomentMeaning.CONNECTION), m(3, 20, MomentMeaning.PEACE), m(4, 400, MomentMeaning.JOY))
        val groups = MomentGroups.of(list, today, zone).map { it.first }
        assertEquals(listOf("Today", "This week", "This month"), groups.take(3))
        assertEquals("Connection comes up most in what you remember.", MomentGroups.recurring(list))
        assertNull("a tie is not a pattern", MomentGroups.recurring(listOf(m(1, 0, MomentMeaning.JOY), m(2, 1, MomentMeaning.PEACE), m(3, 2, MomentMeaning.JOY), m(4, 3, MomentMeaning.PEACE))))
        assertNull("too few to say", MomentGroups.recurring(list.take(2)))
    }

    @Test fun v15ToV16AddsMeaningAndKeepsEveryMemory() {
        val name = "v16-migration.db"
        helper.createDatabase(name, 15).use { d ->
            d.execSQL("""INSERT INTO lio_memories (start, `end`, placeKey, placeLabel, experienceType, category, valueTags, rating, repeatIntent, notes,
                evidenceSummary, confirmationSource, phoneActiveMin, unlocks, createdAt, updatedAt)
                VALUES (1, 2, 'k', 'Lantern Coffee House', 'COFFEE', 'CAFE', 'PEOPLE', 'LOVED', 'MAYBE', NULL, 'a payment notification', 'PROMPT_YES', 3, 1, 5, 5)""")
        }
        helper.runMigrationsAndValidate(name, 16, true, RiyoDatabase.MIGRATION_15_16).use { d ->
            assertEquals(1, d.count("lio_memories"))
            d.query("SELECT placeLabel, experienceType, rating, meaning FROM lio_memories").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Lantern Coffee House", c.getString(0)); assertEquals("COFFEE", c.getString(1)); assertEquals("LOVED", c.getString(2))
                assertTrue("an answered question has no logged meaning", c.isNull(3))
            }
        }
    }
}
