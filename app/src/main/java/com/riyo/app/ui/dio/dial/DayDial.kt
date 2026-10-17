package com.riyo.app.ui.dio.dial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riyo.app.domain.engine.dio.dial.DialSpec

/*
 * DIO DAY DIAL: the drawn dial. STREAM B OWNS THIS FILE (stub on the base branch). See DialSpec.kt for what every mark means.
 *
 * Contract for the screens (Stream C): a square, fills the width it is given, no internal scrolling, no continuous animation
 * (redraw only when [spec] or [selectedId] changes; the "now" hand may move once a minute because [spec] changes).
 * [selectedId] highlights one arc (full strength, thicker) and dims the others; null = all at rest. A tap on an arc or
 * its head calls [onSelect] with its id; a tap elsewhere calls [onSelect] with null.
 * Accessibility: the canvas is decorative (the list below it is the accessible surface), so it exposes ONE semantics node
 * with [contentDescription], a plain sentence the screen supplies; it must not be focusable per arc.
 */
@Composable
fun DayDial(
    spec: DialSpec,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier.aspectRatio(1f))
}
