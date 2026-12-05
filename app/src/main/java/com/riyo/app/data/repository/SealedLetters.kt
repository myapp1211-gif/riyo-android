package com.riyo.app.data.repository

import com.riyo.app.data.local.DurableFiles
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

/**
 * Contract v2.3 #51 (b) SEALED LETTERS, a Lio record: a letter you write and seal until a day you choose. Until that day Riyo
 * shows only that it exists, its day and who it is to (if you chose someone); its words can't be read in Riyo. From that day it
 * opens. Letter text is your own words: displayed, never analysed, counted or sent to another domain (#49). A letter may be
 * addressed to a person in your directory; Riyo never contacts them.
 *
 * One file per letter, `files/letters/<uid>`, sealed by this phone's Keystore (never plaintext). Forgetting a letter deletes its
 * file; Erase Everything deletes the folder; the full backup file carries them. Riyo never deletes a letter on its own diagnosis:
 * one it can't open is kept and counted as unreadable.
 */
class SealedLetters(private val dir: File, private val cipher: () -> SecretCipher = { SecretBox.cipher }) {

    data class Letter(
        val uid: String,
        val writtenAt: Long,
        val opensOn: LocalDate,
        val text: String,
        /** The Core Person uid you addressed it to, or null. */
        val toPersonUid: String? = null,
        /** "Tell me when it opens": one private notification on the day (also off when the global switch is). */
        val notify: Boolean = true,
    ) {
        fun isOpen(today: LocalDate): Boolean = !today.isBefore(opensOn)
    }

    /** What the screens get. [text] is null until the letter has opened: a sealed letter's words never leave this class. */
    data class Shown(val uid: String, val writtenAt: Long, val opensOn: LocalDate, val toPersonUid: String?, val notify: Boolean, val text: String?)

    class Read(val letters: List<Letter>, val unreadable: Int)

    enum class Refused { EMPTY, TOO_LONG, NOT_LATER, TOO_FAR, NOT_SEALED, TOO_MANY }

    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes.asStateFlow()

    /** Seals a new letter. Null = kept; otherwise why it wasn't (nothing is written then). */
    @Synchronized fun seal(text: String, opensOn: LocalDate, today: LocalDate, toPersonUid: String?, notify: Boolean, now: Long): Refused? {
        val words = text.trim()
        if (words.isEmpty()) return Refused.EMPTY
        if (words.length > MAX_CHARS) return Refused.TOO_LONG
        if (!opensOn.isAfter(today)) return Refused.NOT_LATER
        if (opensOn.isAfter(today.plusYears(MAX_YEARS))) return Refused.TOO_FAR
        if ((dir.list()?.size ?: 0) >= MAX_LETTERS) return Refused.TOO_MANY
        val l = Letter(UUID.randomUUID().toString(), now, opensOn, words, toPersonUid?.takeIf { it.isNotBlank() }, notify)
        if (!write(l)) return Refused.NOT_SEALED
        return null
    }

    private fun write(l: Letter): Boolean {
        val sealed = runCatching { cipher().seal(encode(l).toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return false
        DurableFiles.write(File(dir, l.uid), sealed)
        _changes.value++
        return true
    }

    fun read(): Read {
        var bad = 0
        val all = dir.listFiles()?.filter { it.isFile && safe(it.name) }.orEmpty().mapNotNull { f ->
            runCatching { decode(String(cipher().open(f.readBytes()), Charsets.UTF_8)) }.getOrNull()?.takeIf { it.uid == f.name } ?: run { bad++; null }
        }
        return Read(all.sortedWith(compareBy({ it.opensOn }, { it.writtenAt })), bad)
    }

    /** The letters as the screens may show them on [today]. */
    fun shown(today: LocalDate): Pair<List<Shown>, Int> = read().let { r ->
        r.letters.map { Shown(it.uid, it.writtenAt, it.opensOn, it.toPersonUid, it.notify, it.text.takeIf { _ -> it.isOpen(today) }) } to r.unreadable
    }

    @Synchronized fun setNotify(uid: String, on: Boolean) {
        val l = read().letters.firstOrNull { it.uid == uid } ?: return
        if (l.notify != on) write(l.copy(notify = on))
    }

    /** "Forget this letter": gone now. */
    @Synchronized fun forget(uid: String) {
        if (!safe(uid)) return
        File(dir, uid).delete(); DurableFiles.syncDirectory(dir); _changes.value++
    }

    @Synchronized fun forgetAll() { dir.deleteRecursively(); _changes.value++ }

    /** For the full backup file: each letter as stored by this phone, opened (the backup file is encrypted with its own password). */
    fun forBackup(): Map<String, ByteArray> = read().letters.associate { it.uid to encode(it).toByteArray(Charsets.UTF_8) }

    /** For a restore: the plain record as the backup carries it, or null when it isn't one. */
    fun checkFromBackup(uid: String, plain: ByteArray): Boolean = safe(uid) && runCatching { decode(String(plain, Charsets.UTF_8)) }.getOrNull()?.uid == uid

    companion object {
        const val DIR = com.riyo.app.data.backup.RestoreFiles.LETTERS_DIR
        const val MAX_CHARS = 5000
        const val MAX_YEARS = 50L
        const val MAX_LETTERS = 500
        private val UID = Regex("[A-Za-z0-9_-]{1,80}")
        fun safe(uid: String) = UID.matches(uid)

        fun of(context: android.content.Context) = SealedLetters(File(context.filesDir, DIR))

        /** The hour of the day a letter's notification comes, on its opening day. */
        const val ALERT_HOUR = 9

        /** The notice key of a letter's one notification (kept in the "noticed" list once it was shown, so it is never shown twice). */
        fun alertKey(uid: String) = "letter:$uid"

        /** The next notification time among [letters] still to be announced, or null. */
        fun nextAlertAt(letters: List<Letter>, noticed: Set<String>, zone: java.time.ZoneId): Long? =
            letters.filter { it.notify && alertKey(it.uid) !in noticed }
                .minOfOrNull { it.opensOn.atTime(ALERT_HOUR, 0).atZone(zone).toInstant().toEpochMilli() }

        /** The letters whose notification is due at [now] (their day has come at [ALERT_HOUR] or later) and not yet shown. */
        fun alertsDue(letters: List<Letter>, noticed: Set<String>, now: Long, zone: java.time.ZoneId): List<Letter> =
            letters.filter { it.notify && alertKey(it.uid) !in noticed && it.opensOn.atTime(ALERT_HOUR, 0).atZone(zone).toInstant().toEpochMilli() <= now }

        private val b64 = Base64.getEncoder()
        private val unb64 = Base64.getDecoder()

        /** Plain `key=value` lines; the words are base64 so any text (any script, new lines) survives. */
        fun encode(l: Letter): String = listOf("v=1", "uid=${l.uid}", "writtenAt=${l.writtenAt}", "opensOn=${l.opensOn}", "to=${l.toPersonUid.orEmpty()}",
            "notify=${l.notify}", "text=" + b64.encodeToString(l.text.toByteArray(Charsets.UTF_8))).joinToString("\n", postfix = "\n")

        fun decode(s: String): Letter? {
            val m = s.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            if (m["v"] != "1") return null
            val uid = m["uid"]?.takeIf { safe(it) } ?: return null
            return Letter(uid, m["writtenAt"]?.toLongOrNull() ?: return null, runCatching { LocalDate.parse(m["opensOn"]) }.getOrNull() ?: return null,
                runCatching { String(unb64.decode(m["text"]), Charsets.UTF_8) }.getOrNull() ?: return null,
                m["to"]?.takeIf { it.isNotBlank() }, m["notify"] != "false")
        }
    }
}
