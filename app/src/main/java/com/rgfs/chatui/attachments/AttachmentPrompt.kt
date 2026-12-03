package com.rgfs.chatui.attachments

import com.rgfs.chatui.data.AttachmentEntity

/** How a message with attachments reads to the model. */
object AttachmentPrompt {
    /**
     * The message text with its text files quoted before it and its images named. Each file gets
     * at most [maxFileChars]; a longer one is cut, and the model is told so.
     */
    fun compose(text: String, attachments: List<AttachmentEntity>, maxFileChars: Int): String {
        if (attachments.isEmpty()) return text
        val parts = attachments.filterNot { it.createdByReply }.map { a ->
            if (a.isImage) {
                "[Image: ${a.name}]"
            } else {
                val content = a.text.orEmpty()
                val shown = content.take(maxFileChars.coerceAtLeast(0))
                val fence = "`".repeat(maxOf(3, longestBacktickRun(shown) + 1))
                val language = a.name.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..10 && it.all(Char::isLetterOrDigit) }.orEmpty()
                buildString {
                    append("File “${a.name}”")
                    if (shown.length < content.length) append(" (the first ${shown.length} of ${content.length} characters)")
                    append(":\n").append(fence).append(language).append('\n').append(shown.trimEnd()).append('\n').append(fence)
                }
            }
        }
        return (parts + text).filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    private fun longestBacktickRun(s: String): Int {
        var best = 0
        var run = 0
        for (c in s) {
            run = if (c == '`') run + 1 else 0
            if (run > best) best = run
        }
        return best
    }
}
