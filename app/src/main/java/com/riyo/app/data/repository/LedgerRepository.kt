package com.riyo.app.data.repository

import com.riyo.app.data.local.LedgerEventEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SourceDayEntity
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.Ledger
import com.riyo.app.domain.engine.LedgerEvent
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/** Phase 5A: keeps the content-free ledger in step with what Riyo sees (see [Ledger]). */
class LedgerRepository(db: RiyoDatabase) {
    private val dao = db.ledger()
    private val lock = Mutex()

    /** Bring the ledger up to date with the notifications Riyo currently keeps. Idempotent. */
    suspend fun sync(items: List<RiyoNotification>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) = lock.withLock {
        val existing = dao.eventsSince(now - 120 * DAY).map { it.toDomain() }
        Ledger.mergeEvents(existing, items).forEach { e ->
            if (e.id == 0L) dao.insertEvent(e.toEntity()) else dao.updateEvent(e.toEntity())
        }
        val fresh = Ledger.sourceDays(items, now, zone)
        if (fresh.isNotEmpty()) {
            val since = fresh.minOf { it.day }
            val stored = dao.sourceDaysSince(since).associateBy { it.day to it.source }
            dao.upsertSourceDays(fresh.map { f -> Ledger.keep(stored[f.day to f.source]?.toDomain(), f).toEntity(now) })
            // Per-sender rows live no longer than notification content, so for these days the content is all here: a stored
            // person row that the entity boundary no longer makes a person (a brand, an app's title) is removed rather than
            // left to suggest itself in People (product decision 2026-10-04).
            val people = fresh.filter { it.isPerson }.map { it.day to it.source }.toSet()
            stored.values.filter { it.isPerson && (it.day to it.source) !in people }.forEach { dao.deletePersonDay(it.day, it.source) }
        }
    }

    /** Contract v2.3 #52: the events that ended in the last [days] days, as the Riyo Year counts need them (kind, how, when). */
    suspend fun endedSince(days: Int = 120, now: Long = System.currentTimeMillis()): List<com.riyo.app.domain.engine.RiyoYear.Ended> =
        com.riyo.app.domain.engine.RiyoYear.ended(dao.eventsSince(now - days * DAY).mapNotNull { runCatching { it.toDomain() }.getOrNull() })

    fun observeEvents(sinceDays: Int = 62): Flow<List<LedgerEvent>> =
        dao.observeEventsSince(System.currentTimeMillis() - sinceDays * DAY).map { rows -> rows.mapNotNull { runCatching { it.toDomain() }.getOrNull() } }

    fun observeSourceDays(days: Int = 7, zone: ZoneId = ZoneId.systemDefault()): Flow<List<SourceDay>> =
        dao.observeSourceDaysSince(LocalDate.now(zone).minusDays(days.toLong() - 1).toString()).map { rows -> rows.map { it.toDomain() } }

    private fun LedgerEventEntity.toDomain() = LedgerEvent(id, EventKind.valueOf(kind), EventStage.valueOf(stage), packageName, appName,
        startedAt, updatedAt, updates, done, memberIds.split(',').mapNotNull { it.toLongOrNull() }.toSet())

    private fun LedgerEvent.toEntity() = LedgerEventEntity(id, kind.name, stage.name, packageName, appName, startedAt, updatedAt, updates, done,
        memberIds.joinToString(","))

    private fun SourceDayEntity.toDomain() = SourceDay(day, source, packageName, appName, label, isPerson, received, mattered, notImportant)
    private fun SourceDay.toEntity(now: Long) = SourceDayEntity(day, source, packageName, appName, label, isPerson, received, mattered, now, notImportant)

    private companion object { const val DAY = 86_400_000L }
}
