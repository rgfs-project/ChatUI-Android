package com.rgfs.chatui.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Streamed text arrives in chunks, and each chunk fades in: it shows dim, then brightens to full
 * over [FADE_MS]. This keeps when each chunk of the reply arrived, so the renderer can dim the
 * newest characters.
 */
@Stable
class StreamFade internal constructor(initialLength: Int) {
    /** Where each chunk ends in the source text, and the frame time it arrived. */
    private val ends = ArrayList<Int>()
    private val times = ArrayList<Long>()
    /** Everything before this has finished fading. */
    private var base = 0
    /** The source text's length as last recorded. */
    internal var length = initialLength
        private set
    /** The current frame time; reading it makes the text redraw as chunks brighten. */
    internal var now by mutableLongStateOf(0L)

    internal val lastTime: Long get() = times.lastOrNull() ?: Long.MIN_VALUE / 2

    internal fun add(end: Int, time: Long) {
        ends += end
        times += time
        length = end
        // Chunks that have finished fading no longer matter.
        while (times.size > 1 && time - times[0] > FADE_MS) {
            base = ends[0]
            ends.removeAt(0)
            times.removeAt(0)
        }
    }

    internal fun reset(newLength: Int) {
        ends.clear()
        times.clear()
        base = newLength
        length = newLength
    }

    /** How far the chunk holding source character [index] has faded in: from [MIN_ALPHA] to 1. */
    internal fun alphaAt(index: Int): Float {
        if (index >= length) return MIN_ALPHA // arrived this frame; not yet recorded
        if (index < base) return 1f
        var i = ends.size - 1
        while (i >= 0 && (if (i == 0) base else ends[i - 1]) > index) i--
        if (i < 0) return 1f
        val age = now - times[i]
        if (age >= FADE_MS) return 1f
        return MIN_ALPHA + (1f - MIN_ALPHA) * (age.coerceAtLeast(0) / FADE_MS.toFloat())
    }

    /**
     * Dims the newest characters of one rendered block whose text ends at [sourceEnd] in the
     * source. Markdown drops its markup when rendered ("**", "`", list markers), so each rendered
     * character is matched to its own character in [source], counting back from the block's end
     * where new text arrives and skipping markup. Matching by position alone would pair the words
     * before a just-closed "**" with the newest source characters and dim them again: flicker.
     */
    internal fun apply(text: AnnotatedString, sourceEnd: Int, color: Color, source: CharSequence? = null): AnnotatedString {
        val n = text.length
        // Trailing spaces or newlines in the block line up with nothing in the source.
        val visible = text.text.trimEnd().length
        if (visible == 0) return text
        val alphas = FloatArray(visible) { 1f }
        var j = sourceEnd.coerceAtMost(source?.length ?: sourceEnd) // matches are searched before this
        var start = visible
        var i = visible - 1
        while (i >= 0) {
            val index = if (source == null) {
                sourceEnd - (visible - i)
            } else {
                val c = text[i]
                var k = j - 1
                var skipped = 0
                while (k >= 0 && skipped < MAX_MARKUP && !same(source[k], c)) {
                    k--
                    skipped++
                }
                if (k >= 0 && same(source[k], c)) k else j - 1
            }
            j = index.coerceAtLeast(0)
            val a = alphaAt(index)
            if (a >= 1f) break
            alphas[i] = a
            start = i
            i--
        }
        if (start == visible) return text
        return buildAnnotatedString {
            append(text)
            var from = start
            while (from < visible) {
                val a = alphas[from]
                var to = from + 1
                while (to < visible && alphas[to] == a) to++
                addStyle(SpanStyle(color = color.copy(alpha = color.alpha * a)), from, to)
                from = to
            }
            if (visible < n) addStyle(SpanStyle(color = color.copy(alpha = color.alpha * alphas[visible - 1])), visible, n)
        }
    }

    /** Rendered and source characters match; any whitespace matches any (soft line breaks render as spaces). */
    private fun same(a: Char, b: Char) = a == b || a.isWhitespace() && b.isWhitespace()

    internal companion object {
        const val FADE_MS = 500L
        const val MIN_ALPHA = 0.25f
        /** The most markup characters skipped between two rendered characters ("**", "](", "1. "). */
        const val MAX_MARKUP = 8
    }
}

/**
 * Tracks [text] as it streams so new chunks fade in. Text already there when this first appears,
 * such as an earlier reply, shows at once.
 */
@Composable
fun rememberStreamFade(text: String): StreamFade {
    val fade = remember { StreamFade(text.length) }
    LaunchedEffect(text) {
        val n = text.length
        if (n < fade.length) fade.reset(n) // replaced, as when a reply is regenerated
        if (n > fade.length) {
            val t = withFrameMillis { it }
            fade.now = t
            fade.add(n, t)
        }
        while (fade.now - fade.lastTime < StreamFade.FADE_MS) {
            withFrameMillis { fade.now = it }
        }
    }
    return fade
}
