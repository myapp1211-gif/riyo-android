package com.riyo.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.toDomain
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.EventThreads
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Opt-in (-PriyoRealDb=<pulled riyo.db>): runs the event-thread layer over a COPY of a real phone
 * database and prints **counts only** (threads per kind and stage, superseded items, Attention size).
 * No title, text, sender or app name is printed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RealDeviceEventsTest {
    @Test fun eventThreadsOnRealData() = runBlocking {
        val path = System.getProperty("riyo.realDb").orEmpty()
        org.junit.Assume.assumeTrue("set -PriyoRealDb=<path to pulled riyo.db> to run", path.isNotBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val target = context.getDatabasePath("real-events.db").apply { parentFile?.mkdirs() }
        listOf("", "-wal", "-shm").forEach { s ->
            java.io.File(path + s).takeIf { it.exists() }?.copyTo(java.io.File(target.path + s), overwrite = true)
        }
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, target.name)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val items = room.notifications().getSince(0).map { it.toDomain() }
            val now = (items.maxOfOrNull { it.postedAt } ?: 0L) + 60_000L
            val threads = EventThreads.link(items).values.distinctBy { it.key }
            val staged = items.mapNotNull { EventThreads.stageOf(it) }
            val plan = AttentionPlanner.planWithGuard(items, now)
            val withoutThreads = items.count { AttentionPlanner.isOpen(it, now) }
            println("Real device states: " + items.groupingBy { it.state.name + (if (it.needsAttention) "/attn" else "") }.eachCount() +
                " last24h=" + items.count { now - it.postedAt <= 24 * 3_600_000L })
            println("Real device events: items=${items.size} staged=${staged.size} threads=${threads.size} " +
                "multiUpdateThreads=${threads.count { it.updates > 1 }} " +
                "byKind=${threads.groupingBy { it.kind }.eachCount()} byStage=${staged.groupingBy { it }.eachCount()} " +
                "attention=${plan.all.size} openBeforeThreads=$withoutThreads superseded=${plan.superseded} now=${plan[com.riyo.app.domain.engine.AttentionBucket.NOW].size}")
            assertTrue(plan.all.size <= withoutThreads)
            // Home as thread cards: how many cards, how many notifications they carry, card sizes.
            val cards = plan.all.map { plan.attentionThread(it) }
            println("Real device threads: cards=${cards.size} conversationCards=${cards.count { it.isConversation }} " +
                "membersShown=${plan.allMembers.size} sizes=${cards.map { it.count }.sortedDescending()}")
            assertTrue("one card per thread", cards.map { it.id }.toSet().size == cards.size)
            // What the Space cards would show: counts only (Space names are Riyo's own labels).
            com.riyo.app.domain.engine.Dashboard.summarizeSpaces(items.filter { now - it.postedAt <= 24 * 3_600_000L }, now).forEach { s ->
                println("Real device Space: ${s.label} | ${s.attentionLine} | ${s.notificationsLine} | ${s.stats.joinToString { it.text }}")
            }
        } finally {
            room.close()
        }
    }
}
