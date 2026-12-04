package com.riyo.app.ui.design

import androidx.annotation.VisibleForTesting
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.theme.RiyoDomain
import com.riyo.app.ui.theme.RiyoMetricsFor
import com.riyo.app.ui.theme.RiyoMotion
import com.riyo.app.ui.theme.RiyoTheme

/*
 * Look 2, touch areas (the owner's Look 2 approval line, sha256 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463:
 * "48 × 48 dp touch areas everywhere with the drawn look unchanged (4.4)"; Look 2 plan R5, N-5 and section 3.5). Compose
 * widens a pointer node smaller than ViewConfiguration.minimumTouchTargetSize (48 dp) for touch input without changing layout.
 * A clip in the same chain would cut that widening, so the pointer node here sits OUTSIDE any clip of the control's own
 * shape, and the pressed fill is drawn inside the shape's outline without clipping. Drawn size, layout size and spacing are
 * unchanged.
 */

/**
 * A pressable control: [onClick] on a pointer node with no clip, the pressed fill drawn inside [shape]. [probe] is a
 * constant name ("lio-back", "rio-see-all"), told to [RiyoTouchProbe] in tests only. A tap always runs the [onClick] passed in
 * the latest composition (Look2LatestOnClickTest).
 */
fun Modifier.riyoPressable(
    role: Role,
    onClick: () -> Unit,
    shape: Shape,
    pressedFill: Color,
    probe: String,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    onClickLabel: String? = null,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Re-check R1, F1: a tap runs the onClick of the LATEST composition. The Compose compiler remembers the click lambda below
    // keyed on what it captures, compared by equals, and a reference to a local function (Tell Riyo's `::save`) equals an earlier
    // one whatever values it captured. So the lambda kept the FIRST onClick, and Tell Riyo stored the date read when Remember
    // first appeared. The lambda now reads this holder, which takes every new instance: its policy is referential, because
    // rememberUpdatedState's structural policy would also treat an "equal" reference as no change.
    val latest = remember { mutableStateOf(onClick, referentialEqualityPolicy()) }
    latest.value = onClick
    this
        .drawBehind { if (pressed && enabled) drawOutline(shape.createOutline(size, layoutDirection, this), pressedFill) }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClickLabel = onClickLabel, role = role) {
            RiyoTouchProbe.onClick?.invoke(probe)
            latest.value()
        }
}

/**
 * Tests only: told when a [riyoPressable] control's click fires, with its probe name. Null in the app, so nothing is recorded,
 * stored or sent; it carries no word a person typed (probe names are constants).
 */
internal object RiyoTouchProbe {
    @VisibleForTesting @Volatile var onClick: ((String) -> Unit)? = null
}

/**
 * E-21 (sheet R10 section 4.3): a switch drawn at the domain's size (Lio 42 × 25, Rio 40 × 23, Mio and the shared pages
 * 44 × 26), with `toggleable` on the outer node so Compose's 48 dp widening gives it its touch area (plan R5 section 3.5
 * rule 3). Material's Switch adds layout space itself, so it is not used on Look 1 routes. Look 1's M9 thumb rule is kept:
 * the checked thumb is `onPrimary`. When [onChange] is null the switch draws only (its row is the toggleable node).
 */
@Composable
fun RiyoSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, domain: RiyoDomain, modifier: Modifier = Modifier, enabled: Boolean = true,
               checkedTrack: Color? = null, checkedThumb: Color? = null, uncheckedTrack: Color? = null, uncheckedThumb: Color? = null) {
    val c = RiyoTheme.colors
    val m = RiyoMetricsFor(domain) ?: RiyoMetricsFor(RiyoDomain.SHARED)!!
    val track by animateColorAsState(if (checked) checkedTrack ?: c.primary else uncheckedTrack ?: c.surfaceMuted, tween(RiyoMotion.SHORT), label = "switchTrack")
    val thumbSize = m.switchHeight - 6.dp
    val travel = m.switchWidth - thumbSize - 6.dp
    val x by animateDpAsState(if (checked) travel else 0.dp, tween(RiyoMotion.SHORT), label = "switchThumb")
    Box(
        modifier
            .size(m.switchWidth, m.switchHeight)
            .background(track, CircleShape)
            .then(if (onChange != null) Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.padding(start = 3.dp).offset { IntOffset(x.roundToPx(), 0) }.size(thumbSize) // read in layout, as lint asks; the same rounding as offset(x)
            .background(if (checked) checkedThumb ?: c.onPrimary else uncheckedThumb ?: c.textMuted, CircleShape))
    }
}

/**
 * Plan R5 section 3.5 rule 3: the switch a Look 1 page draws. On a Look 1 route (a domain with metrics) the custom [RiyoSwitch] at
 * the domain's size with Compose's 48 dp widening; on a frozen (TODAY) route Material's Switch exactly as today.
 */
@Composable
fun RiyoDomainSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val d = com.riyo.app.ui.theme.LocalRiyoDomain.current
    if (d == RiyoDomain.TODAY) androidx.compose.material3.Switch(checked, onChange, modifier, enabled = enabled)
    else RiyoSwitch(checked, onChange, d, modifier, enabled)
}
