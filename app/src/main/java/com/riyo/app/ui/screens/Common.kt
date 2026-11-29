package com.riyo.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.RiyoIconButton
import com.riyo.app.ui.design.riyoBleed
import com.riyo.app.ui.theme.RiyoSpacing
import com.riyo.app.ui.theme.RiyoTheme

/**
 * The Riyo screen frame (Phase 3D): the title belongs to the content and scrolls with it (as on the
 * reference board), with a quiet subtitle; secondary screens get a round back button. One scrolling
 * list with the standard gutter, so every screen shares spacing and rhythm. [header] stays pinned
 * under the title (e.g. Srio's range selector); [top] replaces nothing and sits above the title
 * (e.g. Home's brand bar).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RiyoScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    snackbar: SnackbarHostState? = null,
    header: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    top: (@Composable () -> Unit)? = null,
    titleShown: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    // Look 2 (plan R5 C-2; E-01, E-02, E-08, P-01, OC-30 (a)): on Look 1 routes the domain's one-row header; TODAY is today's, below.
    val m = com.riyo.app.ui.theme.RiyoDomainLook.metrics
    if (m != null) { RiyoDomainScaffold(title, onBack, actions, snackbar, header, subtitle, top, m, content, titleShown); return }
    val c = RiyoTheme.colors
    Scaffold(
        containerColor = c.background,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = RiyoSpacing.gutter, end = RiyoSpacing.gutter,
                top = padding.calculateTopPadding() + RiyoSpacing.xs,
                bottom = padding.calculateBottomPadding() + RiyoSpacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(RiyoSpacing.xs),
        ) {
            item(key = "riyo-top") {
                Column(Modifier.fillMaxWidth().padding(bottom = RiyoSpacing.xs)) {
                    if (onBack != null) {
                        Row(Modifier.fillMaxWidth().padding(bottom = RiyoSpacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                            RiyoIconButton(RiyoGlyphs.Back, "Back", onClick = onBack)
                            Spacer(Modifier.weight(1f))
                            actions()
                        }
                    }
                    if (top != null) top()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            // [titleShown] false draws no title at all (Mio's Not found page has no title, V-11), never an empty heading.
                            if (titleShown) Text(
                                title,
                                style = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
                                color = c.textPrimary,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        }
                        if (onBack == null) { Spacer(Modifier.width(RiyoSpacing.xs)); actions() }
                    }
                }
            }
            if (header != null) stickyHeader(key = "riyo-header") {
                Box(Modifier.fillMaxWidth().background(c.background).padding(vertical = RiyoSpacing.xs)) { header() }
            }
            content()
        }
    }
}

@Composable
fun rememberSnackbar(): SnackbarHostState = remember { SnackbarHostState() }

/**
 * Look 2 (plan R5 C-2): RiyoScaffold on a Look 1 route. One row: a bare back in the domain's box, the title centred or at the
 * start, the subtitle in the domain's second text (E-08, P-01); the gutter 16 (E-01) and the domain's block gap (E-02). Words,
 * order, actions and the pinned header are as today. Short messages keep Look 1's snackbar colours in the toast's form, a pill
 * with 14 / 700 words and 18 x 12 padding, and keep their action, so Undo stays (OC-30 (a), F-f).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RiyoDomainScaffold(
    title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit, snackbar: SnackbarHostState?, header: (@Composable () -> Unit)?,
    subtitle: String?, top: (@Composable () -> Unit)?, m: com.riyo.app.ui.theme.RiyoMetrics, content: LazyListScope.() -> Unit,
    titleShown: Boolean = true,
) {
    val c = RiyoTheme.colors
    val d = com.riyo.app.ui.theme.RiyoDomainLook.colors!!
    Scaffold(
        containerColor = c.background,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) { data -> RiyoToastSnackbar(data) } },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = m.gutter, end = m.gutter,
                top = padding.calculateTopPadding() + RiyoSpacing.xxs,
                bottom = padding.calculateBottomPadding() + RiyoSpacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(m.blockGap),
        ) {
            item(key = "riyo-top") {
                Column(Modifier.fillMaxWidth()) {
                    if (onBack != null) {
                        // The header's bare icons sit 4 dp from the screen edge, as the preview's header row (LiveScreens.kt:120).
                        Box(Modifier.fillMaxWidth().riyoBleed(m.gutter - 4.dp)) {
                            com.riyo.app.ui.design.RiyoDomainTopBar(title, subtitle, onBack, m, d.secondText, actions, titleShown)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().heightIn(min = m.topBarMinHeight), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                // MB-2's [titleShown] (V-11) is kept on the domain scaffold: false draws no title at all, never an empty heading.
                                if (titleShown) Text(title, style = m.tabTitle ?: m.topBarTitle, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                                if (subtitle != null) Text(subtitle, style = m.topBarSubtitle, color = d.secondText)
                            }
                            Spacer(Modifier.width(RiyoSpacing.xs)); actions()
                        }
                    }
                    if (top != null) top()
                }
            }
            if (header != null) stickyHeader(key = "riyo-header") {
                Box(Modifier.fillMaxWidth().background(c.background).padding(vertical = RiyoSpacing.xs)) { header() }
            }
            content()
        }
    }
}

/** OC-30 (a): the toast's form for a snackbar, in Look 1's approved snackbar colours (the scheme's inverse roles), action kept. */
@Composable
private fun RiyoToastSnackbar(data: androidx.compose.material3.SnackbarData) {
    val c = RiyoTheme.colors
    val ground = if (c.isDark) c.cream else c.textPrimary
    val ink = if (c.isDark) c.background else c.cream
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.background(ground, androidx.compose.foundation.shape.CircleShape).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(data.visuals.message, color = ink, style = androidx.compose.ui.text.TextStyle(fontFamily = com.riyo.app.ui.theme.Manrope,
                fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            data.visuals.actionLabel?.let { a ->
                Spacer(Modifier.width(12.dp))
                androidx.compose.material3.TextButton(onClick = { data.performAction() }) { Text(a, color = ink, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold) }
            }
        }
    }
}
