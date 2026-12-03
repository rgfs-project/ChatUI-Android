package com.rgfs.chatui.ledger

/**
 * Checks a model-written note against the turns it summarizes. A note line must cite turns of its
 * own block ("[t12]" or "[t12-14]"), and every number and name in it must appear in those turns:
 * small models invent both, and an invented date in a summary is worse than no summary.
 */
object Grounding {
    private val citation = Regex("""\[\s*t(\d+)(?:\s*[-–]\s*t?(\d+))?\s*]""", RegexOption.IGNORE_CASE)
    private val word = Regex("""[\p{L}][\p{L}\p{N}'’-]*""")

    fun citations(line: String): List<IntRange> = citation.findAll(line).map { m ->
        val from = m.groupValues[1].toInt()
        val to = m.groupValues[2].toIntOrNull() ?: from
        minOf(from, to)..maxOf(from, to)
    }.toList()

    /** The line cites at least one turn, and only turns inside [block]. */
    fun citesWithin(line: String, block: IntRange): Boolean {
        val cited = citations(line)
        return cited.isNotEmpty() && cited.all { it.first >= block.first && it.last <= block.last }
    }

    /** Every number and capitalized name in [line] appears in [source]. */
    fun grounded(line: String, source: String): Boolean {
        val text = strip(line)
        val plainSource = source.replace(",", "")
        val lowerSource = source.lowercase()
        if (numbers(text).any { it.replace(",", "") !in plainSource }) return false
        // Names: capitalized words. A sentence's first word is only checked when it doesn't look
        // like the verb a note usually starts with ("Asked", "Discussed", "Lists").
        for (sentence in text.split(Regex("""(?<=[.!?:;])\s+"""))) {
            word.findAll(sentence).map { it.value }.forEachIndexed { i, w ->
                val lower = w.lowercase()
                val starter = i == 0 && (lower in STARTERS || lower in lowerSource || STARTER_ENDINGS.any { lower.endsWith(it) })
                if (w.first().isUpperCase() && !starter && w !in COMMON && w.lowercase() !in lowerSource) return false
            }
        }
        return true
    }

    /**
     * Numbers as written: digits, with single separators between digit runs ("3.14", "1,800",
     * "14:35", "3/5"). Scanned by hand: the equivalent regex recurses per group and overflows the
     * stack on a long run such as "1.1.1.1…".
     */
    internal fun numbers(text: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            if (!text[i].isAsciiDigit()) { i++; continue }
            val start = i
            while (i < text.length && text[i].isAsciiDigit()) i++
            while (i + 1 < text.length && text[i] in ".,:/" && text[i + 1].isAsciiDigit()) {
                i++
                while (i < text.length && text[i].isAsciiDigit()) i++
            }
            out += text.substring(start, i)
        }
        return out
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'

    /** The line without its citations or list marker. */
    fun strip(line: String): String =
        line.replace(citation, "").trim().removePrefix("-").removePrefix("*").removePrefix("•").trim().replace(Regex("\\s{2,}"), " ")

    private val STARTER_ENDINGS = listOf("ed", "s", "ing", "ly")
    private val STARTERS = setOf(
        "use", "prefer", "keep", "avoid", "try", "make", "add", "remove", "plan", "pick", "choose", "need", "want",
        "like", "open", "still", "no", "not", "both", "each", "all", "some", "one", "two", "when", "where", "what",
        "how", "why", "if", "for", "in", "on", "at", "after", "before", "because", "then", "also", "only", "my", "his",
        "her", "their", "our", "its", "will", "should", "must", "can", "may", "to", "do", "don't", "go", "call", "set",
    )

    private val COMMON = setOf(
        "I", "I'm", "I've", "User", "Users", "Assistant", "AI", "The", "A", "An", "They", "He", "She", "It", "We",
        "You", "This", "That", "These", "Those", "Asked", "Answered", "Answer", "Question", "Turn", "Turns", "OK",
    )
}
