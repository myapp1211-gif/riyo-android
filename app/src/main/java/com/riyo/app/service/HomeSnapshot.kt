package com.riyo.app.service

import android.content.Context
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.AwarenessItem
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 0.57.4: ONE computation of Home's needs-you set and the glance counts, shared by the shade and the widget, keyed by a cheap
 * input stamp (a few aggregates). A refresh whose stamp is unchanged never recomputes; a miss is single-flight (one at a
 * time, the others wait for the result). Only the rows the bands can need are decoded ([com.riyo.app.domain.engine.HomeRows]).
 */
object HomeSnapshot {
    class Snap(
        val items: List<AwarenessItem>,
        /** Counts as the widget shows them, with Home's needs-you count; health and birthdays are added by the caller. */
        val glance: GlanceSummary,
        /** Numbers only, for the shade_ms line. */
        val decoded: Int, val stored: Int, val loadMs: Long, val bandsMs: Long,
        /** The stored-inputs stamp (notifications, rules, reminders) this was computed under. */
        val inputs: String = "",
    )

    private val mutex = Mutex()
    @Volatile private var last: Pair<String, Snap>? = null
    @Volatile private var lastAt = 0L
    /** The container the cached snapshot belongs to: another store's snapshot is never served. */
    @Volatile private var owner: Any? = null
    /** Tests: one fixed clock for the whole pass (the pruned rows, the plan and the stamp all read it once). */
    @Volatile internal var clockForTests: (() -> Long)? = null
    private fun clock() = clockForTests?.invoke() ?: System.currentTimeMillis()

    fun stampOf(inputs: String, hide: Boolean, mode: String, now: Long): String = listOf(inputs, hide, mode, now / ShadeRefresher.BUCKET_MS).joinToString("|")

    /** The snapshot for the current stamp: cached, or computed once. [fresh] tells the caller which it was. */
    /**
     * [maxAgeMs]: the widget's tolerance. A snapshot computed less than this long ago is returned as it is, even if the stamp has
     * moved, so a widget refresh never forces a recount inside the 5-minute floor (the shade's own run is the one that recounts, 0 =
     * the stamp decides). The widget's health (calm or blind) is still read fresh by the caller.
     */
    suspend fun get(context: Context, maxAgeMs: Long = 0L, onComputed: (Snap) -> Unit = {}): Pair<Snap, Boolean> {
        val c = (context.applicationContext as RiyoApplication).container
        if (maxAgeMs > 0L && owner === c) last?.takeIf { clock() - lastAt < maxAgeMs }?.let { return it.second to false }
        val prefs = c.settings.current()
        val now = clock()                                                   // read ONCE: the stamp, the pruned rows and the plan share it
        val inputsNow = c.repository.inputStamp(now)
        val stamp = stampOf(inputsNow, prefs.hideNames, prefs.mode.toString(), now)
        if (owner === c) last?.takeIf { it.first == stamp }?.let { return it.second to false }
        return mutex.withLock {
            if (owner === c) last?.takeIf { it.first == stamp }?.let { return@withLock it.second to false }
            PrivacyPresentationPolicy.hideNames = prefs.hideNames       // Decision 10, before any card is built (as Home does)
            val stored = c.repository.storedCount()
            val t0 = System.nanoTime()
            val rows = c.repository.homeRows(now)
            val tRows = System.nanoTime()
            val reminders = c.repository.observeReminders().first()
            val rules = c.repository.observeRules().first()
            val catalog = SpaceCatalog(c.repository.observeCustomSpaces().first())
            val t1 = System.nanoTime()
            val source = DioSource(rows, catalog, now, rules, prefs, reminders)
            val done = ShadeRefresher.computeFrom(source) { n -> ActiveNotificationCache.isSecret(n.key) }
            val snap = Snap(done.items, done.glance, rows.size, stored, (tRows - t0) / 1_000_000, (System.nanoTime() - tRows) / 1_000_000, inputsNow)
            last = stamp to snap
            owner = c
            lastAt = clock()
            onComputed(snap)
            snap to true
        }
    }

    /**
     * Phase 2 guard: have the stored inputs moved since [snap] was computed? A few aggregates, milliseconds. A caller that would say
     * "nothing needs you" from [snap] must not, while this is true, until the next recount.
     */
    suspend fun changedSince(context: Context, snap: Snap): Boolean {
        val c = (context.applicationContext as RiyoApplication).container
        return runCatching { c.repository.inputStamp(clock()) != snap.inputs }.getOrDefault(true)
    }

    internal fun resetForTests() { last = null; lastAt = 0L; owner = null; clockForTests = null }

}
