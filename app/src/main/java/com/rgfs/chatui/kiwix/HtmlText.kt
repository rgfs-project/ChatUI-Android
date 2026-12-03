package com.rgfs.chatui.kiwix

/**
 * Turns an article's HTML into plain paragraphs for the model. Deliberately simple: ZIM articles
 * are clean, generated HTML, and the model needs prose, not layout.
 */
object HtmlText {
    private val dropped = Regex(
        """<(script|style|head|noscript|svg|math|figure|sup|table)\b[^>]*>.*?</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val comment = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val blockEnd = Regex("""</(p|div|h[1-6]|li|dd|dt|blockquote|section|tr|pre)>|<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val tag = Regex("<[^>]+>")
    private val entity = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")
    private val named = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "ndash" to "–", "mdash" to "—", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "deg" to "°", "times" to "×", "minus" to "−", "middot" to "·", "copy" to "©",
    )

    /** The text of [html], one paragraph per line. */
    fun toPlain(html: String): String =
        html.replace(comment, " ")
            .replace(dropped, "")
            .replace(blockEnd, "\n")
            .replace(tag, "")
            .let(::decodeEntities)
            .lines()
            .map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    /** Paragraphs worth reading: drops captions, navigation and other short fragments. */
    fun paragraphs(html: String, minChars: Int = 60): List<String> =
        toPlain(html).lines().filter { it.length >= minChars }

    fun decodeEntities(text: String): String = entity.replace(text) { m ->
        val code = m.groupValues[1]
        when {
            code.startsWith("#x") || code.startsWith("#X") -> code.drop(2).toIntOrNull(16)?.let(::codePoint)
            code.startsWith("#") -> code.drop(1).toIntOrNull()?.let(::codePoint)
            else -> named[code]
        } ?: m.value
    }

    private fun codePoint(cp: Int): String? = if (Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else null
}
