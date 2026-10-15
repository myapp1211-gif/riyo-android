package com.riyo.app.ui.dio.home

import androidx.compose.runtime.Composable
import com.riyo.app.ui.Nav
import com.riyo.app.ui.screens.HomeScreen

/*
 * HOME BOUNDARY — owned by the HOME-CALM stream (docs/prototype/FILES.md). RiyoApp's Home route calls this. Today it is
 * exactly the shipped Home. The Home stream builds the calm-NOW prototype variant (AM-4: planner NOW as compact lines;
 * NEXT/LATER and notification-derived objects move to Dio) in NEW files in this package and switches here, behind
 * [CALM_NOW_ENABLED], leaving HomeScreen.kt untouched so the rev 2.6 Home stays one flag away.
 */
object PrototypeHome {
    /** Off until the Home stream lands its variant. */
    const val CALM_NOW_ENABLED: Boolean = false
}

@Composable
fun PrototypeHomeEntry(nav: Nav) {
    HomeScreen(nav)
}
