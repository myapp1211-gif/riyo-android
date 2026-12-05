package com.riyo.app.domain.backup

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Contract v2.3 #50: what is inside the backup file, after [BackupCrypto] has opened it. A plain list of named entries,
 * written one after another so a large database never has to be held in memory:
 * name length (2) | name (UTF-8) | data length (8) | data, ..., then a name length of 0.
 *
 * The first entry is always [MANIFEST]. Entry names are fixed by [FullBackupEntries]; a reader ignores none of them
 * silently: an unknown name makes the file refused as "from a newer Riyo".
 */
object BackupBundle {
    const val MANIFEST = "manifest.json"
    const val MAX_NAME = 200

    class Writer(out: OutputStream) : AutoCloseable {
        private val d = DataOutputStream(out)
        private var closed = false

        fun entry(name: String, length: Long, body: (OutputStream) -> Unit) {
            val n = name.toByteArray(Charsets.UTF_8)
            require(n.isNotEmpty() && n.size <= MAX_NAME) { "bad entry name" }
            d.writeShort(n.size); d.write(n); d.writeLong(length)
            val counted = Counting(d)
            body(counted)
            if (counted.count != length) throw java.io.IOException("entry $name: wrote ${counted.count} of $length bytes")
        }
        fun entry(name: String, bytes: ByteArray) = entry(name, bytes.size.toLong()) { it.write(bytes) }

        override fun close() { if (closed) return; closed = true; d.writeShort(0); d.close() }
    }

    /** Reads entries in order; [onEntry] must read exactly the entry's bytes from the stream it is given (or skip them). */
    fun read(input: InputStream, onEntry: (name: String, length: Long, data: InputStream) -> Unit) {
        val d = DataInputStream(input)
        try {
            while (true) {
                val n = d.readUnsignedShort()
                if (n == 0) break
                if (n > MAX_NAME) throw BackupUnreadable("damaged file")
                val name = ByteArray(n).also { d.readFully(it) }.toString(Charsets.UTF_8)
                val length = d.readLong()
                if (length < 0) throw BackupUnreadable("damaged file")
                val limited = Limited(d, length)
                onEntry(name, length, limited)
                limited.skipRest()
            }
        } catch (e: EOFException) { throw BackupUnreadable("the file is cut short") }
    }

    private class Counting(private val out: OutputStream) : OutputStream() {
        var count = 0L
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
        override fun close() {}
    }

    private class Limited(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = if (left <= 0) -1 else input.read().also { if (it < 0) throw EOFException() else left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val r = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (r < 0) throw EOFException()
            left -= r; return r
        }
        fun skipRest() { val buf = ByteArray(8192); while (left > 0) { if (read(buf, 0, buf.size) < 0) break } }
        override fun close() {}
    }
}
