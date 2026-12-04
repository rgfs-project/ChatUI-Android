package com.rgfs.chatui.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Records the microphone at 16 kHz mono until [EndOfSpeech] says the speaker has finished, [stop]
 * is called, or 30 seconds pass. Returns the recording as WAV, or null if nothing was said.
 */
class Recorder {
    @Volatile private var stopped = false

    fun stop() {
        stopped = true
    }

    /** The caller has checked the RECORD_AUDIO permission. */
    @SuppressLint("MissingPermission")
    suspend fun record(onLevel: (Float) -> Unit, endOnPause: Boolean = true): ByteArray? = withContext(Dispatchers.IO) {
        stopped = false
        val minBuffer = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) throw IllegalStateException("The microphone can't record at 16 kHz.")
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            Wav.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, BLOCK * 4),
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("The microphone is in use by another app.")
        }
        val pcm = ShortArray(Wav.SAMPLE_RATE * MAX_SECONDS)
        var count = 0
        val block = ShortArray(BLOCK)
        val end = EndOfSpeech(maxMillis = MAX_SECONDS * 1000L)
        try {
            record.startRecording()
            while (coroutineContext.isActive && !stopped && count < pcm.size) {
                val n = record.read(block, 0, minOf(BLOCK, pcm.size - count))
                if (n < 0) throw IllegalStateException("The microphone stopped working.")
                if (n == 0) continue
                System.arraycopy(block, 0, pcm, count, n)
                count += n
                val level = Wav.level(block, n)
                onLevel(level)
                if (end.feed(level, n * 1000L / Wav.SAMPLE_RATE) && endOnPause) break
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { record.stop() }
            record.release()
            onLevel(0f)
        }
        if (!end.spoke || count < Wav.SAMPLE_RATE / 4) null else Wav.encode(pcm, count)
    }

    private companion object {
        /** 100 ms of audio. */
        const val BLOCK = Wav.SAMPLE_RATE / 10
        const val MAX_SECONDS = 30
    }
}
