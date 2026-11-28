package com.riyo.app.look1

import com.riyo.app.ui.LOOK1_ROUTES
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.centre.CentreRoutes
import com.riyo.app.ui.lookFor
import com.riyo.app.ui.theme.RiyoLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** N2 (plan R3; sheet e.2, the route table): lookFor is LOOK1 for exactly the listed routes and TODAY for everything else. */
class Look1RouteTableTest {
    /**
     * Written out: the sheet's 21 routes (a.0.2 as answered in Q1 to Q3 and Q9 (a)) and, by Master's Q2 choice under the owner's
     * standing build delegation, Rio's rio/dates, rio/people and rio/people/add: 24.
     */
    private val written = setOf(
        "lio", "rio", "mio",
        "lio/collection/{id}", "lio/left-out", "lio/period/{key}", "lio/settings", "mirror",
        "people/{personId}", "people",
        "me", "profile", "settings", "settings/{section}", "privacy", "diagnostics", "modes", "modes/contacts-only/people", "apps", "learning", "access",
        "rio/dates", "rio/people", "rio/people/add",
        // Restated in the circles build (circles phase 0 R4, under the owner's standing build delegation (Master's pin P-27)): circles' two routes.
        "rio/circles", "rio/circles/{circleUid}",
        // Restated in the MB-2 build (MB-2 phase 0 R5 F-20, under the owner's standing build delegation (Master's pin P-21 of the MB-2 plan)): Mio's six inner routes.
        "mio/subscriptions", "mio/autopay", "mio/record/{id}?from={list}", "mio/add/{list}", "mio/record/{id}/payment", "mio/record/{id}/edit",
    )

    private fun constants(o: Any): Map<String, String> = o.javaClass.declaredFields
        .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
        .associate { it.isAccessible = true; it.name to it.get(null) as String }

    @Test fun look1_isExactlyTheWrittenList() {
        assertEquals(32, written.size)                                  // P-21 (Master's pin, MB-2): was 26 (the six Mio inner routes added)
        assertEquals(written, LOOK1_ROUTES)
        written.forEach { assertEquals(it, RiyoLook.LOOK1, lookFor(it)) }
    }

    @Test fun everyOtherRoute_isToday() {
        val routes = constants(Routes)
        assertTrue("Routes has its constants (${routes.size})", routes.size >= 42)
        routes.values.filter { it !in written }.forEach { assertEquals(it, RiyoLook.TODAY, lookFor(it)) }
        constants(DioRoutes).values.forEach { assertEquals(it, RiyoLook.TODAY, lookFor(it)) }
        constants(CentreRoutes).values.forEach { assertEquals(it, RiyoLook.TODAY, lookFor(it)) }
        listOf("dio/", "dio/x", null, "", "an/unknown/route", "people/1", "settings/NOTIFICATIONS").forEach { assertEquals("$it", RiyoLook.TODAY, lookFor(it)) }
        // Every Routes constant is classified one way or the other (N3 holds the graph to it).
        assertEquals(routes.values.toSet(), routes.values.filter { it in LOOK1_ROUTES || it in FROZEN_ROUTES }.toSet())
    }

    @Test fun look1AndFrozen_doNotOverlap_andNoLook1RouteIsUnderDio() {
        assertEquals(18, FROZEN_ROUTES.size)
        assertTrue(LOOK1_ROUTES.intersect(FROZEN_ROUTES).isEmpty())
        assertTrue(LOOK1_ROUTES.none { it.startsWith("dio/") })
        FROZEN_ROUTES.forEach { assertEquals(it, RiyoLook.TODAY, lookFor(it)) }
    }
}
