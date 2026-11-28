package com.riyo.app.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Look 2 (the owner's Look 2 approval line, LOOK2_APPROVAL_LINE_PASTED.txt, sha256
 * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463: "the icons of section 4.2, with the preview's Lucide
 * licence file (ISC and Feather MIT) shipped verbatim"; Look 2 plan R5, N-4). Lucide icons (ISC,
 * assets/licenses/Lucide-ISC.txt), drawn exactly as the design preview's builder draws them (897ea51, Icons.kt:15-31): a 24 x 24
 * viewport, stroke 1.75, round caps and joins, no fill, tinted by the caller. The 23 paths below are the preview's Icons.kt:34-96
 * character for character (Look2IconsTest); `Network` is the designers' three-round-node variant. No other path is in the app:
 * the two tile-row icons (user-round, calendar-check) wait for the owner's own Lio top navigation build line. Bundled; nothing
 * is fetched.
 */
object RiyoLucide {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    // The bar set the owner chose (image 73, 26 Nov): bell-ring, focus, sun, house, wallet, users, network.
    val BellRing = icon(
        "bell-ring",
        "M10.268 21a2 2 0 0 0 3.464 0",
        "M22 8c0-2.3-.8-4.3-2-6",
        "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326",
        "M4 2C2.8 3.7 2 5.7 2 8",
    )
    val Focus = icon(
        "focus",
        circle(12f, 12f, 3f),
        "M3 7V5a2 2 0 0 1 2-2h2",
        "M17 3h2a2 2 0 0 1 2 2v2",
        "M21 17v2a2 2 0 0 1-2 2h-2",
        "M7 21H5a2 2 0 0 1-2-2v-2",
    )
    val Sun = icon(
        "sun",
        circle(12f, 12f, 4f),
        "M12 2v2", "M12 20v2", "M4.93 4.93l1.41 1.41", "M17.66 17.66l1.41 1.41",
        "M2 12h2", "M20 12h2", "M6.34 17.66l-1.41 1.41", "M19.07 4.93l-1.41 1.41",
    )
    // Drawn as image 73 shows it: three round nodes (Rio's icons_lucide.py "network").
    val Network = icon(
        "network",
        circle(12f, 5f, 3f),
        circle(5f, 19f, 3f),
        circle(19f, 19f, 3f),
        "M12 8v4",
        "M5 16v-2a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v2",
    )
    val House = icon(
        "house",
        "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
        "M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
    )
    val Wallet = icon(
        "wallet",
        "M19 7V4a1 1 0 0 0-1-1H5a2 2 0 0 0 0 4h15a1 1 0 0 1 1 1v4h-3a2 2 0 0 0 0 4h3a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1",
        "M3 5v14a2 2 0 0 0 2 2h15a1 1 0 0 0 1-1v-4",
    )
    val Users = icon(
        "users",
        "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2",
        circle(9f, 7f, 4f),
        "M22 21v-2a4 4 0 0 0-3-3.87",
        "M16 3.13a4 4 0 0 1 0 7.75",
    )
    val Info = icon("info", circle(12f, 12f, 10f), "M12 16v-4", "M12 8h.01")
    val ChevronLeft = icon("chevron-left", "M15 18l-6-6l6-6")
    val X = icon("x", "M18 6L6 18", "M6 6l12 12")
    val ListIcon = icon("list", "M3 12h.01", "M3 18h.01", "M3 6h.01", "M8 12h13", "M8 18h13", "M8 6h13")
    val ArrowLeft = icon("arrow-left", "M12 19l-7-7l7-7", "M19 12H5")
    val ChevronRight = icon("chevron-right", "M9 18l6-6l-6-6")
    val Plus = icon("plus", "M5 12h14", "M12 5v14")
    val Search = icon("search", circle(11f, 11f, 8f), "M21 21l-4.3-4.3")
    val Check = icon("check", "M20 6L9 17l-5-5")
    val Pencil = icon("pencil", "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z", "M15 5l4 4")
    val Trash = icon("trash-2", "M3 6h18", "M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6", "M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2", "M10 11v6", "M14 11v6")
    val Star = icon("star", "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z")
    val Image = icon("image", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", circle(9f, 9f, 2f), "M21 15l-3.086-3.086a2 2 0 0 0-2.828 0L6 21")
    val Construction = icon("hammer", "M15 12l-8.373 8.373a1 1 0 1 1-3-3L12 9", "M18 15l4-4", "M21.5 11.5l-1.914-1.914A2 2 0 0 1 19 8.172V7l-2.26-2.26a6 6 0 0 0-4.202-1.756L9 2.96l.92.82A6.18 6.18 0 0 1 12 8.4V10l2 2h1.172a2 2 0 0 1 1.414.586L18.5 14.5")
    val ArrowRight = icon("arrow-right", "M5 12h14", "M12 5l7 7l-7 7")
    val FileText = icon("file-text", "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z", "M14 2v4a2 2 0 0 0 2 2h4", "M10 9H8", "M16 13H8", "M16 17H8")
}
