package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.EvidenceItemEntity
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.MirrorNoteEntity
import com.riyo.app.data.local.MirrorNotTrueEntity
import com.riyo.app.data.local.MirrorStatementEntity
import com.riyo.app.data.local.MirrorTemplateOffEntity
import com.riyo.app.data.local.MirrorWeekEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.mirror.DayShape
import com.riyo.app.domain.mirror.HourCount
import com.riyo.app.domain.mirror.MirrorEngine
import com.riyo.app.domain.mirror.MirrorInputs
import com.riyo.app.domain.mirror.MirrorParams
import com.riyo.app.domain.mirror.MirrorTemplate
import com.riyo.app.domain.mirror.MirrorWeek
import com.riyo.app.domain.mirror.Stretch
import com.riyo.app.evidence.CoverageInterval
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.EvidenceSchema
import com.riyo.app.evidence.EvidenceType
import com.riyo.app.evidence.RetentionClass
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/**
 * Phase 2C-1 Life Mirror (docs/PHASE2C1_PLAN.md). Pull-only (M1): nothing here runs in the background, posts anything or
 * marks anything on Home. A week is generated lazily on its first view after it settles (P8), with the parameter and rule
 * version it keeps for ever after (M2a). Each statement is linked to its evidence (2A DERIVED_FROM); when that evidence
 * expires, is deleted or revoked, the statement is removed and the week says so (R2, M2b).
 *
 * Reads only published, consented evidence (consent checked at read time). Never reads a Moment's text or the note.
 */
class MirrorRepository(
    private val db: RiyoDatabase,
    private val evidence: EvidenceRepository,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val dao = db.mirror()
    private val lock = Mutex()

    /** What the Mirror screen shows for one week. [statements] are the ones still standing, in rank order. */
    data class View(
        val week: MirrorWeek,
        val statements: List<com.riyo.app.domain.mirror.MirrorStatementView>,
        val shape: List<DayShape>,
        val timeline: List<Stretch>,
        val limitedVisibility: Boolean,
        /** M2b: some of this week's statements were removed because their data is no longer kept. */
        val evidenceExpired: Boolean,
        val note: String?,
        val previous: LocalDate?,
        val next: LocalDate?,
    )

    sealed class Opened {
        /** N4: no complete week yet. */
        object FirstWeekPending : Opened()
        data class Week(val view: View) : Opened()
    }

    /** The parameter set for a pinned version (M2a). Version 1 is the only one so far. */
    private fun params(version: Int): MirrorParams = when (version) { 1 -> MirrorParams(); else -> MirrorParams.CURRENT }

    /** The first complete week after Riyo began observing (N4), or null. */
    private suspend fun firstWeek(z: ZoneId): LocalDate? {
        val since = evidence.firstObservedAt() ?: return null
        val w = MirrorWeek.containing(since, z)
        return if (since <= w.start) w.monday else w.monday.plusWeeks(1)
    }

    /** Opens the latest available week, or [monday] (navigation). Generates it on first view. */
    suspend fun open(monday: LocalDate? = null, now: Long = System.currentTimeMillis()): Opened = lock.withLock {
        val z = zone()
        val first = firstWeek(z) ?: return@withLock Opened.FirstWeekPending
        val latest = MirrorWeek.latestAvailable(now, z, MirrorParams.CURRENT)
        if (latest.monday.isBefore(first)) return@withLock Opened.FirstWeekPending
        val target = (monday ?: latest.monday).let { if (it.isAfter(latest.monday)) latest.monday else if (it.isBefore(first)) first else it }
        val stored = dao.week(target.toString())
        val week = MirrorWeek(target, stored?.zone?.let(ZoneId::of) ?: z)
        if (stored == null) generate(week, now)
        prune(week.monday.toString(), now)
        val row = dao.week(target.toString())!!
        val result = MirrorEngine.generate(week, inputs(week), params(row.paramsVersion))
        Opened.Week(View(
            week = week,
            statements = dao.statements(target.toString()).filter { it.state == ACTIVE }.map { it.toDomain() },
            shape = result.shape, timeline = result.timelineStretches, limitedVisibility = result.limitedVisibility,
            evidenceExpired = row.expiredStatements > 0,
            note = dao.note(target.toString())?.text,
            previous = target.minusWeeks(1).takeIf { !it.isBefore(first) },
            next = target.plusWeeks(1).takeIf { !it.isAfter(latest.monday) },
        ))
    }

    /** The screen's view of a stored row (same fields, same order as stored). */
    private fun MirrorStatementEntity.toDomain() =
        com.riyo.app.domain.mirror.MirrorStatementView(id, weekStart, template, templateVersion, rank, text, why, evidenceIds, linkId)

    /** First generation of a week: deterministic statements, persisted with the pinned versions and their evidence links. */
    private suspend fun generate(week: MirrorWeek, now: Long) {
        val params = MirrorParams.CURRENT
        val off = dao.off().mapNotNull { runCatching { MirrorTemplate.valueOf(it.template) }.getOrNull() }.toSet()
        val result = MirrorEngine.generate(week, inputs(week), params, off)
        val key = week.monday.toString()
        val rows = result.statements.mapIndexed { rank, s ->
            val ids = s.evidenceIds.sorted()
            val id = statementId(s.template, key, ids)
            MirrorStatementEntity(id, key, s.template.name, s.template.version, rank, s.text, s.why, ids.joinToString(";"),
                evidence.linkDerivedFrom(id, ids, now), ACTIVE, now)
        }
        db.withTransaction {
            if (dao.insertWeek(MirrorWeekEntity(key, week.zone.id, EvidenceSchema.RULE_VERSION, params.version, now)) == -1L) return@withTransaction
            rows.forEach { dao.insertStatement(it) }
        }
    }

    /** R2: a statement never outlives its evidence. Removes those whose link no longer stands and counts them (M2b). */
    private suspend fun prune(weekStart: String, now: Long) {
        val gone = dao.statements(weekStart).filter { it.linkId == null || !evidence.linkLive(it.linkId) }
        if (gone.isEmpty()) return
        db.withTransaction {
            gone.forEach { dao.deleteStatement(it.id) }
            val shown = gone.count { it.state == ACTIVE }
            if (shown > 0) dao.addExpired(weekStart, shown)
        }
    }

    /** Removes every statement whose evidence is gone, in every week (run with retention). */
    suspend fun pruneAll(now: Long = System.currentTimeMillis()) = lock.withLock {
        dao.allStatements().map { it.weekStart }.distinct().forEach { prune(it, now) }
    }

    // ------------------------------------------------------------------ "Not true" (Freeze §21, P11)

    /** Hides the statement. A second "Not true" on the same template in a different week switches it off until re-enabled. */
    suspend fun notTrue(statementId: String, now: Long = System.currentTimeMillis()) = lock.withLock {
        val s = dao.statement(statementId) ?: return@withLock
        db.withTransaction {
            dao.setState(s.id, NOT_TRUE)
            dao.putNotTrue(MirrorNotTrueEntity(s.template, s.weekStart, now))
            if (dao.notTrueWeeks(s.template) >= NOT_TRUE_REPEAT) dao.switchOff(MirrorTemplateOffEntity(s.template, now))
        }
    }

    /** Learned: templates switched off by "Not true". */
    fun observeSwitchedOff(): Flow<List<MirrorTemplate>> = dao.observeOff().map { rows -> rows.mapNotNull { runCatching { MirrorTemplate.valueOf(it.template) }.getOrNull() } }

    /** Learned → "Show again": the template returns for weeks generated from now on; its count starts over. */
    suspend fun reEnable(template: MirrorTemplate) = lock.withLock { db.withTransaction { dao.switchOn(template.name); dao.clearNotTrue(template.name) } }

    // ------------------------------------------------------------------ your note (Freeze §22: stored and shown back, never read otherwise)

    suspend fun setNote(monday: LocalDate, text: String?, now: Long = System.currentTimeMillis()) {
        val clean = text?.trim()?.take(MAX_NOTE)?.ifBlank { null }
        if (clean == null) dao.deleteNote(monday.toString()) else dao.putNote(MirrorNoteEntity(monday.toString(), clean, now))
    }

    // ------------------------------------------------------------------ inputs: published, consented evidence only

    private suspend fun inputs(week: MirrorWeek): MirrorInputs {
        fun summary(e: EvidenceItemEntity, key: String): Long? =
            e.summary.split(';').firstOrNull { it.startsWith("$key=") }?.substringAfter('=')?.toLongOrNull()
        suspend fun cov(d: Domain) = evidence.coverage(d).map {
            CoverageInterval(Domain.valueOf(it.domain), it.source, it.start, it.end, CoverageState.valueOf(it.state), it.reason, RetentionClass.valueOf(it.retention))
        }
        val notifications = evidence.readActive(EvidenceType.NOTIFICATION_SUMMARY, week.start, week.end)
            .mapNotNull { e -> summary(e, "received")?.let { HourCount(e.start, e.end, it, e.id) } }
        val checks = evidence.readActive(EvidenceType.ATTENTION_WINDOW, week.start, week.end)
            .mapNotNull { e -> summary(e, "checks")?.let { HourCount(e.start, e.end, it, e.id) } }
        val stretches = evidence.readActive(EvidenceType.QUIET_PERIOD, week.start, week.end).map { Stretch(it.start, it.end, it.id) }
        return MirrorInputs(notifications, cov(Domain.DIO), checks, cov(Domain.FIO), stretches)
    }

    private fun statementId(t: MirrorTemplate, weekStart: String, ids: List<String>) =
        "st:" + IdHash.of("${t.name}|${t.version}|$weekStart|${ids.joinToString(",")}").removePrefix("h:")

    companion object {
        const val ACTIVE = "ACTIVE"
        const val NOT_TRUE = "NOT_TRUE"
        /** P11 (owner): two "Not true" on the same template in different weeks. */
        const val NOT_TRUE_REPEAT = 2
        /** A note, not a journal entry (same bound as a Moment's description). */
        const val MAX_NOTE = LioRepository.MAX_WORDS
    }
}
