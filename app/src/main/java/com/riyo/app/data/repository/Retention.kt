package com.riyo.app.data.repository

import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import java.time.Instant
import java.time.ZoneId

/**
 * Contract v4, Decision 5: every stored data class has a retention period, and retention means physical removal (the
 * database runs with secure_delete, so removed rows are overwritten). Run at app start and on every listener connect.
 *
 * | data                                   | retention                                  | where             |
 * |----------------------------------------|--------------------------------------------|-------------------|
 * | notification content (S + I)           | 1 / 3 / 7 / 30 days, default 7             | NotificationRepository.pruneOld |
 * | event_ledger (B)                       | 90 days                                    | here              |
 * | source_days per package (B)            | 90 days                                    | here              |
 * | source_days per sender (I, hashed)     | no longer than notification content         | here              |
 * | declined / forgotten keys (D, hashed)  | 180 days untouched                         | here (settings)   |
 * | usage sessions / days (B)              | 14 / 180 days (2 without history)          | here + collect (BehaviourRepository.pruneByTime) |
 * | behavior, corrections (D)              | 180 days untouched                         | here              |
 * | rule_log, daily_stats (B)              | 90 days                                    | NotificationRepository.pruneOld |
 * | capture_class_days (B, counts only)    | 90 days, with daily_stats                  | NotificationRepository.pruneOld |
 * | Lio candidates + evidence              | expire, and never past content retention   | here              |
 * | Trio days / snapshots / recognitions   | 365 days                                   | LifeRepository / here |
 * | step_hours (B)                         | 90 days                                    | LifeRepository    |
 * | blind periods, pilot logs (L)          | 30 days rolling                            | here / PilotLog   |
 * | A22 records and payments (U)           | until the owner removes them / Erase; never by retention | MioRecurringRepository (key nulling and dismissal expiry here) |
 */
class Retention(
    private val db: RiyoDatabase, private val settings: SettingsRepository, private val repository: NotificationRepository,
    private val recurring: MioRecurringRepository? = null,
) {
    suspend fun run(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        val s = settings.current()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        repository.pruneOld(s.retentionDays)
        // A22: AFTER pruneOld, so it sees the rows as they are now. A payment's private key is nulled only when its source row is gone
        // (never by time alone); dismissals expire; orphans are swept. A record and a real entry are never removed here. A failure
        // changes nothing (one transaction) and the next run retries.
        runCatching { recurring?.sweep({ repository.allRowIds() }, today) }
        val ledger = db.ledger()
        ledger.deleteEventsBefore(now - 90 * DAY)
        ledger.deleteAppDaysBefore(today.minusDays(89).toString())
        ledger.deletePersonDaysBefore(today.minusDays(s.retentionDays.coerceIn(1, 30).toLong() - 1).toString())
        // Usage rows go by time whether or not measurement is on or Usage access is granted (same rule as collect()).
        s.behaviour.let { BehaviourRepository.pruneByTime(db.usage(), now, zone, it.keepHistory, it.perAppDetail) }
        db.behavior().deleteUntouchedBefore(now - 180 * DAY)
        db.corrections().deleteUntouchedBefore(now - 180 * DAY)
        db.lio().deleteCandidatesBefore(now - s.retentionDays.coerceIn(1, 30) * DAY, now)
        db.life().deleteRecognitionsUpdatedBefore(now - 365 * DAY)
        db.visibility().deletePeriodsBefore(now - 30 * DAY)
        // P3-G1 (contract §11.3): a "Not now" ends on its date (P3-D67) and is then physically removed.
        db.relationships().deleteEndedNotNow(today.toString())
        settings.pruneLearningKeys()
        // Hardening D-1: email is no longer collected; one already saved is blanked (idempotent: only rows still holding one).
        runCatching { db.profile().blankEmail() }
    }

    private companion object { const val DAY = 86_400_000L }
}
