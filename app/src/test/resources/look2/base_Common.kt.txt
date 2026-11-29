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
