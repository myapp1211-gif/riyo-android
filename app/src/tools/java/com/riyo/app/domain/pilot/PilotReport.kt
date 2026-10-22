package com.riyo.app.domain.pilot

import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.engine.ValidationReport
import com.riyo.app.domain.life.LifeDay
import com.riyo.app.domain.model.Rule
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The pilot report: how Riyo is working on one phone, as COUNTS ONLY, for the person running the
 * pilot. The tester sees exactly this before sharing it themselves (no network; Riyo has no
 * Internet permission). Never in here: message text, titles, sender or chat names, app-specific
 * labels typed by the user, phone numbers, amounts, OTPs, contacts, people's names, notes, dates of
 * personal moments, or location.
 */
object PilotReport {
    const val SCHEMA = 1

    data class Meta(
        val appVersion: String, val versionCode: Int, val installId: String, val nickname: String?,
        val brand: String, val model: String, val sdk: Int, val installedAt: Long?, val generatedAt: Long, val zone: ZoneId,
    )

    /** One line from the on-phone health log: what happened, never content. */
    data class Event(val at: Long, val kind: String, val detail: String = "")

    data class Inputs(
        val meta: Meta,
        val permissions: Map<String, Boolean>,
        val settings: Map<String, Any?>,
        val attention: ValidationReport?,
        val rules: List<Rule>,
        val sourceDays: List<SourceDay>,
        val usage: List<DayUsage>,
        val life: List<LifeDay>,
        val captured: Map<String, Int>,
        val people: Int,
        val moments: Int,
        val listenerConnected: Boolean?,
        val lastCapturedAt: Long?,
        val events: List<Event>,
        /** Riyo's own use per day: "opens", "foregroundSec", "screen:<route>". */
        val riyoUsage: Map<String, Map<String, Long>> = emptyMap(),
        /** Lio: candidates by state and memories (counts only). */
        val lio: Map<String, Int> = emptyMap(),
    )

    fun build(i: Inputs, days: Int = 30): Map<String, Any?> {
        val zone = i.meta.zone
        val today = Instant.ofEpochMilli(i.meta.generatedAt).atZone(zone).toLocalDate()
        val window = (days - 1 downTo 0).map { today.minusDays(it.toLong()) }
        val since = i.meta.generatedAt - days * 86_400_000L
        val recent = i.events.filter { it.at >= since }
        val crashes = recent.filter { it.kind == "crash" }
        val src = i.sourceDays.groupBy { it.day }
        val usage = i.usage.associateBy { it.day }
        val life = i.life.associateBy { it.day }
        val a = i.attention
        return linkedMapOf(
            "about" to "Riyo pilot report. Counts only: no message text, names, numbers, amounts, contacts or places.",
            "schema" to SCHEMA,
            "meta" to linkedMapOf(
                "appVersion" to i.meta.appVersion, "versionCode" to i.meta.versionCode, "installId" to i.meta.installId,
                "nickname" to i.meta.nickname?.trim()?.take(30)?.ifBlank { null },
                "device" to "${i.meta.brand} ${i.meta.model}".trim().take(60), "androidSdk" to i.meta.sdk,
                "daysSinceInstall" to i.meta.installedAt?.let { ((i.meta.generatedAt - it) / 86_400_000L).toInt() },
                "generatedAt" to Instant.ofEpochMilli(i.meta.generatedAt).toString(),
                "utcOffsetMinutes" to zone.rules.getOffset(Instant.ofEpochMilli(i.meta.generatedAt)).totalSeconds / 60,
            ),
            "permissions" to i.permissions.toSortedMap(),
            "settings" to i.settings.toSortedMap(),
            "health" to linkedMapOf(
                "listenerConnectedNow" to i.listenerConnected,
                "hoursSinceLastNotification" to i.lastCapturedAt?.let { ((i.meta.generatedAt - it) / 3_600_000L).toInt() },
                "daysWithNotificationsLast14" to window.takeLast(14).count { (src[it.toString()]?.sumOf { s -> s.received } ?: 0) > 0 },
                "appStarts" to recent.count { it.kind == "app_start" },
                "listenerDisconnects" to recent.count { it.kind == "listener_disconnected" },
                "crashCount" to crashes.size,
                "crashes" to crashes.takeLast(20).map { linkedMapOf("at" to Instant.ofEpochMilli(it.at).toString(), "where" to it.detail.take(400)) },
                "alertsPosted" to recent.filter { it.kind.endsWith("_alert") }.groupingBy { it.kind }.eachCount().toSortedMap(),
            ),
            "attention" to (if (a == null) null else linkedMapOf(
                "stored" to a.stored, "ignoredByPolicy" to a.ignoredByPolicy, "filteredAtSource" to a.filteredAtSource, "grouped" to a.grouped,
                "byLevel" to a.byLevel.mapKeys { it.key.name }.toSortedMap(),
                "bySpace" to a.bySpace.mapKeys { it.key.name }.toSortedMap(),
                "eventsDetected" to a.eventsDetected, "eventsByType" to a.eventsByType.mapKeys { it.key.name }.toSortedMap(),
                "now" to a.now, "today" to a.today, "later" to a.later,
                "handled" to a.handled, "dismissed" to a.dismissed, "expired" to a.expired,
                "moreLikeThis" to a.thumbsUp, "lessLikeThis" to a.thumbsDown, "corrections" to a.corrections,
                // Quality signals (counts of candidates, never the items): what the user disagreed with.
                "falsePositiveCandidates" to a.falsePositives.size, "falseNegativeCandidates" to a.falseNegatives.size,
                "importantKindsRankedLow" to a.reviewBelowImportant.size,
                "modeChanges" to a.modeChanges, "quietedByMode" to a.quietedByMode, "surfacedDespiteMode" to a.surfacedDespiteMode,
                "overridesAfterMode" to a.overridesAfterMode,
                "suggestionsPending" to a.suggestionsPending, "suggestionsAccepted" to a.suggestionsAccepted, "suggestionsDeclined" to a.suggestionsDeclined,
            )),
            "riyo" to linkedMapOf(
                "daysOpenedLast30" to window.count { (i.riyoUsage[it.toString()]?.get("opens") ?: 0) > 0 },
                "opensLast30" to window.sumOf { i.riyoUsage[it.toString()]?.get("opens") ?: 0L },
                "minutesLast30" to window.sumOf { i.riyoUsage[it.toString()]?.get("foregroundSec") ?: 0L } / 60,
                "screensLast30" to window.flatMap { i.riyoUsage[it.toString()].orEmpty().entries }.filter { it.key.startsWith("screen:") }
                    .groupBy({ it.key.removePrefix("screen:") }, { it.value }).mapValues { it.value.sum() }.toSortedMap(),
            ),
            "rules" to i.rules.groupingBy { "${it.scope.name}_${it.action.name}" }.eachCount().toSortedMap(),
            "lifeOs" to linkedMapOf("people" to i.people, "moments" to i.moments, "lifeTreeDaysMeasured" to i.life.count { it.coverage > 0f }, "lio" to i.lio.toSortedMap()),
            "days" to window.map { d ->
                val s = src[d.toString()].orEmpty()
                val u = usage[d]
                linkedMapOf(
                    "day" to d.toString(),
                    "captured" to (i.captured[d.toString()] ?: 0),
                    "received" to s.sumOf { it.received }, "mattered" to s.sumOf { it.mattered },
                    "sources" to s.size, "personSources" to s.count { it.isPerson },
                    "screenMinutes" to u?.let { (it.screenTimeMs / 60_000L).toInt() }, "unlocks" to u?.unlocks,
                    "lifeCoverage" to life[d]?.coverage?.let { (it * 100).toInt() },
                    "riyoOpens" to (i.riyoUsage[d.toString()]?.get("opens") ?: 0L),
                    "riyoMinutes" to (i.riyoUsage[d.toString()]?.get("foregroundSec") ?: 0L) / 60,
                    "crashes" to crashes.count { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == d },
                )
            },
        )
    }

    // ---------------------------------------------------------------- a tiny JSON writer (no dependencies)

    fun json(v: Any?, indent: String = ""): String = when (v) {
        null -> "null"
        is String -> quote(v)
        is Boolean, is Int, is Long -> v.toString()
        is Float -> if (v.isFinite()) v.toString() else "null"
        is Double -> if (v.isFinite()) v.toString() else "null"
        is Map<*, *> -> if (v.isEmpty()) "{}" else v.entries.joinToString(",\n", "{\n", "\n$indent}") { (k, x) -> "$indent  ${quote(k.toString())}: ${json(x, "$indent  ")}" }
        is Iterable<*> -> {
            val items = v.toList()
            when {
                items.isEmpty() -> "[]"
                items.all { it !is Map<*, *> && it !is Iterable<*> } -> items.joinToString(", ", "[", "]") { json(it) }
                else -> items.joinToString(",\n", "[\n", "\n$indent]") { "$indent  ${json(it, "$indent  ")}" }
            }
        }
        else -> quote(v.toString())
    }

    private fun quote(s: String): String = buildString {
        append('"')
        s.forEach { ch ->
            when {
                ch == '"' -> append("\\\""); ch == '\\' -> append("\\\\"); ch == '\n' -> append("\\n"); ch == '\r' -> append("\\r"); ch == '\t' -> append("\\t")
                ch < ' ' -> append("\\u%04x".format(ch.code))
                else -> append(ch)
            }
        }
        append('"')
    }

    /** Crash location, content-free: exception types and Riyo's own frames. Exception messages are never kept (they can carry data). */
    fun crashWhere(t: Throwable): String {
        val chain = generateSequence(t) { it.cause }.take(4).toList()
        val types = chain.joinToString(" < ") { it.javaClass.name.substringAfterLast('.') }
        val frames = chain.flatMap { it.stackTrace.asList() }.filter { it.className.startsWith("com.riyo") }.take(6)
            .joinToString(" | ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
        return if (frames.isEmpty()) types else "$types @ $frames"
    }

    fun fileName(nickname: String?, installId: String, on: LocalDate): String {
        val who = nickname?.lowercase()?.replace(Regex("[^a-z0-9]+"), "-")?.trim('-')?.take(20)?.ifBlank { null } ?: installId.take(8)
        return "riyo-pilot-$who-$on.json"
    }
}
