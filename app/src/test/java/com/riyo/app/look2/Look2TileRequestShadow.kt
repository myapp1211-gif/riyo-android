package com.riyo.app.look2

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowStatusBarManager
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.function.Consumer

/**
 * Test only (131 fix round, Master's ruling 6): Robolectric 4.14.1 has no requestAddTileService, so "Add to Quick Settings"
 * (HomeShortcuts.requestTile) asks a status bar service that is not there and nothing can be seen. This shadow records each request
 * (the tile's service class) and answers nothing: no outcome is made up, so the page stays as it is. L2-T4 (d) reads a request
 * as the control's observable effect. The real prompt is checked on a device in the LP-30 check.
 */
@Implements(value = StatusBarManager::class, minSdk = 33)
class Look2TileRequestShadow : ShadowStatusBarManager() {
    @Implementation
    protected fun requestAddTileService(service: ComponentName, label: CharSequence, icon: Icon, executor: Executor, callback: Consumer<Int>) {
        requests += service.className
    }

    companion object {
        /** The tile services asked for since the last clear. */
        @JvmField val requests: MutableList<String> = CopyOnWriteArrayList()
    }
}
