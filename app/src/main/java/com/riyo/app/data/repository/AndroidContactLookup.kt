package com.riyo.app.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * The optional contacts check. Answers only "is this a saved contact?" when the user turned it on
 * AND granted the permission; otherwise null (no effect). Looks up a phone number or an exact
 * display name; keeps a small in-memory cache of yes/no answers (nothing is stored on disk).
 */
class AndroidContactLookup(private val context: Context) : ContactLookup {
    /** Mirrors the setting; updated by the app when it changes. */
    @Volatile var enabled: Boolean = false
        set(value) { field = value; cache.clear() }

    private val cache = ConcurrentHashMap<String, Boolean>()
    private val phone = Regex("""^\+?[\d\s\-()]{7,}$""")

    override fun isContact(displayName: String): Boolean? {
        if (!enabled) return null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val key = displayName.trim()
        if (key.isEmpty()) return null
        return cache.getOrPut(key.lowercase()) { runCatching { lookup(key) }.getOrDefault(false) }
    }

    private fun lookup(name: String): Boolean {
        val resolver = context.contentResolver
        if (phone.matches(name)) {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(name))
            return resolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)?.use { it.count > 0 } ?: false
        }
        return resolver.query(
            ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts._ID),
            "${ContactsContract.Contacts.DISPLAY_NAME} = ? COLLATE NOCASE", arrayOf(name), null,
        )?.use { it.count > 0 } ?: false
    }
}
