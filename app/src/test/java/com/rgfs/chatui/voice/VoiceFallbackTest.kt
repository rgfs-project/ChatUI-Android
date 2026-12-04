package com.rgfs.chatui.voice

import com.rgfs.chatui.llm.Transcript
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceFallbackTest {
    @Test fun wavHeaderDescribes16kMonoPcm() {
        val wav = Wav.encode(shortArrayOf(1, -2, 3), count = 2)
        val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(48, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(40, b.getInt(4))
        assertEquals("WAVEfmt ", String(wav, 8, 8))
        assertEquals(1, b.getShort(20).toInt())
        assertEquals(1, b.getShort(22).toInt())
        assertEquals(16_000, b.getInt(24))
        assertEquals(32_000, b.getInt(28))
        assertEquals(16, b.getShort(34).toInt())
        assertEquals("data", String(wav, 36, 4))
        assertEquals(4, b.getInt(40))
        assertArrayEquals(shortArrayOf(1, -2), shortArrayOf(b.getShort(44), b.getShort(46)))
    }

    @Test fun levelRunsFromSilenceToLoud() {
        assertEquals(0f, Wav.level(ShortArray(100), 100))
        assertEquals(0f, Wav.level(ShortArray(0), 0))
        assertEquals(1f, Wav.level(ShortArray(100) { Short.MAX_VALUE }, 100))
        assertTrue(Wav.level(ShortArray(100) { 3000 }, 100) in 0.4f..0.9f)
    }

    @Test fun endsAfterAPauseFollowingSpeech() {
        val end = EndOfSpeech()
        // Silence before speaking never ends it early.
        repeat(20) { assertFalse(end.feed(0f, 100)) }
        assertFalse(end.spoke)
        repeat(5) { assertFalse(end.feed(0.8f, 100)) }
        repeat(14) { assertFalse(end.feed(0.1f, 100)) }
        assertFalse(end.feed(0.8f, 100)) // speaking again resets the pause
        repeat(14) { assertFalse(end.feed(0.1f, 100)) }
        assertTrue(end.feed(0.1f, 100))
        assertTrue(end.spoke)
    }

    @Test fun endsAtTheTimeLimit() {
        val end = EndOfSpeech(maxMillis = 1_000)
        repeat(9) { assertFalse(end.feed(0f, 100)) }
        assertTrue(end.feed(0f, 100))
    }

    @Test fun transcriptKeepsOnlyTheWords() {
        assertEquals("Hello there", Transcript.clean("  Transcription: \"Hello there\"\n"))
        assertEquals("what's the time", Transcript.clean("“what's the time”"))
        assertEquals("", Transcript.clean("[no speech]"))
        assertEquals("", Transcript.clean(" Silence. "))
        assertEquals("Silence is golden", Transcript.clean("Silence is golden"))
        assertEquals("", Transcript.clean(""))
        assertEquals("\"", Transcript.clean("\""))
    }
}
