package com.riyo.app.domain.zone

import java.security.MessageDigest

/** The only source of randomness in the Zone package. Injected; never ambient. */
interface ZoneRandom {
    /** A value in 0 until [bound]. */
    fun nextInt(bound: Int): Int
    fun nextBytes(size: Int): ByteArray
}

/**
 * The random secret the phone would hold only for Zone (draft 5.1). It is created from the injected [ZoneRandom] and from nothing else:
 * no factory takes a string, a number or any other identity, and the only thing it yields is a one-way [ZoneKeyHash]. It is a different
 * type from every other identity, so it cannot be converted to or from an account, installation, device or session identity.
 * Nothing here stores it (Z0 stores nothing).
 */
class ZoneKey private constructor(private val bytes: ByteArray) {
    fun hash(): ZoneKeyHash = ZoneKeyHash(sha256Hex(DOMAIN + bytes))

    override fun equals(other: Any?) = other is ZoneKey && bytes.contentEquals(other.bytes)
    override fun hashCode() = bytes.contentHashCode()
    override fun toString() = "ZoneKey(redacted)"

    companion object {
        private val DOMAIN = "riyo-zone-key-v1".toByteArray(Charsets.UTF_8)
        const val SIZE_BYTES = 32

        fun generate(random: ZoneRandom): ZoneKey = ZoneKey(random.nextBytes(SIZE_BYTES))
    }
}

/** What a server would hold instead of the key (draft 5.3). One-way. Not an account, installation or device identity. */
class ZoneKeyHash internal constructor(val hex: String) {
    override fun equals(other: Any?) = other is ZoneKeyHash && other.hex == hex
    override fun hashCode() = hex.hashCode()
    override fun toString() = "ZoneKeyHash(redacted)"
}

internal fun sha256Hex(data: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

/** Opaque ids. Separate classes on purpose: an [EchoId] can never be passed where a [MomentId] is expected (an Echo cannot target an Echo). */
class MomentId(val value: String) {
    override fun equals(other: Any?) = other is MomentId && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = "MomentId($value)"
}

class EchoId(val value: String) {
    override fun equals(other: Any?) = other is EchoId && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = "EchoId($value)"
}

/** The phone's own handle for a Memory, used only to refuse a double share. It is never part of anything sent (draft 5.3, P3). */
class MemoryRef(val value: String) {
    override fun equals(other: Any?) = other is MemoryRef && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = "MemoryRef"
}
