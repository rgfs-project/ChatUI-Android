package com.rgfs.chatui.llm

/**
 * Splits streamed text into reasoning and answer for models that write their reasoning between
 * `<think>` and `</think>` (Qwen3, DeepSeek R1 distills, many GGUF models). Tags may arrive split
 * across pieces, so a possible partial tag is held back until the next piece settles it.
 */
class ThinkSplitter {
    private var thinking = false
    private var held = ""
    private var started = false

    /** The reasoning and answer text in [piece], in order. */
    fun feed(piece: String): List<ReplyEvent> {
        val out = mutableListOf<ReplyEvent>()
        var text = held + piece
        held = ""
        while (text.isNotEmpty()) {
            val tag = if (thinking) CLOSE else OPEN
            val at = text.indexOf(tag)
            if (at >= 0) {
                emit(out, text.substring(0, at))
                thinking = !thinking
                text = text.substring(at + tag.length)
                // The newline models put right after the tags isn't content.
                if (!thinking) text = text.trimStart('\n')
                continue
            }
            // Keep back the end of the text if it could be the start of a tag.
            val keep = (minOf(tag.length - 1, text.length) downTo 1).firstOrNull { tag.startsWith(text.takeLast(it)) } ?: 0
            emit(out, text.substring(0, text.length - keep))
            held = text.takeLast(keep)
            break
        }
        return out
    }

    /** Whatever was held back, at the end of the reply. */
    fun finish(): List<ReplyEvent> = mutableListOf<ReplyEvent>().also { emit(it, held); held = "" }

    private fun emit(out: MutableList<ReplyEvent>, text: String) {
        if (text.isEmpty()) return
        var t = text
        // Leading whitespace before the first visible text is noise.
        if (!started) {
            t = t.trimStart()
            if (t.isEmpty()) return
        }
        if (!thinking) started = true
        out += if (thinking) ReplyEvent.Thought(t) else ReplyEvent.Text(t)
    }

    companion object {
        private const val OPEN = "<think>"
        private const val CLOSE = "</think>"

        /** The answer alone, from text that may contain reasoning. */
        fun answerOf(text: String): String =
            (ThinkSplitter().let { it.feed(text) + it.finish() }).filterIsInstance<ReplyEvent.Text>().joinToString("") { it.text }
    }
}
