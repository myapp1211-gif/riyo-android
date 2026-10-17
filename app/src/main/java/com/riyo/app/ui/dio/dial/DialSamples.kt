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

    /**
     * A realistic busy day (SAMPLE): now 15:25, last look 14:10, fog 3:10-4:05 and 11:50-12:20. A bill open since 6:30 with
     * a due time of 23:59, a conversation with two bursts, a delivery moving since yesterday, a flight with an ahead moment
     * tonight, a code that arrived five minutes ago, and four settled items through the morning.
     */
    fun spreadDay(): DialSpec {
        val now = 15.417f
        return DialSpec(
            dayStartMillis = 0L, nowHour = now, lastLookedHour = 14.167f,
            fog = listOf(DialFog(3.167f, 4.083f), DialFog(11.833f, 12.333f)),
            arcs = listOf(
                arc("bill", DialBand.NEEDS_YOU, 0, 6.5f, now, DialTone.AMBER, moments = listOf(6.5f, 13.0f), due = 23.983f),
                arc("talk", DialBand.NEEDS_YOU, 1, 9.167f, now, DialTone.CORAL,
                    moments = listOf(9.167f, 9.25f, 9.4f, 9.667f, 13.0f, 13.1f, 13.4f, 13.75f, 14.0f, 14.5f)),
                arc("code", DialBand.NEEDS_YOU, 2, 15.333f, now, DialTone.TEAL, moments = listOf(15.333f)),
                arc("parcel", DialBand.ON_ITS_WAY, 0, 0f, now, DialTone.TEAL, moments = listOf(10.333f, 14.9f), fromYesterday = true),
                arc("flight", DialBand.ON_ITS_WAY, 1, 7.9f, now, DialTone.TEAL, moments = listOf(7.9f, 13.667f), ahead = listOf(20.5f)),
                arc("order", DialBand.ON_ITS_WAY, 2, 8.5f, now, DialTone.TEAL, moments = listOf(8.5f)),
                arc("d1", DialBand.SETTLED, 0, 6.8f, 7.1f, DialTone.SAND),
                arc("d2", DialBand.SETTLED, 0, 8.0f, 8.75f, DialTone.SAND),
                arc("d3", DialBand.SETTLED, 0, 9.9f, 10.1f, DialTone.SAND),
                arc("d4", DialBand.SETTLED, 0, 11.2f, 11.75f, DialTone.SAND),
            ),
            headline = "Sample: three things need you.", subline = "Sample: Riyo could not see two short gaps.",
        )
    }

    /** Name to spec, in gallery order. */
    fun all(): List<Pair<String, DialSpec>> =
        listOf("spreadDay" to spreadDay(), "restDay" to restDay(), "fogDay" to fogDay(), "emptyDay" to emptyDay(), "crowdedDay" to crowdedDay())
}
