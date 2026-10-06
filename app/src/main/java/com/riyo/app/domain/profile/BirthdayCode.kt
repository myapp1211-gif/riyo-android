package com.riyo.app.domain.profile

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Base64
import java.util.Locale
import kotlin.random.Random

/**
 * Contract v1.9 §8 (Gate C, docs/PROFILE_SPEC.md): what the code on a Riyo birthday card holds. The sharer's name and
 * the day and month of their birthday only; never the year, phone or email.
 *
 * The bytes are scrambled with a per-card nonce so a generic scanner shows nothing readable and two cards from the same
 * person look different. This is obfuscation, not encryption: anyone who studies Riyo could read a name and a day.
 */
object BirthdayCode {
    const val PREFIX = "RIYO1."
    private const val VERSION = 1
    private const val NAME_BYTES_MAX = 240
    private val SEED = "riyo-birthday-card-v1".fold(0x2545F491) { h, ch -> h * 31 + ch.code }

    data class Shared(val name: String, val day: Int, val month: Int) {
        /** "19 November": what the receiver is asked to remember. */
        val dayText: String get() = "$day ${java.time.Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
    }

    fun encode(name: String, day: Int, month: Int, nonce: Int = Random.nextInt()): String {
        val clean = name.trim()
        require(valid(clean, day, month)) { "not a shareable birthday" }
        val nameBytes = clean.encodeToByteArray()
        val body = byteArrayOf(day.toByte(), month.toByte(), nameBytes.size.toByte()) + nameBytes
        val sum = crc16(byteArrayOf(VERSION.toByte()) + body)
        val plain = body + byteArrayOf((sum shr 8).toByte(), sum.toByte())
        val out = byteArrayOf(VERSION.toByte(), (nonce shr 24).toByte(), (nonce shr 16).toByte(), (nonce shr 8).toByte(), nonce.toByte()) + mask(plain, nonce)
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out)
    }

    /** Null for anything that isn't an intact Riyo birthday code (other QR codes, damage, tampering). */
    fun decode(text: String?): Shared? = runCatching {
        if (text == null || !text.startsWith(PREFIX) || text.length > 600) return null
        val raw = Base64.getUrlDecoder().decode(text.removePrefix(PREFIX))
        if (raw.size < 5 + 3 + 2 || raw[0].toInt() != VERSION) return null
        val nonce = ((raw[1].toInt() and 0xFF) shl 24) or ((raw[2].toInt() and 0xFF) shl 16) or ((raw[3].toInt() and 0xFF) shl 8) or (raw[4].toInt() and 0xFF)
        val plain = mask(raw.copyOfRange(5, raw.size), nonce)
        val len = plain[2].toInt() and 0xFF
        if (plain.size != 3 + len + 2) return null
        val body = plain.copyOfRange(0, 3 + len)
        val sum = ((plain[3 + len].toInt() and 0xFF) shl 8) or (plain[4 + len].toInt() and 0xFF)
        if (sum != crc16(byteArrayOf(VERSION.toByte()) + body)) return null
        val name = body.copyOfRange(3, 3 + len).decodeToString(throwOnInvalidSequence = true)
        val day = body[0].toInt(); val month = body[1].toInt()
        if (!valid(name, day, month) || name != name.trim()) null else Shared(name, day, month)
    }.getOrNull()

    fun valid(name: String, day: Int, month: Int): Boolean =
        name.isNotBlank() && name.length <= ProfileRules.NAME_MAX && name.encodeToByteArray().size <= NAME_BYTES_MAX &&
            name.none { it.isISOControl() } && runCatching { LocalDate.of(2000, month, day) }.isSuccess

    private fun mask(bytes: ByteArray, nonce: Int): ByteArray {
        var x = (SEED xor nonce).let { if (it == 0) 0x6D2B79F5 else it }
        return ByteArray(bytes.size) { i ->
            x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
            (bytes[i].toInt() xor (x ushr 24)).toByte()
        }
    }

    private fun crc16(bytes: ByteArray): Int {
        var crc = 0xFFFF
        for (b in bytes) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xFFFF
        }
        return crc
    }
}
