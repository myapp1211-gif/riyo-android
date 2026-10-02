package com.riyo.app.service

import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap

/**
 * SOURCE IDENTITY — the one place Riyo turns a package name into what the user recognises: the app's own label
 * and icon, from Android's PackageManager (on the phone; no logo service, no internet, no hard-coded logos).
 *
 * The package name is the identity. Labels and icons are only how it looks; an app that is uninstalled or unknown
 * falls back to the name Riyo stored when the notification arrived, and never crashes.
 *
 * Cached: labels for the process, icons in a bounded LRU (decoded once at a fixed size), misses retried after a while
 * (an app installed later gets its icon).
 */
object AppIdentityResolver {
    /** Icons are decoded once at this size and scaled by Compose. */
    const val ICON_PX = 96
    private const val MAX_ICONS = 160
    private const val MISS_RETRY_MS = 10 * 60_000L

    private val labels = ConcurrentHashMap<String, String>()
    private val icons = object : LruCache<String, ImageBitmap>(MAX_ICONS) {}
    private val misses = ConcurrentHashMap<String, Long>()

    /** The app's own name, or [fallback] (the stored name, else the package's last segment) when Android doesn't know it. */
    fun label(context: Context, pkg: String, fallback: String? = null): String {
        labels[pkg]?.let { return it }
        val found = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().takeIf { it.isNotBlank() }
        }.getOrNull()
        return if (found != null) found.also { labels[pkg] = it } else fallback?.takeIf { it.isNotBlank() } ?: fallbackName(pkg)
    }

    /** Already decoded (no work): for a first frame without waiting. */
    fun cachedIcon(pkg: String): ImageBitmap? = icons.get(pkg)

    /** The app's icon, decoded once; null when the app isn't installed (callers draw a letter instead). Call off the main thread. */
    fun icon(context: Context, pkg: String, now: Long = System.currentTimeMillis()): ImageBitmap? {
        icons.get(pkg)?.let { return it }
        misses[pkg]?.let { if (now - it < MISS_RETRY_MS) return null }
        val bmp = runCatching {
            context.packageManager.getApplicationIcon(pkg).toBitmap(ICON_PX, ICON_PX).asImageBitmap()
        }.getOrNull()
        if (bmp != null) { icons.put(pkg, bmp); misses.remove(pkg) } else misses[pkg] = now
        return bmp
    }

    fun isInstalled(context: Context, pkg: String): Boolean = runCatching {
        context.packageManager.getApplicationInfo(pkg, 0); true
    }.getOrElse { it !is PackageManager.NameNotFoundException && false }

    /** "com.whatsapp.w4b" → "W4b": only when nothing better is known. */
    fun fallbackName(pkg: String): String = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }

    /** For tests. */
    internal fun clear() { labels.clear(); icons.evictAll(); misses.clear() }
}
