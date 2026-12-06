package com.riyo.app.service

import android.app.NotificationManager
import android.content.Context
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import java.io.File

/** What erasing achieved, verified. [remaining] names anything that could not be removed. */
data class EraseReport(val ok: Boolean, val remaining: List<String>)

/**
 * ERASE EVERYTHING (Contract v4, Decision 6): a true reset. Every class of Riyo data is physically and verifiably deleted:
 * user content, behavioural data, derived intelligence, settings, diagnostics, aggregates and live artefacts (Riyo's own
 * notifications, relay state, scheduled alarms, caches, the database files). Capture is locked first and stays locked until
 * onboarding is completed again. Success is reported only after verification; a partial failure says what remains.
 *
 * Calendar and Health Connect data are never touched (Riyo only reads them). OS-level grants can't be removed by Riyo:
 * the first-run screen lists the ones still granted.
 */
class EraseEverything(
    private val context: Context,
    private val database: RiyoDatabase,
    private val settings: SettingsRepository,
    private val relay: RelayPoster?,
    /** Closes the database and deletes its files (and its key); returns what could not be deleted. */
    private val deleteDatabaseFiles: () -> List<String> = { defaultDelete(context, database) },
    /** A19: the in-memory allowed set is forgotten with the stored list. */
    private val allowed: com.riyo.app.data.repository.AllowedContacts? = null,
) {
    suspend fun run(): EraseReport {
        val remaining = ArrayList<String>()
        // 1. No capture from here on (also written back after the settings are cleared).
        settings.setCaptureLocked(true)
        // O-2 (owner, 26 Nov 2026): nothing is written to the liveness log from here on, so files/pilot stays deleted.
        LivenessLog.stopForErase()
        // 2. Live artefacts: Riyo's notifications and every scheduled alarm.
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancelAll() }
        runCatching { Digest.schedule(context, false, emptyList()) }
        runCatching { ReminderAlerts.schedule(context, emptyList()) }
        runCatching { FocusNudge.cancel(context); FocusNudge.cancelPosted(context) }
        runCatching { MomentAlerts.cancel(context) }
        runCatching { BirthdayAlerts.cancel(context) }
        runCatching { SundayResetAlerts.cancel(context) }
        runCatching { SealedLetterAlerts.cancel(context) }
        runCatching { TrustNotice.cancelCheck(context); TrustNotice.cancelPosted(context) }
        runCatching { RebindWatchdog.cancel(context) }
        // 3. In-memory caches and relay state.
        ActiveNotificationCache.clearAll(); AppIdentityResolver.clear(); AppLoudness.clear(); relay?.reset(); allowed?.invalidate()
        // 4. Every table, physically (secure_delete is on; Room checkpoints and vacuums after clearing).
        runCatching { database.clearAllTables() }.onFailure { remaining += "database tables" }
        // 5. Every setting (only the capture lock is written back).
        settings.eraseAll()
        // 6. Diagnostics and other Riyo files.
        PilotLog.clear(); PilotUsage.clear()
        File(context.filesDir, "pilot").deleteRecursively()
        // Shared files Riyo made: the pilot report and your birthday card (Gate C).
        listOf("pilot", "cards").forEach { File(context.cacheDir, it).deleteRecursively() }
        // Contract v2.3 #50: a restore waiting, and this phone's files kept aside from before a restore. (A backup file the
        // user saved elsewhere is theirs; Riyo can't reach it and says so where it is saved.)
        File(context.filesDir, com.riyo.app.data.backup.RestoreFiles.ROOT).deleteRecursively()
        // v1.1 Moments bundle: every Moment photo.
        File(context.filesDir, com.riyo.app.data.repository.MomentPhotos.DIR).deleteRecursively()
        // Contract v2.3 #51 (b): every sealed letter.
        File(context.filesDir, com.riyo.app.data.repository.SealedLetters.DIR).deleteRecursively()
        // Contract v2.3 #53: every Moment voice note.
        File(context.filesDir, com.riyo.app.data.repository.MomentVoices.DIR).deleteRecursively()
        // Contract v2.3 #52: the Riyo Year counts.
        File(context.filesDir, com.riyo.app.data.repository.YearCounts.DIR).deleteRecursively()
        context.getSharedPreferences(DatabaseStorage.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        runCatching { RiyoWidget.refresh(context) }

        // 7. Verify before claiming anything.
        remaining += tablesWithRows()
        if (settings.keyCount() > 1) remaining += "settings"
        if (File(context.filesDir, "pilot").exists()) remaining += "diagnostic files"
        if (File(context.cacheDir, "cards").exists()) remaining += "birthday card"
        if (File(context.filesDir, com.riyo.app.data.backup.RestoreFiles.ROOT).exists()) remaining += "restore files"
        if (File(context.filesDir, com.riyo.app.data.repository.MomentPhotos.DIR).exists()) remaining += "Moment photos"
        if (File(context.filesDir, com.riyo.app.data.repository.SealedLetters.DIR).exists()) remaining += "sealed letters"
        if (File(context.filesDir, com.riyo.app.data.repository.YearCounts.DIR).exists()) remaining += "Riyo Year counts"
        if (File(context.filesDir, com.riyo.app.data.repository.MomentVoices.DIR).exists()) remaining += "Moment voice notes"
        val riyoNotes = runCatching { context.getSystemService(NotificationManager::class.java)?.activeNotifications?.size ?: 0 }.getOrDefault(0)
        if (riyoNotes > 0) remaining += "Riyo's notifications"
        // 8. The database files and keys go last (Riyo restarts with fresh ones).
        remaining += deleteDatabaseFiles()
        val report = EraseReport(remaining.isEmpty(), remaining.distinct())
        record(context, report)
        return report
    }

    private fun tablesWithRows(): List<String> = runCatching {
        val db = database.openHelper.readableDatabase
        val tables = db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata')")
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
        tables.filter { t -> db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); c.getLong(0) > 0 } }
    }.getOrDefault(listOf("database tables (could not verify)"))

    companion object {
        private const val PREFS = "riyo_erase"

        /** The last erase result, for the first-run screen (no user data: a flag, what remains, when). */
        fun lastReport(context: Context): Pair<EraseReport, Long>? {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val at = p.getLong("at", 0L).takeIf { it > 0 } ?: return null
            return EraseReport(p.getBoolean("ok", false), p.getString("remaining", "").orEmpty().split('|').filter { it.isNotBlank() }) to at
        }
        fun acknowledge(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit() }

        private fun record(context: Context, r: EraseReport) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("ok", r.ok).putString("remaining", r.remaining.joinToString("|")).putLong("at", System.currentTimeMillis()).commit()
        }

        fun defaultDelete(context: Context, database: RiyoDatabase): List<String> {
            runCatching { database.close() }
            val left = ArrayList<String>()
            DatabaseStorage(context).files().forEach { f -> if (f.exists() && !f.delete()) left += "database file ${f.name}" }
            listOf(DatabaseStorage.KEY_FILE, IdHash.SALT_FILE).map { File(context.filesDir, it) }.forEach { f -> if (f.exists() && !f.delete()) left += "key file" }
            return left
        }

        /** Back to first run in a fresh process (new database, new keys). */
        fun restart(context: Context) {
            context.startActivity(android.content.Intent(context, com.riyo.app.MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
            Runtime.getRuntime().exit(0)
        }
    }
}
