package com.riyo.app.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestinationDsl
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.riyo.app.ui.theme.LocalRiyoDomain
import com.riyo.app.ui.theme.LocalRiyoLook
import com.riyo.app.ui.theme.RiyoDomainScope
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoLookScope
import com.riyo.app.ui.theme.RiyoProbeSite
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.riyoLookProbe

/*
 * Look 1's routes (the owner's f.1 line, the sheet's a.0.2 as answered in Q1 to Q3 and Q9 (a), and Master's Q2 choice: Rio's
 * Birthdays and dates, People and Add someone). Built from Routes constants only. Every other route, null and every dio/ route
 * are frozen (TODAY). The look is chosen here at composition time and never stored.
 */
val LOOK1_ROUTES: Set<String> = setOf(
    Routes.ACCESS, Routes.ME, Routes.MIO, Routes.RIO, Routes.PEOPLE, Routes.PERSON,
    Routes.RIO_DATES, Routes.RIO_PEOPLE, Routes.RIO_ADD_SOMEONE,
    // Signed RIO Amendment A (circles phase 0 R4, F-19): the Circles list and one circle; the sheet's a.0 rule needs them listed.
    Routes.RIO_CIRCLES, Routes.RIO_CIRCLE,
    Routes.LIO, Routes.LIO_COLLECTION, Routes.LIO_LEFT_OUT, Routes.LIO_PERIOD, Routes.MIRROR,
    Routes.DIAGNOSTICS, Routes.LEARNING, Routes.APPS, Routes.PRIVACY, Routes.SETTINGS, Routes.SETTINGS_SECTION, Routes.LIO_SETTINGS,
    Routes.MODES, Routes.CONTACTS_ONLY_PEOPLE, Routes.PROFILE,
    // Mio MB-2 (MB-2 phase 0 R5, F-20): Mio's six inner pages, Look 1 routes like the tab; registered only through mioGraph.
    Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.MIO_RECORD, Routes.MIO_ADD, Routes.MIO_PAYMENT, Routes.MIO_EDIT,
)

/**
 * Look 2 (plan R5 N-3): Mio's six inner pages, named here so that Mio's inner routes stay named only by ui/mio, RiyoApp.kt and
 * this file (MB-2's OQ-10 a, RouteBGuardsTest.oq10). ui/RiyoBarRoutes.kt reads these sets and names no Mio route itself.
 */
internal val MIO_INNER_ROUTES: Set<String> = setOf(Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.MIO_RECORD, Routes.MIO_ADD, Routes.MIO_PAYMENT, Routes.MIO_EDIT)

/** Master's Q-N4 (a): the three Mio pages with a text field on the page itself (MB-2's forms, ui/mio/recurring/RecurringForms.kt). */
internal val MIO_FORM_ROUTES: Set<String> = setOf(Routes.MIO_ADD, Routes.MIO_EDIT, Routes.MIO_PAYMENT)

/** LOOK1 only for a listed route pattern; TODAY for everything else (unknown, null and every dio/ route included). */
fun lookFor(route: String?): RiyoLook = if (route != null && route in LOOK1_ROUTES) RiyoLook.LOOK1 else RiyoLook.TODAY

/**
 * Every route registered through [Look1Graph], recorded when the graph is built. Route patterns only (the Routes constants):
 * nothing a person typed, nothing shown and nothing stored. The NavGraph walk test ties it to [lookFor].
 */
internal object Look1Registry {
    private val routes = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    val registered: Set<String> get() = synchronized(routes) { routes.toSet() }
    internal fun record(route: String) { routes += route }
    /** Tests only. */
    internal fun reset() { routes.clear() }
}

/**
 * The Look 1 receiver (plan R3 section 2.1, W1): it wraps a [NavGraphBuilder] and is not one, so inside a `look1 { }` block
 * `composable(...)` resolves to this one member. Each destination still lands in the same flat graph under the same route; its
 * content is composed inside [RiyoLookScope] (LOOK1) on one layout-neutral box that carries the test probe.
 */
@NavDestinationDsl
internal class Look1Graph internal constructor(private val builder: NavGraphBuilder) {
    fun composable(
        route: String,
        arguments: List<NamedNavArgument> = emptyList(),
        content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
    ) {
        Look1Registry.record(route)
        builder.composable(route, arguments) { entry ->
            val scope = this
            RiyoLookScope(RiyoLook.LOOK1) {
                // Look 2 (plan R5 C-4): the route's domain (ui/RiyoBarRoutes.kt), one CompositionLocal and one probe key, no layout node.
                RiyoDomainScope(domainFor(route)) {
                    Box(
                        Modifier.riyoLookProbe(RiyoProbeSite.DESTINATION, look = LocalRiyoLook.current,
                            ground = RiyoTheme.colors.background, content = LocalContentColor.current, domain = LocalRiyoDomain.current),
                        propagateMinConstraints = true,
                    ) { scope.content(entry) }
                }
            }
        }
    }
}

/** Registers the block's destinations through [Look1Graph]; it opens no nested navigation graph. */
internal inline fun NavGraphBuilder.look1(block: Look1Graph.() -> Unit) { Look1Graph(this).block() }
