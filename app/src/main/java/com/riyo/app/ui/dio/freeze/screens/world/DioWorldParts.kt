package com.riyo.app.ui.dio.freeze.screens.world

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoGlyph
import com.riyo.app.ui.dio.freeze.DioFreezeShape
import com.riyo.app.ui.dio.freeze.DioFreezeSpace
import com.riyo.app.ui.dio.freeze.DioFreezeTheme
import com.riyo.app.ui.dio.freeze.DioFreezeType
import com.riyo.app.ui.dio.freeze.GlassSurface
import com.riyo.app.ui.dio.freeze.SituationCard
import com.riyo.app.ui.dio.freeze.SituationLifecycle
import com.riyo.app.ui.dio.rememberDioCoverage
import java.time.ZoneId

/*
 * DIO FREEZE, WORLD STREAM — small private wrappers around the freeze components (no re-implementation). Each one is
 * listed as a REQUEST to the component owner in docs/prototype/freeze/screens/world.md.
 */

/** Pushes Riyo's current Visibility state into the screen's ViewModel (the model needs it for coverage). */
@Composable
internal fun PushVisibility(vm: DioWorldScreenViewModel, ui: DioWorldUi): VisibilityState {
    val coverage = rememberDioCoverage(paused = ui.paused, now = if (ui.now > 0) ui.now else System.currentTimeMillis())
    LaunchedEffect(coverage) { vm.visibility.value = coverage }
    return coverage
}

/** A freeze page: organic canvas, a lazy column inside the gutters, system bars respected. */
@Composable
internal fun WorldPage(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    com.riyo.app.ui.dio.freeze.DioFreezePage(modifier) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = DioFreezeSpace.gutter, end = DioFreezeSpace.gutter, bottom = DioFreezeSpace.section * 2),
            content = content,
        )
    }
}

/** The back row of a sub-page: a 48dp back button, then optional trailing content. */
@Composable
internal fun WorldTopBar(onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = DioFreezeSpace.tight), verticalAlignment = Alignment.CenterVertically) {
        com.riyo.app.ui.dio.freeze.DioIconButton(com.riyo.app.ui.design.RiyoGlyphs.Back, "Back", onBack)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** A small calm entry (Changes, Archive, Search, Apps): glass pill with a sign and a word, ≥48dp. */
@Composable
internal fun EntryPill(glyph: RiyoGlyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    Row(
        modifier.defaultMinSize(minHeight = DioFreezeSpace.touch).clip(DioFreezeShape.pill).background(c.glass)
            .border(1.dp, c.hairline, DioFreezeShape.pill)
            .clickable(role = Role.Button, onClickLabel = "Open $label", onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(glyph.vector, contentDescription = null, tint = c.energyInk, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(DioFreezeSpace.tight))
        Text(label, style = DioFreezeType.chip, color = c.ink, maxLines = 1)
    }
}

/** Riyo's current Visibility headline (paused, no access, disconnected, checking), with the existing screen to fix it. */
@Composable
internal fun VisibilityNotice(state: VisibilityState, nav: Nav, modifier: Modifier = Modifier) =
    VisibilityNotice(state, { nav.to(it) }, modifier)

/** Same, navigating through [go] (a route string), so the screen bodies can be shown without a NavController. */
@Composable
internal fun VisibilityNotice(state: VisibilityState, go: (String) -> Unit, modifier: Modifier = Modifier) {
    val (title, body) = Visibility.headline(state) ?: return
    val c = DioFreezeTheme.colors
    val action = when (state) {
        VisibilityState.NO_ACCESS -> "Turn on notification access" to Routes.ACCESS
        VisibilityState.PAUSED -> "Open privacy settings" to Routes.PRIVACY
        else -> null
    }
    com.riyo.app.ui.dio.freeze.DioFogMark(title, body, modifier,
        action = if (action != null) ({ com.riyo.app.ui.dio.freeze.CardAction(action.first, { go(action.second) }, c.coverageInk) }) else null)
}

/**
 * The footer of a situation in a list (SituationCard's footer slot): Riyo's hedged conversation line and a compact
 * lifecycle preview, each only when real.
 */
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.SituationStoryFooter(s: DioSituation, zone: ZoneId, showLifecycle: Boolean = true) {
    val c = DioFreezeTheme.colors
    DioAreaText.hedgedLine(s)?.let {
        Text(it, style = DioFreezeType.body, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = DioFreezeSpace.hair, end = DioFreezeSpace.hair, top = DioFreezeSpace.hair))
    }
    if (showLifecycle && s.stages.isNotEmpty() && s.grammar != com.riyo.app.domain.engine.dio.world.DioGrammar.SETTLED) {
        SituationLifecycle(s.stages, zone, Modifier.padding(top = DioFreezeSpace.tight))
    }
}

/** Opens an app's launcher activity (the UnknownCard's "Open source"); does nothing when the app can't be opened. */
internal fun openApp(ctx: android.content.Context, pkg: String) {
    runCatching {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)?.let(ctx::startActivity)
    }
}
