package com.riyo.app.look1

import com.riyo.app.ui.Routes

/**
 * Plan R3 M4 (b), R2 L7: the 18 frozen Routes registrations, in the test sources because only N2 and N3 read them. Every dio/
 * route is frozen by prefix. A route that is in neither this set nor LOOK1_ROUTES, and not under dio/, fails N3.
 */
internal val FROZEN_ROUTES: Set<String> = setOf(
    Routes.ONBOARDING, Routes.HOME, Routes.SPIO, Routes.HISTORY, Routes.WORTH, Routes.LEDGER, Routes.TRIO, Routes.SPACE, Routes.NOTIFICATION,
    Routes.TRIO_SETTINGS, Routes.SRIO, Routes.SPIO_SIGNAL, Routes.LEARNED, Routes.CENTRE, Routes.SRIO_EXPERIMENTS, Routes.SRIO_NOTICED,
    Routes.THREAD, Routes.BEHAVIOUR,
)
