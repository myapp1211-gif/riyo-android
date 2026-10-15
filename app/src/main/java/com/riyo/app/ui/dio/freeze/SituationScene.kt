package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.dio.world.DioSituationType

/*
 * DIO FREEZE — SITUATION SCENES. Code-drawn, layered vector "cinematic" headers per situation TYPE (no photos, no
 * assets): sky → far layer → mid layer → ground → the subject → warm lights. Static (no animation). Decorative: hidden
 * from TalkBack (the title and status carry the meaning). [compact] draws a simplified version for list thumbnails.
 */
@Composable
fun SituationScene(type: DioSituationType, modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = DioFreezeTheme.colors
    val kind = type.scene()
    Canvas(modifier.clearAndSetSemantics { }) {
        sky(c)
        when (kind) {
            DioSceneKind.STREET_VAN -> streetVan(c, compact)
            DioSceneKind.RUNWAY_PLANE -> runwayPlane(c, compact)
            DioSceneKind.ROAD_CAR -> roadCar(c, compact)
            DioSceneKind.DOCUMENT -> document(c, compact)
            DioSceneKind.CONVERSATION -> conversation(c, compact)
            DioSceneKind.BUILDING -> building(c, compact)
            DioSceneKind.GENERIC -> generic(c, compact)
        }
        // A soft vignette at the bottom so text over the scene keeps contrast.
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, c.canvas.copy(alpha = if (compact) 0.25f else 0.70f)), startY = size.height * 0.55f, endY = size.height))
    }
}

private fun DrawScope.x(f: Float) = size.width * f
private fun DrawScope.y(f: Float) = size.height * f

private fun DrawScope.sky(c: DioFreezeColors) {
    drawRect(Brush.verticalGradient(listOf(c.sceneSkyTop, c.sceneSkyBottom)))
    // Horizon glow (warm).
    drawCircle(Brush.radialGradient(listOf(c.sceneWarm.copy(alpha = 0.22f), Color.Transparent), center = Offset(x(0.7f), y(0.62f)), radius = size.width * 0.6f),
        radius = size.width * 0.6f, center = Offset(x(0.7f), y(0.62f)))
    if (c.isDark) listOf(0.12f to 0.14f, 0.31f to 0.08f, 0.52f to 0.18f, 0.83f to 0.10f, 0.92f to 0.24f, 0.22f to 0.28f).forEach { (sx, sy) ->
        drawCircle(c.sceneObject.copy(alpha = 0.55f), radius = 0.9.dp.toPx(), center = Offset(x(sx), y(sy)))
    }
}

private fun DrawScope.warmLight(c: DioFreezeColors, at: Offset, r: Float, a: Float = 0.55f) {
    drawCircle(Brush.radialGradient(listOf(c.sceneWarm.copy(alpha = a), c.sceneWarm.copy(alpha = a * 0.25f), Color.Transparent), center = at, radius = r), radius = r, center = at)
}

private fun DrawScope.hills(c: DioFreezeColors, color: Color, baseY: Float, amp: Float, phase: Float) {
    val p = Path().apply {
        moveTo(0f, size.height); lineTo(0f, y(baseY))
        val n = 4
        for (i in 0 until n) {
            val x0 = size.width * i / n; val x1 = size.width * (i + 1) / n
            quadraticTo((x0 + x1) / 2f, y(baseY - amp * (if ((i + phase.toInt()) % 2 == 0) 1f else 0.4f)), x1, y(baseY))
        }
        lineTo(size.width, size.height); close()
    }
    drawPath(p, color)
}

/** A row of house/shop silhouettes with a few lit windows. */
private fun DrawScope.houses(c: DioFreezeColors, groundY: Float, compact: Boolean) {
    val blocks = listOf(Triple(0.00f, 0.16f, 0.30f), Triple(0.15f, 0.14f, 0.22f), Triple(0.28f, 0.18f, 0.34f), Triple(0.62f, 0.16f, 0.26f), Triple(0.77f, 0.24f, 0.36f))
    blocks.forEach { (bx, bw, bh) ->
        val top = y(groundY - bh)
        drawRect(c.sceneFar, Offset(x(bx), top), Size(x(bw), y(groundY) - top))
        // roof
        val roof = Path().apply { moveTo(x(bx) - 2f, top); lineTo(x(bx + bw / 2f), top - y(0.06f)); lineTo(x(bx + bw) + 2f, top); close() }
        drawPath(roof, c.sceneFar)
        if (!compact) for (wy in 0..1) for (wx in 0..1) {
            val lit = ((bx * 100).toInt() + wx + wy) % 3 != 0
            if (lit) drawRect(c.sceneWarm.copy(alpha = 0.85f), Offset(x(bx + bw * (0.22f + 0.36f * wx)), top + y(0.05f + 0.09f * wy)), Size(x(bw * 0.18f), y(0.045f)))
        }
    }
}

private fun DrawScope.ground(c: DioFreezeColors, top: Float) = drawRect(c.sceneGround, Offset(0f, y(top)), Size(size.width, size.height - y(top)))

private fun DrawScope.wheel(c: DioFreezeColors, at: Offset, r: Float) {
    drawCircle(c.sceneGround, r, at)
    drawCircle(c.sceneObjectShade, r * 0.45f, at)
}

private fun DrawScope.streetVan(c: DioFreezeColors, compact: Boolean) {
    hills(c, c.sceneFar.copy(alpha = 0.7f), 0.55f, 0.08f, 0f)
    houses(c, 0.72f, compact)
    ground(c, 0.72f)
    // street lamp
    if (!compact) {
        drawLine(c.sceneMid, Offset(x(0.52f), y(0.72f)), Offset(x(0.52f), y(0.30f)), strokeWidth = 2.dp.toPx())
        warmLight(c, Offset(x(0.52f), y(0.31f)), size.width * 0.10f, 0.7f)
    }
    // road markings
    for (i in 0..5) drawLine(c.sceneObjectShade.copy(alpha = 0.35f), Offset(x(0.05f + 0.17f * i), y(0.88f)), Offset(x(0.12f + 0.17f * i), y(0.88f)), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    // the van: box + cab + windshield + wheels + headlight beam
    val body = Offset(x(0.40f), y(0.52f)); val bodySize = Size(x(0.36f), y(0.26f))
    drawRoundRect(c.sceneObject, body, bodySize, CornerRadius(4.dp.toPx()))
    drawRoundRect(c.sceneObjectShade, Offset(body.x, body.y + bodySize.height * 0.78f), Size(bodySize.width, bodySize.height * 0.22f), CornerRadius(2.dp.toPx()))
    val cab = Path().apply {
        moveTo(x(0.76f), y(0.60f)); lineTo(x(0.85f), y(0.60f)); lineTo(x(0.91f), y(0.70f)); lineTo(x(0.91f), y(0.78f)); lineTo(x(0.76f), y(0.78f)); close()
    }
    drawPath(cab, c.sceneObject)
    val glass = Path().apply { moveTo(x(0.78f), y(0.62f)); lineTo(x(0.84f), y(0.62f)); lineTo(x(0.88f), y(0.69f)); lineTo(x(0.78f), y(0.69f)); close() }
    drawPath(glass, c.sceneSkyBottom)
    wheel(c, Offset(x(0.48f), y(0.79f)), x(0.045f))
    wheel(c, Offset(x(0.83f), y(0.79f)), x(0.045f))
    if (!compact) {
        val beam = Path().apply { moveTo(x(0.91f), y(0.72f)); lineTo(x(1.05f), y(0.66f)); lineTo(x(1.05f), y(0.84f)); close() }
        drawPath(beam, Brush.horizontalGradient(listOf(c.sceneWarm.copy(alpha = 0.45f), Color.Transparent), startX = x(0.91f), endX = x(1.05f)))
    }
    warmLight(c, Offset(x(0.91f), y(0.72f)), x(0.05f), 0.9f)
    // a parcel on the side of the van (the subject)
    drawRoundRect(c.sceneWarm.copy(alpha = 0.85f), Offset(x(0.52f), y(0.58f)), Size(x(0.10f), y(0.10f)), CornerRadius(2.dp.toPx()))
    drawLine(c.sceneObjectShade, Offset(x(0.57f), y(0.58f)), Offset(x(0.57f), y(0.68f)), strokeWidth = 1.dp.toPx())
}

private fun DrawScope.runwayPlane(c: DioFreezeColors, compact: Boolean) {
    hills(c, c.sceneFar, 0.66f, 0.06f, 1f)
    ground(c, 0.70f)
    // runway in perspective
    val runway = Path().apply { moveTo(x(0.42f), y(0.70f)); lineTo(x(0.58f), y(0.70f)); lineTo(x(0.95f), size.height); lineTo(x(0.05f), size.height); close() }
    drawPath(runway, c.sceneMid)
    for (i in 0..4) {
        val t0 = 0.72f + 0.06f * i; val t1 = t0 + 0.03f
        drawLine(c.sceneObject.copy(alpha = 0.6f), Offset(x(0.5f), y(t0)), Offset(x(0.5f), y(t1)), strokeWidth = (1f + i * 0.6f).dp.toPx())
    }
    if (!compact) for (i in 0..5) {
        val t = i / 5f
        warmLight(c, Offset(x(0.42f - 0.37f * t), y(0.70f + 0.30f * t)), x(0.012f + 0.01f * t), 0.95f)
        warmLight(c, Offset(x(0.58f + 0.37f * t), y(0.70f + 0.30f * t)), x(0.012f + 0.01f * t), 0.95f)
    }
    // the plane, climbing
    rotate(-14f, pivot = Offset(x(0.66f), y(0.34f))) {
        val cx = x(0.66f); val cy = y(0.34f); val L = x(0.34f); val H = y(0.05f)
        drawRoundRect(c.sceneObject, Offset(cx - L / 2, cy - H / 2), Size(L, H), CornerRadius(H / 2))
        val wing = Path().apply { moveTo(cx - L * 0.05f, cy); lineTo(cx + L * 0.12f, cy); lineTo(cx - L * 0.12f, cy + H * 3.2f); lineTo(cx - L * 0.22f, cy + H * 3.2f); close() }
        drawPath(wing, c.sceneObjectShade)
        val wing2 = Path().apply { moveTo(cx - L * 0.02f, cy); lineTo(cx + L * 0.10f, cy); lineTo(cx - L * 0.05f, cy - H * 2.0f); lineTo(cx - L * 0.12f, cy - H * 2.0f); close() }
        drawPath(wing2, c.sceneObjectShade.copy(alpha = 0.8f))
        val tail = Path().apply { moveTo(cx - L * 0.42f, cy - H / 2); lineTo(cx - L * 0.50f, cy - H * 2.2f); lineTo(cx - L * 0.40f, cy - H * 2.2f); lineTo(cx - L * 0.30f, cy - H / 2); close() }
        drawPath(tail, c.sceneObject)
        warmLight(c, Offset(cx + L / 2, cy), x(0.03f), 0.9f)
        drawCircle(c.sceneCool, 1.6.dp.toPx(), Offset(cx - L * 0.50f, cy - H * 2.2f))
    }
}

private fun DrawScope.roadCar(c: DioFreezeColors, compact: Boolean) {
    // city skyline
    val towers = listOf(0.04f to 0.30f, 0.14f to 0.42f, 0.24f to 0.26f, 0.60f to 0.38f, 0.72f to 0.48f, 0.84f to 0.32f)
    towers.forEach { (tx, th) ->
        drawRect(c.sceneFar, Offset(x(tx), y(0.66f - th)), Size(x(0.09f), y(th)))
        if (!compact) for (r in 0 until (th * 14).toInt()) if ((r + (tx * 50).toInt()) % 3 == 0)
            drawRect(c.sceneWarm.copy(alpha = 0.7f), Offset(x(tx + 0.02f), y(0.66f - th + 0.04f + 0.07f * r)), Size(x(0.02f), y(0.025f)))
    }
    ground(c, 0.66f)
    // road curving away
    val road = Path().apply { moveTo(x(0.0f), size.height); quadraticTo(x(0.45f), y(0.80f), x(0.55f), y(0.66f)); lineTo(x(0.62f), y(0.66f)); quadraticTo(x(0.60f), y(0.82f), x(1.0f), size.height); close() }
    drawPath(road, c.sceneMid)
    // the car (side view)
    val bodyTop = y(0.62f)
    val car = Path().apply {
        moveTo(x(0.22f), y(0.80f)); lineTo(x(0.22f), y(0.72f)); quadraticTo(x(0.24f), y(0.68f), x(0.30f), y(0.68f))
        lineTo(x(0.36f), bodyTop); lineTo(x(0.56f), bodyTop); lineTo(x(0.64f), y(0.68f)); quadraticTo(x(0.72f), y(0.69f), x(0.74f), y(0.73f)); lineTo(x(0.74f), y(0.80f)); close()
    }
    drawPath(car, c.sceneObject)
    val window = Path().apply { moveTo(x(0.37f), y(0.635f)); lineTo(x(0.55f), y(0.635f)); lineTo(x(0.61f), y(0.68f)); lineTo(x(0.33f), y(0.68f)); close() }
    drawPath(window, c.sceneSkyBottom)
    wheel(c, Offset(x(0.32f), y(0.80f)), x(0.04f)); wheel(c, Offset(x(0.64f), y(0.80f)), x(0.04f))
    warmLight(c, Offset(x(0.74f), y(0.74f)), x(0.05f), 0.9f)
    drawCircle(Brush.radialGradient(listOf(c.needs.copy(alpha = 0.8f), Color.Transparent), center = Offset(x(0.22f), y(0.74f)), radius = x(0.035f)),
        radius = x(0.035f), center = Offset(x(0.22f), y(0.74f)))
}

private fun DrawScope.document(c: DioFreezeColors, compact: Boolean) {
    hills(c, c.sceneFar.copy(alpha = 0.6f), 0.70f, 0.05f, 0f)
    ground(c, 0.80f)
    warmLight(c, Offset(x(0.78f), y(0.30f)), size.width * 0.30f, 0.35f)
    // desk lamp
    if (!compact) {
        drawLine(c.sceneMid, Offset(x(0.82f), y(0.80f)), Offset(x(0.76f), y(0.45f)), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(c.sceneMid, Offset(x(0.76f), y(0.45f)), Offset(x(0.68f), y(0.36f)), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        warmLight(c, Offset(x(0.66f), y(0.40f)), x(0.08f), 0.8f)
    }
    // the paper, tilted
    rotate(-8f, pivot = Offset(x(0.42f), y(0.55f))) {
        drawRoundRect(c.sceneObjectShade, Offset(x(0.27f) + 3.dp.toPx(), y(0.24f) + 3.dp.toPx()), Size(x(0.30f), y(0.60f)), CornerRadius(4.dp.toPx()))
        drawRoundRect(c.sceneObject, Offset(x(0.27f), y(0.24f)), Size(x(0.30f), y(0.60f)), CornerRadius(4.dp.toPx()))
        for (i in 0..(if (compact) 2 else 5)) drawLine(c.sceneObjectShade, Offset(x(0.31f), y(0.34f + 0.07f * i)), Offset(x(if (i == 0) 0.45f else 0.53f), y(0.34f + 0.07f * i)), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        // the amount stamp (warm coin)
        drawCircle(c.sceneWarm, x(0.05f), Offset(x(0.50f), y(0.74f)))
        drawCircle(c.sceneObject.copy(alpha = 0.6f), x(0.05f), Offset(x(0.50f), y(0.74f)), style = Stroke(1.dp.toPx()))
    }
}

private fun DrawScope.conversation(c: DioFreezeColors, compact: Boolean) {
    hills(c, c.sceneFar.copy(alpha = 0.7f), 0.74f, 0.07f, 1f)
    ground(c, 0.84f)
    warmLight(c, Offset(x(0.30f), y(0.40f)), size.width * 0.28f, 0.25f)
    fun bubble(left: Float, top: Float, w: Float, h: Float, color: Color, tailLeft: Boolean, lines: Int) {
        drawRoundRect(color, Offset(x(left), y(top)), Size(x(w), y(h)), CornerRadius(y(h) * 0.35f))
        val tail = Path().apply {
            if (tailLeft) { moveTo(x(left + 0.04f), y(top + h) - 1f); lineTo(x(left + 0.02f), y(top + h + 0.08f)); lineTo(x(left + 0.10f), y(top + h) - 1f) }
            else { moveTo(x(left + w - 0.10f), y(top + h) - 1f); lineTo(x(left + w - 0.02f), y(top + h + 0.08f)); lineTo(x(left + w - 0.04f), y(top + h) - 1f) }
            close()
        }
        drawPath(tail, color)
        // text lines (abstract: never real message text, never a typing indicator)
        for (i in 0 until lines) drawLine(c.sceneObjectShade, Offset(x(left + 0.05f), y(top + h * (0.32f + 0.30f * i))), Offset(x(left + w * (if (i == lines - 1) 0.55f else 0.85f)), y(top + h * (0.32f + 0.30f * i))),
            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
    bubble(0.12f, 0.18f, 0.46f, 0.24f, c.sceneObject, tailLeft = true, lines = 2)
    bubble(0.42f, 0.48f, 0.44f, 0.22f, c.sceneCool.copy(alpha = 0.85f), tailLeft = false, lines = if (compact) 1 else 2)
}

private fun DrawScope.building(c: DioFreezeColors, compact: Boolean) {
    hills(c, c.sceneFar.copy(alpha = 0.7f), 0.68f, 0.07f, 0f)
    ground(c, 0.80f)
    // trees either side
    listOf(0.12f, 0.86f).forEach { tx ->
        drawLine(c.sceneMid, Offset(x(tx), y(0.80f)), Offset(x(tx), y(0.66f)), strokeWidth = 2.dp.toPx())
        drawCircle(c.sceneMid, x(0.07f), Offset(x(tx), y(0.60f)))
    }
    // the building with lit windows
    val left = x(0.28f); val top = y(0.20f); val w = x(0.44f); val h = y(0.60f)
    drawRect(c.sceneFar, Offset(left, top), Size(w, h))
    drawRect(c.sceneObjectShade.copy(alpha = 0.25f), Offset(left, top), Size(w, y(0.04f)))
    val cols = if (compact) 3 else 5; val rows = if (compact) 3 else 6
    for (r in 0 until rows) for (col in 0 until cols) {
        val lit = (r * 7 + col * 3) % 4 != 0
        val cw = w / (cols * 2 + 1); val rh = (h * 0.72f) / (rows * 2 + 1)
        drawRect(if (lit) c.sceneWarm.copy(alpha = 0.85f) else c.sceneMid, Offset(left + cw * (1 + col * 2), top + y(0.06f) + rh * (1 + r * 2)), Size(cw, rh))
    }
    // entrance glow
    drawRect(c.sceneWarm, Offset(x(0.46f), y(0.70f)), Size(x(0.08f), y(0.10f)))
    warmLight(c, Offset(x(0.50f), y(0.78f)), x(0.16f), 0.5f)
}

private fun DrawScope.generic(c: DioFreezeColors, compact: Boolean) {
    hills(c, c.sceneFar, 0.62f, 0.10f, 0f)
    hills(c, c.sceneMid, 0.74f, 0.08f, 1f)
    ground(c, 0.86f)
    // a calm cyan orb (Riyo's energy), not a claim about what this is
    drawCircle(Brush.radialGradient(listOf(c.sceneCool.copy(alpha = 0.55f), Color.Transparent), center = Offset(x(0.5f), y(0.42f)), radius = x(0.22f)),
        radius = x(0.22f), center = Offset(x(0.5f), y(0.42f)))
    drawCircle(c.sceneCool.copy(alpha = 0.9f), x(if (compact) 0.06f else 0.04f), Offset(x(0.5f), y(0.42f)))
}
