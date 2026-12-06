package com.riyo.app.service

import android.content.Context
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.ParcelFileDescriptor
import com.riyo.app.data.repository.MomentVoices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import java.io.ByteArrayOutputStream

/**
 * Contract v2.3 #53 VOICE MOMENTS: recording and playing a Moment's voice note, with no plain audio ever written to storage.
 *
 * Recording: the phone's own encoder writes AAC in ADTS frames (a streamable format) into a pipe; Riyo reads the pipe into memory,
 * at most [MomentVoices.MAX_BYTES], and the encoder stops by itself at [MomentVoices.MAX_SECONDS]. The bytes then go straight to
 * [MomentVoices.put], which seals them. Playing: the opened bytes are handed to the player from memory ([MediaDataSource]).
 * Nothing here looks inside the audio: no level meter, no transcription, no analysis.
 */
object VoiceNotes {

    class Recording internal constructor(
        private val recorder: MediaRecorder,
        private val write: ParcelFileDescriptor,
        private val collected: Deferred<ByteArray?>,
        val startedAt: Long,
    ) {
        /** The encoder stopped by itself at the time limit (what it wrote is complete). */
        @Volatile internal var limited = false

        /** Stops and returns what was recorded, or null when there is nothing usable (too short, too big, or the encoder failed). */
        suspend fun finish(): ByteArray? {
            val stopped = runCatching { recorder.stop() }.isSuccess || limited
            runCatching { recorder.release() }
            runCatching { write.close() }
            val bytes = collected.await()
            return bytes?.takeIf { stopped && it.isNotEmpty() && it.size <= MomentVoices.MAX_BYTES }
        }

        /** Throws the recording away (nothing was kept). */
        fun cancel() {
            runCatching { recorder.stop() }; runCatching { recorder.release() }; runCatching { write.close() }
            collected.cancel()
        }
    }

    /**
     * Starts recording from the microphone, or null when it can't start (no permission, the microphone is busy). [onLimit] runs
     * when the recording reached [MomentVoices.MAX_SECONDS] and the encoder stopped by itself.
     */
    fun start(context: Context, scope: CoroutineScope, onLimit: () -> Unit): Recording? {
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return null
        val (read, write) = pipe[0] to pipe[1]
        @Suppress("DEPRECATION")
        val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(44_100)
            recorder.setAudioEncodingBitRate(64_000)
            recorder.setMaxDuration(MomentVoices.MAX_SECONDS * 1000)
            recorder.setOutputFile(write.fileDescriptor)
            val collected = scope.async(Dispatchers.IO) { runCatching { drain(read) }.getOrNull() }
            val r = Recording(recorder, write, collected, System.currentTimeMillis())
            recorder.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) { r.limited = true; onLimit() } }
            recorder.prepare()
            recorder.start()
            r
        } catch (e: Exception) {
            runCatching { recorder.release() }; runCatching { write.close() }; runCatching { read.close() }
            null
        }
    }

    /** Reads the pipe until the encoder closes it. Null when it grew past [MomentVoices.MAX_BYTES] (then nothing is kept). */
    private fun drain(read: ParcelFileDescriptor): ByteArray? = ParcelFileDescriptor.AutoCloseInputStream(read).use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MomentVoices.MAX_BYTES) return@use null
        }
        out.toByteArray()
    }

    /** Plays [audio] from memory; [onDone] runs when it ends or fails. Returns the player (stop it with [stop]), or null. */
    fun play(audio: ByteArray, onDone: () -> Unit): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            player.setDataSource(Memory(audio))
            player.setOnCompletionListener { stop(it); onDone() }
            player.setOnErrorListener { mp, _, _ -> stop(mp); onDone(); true }
            player.prepare()
            player.start()
            player
        } catch (e: Exception) {
            runCatching { player.release() }
            null
        }
    }

    fun stop(player: MediaPlayer?) {
        if (player == null) return
        runCatching { player.stop() }; runCatching { player.release() }
    }

    private class Memory(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val n = minOf(size.toLong(), bytes.size - position).toInt()
            System.arraycopy(bytes, position.toInt(), buffer, offset, n)
            return n
        }
        override fun getSize(): Long = bytes.size.toLong()
        override fun close() {}
    }
}
