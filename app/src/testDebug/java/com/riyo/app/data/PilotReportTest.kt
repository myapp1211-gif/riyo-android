package com.riyo.app.data

import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.engine.DemoData
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.pilot.PilotReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** The pilot report is counts only: real pipeline, synthetic notifications, and nothing personal may appear in it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PilotReportTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun report(): Pair<Map<String, Any?>, List<String>> = runBlocking {
        val now = System.currentTimeMillis()
        val raws = DemoData.generate(now)
        raws.forEach { f.repo.ingest(it) }
        val items = f.all().map { it.copy(isDemo = false) }
        val today = LocalDate.now(zone)
        // Source labels are names (as Home shows them): the report may count them, never name them.
        val sources = items.groupBy { it.sender ?: it.appName }.map { (who, list) -> SourceDay(today.toString(), "s:$who", list[0].packageName, list[0].appName, who, true, list.size, 1) }
        val inputs = PilotReport.Inputs(
            meta = PilotReport.Meta("0.19.0", 23, "11111111-2222-3333-4444-555555555555", "Arjun", "Google", "Pixel 8", 34, now - 5 * 86_400_000L, now, zone),
            permissions = mapOf("notificationAccess" to true, "contacts" to false),
            settings = mapOf("mode" to "NORMAL"),
            attention = ValidationMetrics.compute(items, emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE),
            rules = emptyList(),
            sourceDays = sources,
            usage = listOf(DayUsage(today, 95 * 60_000L, 40, 52, emptyList(), 0, true)),
            life = emptyList(), captured = mapOf(today.toString() to items.size), people = 3, moments = 4,
            listenerConnected = true, lastCapturedAt = now - 3_600_000L,
            events = listOf(PilotReport.Event(now - 1000, "app_start"), PilotReport.Event(now - 500, "crash", "IllegalStateException @ HomeScreen.render:42")),
            riyoUsage = mapOf(today.toString() to mapOf("opens" to 6L, "foregroundSec" to 1260L, "screen:home" to 5L, "screen:people" to 2L)),
        )
        val secrets = raws.flatMap { listOfNotNull(it.title, it.text, it.sender, it.subText) }.filter { it.length >= 4 } +
            sources.map { it.label }.filter { it.length >= 4 && it !in setOf("Google", "Pixel") }
        PilotReport.build(inputs) to secrets
    }

    @Test fun noMessageTextNamesOrNumbersEverAppear() {
        val (r, secrets) = report()
        val json = PilotReport.json(r)
        secrets.forEach { s -> assertFalse("report contains \"$s\"", json.contains(s)) }
        assertFalse("no phone numbers", Regex("""\+?\d{10,}""").containsMatchIn(json.replace("11111111-2222-3333-4444-555555555555", "")))
        assertFalse("no OTP-like codes", Regex("""\b\d{6}\b""").containsMatchIn(json.replace(Regex("""\d{4}-\d{2}-\d{2}T[^"]+"""), "")))
    }

    @Test fun itCarriesTheDeveloperNumbers() {
        val (r, _) = report()
        val riyo = r["riyo"] as Map<*, *>
        assertEquals(6L, riyo["opensLast30"]); assertEquals(21L, riyo["minutesLast30"]); assertEquals(1, riyo["daysOpenedLast30"])
        assertEquals(mapOf("home" to 5L, "people" to 2L), (riyo["screensLast30"] as Map<*, *>).toMap())
        assertEquals(1, (r["health"] as Map<*, *>)["crashCount"])
        val days = r["days"] as List<*>
        assertEquals(30, days.size)
        val last = days.last() as Map<*, *>
        assertEquals(95, last["screenMinutes"]); assertTrue((last["received"] as Int) > 0)
        assertEquals("Arjun", (r["meta"] as Map<*, *>)["nickname"])
    }

    @Test fun crashLocationsNeverKeepTheMessage() {
        val e = IllegalStateException("OTP 482913 from Mom: see you at 6", RuntimeException("+91 98765 43210"))
        val where = PilotReport.crashWhere(e)
        assertTrue(where.startsWith("IllegalStateException < RuntimeException"))
        listOf("482913", "Mom", "98765").forEach { assertFalse(where, where.contains(it)) }
    }

    @Test fun jsonIsWellFormed() {
        val (r, _) = report()
        val parsed = org.json.JSONObject(PilotReport.json(r))
        assertEquals(1, parsed.getInt("schema"))
        assertEquals(30, parsed.getJSONArray("days").length())
        assertEquals("riyo-pilot-arjun-2026-10-01.json", PilotReport.fileName("Arjun", "abcd", LocalDate.of(2026, 10, 1)))
        assertEquals("riyo-pilot-abcd1234-2026-10-01.json", PilotReport.fileName(null, "abcd1234efgh", LocalDate.of(2026, 10, 1)))
    }
}
