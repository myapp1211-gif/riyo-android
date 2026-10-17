package com.riyo.app.ui.dio.dial

import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialFog
import com.riyo.app.domain.engine.dio.dial.DialMoment
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.dial.DialTone

/**
 * SAMPLE dial specs for previews, the debug gallery and tests ONLY. They are invented values (the mockup's day) and must
 * never be shown to a user as real data; every title says "Sample".
 */
object DialSamples {
    const val LABEL = "Sample values for previews and tests, not real data"

    private fun arc(
        id: String, band: DialBand, lane: Int, from: Float, to: Float, tone: DialTone,
        moments: List<Float> = emptyList(), ahead: List<Float> = emptyList(), due: Float? = null,
        fromYesterday: Boolean = false, partial: Boolean = false, status: String = "Sample status",
    ) = DialArc(
        id = id, title = "Sample $id", band = band, lane = lane, fromHour = from, continuesFromYesterday = fromYesterday,
        toHour = to, dueHour = due, moments = moments.map { DialMoment(it) }, aheadMoments = ahead.map { DialMoment(it) },
        statusLine = status, tone = tone, partiallyObserved = partial,
    )

    /** The mockup's day: now 14:40, last look 13:55, fog 5:13-6:55, 3 need you, 3 on their way, 3 settled, one due dot ahead. */
    fun restDay(): DialSpec {
        val now = 14.667f
        return DialSpec(
            dayStartMillis = 0L, nowHour = now, lastLookedHour = 13.917f,
            fog = listOf(DialFog(5.217f, 6.917f)),
            arcs = listOf(
                arc("n1", DialBand.NEEDS_YOU, 0, 9.03f, now, DialTone.AMBER, moments = listOf(9.03f, 13.25f), due = 23.98f),
                arc("n2", DialBand.NEEDS_YOU, 1, 12.83f, now, DialTone.CORAL, moments = listOf(12.83f, 13.33f, 14.08f, 14.52f)),
                arc("n3", DialBand.NEEDS_YOU, 2, 11.08f, now, DialTone.TEAL, moments = listOf(11.08f, 13.17f, 14.03f), ahead = listOf(16.5f)),
                arc("w1", DialBand.ON_ITS_WAY, 0, 0f, now, DialTone.TEAL, moments = listOf(10.33f), fromYesterday = true),
                arc("w2", DialBand.ON_ITS_WAY, 1, 7.5f, now, DialTone.TEAL, moments = listOf(7.5f, 13.67f), ahead = listOf(18.17f)),
                arc("w3", DialBand.ON_ITS_WAY, 2, 8.08f, now, DialTone.TEAL, moments = listOf(8.08f)),
                arc("s1", DialBand.SETTLED, 0, 9.5f, 9.87f, DialTone.SAND),
                arc("s2", DialBand.SETTLED, 1, 11.67f, 12.17f, DialTone.SAND),
                arc("s3", DialBand.SETTLED, 2, 10.0f, 10.06f, DialTone.SAND),
            ),
            headline = "Sample: three things need you.", subline = "Sample: Riyo saw your whole day except 5:13 to 6:55 am.",
        )
    }

    /** Mostly fog: fog 8:29-21:00, now 21:14, two open arcs. */
    fun fogDay(): DialSpec {
        val now = 21.233f
        return DialSpec(
            dayStartMillis = 0L, nowHour = now, lastLookedHour = null,
            fog = listOf(DialFog(8.48f, 21.0f)),
            arcs = listOf(
                arc("f1", DialBand.NEEDS_YOU, 0, 21.08f, now, DialTone.CORAL, moments = listOf(21.08f)),
                arc("f2", DialBand.ON_ITS_WAY, 0, 21.05f, now, DialTone.TEAL, partial = true),
            ),
            headline = "Sample: mostly fog today.", subline = "Sample: Riyo could not see 8:29 am to 9:00 pm.",
        )
    }

    /** Nothing to draw: no arcs, no fog. */
    fun emptyDay(): DialSpec = DialSpec(0L, 12.5f, null, emptyList(), emptyList(), "Sample: nothing yet.", "")

    /** Eight arcs in one band (lane scaling). */
    fun crowdedDay(): DialSpec {
        val now = 15.0f
        val tones = listOf(DialTone.AMBER, DialTone.CORAL, DialTone.TEAL, DialTone.SAND)
        return DialSpec(
            dayStartMillis = 0L, nowHour = now, lastLookedHour = 12f, fog = emptyList(),
            arcs = (0 until 8).map { i ->
                arc("c$i", DialBand.NEEDS_YOU, i, 3f + i * 1.1f, now, tones[i % 4], moments = listOf(3f + i * 1.1f))
            },
            headline = "Sample: eight things.", subline = "",
        )
    }

    /** Name to spec, in gallery order. */
    fun all(): List<Pair<String, DialSpec>> =
        listOf("restDay" to restDay(), "fogDay" to fogDay(), "emptyDay" to emptyDay(), "crowdedDay" to crowdedDay())
}
