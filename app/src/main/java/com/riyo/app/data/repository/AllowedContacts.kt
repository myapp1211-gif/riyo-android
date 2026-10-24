package com.riyo.app.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.riyo.app.domain.engine.AllowedPerson
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/*
 * A19-4: who is "allowed" under Contacts only, answered from MEMORY. The relay path asks [AllowedLookup.isAllowed], which reads one
 * volatile snapshot and never queries Contacts. The snapshot is rebuilt off the main thread and outside the relay lock when the mode
 * turns on, when the list changes, and lazily at most every 15 minutes ([ensureFresh]). Phone numbers are read only to match a
 * number-shaped sender and live in this snapshot only: never written anywhere. Fail closed: unresolved, unreadable, no permission,
 * a deleted contact, a group's title: none of them match.
 */

/** What the relay needs: a yes/no from memory, and a non-blocking request to keep the set fresh. */
interface AllowedLookup {
    fun isAllowed(sender: String?): Boolean
    fun ensureFresh(people: List<AllowedPerson>, includeStarred: Boolean)
}

/** One contact as the phone describes it now. [phones] and [starred] are read for matching only. */
data class ResolvedContact(val key: String, val name: String, val phones: List<String>, val starred: Boolean)

/** The phone's Contacts, behind an interface so tests inject a fake. */
interface ContactsSource {
    fun permissionGranted(): Boolean
    /** The contacts with these lookup keys, plus every starred one when [includeStarred]. Throws when Contacts can't be read. */
    fun resolve(keys: Collection<String>, includeStarred: Boolean): List<ResolvedContact>
    /** The picker's search by display name (no phone numbers). */
    fun search(query: String, limit: Int): List<ResolvedContact> = emptyList()
}

class AllowedContacts(
    private val source: ContactsSource,
    private val now: () -> Long = System::currentTimeMillis,
    private val runOffMain: (() -> Unit) -> Unit = DEFAULT_RUNNER,
    /** The contacts permission is gone: the caller clears the name snapshots (the keys stay). */
    private val onPermissionLost: () -> Unit = {},
    /** The phone's current names for the allowed keys, to refresh the display snapshots. */
    private val onNames: (Map<String, String>) -> Unit = {},
) : AllowedLookup {
    enum class Status { UNRESOLVED, OK, NO_PERMISSION, UNREADABLE }

    private class Snap(
        val status: Status, val names: Set<String>, val digits: Set<String>, val missing: Set<String>,
        val resolved: Map<String, String>, val builtAt: Long, val listKey: String,
    )

    @Volatile private var snap: Snap? = null
    private val inFlight = AtomicBoolean(false)
    @Volatile private var lostNotified = false
    private var lastNamed: Map<String, String>? = null

    val status: Status get() = snap?.status ?: Status.UNRESOLVED
    /** Allowed people the phone no longer has ("no longer in your contacts"). */
    fun missingKeys(): Set<String> = snap?.missing.orEmpty()
    /** key -> the phone's current display name, for allowed people only (starred ones are never listed). */
    fun resolvedNames(): Map<String, String> = snap?.resolved.orEmpty()
    /** How many of [all] share [name] (normalised): the picker's same-name note, derived from the phone, never stored. */
    fun sameNameCount(name: String, all: List<ResolvedContact>): Int = all.count { norm(it.name) == norm(name) }

    override fun isAllowed(sender: String?): Boolean {
        val s = snap?.takeIf { it.status == Status.OK } ?: return false
        val t = sender?.trim().orEmpty()
        if (t.isEmpty()) return false
        if (PHONE.matches(t)) return last10(t)?.let { it in s.digits } == true
        return norm(t) in s.names
    }

    override fun ensureFresh(people: List<AllowedPerson>, includeStarred: Boolean) {
        val key = listKey(people, includeStarred)
        val cur = snap
        if (cur != null && cur.listKey == key && now() - cur.builtAt < (if (cur.status == Status.OK) REFRESH_MS else RETRY_MS)) return
        if (!inFlight.compareAndSet(false, true)) return
        runOffMain { try { rebuild(people, includeStarred) } finally { inFlight.set(false) } }
    }

    /** Resolves now (blocking: callers run it off the main thread). */
    @Synchronized fun rebuild(people: List<AllowedPerson>, includeStarred: Boolean) {
        val key = listKey(people, includeStarred)
        if (!source.permissionGranted()) { permissionLost(key); return }
        lostNotified = false
        val found = try {
            source.resolve(people.map { it.key }, includeStarred)
        } catch (e: Exception) {
            snap = Snap(Status.UNREADABLE, emptySet(), emptySet(), emptySet(), emptyMap(), now(), key)
            return
        }
        val allowedKeys = people.map { it.key }.toSet()
        val names = found.map { norm(it.name) }.filter { it.isNotEmpty() }.toSet()
        val digits = found.flatMap { it.phones }.mapNotNull { last10(it) }.toSet()
        val resolved = found.filter { it.key in allowedKeys }.associate { it.key to it.name }
        snap = Snap(Status.OK, names, digits, allowedKeys - found.map { it.key }.toSet(), resolved, now(), key)
        // Only when the phone's names changed since the last snapshot: no store write at every 15-minute refresh.
        if (resolved.isNotEmpty() && resolved != lastNamed) runCatching { onNames(resolved) }
        lastNamed = resolved
    }

    /**
     * Revocation is noticed at process start and when the tile or the app is opened (Android ends the process when a permission is
     * revoked): true the first time it finds the permission gone. Keys stay, names are cleared, matching fails closed.
     */
    @Synchronized fun noticeRevocation(): Boolean {
        if (source.permissionGranted()) { lostNotified = false; return false }
        if (lostNotified) return false
        permissionLost(snap?.listKey.orEmpty())
        return true
    }

    private fun permissionLost(key: String) {
        snap = Snap(Status.NO_PERMISSION, emptySet(), emptySet(), emptySet(), emptyMap(), now(), key)
        lastNamed = null                      // the caller clears the stored names: the next resolve must write them back
        if (!lostNotified) { lostNotified = true; runCatching { onPermissionLost() } }
    }

    /** Erase everything / tests: forget the set. */
    fun invalidate() { snap = null; lostNotified = false; lastNamed = null }

    private fun listKey(people: List<AllowedPerson>, starred: Boolean) = people.map { it.key }.sorted().joinToString("|") + "#" + starred

    companion object {
        const val REFRESH_MS = 15 * 60_000L
        private const val RETRY_MS = 60_000L
        private val PHONE = Regex("""^\+?[\d\s\-()]{7,}$""")
        /** Trimmed, case-folded, inner whitespace collapsed (the name rule AndroidContactLookup already uses, plus spacing). */
        fun norm(s: String) = s.trim().lowercase().replace(Regex("""\s+"""), " ")
        /** The last 10 digits of a number (at least 7 digits), so +91 and 0 prefixes match; null when it is not number-like. */
        fun last10(s: String): String? = s.filter { it.isDigit() }.takeIf { it.length >= 7 }?.takeLast(10)
        private val EXECUTOR = Executors.newSingleThreadExecutor { r -> Thread(r, "riyo-allowed-contacts").apply { isDaemon = true } }
        private val DEFAULT_RUNNER: (() -> Unit) -> Unit = { job -> EXECUTOR.execute { job() } }
    }
}

/** The real Contacts. Read on this phone when needed; nothing is written. Uses the already-optional READ_CONTACTS only. */
class AndroidContactsSource(private val context: Context) : ContactsSource {
    override fun permissionGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    override fun resolve(keys: Collection<String>, includeStarred: Boolean): List<ResolvedContact> {
        if (!permissionGranted()) return emptyList()
        if (keys.isEmpty() && !includeStarred) return emptyList()
        val r = context.contentResolver
        val where = buildList {
            if (keys.isNotEmpty()) add("${ContactsContract.Contacts.LOOKUP_KEY} IN (${keys.joinToString(",") { "?" }})")
            if (includeStarred) add("${ContactsContract.Contacts.STARRED} = 1")
        }.joinToString(" OR ")
        val ids = ArrayList<Long>()
        val base = ArrayList<ResolvedContact>()
        // Query 1: who they are (id, lookup key, display name, starred).
        val cursor = r.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.STARRED),
            where, keys.toTypedArray(), null,
        ) ?: error("contacts provider unavailable")
        cursor.use { c ->
            while (c.moveToNext()) {
                ids += c.getLong(0)
                base += ResolvedContact(c.getString(1).orEmpty(), c.getString(2).orEmpty(), emptyList(), c.getInt(3) == 1)
            }
        }
        if (ids.isEmpty()) return emptyList()
        // Query 2: their numbers, to match a number-shaped sender. Held in memory only.
        val phones = HashMap<Long, MutableList<String>>()
        ids.chunked(500).forEach { chunk ->
            r.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} IN (${chunk.joinToString(",") { "?" }})", chunk.map { it.toString() }.toTypedArray(), null,
            )?.use { c ->
                while (c.moveToNext()) phones.getOrPut(c.getLong(0)) { ArrayList() } += c.getString(1).orEmpty()
            }
        }
        return base.mapIndexed { i, rc -> rc.copy(phones = phones[ids[i]].orEmpty()) }
    }

    override fun search(query: String, limit: Int): List<ResolvedContact> {
        if (!permissionGranted()) return emptyList()
        val q = query.trim()
        val out = ArrayList<ResolvedContact>()
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.STARRED),
            if (q.isEmpty()) null else "${ContactsContract.Contacts.DISPLAY_NAME} LIKE ?", if (q.isEmpty()) null else arrayOf("%$q%"),
            "${ContactsContract.Contacts.DISPLAY_NAME} COLLATE NOCASE ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) out += ResolvedContact(c.getString(0).orEmpty(), c.getString(1).orEmpty(), emptyList(), c.getInt(2) == 1)
        }
        return out.filter { it.key.isNotEmpty() && it.name.isNotBlank() }
    }
}
