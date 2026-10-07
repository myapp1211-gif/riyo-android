package com.riyo.app.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event as E
import androidx.core.content.ContextCompat
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind

/**
 * Life 4A: the dates people already saved in Contacts (birthdays, anniversaries), read only when the
 * user asks Riyo to look: the name and the date, never a contact ID (RIO contract v2.0 #40).
 * Nothing here is stored; the repository keeps only what the user confirms.
 */
interface ContactDates {
    fun permitted(): Boolean
    fun events(): List<ContactEvent>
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
                arrayOf(ContactsContract.Data.DISPLAY_NAME, E.START_DATE, E.TYPE),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${E.TYPE} IN (?, ?)",
                arrayOf(E.CONTENT_ITEM_TYPE, E.TYPE_BIRTHDAY.toString(), E.TYPE_ANNIVERSARY.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                    val (month, day, year) = LifeMoments.parseContactDate(c.getString(1)) ?: continue
                    val kind = if (c.getInt(2) == E.TYPE_ANNIVERSARY) MomentKind.ANNIVERSARY else MomentKind.BIRTHDAY
                    out += ContactEvent(name, kind, month, day, year)
                }
            }
        }
        return out
    }
}
