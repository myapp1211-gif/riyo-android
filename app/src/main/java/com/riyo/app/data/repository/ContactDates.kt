package com.riyo.app.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event as E
import android.provider.ContactsContract.CommonDataKinds.Phone as P
import androidx.core.content.ContextCompat
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind

/**
 * Life 4A: the dates people already saved in Contacts (birthdays, anniversaries), read only when the
 * user asks Riyo to look, and a number read only at the moment the user taps Call or Message.
 * Nothing here is stored; the repository keeps only what the user confirms.
 */
interface ContactDates {
    fun permitted(): Boolean
    fun events(): List<ContactEvent>
    /** The contact's primary number, for the dialler the user then presses call in. Never stored. */
    fun phone(contactKey: String): String?
    /** A contact picked with the system picker (no permission needed): its lookup key and name. */
    fun resolvePicked(uri: Uri): Pair<String, String>?
}

class AndroidContactDates(private val context: Context) : ContactDates {
    override fun permitted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    override fun events(): List<ContactEvent> {
        if (!permitted()) return emptyList()
        val out = ArrayList<ContactEvent>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.LOOKUP_KEY, ContactsContract.Data.DISPLAY_NAME, E.START_DATE, E.TYPE),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${E.TYPE} IN (?, ?)",
                arrayOf(E.CONTENT_ITEM_TYPE, E.TYPE_BIRTHDAY.toString(), E.TYPE_ANNIVERSARY.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0) ?: continue
                    val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    val (month, day, year) = LifeMoments.parseContactDate(c.getString(2)) ?: continue
                    val kind = if (c.getInt(3) == E.TYPE_ANNIVERSARY) MomentKind.ANNIVERSARY else MomentKind.BIRTHDAY
                    out += ContactEvent(key, name, kind, month, day, year)
                }
            }
        }
        return out
    }

    override fun phone(contactKey: String): String? {
        if (!permitted()) return null
        return runCatching {
            context.contentResolver.query(P.CONTENT_URI, arrayOf(P.NUMBER), "${ContactsContract.Data.LOOKUP_KEY} = ?", arrayOf(contactKey),
                "${P.IS_SUPER_PRIMARY} DESC, ${P.IS_PRIMARY} DESC")?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    override fun resolvePicked(uri: Uri): Pair<String, String>? = runCatching {
        context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) (c.getString(0) ?: return@use null) to (c.getString(1) ?: "") else null }
    }.getOrNull()
}
