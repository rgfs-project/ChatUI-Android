package com.rgfs.chatui.kiwix

import com.rgfs.chatui.data.Source
import com.rgfs.chatui.ledger.Recall
import com.rgfs.chatui.llm.TokenEstimator
import java.util.Locale

/** Passages for one reply, ready to put before the message, and the articles they came from. */
data class Retrieval(val context: String, val sources: List<Source>)

/**
 * Automatic retrieval: before the model answers, the offline library is searched with the
 * message's keywords, and the paragraphs that match best (each article's opening paragraph gets
 * a head start, since it usually defines the subject) are quoted with numbered sources.
 */
class Retriever(private val library: OfflineLibrary) {
    suspend fun retrieve(message: String, budgetTokens: Int, estimator: TokenEstimator): Retrieval? {
        val words = Recall.keywords(message)
        if (words.isEmpty() || budgetTokens < MIN_BUDGET) return null
        val hits = library.search(words.joinToString(" "), SEARCH_RESULTS)
        if (hits.isEmpty()) return null

        data class Passage(val article: Int, val index: Int, val text: String, val score: Double)
        val articles = mutableListOf<LibraryHit>()
        val passages = mutableListOf<Passage>()
        for (hit in hits.distinctBy { it.zimId to it.path }.take(ARTICLES_READ)) {
            val page = library.article(hit.zimId, hit.path) ?: continue
            if (!page.mimeType.startsWith("text/html")) continue
            val paragraphs = HtmlText.paragraphs(String(page.data, Charsets.UTF_8))
            if (paragraphs.isEmpty()) continue
            val a = articles.size
            articles += hit
            paragraphs.forEachIndexed { i, p ->
                passages += Passage(a, i, p, score(p, words, lede = i == 0, rank = a))
            }
        }
        if (passages.isEmpty()) return null

        val header = "From the offline library:"
        val footer = "Use these passages when they help and cite them like [1]. If they don't answer the question, say so."
        var room = budgetTokens - estimator.estimate(header + footer) - 8
        val chosen = mutableListOf<Passage>()
        for (p in passages.filter { it.score > 0 }.sortedByDescending { it.score }) {
            if (chosen.map { it.article }.distinct().let { p.article !in it && it.size >= MAX_SOURCES }) continue
            val text = clip(p.text, room, estimator)
            val cost = estimator.estimate(text) + 6
            if (text.length < MIN_PASSAGE_CHARS || cost > room) continue
            chosen += p.copy(text = text)
            room -= cost
            if (room < MIN_PASSAGE_TOKENS) break
        }
        if (chosen.isEmpty()) return null

        // Number the sources in order of first use, and keep each article's passages in page order.
        val order = chosen.map { it.article }.distinct()
        val body = order.mapIndexed { n, a ->
            val title = articles[a].title
            val text = chosen.filter { it.article == a }.sortedBy { it.index }.joinToString("\n") { it.text }
            "[${n + 1}] $title\n$text"
        }.joinToString("\n\n")
        val sources = order.map { a -> articles[a].let { Source(it.zimId, it.path, it.title) } }
        return Retrieval("$header\n\n$body\n\n$footer", sources)
    }

    private fun score(text: String, words: List<String>, lede: Boolean, rank: Int): Double {
        val lower = text.lowercase(Locale.ROOT)
        val matched = words.count { it in lower }
        if (matched == 0 && !lede) return 0.0
        // Matching more of the question's words matters most; then the search's own ranking.
        return matched * 10.0 + (if (lede) 6.0 else 0.0) - rank * 2.0
    }

    private fun clip(text: String, room: Int, estimator: TokenEstimator): String {
        val maxChars = (minOf(room, MAX_PASSAGE_TOKENS) * estimator.charsPerToken).toInt()
        if (text.length <= maxChars) return text
        val cut = text.take(maxChars)
        val sentence = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        return if (sentence > maxChars / 2) cut.take(sentence + 1) else cut.trimEnd() + "…"
    }

    companion object {
        const val MAX_SOURCES = 3
        private const val SEARCH_RESULTS = 8
        private const val ARTICLES_READ = 4
        private const val MIN_BUDGET = 150
        private const val MAX_PASSAGE_TOKENS = 220
        private const val MIN_PASSAGE_TOKENS = 40
        private const val MIN_PASSAGE_CHARS = 60
    }
}
