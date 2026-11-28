package com.riyo.app.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.theme.RiyoIconSize
import com.riyo.app.ui.theme.RiyoRadius
import com.riyo.app.ui.theme.RiyoTheme

/*
 * The Riyo icon family (Phase 3D; docs/RIYO_ICON_SYSTEM.md). Hand-authored on a 24-unit grid in the
 * reference board's language: soft rounded forms, one base colour, a darker shade, a light highlight
 * and cream details, slightly dimensional. Vector only.
 *
 * Two renderings from the same glyph:
 *  - RiyoIcon(...)      full colour (Spaces, navigation, tiles, hero moments), themed per light/dark;
 *  - glyph.vector       a duotone ImageVector for Material's Icon() (inline 18–20dp), tinted by context.
 */

enum class Role { BASE, SHADE, HIGHLIGHT, DETAIL, BASE_STROKE, DETAIL_STROKE, LINE, DOT, FAINT_LINE }

class Layer(val role: Role, val d: String, val width: Float = 1.8f)

class RiyoGlyph(val name: String, val layers: List<Layer>) {
    /** Duotone for Icon(): shapes at low alpha, lines and details solid. */
    val vector: ImageVector by lazy {
        val b = ImageVector.Builder(name = "riyo.$name", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        layers.forEach { l ->
            val nodes = addPathNodes(l.d)
            when (l.role) {
                Role.BASE -> b.addPath(nodes, fill = SolidColor(Color.Black), fillAlpha = 0.30f)
                Role.SHADE -> b.addPath(nodes, fill = SolidColor(Color.Black), fillAlpha = 0.50f)
                Role.HIGHLIGHT -> Unit
                Role.DETAIL, Role.DOT -> b.addPath(nodes, fill = SolidColor(Color.Black), fillAlpha = 1f)
                Role.BASE_STROKE -> b.addPath(nodes, stroke = SolidColor(Color.Black), strokeAlpha = 0.45f, strokeLineWidth = l.width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                Role.DETAIL_STROKE, Role.LINE -> b.addPath(nodes, stroke = SolidColor(Color.Black), strokeLineWidth = l.width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                Role.FAINT_LINE -> b.addPath(nodes, stroke = SolidColor(Color.Black), strokeAlpha = 0.6f, strokeLineWidth = l.width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        b.build()
    }

    internal val paths: List<Pair<Layer, Path>> by lazy { layers.map { it to PathParser().parsePathString(it.d).toPath() } }
}

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"
private fun g(name: String, vararg l: Layer) = RiyoGlyph(name, l.toList())
private fun B(d: String) = Layer(Role.BASE, d)
private fun S(d: String) = Layer(Role.SHADE, d)
private fun H(d: String) = Layer(Role.HIGHLIGHT, d)
private fun D(d: String) = Layer(Role.DETAIL, d)
private fun BK(d: String, w: Float = 1.8f) = Layer(Role.BASE_STROKE, d, w)
private fun DK(d: String, w: Float = 1.8f) = Layer(Role.DETAIL_STROKE, d, w)
private fun L(d: String, w: Float = 1.9f) = Layer(Role.LINE, d, w)
private fun DOT(d: String) = Layer(Role.DOT, d)

// Gate 8: the approved world signs (docs/design/home-valley/icons.png, "Signs that mean something", 6 Oct 2026).
// One line, round ends, no fills; parts drawn at 50–70% opacity in the reference are FAINT_LINE.
private const val SIGN = 1.5f
private fun W(d: String) = Layer(Role.LINE, d, SIGN)
private fun F(d: String) = Layer(Role.FAINT_LINE, d, SIGN)
private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) = "M${cx - rx} ${cy}A$rx $ry 0 1 0 ${cx + rx} ${cy}A$rx $ry 0 1 0 ${cx - rx} ${cy}Z"

private const val PEBBLE = "M12 3C17.3 3 21 6.7 21 12S17.3 21 12 21 3 17.3 3 12 6.7 3 12 3Z"
private const val PEBBLE_TOP = "M3.4 10C4.3 5.9 7.7 3 12 3S19.7 5.9 20.6 10Z"
private const val SQUARE = "M7.5 3.5H16.5C18.7 3.5 20.5 5.3 20.5 7.5V16.5C20.5 18.7 18.7 20.5 16.5 20.5H7.5C5.3 20.5 3.5 18.7 3.5 16.5V7.5C3.5 5.3 5.3 3.5 7.5 3.5Z"
private const val SQUARE_TOP = "M7.5 3.5H16.5C18.7 3.5 20.5 5.3 20.5 7.5V10.5H3.5V7.5C3.5 5.3 5.3 3.5 7.5 3.5Z"
private const val ARCH = "M12 3C16.4 3 20 6.7 20 11.3V17C20 19.2 18.2 21 16 21H8C5.8 21 4 19.2 4 17V11.3C4 6.7 7.6 3 12 3Z"
private const val PERSON_HEAD = "M12 4.3A3.2 3.2 0 1 0 12 10.7A3.2 3.2 0 1 0 12 4.3Z"
private const val PERSON_BODY = "M12 12C16.2 12 19 15 19 18.3C19 19.2 18.2 20 17.3 20H6.7C5.8 20 5 19.2 5 18.3C5 15 7.8 12 12 12Z"
private const val BELL = "M12 3.5C15.3 3.5 18 6.2 18 9.5V13.5L19.5 16.2C19.9 16.9 19.4 17.8 18.6 17.8H5.4C4.6 17.8 4.1 16.9 4.5 16.2L6 13.5V9.5C6 6.2 8.7 3.5 12 3.5Z"
private const val BELL_CLAPPER = "M9.5 19C10 20.1 10.9 20.7 12 20.7S14 20.1 14.5 19Z"
private const val EYE = "M2.8 12C4.8 8.2 8.2 6 12 6S19.2 8.2 21.2 12C19.2 15.8 15.8 18 12 18S4.8 15.8 2.8 12Z"

/** Every glyph Riyo draws. Names describe meaning, not shape. */
object RiyoGlyphs {
    // ---- navigation
    // Gate 8: the approved world signs (meaning, not category). The code names stay; the user sees Dio, Fio, Tio.
    /** Home, the open door: a doorway open onto the sun. Home isn't a feed; it's the way out of your phone and into your day. */
    val Home = g("home", W("M5.5 21V11.5a6.5 6.5 0 0 1 13 0V21"), W("M3 21h18"), W(circle(12f, 14f, 2.4f)), W("M8 18.2c1.3-.7 2.6-.7 4 0s2.7.7 4 0"))
    /** Dio, one leaf: many veins, one stem. Every area of your life grows from the same life. */
    val Spaces = g("spaces",
        W("M12 2.8c4.6 3 6.9 6.6 6.9 10.1 0 4.3-3 7.3-6.9 8.3-3.9-1-6.9-4-6.9-8.3 0-3.5 2.3-7.1 6.9-10.1z"),
        W("M12 6.5V21.2M12 10.6 9.2 8.6M12 10.6l2.8-2M12 14.2 8.6 11.9M12 14.2l3.4-2.3M12 17.7l-2.9-2M12 17.7l2.9-2"))
    /** Fio, the still reflection: the sun and its reflection in still water. A mirror of your attention, not a judge. */
    val Srio = g("srio", W("M3 13.5h18"), W("M7.4 13.5a4.6 4.6 0 0 1 9.2 0"), F("M8.6 16.2h6.8M10.2 18.6h3.6"),
        W("M12 4.2V6M6.1 6.8l1.2 1.2M17.9 6.8l-1.2 1.2"))
    /** Mio, a coin into still water: money moves, and the ripples settle. Never a score of your spending. */
    val Mio = g("mio", W(circle(12f, 7f, 3.2f)), W("M12 5.6v2.8"), W(ellipse(12f, 17f, 8.5f, 2.4f)), F(ellipse(12f, 17f, 4.2f, 1.1f)), F("M12 11.6v1.6"))
    val Settings = g("settings", B(SQUARE), H(SQUARE_TOP), DK("M7.5 9H16.5", 1.6f), DK("M7.5 15H16.5", 1.6f),
        D(circle(10f, 9f, 2.1f)), D(circle(14.5f, 15f, 2.1f)))
    /** Lio, cupped hands, a small light: real-life moments are held, not captured. Lio keeps only what you choose to keep. */
    val Lio = g("lio", W("M3.8 12.5c0 4.4 3.7 7.7 8.2 7.7s8.2-3.3 8.2-7.7"), W("M3.8 12.5c1.6-.1 3.1.6 4 1.9M20.2 12.5c-1.6-.1-3.1.6-4 1.9"),
        W("M12 6.2c1.3 1.6 1.9 2.7 1.9 3.7a1.9 1.9 0 0 1-3.8 0c0-1 .6-2.1 1.9-3.7z"), F("M12 3v1.2M8.3 4.5l.7.9M15.7 4.5l-.7.9"))
    /** Tio, roots answer branches: what grows above the ground and what holds below. All of you, together, over time. */
    val Tree = g("tree", W("M12 3.2c-3.2 0-5.4 2.2-5.4 4.8 0 2.5 2.4 4.1 5.4 4.1s5.4-1.6 5.4-4.1c0-2.6-2.2-4.8-5.4-4.8z"),
        W("M12 12.1V16M3.5 16h17"), F("M12 16v4.8M12 16.6l-3.3 3.6M12 16.6l3.3 3.6"))

    // ---- Spaces
    val Work = g("work", B("M4 9.5C4 8.1 5.1 7 6.5 7H17.5C18.9 7 20 8.1 20 9.5V17.5C20 18.9 18.9 20 17.5 20H6.5C5.1 20 4 18.9 4 17.5Z"),
        BK("M9 7V6C9 5.2 9.7 4.5 10.5 4.5H13.5C14.3 4.5 15 5.2 15 6V7"),
        H("M4 9.5C4 8.1 5.1 7 6.5 7H17.5C18.9 7 20 8.1 20 9.5V12.5H4Z"), D("M10.8 11.6H13.2V14.2H10.8Z"))
    val Personal = g("personal", B(PERSON_HEAD), B(PERSON_BODY), H("M9.3 6.5A2.7 2.7 0 0 1 12 4.3V6.5Z"),
        D("M12 14.3C13.9 14.3 15.2 15.7 15.2 17.5C13.3 17.5 12 16.2 12 14.3Z"))
    val Money = g("money", B("M4 8.5C4 7.1 5.1 6 6.5 6H17.5C18.9 6 20 7.1 20 8.5V17C20 18.7 18.7 20 17 20H7C5.3 20 4 18.7 4 17Z"),
        H("M4 8.5C4 7.1 5.1 6 6.5 6H17.5C18.9 6 20 7.1 20 8.5V9.8H4Z"),
        S("M14.5 10.5H20V16H14.5C13 16 11.8 14.8 11.8 13.25S13 10.5 14.5 10.5Z"), D(circle(14.8f, 13.25f, 1.3f)))
    val Bank = g("bank", B("M12 3.5L20 7.8V9H4V7.8Z"), B("M4 18H20V20.5H4Z"),
        S("M6 10.5H8.5V16.5H6Z"), S("M10.75 10.5H13.25V16.5H10.75Z"), S("M15.5 10.5H18V16.5H15.5Z"), D(circle(12f, 6.9f, 1.1f)))
    val Shopping = g("shopping", B("M5 9C5 8.2 5.7 7.5 6.5 7.5H17.5C18.3 7.5 19 8.2 19 9L18.2 18.3C18.1 19.3 17.2 20 16.2 20H7.8C6.8 20 5.9 19.3 5.8 18.3Z"),
        H("M5 9C5 8.2 5.7 7.5 6.5 7.5H17.5C18.3 7.5 19 8.2 19 9L18.8 11.5H5.2Z"), BK("M9 10V7.2C9 5.4 10.3 4 12 4S15 5.4 15 7.2V10"))
    val Entertainment = g("entertainment", B(SQUARE), H(SQUARE_TOP),
        D("M10 8.9C10 8.1 10.9 7.7 11.5 8.1L15.5 11.1C16 11.5 16 12.5 15.5 12.9L11.5 15.9C10.9 16.3 10 15.9 10 15.1Z"))
    val Travel = g("travel", B("M20.5 3.5C21.3 4.3 20.9 5.9 19.9 6.9L16.5 10.3L18.6 18.1C18.7 18.5 18.6 18.9 18.3 19.2L17.6 19.9C17.2 20.3 16.5 20.2 16.2 19.7L12.6 14.2L9.6 17.2L9.9 19.3C9.9 19.6 9.8 19.9 9.6 20.1L9.2 20.5C8.8 20.9 8.1 20.8 7.8 20.3L6.3 17.7L3.7 16.2C3.2 15.9 3.1 15.2 3.5 14.8L3.9 14.4C4.1 14.2 4.4 14.1 4.7 14.1L6.8 14.4L9.8 11.4L4.3 7.8C3.8 7.5 3.7 6.8 4.1 6.4L4.8 5.7C5.1 5.4 5.5 5.3 5.9 5.4L13.7 7.5L17.1 4.1C18.1 3.1 19.7 2.7 20.5 3.5Z"),
        H("M17.1 4.1C18.1 3.1 19.7 2.7 20.5 3.5L13.7 10.3L13.7 7.5Z"))
    /** A car, for rides. */
    val Ride = g("ride", B("M5.5 11.2L7.2 7.1C7.6 6.2 8.5 5.6 9.5 5.6H14.5C15.5 5.6 16.4 6.2 16.8 7.1L18.5 11.2C19.6 11.6 20.5 12.6 20.5 13.9V16.5C20.5 17.3 19.8 18 19 18H5C4.2 18 3.5 17.3 3.5 16.5V13.9C3.5 12.6 4.4 11.6 5.5 11.2Z"),
        H("M7.2 7.1C7.6 6.2 8.5 5.6 9.5 5.6H14.5C15.5 5.6 16.4 6.2 16.8 7.1L18.2 10.5H5.8Z"), S("M4.5 18H8V19.5C8 20 7.6 20.5 7 20.5H5.5C5 20.5 4.5 20 4.5 19.5Z"),
        S("M16 18H19.5V19.5C19.5 20 19 20.5 18.5 20.5H17C16.4 20.5 16 20 16 19.5Z"), D(circle(7.3f, 14.4f, 1.3f)), D(circle(16.7f, 14.4f, 1.3f)))
    val Delivery = g("delivery", B("M4 8L12 4L20 8V16L12 20L4 16Z"), S("M12 12L20 8V16L12 20Z"), H("M4 8L12 4L20 8L12 12Z"),
        DK("M8 6L16 10", 1.4f))
    val Social = g("social", B(circle(9f, 8f, 3f)), B("M9 12.5C12.3 12.5 14.5 14.8 14.5 17.6C14.5 18.9 13.9 19.5 12.8 19.5H5.2C4.1 19.5 3.5 18.9 3.5 17.6C3.5 14.8 5.7 12.5 9 12.5Z"),
        S(circle(16.2f, 8.8f, 2.5f)), S("M15.4 13C18.4 13 20.5 15 20.5 17.5C20.5 18.6 20 19.2 19 19.2H16.4C16.1 15.9 15.2 14.1 13.9 13.2C14.4 13.1 14.9 13 15.4 13Z"))
    val Calendar = g("calendar", B("M4 7.5C4 6.1 5.1 5 6.5 5H17.5C18.9 5 20 6.1 20 7.5V17.5C20 18.9 18.9 20 17.5 20H6.5C5.1 20 4 18.9 4 17.5Z"),
        S("M4 7.5C4 6.1 5.1 5 6.5 5H17.5C18.9 5 20 6.1 20 7.5V9.5H4Z"), BK("M8.5 3.5V6.5"), BK("M15.5 3.5V6.5"),
        D(circle(8.5f, 13f, 1.2f)), D(circle(12f, 13f, 1.2f)), D(circle(15.5f, 13f, 1.2f)), D(circle(8.5f, 16.5f, 1.2f)))
    val News = g("news", B("M5 5.5C5 4.7 5.7 4 6.5 4H15.5C16.3 4 17 4.7 17 5.5V18C17 19.1 17.9 20 19 20H7C5.9 20 5 19.1 5 18Z"),
        S("M17 9H19C19.6 9 20 9.4 20 10V18.5C20 19.3 19.4 20 18.5 20C17.7 20 17 19.3 17 18.5Z"),
        DK("M8 8H14", 1.4f), DK("M8 11.5H14", 1.4f), DK("M8 15H12", 1.4f))
    val Health = g("health", B("M12 20C12 20 4 15.3 4 9.6C4 7 6 5 8.5 5C10 5 11.3 5.8 12 7C12.7 5.8 14 5 15.5 5C18 5 20 7 20 9.6C20 15.3 12 20 12 20Z"),
        H("M4.1 8.8C4.4 6.6 6.3 5 8.5 5C10 5 11.3 5.8 12 7V8.8Z"), DK("M7 11.5H9.5L10.8 9L12.8 14L14.2 11.5H17", 1.5f))
    val Learning = g("learning", B("M3.5 6.5C3.5 5.7 4.2 5 5 5C7.8 5 10.2 5.8 11.5 7V19.5C10.2 18.3 7.8 17.5 5 17.5C4.2 17.5 3.5 16.8 3.5 16Z"),
        S("M20.5 6.5C20.5 5.7 19.8 5 19 5C16.2 5 13.8 5.8 12.5 7V19.5C13.8 18.3 16.2 17.5 19 17.5C19.8 17.5 20.5 16.8 20.5 16Z"))
    val Family = g("family", B(ARCH), H("M4 11.3C4 6.7 7.6 3 12 3S20 6.7 20 11.3Z"),
        D("M12 17C12 17 8.8 15.1 8.8 12.8C8.8 11.8 9.6 11 10.6 11C11.2 11 11.7 11.3 12 11.8C12.3 11.3 12.8 11 13.4 11C14.4 11 15.2 11.8 15.2 12.8C15.2 15.1 12 17 12 17Z"))
    val Other = g("other", B(PEBBLE), H(PEBBLE_TOP), D(circle(8f, 12f, 1.4f)), D(circle(12f, 12f, 1.4f)), D(circle(16f, 12f, 1.4f)))

    // ---- attention & behaviour
    val Important = g("important", B(PEBBLE), H(PEBBLE_TOP),
        D("M10.8 7.5C10.8 6.8 11.3 6.3 12 6.3S13.2 6.8 13.2 7.5V12.5C13.2 13.2 12.7 13.7 12 13.7S10.8 13.2 10.8 12.5Z"), D(circle(12f, 16.6f, 1.3f)))
    val Safety = g("safety", B("M12 3L19 5.8V11.2C19 15.6 16 19.4 12 21C8 19.4 5 15.6 5 11.2V5.8Z"), S("M12 3L19 5.8V11.2C19 15.6 16 19.4 12 21Z"),
        DK("M9 12L11.2 14.2L15.2 10"))
    val Handled = g("handled", B(PEBBLE), H(PEBBLE_TOP), DK("M8 12.3L10.8 15L16 9.5", 2f))
    val NotImportant = g("not_important", B(PEBBLE), H(PEBBLE_TOP), DK("M8 12H16", 2f))
    val MoreLikeThis = g("more_like_this", B(PEBBLE), H(PEBBLE_TOP), DK("M12 8V16", 2f), DK("M8 12H16", 2f))
    val Later = g("later", B(PEBBLE), H(PEBBLE_TOP), DK("M12 7.5V12L15 14"))
    val History = g("history", B(PEBBLE), H(PEBBLE_TOP), DK("M12 7.5V12H15.5"), DOT(circle(12f, 12f, 1.2f)))
    val Notification = g("notification", B(BELL), H("M6 9.5C6 6.2 8.7 3.5 12 3.5S18 6.2 18 9.5Z"), S(BELL_CLAPPER))
    val Quiet = g("quiet", B(BELL), S(BELL_CLAPPER), DK("M5 5L19 19", 2f))
    val Thread = g("thread", B("M4 7C4 5.3 5.3 4 7 4H17C18.7 4 20 5.3 20 7V13.5C20 15.2 18.7 16.5 17 16.5H10.5L6.6 19.6C6 20.1 5.2 19.7 5.2 18.9V16.2C4.5 15.6 4 14.6 4 13.5Z"),
        H("M4 7C4 5.3 5.3 4 7 4H17C18.7 4 20 5.3 20 7V8.5H4Z"), D(circle(8.5f, 10.3f, 1.2f)), D(circle(12f, 10.3f, 1.2f)), D(circle(15.5f, 10.3f, 1.2f)))
    val Privacy = g("privacy", B("M5 11.5C5 10.4 5.9 9.5 7 9.5H17C18.1 9.5 19 10.4 19 11.5V18C19 19.1 18.1 20 17 20H7C5.9 20 5 19.1 5 18Z"),
        BK("M8 9.5V7.5C8 5.3 9.8 3.5 12 3.5S16 5.3 16 7.5V9.5"), H("M5 11.5C5 10.4 5.9 9.5 7 9.5H17C18.1 9.5 19 10.4 19 11.5V13H5Z"),
        D(circle(12f, 14f, 1.5f)), D("M11.3 14.5H12.7V17H11.3Z"))
    val Insight = g("insight", B("M12 3C15.6 3 18.5 5.8 18.5 9.3C18.5 11.6 17.3 13.5 15.5 14.6V16.2C15.5 16.9 14.9 17.5 14.2 17.5H9.8C9.1 17.5 8.5 16.9 8.5 16.2V14.6C6.7 13.5 5.5 11.6 5.5 9.3C5.5 5.8 8.4 3 12 3Z"),
        S("M9.5 18.5H14.5V19.5C14.5 20.3 13.8 21 13 21H11C10.2 21 9.5 20.3 9.5 19.5Z"), DK("M9 8.3C9.3 6.9 10.4 5.9 11.8 5.6", 1.4f))
    val Pattern = g("pattern", B(SQUARE), H(SQUARE_TOP), DK("M6.5 15L9.5 10.5L12.5 13.5L17.5 8"), D(circle(17.5f, 8f, 1.4f)))
    val Experiment = g("experiment", B("M9.5 3.5H14.5V8.8L19 17.3C19.7 18.6 18.8 20 17.3 20H6.7C5.2 20 4.3 18.6 5 17.3L9.5 8.8Z"),
        S("M7 14.5H17L19 17.3C19.7 18.6 18.8 20 17.3 20H6.7C5.2 20 4.3 18.6 5 17.3Z"), D(circle(10.5f, 17f, 1f)), D(circle(13.5f, 16.3f, 0.8f)))
    val Trend = g("trend", B(SQUARE), H(SQUARE_TOP), DK("M6.5 15.5L10 11.5L12.8 14L17.5 8.5"), DK("M14.5 8.5H17.5V11.5"))
    val Phone = g("phone", B("M8 3H16C17.1 3 18 3.9 18 5V19C18 20.1 17.1 21 16 21H8C6.9 21 6 20.1 6 19V5C6 3.9 6.9 3 8 3Z"),
        S("M7.8 5.3H16.2V16.2H7.8Z"), DK("M10.5 18.6H13.5", 1.4f))
    val Offline = g("offline", B("M7.5 18C5 18 3.5 16.4 3.5 14.3C3.5 12.4 4.9 10.9 6.7 10.7C7.3 8.1 9.4 6.3 12 6.3C14.9 6.3 17.2 8.5 17.4 11.3C19.2 11.6 20.5 13 20.5 14.8C20.5 16.6 19 18 17.2 18Z"),
        DK("M5 5L19 19", 2f))
    val Pause = g("pause", B(PEBBLE), H(PEBBLE_TOP), D("M9.3 8.5H11V15.5H9.3Z"), D("M13 8.5H14.7V15.5H13Z"))
    val PersonAdd = g("person_add", B(PERSON_HEAD), B(PERSON_BODY), BK("M18.5 3.5V8.5", 1.7f), BK("M16 6H21", 1.7f))
    val Ignore = g("ignore", B(PEBBLE), H(PEBBLE_TOP), DK("M7.5 16.5L16.5 7.5", 2f))
    val Appearance = g("appearance", B("M12 3C17 3 21 6.6 21 11C21 13.8 18.8 15.5 16.3 15.5H14.8C13.9 15.5 13.3 16.3 13.6 17.1L13.9 17.9C14.4 19.4 13.3 21 11.7 21C6.9 20.8 3 16.9 3 12C3 7 7 3 12 3Z"),
        D(circle(8f, 11f, 1.5f)), D(circle(11f, 7.3f, 1.5f)), D(circle(15.6f, 8.3f, 1.5f)))
    val Data = g("data", B("M4.5 6.5C4.5 4.8 7.9 3.5 12 3.5S19.5 4.8 19.5 6.5V17.5C19.5 19.2 16.1 20.5 12 20.5S4.5 19.2 4.5 17.5Z"),
        H("M4.5 6.5C4.5 4.8 7.9 3.5 12 3.5S19.5 4.8 19.5 6.5 16.1 9.5 12 9.5 4.5 8.2 4.5 6.5Z"),
        DK("M4.5 12C4.5 13.7 7.9 15 12 15S19.5 13.7 19.5 12", 1.4f))
    val About = g("about", B(PEBBLE), H(PEBBLE_TOP), D(circle(12f, 7.8f, 1.3f)), D("M10.9 10.5H13.1V16.8H10.9Z"))
    val Diagnostics = g("diagnostics", B(SQUARE), H(SQUARE_TOP), DK("M5.5 12.5H8.5L10.3 8.5L13.2 16L15 12.5H18.5", 1.6f))

    // ---- controls (single-line, for inline use)
    val Check = g("check", L("M5.5 12.5L10 17L18.5 7.5"))
    val ChevronDown = g("chevron_down", L("M6.5 9.5L12 15L17.5 9.5"))
    val ChevronUp = g("chevron_up", L("M6.5 14.5L12 9L17.5 14.5"))
    val ChevronRight = g("chevron_right", L("M9.5 6.5L15 12L9.5 17.5"))
    val Back = g("back", L("M15 5.5L8.5 12L15 18.5"))
    val Search = g("search", L("M10.8 4.5A6.3 6.3 0 1 1 10.8 17.1A6.3 6.3 0 1 1 10.8 4.5Z"), L("M15.6 15.6L19.5 19.5"))
    val More = g("more", DOT(circle(12f, 6f, 1.7f)), DOT(circle(12f, 12f, 1.7f)), DOT(circle(12f, 18f, 1.7f)))
    val Close = g("close", L("M6.5 6.5L17.5 17.5"), L("M17.5 6.5L6.5 17.5"))
    val Add = g("add", L("M12 5.5V18.5"), L("M5.5 12H18.5"))
    val Edit = g("edit", L("M4.5 19.5L5.2 16L15.6 5.6C16.4 4.8 17.6 4.8 18.4 5.6C19.2 6.4 19.2 7.6 18.4 8.4L8 18.8Z"))
    val Undo = g("undo", L("M8.5 9.5H14.5C17 9.5 19 11.5 19 14S17 18.5 14.5 18.5H9"), L("M11 6L7.5 9.5L11 13"))
    val Filter = g("filter", L("M4.5 6.5H19.5"), L("M7.5 12H16.5"), L("M10.5 17.5H13.5"))
    val Open = g("open", L("M13.5 4.5H19.5V10.5"), L("M19.5 4.5L11.5 12.5"),
        L("M17.5 14V17.5C17.5 18.6 16.6 19.5 15.5 19.5H6.5C5.4 19.5 4.5 18.6 4.5 17.5V8.5C4.5 7.4 5.4 6.5 6.5 6.5H10"))
    val Move = g("move", L("M3.5 7C3.5 5.9 4.4 5 5.5 5H9.5L11.5 7H18.5C19.6 7 20.5 7.9 20.5 9V17C20.5 18.1 19.6 19 18.5 19H5.5C4.4 19 3.5 18.1 3.5 17Z"),
        L("M9 13H15"), L("M12.5 10.5L15 13L12.5 15.5"))
    val Pin = g("pin", L("M9 4.5H15"), L("M10 4.5V9.5L7 13H17L14 9.5V4.5"), L("M12 13V19.5"))
    val Delete = g("delete", L("M5 7H19"), L("M10 4.5H14"), L("M7 7L7.8 18.2C7.9 19.2 8.7 20 9.7 20H14.3C15.3 20 16.1 19.2 16.2 18.2L17 7"))
    val Reveal = g("reveal", L(EYE), L("M12 9.3A2.7 2.7 0 1 1 12 14.7A2.7 2.7 0 1 1 12 9.3Z"))
    val Hide = g("hide", L(EYE), L("M4 4L20 20"))

    // ---- Rio N-02 (Birthdays and dates, mockups_rio_n01_n03_r2_1127): the kind marks drawn beside a row's kind.
    /** A cake with one candle: a birthday. */
    val Cake = g("cake", L("M5 20.5H19V13A1.5 1.5 0 0 0 17.5 11.5H6.5A1.5 1.5 0 0 0 5 13Z"),
        L("M5 15.5C6.4 16.5 7.8 16.5 9.2 15.5S12 14.5 13.4 15.5S16.2 16.5 17.6 15.5"), L("M12 11.5V8.5"),
        L("M12 4.5C12.9 5.4 12.9 6.5 12 7.1C11.1 6.5 11.1 5.4 12 4.5Z"))
    /** A star: any other kind of day. */
    val Star = g("star", L("M12 4.5L14.2 9.1L19.2 9.8L15.6 13.3L16.5 18.3L12 15.9L7.5 18.3L8.4 13.3L4.8 9.8L9.8 9.1Z"))
}

/**
 * Lio's moment icons: one continuous line each, soft and organic, drawn in one colour. Not emoji and
 * not reactions: a quiet silhouette that lights up when chosen.
 */
object MomentGlyphs {
    /** A cup with a breath of steam. */
    val Pause = g("m_pause", L("M5 9.5H15.5V13.5C15.5 16.3 13.3 18.5 10.5 18.5H10C7.2 18.5 5 16.3 5 13.5Z"),
        L("M15.5 10.5H16.8C18.3 10.5 19.3 11.5 19.3 12.8S18.3 15 16.8 15H15.5"), L("M8.6 3.8C7.9 4.9 9.3 5.5 8.6 6.6"), L("M11.8 3.8C11.1 4.9 12.5 5.5 11.8 6.6"))
    /** Two lives overlapping. */
    val Connection = g("m_connection", L(circle(9.2f, 12f, 5.2f)), L(circle(14.8f, 12f, 5.2f)))
    /** A home with a heart for a door. */
    val Family = g("m_family", L("M4 11L12 4.5L20 11"), L("M6.5 9.3V18.5C6.5 19.1 6.9 19.5 7.5 19.5H16.5C17.1 19.5 17.5 19.1 17.5 18.5V9.3"),
        L("M12 17C12 17 9.5 15.5 9.5 13.8C9.5 13 10.1 12.4 10.9 12.4C11.4 12.4 11.8 12.7 12 13.1C12.2 12.7 12.6 12.4 13.1 12.4C13.9 12.4 14.5 13 14.5 13.8C14.5 15.5 12 17 12 17Z", 1.5f))
    /** A small sun opening. */
    val Joy = g("m_joy", L(circle(12f, 12f, 3.6f)), L("M12 3.5V5.5"), L("M12 18.5V20.5"), L("M3.5 12H5.5"), L("M18.5 12H20.5"),
        L("M6 6L7.4 7.4"), L("M16.6 16.6L18 18"), L("M6 18L7.4 16.6"), L("M16.6 7.4L18 6"))
    /** A heart carrying a pulse. */
    val Health = g("m_health", L("M12 19.5C12 19.5 4 14.9 4 9.4C4 6.9 5.9 5 8.4 5C9.9 5 11.2 5.8 12 7C12.8 5.8 14.1 5 15.6 5C18.1 5 20 6.9 20 9.4C20 14.9 12 19.5 12 19.5Z"),
        L("M7.5 11.5H9.6L10.8 9.3L12.8 13.6L14 11.5H16.5", 1.5f))
    /** An open book. */
    val Learning = g("m_learning", L("M12 7C10.4 5.7 8 5 4.5 5V17.5C8 17.5 10.4 18.2 12 19.5"), L("M12 7C13.6 5.7 16 5 19.5 5V17.5C16 17.5 13.6 18.2 12 19.5"), L("M12 7V19.5"))
    /** A summit and its flag. */
    val Achievement = g("m_achievement", L("M3.5 19.5L9.3 10L12.6 15L15 11.5L20.5 19.5Z"), L("M15 11.5V4.5"), L("M15 4.8L18.6 6.3L15 7.8"))
    /** A compass. */
    val Explore = g("m_explore", L(circle(12f, 12f, 8.2f)), L("M14.9 9.1L13.3 13.3L9.1 14.9L10.7 10.7Z"))
    /** A brush and its stroke. */
    val Create = g("m_create", L("M9.4 14.6L17.9 6.1C18.6 5.4 19.6 5.4 20.2 6S20.8 7.6 20.1 8.3L11.6 16.8"),
        L("M9.4 14.6C7.6 14.6 6.4 15.8 6.2 17.6C6.1 18.6 5.2 19.3 4 19.4C5.2 20.4 7.4 20.6 9 19.8C10.4 19.1 11.6 17.9 11.6 16.8C11.6 15.6 10.6 14.6 9.4 14.6Z"))
    /** A satchel. */
    val Work = g("m_work", L("M4.5 9.5C4.5 8.4 5.4 7.5 6.5 7.5H17.5C18.6 7.5 19.5 8.4 19.5 9.5V17.5C19.5 18.6 18.6 19.5 17.5 19.5H6.5C5.4 19.5 4.5 18.6 4.5 17.5Z"),
        L("M9 7.5V6.3C9 5.3 9.8 4.5 10.8 4.5H13.2C14.2 4.5 15 5.3 15 6.3V7.5"), L("M4.5 12.5C9.3 14.3 14.7 14.3 19.5 12.5"))
    /** A single leaf. */
    val Peace = g("m_peace", L("M5 19C5 11.2 10.2 5.4 19 5C19 13.6 13.6 19 5 19Z"), L("M5 19L13.2 10.8"))
    /** A four-point light. */
    val Other = g("m_other", L("M12 4C12.6 8.6 15.4 11.4 20 12C15.4 12.6 12.6 15.4 12 20C11.4 15.4 8.6 12.6 4 12C8.6 11.4 11.4 8.6 12 4Z"))
}

/** Inline duotone vectors for Material's Icon(): `Icon(RiyoIcons.Check, …)`. */
object RiyoIcons {
    val Home get() = RiyoGlyphs.Home.vector
    val Spaces get() = RiyoGlyphs.Spaces.vector
    val Srio get() = RiyoGlyphs.Srio.vector
    val Settings get() = RiyoGlyphs.Settings.vector
    val Work get() = RiyoGlyphs.Work.vector
    val Personal get() = RiyoGlyphs.Personal.vector
    val Money get() = RiyoGlyphs.Money.vector
    val Bank get() = RiyoGlyphs.Bank.vector
    val Shopping get() = RiyoGlyphs.Shopping.vector
    val Entertainment get() = RiyoGlyphs.Entertainment.vector
    val Travel get() = RiyoGlyphs.Travel.vector
    val Delivery get() = RiyoGlyphs.Delivery.vector
    val Social get() = RiyoGlyphs.Social.vector
    val Calendar get() = RiyoGlyphs.Calendar.vector
    val News get() = RiyoGlyphs.News.vector
    val Health get() = RiyoGlyphs.Health.vector
    val Learning get() = RiyoGlyphs.Learning.vector
    val Family get() = RiyoGlyphs.Family.vector
    val Other get() = RiyoGlyphs.Other.vector
    val Important get() = RiyoGlyphs.Important.vector
    val Safety get() = RiyoGlyphs.Safety.vector
    val Handled get() = RiyoGlyphs.Handled.vector
    val NotImportant get() = RiyoGlyphs.NotImportant.vector
    val MoreLikeThis get() = RiyoGlyphs.MoreLikeThis.vector
    val Later get() = RiyoGlyphs.Later.vector
    val History get() = RiyoGlyphs.History.vector
    val Notification get() = RiyoGlyphs.Notification.vector
    val Quiet get() = RiyoGlyphs.Quiet.vector
    val Thread get() = RiyoGlyphs.Thread.vector
    val Privacy get() = RiyoGlyphs.Privacy.vector
    val Insight get() = RiyoGlyphs.Insight.vector
    val Pattern get() = RiyoGlyphs.Pattern.vector
    val Experiment get() = RiyoGlyphs.Experiment.vector
    val Trend get() = RiyoGlyphs.Trend.vector
    val Phone get() = RiyoGlyphs.Phone.vector
    val Offline get() = RiyoGlyphs.Offline.vector
    val Pause get() = RiyoGlyphs.Pause.vector
    val PersonAdd get() = RiyoGlyphs.PersonAdd.vector
    val Ignore get() = RiyoGlyphs.Ignore.vector
    val Appearance get() = RiyoGlyphs.Appearance.vector
    val Data get() = RiyoGlyphs.Data.vector
    val About get() = RiyoGlyphs.About.vector
    val Diagnostics get() = RiyoGlyphs.Diagnostics.vector
    val Check get() = RiyoGlyphs.Check.vector
    val ChevronDown get() = RiyoGlyphs.ChevronDown.vector
    val ChevronUp get() = RiyoGlyphs.ChevronUp.vector
    val ChevronRight get() = RiyoGlyphs.ChevronRight.vector
    val Back get() = RiyoGlyphs.Back.vector
    val Search get() = RiyoGlyphs.Search.vector
    val More get() = RiyoGlyphs.More.vector
    val Close get() = RiyoGlyphs.Close.vector
    val Add get() = RiyoGlyphs.Add.vector
    val Edit get() = RiyoGlyphs.Edit.vector
    val Undo get() = RiyoGlyphs.Undo.vector
    val Filter get() = RiyoGlyphs.Filter.vector
    val Open get() = RiyoGlyphs.Open.vector
    val Move get() = RiyoGlyphs.Move.vector
    val Pin get() = RiyoGlyphs.Pin.vector
    val Delete get() = RiyoGlyphs.Delete.vector
    val Reveal get() = RiyoGlyphs.Reveal.vector
    val Hide get() = RiyoGlyphs.Hide.vector
}

/**
 * A full-colour Riyo icon: base with a soft top-lit gradient, a deeper shade, a light highlight and
 * cream details. [tint] is the base colour (a Space's accent, or the navigation colour).
 */
@Composable
fun RiyoIcon(glyph: RiyoGlyph, tint: Color, modifier: Modifier = Modifier, size: Dp = RiyoIconSize.space, contentDescription: String? = null) {
    val c = RiyoTheme.colors
    val detail = if (c.isDark) c.cream else c.surfaceElevated
    val shade = lerp(tint, Color.Black, if (c.isDark) 0.12f else 0.2f)
    val top = lerp(tint, Color.White, 0.28f)
    val m = if (contentDescription != null) modifier.semantics { this.contentDescription = contentDescription } else modifier
    val paths = remember(glyph) { glyph.paths }
    Canvas(m.size(size)) {
        val k = this.size.minDimension / 24f
        scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            paths.forEach { (l, p) ->
                when (l.role) {
                    Role.BASE -> drawPath(p, Brush.verticalGradient(listOf(top, tint), startY = 3f, endY = 21f))
                    Role.SHADE -> drawPath(p, shade)
                    Role.HIGHLIGHT -> drawPath(p, Color.White.copy(alpha = if (c.isDark) 0.16f else 0.3f))
                    Role.DETAIL -> drawPath(p, detail)
                    Role.DOT -> drawPath(p, tint)
                    Role.BASE_STROKE -> drawPath(p, shade, style = Stroke(l.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    Role.DETAIL_STROKE -> drawPath(p, detail, style = Stroke(l.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    Role.LINE -> drawPath(p, tint, style = Stroke(l.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    Role.FAINT_LINE -> drawPath(p, tint.copy(alpha = tint.alpha * 0.6f), style = Stroke(l.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

/** An icon on a soft rounded tile of its own colour (Space and settings icons). */
@Composable
fun RiyoIconTile(glyph: RiyoGlyph, tint: Color, modifier: Modifier = Modifier, size: Dp = RiyoIconSize.tile, contentDescription: String? = null) {
    val c = RiyoTheme.colors
    Box(
        modifier.size(size).clip(RoundedCornerShape(if (size >= 44.dp) RiyoRadius.medium else RiyoRadius.small))
            .background(tint.copy(alpha = if (c.isDark) 0.22f else 0.16f)),
        contentAlignment = Alignment.Center,
    ) { RiyoIcon(glyph, tint, size = size * 0.62f, contentDescription = contentDescription) }
}
