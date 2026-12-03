package com.rgfs.chatui

import com.rgfs.chatui.kiwix.HtmlText
import com.rgfs.chatui.ledger.Compactor
import com.rgfs.chatui.ledger.Grounding
import com.rgfs.chatui.llm.ThinkSplitter
import com.rgfs.chatui.llm.displayName
import com.rgfs.chatui.llm.llama.isGguf
import com.rgfs.chatui.markdown.Highlighter
import com.rgfs.chatui.markdown.Markdown
import com.rgfs.chatui.online.ServerEngine
import com.rgfs.chatui.online.SseParser
import com.rgfs.chatui.online.WebSearch
import kotlin.random.Random
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Models and web pages can send anything. Every parser that reads their text must return
 * something for any input, never throw: a throw while drawing a reply would close the app.
 */
class RobustnessTest {
    /** Pieces that tend to break parsers: unclosed markup, odd numbers, odd Unicode. */
    private val pieces = listOf(
        "*", "**", "_", "__", "~~", "`", "```", "```kotlin", "~~~", "#", "######", "####### ", "> ", ">>",
        "- ", "* ", "+ ", "1. ", "999999999. ", "1) ", "0.", "|", "| --- |", "|:-:|", "---", "***", "===",
        "[", "]", "(", ")", "[1]", "[99]", "[123456789012]", "[link](", "](http://x)", "![img](", "<", ">",
        "&", "&amp;", "&#", "&#x;", "&#1114112;", "&#xFFFFFFFF;", "&#99999999999;", "&nbsp", "<think>", "</think>",
        "<thi", "nk>", "http://", "https://example.com/a_b*c", "\\", "\\*", "\n", "\n\n", "\r\n", "\t", "    ",
        " ", "a", "word", "😀", "\uD83D", "\uDE00", "\u0000", "‮", "é", "日本語", "$", "$$", "{", "}", "\"",
        "<div>", "</div>", "<p>", "<script>", "<!--", "-->", "<a href=\"//duckduckgo.com/l/?uddg=", "%ZZ", "%",
        "data:", "data: {", "data: [DONE]", "{\"choices\":", "FACT:", "EPISODE:", "DECISION:", "- [", "]:",
    )

    private fun randomText(random: Random): String = buildString {
        repeat(random.nextInt(1, 60)) {
            if (random.nextInt(5) == 0) append(random.nextInt(0, 0x10000).toChar()) else append(pieces.random(random))
        }
    }

    private fun inputs(): Sequence<String> {
        val random = Random(20261203)
        val fixed = listOf("", " ", "\n", "```", "1.", "999999999.", "| a |\n|---|\n| b | c | d |", "> > > > > > > > > > > > > > > > > > > x", "-".repeat(10_000), "*".repeat(5_000), "[" .repeat(3_000), "<think>".repeat(500))
        val nested = (1..200).joinToString("") { "  ".repeat(it) + "- item\n" }
        return (fixed + nested).asSequence() + generateSequence { randomText(random) }.take(3_000)
    }

    @Test
    fun markdown_neverThrows() {
        for (text in inputs()) {
            val blocks = Markdown.parse(text)
            Markdown.plain(blocks)
            Markdown.toSpeech(text)
        }
    }

    @Test
    fun highlighter_neverThrows() {
        val random = Random(7)
        for (text in inputs()) {
            for (language in listOf("kotlin", "python", "json", "html", "bash", "", "unknown")) {
                if (random.nextInt(4) == 0) Highlighter.tokens(text, language)
            }
        }
    }

    @Test
    fun thinkSplitter_neverThrows_whateverTheChunks() {
        val random = Random(11)
        for (text in inputs()) {
            val splitter = ThinkSplitter()
            var i = 0
            while (i < text.length) {
                val end = (i + random.nextInt(1, 8)).coerceAtMost(text.length)
                splitter.feed(text.substring(i, end))
                i = end
            }
        }
    }

    @Test
    fun htmlAndWebParsers_neverThrow() {
        for (text in inputs()) {
            HtmlText.toPlain(text)
            HtmlText.paragraphs(text)
            HtmlText.decodeEntities(text)
            WebSearch.parseResults(text)
            WebSearch.target(text)
            WebSearch.host(text)
            SseParser.data(text)
            displayName(text)
            ServerEngine.parse(text)
            ServerEngine.normalize(text)
        }
    }

    @Test
    fun compactionNotes_neverThrow() {
        for (text in inputs()) Compactor.parse(text)
    }

    /** Long runs of one pattern: a regex that recurses per repeat would overflow the stack. */
    @Test
    fun hugeRepeats_neverThrow() {
        val huge = listOf(
            "-".repeat(50_000), "- ".repeat(25_000), "*".repeat(50_000), "_ ".repeat(25_000), "|---".repeat(10_000) + "|",
            "| a ".repeat(5_000) + "|\n" + "|---".repeat(5_000) + "|", "1.".repeat(25_000), "1,".repeat(25_000) + "1",
            "<!--" + "x".repeat(50_000), "<a ".repeat(10_000), "&#".repeat(20_000), "`".repeat(20_000), "> ".repeat(20_000),
            "[".repeat(20_000) + "]".repeat(20_000), "https://" + "a".repeat(50_000), "#".repeat(20_000) + " x",
        )
        for ((n, text) in huge.withIndex()) {
            fun check(name: String, call: () -> Unit) {
                try {
                    call()
                } catch (t: Throwable) {
                    throw AssertionError("$name failed on input $n (${text.take(12)}…)", t)
                }
            }
            check("Markdown") { Markdown.toSpeech(text) }
            check("Highlighter") { Highlighter.tokens(text, "kotlin") }
            check("HtmlText.toPlain") { HtmlText.toPlain(text) }
            check("HtmlText.paragraphs") { HtmlText.paragraphs(text) }
            check("WebSearch") { WebSearch.parseResults(text) }
            check("Grounding.citations") { Grounding.citations(text) }
            check("Grounding.grounded") { Grounding.grounded(text, text) }
            check("Compactor") { Compactor.parse(text) }
            check("displayName") { displayName(text) }
        }
    }

    @Test
    fun onlyGgufFiles_reachLlamaCpp() {
        fun file(header: ByteArray, size: Int = 4096) = File.createTempFile("model", ".gguf").apply {
            deleteOnExit()
            writeBytes(header + ByteArray(size - header.size))
        }
        val v3 = byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3, 0, 0, 0)
        assertTrue(isGguf(file(v3)))
        assertFalse(isGguf(file("<!DOCTYPE html>".toByteArray())))
        assertFalse(isGguf(file(v3, size = 100)))
        assertFalse(isGguf(file(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 99, 0, 0, 0))))
        assertFalse(isGguf(File("/no/such/file.gguf")))
    }
}
