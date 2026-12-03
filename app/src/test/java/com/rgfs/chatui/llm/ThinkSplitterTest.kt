package com.rgfs.chatui.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkSplitterTest {
    private fun split(vararg pieces: String): Pair<String, String> {
        val s = ThinkSplitter()
        val events = pieces.flatMap { s.feed(it) } + s.finish()
        return events.filterIsInstance<ReplyEvent.Thought>().joinToString("") { it.text } to
            events.filterIsInstance<ReplyEvent.Text>().joinToString("") { it.text }
    }

    @Test
    fun plainTextPassesThrough() = assertEquals("" to "Hello there", split("Hello", " there"))

    @Test
    fun reasoningIsSeparated() = assertEquals("Let me see." to "Four.", split("<think>\nLet me see.</think>\n\nFour."))

    @Test
    fun tagsSplitAcrossPieces() = assertEquals("hmm" to "ok", split("<th", "ink>hm", "m</thi", "nk>", "ok"))

    @Test
    fun lessThanThatIsNotATag() = assertEquals("" to "a < b and <t", split("a <", " b and <t"))

    @Test
    fun answerOfDropsReasoning() = assertEquals("Yes.", ThinkSplitter.answerOf("<think>maybe</think>Yes."))
}
