package com.riyo.app.service

import android.content.Context
import java.io.File

/**
 * RELEASE STUB. The real class lives in src/tools and is compiled into debug builds only. Release records nothing about
 * how Riyo itself is used. The only thing this does is delete what an earlier build may have left behind
 * (`files/pilot/usage.tsv`, `cache/pilot/`), so an update leaves no usage log on the phone.
 */
object PilotUsage {
    fun init(context: Context) {
        runCatching { File(context.filesDir, "pilot/usage.tsv").delete() }
        runCatching { File(context.cacheDir, "pilot").deleteRecursively() }
    }
    fun started() {}
    fun stopped() {}
    fun screen(route: String?) {}
    fun clear() {}
}
