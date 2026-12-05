package com.riyo.app.ui.lio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.lio.MomentSky
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.skyPalette
import com.riyo.app.ui.theme.RiyoTheme
import java.time.ZoneId

/** v1.1 Moments bundle (wording approved by name, 5 Dec 2026): the sky a Moment was kept under, painted small, and its line ("Kept at dusk, under a full moon."). */
@Composable
internal fun MomentSkyStrip(start: Long, offsetMinutes: Int?, modifier: Modifier = Modifier) {
    val sky = remember(start, offsetMinutes) { MomentSky.of(start, offsetMinutes, ZoneId.systemDefault()) }
    val c = RiyoTheme.colors
    val palette = skyPalette(when (sky.part) {
        MomentSky.Part.DAWN -> DayPart.DAWN; MomentSky.Part.DAY -> DayPart.DAY
        MomentSky.Part.DUSK -> DayPart.DUSK; MomentSky.Part.NIGHT -> DayPart.NIGHT
    }, c)
    Row(modifier.fillMaxWidth().padding(top = 10.dp).clearAndSetSemantics { contentDescription = sky.line }, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 64.dp, height = 40.dp).clip(RoundedCornerShape(12.dp))) {
            drawRect(Brush.verticalGradient(listOf(palette.top, palette.bottom)))
            val r = size.height * 0.24f
            val centre = Offset(size.width * 0.66f, size.height * 0.42f)
            if (sky.part == MomentSky.Part.DAY) drawCircle(c.sun, r, centre)
            else {
                drawCircle(palette.text.copy(alpha = 0.2f), r, centre)
                val waxing = sky.moonAge < 0.5
                val k = kotlin.math.cos(sky.moonAge * 2 * Math.PI).toFloat()
                val half = Path().apply { arcTo(Rect(centre, r), if (waxing) -90f else 90f, 180f, true); close() }
                val ex = r * kotlin.math.abs(k)
                val ellipse = Path().apply { addOval(Rect(centre.x - ex, centre.y - r, centre.x + ex, centre.y + r)) }
                val lit = Path().apply { op(half, ellipse, if (k > 0) PathOperation.Difference else PathOperation.Union) }
                drawPath(lit, palette.text)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(sky.line, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}
