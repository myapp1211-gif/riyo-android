package com.riyo.app.ui.lio

import com.riyo.app.ui.design.Layer
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.design.Role

/**
 * v1.1 Moments bundle: its line icons, drawn like [LioIcons] (24-unit grid, round caps, one 1.75 stroke). Kept in their own
 * file so LioLook.kt stays exactly as recorded at the Look 2 tip.
 */
internal object MomentIcons {
    private fun line(name: String, vararg d: String) = RiyoGlyph("lio.$name", d.map { Layer(Role.LINE, it, 1.75f) })

    /** Send a postcard (a paper plane). */
    val Send = line("send", "M20.5 3.5L3.5 10.5L10.5 13.5L13.5 20.5Z", "M20.5 3.5L10.5 13.5")
    /** A Moment's photo (a frame, a hill, the sun). */
    val Photo = line("photo", "M5 4.5H19A1.5 1.5 0 0 1 20.5 6V18A1.5 1.5 0 0 1 19 19.5H5A1.5 1.5 0 0 1 3.5 18V6A1.5 1.5 0 0 1 5 4.5Z",
        "M3.5 16L8.5 11L13 15.5L15.5 13L20.5 18", circle(15.5f, 8.5f, 1.6f))

    /** Contract v2.3 #53: record a voice note (a microphone). */
    val Mic = line("mic", "M12 3.5A3 3 0 0 1 15 6.5V11.5A3 3 0 0 1 9 11.5V6.5A3 3 0 0 1 12 3.5Z", "M6 11A6 6 0 0 0 18 11", "M12 17V20.5")
    /** Contract v2.3 #53: play a voice note. */
    val Play = line("play", "M8 5.5L18.5 12L8 18.5Z")

    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"
}
