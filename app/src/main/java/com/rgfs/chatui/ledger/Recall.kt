package com.rgfs.chatui.ledger

import java.util.Calendar
import java.util.Locale

/**
 * Finds older turns worth quoting for a new message (Ledger L3): its keywords searched in the
 * chat's own messages, subjects from the fact sheet it mentions, and time words ("yesterday").
 */
object Recall {
    const val MAX_TURNS = 3

    /** Content words of [text], lowercased, at most [max]. */
    fun keywords(text: String, max: Int = 8): List<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .distinct()
            .take(max)

    /** An FTS4 query matching any of [words], as prefixes. */
    fun matchQuery(words: List<String>): String = words.joinToString(" OR ") { "$it*" }

    /**
     * The time span [text] refers to, if it has a time word: today, yesterday, this/last week, last
     * month, "N days ago". Null otherwise.
     */
    fun timeRange(text: String, now: Long): LongRange? {
        val t = text.lowercase(Locale.ROOT)
        val startOfToday = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        fun daysBack(n: Int) = startOfToday - n * DAY
        Regex("\\b(\\d{1,2}) days? ago\\b").find(t)?.let {
            val n = it.groupValues[1].toInt()
            return daysBack(n) until daysBack(n - 1)
        }
        return when {
            "yesterday" in t -> daysBack(1) until startOfToday
            Regex("\\b(today|this morning|earlier today|this afternoon)\\b").containsMatchIn(t) -> startOfToday..now
            "last week" in t -> daysBack(14) until daysBack(6)
            "this week" in t -> daysBack(7)..now
            "last month" in t -> daysBack(62) until daysBack(27)
            else -> null
        }
    }

    /** Orders candidate turns by how many of [words] they contain, then newest first. */
    fun rank(candidates: List<LedgerTurn>, words: List<String>, boosted: Set<Int>): List<LedgerTurn> =
        candidates
            .distinctBy { it.number }
            .map { turn ->
                val lower = turn.text.lowercase(Locale.ROOT)
                val score = words.count { it in lower } + if (turn.number in boosted) 2 else 0
                turn to score
            }
            .sortedWith(compareByDescending<Pair<LedgerTurn, Int>> { it.second }.thenByDescending { it.first.number })
            .map { it.first }

    private const val DAY = 24L * 60 * 60 * 1000

    private val STOP_WORDS = setOf(
        "the", "and", "for", "are", "but", "not", "you", "your", "all", "any", "can", "had", "her", "was", "one",
        "our", "out", "has", "have", "him", "his", "how", "its", "may", "new", "now", "see", "two", "who", "did",
        "get", "got", "let", "say", "she", "too", "use", "that", "this", "with", "what", "when", "where", "which",
        "will", "would", "could", "should", "there", "their", "them", "then", "than", "they", "these", "those",
        "from", "into", "about", "just", "like", "also", "some", "more", "most", "very", "much", "make", "made",
        "been", "were", "does", "doing", "done", "want", "need", "tell", "said", "again", "please", "thanks",
        "yes", "okay", "well", "know", "think", "remember", "earlier", "before", "after", "yesterday", "today",
        "week", "month", "ago", "last", "time", "thing", "things", "it's", "i'm", "don't", "can't", "why",
    )
}
