package com.riyo.app.data.repository

import android.content.Context
import com.riyo.app.AppContainer

/** RELEASE STUB. The pilot report exists only in debug builds (src/tools). Release builds no report and shares nothing. */
@Suppress("UNUSED_PARAMETER")
class PilotReporter(context: Context, c: AppContainer) {
    suspend fun text(): String = ""
    suspend fun share(): Boolean = false
}
