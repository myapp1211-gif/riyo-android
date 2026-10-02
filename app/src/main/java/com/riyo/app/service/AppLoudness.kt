package com.riyo.app.service

import java.util.concurrent.ConcurrentHashMap

/**
 * Whether an app's latest notification could make a sound or pop up (Android's importance for it, as the
 * listener's ranking reports it). Only used to say "still pings, make it silent" for apps you send
 * straight to Riyo. In memory only: it fills again with the next notification; nothing about content.
 */
object AppLoudness {
    private val loud = ConcurrentHashMap<String, Boolean>()

    fun record(pkg: String, makesSound: Boolean) { loud[pkg] = makesSound }

    /** True = still pings, false = silent, null = not seen since Riyo started. */
    fun of(pkg: String): Boolean? = loud[pkg]

    fun clear() = loud.clear()
}
