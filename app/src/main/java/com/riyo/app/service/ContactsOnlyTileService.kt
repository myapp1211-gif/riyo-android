package com.riyo.app.service

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.riyo.app.AppContainer
import com.riyo.app.MainActivity
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.ContactsOnlyCopy
import com.riyo.app.domain.engine.ContactsOnlyState
import com.riyo.app.domain.engine.TimerChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * The one place Contacts only is switched (the app's card and the Quick Settings tile both use it): the precondition (A19-2), the
 * stored switch, and telling the shade to recompute. It never asks for a permission and never touches Do Not Disturb.
 */
class ContactsOnlyController(private val c: AppContainer, private val healthOf: (suspend () -> ContactsOnly.Health)? = null) {
    suspend fun health(): ContactsOnly.Health = healthOf?.invoke() ?: run {
        val prefs = c.settings.current()
        ContactsOnly.Health(relayOn = prefs.relayActive, notificationAccess = NotificationAccess.isGranted(c.appContext),
            watching = RiyoNotificationListener.connected == true, canNotify = c.relay.canNotify(), storageOk = c.storageUsable())   // S6: a read failure too
    }

    /** The state to show now (a reading of the stored setting, the clock and the live health; never proof). */
    suspend fun state(now: Long = System.currentTimeMillis()): ContactsOnlyState =
        ContactsOnly.state(runCatching { c.settings.current().contactsOnly }.getOrNull(), now, health())

    /** Switches on with [choice], or returns why it refused (relay off, no notification access, Riyo can't notify). */
    suspend fun switchOn(choice: TimerChoice, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): ContactsOnly.Block? {
        ContactsOnly.refusal(health())?.let { return it }
        c.settings.setContactsOnly(true, ContactsOnly.untilFor(choice, now, zone), choice)
        changed()
        return null
    }

    suspend fun switchOff() { c.settings.setContactsOnly(false, 0L, null); changed() }

    private suspend fun changed() {
        val s = c.settings.current()
        if (s.contactsOnly.isOn(System.currentTimeMillis())) c.allowed.ensureFresh(s.allowedContacts, s.contactsOnly.includeStarred)
        c.relay.contactsOnlyChanged()
        runCatching { c.relay.refreshDashboard() }
    }
}

/**
 * Quick Settings tile (A19-10): "Contacts only", separate from the mode tile. It shows on, off (with the end time) or "Not working",
 * and a tap toggles it, subject to the precondition. Android calls the callbacks only when the user adds, removes or views the tile, so
 * what it shows is a reading, not proof; Settings never presents it as a live view. It needs no permission and plays no sound.
 */
class ContactsOnlyTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        // Only the exception class: a throwable's message could carry a contact name.
        android.util.Log.w("Riyo", "Contacts only tile task failed: ${e.javaClass.simpleName}")
    })
    private val container get() = (application as RiyoApplication).container
    private val controller get() = ContactsOnlyController(container, healthOverride)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            container.allowed.noticeRevocation()            // revocation is noticed on tile open as well (Android ends the process on revoke)
            render(controller.state())
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val s = runCatching { container.settings.current() }.getOrNull()
            val now = System.currentTimeMillis()
            if (s != null && s.contactsOnly.isOn(now)) { controller.switchOff(); render(controller.state()); return@launch }
            val refused = controller.switchOn(s?.contactsOnlyLastChoice ?: TimerChoice.DEFAULT)
            render(controller.state())
            if (refused != null) openRiyo()          // the app says why (A19-2)
        }
    }

    // The Intent overload is used only below API 34 (the PendingIntent one is used from 34).
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openRiyo() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(com.riyo.app.ui.LaunchRoute.EXTRA, com.riyo.app.ui.Routes.MODES)
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }

    private suspend fun render(state: ContactsOnlyState) = withContext(Dispatchers.Main) {
        val tile = qsTile ?: return@withContext
        tile.label = ContactsOnlyCopy.TITLE
        val sub = ContactsOnlyCopy.tileSubtitle(state, ZoneId.systemDefault())
        if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = sub
        // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the screen-reader text of the tile.
        tile.contentDescription = "${ContactsOnlyCopy.TITLE}: $sub. Tap to switch."
        tile.state = if (state == ContactsOnlyState.Off) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Tests only: the live health the precondition reads. */
        @Volatile internal var healthOverride: (suspend () -> ContactsOnly.Health)? = null
    }
}
