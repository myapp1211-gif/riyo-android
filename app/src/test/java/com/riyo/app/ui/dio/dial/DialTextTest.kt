package com.riyo.app.ui.dio.dial

import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialFog
import com.riyo.app.domain.engine.dio.dial.DialMoment
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.ui.dio.dial.home.DialHomeUi
import com.riyo.app.ui.dio.dial.home.DialText
import com.riyo.app.ui.dio.dial.home.HomeItem
import com.riyo.app.ui.dio.dial.home.HomeItems
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules of the dial screens' copy and list (no Compose). */
class DialTextTest {
    internal fun arc(id: String, band: DialBand, lane: Int = 0, title: String = "Title $id", status: String = "Status $id") = DialArc(
        id = id, title = title, band = band, lane = lane, fromHour = 9.03f, continuesFromYesterday = false, toHour = 14.67f, dueHour = null,
        moments = listOf(DialMoment(9.03f, "Statement ready"), DialMoment(13.25f)), aheadMoments = emptyList(),
        statusLine = status, tone = DialTone.AMBER, partiallyObserved = false,
    )

    internal fun spec(arcs: List<DialArc> = emptyList(), fog: List<DialFog> = emptyList(), now: Float = 14.67f, head: String = "", sub: String = "") =
        DialSpec(0L, now, null, fog, arcs, head, sub)

    @Test fun clockAndRange() {
        assertEquals("2:30 pm", DialText.clock(14.5f))
        assertEquals("12:00 am", DialText.clock(0f))
        assertEquals("12:00 pm", DialText.clock(12f))
        assertEquals("12:00 am", DialText.clock(24f))
        // A-5: floor to the minute, like the situation timeline (11:55:40 is 11:55, never 11:56).
        assertEquals("11:55 am", DialText.clock(11f + 55f / 60f))
        assertEquals("11:55 am", DialText.clock(11f + 55f / 60f + 40f / 3600f))
        assertEquals("5:13 to 6:55 am", DialText.range(5f + 13f / 60f, 6f + 55f / 60f))
        assertEquals("11:40 am to 1:05 pm", DialText.range(11f + 40f / 60f, 13f + 5f / 60f))
    }

    @Test fun describeIsTheSpecSentence() {
        val s = spec(
            arcs = List(3) { arc("n$it", DialBand.NEEDS_YOU) } + List(3) { arc("w$it", DialBand.ON_ITS_WAY) } + List(9) { arc("s$it", DialBand.SETTLED) },
            fog = listOf(DialFog(5f + 13f / 60f, 6f + 55f / 60f)),
        )
        assertEquals("A18: the spoken sentence has no fog clause", "Day dial. Three things need you, three on their way, nine settled.", DialText.describe(s))
    }

    @Test fun describeSingularAndEmpty() {
        assertEquals("Day dial. One thing needs you, one on its way, none settled.",
            DialText.describe(spec(listOf(arc("a", DialBand.NEEDS_YOU), arc("b", DialBand.ON_ITS_WAY)))))
        assertEquals("Day dial. Nothing needs you, none on their way, none settled.", DialText.describe(spec()))
    }

    @Test fun mostlyFogIsHalfOrMoreOfTodaySoFar() {
        assertTrue(DialText.mostlyFog(spec(fog = listOf(DialFog(8.5f, 21f)), now = 21.23f)))
        assertFalse(DialText.mostlyFog(spec(fog = listOf(DialFog(5.2f, 6.9f)), now = 14.67f)))
        assertFalse(DialText.mostlyFog(spec(now = 0f)))
    }

    @Test fun fogIsNeverQuiet() {
        val fogged = spec(fog = listOf(DialFog(1f, 5f)))
        assertFalse(DialText.isEmptyAndObserved(fogged))
        assertFalse(DialText.headline(fogged).contains("Nothing is open"))
        assertEquals("A18: no confession, the plain count", DialText.NO_CLAIM_HEADLINE, DialText.headline(fogged))
        assertTrue(DialText.isEmptyAndObserved(spec()))
        assertEquals(DialText.EMPTY_HEADLINE, DialText.headline(spec()))
        // the spec's own words win
        assertEquals("Mostly fog today.", DialText.headline(spec(head = "Mostly fog today.")))
    }

    @Test fun detailLineStatesOnlyWhatTheArcRecords() {
        val line = DialText.detailLine(arc("a", DialBand.NEEDS_YOU).copy(partiallyObserved = true, continuesFromYesterday = true))
        assertTrue(line.startsWith("Began before today."))
        assertTrue(line.contains("Statement ready at 9:02 am.") || line.contains("Statement ready at 9:01 am."))
        assertTrue(line.contains("Activity at 1:15 pm."))
        assertFalse("A18: no fog clause", line.contains("fog"))
        listOf("awaiting", "calm", "peace", "streak", "score").forEach { assertFalse(it, line.lowercase().contains(it)) }
    }

    @Test fun listGroupsByBandAndKeepsSettledCollapsedUntilAsked() {
        val s = spec(listOf(arc("n", DialBand.NEEDS_YOU), arc("w", DialBand.ON_ITS_WAY), arc("s", DialBand.SETTLED)), head = "H")
        val ui = DialHomeUi(DioWorldUi(loaded = true), s)
        val closed = HomeItems.build(ui, VisibilityState.OBSERVING, settledShown = false).map { it.key }
        assertEquals(listOf("header", "notices", "stage", "awareness", "section:way", "row:w", "settled-toggle"), closed)
        assertTrue(HomeItems.build(ui, VisibilityState.OBSERVING, true).any { it is HomeItem.Row && it.arc.id == "s" })
    }

    @Test fun notObservingNeverReadsAsCalm() {
        val ui = DialHomeUi(DioWorldUi(loaded = true), spec())
        val blind = HomeItems.build(ui, VisibilityState.NO_ACCESS, false)
        val face = blind.filterIsInstance<HomeItem.Stage>().single().face
        assertEquals("0 active situations.", face.spoken)
        assertEquals("Active Situations", face.label)
        assertEquals(0, face.active)
        assertEquals(null, face.line)
        assertTrue(blind.any { it is HomeItem.Visibility })
        assertEquals("Riyo needs notification access", blind.filterIsInstance<HomeItem.Header>().single().notice)
        assertTrue(blind.filterIsInstance<HomeItem.Header>().single().tapAccess)
        // observing but the world is not provided (no counted gaps list): Riyo cannot vouch, so no calm claim either
        val noWorld = HomeItems.build(ui, VisibilityState.OBSERVING, false)
        assertEquals("0 active situations.", noWorld.filterIsInstance<HomeItem.Stage>().single().face.spoken)
        assertEquals(null, noWorld.filterIsInstance<HomeItem.Header>().single().notice)
        // control: observing, counted gaps provided and empty
        val ctl = DialHomeUi(DioWorldUi(loaded = true, now = NOW, world = com.riyo.app.domain.engine.dio.world.DioWorld(emptyList(), emptyList(), emptyList(), null, emptyList())), spec())
        val ok = HomeItems.build(ctl, VisibilityState.OBSERVING, false)
        assertEquals(com.riyo.app.ui.dio.dial.home.DioLookCopy.NOTHING, ok.filterIsInstance<HomeItem.Stage>().single().face.label)
        assertEquals(null, ok.filterIsInstance<HomeItem.Header>().single().notice)
    }

    private fun gapUi(vararg gaps: LongRange, fog: List<DialFog> = listOf(DialFog(1f, 5f))) = DialHomeUi(
        DioWorldUi(loaded = true, now = NOW, world = com.riyo.app.domain.engine.dio.world.DioWorld(emptyList(), emptyList(), emptyList(), null, gaps.toList())),
        spec(fog = fog),
    )

    @Test fun noGapEverRaisesABannerOrACard_onAnyGap() {
        val min = 60_000L
        val gaps = listOf(
            gapUi((NOW - 3_600_000L)..(NOW - 3_600_000L + 5 * min)), gapUi((NOW - 3_600_000L)..(NOW - 3_600_000L + 10 * min)), gapUi((NOW - 2 * min)..NOW),
        )
        gaps.forEach { g ->
            val items = HomeItems.build(g, VisibilityState.OBSERVING, false)
            assertFalse("no fog card exists any more", items.any { it.key == "fog" })
            assertFalse("observing: no access card", items.any { it is HomeItem.Visibility })
        }
    }

    @Test fun blindNowKeepsOnlyTheAccessAction_notAFogCard() {
        val short = gapUi((NOW - 3_600_000L)..(NOW - 3_600_000L + 5 * 60_000L))
        val items = HomeItems.build(short, VisibilityState.NO_ACCESS, false)
        assertTrue(items.any { it is HomeItem.Visibility })
        assertFalse(items.any { it.key == "fog" })
    }

    @Test fun unknownVisibility_hasNoActionCard() {
        val items = HomeItems.build(gapUi(), VisibilityState.UNKNOWN, false)
        assertFalse("UNKNOWN has no prompt", items.any { it is HomeItem.Visibility })
        assertEquals("0 active situations.", items.filterIsInstance<HomeItem.Stage>().single().face.spoken)
    }

    @Test fun bannersSitBelowTheDialAndTheFirstGroup() {
        val s = spec(listOf(arc("n", DialBand.NEEDS_YOU), arc("w", DialBand.ON_ITS_WAY)), fog = listOf(DialFog(1f, 5f)))
        val ui = DialHomeUi(DioWorldUi(loaded = true, now = NOW, world = com.riyo.app.domain.engine.dio.world.DioWorld(emptyList(), emptyList(), emptyList(), null, listOf((NOW - 2 * 60_000L)..NOW))), s)
        val keys = HomeItems.build(ui, VisibilityState.NO_ACCESS, false).map { it.key }
        assertEquals(listOf("header", "notices", "stage", "awareness", "visibility", "section:way", "row:w"), keys)
    }

    @Test fun stageWordingForAReachedButUndatedStage() {
        val zone = java.time.ZoneId.of("UTC")
        val undated = com.riyo.app.domain.engine.dio.world.DioStage("In transit", true, true, null)
        assertEquals("Not seen directly", com.riyo.app.ui.dio.dial.detail.DialStageText.whenText(undated, com.riyo.app.ui.dio.freeze.StageMark.CURRENT, NOW, zone))
        assertEquals("Not seen directly", com.riyo.app.ui.dio.dial.detail.DialStageText.whenText(undated.copy(current = false), com.riyo.app.ui.dio.freeze.StageMark.DONE, NOW, zone))
        assertEquals(null, com.riyo.app.ui.dio.dial.detail.DialStageText.whenText(undated.copy(reached = false, current = false), com.riyo.app.ui.dio.freeze.StageMark.AHEAD, NOW, zone))
    }

    @Test fun theOneScreenPageHasOnlyHeaderStageAwarenessAndChanges() {
        val s = spec(listOf(arc("n", DialBand.NEEDS_YOU), arc("w", DialBand.ON_ITS_WAY), arc("s", DialBand.SETTLED)), fog = listOf(DialFog(1f, 5f)))
        val ui = DialHomeUi(DioWorldUi(loaded = true, now = NOW, world = com.riyo.app.domain.engine.dio.world.DioWorld(emptyList(), emptyList(), emptyList(), null, listOf((NOW - 2 * 60_000L)..NOW))), s)
        val keys = HomeItems.build(ui, VisibilityState.NO_ACCESS, false, fit = true).map { it.key }
        assertEquals(listOf("header", "notices", "stage", "awareness"), keys)      // no banners, no on-its-way, no settled: the header chip is only the access action
        assertTrue(HomeItems.build(ui, VisibilityState.NO_ACCESS, false, fit = true).filterIsInstance<HomeItem.Header>().single().tapAccess)
    }

    private companion object { const val NOW = 1_760_000_000_000L }
}
