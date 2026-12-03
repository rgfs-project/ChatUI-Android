package com.rgfs.chatui.llm

/**
 * The last line of defence when a chat doesn't fit the context window, after Ledger compaction
 * (see the ledger package) has done what it can, and the only one in temporary chats:
 *
 * 1. The oldest turns are dropped, a user turn and its reply together, until the rest fits.
 * 2. As a last resort, the new prompt itself is cut from the middle.
 *
 * Tool results (step 5) will be stubbed before any turn is dropped.
 *
 * Token counts come from a [TokenEstimator].
 */
object ContextTrimmer {
    data class Result(val history: List<Turn>, val prompt: String, val droppedTurns: Int)

    /**
     * Fits [history] and [prompt] into [budgetTokens]: the context window minus the room kept for
     * the reply. [overheadTokens] covers the chat template's tokens per turn.
     */
    fun trim(
        history: List<Turn>,
        prompt: String,
        budgetTokens: Int,
        estimator: TokenEstimator = TokenEstimator(),
        overheadTokens: Int = TURN_OVERHEAD_TOKENS,
    ): Result {
        fun cost(turn: Turn) = estimator.estimate(turn.text) + overheadTokens

        val promptTokens = estimator.estimate(prompt) + overheadTokens
        if (promptTokens >= budgetTokens) {
            // Even the prompt alone doesn't fit: keep its start and end, which usually hold the question.
            val keepChars = (((budgetTokens - overheadTokens).coerceAtLeast(16)) * estimator.charsPerToken).toInt() - TRUNCATION_MARK.length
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

    /** The chat template's tokens around each turn. */
    const val TURN_OVERHEAD_TOKENS = 8

    private const val TRUNCATION_MARK = "\n[…]\n"
}
