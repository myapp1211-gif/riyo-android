package com.riyo.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.IdentityTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.evidence.EvidenceSchema
import com.riyo.app.evidence.EvidenceType
import com.riyo.app.evidence.LinkType
import com.riyo.app.evidence.PurposeConsent
import com.riyo.app.evidence.PurposeConsent.Purpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * M1 cloud-ready semantics (docs/M1_CLOUD_READY_SEMANTICS.md): random global IDs added without touching any existing ID,
 * evidence ID, link ID or fingerprint; the purpose-consent foundation grants nothing and never cross-implies.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M1CloudReadyTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val uuidV4 = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test fun migration21to22_keepsEveryRowAndId_andGivesEachAUniqueRandomUuid() {
        val name = "m1"
        helper.createDatabase(name, 21).use { db ->
            db.execSQL("INSERT INTO people (id, name, relationship, label, important, note, contactKey, senderLabel, source, confidence, privacy, createdAt, updatedAt) " +
                "VALUES (7, 'Amma', 'FAMILY', NULL, 0, NULL, NULL, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1), (8, 'Ravi', 'OTHER', NULL, 0, NULL, NULL, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1)")
            db.execSQL("INSERT INTO lio_memories (id, start, `end`, placeKey, placeLabel, experienceType, category, valueTags, rating, repeatIntent, notes, evidenceSummary, " +
                "confirmationSource, phoneActiveMin, unlocks, createdAt, updatedAt) VALUES (3, 1000, 2000, NULL, NULL, 'OTHER', NULL, '', NULL, NULL, NULL, '', 'MANUAL', NULL, NULL, 1, 1)")
            db.execSQL("INSERT INTO consent_registry (scope, granted, grantable, updatedAt, revokedAt) VALUES ('COLLECT:DIO', 1, 1, 5, NULL), ('COLLECT:LOCATION', 0, 0, 5, NULL)")
        }
        helper.runMigrationsAndValidate(name, 22, true, RiyoDatabase.MIGRATION_21_22).use { db ->
            val people = db.query("SELECT id, name, uid FROM people ORDER BY id").use { c -> generateSequence { if (c.moveToNext()) Triple(c.getLong(0), c.getString(1), c.getString(2)) else null }.toList() }
            assertEquals(listOf(7L to "Amma", 8L to "Ravi"), people.map { it.first to it.second })
            people.forEach { assertTrue("UUID v4: ${it.third}", uuidV4.matches(it.third)) }
            assertNotEquals("unique", people[0].third, people[1].third)
            val moment = db.query("SELECT id, uid FROM lio_memories").use { c -> c.moveToFirst(); c.getLong(0) to c.getString(1) }
            assertEquals("the Moment keeps its ID (the evidence subject lio_memory:3 is unchanged)", 3L, moment.first)
            assertTrue(uuidV4.matches(moment.second))
            // A new row gets an ID from the database; an update can never change or blank it.
            db.execSQL("INSERT INTO people (name, relationship, label, important, note, contactKey, senderLabel, source, confidence, privacy, createdAt, updatedAt) " +
                "VALUES ('Bina', 'OTHER', NULL, 0, NULL, NULL, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1)")
            val bina = db.query("SELECT uid FROM people WHERE name = 'Bina'").use { c -> c.moveToFirst(); c.getString(0) }
            assertTrue(uuidV4.matches(bina))
            db.execSQL("UPDATE people SET uid = '', name = 'Amma K' WHERE id = 7")
            db.execSQL("UPDATE people SET uid = 'something-else' WHERE id = 8")
            val after = db.query("SELECT uid FROM people WHERE id IN (7, 8) ORDER BY id").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
            assertEquals("IDs never change once given", listOf(people[0].third, people[1].third), after)
            db.query("SELECT COUNT(*) FROM purpose_consents").use { c -> c.moveToFirst(); assertEquals("consent foundation starts empty", 0, c.getInt(0)) }
            db.query("SELECT scope, granted, grantable FROM consent_registry ORDER BY scope").use { c ->
                val rows = generateSequence { if (c.moveToNext()) Triple(c.getString(0), c.getInt(1), c.getInt(2)) else null }.toList()
                assertEquals("existing consent scopes unchanged, none migrated into a purpose", listOf(Triple("COLLECT:DIO", 1, 1), Triple("COLLECT:LOCATION", 0, 0)), rows)
            }
            // Every listed table has its ID column and unique index.
            IdentityTriggers.TABLES.forEach { t ->
                db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'index_${t}_uid'").use { c -> c.moveToFirst(); assertEquals(t, 1, c.getInt(0)) }
            }
        }
    }

    @Test fun evidenceAndLinkIdAlgorithms_areUnchanged_andNeverSeeTheNewId() {
        com.riyo.app.data.local.IdHash.install(ByteArray(32) { 3 })
        // Same inputs as before M1 → same IDs (the algorithm takes no uid).
        val a = EvidenceSchema.id(EvidenceType.LIFE_MOMENT, "lio_memory:3", 1000, 2000)
        assertEquals(a, EvidenceSchema.id(EvidenceType.LIFE_MOMENT, "lio_memory:3", 1000, 2000))
        assertTrue(a.startsWith("ev:"))
        assertTrue(EvidenceSchema.linkId(LinkType.DERIVED_FROM, "x", listOf(a)).startsWith("ln:"))
        // Golden values from the unchanged G-01/G-03/G-04 algorithms (salt of 3s): any change to them fails here.
        assertEquals("ev:283efbda04ea44c8e9a1fdafcc863aa6", a)
        assertEquals("ln:bb050fbe42ed22aa3d0f36da70169d4f", EvidenceSchema.linkId(LinkType.DERIVED_FROM, "ev:from", listOf("ev:b", a)))
        val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        root.resolve("evidence").listFiles()!!.filter { it.name != "PurposeConsent.kt" }.forEach { f ->
            assertFalse("${f.name} must not read the global ID", Regex("""\buid\b""").containsMatchIn(f.readText()))
        }
        assertFalse("provenance gains no DERIVED value", com.riyo.app.evidence.Provenance.entries.any { it.name == "DERIVED" })
    }

    @Test fun purposeConsent_grantsNothingToday_andOnePurposeNeverImpliesAnother() {
        val sync = PurposeConsent.Record(Purpose.SYNC, "T3_PERSONAL_CONTENT", "lio_memories", grantedAt = 1, noticeVersion = 1, revokedAt = null)
        assertTrue("no purpose is active without a contract", PurposeConsent.ACTIVE.isEmpty())
        Purpose.entries.forEach { p -> assertFalse("$p", PurposeConsent.allows(listOf(sync), p, "T3_PERSONAL_CONTENT", "lio_memories")) }
        assertEquals(listOf("SYNC", "BACKUP", "ANALYTICS", "AI_PROCESSING", "SUPPORT_DIAGNOSTICS"), Purpose.entries.map { it.name })
        // Non-implication holds by construction: only an exact record for the same purpose, tier and scope could ever count.
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }.resolve("com/riyo/app/evidence/PurposeConsent.kt").readText()
        assertTrue(src.contains("it.purpose == purpose && it.dataClass == dataClass && it.scope == scope && it.revokedAt == null"))
        // Nothing writes the table yet.
        val writers = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }.walkTopDown()
            .filter { it.extension == "kt" && it.readText().contains("PurposeConsentEntity(") && it.name != "EvidenceEntities.kt" }.toList()
        assertTrue("no writer: $writers", writers.isEmpty())
    }
}
