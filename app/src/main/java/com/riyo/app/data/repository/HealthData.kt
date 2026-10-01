package com.riyo.app.data.repository

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId

/*
 * HEALTH CONNECT — Android's on-device health store. Optional, off until the user allows it in Riyo
 * access. Riyo reads only three things, as daily totals, and never writes:
 *   sleep (sessions, minus time awake) · steps · exercise minutes.
 * Read on the phone, kept with Trio's history (same retention), never sent anywhere (no internet).
 * Riyo describes behaviour against the user's own usual; it never diagnoses.
 */

enum class HealthType(val permission: String) {
    SLEEP(HealthPermission.getReadPermission(SleepSessionRecord::class)),
    STEPS(HealthPermission.getReadPermission(StepsRecord::class)),
    EXERCISE(HealthPermission.getReadPermission(ExerciseSessionRecord::class)),
}

enum class HealthAvailability { READY, NEEDS_INSTALL, NOT_ON_THIS_PHONE }

/** One day from Health Connect. Sleep belongs to the morning it ended on (like Trio's rest window). */
data class HealthDay(val sleepStart: Long? = null, val sleepEnd: Long? = null, val sleepMs: Long? = null, val steps: Int? = null, val exerciseMin: Int? = null)

interface HealthData {
    fun availability(): HealthAvailability
    suspend fun granted(): Set<HealthType>
    suspend fun days(from: LocalDate, to: LocalDate, zone: ZoneId): Map<LocalDate, HealthDay>
}

/** No Health Connect (tests, or not allowed). */
object NoHealth : HealthData {
    override fun availability() = HealthAvailability.NOT_ON_THIS_PHONE
    override suspend fun granted() = emptySet<HealthType>()
    override suspend fun days(from: LocalDate, to: LocalDate, zone: ZoneId) = emptyMap<LocalDate, HealthDay>()
}

class AndroidHealthData(private val context: Context) : HealthData {
    companion object {
        val PERMISSIONS: Set<String> = HealthType.entries.map { it.permission }.toSet()
        /** Last known grant, for the Riyo access row (refreshed whenever Riyo reads or the row is shown). */
        @Volatile var lastGranted: Set<HealthType>? = null
    }

    override fun availability(): HealthAvailability = when (runCatching { HealthConnectClient.getSdkStatus(context) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.READY
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.NEEDS_INSTALL
        else -> HealthAvailability.NOT_ON_THIS_PHONE
    }

    private fun client(): HealthConnectClient? = if (availability() == HealthAvailability.READY) runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() else null

    override suspend fun granted(): Set<HealthType> {
        val c = client() ?: return emptySet<HealthType>().also { lastGranted = it }
        val g = runCatching { c.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        return HealthType.entries.filter { it.permission in g }.toSet().also { lastGranted = it }
    }

    override suspend fun days(from: LocalDate, to: LocalDate, zone: ZoneId): Map<LocalDate, HealthDay> {
        val c = client() ?: return emptyMap()
        val types = granted()
        if (types.isEmpty()) return emptyMap()
        val out = HashMap<LocalDate, HealthDay>()
        fun put(d: LocalDate, f: (HealthDay) -> HealthDay) { out[d] = f(out[d] ?: HealthDay()) }

        if (HealthType.STEPS in types) runCatching {
            c.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL),
                TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()), Period.ofDays(1)))
                .forEach { g -> g.result[StepsRecord.COUNT_TOTAL]?.let { n -> put(g.startTime.toLocalDate()) { it.copy(steps = n.toInt()) } } }
        }
        if (HealthType.SLEEP in types) runCatching {
            val start = from.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
            val end = to.atTime(16, 0).atZone(zone).toInstant()
            c.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(start, end))).records.forEach { s ->
                val d = s.endTime.atZone(zone).toLocalDate()
                val awake = s.stages.filter { it.stage == SleepSessionRecord.STAGE_TYPE_AWAKE || it.stage == SleepSessionRecord.STAGE_TYPE_OUT_OF_BED }
                    .sumOf { it.endTime.toEpochMilli() - it.startTime.toEpochMilli() }
                val ms = (s.endTime.toEpochMilli() - s.startTime.toEpochMilli() - awake).coerceAtLeast(0)
                put(d) { h -> h.copy(sleepStart = minOf(h.sleepStart ?: Long.MAX_VALUE, s.startTime.toEpochMilli()),
                    sleepEnd = maxOf(h.sleepEnd ?: 0L, s.endTime.toEpochMilli()), sleepMs = (h.sleepMs ?: 0L) + ms) }
            }
        }
        if (HealthType.EXERCISE in types) runCatching {
            c.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant())))
                .records.forEach { e ->
                    val min = ((e.endTime.toEpochMilli() - e.startTime.toEpochMilli()) / 60_000L).toInt()
                    put(e.startTime.atZone(zone).toLocalDate()) { it.copy(exerciseMin = (it.exerciseMin ?: 0) + min) }
                }
        }
        return out.filterKeys { it in from..to }
    }
}

object HealthMerge {
    /** Less than this isn't a night's sleep record (a nap or a fragment); the estimate stays. */
    const val MIN_SLEEP_MS = 60 * 60_000L

    /** A real sleep record replaces the inactivity estimate; Health Connect steps (all sources) win over the phone counter. */
    fun merge(d: com.riyo.app.domain.life.LifeDay, h: HealthDay?): com.riyo.app.domain.life.LifeDay {
        if (h == null) return d
        val sleep = h.sleepMs?.takeIf { it >= MIN_SLEEP_MS }
        val steps = h.steps ?: d.steps
        return d.copy(
            restStart = if (sleep != null) h.sleepStart else d.restStart, restEnd = if (sleep != null) h.sleepEnd else d.restEnd,
            restMs = sleep ?: d.restMs, restMeasured = sleep != null || d.restMeasured,
            steps = steps, activeMin = steps?.let { it / 100 }, exerciseMin = h.exerciseMin ?: d.exerciseMin,
        )
    }
}
