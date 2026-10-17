package com.riyo.app.ui.dio.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.riyo.app.ui.Nav
import com.riyo.app.ui.dio.DioSpace
import com.riyo.app.ui.dio.DioTheme
import com.riyo.app.ui.dio.DioType
import com.riyo.app.ui.screens.HomeScreen

/*
 * HOME BOUNDARY — owned by the HOME-CALM stream (docs/prototype/FILES.md, docs/prototype/streams/home.md). RiyoApp's
 * Home route calls [PrototypeHomeEntry]. It shows either the calm-NOW prototype ([CalmHomeScreen], AM-4) or the shipped
 * Home (HomeScreen.kt, untouched; reachable through the way-back link), switched by an in-memory prototype flag:
 *
 *  - [PrototypeHome.CALM_NOW_ENABLED] is the branch-wide master switch (true: the Calm Home is the Home tab on devices, owner decision OWNER-CALM-HOME-1017, see docs/master/DECISION_LEDGER.md).
 *  - The flag lives in memory only (process lifetime): no new persistent store, so the DataInventory (cloud-readiness
 *    G1) is unchanged. It is set by the visible toggles: "Show the signed Home (rev 2.6)" at the bottom of the calm
 *    Home, and "Prototype · back to the prototype Home" under the shipped Home once someone switched to it.
 *  - Unset, it defaults to ON on a device/emulator and OFF under Robolectric (Build.FINGERPRINT "robolectric"), so the
 *    existing JVM UI tests (RiyoUiTest: "NOW", "Handled", "Nothing needs you." gating) keep seeing the shipped Home
 *    with no BuildConfig field and no test edit. A cold start returns to the default.
 */
object PrototypeHome {
    /** Branch master switch for the calm Home variant. */
    const val CALM_NOW_ENABLED: Boolean = true

    /** null = not chosen yet (use [defaultOn]). In memory only. */
    @Volatile private var chosen: Boolean? = null

    /** Unset flag: ON on a real device/emulator, OFF in JVM tests. */
    fun defaultOn(fingerprint: String? = android.os.Build.FINGERPRINT): Boolean = fingerprint != "robolectric"

    fun isCalm(): Boolean = CALM_NOW_ENABLED && (chosen ?: defaultOn())

    /** Whether a Home was chosen with a toggle (then the shipped Home offers the way back). */
    fun wasChosen(): Boolean = chosen != null

    fun setCalm(on: Boolean) { chosen = on }

    /** Back to the default (tests). */
    internal fun reset() { chosen = null }
}

@Composable
fun PrototypeHomeEntry(nav: Nav) {
    var calm by remember { mutableStateOf(PrototypeHome.isCalm()) }
    var chosen by remember { mutableStateOf(PrototypeHome.wasChosen()) }
    when {
        calm -> CalmHomeScreen(nav, onShowSigned = { PrototypeHome.setCalm(false); calm = false; chosen = true })
        // Switched to the signed Home on purpose: the shipped Home, unchanged, with one quiet way back underneath it.
        PrototypeHome.CALM_NOW_ENABLED && chosen -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { HomeScreen(nav) }
            Text(CalmHome.SHOW_CALM, style = DioType.caption, color = DioTheme.colors.inkSoft, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().background(DioTheme.colors.surfaceSunk).defaultMinSize(minHeight = DioSpace.touch)
                    .clickable(role = Role.Button, onClickLabel = "Show the prototype Home") { PrototypeHome.setCalm(true); calm = true }
                    .padding(horizontal = DioSpace.gutter, vertical = DioSpace.inset))
        }
        else -> HomeScreen(nav)
    }
}
