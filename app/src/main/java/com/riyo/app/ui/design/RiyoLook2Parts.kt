package com.riyo.app.ui.design

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asAndroidPath
import com.riyo.app.ui.theme.RiyoMetrics
import com.riyo.app.ui.theme.RiyoShadow
import com.riyo.app.ui.theme.RiyoTheme

/*
 * Look 2's shared parts on Look 1 routes (the owner's Look 2 approval line, sha256
 * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463: "the per-domain type and metrics of section 4.3 and 48 × 48 dp
 * touch areas everywhere with the drawn look unchanged"; Look 2 plan R5 C-1 to C-3). Every colour is a theme role; every size is
 * the domain's metrics. None of these is drawn on a frozen (TODAY) route: the shared components call them only when the route's
 * domain has metrics.
 */

/**
 * OC-31 (a) and D-14: a card's two-layer shadow (one layer `0 2 10` in dark), drawn behind the card without clipping it, so the
 * touch areas of the controls inside are not cut at the card's edge (plan R5 section 3.5 rule 2). Blurred shadow layers need
 * API 28 on a hardware canvas; on API 26-27 one elevation layer is the fallback (R10 section 9 item 5).
 */
fun Modifier.riyoCardShadow(shape: Shape, shadow: RiyoShadow?, dark: Boolean): Modifier {
    if (shadow == null) return this
    val tint = shadow.tint(dark)
    if (Build.VERSION.SDK_INT < 28) return this.shadow(2.dp, shape, clip = false, ambientColor = tint, spotColor = tint)
    val layers = shadow.layers(dark)
    return this.drawBehind {
        val outline = shape.createOutline(size, layoutDirection, this)
        drawIntoCanvas { canvas ->
            layers.forEach { l ->
                val paint = Paint().asFrameworkPaint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.TRANSPARENT
                    // A CSS blur is about twice the shadow layer's radius [FM].
                    setShadowLayer(l.blur.toPx() / 2f, 0f, l.y.toPx(), tint.copy(alpha = l.alpha).toArgb())
                }
                when (outline) {
                    is Outline.Rounded -> {
                        val r = outline.roundRect
                        canvas.nativeCanvas.drawRoundRect(r.left, r.top, r.right, r.bottom, r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, paint)
                    }
                    is Outline.Rectangle -> canvas.nativeCanvas.drawRect(outline.rect.left, outline.rect.top, outline.rect.right, outline.rect.bottom, paint)
                    is Outline.Generic -> canvas.nativeCanvas.drawPath(outline.path.asAndroidPath(), paint)
                }
            }
        }
    }
}

/**
 * Lets a row reach [bleed] into the page's side margins, so a one-row header's bare icons sit where the preview's header row puts
 * them (`padding(horizontal = 4.dp)` from the screen edge, LiveScreens.kt:120) while the page keeps its 16 dp gutter. Layout only.
 */
fun Modifier.riyoBleed(bleed: androidx.compose.ui.unit.Dp): Modifier = this.then(Modifier.layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) return@layout measurable.measure(constraints).let { p -> layout(p.width, p.height) { p.place(0, 0) } }
    val extra = bleed.roundToPx().coerceAtLeast(0)
    val w = constraints.maxWidth + 2 * extra
    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(constraints.maxWidth, p.height) { p.place(-extra, 0) }
})

/** E-03 to E-06: a domain card: 16 corners, a 1 dp divider edge, the domain's shadow; no clip (section 3.5 rule 2). */
fun Modifier.riyoDomainCard(m: RiyoMetrics, fill: Color, edge: Color, dark: Boolean): Modifier {
    val shape = RoundedCornerShape(m.cardCorner)
    return this.riyoCardShadow(shape, m.cardShadow, dark).background(fill, shape).border(1.dp, edge, shape)
}

/**
 * E-09: a bare icon button. The icon (22 or 24 dp, section 4.2) in [tint], centred in the domain's drawn box (44, or 48 on the
 * shared pages); the pressed circle is `aquaContainer` light and `surfaceMuted` dark; the pointer node has no clip, so Compose
 * widens it to 48 dp (N-5).
 */
@Composable
fun RiyoBareIconButton(icon: ImageVector, contentDescription: String, m: RiyoMetrics, modifier: Modifier = Modifier, tint: Color? = null,
                       probe: String = "icon-button", onClick: () -> Unit) {
    val c = RiyoTheme.colors
    Box(
        modifier.size(m.topBarIconBox)
            .riyoPressable(Role.Button, onClick, CircleShape, if (c.isDark) c.surfaceMuted else c.aquaContainer, probe)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint ?: c.textPrimary, modifier = Modifier.size(LocalRiyoBareIconSize.current ?: m.topBarIcon))
    }
}

/** A smaller drawn icon for one bare icon button (the N-01 clear "x" is 18 dp, R-06); null keeps the domain's top-bar size. */
val LocalRiyoBareIconSize = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.unit.Dp?> { null }

/**
 * E-08 and P-01: the one-row inner-page header: a bare back in the domain's box, the title centred (Rio, Mio, the shared pages)
 * or at the start (Lio), the subtitle in the domain's second text, the bar's minimum height. [actions] sit at the end, in an
 * area at least as wide as the back box when the title is centred.
 */
@Composable
fun RiyoDomainTopBar(title: String, subtitle: String?, onBack: (() -> Unit)?, m: RiyoMetrics, secondText: Color,
                     actions: @Composable RowScope.() -> Unit = {}, titleShown: Boolean = true) {
    val c = RiyoTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = m.topBarMinHeight), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) RiyoBareIconButton(RiyoLucide.ArrowLeft, "Back", m, probe = "top-back", onClick = onBack)
        Column(Modifier.weight(1f).padding(horizontal = if (onBack != null && !m.topBarCentred) 4.dp else 0.dp),
            horizontalAlignment = if (m.topBarCentred) Alignment.CenterHorizontally else Alignment.Start) {
            // MB-2's titleShown (V-11): false draws no title at all (Mio's Not found page), never an empty heading.
            if (titleShown) Text(title, style = m.topBarTitle, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = if (m.topBarCentred) TextAlign.Center else TextAlign.Start, modifier = Modifier.semantics { heading() })
            // Re-check R1, F2: the subtitle wraps, every word shown, as at the base (Common.kt); no approved drawing gives it one line
            // (sheet R10 E-08 and M-02 set its type only).
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = m.topBarSubtitle, color = secondText,
                textAlign = if (m.topBarCentred) TextAlign.Center else TextAlign.Start)
        }
        // The end holds the actions; when the title is centred it is at least as wide as the back box, so the title stays centred.
        Row(Modifier.widthIn(min = if (onBack != null && m.topBarCentred) m.topBarIconBox else 0.dp), horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** E-23: the empty state on a domain page: title 22 / 800, body 14 / 500, at most 270 wide, no picture. */
@Composable
fun RiyoDomainEmptyState(title: String, body: String, secondText: Color, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = TextStyle(fontFamily = com.riyo.app.ui.theme.Manrope, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold),
            color = c.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 270.dp))
        Text(body, style = TextStyle(fontFamily = com.riyo.app.ui.theme.Manrope, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            color = secondText, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 270.dp))
    }
}

/** E-14: a domain's leading well: Lio a 38 dp rounded square (12 corners), the others a circle. */
@Composable
fun RiyoDomainWell(m: RiyoMetrics, fill: Color, content: @Composable () -> Unit) {
    Box(Modifier.size(m.well).background(fill, if (m.wellCircle) CircleShape else RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { content() }
}

/**
 * C-28 (E-24, D-10; plan R5 N3-L2): a dialog on a Look 1 route. Material 3's AlertDialog gives its title slot headlineSmall and its
 * text slot bodyMedium itself, so the title is styled through a typography wrapper (17 / 800); the body keeps the theme's
 * bodyMedium (E-24 sets no body size). The frame is a 20 dp card with a 1 dp divider edge ([RiyoDialogShape], [riyoDialogEdge]).
 * Material's dialog padding is internal and cannot be set to E-24's 20 here (listed for the owner's batch).
 */
@Composable
fun RiyoDialogTheme(content: @Composable () -> Unit) {
    val t = androidx.compose.material3.MaterialTheme.typography
    androidx.compose.material3.MaterialTheme(
        colorScheme = androidx.compose.material3.MaterialTheme.colorScheme,
        typography = t.copy(headlineSmall = TextStyle(fontFamily = com.riyo.app.ui.theme.Manrope, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp)),
        shapes = androidx.compose.material3.MaterialTheme.shapes,
        content = content,
    )
}

/** E-24: the dialog card's corners. */
val RiyoDialogShape = RoundedCornerShape(20.dp)

/** E-24: the dialog card's 1 dp edge in the page's divider. */
@Composable
fun Modifier.riyoDialogEdge(): Modifier = this.border(1.dp, RiyoTheme.colors.divider, RiyoDialogShape)

