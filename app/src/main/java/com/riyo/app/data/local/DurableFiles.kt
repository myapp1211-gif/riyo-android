package com.riyo.app.data.local

import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Contract v4 Decision 7: small secrets (the sealed database key, the sealed hash salt) are written so that a crash or
 * power loss leaves either the old file or the complete new one, never a partial one:
 * write to `<name>.tmp`, fsync it, atomically rename it over the target, then fsync the directory so the rename itself
 * is durable. The directory fsync is a no-op where the platform can't do it (desktop test hosts).
 */
object DurableFiles {
    fun write(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        FileOutputStream(tmp).use { out -> out.write(bytes); out.flush(); out.fd.sync() }
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        syncDirectory(target.parentFile)
    }

    /** Makes renames and deletions in [dir] durable (Linux/Android). Best effort elsewhere. */
    fun syncDirectory(dir: File?) {
        dir ?: return
        runCatching { FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) } }
    }

    /** A leftover `.tmp` from an interrupted write is never read; it is removed. */
    fun discardLeftover(target: File) { File(target.path + ".tmp").delete() }
}
