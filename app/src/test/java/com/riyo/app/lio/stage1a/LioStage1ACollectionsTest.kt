package com.riyo.app.lio.stage1a

import com.riyo.app.data.local.LioCandidateEntity
import com.riyo.app.domain.lio.LioCollections
import com.riyo.app.domain.lio.MomentMeaning
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Signed Lio Stage 1A R7, Private Collections (PC-Q1 to PC-Q6): N14, N15 and the name rule (OD-13, PC-Q3). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LioStage1ACollectionsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val f by lazy { Stage1AFixture(tmp.root) }
    @After fun close() { runCatching { f.close() } }
    private val now = System.currentTimeMillis()

    @Test fun collectionsAreManualOnly_andOnlyConfirmedMemoriesCanBeAdded() = runBlocking {
        // Nothing appears by itself: Moments, labels and stars make no collection, and nothing fills one.
        val id = f.lio.log(MomentMeaning.JOY, "Synthetic words", now = now); val uid = f.uid(id)
        f.centre.star(uid, true)
        assertEquals(0, f.count("collection")); assertEquals(0, f.count("collection_member"))
        val c = f.centre.create("Firsts", now)!!
        assertEquals("a new collection starts empty", 0, f.count("collection_member"))
        // A possible moment (a candidate) is not a Moment: it can't be added, starred or left out.
        val cand = f.db.lio().insertCandidates(listOf(LioCandidateEntity(key = "k", start = now, end = now, placeKey = "p", placeLabel = "Synthetic Place", category = "CAFE",
            guess = null, strength = "MODERATE", reasons = "", evidence = "", state = "CANDIDATE", returnAfterDays = null, returnNote = null, createdAt = now, updatedAt = now,
            expiresAt = now + 86_400_000L))).single()
        val candUid = "cand-$cand"
        assertEquals("only the confirmed Moment is added", 1, f.centre.add(c, listOf(uid, candUid, "unknown")))
        assertEquals(listOf("$c|$uid"), f.rows("collection_member"))
        assertEquals(false, f.centre.star(candUid, true)); assertEquals(false, f.centre.leaveOut("2026-11-01/2026-12-01", candUid))
        f.centre.add(c, listOf(uid))
        assertEquals("adding twice writes nothing new", listOf("$c|$uid"), f.rows("collection_member"))
        assertEquals(0, f.centre.add(999L, listOf(uid)))
        // The source has no automatic path: no code creates or fills a collection outside the user's actions.
        val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val callers = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.filter { Regex("""lioCentre\.(create|add)\(""").containsMatchIn(it.readText()) }.map { it.name }.toSet()
        assertEquals("only the view model calls create / add (from your taps)", setOf("LioViewModel.kt"), callers)
    }

    @Test fun collectionOrderIsUserOrder_momentsInsideOldestFirst_neverBySizeOrRecency() = runBlocking {
        val a = f.centre.create("A", now)!!; val b = f.centre.create("B", now)!!; val c = f.centre.create("C", now)!!
        assertEquals("creation order by default", listOf(a, b, c), f.centre.observeCollections().first().map { it.id })
        val late = f.lio.log(MomentMeaning.JOY, now = now); val early = f.lio.log(MomentMeaning.PEACE, now = now - 86_400_000L)
        val mid = f.lio.log(MomentMeaning.CONNECTION, now = now - 3_600_000L)
        f.centre.add(c, listOf(f.uid(late), f.uid(early), f.uid(mid)))   // the largest, filled last
        assertEquals("never by size or recency", listOf(a, b, c), f.centre.observeCollections().first().map { it.id })
        f.centre.reorder(listOf(c, a, b))
        assertEquals("your order", listOf(c, a, b), f.centre.observeCollections().first().map { it.id })
        f.centre.reorder(LioCollections.move(listOf(c, a, b), b, -1))
        assertEquals("Move up", listOf(c, b, a), f.centre.observeCollections().first().map { it.id })
        assertEquals("an impossible move changes nothing", listOf(c, b, a), LioCollections.move(listOf(c, b, a), c, -1))
        val members = f.centre.observeMembers().first()[c].orEmpty()
        assertEquals("oldest first inside", listOf(early, mid, late), LioCollections.moments(f.lio.observeMemories().first(), members).map { it.id })
    }

    @Test fun nameRule_trimmedNfc_blankRefused_cutAt60WholeCharacters_duplicatesAllowed_noHistory() = runBlocking {
        assertNull(LioCollections.cleanName("   "))
        assertNull(f.centre.create("  \n ", now))
        assertEquals("Firsts", LioCollections.cleanName("  Firsts  "))
        assertEquals("NFC", "Café", LioCollections.cleanName("Café"))
        assertEquals(60, LioCollections.capName("x".repeat(80)).length)
        val emoji = "🌿".repeat(70)   // a character outside the BMP (two code units)
        val cut = LioCollections.capName(emoji)
        assertEquals("60 whole characters, none split", "🌿".repeat(60), cut)
        val a = f.centre.create("Firsts", now)!!; val b = f.centre.create("Firsts", now)!!
        assertTrue("duplicate names allowed (PC-Q3b)", a != b)
        assertTrue(f.centre.rename(a, "  Quiet weekends "))
        assertEquals("Quiet weekends", f.db.lioCentre().collection(a)!!.name)
        assertEquals("a blank rename changes nothing", false, f.centre.rename(a, " "))
        assertEquals("no rename history: one row, its name only", 2, f.count("collection"))
    }
}
