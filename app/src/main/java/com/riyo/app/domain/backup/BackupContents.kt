package com.riyo.app.domain.backup

import java.util.Base64

/** Contract v2.3 #50: the fixed entry names of the full backup file. A name not listed here is refused on restore. */
object FullBackupEntries {
    const val FORMAT = "riyo-full-backup"
    const val FORMAT_VERSION = 1
    const val DATABASE = "db/riyo.db"
    const val DATABASE_KEY = "db/passphrase"
    const val ID_SALT = "id/salt"
    const val SETTINGS = "settings.tsv"
    /** v1.1 Moments bundle: one entry per Moment photo, `photos/<moment uid>`, the JPEG as Riyo keeps it (opened). */
    const val PHOTO_PREFIX = "photos/"
    val ALL = setOf(BackupBundle.MANIFEST, DATABASE, DATABASE_KEY, ID_SALT, SETTINGS)

    /** Contract v2.3 #51 (b): one entry per sealed letter, `letters/<uid>`, the letter's record as Riyo keeps it (opened). */
    const val LETTER_PREFIX = "letters/"

    /** Contract v2.3 #53: one entry per Moment voice note, `voices/<moment uid>`, the AAC audio as recorded (opened). */
    const val VOICE_PREFIX = "voices/"

    /** The Moment uid of a voice entry, or null when [name] isn't one. */
    fun voiceUid(name: String): String? = name.takeIf { it.startsWith(VOICE_PREFIX) }?.removePrefix(VOICE_PREFIX)?.takeIf { Regex("[A-Za-z0-9_-]{1,80}").matches(it) }

    /** Contract v2.3 #52: the Riyo Year counts ledger, opened (content-free: day keys, kinds, stages, counts). */
    const val YEAR = "year/ledger"

    /** The letter uid of a letter entry, or null when [name] isn't one. */
    fun letterUid(name: String): String? = name.takeIf { it.startsWith(LETTER_PREFIX) }?.removePrefix(LETTER_PREFIX)?.takeIf { Regex("[A-Za-z0-9_-]{1,80}").matches(it) }

    /** The Moment uid of a photo entry, or null when [name] isn't one. */
    fun photoUid(name: String): String? = name.takeIf { it.startsWith(PHOTO_PREFIX) }?.removePrefix(PHOTO_PREFIX)?.takeIf { Regex("[A-Za-z0-9_-]{1,80}").matches(it) }
}

/**
 * What the backup says about itself. Plain `key=value` lines (no JSON library, so it is read the same on the JVM and the phone).
 * [settingsLeftOut]: settings values that couldn't be opened when the file was made and so aren't in it (said on restore,
 * never silent).
 */
data class BackupManifest(
    val createdAt: Long,
    val appVersionCode: Long,
    val databaseVersion: Int,
    val settingsLeftOut: Int,
    val format: String = FullBackupEntries.FORMAT,
    val formatVersion: Int = FullBackupEntries.FORMAT_VERSION,
) {
    fun encode(): String = listOf(
        "format=$format", "formatVersion=$formatVersion", "createdAt=$createdAt", "appVersionCode=$appVersionCode",
        "databaseVersion=$databaseVersion", "settingsLeftOut=$settingsLeftOut",
    ).joinToString("\n", postfix = "\n")

    companion object {
        /** Null when it isn't a Riyo full backup manifest. */
        fun decode(text: String): BackupManifest? {
            val m = text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            if (m["format"] != FullBackupEntries.FORMAT) return null
            return BackupManifest(
                createdAt = m["createdAt"]?.toLongOrNull() ?: return null,
                appVersionCode = m["appVersionCode"]?.toLongOrNull() ?: return null,
                databaseVersion = m["databaseVersion"]?.toIntOrNull() ?: return null,
                settingsLeftOut = m["settingsLeftOut"]?.toIntOrNull() ?: return null,
                formatVersion = m["formatVersion"]?.toIntOrNull() ?: return null,
            )
        }
    }
}

/** One stored setting, by its DataStore type. [sealed]: stored encrypted on the phone ("e1:"), carried opened inside the backup. */
sealed class SettingValue {
    data class Str(val value: String, val sealed: Boolean = false) : SettingValue()
    data class StrSet(val values: Set<String>, val sealed: Set<String> = emptySet()) : SettingValue()
    data class Int32(val value: Int) : SettingValue()
    data class Int64(val value: Long) : SettingValue()
    data class Bool(val value: Boolean) : SettingValue()
    data class F32(val value: Float) : SettingValue()
    data class F64(val value: Double) : SettingValue()
}

/**
 * Contract v2.3 #50: Riyo's settings, carried across phones. A value sealed by this phone's Keystore can't be opened on another
 * phone, so it is opened when the backup is made (it stays encrypted inside the backup file) and sealed again by the new phone
 * on restore. A value that can't be opened is left out and counted; on restore, a value that can't be sealed again stops the
 * restore (never written in plaintext).
 */
object SettingsTransfer {
    private const val SEALED_PREFIX = "e1:"
    private val b64 = Base64.getEncoder()
    private val unb64 = Base64.getDecoder()

    class Exported(val values: Map<String, SettingValue>, val leftOut: Int)

    /** From the phone's stored values; [open] opens one "e1:" value (null = it can't be opened). */
    fun export(stored: Map<String, Any>, open: (String) -> String?): Exported {
        var leftOut = 0
        val out = sortedMapOf<String, SettingValue>()
        for ((k, v) in stored) {
            val value: SettingValue? = when (v) {
                is String -> if (v.startsWith(SEALED_PREFIX)) open(v)?.let { SettingValue.Str(it, sealed = true) } else SettingValue.Str(v)
                is Set<*> -> {
                    val plain = mutableSetOf<String>(); val sealed = mutableSetOf<String>(); var ok = true
                    v.filterIsInstance<String>().forEach { e ->
                        if (e.startsWith(SEALED_PREFIX)) { val o = open(e); if (o == null) ok = false else { plain += o; sealed += o } } else plain += e
                    }
                    if (ok) SettingValue.StrSet(plain, sealed) else null
                }
                is Int -> SettingValue.Int32(v)
                is Long -> SettingValue.Int64(v)
                is Boolean -> SettingValue.Bool(v)
                is Float -> SettingValue.F32(v)
                is Double -> SettingValue.F64(v)
                else -> null
            }
            if (value == null) leftOut++ else out[k] = value
        }
        return Exported(out, leftOut)
    }

    /** To what the new phone stores; [seal] seals one value with this phone's key (null = it can't, and the restore stops). */
    fun toStored(values: Map<String, SettingValue>, seal: (String) -> String?): Map<String, Any> = values.mapValues { (k, v) ->
        when (v) {
            is SettingValue.Str -> if (v.sealed) seal(v.value) ?: throw SealFailed(k) else v.value
            is SettingValue.StrSet -> v.values.map { e -> if (e in v.sealed) seal(e) ?: throw SealFailed(k) else e }.toSet()
            is SettingValue.Int32 -> v.value
            is SettingValue.Int64 -> v.value
            is SettingValue.Bool -> v.value
            is SettingValue.F32 -> v.value
            is SettingValue.F64 -> v.value
        }
    }

    class SealFailed(val key: String) : IllegalStateException("a setting couldn't be sealed on this phone")

    /** One line per setting: key, type, value (Base64 where it is text). */
    fun encode(values: Map<String, SettingValue>): String = values.toSortedMap().entries.joinToString("") { (k, v) ->
        val key = enc(k)
        when (v) {
            is SettingValue.Str -> "$key\t${if (v.sealed) "S!" else "S"}\t${enc(v.value)}\n"
            is SettingValue.StrSet -> "$key\tSET\t" + v.values.sorted().joinToString(",") { e -> (if (e in v.sealed) "!" else "") + enc(e) } + "\n"
            is SettingValue.Int32 -> "$key\tI\t${v.value}\n"
            is SettingValue.Int64 -> "$key\tL\t${v.value}\n"
            is SettingValue.Bool -> "$key\tB\t${v.value}\n"
            is SettingValue.F32 -> "$key\tF\t${java.lang.Float.floatToRawIntBits(v.value)}\n"
            is SettingValue.F64 -> "$key\tD\t${java.lang.Double.doubleToRawLongBits(v.value)}\n"
        }
    }

    /** Null when any line is damaged (the restore is refused; nothing half-applied). */
    fun decode(text: String): Map<String, SettingValue>? = runCatching {
        text.lines().filter { it.isNotEmpty() }.associate { line ->
            val parts = line.split('\t')
            require(parts.size == 3)
            val (k, t, raw) = parts
            dec(k) to when (t) {
                "S" -> SettingValue.Str(dec(raw))
                "S!" -> SettingValue.Str(dec(raw), sealed = true)
                "SET" -> {
                    val items = if (raw.isEmpty()) emptyList() else raw.split(',')
                    val all = items.map { e -> dec(e.removePrefix("!")) }
                    SettingValue.StrSet(all.toSet(), items.filter { it.startsWith("!") }.map { dec(it.removePrefix("!")) }.toSet())
                }
                "I" -> SettingValue.Int32(raw.toInt())
                "L" -> SettingValue.Int64(raw.toLong())
                "B" -> SettingValue.Bool(raw.toBooleanStrict())
                "F" -> SettingValue.F32(java.lang.Float.intBitsToFloat(raw.toInt()))
                "D" -> SettingValue.F64(java.lang.Double.longBitsToDouble(raw.toLong()))
                else -> error("type")
            }
        }
    }.getOrNull()

    private fun enc(s: String) = b64.encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun dec(s: String) = String(unb64.decode(s), Charsets.UTF_8)
}
