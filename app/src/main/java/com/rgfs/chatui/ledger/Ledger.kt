package com.rgfs.chatui.ledger

import com.rgfs.chatui.data.EpisodeEntity
import com.rgfs.chatui.data.FactEntity
import com.rgfs.chatui.data.LedgerDao
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** What the model remembers of a chat's older turns, for the screen. */
data class LedgerSnapshot(val episodes: List<EpisodeEntity> = emptyList(), val facts: List<FactEntity> = emptyList()) {
    /** The last message only the summaries cover, or null if nothing is summarized. */
    val coveredUpToMessageId: Long? get() = episodes.maxOfOrNull { it.toMessageId }
    val coveredUpTo: Int get() = episodes.maxOfOrNull { it.toTurn } ?: 0
}

/** Reads the ledger and builds working views. Writing it is the [Compactor]'s job. */
class Ledger(private val dao: LedgerDao) {
    fun observe(chatId: Long): Flow<LedgerSnapshot> =
        combine(dao.observeActiveEpisodes(chatId), dao.observeActiveFacts(chatId), ::LedgerSnapshot)

    /**
     * The working view for [prompt] in a saved chat whose earlier turns are [history] (turn 1
     * first, the prompt not included).
     */
    suspend fun view(
        chatId: Long,
        history: List<Turn>,
        prompt: String,
        budget: Budget,
        estimator: TokenEstimator,
        extraContext: String? = null,
        pinned: String? = null,
        now: Long = System.currentTimeMillis(),
    ): WorkingView {
        val episodes = dao.activeEpisodes(chatId)
        val facts = dao.activeFacts(chatId)
        val covered = episodes.filter { it.toTurn <= history.size }
        val recall = if (covered.isEmpty()) emptyList() else recall(chatId, prompt, covered, facts, now)
        return WorkingViewBuilder.build(history, prompt, episodes, facts, recall, budget, estimator, extraContext, pinned)
    }

    suspend fun estimate(chatId: Long, history: List<Turn>, budget: Budget, estimator: TokenEstimator, pinned: String? = null): Int =
        WorkingViewBuilder.estimate(history, dao.activeEpisodes(chatId), dao.activeFacts(chatId), budget, estimator, pinned)

    private suspend fun recall(chatId: Long, prompt: String, covered: List<EpisodeEntity>, facts: List<FactEntity>, now: Long): List<LedgerTurn> {
        val maxId = covered.maxOf { it.toMessageId }
        val numbers = dao.messages(chatId).numbered().associateBy { it.id }
        val words = Recall.keywords(prompt)
        val range = Recall.timeRange(prompt, now)
        val from = range?.first ?: 0L
        val to = range?.last ?: Long.MAX_VALUE
        val lowerPrompt = prompt.lowercase()
        // Facts whose subject the message names bring back the turn they came from.
        val boosted = facts.filter { it.subject.length >= 3 && it.subject in lowerPrompt }.map { it.sourceTurn }.toSet()
        val found = when {
            words.isNotEmpty() -> dao.searchTurns(chatId, Recall.matchQuery(words), maxId, from, to, CANDIDATES)
            range != null -> dao.turnsBetween(chatId, maxId, from, to, Recall.MAX_TURNS)
            else -> emptyList()
        }.mapNotNull { numbers[it.id] }
        val fromFacts = numbers.values.filter { it.number in boosted && it.id <= maxId }
        return Recall.rank(found + fromFacts, words, boosted).take(Recall.MAX_TURNS)
    }

    private companion object {
        const val CANDIDATES = 20
    }
}
