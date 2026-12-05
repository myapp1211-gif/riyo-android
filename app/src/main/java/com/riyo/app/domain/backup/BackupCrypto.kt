package com.riyo.app.domain.backup

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Contract v2.3 #50: the full backup file's encryption. Pure JVM (javax.crypto only), so it is tested without a phone.
 *
 * The password is stretched with PBKDF2-HMAC-SHA256 into an AES-256 key; the content is cut into chunks, each sealed with
 * AES-GCM. Every chunk's nonce carries its number, and its associated data carries the whole header, its number and whether
 * it is the last, so a chunk can't be dropped, repeated, reordered, or the file cut short, without the read failing.
 * A file without its password can't be read; a wrong password and a damaged file both fail as [BackupUnreadable].
 * Riyo never stores the password.
 *
 * Layout: MAGIC (8) | version (1) | iterations (4) | salt (16) | nonce prefix (8) | chunk size (4) | chunks.
 * Each chunk: sealed length (4) | sealed bytes (plain + 16-byte tag). The last chunk may be empty.
 */
object BackupCrypto {
    val MAGIC = "RIYOBAK1".toByteArray(Charsets.US_ASCII)
    const val VERSION: Byte = 1
    const val ITERATIONS = 600_000
    const val MIN_ITERATIONS = 100_000
    const val MAX_ITERATIONS = 10_000_000
    const val CHUNK = 1 shl 20
    const val MIN_PASSWORD = 8
    private const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8
    private const val HEADER = 8 + 1 + 4 + 16 + 8 + 4

    /** Opens a stream that encrypts everything written to it into [out]. Closing it writes the last chunk (and closes [out]). */
    fun encrypt(out: OutputStream, password: CharArray, iterations: Int = ITERATIONS, chunk: Int = CHUNK,
                random: SecureRandom = SecureRandom()): OutputStream {
        require(password.size >= MIN_PASSWORD) { "password too short" }
        require(chunk in 1..(16 shl 20))
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(8).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(VERSION).putInt(iterations).put(salt).put(prefix).putInt(chunk).array()
        out.write(header)
        return Sealer(out, key(password, salt, iterations), header, prefix, chunk)
    }

    /** Opens a stream that reads [input]'s plain content, failing with [BackupUnreadable] on a wrong password or any damage. */
    fun decrypt(input: InputStream, password: CharArray): InputStream {
        val din = DataInputStream(input)
        val header = ByteArray(HEADER)
        try { din.readFully(header) } catch (e: EOFException) { throw BackupUnreadable("not a Riyo backup") }
        val b = ByteBuffer.wrap(header)
        val magic = ByteArray(8).also { b.get(it) }
        if (!magic.contentEquals(MAGIC)) throw BackupUnreadable("not a Riyo backup")
        if (b.get() != VERSION) throw BackupUnreadable("a newer backup format")
        val iterations = b.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw BackupUnreadable("damaged header")
        val salt = ByteArray(16).also { b.get(it) }
        val prefix = ByteArray(8).also { b.get(it) }
        val chunk = b.int
        if (chunk !in 1..(16 shl 20)) throw BackupUnreadable("damaged header")
        return Opener(din, key(password, salt, iterations), header, prefix, chunk)
    }

    internal fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }

    private fun nonce(prefix: ByteArray, index: Int) = ByteBuffer.allocate(12).put(prefix).putInt(index).array()
    private fun aad(header: ByteArray, index: Int, last: Boolean) =
        ByteBuffer.allocate(header.size + 5).put(header).putInt(index).put(if (last) 1 else 0).array()

    private class Sealer(private val out: OutputStream, private val key: SecretKeySpec, private val header: ByteArray,
                         private val prefix: ByteArray, private val chunk: Int) : OutputStream() {
        private val buf = ByteArray(chunk)
        private var n = 0
        private var index = 0
        private var closed = false

        override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            check(!closed)
            var o = off; var left = len
            while (left > 0) {
                // A full buffer is sealed only once more bytes arrive, so the last chunk is always known when it is sealed.
                if (n == chunk) { seal(false); n = 0 }
                val k = minOf(left, chunk - n)
                System.arraycopy(b, o, buf, n, k); n += k; o += k; left -= k
            }
        }
        private fun seal(last: Boolean) {
            if (index == Int.MAX_VALUE) throw java.io.IOException("backup too large")
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, index)))
            c.updateAAD(aad(header, index, last))
            val sealed = c.doFinal(buf, 0, n)
            out.write(ByteBuffer.allocate(4).putInt(sealed.size).array()); out.write(sealed)
            index++
        }
        override fun close() {
            if (closed) return
            seal(true); closed = true
            buf.fill(0)
            out.close()
        }
    }

    private class Opener(private val din: DataInputStream, private val key: SecretKeySpec, private val header: ByteArray,
                         private val prefix: ByteArray, private val chunk: Int) : InputStream() {
        private var cur = ByteArray(0)
        private var pos = 0
        private var index = 0
        private var done = false

        private fun next(): Boolean {
            if (done) return false
            val len = try { din.readInt() } catch (e: EOFException) { throw BackupUnreadable("the file is cut short") }
            if (len < TAG_BYTES || len > chunk + TAG_BYTES) throw BackupUnreadable("damaged file")
            val sealed = ByteArray(len)
            try { din.readFully(sealed) } catch (e: EOFException) { throw BackupUnreadable("the file is cut short") }
            // Only the last chunk may be shorter than a full one; try "not last" first when it is full.
            val full = len == chunk + TAG_BYTES
            cur = (if (full) open(sealed, false) ?: open(sealed, true) else open(sealed, true))
                ?.also { if (!full || it.isLast) done = true }?.plain
                ?: throw BackupUnreadable(if (index == 0) "wrong password, or not this backup" else "damaged file")
            if (done && din.read() != -1) throw BackupUnreadable("damaged file")
            pos = 0; index++
            return true
        }
        private class Plain(val plain: ByteArray, val isLast: Boolean)
        private fun open(sealed: ByteArray, last: Boolean): Plain? = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, index)))
            c.updateAAD(aad(header, index, last))
            Plain(c.doFinal(sealed), last)
        } catch (e: AEADBadTagException) { null }

        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos == cur.size) { if (!next()) return -1 }
            val k = minOf(len, cur.size - pos)
            System.arraycopy(cur, pos, b, off, k); pos += k
            return k
        }
        override fun close() { din.close() }
    }
}

/** The backup can't be read: wrong password, not a Riyo backup, a newer format, or damage. Nothing is changed. */
class BackupUnreadable(val why: String) : java.io.IOException(why)

/** Reads all of [input] (for tests and small entries). */
internal fun InputStream.readAllBytesCompat(): ByteArray = ByteArrayOutputStream().also { copyTo(it) }.toByteArray()
