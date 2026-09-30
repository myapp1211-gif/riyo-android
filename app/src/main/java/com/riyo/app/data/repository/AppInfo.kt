package com.riyo.app.data.repository

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/** An app's name and what it declares itself to be (Android's `ApplicationInfo.category`). */
interface AppInfoSource {
    val ownPackage: String
    fun label(pkg: String): String
    /** `ApplicationInfo.CATEGORY_*`, or null when undefined / unknown. */
    fun declaredCategory(pkg: String): Int?
}

class AndroidAppInfo(private val context: Context) : AppInfoSource {
    private val labels = ConcurrentHashMap<String, String>()
    private val categories = ConcurrentHashMap<String, Int>()
    override val ownPackage: String = context.packageName

    override fun label(pkg: String): String = labels.getOrPut(pkg) {
        val pm = context.packageManager
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg.substringAfterLast('.'))
    }

    override fun declaredCategory(pkg: String): Int? = categories.getOrPut(pkg) {
        runCatching { context.packageManager.getApplicationInfo(pkg, 0).category }.getOrDefault(-1)
    }.takeIf { it >= 0 }
}
