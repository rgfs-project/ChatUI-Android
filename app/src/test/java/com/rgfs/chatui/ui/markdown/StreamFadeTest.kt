package com.rgfs.chatui.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFadeTest {
    private fun dimmed(fade: StreamFade, rendered: String, source: String): List<Char> {
        val out = fade.apply(AnnotatedString(rendered), source.length, Color.Black, source)
        return out.spanStyles.filter { it.item.color.alpha < 1f }.flatMap { rendered.substring(it.start, it.end).toList() }
    }

    // A "**" closing a bold word arrives on its own. Only it is new; the word was already bright.
    @Test fun closingMarkupDoesNotDimTheWordsBeforeIt() {
        val old = "It is **Thursday"
        val source = "$old**"
        val fade = StreamFade(0)
        fade.add(old.length, time = 0)
        fade.add(source.length, time = 1_000)
        fade.now = 1_000
        // Rendered, the markup is gone: nothing the reader sees is new.
        assertEquals(emptyList<Char>(), dimmed(fade, "It is Thursday", source))
    }

    @Test fun newWordsAfterMarkupAndLineBreaksAreTheOnlyDimOnes() {
        val old = "Use `ls` to\nlist"
        val source = "$old files"
        val fade = StreamFade(0)
        fade.add(old.length, time = 0)
        fade.add(source.length, time = 1_000)
        fade.now = 1_000
        assertEquals(" files".trim().toList(), dimmed(fade, "Use ls to list files", source).filterNot { it == ' ' })
    }

    @Test fun newChunkStartsDimAndBrightens() {
        val fade = StreamFade(0)
        fade.add(6, time = 1_000) // "Hello!"
        fade.now = 1_000
        assertEquals(StreamFade.MIN_ALPHA, fade.alphaAt(0), 0.001f)
        fade.now = 1_250
        assertTrue(fade.alphaAt(0) in 0.5f..0.75f)
        fade.now = 1_500
        assertEquals(1f, fade.alphaAt(0), 0.001f)
    }

    @Test fun olderChunksAreBrighterThanNewerOnes() {
        val fade = StreamFade(0)
        fade.add(6, time = 1_000)
        fade.add(30, time = 1_300)
        fade.now = 1_400
        assertTrue(fade.alphaAt(2) > fade.alphaAt(20))
        // Text that hasn't been recorded yet is the newest of all.
        assertEquals(StreamFade.MIN_ALPHA, fade.alphaAt(40), 0.001f)
    }

    @Test fun textAlreadyThereShowsAtOnce() {
        val fade = StreamFade(100)
        fade.now = 5_000
        assertEquals(1f, fade.alphaAt(50), 0.001f)
    }

    @Test fun dropsFadedChunksWithoutDimmingTheirText() {
        val fade = StreamFade(0)
        fade.add(10, time = 0)
        fade.add(20, time = 1_000)
        fade.add(30, time = 2_000) // the first two have faded and are dropped
        fade.now = 2_000
        assertEquals(1f, fade.alphaAt(5), 0.001f)
        assertEquals(1f, fade.alphaAt(15), 0.001f)
        assertEquals(StreamFade.MIN_ALPHA, fade.alphaAt(25), 0.001f)
    }

    @Test fun onlyTheNewestCharactersAreStyled() {
        val fade = StreamFade(0)
        fade.add(13, time = 0) // "Hello! How ca"
        fade.now = 1_000
        fade.add(26, time = 1_000) // "n I help you?" arrives
        val text = AnnotatedString("Hello! How can I help you?")
        val styled = fade.apply(text, sourceEnd = 26, color = Color.White)
        val spans = styled.spanStyles
        assertEquals(1, spans.size)
        assertEquals(13, spans[0].start)
        assertEquals(26, spans[0].end)
        assertEquals(StreamFade.MIN_ALPHA, spans[0].item.color.alpha, 0.01f)
    }
}
