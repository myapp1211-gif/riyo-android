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
}
