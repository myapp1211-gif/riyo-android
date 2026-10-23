package com.riyo.app.ui.dio.freeze

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.PrototypeMarker
import java.time.ZoneId

/*
 * DIO FREEZE — COMPONENT GALLERY (route dio/freeze/gallery). Visual QA of every freeze component in Night and Dawn.
 *
 * THE ONLY PLACE NON-REAL VALUES APPEAR: the sample instances below are constructed here, in this file only, and the
 * page says so at the top ("Component gallery · sample values"). Sample apps and titles are generic ("Sample shop"),
 * never a real brand. Reachable only from the prototype footer (not from any production entry).
 */
object DioFreezeRoutes {
    const val GALLERY = "dio/freeze/gallery"
}

/** Registers the gallery route. Called from the prototype graph (wiring is a Master/foundation REQUEST). */
fun NavGraphBuilder.dioFreezeRoutes(nav: Nav) {
    composable(DioFreezeRoutes.GALLERY) { DioFreezeGalleryScreen(onBack = nav::back) }
}

/** A18: whether this is a debuggable build (the only build that may reach the gallery, which draws fog and gap text). */
fun isDebuggableBuild(context: android.content.Context): Boolean =
    (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

const val GALLERY_LABEL = "Component gallery · sample values"

private object GallerySamples {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN

    fun now(): Long = 1_760_000_000_000L // a fixed instant, so the gallery is identical on every run

    private fun stage(label: String, reached: Boolean, current: Boolean, at: Long?) = DioStage(label, reached, current, at)

    fun situations(now: Long): List<DioSituation> {
        fun s(id: String, title: String, type: DioSituationType, area: String, grammar: DioGrammar, status: String, src: String,
              ago: Long, stages: List<DioStage> = emptyList(), confidence: Float = 0.9f, coverage: DioCoverage = DioCoverage.COVERED) =
            DioSituation(
                id = "gallery:$id", title = title, type = type, areaId = area, state = "ACTIVE", grammar = grammar, statusLine = status,
                changeType = null, sources = listOf(src), evidenceCount = 3, startedAt = now - 3 * 24 * HOUR, updatedAt = now - ago,
                expectedNext = null, expiresAt = null, confidence = confidence, coverage = coverage, stages = stages,
                actions = listOf("Open source"), interpretation = null,
            )
        val day = 24 * HOUR
        return listOf(
            s("order", "Sample order", DioSituationType.DELIVERY, "SHOPPING", DioGrammar.HAPPENING, "Out for delivery", "sample.shop", 2 * HOUR,
                listOf(stage("Ordered", true, false, now - 3 * day), stage("Packed", true, false, now - 2 * day), stage("Shipped", true, false, now - day),
                    stage("Out for delivery", true, true, now - 2 * HOUR), stage("Delivered", false, false, null))),
            s("flight", "Sample flight", DioSituationType.FLIGHT, "TRAVEL_DELIVERY", DioGrammar.HAPPENING, "Gate changed", "sample.airline", 5 * HOUR,
                listOf(stage("Booked", true, false, now - 5 * day), stage("Check-in", true, true, now - 5 * HOUR), stage("Boarding", false, false, null), stage("Departed", false, false, null))),
            s("bill", "Sample bill", DioSituationType.BILL, "FINANCE", DioGrammar.NEEDS_ME, "Due today", "sample.bank", 4 * HOUR),
            s("chat", "Sample conversation", DioSituationType.CONVERSATION, "PERSONAL", DioGrammar.NEEDS_ME, "Appears to be trying to reach you", "sample.chat", 40 * MIN),
            s("ride", "Sample ride", DioSituationType.RIDE, "TRAVEL_DELIVERY", DioGrammar.SETTLED, "Completed", "sample.rides", day),
            s("hotel", "Sample booking", DioSituationType.TRAVEL_BOOKING, "TRAVEL_DELIVERY", DioGrammar.SETTLED, "Confirmed", "sample.stays", 2 * day),
            s("meeting", "Sample meeting", DioSituationType.MEETING, "WORK", DioGrammar.HAPPENING, "Tomorrow", "sample.calendar", 6 * HOUR),
            s("unknown", "Sample unclassified", DioSituationType.OTHER, "OTHER", DioGrammar.UNKNOWN, "Not sure yet", "sample.unknown", 3 * HOUR, confidence = 0f),
        )
    }

    fun areas(): List<DioAreaSummary> {
        fun a(id: String, label: String, needs: Int, hap: Int, settled: Int, act: Float, cov: DioCoverage = DioCoverage.COVERED) =
            DioAreaSummary(areaId = id, label = label, needsMeCount = needs, happening = hap, settledRecentCount = settled, activityLevel = act, coverage = cov, lastChanged = null)
        return listOf(
            a("FINANCE", "Money", 1, 0, 2, 0.55f), a("WORK", "Work", 0, 1, 0, 0.35f), a("PERSONAL", "Personal", 1, 2, 1, 1f),
            a("OTHER", "Other", 0, 0, 0, 0f), a("SHOPPING", "Shopping", 0, 1, 3, 0.8f), a("NEWS", "News", 0, 0, 0, 0.1f),
            a("SOCIAL", "Social", 0, 0, 1, 0.25f, DioCoverage.PARTIAL), a("TRAVEL_DELIVERY", "Travel", 0, 1, 2, 0.6f),
            a("ENTERTAINMENT", "Entertainment", 0, 0, 0, 0f, DioCoverage.NOT_OBSERVED),
        )
    }

    fun changes(now: Long) = listOf(
        DioChange("gallery:bill", DioChangeType.NEEDS_YOU, "Sample bill", "Due today", now - 4 * HOUR, "FINANCE"),
        DioChange("gallery:order", DioChangeType.PROGRESSED, "Sample order", "Shipped → Out for delivery", now - 2 * HOUR, "SHOPPING"),
        DioChange("gallery:flight", DioChangeType.CHANGED, "Sample flight", "Gate changed", now - 5 * HOUR, "TRAVEL_DELIVERY"),
        DioChange("gallery:ride", DioChangeType.SETTLED, "Sample ride", "Completed", now - 26 * HOUR, "TRAVEL_DELIVERY"),
    )

    fun label(pkg: String): String = when (pkg) {
        "sample.shop" -> "Sample shop"; "sample.airline" -> "Sample airline"; "sample.bank" -> "Sample bank"
        "sample.chat" -> "Sample chat"; "sample.rides" -> "Sample rides"; "sample.stays" -> "Sample stays"
        "sample.calendar" -> "Sample calendar"; else -> "Sample app"
    }
}

@Composable
fun DioFreezeGalleryScreen(onBack: () -> Unit) {
    var dark by rememberSaveable { mutableStateOf(true) }
    androidx.compose.runtime.CompositionLocalProvider(com.riyo.app.ui.dio.LocalPrototypeMarkers provides true) {
        DioFreezeThemeScope(dark) { GalleryBody(dark, { dark = it }, onBack) }
    }
}

@Composable
private fun GalleryBody(dark: Boolean, setDark: (Boolean) -> Unit, onBack: () -> Unit) {
    val c = DioFreezeTheme.colors
    val now = remember { GallerySamples.now() }
    val zone = remember { ZoneId.of("Asia/Kolkata") }
    val sit = remember { GallerySamples.situations(now) }
    val areas = remember { GallerySamples.areas() }
    val changes = remember { GallerySamples.changes(now) }
    val world = remember { DioWorld(areas, sit, changes, now - 8 * 3_600_000L, listOf((now - 3 * 3_600_000L)..(now - 2 * 3_600_000L))) }
    val label = GallerySamples::label
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }

    DioFreezePage {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = DioFreezeSpace.gutter),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = DioFreezeSpace.tight)) {
                CardAction("Back", onBack, c.energyInk)
                Spacer(Modifier.weight(1f))
                PrototypeMarker()
            }
            Text("Dio", style = DioFreezeType.display, color = c.ink, modifier = Modifier.semantics { heading() })
            Text("Your digital world, in flow.", style = DioFreezeType.tagline, color = c.inkSoft)
            Spacer(Modifier.height(DioFreezeSpace.tight))
            Text(GALLERY_LABEL, style = DioFreezeType.chip, color = c.coverageInk)
            Spacer(Modifier.height(DioFreezeSpace.tight))
            FilterChips(listOf(DioFilter("night", "Night"), DioFilter("dawn", "Dawn")), if (dark) "night" else "dawn", { setDark(it == "night") })

            Section("DigitalWorld · AreaNode · AreaBadge · AreaActivityGlow")
            DigitalWorld(areas, onOpen = { _, _ -> })

            Section("CoverageBanner")
            CoverageBanner(world.coverageGaps.first(), now, zone, onReview = {})

            Section("WhileAwayCard · ChangeCard")
            WhileAwayCard(changes, world.lastLooked, now, zone, onOpen = {}, onSeeAll = {}, limit = 3)

            Section("FilterChips")
            FilterChips(listOf(DioFilter("all", "All"), DioFilter("apps", "Apps"), DioFilter("areas", "Areas"), DioFilter("threads", "Threads", 3)), filter, { filter = it })

            NeedsMeSection(sit, label, now, zone, onOpen = {})
            HappeningSection(sit, label, now, zone, onOpen = {})
            SettledSection(sit, label, now, zone, onOpen = {})

            Section("UnknownCard")
            UnknownCard(sit.first { it.grammar == DioGrammar.UNKNOWN }, label, now, zone, onOpenSource = {}, onUseful = {})

            Section("SituationScene (every type)")
            DioSituationType.entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = DioFreezeSpace.tight), horizontalArrangement = Arrangement.spacedBy(DioFreezeSpace.tight)) {
                    row.forEach { t ->
                        Column(Modifier.weight(1f)) {
                            SituationScene(t, Modifier.fillMaxWidth().height(84.dp).clip(DioFreezeShape.thumb))
                            Text(t.name.lowercase().replace('_', ' '), style = DioFreezeType.meta, color = c.inkSoft)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Section("SituationScene (hero) · SituationLifecycle")
            val hero = sit.first()
            Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(28.dp))) {
                SituationScene(hero.type, Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.BottomStart).padding(DioFreezeSpace.inset)) {
                    Text(hero.statusLine, style = DioFreezeType.headline, color = c.ink)
                }
            }
            Spacer(Modifier.height(DioFreezeSpace.gap))
            GlassSurface(Modifier.fillMaxWidth()) { SituationLifecycle(hero.stages, zone) }
            Spacer(Modifier.height(DioFreezeSpace.tight))
            GlassSurface(Modifier.fillMaxWidth()) { SituationLifecycle(sit[1].stages, zone) }

            Section("SearchSurface")
            SearchSurface(query, { query = it }, DioSearchIntents.suggest(query, world, label), onIntent = {})

            Section("ArchiveItem")
            sit.filter { it.grammar == DioGrammar.SETTLED }.forEach { ArchiveItem(it, label, zone, onOpen = {}) }

            Section("SourceBadge · AppProvenanceRow")
            Row { SourceBadge("Sample shop"); Spacer(Modifier.width(DioFreezeSpace.tight)); SourceBadge("Sample chat", more = 2) }
            DioAppProvenance.of(sit).take(4).forEach { AppProvenanceRow(it, label(it.source), onOpen = {}) }

            Section("GlassSurface")
            GlassSurface(Modifier.fillMaxWidth()) { Text("Glass", style = DioFreezeType.rowTitle, color = c.ink); Text("Translucent fill, hairline border, no blur.", style = DioFreezeType.body, color = c.inkSoft) }
            Spacer(Modifier.height(DioFreezeSpace.tight))
            GlassSurface(Modifier.fillMaxWidth(), strong = true) { Text("Glass, strong", style = DioFreezeType.rowTitle, color = c.ink) }
            Section("DayDial (SAMPLE values, prototype)")
            Text(com.riyo.app.ui.dio.dial.DialSamples.LABEL, style = DioFreezeType.meta, color = c.coverageInk)
            com.riyo.app.ui.theme.RiyoTheme(dark = dark) {
                var picked by remember { mutableStateOf<String?>(null) }
                com.riyo.app.ui.dio.dial.DialSamples.all().forEach { (name, dialSpec) ->
                    Text(name, style = DioFreezeType.meta, color = c.inkSoft)
                    com.riyo.app.ui.dio.dial.DayDial(
                        spec = dialSpec, selectedId = picked, onSelect = { picked = it },
                        contentDescription = "Sample day dial: $name", modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(DioFreezeSpace.section * 2))
        }
    }
}

@Composable
private fun Section(title: String) = DioFreezeSectionHeader(title)

// A18: debug gallery only. This banner words a gap, so no release screen uses it.
/** An observation interruption in the period: a fog mark (hatched), the exact window, and a way to review coverage. */
@Composable
internal fun CoverageBanner(gap: LongRange, now: Long, zone: ZoneId, onReview: (() -> Unit)?, modifier: Modifier = Modifier) {
    val c = DioFreezeTheme.colors
    DioFogMark(
        title = "Your digital world may be incomplete.",
        body = "Riyo couldn't observe activity from ${DioTime.point(gap.first, now, zone)} to ${DioTime.point(gap.last, now, zone)}.",
        modifier = modifier,
        action = if (onReview != null) ({ CardAction("Review coverage", onReview, c.coverageInk, Modifier.padding(start = 22.dp)) }) else null,
    )
}

