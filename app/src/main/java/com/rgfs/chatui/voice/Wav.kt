package com.rgfs.chatui.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16-bit mono PCM wrapped in a WAV header, the audio format on-device models read. */
object Wav {
    const val SAMPLE_RATE = 16_000

    fun encode(pcm: ShortArray, count: Int = pcm.size, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataBytes = count * 2
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray()).putInt(16)
            .putShort(1) // PCM
            .putShort(1) // mono
            .putInt(sampleRate)
            .putInt(sampleRate * 2) // bytes per second
            .putShort(2) // bytes per frame
            .putShort(16) // bits per sample
        buffer.put("data".toByteArray()).putInt(dataBytes)
        for (i in 0 until count) buffer.putShort(pcm[i])
        return buffer.array()
    }

    /** How loud [count] samples are, 0 to 1, on the same scale the speech recognizer reports. */
    fun level(pcm: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sum = 0.0
        for (i in 0 until count) sum += pcm[i].toDouble() * pcm[i]
        val rms = kotlin.math.sqrt(sum / count) / Short.MAX_VALUE
        // About -50 dBFS (quiet room) to -10 dBFS (loud speech).
        val db = 20 * kotlin.math.log10(rms.coerceAtLeast(1e-6))
        return ((db + 50) / 40).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * Decides when someone has finished speaking: after they've spoken, a long enough pause ends it.
 * Fed one loudness reading per audio block.
 */
class EndOfSpeech(
    private val speechLevel: Float = 0.35f,
    private val pauseMillis: Long = 1_500,
    private val maxMillis: Long = 30_000,
) {
    private var heard = false
    private var quietFor = 0L
    private var total = 0L

    /** True once speech has ended (or the recording is as long as allowed). */
    fun feed(level: Float, blockMillis: Long): Boolean {
        total += blockMillis
        if (level >= speechLevel) {
            heard = true
            quietFor = 0
        } else if (heard) {
            quietFor += blockMillis
        }
        return total >= maxMillis || heard && quietFor >= pauseMillis
    }

    val spoke: Boolean get() = heard
}
