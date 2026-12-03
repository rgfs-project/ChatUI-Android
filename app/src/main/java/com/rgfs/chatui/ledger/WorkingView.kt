package com.rgfs.chatui.ledger

import com.rgfs.chatui.data.EpisodeEntity
import com.rgfs.chatui.data.FactEntity
import com.rgfs.chatui.data.MessageEntity
import com.rgfs.chatui.llm.ContextTrimmer
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import java.text.DateFormat
import java.util.Date

/** A message with its turn number: its 1-based position in the chat. */
data class LedgerTurn(val number: Int, val id: Long, val fromUser: Boolean, val text: String, val createdAt: Long)

fun List<MessageEntity>.numbered(): List<LedgerTurn> =
    mapIndexed { i, m -> LedgerTurn(i + 1, m.id, m.role == "user", m.text, m.createdAt) }

/** How the context window is shared out (PLAN.md, "Long chats: Ledger compaction"). */
data class Budget(val contextTokens: Int, val replyReserve: Int = LlmEngine.REPLY_RESERVE_TOKENS) {
    /** Everything but the reply. */
    val available: Int get() = contextTokens - replyReserve
    val facts: Int get() = available * 10 / 100
    val ledger: Int get() = available * 25 / 100
    val recall: Int get() = available * 15 / 100
    /** Passages from the offline library. */
    val library: Int get() = available * 30 / 100
    /** Pinned text (memory). */
    val pinned: Int get() = available * 5 / 100
}

/** What the model is given for one reply. */
data class WorkingView(
    /** Facts and summaries of older turns, or null while the chat is short. */
    val systemInstruction: String?,
    /** The recent turns, word for word. */
    val history: List<Turn>,
    /** Older turns recalled for this prompt, quoted before it. */
    val promptContext: String?,
    /** Turns 1 to this are only in the summaries. */
    val coveredUpTo: Int,
    /** The whole view, prompt included. */
    val estimatedTokens: Int,
    val recalledTurns: List<Int> = emptyList(),
    /** Recent turns that still didn't fit and were left out. */
    val droppedTurns: Int = 0,
)

/**
 * Builds the working view: facts (L1) → ledger (L2) → recalled turns (L3) → recent turns (L4) →
 * the new message. Each layer has its share of the window; what doesn't fit is left out oldest
 * first, and the recent turns get whatever the layers above didn't use.
 */
object WorkingViewBuilder {
    fun build(
        history: List<Turn>,
        prompt: String,
        episodes: List<EpisodeEntity>,
        facts: List<FactEntity>,
        recall: List<LedgerTurn>,
        budget: Budget,
        estimator: TokenEstimator,
        /** Context for this message only, such as library passages; it goes before recalled turns. */
        extraContext: String? = null,
        /** L0: always first and never summarized, such as what the user asked the app to remember. */
        pinned: String? = null,
    ): WorkingView {
        // Summaries of turns that no longer exist (the chat was cut short) are ignored.
        val valid = episodes.filter { it.toTurn <= history.size }.sortedBy { it.fromTurn }
        val coveredUpTo = valid.maxOfOrNull { it.toTurn } ?: 0

        val factLines = newestThatFit(facts.sortedBy { it.sourceTurn }, budget.facts, estimator) { factLine(it) }
        val episodeBlocks = newestThatFit(valid, budget.ledger, estimator) { episodeBlock(it) }
        val ledgerSystem = buildString {
            if (factLines.isEmpty() && episodeBlocks.isEmpty()) return@buildString
            append(SYSTEM_INTRO)
            if (factLines.isNotEmpty()) {
                append("\n\nFacts and decisions so far:\n")
                append(factLines.joinToString("\n"))
            }
            if (episodeBlocks.isNotEmpty()) {
                append("\n\nEarlier turns, summarized:\n")
                if (episodeBlocks.size < valid.size) append("(The oldest summaries are left out.)\n")
                append(episodeBlocks.joinToString("\n\n"))
            }
        }.ifEmpty { null }
        val system = listOfNotNull(pinned?.takeIf { it.isNotBlank() }, ledgerSystem).joinToString("\n\n").ifEmpty { null }

        val quoted = recall.filter { it.number <= coveredUpTo }.sortedBy { it.number }
        val quote = quoteThatFits(quoted, budget.recall, estimator)
        val contextText = listOfNotNull(extraContext?.takeIf { it.isNotBlank() }, quote?.text).joinToString("\n\n").ifEmpty { null }

        val systemTokens = estimator.estimate(system.orEmpty())
        val contextTokens = estimator.estimate(contextText.orEmpty())
        val recent = history.drop(coveredUpTo)
        val trimmed = ContextTrimmer.trim(
            recent, prompt,
            budgetTokens = (budget.available - systemTokens - contextTokens).coerceAtLeast(MIN_RECENT_TOKENS),
            estimator = estimator,
        )
        val total = systemTokens + contextTokens +
            trimmed.history.sumOf { estimator.estimate(it.text) + ContextTrimmer.TURN_OVERHEAD_TOKENS } +
            estimator.estimate(trimmed.prompt) + ContextTrimmer.TURN_OVERHEAD_TOKENS
        return WorkingView(
            systemInstruction = system,
            history = trimmed.history,
            promptContext = contextText,
            coveredUpTo = coveredUpTo,
            estimatedTokens = total,
            recalledTurns = quote?.turns.orEmpty(),
            droppedTurns = trimmed.droppedTurns,
        )
    }

    /** Tokens the chat would take as it stands, without its next message. */
    fun estimate(
        history: List<Turn>,
        episodes: List<EpisodeEntity>,
        facts: List<FactEntity>,
        budget: Budget,
        estimator: TokenEstimator,
        pinned: String? = null,
    ): Int = build(history, "", episodes, facts, emptyList(), budget, estimator, pinned = pinned).estimatedTokens

    fun factLine(fact: FactEntity): String = "- [${fact.type}] ${fact.subject}: ${Grounding.strip(fact.text)} (turn ${fact.sourceTurn})"

    fun episodeBlock(episode: EpisodeEntity): String {
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(episode.startedAt))
        val lines = episode.summary.lines().filter { it.isNotBlank() }.joinToString("\n") { Grounding.strip(it) }
        return "Turns ${episode.fromTurn}–${episode.toTurn} ($date):\n$lines"
    }

    /** The newest items whose lines fit in [budget], back in their original order. */
    private fun <T> newestThatFit(items: List<T>, budget: Int, estimator: TokenEstimator, line: (T) -> String): List<String> {
        val kept = ArrayDeque<String>()
        var used = 0
        for (item in items.asReversed()) {
            val text = line(item)
            val cost = estimator.estimate(text) + 1
            if (used + cost > budget) break
            used += cost
            kept.addFirst(text)
        }
        return kept
    }

    private class Quote(val text: String, val turns: List<Int>)

    private fun quoteThatFits(turns: List<LedgerTurn>, budget: Int, estimator: TokenEstimator): Quote? {
        if (turns.isEmpty()) return null
        val header = "From earlier in this chat, quoted exactly:"
        val footer = "(End of quotes. My new message follows.)"
        var room = budget - estimator.estimate(header + footer) - 4
        val per = room / turns.size
        val kept = mutableListOf<Pair<Int, String>>()
        for (t in turns) {
            val who = if (t.fromUser) "me" else "you"
            var body = t.text.trim()
            val maxChars = ((per - 8).coerceAtLeast(0) * estimator.charsPerToken).toInt()
            if (maxChars < MIN_QUOTE_CHARS) continue
            if (body.length > maxChars) body = body.take(maxChars - 1).trimEnd() + "…"
            val line = "[Turn ${t.number}, $who]: $body"
            room -= estimator.estimate(line)
            if (room < 0) break
            kept += t.number to line
        }
        if (kept.isEmpty()) return null
        return Quote(header + "\n" + kept.joinToString("\n") { it.second } + "\n" + footer, kept.map { it.first })
    }

    private const val SYSTEM_INTRO =
        "This is a long conversation. Its older turns are no longer shown word for word; " +
            "the notes below stand in for them. If the recent messages disagree with the notes, the recent messages are right."
    private const val MIN_RECENT_TOKENS = 256
    private const val MIN_QUOTE_CHARS = 80
}
