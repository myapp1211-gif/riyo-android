package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.LioMemoryEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.EvidenceRepository
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.domain.life.LifeZoom
import com.riyo.app.domain.life.TrioView
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.LabelKind
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.lio.MomentTime
import com.riyo.app.domain.lio.TimeSource
import com.riyo.app.evidence.EvidenceType
import com.riyo.app.service.EraseEverything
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
import java.time.Instant
import java.time.ZoneId

/** Phase 2B-lite (docs/PHASE2B_LITE_PLAN.md, owner decisions B1–B7 and A–E). Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HumanContextTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val ist = ZoneId.of("Asia/Kolkata")
    private val DAY = 86_400_000L
    private val now = System.currentTimeMillis()
    private val settings by lazy { SettingsRepository(context, PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        .also { EvidenceTriggers.install(it.openHelper.writableDatabase) }
    private val lio by lazy { LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() }) }
    @After fun close() = db.close()

    private suspend fun memory(id: Long) = lio.observeMemories().first().single { it.id == id }
    private fun count(table: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }
    private suspend fun confirmed(createdAt: Long = now): Long = db.lio().insertMemory(LioMemoryEntity(start = createdAt - 3_600_000L, end = createdAt - 1_800_000L,
        placeKey = "k", placeLabel = "Lantern Coffee House", experienceType = "COFFEE_BREAK", category = null, valueTags = "", rating = null, repeatIntent = null,
        notes = null, evidenceSummary = "a payment notification", confirmationSource = ConfirmationSource.PROMPT_YES.name, phoneActiveMin = null, unlocks = null,
        createdAt = createdAt, updatedAt = createdAt))

    // ------------------------------------------------------------------ migration

    @Test fun migration18to19_keepsEveryMoment_andAddsOnlyEmptyOptionalFields() {
        val name = "hc-migration.db"
        helper.createDatabase(name, 18).use {
            it.execSQL("INSERT INTO lio_memories (id, start, `end`, placeKey, placeLabel, experienceType, category, valueTags, rating, repeatIntent, notes, evidenceSummary, confirmationSource, phoneActiveMin, unlocks, createdAt, updatedAt, meaning) " +
                "VALUES (1, 1000, 1000, NULL, NULL, 'OTHER', NULL, '', NULL, NULL, 'synthetic words', '', 'MANUAL', NULL, NULL, 1000, 1000, 'JOY')")
        }
        helper.runMigrationsAndValidate(name, 19, true, RiyoDatabase.MIGRATION_18_19).use { d ->
            d.query("SELECT start, notes, meaning, title, occurredOffsetMinutes, timeSource FROM lio_memories WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1000L, c.getLong(0)); assertEquals("synthetic words", c.getString(1)); assertEquals("JOY", c.getString(2))
                assertTrue("new fields start empty", c.isNull(3) && c.isNull(4) && c.isNull(5))
            }
            listOf("user_labels", "moment_labels").forEach { t -> d.query("SELECT COUNT(*) FROM $t").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) } }
        }
    }

    // ------------------------------------------------------------------ one tap, title, provenance (B2, B4, B6)

    @Test fun oneTapIsEnough_recordedNowWithItsOffset_noTitleGenerated() = runBlocking {
        val id = lio.log(MomentMeaning.JOY, now = now, zone = ist)
        val m = memory(id)
        assertNull("a title is never generated", m.title)
        assertEquals("Joy", m.heading)
        assertEquals(TimeSource.RECORDED_NOW, m.timeSource)
        assertEquals(330, m.occurredOffsetMinutes)
        assertEquals(now, m.start); assertEquals(now, m.createdAt)
        assertEquals("you recorded", m.provenance)
    }

    @Test fun titleIsOptional_trimmed_bounded_andClearedByBlank() = runBlocking {
        val id = lio.log(MomentMeaning.JOY, now = now)
        lio.setTitle(id, "  Sunday walk  ")
        assertEquals("Sunday walk", memory(id).title); assertEquals("Sunday walk", memory(id).heading)
        lio.setTitle(id, "x".repeat(200)); assertEquals(MomentTime.MAX_TITLE, memory(id).title!!.length)
        lio.setTitle(id, "   "); assertNull(memory(id).title); assertEquals("Joy", memory(id).heading)
    }

    @Test fun provenanceFollowsCreationSource_andATimeEditNeverChangesIt() = runBlocking {
        val c = confirmed()
        assertEquals("you confirmed", memory(c).provenance)
        assertTrue(lio.setOccurredAt(c, now - 2 * DAY, now = now, zone = ist))
        assertEquals("still you confirmed (owner B)", "you confirmed", memory(c).provenance)
        assertEquals(TimeSource.USER_ENTERED, memory(c).timeSource)
        assertEquals(ConfirmationSource.PROMPT_YES, memory(c).confirmationSource)
        lio.setTitle(c, "Coffee with my sister"); lio.setLabel(c, LabelKind.ACTIVITY, "Catching up", now)
        assertEquals("confirmed moments may take a title and labels", "Coffee with my sister", memory(c).title)
    }

    // ------------------------------------------------------------------ occurred time (B3, owner A)

    @Test fun occurredTime_withinSevenDaysOfRecording_neverFuture_andTheWindowNeverMoves() = runBlocking {
        val created = now - 3 * DAY
        val id = lio.log(MomentMeaning.HEALTH, now = created, zone = ist)
        assertFalse("future", lio.setOccurredAt(id, now + 60_000L, now = now))
        assertFalse("after it was recorded", lio.setOccurredAt(id, created + 60_000L, now = now))
        assertFalse("more than 7 days before recording", lio.setOccurredAt(id, created - 7 * DAY - 1, now = now))
        assertTrue(lio.setOccurredAt(id, created - 7 * DAY, now = now, zone = ist))
        assertFalse("re-timing never extends the window", lio.setOccurredAt(id, created - 7 * DAY - 60_000L, now = now))
        val m = memory(id)
        assertEquals(created - 7 * DAY, m.start)
        assertEquals("the recording time is never changed", created, m.createdAt)
        assertEquals(TimeSource.USER_ENTERED, m.timeSource)
        assertEquals(ist.rules.getOffset(Instant.ofEpochMilli(m.start)).totalSeconds / 60, m.occurredOffsetMinutes)
    }

    // ------------------------------------------------------------------ labels (B5, owner E)

    @Test fun labels_oneOfEachKind_reusedByExactText_keptAsChips_deletedOnlyByYou() = runBlocking {
        val a = lio.log(MomentMeaning.JOY, now = now); val b = lio.log(MomentMeaning.WORK, now = now)
        val home = lio.setLabel(a, LabelKind.PLACE, "  Home  ", now)!!
        assertEquals("same text, any case: the same label", home, lio.setLabel(b, LabelKind.PLACE, "home", now))
        val park = lio.setLabel(a, LabelKind.PLACE, "Park", now)!!
        assertEquals("one Place label per moment: the new one replaces it", listOf(park), memory(a).labels.filter { it.kind == LabelKind.PLACE }.map { it.id })
        lio.setLabel(a, LabelKind.ACTIVITY, "Reading", now)
        assertEquals(2, memory(a).labels.size)
        lio.clearLabel(a, LabelKind.PLACE)
        assertTrue("taken off the moment, still a chip", lio.observeLabels().first().any { it.id == park })
        assertNull(lio.setLabel(a, LabelKind.PLACE, "   ", now))
        lio.deleteLabel(home)
        assertTrue(memory(b).labels.isEmpty()); assertTrue(lio.observeLabels().first().none { it.id == home })
    }

    @Test fun forgettingOneMoment_dropsItsLinks_keepsTheChips_andUndoRestoresThem() = runBlocking {
        val a = lio.log(MomentMeaning.JOY, now = now)
        val l = lio.setLabel(a, LabelKind.ACTIVITY, "Painting", now)!!
        val gone = lio.forget(a)!!
        assertEquals(0, count("moment_labels")); assertTrue(lio.observeLabels().first().any { it.id == l })
        lio.restore(gone)
        assertEquals(listOf("Painting"), memory(a).labels.map { it.text })
    }

    // ------------------------------------------------------------------ forget all, 2A propagation (owner C), Erase

    @Test fun forgetAll_removesMomentsLabelsLinks_andTheirEvidence() = runBlocking {
        val layer = EvidenceRepository(db, retentionDays = { 7 }, dioPermitted = { true }, fioPermitted = { true }, zone = { ist })
        val a = lio.log(MomentMeaning.JOY, now = now - 3_600_000L)
        lio.setLabel(a, LabelKind.PLACE, "Home", now); lio.setTitle(a, "Synthetic title")
        layer.processDue(now)
        val ev = layer.readActive(EvidenceType.LIFE_MOMENT, 0, Long.MAX_VALUE).single()
        val link = layer.linkDerivedFrom("statement:test", listOf(ev.id), now)!!
        lio.forgetAll()
        layer.processDue(now)
        listOf("lio_memories", "user_labels", "moment_labels").forEach { assertEquals(it, 0, count(it)) }
        assertNull("no evidence left behind", db.evidence().latest(ev.id))
        assertEquals("UNAVAILABLE", db.evidence().link(link)!!.state)
    }

    @Test fun eraseEverything_leavesNoMomentOrLabel() = runBlocking {
        val a = lio.log(MomentMeaning.JOY, now = now); lio.setLabel(a, LabelKind.ACTIVITY, "Reading", now)
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "erase.preferences_pb") }
        assertTrue(EraseEverything(context, db, SettingsRepository(context, store), relay = null, deleteDatabaseFiles = { emptyList() }).run().ok)
        listOf("lio_memories", "user_labels", "moment_labels").forEach { assertEquals(it, 0, count(it)) }
    }

    // ------------------------------------------------------------------ never analysed (B1, B7)

    @Test fun yourWords_neverReachEvidence_aTextEditChangesNoEvidence_aTimeEditMovesIt() = runBlocking {
        val layer = EvidenceRepository(db, retentionDays = { 7 }, dioPermitted = { true }, fioPermitted = { true }, zone = { ist })
        val created = now - 3_600_000L
        val a = lio.log(MomentMeaning.JOY, "Synthetic description", now = created)
        layer.processDue(now)
        val id = layer.readActive(EvidenceType.LIFE_MOMENT, 0, Long.MAX_VALUE).single().id
        lio.setTitle(a, "Synthetic title"); lio.setLabel(a, LabelKind.PLACE, "Synthetic place", now)
        layer.processDue(now)
        assertEquals("text is not evidence: no new version", 1, db.evidence().latest(id)!!.version)
        assertTrue(lio.setOccurredAt(a, created - 2 * DAY, now = now))
        layer.processDue(now)
        val moved = layer.readActive(EvidenceType.LIFE_MOMENT, 0, Long.MAX_VALUE).single()
        assertEquals("the evidence follows the occurred time", created - 2 * DAY, moved.start)
        assertTrue("the old time's record is gone", db.evidence().latest(id)?.lifecycle != "ACTIVE")
        val all = db.openHelper.readableDatabase.query("SELECT * FROM evidence_items").use { c ->
            buildString { while (c.moveToNext()) for (i in 0 until c.columnCount) append(runCatching { c.getString(i) }.getOrNull()).append('|') }
        }
        listOf("Synthetic").forEach { assertFalse(all.contains(it)) }
    }

    @Test fun trio_neverShowsYourWords() = runBlocking {
        val a = lio.log(MomentMeaning.JOY, "Synthetic description", now = now)
        lio.setTitle(a, "Synthetic title")
        val lights = TrioView.lights(LifeZoom.WEEK, Instant.ofEpochMilli(now).atZone(ist).toLocalDate(), ist, memories = listOf(memory(a)))
        assertEquals(listOf("Joy"), lights.map { it.label })
    }

    /** B1/B7: only Lio's own code, its storage and its screens may touch your words and labels. */
    @Test fun staticScan_onlyLioCodeTouchesYourWordsAndLabels() {
        val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val allowed = setOf("domain/lio/Lio.kt", "data/repository/LioRepository.kt", "data/local/Entities.kt", "data/local/Daos.kt",
            "data/local/RiyoDatabase.kt", "ui/LioViewModel.kt", "ui/lio/LioScreen.kt", "ui/lio/MomentCapture.kt")
        val markers = listOf(Regex("""\bUserLabel\b"""), Regex("""user_labels|moment_labels"""), Regex("""\bsetTitle\(|\bsetWords\(|\bsetLabel\(|\bsetDescription\("""))
        // Cloud-readiness G1: the data inventory names every table (as text, to classify it) and reads none. It may name the
        // label tables; every other marker (the label type, the setters) still applies to it.
        // M1: IdentityTriggers names the table to keep its global-ID column; it never reads a label.
        val namesTablesOnly = setOf("data/local/DataInventory.kt", "data/local/IdentityTriggers.kt")
        // Core Amendment D (app lock): the phone's own prompt is given Riyo's fixed title (BiometricPrompt.Builder.setTitle); no user words.
        // Only that one call is waived (L-3, security review of 25 Nov 2026): it must appear exactly once, and every marker,
        // setTitle( included, still applies to the rest of the file.
        val systemPromptTitle = mapOf("service/SystemPhoneCredential.kt" to "BiometricPrompt.Builder(activity).setTitle(title)")
        val offenders = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.mapNotNull { f ->
            val rel = f.relativeTo(root).invariantSeparatorsPath
            val applicable = if (rel in namesTablesOnly) markers.filter { it.pattern != "user_labels|moment_labels" } else markers
            val text = f.readText().let { t ->
                systemPromptTitle[rel]?.let { call ->
                    assertEquals("$rel: the one waived prompt-title call", 1, t.split(call).size - 1)
                    t.replace(call, "")
                } ?: t
            }
            if (rel in allowed) null else applicable.firstOrNull { it.containsMatchIn(text) }?.let { "$rel (${it.pattern})" }
        }.toList()
        systemPromptTitle.keys.forEach { assertTrue("the waived file exists: $it", root.resolve(it).isFile) }
        assertEquals(emptyList<String>(), offenders)
        val engine = root.resolve("domain/lio/LioEngine.kt").readText()
        assertFalse("Lio's engine never reads your words", Regex("""\.notes\b|\.title\b|\.labels\b""").containsMatchIn(engine))
        root.resolve("evidence").listFiles()!!.forEach { f -> assertFalse(f.name, Regex("""\.notes\b|\.title\b|labels""").containsMatchIn(f.readText())) }
    }
}
