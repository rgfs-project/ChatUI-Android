package com.rgfs.chatui.llm

/**
 * Fast-path context trimming, used until Ledger compaction (step 4) exists. Phone models run with a
 * small context window, so before each reply the history is cut to fit:
 *
 * 1. The oldest turns are dropped, a user turn and its reply together, until the rest fits.
 * 2. As a last resort, the new prompt itself is cut from the middle.
 *
 * Tool results (step 5) will be stubbed before any turn is dropped.
 *
 * Token counts are estimated at four characters per token, which overestimates for English and
 * keeps a safety margin for other languages.
 */
object ContextTrimmer {
    const val CHARS_PER_TOKEN = 4

    data class Result(val history: List<Turn>, val prompt: String, val droppedTurns: Int)

    fun estimateTokens(text: String): Int = (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN

    /**
     * Fits [history] and [prompt] into [budgetTokens]: the context window minus the room kept for
     * the reply. [overheadTokens] covers the chat template's tokens per turn.
     */
    fun trim(history: List<Turn>, prompt: String, budgetTokens: Int, overheadTokens: Int = 8): Result {
        fun cost(turn: Turn) = estimateTokens(turn.text) + overheadTokens

        val promptTokens = estimateTokens(prompt) + overheadTokens
        if (promptTokens >= budgetTokens) {
            // Even the prompt alone doesn't fit: keep its start and end, which usually hold the question.
            val keepChars = ((budgetTokens - overheadTokens).coerceAtLeast(16)) * CHARS_PER_TOKEN - TRUNCATION_MARK.length
            val head = prompt.take(keepChars / 2)
            val tail = prompt.takeLast(keepChars - head.length)
            return Result(emptyList(), head + TRUNCATION_MARK + tail, history.size)
        }

        var remaining = budgetTokens - promptTokens
        // Walk back from the newest turn and keep whole exchanges while they fit.
        var start = history.size
        var i = history.size
        while (i > 0) {
            // An exchange is a user turn and the replies after it.
            var j = i - 1
            while (j > 0 && !history[j].fromUser) j--
            val exchange = history.subList(j, i)
            val exchangeCost = exchange.sumOf(::cost)
            if (exchangeCost > remaining) break
            remaining -= exchangeCost
            start = j
            i = j
        }
        return Result(history.subList(start, history.size), prompt, start)
    }

    private const val TRUNCATION_MARK = "\n[…]\n"
}
